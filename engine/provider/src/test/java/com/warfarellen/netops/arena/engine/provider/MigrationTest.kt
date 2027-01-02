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
        // The measured income of this network in 1.0 beta.
        val r = Engine(w).run()
        val m = Money.of(w, r)
        assertEquals(dump(w, r), 3.08, m.income, 0.2)
        assertEquals(0.58, m.exits + m.links, 0.06)
        assertEquals(2.32, m.places, 0.01)
        assertTrue(Research.EXCHANGE in w.research)
    }
}
