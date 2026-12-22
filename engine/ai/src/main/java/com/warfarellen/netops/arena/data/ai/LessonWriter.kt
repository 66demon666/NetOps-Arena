package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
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

    enum class Stage { PLAN, FIND_GAPS, SECTION, REVIEW, SOURCES }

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
            AiStages.retrying {
                client.completeJson(
                    config,
                    authorRules,
                    listOf(SimTurnMessage("user", planPrompt(topicTitle, topicDescription, levelTitle, specializationTitle, extraInstruction))),
                    temperature = 0.5
                )
            }.getOrThrow()
        )
        val title = plan.optString("title").ifBlank { topicTitle }
        val outline = plan.optJSONArray("sections").toObjects()
            .map { it.optString("title").trim() to it.optString("goal").trim() }
            .filter { it.first.isNotBlank() }
            .take(10)
        require(outline.size >= 3) { "The AI returned a lesson plan that is too short" }

        val depth = config.depthFor(AiActivity.LESSON)
        val reviewSteps = if (depth == AiDepth.DEEP) outline.size else 0
        val total = (if (depth == AiDepth.FAST) 1 else outline.size) + reviewSteps + 2
        var step = 1
        val sections = mutableListOf<LessonSection>()
        if (depth == AiDepth.FAST) {
            onProgress(Progress(++step, total, Stage.SECTION, 1, 1, title))
            sections += writeAllSections(config, title, topicDescription, levelTitle, outline)
        } else {
            outline.forEachIndexed { i, (secTitle, goal) ->
                onProgress(Progress(++step, total, Stage.SECTION, i + 1, outline.size, secTitle))
                val body = writeSection(config, title, topicDescription, levelTitle, outline.map { it.first }, secTitle, goal, sections)
                sections += LessonSection(secTitle, body)
            }
            if (depth == AiDepth.DEEP) {
                sections.indices.forEach { i ->
                    onProgress(Progress(++step, total, Stage.REVIEW, i + 1, sections.size, sections[i].title))
                    sections[i] = reviewSection(config, title, sections[i])
                }
            }
        }

        onProgress(Progress(total, total, Stage.SOURCES))
        val sources = if (depth == AiDepth.FAST) plan.optJSONArray("sources").toStrings() else checkSources(config, title, plan.optJSONArray("sources").toStrings())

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

        val deep = config.depthFor(AiActivity.LESSON) == AiDepth.DEEP
        val total = outline.size * (if (deep) 2 else 1) + 2
        var step = 1
        val sections = article.sections.toMutableList()
        val allTitles = existingTitles + outline.map { it.first }
        outline.forEachIndexed { i, (secTitle, goal) ->
            onProgress(Progress(++step, total, Stage.SECTION, i + 1, outline.size, secTitle))
            var written = LessonSection(
                secTitle,
                writeSection(config, article.title, article.summary, levelTitle, allTitles, secTitle, goal, sections)
            )
            if (deep) {
                onProgress(Progress(++step, total, Stage.REVIEW, i + 1, outline.size, secTitle))
                written = reviewSection(config, article.title, written)
            }
            sections += written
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
        val raw = AiStages.retrying { client.completeJson(config, authorRules, listOf(SimTurnMessage("user", prompt)), temperature = 0.6) }.getOrThrow()
        return JSONObject(raw).optString("body").trim().ifBlank { error("Empty section \"$sectionTitle\"") }
    }

    /** FAST: one call writes every section (shorter), for weak models and tight quotas. */
    private suspend fun writeAllSections(
        config: AiConfig,
        lessonTitle: String,
        intro: String,
        levelTitle: String,
        outline: List<Pair<String, String>>
    ): List<LessonSection> {
        val prompt = buildString {
            appendLine("Lesson \"$lessonTitle\". Introduction: ${intro.take(800)}")
            appendLine("Reader level: $levelTitle.")
            appendLine("Write ALL sections of the outline, each 150-350 words, light markdown (### subheadings, lists, **bold**, code blocks with the platform named in a first-line comment).")
            outline.forEach { (t, g) -> appendLine("- \"$t\": ${g.ifBlank { t }}") }
            append("""Reply JSON: {"sections":[{"title":"exactly as in the outline","body":"section text"}]}""")
        }
        val raw = AiStages.retrying { client.completeJson(config, authorRules, listOf(SimTurnMessage("user", prompt)), temperature = 0.6) }.getOrThrow()
        val byTitle = JSONObject(raw).optJSONArray("sections").toObjects()
            .associate { it.optString("title").trim() to it.optString("body").trim() }
        val result = outline.mapNotNull { (t, _) -> byTitle[t]?.takeIf { it.isNotBlank() }?.let { LessonSection(t, it) } }
        require(result.size >= (outline.size + 1) / 2) { "The AI returned too few lesson sections" }
        return result
    }

    /**
     * DEEP: an independent low-temperature fact check of one section (commands, timers, RFC numbers, header
     * fields). The corrected text replaces the original only if it is a plausible full rewrite; any failure keeps the original.
     */
    private suspend fun reviewSection(config: AiConfig, lessonTitle: String, section: LessonSection): LessonSection {
        val prompt = """
            Lesson "$lessonTitle", section "${section.title}". You are a strict technical reviewer.
            Check the text below for factual errors: CLI syntax per platform, timer/default values, header fields, protocol states, RFC numbers, wrong claims.
            Fix ONLY what is wrong or unverifiable (replace a doubtful detail by a description of the mechanism). Keep the structure, markdown, code blocks and visual blocks.
            Reply JSON: {"body": "the full corrected section text", "changed": true|false}

            ${section.body}
        """.trimIndent()
        val raw = client.completeJson(config, authorRules, listOf(SimTurnMessage("user", prompt)), temperature = 0.1).getOrNull()
            ?: return section
        val body = runCatching { JSONObject(raw).optString("body").trim() }.getOrDefault("")
        return if (isPlausibleRewrite(section.body, body)) section.copy(body = body) else section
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

    internal fun isPlausibleRewrite(original: String, rewritten: String): Boolean =
        rewritten.isNotBlank() && rewritten.length >= original.length * 0.6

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
          ```packet - protocol header, lines "Field: bits" in wire order (packed in 32-bit words); a size in bytes needs its unit: "Payload: 46-1500 bytes";
          ```stack - encapsulation from the outer to the inner header: "Ethernet | IP | UDP | VXLAN | Inner Ethernet";
          ```bars - comparing numbers, lines "label: number unit".
        Do not draw ASCII diagrams - use these blocks.
    """.trimIndent()
}
