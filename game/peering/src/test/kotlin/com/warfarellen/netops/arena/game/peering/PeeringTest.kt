package com.warfarellen.netops.arena.game.peering

import com.warfarellen.netops.arena.game.core.Static
import com.warfarellen.netops.arena.game.core.Use
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PeeringTest {
    private val two = Peering(listOf(Deal(1, Partner.BACKBONE, 0, 300, 0), Deal(2, Partner.CROSSROADS, 0, 1000, 0)))
    private fun speaker(hasCpu: Boolean = true, peers: List<Int> = listOf(1, 2), statics: List<Static> = emptyList(), around: Set<Int> = setOf(1, 2)) =
        Speaker(10, 11, statics, hasCpu, peers.map { Voice(100 + it, true, true, it, emptyList()) }, false, around)

    @Test fun `without a processor there is no session and no routes`() {
        assertTrue(Meetings.routes(two, listOf(speaker(hasCpu = false)), true, 1).getValue(10).isEmpty())
        assertEquals(2, Meetings.routes(two, listOf(speaker()), true, 1).getValue(10).size)
    }

    @Test fun `a session needs a cable, an own system and a living neighbour`() {
        assertFalse(Meetings.sessions(two, listOf(speaker(around = setOf(1))), true, 1).last().isOpen)
        assertFalse(Meetings.sessions(two, listOf(speaker()), false, 1).first().isOpen)
        assertFalse(Meetings.sessions(Meetings.fail(two, 1, 50), listOf(speaker()), true, 10).first().isOpen)
        assertTrue(Meetings.sessions(Meetings.fail(two, 1, 50), listOf(speaker()), true, 60).first().isOpen)
    }

    @Test fun `films go to the exchange, the web to the operator, everything to the static route at last`() {
        val t = Meetings.routes(two, listOf(speaker(statics = listOf(Static(1)))), true, 1).getValue(10)
        assertEquals(2, t.filter { Use.VIDEO in it.uses }.minBy { it.rank }.via)
        assertEquals(1, t.filter { Use.WEB in it.uses }.minBy { it.rank }.via)
        assertEquals(Route.Source.STATIC, t.maxBy { it.rank }.from)
    }

    @Test fun `routes spread from device to device`() {
        val border = Speaker(1, 101, emptyList(), true, listOf(Voice(5, true, true, 1, emptyList())), true, setOf(1, 102))
        val middle = Speaker(2, 102, emptyList(), true, emptyList(), true, setOf(101, 103))
        val far = Speaker(3, 103, emptyList(), true, emptyList(), true, setOf(102))
        val t = Meetings.routes(two, listOf(border, middle, far), true, 1)
        assertEquals(101, t.getValue(2).first().via)
        assertEquals(102, t.getValue(3).first().via)
        assertTrue(t.getValue(3).first().isOwn)
    }

    @Test fun `the peak of the day makes the bill`() {
        val p = Meetings.measure(Meetings.measure(two, mapOf(1 to 100.0)), mapOf(1 to 40.0))
        val (next, bill) = Meetings.midnight(p)
        assertEquals(14 + 62 + 90.0, bill, 0.01)
        assertEquals(0.0, next.deals.first().peak, 0.0)
    }
}
