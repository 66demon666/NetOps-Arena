package com.example.data.ai

import com.example.engine.anatomy.AnatomyJsonCodec
import com.example.engine.anatomy.DeviceArchitectureType
import com.example.model.ChallengeType
import com.example.model.ManualSection
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class CurriculumCategoryDto(
    val id: String,
    val titleRu: String,
    val shortCode: String,
    val subtitleRu: String,
    val sourceLabel: String = "Manual"
)

data class CurriculumTopicDto(
    val id: String,
    val categoryId: String,
    val tier: Int,
    val titleRu: String,
    val shortLabel: String,
    val descriptionRu: String,
    val prerequisitesCsv: String = "",
    val linkedProtocolId: String? = null,
    val sourceLabel: String = "Manual"
)

data class CurriculumQuestionDto(
    val id: String,
    val categoryId: String,
    val topicId: String,
    val difficulty: Int,
    val challengeTypeName: String,
    val title: String,
    val scenario: String,
    val cliOutput: String? = null,
    val optionsJson: String = "[]",
    val correctIndex: Int = 0,
    val correctIndicesCsv: String = "",
    val expectedAnswersJson: String = "[]",
    val inputHint: String = "",
    val correctOrderCsv: String = "",
    val topologyJson: String = "",
    val postMortem: String,
    val standardRef: String,
    val sourceLabel: String = "AI"
)

data class CurriculumArticleDto(
    val id: String,
    val categoryId: String,
    val topicId: String,
    val sectionName: String = "GUIDE",
    val title: String,
    val summary: String,
    val cliSnippet: String,
    val keyPointsJson: String = "[]",
    val sourcesJson: String = "[]",
    val anatomyEmbedJson: String = "",
    val sourceLabel: String = "AI"
)

data class ImportedCurriculumPackDto(
    val category: CurriculumCategoryDto?,
    val topic: CurriculumTopicDto,
    val questions: List<CurriculumQuestionDto>,
    val article: CurriculumArticleDto? = null
)

object CurriculumTransfer {

    fun buildExternalAiPromptTemplate(topicQuery: String, categoryIdHint: String): String = """
Сгенерируй учебный модуль для сетевого инженера уровня Mid/Senior по теме: "$topicQuery".
ВАЖНО: Никаких вопросов с выбором вариантов ответа! Используй только интерактивные типы: EXACT_INPUT, MATCH_PAIRS, ORDERED_SEQUENCE и TOPOLOGY_BUILD.
Вопросы НЕ должны содержать ответ или числовые подсказки к нему прямо в формулировке сценария или в inputHint.
Верни СТРОГО валидный JSON-объект без пояснений до и после JSON:
{
  "category": {
    "id": "$categoryIdHint",
    "titleRu": "Название категории (если новая)",
    "shortCode": "КОД/8",
    "subtitleRu": "Ключевые технологии категории"
  },
  "topic": {
    "id": "top_custom_${slugify(topicQuery)}",
    "categoryId": "$categoryIdHint",
    "tier": 2,
    "titleRu": "$topicQuery",
    "shortLabel": "${topicQuery.take(12)}",
    "descriptionRu": "Подробное инженерное описание протокола, заголовков и типовых сбоев"
  },
  "article": {
    "section": "THEORY_NETWORK",
    "title": "Справочник и архитектура: $topicQuery",
    "summary": "Подробное теоретическое объяснение работы протокола, структуры заголовков, таймеров и механизмов диагностики.",
    "cliSnippet": "# Ключевые CLI-команды, структура пакета или фильтры tcpdump",
    "keyPoints": [
      "Ключевой инженерный факт №1 по работе протокола",
      "Типовая причина отказа в продакшне и способ проверки",
      "Рекомендация по безопасности или производительности"
    ],
    "sources": [
      "RFC XXXX — Official Protocol Specification (ietf.org)",
      "IEEE / Vendor Reference — Architecture & Troubleshooting Guide"
    ],
    "anatomyEmbed": {
      "architectureType": "SWITCH_L2",
      "scenario": {
        "titleRu": "Внутренний путь пакета в коммутаторе по теме",
        "subtitleRu": "ASIC Data Plane vs Control Plane CPU",
        "outcome": "FAST_PATH",
        "steps": [
          {"componentId": "sw_phy_in", "actionTitleRu": "Приём кадра", "detailRu": "Пояснение этапа на PHY", "packetBadge": "RX", "l2HeaderSummary": "Src -> Dst", "l3HeaderSummary": "Proto info", "pathKind": "FAST_PATH", "stepLatencyNs": 40},
          {"componentId": "sw_parser", "actionTitleRu": "Парсинг и ACL", "detailRu": "Разбор заголовка", "packetBadge": "PARSE", "l2HeaderSummary": "Tag / EtherType", "l3HeaderSummary": "Policy OK", "pathKind": "FAST_PATH", "stepLatencyNs": 90},
          {"componentId": "sw_cam", "actionTitleRu": "Поиск в таблице", "detailRu": "CAM / TCAM lookup", "packetBadge": "HIT", "l2HeaderSummary": "Out Port", "l3HeaderSummary": "Table Match", "pathKind": "FAST_PATH", "stepLatencyNs": 120}
        ],
        "hardwareTables": [
          {"tableTitleRu": "Аппаратная таблица ASIC", "columns": ["Key", "Target", "Action"], "rows": [{"cells": ["Entry-1", "Port 24", "Forward"], "isHighlighted": true}]}
        ],
        "checkQuestionRu": "Какой блок выполняет ключевой поиск?",
        "checkTargetComponentId": "sw_cam",
        "checkExplanationRu": "Пояснение роли блока."
      }
    }
  },
  "questions": [
    {
      "id": "q_1",
      "challengeType": "EXACT_INPUT",
      "difficulty": 3,
      "title": "Заголовок задачи на структуру/диагностику",
      "scenario": "Сценарий и вопрос на точный ввод CLI/порта/CIDR/поля без подсказки ответа",
      "cliOutput": "tcpdump / show / hex-фрагмент",
      "expectedAnswers": ["точное_значение", "альтернативный_формат"],
      "inputHint": "Формат ответа",
      "postMortem": "Подробный технический разбор со ссылками на RFC",
      "standardRef": "RFC XXXX"
    },
    {
      "id": "q_2",
      "challengeType": "MATCH_PAIRS",
      "difficulty": 2,
      "title": "Сопоставление полей / состояний / причин",
      "scenario": "Соедините каждый механизм слева с его поведением справа:",
      "pairs": [
        {"left": "Элемент 1", "right": "Поведение / Значение 1"},
        {"left": "Элемент 2", "right": "Поведение / Значение 2"},
        {"left": "Элемент 3", "right": "Поведение / Значение 3"},
        {"left": "Элемент 4", "right": "Поведение / Значение 4"}
      ],
      "postMortem": "Разбор всех 4 пар",
      "standardRef": "RFC XXXX"
    },
    {
      "id": "q_3",
      "challengeType": "ORDERED_SEQUENCE",
      "difficulty": 2,
      "title": "Порядок работы протокола / обработки пакета",
      "scenario": "Выстройте этапы в правильном порядке:",
      "options": ["Шаг C", "Шаг A", "Шаг D", "Шаг B"],
      "correctOrderIndices": [1, 3, 0, 2],
      "postMortem": "Пояснение последовательности",
      "standardRef": "RFC XXXX"
    },
    {
      "id": "q_4",
      "challengeType": "EXACT_INPUT",
      "difficulty": 3,
      "title": "Разбор поля заголовка / фильтра диагностики",
      "scenario": "Укажите точное значение флага/таймера/команды по логу:",
      "cliOutput": "лог оборудования",
      "expectedAnswers": ["ответ_1", "ответ_2"],
      "inputHint": "Краткое значение",
      "postMortem": "Post-mortem разбор",
      "standardRef": "RFC XXXX"
    }
  ]
}
    """.trimIndent()

    /**
     * Ready-to-fill JSON skeleton for the manual import button: a topic, a short article and one
     * question of each supported text-based type. Replace the placeholder values and import.
     */
    fun buildJsonTemplate(categoryId: String): String = """
{
  "topic": {
    "categoryId": "${'$'}categoryId",
    "tier": 2,
    "titleRu": "Название темы",
    "shortLabel": "Коротко",
    "descriptionRu": "Одно-два предложения: о чём тема и зачем она инженеру"
  },
  "article": {
    "section": "THEORY_NETWORK",
    "title": "Заголовок статьи справочника",
    "summary": "Краткое описание статьи",
    "cliSnippet": "show ip route",
    "keyPoints": ["Ключевой факт 1", "Ключевой факт 2"],
    "sources": ["RFC XXXX"]
  },
  "questions": [
    {
      "id": "q_1",
      "challengeType": "EXACT_INPUT",
      "difficulty": 2,
      "title": "Заголовок задачи",
      "scenario": "Условие: что нужно ввести",
      "cliOutput": "фрагмент вывода оборудования (можно оставить пустым)",
      "expectedAnswers": ["правильный ответ", "допустимая запись ответа"],
      "inputHint": "формат ответа",
      "postMortem": "Разбор: почему ответ именно такой",
      "standardRef": "RFC XXXX"
    },
    {
      "id": "q_2",
      "challengeType": "MATCH_PAIRS",
      "difficulty": 2,
      "title": "Сопоставление",
      "scenario": "Соедините элементы",
      "pairs": [
        {"left": "Элемент 1", "right": "Значение 1"},
        {"left": "Элемент 2", "right": "Значение 2"},
        {"left": "Элемент 3", "right": "Значение 3"}
      ],
      "postMortem": "Разбор пар",
      "standardRef": "RFC XXXX"
    },
    {
      "id": "q_3",
      "challengeType": "ORDERED_SEQUENCE",
      "difficulty": 2,
      "title": "Порядок шагов",
      "scenario": "Выстройте шаги по порядку",
      "options": ["Шаг C", "Шаг A", "Шаг B"],
      "correctOrderIndices": [1, 2, 0],
      "postMortem": "Пояснение последовательности",
      "standardRef": "RFC XXXX"
    }
  ]
}
    """.trimIndent()

    fun parseCurriculumPackJson(
        rawText: String,
        fallbackCategoryId: String = "ROUTING_L3",
        sourceLabel: String = "AI",
        existingTopicIdOverride: String? = null
    ): Result<ImportedCurriculumPackDto> {
        return try {
            val cleanJson = extractJsonObject(rawText)
            val root = JSONObject(cleanJson)

            val catObj = root.optJSONObject("category")
            val parsedCategory = if (catObj != null && catObj.optString("titleRu").isNotBlank()) {
                val catId = catObj.optString("id")
                    .ifBlank { fallbackCategoryId }
                    .trim()
                CurriculumCategoryDto(
                    id = catId,
                    titleRu = catObj.optString("titleRu").trim(),
                    shortCode = catObj.optString("shortCode").ifBlank { catId.take(8) }.trim(),
                    subtitleRu = catObj.optString("subtitleRu").ifBlank { "Внешняя категория" }.trim(),
                    sourceLabel = sourceLabel
                )
            } else {
                null
            }

            val topicObj = root.optJSONObject("topic")
                ?: return Result.failure(IllegalArgumentException("В JSON отсутствует блок \"topic\""))

            val resolvedCategoryId = topicObj.optString("categoryId")
                .ifBlank { parsedCategory?.id ?: fallbackCategoryId }
                .trim()

            val titleRu = topicObj.optString("titleRu").trim()
            if (titleRu.isBlank()) {
                return Result.failure(IllegalArgumentException("Поле topic.titleRu не может быть пустым"))
            }

            val topicId = existingTopicIdOverride?.takeIf { it.isNotBlank() }
                ?: topicObj.optString("id").trim().ifBlank {
                    "top_ext_${slugify(titleRu)}_${java.util.UUID.randomUUID().toString().take(8)}"
                }

            val topic = CurriculumTopicDto(
                id = topicId,
                categoryId = resolvedCategoryId,
                tier = topicObj.optInt("tier", 2).coerceIn(1, 3),
                titleRu = titleRu,
                shortLabel = topicObj.optString("shortLabel").ifBlank { titleRu.take(14) }.trim(),
                descriptionRu = topicObj.optString("descriptionRu")
                    .ifBlank { "Импортированная инженерная тема" }
                    .trim(),
                prerequisitesCsv = "",
                linkedProtocolId = topicObj.optString("linkedProtocolId").takeIf { it.isNotBlank() && it != "null" },
                sourceLabel = sourceLabel
            )

            val qArr = root.optJSONArray("questions") ?: JSONArray()
            val questions = buildList {
                for (i in 0 until qArr.length()) {
                    val qObj = qArr.optJSONObject(i) ?: continue
                    val parsedQ = parseQuestionObject(
                        qObj = qObj,
                        index = i,
                        topicId = topic.id,
                        categoryId = resolvedCategoryId,
                        sourceLabel = sourceLabel
                    )
                    if (parsedQ != null) add(parsedQ)
                }
            }

            val articleObj = root.optJSONObject("article")
            val topAnatomyObj = root.optJSONObject("anatomyEmbed")
            val parsedArticle = buildArticleDto(
                articleObj = articleObj,
                topAnatomyObj = topAnatomyObj,
                topic = topic,
                questions = questions,
                sourceLabel = sourceLabel
            )

            Result.success(
                ImportedCurriculumPackDto(
                    category = parsedCategory,
                    topic = topic,
                    questions = questions,
                    article = parsedArticle
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Не удалось разобрать JSON пакета: ${e.message}"))
        }
    }

    private fun buildArticleDto(
        articleObj: JSONObject?,
        topAnatomyObj: JSONObject?,
        topic: CurriculumTopicDto,
        questions: List<CurriculumQuestionDto>,
        sourceLabel: String
    ): CurriculumArticleDto {
        val questionRefs = questions.map { it.standardRef.trim() }
            .filter { it.isNotBlank() && it != "NetOps Custom" }
            .distinct()

        val artTitle = articleObj?.optString("title")?.trim()?.takeIf { it.isNotBlank() }
            ?: "Справочник: ${topic.titleRu}"

        val artSummary = articleObj?.optString("summary")?.trim()?.takeIf { it.isNotBlank() }
            ?: topic.descriptionRu

        val firstCli = questions.firstNotNullOfOrNull { it.cliOutput?.takeIf { c -> c.isNotBlank() } }
        val artSnippet = articleObj?.optString("cliSnippet")?.trim()?.takeIf { it.isNotBlank() }
            ?: firstCli
            ?: "# Тема: ${topic.titleRu}\n# Используйте show / iproute2 / tcpdump для диагностики протокола"

        val keyPoints = jsonArrayToList(articleObj?.optJSONArray("keyPoints"))
            .ifEmpty {
                questions.map { "${it.title}: ${it.postMortem}" }.take(3)
                    .ifEmpty { listOf(topic.descriptionRu) }
            }

        val sources = jsonArrayToList(articleObj?.optJSONArray("sources"))
            .ifEmpty {
                questionRefs.ifEmpty { listOf("IETF RFC Datatracker (datatracker.ietf.org)") }
            }

        val rawAnatomyObj = articleObj?.optJSONObject("anatomyEmbed") ?: topAnatomyObj
        val validatedAnatomyJson = rawAnatomyObj?.let { obj ->
            AnatomyJsonCodec.parseAnatomyEmbedJson(
                raw = obj.toString(),
                fallbackType = DeviceArchitectureType.SWITCH_L2
            ).getOrNull()?.let { AnatomyJsonCodec.toJson(it) }
        }.orEmpty()

        val rawSection = articleObj?.optString("section")?.trim().orEmpty()
        val sectionName = ManualSection.entries.firstOrNull {
            it.name.equals(rawSection, ignoreCase = true)
        }?.name ?: ManualSection.GUIDE.name

        return CurriculumArticleDto(
            id = "man_${topic.id}",
            categoryId = topic.categoryId,
            topicId = topic.id,
            sectionName = sectionName,
            title = artTitle,
            summary = artSummary,
            cliSnippet = artSnippet,
            keyPointsJson = JSONArray(keyPoints).toString(),
            sourcesJson = JSONArray(sources).toString(),
            anatomyEmbedJson = validatedAnatomyJson,
            sourceLabel = sourceLabel
        )
    }

    private fun parseQuestionObject(
        qObj: JSONObject,
        index: Int,
        topicId: String,
        categoryId: String,
        sourceLabel: String
    ): CurriculumQuestionDto? {
        val qTitle = qObj.optString("title").trim()
        val scenario = qObj.optString("scenario").trim()
        if (qTitle.isBlank() || scenario.isBlank()) return null

        val rawType = qObj.optString("challengeType", "EXACT_INPUT").uppercase(Locale.US)
        val optionsList = jsonArrayToList(qObj.optJSONArray("options"))
        val expectedList = jsonArrayToList(qObj.optJSONArray("expectedAnswers"))
        val orderList = jsonArrayToIntList(qObj.optJSONArray("correctOrderIndices"))

        val pairsArr = qObj.optJSONArray("pairs") ?: qObj.optJSONArray("matchPairs")
        val pairLefts = mutableListOf<String>()
        val pairRights = mutableListOf<String>()
        if (pairsArr != null) {
            for (pIdx in 0 until pairsArr.length()) {
                val item = pairsArr.optJSONObject(pIdx) ?: continue
                val l = item.optString("left").trim()
                val r = item.optString("right").trim()
                if (l.isNotBlank() && r.isNotBlank()) {
                    pairLefts.add(l)
                    pairRights.add(r)
                }
            }
        }

        val topoGraphObj = qObj.optJSONObject("topologyGraph")
        val topoObjectiveObj = qObj.optJSONObject("topologyObjective")
        val hasValidTopology = topoGraphObj != null &&
            (topoGraphObj.optJSONArray("nodes")?.length() ?: 0) >= 2 &&
            topoObjectiveObj != null

        val validatedType = when (rawType) {
            "EXACT_INPUT" -> if (expectedList.isNotEmpty()) ChallengeType.EXACT_INPUT else null
            "MATCH_PAIRS" -> if (pairLefts.size >= 2 && pairLefts.size == pairRights.size) ChallengeType.MATCH_PAIRS else null
            "ORDERED_SEQUENCE" -> if (optionsList.size >= 3 && orderList.size == optionsList.size) ChallengeType.ORDERED_SEQUENCE else null
            "TOPOLOGY_BUILD" -> if (hasValidTopology) ChallengeType.TOPOLOGY_BUILD else null
            else -> when {
                pairLefts.size >= 2 -> ChallengeType.MATCH_PAIRS
                expectedList.isNotEmpty() -> ChallengeType.EXACT_INPUT
                optionsList.size >= 3 && orderList.size == optionsList.size -> ChallengeType.ORDERED_SEQUENCE
                hasValidTopology -> ChallengeType.TOPOLOGY_BUILD
                else -> null
            }
        } ?: return null

        val finalOptionsJson = if (validatedType == ChallengeType.MATCH_PAIRS) {
            JSONArray(pairLefts).toString()
        } else {
            JSONArray(optionsList).toString()
        }
        val finalExpectedJson = if (validatedType == ChallengeType.MATCH_PAIRS) {
            JSONArray(pairRights).toString()
        } else {
            JSONArray(expectedList).toString()
        }

        val topologyPayloadJson = if (validatedType == ChallengeType.TOPOLOGY_BUILD) {
            JSONObject()
                .put("topologyGraph", topoGraphObj)
                .put("topologyObjective", topoObjectiveObj)
                .toString()
        } else ""

        val qId = "${topicId}_q${index + 1}_${java.util.UUID.randomUUID().toString().take(8)}"
        return CurriculumQuestionDto(
            id = qId,
            categoryId = categoryId,
            topicId = topicId,
            difficulty = qObj.optInt("difficulty", 2).coerceIn(1, 3),
            challengeTypeName = validatedType.name,
            title = qTitle,
            scenario = scenario,
            cliOutput = qObj.optString("cliOutput").takeIf { it.isNotBlank() && it != "null" },
            optionsJson = finalOptionsJson,
            correctIndex = 0,
            correctIndicesCsv = "",
            expectedAnswersJson = finalExpectedJson,
            inputHint = qObj.optString("inputHint", ""),
            correctOrderCsv = orderList.joinToString(","),
            topologyJson = topologyPayloadJson,
            postMortem = qObj.optString("postMortem").ifBlank { "Проверьте RFC и вывод CLI для данной темы." },
            standardRef = qObj.optString("standardRef").ifBlank { "NetOps Custom" },
            sourceLabel = sourceLabel
        )
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotBlank()) add(item)
            }
        }
    }

    private fun jsonArrayToIntList(arr: JSONArray?): List<Int> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                add(arr.optInt(i))
            }
        }
    }

    fun slugify(input: String): String {
        val clean = input.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        return clean.ifBlank { "custom" }.take(24)
    }

    internal fun extractJsonObject(raw: String): String {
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
