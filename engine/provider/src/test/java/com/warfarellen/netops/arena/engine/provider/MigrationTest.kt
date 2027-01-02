package com.warfarellen.netops.arena.engine.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A real save of 1.0 beta: a router in a cabinet, a switch in a district, a channel between them that is cut. */
class MigrationTest {
    private val text = javaClass.classLoader!!.getResource("old-save.json")!!.readText()

    @Test fun aNetworkOfTheOldVersionWorksAsBefore() {
        assertTrue(WorldCodec.isOld(text))
        val w = WorldCodec.decode(text)!!
        assertEquals(w, WorldCodec.decode(WorldCodec.encode(w)))
        assertFalse(WorldCodec.isOld(WorldCodec.encode(w)))
        assertTrue(w.blocks.all { it.type.isOnPanel == (it.device == null) })
        assertEquals(2, w.devices.size)
        assertEquals("My router", w.devices.first().name)
        assertEquals(Kind.ROUTER to emptySet<BlockType>(), Kind.of(w, w.devices.first().id))
        assertEquals(listOf(Peer.METRO), w.blocks.filter { it.type == BlockType.UPLINK }.map { it.peer })
        assertEquals(2, w.blocks.count { it.type == BlockType.TRUNK })
        assertEquals(w.events.first { it.kind == EventKind.CUT }.target, w.wires.single { it.link == Link.LEASED }.id)
        // The measured income of this network in 1.0 beta was 3.08; now both directions of a cable have their own speed.
        val r = Engine(w).run()
        val m = Money.of(w, r)
        assertTrue(dump(w, r), m.income > 3.08)
        assertEquals(0.58, m.exits + m.links, 0.06)
        assertEquals(2.32, m.places, 0.01)
        assertTrue(Research.EXCHANGE in w.research)
    }

    /** A save of the first 1.1 beta: a border router with two operators in a house, a switch with VLANs in a district, one in a data centre. */
    @Test fun aHouseOnOneJackGetsAPortForEveryFlat() {
        val text = javaClass.classLoader!!.getResource("save-1.1-beta.json")!!.readText()
        assertTrue(WorldCodec.isOld(text))
        val w = WorldCodec.decode(text)!!
        assertEquals(w, WorldCodec.decode(WorldCodec.encode(w)))
        assertFalse(WorldCodec.isOld(WorldCodec.encode(w)))
        assertTrue(w.money >= 1234.0)
        val r = Engine(w).run()
        w.blocks.filter { it.type == BlockType.SUBSCRIBERS }.forEach { b -> assertEquals("${b.segment} ${w.wires}", 0.0, Lines.of(w, b).waiting, 0.5) }
        val m = Money.of(w, r)
        println(dump(w, r)); println(m)
        assertTrue("income ${m.income}\n${dump(w, r)}", m.income > OLD_INCOME * 0.95)
        assertEquals(listOf(Kind.BORDER, Kind.MANAGED, Kind.MANAGED), w.devices.map { Kind.of(w, it.id).first })
        // Everything stands in its rack and on the grid, nothing covers anything.
        w.places.forEach { p ->
            assertTrue(w.used(p.id) <= p.units)
            val units = w.devices.filter { it.place == p.id }.flatMap { d -> (d.unit until d.unit + d.size.units) } + Rack.panels(w, p.id).map { it.unit }
            assertEquals(units.size, units.distinct().size)
        }
        w.devices.forEach { d -> assertTrue(w.boards(d.id).size <= d.size.units); assertTrue(w.inside(d.id).count { it.type !in Pipeline.builtIn } <= d.size.slots) }
        // The saved switch can still be put into a rack.
        val t = Provider.stamp(w.copy(money = 1e5), w.blueprints.single(), w.places[1].id)
        assertEquals(null, t.problem)
    }

    /** A save of the 1.1 beta where blocks were joined by hand: with a queue, a basket, a second table of addresses and a limit for the processor. */
    @Test fun aDrawnSchemeBecomesAPipeline() {
        val text = javaClass.classLoader!!.getResource("save-1.1-beta-drawn.json")!!.readText()
        assertTrue(WorldCodec.isOld(text))
        val w = WorldCodec.decode(text)!!
        assertEquals(w, WorldCodec.decode(WorldCodec.encode(w)))
        val d = w.devices.single().id
        val types = w.inside(d).filter { !it.type.isBoard }.map { it.type }
        assertEquals(types.size, types.distinct().size)
        assertTrue(types.none { it.isRetired })
        // The queue and the basket are paid back.
        assertEquals(1000.0 + BlockType.QUEUE.price + BlockType.DROP.price, w.money, 0.01)
        assertEquals(2, w.inside(d).first { it.type == BlockType.MMU }.level)
        assertEquals(12, w.inside(d).first { it.type == BlockType.COPP }.setup.limitOf(Control.OTHER))
        assertEquals(setOf(0, 6, 14, 15), w.lessons)
        assertEquals(emptyList<Pipeline.Gap>(), Pipeline.gaps(w, d))
        val r = Engine(w).run()
        assertEquals(dump(w, r), 2, Orders.sessions(w, null, r).size)
        assertTrue(Money.of(w, r).income >= 0.86)
        assertEquals(null, Provider.stamp(w.copy(money = 1e5), w.blueprints.single(), w.places.first().id).problem)
    }

    private companion object { const val OLD_INCOME = 15.95 }
}
