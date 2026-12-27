package com.warfarellen.netops.arena.data.content.course

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import kotlin.random.Random

/**
 * Built-in, offline course content: every curriculum topic has a step-by-step lesson whose sections carry
 * structured facts (term pairs, exact values, ordered sequences). [FactTaskGenerator] turns those facts into
 * fresh, varied tasks on every run, so courses, step checks and topic practice work fully without AI.
 */
data class CourseFactPair(val left: String, val right: String)

data class CourseFactValue(
    val prompt: String,
    val answers: List<String>,
    val hint: String = "",
    val explanation: String = ""
)

data class CourseFactSequence(val prompt: String, val steps: List<String>, val explanation: String = "")

data class CourseSectionContent(
    val title: String,
    val body: String,
    val level: Int,
    val pairs: List<CourseFactPair>,
    val values: List<CourseFactValue>,
    val sequences: List<CourseFactSequence>
)

data class TopicCourseContent(
    val topicId: String,
    val domain: NetworkDomain,
    val title: String,
    val intro: String,
    val sections: List<CourseSectionContent>,
    val keyPoints: List<String>,
    val diagnostics: String,
    val sources: List<String>
) {
    val articleId: String get() = "course_$topicId"

    fun toArticle(): ManualArticle = ManualArticle(
        id = articleId,
        domain = domain,
        topicId = topicId,
        section = ManualSection.THEORY_NETWORK,
        title = title,
        summary = intro,
        cliSnippet = diagnostics,
        keyPoints = keyPoints,
        sources = sources,
        sections = sections.map { LessonSection(it.title, it.body) },
        sourceLabel = AppText.get(R.string.code_built_in_course)
    )
}

object CourseBank {
    val courses: List<TopicCourseContent> by lazy { BuiltInContent.topics.map { it.course } }

    private val byTopic by lazy { courses.associateBy { it.topicId } }
    private val byArticle by lazy { courses.associateBy { it.articleId } }

    fun forTopic(topicId: String): TopicCourseContent? = byTopic[topicId]
    fun forArticle(articleId: String): TopicCourseContent? = byArticle[articleId]

    val articles: List<ManualArticle> by lazy { courses.map { it.toArticle() } }
}

// ------------------------------------------------------------------------------------------------
// Offline task generator
// ------------------------------------------------------------------------------------------------

/**
 * Builds tasks from course facts. Each call samples different pairs, values and sequences and shuffles
 * their order, so repeated practice is varied; generated ids start with "gen_fact_" (no SM-2 record, but
 * the topic skill rating still moves).
 */
object FactTaskGenerator {

    /** Tasks that check one course step ("course_<topic>#<sectionIndex>"). */
    fun forStep(stepKey: String, count: Int = 3, random: Random = Random.Default): List<ChallengeQuestion> {
        val articleId = stepKey.substringBefore('#')
        val index = stepKey.substringAfter('#').toIntOrNull() ?: return emptyList()
        val course = CourseBank.forArticle(articleId) ?: return emptyList()
        val section = course.sections.getOrNull(index) ?: return emptyList()
        // Neighbouring sections supply distractor pairs when a section has few of its own.
        val pool = course.sections.flatMap { it.pairs }
        return build(course, listOf(section), pool, count, random, stepKey)
    }

    /** Mixed tasks across the whole topic, optionally limited to a difficulty (1..3). */
    fun forTopic(topicId: String, count: Int, maxLevel: Int = 3, random: Random = Random.Default): List<ChallengeQuestion> {
        val course = CourseBank.forTopic(topicId) ?: return emptyList()
        val sections = course.sections.filter { it.level <= maxLevel }.ifEmpty { course.sections }
        return build(course, sections, course.sections.flatMap { it.pairs }, count, random, stepKey = "")
    }

    private fun build(
        course: TopicCourseContent,
        sections: List<CourseSectionContent>,
        pairPool: List<CourseFactPair>,
        count: Int,
        random: Random,
        stepKey: String
    ): List<ChallengeQuestion> {
        // Candidates are only recipes: a track drill asks every topic for one task, so building all of them is wasted work.
        val values = sections.flatMap { sec -> sec.values.map { v -> { valueTask(course, sec, v, random, stepKey) } } }
        val sequences = sections.flatMap { sec -> sec.sequences.map { q -> { sequenceTask(course, sec, q, random, stepKey) } } }
        val pairs = sections
            .filter { sec -> (sec.pairs + pairPool).distinctBy { it.left }.size >= 3 }
            .map { sec -> { pairsTask(course, sec, pickPairs(sec.pairs, pairPool, random), random, stepKey) } }
        // Interleave task types for variety, then cap.
        val byType = listOf(values, sequences, pairs).filter { it.isNotEmpty() }.map { it.shuffled(random).toMutableList() }
        val out = mutableListOf<ChallengeQuestion>()
        while (out.size < count && byType.any { it.isNotEmpty() }) {
            byType.shuffled(random).forEach { if (it.isNotEmpty() && out.size < count) out += it.removeAt(0).invoke() }
        }
        return out
    }

    /** Up to four pairs, the section's own first. */
    private fun pickPairs(own: List<CourseFactPair>, pool: List<CourseFactPair>, random: Random): List<CourseFactPair> =
        (own.shuffled(random) + (pool - own.toSet()).shuffled(random)).distinctBy { it.left }.take(4)

    private fun id(random: Random) = "gen_fact_" + random.nextLong().toULong().toString(36)

    private fun valueTask(c: TopicCourseContent, s: CourseSectionContent, v: CourseFactValue, r: Random, stepKey: String) =
        ChallengeQuestion(
            id = id(r),
            domain = c.domain,
            topicId = c.topicId,
            modeTag = GameMode.TRACK_DRILL,
            difficulty = s.level,
            challengeType = ChallengeType.EXACT_INPUT,
            title = s.title,
            scenario = v.prompt,
            expectedAnswers = v.answers,
            inputHint = v.hint,
            postMortem = v.explanation.ifBlank { AppText.get(R.string.code_answer_see_the_step_of_the_topic_course, v.answers.first(), s.title) },
            standardRef = c.title,
            sourceLabel = AppText.get(R.string.code_built_in_course),
            lessonStepKey = stepKey
        )

    private fun sequenceTask(c: TopicCourseContent, s: CourseSectionContent, q: CourseFactSequence, r: Random, stepKey: String): ChallengeQuestion {
        val order = q.steps.indices.shuffled(r)
        return ChallengeQuestion(
            id = id(r),
            domain = c.domain,
            topicId = c.topicId,
            modeTag = GameMode.TRACK_DRILL,
            difficulty = s.level,
            challengeType = ChallengeType.ORDERED_SEQUENCE,
            title = s.title,
            scenario = q.prompt,
            options = order.map { q.steps[it] },
            correctOrderIndices = q.steps.indices.map { order.indexOf(it) },
            postMortem = q.explanation.ifBlank { AppText.get(R.string.code_the_right_order) + q.steps.joinToString(" → ") },
            standardRef = c.title,
            sourceLabel = AppText.get(R.string.code_built_in_course),
            lessonStepKey = stepKey
        )
    }

    private fun pairsTask(c: TopicCourseContent, s: CourseSectionContent, picked: List<CourseFactPair>, r: Random, stepKey: String) =
        ChallengeQuestion(
            id = id(r),
            domain = c.domain,
            topicId = c.topicId,
            modeTag = GameMode.TRACK_DRILL,
            difficulty = s.level,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = s.title,
            scenario = PAIR_PROMPTS[r.nextInt(PAIR_PROMPTS.size)],
            matchPairs = picked.map { it.left to it.right },
            postMortem = picked.joinToString("\n") { "• ${it.left} — ${it.right}" },
            standardRef = c.title,
            sourceLabel = AppText.get(R.string.code_built_in_course),
            lessonStepKey = stepKey
        )

    private val PAIR_PROMPTS = listOf(
        AppText.get(R.string.code_match_the_concepts_with_their_descriptions),
        AppText.get(R.string.code_connect_each_term_with_the_right_statement),
        AppText.get(R.string.code_what_belongs_to_what_match_the_pairs),
        AppText.get(R.string.code_find_a_pair_for_each_concept)
    )
}
