package com.warfarellen.netops.arena.game.peering

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Static
import com.warfarellen.netops.arena.game.core.Use
import kotlinx.serialization.Serializable

/** Who can carry the traffic out of the network. [perMbps] is paid for the busiest moment of a day, [daily] always. */
enum class Partner(
    val asNumber: Int, val knows: Set<Use>, val perMbps: Double, val daily: Int, val entry: Int, val sizes: List<Int>, /** Addresses lent to those who have none of their own. */ val addresses: Int,
    /** Hours until the cable is there. */ val hours: Int, /** Meets others only in the data centre. */ val isInCenter: Boolean, /** Talks only to those who have an autonomous system. */ val needsOwn: Boolean
) {
    BACKBONE(64500, Use.entries.toSet(), 0.62, 14, 40, listOf(100, 300, 1000, 3000), 64, 0, false, false),
    FAR_LINK(64501, Use.entries.toSet(), 0.50, 30, 120, listOf(300, 1000, 3000), 32, 24, false, false),
    CROSSROADS(64502, setOf(Use.VIDEO, Use.CLOUD, Use.CITY), 0.0, 90, 200, listOf(1000, 10_000), 0, 24, true, true),
    CINEMA(64503, setOf(Use.VIDEO), 0.0, 35, 80, listOf(1000, 10_000), 0, 24, true, true),
    CLOUDS(64504, setOf(Use.CLOUD), 0.05, 20, 80, listOf(1000), 0, 24, true, true),
    RIVAL(64505, setOf(Use.CITY), 0.0, 10, 30, listOf(1000), 0, 12, true, true)
}

/** A contract with a partner. Its [id] is the block of the scheme that stands for the neighbour. */
@Serializable
data class Deal(
    val id: Int, val partner: Partner, /** Building the cable of the partner comes to. */ val building: Int, val mbps: Int, val readyAt: Long,
    /** The busiest moment of today, Mbit/s. */ val peak: Double = 0.0,
    /** The neighbour is not there until this moment: an accident or a trial. */ val downUntil: Long = 0
) {
    fun isUp(time: Long): Boolean = time >= readyAt && time >= downUntil
    val bill: Double get() = partner.daily + partner.perMbps * peak
}

@Serializable data class Peering(val deals: List<Deal> = emptyList()) { fun deal(id: Int?): Deal? = deals.firstOrNull { it.id == id } }

/** A device as the neighbours see it. */
class Speaker(
    val device: Int, /** The block with the table. */ val table: Int, val statics: List<Static>, val hasCpu: Boolean,
    /** BGP blocks: the block, whether it is joined to the processor, to the table, and to which neighbours. */ val bgp: List<Voice>,
    /** The block of dynamic routes works. */ val isDynamic: Boolean,
    /** Blocks that can be reached without another routing device. */ val around: Set<Int>
)
class Voice(val block: Int, val hasCpu: Boolean, val hasTable: Boolean, val peer: Int?, val prefers: List<Int>)

/** What a session has and what it still waits for, in this order. */
class Session(val block: Int, val peer: Int?, val hasCpu: Boolean, val hasTable: Boolean, val hasCable: Boolean, val hasAs: Boolean, val isUp: Boolean) {
    /** Addresses are exchanged and the table has got its routes. */ val isOpen: Boolean get() = hasCpu && hasTable && hasCable && hasAs && isUp && peer != null
}

/** A row of a table of routes. */
data class Route(val via: Int, val uses: Set<Use>, val rank: Int, val from: Source, val isOwn: Boolean) { enum class Source { STATIC, BGP, DYNAMIC } }

/** Neighbours, sessions and the bill for the peak. Knows nothing of blocks and packets. */
object Meetings {
    fun sign(p: Peering, id: Int, partner: Partner, building: Int, mbps: Int, time: Long): Peering = p.copy(deals = p.deals + Deal(id, partner, building, mbps, if (partner.hours == 0) time else Clock.due(time, partner.hours.toDouble())))
    fun resize(p: Peering, id: Int, mbps: Int): Peering = p.copy(deals = p.deals.map { if (it.id == id) it.copy(mbps = mbps) else it })
    fun end(p: Peering, id: Int): Peering = p.copy(deals = p.deals.filter { it.id != id })
    fun fail(p: Peering, id: Int, until: Long): Peering = p.copy(deals = p.deals.map { if (it.id == id) it.copy(downUntil = maxOf(it.downUntil, until)) else it })

    fun sessions(p: Peering, speakers: List<Speaker>, hasAs: Boolean, time: Long): List<Session> = speakers.flatMap { s ->
        s.bgp.map { v -> Session(v.block, v.peer, v.hasCpu && s.hasCpu, v.hasTable, v.peer in s.around, hasAs, p.deal(v.peer)?.isUp(time) == true) }
    }

    /** Routing tables of all devices. A route learned over BGP is narrower than "everything there", so it goes first. */
    fun routes(p: Peering, speakers: List<Speaker>, hasAs: Boolean, time: Long): Map<Int, List<Route>> {
        val open = sessions(p, speakers, hasAs, time).filter { it.isOpen }.associateBy { it.block }
        val own = speakers.associate { s ->
            s.device to s.statics.filter { st -> p.deal(st.via)?.isUp(time) != false }.map { Route(it.via, it.use?.let(::setOf) ?: Use.entries.toSet(), if (it.use != null) 5 else 300, Route.Source.STATIC, open.values.any { o -> o.peer == it.via }) } +
                s.bgp.mapNotNull { v -> open[v.block]?.let { o -> p.deal(o.peer)?.let { d -> v to d } } }.map { (v, d) -> Route(d.id, d.partner.knows, v.prefers.indexOf(d.id).let { if (it >= 0) 10 + it else 50 + order(d.partner) }, Route.Source.BGP, true) }
        }
        // A device with dynamic routes tells its table to all the others of that kind, one after another.
        val talking = speakers.filter { it.isDynamic && it.hasCpu }
        var all = own
        repeat(talking.size) {
            all = all.mapValues { (device, mine) ->
                val s = talking.firstOrNull { it.device == device } ?: return@mapValues mine
                val heard = talking.filter { o -> o.device != device && o.table in s.around }.flatMap { o -> all.getValue(o.device).filter { it.via != s.table }.map { r -> Route(o.table, r.uses, r.rank + 100, Route.Source.DYNAMIC, r.isOwn) } }
                mine.filter { it.from != Route.Source.DYNAMIC } + heard.groupBy { it.via to it.uses }.map { (_, l) -> l.minBy { it.rank } }
            }
        }
        return all
    }

    /** Free neighbours first, then the cheaper operator. */
    private fun order(p: Partner) = if (p.perMbps == 0.0) p.knows.size else 10 + (p.perMbps * 10).toInt()

    /** Remembers the busiest moment; [down] is Mbit/s from every neighbour. */
    fun measure(p: Peering, down: Map<Int, Double>): Peering = p.copy(deals = p.deals.map { it.copy(peak = maxOf(it.peak, down[it.id] ?: 0.0)) })
    /** At midnight the bill is written and the next day begins from nothing. */
    fun midnight(p: Peering): Pair<Peering, Double> = p.copy(deals = p.deals.map { it.copy(peak = 0.0) }) to p.deals.filter { it.readyAt > 0 || it.peak > 0 || it.partner.daily > 0 }.sumOf { it.bill }
}
