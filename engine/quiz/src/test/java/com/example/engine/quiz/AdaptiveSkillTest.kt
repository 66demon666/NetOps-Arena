package com.example.engine.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveSkillTest {

    @Test
    fun beginnerGetsEasyTasks() {
        assertEquals(1, AdaptiveSkill.targetDifficulty(AdaptiveSkill.START_RATING))
    }

    @Test
    fun strongPlayerGetsHardTasks() {
        assertEquals(3, AdaptiveSkill.targetDifficulty(1500.0))
        assertEquals(2, AdaptiveSkill.targetDifficulty(1300.0))
    }

    @Test
    fun correctAnswerRaisesRatingAndWrongLowersIt() {
        val up = AdaptiveSkill.updatedRating(1000.0, 2, correct = true, answered = 0)
        val down = AdaptiveSkill.updatedRating(1000.0, 2, correct = false, answered = 0)
        assertTrue(up > 1000.0)
        assertTrue(down < 1000.0)
        // Solving a harder task is worth more than an easy one.
        assertTrue(up - 1000.0 > AdaptiveSkill.updatedRating(1000.0, 1, true, 0) - 1000.0)
    }

    @Test
    fun streakOfSuccessesClimbsLevels() {
        var r = AdaptiveSkill.START_RATING
        repeat(40) { i -> r = AdaptiveSkill.updatedRating(r, AdaptiveSkill.targetDifficulty(r), true, i) }
        assertEquals(3, AdaptiveSkill.targetDifficulty(r))
    }
}
