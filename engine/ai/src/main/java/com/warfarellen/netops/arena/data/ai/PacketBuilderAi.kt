package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.OrderCheck
import com.warfarellen.netops.arena.model.PacketBuilder
import com.warfarellen.netops.arena.model.PacketScenario
import com.warfarellen.netops.arena.model.PacketScenarioCodec
import com.warfarellen.netops.arena.model.PacketScenarioGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    suspend fun generateScenario(config: AiConfig, request: String, levelTitle: String): Result<PacketScenario> =
        withContext(Dispatchers.Default) { generate(config, request, levelTitle) }

    private suspend fun generate(config: AiConfig, request: String, levelTitle: String): Result<PacketScenario> {
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        repeat(2) {
            val prompt = generationPrompt(request, levelTitle, problems) + (if (problems.isEmpty()) AiErrors.retryNote(failure) else "")
            val raw = client.completeJson(config, AiPrompt.PACKET_TASK_SYSTEM.text(), listOf(SimTurnMessage("user", prompt)), temperature = 0.8)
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
            client.completeJson(config, AiPrompt.PACKET_COACH_SYSTEM.text(), listOf(SimTurnMessage("user", prompt)), temperature = 0.4)
                .parsing { raw -> JSONObject(raw).optString("text").trim().ifBlank { throw AiErrors.empty() } }
        }
    }

    companion object {
        /** Layer ids the app knows facts about; the model must use these ids so code can verify the facts. */
        const val KNOWN_IDS = "eth, vlan, mpls, ip4, ip6, arp, icmp, icmp6, tcp, udp, http, tls, dns, dhcp, ntp, ssh, rtp, vxlan"

        fun generationPrompt(request: String, levelTitle: String, problems: List<String>): String = AiPrompt.PACKET_TASK.text(
            "request" to request, "level" to levelTitle, "known_ids" to KNOWN_IDS, "problems" to problems.joinToString("; ")
        )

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
        fun coachPrompt(s: PacketScenario, p: PacketBuilderProgress, hint: Boolean): String {
            val task = "${s.titleRu}. ${s.taskRu}"
            val spec = s.spec.joinToString("\n") { "- $it" }.ifEmpty { "-" }
            return if (hint) AiPrompt.PACKET_HINT.text("task" to task, "spec" to spec, "attempt" to attempt(s, p))
            else AiPrompt.PACKET_REVIEW.text("task" to task, "spec" to spec, "attempt" to attempt(s, p), "solution" to solution(s))
        }

        private fun attempt(s: PacketScenario, p: PacketBuilderProgress): String = buildList {
            val names = (s.layers + s.distractors).associate { it.id to it.name }
            val chosen = p.chosenLayerIds.map { names[it] ?: it }
            add("The learner's packet (outermost first): ${if (chosen.isEmpty()) "empty" else chosen.joinToString(" -> ")}")
            val check: OrderCheck = PacketBuilder.checkOrder(s, p.chosenLayerIds)
            add("Order verdict (computed by the app, trust it): " + when {
                check.complete -> "correct."
                else -> buildList {
                    if (check.misplaced.isNotEmpty()) add("wrong place at positions ${check.misplaced.map { it + 1 }.sorted().joinToString()}")
                    if (check.foreign.isNotEmpty()) add("layers that do not belong: ${check.foreign.sorted().joinToString { names[p.chosenLayerIds[it]] ?: p.chosenLayerIds[it] }}")
                    if (check.missingCount > 0) add("${check.missingCount} layer(s) still missing")
                }.joinToString("; ") + "."
            })
            if (p.orderLocked) {
                add("Field verdicts (computed by the app):")
                PacketBuilder.cells(s).forEach { c ->
                    val given = PacketBuilder.value(c, p.answers)
                    val verdict = PacketBuilder.verdict(c, p.answers)
                    val name = "- ${c.layer.name}.${c.cell.name}"
                    when {
                        c.cell.field == null -> if (verdict == false) add("$name: changed to $given for no reason, the brief does not ask for it")
                        given == null -> add("$name: not set")
                        verdict == true -> add("$name: correct")
                        c.key !in p.answers -> add("$name: wrong (left at the usual value $given)")
                        else -> add("$name: wrong (chose $given)")
                    }
                }
            }
        }.joinToString("\n")

        private fun solution(s: PacketScenario): String =
            (listOf("Reference solution (layers outermost first): ${s.layers.joinToString(" -> ") { it.name }}") +
                s.layers.flatMap { l -> l.fields.map { f -> "- ${l.name}.${f.nameRu} = ${f.correct}. ${f.whyRu}" } }).joinToString("\n")
    }
}
