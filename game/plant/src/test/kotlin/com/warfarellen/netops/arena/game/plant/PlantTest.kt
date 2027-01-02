package com.warfarellen.netops.arena.game.plant

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.WorkKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlantTest {
    private val room = Room(1, 7, 8)
    private fun with(vararg gear: Gear) = gear.foldIndexed(Plant(rooms = listOf(room))) { i, p, g -> Mounting.mount(p.copy(items = p.items + Item(10 + i, g)), 10 + i, 1, null).first }

    @Test fun `things take their places and do not overlap`() {
        val p = with(Gear.SWITCH, Gear.ROUTER, Gear.UPS)
        assertEquals(listOf(0, 1, 3), p.inRoom(1).map { it.unit })
        assertEquals(Cannot.NO_SPACE, Mounting.mount(p, 10, 1, 2).second)
        assertNull(Mounting.mount(p, 10, 1, 7).second)
        assertEquals(Cannot.NO_SPACE, Mounting.mount(p, 11, 1, 7).second)
    }

    @Test fun `an order comes in the morning of its day`() {
        val p = Mounting.order(Plant(), Gear.SWITCH, 2, Supplier.TOWN, 20 * Clock.HOUR)
        val ids = generateSequence(1) { it + 1 }.iterator()
        assertTrue(Mounting.arrived(p, Clock.DAY + 8 * Clock.HOUR, ids).second.isEmpty())
        assertEquals(2, Mounting.arrived(p, Clock.DAY + 9 * Clock.HOUR, ids).first.shelf.size)
    }

    @Test fun `copper is too short for a warehouse until a cabinet stands in the hall`() {
        val zones = Mounting.zones(Shape.HALL, 1, 24)
        val far = zones.last()
        assertFalse(Mounting.fits(Reel.COPPER, Mounting.distance(far, room, zones)))
        assertTrue(Mounting.fits(Reel.COPPER, Mounting.distance(far, room.copy(zone = far.index), zones)))
        assertTrue(Mounting.zones(Shape.SHOPS, 1, 72).any { it.isNoisy && Mounting.noise(Reel.COPPER, 40, true) > 0 && Mounting.noise(Reel.SHIELDED, 40, true) == 0.0 })
    }

    @Test fun `floors give sockets only when they are wired`() {
        val zones = Mounting.zones(Shape.FLATS, 4, 24)
        val (p, need) = Mounting.run(Plant(rooms = listOf(room)), 50, 7, zones[1], room, Reel.COPPER, zones)
        assertTrue(need.hours in 0.3..1.0)
        assertEquals(0, Mounting.wired(p, 7, zones, 1))
        assertEquals(6, Mounting.wired(Mounting.done(p, WorkKind.RUN, 50), 7, zones, 1))
    }

    @Test fun `heat and hanging cords make things old, fans help`() {
        val hot = with(Gear.ROUTER, Gear.ROUTER, Gear.ROUTER).let { it.copy(lays = listOf(Lay(1, 1, 1, Reel.COPPER, 1, lanes = 40))) }
        val cool = with(Gear.ROUTER, Gear.ROUTER, Gear.ROUTER, Gear.FANS, Gear.ORGANIZER).let { Mounting.tidy(it.copy(lays = listOf(Lay(1, 1, 1, Reel.COPPER, 1, lanes = 40))), 1).first }
        assertTrue(Mounting.climate(hot, room).temperature > 45)
        assertTrue(Mounting.climate(cool, room).temperature < 35)
        fun left(p: Plant) = Mounting.age(p, 20.0, Random(1)).first.items.first().condition
        assertTrue(left(hot) < left(cool) - 10)
    }

    @Test fun `a battery keeps the rack alive for some minutes`() {
        val b = listOf(Blackout(7, 0, 3 * Clock.HOUR))
        val bare = with(Gear.SWITCH).let { Mounting.bind(it, 10, 77) }.copy(blackouts = b)
        val safe = with(Gear.SWITCH, Gear.UPS).let { Mounting.bind(it, 10, 77) }.copy(blackouts = b)
        assertEquals(setOf(77), Mounting.dead(bare, Clock.MINUTE))
        assertEquals(emptySet<Int>(), Mounting.dead(safe, Clock.HOUR))
        assertEquals(emptySet<Int>(), Mounting.dead(bare, 3 * Clock.HOUR))
    }

    @Test fun `two cables in one street are torn together`() {
        val p = Plant(lays = listOf(Lay(1, 1, 2, Reel.SINGLE, 500, listOf(3, 4)), Lay(2, 1, 2, Reel.SINGLE, 500, listOf(4, 5)), Lay(3, 1, 2, Reel.SINGLE, 500, listOf(6))))
        assertEquals(listOf(1, 2), Mounting.tear(p, 4).second)
        assertFalse(Mounting.done(Mounting.tear(p, 4).first, WorkKind.SPLICE, 1).lay(1)!!.isTorn)
    }

    @Test fun `nothing breaks while it is healthy, everything worn breaks at last`() {
        assertTrue(Mounting.age(with(Gear.SWITCH), 10.0, Random(2)).second.isEmpty())
        var p = with(Gear.SWITCH); var days = 0
        val r = Random(3)
        while (p.items.none { it.isBroken } && days < 300) { p = Mounting.age(p, 1.0, r).first; days++ }
        assertTrue("$days", days in 68..110)
    }
}
