package com.warfarellen.netops.arena.game.scheme

import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Signal
import com.warfarellen.netops.arena.game.core.Tech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingTest {
    private val all = Tech.entries.toSet()
    private fun ids(from: Int = 100) = generateSequence(from) { it + 1 }.iterator()
    private fun ready(model: Model): Scheme = Drawing.device(Scheme(), 1, model, 0f, 0f).let { Drawing.apply(it, 1, Drawing.usual(model), ids()) }

    @Test fun `every socket has a partner it can be joined with`() {
        Part.entries.forEach { p -> p.sockets.forEach { s -> assertTrue("$p.${s.id}", Drawing.partners(p, s.id).isNotEmpty()) } }
    }

    @Test fun `only sockets of one kind and of opposite directions join, in every pair`() {
        val s = Part.entries.filter { it.isInside && it != Part.PORTS }.fold(Drawing.device(Scheme(), 1, Model.CORE, 0f, 0f)) { x, p -> Drawing.add(x, 10 + p.ordinal, p, 1, all).scheme }
        val pins = s.blocks.flatMap { b -> b.part.sockets.map { Triple(b, it, Pin(b.id, it.id)) } }
        var joined = 0
        pins.forEach { (a, p, x) -> pins.forEach { (b, q, y) ->
            val can = Drawing.fits(s, x, y) == null
            assertEquals("${a.part}.${p.id} - ${b.part}.${q.id}", a.id != b.id && p.signal == q.signal && p.isOut != q.isOut, can)
            if (can) { joined++; assertEquals(Drawing.join(s, 1, x, y).scheme.lines.single(), Drawing.join(s, 1, y, x).scheme.lines.single()) }
        } }
        assertTrue(joined > 100)
    }

    @Test fun `bgp cannot be put into the way of the traffic`() {
        assertTrue(Part.BGP.sockets.none { it.signal == Signal.TRAFFIC })
        assertTrue(Part.CPU.sockets.none { it.signal == Signal.TRAFFIC })
    }

    @Test fun `a usual scheme lacks nothing and a cut line is named`() {
        Model.entries.forEach { m -> assertEquals(m.name, emptyList<Lack>(), Drawing.lacks(ready(m), 1)) }
        val s = ready(Model.ROUTER)
        // Without the line of expired packets only the answer to the sender is lost.
        s.lines.filter { it.from.socket != "expired" }.forEach { l -> assertTrue(l.toString(), Drawing.lacks(Drawing.cut(s, l.id), 1).isNotEmpty()) }
    }

    @Test fun `a block taken away is named by those who need it`() {
        val s = ready(Model.ROUTER)
        listOf(Part.CPU, Part.ARP, Part.REWRITE, Part.MMU).forEach { p ->
            val without = Drawing.remove(s, s.part(1, p)!!.id).scheme
            assertTrue(p.name, Drawing.lacks(without, 1).any { it.part == p })
        }
        assertEquals(No.FIXED, Drawing.remove(s, s.part(1, Part.PORTS)!!.id).no)
    }

    @Test fun `blocks that are put in take their usual place without breaking anything`() {
        listOf(Model.ROUTER to listOf(Part.ACL, Part.LIMITER, Part.CRYPTO, Part.CLASSIFIER, Part.SCHEDULER, Part.WRED, Part.COPP, Part.DYNAMIC), Model.SWITCH to listOf(Part.VLAN, Part.CLASSIFIER, Part.SCHEDULER)).forEach { (m, parts) ->
            var s = ready(m)
            parts.forEachIndexed { i, p ->
                s = Drawing.add(s, 500 + i, p, 1, all).also { assertNull("$p", it.no) }.scheme
                s = Drawing.insert(s, 500 + i, ids(1000 + i * 50))!!
            }
            assertEquals(emptyList<Lack>(), Drawing.lacks(s, 1).filter { it.socket != "unknown" })
        }
    }

    @Test fun `ports are counted and a splitter serves 32 flats from one`() {
        var s = Drawing.device(Scheme(), 1, Model.SWITCH, 0f, 0f)
        s = Drawing.outside(s, 5, Part.HOME, 0f, 0f, 1)
        s = Drawing.plug(s, 6, 5, 2, 20).scheme
        assertEquals(6, s.freePorts(1))
        assertEquals(No.NO_PORTS, Drawing.plug(s, 7, 5, 2, 7).no)
        var o = Drawing.device(Scheme(), 1, Model.OLT, 0f, 0f)
        o = Drawing.outside(o, 5, Part.HOME, 0f, 0f, 1)
        assertEquals(2, Drawing.plug(o, 6, 5, 2, 64).scheme.usedPorts(2))
    }

    @Test fun `a technology is needed for a new block`() {
        assertEquals(No.NEED_TECH, Drawing.add(ready(Model.ROUTER), 50, Part.BGP, 1, emptySet()).no)
    }

    @Test fun `a saved scheme draws the same device again`() {
        val s = Drawing.save(ready(Model.ROUTER), 1, "mine")
        val t = Drawing.apply(Drawing.device(s, 50, Model.ROUTER, 0f, 0f), 50, s.stencils.single(), ids(700))
        assertEquals(emptyList<Lack>(), Drawing.lacks(t, 50))
    }
}
