package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.LessonSectionsCodec
import com.warfarellen.netops.arena.model.ManualSection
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
    val sourceLabel: String = "AI",
    /** Number of the lesson section this task checks, from 1; 0 = the lesson as a whole. */
    val section: Int = 0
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
    val sourceLabel: String = "AI",
    /** Long-form lesson text (LessonSectionsCodec); empty for a short reference card. */
    val sectionsJson: String = ""
)

data class ImportedCurriculumPackDto(
    val category: CurriculumCategoryDto?,
    val topic: CurriculumTopicDto,
    val questions: List<CurriculumQuestionDto>,
    val article: CurriculumArticleDto? = null,
    /** Why the lesson came without tasks; null when there is nothing to report. */
    val tasksError: Throwable? = null
)

/** [sections]: title to learning goal. Fixed for the whole course at once, so that every piece of material has one lesson. */
data class SyllabusLesson(val title: String, val tier: Int, val focus: String, val sections: List<Pair<String, String>> = emptyList())

/** A planned series of lessons for one new category. */
data class CategorySyllabus(
    val category: CurriculumCategoryDto,
    val lessons: List<SyllabusLesson>
)

object CurriculumTransfer {

    /** [withArticle] is off when the lesson text is written separately and only the topic, its tasks and the diagram are needed. */
    fun buildExternalAiPromptTemplate(topicQuery: String, categoryIdHint: String, withArticle: Boolean = true): String = AiPrompt.MODULE_FORMAT.text(
        "topic" to topicQuery, "topic_id" to slugify(topicQuery), "short_topic" to topicQuery.take(12), "category_id" to categoryIdHint, "with_article" to withArticle
    )

    /**
     * Ready-to-fill JSON skeleton for the manual import button: a topic, a short article and one
     * question of each supported text-based type. Replace the placeholder values and import.
     */
    fun buildJsonTemplate(categoryId: String): String = """
{
  "topic": {
    "categoryId": "$categoryId",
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
                ?: return Result.failure(IllegalArgumentException("The JSON has no \"topic\" block"))

            val resolvedCategoryId = topicObj.optString("categoryId")
                .ifBlank { parsedCategory?.id ?: fallbackCategoryId }
                .trim()

            val titleRu = topicObj.optString("titleRu").trim()
            if (titleRu.isBlank()) {
                return Result.failure(IllegalArgumentException("topic.titleRu must not be empty"))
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
            Result.failure(IllegalArgumentException("Could not parse the pack JSON: ${e.message}"))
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
            sourceLabel = sourceLabel,
            sectionsJson = LessonSectionsCodec.encode(LessonSectionsCodec.decode(articleObj?.optJSONArray("sections")?.toString()))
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
            "MATCH_PAIRS" -> if (areValidPairs(pairLefts.zip(pairRights))) ChallengeType.MATCH_PAIRS else null
            "ORDERED_SEQUENCE" -> if (isValidSequence(optionsList, orderList)) ChallengeType.ORDERED_SEQUENCE else null
            "TOPOLOGY_BUILD" -> if (hasValidTopology) ChallengeType.TOPOLOGY_BUILD else null
            else -> when {
                areValidPairs(pairLefts.zip(pairRights)) -> ChallengeType.MATCH_PAIRS
                expectedList.isNotEmpty() -> ChallengeType.EXACT_INPUT
                isValidSequence(optionsList, orderList) -> ChallengeType.ORDERED_SEQUENCE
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
            sourceLabel = sourceLabel,
            section = qObj.optInt("section").coerceAtLeast(0)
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
                add(arr.optInt(i, -1))
            }
        }
    }

    private val nonSlugChars = Regex("[^a-z0-9]+")

    /** Parses the syllabus planner reply. Lessons are ordered, tiers are clamped to 1..3, duplicates and blanks dropped. */
    fun parseCategorySyllabus(rawText: String, fallbackPrompt: String, maxLessons: Int = 10): Result<CategorySyllabus> = runCatching {
        val start = rawText.indexOf('{')
        val end = rawText.lastIndexOf('}')
        require(start >= 0 && end > start) { "The AI returned no JSON plan" }
        val root = org.json.JSONObject(rawText.substring(start, end + 1))
        val cat = root.optJSONObject("category")
        val title = cat?.optString("titleRu").orEmpty().trim().ifBlank { fallbackPrompt.trim() }
        val id = cat?.optString("id").orEmpty().trim().ifBlank { "CAT_${slugify(title).uppercase()}" }
        val arr = root.optJSONArray("lessons") ?: org.json.JSONArray()
        val seen = HashSet<String>()
        val lessons = ArrayList<SyllabusLesson>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val t = o.optString("title").trim()
            if (t.isEmpty() || !seen.add(t.lowercase(Locale.US))) continue
            lessons += SyllabusLesson(t, o.optInt("tier", 2).coerceIn(1, 3), o.optString("focus").trim(), parseSections(o.optJSONArray("sections")))
            if (lessons.size >= maxLessons) break
        }
        require(lessons.isNotEmpty()) { "The AI plan has no lessons" }
        CategorySyllabus(
            category = CurriculumCategoryDto(
                id = id,
                titleRu = title,
                shortCode = cat?.optString("shortCode").orEmpty().trim().ifBlank { title.take(8) }.take(10),
                subtitleRu = cat?.optString("subtitleRu").orEmpty().trim()
            ),
            // The course page shows lessons by tier, so they are also written and numbered in that order.
            lessons = lessons.sortedBy { it.tier }
        )
    }

    /** Fewer than [CategorySeries.MIN_SECTIONS] are no plan of a lesson: its author then plans it alone. */
    private fun parseSections(arr: JSONArray?): List<Pair<String, String>> =
        if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { it.optString("title").trim() to it.optString("goal").trim() } ?: (arr.optString(i).trim() to "")
        }.filter { it.first.isNotBlank() }.distinctBy { it.first }.take(8).takeIf { it.size >= CategorySeries.MIN_SECTIONS }.orEmpty()

    fun slugify(input: String): String {
        val clean = input.lowercase(Locale.US)
            .replace(nonSlugChars, "_")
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
