package com.warfarellen.netops.arena.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClockTest {
    @Test fun `homes are busiest in the evening and offices at noon`() {
        val hours = (0 until 24).map { it.toDouble() }
        assertEquals(21.0, hours.maxBy { Clock.home(it) }, 0.0)
        assertTrue(Clock.home(4.0) < 0.25 && Clock.home(21.0) > 0.99)
        assertTrue(Clock.work(12.0) > 0.9 && Clock.work(3.0) < 0.1)
    }

    @Test fun `a term of daytime skips the night`() {
        val evening = 20 * Clock.HOUR
        assertEquals(Clock.DAY + 10 * Clock.HOUR, Clock.due(evening, 2.0))
        assertEquals(2, Clock.day(Clock.due(evening, 2.0)))
    }

    @Test fun `dice give the same game for the same seed`() {
        assertEquals(Dice(5).roll().second.nextInt(), Dice(5).roll().second.nextInt())
        assertTrue(Dice(5).roll().first != Dice(5))
    }
}
