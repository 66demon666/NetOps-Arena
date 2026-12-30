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
import com.warfarellen.netops.arena.model.EngineerLevel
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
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

    /** Gets every finished request, successful or not: the log of generations. */
    @Volatile var onCall: (suspend (AiCall) -> Unit)? = null

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    internal companion object {
        /** Keep the opening scenario plus the most recent turns; cost and latency stay bounded. */
        const val MAX_HISTORY_MESSAGES = 32
        /** Old turns leave together: a start that moves with every command would never be found in the provider's cache. */
        private const val HISTORY_BLOCK = 16

        fun trimHistory(history: List<SimTurnMessage>): List<SimTurnMessage> {
            if (history.size <= MAX_HISTORY_MESSAGES) return history
            // Keep the opening request AND the first model reply: it carries the incident's fixed "hiddenState".
            val extra = history.size - MAX_HISTORY_MESSAGES
            return history.take(2) + history.drop(2 + (extra + HISTORY_BLOCK - 1) / HISTORY_BLOCK * HISTORY_BLOCK)
        }

        /** True when the engineer actually changed something (config command or canvas edit), in history or now. */
        fun engineerMadeChange(history: List<SimTurnMessage>, current: String): Boolean =
            (history.filter { it.role == "user" }.map { it.rawText } + current).any(EngineerCommandClassifier::isChange)

        /** Fields of a simulator reply that matter for the next turn; diagrams and suggestions are redrawn every time. */
        private val COMPACT_FIELDS = listOf("incidentTitle", "alertSummary", "terminalOutput", "networkEventNote", "topology", "incidentResolved", "hiddenState")
        private const val FIELD_RESPONSE_FORMAT = "response_format"
        private const val FIELD_STREAM = "stream"
        private const val FIELD_MAX_TOKENS = "max_tokens"
        /** Without it most services leave the token count out of a streamed reply. */
        private const val FIELD_STREAM_OPTIONS = "stream_options"
        private val OPTIONAL_FIELDS = SamplingParam.entries.map { it.field } + listOf(FIELD_RESPONSE_FORMAT, FIELD_STREAM, FIELD_MAX_TOKENS)
        private const val DEEPSEEK_MAX_TOKENS = 65_536
        private const val DEEPSEEK_THINKING_MAX_TOKENS = 131_072
        private const val ANTHROPIC_HOST = "api.anthropic.com"
        private const val DEEPSEEK_HOST = "api.deepseek.com"
        private const val OPENROUTER_HOST = "openrouter.ai"
        private val KEEP_ALIVE_HOSTS = setOf(DEEPSEEK_HOST, OPENROUTER_HOST)
        /** Every region and workspace of Alibaba Model Studio has its own subdomain. */
        private const val QWEN_CLOUD_DOMAIN = ".aliyuncs.com"
        /** Kimi and MiniMax have fixed sampling parameters and refuse other values. */
        private val FIXED_SAMPLING_HOSTS = setOf("api.moonshot.ai", "api.moonshot.cn", "api.minimax.io", "api.minimaxi.com")
        private const val ANTHROPIC_VERSION = "2023-06-01"
        /** Thinking tokens count towards this limit, so it leaves room for both the thoughts and a long lesson. */
        private const val ANTHROPIC_MAX_TOKENS = 32_000
        private const val DIAGRAM_NOTE = "\n\n[Engineer edited the diagram"

        /**
         * Shrinks the simulator history before it is sent. The opening reply (it holds hiddenState and the first
         * diagram) and the latest reply stay whole; older replies lose their diagrams if they have any, and only the
         * newest diagram edited by the engineer is kept.
         */
        fun compactHistory(history: List<SimTurnMessage>): List<SimTurnMessage> {
            val firstReply = history.indexOfFirst { it.role == "model" }
            val lastReply = history.indexOfLast { it.role == "model" }
            val lastDiagram = history.indexOfLast { it.role == "user" && it.rawText.contains(DIAGRAM_NOTE) }
            return history.mapIndexed { i, msg ->
                when {
                    msg.role == "model" && i != firstReply && i != lastReply && "\"topologyGraph\"" in msg.rawText -> msg.copy(rawText = compactReply(msg.rawText))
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
        private const val MODULE_TASK_ATTEMPTS = 3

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

    /** The money behind the key of [config]; only for services with [AiBalance.path]. */
    suspend fun balance(config: AiConfig): Result<AiBalance> = withContext(Dispatchers.IO) {
        val service = AiService.of(config.provider, config.baseUrl)
        val path = AiBalance.path(service)
        if (service == null || path == null || config.apiKey.isBlank()) return@withContext Result.failure(AiErrors.notConfigured())
        try {
            val reply = http.execute(Request.Builder().url(path).addHeader("Authorization", "Bearer ${config.apiKey.trim()}").get().build())
            if (reply.isSuccessful) Result.success(AiBalance.parse(service, reply.body))
            else Result.failure(AiErrors.http("API", reply.code, reply.body))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(AiErrors.of(e))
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
        /** What to create and by which rules, for example [AiPrompt.LAB_KIND_PROTOCOL]. */
        kind: String,
        templateJson: String,
        instruction: String,
        editExisting: Boolean,
        parse: (String) -> Result<T>
    ): Result<T> {
        val system = AiPrompt.LAB_OBJECT_SYSTEM.text("kind" to kind)
        val user = AiPrompt.LAB_OBJECT.text("editing" to editExisting, "sample" to templateJson, "request" to instruction)
        if (!config.isConfigured) return Result.failure(AiErrors.notConfigured())
        return withContext(Dispatchers.IO) { askAndParse(config, system, listOf(SimTurnMessage("user", user)), CREATIVE_TEMPERATURE, parse = parse) }
    }

    /** Architect-level review: rubric-based critique of a player's topology against requirements. */
    suspend fun reviewTopologyDesign(
        config: AiConfig,
        graphJson: String,
        requirements: String,
        levelTitle: String
    ): Result<DesignReview> {
        val system = AiPrompt.DESIGN_REVIEW_SYSTEM.text("level" to levelTitle)
        val user = AiPrompt.DESIGN_REVIEW.text("requirements" to requirements, "diagram" to graphJson)
        val first = AiStages.retrying(attempts = 2) { previous ->
            completeJson(config, system, listOf(SimTurnMessage("user", user + AiErrors.retryNote(previous)))).parsing { raw ->
                raw.also { require(JSONObject(it).has("score")) { "the review has no \"score\"" } }
            }
        }
        // DEEP: a second, cold pass re-reads the diagram and corrects claims about nodes or links that are not there.
        val checked = if (first.isSuccess && config.depthFor(AiActivity.DESIGN_REVIEW) == AiDepth.DEEP) {
            val revise = user + "\n\n" + AiPrompt.DESIGN_REVIEW_CHECK.text("draft" to first.getOrThrow())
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
        // Not a prompt the player could improve: it only proves that the model answers.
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
        val userStartPrompt = AiPrompt.INCIDENT_START.text("topic" to focusLabel, "difficulty" to difficulty.name, "player" to playerContextSummary)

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
        requestFinalPostMortem: Boolean = false,
        graph: TopologyGraph? = null,
        hops: List<TopologyHop> = emptyList()
    ): Result<SimStepPayload> = withContext(Dispatchers.IO) {
        // The rules stay in the system prompt and the message is the bare command, so each request starts exactly like the last one.
        val systemPrompt = buildSystemPrompt(difficulty, focusLabel, playerContextSummary) + "\n\n" + AiPrompt.INCIDENT_FORMAT.text()
        val recent = trimHistory(history)
        val leftOut = history.drop(2).dropLast((recent.size - 2).coerceAtLeast(0))
        val diagram = graph?.takeIf { leftOut.isNotEmpty() }?.let(topologyEngine::exportJson)
        val message = AiPrompt.INCIDENT_STEP.text(
            "action" to if (requestFinalPostMortem) AiPrompt.INCIDENT_REPORT.text() else commandOrAction,
            "earlier" to IncidentMemory.changes(leftOut).ifEmpty { "- none" }, "diagram" to diagram
        )

        val fullHistory = compactHistory(recent) + SimTurnMessage("user", message)
        askAndParse(config, systemPrompt, fullHistory) { raw ->
            // Bare terminal output is still an answer to a command; broken JSON must not be shown as one.
            if ('{' in raw) JSONObject(raw)
            Result.success(withChanges(parseSimPayload(raw, fallbackTitle = ""), graph, hops))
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
            .map { payload ->
                if (!payload.incidentResolved || requestFinalPostMortem) payload
                else payload.copy(
                    topologyGraph = payload.topologyGraph?.let(IncidentMemory::healthy),
                    topologyHops = payload.topologyHops.map { it.copy(status = HopStatus.OK) }
                )
            }
    }

    /** A reply names only what is different; the rest of the diagram is the one the app has. */
    private fun withChanges(payload: SimStepPayload, graph: TopologyGraph?, hops: List<TopologyHop>): SimStepPayload {
        if (payload.topologyGraph != null || graph == null) return payload
        val changes = runCatching { JSONObject(ModelJson.clean(payload.rawModelText)).optJSONObject("changes") }.getOrNull()
        val now = IncidentMemory.apply(topologyEngine, graph, changes)
        return payload.copy(topologyGraph = now, topologyHops = payload.topologyHops.ifEmpty { IncidentMemory.follow(hops, graph, now) })
    }

    /** The answer to a read command that was already given and is still true; no request is made. Null: ask the model. */
    fun repeatedStep(history: List<SimTurnMessage>, command: String): SimStepPayload? =
        IncidentMemory.repeatedReply(history, command)?.let { parseSimPayload(it, fallbackTitle = "") }

    /** True/false from the judge, null when it could not decide (then the simulator's own verdict stands). */
    internal suspend fun judgeResolution(
        config: AiConfig,
        history: List<SimTurnMessage>,
        current: String,
        payload: SimStepPayload
    ): Boolean? {
        val hidden = hiddenStateOf(history) ?: return null
        val prompt = IncidentJudge.prompt(hidden, history.filter { it.role == "user" }.map { it.rawText } + current, payload.terminalOutput)
        val raw = callLlm(config, AiPrompt.INCIDENT_JUDGE_SYSTEM.text(), listOf(SimTurnMessage("user", prompt)), temperature = VERIFY_TEMPERATURE).getOrNull() ?: return null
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
                config, AiPrompt.QUIZ_DIRECTOR_SYSTEM.text(),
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
            val raw = callLlm(config.withoutThinking(), AiPrompt.LEVEL_JUDGE_SYSTEM.text(), listOf(SimTurnMessage("user", LevelJudge.prompt(items))), temperature = VERIFY_TEMPERATURE)
            val verdicts = LevelJudge.parse(raw.getOrNull().orEmpty(), items.size)
            if (verdicts.isNotEmpty()) return verdicts
        }
        return emptyMap()
    }

    /**
     * Second pass: an independent solver answers each checkable task WITHOUT seeing the key (exact answers,
     * step order, pairs, faulty hop). A task whose independent solution disagrees is dropped (the key is probably wrong).
     * If the verifier itself fails (network, parse), the task is kept, so verification never blocks generation.
     * Throws only when every task was rejected. Several tasks are solved in one request; what its reply left out is asked again one by one.
     */
    internal suspend fun verifyQuestions(config: AiConfig, questions: List<ChallengeQuestion>): List<ChallengeQuestion> {
        val solvable = questions.filter(QuizSolver::canSolve)
        val together = if (solvable.size > 1) solveTogether(config, solvable) else emptyMap()
        val gate = Semaphore(VERIFY_PARALLELISM)
        val accepted = coroutineScope {
            questions.map { q -> async { together[q.id] ?: gate.withPermit { isAnswerConfirmed(config, q) } } }.awaitAll()
        }
        val kept = questions.filterIndexed { i, _ -> accepted[i] }
        if (kept.isEmpty() && questions.isNotEmpty()) {
            throw AiException(AiErrorKind.REJECTED, "Answer verification rejected every task (the independent solution did not match).")
        }
        return kept
    }

    /** Whether the solver agrees with the key, by task id; tasks without a readable answer are absent. */
    private suspend fun solveTogether(config: AiConfig, tasks: List<ChallengeQuestion>): Map<String, Boolean> {
        val rights = tasks.map { it.matchPairs.indices.shuffled() }
        val prompt = AiPrompt.QUIZ_SOLVER_SET.text(
            "tasks" to tasks.mapIndexed { i, q -> "=== TASK ${i + 1} ===\n${QuizSolver.userPrompt(q, rights[i])}" }.joinToString("\n\n")
        )
        val raw = callLlm(config, AiPrompt.QUIZ_SOLVER_SYSTEM.text(), listOf(SimTurnMessage("user", prompt)), temperature = VERIFY_TEMPERATURE)
            .getOrNull() ?: return emptyMap()
        return QuizSolver.parseSet(runCatching { ModelJson.clean(raw) }.getOrDefault(""), tasks.size)
            .entries.associate { (i, answer) -> tasks[i].id to QuizSolver.agrees(tasks[i], answer, rights[i]) }
    }

    private suspend fun isAnswerConfirmed(config: AiConfig, q: ChallengeQuestion): Boolean {
        // Engine-computed answers (SUBNET_CALC) are exact by construction; the model must not second-guess them.
        if (!QuizSolver.canSolve(q)) return true
        // Rights are shown shuffled so that "same order as the left side" is not a free guess.
        val rightsOrder = q.matchPairs.indices.shuffled()
        val raw = callLlm(config, AiPrompt.QUIZ_SOLVER_SYSTEM.text(), listOf(SimTurnMessage("user", QuizSolver.userPrompt(q, rightsOrder))), temperature = VERIFY_TEMPERATURE)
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
                        val raw = callLlm(config, AiPrompt.QUIZ_CRITIC_SYSTEM.text(), listOf(SimTurnMessage("user", QuizDeepPrompts.criticPrompt(q, level))), temperature = VERIFY_TEMPERATURE).getOrNull()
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
        val sys = AiPrompt.TOPOLOGY_TASK_SYSTEM.text()

        val checkSolution = config.depthFor(AiActivity.TOPOLOGY) != AiDepth.FAST
        // The app looks for a solution itself; the model draws one only after that search has failed, as it is almost half of its reply.
        fun taskPrompt(withSolution: Boolean) = AiPrompt.TOPOLOGY_TASK.text(
            "request" to cleanPrompt,
            "level" to when (difficulty) {
                QuizDifficulty.L1_NOC -> "L1 (basic NOC)"
                QuizDifficulty.L2_MIDDLE -> "L2 (Middle NetOps)"
                QuizDifficulty.L3_SENIOR -> "L3 (Senior Architect)"
                QuizDifficulty.ADAPTIVE -> "L2-L3 (practical engineering)"
            },
            "from_scratch" to buildFromScratch,
            "fixed_level" to (difficulty != QuizDifficulty.ADAPTIVE),
            "junior" to (difficulty == QuizDifficulty.L1_NOC),
            "middle" to (difficulty == QuizDifficulty.L2_MIDDLE),
            "senior" to (difficulty == QuizDifficulty.L3_SENIOR),
            "with_solution" to withSolution
        )
        val fullPrompt = taskPrompt(withSolution = false)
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
                        // The engine, not the model, decides whether the task can be solved.
                        problems = unsolvedChecks(answer, q)
                        val levelProblem = q.topologyObjective?.let { o -> requested?.let { TopologyLevel.problem(o, it) } }
                        if (problems.isEmpty()) {
                            if (levelProblem == null) return@fold task
                            best = task // Solvable, only of another level: kept with its real level if no repair succeeds.
                        }
                        if (attempt == TOPOLOGY_REPAIRS) break
                        val repairPrompt = taskPrompt(withSolution = problems.isNotEmpty()) + "\n\n" + AiPrompt.TOPOLOGY_REPAIR.text(
                            "answer" to answer.take(12000), "failed_checks" to problems.joinToString("; "), "level_problem" to levelProblem
                        )
                        answer = callLlm(config, sys, listOf(SimTurnMessage("user", repairPrompt)), temperature = DEFAULT_TEMPERATURE).getOrNull() ?: break
                    }
                    best ?: Result.failure(AiException(AiErrorKind.REJECTED, "The generated topology task could not be solved by the engine: ${problems.joinToString("; ")}. Try again."))
                },
                onFailure = { Result.failure(it) }
            )
    }

    /** Empty when the task has a solution: one found by the app or, failing that, the one the model has drawn. */
    internal fun unsolvedChecks(raw: String, q: ChallengeQuestion): List<String> {
        val objective = q.topologyObjective ?: return emptyList()
        val start = q.topologyGraph ?: return emptyList()
        if (com.warfarellen.netops.arena.engine.topology.TopologySolver(topologyEngine).solve(start, objective) != null) return emptyList()
        return solvabilityProblems(raw, q) ?: topologyEngine.evaluateObjective(start, objective).failedChecks.ifEmpty { listOf("no solution was found") }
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
        course: CoursePlace? = null,
        onProgress: (LessonWriter.Progress) -> Unit = {},
        onDraft: (LiveLesson) -> Unit = {}
    ): Result<ImportedCurriculumPackDto> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        try {
            coroutineScope {
                val writer = LessonWriter(this@LiveNetworkSimulatorClient)
                // Thoughts cost several times more than the text itself, so they are kept for what decides the quality: the
                // programme, the tasks and the check of the course. The text follows a ready plan.
                val textConfig = config.withoutThinking()
                val level = com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(
                    when (tier.coerceIn(1, 3)) { 1 -> QuizDifficulty.L1_NOC; 2 -> QuizDifficulty.L2_MIDDLE; else -> QuizDifficulty.L3_SENIOR }
                ).lessonRubric
                onProgress(LessonWriter.Progress(0, 4, LessonWriter.Stage.PLAN))
                val planPrompt = writer.planPrompt(topicPrompt, "", level, "", course?.prompt().orEmpty(), outline = course?.outline.orEmpty())
                val plan = writer.plan(if (course?.outline.isNullOrEmpty()) config else textConfig, planPrompt, topicPrompt, onDraft, course)
                val tasks = async {
                    writeModuleTasks(config, topicPrompt, targetCategoryId, targetCategoryTitle, createNewCategory, tier, course, plan)
                }
                val (sections, sources) = writer.writeBody(textConfig, config.depthFor(AiActivity.CURRICULUM), plan, level, onProgress, onDraft, extraSteps = 1)
                if (!tasks.isCompleted) onProgress(LessonWriter.Progress(sections.size + 2, sections.size + 3, LessonWriter.Stage.TASKS))
                // A written lesson is worth keeping even when its tasks failed: the caller sees why and asks for them again.
                val pack = tasks.await().getOrElse { packWithoutTasks(config, plan, targetCategoryId, tier, it) }
                Result.success(
                    pack.copy(
                        questions = pack.questions.map { it.copy(section = sectionNumber(plan, sections, it.section)) },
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

    /** Number of planned section [planned] among the [written] ones: a section that failed is not in the lesson. */
    private fun sectionNumber(plan: LessonWriter.Plan, written: List<com.warfarellen.netops.arena.model.LessonSection>, planned: Int): Int {
        val title = plan.outline.getOrNull(planned - 1)?.first ?: return 0
        return written.indexOfFirst { it.title == title } + 1
    }

    /** Writes the tasks of a finished [lesson] that was saved without them. */
    suspend fun generateLessonTasks(
        config: AiConfig,
        lesson: ImportedCurriculumPackDto,
        categoryTitle: String,
        course: CoursePlace? = null
    ): Result<List<CurriculumQuestionDto>> = withContext(Dispatchers.IO) {
        val article = lesson.article ?: return@withContext Result.failure(IllegalArgumentException("The lesson has no text"))
        val topic = lesson.topic
        val plan = CategorySeries.planOf(article)
        writeModuleTasks(config, topic.titleRu, topic.categoryId, categoryTitle, false, topic.tier, course, plan)
            .map { pack -> pack.questions.map { it.copy(topicId = topic.id, categoryId = topic.categoryId, section = if (it.section <= plan.outline.size) it.section else 0) } }
    }

    /**
     * Tasks for every section of a lesson and for the lesson as a whole. Small models now and then return broken JSON or
     * stop halfway, so the sections that got no task are asked for again. Fails only when there is no task at all.
     */
    private suspend fun writeModuleTasks(
        config: AiConfig,
        topicPrompt: String,
        categoryId: String,
        categoryTitle: String,
        createNewCategory: Boolean,
        tier: Int,
        course: CoursePlace?,
        plan: LessonWriter.Plan
    ): Result<ImportedCurriculumPackDto> {
        var pack: ImportedCurriculumPackDto? = null
        var error: Throwable? = null
        repeat(MODULE_TASK_ATTEMPTS) {
            val missing = plan.outline.indices.map { it + 1 } - pack?.questions.orEmpty().map { it.section }.toSet()
            if (pack != null && missing.isEmpty()) return@repeat
            if (error?.let { AiErrors.of(it).kind.canRetry } == false) return@repeat
            generateModuleTasks(config, topicPrompt, categoryId, categoryTitle, createNewCategory, tier, course, plan, missing.takeIf { pack != null }, pack?.questions.orEmpty(), AiErrors.retryNote(error))
                .onSuccess { more ->
                    val known = pack?.questions.orEmpty()
                    val fresh = more.questions.filter { q -> known.none { CategoryReviewer.sameTask(it, q) } }
                    // The topic and the diagram come with the first reply.
                    pack = pack?.copy(questions = known + fresh) ?: more.takeIf { it.questions.isNotEmpty() }
                    error = if (pack == null) IllegalStateException("The AI returned no valid tasks") else null
                }
                .onFailure { error = it }
        }
        return pack?.let { Result.success(it) } ?: Result.failure(error ?: IllegalStateException("The AI returned no valid tasks"))
    }

    private fun packWithoutTasks(config: AiConfig, plan: LessonWriter.Plan, categoryId: String, tier: Int, error: Throwable) = ImportedCurriculumPackDto(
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
        questions = emptyList(),
        tasksError = error
    )

    private suspend fun generateModuleTasks(
        config: AiConfig,
        topicPrompt: String,
        targetCategoryId: String,
        targetCategoryTitle: String,
        createNewCategory: Boolean,
        tier: Int,
        course: CoursePlace?,
        lesson: LessonWriter.Plan,
        /** Numbers of the sections that still need tasks; null = the whole lesson. */
        onlySections: List<Int>?,
        existing: List<CurriculumQuestionDto>,
        retryNote: String
    ): Result<ImportedCurriculumPackDto> {
        val tierPolicy = com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(
            when (tier.coerceIn(1, 3)) { 1 -> QuizDifficulty.L1_NOC; 2 -> QuizDifficulty.L2_MIDDLE; else -> QuizDifficulty.L3_SENIOR }
        )
        val sys = AiPrompt.MODULE_SYSTEM.text()
        val userPrompt = AiPrompt.MODULE_TASKS.text(
            "tier" to tier,
            "topic" to topicPrompt,
            "outline" to lesson.outline.mapIndexed { i, (title, goal) -> "${i + 1}. $title${if (goal.isBlank()) "" else " - $goal"}" }.joinToString("\n"),
            "only_sections" to onlySections?.joinToString(", "),
            "existing_tasks" to existing.joinToString("; ") { it.title },
            "key_facts" to lesson.keyPoints.joinToString("; ").take(2000),
            "difficulty" to tier.coerceIn(1, 3),
            "level_rules" to tierPolicy.taskRubric.replace('\n', ' '),
            "new_category" to if (createNewCategory) "CAT_${CurriculumTransfer.slugify(topicPrompt).uppercase()}" else "",
            "category_id" to targetCategoryId,
            "category_title" to targetCategoryTitle,
            "blocks" to AnatomyJsonCodec.buildPromptComponentCatalog(),
            "course_context" to course?.prompt().orEmpty(),
            "course_tasks" to course?.tasks,
            "format" to CurriculumTransfer.moduleFormat(topicPrompt, targetCategoryId, inCourse = course?.lesson?.isNotEmpty() == true)
        )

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
                    val module = runCatching { org.json.JSONObject(ModelJson.clean(raw)) }.getOrNull() ?: return@fold first
                    val reviewPrompt = AiPrompt.MODULE_REVIEW.text("module" to ModuleReview.numbered(module))
                    val reply = callLlm(config, sys, listOf(SimTurnMessage("user", reviewPrompt)), temperature = VERIFY_TEMPERATURE).getOrNull()
                    val reviewed = reply?.let { ModuleReview.corrected(module, ModelJson.clean(it)) }?.let { parse(it.toString()).getOrNull() }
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
        inStudy: suspend () -> Set<String> = { emptySet() },
        onStep: (CategoryReviewStep) -> Unit = {}
    ): CategoryReviewResult = CategoryReviewer { system, user, temperature ->
        completeJson(config, system, listOf(SimTurnMessage("user", user)), temperature)
    }.review(categoryTitle, packs, config.depthFor(AiActivity.CURRICULUM), inStudy, onStep)

    suspend fun generateCategorySyllabus(
        config: AiConfig,
        categoryPrompt: String,
        onProgress: (SyllabusProgress) -> Unit = {}
    ): Result<CategorySyllabus> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(AiErrors.notConfigured())
        }
        val sys = AiPrompt.SYLLABUS_SYSTEM.text()
        var hasAskedAgain = false
        val userPrompt = AiPrompt.SYLLABUS.text("topic" to categoryPrompt, "count" to CategorySeries.AS_NEEDED)
        askAndParse(
            config, sys, listOf(SimTurnMessage("user", userPrompt)), CREATIVE_TEMPERATURE,
            // The focus of a lesson comes before its sections, so it marks a lesson that is being planned.
            onText = { raw -> PartialJson.strings(raw).count { it.key == "focus" }.takeIf { it > 0 }?.let { onProgress(SyllabusProgress.Writing(it)) } }
        ) { raw ->
            CurriculumTransfer.parseCategorySyllabus(raw, categoryPrompt).mapCatching { plan ->
                // Worth one more try, but a second such plan is better than none: the player can edit it.
                if (!hasAskedAgain) {
                    val isCutShort = plan.lessons.any { it.sections.isEmpty() } && plan.lessons.any { it.sections.isNotEmpty() }
                    require(!isCutShort) { "Some lessons of the plan have no sections" }
                    // Small models drift into English on broad subjects.
                    val isForeign = AiLanguage.current() == "Russian" && plan.lessons.none { l -> l.title.any { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.CYRILLIC } }
                    require(!isForeign) { "The titles of the lessons are not in Russian" }
                }
                plan
            }.also { hasAskedAgain = true }
        }.map {
            onProgress(SyllabusProgress.Checking)
            withoutRepeats(config, it)
        }
    }

    /** Looks for material planned in two lessons while it costs nothing to move: before any text is written. */
    private suspend fun withoutRepeats(config: AiConfig, syllabus: CategorySyllabus): CategorySyllabus {
        val hasSections = syllabus.lessons.any { it.sections.isNotEmpty() }
        if (!hasSections) return syllabus
        // FAST: only what code can see. A failed check must not cost the player the course either.
        val reply = if (config.depthFor(AiActivity.CURRICULUM) == AiDepth.FAST) null else {
            val prompt = AiPrompt.SYLLABUS_CHECK.text(
                "course" to syllabus.category.titleRu,
                "lessons" to syllabus.lessons.mapIndexed { l, lesson ->
                    "Lesson ${l + 1} \"${lesson.title}\" (tier ${lesson.tier}): ${lesson.focus}\n" +
                        lesson.sections.mapIndexed { s, (title, goal) -> "  ${l + 1}.${s + 1} $title${if (goal.isBlank()) "" else ": $goal"}" }.joinToString("\n")
                }.joinToString("\n"),
                "repeats" to CategorySeries.repeatedSections(syllabus.lessons).entries.joinToString(", ") { (later, earlier) -> "$later repeats $earlier" }
            )
            completeJson(config, AiPrompt.SYLLABUS_SYSTEM.text(), listOf(SimTurnMessage("user", prompt)), VERIFY_TEMPERATURE)
                .parsing { org.json.JSONObject(it) }
                .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }
        }
        return CategorySeries.withoutRepeats(syllabus, reply)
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
        val sys = AiPrompt.ANATOMY_SYSTEM.text("blocks" to AnatomyJsonCodec.buildPromptComponentCatalog())
        val userPrompt = AiPrompt.ANATOMY.text("title" to articleTitle, "context" to articleSummary, "device" to preferredType.name, "request" to customInstruction)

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

        val oldTask = existingQuestion?.let { q ->
            val answer = when (q.challengeType) {
                ChallengeType.EXACT_INPUT -> q.expectedAnswers.joinToString(" | ")
                ChallengeType.MATCH_PAIRS -> q.matchPairs.joinToString("; ") { "${it.first} -> ${it.second}" }
                ChallengeType.ORDERED_SEQUENCE -> q.options.joinToString(" -> ")
                ChallengeType.TOPOLOGY_FAULT_TAP ->
                    q.topologyHops.mapIndexed { i, h -> "$i:${h.label}(${h.status})" }.joinToString(", ") + "; faultHopIndex=${q.faultHopIndex}"
                else -> q.inputHint
            }
            listOf(
                "id" to q.id, "type" to q.challengeType.name, "difficulty" to "L${q.difficulty}", "title" to q.title, "scenario" to q.scenario,
                "cliOutput" to q.cliOutput.orEmpty(), "answer/data" to answer, "postMortem" to q.postMortem
            ).joinToString("\n") { (name, value) -> "- $name: $value" }
        }
        val level = when (difficulty.coerceIn(1, 3)) { 1 -> EngineerLevel.JUNIOR; 2 -> EngineerLevel.MIDDLE; else -> EngineerLevel.SENIOR }
        val userPrompt = AiPrompt.QUESTION.text(
            "old_task" to oldTask,
            "request" to instructionPrompt,
            "domain" to domain.name,
            "type" to effectiveType.name,
            "difficulty" to difficulty.coerceIn(1, 3),
            "level_rules" to com.warfarellen.netops.arena.model.LevelPolicy.of(level).taskRubric
        )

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
        val sys = AiPrompt.TOPOLOGY_DRAW_SYSTEM.text()
        val userPrompt = AiPrompt.TOPOLOGY_DRAW.text("request" to architecturePrompt)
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
        val feedback = AiPrompt.TOPOLOGY_DRAW_FIX.text("problems" to firstIssues.joinToString("\n") { "• $it" })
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
        val sys = AiPrompt.ARTICLE_SYSTEM.text()
        val userPrompt = AiPrompt.ARTICLE.text(
            "existing" to (existingArticle != null),
            "old_section" to existingArticle?.section?.name,
            "old_title" to existingArticle?.title,
            "old_summary" to existingArticle?.summary,
            "old_commands" to existingArticle?.cliSnippet,
            "old_key_points" to existingArticle?.keyPoints?.joinToString(" | "),
            "old_sources" to existingArticle?.sources?.joinToString(" | "),
            "request" to instructionPrompt,
            "section" to targetSection.name,
            "section_title" to targetSection.titleRu,
            "domain" to domain.name,
            "domain_title" to domain.titleRu,
            "blocks" to if (includeAnatomyEmbed) AnatomyJsonCodec.buildPromptComponentCatalog() else ""
        )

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
    ): String = AiPrompt.INCIDENT_SYSTEM.text(
        "difficulty" to difficulty.name,
        "player" to playerContextSummary,
        "topic" to focusLabel,
        "level_rules" to QuizPrompts.levelRubric(difficulty),
        "senior" to (difficulty == QuizDifficulty.L3_SENIOR)
    )

    /** Takes the token count out of the reply while the text is read elsewhere. */
    private class Meter {
        var usage: TokenUsage? = null
            private set

        fun read(stream: StreamText?, body: String, format: StreamText.Format) {
            usage = if (stream?.received == true) stream.usage else runCatching { TokenUsage.of(JSONObject(body), format) }.getOrNull()
        }
    }

    private suspend fun callLlm(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE,
        onText: ((String) -> Unit)? = null
    ): Result<String> {
        val meter = Meter()
        val startedAt = System.currentTimeMillis()
        val start = System.nanoTime()
        var result: Result<String>? = null
        try {
            return send(config, systemPrompt, messages, temperature, onText, meter).also { result = it }
        } finally {
            onCall?.let { log ->
                val error = result?.exceptionOrNull()
                val call = AiCall(
                    run = currentCoroutineContext()[AiRun], activity = config.activity,
                    host = hostOf(config), model = config.modelName.trim(),
                    startedAtMillis = startedAt, durationMs = (System.nanoTime() - start) / 1_000_000, usage = meter.usage,
                    isStopped = result == null || error is kotlinx.coroutines.CancellationException,
                    error = error as? AiException
                )
                // A stopped request is logged too; a broken log must not spoil the answer.
                withContext(NonCancellable) { runCatching { log(call) } }
            }
        }
    }

    private suspend fun send(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double,
        onText: ((String) -> Unit)?,
        meter: Meter
    ): Result<String> {
        val reply = when (config.provider) {
            AiProvider.GEMINI -> callGemini(config, systemPrompt, messages, temperature, onText, meter)
            // Anthropic's OpenAI-compatible endpoint ignores the effort level, so Claude is called through its own API.
            AiProvider.OPENAI_COMPATIBLE ->
                if (isAnthropic(config)) callAnthropic(config, systemPrompt, messages, onText, meter)
                else callOpenAiCompatible(config, systemPrompt, messages, temperature, onText, meter)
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
        onText: ((String) -> Unit)? = null,
        parse: (String) -> Result<T>
    ): Result<T> = AiStages.retrying(attempts = 2) { previous ->
        val last = messages.last()
        val asked = messages.dropLast(1) + last.copy(rawText = last.rawText + AiErrors.retryNote(previous))
        callLlm(config, systemPrompt, asked, temperature, onText).parsing { parse(ModelJson.clean(it)).getOrThrow() }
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

    private fun chatUrl(config: AiConfig): String {
        val base = config.baseUrl.trim().trimEnd('/')
        return if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
    }

    private fun endpointKey(config: AiConfig) = "${chatUrl(config)}|${config.modelName.trim()}"

    /** Parameters set by the player that the server refused, so requests go without them. */
    fun refusedSampling(config: AiConfig): Set<SamplingParam> {
        val refused = refusedFields[endpointKey(config)].orEmpty()
        return config.sampling.values.keys.filter { it.field in refused }.toSet()
    }

    /** True if thinking is switched off for the model, but its last answer still reported thoughts. */
    fun ignoresThinkingOff(config: AiConfig): Boolean =
        reasoningKey(config, ReasoningChoice.Off) in thoughtWhenOff

    /** Servers report thoughts as a token count, as text next to the answer, or both. */
    private fun hasThoughts(root: JSONObject): Boolean {
        val message = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
        val tokens = root.optJSONObject("usage")?.optJSONObject("completion_tokens_details")?.optInt("reasoning_tokens") ?: 0
        return tokens > 0 || THOUGHT_FIELDS.any { message?.opt(it).let { v -> v is String && v.isNotBlank() } } ||
            message?.optJSONArray("content")?.let { parts -> (0 until parts.length()).any { parts.optJSONObject(it)?.optString("type") == "thinking" } } == true
    }

    /**
     * Sends a request with the player's reasoning setting. If the provider refuses the setting, milder ones are
     * tried down to "nothing sent", and the accepted one is remembered: a setting must never break the AI features.
     */
    private suspend fun withReasoning(
        config: AiConfig,
        stream: StreamText?,
        send: suspend (choice: ReasoningChoice, limits: AnswerLimits) -> LlmHttp.Reply
    ): LlmHttp.Reply {
        val support = config.reasoningSupport
        suspend fun attempt(choice: ReasoningChoice): LlmHttp.Reply {
            val limits = support.limits(choice)
            stream?.limits = limits
            return try {
                send(choice, limits)
            } finally {
                stream?.hideThought()
            }
        }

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

    /** A reply is streamed if somebody reads its text, or [always]. */
    private suspend fun streamFor(format: StreamText.Format, onText: ((String) -> Unit)?, always: Boolean = false): StreamText? {
        if (onText == null && !always) return null
        val thinking = currentCoroutineContext()[ThinkingProgress]
        val source = Any()
        return StreamText(format, onText ?: {}, onThought = { thinking?.onThought?.invoke(source, it) }, clock = http.clock)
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
        onText: ((String) -> Unit)?,
        meter: Meter
    ): Result<String> {
        return try {
            val stream = streamFor(StreamText.Format.ANTHROPIC, onText)
            val support = config.reasoningSupport
            val msgArray = JSONArray()
            messages.forEach { msg ->
                msgArray.put(JSONObject().put("role", if (msg.role == "model") "assistant" else "user").put("content", msg.rawText))
            }
            val reply = withReasoning(config, stream) { choice, limits ->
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
                http.execute(request, limits, stream)
            }
            if (!reply.isSuccessful) {
                return Result.failure(AiErrors.http("Claude", reply.code, reply.body))
            }
            meter.read(stream, reply.body, StreamText.Format.ANTHROPIC)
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
        temperature: Double,
        onText: ((String) -> Unit)?,
        meter: Meter
    ): Result<String> {
        return try {
            val base = config.baseUrl.trimEnd('/')
            val stream = streamFor(StreamText.Format.GEMINI, onText)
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
                        .apply {
                            config.sampling.forRequest(SamplingSupport.of(config.modelName, choice), temperature)
                                .forEach { (param, value) -> put(param.geminiField, value) }
                        }
                        .put("responseMimeType", "application/json")
                        .putOpt("thinkingConfig", geminiThinking(config.reasoningSupport, choice))
                )

            val reply = withReasoning(config, stream) { choice, limits ->
                val request = Request.Builder()
                    .url(url)
                    .addHeader("x-goog-api-key", config.apiKey.trim())
                    .post(payload(choice).toString().toRequestBody(jsonMediaType))
                    .build()
                http.execute(request, limits, stream)
            }
            if (!reply.isSuccessful) {
                return Result.failure(AiErrors.http("Gemini", reply.code, reply.body))
            }
            meter.read(stream, reply.body, StreamText.Format.GEMINI)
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
        temperature: Double,
        onText: ((String) -> Unit)?,
        meter: Meter
    ): Result<String> {
        return try {
            val url = chatUrl(config)

            // DeepSeek and OpenRouter keep a silent connection open for as long as the model thinks: only a stream tells thoughts from silence.
            val stream = streamFor(StreamText.Format.OPENAI, onText, always = hostOf(config) in KEEP_ALIVE_HOSTS || currentCoroutineContext()[ThinkingProgress] != null)

            val msgArray = JSONArray()
            msgArray.put(JSONObject().put("role", "system").put("content", systemPrompt))
            messages.forEach { msg ->
                val role = if (msg.role == "model") "assistant" else "user"
                msgArray.put(JSONObject().put("role", role).put("content", msg.rawText))
            }

            val resolvedModel = config.modelName.trim().ifBlank { "gpt-4o-mini" }
            val wantsJson = systemPrompt.contains("json", ignoreCase = true) || messages.any { it.rawText.contains("json", ignoreCase = true) }

            // OpenRouter has its own field for the effort level, DeepSeek and Qwen a separate on/off switch; everyone else follows OpenAI.
            val isOpenRouter = hostOf(config) == OPENROUTER_HOST
            val isDeepSeek = hostOf(config) == DEEPSEEK_HOST
            val isQwenCloud = hostOf(config).endsWith(QWEN_CLOUD_DOMAIN)
            val offName = if (config.reasoningSupport.offIsMinimal) "minimal" else "none"

            suspend fun send(skip: Set<String>, choice: ReasoningChoice, limits: AnswerLimits): LlmHttp.Reply {
                val payload = JSONObject()
                    .put("model", resolvedModel)
                    .put("messages", msgArray)
                val streams = stream != null && FIELD_STREAM !in skip
                if (streams) payload.put(FIELD_STREAM, true)
                if (streams && FIELD_STREAM_OPTIONS !in skip) payload.put(FIELD_STREAM_OPTIONS, JSONObject().put("include_usage", true))
                config.sampling.forRequest(SamplingSupport.of(resolvedModel, choice), temperature)
                    .forEach { (param, value) -> if (param.field !in skip) payload.put(param.field, value) }
                if (wantsJson && FIELD_RESPONSE_FORMAT !in skip) {
                    payload.put(FIELD_RESPONSE_FORMAT, JSONObject().put("type", "json_object"))
                }
                // Without thinking DeepSeek stops at 8K tokens by default, which cuts long lessons and task sets off.
                // With thinking the thoughts count too, and long ones must leave room for the answer.
                if (isDeepSeek && choice != ReasoningChoice.ModelDefault && FIELD_MAX_TOKENS !in skip) {
                    payload.put(FIELD_MAX_TOKENS, if (choice == ReasoningChoice.Off) DEEPSEEK_MAX_TOKENS else DEEPSEEK_THINKING_MAX_TOKENS)
                }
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
                return http.execute(reqBuilder.build(), limits, stream.takeIf { streams })
            }

            // Models the app does not know may refuse a custom temperature and some servers do not know JSON mode:
            // drop exactly the field the error names and remember it.
            val endpoint = endpointKey(config)
            var skip = refusedFields[endpoint] ?: if (hostOf(config) in FIXED_SAMPLING_HOSTS) SamplingParam.entries.map { it.field }.toSet() else emptySet()
            val reply = withReasoning(config, stream) { choice, limits ->
                var answer = send(skip, choice, limits)
                while (answer.code == 400 || answer.code == 422) {
                    // "stream" is a part of its name, so this one is looked for first.
                    val refused = if (stream != null && FIELD_STREAM_OPTIONS !in skip && answer.body.contains(FIELD_STREAM_OPTIONS)) listOf(FIELD_STREAM_OPTIONS)
                    else OPTIONAL_FIELDS.filter { it !in skip && answer.body.contains(it) && (it != FIELD_STREAM || stream != null) && (it != FIELD_MAX_TOKENS || isDeepSeek) }
                    if (refused.isEmpty()) break
                    skip = skip + refused
                    answer = send(skip, choice, limits)
                    if (answer.isSuccessful) refusedFields[endpoint] = skip
                }
                answer
            }
            if (!reply.isSuccessful) {
                return Result.failure(AiErrors.http("API", reply.code, reply.body))
            }
            meter.read(stream, reply.body, StreamText.Format.OPENAI)
            val isStreamed = stream?.received == true
            val root = if (isStreamed) JSONObject() else JSONObject(reply.body)
            if (!config.reasoning.enabled) {
                val key = reasoningKey(config, ReasoningChoice.Off)
                if (if (isStreamed) stream?.hasThoughts == true else hasThoughts(root)) thoughtWhenOff.add(key) else thoughtWhenOff.remove(key)
            }
            if (isStreamed && stream != null) return stream.result()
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
