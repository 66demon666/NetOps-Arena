package com.warfarellen.netops.arena.game.traffic

import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Cable
import com.warfarellen.netops.arena.game.core.Line
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Setup
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.Use
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A small network by hand: the engine is tested without the rest of the game. */
private class Lab {
    val blocks = mutableListOf<Block>()
    val lines = mutableListOf<Line>()
    val cables = mutableListOf<Cable>()
    val homes = mutableListOf<Home>()
    val exits = mutableListOf<Exit>()
    val rows = mutableMapOf<Int, List<Row>>()
    val attacks = mutableListOf<Attack>()
    val wear = mutableMapOf<Int, Wear>()
    private var id = 0

    fun add(part: Part, device: Int? = null, setup: Setup = Setup(), vlan: Int = 1): Int { blocks += Block(++id, part, device, 0f, 0f, setup, vlan = vlan); return id }
    fun of(device: Int, part: Part) = blocks.first { it.device == device && it.part == part }.id
    fun line(from: Int, out: String, to: Int, into: String) { lines.removeAll { it.from == Pin(from, out) }; lines += Line(++id, Pin(from, out), Pin(to, into)) }
    fun cable(a: Int, b: Int, lanes: Int = 1, speed: Int = 1000): Int { cables += Cable(++id, a, b, lanes, speed); return id }

    fun switch(d: Int) {
        val p = add(Part.PORTS, d); val m = add(Part.MAC, d); val c = add(Part.COPY, d); val u = add(Part.MMU, d)
        line(p, "rx", m, "in"); line(m, "known", u, "normal"); line(m, "unknown", c, "in"); line(c, "out", u, "normal"); line(u, "out", p, "tx")
    }

    fun router(d: Int, hasNat: Boolean = true) {
        val p = add(Part.PORTS, d); val r = add(Part.ROUTES, d); val a = add(Part.ARP, d); val w = add(Part.REWRITE, d); val u = add(Part.MMU, d); val c = add(Part.CPU, d)
        line(p, "rx", r, "in"); line(r, "out", a, "in"); line(a, "known", w, "in"); line(u, "out", p, "tx")
        line(r, "self", c, "in"); line(c, "replies", r, "replies"); line(a, "unknown", c, "in"); line(w, "expired", c, "in")
        if (hasNat) { val n = add(Part.NAT, d); line(w, "out", n, "in"); line(n, "out", u, "normal") } else line(w, "out", u, "normal")
    }

    fun home(people: Int, mbps: Double, vlan: Int = 1): Int { val h = add(Part.HOME, vlan = vlan); homes += Home(h, people, mbps); return h }
    fun exit(mbps: Double, addresses: Int = 0, knows: Set<Use> = Use.entries.toSet()): Int { val e = add(Part.NEIGHBOUR); exits += Exit(e, knows, mbps, addresses); return e }
    fun run() = Traffic(Graph(blocks, lines, cables, homes, exits, attacks = attacks, wear = wear), rows).run()
}

private val ALL = Use.entries.toSet()

class TrafficTest {
    /** House, switch, router, neighbour: one after another. */
    private fun chain(mbps: Double = 60.0, plan: Double = 100.0, hasNat: Boolean = true): Triple<Lab, Int, Int> = Lab().let { l ->
        val h = l.home(16, mbps); l.switch(1); l.router(2, hasNat); val e = l.exit(plan)
        l.cable(h, l.of(1, Part.PORTS), 16); l.cable(l.of(1, Part.PORTS), l.of(2, Part.PORTS)); l.cable(l.of(2, Part.PORTS), e)
        l.rows[2] = listOf(Row(e, ALL, 1))
        Triple(l, h, e)
    }

    @Test fun `a sequence of a switch, a router and a neighbour works`() {
        val (l, h, e) = chain()
        val r = l.run()
        assertTrue(r.homes[h]!!.quality > 0.98)
        assertEquals(60.0, r.exits[e]!!.first, 0.5)
    }

    @Test fun `a switch alone works while the neighbour has addresses to lend`() {
        val l = Lab(); val h = l.home(32, 50.0); l.switch(1); val e = l.exit(100.0, addresses = 16)
        l.cable(h, l.of(1, Part.PORTS), 32); l.cable(l.of(1, Part.PORTS), e)
        val got = l.run().homes[h]!!
        assertEquals(0.5, got.uses[Use.WEB]!!.share, 0.01)
        assertEquals(Stop.NO_ADDRESS, got.worst!!.value.stop)
    }

    @Test fun `every block of a router is needed and the report names the missing one`() {
        mapOf(Part.CPU to Stop.NO_CPU, Part.ARP to Stop.MISSING, Part.REWRITE to Stop.MISSING, Part.MMU to Stop.MISSING, Part.NAT to Stop.NO_ADDRESS, Part.ROUTES to Stop.MISSING).forEach { (part, stop) ->
            val (l, h, _) = chain()
            val gone = l.of(2, part)
            // The neighbours of the block are joined past it.
            val into = l.lines.firstOrNull { it.to.block == gone && it.to.socket in setOf("in", "normal") && part != Part.CPU }
            val out = l.lines.firstOrNull { it.from.block == gone && it.from.socket in setOf("out", "known") && part != Part.CPU }
            l.lines.removeAll { it.from.block == gone || it.to.block == gone }
            l.blocks.removeAll { it.id == gone }
            if (into != null && out != null) l.line(into.from.block, into.from.socket, out.to.block, out.to.socket)
            val got = l.run().homes[h]!!
            assertEquals(part.name, 0.0, got.got, 0.0)
            assertEquals(part.name, stop, got.worst!!.value.stop)
        }
    }

    @Test fun `the plan of the neighbour decides and elastic traffic slows down`() {
        val (l, h, e) = chain(mbps = 200.0, plan = 100.0)
        val got = l.run().homes[h]!!
        assertEquals(0.5, got.uses[Use.VIDEO]!!.share, 0.02)
        assertEquals(Stop.PLAN, got.uses[Use.VIDEO]!!.stop)
        assertEquals(e, got.uses[Use.VIDEO]!!.at)
    }

    @Test fun `a classifier with a scheduler saves calls in a full port`() {
        fun calls(isSmart: Boolean): Double {
            val (l, h, _) = chain(mbps = 200.0, plan = 1000.0)
            // The port to the neighbour is narrow for what comes down through the switch.
            l.cables.replaceAll { if (it.lanes == 1) it.copy(speed = 100) else it }
            if (isSmart) listOf(1, 2).forEach { d ->
                val k = l.add(Part.CLASSIFIER, d); val s = l.add(Part.SCHEDULER, d); val u = l.of(d, Part.MMU)
                val before = l.lines.filter { it.to == Pin(u, "normal") }
                before.forEach { l.line(it.from.block, it.from.socket, k, "in") }
                listOf("urgent", "important", "normal").forEach { l.line(k, it, u, it) }
                l.line(u, "out", s, "in"); l.line(s, "out", l.of(d, Part.PORTS), "tx")
            }
            // The neighbour sends into a cable too: only ports of the player are smart, so it is made wide.
            l.cables.replaceAll { c -> if (c.touches(l.blocks.first { it.part == Part.NEIGHBOUR }.id)) c.copy(speed = 1000) else c }
            val g = l.run().homes[h]!!.uses[Use.CALL]!!
            return g.quality(Use.CALL)
        }
        assertTrue(calls(false) < 0.2)
        assertTrue(calls(true) > 0.9)
    }

    @Test fun `an exchange alone gives only films, clouds and the city`() {
        val (l, h, e) = chain()
        l.exits.clear(); l.exits += Exit(e, setOf(Use.VIDEO, Use.CLOUD, Use.CITY), 1000.0)
        l.rows[2] = listOf(Row(e, setOf(Use.VIDEO, Use.CLOUD, Use.CITY), 1, isOwn = true))
        val got = l.run().homes[h]!!
        assertEquals(1.0, got.uses[Use.VIDEO]!!.share, 0.01)
        assertEquals(Stop.NO_ROUTE, got.uses[Use.WEB]!!.stop)
    }

    @Test fun `the second neighbour takes the traffic when the first one is gone`() {
        val (l, h, e) = chain()
        val two = l.exit(100.0)
        val c = l.cable(l.of(2, Part.PORTS), two)
        l.rows[2] = listOf(Row(e, ALL, 1), Row(two, ALL, 2))
        assertEquals(listOf(e), l.run().homes[h]!!.uses[Use.WEB]!!.via)
        l.wear[l.cables.first { it.touches(e) }.id] = Wear(isUp = false)
        assertEquals(listOf(two), l.run().homes[h]!!.uses[Use.WEB]!!.via)
        l.wear[c] = Wear(isUp = false)
        assertEquals(0.0, l.run().homes[h]!!.got, 0.0)
    }

    @Test fun `joined cables carry more, a second cable alone waits in reserve`() {
        fun got(isJoined: Boolean): Double {
            val (l, h, _) = chain(mbps = 150.0, plan = 1000.0)
            l.cables.replaceAll { if (it.lanes == 1) it.copy(speed = 100) else it }
            l.cables.replaceAll { c -> if (c.touches(l.blocks.first { it.part == Part.NEIGHBOUR }.id)) c.copy(speed = 1000) else c }
            l.cable(l.of(1, Part.PORTS), l.of(2, Part.PORTS), speed = 100)
            val cpu = l.add(Part.CPU, 1)
            if (isJoined) l.blocks.replaceAll { if (it.part == Part.PORTS) it.copy(setup = Setup(isJoined = true)) else it }
            assertTrue(cpu > 0)
            return l.run().homes[h]!!.uses[Use.VIDEO]!!.share
        }
        assertTrue(got(false) < 0.8)
        assertTrue(got(true) > 0.99)
    }

    @Test fun `a flood drowns a processor without protection`() {
        fun quality(change: (Lab) -> Unit): Double { val (l, h, e) = chain(plan = 1000.0); l.attacks += Attack(Threat.FLOOD, e, 300.0); change(l); return l.run().homes[h]!!.quality }
        assertTrue(quality { } < 0.6)
        val saved = quality { l ->
            val a = l.add(Part.ACL, 2, Setup(denies = setOf(Threat.FLOOD))); val r = l.of(2, Part.ROUTES)
            l.line(l.of(2, Part.PORTS), "rx", a, "in"); l.line(a, "out", r, "in")
        }
        assertTrue(saved > 0.95)
    }

    @Test fun `a foreign network is not let through`() {
        val l = Lab(); val h = l.home(10, 20.0, vlan = 30); l.switch(1); val e = l.exit(100.0, addresses = 64)
        val v = l.add(Part.VLAN, 1, Setup(vlans = setOf(10)))
        l.line(l.of(1, Part.PORTS), "rx", v, "in"); l.line(v, "out", l.of(1, Part.MAC), "in")
        l.cable(h, l.of(1, Part.PORTS), 10); l.cable(l.of(1, Part.PORTS), e)
        val r = l.run()
        assertEquals(Stop.FOREIGN, r.homes[h]!!.worst!!.value.stop)
        assertTrue(r.dropped[v]!! > 19)
    }

    @Test fun `a cache near by takes more than half of the films off the neighbour`() {
        val (l, h, e) = chain()
        val before = l.run().exits[e]!!.first
        val c = l.add(Part.CACHE); l.cable(l.of(2, Part.PORTS), c)
        val r = l.run()
        assertTrue(r.homes[h]!!.quality > 0.98)
        assertEquals(before - 60 * 0.5 * 0.6, r.exits[e]!!.first, 1.0)
    }
}
