package com.warfarellen.netops.arena.game.traffic

import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Cable
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Queue
import com.warfarellen.netops.arena.game.core.Use

/** A packet has gone through a device along its lines, or has stopped inside. */
internal class Pass(
    val device: Int, val blocks: List<Int>, val queue: Queue, val isRouted: Boolean, val mmu: Int?, val scheduler: Block?, val hasWred: Boolean,
    val nat: Int?, val cryptos: Int, val limit: Int, /** Every port gets a copy. */ val isFlood: Boolean, val stop: Halt?
)

internal class Halt(val stop: Stop, val at: Int?, val what: String = "")

internal class Hop(val pass: Pass, val from: Cable, val to: Cable)

/** The way of one use of one home, or a part of it when the traffic is shared between neighbours. */
internal class Way(val hops: List<Hop>, val first: Cable?, val end: Int?, val part: Double, val halt: Halt?, val isLent: Boolean = false)

/** Finds where packets go. It knows nothing of how many of them there are. */
internal class Ways(private val g: Graph, private val rows: Map<Int, List<Row>>) {
    private val known = HashMap<Triple<Int, Queue, Int>, Pass>()

    fun pass(device: Int, use: Use, vlan: Int): Pass = known.getOrPut(Triple(device, use.queue, vlan)) { walk(device, use.queue, vlan) }

    private fun walk(device: Int, kind: Queue, vlan: Int): Pass {
        val blocks = mutableListOf<Int>()
        var queue = Queue.NORMAL
        var routed = false; var found = false; var flood = false; var arp = false; var rewritten = false; var wred = false
        var mmu: Int? = null; var scheduler: Block? = null; var nat: Int? = null
        var cryptos = 0; var limit = 0
        fun done(stop: Halt?) = Pass(device, blocks, queue, routed, mmu, scheduler, wred, nat, cryptos, limit, flood, stop)
        fun lack(part: Part, at: Int?) = done(Halt(Stop.MISSING, at, part.name))
        val ports = g.part(device, Part.PORTS) ?: return lack(Part.PORTS, null)
        if (device in g.dead) return done(Halt(Stop.OFF, ports.id))
        blocks += ports.id
        var pin = Pin(ports.id, "rx")
        while (true) {
            val to = g.next[pin] ?: return done(Halt(Stop.OPEN, pin.block, pin.socket))
            val b = g.block(to.block) ?: return done(Halt(Stop.OPEN, pin.block, pin.socket))
            if (b.part == Part.PORTS) return when {
                mmu == null -> lack(Part.MMU, b.id)
                !found -> lack(Part.MAC, b.id)
                routed && !arp -> lack(Part.ARP, b.id)
                routed && !rewritten -> lack(Part.REWRITE, b.id)
                else -> { blocks += b.id; done(null) }
            }
            if (b.id in blocks) return done(Halt(Stop.CIRCLE, b.id))
            blocks += b.id
            val out = when (b.part) {
                Part.MAC -> {
                    // An address is learned only when the first frame could go everywhere.
                    val copy = g.next[Pin(b.id, "unknown")]?.let { g.block(it.block) }
                    if (copy?.part != Part.COPY) return if (g.part(device, Part.COPY) == null) lack(Part.COPY, b.id) else done(Halt(Stop.OPEN, b.id, "unknown"))
                    if (g.next[Pin(copy.id, "out")] == null) return done(Halt(Stop.OPEN, copy.id, "out"))
                    found = true; "known"
                }
                Part.COPY -> { found = true; flood = true; "out" }
                Part.VLAN -> if (vlan == 0 || vlan in b.setup.vlans) "out" else return done(Halt(Stop.FOREIGN, b.id, vlan.toString()))
                Part.ROUTES -> {
                    processor(device, b)?.let { return done(it) }
                    routed = true; found = true; "out"
                }
                Part.ARP -> {
                    if (!routed) return lack(Part.ROUTES, b.id)
                    if (g.next[Pin(b.id, "unknown")] == null) return done(Halt(Stop.OPEN, b.id, "unknown"))
                    arp = true; "known"
                }
                Part.REWRITE -> { if (!routed) return lack(Part.ROUTES, b.id); rewritten = true; "out" }
                Part.NAT -> { if (g.part(device, Part.ROUTES) == null) return lack(Part.ROUTES, b.id); nat = b.id; "out" }
                Part.LIMITER -> { limit = if (limit == 0) b.setup.limit else minOf(limit, b.setup.limit); "out" }
                Part.CRYPTO -> { cryptos++; "out" }
                Part.CLASSIFIER -> { queue = kind; kind.name.lowercase() }
                Part.WRED -> { wred = true; "out" }
                Part.MMU -> { mmu = b.id; queue = Queue.entries.firstOrNull { it.name.lowercase() == to.socket } ?: Queue.NORMAL; "out" }
                Part.SCHEDULER -> { scheduler = b; "out" }
                Part.ACL -> "out"
                else -> return done(Halt(Stop.OPEN, b.id))
            }
            pin = Pin(b.id, out)
        }
    }

    /** A table of routes works only together with a processor that gets "for me" and can answer. */
    private fun processor(device: Int, routes: Block): Halt? {
        val cpu = g.part(device, Part.CPU) ?: return Halt(Stop.NO_CPU, routes.id, Part.CPU.name)
        val own = g.next[Pin(routes.id, "self")] ?: return Halt(Stop.OPEN, routes.id, "self")
        val first = g.block(own.block)
        val last = if (first?.part == Part.COPP) g.next[Pin(first.id, "out")]?.block ?: return Halt(Stop.OPEN, first.id, "out") else first?.id
        if (last != cpu.id) return Halt(Stop.OPEN, routes.id, "self")
        if (g.next[Pin(cpu.id, "replies")]?.block != routes.id) return Halt(Stop.OPEN, cpu.id, "replies")
        return null
    }

    private class Step(val block: Int, val by: Cable, val before: Step?, val pass: Pass?)

    /** Looks through cables and switches. [until] says what has been found; a routing device is never passed through. */
    private fun search(from: Int, use: Use, vlan: Int, halts: MutableList<Halt>, until: (Block, Pass?) -> Boolean): Step? {
        val seen = hashSetOf(from)
        val line = ArrayDeque<Step>()
        fun spread(at: Int, before: Step?) {
            val cables = g.cablesOf[at].orEmpty()
            if (before == null && cables.isEmpty()) halts += Halt(Stop.NO_CABLE, at)
            cables.forEach { c ->
                val other = c.other(at)
                if (!g.isUp(c)) { halts += Halt(Stop.OFF, at, "cable"); return@forEach }
                val b = g.block(other) ?: return@forEach
                if (!seen.add(other)) return@forEach
                line += Step(other, c, before, b.device?.let { pass(it, use, vlan) })
            }
        }
        spread(from, null)
        while (line.isNotEmpty()) {
            val s = line.removeFirst()
            val b = g.block(s.block)!!
            if (until(b, s.pass)) return s
            val p = s.pass ?: continue
            if (p.stop != null) { halts += p.stop; continue }
            if (!p.isRouted) spread(s.block, s)
        }
        return null
    }

    /** Steps from the beginning to this one. */
    private fun Step.chain(): List<Step> = generateSequence(this) { it.before }.toList().asReversed()

    /** Devices between which a cable with nothing but switches runs: who can be a neighbour of the device. */
    fun around(device: Int): Set<Int> {
        val ports = g.part(device, Part.PORTS)?.id ?: return emptySet()
        val found = mutableSetOf<Int>()
        search(ports, Use.WEB, 0, mutableListOf()) { b, _ -> found += b.id; false }
        return found
    }

    fun from(home: Block, use: Use): List<Way> {
        val halts = mutableListOf<Halt>()
        val gate = search(home.id, use, home.vlan, halts) { _, p -> p != null && p.isRouted && p.stop == null }
        if (gate == null) {
            val halt = halts.filter { it.stop != Stop.NO_CABLE }.maxByOrNull { weight(it) }
            // A switch alone may pass everything to a neighbour that lends its addresses.
            val straight = if (halt?.stop == Stop.FOREIGN) null else search(home.id, use, home.vlan, mutableListOf()) { b, _ -> b.part == Part.NEIGHBOUR }
            if (straight == null) return listOf(Way(emptyList(), null, null, 1.0, halt ?: halts.firstOrNull() ?: Halt(Stop.NO_EXIT, home.id)))
            val chain = straight.chain()
            val lender = g.exitOf[straight.block]
            val wrong = if (lender == null || use !in lender.knows) Halt(Stop.UNKNOWN, straight.block) else if (lender.addresses == 0) Halt(Stop.NO_ADDRESS, straight.block) else null
            return listOf(Way(hops(chain, null), chain.first().by, straight.block, 1.0, wrong, isLent = true))
        }
        val chain = gate.chain()
        return onward(gate, hops(chain.dropLast(1), gate.by), chain.first().by, use, 1.0, setOf(gate.pass!!.device), 0, null)
    }

    private fun weight(h: Halt) = when (h.stop) { Stop.OFF -> 1; Stop.NO_CABLE -> 0; else -> 2 }

    /** Turns switches on the way into hops; [last] is the cable after the last of them. */
    private fun hops(chain: List<Step>, last: Cable?): List<Hop> = chain.mapIndexedNotNull { i, s -> s.pass?.let { p -> (chain.getOrNull(i + 1)?.by ?: last)?.let { Hop(p, s.by, it) } } }

    private fun onward(at: Step, before: List<Hop>, first: Cable, use: Use, part: Double, visited: Set<Int>, cryptos: Int, nat: Int?): List<Way> {
        val pass = at.pass!!
        val table = g.part(pass.device, Part.ROUTES)!!
        fun end(h: Halt) = listOf(Way(before, first, null, part, h))
        val ports = g.part(pass.device, Part.PORTS)!!.id
        val count = cryptos + pass.cryptos
        val hidden = nat ?: pass.nat
        val halts = mutableListOf<Halt>()
        fun go(row: Row, share: Double): List<Way>? {
            val target = g.block(row.via) ?: return null
            val step = search(ports, use, 0, halts) { b, _ -> if (target.device != null) b.device == target.device else b.id == target.id } ?: return null
            val chain = step.chain()
            val here = before + Hop(pass, at.by, chain.first().by)
            if (target.device != null) {
                if (target.device!! in visited) return listOf(Way(here, first, null, share, Halt(Stop.CIRCLE, table.id)))
                val p = step.pass!!
                if (p.stop != null) return listOf(Way(here, first, null, share, p.stop))
                return onward(step, here + hops(chain.dropLast(1), step.by), first, use, share, visited + target.device!!, count, hidden)
            }
            val exit = g.exitOf[target.id]
            val wrong = when {
                target.part == Part.CACHE -> null
                count % 2 == 1 -> Halt(Stop.ENCRYPTED, target.id)
                exit == null || use !in exit.knows -> Halt(Stop.UNKNOWN, target.id, use.name)
                hidden == null && !row.isOwn -> Halt(Stop.NO_ADDRESS, table.id, Part.NAT.name)
                else -> null
            }
            return listOf(Way(here + hops(chain, null), first, target.id, share, wrong))
        }
        val cache = if (use == Use.VIDEO && g.cached > 0) g.blocks.filter { it.part == Part.CACHE }.firstNotNullOfOrNull { go(Row(it.id, setOf(use), 0, true), part * g.cached) } else null
        val rest = if (cache != null) part * (1 - g.cached) else part
        val fit = rows[pass.device].orEmpty().filter { use in it.uses }.sortedBy { it.rank }
        if (fit.isEmpty()) return cache.orEmpty() + end(Halt(Stop.NO_ROUTE, table.id, use.name)).map { Way(it.hops, it.first, null, rest, it.halt) }
        fit.groupBy { it.rank }.toSortedMap().values.forEach { same ->
            val open = same.filter { go(it, rest) != null }.let { if (table.setup.isJoined) it else it.take(1) }
            if (open.isNotEmpty()) return cache.orEmpty() + open.flatMap { go(it, rest / open.size)!! }
        }
        return cache.orEmpty() + Way(before, first, null, rest, halts.maxByOrNull { weight(it) }?.takeIf { it.stop != Stop.NO_CABLE } ?: Halt(Stop.NO_ROUTE, table.id, use.name))
    }
}
