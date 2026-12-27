package com.warfarellen.netops.arena.engine.quiz

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AdaptiveSkillTest {

    @Test
    fun beginnerGetsEasyTasks() {
        assertEquals(1, AdaptiveSkill.targetDifficulty(AdaptiveSkill.START_RATING))
    }

    @Test
    fun strongPlayerGetsHardTasks() {
        assertEquals(3, AdaptiveSkill.targetDifficulty(1500.0))
        // Level thresholds line up with task difficulties: Middle gets 2, Senior gets 3.
        assertEquals(2, AdaptiveSkill.targetDifficulty(1150.0))
        assertEquals(3, AdaptiveSkill.targetDifficulty(1300.0))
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
