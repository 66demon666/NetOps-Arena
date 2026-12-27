package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.R


import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.TopicMasteryState

/** One step of a topic course: a digestible piece of theory followed by a short check. */
@Immutable
data class CourseStep(
    val key: String,
    val index: Int,
    val title: String,
    val body: String,
    val articleId: String?,
    val isIntro: Boolean = false,
    val isFinal: Boolean = false,
    val isRead: Boolean = false,
    val isPassed: Boolean = false,
    val isUnlocked: Boolean = false,
    val ownTaskCount: Int = 0,
    val bestScore: String? = null
) {
    val readMinutes: Int get() = (com.warfarellen.netops.arena.ui.components.MarkdownLite.wordCount(body) / 180).coerceAtLeast(1)
}

@Immutable
data class TopicCourse(
    val topicId: String,
    val steps: List<CourseStep>
) {
    val learningSteps: List<CourseStep> get() = steps.filterNot { it.isFinal }
    val passedCount: Int get() = steps.count { it.isPassed }
    val progress: Float get() = if (steps.isEmpty()) 0f else passedCount.toFloat() / steps.size
    val current: CourseStep? get() = steps.firstOrNull { it.isUnlocked && !it.isPassed }
    val isComplete: Boolean get() = steps.isNotEmpty() && steps.all { it.isPassed }
}

/**
 * Builds the course of a topic from its theory lessons: lesson intro, then each section as its own step,
 * then a final check. A step unlocks once the previous one is passed (the intro only needs reading),
 * so the player goes through the topic in order and with control, instead of one long page.
 */
object CourseBuilder {
    const val STEP_PASS_RATIO = 2.0 / 3.0
    const val FINAL_PASS_RATIO = 0.75

    fun stepKey(articleId: String, index: Int) = "$articleId#$index"
    fun finalKey(topicId: String) = "$topicId#final"

    data class Progress(val isRead: Boolean, val isPassed: Boolean, val bestCorrect: Int, val bestTotal: Int)

    fun build(
        topicId: String,
        articles: List<ManualArticle>,
        progress: Map<String, Progress>,
        ownTaskCounts: Map<String, Int>
    ): TopicCourse {
        val allTheory = articles.filter { it.topicId == topicId && it.section != ManualSection.GUIDE }
            .ifEmpty { articles.filter { it.topicId == topicId } }
        // Sectioned lessons (built-in courses, AI-written lessons) form the course; short reference
        // articles join only when a topic has nothing sectioned yet.
        val theory = allTheory.filter { it.sections.isNotEmpty() }.ifEmpty { allTheory }
            .sortedBy { if (it.id.startsWith("course_")) 0 else 1 } // built-in course first, own lessons after
        val raw = mutableListOf<CourseStep>()
        theory.forEach { art ->
            if (art.sections.isEmpty()) {
                raw += CourseStep(
                    key = stepKey(art.id, 0),
                    index = 0,
                    title = art.title,
                    body = compactLessonBody(art),
                    articleId = art.id
                )
            } else {
                raw += CourseStep(
                    key = stepKey(art.id, -1),
                    index = 0,
                    title = AppText.get(R.string.topic_course_vvedenie, art.title),
                    body = art.summary,
                    articleId = art.id,
                    isIntro = true
                )
                art.sections.forEachIndexed { i, sec ->
                    raw += CourseStep(
                        key = stepKey(art.id, i),
                        index = 0,
                        title = sec.title,
                        body = sec.body + if (i == art.sections.lastIndex) summaryTail(art) else "",
                        articleId = art.id
                    )
                }
            }
        }
        if (raw.isEmpty()) return TopicCourse(topicId, emptyList())
        raw += CourseStep(
            key = finalKey(topicId),
            index = 0,
            title = AppText.get(R.string.topic_course_itogovyy_kontrol_po_teme),
            body = AppText.get(R.string.topic_course_smeshannye_zadachi_po_vsey),
            articleId = null,
            isFinal = true
        )

        var previousPassed = true
        return TopicCourse(
            topicId,
            raw.mapIndexed { i, step ->
                val p = progress[step.key]
                // The intro has no check: reading it is enough to move on.
                val passed = (p?.isPassed == true) || (step.isIntro && p?.isRead == true)
                val unlocked = previousPassed
                previousPassed = passed
                step.copy(
                    index = i,
                    isRead = p?.isRead == true,
                    isPassed = passed,
                    isUnlocked = unlocked,
                    ownTaskCount = ownTaskCounts[step.key] ?: 0,
                    bestScore = p?.takeIf { it.bestTotal > 0 }?.let { "${it.bestCorrect}/${it.bestTotal}" }
                )
            }
        )
    }

    /**
     * Marks which topics are started and which are completed: every step and the final check are passed.
     * A topic without lessons has no course to pass: it is completed once all its tasks are solved.
     */
    fun withCourseProgress(
        topics: List<TopicMasteryState>,
        articles: List<ManualArticle>,
        progress: Map<String, Progress>
    ): List<TopicMasteryState> {
        val byTopic = articles.groupBy { it.topicId }
        val opened = progress.filterValues { it.isRead || it.isPassed }.keys.mapTo(HashSet()) { it.substringBeforeLast('#') }
        return topics.map { t ->
            val id = t.topic.id
            val own = byTopic[id]
            t.copy(
                isStarted = t.attempts > 0 || id in opened || own.orEmpty().any { it.id in opened },
                isCompleted = if (own == null) t.totalQuestions > 0 && t.masteredQuestions == t.totalQuestions
                // The final check is the cheap test: the course is built only for the few topics that passed it.
                else progress[finalKey(id)]?.isPassed == true && build(id, own, progress, emptyMap()).isComplete
            )
        }
    }

    private fun compactLessonBody(art: ManualArticle): String = buildString {
        appendLine(art.summary)
        if (art.keyPoints.isNotEmpty()) {
            appendLine()
            appendLine(AppText.get(R.string.topic_course_glavnoe))
            art.keyPoints.forEach { appendLine("- $it") }
        }
        if (art.cliSnippet.isNotBlank()) {
            appendLine()
            appendLine(AppText.get(R.string.topic_course_diagnostika))
            appendLine("```")
            appendLine(art.cliSnippet)
            appendLine("```")
        }
    }.trim()

    private fun summaryTail(art: ManualArticle): String = buildString {
        if (art.keyPoints.isNotEmpty()) {
            append(AppText.get(R.string.topic_course_n_n_itogi_uroka))
            art.keyPoints.forEach { append("- ").append(it).append('\n') }
        }
        if (art.cliSnippet.isNotBlank()) {
            append(AppText.get(R.string.topic_course_n_shpargalka_komand_n)).append(art.cliSnippet).append("\n```\n")
        }
    }
}
