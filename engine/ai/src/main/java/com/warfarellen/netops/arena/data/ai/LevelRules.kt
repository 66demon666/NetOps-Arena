package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.LevelPolicy

private val LevelPolicy.isSenior: Boolean get() = level == EngineerLevel.SENIOR
private val LevelPolicy.isArchitect: Boolean get() = level == EngineerLevel.ARCHITECT

/** Rules for AI-generated tasks and incidents of this level. An architect also gets the senior ones. */
val LevelPolicy.taskRubric: String
    get() = AiPrompt.LEVEL_TASKS.text(
        "junior" to (level == EngineerLevel.JUNIOR), "middle" to (level == EngineerLevel.MIDDLE), "senior" to (isSenior || isArchitect), "architect" to isArchitect
    )

/** Rules for AI-written lessons for this level. */
val LevelPolicy.lessonRubric: String
    get() = AiPrompt.LEVEL_LESSONS.text(
        "junior" to (level == EngineerLevel.JUNIOR), "middle" to (level == EngineerLevel.MIDDLE), "senior" to isSenior, "architect" to isArchitect
    )

/** Rules for AI-made packet-builder tasks and protocol-debugger traces. */
val LevelPolicy.labRubric: String
    get() = AiPrompt.LEVEL_LABS.text("junior" to (level == EngineerLevel.JUNIOR), "middle" to (level == EngineerLevel.MIDDLE), "senior" to (isSenior || isArchitect))
