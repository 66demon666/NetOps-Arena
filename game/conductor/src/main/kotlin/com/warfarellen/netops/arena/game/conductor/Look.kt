package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.city.Building
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Need
import com.warfarellen.netops.arena.game.city.Owner
import com.warfarellen.netops.arena.game.city.Town
import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.economy.Facts
import com.warfarellen.netops.arena.game.economy.Market
import com.warfarellen.netops.arena.game.peering.Meetings
import com.warfarellen.netops.arena.game.peering.Route
import com.warfarellen.netops.arena.game.peering.Session
import com.warfarellen.netops.arena.game.peering.Speaker
import com.warfarellen.netops.arena.game.peering.Voice
import com.warfarellen.netops.arena.game.people.Staff
import com.warfarellen.netops.arena.game.plant.Mounting
import com.warfarellen.netops.arena.game.plant.Shape
import com.warfarellen.netops.arena.game.plant.Zone
import com.warfarellen.netops.arena.game.traffic.Attack
import com.warfarellen.netops.arena.game.traffic.Exit
import com.warfarellen.netops.arena.game.traffic.Graph
import com.warfarellen.netops.arena.game.traffic.Home
import com.warfarellen.netops.arena.game.traffic.Report
import com.warfarellen.netops.arena.game.traffic.Row
import com.warfarellen.netops.arena.game.traffic.Stop
import com.warfarellen.netops.arena.game.traffic.Traffic
import com.warfarellen.netops.arena.game.traffic.Wear
import kotlin.math.pow

/** What a contract asks besides speed. */
enum class Term { SEATS, SEPARATE, BATTERY, TWO_WAYS, NO_NOISE, SECRET }

/** The network at one moment: what one engine says, told to another. Nothing is changed here. */
class Look(val game: Game, val report: Report, val routes: Map<Int, List<Route>>, val sessions: List<Session>, val hour: Double) {
    /** Quality of everything a building gets, by its people. */
    fun quality(building: Int): Double = homes(building).mapNotNull { report.homes[it.id] }.let { l -> val n = l.sumOf { it.people }; if (n == 0) if (l.isEmpty()) 0.0 else l.minOf { it.quality } else l.sumOf { it.quality * it.people } / n }
    fun homes(building: Int): List<Block> = game.scheme.blocks.filter { it.part == Part.HOME && it.ref == building }

    companion object {
        fun shape(k: Kind): Shape = when (k) { Kind.HOUSE -> Shape.FLATS; Kind.CAFE -> Shape.SMALL; Kind.SCHOOL -> Shape.CLASSES; Kind.OFFICE -> Shape.FLOORS; Kind.WAREHOUSE -> Shape.HALL; Kind.PLANT -> Shape.SHOPS; else -> Shape.TECHNICAL }
        fun zones(b: Building): List<Zone> = Mounting.zones(shape(b.kind), b.floors, b.seats)
        /** Sockets of a network of the building that end in [room]. */
        fun seats(g: Game, home: Block, room: Int?): Int { val b = g.city.building(home.ref) ?: return 0; return zones(b).filter { z -> z.vlan == home.vlan && g.plant.runs.any { it.building == b.id && it.zone == z.index && it.isReady && (room == null || it.room == room) } }.sumOf { it.seats } }
        fun lanes(g: Game, home: Int): Int = g.scheme.cablesOf(home).sumOf { it.lanes }

        /** Mbit/s one person wants at the top of the day. Everybody wants a little more every day. */
        fun appetite(g: Game, isHome: Boolean): Double = (if (isHome) 3.2 else 2.0) * 1.004.pow(g.day.coerceAtMost(200))

        /** People of a block: subscribers of a house share its cables, a business sits at all its places. */
        fun people(g: Game, home: Block): Int {
            g.trial?.let { return it.homes[home.id]?.first ?: 0 }
            val b = g.city.building(home.ref) ?: return 0
            val c = g.economy.client(b.id) ?: return 0
            val lanes = lanes(g, home.id)
            return if (b.isBusiness) minOf(lanes, zones(b).filter { it.vlan == home.vlan }.sumOf { it.seats }) else minOf(lanes, c.people)
        }

        /** [growth] multiplies what people want, [without] are cables and neighbours taken away for a trial. */
        fun graph(g: Game, hour: Double, growth: Double = 1.0, without: Set<Int> = emptySet()): Graph {
            val s = g.scheme
            val dead = Mounting.dead(g.plant, g.time)
            val homes = s.blocks.filter { it.part == Part.HOME }.map { h ->
                g.trial?.let { t -> return@map t.homes[h.id].let { Home(h.id, it?.first ?: 0, (it?.second ?: 0.0) * growth) } }
                val isHome = g.city.building(h.ref)?.isBusiness == false
                val n = people(g, h)
                Home(h.id, n, n * appetite(g, isHome) * growth * if (isHome) Clock.home(hour) else Clock.work(hour))
            }
            val exits = g.peering.deals.filter { s.block(it.id) != null }.map { d -> val up = d.isUp(g.time) && d.id !in without; Exit(d.id, if (up) d.partner.knows else emptySet(), d.mbps.toDouble(), if (up) d.partner.addresses else 0) }
            val wear = s.cables.associate { c ->
                val lay = g.plant.lay(c.id)
                val home = listOf(c.a, c.b).mapNotNull { s.block(it) }.firstOrNull { it.part == Part.HOME }
                val indoor = home?.let { h -> g.city.building(h.ref)?.let { b -> Mounting.indoorLoss(g.plant, b.id, zones(b), h.vlan) } } ?: 0.0
                val isOff = listOf(c.a, c.b).any { it in dead }
                c.id to Wear(lay?.isReady != false && lay?.isTorn != true && c.id !in without && !isOff, (lay?.loss ?: 0.0) + indoor)
            }
            return Graph(s.blocks, s.lines, s.cables, homes, exits, dead, wear, g.raids.filter { it.until > g.time && it.exit !in without }.map { r -> Attack(r.kind, r.exit, (g.peering.deal(r.exit)?.mbps ?: 100) * if (r.kind == Threat.FLOOD) 0.45 else 0.08) })
        }

        fun speakers(g: Game, t: (Int) -> Set<Int>, without: Set<Int> = emptySet()): List<Speaker> = g.scheme.devices.mapNotNull { d ->
            val s = g.scheme
            val table = s.part(d.id, Part.ROUTES) ?: return@mapNotNull null
            val cpu = s.part(d.id, Part.CPU)
            val own = s.next(Pin(table.id, "self"))?.block
            val guard = s.block(own)?.takeIf { it.part == Part.COPP }
            val lit = d.id !in Mounting.dead(g.plant, g.time)
            val hasCpu = lit && cpu != null && (if (guard != null) s.next(Pin(guard.id, "out"))?.block else own) == cpu.id && s.next(Pin(cpu.id, "replies"))?.block == table.id
            fun heard(b: Block) = cpu != null && s.lines.any { it.from == Pin(cpu.id, "sessions") && it.to.block == b.id }
            fun told(b: Block) = s.next(Pin(b.id, "routes"))?.block == table.id
            Speaker(d.id, table.id, table.setup.statics.filter { it.via !in without }, hasCpu, s.inside(d.id).filter { it.part == Part.BGP }.map { b -> Voice(b.id, heard(b), told(b), s.next(Pin(b.id, "peer"))?.block?.takeIf { it !in without }, table.setup.prefers) }, s.part(d.id, Part.DYNAMIC)?.let { heard(it) && told(it) } == true, t(d.id))
        }

        fun of(g: Game, hour: Double = Clock.hour(g.time), growth: Double = 1.0, without: Set<Int> = emptySet()): Look {
            val graph = graph(g, hour, growth, without)
            val first = Traffic(graph, emptyMap())
            // Devices are found by their ports, and the tables behind them are what talks.
            val speakers = speakers(g, { d -> first.around(d).let { l -> l + l.mapNotNull { id -> g.scheme.block(id)?.device?.let { g.scheme.part(it, Part.ROUTES)?.id } } } }, without)
            val hasAs = Tech.BGP in g.people.techs
            val routes = Meetings.routes(g.peering, speakers, hasAs, g.time)
            return Look(g, Traffic(graph, routes.mapValues { (_, l) -> l.map { Row(it.via, it.uses, it.rank, it.isOwn) } }).run(), routes, Meetings.sessions(g.peering, speakers, hasAs, g.time), hour)
        }

        /** What a business has written into the contract. */
        fun terms(g: Game, b: Building, look: Look? = null): List<Pair<Term, Boolean>> = buildList {
            if (!b.isBusiness) return@buildList
            val homes = g.scheme.blocks.filter { it.part == Part.HOME && it.ref == b.id }
            add(Term.SEATS to (homes.isNotEmpty() && homes.all { h -> lanes(g, h.id) >= zones(b).filter { it.vlan == h.vlan }.sumOf { it.seats } }))
            val rooms = g.plant.roomsOf(b.id)
            if (b.kind == Kind.SCHOOL) add(Term.SEPARATE to (homes.size > 1 && homes.all { h -> lanes(g, h.id) > 0 } && homes.flatMap { h -> g.scheme.cablesOf(h.id).mapNotNull { c -> g.scheme.block(c.other(h.id))?.device?.let { it to h.vlan } } }.groupBy({ it.first }, { it.second }).all { (d, vlans) -> vlans.toSet().size < 2 || g.scheme.part(d, Part.VLAN)?.setup?.vlans?.containsAll(vlans) == true }))
            if (b.kind == Kind.OFFICE || b.kind == Kind.PLANT) add(Term.BATTERY to (rooms.isNotEmpty() && rooms.filter { r -> g.plant.inRoom(r.id).any { it.gear.isActive } }.let { l -> l.isNotEmpty() && l.all { Mounting.climate(g.plant, it).reserve >= 15 } }))
            if (b.kind == Kind.PLANT) {
                val ways = g.plant.lays.filter { l -> l.streets.isNotEmpty() && l.isReady && listOf(l.from, l.to).any { g.plant.room(it)?.building == b.id } }
                val deals = g.peering.deals.count { it.building == b.id }
                add(Term.TWO_WAYS to (deals + ways.size >= 2 && (deals > 0 || ways.any { x -> ways.any { y -> x !== y && x.streets.none { it in y.streets } } })))
            }
            if (b.kind == Kind.PLANT) add(Term.SECRET to (look != null && homes.isNotEmpty() && homes.all { h -> look.report.homes[h.id]?.uses?.values?.all { isSecret(g, it.way) } == true }))
            if (b.kind == Kind.PLANT || b.kind == Kind.WAREHOUSE) add(Term.NO_NOISE to (homes.isNotEmpty() && homes.all { Mounting.indoorLoss(g.plant, b.id, zones(b), it.vlan) < 0.01 }))
        }

        /** The drawings are hidden by one device and opened by another. */
        internal fun isSecret(g: Game, way: List<Int>) = way.count { g.scheme.block(it)?.part == Part.CRYPTO } >= 2

        /** Whether a building is ready to talk, one thing after another. */
        fun conditions(g: Game, kind: Kind): List<Pair<Need, Boolean>> = Town.needs(kind).map { n ->
            n to when (n) {
                is Need.Subscribers -> g.economy.subscribers >= n.count; is Need.Fame -> g.events.fame >= n.level; is Need.Grade -> g.people.grade >= n.level; is Need.Knows -> n.tech in g.people.techs
                is Need.Served -> g.city.buildings.any { it.kind == n.kind && it.owner == Owner.OURS }; Need.Fitter -> g.people.of(Dept.INSTALL).isNotEmpty()
            }
        }

        fun loads(g: Game): Map<Dept, Double> = Dept.entries.associateWith { Staff.load(g.people, it, g.economy.subscribers, g.scheme.devices.size, g.economy.clients.count { c -> c.isBusiness }) }
        fun rent(g: Game): Double = g.plant.rooms.sumOf { it.rent.toDouble() } + g.plant.lays.sumOf { Mounting.streetRent(it) }
        fun watts(g: Game): Int = g.plant.items.filter { it.room != null && !it.isBroken }.sumOf { it.gear.watts }
    }

    /** What the economy has to know of everything else. */
    val facts: Facts by lazy {
        val loads = loads(game)
        Facts(game.city.rival.tariff, game.events.fame, game.city.buildings.filter { game.economy.client(it.id) != null }.map { b ->
            val lanes = homes(b.id).sumOf { lanes(game, it.id) }
            Market(b.id, b.seats, lanes, b.rival, quality(b.id), terms(game, b, this).all { it.second })
        }, Staff.wages(game.people), rent(game), watts(game), Mounting.decline(game.plant), Staff.installs(game.people), loads.getValue(Dept.SUPPORT), game.people.of(Dept.SALES).sumOf { it.skill / 100.0 })
    }

    /** From 0 to 120: how much trouble asks for more trouble. */
    val trouble: Int by lazy { (loads(game).values.sumOf { ((it - 1).coerceIn(0.0, 1.0) * 20) } + game.plant.items.count { it.room != null && it.gear.life > 0 && it.condition < 30 } * 8 + game.events.debts.size * 6 + game.plant.lays.count { !it.isTidy } + game.scheme.devices.size).toInt().coerceAtMost(120) }

    /** One thing that costs subscribers their internet. [money] is what it takes away in a day. */
    class Trouble(val building: Int, val home: Int, val stop: Stop, val at: Int?, val what: String, val cable: Int?, val people: Int, val money: Double)
    val troubles: List<Trouble> by lazy {
        game.scheme.blocks.filter { it.part == Part.HOME }.mapNotNull { h ->
            val b = game.city.building(h.ref) ?: return@mapNotNull null
            val c = game.economy.client(b.id) ?: return@mapNotNull null
            val r = report.homes[h.id] ?: return@mapNotNull null
            val got = r.uses.values.firstOrNull { it.stop != null && it.share < 0.01 } ?: r.worst?.value ?: return@mapNotNull null
            val n = if (r.people > 0) r.people else 0
            Trouble(b.id, h.id, got.stop ?: return@mapNotNull null, got.at, got.what, got.cable, n, (1 - r.quality) * if (c.isBusiness) c.fee.toDouble() else n * game.economy.tariff)
        }.sortedWith(compareByDescending<Trouble> { it.money }.thenByDescending { it.people })
    }
}
