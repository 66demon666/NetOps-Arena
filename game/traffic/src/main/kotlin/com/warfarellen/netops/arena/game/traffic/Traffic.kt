package com.warfarellen.netops.arena.game.traffic

import com.warfarellen.netops.arena.game.core.Cable
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Queue
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.Use

/**
 * Counts what every subscriber gets. Traffic is a set of streams, each one goes through ports and blocks, and the
 * narrowest of them decides how much is left. Pure: the same graph always gives the same report.
 */
class Traffic(private val g: Graph, private val rows: Map<Int, List<Row>>) {
    private val ways = Ways(g, rows)

    /** A place where traffic is narrow. */
    private inner class Spot(val block: Int, val cable: Cable?, val capacity: Double, val mode: Mode, val hasWred: Boolean = false) {
        val wants = DoubleArray(3)
        val share = DoubleArray(3) { 1.0 }
        var extra = 0.0
        val isPort get() = cable != null

        fun settle() {
            val total = wants.sum() + extra
            when (mode) {
                Mode.ONE -> share.fill(if (total <= capacity) 1.0 else capacity / total)
                Mode.STRICT -> {
                    var left = capacity
                    for (i in 0..2) { val w = wants[i] + if (i == 2) extra else 0.0; share[i] = if (w <= left) 1.0 else (left / w).coerceAtLeast(0.0); left = (left - w).coerceAtLeast(0.0) }
                }
                Mode.WEIGHTS -> {
                    val need = DoubleArray(3) { wants[it] + if (it == 2) extra else 0.0 }
                    val got = DoubleArray(3)
                    var left = capacity
                    repeat(3) {
                        val open = (0..2).filter { need[it] - got[it] > 1e-6 }
                        val sum = open.sumOf { WEIGHTS[it] }
                        val now = left
                        open.forEach { i -> val add = minOf(need[i] - got[i], now * WEIGHTS[i] / sum); got[i] += add; left -= add }
                    }
                    for (i in 0..2) share[i] = if (need[i] <= 0) 1.0 else (got[i] / need[i]).coerceAtMost(1.0)
                }
            }
        }

        /** Milliseconds in the queue: nothing until the port is almost full. */
        fun delay(q: Int): Double {
            if (!isPort) return 0.0
            val before = when (mode) { Mode.ONE -> wants.sum() + extra; Mode.STRICT -> wants.take(q + 1).sum() + if (q == 2) extra else 0.0; Mode.WEIGHTS -> if (share[q] >= 1 && wants[q] < capacity * WEIGHTS[q] / 7) 0.0 else wants.sum() + extra }
            return 1 + 90 * ((before / capacity - 0.85) / 0.15).coerceIn(0.0, 1.0) * if (hasWred && q == 2) 0.4 else 1.0
        }
    }

    private enum class Mode { ONE, STRICT, WEIGHTS }

    private class Stream(val home: Int, val use: Use, val isUp: Boolean, val demand: Double, val spots: List<Spot>, val queues: List<Int>, val way: Way, val flood: List<Int>) {
        var rate = demand
        var tight: Spot? = null
        var share = 1.0
    }

    private val spots = LinkedHashMap<Pair<Int, Int>, Spot>()

    /** Cables that work as one with [c], and the first of them. */
    private fun bundle(c: Cable, mmuDevice: Int?): List<Cable> {
        val same = g.cablesOf[c.a].orEmpty().filter { it.touches(c.b) && g.isUp(it) }
        if (same.size < 2) return listOf(c)
        val joined = listOf(c.a, c.b).mapNotNull { g.block(it) }.filter { it.device != null }.all { it.setup.isJoined && g.part(it.device!!, Part.CPU) != null }
        return if (joined && mmuDevice != null) same.sortedBy { it.id } else listOf(c)
    }

    private fun port(block: Int, c: Cable, pass: Pass?): Spot {
        val together = bundle(c, pass?.device ?: g.block(c.a)?.device ?: g.block(c.b)?.device)
        val first = together.first()
        return spots.getOrPut(block to first.id) {
            val s = pass?.scheduler
            Spot(block, first, together.sumOf { (it.ports * it.speed).toDouble() }, if (s == null) Mode.ONE else if (s.setup.isStrict) Mode.STRICT else Mode.WEIGHTS, pass?.hasWred == true)
        }
    }

    private fun inner(block: Int, speed: Double): Spot = spots.getOrPut(block to -1) { Spot(block, null, speed, Mode.ONE) }

    private fun speedOf(block: Int): Double = g.block(block)?.let { it.part.speed * LEVEL[it.level.coerceIn(0, 3)] } ?: 0.0

    fun around(device: Int): Set<Int> = ways.around(device)

    fun run(): Report {
        val streams = mutableListOf<Stream>()
        val dropped = HashMap<Int, Double>()
        val entries = HashMap<Int, Int>()
        val paths = HashMap<Pair<Int, Use>, List<Way>>()
        val lent = HashMap<Int, Int>()
        fun drop(block: Int?, mbps: Double) { if (block != null) dropped.merge(block, mbps, Double::plus) }

        g.homes.forEach { h ->
            val b = g.block(h.block) ?: return@forEach
            val seen = HashSet<Int>()
            Use.entries.forEach { u ->
                val found = ways.from(b, u)
                paths[h.block to u] = found
                found.forEach { w ->
                    if (w.halt == null && w.isLent && u == Use.WEB) lent.merge(w.end!!, h.people, Int::plus)
                    if (w.halt != null) drop(w.halt.at, h.need * (h.parts[u] ?: 0.0) * w.part)
                    w.hops.forEach { x -> x.pass.blocks.forEach { id -> val p = g.block(id)!!.part; if ((p == Part.MAC || p == Part.ARP || p == Part.NAT) && seen.add(id)) entries.merge(id, if (p == Part.NAT) h.people * 20 else h.people, Int::plus) } }
                }
            }
        }

        val processors = g.inside.keys.mapNotNull { d -> g.part(d, Part.CPU)?.let { cpu -> d to work(d, cpu.id, entries) } }.toMap()

        g.homes.forEach { h ->
            Use.entries.forEach { u ->
                val need = h.need * (h.parts[u] ?: 0.0)
                paths[h.block to u].orEmpty().filter { it.halt == null }.forEach { w ->
                    val limits = w.hops.map { it.pass.limit }.filter { it > 0 }
                    // A limiter takes away what a few greedy subscribers would eat above their plan.
                    val calm = if (limits.isEmpty()) 1.0 else 0.8 * (limits.min().toDouble() / h.plan).coerceAtMost(1.0)
                    val flood = w.hops.filter { it.pass.isFlood || overflow(it.pass, entries) > 0 }.map { it.pass.device }
                    val down = mutableListOf<Spot>(); val dq = mutableListOf<Int>()
                    val up = mutableListOf<Spot>(); val uq = mutableListOf<Int>()
                    up += port(h.block, w.first!!, null); uq += 2
                    w.hops.forEach { x ->
                        x.pass.blocks.distinct().forEach { id -> speedOf(id).takeIf { it > 0 && g.block(id)!!.part != Part.CPU }?.let { s -> up += inner(id, s); uq += 2; down += inner(id, s); dq += 2 } }
                        up += port(x.pass.mmu!!, x.to, x.pass); uq += x.pass.queue.ordinal
                        down += port(x.pass.mmu, x.from, x.pass); dq += x.pass.queue.ordinal
                    }
                    val last = w.hops.lastOrNull()?.to ?: w.first
                    down += port(w.end!!, last, null); dq += 2
                    val exit = g.exitOf[w.end]
                    if (exit != null) { down += spots.getOrPut(w.end to -2) { Spot(w.end, null, exit.capacity, Mode.ONE) }; dq += 2; up += spots.getOrPut(w.end to -3) { Spot(w.end, null, exit.capacity, Mode.ONE) }; uq += 2 }
                    else { down += inner(w.end, speedOf(w.end)); dq += 2 }
                    streams += Stream(h.block, u, false, need * w.part * calm, down, dq, w, flood)
                    streams += Stream(h.block, u, true, need * w.part * calm * u.up, up, uq, w, flood)
                }
            }
        }
        attack(::drop)
        settle(streams)

        return report(streams, paths, processors, dropped, entries, lent)
    }

    private fun overflow(p: Pass, entries: Map<Int, Int>): Double = p.blocks.firstOrNull { g.block(it)?.part == Part.MAC }?.let { m -> val n = entries[m] ?: 0; (1 - size(m).toDouble() / n.coerceAtLeast(1)).coerceAtLeast(0.0) } ?: 0.0

    /** What a processor has to do for one second and how much of it gets done. */
    private fun work(device: Int, cpu: Int, entries: Map<Int, Int>): Pair<Double, Double> {
        val people = g.inside[device].orEmpty().filter { it.part == Part.ARP }.sumOf { entries[it.id] ?: 0 }
        val guarded = g.part(device, Part.COPP)?.let { c -> g.next[Pin(c.id, "out")]?.block == cpu } == true
        val noise = g.attacks.filter { a -> a.kind != Threat.SPOOF && hit(a) == device && g.inside[device].orEmpty().none { it.part == Part.ACL && a.kind in it.setup.denies } }.sumOf { it.mbps * 0.2 }.let { if (guarded) minOf(it, 3.0) else it }
        val sessions = g.inside[device].orEmpty().count { it.part == Part.BGP || it.part == Part.DYNAMIC } * 1.5
        val load = 2 + people * 0.01 + sessions + noise
        return load to (speedOf(cpu) / load).coerceAtMost(1.0)
    }

    /** The first routing device behind the neighbour an attack comes from. */
    private fun hit(a: Attack): Int? = g.cablesOf[a.exit].orEmpty().firstNotNullOfOrNull { c ->
        var at = g.block(c.other(a.exit))?.device
        if (at != null && !ways.pass(at, Use.WEB, 0).isRouted) at = ways.around(at).mapNotNull { g.block(it)?.device }.firstOrNull { ways.pass(it, Use.WEB, 0).isRouted } ?: at
        at
    }

    private fun attack(drop: (Int?, Double) -> Unit) = g.attacks.forEach { a ->
        g.exitOf[a.exit]?.let { e -> spots.getOrPut(a.exit to -2) { Spot(a.exit, null, e.capacity, Mode.ONE) }.extra += a.mbps }
        val wall = hit(a)?.let { d -> g.inside[d].orEmpty().firstOrNull { it.part == Part.ACL && a.kind in it.setup.denies } }
        if (wall != null) drop(wall.id, a.mbps)
    }

    private fun settle(streams: List<Stream>) {
        val base = spots.values.associateWith { it.extra }
        val near = streams.flatMap { it.flood }.toSet().associateWith { d -> spots.values.filter { s -> s.isPort && g.block(s.block)?.device == d } }
        repeat(ROUNDS) {
            spots.values.forEach { s -> s.wants.fill(0.0); s.extra = base.getValue(s) }
            streams.forEach { s ->
                // What the other places on the way let through; this place alone must not hide its own overload.
                var least = 1.0; var second = 1.0; var at = -1
                s.spots.forEachIndexed { i, x -> val v = x.share[s.queues[i]]; if (v < least) { second = least; least = v; at = i } else if (v < second) second = v }
                s.spots.forEachIndexed { i, x -> x.wants[s.queues[i]] += s.demand * if (i == at) second else least }
                s.flood.forEach { d -> near[d]?.forEach { x -> if (x !in s.spots) x.extra += s.demand * least * (x.cable?.lanes ?: 1) } }
            }
            spots.values.forEach { it.settle() }
        }
        streams.forEach { s ->
            s.spots.forEachIndexed { i, x -> val v = x.share[s.queues[i]]; if (v < s.share - 1e-9) { s.share = v; s.tight = x } }
            s.rate = s.demand * s.share
        }
    }

    private fun size(table: Int): Int = (g.block(table)?.let { (if (it.part == Part.NAT) 4000 else 250) * LEVEL[it.level.coerceIn(0, 3)] } ?: 0.0).toInt()

    private fun report(streams: List<Stream>, paths: Map<Pair<Int, Use>, List<Way>>, processors: Map<Int, Pair<Double, Double>>, dropped: HashMap<Int, Double>, entries: Map<Int, Int>, lent: Map<Int, Int>): Report {
        val byHome = streams.groupBy { it.home to it.use }
        val homes = g.homes.filter { g.block(it.block) != null }.associate { h ->
            h.block to HomeReport(h.people, h.need, Use.entries.associateWith { u ->
                val found = paths[h.block to u].orEmpty()
                val mine = byHome[h.block to u].orEmpty()
                got(h, u, found, mine, processors, entries, lent)
            })
        }
        streams.forEach { s -> if (s.share < 1) s.tight?.let { dropped.merge(it.block, s.demand - s.rate, Double::plus) } }
        val through = HashMap<Int, Double>(); val speeds = HashMap<Int, Double>()
        spots.values.filter { !it.isPort && it.capacity > 0 && g.block(it.block)?.device != null || g.block(it.block)?.part == Part.CACHE && !it.isPort }.forEach { s -> through[s.block] = s.wants.sum(); speeds[s.block] = s.capacity }
        processors.forEach { (d, w) -> g.part(d, Part.CPU)!!.id.let { through[it] = w.first; speeds[it] = speedOf(it) } }
        val ports = spots.entries.filter { it.value.isPort }.associate { (key, s) ->
            val wants = List(3) { s.wants[it] + if (it == 2) s.extra else 0.0 }
            key to PortReport(wants, List(3) { wants[it] * s.share[it] }, s.capacity, List(3) { s.delay(it) })
        }
        val cables = HashMap<Int, Pair<Double, Double>>()
        ports.forEach { (key, p) ->
            val c = g.cables.first { it.id == key.second }
            val isFromA = key.first == c.a || g.block(c.a)?.device != null && g.block(c.a)?.device == g.block(key.first)?.device
            val n = bundle(c, 0)
            n.forEach { x -> val old = cables[x.id] ?: (0.0 to 0.0); val v = p.passes.sum() / n.size; cables[x.id] = if (isFromA == (x.a == c.a)) old.copy(first = old.first + v) else old.copy(second = old.second + v) }
        }
        val exits = g.exits.associate { e -> e.block to ((spots[e.block to -2]?.let { s -> s.wants.sum() * s.share[2] + s.extra } ?: 0.0) to (spots[e.block to -3]?.let { s -> s.wants.sum() * s.share[2] } ?: 0.0)) }
        val seen = g.blocks.filter { it.part == Part.ANALYZER }.associate { a ->
            val device = g.lines.firstOrNull { it.to.block == a.id }?.let { g.block(it.from.block)?.device }
            a.id to Use.entries.associateWith { u -> streams.filter { s -> s.use == u && s.way.hops.any { it.pass.device == device } }.sumOf { it.rate } }
        }
        return Report(homes, ports, through, speeds, dropped, entries, cables, exits, seen)
    }

    private fun got(h: Home, u: Use, found: List<Way>, mine: List<Stream>, processors: Map<Int, Pair<Double, Double>>, entries: Map<Int, Int>, lent: Map<Int, Int>): Got {
        var share = 0.0; var delay = 0.0; var loss = 0.0
        var stop: Stop? = null; var at: Int? = null; var what = ""; var cable: Int? = null
        var worst = 1.0
        found.forEach { w ->
            if (w.halt != null) { if (w.part > 0 && worst > 0) { worst = 0.0; stop = w.halt.stop; at = w.halt.at; what = w.halt.what }; loss += w.part; return@forEach }
            val two = mine.filter { it.way === w }
            val tight = two.minByOrNull { it.share }
            var s = tight?.share ?: 1.0
            var reason = when { tight == null || s > 0.995 -> null; tight.tight!!.isPort -> Stop.QUEUE; tight.tight!!.block.let { g.block(it)?.part == Part.NEIGHBOUR } -> Stop.PLAN; else -> Stop.SLOW }
            var place = tight?.tight?.block; var wire = tight?.tight?.cable?.id
            fun cut(by: Double, r: Stop, b: Int?, c: Int? = null) { if (by < 0.995) { if (by < s || reason == null) { reason = r; place = b; wire = c }; s *= by } }
            w.hops.filter { it.pass.isRouted }.forEach { x -> processors[x.pass.device]?.let { (_, k) -> cut(k, Stop.SLOW, g.part(x.pass.device, Part.CPU)!!.id) } }
            w.hops.mapNotNull { it.pass.nat }.distinct().forEach { n -> cut(size(n).toDouble() / (entries[n] ?: 1).coerceAtLeast(1), Stop.NO_ADDRESS, n) }
            if (w.isLent) cut((g.exitOf[w.end]?.addresses ?: 0).toDouble() / (lent[w.end] ?: 1).coerceAtLeast(1), Stop.NO_ADDRESS, w.end)
            val limit = w.hops.map { it.pass.limit }.filter { it > 0 }.minOrNull()
            if (limit != null && limit < h.plan) cut(limit.toDouble() / h.plan, Stop.LIMITED, w.hops.first { it.pass.limit == limit }.pass.blocks.first { g.block(it)!!.part == Part.LIMITER })
            val bad = (listOf(w.first!!) + w.hops.map { it.to }).maxBy { g.wear[it.id]?.loss ?: 0.0 }
            val spoiled = g.wear[bad.id]?.loss ?: 0.0
            if (spoiled > 0) cut(if (u.isElastic) 1 / (1 + spoiled * 20) else 1 - spoiled, Stop.BAD_CABLE, null, bad.id)
            val waits = two.flatMap { x -> x.spots.mapIndexed { i, p -> p to p.delay(x.queues[i]) } }
            val d = 18 + 3.0 * w.hops.size + two.maxOfOrNull { x -> x.spots.withIndex().sumOf { (i, p) -> p.delay(x.queues[i]) } }.let { it ?: 0.0 }
            if (reason == null && !u.isElastic && d > 70) { reason = Stop.DELAY; waits.maxBy { it.second }.first.let { place = it.block; wire = it.cable?.id } }
            val red = w.hops.any { it.pass.hasWred }
            share += w.part * s; delay = maxOf(delay, d); loss += w.part * (if (u.isElastic) 0.0 else (1 - s) * if (red) 0.5 else 1.0)
            if (reason != null && (s < worst || stop == null)) { worst = s; stop = reason; at = place; cable = wire; what = "" }
        }
        val best = found.filter { it.halt == null }.maxByOrNull { it.part } ?: found.maxByOrNull { it.hops.size }
        return Got(share.coerceIn(0.0, 1.0), delay, loss.coerceIn(0.0, 1.0), stop, at, what, cable, found.mapNotNull { it.end }.distinct(), best?.let { w -> w.hops.flatMap { it.pass.blocks } + listOfNotNull(w.end) }.orEmpty())
    }

    companion object {
        private val WEIGHTS = intArrayOf(4, 2, 1)
        private const val ROUNDS = 10
        /** How many times faster a block becomes with every level. */
        val LEVEL = doubleArrayOf(1.0, 4.0, 16.0, 64.0)
    }
}
