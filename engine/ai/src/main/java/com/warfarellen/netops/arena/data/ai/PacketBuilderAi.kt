package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.OrderCheck
import com.warfarellen.netops.arena.model.PacketBuilder
import com.warfarellen.netops.arena.model.PacketScenario
import com.warfarellen.netops.arena.model.PacketScenarioCodec
import com.warfarellen.netops.arena.model.PacketScenarioGuard
import org.json.JSONObject

/** The player's state in the packet builder, as sent to the coach. Verdicts are computed by [PacketBuilder], never by the model. */
data class PacketBuilderProgress(
    val chosenLayerIds: List<String>,
    val orderLocked: Boolean,
    val answers: Map<String, String>
)

/**
 * AI side of the packet builder: writes new packet tasks (checked and repaired by code) and coaches the player on
 * the packet they have assembled. Correctness always comes from [PacketBuilder] and [PacketScenarioGuard].
 */
class PacketBuilderAi(private val client: LiveNetworkSimulatorClient) {

    suspend fun generateScenario(config: AiConfig, request: String, levelTitle: String): Result<PacketScenario> {
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        repeat(2) {
            val prompt = generationPrompt(request, levelTitle, problems) + (if (problems.isEmpty()) AiErrors.retryNote(failure) else "")
            val raw = client.completeJson(config, GENERATION_SYSTEM, listOf(SimTurnMessage("user", prompt)), temperature = 0.8)
            val scenario = raw.parsing { parseScenario(it) }
            scenario.onFailure { if (!AiErrors.of(it).kind.canRetry) return Result.failure(it) else failure = it }
            val s = scenario.getOrNull() ?: return@repeat
            problems = PacketScenarioGuard.problems(s) + listOfNotNull(requestProblem(request, s))
            if (problems.isEmpty()) return Result.success(s)
            failure = InvalidGeneratedContentException("packet task", problems)
        }
        return Result.failure(failure ?: IllegalStateException("No answer"))
    }

    /** [hint]: a nudge without the answer; otherwise a full explanation of the mistakes (only for a finished or given-up attempt). */
    suspend fun coach(config: AiConfig, scenario: PacketScenario, progress: PacketBuilderProgress, hint: Boolean): Result<String> {
        val prompt = coachPrompt(scenario, progress, hint)
        return AiStages.retrying(attempts = 2) {
            client.completeJson(config, COACH_SYSTEM, listOf(SimTurnMessage("user", prompt)), temperature = 0.4)
                .parsing { raw -> JSONObject(raw).optString("text").trim().ifBlank { throw AiErrors.empty() } }
        }
    }

    companion object {
        const val GENERATION_SYSTEM =
            "You are a network trainer. You design 'build the packet' tasks: the learner orders protocol headers and sets key header fields. Reply with JSON only."

        const val COACH_SYSTEM =
            "You are a patient network-engineering coach inside a packet-building exercise. Reply with JSON {\"text\": \"...\"} only."

        /** Layer ids the app knows facts about; the model must use these ids so code can verify the facts. */
        const val KNOWN_IDS = "eth, ip4, ip6, arp, icmp, icmp6, tcp, udp, http, tls, dns, dhcp, ntp, ssh"

        fun generationPrompt(request: String, levelTitle: String, problems: List<String>): String = buildString {
            appendLine("Design ONE packet-building task. Request: \"${request.ifBlank { "any interesting everyday exchange" }}\". Learner level: $levelTitle.")
            appendLine("The packet must carry the protocol named in the request. If the request covers several messages of a protocol (for example all of DHCP), pick one of them and say in the task which one.")
            appendLine("Rules:")
            appendLine("- layers: 3-6 headers of the finished frame, outermost (closest to the wire) first; each has id, name, role.")
            appendLine("- Use these ids for known protocols (code verifies their facts): $KNOWN_IDS. Another protocol gets a short lowercase id of its own.")
            appendLine("- fields: 1-2 key fields on layers that matter (ethertype on eth, protocol on ip4, dport on tcp/udp, flags, ...), each with 3 options (distinct), exactly one correct, and a 'why' that explains the right and wrong options.")
            appendLine("- Field ids: ethertype, protocol, dport, flags, ...; values are written as in real life (0x0800, 6, 443, \"SYN, ACK\").")
            appendLine("- distractors: 1-2 headers that do NOT belong to this packet, no fields, with 'whyNot'. Their ids must differ from the ids of real layers.")
            appendLine("- The task text names the exchange (who sends what to whom); it must not name the layers or answers.")
            if (problems.isNotEmpty()) appendLine("Your previous attempt was rejected: ${problems.joinToString("; ")}. Fix this.")
            appendLine("""Reply JSON: {"id":"build_xxx","title":"...","task":"...","layers":[{"id":"eth","name":"Ethernet II","role":"...","fields":[{"id":"ethertype","name":"EtherType","options":["0x0800","0x0806","0x86DD"],"correct":"0x0800","why":"..."}]}],"distractors":[{"id":"arp","name":"ARP","whyNot":"..."}]}""")
            append(AiLanguage.directive())
        }

        /** The requested protocol must be in the packet itself: a distractor or a passing mention does not count. */
        fun requestProblem(request: String, s: PacketScenario): String? =
            RequestMatch.problem(request, listOf(s.titleRu) + s.layers.flatMap { listOf(it.id, it.name) })

        fun parseScenario(raw: String): PacketScenario {
            val json = runCatching { JSONObject(raw) }.getOrElse { error("The AI did not return JSON") }
            val decoded = PacketScenarioCodec.decode(json) ?: error("The AI returned an empty packet task")
            val id = "ai_" + decoded.id.lowercase().filter { it.isLetterOrDigit() || it == '_' }.take(24).ifBlank { "pkt" } +
                "_" + java.util.UUID.randomUUID().toString().take(5)
            return PacketScenarioGuard.repair(decoded.copy(id = id))
        }

        /** What the model is told about the attempt: the task, the player's packet and the code's verdicts. */
        fun coachPrompt(s: PacketScenario, p: PacketBuilderProgress, hint: Boolean): String = buildString {
            val names = (s.layers + s.distractors).associate { it.id to it.name }
            appendLine("Exercise: ${s.titleRu}. ${s.taskRu}")
            val chosen = p.chosenLayerIds.map { names[it] ?: it }
            appendLine("The learner's packet (outermost first): ${if (chosen.isEmpty()) "empty" else chosen.joinToString(" -> ")}")
            val check: OrderCheck = PacketBuilder.checkOrder(s, p.chosenLayerIds)
            appendLine("Order verdict (computed by the app, trust it): " + when {
                check.complete -> "correct."
                else -> buildList {
                    if (check.misplaced.isNotEmpty()) add("wrong place at positions ${check.misplaced.map { it + 1 }.sorted().joinToString()}")
                    if (check.foreign.isNotEmpty()) add("layers that do not belong: ${check.foreign.sorted().joinToString { names[p.chosenLayerIds[it]] ?: p.chosenLayerIds[it] }}")
                    if (check.missingCount > 0) add("${check.missingCount} layer(s) still missing")
                }.joinToString("; ") + "."
            })
            if (p.orderLocked) {
                appendLine("Field verdicts (computed by the app):")
                s.layers.forEach { l ->
                    l.fields.forEach { f ->
                        val given = p.answers[PacketBuilder.fieldKey(l.id, f.id)]
                        val state = when { given == null -> "not set"; given == f.correct -> "correct"; else -> "wrong (chose $given)" }
                        appendLine("- ${l.name}.${f.nameRu}: $state")
                    }
                }
            }
            if (hint) {
                appendLine("Give a HINT in 2-4 sentences: say what to reconsider and ask one leading question.")
                appendLine("Never state the correct order of layers or the correct field values, and never list the layers that belong to the packet.")
            } else {
                appendLine("Explain the mistakes in 4-8 sentences: for each wrong item why the right choice is right, using the reference below, then one rule of thumb to remember.")
                appendLine("Reference solution (layers outermost first): ${s.layers.joinToString(" -> ") { it.name }}")
                s.layers.forEach { l -> l.fields.forEach { f -> appendLine("- ${l.name}.${f.nameRu} = ${f.correct}. ${f.whyRu}") } }
            }
            appendLine("""Reply JSON: {"text": "..."}""")
            append(AiLanguage.directive())
        }
    }
}
