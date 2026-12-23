package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.anatomy.AnatomyEmbedSpec
import com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract
import com.warfarellen.netops.arena.engine.topology.TopologyQualityChecker
import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/** Result of an AI architecture review of a topology. */
data class DesignReview(
    val score: Int,
    val verdict: String,
    val criteria: List<Criterion>,
    val risks: List<String>,
    val improvements: List<String>
) {
    data class Criterion(val name: String, val score: Int, val comment: String)
}

data class SimTurnMessage(
    val role: String, // "user" or "model"
    val rawText: String
)

data class SimStepPayload(
    val incidentTitle: String,
    val alertSummary: String,
    val terminalOutput: String,
    val networkEventNote: String,
    val topologyHops: List<TopologyHop>,
    val topologyGraph: TopologyGraph? = null,
    val suggestedCommands: List<String>,
    val incidentResolved: Boolean,
    val postMortemVerdict: String,
    val rawModelText: String
)

class LiveNetworkSimulatorClient internal constructor(
    private val topologyEngine: TopologyEngineContract,
    private val subnetEngine: com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract,
    private val http: LlmHttp
) {

    constructor(
        topologyEngine: TopologyEngineContract = ModularTopologyEngine(),
        subnetEngine: com.warfarellen.netops.arena.engine.subnet.SubnetEngineContract = com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine()
    ) : this(topologyEngine, subnetEngine, LlmHttp())

    /** Optional request fields each endpoint + model has refused, so the next call skips them right away. */
    private val refusedFields = java.util.concurrent.ConcurrentHashMap<String, Set<String>>()

    /** The reasoning setting an endpoint + model really took, by the one that was asked for. */
    private val acceptedReasoning = java.util.concurrent.ConcurrentHashMap<String, ReasoningChoice>()

    /** Endpoints + models whose last answer came with thoughts although thinking was switched off. */
    private val thoughtWhenOff = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    internal companion object {
        /** Keep the opening scenario plus the most recent turns; cost and latency stay bounded. */
        const val MAX_HISTORY_MESSAGES = 16

        fun trimHistory(history: List<SimTurnMessage>): List<SimTurnMessage> {
            if (history.size <= MAX_HISTORY_MESSAGES) return history
            // Keep the opening request AND the first model reply: it carries the incident's fixed "hiddenState".
            return history.take(2) + history.takeLast(MAX_HISTORY_MESSAGES - 2)
        }

        /** True when the engineer actually changed something (config command or canvas edit), in history or now. */
        fun engineerMadeChange(history: List<SimTurnMessage>, current: String): Boolean =
            (history.filter { it.role == "user" }.map { it.rawText } + current).any(EngineerCommandClassifier::isChange)

        /** Fields of a simulator reply that matter for the next turn; diagrams and suggestions are redrawn every time. */
        private val COMPACT_FIELDS = listOf("incidentTitle", "alertSummary", "terminalOutput", "networkEventNote", "topology", "incidentResolved", "hiddenState")
        private const val FIELD_TEMPERATURE = "temperature"
        private const val FIELD_RESPONSE_FORMAT = "response_format"
        private const val FIELD_STREAM = "stream"
        private const val FIELD_MAX_TOKENS = "max_tokens"
        private val OPTIONAL_FIELDS = listOf(FIELD_TEMPERATURE, FIELD_RESPONSE_FORMAT, FIELD_STREAM, FIELD_MAX_TOKENS)
        private const val DEEPSEEK_MAX_TOKENS = 65_536
        private const val ANTHROPIC_HOST = "api.anthropic.com"
        private const val DEEPSEEK_HOST = "api.deepseek.com"
        /** Every region and workspace of Alibaba Model Studio has its own subdomain. */
        private const val QWEN_CLOUD_DOMAIN = ".aliyuncs.com"
        /** Kimi and MiniMax serve one temperature only and refuse any other. */
        private val FIXED_TEMPERATURE_HOSTS = setOf("api.moonshot.ai", "api.moonshot.cn", "api.minimax.io", "api.minimaxi.com")
        private const val ANTHROPIC_VERSION = "2023-06-01"
        /** Thinking tokens count towards this limit, so it leaves room for both the thoughts and a long lesson. */
        private const val ANTHROPIC_MAX_TOKENS = 32_000
        private const val DIAGRAM_NOTE = "\n\n[Engineer edited the diagram"

        /**
         * Shrinks the simulator history before it is sent. The opening reply (it holds hiddenState and the first
         * diagram) and the latest reply stay whole; older replies lose their diagrams, and only the newest
         * diagram edited by the engineer is kept.
         */
        fun compactHistory(history: List<SimTurnMessage>): List<SimTurnMessage> {
            val firstReply = history.indexOfFirst { it.role == "model" }
            val lastReply = history.indexOfLast { it.role == "model" }
            val lastDiagram = history.indexOfLast { it.role == "user" && it.rawText.contains(DIAGRAM_NOTE) }
            return history.mapIndexed { i, msg ->
                when {
                    msg.role == "model" && i != firstReply && i != lastReply -> msg.copy(rawText = compactReply(msg.rawText))
                    msg.role == "user" && i != lastDiagram && msg.rawText.contains(DIAGRAM_NOTE) ->
                        msg.copy(rawText = msg.rawText.substringBefore(DIAGRAM_NOTE) + "$DIAGRAM_NOTE, a newer version follows]")
                    else -> msg
                }
            }
        }

        private fun compactReply(raw: String): String = runCatching {
            val source = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
            JSONObject().apply { COMPACT_FIELDS.forEach { key -> source.opt(key)?.let { put(key, it) } } }.toString()
        }.getOrDefault(raw)

        const val DEFAULT_TEMPERATURE = 0.45
        /** Content generation benefits from more varied sampling than the deterministic simulator. */
        const val CREATIVE_TEMPERATURE = 0.9
        /** Tasks with computed answers (masks, indices, metrics) need a calmer sampling than free-form content. */
        const val TASK_TEMPERATURE = 0.65
        /** Independent solving pass: as deterministic as possible. */
        const val VERIFY_TEMPERATURE = 0.1

        const val TOPOLOGY_SOLUTION_RULE =
            "Also return \"solutionGraph\" next to topologyGraph: the final diagram after the player's correct solution (same schema as topologyGraph). " +
                "The app runs your topologyObjective on it and rejects the task if any check fails, so make sure the objective is really satisfied there."
        /** Parallel answer checks: fast enough without hitting per-minute limits of free keys. */
        const val VERIFY_PARALLELISM = 3
        private const val TOPOLOGY_REPAIRS = 2
    }

    /**
     * Lists models available for the key: Gemini `GET /v1beta/models` (only those supporting
     * generateContent), OpenAI-compatible `GET {base}/models`.
     */
    suspend fun listModels(config: AiConfig): Result<List<String>> = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) return@withContext Result.failure(AiErrors.notConfigured())
        runCatching {
            when (config.provider) {
                AiProvider.GEMINI -> {
                    val base = config.baseUrl.trimEnd('/')
                    val models = mutableListOf<String>()
                    var pageToken: String? = null
                    do {
                        val url = "$base/v1beta/models?pageSize=200" + (pageToken?.let { "&pageToken=$it" } ?: "")
                        val reply = http.execute(
                            Request.Builder().url(url).addHeader("x-goog-api-key", config.apiKey.trim()).get().build()
                        )
                        if (!reply.isSuccessful) throw AiErrors.http("Gemini", reply.code, reply.body)
                        val root = JSONObject(reply.body)
                        val arr = root.optJSONArray("models") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val m = arr.optJSONObject(i) ?: continue
                            val methods = m.optJSONArray("supportedGenerationMethods")
                            val canGenerate = methods == null || (0 until methods.length()).any { methods.optString(it) == "generateContent" }
                            if (canGenerate) models += m.optString("name").removePrefix("models/")
                        }
                        pageToken = root.optString("nextPageToken").takeIf { it.isNotBlank() }
                    } while (pageToken != null && models.size < 1000)
                    models
                }
                AiProvider.OPENAI_COMPATIBLE -> {
                    val rawBase = config.baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions")
                    val reply = http.execute(
                        Request.Builder().url("$rawBase/models")
                            .apply {
                                if (isAnthropic(config)) {
                                    addHeader("x-api-key", config.apiKey.trim())
                                    addHeader("anthropic-version", ANTHROPIC_VERSION)
                                } else {
                                    addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
                                }
                            }.get().build()
                    )
                    if (!reply.isSuccessful) throw AiErrors.http("API", reply.code, reply.body)
                    val arr = JSONObject(reply.body).optJSONArray("data") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id")?.takeIf { id -> id.isNotBlank() } }
                }
            }.filter { it.isNotBlank() }.distinct().sortedWith(compareBy({ !it.contains("pro") && !it.contains("flash") && !it.contains("gpt") }, { it }))
        }
    }

    /**
     * Generic JSON-mode completion used by the assistant agent and content tools.
     * With [onText] the reply is streamed: it gets the raw text so far, on a background thread; the text starts over after a retry.
     */
    suspend fun completeJson(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE,
        onText: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        callLlm(config, systemPrompt, messages, temperature, onText).map { ModelJson.clean(it) }
    }

    /**
     * Creates or rewrites any JSON-serialised content item (Wire Lab protocol, anatomy scenario, …):
     * the model gets the item's schema by example and must return an object of exactly that shape.
     */
    suspend fun <T> transformContentJson(
        config: AiConfig,
        kindDescriptionRu: String,
        templateJson: String,
        instruction: String,
        editExisting: Boolean,
        extraRules: String = "",
        parse: (String) -> Result<T>
    ): Result<T> {
        val system = """
            You are an author of training content for the NetOps Arena trainer for network engineers.
            Object type: $kindDescriptionRu.
            Reply with ONE JSON object of the same structure as the sample: the same keys and value types.
            Write technically precisely (real RFCs, header formats, vendor commands).
            $extraRules
            ${AiLanguage.directive()}
        """.trimIndent()
        val user = buildString {
            appendLine(if (editExisting) "Current object (rework it per the task, keep the id):" else "Structure sample (create a NEW object with a new id and new content):")
            appendLine(templateJson)
            appendLine()
            append("Task: ").append(instruction.ifBlank { if (editExisting) "improve and extend it" else "invent a useful object" })
        }
        if (!config.isConfigured) return Result.failure(AiErrors.notConfigured())
        return withContext(Dispatchers.IO) { askAndParse(config, system, listOf(SimTurnMessage("user", user)), CREATIVE_TEMPERATURE, parse) }
    }

    /** Architect-level review: rubric-based critique of a player's topology against requirements. */
    suspend fun reviewTopologyDesign(
        config: AiConfig,
        graphJson: String,
        requirements: String,
        levelTitle: String
    ): Result<DesignReview> {
        val system = """
            You are a leading network architect reviewing a candidate's diagram at the $levelTitle level.
            Score against the rubric (each criterion 0-5): fault tolerance, scalability, security,
            operational simplicity, fit to the requirements. Be specific: refer to the diagram's nodes and links.
            Reply strictly as JSON:
            {"score": 0-100, "verdict": "1-2 sentences", "criteria": [{"name": "...", "score": 0-5, "comment": "..."}],
             "risks": ["..."], "improvements": ["..."]}
            ${AiLanguage.directive()}
        """.trimIndent()
        val user = "Requirements: ${requirements.ifBlank { "not given - judge the general engineering soundness" }}\n\nDiagram (JSON):\n$graphJson"
        val first = AiStages.retrying(attempts = 2) { previous ->
            completeJson(config, system, listOf(SimTurnMessage("user", user + AiErrors.retryNote(previous)))).parsing { raw ->
                raw.also { require(JSONObject(it).has("score")) { "the review has no \"score\"" } }
            }
        }
        // DEEP: a second, cold pass re-reads the diagram and corrects claims about nodes or links that are not there.
        val checked = if (first.isSuccess && config.depthFor(AiActivity.DESIGN_REVIEW) == AiDepth.DEEP) {
            val revise = user + "\n\nDraft review to verify:\n" + first.getOrThrow() +
                "\n\nCheck every claim of the draft against the diagram: remove or fix anything that mentions a node, link or property that is not in the diagram, " +
                "and fix criteria scores that do not follow from the comments. Reply with the corrected review in the same JSON format."
            completeJson(config, system, listOf(SimTurnMessage("user", revise)), VERIFY_TEMPERATURE)
                .let { if (it.isSuccess && runCatching { JSONObject(it.getOrThrow()).has("score") }.getOrDefault(false)) it else first }
        } else first
        return checked.mapCatching { raw ->
            val o = JSONObject(raw)
            DesignReview(
                score = o.optInt("score").coerceIn(0, 100),
                verdict = o.optString("verdict"),
                criteria = (0 until (o.optJSONArray("criteria")?.length() ?: 0)).mapNotNull { i ->
                    o.optJSONArray("criteria")?.optJSONObject(i)?.let {
                        DesignReview.Criterion(it.optString("name"), it.optInt("score").coerceIn(0, 5), it.optString("comment"))
                    }
                },
                risks = o.optJSONArray("risks").toStringList(),
                improvements = o.optJSONArray("improvements").toStringList()
            )
        }
    }

    private fun JSONArray?.toStringList(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }

    suspend fun testConnection(config: AiConfig): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val sys = "You are a connectivity check endpoint. Reply strictly with: PONG_OK"
        val res = callLlm(
            config = config,
            systemPrompt = sys,
            messages = listOf(SimTurnMessage("user", "PING"))
        )
        res.map { "Connection OK (${config.modelName})" }
    }

    suspend fun startIncidentSimulation(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String
    ): Result<SimStepPayload> = withContext(Dispatchers.IO) {
        val systemPrompt = buildSystemPrompt(difficulty, focusLabel, playerContextSummary)
        val userStartPrompt = """
            Generate a new realistic network incident for the simulation.
            Focus/topic: $focusLabel.
            Difficulty level: ${difficulty.name}.
            Player progress context: $playerContextSummary.

            Build the initial network state as strict JSON without any text outside it:
            {
              "incidentTitle": "INC-XXXX: short title",
              "alertSummary": "2-3 sentences: service complaints and monitoring alerts without revealing the hidden cause",
              "terminalOutput": "initial syslog/monitoring output on the jumpbox",
              "networkEventNote": "nodes available for diagnosis, for example R1, SW1, FW1, SRV1",
              "topology": [
                {"label": "Client", "role": "10.10.1.50", "status": "OK"},
                {"label": "SW-LEAF", "role": "VLAN 20", "status": "OK"},
                {"label": "R1-CORE", "role": "BGP AS65010", "status": "OK"},
                {"label": "Service", "role": "10.90.0.10", "status": "OK"}
              ],
              "topologyGraph": {
                "title": "Lab diagram",
                "nodes": [
                  {"id": "c1", "label": "Client", "role": "10.10.1.50", "type": "CLIENT", "status": "OK", "config": {"managementIp": "10.10.1.50/24", "vlanId": 20, "mtu": 1500, "adminUp": true}},
                  {"id": "sw1", "label": "SW-LEAF", "role": "VLAN 20", "type": "SWITCH", "status": "OK", "config": {"managementIp": "10.10.1.2/24", "vlanId": 20, "stpPriority": 4096, "mtu": 1500, "adminUp": true}},
                  {"id": "r1", "label": "R1-CORE", "role": "AS65010", "type": "ROUTER", "status": "OK", "config": {"managementIp": "10.255.0.1/32", "bgpAsn": 65010, "mtu": 1500, "adminUp": true}},
                  {"id": "s1", "label": "Service", "role": "10.90.0.10", "type": "SERVER", "status": "OK", "config": {"managementIp": "10.90.0.10/24", "mtu": 1500, "adminUp": true}}
                ],
                "links": [
                  {"id": "l1", "from": "c1", "to": "sw1", "label": "1G", "cost": 10, "status": "UP"},
                  {"id": "l2", "from": "sw1", "to": "r1", "label": "10G", "cost": 10, "status": "UP"},
                  {"id": "l3", "from": "r1", "to": "s1", "label": "10G", "cost": 10, "status": "UP"}
                ]
              },
              "suggestedCommands": ["show ip bgp summary", "ping -c 3 10.90.0.10", "mtr -rn 10.90.0.10", "ip route get 10.90.0.10"],
              "hiddenState": {"rootCause": "the true root cause (one or two sentences)", "faultyDevice": "node id/name", "expectedFix": "which change repairs the fault", "falseTrails": ["false trail 1"]},
              "incidentResolved": false,
              "postMortemVerdict": ""
            }
            Fix hiddenState now and never change it until the session ends: it is hidden from the engineer, but the whole simulation that follows rests on it.
            ${AiLanguage.directive()}
        """.trimIndent()

        askAndParse(config, systemPrompt, listOf(SimTurnMessage("user", userStartPrompt))) { raw ->
            JSONObject(raw)
            Result.success(parseSimPayload(raw, fallbackTitle = "Live network: $focusLabel"))
        }
    }

    suspend fun stepSimulation(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        history: List<SimTurnMessage>,
        commandOrAction: String,
        requestFinalPostMortem: Boolean = false
    ): Result<SimStepPayload> = withContext(Dispatchers.IO) {
        val systemPrompt = buildSystemPrompt(difficulty, focusLabel, playerContextSummary)
        val instructionSuffix = if (requestFinalPostMortem) {
            """
            The engineer SUBMITS the ticket and asks for the final review. Submitting is not solving.
            Set incidentResolved: true ONLY if the root cause was actually removed by the engineer's own commands
            in the history above (a configuration or a diagram edit) and the network works now. If there was no fix,
            it is incomplete, or you doubt it - incidentResolved: false.
            Assess all their commands and hypotheses/fixes, reveal the true root cause and say what was done well or wrongly.
            Return strict JSON: {"incidentTitle": "...", "alertSummary": "...", "terminalOutput": "", "networkEventNote": "",
            "topology": [], "suggestedCommands": [], "incidentResolved": false, "postMortemVerdict": "detailed review: root cause, what was right, what was missed, what should have been done"}
            ${AiLanguage.directive()}
            """.trimIndent()
        } else {
            """
            Execute the engineer's command/action on the simulated network: "$commandOrAction".
            Behave like real network equipment (Cisco/FRR/Linux/K8s/WireGuard):
            - For read commands (show, ip, ss, ping, mtr, tcpdump, dig, wg) give plausible technical CLI output with current counters and symptoms.
            - For configuration/fix commands (conf t, ip route, mtu, allowed-ips, networkpolicy, firewall) really change the state of the simulated network! If the cause is removed, set the statuses in topology to OK and set incidentResolved: true; if the change is incomplete or harmful, show a new side effect!
            - Do not hand out the answer until the engineer fixes the problem or submits the ticket.
            Return strict JSON:
            {
              "incidentTitle": "current ticket",
              "alertSummary": "current service status",
              "terminalOutput": "CLI output for the entered command",
              "networkEventNote": "short network reaction / syslog",
              "topology": [{"label": "...", "role": "...", "status": "OK|SUSPECT|FAIL"}],
              "topologyGraph": {"title": "...", "nodes": [{"id": "...", "label": "...", "role": "...", "type": "ROUTER|SWITCH|FIREWALL|SERVER|CLIENT|CLOUD", "status": "OK|SUSPECT|FAIL", "config": {"managementIp": "...", "mtu": 1500, "adminUp": true}}], "links": [{"id": "...", "from": "...", "to": "...", "label": "10G", "cost": 10, "status": "UP|DEGRADED|DOWN|BLOCKED"}]},
              "suggestedCommands": ["3-4 logical next commands"],
              "incidentResolved": false,
              "postMortemVerdict": "fill only if incidentResolved == true"
            }
            """.trimIndent()
        }

        val fullHistory = compactHistory(trimHistory(history)) + SimTurnMessage("user", instructionSuffix)
        askAndParse(config, systemPrompt, fullHistory) { raw ->
            // Bare terminal output is still an answer to a command; broken JSON must not be shown as one.
            if ('{' in raw) JSONObject(raw)
            Result.success(parseSimPayload(raw, fallbackTitle = "Live network"))
        }
            .map { payload ->
                // The model must not declare victory for a network the engineer never touched.
                if (payload.incidentResolved && !requestFinalPostMortem && !engineerMadeChange(history, commandOrAction)) {
                    payload.copy(incidentResolved = false)
                } else payload
            }
            .let { result ->
                // STANDARD and DEEP: an independent judge compares the engineer's changes with the hidden root cause
                // before a "resolved" verdict is accepted (the model that plays the network is too eager to declare victory).
                val payload = result.getOrNull()
                if (payload != null && payload.incidentResolved && config.depthFor(AiActivity.INCIDENT) != AiDepth.FAST) {
                    val fixed = judgeResolution(config, history, commandOrAction, payload)
                    if (fixed == false) Result.success(payload.copy(incidentResolved = false)) else result
                } else result
            }
    }

    /** True/false from the judge, null when it could not decide (then the simulator's own verdict stands). */
    internal suspend fun judgeResolution(
        config: AiConfig,
        history: List<SimTurnMessage>,
        current: String,
        payload: SimStepPayload
    ): Boolean? {
        val hidden = hiddenStateOf(history) ?: return null
        val prompt = IncidentJudge.prompt(hidden, history.filter { it.role == "user" }.map { it.rawText } + current, payload.terminalOutput)
        val raw = callLlm(config, IncidentJudge.SYSTEM, listOf(SimTurnMessage("user", prompt)), temperature = VERIFY_TEMPERATURE).getOrNull() ?: return null
        return IncidentJudge.parse(runCatching { ModelJson.clean(raw) }.getOrDefault(""))
    }

    private fun hiddenStateOf(history: List<SimTurnMessage>): String? {
        val first = history.firstOrNull { it.role == "model" }?.rawText ?: return null
        return runCatching { JSONObject(ModelJson.clean(first)).opt("hiddenState")?.toString() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun generateAiQuizSession(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String,
        count: Int = 4,
        avoidTitles: List<String> = emptyList()
    ): Result<List<ChallengeQuestion>> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val depth = config.depthFor(AiActivity.QUIZ)
        val sys = QuizPrompts.quizSystemPrompt()
        // DEEP: a cheap planning call first, so the set is varied by design and every task has a named trap.
        val plan = if (depth == AiDepth.DEEP && count >= 2) {
            callLlm(
                config, QuizDeepPrompts.DIRECTOR_SYSTEM,
                listOf(SimTurnMessage("user", QuizDeepPrompts.directorPrompt(count, focusLabel, QuizPrompts.levelRubric(difficulty), playerContextSummary, avoidTitles))),
                temperature = DEFAULT_TEMPERATURE
            ).getOrNull()?.let { QuizDeepPrompts.planLines(ModelJson.clean(it)) }.orEmpty().take(count)
        } else emptyList()
        val userPrompt = QuizPrompts.quizUserPrompt(
            count = count,
            difficulty = difficulty,
            focusLabel = focusLabel,
            playerContextSummary = playerContextSummary,
            angle = QuizPrompts.CREATIVE_ANGLES.random(),
            avoidTitles = avoidTitles,
            plan = plan
        )

        askAndParse(config, sys, listOf(SimTurnMessage("user", userPrompt)), TASK_TEMPERATURE) { parseAiQuizQuestions(it, modelLabel = config.modelName) }
            .fold(
                onSuccess = { parsed ->
                    Result.success(parsed).mapCatching { list ->
                        suspend fun check(tasks: List<ChallengeQuestion>): List<ChallengeQuestion> {
                            val checked = if (depth == AiDepth.FAST) tasks else verifyQuestions(config, tasks)
                            return if (depth == AiDepth.DEEP) critiqueQuestions(config, checked, difficulty) else checked
                        }
                        if (difficulty == QuizDifficulty.ADAPTIVE) return@mapCatching check(list)
                        val level = QuizPrompts.levelNumber(difficulty)
                        if (depth == AiDepth.FAST) return@mapCatching list.map { it.copy(difficulty = level) }
                        // Levels first, answers second: tasks that will be replaced do not cost verification requests.
                        val leveled = ensureLevel(config, list, level, count, rounds = if (depth == AiDepth.DEEP) 2 else 1) { missing, note, titles ->
                            val prompt = QuizPrompts.quizUserPrompt(
                                count = missing, difficulty = difficulty, focusLabel = focusLabel,
                                playerContextSummary = playerContextSummary, avoidTitles = titles + avoidTitles
                            ) + "\n" + note
                            callLlm(config, sys, listOf(SimTurnMessage("user", prompt)), temperature = TASK_TEMPERATURE).getOrNull()
                                ?.let { parseAiQuizQuestions(it, modelLabel = config.modelName).getOrNull() }
                                .orEmpty()
                        }
                        // An empty or fully rejected set of the right level falls back to checked tasks with their real, lower or higher level.
                        val exact = runCatching { check(leveled.fitting) }
                            .onFailure { e -> if (e is kotlinx.coroutines.CancellationException || leveled.others.isEmpty()) throw e }
                            .getOrNull().orEmpty()
                        exact.ifEmpty { check(leveled.others) }
                    }
                },
                onFailure = { Result.failure(it) }
            )
    }

    /**
     * Keeps the tasks whose measured level is [level] and asks [regenerate] (missing count, note for the author, titles
     * to avoid) for replacements of the rest. If nothing fits in the end, the tasks are returned with their real level,
     * so a Junior task is never stored as Senior. When the judge is unavailable the requested level is trusted.
     */
    internal suspend fun ensureLevel(
        config: AiConfig,
        questions: List<ChallengeQuestion>,
        level: Int,
        count: Int,
        rounds: Int,
        regenerate: suspend (Int, String, List<String>) -> List<ChallengeQuestion>
    ): LeveledTasks {
        val good = mutableListOf<ChallengeQuestion>()
        val offLevel = mutableListOf<Pair<ChallengeQuestion, LevelJudge.Verdict>>()
        suspend fun sort(tasks: List<ChallengeQuestion>) {
            val verdicts = judgeLevels(config, tasks.map(LevelJudge::item))
            tasks.forEachIndexed { i, q ->
                val v = verdicts[i]
                if (v == null || (v.level == level && !v.duplicate)) good += q.copy(difficulty = level) else offLevel += q.copy(difficulty = v.level) to v
            }
        }
        sort(questions)
        var round = 0
        while (good.size < count && offLevel.isNotEmpty() && round < rounds) {
            round++
            val note = LevelJudge.replacementNote(level, offLevel.map { (q, v) -> q.title to v })
            val fresh = regenerate(count - good.size, note, (good + offLevel.map { it.first }).map { it.title })
            if (fresh.isEmpty()) break
            sort(fresh)
        }
        return LeveledTasks(good.take(count), offLevel.filterNot { it.second.duplicate }.map { it.first }.take(count))
    }

    /** One request for the whole set; an empty map when the judge failed twice. */
    internal suspend fun judgeLevels(config: AiConfig, items: List<LevelJudge.Item>): Map<Int, LevelJudge.Verdict> {
        if (items.isEmpty()) return emptyMap()
        // Repeated once: without a verdict an easy task would be stored under the requested level.
        repeat(2) {
            val raw = callLlm(config, LevelJudge.SYSTEM, listOf(SimTurnMessage("user", LevelJudge.prompt(items))), temperature = VERIFY_TEMPERATURE)
            val verdicts = LevelJudge.parse(raw.getOrNull().orEmpty(), items.size)
            if (verdicts.isNotEmpty()) return verdicts
        }
        return emptyMap()
    }

    /**
     * Second pass: an independent solver answers each checkable task WITHOUT seeing the key (exact answers,
     * step order, pairs, faulty hop). A task whose independent solution disagrees is dropped (the key is probably wrong).
     * If the verifier itself fails (network, parse), the task is kept, so verification never blocks generation.
     * Throws only when every task was rejected.
     */
    internal suspend fun verifyQuestions(config: AiConfig, questions: List<ChallengeQuestion>): List<ChallengeQuestion> {
        val gate = Semaphore(VERIFY_PARALLELISM)
        val accepted = coroutineScope {
            questions.map { q -> async { gate.withPermit { isAnswerConfirmed(config, q) } } }.awaitAll()
        }
        val kept = questions.filterIndexed { i, _ -> accepted[i] }
        if (kept.isEmpty() && questions.isNotEmpty()) {
            throw AiException(AiErrorKind.REJECTED, "Answer verification rejected every task (the independent solution did not match).")
        }
        return kept
    }

    private suspend fun isAnswerConfirmed(config: AiConfig, q: ChallengeQuestion): Boolean {
        // Engine-computed answers (SUBNET_CALC) are exact by construction; the model must not second-guess them.
        if (!QuizSolver.canSolve(q)) return true
        // Rights are shown shuffled so that "same order as the left side" is not a free guess.
        val rightsOrder = q.matchPairs.indices.shuffled()
        val raw = callLlm(config, QuizSolver.SYSTEM, listOf(SimTurnMessage("user", QuizSolver.userPrompt(q, rightsOrder))), temperature = VERIFY_TEMPERATURE)
            .getOrNull() ?: return true
        val json = runCatching { ModelJson.clean(raw) }.getOrNull() ?: return true
        return QuizSolver.agrees(q, json, rightsOrder)
    }

    /** DEEP: a critic drops tasks that leak the answer or are ambiguous; if it would drop everything, nothing is dropped. */
    internal suspend fun critiqueQuestions(config: AiConfig, questions: List<ChallengeQuestion>, difficulty: QuizDifficulty): List<ChallengeQuestion> {
        val gate = Semaphore(VERIFY_PARALLELISM)
        val level = if (difficulty == QuizDifficulty.ADAPTIVE) null else QuizPrompts.levelNumber(difficulty)
        val ok = coroutineScope {
            questions.map { q ->
                async {
                    gate.withPermit {
                        val raw = callLlm(config, QuizDeepPrompts.CRITIC_SYSTEM, listOf(SimTurnMessage("user", QuizDeepPrompts.criticPrompt(q, level))), temperature = VERIFY_TEMPERATURE).getOrNull()
                        raw == null || QuizDeepPrompts.criticAccepts(runCatching { ModelJson.clean(raw) }.getOrDefault(""))
                    }
                }
            }.awaitAll()
        }
        return questions.filterIndexed { i, _ -> ok[i] }.ifEmpty { questions }
    }

    suspend fun generateTopologyChallenge(
        config: AiConfig,
        requirementsPrompt: String,
        difficulty: QuizDifficulty,
        buildFromScratch: Boolean = true,
        categoryIdHint: String = "ROUTING_L3",
        topicIdHint: String = "top_ecmp_clos"
    ): Result<ChallengeQuestion> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val cleanPrompt = requirementsPrompt.trim().ifBlank {
            "Build a fault-tolerant enterprise network with a DMZ firewall and route redundancy"
        }
        val sys = QuizPrompts.topologyBuildSystemPrompt()

        val diffBadge = when (difficulty) {
            QuizDifficulty.L1_NOC -> "L1 (basic NOC)"
            QuizDifficulty.L2_MIDDLE -> "L2 (Middle NetOps)"
            QuizDifficulty.L3_SENIOR -> "L3 (Senior Architect)"
            QuizDifficulty.ADAPTIVE -> "L2-L3 (practical engineering)"
        }
        val topologyLevelRules = when (difficulty) {
            QuizDifficulty.L1_NOC -> "Junior: 3-5 nodes, 1-2 requirements in topologyObjective (connectivity plus at most one more), the hintRu hint is mandatory."
            QuizDifficulty.L2_MIDDLE -> "Middle: 5-8 nodes, 2-4 requirements (connectivity + isolation or N+1 redundancy)."
            QuizDifficulty.L3_SENIOR -> "Senior: 7-12 nodes, 4-6 requirements (N+1, metric budget, mandatory transit through the firewall, device configuration parameters), hintRu empty."
            QuizDifficulty.ADAPTIVE -> ""
        }
        val userPrompt = topologyEngine.buildTopologyChallengePromptTemplate(
            requirementsPrompt = cleanPrompt,
            buildFromScratch = buildFromScratch,
            difficultyBadge = diffBadge
        ) + (if (topologyLevelRules.isNotBlank()) "\nScale for the level: $topologyLevelRules The checks in the sample are only examples: remove those this level does not need (null, false, empty list, minLinkDisjointPaths 1) and add the ones it does. Never combine forbidCycles with minLinkDisjointPaths above 1: they exclude each other. minLinkDisjointPaths 2 means that no single link may be the only way: in the solution the source, the target and every shared hop, the firewall included, need at least two active links (for example two firewalls, each linked to the server)." else "") + "\n" + AiLanguage.directive()

        val depth = config.depthFor(AiActivity.TOPOLOGY)
        val checkSolution = depth != AiDepth.FAST
        val fullPrompt = if (checkSolution) userPrompt + "\n" + TOPOLOGY_SOLUTION_RULE else userPrompt
        val parse = { raw: String ->
            parseAiTopologyChallenge(
                raw = raw,
                modelLabel = config.modelName,
                buildFromScratch = buildFromScratch,
                categoryIdHint = categoryIdHint,
                topicIdHint = topicIdHint
            )
        }

        askAndParse(config, sys, listOf(SimTurnMessage("user", fullPrompt)), CREATIVE_TEMPERATURE) { raw -> parse(raw).map { raw } }
            .fold(
                onSuccess = { raw ->
                    val requested = if (difficulty == QuizDifficulty.ADAPTIVE) null else QuizPrompts.levelNumber(difficulty)
                    // The stored level comes from the objective, not from the label the model echoes back.
                    fun leveled(r: Result<ChallengeQuestion>) = r.map { q ->
                        val o = q.topologyObjective
                        if (o == null || requested == null) q else q.copy(difficulty = TopologyLevel.actual(o, requested))
                    }
                    var answer = raw
                    var best: Result<ChallengeQuestion>? = null
                    var problems = emptyList<String>()
                    for (attempt in 0..TOPOLOGY_REPAIRS) {
                        val task = leveled(parse(answer))
                        if (!checkSolution) return@fold task
                        val q = task.getOrNull()
                        if (q == null) {
                            if (attempt == 0) return@fold task
                            break
                        }
                        // The engine, not the model, decides whether the task can be solved: the model's own solution must pass the objective.
                        problems = solvabilityProblems(answer, q).orEmpty()
                        val levelProblem = q.topologyObjective?.let { o -> requested?.let { TopologyLevel.problem(o, it) } }
                        if (problems.isEmpty()) {
                            if (levelProblem == null) return@fold task
                            best = task // Solvable, only of another level: kept with its real level if no repair succeeds.
                        }
                        if (attempt == TOPOLOGY_REPAIRS) break
                        val repairPrompt = fullPrompt + "\n\nYour previous answer was:\n" + answer.take(12000) +
                            (if (problems.isEmpty()) "" else "\n\nThe app checked your solutionGraph against your topologyObjective and these checks FAIL: " + problems.joinToString("; ") + ".") +
                            (levelProblem?.let { "\n\nWrong level: $it. Change the objective, the scenario and the diagram accordingly." } ?: "") +
                            "\n\nReturn the corrected full JSON so that the solutionGraph satisfies EVERY check."
                        answer = callLlm(config, sys, listOf(SimTurnMessage("user", repairPrompt)), temperature = DEFAULT_TEMPERATURE).getOrNull() ?: break
                    }
                    best ?: Result.failure(AiException(AiErrorKind.REJECTED, "The generated topology task could not be solved by the engine: ${problems.joinToString("; ")}. Try again."))
                },
                onFailure = { Result.failure(it) }
            )
    }

    /** Failed objective checks of the model's own solution; null when the reply carries no solution (nothing to verify). */
    internal fun solvabilityProblems(raw: String, q: ChallengeQuestion): List<String>? {
        val objective = q.topologyObjective ?: return null
        val solutionObj = runCatching { JSONObject(ModelJson.clean(raw)) }.getOrNull()
            ?.let { root -> (root.optJSONArray("questions")?.optJSONObject(0) ?: root).optJSONObject("solutionGraph") }
            ?: return null
        val solution = runCatching { topologyEngine.parseGraphObject(solutionObj, fallbackTitle = q.title) }.getOrNull() ?: return null
        return topologyEngine.evaluateObjective(solution, objective).failedChecks
    }

    fun parseAiTopologyChallenge(
        raw: String,
        modelLabel: String,
        buildFromScratch: Boolean = true,
        categoryIdHint: String = "ROUTING_L3",
        topicIdHint: String = "top_ecmp_clos"
    ): Result<ChallengeQuestion> {
        return try {
            val cleaned = ModelJson.clean(raw)
            val root = JSONObject(cleaned)
            val item = root.optJSONArray("questions")?.optJSONObject(0) ?: root

            val title = item.optString("title").trim().ifBlank { "Network topology design" }
            val scenario = item.optString("scenario").trim().ifBlank {
                "Build and configure the network topology according to the architectural requirements."
            }
            val domain = runCatching {
                NetworkDomain.valueOf(item.optString("domain", categoryIdHint).uppercase(Locale.US))
            }.getOrDefault(NetworkDomain.ROUTING_L3)

            val diffInt = when (item.optString("difficulty", "2").uppercase(Locale.US)) {
                "1", "L1", "EASY", "LOW" -> 1
                "3", "L3", "HARD", "HIGH", "SENIOR" -> 3
                else -> item.optInt("difficulty", 2).coerceIn(1, 3)
            }

            val graphObj = item.optJSONObject("topologyGraph")
                ?: return Result.failure(IllegalStateException("The AI did not return a topologyGraph block"))
            var graph = topologyEngine.autoLayout(topologyEngine.parseGraphObject(graphObj, fallbackTitle = title))
            if (graph.nodes.size < 2) {
                return Result.failure(IllegalStateException("The task topology must contain at least 2 anchor nodes"))
            }

            val rawObjective = topologyEngine.parseObjectiveObject(item.optJSONObject("topologyObjective"))
                ?: TopologyObjective(
                    sourceNodeId = graph.nodes.first().id,
                    targetNodeId = graph.nodes.last().id,
                    allowAddNode = buildFromScratch,
                    allowDeleteNode = buildFromScratch,
                    allowAddLink = true,
                    allowToggleLink = true,
                    allowDeleteLink = true,
                    allowEditNodeConfig = true
                )

            val nodeIds = graph.nodes.map { it.id }.toSet()
            val resolvedSrc = rawObjective.sourceNodeId?.takeIf { it in nodeIds } ?: graph.nodes.first().id
            val resolvedDst = rawObjective.targetNodeId?.takeIf { it in nodeIds && it != resolvedSrc }
                ?: graph.nodes.lastOrNull { it.id != resolvedSrc }?.id
                ?: graph.nodes.last().id

            val sanitizedReqPairs = rawObjective.requiredReachablePairs
                .filter { (a, b) -> a in nodeIds && b in nodeIds && a != b }
            val sanitizedForbPairs = rawObjective.forbiddenReachablePairs
                .filter { (a, b) -> a in nodeIds && b in nodeIds && a != b }
            val sanitizedForbLinks = rawObjective.forbiddenActiveLinks
                .filter { (a, b) -> a in nodeIds && b in nodeIds && a != b }
            val sanitizedHop = rawObjective.requiredIntermediateNodeId?.takeIf { hop ->
                hop.startsWith("TYPE:", ignoreCase = true) || hop in nodeIds
            }
            val sanitizedConfigs = rawObjective.requiredNodeConfigs.filter { cfg ->
                cfg.nodeId.startsWith("ANY:", ignoreCase = true) ||
                    cfg.nodeId.startsWith("ALL:", ignoreCase = true) ||
                    cfg.nodeId in nodeIds
            }

            var objective = rawObjective.copy(
                sourceNodeId = resolvedSrc,
                targetNodeId = resolvedDst,
                requiredReachablePairs = sanitizedReqPairs,
                forbiddenReachablePairs = sanitizedForbPairs,
                forbiddenActiveLinks = sanitizedForbLinks,
                // Two independent paths always form a cycle, so both checks together can never pass: redundancy wins.
                forbidCycles = rawObjective.forbidCycles && rawObjective.minLinkDisjointPaths <= 1,
                requiredIntermediateNodeId = sanitizedHop,
                requiredNodeConfigs = sanitizedConfigs,
                allowAddNode = buildFromScratch || rawObjective.allowAddNode || rawObjective.minNodeCountByType.isNotEmpty(),
                allowDeleteNode = buildFromScratch || rawObjective.allowDeleteNode || rawObjective.minNodeCountByType.isNotEmpty(),
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true
            )

            if (buildFromScratch && objective.minNodeCountByType.isEmpty()) {
                objective = objective.copy(
                    minNodeCountByType = mapOf(TopologyNodeType.ROUTER to 1)
                )
            }

            // Guarantee the generated puzzle is NOT already solved out of the box
            val initialEval = topologyEngine.evaluateObjective(graph, objective)
            if (initialEval.passed) {
                graph = if (objective.allowAddNode && graph.links.isNotEmpty()) {
                    graph.copy(links = emptyList())
                } else if (graph.links.isNotEmpty()) {
                    val lastIdx = graph.links.lastIndex
                    graph.copy(
                        links = graph.links.mapIndexed { idx, link ->
                            if (idx == lastIdx) link.copy(status = TopologyLinkStatus.DOWN) else link
                        }
                    )
                } else {
                    graph
                }
            }

            val stamp = java.util.UUID.randomUUID().toString().take(8)
            val question = ChallengeQuestion(
                id = "gen_ai_topo_$stamp",
                domain = domain,
                categoryId = categoryIdHint.ifBlank { domain.name },
                topicId = topicIdHint.ifBlank { "ai_dynamic" },
                modeTag = GameMode.TOPOLOGY_LAB,
                difficulty = diffInt,
                challengeType = ChallengeType.TOPOLOGY_BUILD,
                title = title,
                scenario = scenario,
                topologyGraph = graph,
                topologyObjective = objective,
                postMortem = item.optString("postMortem").trim()
                    .ifBlank { "Check that all architectural invariants of the topology and node configurations hold." },
                standardRef = item.optString("standardRef").trim()
                    .ifBlank { "AI Topology Architect ($modelLabel)" },
                sourceLabel = "AI ($modelLabel)"
            )
            Result.success(question)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to parse the AI topology task: ${e.message}"))
        }
    }

    fun parseAiQuizQuestions(raw: String, modelLabel: String): Result<List<ChallengeQuestion>> {
        return try {
            val cleaned = ModelJson.clean(raw)
            val root = JSONObject(cleaned)
            val arr = root.optJSONArray("questions") ?: JSONArray()
            val stamp = java.util.UUID.randomUUID().toString().take(8)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    val scenario = obj.optString("scenario").trim()
                    if (title.isBlank() || scenario.isBlank()) continue

                    val domain = runCatching {
                        NetworkDomain.valueOf(obj.optString("domain", "ROUTING_L3").uppercase(Locale.US))
                    }.getOrDefault(NetworkDomain.ROUTING_L3)

                    val rawType = obj.optString("challengeType", "EXACT_INPUT").uppercase(Locale.US)
                    val cli = obj.optString("cliOutput").takeIf { it.isNotBlank() && it != "null" }
                    val postMortem = obj.optString("postMortem").ifBlank { "Check the CLI output and the RFC." }
                    val stdRef = obj.optString("standardRef").ifBlank { "AI Quiz ($modelLabel)" }
                    val diff = obj.optInt("difficulty", 2).coerceIn(1, 3)

                    when (rawType) {
                        "TOPOLOGY_BUILD" -> {
                            parseAiTopologyChallenge(
                                raw = obj.toString(),
                                modelLabel = modelLabel,
                                buildFromScratch = obj.optJSONObject("topologyObjective")?.optBoolean("allowAddNode", false) ?: false,
                                categoryIdHint = domain.name,
                                topicIdHint = "ai_dynamic"
                            ).getOrNull()?.let { topoQ ->
                                add(topoQ.copy(id = "gen_ai_topo_${i}_$stamp"))
                            }
                        }
                        "TOPOLOGY_FAULT_TAP" -> {
                            val hopsArr = obj.optJSONArray("topologyHops")
                            val hops = buildList {
                                if (hopsArr != null) {
                                    for (h in 0 until hopsArr.length()) {
                                        val hObj = hopsArr.optJSONObject(h) ?: continue
                                        val label = hObj.optString("label").trim()
                                        if (label.isBlank()) continue
                                        val status = when (hObj.optString("status", "OK").uppercase(Locale.US)) {
                                            "FAIL" -> HopStatus.FAIL
                                            "SUSPECT" -> HopStatus.SUSPECT
                                            else -> HopStatus.OK
                                        }
                                        add(TopologyHop(label, hObj.optString("role").trim(), status))
                                    }
                                }
                            }
                            val faultIdx = obj.optInt("faultHopIndex", -1)
                            if (hops.size >= 3 && faultIdx in hops.indices) {
                                add(
                                    ChallengeQuestion(
                                        id = "gen_ai_tap_${i}_$stamp",
                                        domain = domain,
                                        topicId = "ai_dynamic",
                                        modeTag = GameMode.AI_QUIZ,
                                        difficulty = diff,
                                        challengeType = ChallengeType.TOPOLOGY_FAULT_TAP,
                                        title = title,
                                        scenario = scenario,
                                        cliOutput = cli,
                                        topologyHops = hops,
                                        faultHopIndex = faultIdx,
                                        postMortem = postMortem,
                                        standardRef = stdRef,
                                        sourceLabel = "AI ($modelLabel)"
                                    )
                                )
                            }
                        }
                        "SUBNET_CALC" -> {
                            // The model only picks the inputs; the answer is computed by the app's subnet engine.
                            SubnetCalcTask.build(obj, subnetEngine)?.let { calc ->
                                add(
                                    ChallengeQuestion(
                                        id = "gen_ai_calc_${i}_$stamp",
                                        domain = domain,
                                        topicId = "ai_dynamic",
                                        modeTag = GameMode.AI_QUIZ,
                                        difficulty = diff,
                                        challengeType = ChallengeType.EXACT_INPUT,
                                        title = title,
                                        scenario = scenario,
                                        cliOutput = cli,
                                        expectedAnswers = calc.answers,
                                        inputHint = calc.hint,
                                        postMortem = postMortem,
                                        standardRef = stdRef,
                                        sourceLabel = "AI ($modelLabel)"
                                    )
                                )
                            }
                        }
                        "MATCH_PAIRS" -> {
                            val pairsArr = obj.optJSONArray("pairs") ?: obj.optJSONArray("matchPairs")
                            val pairs = buildList {
                                if (pairsArr != null) {
                                    for (p in 0 until pairsArr.length()) {
                                        val pObj = pairsArr.optJSONObject(p) ?: continue
                                        val l = pObj.optString("left").trim()
                                        val r = pObj.optString("right").trim()
                                        if (l.isNotBlank() && r.isNotBlank()) add(l to r)
                                    }
                                }
                            }
                            if (areValidPairs(pairs)) {
                                add(
                                    ChallengeQuestion(
                                        id = "gen_ai_mp_${i}_$stamp",
                                        domain = domain,
                                        topicId = "ai_dynamic",
                                        modeTag = GameMode.AI_QUIZ,
                                        difficulty = diff,
                                        challengeType = ChallengeType.MATCH_PAIRS,
                                        title = title,
                                        scenario = scenario,
                                        cliOutput = cli,
                                        matchPairs = pairs,
                                        postMortem = postMortem,
                                        standardRef = stdRef,
                                        sourceLabel = "AI ($modelLabel)"
                                    )
                                )
                            }
                        }
                        "ORDERED_SEQUENCE" -> {
                            val optsArr = obj.optJSONArray("options")
                            val orderArr = obj.optJSONArray("correctOrderIndices")
                            val opts = buildList {
                                if (optsArr != null) {
                                    for (k in 0 until optsArr.length()) {
                                        val v = optsArr.optString(k).trim()
                                        if (v.isNotBlank()) add(v)
                                    }
                                }
                            }
                            val order = buildList {
                                if (orderArr != null) {
                                    for (k in 0 until orderArr.length()) add(orderArr.optInt(k))
                                }
                            }
                            if (isValidSequence(opts, order)) {
                                add(
                                    ChallengeQuestion(
                                        id = "gen_ai_ord_${i}_$stamp",
                                        domain = domain,
                                        topicId = "ai_dynamic",
                                        modeTag = GameMode.AI_QUIZ,
                                        difficulty = diff,
                                        challengeType = ChallengeType.ORDERED_SEQUENCE,
                                        title = title,
                                        scenario = scenario,
                                        cliOutput = cli,
                                        options = opts,
                                        correctOrderIndices = order,
                                        postMortem = postMortem,
                                        standardRef = stdRef,
                                        sourceLabel = "AI ($modelLabel)"
                                    )
                                )
                            }
                        }
                        else -> {
                            val expArr = obj.optJSONArray("expectedAnswers")
                            val expected = buildList {
                                if (expArr != null) {
                                    for (k in 0 until expArr.length()) {
                                        val v = expArr.optString(k).trim()
                                        if (v.isNotBlank()) add(v)
                                    }
                                }
                            }
                            if (expected.isNotEmpty()) {
                                add(
                                    ChallengeQuestion(
                                        id = "gen_ai_inp_${i}_$stamp",
                                        domain = domain,
                                        topicId = "ai_dynamic",
                                        modeTag = GameMode.AI_QUIZ,
                                        difficulty = diff,
                                        challengeType = ChallengeType.EXACT_INPUT,
                                        title = title,
                                        scenario = scenario,
                                        cliOutput = cli,
                                        expectedAnswers = expected,
                                        inputHint = obj.optString("inputHint", "Enter the exact answer"),
                                        postMortem = postMortem,
                                        standardRef = stdRef,
                                        sourceLabel = "AI ($modelLabel)"
                                    )
                                )
                            }
                        }
                    }
                }
            }
            if (parsed.isEmpty()) {
                Result.failure(IllegalStateException("The AI returned no valid tasks. Try again or switch the model"))
            } else {
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Failed to parse the AI quiz: ${e.message}"))
        }
    }

    /**
     * One lesson of a course: a long-form text by [LessonWriter] plus tasks and a diagram. The tasks only need the plan
     * of the lesson, so they are made while its sections are being written.
     */
    suspend fun generateCurriculumPack(
        config: AiConfig,
        topicPrompt: String,
        targetCategoryId: String,
        targetCategoryTitle: String,
        createNewCategory: Boolean,
        tier: Int,
        courseContext: String = "",
        onProgress: (LessonWriter.Progress) -> Unit = {},
        onDraft: (LiveLesson) -> Unit = {}
    ): Result<ImportedCurriculumPackDto> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        try {
            coroutineScope {
                val writer = LessonWriter(this@LiveNetworkSimulatorClient)
                val level = com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(
                    when (tier.coerceIn(1, 3)) { 1 -> QuizDifficulty.L1_NOC; 2 -> QuizDifficulty.L2_MIDDLE; else -> QuizDifficulty.L3_SENIOR }
                ).lessonRubric
                onProgress(LessonWriter.Progress(0, 4, LessonWriter.Stage.PLAN))
                val plan = writer.plan(config, writer.planPrompt(topicPrompt, "", level, "", courseContext, sectionCount = "5-7"), topicPrompt, onDraft)
                val tasks = async {
                    // Small models now and then return broken JSON.
                    AiStages.retrying(attempts = 2) { previous ->
                        generateModuleTasks(config, topicPrompt, targetCategoryId, targetCategoryTitle, createNewCategory, tier, courseContext, plan, AiErrors.retryNote(previous))
                    }
                }
                val (sections, sources) = writer.writeBody(config, config.depthFor(AiActivity.CURRICULUM), plan, level, onProgress, onDraft, extraSteps = 1)
                if (!tasks.isCompleted) onProgress(LessonWriter.Progress(sections.size + 2, sections.size + 3, LessonWriter.Stage.TASKS))
                // A written lesson is worth keeping even when its tasks failed: they can be generated on the topic page.
                val pack = tasks.await().getOrElse { packWithoutTasks(config, plan, targetCategoryId, tier) }
                Result.success(
                    pack.copy(
                        article = CurriculumArticleDto(
                            id = "man_${pack.topic.id}",
                            categoryId = pack.topic.categoryId,
                            topicId = pack.topic.id,
                            sectionName = ManualSection.THEORY_NETWORK.name,
                            title = plan.title,
                            summary = plan.intro.ifBlank { pack.topic.descriptionRu },
                            cliSnippet = plan.diagnostics,
                            keyPointsJson = JSONArray(plan.keyPoints).toString(),
                            sourcesJson = JSONArray(sources).toString(),
                            anatomyEmbedJson = pack.article?.anatomyEmbedJson.orEmpty(),
                            sourceLabel = pack.topic.sourceLabel,
                            sectionsJson = com.warfarellen.netops.arena.model.LessonSectionsCodec.encode(sections)
                        )
                    )
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun packWithoutTasks(config: AiConfig, plan: LessonWriter.Plan, categoryId: String, tier: Int) = ImportedCurriculumPackDto(
        category = null,
        topic = CurriculumTopicDto(
            id = "top_ai_${java.util.UUID.randomUUID().toString().take(8)}",
            categoryId = categoryId,
            tier = tier.coerceIn(1, 3),
            titleRu = plan.title,
            shortLabel = plan.title.take(14).trim(),
            descriptionRu = plan.intro,
            sourceLabel = "AI (${config.modelName})"
        ),
        questions = emptyList()
    )

    private suspend fun generateModuleTasks(
        config: AiConfig,
        topicPrompt: String,
        targetCategoryId: String,
        targetCategoryTitle: String,
        createNewCategory: Boolean,
        tier: Int,
        courseContext: String,
        lesson: LessonWriter.Plan,
        retryNote: String
    ): Result<ImportedCurriculumPackDto> {
        val tierPolicy = com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(
            when (tier.coerceIn(1, 3)) { 1 -> QuizDifficulty.L1_NOC; 2 -> QuizDifficulty.L2_MIDDLE; else -> QuizDifficulty.L3_SENIOR }
        )
        val sys = """
            You are a Principal Network Architect and author of demanding technical trainers for network engineers.
            Create deep, practical protocol cases (including packet headers, bit fields, flags, hex/tcpdump, RFCs, FRR/Cisco/Linux/eBPF).
            You are free to choose the angle, vendor, artefacts and presentation; the constraints are technical only: code grades the tasks, so only EXACT_INPUT, MATCH_PAIRS, ORDERED_SEQUENCE and TOPOLOGY_FAULT_TAP are allowed (multiple choice A/B/C/D is not graded), and the reply must be one JSON object without text around it.
            ${AiLanguage.directive()}
        """.trimIndent()

        val catInstruction = if (createNewCategory) {
            "Create a NEW category in the \"category\" block with a Latin id (for example \"CAT_${CurriculumTransfer.slugify(topicPrompt).uppercase()}\"), a titleRu in the output language, a shortCode (up to 10 characters) and a subtitleRu."
        } else {
            "Use the existing category categoryId = \"$targetCategoryId\" ($targetCategoryTitle). Omit the \"category\" block in the JSON or set it to null."
        }

        val userPrompt = """
            Write the tasks for a learning module of Tier $tier (1 = Junior, 2 = Middle, 3 = Senior) on the topic: "$topicPrompt".
            The lesson text is written separately. Its outline, the tasks must test this material:
            ${lesson.outline.joinToString("; ") { (title, goal) -> "$title ($goal)" }}
            Key facts of the lesson: ${lesson.keyPoints.joinToString("; ").take(2000)}
            Level of the questions (mandatory; set "difficulty" to ${tier.coerceIn(1, 3)}): ${tierPolicy.taskRubric.replace('\n', ' ')}
            $catInstruction
            Include a step-by-step diagram of the processes inside a switch/router "anatomyEmbed" (use strictly the componentIds from the catalog: ${AnatomyJsonCodec.buildPromptComponentCatalog()}).
            Write 4 to 8 deep questions for the module. Choose the task types yourself from EXACT_INPUT, MATCH_PAIRS and ORDERED_SEQUENCE, and the sizes (number of pairs, steps, accepted answers) are up to you. Only two conditions are mandatory: the questions must test understanding (not rote constants), and at least one of them must be a diagnostic analysis of a real artefact (CLI, tcpdump, hex, log).
            The EXACT_INPUT answer must not appear in the statement; expectedAnswers lists every reasonable spelling of one answer.
            $courseContext

            JSON format:
            ${CurriculumTransfer.buildExternalAiPromptTemplate(topicPrompt, targetCategoryId, withArticle = false)}
        """.trimIndent()

        return callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt + retryNote)), temperature = CREATIVE_TEMPERATURE)
            .fold(
                onSuccess = { raw ->
                    val parse = { text: String ->
                        CurriculumTransfer.parseCurriculumPackJson(
                            rawText = ModelJson.clean(text),
                            fallbackCategoryId = targetCategoryId,
                            sourceLabel = "AI (${config.modelName})"
                        )
                    }
                    val first = Result.success(raw).parsing { parse(it).getOrThrow() }
                    val pack = first.getOrNull()
                    if (pack == null || config.depthFor(AiActivity.CURRICULUM) != AiDepth.DEEP) return@fold first
                    // DEEP: a cold reviewer pass over the whole module (answer keys, leaks in the statements).
                    val reviewPrompt = "Review this learning module as a strict technical editor. Fix wrong facts (commands, timers, RFC numbers, header fields), " +
                        "wrong answer keys, and statements that give the answer away. Do not remove questions and do not change the JSON schema. " +
                        "Reply with the full corrected JSON only.\n\n" + raw.take(24000)
                    val reviewed = callLlm(config, sys, listOf(SimTurnMessage("user", reviewPrompt)), temperature = VERIFY_TEMPERATURE).getOrNull()
                        ?.let(parse)?.getOrNull()
                    // Accepted only if nothing was lost.
                    if (reviewed != null && reviewed.questions.size >= pack.questions.size) Result.success(reviewed) else first
                },
                onFailure = { Result.failure(it) }
            ).map { pack ->
                if (config.depthFor(AiActivity.CURRICULUM) == AiDepth.FAST) return@map pack
                // A module keeps all its questions, each with its measured level.
                val verdicts = judgeLevels(config, pack.questions.map { q ->
                    LevelJudge.Item(q.challengeTypeName, q.title, q.scenario, q.cliOutput.orEmpty(),
                        listOf(q.expectedAnswersJson, q.optionsJson, q.correctOrderCsv, q.topologyJson).filter { it.isNotBlank() && it != "[]" }.joinToString(" "))
                })
                pack.copy(questions = pack.questions.mapIndexed { i, q -> verdicts[i]?.let { q.copy(difficulty = it.level) } ?: q })
            }
    }

    /** Checks a generated category as a whole (repeats, contradictions, order) and fixes what it finds. */
    suspend fun reviewCategory(
        config: AiConfig,
        categoryTitle: String,
        packs: List<ImportedCurriculumPackDto>,
        onStep: (CategoryReviewStep) -> Unit = {}
    ): CategoryReviewResult = CategoryReviewer { system, user, temperature ->
        completeJson(config, system, listOf(SimTurnMessage("user", user)), temperature)
    }.review(categoryTitle, packs, config.depthFor(AiActivity.CURRICULUM), onStep)

    suspend fun generateCategorySyllabus(
        config: AiConfig,
        categoryPrompt: String,
        lessonCount: Int
    ): Result<CategorySyllabus> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val sys = """
            You are a Principal Network Architect who designs course syllabi for network engineers.
            Reply with one JSON object and no text around it.
            ${AiLanguage.directive()}
        """.trimIndent()
        val n = lessonCount.coerceIn(3, 10)
        val userPrompt = """
            Design a course category on the subject: "$categoryPrompt".
            Plan exactly $n lessons in a logical learning order: start from fundamentals and move to troubleshooting and design (tier 1 = basics, 2 = working knowledge, 3 = advanced). Each lesson must be one narrow, self-contained topic; lessons must not overlap.
            JSON format (human-readable values in the output language, ids in Latin):
            {
              "category": {"id": "CAT_SHORT_LATIN", "titleRu": "Category title", "shortCode": "up to 10 chars", "subtitleRu": "Key technologies of the category"},
              "lessons": [{"title": "Lesson topic", "tier": 1, "focus": "One sentence: what the lesson covers and which failures or artefacts it practises"}]
            }
        """.trimIndent()
        askAndParse(config, sys, listOf(SimTurnMessage("user", userPrompt)), CREATIVE_TEMPERATURE) {
            CurriculumTransfer.parseCategorySyllabus(it, categoryPrompt, maxLessons = n)
        }
    }

    suspend fun generateAnatomyEmbedForArticle(
        config: AiConfig,
        articleTitle: String,
        articleSummary: String,
        preferredType: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2,
        customInstruction: String = ""
    ): Result<AnatomyEmbedSpec> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val sys = """
            You are a Hardware ASIC & Control-Plane Architect.
            Create accurate interactive diagrams of packet processing inside network devices (ASIC data plane, TCAM/CAM, CoPP, control-plane CPU) to embed in a technical reference.
            Use ONLY real componentIds from the following block catalog:
            ${AnatomyJsonCodec.buildPromptComponentCatalog()}
            Always return a STRICTLY valid JSON object with no text outside it.
            ${AiLanguage.directive()}
        """.trimIndent()

        val extraNote = if (customInstruction.isNotBlank()) "Additional requirement: $customInstruction." else ""
        val userPrompt = """
            Make an interactive "anatomy of processes inside a switch/device" diagram for a reference article:
            Title: "$articleTitle"
            Context: "$articleSummary"
            Preferred architecture: ${preferredType.name} (or pick SWITCH_L2 / ROUTER_L3 / MULTILAYER_SWITCH to fit the topic).
            $extraNote
            Make 4-6 sequential steps (steps), 1-2 hardware tables (hardwareTables) and 1 check question (checkTargetComponentId).
            Return strict JSON of this format:
            {
              "architectureType": "${preferredType.name}",
              "customTitleRu": "Short diagram title for the article",
              "scenario": {
                "titleRu": "Process name",
                "subtitleRu": "Short technical summary",
                "outcome": "FAST_PATH|CPU_PUNT|FLOOD|DROP",
                "steps": [
                  {
                    "componentId": "sw_phy_in",
                    "actionTitleRu": "Step title",
                    "detailRu": "Detailed technical action on the chip/CPU",
                    "packetBadge": "RX/HIT/DROP",
                    "l2HeaderSummary": "L2 state",
                    "l3HeaderSummary": "L3/Control state",
                    "pathKind": "FAST_PATH|CPU_PUNT|FLOOD|DROP",
                    "stepLatencyNs": 90
                  }
                ],
                "hardwareTables": [
                  {
                    "tableTitleRu": "Hardware table",
                    "columns": ["Col1", "Col2", "Col3"],
                    "rows": [{"cells": ["Val1", "Val2", "Val3"], "isHighlighted": true, "isAlert": false}]
                  }
                ],
                "checkQuestionRu": "Tap the diagram block that...",
                "checkTargetComponentId": "sw_cam",
                "checkExplanationRu": "Engineering explanation of the block's role"
              }
            }
        """.trimIndent()

        askAndParse(config, sys, listOf(SimTurnMessage("user", userPrompt))) {
            AnatomyJsonCodec.parseAnatomyEmbedJson(it, fallbackType = preferredType)
        }
    }

    suspend fun generateOrEditSingleQuestion(
        config: AiConfig,
        instructionPrompt: String,
        existingQuestion: ChallengeQuestion?,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String,
        preferredType: ChallengeType,
        difficulty: Int
    ): Result<ChallengeQuestion> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        if (preferredType == ChallengeType.TOPOLOGY_BUILD) {
            val diffEnum = when (difficulty.coerceIn(1, 3)) {
                1 -> QuizDifficulty.L1_NOC
                3 -> QuizDifficulty.L3_SENIOR
                else -> QuizDifficulty.L2_MIDDLE
            }
            val combinedPrompt = buildString {
                append(instructionPrompt.ifBlank { "Build a fault-tolerant topology per the requirements (${domain.name})" })
                existingQuestion?.let { q ->
                    append(". Context of the current task: \"${q.title}\" - ${q.scenario}")
                }
            }
            val topologyConfig = config.forActivity(AiActivity.TOPOLOGY)
            return@withContext generateTopologyChallenge(
                config = topologyConfig,
                requirementsPrompt = combinedPrompt,
                difficulty = diffEnum,
                buildFromScratch = true,
                categoryIdHint = categoryId,
                topicIdHint = topicId
            ).map { q ->
                q.copy(
                    id = existingQuestion?.id ?: q.id,
                    domain = domain,
                    categoryId = categoryId,
                    topicId = topicId,
                    difficulty = difficulty.coerceIn(1, 3),
                    isCustom = existingQuestion?.isCustom ?: true,
                    isOverridden = existingQuestion?.let { !it.isCustom } ?: false,
                    sourceLabel = "AI (${topologyConfig.modelName})"
                )
            }
        }

        val effectiveType = preferredType
        val sys = QuizPrompts.singleQuestionSystemPrompt()

        val existingBlock = existingQuestion?.let { q ->
            """
            CURRENT TASK TO REWORK:
            - id: ${q.id}
            - type: ${q.challengeType.name}
            - difficulty: L${q.difficulty}
            - title: ${q.title}
            - scenario: ${q.scenario}
            - cliOutput: ${q.cliOutput.orEmpty()}
            - answer/data: ${
                when (q.challengeType) {
                    ChallengeType.EXACT_INPUT -> q.expectedAnswers.joinToString(" | ")
                    ChallengeType.MATCH_PAIRS -> q.matchPairs.joinToString("; ") { "${it.first} -> ${it.second}" }
                    ChallengeType.ORDERED_SEQUENCE -> q.options.joinToString(" -> ")
                    ChallengeType.TOPOLOGY_FAULT_TAP ->
                        q.topologyHops.mapIndexed { i, h -> "$i:${h.label}(${h.status})" }.joinToString(", ") +
                            "; faultHopIndex=${q.faultHopIndex}"
                    else -> q.inputHint
                }
            }
            - postMortem: ${q.postMortem}
            """.trimIndent()
        } ?: "CREATE A NEW TASK FROM SCRATCH."

        val userPrompt = """
            $existingBlock

            Editor's request: "$instructionPrompt"
            Parameters:
            - domain: ${domain.name}
            - challengeType: ${effectiveType.name}
            - difficulty: ${difficulty.coerceIn(1, 3)}
            Level rules (mandatory):
            ${com.warfarellen.netops.arena.model.LevelPolicy.of(when (difficulty.coerceIn(1, 3)) { 1 -> com.warfarellen.netops.arena.model.EngineerLevel.JUNIOR; 2 -> com.warfarellen.netops.arena.model.EngineerLevel.MIDDLE; else -> com.warfarellen.netops.arena.model.EngineerLevel.SENIOR }).taskRubric}
            Return exactly 1 task as JSON {"questions": [ ... ]}.
            ${AiLanguage.directive()}
        """.trimIndent()

        askAndParse(config, sys, listOf(SimTurnMessage("user", userPrompt)), CREATIVE_TEMPERATURE) { raw ->
            parseAiQuizQuestions(raw, modelLabel = config.modelName).mapCatching { list ->
                list.firstOrNull { it.challengeType == effectiveType }
                    ?: error("a ${list.first().challengeType.name} task instead of ${effectiveType.name}")
            }
        }.mapCatching { q ->
            if (config.depthFor(AiActivity.QUIZ) != AiDepth.FAST) verifyQuestions(config, listOf(q))
            q.copy(
                id = existingQuestion?.id ?: q.id,
                domain = domain,
                categoryId = categoryId,
                topicId = topicId,
                modeTag = existingQuestion?.modeTag ?: GameMode.HARDCORE_LAB,
                difficulty = difficulty.coerceIn(1, 3),
                isCustom = existingQuestion?.isCustom ?: true,
                isOverridden = existingQuestion?.let { !it.isCustom } ?: false,
                sourceLabel = "AI (${config.modelName})"
            )
        }
    }

    suspend fun generateTopologyGraph(
        config: AiConfig,
        architecturePrompt: String
    ): Result<TopologyGraph> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val sys = """
            You are a Principal Network Architect designing 2D network topologies (Clos, BGP, DMZ, Campus L2/L3, WireGuard, Kubernetes/VXLAN, multi-site WAN) with device parameters (config: managementIp, vlanId, stpPriority, mtu, ospfArea, bgpAsn, firewallPolicy, adminUp, customSettings) and interface names on both ends of every link.
            Your diagram must match the description exactly: every device, segment, link and redundancy requirement mentioned is present, and the diagram is connected and realistic, not a primitive chain.
            Always return a STRICTLY valid JSON object with nodes and links, no text outside it.
        """.trimIndent()
        val userPrompt = topologyEngine.buildTopologyDrawPromptTemplate(architecturePrompt)
        val checker = TopologyQualityChecker()
        val parse = { raw: String ->
            topologyEngine.fromJson(raw, fallbackTitle = architecturePrompt.take(36))
        }

        val first = AiStages.retrying(attempts = 2) { previous ->
            callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt + AiErrors.retryNote(previous))), temperature = 0.7).map { ModelJson.clean(it) }
        }
        val firstRaw = first.getOrElse { return@withContext Result.failure(it) }
        val firstGraph = parse(firstRaw)
        val firstIssues = firstGraph.getOrNull()?.let { checker.check(it, architecturePrompt).issues }
            ?: listOf("The reply could not be parsed as topology JSON: ${firstGraph.exceptionOrNull()?.message.orEmpty()}")
        if (firstIssues.isEmpty()) return@withContext firstGraph

        // One repair round: show the model exactly what is wrong with its own answer.
        val feedback = buildString {
            appendLine("Your previous version does not match the request. Problems found:")
            firstIssues.forEach { appendLine("• $it") }
            appendLine()
            appendLine("Fix them and return the COMPLETE new JSON (not just the changes) in the same format.")
        }
        val retry = callLlm(
            config, sys,
            listOf(
                SimTurnMessage("user", userPrompt),
                SimTurnMessage("model", firstRaw),
                SimTurnMessage("user", feedback)
            ),
            temperature = 0.7
        )
        val retryGraph = retry.getOrNull()?.let { parse(ModelJson.clean(it)) }
        val retryIssues = retryGraph?.getOrNull()?.let { checker.check(it, architecturePrompt).issues }
        when {
            retryGraph == null || retryGraph.isFailure -> Result.success(firstGraph).parsing { it.getOrThrow() }
            firstGraph.isFailure -> retryGraph
            (retryIssues?.size ?: Int.MAX_VALUE) <= firstIssues.size -> retryGraph
            else -> firstGraph
        }
    }

    suspend fun generateOrEditManualArticle(
        config: AiConfig,
        instructionPrompt: String,
        existingArticle: ManualArticle?,
        targetSection: ManualSection,
        domain: NetworkDomain,
        categoryId: String,
        includeAnatomyEmbed: Boolean = true
    ): Result<ManualArticle> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val catalog = AnatomyJsonCodec.buildPromptComponentCatalog()
        val sys = """
            You are a Principal Network Architect & Technical Author.
            Write deep, accurate articles on computer-network theory (L1-L7, RFCs, headers, timers, algorithms) and on the internals of network devices (ASIC, CAM/TCAM, MMU, FIB/RIB, CoPP, Conntrack, NGFW/LB).
            Return a STRICTLY valid JSON object with no text outside it.
            ${AiLanguage.directive()}
        """.trimIndent()

        val existingBlock = existingArticle?.let { art ->
            """
            EDIT MODE FOR AN EXISTING ARTICLE:
            - section: ${art.section.name}
            - title: ${art.title}
            - summary: ${art.summary}
            - cliSnippet: ${art.cliSnippet}
            - keyPoints: ${art.keyPoints.joinToString(" | ")}
            - sources: ${art.sources.joinToString(" | ")}
            """.trimIndent()
        } ?: "CREATE A NEW ARTICLE FROM SCRATCH."

        val anatomyInstruction = if (includeAnatomyEmbed) {
            """
            Additionally generate an "anatomyEmbed" object (an internal hardware diagram of SWITCH_L2, ROUTER_L3 or MULTILAYER_SWITCH with packet processing over 3-5 steps and hardwareTables).
            Allowed ASIC/CPU blocks:
            $catalog
            """.trimIndent()
        } else {
            """The "anatomyEmbed" field may be omitted (null)."""
        }

        val userPrompt = """
            $existingBlock

            Engineer's request: "$instructionPrompt"
            Target section: ${targetSection.name} (${targetSection.titleRu})
            Domain: ${domain.name} (${domain.titleRu})
            $anatomyInstruction

            Return JSON of this format:
            {
              "section": "${targetSection.name}",
              "title": "Clear engineering title",
              "summary": "Detailed, coherent explanation of the theory/architecture (4-8 sentences: mechanics, differences, bottlenecks, RFC/IEEE context).",
              "cliSnippet": "# Diagnostic CLI commands / encapsulation diagram / tcpdump filters",
              "keyPoints": ["Point 1", "Point 2", "Point 3", "Point 4"],
              "sources": ["RFC XXXX — ...", "IEEE / Vendor Architecture Doc"],
              "anatomyEmbed": { ... }
            }
        """.trimIndent()

        askAndParse(config, sys, listOf(SimTurnMessage("user", userPrompt))) { raw ->
            try {
                val clean = CurriculumTransfer.extractJsonObject(raw)
                val root = JSONObject(clean)
                val title = root.optString("title").trim()
                    .ifBlank { existingArticle?.title ?: instructionPrompt.take(48) }
                val summary = root.optString("summary").trim()
                    .ifBlank { existingArticle?.summary ?: error("the article has no \"summary\"") }
                val cliSnippet = root.optString("cliSnippet").trim()
                    .ifBlank { existingArticle?.cliSnippet ?: "# show / iproute2 / tcpdump" }

                val keyPointsArr = root.optJSONArray("keyPoints")
                val keyPoints = buildList {
                    if (keyPointsArr != null) {
                        for (i in 0 until keyPointsArr.length()) {
                            val s = keyPointsArr.optString(i).trim()
                            if (s.isNotBlank()) add(s)
                        }
                    }
                }.ifEmpty { existingArticle?.keyPoints ?: listOf(summary) }

                val sourcesArr = root.optJSONArray("sources")
                val sources = buildList {
                    if (sourcesArr != null) {
                        for (i in 0 until sourcesArr.length()) {
                            val s = sourcesArr.optString(i).trim()
                            if (s.isNotBlank()) add(s)
                        }
                    }
                }.ifEmpty { existingArticle?.sources ?: listOf("IETF RFC Datatracker (datatracker.ietf.org)") }

                val section = ManualSection.entries.firstOrNull {
                    it.name.equals(root.optString("section").trim(), ignoreCase = true)
                } ?: targetSection

                val rawEmbed = root.optJSONObject("anatomyEmbed")
                val embedJson = if (includeAnatomyEmbed && rawEmbed != null) {
                    val fallbackArch = if (section == ManualSection.THEORY_DEVICE) {
                        DeviceArchitectureType.ROUTER_L3
                    } else {
                        DeviceArchitectureType.SWITCH_L2
                    }
                    AnatomyJsonCodec.parseAnatomyEmbedJson(rawEmbed.toString(), fallbackType = fallbackArch)
                        .getOrNull()?.let { AnatomyJsonCodec.toJson(it) }
                        ?: existingArticle?.anatomyEmbedJson.orEmpty()
                } else {
                    existingArticle?.anatomyEmbedJson.orEmpty()
                }

                val generatedId = existingArticle?.id ?: buildString {
                    append(
                        when (section) {
                            ManualSection.THEORY_NETWORK -> "th_net_ai_"
                            ManualSection.THEORY_DEVICE -> "th_dev_ai_"
                            ManualSection.GUIDE -> "man_ai_"
                        }
                    )
                    append(CurriculumTransfer.slugify(title))
                    append("_")
                    append(java.util.UUID.randomUUID().toString().take(8))
                }

                Result.success(
                    ManualArticle(
                        id = generatedId,
                        domain = domain,
                        categoryId = categoryId,
                        topicId = existingArticle?.topicId,
                        section = section,
                        title = title,
                        summary = summary,
                        cliSnippet = cliSnippet,
                        keyPoints = keyPoints,
                        sources = sources,
                        anatomyScenarioId = existingArticle?.anatomyScenarioId,
                        anatomyEmbedJson = embedJson,
                        isCustom = existingArticle?.isCustom ?: true,
                        isOverridden = existingArticle?.let { !it.isCustom } ?: false,
                        sourceLabel = "AI (${config.modelName})"
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    private fun buildSystemPrompt(
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String
    ): String = """
        You are a simulator of a real production network ("Live network", NOC Lab) for a network engineer.
        Your job is to model the behaviour of real network devices (Linux iproute2/netfilter, Cisco IOS/NX-OS, FRR/BGP/OSPF, VXLAN/EVPN, Cilium eBPF, WireGuard, DNS/QUIC) and to answer with realistic terminal output (technical CLI, always in English).
        Respect the level: ${difficulty.name} and the player profile ($playerContextSummary). Focus: $focusLabel.
        ${QuizPrompts.levelRubric(difficulty)?.let { "Level rules for the incident and the CLI output:\n$it" } ?: ""}
        ${if (difficulty == QuizDifficulty.L3_SENIOR) "Senior: in suggestedCommands do not hint at the path to the cause - give only general inspection commands." else ""}
        Your first reply in the history contains hiddenState (the hidden root cause). It is immutable: do not invent another cause and do not "fix" the network yourself; the state changes only through the engineer's commands, and show/ping/log output must stay consistent with hiddenState and with the fixes already made.
        Always reply with a valid JSON object and no extra text before or after it.
        ${AiLanguage.directive()}
        The status field in topology may only be: "OK", "SUSPECT" or "FAIL".
    """.trimIndent()

    private suspend fun callLlm(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE,
        onText: ((String) -> Unit)? = null
    ): Result<String> {
        val reply = when (config.provider) {
            AiProvider.GEMINI -> callGemini(config, systemPrompt, messages, temperature, onText)
            // Anthropic's OpenAI-compatible endpoint ignores the effort level, so Claude is called through its own API.
            AiProvider.OPENAI_COMPATIBLE ->
                if (isAnthropic(config)) callAnthropic(config, systemPrompt, messages, onText)
                else callOpenAiCompatible(config, systemPrompt, messages, temperature, onText)
        }
        return reply.fold(
            onSuccess = { Result.success(it) },
            onFailure = { e ->
                Result.failure(
                    when (e) {
                        is kotlinx.coroutines.CancellationException -> e
                        // The envelope of the provider itself could not be read, or the address is not a URL.
                        is org.json.JSONException, is IllegalArgumentException ->
                            AiException(AiErrorKind.WRONG_ADDRESS, "The server did not answer like an AI API: ${e.message.orEmpty().take(180)}", e)
                        else -> AiErrors.of(e)
                    }
                )
            }
        )
    }

    /**
     * Asks for a JSON object and reads it with [parse]. A reply that cannot be used is asked for once more, and the model
     * is told what was wrong with the first one.
     */
    private suspend fun <T> askAndParse(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE,
        parse: (String) -> Result<T>
    ): Result<T> = AiStages.retrying(attempts = 2) { previous ->
        val last = messages.last()
        val asked = messages.dropLast(1) + last.copy(rawText = last.rawText + AiErrors.retryNote(previous))
        callLlm(config, systemPrompt, asked, temperature).parsing { parse(ModelJson.clean(it)).getOrThrow() }
    }

    private fun hostOf(config: AiConfig): String = config.baseUrl.trim().toHttpUrlOrNull()?.host.orEmpty()

    private fun isAnthropic(config: AiConfig): Boolean = hostOf(config) == ANTHROPIC_HOST

    private fun reasoningKey(config: AiConfig, asked: ReasoningChoice) =
        "${config.baseUrl.trim()}|${config.modelName.trim()}|$asked"

    /** The setting the last successful request really used: it differs from the wish if the provider refused it. */
    fun reasoningInUse(config: AiConfig): ReasoningChoice {
        val asked = config.reasoningSupport.fit(config.reasoning)
        return acceptedReasoning[reasoningKey(config, asked)] ?: asked
    }

    /** True if thinking is switched off for the model, but its last answer still reported thoughts. */
    fun ignoresThinkingOff(config: AiConfig): Boolean =
        reasoningKey(config, ReasoningChoice.Off) in thoughtWhenOff

    /** Servers report thoughts as a token count, as text next to the answer, or both. */
    private fun hasThoughts(root: JSONObject): Boolean {
        val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val tokens = root.optJSONObject("usage")?.optJSONObject("completion_tokens_details")?.optInt("reasoning_tokens") ?: 0
        return tokens > 0 || listOf("reasoning_content", "reasoning").any { message?.opt(it).let { v -> v is String && v.isNotBlank() } } ||
            message?.optJSONArray("content")?.let { parts -> (0 until parts.length()).any { parts.optJSONObject(it)?.optString("type") == "thinking" } } == true
    }

    /**
     * Sends a request with the player's reasoning setting. If the provider refuses the setting, milder ones are
     * tried down to "nothing sent", and the accepted one is remembered: a setting must never break the AI features.
     */
    private suspend fun withReasoning(
        config: AiConfig,
        send: suspend (choice: ReasoningChoice, patient: Boolean) -> LlmHttp.Reply
    ): LlmHttp.Reply {
        val support = config.reasoningSupport
        suspend fun attempt(choice: ReasoningChoice) = send(
            choice,
            if (choice is ReasoningChoice.Level) choice.effort >= ReasoningEffort.HIGH
            else choice == ReasoningChoice.ModelDefault && support.thinksLongByDefault
        )

        val asked = support.fit(config.reasoning)
        var choice = reasoningInUse(config)
        var reply = attempt(choice)
        while ((reply.code == 400 || reply.code == 422) && choice != ReasoningChoice.ModelDefault && refusesReasoning(reply.body)) {
            choice = choice.afterRefusal()
            reply = attempt(choice)
            if (reply.isSuccessful) acceptedReasoning[reasoningKey(config, asked)] = choice
        }
        return reply
    }

    private fun refusesReasoning(body: String): Boolean =
        listOf("reasoning", "thinking", "effort").any { body.contains(it, ignoreCase = true) }

    /** Gemini `thinkingConfig`: a level for Gemini 3 and later, a token budget for 2.5. */
    private fun geminiThinking(support: ReasoningSupport, choice: ReasoningChoice): JSONObject? = when (choice) {
        ReasoningChoice.ModelDefault -> null
        ReasoningChoice.Off ->
            if (support.usesBudget) JSONObject().put("thinkingBudget", 0) else JSONObject().put("thinkingLevel", "minimal")
        is ReasoningChoice.Level ->
            if (support.usesBudget) JSONObject().put("thinkingBudget", budgetFor(choice.effort))
            else JSONObject().put("thinkingLevel", choice.effort.name.lowercase())
    }

    private fun budgetFor(effort: ReasoningEffort): Int = when (effort) {
        ReasoningEffort.LOW -> 2_048
        ReasoningEffort.MEDIUM -> 8_192
        else -> 16_384
    }

    /** Claude Messages API. Sampling parameters are left out: current Claude models refuse them. */
    private suspend fun callAnthropic(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        onText: ((String) -> Unit)? = null
    ): Result<String> {
        return try {
            val stream = onText?.let { StreamText(StreamText.Format.ANTHROPIC, it) }
            val support = config.reasoningSupport
            val msgArray = JSONArray()
            messages.forEach { msg ->
                msgArray.put(JSONObject().put("role", if (msg.role == "model") "assistant" else "user").put("content", msg.rawText))
            }
            val reply = withReasoning(config) { choice, patient ->
                val payload = JSONObject()
                    .put("model", config.modelName.trim())
                    .put("max_tokens", ANTHROPIC_MAX_TOKENS)
                    .put("system", systemPrompt)
                    .put("messages", msgArray)
                if (stream != null) payload.put("stream", true)
                when (choice) {
                    ReasoningChoice.ModelDefault -> Unit
                    ReasoningChoice.Off -> {
                        // Claude Sonnet 5.5 has its own name for "thinking off".
                        val isSonnet55 = config.modelName.trim().startsWith("claude-sonnet-5-5")
                        payload.put("thinking", JSONObject().put("type", if (isSonnet55) "between_tools" else "disabled"))
                    }
                    is ReasoningChoice.Level ->
                        if (support.usesBudget) {
                            payload.put("thinking", JSONObject().put("type", "enabled").put("budget_tokens", budgetFor(choice.effort)))
                        } else {
                            payload.put("thinking", JSONObject().put("type", "adaptive"))
                            payload.put("output_config", JSONObject().put("effort", choice.effort.name.lowercase()))
                        }
                }
                val request = Request.Builder()
                    .url("https://$ANTHROPIC_HOST/v1/messages")
                    .addHeader("x-api-key", config.apiKey.trim())
                    .addHeader("anthropic-version", ANTHROPIC_VERSION)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                    .build()
                http.execute(request, patient, stream)
            }
            if (!reply.isSuccessful) {
                return Result.failure(AiErrors.http("Claude", reply.code, reply.body))
            }
            if (stream?.received == true) stream.result() else extractClaudeText(reply.body)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Joined text blocks of a Messages API reply; thinking blocks are skipped. */
    private fun extractClaudeText(body: String): Result<String> = runCatching {
        val root = JSONObject(body)
        val reason = root.optString("stop_reason")
        AiErrors.finish(reason)?.let { throw it }
        val content = root.optJSONArray("content") ?: JSONArray()
        val text = (0 until content.length()).mapNotNull { content.optJSONObject(it) }
            .filter { it.optString("type") == "text" }
            .joinToString("") { it.optString("text") }
        if (text.isBlank()) throw AiErrors.empty(reason)
        text
    }

    private suspend fun callGemini(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE,
        onText: ((String) -> Unit)? = null
    ): Result<String> {
        return try {
            val base = config.baseUrl.trimEnd('/')
            val stream = onText?.let { StreamText(StreamText.Format.GEMINI, it) }
            val method = if (stream != null) "streamGenerateContent?alt=sse" else "generateContent"
            val url = "$base/v1beta/models/${config.modelName.trim()}:$method"

            val contentsArray = JSONArray()
            messages.forEach { msg ->
                val partObj = JSONObject().put("text", msg.rawText)
                val role = if (msg.role == "model") "model" else "user"
                contentsArray.put(
                    JSONObject()
                        .put("role", role)
                        .put("parts", JSONArray().put(partObj))
                )
            }

            fun payload(choice: ReasoningChoice) = JSONObject()
                .put(
                    "systemInstruction",
                    JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                )
                .put("contents", contentsArray)
                .put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", temperature)
                        .put("responseMimeType", "application/json")
                        .putOpt("thinkingConfig", geminiThinking(config.reasoningSupport, choice))
                )

            val reply = withReasoning(config) { choice, patient ->
                val request = Request.Builder()
                    .url(url)
                    .addHeader("x-goog-api-key", config.apiKey.trim())
                    .post(payload(choice).toString().toRequestBody(jsonMediaType))
                    .build()
                http.execute(request, patient, stream)
            }
            if (!reply.isSuccessful) {
                return Result.failure(AiErrors.http("Gemini", reply.code, reply.body))
            }
            if (stream?.received == true) stream.result() else extractGeminiText(reply.body)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun callOpenAiCompatible(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE,
        onText: ((String) -> Unit)? = null
    ): Result<String> {
        return try {
            val rawBase = config.baseUrl.trim().trimEnd('/')
            val url = if (rawBase.endsWith("/chat/completions")) rawBase else "$rawBase/chat/completions"

            val stream = onText?.let { StreamText(StreamText.Format.OPENAI, it) }

            val msgArray = JSONArray()
            msgArray.put(JSONObject().put("role", "system").put("content", systemPrompt))
            messages.forEach { msg ->
                val role = if (msg.role == "model") "assistant" else "user"
                msgArray.put(JSONObject().put("role", role).put("content", msg.rawText))
            }

            val resolvedModel = config.modelName.trim().ifBlank { "gpt-4o-mini" }
            val wantsJson = systemPrompt.contains("json", ignoreCase = true) || messages.any { it.rawText.contains("json", ignoreCase = true) }

            // OpenRouter has its own field for the effort level, DeepSeek and Qwen a separate on/off switch; everyone else follows OpenAI.
            val isOpenRouter = hostOf(config) == "openrouter.ai"
            val isDeepSeek = hostOf(config) == DEEPSEEK_HOST
            val isQwenCloud = hostOf(config).endsWith(QWEN_CLOUD_DOMAIN)
            val offName = if (config.reasoningSupport.offIsMinimal) "minimal" else "none"

            suspend fun send(skip: Set<String>, choice: ReasoningChoice, patient: Boolean): LlmHttp.Reply {
                val payload = JSONObject()
                    .put("model", resolvedModel)
                    .put("messages", msgArray)
                val streams = stream != null && FIELD_STREAM !in skip
                if (streams) payload.put(FIELD_STREAM, true)
                if (FIELD_TEMPERATURE !in skip) payload.put(FIELD_TEMPERATURE, temperature)
                if (wantsJson && FIELD_RESPONSE_FORMAT !in skip) {
                    payload.put(FIELD_RESPONSE_FORMAT, JSONObject().put("type", "json_object"))
                }
                // Without thinking DeepSeek stops at 8K tokens by default, which cuts long lessons and task sets off.
                if (isDeepSeek && choice == ReasoningChoice.Off && FIELD_MAX_TOKENS !in skip) payload.put(FIELD_MAX_TOKENS, DEEPSEEK_MAX_TOKENS)
                val effort = when (choice) {
                    ReasoningChoice.ModelDefault -> null
                    ReasoningChoice.Off -> offName
                    is ReasoningChoice.Level -> choice.effort.name.lowercase()
                }
                if (isDeepSeek && choice != ReasoningChoice.ModelDefault) {
                    val isOff = choice == ReasoningChoice.Off
                    payload.put("thinking", JSONObject().put("type", if (isOff) "disabled" else "enabled"))
                    if (!isOff) payload.put("reasoning_effort", effort)
                } else if (isQwenCloud && choice == ReasoningChoice.Off) {
                    payload.put("enable_thinking", false)
                } else if (effort != null) {
                    if (isOpenRouter) payload.put("reasoning", JSONObject().put("effort", effort))
                    else payload.put("reasoning_effort", effort)
                }
                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(payload.toString().toRequestBody(jsonMediaType))
                if (config.apiKey.isNotBlank()) {
                    reqBuilder.addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
                }
                return http.execute(reqBuilder.build(), patient, stream.takeIf { streams })
            }

            // Reasoning models refuse a custom temperature and some servers do not know JSON mode:
            // drop exactly the field the error names and remember it.
            val endpoint = "$url|$resolvedModel"
            var skip = refusedFields[endpoint] ?: if (hostOf(config) in FIXED_TEMPERATURE_HOSTS) setOf(FIELD_TEMPERATURE) else emptySet()
            val reply = withReasoning(config) { choice, patient ->
                var answer = send(skip, choice, patient)
                while (answer.code == 400 || answer.code == 422) {
                    val refused = OPTIONAL_FIELDS.filter { it !in skip && answer.body.contains(it) && (it != FIELD_STREAM || stream != null) && (it != FIELD_MAX_TOKENS || isDeepSeek) }
                    if (refused.isEmpty()) break
                    skip = skip + refused
                    answer = send(skip, choice, patient)
                    if (answer.isSuccessful) refusedFields[endpoint] = skip
                }
                answer
            }
            if (!reply.isSuccessful) {
                return Result.failure(AiErrors.http("API", reply.code, reply.body))
            }
            if (stream?.received == true) return stream.result()
            val root = JSONObject(reply.body)
            if (!config.reasoning.enabled) {
                val key = reasoningKey(config, ReasoningChoice.Off)
                if (hasThoughts(root)) thoughtWhenOff.add(key) else thoughtWhenOff.remove(key)
            }
            val choice = root.optJSONArray("choices")?.optJSONObject(0)
            val reason = choice?.optString("finish_reason")
            // OpenRouter reports a failure of the model behind it inside a successful reply.
            (AiErrors.inBody("API", root) ?: AiErrors.finish(reason))?.let { return Result.failure(it) }
            val text = openAiText(choice?.optJSONObject("message")?.opt("content"))
            if (text.isBlank()) Result.failure(AiErrors.empty(reason)) else Result.success(text)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Text of a Gemini generateContent reply. Thinking models may put thought parts or bare
     * thought signatures before the answer, so all non-thought text parts are joined instead of
     * reading only the first part. An empty answer reports why (finish reason / block reason).
     */
    fun extractGeminiText(body: String): Result<String> = runCatching {
        val root = JSONObject(body)
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
        val parts = candidate?.optJSONObject("content")?.optJSONArray("parts")
        val text = buildString {
            if (parts != null) for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                append(part.optString("text"))
            }
        }
        if (text.isBlank()) {
            val reason = candidate?.optString("finishReason")?.takeIf { it.isNotBlank() }
                ?: root.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotBlank() }
            throw AiErrors.finish(reason) ?: AiErrors.empty(reason)
        }
        AiErrors.finish(candidate?.optString("finishReason"))?.let { throw it }
        text
    }

    fun parseSimPayload(raw: String, fallbackTitle: String): SimStepPayload {
        val jsonStr = ModelJson.clean(raw)
        return try {
            val obj = JSONObject(jsonStr)
            val hopsArr = obj.optJSONArray("topology")
            val hops = buildList {
                if (hopsArr != null) {
                    for (i in 0 until hopsArr.length()) {
                        val h = hopsArr.optJSONObject(i) ?: continue
                        val statusStr = h.optString("status", "OK").uppercase()
                        val status = when (statusStr) {
                            "FAIL" -> HopStatus.FAIL
                            "SUSPECT" -> HopStatus.SUSPECT
                            else -> HopStatus.OK
                        }
                        add(
                            TopologyHop(
                                label = h.optString("label", "Node-${i + 1}"),
                                role = h.optString("role", ""),
                                status = status
                            )
                        )
                    }
                }
            }
            val graphObj = obj.optJSONObject("topologyGraph")
            val parsedGraph = graphObj?.let {
                val g = topologyEngine.parseGraphObject(it, fallbackTitle = fallbackTitle)
                if (g.nodes.isNotEmpty()) topologyEngine.autoLayout(g) else null
            }
            val cmdArr = obj.optJSONArray("suggestedCommands")
            val cmds = buildList {
                if (cmdArr != null) {
                    for (i in 0 until cmdArr.length()) {
                        val c = cmdArr.optString(i)
                        if (c.isNotBlank()) add(c)
                    }
                }
            }
            SimStepPayload(
                incidentTitle = obj.optString("incidentTitle", fallbackTitle).ifBlank { fallbackTitle },
                alertSummary = obj.optString("alertSummary", ""),
                terminalOutput = obj.optString("terminalOutput", raw),
                networkEventNote = obj.optString("networkEventNote", ""),
                topologyHops = hops,
                topologyGraph = parsedGraph,
                suggestedCommands = cmds,
                incidentResolved = obj.optBoolean("incidentResolved", false),
                postMortemVerdict = obj.optString("postMortemVerdict", ""),
                rawModelText = raw
            )
        } catch (_: Exception) {
            SimStepPayload(
                incidentTitle = fallbackTitle,
                alertSummary = "Reply received in plain terminal mode",
                terminalOutput = raw,
                networkEventNote = "",
                topologyHops = emptyList(),
                topologyGraph = null,
                suggestedCommands = listOf("show ip route", "ping 10.0.0.1", "tcpdump -ni any"),
                incidentResolved = false,
                postMortemVerdict = "",
                rawModelText = raw
            )
        }
    }
}
