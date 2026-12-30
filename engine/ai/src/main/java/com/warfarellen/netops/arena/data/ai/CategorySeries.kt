package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.LessonSectionsCodec
import org.json.JSONObject

/** What the author of one lesson has to know about the rest of its course. */
data class CoursePlace(
    /** The lessons of the course with their sections, one per line; the same text for every lesson of a planned course. */
    val otherLessons: String,
    /** Titles of the tasks the course already has. */
    val tasks: String = "",
    /** Sections of this lesson when the course programme has fixed them: title to learning goal. */
    val outline: List<Pair<String, String>> = emptyList(),
    /** Which of the lessons is being written; empty for a lesson that is not in the list. */
    val lesson: String = ""
) {
    /**
     * Stands first in every request of the course and must not differ between lessons: services charge a fraction of
     * the price for the beginning of a request they have seen before.
     */
    fun prompt(): String = if (otherLessons.isBlank()) "" else AiPrompt.COURSE_CONTEXT.text("other_lessons" to otherLessons)
}

/** Steps of the "new category" series that need no network. */
object CategorySeries {
    const val MIN_SECTIONS = 3
    const val MAX_SECTIONS = 8
    const val MIN_LESSONS = 3
    const val MAX_LESSONS = 16
    /** For the fast depth, which is meant for tight limits of a service. */
    const val MAX_LESSONS_FAST = 8
    private const val MAX_CONTEXT_CHARS = 8000

    /** Tells the author of lesson [index] what the rest of the course covers, so that lessons do not repeat each other. */
    fun coursePlace(syllabus: CategorySyllabus, index: Int, written: List<ImportedCurriculumPackDto>) = CoursePlace(
        otherLessons = if (syllabus.lessons.size < 2) "" else syllabus.lessons.mapIndexed { i, lesson ->
            describe("Lesson ${i + 1}", lesson.title, lesson.sections.map { it.first }.ifEmpty { listOf(lesson.focus) })
        }.joinToString("\n"),
        tasks = written.flatMap { it.questions }.joinToString("; ") { it.title },
        outline = syllabus.lessons[index].sections,
        lesson = "lesson ${index + 1} of the course, \"${syllabus.lessons[index].title}\""
    )

    /**
     * The plan as the player left it: the course page sorts lessons by tier, so the tiers are dealt out again along
     * the player's order.
     */
    fun inPlayersOrder(syllabus: CategorySyllabus): CategorySyllabus {
        val tiers = syllabus.lessons.map { it.tier }.sorted()
        return syllabus.copy(lessons = syllabus.lessons.mapIndexed { i, lesson -> lesson.copy(tier = tiers[i]) })
    }

    /** For one more lesson in a category that exists: [lessons] are the titles of its lessons with their sections. */
    fun placeAmong(lessons: List<Pair<String, List<String>>>) =
        CoursePlace(lessons.joinToString("\n") { (title, sections) -> describe("Lesson", title, sections) }.take(MAX_CONTEXT_CHARS))

    private fun describe(name: String, title: String, sections: List<String>): String {
        val known = sections.filter { it.isNotBlank() }
        return "- $name \"$title\"" + if (known.isEmpty()) "" else ": " + known.joinToString("; ")
    }

    /** Binds a generated [pack] to its place in the course under the unique [topicId], after the lesson [previousTopicId]. */
    fun attach(
        pack: ImportedCurriculumPackDto,
        category: CurriculumCategoryDto,
        lesson: SyllabusLesson,
        topicId: String,
        previousTopicId: String
    ): ImportedCurriculumPackDto = pack.copy(
        category = null,
        topic = pack.topic.copy(id = topicId, categoryId = category.id, titleRu = lesson.title, tier = lesson.tier, prerequisitesCsv = previousTopicId),
        questions = pack.questions.map { it.copy(categoryId = category.id, topicId = topicId) },
        article = pack.article?.copy(id = "man_$topicId", categoryId = category.id, topicId = topicId)
    )

    /** Sections that repeat a section of an earlier lesson almost word for word: "4.2" to "1.3". */
    internal fun repeatedSections(lessons: List<SyllabusLesson>): Map<String, String> {
        val kept = ArrayList<Triple<Int, String, String>>()
        val out = LinkedHashMap<String, String>()
        lessons.forEachIndexed { l, lesson ->
            lesson.sections.forEachIndexed { s, (title, _) ->
                val number = "${l + 1}.${s + 1}"
                val twin = kept.firstOrNull { it.first != l && CategoryReviewer.similarity(it.third, title) >= 0.75 }
                if (twin != null) out[number] = twin.second else kept += Triple(l, number, title)
            }
        }
        return out
    }

    /**
     * Applies the check of the programme: a repeated section gets other material or is dropped. Without a good
     * replacement a section stays when its lesson would become too short.
     */
    internal fun withoutRepeats(syllabus: CategorySyllabus, reply: JSONObject?): CategorySyllabus {
        val lessons = syllabus.lessons.map { it.sections.map<Pair<String, String>, Pair<String, String>?> { s -> s }.toMutableList() }
        val changes = reply?.optJSONArray("changes")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
        fun drop(lesson: Int, section: Int) {
            val sections = lessons[lesson]
            if (sections.count { it != null } > MIN_SECTIONS) sections[section] = null
        }
        changes.forEach { change ->
            val (l, s) = position(change.optString("section")) ?: return@forEach
            if (lessons.getOrNull(l)?.getOrNull(s) == null) return@forEach
            val title = change.optString("title").trim()
            val isNew = title.isNotBlank() && lessons.flatten().filterNotNull().none { CategoryReviewer.similarity(it.first, title) >= 0.75 }
            if (isNew) lessons[l][s] = title to change.optString("goal").trim() else drop(l, s)
        }
        fun result() = syllabus.copy(lessons = syllabus.lessons.mapIndexed { i, lesson -> lesson.copy(sections = lessons[i].filterNotNull()) })
        // From the end, so that the numbers of the sections before stay right.
        val checked = result()
        lessons.forEachIndexed { i, sections -> sections.clear(); sections += checked.lessons[i].sections }
        repeatedSections(checked.lessons).keys.mapNotNull(::position).asReversed().forEach { (l, s) -> drop(l, s) }
        return result()
    }

    private fun position(number: String): Pair<Int, Int>? =
        Regex("(\\d+)\\.(\\d+)").find(number)?.destructured?.let { (l, s) -> l.toInt() - 1 to s.toInt() - 1 }

    /** The plan of a finished lesson, to write its tasks later. */
    internal fun planOf(article: CurriculumArticleDto): LessonWriter.Plan = LessonWriter.Plan(
        title = article.title,
        intro = article.summary,
        outline = LessonSectionsCodec.decode(article.sectionsJson).map { it.title to it.body.take(SECTION_EXCERPT) },
        keyPoints = CategoryReviewer.strings(article.keyPointsJson),
        diagnostics = article.cliSnippet,
        sources = emptyList()
    )

    private const val SECTION_EXCERPT = 700
}
