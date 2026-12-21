package com.example.data.ai

import com.example.engine.anatomy.AnatomyEmbedSpec
import com.example.engine.anatomy.AnatomyJsonCodec
import com.example.engine.anatomy.DeviceArchitectureType
import com.example.engine.topology.ModularTopologyEngine
import com.example.engine.topology.TopologyEngineContract
import com.example.engine.topology.TopologyQualityChecker
import com.example.model.ChallengeQuestion
import com.example.model.ChallengeType
import com.example.model.GameMode
import com.example.model.HopStatus
import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain
import com.example.model.QuizDifficulty
import com.example.model.TopologyGraph
import com.example.model.TopologyHop
import com.example.model.TopologyLinkStatus
import com.example.model.TopologyNodeType
import com.example.model.TopologyObjective
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

class LiveNetworkSimulatorClient(
    private val topologyEngine: TopologyEngineContract = ModularTopologyEngine(),
    private val subnetEngine: com.example.engine.subnet.SubnetEngineContract = com.example.engine.subnet.ModularSubnetEngine()
) {

    private val http = LlmHttp()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    internal companion object {
        /** Keep the opening scenario plus the most recent turns; cost and latency stay bounded. */
        const val MAX_HISTORY_MESSAGES = 16

        fun trimHistory(history: List<SimTurnMessage>): List<SimTurnMessage> {
            if (history.size <= MAX_HISTORY_MESSAGES) return history
            // Keep the opening request AND the first model reply: it carries the incident's fixed "hiddenState".
            return history.take(2) + history.takeLast(MAX_HISTORY_MESSAGES - 2)
        }

        private val CHANGE_COMMAND = Regex(
            "(conf(ig(ure)?)?\\s+t|\\bset\\b|^\\s*no\\s|\\bip\\s+(route|addr|link|rule)|ifconfig|route\\s+(add|del)|iptables|nft\\b|sysctl|systemctl|" +
                "\\bmtu\\b|vlan|shutdown|interface|router\\s|neighbor|allowed-ips|wg\\s+set|kubectl\\s+(apply|patch|edit|delete|rollout|scale)|" +
                "\\bclear\\b|reload|restart|\\benable\\b|\\bdisable\\b|commit|write\\s|Инженер изменил схему)",
            setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
        )

        /** True when the engineer actually changed something (config command or canvas edit), in history or now. */
        fun engineerMadeChange(history: List<SimTurnMessage>, current: String): Boolean =
            (history.filter { it.role == "user" }.map { it.rawText } + current).any { CHANGE_COMMAND.containsMatchIn(it) }

        const val DEFAULT_TEMPERATURE = 0.45
        /** Content generation benefits from more varied sampling than the deterministic simulator. */
        const val CREATIVE_TEMPERATURE = 0.9
        /** Tasks with computed answers (masks, indices, metrics) need a calmer sampling than free-form content. */
        const val TASK_TEMPERATURE = 0.65
        /** Independent solving pass: as deterministic as possible. */
        const val VERIFY_TEMPERATURE = 0.1
    }

    /**
     * Lists models available for the key: Gemini `GET /v1beta/models` (only those supporting
     * generateContent), OpenAI-compatible `GET {base}/models`.
     */
    suspend fun listModels(config: AiConfig): Result<List<String>> = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) return@withContext Result.failure(IllegalArgumentException("Сначала введите API-ключ"))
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
                        if (!reply.isSuccessful) error("Gemini HTTP ${reply.code}: ${extractApiError(reply.body)}")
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
                            .addHeader("Authorization", "Bearer ${config.apiKey.trim()}").get().build()
                    )
                    if (!reply.isSuccessful) error("API HTTP ${reply.code}: ${extractApiError(reply.body)}")
                    val arr = JSONObject(reply.body).optJSONArray("data") ?: JSONArray()
                    (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("id")?.takeIf { id -> id.isNotBlank() } }
                }
            }.filter { it.isNotBlank() }.distinct().sortedWith(compareBy({ !it.contains("pro") && !it.contains("flash") && !it.contains("gpt") }, { it }))
        }
    }

    /** Generic JSON-mode completion used by the assistant agent and content tools. */
    suspend fun completeJson(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(IllegalArgumentException("Настройте API-ключ и модель во вкладке «Лаборатория → Сеть AI»."))
        }
        callLlm(config, systemPrompt, messages, temperature).map { extractJsonObject(it) }
    }

    /**
     * Creates or rewrites any JSON-serialised content item (Wire Lab protocol, anatomy scenario, …):
     * the model gets the item's schema by example and must return an object of exactly that shape.
     */
    suspend fun transformContentJson(
        config: AiConfig,
        kindDescriptionRu: String,
        templateJson: String,
        instruction: String,
        editExisting: Boolean,
        extraRules: String = ""
    ): Result<String> {
        val system = """
            Ты — автор учебного контента для тренажёра сетевых инженеров NetOps Arena.
            Тип объекта: $kindDescriptionRu.
            Отвечай ОДНИМ JSON-объектом той же структуры, что и образец: те же ключи и типы значений.
            Пиши по-русски, технически точно (реальные RFC, форматы заголовков, команды вендоров).
            $extraRules
        """.trimIndent()
        val user = buildString {
            appendLine(if (editExisting) "Текущий объект (доработай его по заданию, сохрани id):" else "Образец структуры (создай НОВЫЙ объект с новым id и новым содержанием):")
            appendLine(templateJson)
            appendLine()
            append("Задание: ").append(instruction.ifBlank { if (editExisting) "улучши и дополни" else "придумай полезный объект" })
        }
        return completeJson(config, system, listOf(SimTurnMessage("user", user)), CREATIVE_TEMPERATURE)
    }

    /** Architect-level review: rubric-based critique of a player's topology against requirements. */
    suspend fun reviewTopologyDesign(
        config: AiConfig,
        graphJson: String,
        requirements: String,
        levelTitle: String
    ): Result<DesignReview> {
        val system = """
            Ты — ведущий сетевой архитектор и проводишь ревью схемы кандидата уровня $levelTitle.
            Оцени по рубрике (каждый критерий 0–5): отказоустойчивость, масштабируемость, безопасность,
            простота эксплуатации, соответствие требованиям. Будь конкретен: ссылайся на узлы и линки схемы.
            Ответ строго JSON:
            {"score": 0-100, "verdict": "1-2 предложения", "criteria": [{"name": "...", "score": 0-5, "comment": "..."}],
             "risks": ["..."], "improvements": ["..."]}
        """.trimIndent()
        val user = "Требования: ${requirements.ifBlank { "не заданы — оцени общую инженерную адекватность" }}\n\nСхема (JSON):\n$graphJson"
        return completeJson(config, system, listOf(SimTurnMessage("user", user))).mapCatching { raw ->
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
            return@withContext Result.failure(IllegalArgumentException("Укажите API-ключ и имя модели"))
        }
        val sys = "You are a connectivity check endpoint. Reply strictly with: PONG_OK"
        val res = callLlm(
            config = config,
            systemPrompt = sys,
            messages = listOf(SimTurnMessage("user", "PING"))
        )
        res.map { "Подключение успешно (${config.modelName})" }
    }

    suspend fun startIncidentSimulation(
        config: AiConfig,
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String
    ): Result<SimStepPayload> = withContext(Dispatchers.IO) {
        val systemPrompt = buildSystemPrompt(difficulty, focusLabel, playerContextSummary)
        val userStartPrompt = """
            Сгенерируй новый реалистичный сетевой инцидент для симуляции.
            Фокус/тема: $focusLabel.
            Уровень сложности: ${difficulty.titleRu} (${difficulty.descriptionRu}).
            Контекст прогресса игрока: $playerContextSummary.
            
            Сформируй стартовое состояние сети в строгом JSON без пояснений снаружи:
            {
              "incidentTitle": "INC-XXXX: краткое название",
              "alertSummary": "2-3 предложения: жалобы сервисов и алерты мониторинга без раскрытия скрытой причины",
              "terminalOutput": "начальный вывод syslog/мониторинга на jumpbox",
              "networkEventNote": "доступные узлы для диагностики, например R1, SW1, FW1, SRV1",
              "topology": [
                {"label": "Client", "role": "10.10.1.50", "status": "OK"},
                {"label": "SW-LEAF", "role": "VLAN 20", "status": "OK"},
                {"label": "R1-CORE", "role": "BGP AS65010", "status": "OK"},
                {"label": "Service", "role": "10.90.0.10", "status": "OK"}
              ],
              "topologyGraph": {
                "title": "Схема стенда",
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
              "hiddenState": {"rootCause": "истинная первопричина (одно-два предложения)", "faultyDevice": "id/имя узла", "expectedFix": "какая правка устраняет сбой", "falseTrails": ["ложный след 1"]},
              "incidentResolved": false,
              "postMortemVerdict": ""
            }
            hiddenState зафиксируй сейчас и не меняй до конца сессии: он скрыт от инженера, но на нём держится вся последующая симуляция.
        """.trimIndent()

        callLlm(config, systemPrompt, listOf(SimTurnMessage("user", userStartPrompt)))
            .map { raw -> parseSimPayload(raw, fallbackTitle = "Живая сеть: $focusLabel") }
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
            Инженер СДАЁТ тикет и просит финальный разбор. Сдача — это не решение.
            Поставь incidentResolved: true ТОЛЬКО если первопричина уже была фактически устранена командами
            инженера в истории выше (конфигурацией или правкой схемы), и сеть сейчас работает. Если исправления
            не было, оно неполное или ты сомневаешься — incidentResolved: false.
            Оцени все его команды и гипотезу/исправления, раскрой истинную первопричину сбоя и укажи что сделано хорошо или ошибочно.
            Верни строгий JSON: {"incidentTitle": "...", "alertSummary": "...", "terminalOutput": "", "networkEventNote": "",
            "topology": [], "suggestedCommands": [], "incidentResolved": false, "postMortemVerdict": "подробный разбор: первопричина, что сделано верно, что пропущено, как надо было"}
            """.trimIndent()
        } else {
            """
            Выполни команду/действие инженера на симулируемой сети: "$commandOrAction".
            Веди себя как реальное сетевое оборудование (Cisco/FRR/Linux/K8s/WireGuard):
            - На команды чтения (show, ip, ss, ping, mtr, tcpdump, dig, wg) выдавай правдоподобный технический вывод CLI с текущими счётчиками и симптомами.
            - На команды конфигурации/исправления (conf t, ip route, mtu, allowed-ips, networkpolicy, firewall) реально измени состояние симулируемой сети! Если причина устранена, обнови статусы в topology на OK и поставь incidentResolved: true, а если правка неполная или вредная — покажи новый побочный эффект!
            - Не подсказывай ответ напрямую, пока инженер не починит проблему или не сдаст тикет.
            Верни строгий JSON:
            {
              "incidentTitle": "текущий тикет",
              "alertSummary": "актуальный статус сервисов",
              "terminalOutput": "вывод CLI для введённой команды",
              "networkEventNote": "краткая реакция сети / syslog",
              "topology": [{"label": "...", "role": "...", "status": "OK|SUSPECT|FAIL"}],
              "topologyGraph": {"title": "...", "nodes": [{"id": "...", "label": "...", "role": "...", "type": "ROUTER|SWITCH|FIREWALL|SERVER|CLIENT|CLOUD", "status": "OK|SUSPECT|FAIL", "config": {"managementIp": "...", "mtu": 1500, "adminUp": true}}], "links": [{"id": "...", "from": "...", "to": "...", "label": "10G", "cost": 10, "status": "UP|DEGRADED|DOWN|BLOCKED"}]},
              "suggestedCommands": ["3-4 логичные следующие команды"],
              "incidentResolved": false,
              "postMortemVerdict": "заполняй только если incidentResolved == true"
            }
            """.trimIndent()
        }

        val fullHistory = trimHistory(history) + SimTurnMessage("user", instructionSuffix)
        callLlm(config, systemPrompt, fullHistory)
            .map { raw -> parseSimPayload(raw, fallbackTitle = "Живая сеть") }
            .map { payload ->
                // The model must not declare victory for a network the engineer never touched.
                if (payload.incidentResolved && !requestFinalPostMortem && !engineerMadeChange(history, commandOrAction)) {
                    payload.copy(incidentResolved = false)
                } else payload
            }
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
            return@withContext Result.failure(
                IllegalArgumentException("Сначала укажите API-ключ и модель во вкладке «Сеть AI».")
            )
        }
        val sys = QuizPrompts.quizSystemPrompt()
        val userPrompt = QuizPrompts.quizUserPrompt(
            count = count,
            difficulty = difficulty,
            focusLabel = focusLabel,
            playerContextSummary = playerContextSummary,
            angle = QuizPrompts.CREATIVE_ANGLES.random(),
            avoidTitles = avoidTitles
        )

        callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt)), temperature = TASK_TEMPERATURE)
            .fold(
                onSuccess = { raw ->
                    parseAiQuizQuestions(raw, modelLabel = config.modelName).mapCatching { list -> verifyQuestions(config, list) }
                },
                onFailure = { Result.failure(it) }
            )
    }

    /**
     * Second pass for EXACT_INPUT tasks: the model solves each task WITHOUT seeing the expected answer. A task whose
     * independent solution does not match any expected answer is dropped (the author's answer key is probably wrong).
     * If the verifier itself fails (network, parse), the task is kept, so verification never blocks generation.
     * Throws only when every task was rejected.
     */
    internal suspend fun verifyQuestions(config: AiConfig, questions: List<ChallengeQuestion>): List<ChallengeQuestion> {
        val kept = questions.filter { q ->
            // Engine-computed answers (SUBNET_CALC) are exact by construction; the model must not second-guess them.
            if (q.challengeType != ChallengeType.EXACT_INPUT || q.expectedAnswers.isEmpty() || q.id.startsWith("gen_ai_calc_")) return@filter true
            val solved = solveExactInput(config, q) ?: return@filter true
            QuizVerifier.matches(solved, q.expectedAnswers)
        }
        if (kept.isEmpty() && questions.isNotEmpty()) {
            error("Проверка ответов ИИ отклонила все задачи (ответ не сошёлся при независимом решении). Попробуйте ещё раз.")
        }
        return kept
    }

    private suspend fun solveExactInput(config: AiConfig, q: ChallengeQuestion): String? {
        val system = "Ты — сетевой инженер. Реши задачу и верни JSON {\"answer\": \"...\"} с единственным точным ответом в формате, который просит условие. Без пояснений."
        val user = buildString {
            appendLine("Задача: ${q.title}")
            appendLine(q.scenario)
            q.cliOutput?.takeIf { it.isNotBlank() }?.let { appendLine("Вывод:\n$it") }
            if (q.inputHint.isNotBlank()) appendLine("Формат ответа: ${q.inputHint}")
        }
        val raw = callLlm(config, system, listOf(SimTurnMessage("user", user)), temperature = VERIFY_TEMPERATURE).getOrNull() ?: return null
        return runCatching { JSONObject(extractJsonObject(raw)).optString("answer") }.getOrNull()?.takeIf { it.isNotBlank() }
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
            return@withContext Result.failure(
                IllegalArgumentException("Сначала укажите API-ключ и модель во вкладке «Сеть AI».")
            )
        }
        val cleanPrompt = requirementsPrompt.trim().ifBlank {
            "Построить отказоустойчивую корпоративную сеть с DMZ Firewall и резервированием маршрутов"
        }
        val sys = QuizPrompts.topologyBuildSystemPrompt()

        val diffBadge = when (difficulty) {
            QuizDifficulty.L1_NOC -> "L1 (Базовый NOC)"
            QuizDifficulty.L2_MIDDLE -> "L2 (Middle NetOps)"
            QuizDifficulty.L3_SENIOR -> "L3 (Senior Architect)"
            QuizDifficulty.ADAPTIVE -> "L2-L3 (Практический инжиниринг)"
        }
        val topologyLevelRules = when (difficulty) {
            QuizDifficulty.L1_NOC -> "Junior: 3–5 узлов, одно требование связности или изоляции, подсказка hintRu обязательна."
            QuizDifficulty.L2_MIDDLE -> "Middle: 5–8 узлов, 2–3 требования (связность + изоляция или резервирование N+1)."
            QuizDifficulty.L3_SENIOR -> "Senior: 7–12 узлов, 3–5 требований (N+1, бюджет метрики, обязательный транзит через FW, параметры конфигурации), hintRu пустой."
            QuizDifficulty.ADAPTIVE -> ""
        }
        val userPrompt = topologyEngine.buildTopologyChallengePromptTemplate(
            requirementsPrompt = cleanPrompt,
            buildFromScratch = buildFromScratch,
            difficultyBadge = diffBadge
        ) + if (topologyLevelRules.isNotBlank()) "\nМасштаб по уровню: $topologyLevelRules" else ""

        callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt)), temperature = CREATIVE_TEMPERATURE)
            .fold(
                onSuccess = { raw ->
                    parseAiTopologyChallenge(
                        raw = raw,
                        modelLabel = config.modelName,
                        buildFromScratch = buildFromScratch,
                        categoryIdHint = categoryIdHint,
                        topicIdHint = topicIdHint
                    )
                },
                onFailure = { Result.failure(it) }
            )
    }

    fun parseAiTopologyChallenge(
        raw: String,
        modelLabel: String,
        buildFromScratch: Boolean = true,
        categoryIdHint: String = "ROUTING_L3",
        topicIdHint: String = "top_ecmp_clos"
    ): Result<ChallengeQuestion> {
        return try {
            val cleaned = extractJsonObject(raw)
            val root = JSONObject(cleaned)
            val item = root.optJSONArray("questions")?.optJSONObject(0) ?: root

            val title = item.optString("title").trim().ifBlank { "Проектирование сетевой топологии" }
            val scenario = item.optString("scenario").trim().ifBlank {
                "Постройте и настройте сетевую топологию в соответствии с архитектурными требованиями."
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
                ?: return Result.failure(IllegalStateException("ИИ не вернул блок topologyGraph"))
            var graph = topologyEngine.autoLayout(topologyEngine.parseGraphObject(graphObj, fallbackTitle = title))
            if (graph.nodes.size < 2) {
                return Result.failure(IllegalStateException("Топология задачи должна содержать минимум 2 опорных узла"))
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
                    .ifBlank { "Проверьте выполнение всех архитектурных инвариантов топологии и конфигураций узлов." },
                standardRef = item.optString("standardRef").trim()
                    .ifBlank { "AI Topology Architect ($modelLabel)" },
                sourceLabel = "AI ($modelLabel)"
            )
            Result.success(question)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Ошибка разбора AI-задачи на топологию: ${e.message}"))
        }
    }

    fun parseAiQuizQuestions(raw: String, modelLabel: String): Result<List<ChallengeQuestion>> {
        return try {
            val cleaned = extractJsonObject(raw)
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
                    val postMortem = obj.optString("postMortem").ifBlank { "Проверьте вывод CLI и стандарт RFC." }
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
                            if (pairs.size >= 2) {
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
                            if (opts.size >= 3 && order.size == opts.size && order.all { it in opts.indices } && order.distinct().size == opts.size) {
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
                                        inputHint = obj.optString("inputHint", "Введите точный ответ"),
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
                Result.failure(IllegalStateException("Нейросеть не вернула ни одной валидной задачи. Попробуйте ещё раз или смените модель"))
            } else {
                Result.success(parsed)
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Ошибка разбора AI-квиза: ${e.message}"))
        }
    }

    suspend fun generateCurriculumPack(
        config: AiConfig,
        topicPrompt: String,
        targetCategoryId: String,
        targetCategoryTitle: String,
        createNewCategory: Boolean,
        tier: Int
    ): Result<ImportedCurriculumPackDto> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(
                IllegalArgumentException("Сначала настройте API-ключ во вкладке «Сеть AI».")
            )
        }
        val sys = """
            Ты — Principal Network Architect и автор сложных технических тренажёров для сетевых инженеров.
            Создавай глубокие, практические кейсы по протоколам (включая заголовки пакетов, битовые поля, флаги, hex/tcpdump, RFC, FRR/Cisco/Linux/eBPF), а также полноценный учебный раздел для «Справки» с реальными первоисточниками (RFC, IEEE, документация ядра Linux, IETF/OpenConfig).
            Тебе даётся свобода в выборе ракурса, вендора, артефактов и подачи материала; ограничения только технические: задачи проверяет код, поэтому допустимы лишь типы EXACT_INPUT, MATCH_PAIRS, ORDERED_SEQUENCE и TOPOLOGY_FAULT_TAP (выбор из готовых вариантов A/B/C/D приложение не оценивает), а ответ должен быть один JSON-объект без текста вокруг.
        """.trimIndent()

        val catInstruction = if (createNewCategory) {
            "Создай НОВУЮ категорию в блоке \"category\" с латинским id (например \"CAT_${CurriculumTransfer.slugify(topicPrompt).uppercase()}\"), русским titleRu, shortCode (до 10 символов) и subtitleRu."
        } else {
            "Используй существующую категорию categoryId = \"$targetCategoryId\" ($targetCategoryTitle). Блок \"category\" в JSON опусти или поставь null."
        }

        val userPrompt = """
            Сгенерируй учебный модуль уровня Tier $tier по теме: "$topicPrompt".
            $catInstruction
            Обязательно включи блок "article" для экрана «Справка» — с подробным разбором протокола, CLI/пакетной шпаргалкой, ключевыми выводами, списком первоисточников ("sources": минимум 2-4 авторитетных стандарта RFC/IEEE/vendor docs), И пошаговой схемой процессов внутри коммутатора/маршрутизатора "anatomyEmbed" (используй строго componentId из каталога: ${AnatomyJsonCodec.buildPromptComponentCatalog()}).
            Сформируй от 4 до 8 глубоких вопросов по модулю. Набор типов выбирай сам из EXACT_INPUT, MATCH_PAIRS и ORDERED_SEQUENCE, размерность (число пар и шагов, допустимых ответов) тоже на твоё усмотрение. Обязательны лишь два условия: вопросы должны проверять понимание (а не зубрёжку констант), и хотя бы один из них должен быть диагностическим разбором реального артефакта (CLI, tcpdump, hex, лог).
            Ответ в EXACT_INPUT не должен содержаться в условии, expectedAnswers перечисляет все разумные записи одного ответа.

            Формат JSON:
            ${CurriculumTransfer.buildExternalAiPromptTemplate(topicPrompt, targetCategoryId)}
        """.trimIndent()

        callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt)), temperature = CREATIVE_TEMPERATURE)
            .fold(
                onSuccess = { raw ->
                    CurriculumTransfer.parseCurriculumPackJson(
                        rawText = raw,
                        fallbackCategoryId = targetCategoryId,
                        sourceLabel = "AI (${config.modelName})"
                    )
                },
                onFailure = { Result.failure(it) }
            )
    }

    suspend fun generateAnatomyEmbedForArticle(
        config: AiConfig,
        articleTitle: String,
        articleSummary: String,
        preferredType: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2,
        customInstruction: String = ""
    ): Result<AnatomyEmbedSpec> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(
                IllegalArgumentException("Настройте API-ключ и модель во вкладке «Сеть AI».")
            )
        }
        val sys = """
            Ты — Hardware ASIC & Control-Plane Architect.
            Создавай точные интерактивные схемы прохождения пакета внутри сетевых устройств (ASIC Data Plane, TCAM/CAM, CoPP, Control Plane CPU) для встраивания в технический справочник.
            Используй ТОЛЬКО реальные componentId из следующего каталога блоков:
            ${AnatomyJsonCodec.buildPromptComponentCatalog()}
            Всегда возвращай СТРОГО валидный JSON-объект без пояснений снаружи.
        """.trimIndent()

        val extraNote = if (customInstruction.isNotBlank()) "Дополнительное требование: $customInstruction." else ""
        val userPrompt = """
            Сделай интерактивную схему "анатомия процессов внутри коммутатора/устройства" для статьи справочника:
            Название: "$articleTitle"
            Контекст: "$articleSummary"
            Предпочтительная архитектура: ${preferredType.name} (или выбери SWITCH_L2 / ROUTER_L3 / MULTILAYER_SWITCH под тему).
            $extraNote
            Сделай 4–6 последовательных шагов (steps), 1–2 аппаратные таблицы (hardwareTables) и 1 контрольный вопрос (checkTargetComponentId).
            Верни строгий JSON формата:
            {
              "architectureType": "${preferredType.name}",
              "customTitleRu": "Краткое название схемы для статьи",
              "scenario": {
                "titleRu": "Название процесса",
                "subtitleRu": "Краткое техническое резюме",
                "outcome": "FAST_PATH|CPU_PUNT|FLOOD|DROP",
                "steps": [
                  {
                    "componentId": "sw_phy_in",
                    "actionTitleRu": "Заголовок шага",
                    "detailRu": "Подробное техническое действие на кристалле/CPU",
                    "packetBadge": "RX/HIT/DROP",
                    "l2HeaderSummary": "L2 состояние",
                    "l3HeaderSummary": "L3/Control состояние",
                    "pathKind": "FAST_PATH|CPU_PUNT|FLOOD|DROP",
                    "stepLatencyNs": 90
                  }
                ],
                "hardwareTables": [
                  {
                    "tableTitleRu": "Аппаратная таблица",
                    "columns": ["Col1", "Col2", "Col3"],
                    "rows": [{"cells": ["Val1", "Val2", "Val3"], "isHighlighted": true, "isAlert": false}]
                  }
                ],
                "checkQuestionRu": "Нажмите на блок схемы, который...",
                "checkTargetComponentId": "sw_cam",
                "checkExplanationRu": "Инженерное пояснение роли блока"
              }
            }
        """.trimIndent()

        callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt)))
            .fold(
                onSuccess = { raw -> AnatomyJsonCodec.parseAnatomyEmbedJson(raw, fallbackType = preferredType) },
                onFailure = { Result.failure(it) }
            )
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
            return@withContext Result.failure(
                IllegalArgumentException("Настройте API-ключ и модель во вкладке «Сеть AI».")
            )
        }
        if (preferredType == ChallengeType.TOPOLOGY_BUILD) {
            val diffEnum = when (difficulty.coerceIn(1, 3)) {
                1 -> QuizDifficulty.L1_NOC
                3 -> QuizDifficulty.L3_SENIOR
                else -> QuizDifficulty.L2_MIDDLE
            }
            val combinedPrompt = buildString {
                append(instructionPrompt.ifBlank { "Построить отказоустойчивую топологию по требованиям (${domain.titleRu})" })
                existingQuestion?.let { q ->
                    append(". Контекст текущей задачи: «${q.title}» — ${q.scenario}")
                }
            }
            return@withContext generateTopologyChallenge(
                config = config,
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
                    sourceLabel = "AI (${config.modelName})"
                )
            }
        }

        val effectiveType = preferredType
        val sys = QuizPrompts.singleQuestionSystemPrompt()

        val existingBlock = existingQuestion?.let { q ->
            """
            ТЕКУЩАЯ ЗАДАЧА ДЛЯ ПЕРЕРАБОТКИ:
            - id: ${q.id}
            - тип: ${q.challengeType.name}
            - сложность: L${q.difficulty}
            - заголовок: ${q.title}
            - сценарий: ${q.scenario}
            - cliOutput: ${q.cliOutput.orEmpty()}
            - ответ/данные: ${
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
        } ?: "СОЗДАНИЕ НОВОЙ ЗАДАЧИ С НУЛЯ."

        val userPrompt = """
            $existingBlock

            Задание редактора: "$instructionPrompt"
            Параметры:
            - domain: ${domain.name}
            - challengeType: ${effectiveType.name}
            - difficulty: ${difficulty.coerceIn(1, 3)}
            Правила уровня (обязательны):
            ${com.example.model.LevelPolicy.of(when (difficulty.coerceIn(1, 3)) { 1 -> com.example.model.EngineerLevel.JUNIOR; 2 -> com.example.model.EngineerLevel.MIDDLE; else -> com.example.model.EngineerLevel.SENIOR }).taskRubricRu}
            Верни ровно 1 задачу в JSON {"questions": [ ... ]}.
        """.trimIndent()

        callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt)), temperature = CREATIVE_TEMPERATURE)
            .fold(
                onSuccess = { raw ->
                    parseAiQuizQuestions(raw, modelLabel = config.modelName).map { list ->
                        val q = list.first()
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
                },
                onFailure = { Result.failure(it) }
            )
    }

    suspend fun generateTopologyGraph(
        config: AiConfig,
        architecturePrompt: String
    ): Result<TopologyGraph> = withContext(Dispatchers.IO) {
        if (!config.isConfigured) {
            return@withContext Result.failure(
                IllegalArgumentException("Настройте API-ключ во вкладке «Сеть AI», либо используйте импорт JSON.")
            )
        }
        val sys = """
            Ты — Principal Network Architect, проектирующий 2D-топологии сетей (Clos, BGP, DMZ, Campus L2/L3, WireGuard, Kubernetes/VXLAN, multi-site WAN) с параметрами устройств (config: managementIp, vlanId, stpPriority, mtu, ospfArea, bgpAsn, firewallPolicy, adminUp, customSettings) и именами интерфейсов на каждом конце линка.
            Твоя схема обязана точно соответствовать описанию: все упомянутые устройства, сегменты, каналы и требования к резервированию присутствуют, схема связная и реалистичная, а не примитивная цепочка.
            Всегда возвращай СТРОГО валидный JSON-объект с узлами и линками, без пояснений снаружи.
        """.trimIndent()
        val userPrompt = topologyEngine.buildTopologyDrawPromptTemplate(architecturePrompt)
        val checker = TopologyQualityChecker()
        val parse = { raw: String ->
            topologyEngine.fromJson(raw, fallbackTitle = architecturePrompt.take(36))
        }

        val first = callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt)), temperature = 0.7)
        val firstRaw = first.getOrElse { return@withContext Result.failure(it) }
        val firstGraph = parse(firstRaw)
        val firstIssues = firstGraph.getOrNull()?.let { checker.check(it, architecturePrompt).issues }
            ?: listOf("Ответ не удалось разобрать как JSON топологии: ${firstGraph.exceptionOrNull()?.message.orEmpty()}")
        if (firstIssues.isEmpty()) return@withContext firstGraph

        // One repair round: show the model exactly what is wrong with its own answer.
        val feedback = buildString {
            appendLine("Твой предыдущий вариант не соответствует запросу. Найденные проблемы:")
            firstIssues.forEach { appendLine("• $it") }
            appendLine()
            appendLine("Исправь и верни ПОЛНЫЙ новый JSON (а не только изменения) по тому же формату.")
        }
        val retry = callLlm(
            config, sys,
            listOf(
                SimTurnMessage("user", userPrompt),
                SimTurnMessage("assistant", firstRaw),
                SimTurnMessage("user", feedback)
            ),
            temperature = 0.7
        )
        val retryGraph = retry.getOrNull()?.let(parse)
        val retryIssues = retryGraph?.getOrNull()?.let { checker.check(it, architecturePrompt).issues }
        when {
            retryGraph == null || retryGraph.isFailure -> firstGraph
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
            return@withContext Result.failure(
                IllegalArgumentException("Настройте API-ключ во вкладке «Сеть AI», чтобы генерировать и редактировать статьи с помощью ИИ.")
            )
        }
        val catalog = AnatomyJsonCodec.buildPromptComponentCatalog()
        val sys = """
            Ты — Principal Network Architect & Technical Author.
            Пиши глубокие, точные статьи по теории компьютерных сетей (L1–L7, RFC, заголовки, таймеры, алгоритмы) и внутреннему устройству сетевых устройств (ASIC, CAM/TCAM, MMU, FIB/RIB, CoPP, Conntrack, NGFW/LB).
            Возвращай СТРОГО валидный JSON-объект без пояснений снаружи.
        """.trimIndent()

        val existingBlock = existingArticle?.let { art ->
            """
            РЕЖИМ РЕДАКТИРОВАНИЯ СУЩЕСТВУЮЩЕЙ СТАТЬИ:
            - section: ${art.section.name}
            - title: ${art.title}
            - summary: ${art.summary}
            - cliSnippet: ${art.cliSnippet}
            - keyPoints: ${art.keyPoints.joinToString(" | ")}
            - sources: ${art.sources.joinToString(" | ")}
            """.trimIndent()
        } ?: "СОЗДАНИЕ НОВОЙ СТАТЬИ С НУЛЯ."

        val anatomyInstruction = if (includeAnatomyEmbed) {
            """
            Дополнительно сгенерируй объект "anatomyEmbed" (внутренняя аппаратная схема SWITCH_L2, ROUTER_L3 или MULTILAYER_SWITCH с прохождением пакета по 3-5 шагам и hardwareTables).
            Допустимые блоки ASIC/CPU:
            $catalog
            """.trimIndent()
        } else {
            """Поле "anatomyEmbed" можно опустить (null)."""
        }

        val userPrompt = """
            $existingBlock

            Запрос инженера: "$instructionPrompt"
            Целевой раздел: ${targetSection.name} (${targetSection.titleRu})
            Домен: ${domain.name} (${domain.titleRu})
            $anatomyInstruction

            Верни JSON формата:
            {
              "section": "${targetSection.name}",
              "title": "Чёткий инженерный заголовок",
              "summary": "Подробное, связное объяснение теории/архитектуры (4-8 предложений: механика, отличия, узкие места, RFC/IEEE контекст).",
              "cliSnippet": "# Диагностические команды CLI / схема инкапсуляции / фильтры tcpdump",
              "keyPoints": ["Тезис 1", "Тезис 2", "Тезис 3", "Тезис 4"],
              "sources": ["RFC XXXX — ...", "IEEE / Vendor Architecture Doc"],
              "anatomyEmbed": { ... }
            }
        """.trimIndent()

        callLlm(config, sys, listOf(SimTurnMessage("user", userPrompt)))
            .fold(
                onSuccess = { raw ->
                    try {
                        val clean = CurriculumTransfer.extractJsonObject(raw)
                        val root = JSONObject(clean)
                        val title = root.optString("title").trim()
                            .ifBlank { existingArticle?.title ?: instructionPrompt.take(48) }
                        val summary = root.optString("summary").trim()
                            .ifBlank { existingArticle?.summary ?: "Теоретическая справка" }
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
                        Result.failure(IllegalArgumentException("Ошибка разбора статьи от ИИ: ${e.message}"))
                    }
                },
                onFailure = { Result.failure(it) }
            )
    }

    private fun buildSystemPrompt(
        difficulty: QuizDifficulty,
        focusLabel: String,
        playerContextSummary: String
    ): String = """
        Ты — симулятор реальной продакшн-сети "Живая сеть" (NOC Lab) для сетевого инженера.
        Твоя задача — моделировать поведение настоящих сетевых устройств (Linux iproute2/netfilter, Cisco IOS/NX-OS, FRR/BGP/OSPF, VXLAN/EVPN, Cilium eBPF, WireGuard, DNS/QUIC) и отвечать реалистичным выводом терминала на русском/техническом CLI.
        Учитывай уровень: ${difficulty.titleRu} и профиль игрока ($playerContextSummary). Фокус: $focusLabel.
        ${QuizPrompts.levelRubric(difficulty)?.let { "Правила уровня для инцидента и вывода CLI:\n$it" } ?: ""}
        ${if (difficulty == QuizDifficulty.L3_SENIOR) "Senior: в suggestedCommands не подсказывай путь к причине — давай только общие команды осмотра." else ""}
        Первый твой ответ в истории содержит hiddenState (скрытая первопричина). Он неизменен: не придумывай другую причину, не «чини» сеть сам; состояние меняется только командами инженера, а выводы show/ping/логи должны быть согласованы с hiddenState и с уже выполненными правками.
        Всегда отвечай валидным JSON-объектом без лишнего текста до и после JSON.
        Поле status в topology может быть только: "OK", "SUSPECT" или "FAIL".
    """.trimIndent()

    private suspend fun callLlm(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE
    ): Result<String> {
        return when (config.provider) {
            AiProvider.GEMINI -> callGemini(config, systemPrompt, messages, temperature)
            AiProvider.OPENAI_COMPATIBLE -> callOpenAiCompatible(config, systemPrompt, messages, temperature)
        }
    }

    private suspend fun callGemini(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE
    ): Result<String> {
        return try {
            val base = config.baseUrl.trimEnd('/')
            val url = "$base/v1beta/models/${config.modelName.trim()}:generateContent"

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

            val payload = JSONObject()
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
                )

            val request = Request.Builder()
                .url(url)
                .addHeader("x-goog-api-key", config.apiKey.trim())
                .post(payload.toString().toRequestBody(jsonMediaType))
                .build()

            val reply = http.execute(request)
            if (!reply.isSuccessful) {
                return Result.failure(IllegalStateException("Gemini HTTP ${reply.code}: ${extractApiError(reply.body)}"))
            }
            extractGeminiText(reply.body)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: java.io.InterruptedIOException) {
            Result.failure(IllegalStateException("Gemini не ответил вовремя (модель долго думает). Попробуйте ещё раз или модель полегче.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun callOpenAiCompatible(
        config: AiConfig,
        systemPrompt: String,
        messages: List<SimTurnMessage>,
        temperature: Double = DEFAULT_TEMPERATURE
    ): Result<String> {
        return try {
            val rawBase = config.baseUrl.trim().trimEnd('/')
            val url = if (rawBase.endsWith("/chat/completions")) rawBase else "$rawBase/chat/completions"

            val msgArray = JSONArray()
            msgArray.put(JSONObject().put("role", "system").put("content", systemPrompt))
            messages.forEach { msg ->
                val role = if (msg.role == "model") "assistant" else "user"
                msgArray.put(JSONObject().put("role", role).put("content", msg.rawText))
            }

            val resolvedModel = config.modelName.trim().ifBlank { "gpt-4o-mini" }
            val payload = JSONObject()
                .put("model", resolvedModel)
                .put("messages", msgArray)
                .put("temperature", temperature)

            val reqBuilder = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody(jsonMediaType))
            if (config.apiKey.isNotBlank()) {
                reqBuilder.addHeader("Authorization", "Bearer ${config.apiKey.trim()}")
            }
            val request = reqBuilder.build()

            val reply = http.execute(request)
            if (!reply.isSuccessful) {
                return Result.failure(IllegalStateException("API HTTP ${reply.code}: ${extractApiError(reply.body)}"))
            }
            val root = JSONObject(reply.body)
            val text = root.optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                .orEmpty()
            if (text.isBlank()) {
                Result.failure(IllegalStateException("Пустой ответ от модели"))
            } else {
                Result.success(text)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.message ?: "Ошибка сети", e))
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
            val hint = when (reason) {
                "MAX_TOKENS" -> " — модель исчерпала лимит токенов (часто уходит на размышления)"
                "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST" -> " — ответ заблокирован фильтром"
                null -> ""
                else -> ""
            }
            error("Пустой ответ от модели Gemini" + (reason?.let { " ($it)$hint" } ?: ""))
        }
        text
    }

    private fun extractApiError(body: String): String {
        return try {
            val obj = JSONObject(body)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: body.take(180)
        } catch (_: Exception) {
            body.take(180)
        }
    }

    fun parseSimPayload(raw: String, fallbackTitle: String): SimStepPayload {
        val jsonStr = extractJsonObject(raw)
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
                alertSummary = "Ответ получен в текстовом режиме терминала",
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

    private fun extractJsonObject(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        return if (start >= 0 && end > start) {
            cleaned.substring(start, end + 1)
        } else {
            cleaned
        }
    }
}
