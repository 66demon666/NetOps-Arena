package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.city.City
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Queue
import com.warfarellen.netops.arena.game.core.Setup
import com.warfarellen.netops.arena.game.core.Static
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dice
import com.warfarellen.netops.arena.game.economy.Economy
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.peering.Deal
import com.warfarellen.netops.arena.game.peering.Partner
import com.warfarellen.netops.arena.game.peering.Peering
import com.warfarellen.netops.arena.game.people.People
import com.warfarellen.netops.arena.game.plant.Plant
import com.warfarellen.netops.arena.game.scheme.Drawing
import com.warfarellen.netops.arena.game.scheme.Model

/** What has to be reached on a bench. */
enum class Goal { /** Everybody has good internet. */ ALL, /** Calls and games do not suffer. */ CALLS, /** The same without the first operator. */ RESERVE, /** One network does not see another. */ SEPARATE, /** The neighbour tells its routes. */ SESSION, /** The instrument sees the traffic. */ SEEN, /** Nobody can read it on the way. */ SECRET, /** The processor does not choke. */ CALM }

/**
 * A bench is a small game without time and money: the same canvas and the same commands work on it. Every experiment
 * starts with something that does not work, and is done when all its goals are reached, whatever the way.
 */
object Bench {
    fun goals(e: Exercise): List<Goal> = when (e) {
        Exercise.RESERVE, Exercise.DYNAMIC, Exercise.FIX_RESERVE -> listOf(Goal.ALL, Goal.RESERVE)
        Exercise.VLAN -> listOf(Goal.ALL, Goal.SEPARATE)
        Exercise.QUEUES, Exercise.FIX_QUEUE -> listOf(Goal.CALLS)
        Exercise.FILTERS, Exercise.FIX_FLOOD -> listOf(Goal.ALL, Goal.CALM)
        Exercise.BGP, Exercise.FIX_BGP -> listOf(Goal.ALL, Goal.SESSION)
        Exercise.MIRROR -> listOf(Goal.ALL, Goal.SEEN)
        Exercise.CRYPTO -> listOf(Goal.ALL, Goal.SECRET)
        else -> listOf(Goal.ALL)
    }

    fun check(g: Game): List<Pair<Goal, Boolean>> {
        val e = g.trial!!.exercise
        val look = Look.of(g)
        fun Look.isGood() = report.homes.isNotEmpty() && report.homes.values.all { it.quality >= 0.93 }
        return goals(e).map { goal ->
            goal to when (goal) {
                Goal.ALL -> look.isGood()
                Goal.CALLS -> look.report.homes.values.all { h -> h.uses.all { (u, got) -> got.quality(u) >= if (u.queue == Queue.URGENT) 0.8 else 0.3 } }
                Goal.RESERVE -> Look.of(g, without = setOf(g.peering.deals.first().id)).isGood()
                Goal.SEPARATE -> look.isGood() && g.scheme.devices.all { d -> g.scheme.part(d.id, Part.PORTS)!!.let { p -> g.scheme.cablesOf(p.id).mapNotNull { c -> g.scheme.block(c.other(p.id))?.takeIf { it.part == Part.HOME }?.vlan }.toSet() }.let { v -> v.size < 2 || g.scheme.part(d.id, Part.VLAN)?.setup?.vlans?.containsAll(v) == true } }
                Goal.SESSION -> look.sessions.any { it.isOpen }
                Goal.SEEN -> look.report.seen.values.any { m -> m.values.sum() > 1 }
                Goal.SECRET -> look.report.homes.values.all { h -> h.uses.values.all { Look.isSecret(g, it.way) } }
                Goal.CALM -> g.scheme.blocks.filter { it.part == Part.CPU }.all { look.report.load(it.id) < 0.9 }
            }
        }
    }
    fun isDone(g: Game): Boolean = check(g).all { it.second }

    private class Table(val exercise: Exercise) {
        var s = com.warfarellen.netops.arena.game.scheme.Scheme()
        val homes = mutableMapOf<Int, Pair<Int, Double>>()
        val deals = mutableListOf<Deal>()
        var raids = emptyList<Raid>()
        val ids = Ids(1)
        fun part(d: Int, p: Part) = s.part(d, p)!!.id
        fun ports(x: Int) = if (s.device(x) != null) part(x, Part.PORTS) else x

        /** A device with its usual scheme without the [less] blocks, or an empty one. */
        fun device(m: Model, x: Int, y: Int, isEmpty: Boolean = false, less: List<Part> = emptyList()): Int {
            val id = ids.next(); ids.next()
            s = Drawing.device(s, id, m, x.toFloat(), y.toFloat())
            if (!isEmpty) s = Drawing.apply(s, id, Drawing.usual(m), ids)
            less.forEach { p -> val before = s.lines.filter { it.to.block == part(id, p) }; val after = s.lines.firstOrNull { it.from.block == part(id, p) && it.from.socket == "out" }?.to; s = Drawing.remove(s, part(id, p)).scheme; if (after != null && p == Part.NAT) before.forEach { s = Drawing.join(s, ids.next(), it.from, after).scheme } }
            return id
        }
        fun put(d: Int, p: Part) { val id = ids.next(); s = Drawing.add(s, id, p, d, Tech.entries.toSet()).scheme; s = Drawing.insert(s, id, ids) ?: s }
        fun set(d: Int, p: Part, f: (Setup) -> Setup) { s = Drawing.set(s, part(d, p), f(s.part(d, p)!!.setup)) }
        fun home(people: Int, mbps: Double, x: Int, y: Int, vlan: Int = 1): Int = ids.next().also { s = Drawing.outside(s, it, Part.HOME, x.toFloat(), y.toFloat(), homes.size + 1, vlan); homes[it] = people to mbps }
        fun operator(mbps: Int, x: Int, y: Int, p: Partner = Partner.BACKBONE): Int = ids.next().also { s = Drawing.outside(s, it, Part.NEIGHBOUR, x.toFloat(), y.toFloat(), 0); deals += Deal(it, p, 0, mbps, 0) }
        fun cable(a: Int, b: Int, isFast: Boolean = false) { s = Drawing.plug(s, ids.next(), ports(a), ports(b), homes[a]?.first ?: homes[b]?.first ?: 1, isFast).also { check(it.no == null) { "$exercise ${it.no}" } }.scheme }
        fun way(d: Int, vararg via: Int) = set(d, Part.ROUTES) { it.copy(statics = via.map { v -> Static(if (s.device(v) != null) part(v, Part.ROUTES) else v) }) }
        fun cut(d: Int, p: Part, socket: String) { s = s.copy(lines = s.lines.filter { it.from != Pin(part(d, p), socket) }) }
        fun raid(kind: Threat, exit: Int) { raids = raids + Raid(kind, exit, Long.MAX_VALUE / 2) }
        fun game() = Game(City(0, emptyList(), grownAt = 0), Plant(), s, Peering(deals), Economy(money = 1e6), People(techs = Tech.entries.toSet()), time = 21 * Clock.HOUR, wall = 0, dice = Dice(0), nextId = ids.last, raids = raids, trial = Trial(exercise, homes))
    }

    fun open(e: Exercise): Game = Table(e).apply {
        when (e) {
            Exercise.SWITCH -> { val d = device(Model.SWITCH, 190, 0, isEmpty = true); val h = home(12, 30.0, 0, 20); val k = home(8, 20.0, 0, 160); val o = operator(100, 640, 40); cable(h, d); cable(k, d); cable(d, o) }
            Exercise.LEARNING -> { val d = device(Model.SWITCH, 190, 0, less = listOf(Part.COPY)); cut(d, Part.MMU, "out"); val h = home(18, 40.0, 0, 40); val o = operator(100, 640, 40); cable(h, d); cable(d, o) }
            Exercise.ROUTER -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320, isEmpty = true); val h = home(20, 50.0, 0, 40); val o = operator(100, 760, 380); cable(h, sw); cable(sw, r); cable(r, o) }
            Exercise.ADDRESSES, Exercise.FIX_NAT -> { val sw = device(Model.SWITCH48, 190, 0); val r = device(Model.ROUTER, 190, 320, less = listOf(Part.NAT)); val h = home(if (e == Exercise.FIX_NAT) 48 else 24, 90.0, 0, 40); val k = home(if (e == Exercise.FIX_NAT) 2 else 24, 60.0, 0, 160); val sw2 = device(Model.SWITCH48, 190, 660); val m = home(40, 60.0, 0, 700); val o = operator(300, 760, 380); cable(h, sw); cable(k, sw); cable(m, sw2); cable(sw, r); cable(sw2, r); cable(r, o); way(r, o) }
            Exercise.RESERVE, Exercise.FIX_RESERVE -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320); val h = home(20, 60.0, 0, 40); val a = operator(100, 760, 340); val b = operator(100, 760, 480, Partner.FAR_LINK); cable(h, sw); cable(sw, r); cable(r, a); if (e == Exercise.FIX_RESERVE) cable(r, b); way(r, a) }
            Exercise.VLAN -> { val d = device(Model.SWITCH, 190, 0); val h = home(6, 20.0, 0, 20, 10); val k = home(14, 30.0, 0, 160, 20); val o = operator(100, 640, 40); cable(h, d); cable(k, d); cable(d, o) }
            Exercise.FIX_VLAN -> { val d = device(Model.SWITCH, 190, 0); put(d, Part.VLAN); set(d, Part.VLAN) { it.copy(vlans = setOf(1, 10, 30)) }; val h = home(6, 20.0, 0, 20, 10); val k = home(4, 10.0, 0, 160, 20); val o = operator(100, 640, 40); cable(h, d); cable(k, d); cable(d, o) }
            Exercise.QUEUES, Exercise.FIX_QUEUE -> { val d = device(Model.CORE, 760, 0); val near = device(Model.SWITCH, 190, 0); val h = home(20, 1300.0, 0, 40); val o = operator(3000, 1360, 40); listOf(Part.ROUTES, Part.NAT, Part.NAT).forEach { s = Drawing.raise(s, part(d, it)) }; cable(h, near); cable(near, d); cable(d, o, true); way(d, o); if (e == Exercise.FIX_QUEUE) { val id = ids.next(); s = Drawing.add(s, id, Part.CLASSIFIER, d, Tech.entries.toSet()).scheme; s = Drawing.insert(s, id, ids) ?: s; val mmu = part(d, Part.MMU); s = Drawing.join(s, ids.next(), Pin(id, "urgent"), Pin(mmu, "normal")).scheme } }
            Exercise.LIMITER -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320); val h = home(20, 125.0, 0, 40); val o = operator(100, 760, 380); cable(h, sw); cable(sw, r); cable(r, o); way(r, o) }
            Exercise.FILTERS, Exercise.FIX_FLOOD -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320); val h = home(20, 50.0, 0, 40); val o = operator(300, 760, 380); cable(h, sw); cable(sw, r); cable(r, o); way(r, o); raid(Threat.FLOOD, o); if (e == Exercise.FILTERS) raid(Threat.SCAN, o) }
            Exercise.BUNDLE -> { val a = device(Model.SWITCH48, 190, 0); val b = device(Model.ROUTER, 190, 320); put(a, Part.CPU); val h = home(40, 1400.0, 0, 40); val o = operator(3000, 760, 380); val p = operator(3000, 760, 500, Partner.FAR_LINK); cable(h, a); cable(a, b); cable(b, o); cable(b, p); way(b, o, p); set(b, Part.ROUTES) { it.copy(isJoined = true) }; s = Drawing.raise(s, part(b, Part.NAT)); s = Drawing.raise(s, part(b, Part.NAT)); s = Drawing.raise(s, part(b, Part.ROUTES)) }
            Exercise.DYNAMIC -> { val sw = device(Model.SWITCH, 190, 0); val a = device(Model.ROUTER, 190, 320); val b = device(Model.ROUTER, 860, 0); val c = device(Model.ROUTER, 860, 420); val h = home(20, 60.0, 0, 40); val o = operator(100, 1440, 60); val p = operator(100, 1440, 480, Partner.FAR_LINK); cable(h, sw); cable(sw, a); cable(a, b); cable(a, c); cable(b, o); cable(c, p); way(b, o); way(c, p) }
            Exercise.BGP -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320); val h = home(20, 60.0, 0, 40); val o = operator(100, 760, 380); cable(h, sw); cable(sw, r); cable(r, o) }
            Exercise.FIX_BGP -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320); val h = home(20, 60.0, 0, 40); val o = operator(100, 760, 380); cable(h, sw); cable(sw, r); cable(r, o); val id = ids.next(); s = Drawing.add(s, id, Part.BGP, r, Tech.entries.toSet()).scheme; s = Drawing.insert(s, id, ids) ?: s; cut(r, Part.BGP, "routes") }
            Exercise.BALANCE -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320); val h = home(20, 170.0, 0, 40); val a = operator(100, 760, 340); val b = operator(100, 760, 480, Partner.FAR_LINK); cable(h, sw); cable(sw, r); cable(r, a); cable(r, b); way(r, a) }
            Exercise.CRYPTO -> { val a = device(Model.ROUTER, 190, 0, less = listOf(Part.NAT)); val b = device(Model.ROUTER, 860, 0); val h = home(6, 40.0, 0, 40); val o = operator(100, 1440, 60); cable(h, a); cable(a, b); cable(b, o); way(a, b); way(b, o) }
            Exercise.MIRROR -> { val d = device(Model.SWITCH, 190, 0); val h = home(18, 50.0, 0, 40); val o = operator(100, 640, 40); cable(h, d); cable(d, o); s = Drawing.outside(s, ids.next(), Part.ANALYZER, 300f, 330f, 0) }
            Exercise.CACHE -> { val d = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320); val h = home(20, 130.0, 0, 40); val o = operator(100, 760, 380); cable(h, d); cable(d, r); cable(r, o); way(r, o); s = Drawing.outside(s, ids.next(), Part.CACHE, 760f, 520f, 0) }
            Exercise.PON -> { val d = device(Model.OLT, 190, 0); val r = device(Model.ROUTER, 190, 320); homeRow(this); val o = operator(1000, 760, 380); cable(d, r); cable(r, o); way(r, o) }
            Exercise.TEN_GIG -> { val a = device(Model.CORE, 190, 0); val b = device(Model.CORE, 860, 0, less = listOf(Part.NAT)); val h = home(8, 900.0, 0, 20); val k = home(8, 900.0, 0, 160); val o = operator(3000, 1440, 60); val p = operator(3000, 1440, 200, Partner.FAR_LINK); cable(h, a); cable(k, a); cable(a, b); cable(b, o); cable(b, p); way(a, b); way(b, o, p); set(b, Part.ROUTES) { it.copy(isJoined = true) }; listOf(Part.NAT, Part.NAT, Part.ROUTES).forEach { s = Drawing.raise(s, part(a, it)) }; s = Drawing.raise(s, part(b, Part.ROUTES)) }
            Exercise.FIX_CUT -> { val d = device(Model.SWITCH, 190, 0); cut(d, Part.MMU, "out"); val h = home(10, 30.0, 0, 40); val o = operator(100, 640, 40); cable(h, d); cable(d, o) }
            Exercise.FIX_COPY -> { val d = device(Model.SWITCH, 190, 0, less = listOf(Part.COPY)); val h = home(10, 30.0, 0, 40); val o = operator(100, 640, 40); cable(h, d); cable(d, o) }
            Exercise.FIX_CPU -> { val sw = device(Model.SWITCH, 190, 0); val r = device(Model.ROUTER, 190, 320, less = listOf(Part.CPU)); val h = home(10, 30.0, 0, 40); val o = operator(100, 760, 380); cable(h, sw); cable(sw, r); cable(r, o); way(r, o) }
            Exercise.FIX_ROUTE -> { val a = device(Model.ROUTER, 190, 0, less = listOf(Part.NAT)); val b = device(Model.ROUTER, 860, 0); val h = home(6, 30.0, 0, 40); val o = operator(100, 1440, 60); cable(h, a); cable(a, b); cable(b, o); way(a, b); way(b, a) }
        }
    }.game()

    /** Two houses over glass are too many for one operator port without a splitter. */
    private fun homeRow(t: Table) { t.home(64, 150.0, 0, 20); t.home(64, 150.0, 0, 160) }

    /** One more thing that leads to the goal, drawn by the game: the last hint. Null when nothing is left to do. */
    fun solved(e: Exercise): Game {
        var g = open(e)
        fun on(t: Turn) { check(t.isDone) { "$e ${t.why}" }; g = t.game }
        fun dev(i: Int) = g.scheme.devices[i].id
        fun part(d: Int, p: Part) = g.scheme.part(d, p)!!
        fun put(i: Int, p: Part) { on(Play.addBlock(g, p, dev(i), isInserted = true)) }
        fun set(i: Int, p: Part, f: (Setup) -> Setup) { part(dev(i), p).let { b -> on(Play.set(g, b.id, f(b.setup))) } }
        fun ports(i: Int) = part(dev(i), Part.PORTS).id
        fun usual(i: Int) = on(Play.apply(g, dev(i)))
        val deals = g.peering.deals.map { it.id }
        fun bgp(i: Int, peer: Int) { put(i, Part.BGP); on(Play.join(g, Pin(part(dev(i), Part.BGP).id, "peer"), Pin(peer, "session"))) }
        when (e) {
            Exercise.SWITCH, Exercise.LEARNING, Exercise.FIX_CUT, Exercise.FIX_COPY -> usual(0)
            Exercise.ROUTER, Exercise.FIX_CPU -> usual(1)
            Exercise.ADDRESSES, Exercise.FIX_NAT -> put(1, Part.NAT)
            Exercise.RESERVE, Exercise.FIX_RESERVE -> { if (e == Exercise.RESERVE) on(Play.connect(g, ports(1), deals[1])); set(1, Part.ROUTES) { it.copy(statics = deals.map { d -> Static(d) }) } }
            Exercise.VLAN -> { put(0, Part.VLAN); set(0, Part.VLAN) { it.copy(vlans = setOf(10, 20)) } }
            Exercise.FIX_VLAN -> set(0, Part.VLAN) { it.copy(vlans = setOf(1, 10, 20)) }
            Exercise.QUEUES -> { put(0, Part.CLASSIFIER); put(0, Part.SCHEDULER) }
            Exercise.FIX_QUEUE -> { on(Play.join(g, Pin(part(dev(0), Part.CLASSIFIER).id, "urgent"), Pin(part(dev(0), Part.MMU).id, "urgent"))); put(0, Part.SCHEDULER) }
            Exercise.LIMITER -> { put(1, Part.LIMITER); set(1, Part.LIMITER) { it.copy(limit = 100) } }
            Exercise.FILTERS, Exercise.FIX_FLOOD -> { put(1, Part.ACL); set(1, Part.ACL) { it.copy(denies = setOf(Threat.FLOOD, Threat.SCAN)) } }
            Exercise.BUNDLE -> { on(Play.connect(g, ports(0), ports(1))); set(0, Part.PORTS) { it.copy(isJoined = true) }; set(1, Part.PORTS) { it.copy(isJoined = true) } }
            Exercise.DYNAMIC -> (1..3).forEach { put(it, Part.DYNAMIC) }
            Exercise.BGP -> bgp(1, deals[0])
            Exercise.FIX_BGP -> { val b = part(dev(1), Part.BGP).id; on(Play.join(g, Pin(b, "routes"), Pin(part(dev(1), Part.ROUTES).id, "routes"))); on(Play.join(g, Pin(b, "peer"), Pin(deals[0], "session"))) }
            Exercise.BALANCE -> set(1, Part.ROUTES) { it.copy(statics = deals.map { d -> Static(d) }, isJoined = true) }
            Exercise.CRYPTO -> { put(0, Part.CRYPTO); put(1, Part.CRYPTO) }
            Exercise.MIRROR -> on(Play.join(g, Pin(ports(0), "mirror"), Pin(g.scheme.blocks.first { it.part == Part.ANALYZER }.id, "copy")))
            Exercise.CACHE -> on(Play.connect(g, ports(1), g.scheme.blocks.first { it.part == Part.CACHE }.id))
            Exercise.PON -> { usual(0); g.trial!!.homes.keys.forEach { on(Play.connect(g, it, ports(0))) } }
            Exercise.TEN_GIG -> { val c = g.scheme.cables.first { c -> c.touches(ports(0)) && c.touches(ports(1)) }; on(Play.disconnect(g, c.id)); on(Play.connect(g, ports(0), ports(1), isFast = true)) }
            Exercise.FIX_ROUTE -> set(1, Part.ROUTES) { it.copy(statics = listOf(Static(deals[0]))) }
        }
        return g
    }
}

/** What would be if: an evening, growth, a break. Nothing of it changes the game. */
enum class What { EVENING, GROWTH, BREAK }
object Run {
    /** [without] is a cable or a neighbour for [What.BREAK]. */
    fun of(g: Game, w: What, without: Int? = null): Look = when (w) { What.EVENING -> Look.of(g, 21.0); What.GROWTH -> Look.of(g, 21.0, 1.5); What.BREAK -> Look.of(g, 21.0, without = setOfNotNull(without)) }
    /** The cable or the neighbour whose loss hurts most. */
    fun weakest(g: Game): Int? = (g.plant.lays.filter { it.streets.isNotEmpty() }.map { it.cable } + g.peering.deals.map { it.id }).take(24).minByOrNull { Look.of(g, 21.0, without = setOf(it)).report.quality }
}
