package com.warfarellen.netops.arena.game.traffic

import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Cable
import com.warfarellen.netops.arena.game.core.Line
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.Use

/** People behind one block HOME who are online now. [need] is Mbit/s down of all of them together. */
class Home(val block: Int, val people: Int, val need: Double, val parts: Map<Use, Double> = Use.entries.associateWith { it.down }, /** What one of them has paid for, Mbit/s. */ val plan: Int = 100)

/** A neighbour as the traffic sees it: what it can reach, how much it carries and how many addresses it lends. */
class Exit(val block: Int, val knows: Set<Use>, val capacity: Double, val addresses: Int = 0)

/** A way out of a routing table. A smaller [rank] is better. [isOwn] means that the neighbour knows the addresses of the player. */
data class Row(val via: Int, val uses: Set<Use>, val rank: Int, val isOwn: Boolean = false)

class Attack(val kind: Threat, val exit: Int, val mbps: Double)

/** The state of a cable that the scheme does not know: whether it works and which part of the traffic it spoils. */
class Wear(val isUp: Boolean = true, val loss: Double = 0.0)

/** Everything the engine needs to know. Nothing here is changed by it. */
class Graph(
    val blocks: List<Block>, val lines: List<Line>, val cables: List<Cable>, val homes: List<Home>, val exits: List<Exit>,
    /** Devices without power or broken. */ val dead: Set<Int> = emptySet(),
    val wear: Map<Int, Wear> = emptyMap(), val attacks: List<Attack> = emptyList(),
    /** Part of the films that is found in a cache near by. */ val cached: Double = 0.6
) {
    internal val byId = blocks.associateBy { it.id }
    internal val inside = blocks.filter { it.device != null }.groupBy { it.device!! }
    internal val next: Map<Pin, Pin> = lines.associate { it.from to it.to }
    internal val exitOf = exits.associateBy { it.block }
    internal val cablesOf: Map<Int, List<Cable>> = buildMap<Int, MutableList<Cable>> { cables.forEach { c -> getOrPut(c.a) { mutableListOf() } += c; getOrPut(c.b) { mutableListOf() } += c } }
    fun block(id: Int): Block? = byId[id]
    fun part(device: Int, part: Part): Block? = inside[device]?.firstOrNull { it.part == part }
    fun isUp(c: Cable): Boolean = wear[c.id]?.isUp != false && listOf(c.a, c.b).all { byId[it]?.device !in dead }
}

/** Why packets do not get where they should. */
enum class Stop {
    /** No cable leads anywhere. */ NO_CABLE, OFF,
    /** The line from this socket leads nowhere. */ OPEN,
    /** A block that must stand on the way is missing. */ MISSING,
    FOREIGN, NO_EXIT, NO_CPU, NO_ROUTE, /** The neighbour does not know the way back. */ NO_ADDRESS, /** The neighbour cannot reach this use. */ UNKNOWN, CIRCLE, ENCRYPTED,
    // The way is there, but too little gets through.
    /** The queue of a port is full. */ QUEUE, /** A block is slower than the traffic. */ SLOW, PLAN, BAD_CABLE, LIMITED, DELAY
}

/** What one use of one home gets. */
class Got(val share: Double, val delay: Double, val loss: Double, val stop: Stop?, /** Block where it happens. */ val at: Int? = null, /** The socket or the missing part. */ val what: String = "", val cable: Int? = null, val via: List<Int> = emptyList(), /** Blocks on the way out, in order. */ val way: List<Int> = emptyList()) {
    fun quality(use: Use): Double = if (use.isElastic) share else share * (1 - loss * 4).coerceIn(0.0, 1.0) * ((160 - delay) / 110).coerceIn(0.0, 1.0)
}

class HomeReport(val people: Int, val need: Double, val uses: Map<Use, Got>) {
    val got: Double get() = uses.entries.sumOf { (u, g) -> need * u.down * g.share }
    val quality: Double = uses.entries.sumOf { (u, g) -> WEIGHT.getValue(u) * g.quality(u) }
    val worst: Map.Entry<Use, Got>? = uses.entries.filter { it.value.quality(it.key) < 0.97 }.maxByOrNull { (u, g) -> WEIGHT.getValue(u) * (1 - g.quality(u)) }
    companion object { private val WEIGHT = mapOf(Use.VIDEO to 0.3, Use.CLOUD to 0.1, Use.WEB to 0.3, Use.GAME to 0.12, Use.CALL to 0.12, Use.CITY to 0.06) }
}

/** One port as the packets leaving through it see it. Lists go by [com.warfarellen.netops.arena.game.core.Queue]. */
class PortReport(val wants: List<Double>, val passes: List<Double>, val capacity: Double, val delay: List<Double>) {
    val load: Double get() = if (capacity <= 0) 0.0 else wants.sum() / capacity
    /** Part of what wanted to leave and could not. */
    val missing: Double get() = wants.sum().let { if (it <= 0) 0.0 else (1 - passes.sum() / it).coerceAtLeast(0.0) }
}

class Report(
    val homes: Map<Int, HomeReport>,
    /** By the memory of the device and the cable. */ val ports: Map<Pair<Int, Int>, PortReport>,
    /** Mbit/s through a block. */ val through: Map<Int, Double>, val speeds: Map<Int, Double>,
    /** What blocks have thrown away, Mbit/s. */ val dropped: Map<Int, Double>,
    /** Entries in the tables. */ val entries: Map<Int, Int>,
    /** Mbit/s from a to b and back. */ val cables: Map<Int, Pair<Double, Double>>,
    /** Mbit/s from a neighbour and to it. */ val exits: Map<Int, Pair<Double, Double>>,
    /** What an instrument at the copy port sees. */ val seen: Map<Int, Map<Use, Double>>
) {
    fun load(block: Int): Double = speeds[block]?.takeIf { it > 0 }?.let { (through[block] ?: 0.0) / it } ?: 0.0
    val people: Int get() = homes.values.sumOf { it.people }
    val quality: Double get() = people.let { n -> if (n == 0) 1.0 else homes.values.sumOf { it.quality * it.people } / n }
}
