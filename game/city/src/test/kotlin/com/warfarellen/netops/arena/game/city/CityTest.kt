package com.warfarellen.netops.arena.game.city

import com.warfarellen.netops.arena.game.core.Clock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class CityTest {
    private val seeds = 1L..150L

    @Test fun `any number gives a whole city and the same number gives the same one`() = seeds.forEach { seed ->
        val c = Town.found(seed, 0)
        val m = c.map
        assertTrue("$seed", m.crossings.all { it.id == 0 || m.way(0, it.id) != null })
        assertEquals(c.buildings, Town.found(seed, 0).buildings)
        Kind.entries.forEach { k -> assertTrue("$seed $k", c.buildings.any { it.kind == k && it.since == 0L }) }
        assertEquals("$seed", c.buildings.size, c.buildings.map { it.id }.toSet().size)
        c.buildings.forEachIndexed { i, a -> c.buildings.drop(i + 1).forEach { b -> assertTrue("$seed: ${a.id} on ${b.id}", hypot(a.x - b.x, a.y - b.y) >= 6.4f) } }
    }

    @Test fun `cities differ`() { assertNotEquals(Town.found(1, 0).buildings, Town.found(2, 0).buildings) }

    @Test fun `the river is crossed only by bridges`() = seeds.forEach { seed ->
        val m = CityMap.of(seed)
        val bridges = m.streets.filter { it.isBridge }
        assertEquals("$seed", 2, bridges.size)
        val top = m.crossings.first(); val bottom = m.crossings.last()
        assertTrue(m.way(top.id, bottom.id)!!.any { it.isBridge })
        assertNull(m.way(top.id, bottom.id, bridges.map { it.id }.toSet()))
        assertNotNull(m.way(top.id, bottom.id, setOf(bridges.first().id)))
    }

    @Test fun `the first house is near the office`() = seeds.forEach { seed ->
        val c = Town.found(seed, 0)
        val (base, house) = c.buildings[0] to c.buildings[1]
        assertEquals(Kind.BASE to Kind.HOUSE, base.kind to house.kind)
        assertTrue("$seed", c.map.way(base.crossing, house.crossing)!!.sumOf { it.meters } < 700)
    }

    @Test fun `a fair price usually wins, a greedy one hardly ever`() {
        val c = Town.found(3, 0)
        val b = c.buildings.first { it.kind == Kind.SCHOOL }
        val fair = Town.fairPrice(b)
        assertTrue(Town.chance(c, b, fair, 50) in 50..80)
        assertTrue(Town.chance(c, b, fair * 8 / 5, 50) < 10)
        val won = (1..200).count { i -> Town.live(Town.bid(c, b.id, fair, 0), 2 * Clock.DAY, 50, 7.0, Random(i)).first.building(b.id)!!.owner == Owner.OURS }
        assertTrue("$won", won in 100..160)
    }

    @Test fun `new buildings appear in their time`() {
        val c = Town.found(4, 0)
        val late = c.buildings.filter { it.since > 0 }.minBy { it.since }
        assertTrue(Town.live(c, late.since + 1, 30, 7.0, Random(1)).second.contains(CityNews.Appeared(late.id)))
    }
}
