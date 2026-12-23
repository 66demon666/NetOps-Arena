package com.warfarellen.netops.arena.model

/** How hints are offered during a task. */
enum class HintMode { SHOWN, ON_REQUEST, NONE }

/**
 * What a level actually changes. One table for the task picker, the session screen and the live incident, so
 * Junior/Middle/Senior feel different everywhere. The level rules for AI are prompts, see LevelRules in engine/ai.
 */
data class LevelPolicy(
    val level: EngineerLevel,
    /** Task difficulties (1..3) allowed first; [fallbackDifficulties] when the pool is too small. */
    val difficulties: IntRange,
    val fallbackDifficulties: IntRange,
    /** Preferred difficulty inside the window. */
    val targetDifficulty: Int,
    /** Highest course-section level offline fact tasks are drawn from. */
    val factMaxLevel: Int,
    val hints: HintMode,
    /** Live incident: show ready-made next commands. */
    val suggestedCommands: Boolean,
    val xpMultiplier: Float
) {
    companion object {
        private val JUNIOR = LevelPolicy(
            level = EngineerLevel.JUNIOR,
            difficulties = 1..1, fallbackDifficulties = 1..2, targetDifficulty = 1, factMaxLevel = 1,
            hints = HintMode.SHOWN, suggestedCommands = true, xpMultiplier = 1.0f
        )
        private val MIDDLE = LevelPolicy(
            level = EngineerLevel.MIDDLE,
            difficulties = 1..3, fallbackDifficulties = 1..3, targetDifficulty = 2, factMaxLevel = 2,
            hints = HintMode.ON_REQUEST, suggestedCommands = true, xpMultiplier = 1.15f
        )
        private val SENIOR = LevelPolicy(
            level = EngineerLevel.SENIOR,
            difficulties = 2..3, fallbackDifficulties = 1..3, targetDifficulty = 3, factMaxLevel = 3,
            hints = HintMode.NONE, suggestedCommands = false, xpMultiplier = 1.35f
        )
        private val ARCHITECT = SENIOR.copy(
            level = EngineerLevel.ARCHITECT,
            difficulties = 3..3, fallbackDifficulties = 2..3, xpMultiplier = 1.5f
        )

        fun of(level: EngineerLevel): LevelPolicy = when (level) {
            EngineerLevel.JUNIOR -> JUNIOR
            EngineerLevel.MIDDLE -> MIDDLE
            EngineerLevel.SENIOR -> SENIOR
            EngineerLevel.ARCHITECT -> ARCHITECT
        }

        /** Policy of a chosen difficulty; ADAPTIVE follows the player's measured level. */
        fun forDifficulty(difficulty: QuizDifficulty, adaptiveLevel: EngineerLevel = EngineerLevel.JUNIOR): LevelPolicy =
            of(levelOf(difficulty, adaptiveLevel))

        fun levelOf(difficulty: QuizDifficulty, adaptiveLevel: EngineerLevel = EngineerLevel.JUNIOR): EngineerLevel = when (difficulty) {
            QuizDifficulty.L1_NOC -> EngineerLevel.JUNIOR
            QuizDifficulty.L2_MIDDLE -> EngineerLevel.MIDDLE
            QuizDifficulty.L3_SENIOR -> EngineerLevel.SENIOR
            QuizDifficulty.ADAPTIVE -> adaptiveLevel
        }
    }
}
