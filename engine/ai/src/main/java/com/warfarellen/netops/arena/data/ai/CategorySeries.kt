package com.warfarellen.netops.arena.data.ai

/** Steps of the "new category" series that need no network. */
object CategorySeries {
    /** Tells the author of lesson [index] what the rest of the course covers, so that lessons do not repeat each other. */
    fun courseContext(syllabus: CategorySyllabus, index: Int, written: List<ImportedCurriculumPackDto>): String = buildString {
        append("The lesson is part of a course. The other lessons cover: ")
        append(syllabus.lessons.filterIndexed { i, _ -> i != index }.joinToString("; ") { it.title })
        append(". Do not retell their material and do not test it.")
        val tasks = written.flatMap { it.questions }.map { it.title }
        if (tasks.isNotEmpty()) append(" Tasks that already exist in the course, do not repeat what they test: ${tasks.joinToString("; ")}.")
    }

    /** Binds a generated [pack] to its place in the course under the unique [topicId]. */
    fun attach(
        pack: ImportedCurriculumPackDto,
        category: CurriculumCategoryDto,
        lesson: SyllabusLesson,
        topicId: String,
        isFirst: Boolean
    ): ImportedCurriculumPackDto = pack.copy(
        // The category is created with the first lesson that imports; later ones only reference it.
        category = if (isFirst) category.copy(sourceLabel = pack.topic.sourceLabel) else null,
        topic = pack.topic.copy(id = topicId, categoryId = category.id, titleRu = lesson.title, tier = lesson.tier),
        questions = pack.questions.map { it.copy(categoryId = category.id, topicId = topicId) },
        article = pack.article?.copy(id = "man_$topicId", categoryId = category.id, topicId = topicId)
    )
}
