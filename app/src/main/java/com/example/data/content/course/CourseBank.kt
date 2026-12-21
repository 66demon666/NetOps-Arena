package com.example.data.content.course

import com.example.model.ChallengeQuestion
import com.example.model.ChallengeType
import com.example.model.GameMode
import com.example.model.LessonSection
import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain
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
        sourceLabel = "Built-in курс"
    )
}

// ------------------------------------------------------------------------------------------------
// DSL
// ------------------------------------------------------------------------------------------------

class SectionBuilder(private val title: String, private val level: Int) {
    var body: String = ""
    private val pairs = mutableListOf<CourseFactPair>()
    private val values = mutableListOf<CourseFactValue>()
    private val sequences = mutableListOf<CourseFactSequence>()

    fun pair(left: String, right: String) { pairs += CourseFactPair(left, right) }
    fun value(prompt: String, vararg answers: String, hint: String = "", explanation: String = "") {
        values += CourseFactValue(prompt, answers.toList(), hint, explanation)
    }
    fun sequence(prompt: String, vararg steps: String, explanation: String = "") {
        sequences += CourseFactSequence(prompt, steps.toList(), explanation)
    }

    fun build() = CourseSectionContent(title, body.trimIndent().trim(), level, pairs, values, sequences)
}

class CourseBuilderDsl(private val topicId: String, private val domain: NetworkDomain, private val title: String) {
    var intro: String = ""
    var diagnostics: String = ""
    private val sections = mutableListOf<CourseSectionContent>()
    private val keyPoints = mutableListOf<String>()
    private val sources = mutableListOf<String>()

    fun section(title: String, level: Int = 1, block: SectionBuilder.() -> Unit) {
        sections += SectionBuilder(title, level).apply(block).build()
    }
    fun keyPoints(vararg items: String) { keyPoints += items }
    fun sources(vararg items: String) { sources += items }

    fun build() = TopicCourseContent(
        topicId, domain, title, intro.trimIndent().trim(), sections, keyPoints, diagnostics.trimIndent().trim(), sources
    )
}

fun course(topicId: String, domain: NetworkDomain, title: String, block: CourseBuilderDsl.() -> Unit): TopicCourseContent =
    CourseBuilderDsl(topicId, domain, title).apply(block).build()

object CourseBank {
    val courses: List<TopicCourseContent> by lazy {
        CourseContentL2.courses + CourseContentIp.courses + CourseContentRouting.courses +
            CourseContentSecurity.courses + CourseContentServices.courses + CourseContentOverlay.courses
    }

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
            postMortem = v.explanation.ifBlank { "Ответ: ${v.answers.first()}. См. шаг «${s.title}» курса темы." },
            standardRef = c.title,
            sourceLabel = "Built-in курс",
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
            postMortem = q.explanation.ifBlank { "Верный порядок: " + q.steps.joinToString(" → ") },
            standardRef = c.title,
            sourceLabel = "Built-in курс",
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
            sourceLabel = "Built-in курс",
            lessonStepKey = stepKey
        )

    private val PAIR_PROMPTS = listOf(
        "Сопоставьте понятия и их описание.",
        "Соедините каждый термин с верным утверждением.",
        "Что к чему относится? Сопоставьте пары.",
        "Найдите пару для каждого понятия."
    )
}
