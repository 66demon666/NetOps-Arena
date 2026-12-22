package com.warfarellen.netops.arena.engine.quiz

import kotlin.math.abs
import kotlin.math.pow

/**
 * Elo-style skill model: every task has a rating derived from its difficulty (1..3), every topic has a
 * player rating. After each answer the player rating moves toward the observed result. Task selection
 * aims at ~70% expected success: hard enough to learn, easy enough to stay motivated.
 */
object AdaptiveSkill {
    const val START_RATING = 1000.0
    const val TARGET_SUCCESS = 0.7

    /**
     * Task ratings sit ~147 points below the level thresholds (Junior 1000, Middle 1150, Senior 1300), because
     * a ~70% expected success is reached at taskRating + 147. So a player exactly at a level's threshold is
     * served that level's tasks: Junior → 1, Middle → 2, Senior → 3.
     */
    fun taskRating(difficulty: Int): Double = 850.0 + 150.0 * (difficulty.coerceIn(1, 3) - 1)

    fun expectedSuccess(playerRating: Double, difficulty: Int): Double =
        1.0 / (1.0 + 10.0.pow((taskRating(difficulty) - playerRating) / 400.0))

    /** K shrinks as the topic accumulates answers, so early results move the rating faster. */
    fun kFactor(answered: Int): Double = when {
        answered < 10 -> 48.0
        answered < 40 -> 32.0
        else -> 20.0
    }

    /**
     * [gainWeight] scales only a rise of the rating (see [gainWeight]); a wrong answer always counts in full.
     */
    fun updatedRating(
        playerRating: Double,
        difficulty: Int,
        correct: Boolean,
        answered: Int,
        gainWeight: Double = 1.0
    ): Double {
        val expected = expectedSuccess(playerRating, difficulty)
        val delta = kFactor(answered) * ((if (correct) 1.0 else 0.0) - expected)
        return (playerRating + if (correct) delta * gainWeight else delta).coerceIn(600.0, 2200.0)
    }

    /**
     * How much a correct answer proves: the first solution counts in full, a scheduled review or a corrected
     * mistake by half, solving the same task again before its review is due not at all. A hint halves the result.
     */
    fun gainWeight(solvedBefore: Boolean, isReviewDue: Boolean, hintUsed: Boolean): Double {
        val novelty = when {
            !solvedBefore -> 1.0
            isReviewDue -> 0.5
            else -> 0.0
        }
        return if (hintUsed) novelty / 2 else novelty
    }

    /** Difficulty 1..3 whose expected success is closest to [TARGET_SUCCESS]. */
    fun targetDifficulty(playerRating: Double): Int =
        (1..3).minBy { abs(expectedSuccess(playerRating, it) - TARGET_SUCCESS) }
}
