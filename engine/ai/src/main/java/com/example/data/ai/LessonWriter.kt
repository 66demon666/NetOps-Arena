package com.example.data.ai

import com.example.model.AiLanguage
import com.example.model.LessonSection
import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain
import org.json.JSONArray
import org.json.JSONObject

/**
 * Writes long-form lessons in several passes instead of one short completion:
 *  1) plan — title, intro, 6–9 sections with their learning goal, key facts, diagnostics, candidate sources;
 *  2) one call per section — 300–700 words of structured text (subheadings, lists, code, comparisons);
 *  3) source check — the model keeps only real, relevant standards/docs.
 * A single "summary" paragraph (the old format) is what produced thin lessons; small/"lite" models in
 * particular write far more and better when each call has one narrow job.
 */
class LessonWriter(private val client: LiveNetworkSimulatorClient) {

    enum class Stage { PLAN, FIND_GAPS, SECTION, SOURCES }

    /** Language-neutral progress: the UI turns [stage] (+ [index]/[count]/[detail]) into a localized label. */
    data class Progress(
        val step: Int,
        val total: Int,
        val stage: Stage,
        val index: Int = 0,
        val count: Int = 0,
        val detail: String = ""
    )

    /** Built per call so the output language follows the current app locale. */
    private val authorRules: String
        get() = """
        You are a leading network engineer and author of training courses. You write technically precisely, for practitioners.
        Accuracy rules:
        - Only verifiable facts. If you are unsure of a detail (RFC number, timer value, command syntax) do not invent it: describe the mechanism in words.
        - Always label CLI commands with their platform (Cisco IOS-XE, NX-OS, Junos, Arista EOS, Linux/iproute2, FRR) and give only commands that exist.
        - Do not mix up concepts and OSI layers; explain "why", not only "what".
        - Give English terms in parentheses at their first mention when the output language is not English.
        ${AiLanguage.directive()}
    """.trimIndent()

    suspend fun write(
        config: AiConfig,
        topicTitle: String,
        topicDescription: String,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String?,
        levelTitle: String,
        specializationTitle: String,
        extraInstruction: String = "",
        onProgress: (Progress) -> Unit = {}
    ): Result<ManualArticle> = runCatching {
        onProgress(Progress(1, 3, Stage.PLAN))
        val plan = JSONObject(
            client.completeJson(
                config,
                authorRules,
                listOf(SimTurnMessage("user", planPrompt(topicTitle, topicDescription, levelTitle, specializationTitle, extraInstruction))),
                temperature = 0.5
            ).getOrThrow()
        )
        val title = plan.optString("title").ifBlank { topicTitle }
        val outline = plan.optJSONArray("sections").toObjects()
            .map { it.optString("title").trim() to it.optString("goal").trim() }
            .filter { it.first.isNotBlank() }
            .take(10)
        require(outline.size >= 3) { "The AI returned a lesson plan that is too short" }

        val total = outline.size + 2
        val sections = mutableListOf<LessonSection>()
        outline.forEachIndexed { i, (secTitle, goal) ->
            onProgress(Progress(i + 2, total, Stage.SECTION, i + 1, outline.size, secTitle))
            val body = writeSection(config, title, topicDescription, levelTitle, outline.map { it.first }, secTitle, goal, sections)
            sections += LessonSection(secTitle, body)
        }

        onProgress(Progress(total, total, Stage.SOURCES))
        val sources = checkSources(config, title, plan.optJSONArray("sources").toStrings())

        ManualArticle(
            id = "th_ai_${CurriculumTransfer.slugify(title).take(32)}_${java.util.UUID.randomUUID().toString().take(6)}",
            domain = domain,
            categoryId = categoryId,
            topicId = topicId,
            section = ManualSection.THEORY_NETWORK,
            title = title,
            summary = plan.optString("intro").ifBlank { topicDescription },
            cliSnippet = plan.optString("diagnostics"),
            keyPoints = plan.optJSONArray("keyPoints").toStrings(),
            sources = sources,
            isCustom = true,
            sourceLabel = "AI lesson (${config.modelName})",
            sections = sections
        )
    }

    /** Adds the sections an existing lesson is missing (or the ones the user asked for). */
    suspend fun deepen(
        config: AiConfig,
        article: ManualArticle,
        levelTitle: String,
        focus: String,
        onProgress: (Progress) -> Unit = {}
    ): Result<ManualArticle> = runCatching {
        onProgress(Progress(1, 3, Stage.FIND_GAPS))
        val existingTitles = article.sections.map { it.title }
        val gapPrompt = buildString {
            appendLine("Lesson \"${article.title}\". Introduction: ${article.summary.take(1200)}")
            if (article.keyPoints.isNotEmpty()) appendLine("Key facts: ${article.keyPoints.joinToString("; ").take(1200)}")
            appendLine("Existing sections: ${existingTitles.ifEmpty { listOf("-") }.joinToString("; ")}")
            appendLine("Reader level: $levelTitle.")
            appendLine("Request: ${focus.ifBlank { "make the lesson exhaustive for a practising engineer" }}")
            appendLine()
            append(
                """Name 3-6 MISSING sections (do not repeat existing ones): mechanisms, edge cases, comparisons,
                |typical mistakes and diagnostics, design recommendations, practical examples. Reply JSON:
                |{"sections":[{"title":"...","goal":"what the reader must understand"}], "keyPoints":["new key facts"], "sources":["..."]}""".trimMargin()
            )
        }
        val gaps = JSONObject(client.completeJson(config, authorRules, listOf(SimTurnMessage("user", gapPrompt))).getOrThrow())
        val outline = gaps.optJSONArray("sections").toObjects()
            .map { it.optString("title").trim() to it.optString("goal").trim() }
            .filter { it.first.isNotBlank() && it.first !in existingTitles }
            .take(6)
        require(outline.isNotEmpty()) { "The AI found nothing to add" }

        val total = outline.size + 2
        val sections = article.sections.toMutableList()
        val allTitles = existingTitles + outline.map { it.first }
        outline.forEachIndexed { i, (secTitle, goal) ->
            onProgress(Progress(i + 2, total, Stage.SECTION, i + 1, outline.size, secTitle))
            sections += LessonSection(
                secTitle,
                writeSection(config, article.title, article.summary, levelTitle, allTitles, secTitle, goal, sections)
            )
        }
        onProgress(Progress(total, total, Stage.SOURCES))
        val sources = checkSources(config, article.title, (article.sources + gaps.optJSONArray("sources").toStrings()).distinct())
        article.copy(
            sections = sections,
            keyPoints = (article.keyPoints + gaps.optJSONArray("keyPoints").toStrings()).distinct(),
            sources = sources,
            sourceLabel = if (article.isCustom) article.sourceLabel else "Built-in + AI"
        )
    }

    private fun planPrompt(
        topicTitle: String,
        topicDescription: String,
        levelTitle: String,
        specializationTitle: String,
        extraInstruction: String
    ) = """
        Plan an EXHAUSTIVE lesson on the topic "$topicTitle". Topic description: $topicDescription.
        Reader: level $levelTitle, specialization "$specializationTitle". ${extraInstruction.ifBlank { "" }}
        The lesson must cover the whole topic: why it is needed and which problem it solves; how it works (the mechanism
        step by step, formats/states/timers/algorithms); variants and comparisons; design and best practices; typical mistakes
        and their symptoms; diagnostics and troubleshooting; links to neighbouring topics.
        Reply JSON:
        {
          "title": "lesson title",
          "intro": "introduction of 4-6 sentences: what it is, why, what the reader will learn",
          "sections": [{"title": "section", "goal": "what exactly to explain in the section"}],   // 6-9 sections in logical order
          "keyPoints": ["8-12 key facts, each a complete thought with specifics"],
          "diagnostics": "diagnostic commands labelled with the platform and a comment for each (#)",
          "sources": ["exact names of standards, RFCs (number + title), vendor documentation"]
        }
    """.trimIndent()

    private suspend fun writeSection(
        config: AiConfig,
        lessonTitle: String,
        intro: String,
        levelTitle: String,
        outline: List<String>,
        sectionTitle: String,
        goal: String,
        written: List<LessonSection>
    ): String {
        val prompt = buildString {
            appendLine("Lesson \"$lessonTitle\". Introduction: ${intro.take(800)}")
            appendLine("Lesson outline: ${outline.joinToString(" -> ")}")
            if (written.isNotEmpty()) {
                appendLine("Already written (do not repeat): ${written.joinToString("; ") { "${it.title}: ${it.body.take(160).replace('\n', ' ')}..." }}")
            }
            appendLine("Reader level: $levelTitle.")
            appendLine()
            appendLine("Write the section \"$sectionTitle\". Section goal: ${goal.ifBlank { sectionTitle }}.")
            appendLine("Length 300-700 words. Format - light markdown:")
            appendLine("- subheadings as lines \"### ...\"; paragraphs of 2-4 sentences - people read on a phone;")
            appendLine("- lists \"- ...\" and numbered steps \"1. ...\"; important terms in **bold**;")
            appendLine("- config/output examples in ```bash / ```cisco etc. blocks with a first-line comment naming the platform;")
            appendLine("- comparisons as a table \"| A | B |\" (at most 4 columns);")
            appendLine("- callouts: \"> [!KEY] key point\", \"> [!TIP] tip\", \"> [!WARN] typical mistake\" - 1-3 per section.")
            appendLine(LessonVisualSpec.RULE)
            appendLine("Be concrete: numbers, header fields, states, timers, real symptoms in command output.")
            append("""Reply JSON: {"body": "section text"}""")
        }
        val raw = client.completeJson(config, authorRules, listOf(SimTurnMessage("user", prompt)), temperature = 0.6).getOrThrow()
        return JSONObject(raw).optString("body").trim().ifBlank { error("Empty section \"$sectionTitle\"") }
    }

    private suspend fun checkSources(config: AiConfig, lessonTitle: String, candidates: List<String>): List<String> {
        if (candidates.isEmpty()) return emptyList()
        val prompt = """
            Lesson "$lessonTitle". Source candidates:
            ${candidates.joinToString("\n") { "- $it" }}
            Keep only those that really exist AND relate to the lesson topic. Fix inexact RFC titles.
            Remove doubtful ones. Reply JSON: {"sources": ["..."]}
        """.trimIndent()
        return client.completeJson(config, authorRules, listOf(SimTurnMessage("user", prompt)), temperature = 0.1)
            .mapCatching { JSONObject(it).optJSONArray("sources").toStrings() }
            .getOrDefault(candidates)
    }

    private fun JSONArray?.toObjects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.toStrings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).trim().takeIf { s -> s.isNotBlank() } }
}

/** Visual blocks the app draws natively (keep in sync with LessonVisuals in the app). */
object LessonVisualSpec {
    val RULE: String = """
        - AT LEAST ONE visualisation per section where it fits (the app draws them itself):
          ```sequence - message exchange, lines "A -> B: message", reply "B --> A: reply", "note: remark" (up to 5 participants);
          ```flow - algorithm/states, one step per line or "A -> B -> C", a decision is a line starting with "?";
          ```packet - protocol header, lines "Field: bits" in wire order (packed in 32-bit words);
          ```stack - encapsulation from the outer to the inner header: "Ethernet | IP | UDP | VXLAN | Inner Ethernet";
          ```bars - comparing numbers, lines "label: number unit".
        Do not draw ASCII diagrams - use these blocks.
    """.trimIndent()
}
