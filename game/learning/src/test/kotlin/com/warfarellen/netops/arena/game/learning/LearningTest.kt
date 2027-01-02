package com.warfarellen.netops.arena.game.learning

import com.warfarellen.netops.arena.game.core.Tech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LearningTest {
    @Test fun `steps go in order but may be done ahead`() {
        val (l, new) = Teacher.look(Learning()) { it == Step.HOUSE || it == Step.SCHEME }
        assertEquals(listOf(Step.HOUSE, Step.SCHEME), new)
        assertEquals(Step.MOUNT, l.step)
        assertNull(l.copy(isSilent = true).step)
    }

    @Test fun `every technology of the scheme has its experiment`() = Tech.entries.filter { it != Tech.FIBRE }.forEach { assertEquals(it, Exercise.of(it)?.tech) }

    @Test fun `hints make an experiment cheaper and the second time is free of charge`() {
        assertEquals(listOf(3, 2, 1, 0), (0..3).map { Teacher.worth(Learning(), Exercise.BGP, it) })
        assertEquals(0, Teacher.worth(Teacher.pass(Learning(), Exercise.BGP), Exercise.BGP, 0))
    }
}
