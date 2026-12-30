package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A lesson while it is being written; what is not written yet is empty. */
data class LiveLesson(val title: String = "", val intro: String = "", val sections: List<LiveSection> = emptyList())

/** [done] is false while the model is still writing the [body]; [failed] means it could not be written and the lesson goes on without it. */
data class LiveSection(val title: String, val body: String = "", val done: Boolean = false, val failed: Boolean = false)

/**
 * Writes long-form lessons in several passes instead of one short completion:
 *  1) plan — title, intro, sections with their learning goal, key facts, diagnostics, candidate sources;
 *  2) one call per section, several at a time — 300–700 words of structured text (subheadings, lists, code, comparisons);
 *  3) source check, next to the sections — the model keeps only real, relevant standards/docs.
 * The text is reported while the model writes it. A single "summary" paragraph (the old format) is what produced thin lessons; small/"lite" models in
 * particular write far more and better when each call has one narrow job.
 */
class LessonWriter(private val client: LiveNetworkSimulatorClient) {

    enum class Stage { PLAN, FIND_GAPS, SECTION, REVIEW, SOURCES, TASKS }

    /** Language-neutral progress: the UI turns [stage] (+ [index]/[count]/[detail]) into a localized label. */
    data class Progress(
        val step: Int,
        val total: Int,
        val stage: Stage,
        val index: Int = 0,
        val count: Int = 0,
        val detail: String = ""
    )

    private companion object {
        /** More at once does not fit the free limits of the providers (15 requests a minute). */
        const val PARALLEL_SECTIONS = 3
    }

    internal class Plan(
        val title: String,
        val intro: String,
        /** Section title to its learning goal. */
        val outline: List<Pair<String, String>>,
        val keyPoints: List<String>,
        val diagnostics: String,
        val sources: List<String>,
        /** What the other lessons of the course explain; empty for a lesson on its own. */
        val course: String = "",
        /** Which lesson of the course this is. */
        val courseLesson: String = ""
    )

    /** Collects the text of sections written at the same time and reports the whole lesson after every change. */
    private class LiveDraft(private var lesson: LiveLesson, private val report: (LiveLesson) -> Unit) {
        @Synchronized
        fun section(index: Int, body: String, done: Boolean = false) {
            lesson = lesson.copy(sections = lesson.sections.mapIndexed { i, s -> if (i == index) s.copy(body = body, done = done) else s })
            report(lesson)
        }

        @Synchronized
        fun failed(index: Int) {
            lesson = lesson.copy(sections = lesson.sections.mapIndexed { i, s -> if (i == index) LiveSection(s.title, done = true, failed = true) else s })
            report(lesson)
        }

        fun report() = report(lesson)
    }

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
        onProgress: (Progress) -> Unit = {},
        onDraft: (LiveLesson) -> Unit = {}
    ): Result<ManualArticle> = catching {
        onProgress(Progress(0, 3, Stage.PLAN))
        val plan = plan(config, planPrompt(topicTitle, topicDescription, levelTitle, specializationTitle, extraInstruction), topicTitle, onDraft)
        val (sections, sources) = writeBody(config, config.depthFor(AiActivity.LESSON), plan, levelTitle, onProgress, onDraft)
        ManualArticle(
            id = "th_ai_${CurriculumTransfer.slugify(plan.title).take(32)}_${java.util.UUID.randomUUID().toString().take(6)}",
            domain = domain,
            categoryId = categoryId,
            topicId = topicId,
            section = ManualSection.THEORY_NETWORK,
            title = plan.title,
            summary = plan.intro.ifBlank { topicDescription },
            cliSnippet = plan.diagnostics,
            keyPoints = plan.keyPoints,
            sources = sources,
            isCustom = true,
            sourceLabel = "AI lesson (${config.modelName})",
            sections = sections
        )
    }

    /** The first pass; title, introduction and section titles are reported as soon as the model writes them. */
    internal suspend fun plan(config: AiConfig, prompt: String, fallbackTitle: String, onDraft: (LiveLesson) -> Unit, place: CoursePlace? = null): Plan {
        // The programme of the course decides what belongs to this lesson; a list of sections in the reply is ignored.
        val fixed = place?.outline.orEmpty()
        return AiStages.retrying { previous ->
            client.completeJson(config, AiPrompt.LESSON_SYSTEM.text(), listOf(SimTurnMessage("user", prompt + AiErrors.retryNote(previous))), temperature = 0.5) { raw -> onDraft(draftOfPlan(raw).let { d -> if (fixed.isEmpty()) d else d.copy(sections = fixed.map { LiveSection(it.first) }) }) }
                .parsing { raw ->
                    val json = JSONObject(raw)
                    val outline = fixed.ifEmpty {
                        json.optJSONArray("sections").toObjects()
                            .map { it.optString("title").trim() to it.optString("goal").trim() }
                            .filter { it.first.isNotBlank() }
                            .distinctBy { it.first }
                            .take(10)
                    }
                    require(outline.size >= 3) { "The AI returned a lesson plan that is too short" }
                    Plan(
                        title = json.optString("title").trim().ifBlank { fallbackTitle },
                        intro = json.optString("intro").trim(),
                        outline = outline,
                        keyPoints = json.optJSONArray("keyPoints").toStrings(),
                        diagnostics = json.optString("diagnostics"),
                        sources = json.optJSONArray("sources").toStrings(),
                        course = place?.prompt().orEmpty(),
                        courseLesson = place?.lesson.orEmpty()
                    )
                }
        }.getOrThrow()
    }

    internal fun draftOfPlan(raw: String): LiveLesson {
        val fields = PartialJson.strings(raw)
        val titles = fields.filter { it.key == "title" }
        return LiveLesson(
            title = titles.firstOrNull()?.value.orEmpty(),
            intro = fields.firstOrNull { it.key == "intro" }?.value.orEmpty(),
            sections = titles.drop(1).filter { it.closed }.map { LiveSection(it.value) }
        )
    }

    /** Sections and checked sources of a planned lesson. [extraSteps] are steps the caller does after it. */
    internal suspend fun writeBody(
        config: AiConfig,
        depth: AiDepth,
        plan: Plan,
        levelTitle: String,
        onProgress: (Progress) -> Unit,
        onDraft: (LiveLesson) -> Unit,
        extraSteps: Int = 0
    ): Pair<List<LessonSection>, List<String>> = coroutineScope {
        val draft = LiveDraft(LiveLesson(plan.title, plan.intro, plan.outline.map { LiveSection(it.first) }), onDraft).apply { report() }
        // Only the plan is needed for it, so it does not make the player wait after the last section.
        val sources = async { if (depth == AiDepth.FAST) plan.sources else checkSources(config, plan.title, plan.sources) }
        val sections = if (depth == AiDepth.FAST) {
            onProgress(Progress(1, 3 + extraSteps, Stage.SECTION, 1, 1, plan.title))
            writeAllSections(config, plan, levelTitle, draft)
        } else {
            writeSections(config, plan.title, plan.intro, levelTitle, plan.outline, emptyList(), depth == AiDepth.DEEP, draft, extraSteps, onProgress, plan.course, plan.courseLesson)
        }
        if (!sources.isCompleted) {
            val steps = if (depth == AiDepth.FAST) 1 else sections.size
            onProgress(Progress(1 + steps, 2 + steps + extraSteps, Stage.SOURCES))
        }
        sections to sources.await()
    }

    /** Writes [outline] with a few requests at a time. */
    private suspend fun writeSections(
        config: AiConfig,
        lessonTitle: String,
        intro: String,
        levelTitle: String,
        outline: List<Pair<String, String>>,
        existing: List<String>,
        review: Boolean,
        draft: LiveDraft,
        extraSteps: Int,
        onProgress: (Progress) -> Unit,
        course: String = "",
        courseLesson: String = ""
    ): List<LessonSection> = coroutineScope {
        val total = outline.size + 2 + extraSteps
        val lock = Any()
        var finished = 0
        var error: AiException? = null
        fun report(title: String) = onProgress(Progress(1 + finished, total, Stage.SECTION, (finished + 1).coerceAtMost(outline.size), outline.size, title))
        report(outline.first().first)
        val gate = Semaphore(PARALLEL_SECTIONS)
        outline.mapIndexed { i, (title, goal) ->
            async {
                gate.withPermit {
                    val body = try {
                        writeSection(config, lessonTitle, intro, levelTitle, outline, existing, course, courseLesson, title, goal) { draft.section(i, it) }
                    } catch (e: AiException) {
                        draft.failed(i)
                        synchronized(lock) { error = error ?: e }
                        return@withPermit null
                    }
                    var section = LessonSection(title, body)
                    if (review) {
                        // The unchecked text stays readable during the check.
                        draft.section(i, body)
                        section = reviewSection(config, lessonTitle, section)
                    }
                    draft.section(i, section.body, done = true)
                    synchronized(lock) {
                        finished++
                        outline.getOrNull(finished)?.let { report(it.first) }
                    }
                    section
                }
            }
        }.awaitAll().filterNotNull().also { written ->
            // One bad section must not cost the player the others; the lesson page can add it later. A mere fragment is no lesson.
            error?.let { if (written.size < (outline.size + 1) / 2) throw it }
        }
    }

    /** Adds the sections an existing lesson is missing (or the ones the user asked for). */
    suspend fun deepen(
        config: AiConfig,
        article: ManualArticle,
        levelTitle: String,
        focus: String,
        onProgress: (Progress) -> Unit = {},
        onDraft: (LiveLesson) -> Unit = {}
    ): Result<ManualArticle> = catching {
        onProgress(Progress(0, 3, Stage.FIND_GAPS))
        val existingTitles = article.sections.map { it.title }
        val gapPrompt = AiPrompt.LESSON_GAPS.text(
            "lesson" to article.title,
            "intro" to article.summary.take(1200),
            "key_facts" to article.keyPoints.joinToString("; ").take(1200),
            "existing" to existingTitles.ifEmpty { listOf("-") }.joinToString("; "),
            "level" to levelTitle,
            "request" to focus
        )
        val (gaps, outline) = AiStages.retrying { previous ->
            client.completeJson(config, AiPrompt.LESSON_SYSTEM.text(), listOf(SimTurnMessage("user", gapPrompt + AiErrors.retryNote(previous)))).parsing { raw ->
                val json = JSONObject(raw)
                val found = json.optJSONArray("sections").toObjects()
                    .map { it.optString("title").trim() to it.optString("goal").trim() }
                    .filter { it.first.isNotBlank() && it.first !in existingTitles }
                    .distinctBy { it.first }
                    .take(6)
                require(found.isNotEmpty()) { "The AI found nothing to add" }
                json to found
            }
        }.getOrThrow()

        // Only the new sections are shown: the player has the rest of the lesson already.
        val draft = LiveDraft(LiveLesson(article.title, "", outline.map { LiveSection(it.first) }), onDraft).apply { report() }
        val (added, sources) = coroutineScope {
            val checked = async { checkSources(config, article.title, (article.sources + gaps.optJSONArray("sources").toStrings()).distinct()) }
            val written = writeSections(
                config, article.title, article.summary, levelTitle, outline, existingTitles,
                config.depthFor(AiActivity.LESSON) == AiDepth.DEEP, draft, 0, onProgress
            )
            if (!checked.isCompleted) onProgress(Progress(outline.size + 1, outline.size + 2, Stage.SOURCES))
            written to checked.await()
        }
        val sections = article.sections + added
        article.copy(
            sections = sections,
            keyPoints = (article.keyPoints + gaps.optJSONArray("keyPoints").toStrings()).distinct(),
            sources = sources,
            sourceLabel = if (article.isCustom) article.sourceLabel else "Built-in + AI"
        )
    }

    internal fun planPrompt(
        topicTitle: String,
        topicDescription: String,
        levelTitle: String,
        specializationTitle: String,
        extraInstruction: String,
        sectionCount: String = "6-9",
        outline: List<Pair<String, String>> = emptyList()
    ) = AiPrompt.LESSON_PLAN.text(
        "topic" to topicTitle,
        "description" to topicDescription,
        "level" to levelTitle.replace('\n', ' '),
        "specialization" to specializationTitle,
        "extra" to extraInstruction,
        "section_count" to sectionCount,
        "outline" to outline.joinToString("\n") { (title, goal) -> "- $title${if (goal.isBlank()) "" else ": $goal"}" }
    )

    private suspend fun writeSection(
        config: AiConfig,
        lessonTitle: String,
        intro: String,
        levelTitle: String,
        outline: List<Pair<String, String>>,
        existing: List<String>,
        course: String,
        courseLesson: String,
        sectionTitle: String,
        goal: String,
        onText: (String) -> Unit
    ): String {
        val prompt = AiPrompt.LESSON_SECTION.text(
            "lesson" to lessonTitle,
            "intro" to intro.take(800),
            "existing" to existing.joinToString("; "),
            "course" to course,
            "course_lesson" to courseLesson,
            // The sections are written at the same time, so each author has to know what the others cover.
            // Only the end of the request names the section: the same beginning is cheaper.
            "outline" to outline.joinToString("\n") { (t, g) -> "- \"$t\": ${g.ifBlank { t }}" },
            "level" to levelTitle,
            "section" to sectionTitle,
            "goal" to goal.ifBlank { sectionTitle },
            "visual_rules" to AiPrompt.LESSON_VISUALS.text()
        )
        return AiStages.retrying { previous ->
            client.completeJson(config, AiPrompt.LESSON_SYSTEM.text(), listOf(SimTurnMessage("user", prompt + AiErrors.retryNote(previous))), temperature = 0.6) { onText(withoutTitle(bodyOf(it)?.value.orEmpty(), sectionTitle)) }
                .parsing { raw ->
                    // Long markdown inside JSON is where models break the syntax; a finished text is still good.
                    val body = runCatching { JSONObject(raw).optString("body") }.getOrNull() ?: bodyOf(raw)?.takeIf { it.closed }?.value
                    body?.let { withoutTitle(it, sectionTitle) }?.takeIf { it.isNotBlank() } ?: error("Empty section \"$sectionTitle\"")
                }
        }.getOrThrow()
    }

    /** Models like to start a section with its title, which the app already shows above the text. */
    internal fun withoutTitle(body: String, title: String): String {
        val text = body.trim()
        val first = text.lineSequence().first()
        return if (first.startsWith("#") && first.trimStart('#').trim(' ', '*').equals(title.trim(), ignoreCase = true)) text.removePrefix(first).trim() else text
    }

    private fun bodyOf(raw: String) = PartialJson.strings(raw).firstOrNull { it.key == "body" }

    /** FAST: one call writes every section (shorter), for weak models and tight quotas. */
    private suspend fun writeAllSections(config: AiConfig, plan: Plan, levelTitle: String, draft: LiveDraft): List<LessonSection> {
        val outline = plan.outline
        val prompt = AiPrompt.LESSON_ALL_SECTIONS.text(
            "lesson" to plan.title,
            "intro" to plan.intro.take(800),
            "level" to levelTitle,
            "course" to plan.course,
            "outline" to outline.joinToString("\n") { (t, g) -> "- \"$t\": ${g.ifBlank { t }}" }
        )
        return AiStages.retrying { previous ->
            client.completeJson(config, AiPrompt.LESSON_SYSTEM.text(), listOf(SimTurnMessage("user", prompt + AiErrors.retryNote(previous))), temperature = 0.6) { raw ->
                var index = -1
                PartialJson.strings(raw).forEach { field ->
                    if (field.key == "title") index = outline.indexOfFirst { it.first == field.value.trim() }
                    if (field.key == "body" && index >= 0) draft.section(index, field.value, field.closed)
                }
            }.parsing { raw ->
                val byTitle = JSONObject(raw).optJSONArray("sections").toObjects()
                    .associate { it.optString("title").trim() to it.optString("body").trim() }
                val result = outline.mapNotNull { (t, _) -> byTitle[t]?.takeIf { it.isNotBlank() }?.let { LessonSection(t, it) } }
                require(result.size >= (outline.size + 1) / 2) { "The AI returned too few lesson sections" }
                outline.forEachIndexed { i, (t, _) -> if (result.none { it.title == t }) draft.failed(i) }
                result
            }
        }.getOrThrow()
    }

    /**
     * DEEP: an independent low-temperature fact check of one section (commands, timers, RFC numbers, header
     * fields). The model names the wrong fragments and what to put there; a failure keeps the original.
     */
    private suspend fun reviewSection(config: AiConfig, lessonTitle: String, section: LessonSection): LessonSection {
        val prompt = AiPrompt.LESSON_REVIEW.text("lesson" to lessonTitle, "section" to section.title, "text" to section.body)
        val raw = client.completeJson(config, AiPrompt.LESSON_SYSTEM.text(), listOf(SimTurnMessage("user", prompt)), temperature = 0.1).getOrNull()
            ?: return section
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return section
        // The whole text comes back when the player's own version of the prompt asks for it.
        val body = json.optString("body").trim().ifEmpty { corrected(section.body, json.optJSONArray("fixes").toObjects()) }
        return if (isPlausibleRewrite(section.body, body)) section.copy(body = body) else section
    }

    private suspend fun checkSources(config: AiConfig, lessonTitle: String, candidates: List<String>): List<String> {
        val checks = candidates.map(RfcIndex::check)
        val known = checks.filterIsInstance<RfcIndex.Check.Right>().map { it.source }
        val unknown = checks.filterIsInstance<RfcIndex.Check.Unknown>().map { it.source }
        if (unknown.isEmpty()) return known.distinct()
        val prompt = AiPrompt.LESSON_SOURCES.text("lesson" to lessonTitle, "candidates" to unknown.joinToString("\n") { "- $it" })
        val checked = client.completeJson(config.withoutThinking(), AiPrompt.LESSON_SYSTEM.text(), listOf(SimTurnMessage("user", prompt)), temperature = 0.1)
            .mapCatching { JSONObject(it).optJSONArray("sources").toStrings() }
            .getOrElse { candidates.filter { c -> RfcIndex.check(c) is RfcIndex.Check.Unknown } }
        return (known + checked).distinct()
    }

    private suspend fun <T> catching(block: suspend () -> T): Result<T> = try {
        Result.success(withContext(Dispatchers.Default) { block() })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    /** [text] with every "wrong" fragment replaced by its "right". A fragment that is not there exactly once is left alone. */
    internal fun corrected(text: String, fixes: List<JSONObject>): String = fixes.fold(text) { now, fix ->
        val wrong = fix.optString("wrong").trim()
        // Models lose line breaks and double spaces when they copy.
        val found = if (wrong.isEmpty()) emptyList() else
            wrong.split(Regex("\\s+")).joinToString("\\s+") { Regex.escape(it) }.toRegex().findAll(now).take(2).toList()
        found.singleOrNull()?.takeIf { fix.has("right") }?.let { now.replaceRange(it.range, fix.optString("right").trim()) } ?: now
    }

    internal fun isPlausibleRewrite(original: String, rewritten: String): Boolean =
        rewritten.isNotBlank() && rewritten.length >= original.length * 0.6

    private fun JSONArray?.toObjects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.toStrings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).trim().takeIf { s -> s.isNotBlank() } }
}
