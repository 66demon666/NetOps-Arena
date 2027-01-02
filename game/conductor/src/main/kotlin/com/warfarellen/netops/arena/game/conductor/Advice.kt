package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Static
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.peering.Partner
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Supplier
import com.warfarellen.netops.arena.game.scheme.Drawing
import com.warfarellen.netops.arena.game.traffic.Stop

/** One way to solve a trouble. [turn] is the game after it, so its price and its result are known before it is chosen. */
class Fix(val kind: Kind, val turn: Turn, val price: Int) {
    enum class Kind { JOIN, USUAL, ADD_BLOCK, RAISE, MORE_MBPS, SECOND_CABLE, REPAIR, INSPECT, ROUTE, VLAN, LIMIT, SERVICE, SIGN, ORDER }
}

/** Looks for what can be done about one trouble. It proposes only commands the player has too. */
object Advice {
    fun fixes(g: Game, t: Look.Trouble): List<Fix> {
        val s = g.scheme
        val device = s.block(t.at)?.device
        val out = mutableListOf<Fix>()
        fun add(kind: Fix.Kind, turn: Turn) { if (turn.isDone || turn.why == Why.NO_MONEY || turn.why == Why.NO_HOURS) out += Fix(kind, turn, if (turn.isDone) (g.economy.money - turn.game.economy.money).toInt() else 0) }
        fun routers() = s.devices.mapNotNull { s.part(it.id, Part.ROUTES) }
        when (t.stop) {
            Stop.NO_CABLE -> {
                val here = g.plant.items.filter { it.device != null && g.plant.room(it.room)?.building == t.building }.mapNotNull { s.part(it.device!!, Part.PORTS) }
                here.forEach { add(Fix.Kind.JOIN, Play.connect(g, t.home, it.id)) }
                if (here.isEmpty()) g.plant.shelf.firstOrNull { Play.model(it.gear) != null }?.let { i -> g.plant.roomsOf(t.building).firstOrNull()?.let { r -> add(Fix.Kind.ADD_BLOCK, Play.mount(g, i.id, r.id)) } } ?: add(Fix.Kind.ORDER, Play.order(g, Gear.SWITCH, 1, Supplier.TOWN))
            }
            Stop.NO_EXIT -> {
                // The nearest place that has a way out, or an operator at the building itself.
                val from = g.scheme.cablesOf(t.home).firstNotNullOfOrNull { c -> s.block(c.other(t.home)) } ?: return emptyList()
                val exits = (routers() + s.devices.mapNotNull { s.part(it.id, Part.PORTS) }).mapNotNull { s.part(it.device!!, Part.PORTS) }.distinct().filter { p -> p.id != from.id && s.freePorts(p.device!!) > 0 && s.cablesOf(p.id).any { c -> s.block(c.other(p.id))?.part == Part.NEIGHBOUR } }
                g.peering.deals.filter { d -> s.cablesOf(d.id).isEmpty() && d.building == t.building }.forEach { add(Fix.Kind.JOIN, Play.connect(g, from.id, it.id)) }
                exits.map { Play.connect(g, from.id, it.id) }.filter { it.isDone }.maxByOrNull { it.game.economy.money }?.let { add(Fix.Kind.SECOND_CABLE, it) }
                if (out.isEmpty() && g.peering.deals.none { it.building == t.building }) add(Fix.Kind.SIGN, Play.sign(g, Partner.BACKBONE, t.building, 100))
            }
            Stop.OPEN, Stop.MISSING, Stop.NO_CPU -> if (device != null) {
                val lack = Drawing.lacks(s, device).firstOrNull { it.part != null }?.part
                if (lack != null) add(Fix.Kind.ADD_BLOCK, Play.addBlock(g, lack, device, isInserted = true))
                add(Fix.Kind.USUAL, Play.apply(g, device))
            }
            Stop.NO_ROUTE, Stop.UNKNOWN, Stop.CIRCLE -> s.block(t.at)?.let { b ->
                val table = s.part(b.device ?: return@let, Part.ROUTES) ?: return@let
                val look = Look.of(g)
                // Only what is really joined to this device by a cable, operators that know everything first.
                val near = s.cablesOf(s.part(table.device!!, Part.PORTS)!!.id).mapNotNull { c -> s.block(c.other(s.part(table.device!!, Part.PORTS)!!.id)) }
                val ways = near.mapNotNull { n -> if (n.part == Part.NEIGHBOUR) n.id else n.device?.let { s.part(it, Part.ROUTES)?.id } }.sortedByDescending { g.peering.deal(it)?.partner?.knows?.size ?: 0 }
                ways.map { Play.set(g, table.id, table.setup.copy(statics = listOf(Static(it)) + table.setup.statics.filter { x -> x.use != null })) }.filter { Look.of(it.game).report.quality > look.report.quality }.take(2).forEach { add(Fix.Kind.ROUTE, it) }
            }
            Stop.NO_ADDRESS -> routers().firstOrNull()?.let { r -> if (s.part(r.device!!, Part.NAT) == null) add(Fix.Kind.ADD_BLOCK, Play.addBlock(g, Part.NAT, r.device!!, isInserted = true)) else add(Fix.Kind.USUAL, Play.apply(g, r.device!!)) } ?: add(Fix.Kind.ORDER, Play.order(g, Gear.ROUTER, 1, Supplier.TOWN))
            Stop.FOREIGN -> device?.let { s.part(it, Part.VLAN) }?.let { v -> add(Fix.Kind.VLAN, Play.set(g, v.id, v.setup.copy(vlans = v.setup.vlans + (s.block(t.home)?.vlan ?: 1)))) }
            Stop.SLOW, Stop.LIMITED -> s.block(t.at)?.let { b -> if (b.part == Part.LIMITER) add(Fix.Kind.LIMIT, Play.set(g, b.id, b.setup.copy(limit = 100))) else if (b.device != null) add(Fix.Kind.RAISE, Play.raise(g, b.id)) }
            Stop.PLAN -> g.peering.deal(t.at)?.let { d -> d.partner.sizes.firstOrNull { it > d.mbps }?.let { add(Fix.Kind.MORE_MBPS, Play.resize(g, d.id, it)) } }
            Stop.QUEUE, Stop.DELAY -> if (device != null) {
                if (Tech.QUEUES in g.people.techs && s.part(device, Part.CLASSIFIER) == null) Play.addBlock(g, Part.CLASSIFIER, device, isInserted = true).let { a -> add(Fix.Kind.ADD_BLOCK, if (a.isDone && s.part(device, Part.SCHEDULER) == null) Play.addBlock(a.game, Part.SCHEDULER, device, isInserted = true) else a) }
                s.cables.firstOrNull { it.id == t.cable }?.let { c -> if (Tech.BUNDLE in g.people.techs) Play.connect(g, c.a, c.b).let { x -> add(Fix.Kind.SECOND_CABLE, listOf(c.a, c.b).fold(x) { y, p -> s.block(p)?.takeIf { it.part == Part.PORTS && y.isDone }?.let { Play.set(y.game, p, it.setup.copy(isJoined = true)) } ?: y }) } }
            }
            Stop.OFF, Stop.BAD_CABLE -> {
                val cable = t.cable ?: s.cablesOf(t.home).firstOrNull { g.plant.lay(it.id)?.isTorn == true }?.id ?: g.plant.lays.firstOrNull { it.isTorn }?.cable
                cable?.let { g.plant.lay(it) }?.let { l -> if (l.isTorn || l.isFound && l.loss > 0) add(Fix.Kind.REPAIR, Play.repair(g, l.cable)) else if (l.loss > 0) add(Fix.Kind.INSPECT, Play.inspect(g, l.cable)) }
                g.plant.items.filter { it.isBroken && it.room != null }.let { l -> (l.filter { it.device == device }.ifEmpty { l }).take(1) }.forEach { add(Fix.Kind.SERVICE, Play.service(g, it.id)) }
            }
            Stop.ENCRYPTED -> if (device != null) s.part(device, Part.CRYPTO)?.let { add(Fix.Kind.USUAL, Play.removeBlock(g, it.id)) }
        }
        return out
    }
}
