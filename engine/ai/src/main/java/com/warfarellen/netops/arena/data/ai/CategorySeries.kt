package com.warfarellen.netops.arena.data.ai

/** Steps of the "new category" series that need no network. */
object CategorySeries {
    /** Tells the author of lesson [index] what the rest of the course covers, so that lessons do not repeat each other. */
    fun courseContext(syllabus: CategorySyllabus, index: Int, written: List<ImportedCurriculumPackDto>): String = AiPrompt.COURSE_CONTEXT.text(
        "other_lessons" to syllabus.lessons.filterIndexed { i, _ -> i != index }.joinToString("; ") { it.title },
        "tasks" to written.flatMap { it.questions }.joinToString("; ") { it.title }
    )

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
