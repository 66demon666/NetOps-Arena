package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*

/** What a task of the stand measures before and after. */
enum class Figure { DELIVERED, VOICE, LEAK, JUNK, ADDRESSES, PEERED, ONLINE, SESSIONS }

/**
 * A task of the training stand: a small network that loses something, and one thing that heals it. [blocks] are the ones
 * the player may take, [works] those that must be in use at the end: with them the task cannot be passed another way.
 */
class Lesson(val site: Site, val blocks: List<BlockType>, val figures: List<Figure>, val answer: Scheme, val works: Set<BlockType> = blocks.toSet(), /** What is set up and where, when nothing has to be built. */ val subject: BlockType? = blocks.firstOrNull(),
    val points: Int = 8, internal val start: Scheme, /** The device where the work is, when there are two. */ internal val second: Scheme? = null, private val attackOnDevice: Int = 0) {

    /** The network of the task before anything has been done. [names] gets the numbers of the blocks. */
    fun world(names: MutableMap<String, Int> = HashMap()): World {
        val problems = mutableListOf<String>()
        var w = Orders.sandbox(site)
        val first = w.devices.single().id
        if (second != null) {
            w = Provider.addDevice(w, PLACE, Chassis.LARGE).world
            w = second.build(w, PLACE, problems, names, w.devices.last().id)
        }
        w = start.build(w, PLACE, problems, names, first)
        check(problems.isEmpty()) { problems.toString() }
        w.devices.forEach { d -> w = Layout.arrange(w, d.id) }
        if (attackOnDevice > 0) w = w.copy(events = listOf(Event(EventKind.ATTACK_DEVICE, 0, Long.MAX_VALUE, first, attackOnDevice.toDouble())))
        return w.copy(money = 1e6, earned = 1.0, seed = 5, edits = 0)
    }

    /** The device whose scheme the task is about. */
    fun device(w: World): Int = w.devices.minOf { it.id }

    fun isDone(w: World, r: Report): Boolean = Orders.check(w, r, PLACE, site).values.all { it } && works.all { t -> w.blocks.any { it.type == t && ((r.load[it.id] ?: 0.0) > 0 || t == BGP || t == CPU) && w.wires.any { x -> x.b.block == it.id || it.type.isBoard } } }

    fun solved(problems: MutableList<String> = mutableListOf()): World { val names = HashMap<String, Int>(); return world(names).let { answer.build(it, PLACE, problems, names, device(it)) } }

    /** Where packets die: the biggest loss of useful traffic. */
    fun trouble(r: Report): FlowResult? = r.flows.filter { it.flow.traffic !in setOf(Traffic.NOISE, Traffic.JUNK, Traffic.ATTACK) && it.losses.isNotEmpty() }.maxByOrNull { f -> f.losses.first().share * f.rate }

    fun measure(w: World, r: Report): Map<Figure, Double> = figures.associateWith { f ->
        val good = r.flows.filter { it.flow.traffic !in setOf(Traffic.NOISE, Traffic.JUNK, Traffic.ATTACK, Traffic.FOREIGN) }
        when (f) {
            Figure.DELIVERED -> 100 * good.sumOf { it.rate * it.share * portion(r, it) } / good.sumOf { it.rate }.coerceAtLeast(0.001)
            Figure.VOICE -> 100 * (good.filter { it.flow.traffic == Traffic.VOICE }.minOfOrNull { it.share } ?: 0.0)
            Figure.LEAK -> r.leaks.values.sum()
            Figure.JUNK -> r.flows.filter { it.flow.traffic == Traffic.JUNK || it.flow.traffic == Traffic.ATTACK }.sumOf { it.rate * it.share }
            Figure.ADDRESSES -> r.publicHosts
            Figure.PEERED -> 100 * Orders.offTransit(w, good)
            Figure.ONLINE -> r.lines.values.sumOf { it.served }
            Figure.SESSIONS -> Orders.sessions(w, PLACE, r).size.toDouble()
        }
    }

    /** People without a port get nothing, though no flow shows it. */
    private fun portion(r: Report, f: FlowResult): Double = r.lines[f.flow.from ?: f.flow.to]?.let { if (it.wanted <= 0) 1.0 else it.served / it.wanted } ?: 1.0

    companion object { const val PLACE = 1 }
}

object Stand {
    private val cables = listOf("p.a1 > clients.line", "p.u1 > internet.line")
    private val core = linkedMapOf("p" to PORTS, "m" to MAC, "c" to COPY)
    private val inside = listOf("p.rx > m.in", "m.found > p.tx", "m.unknown > c.in", "c.all > p.tx")
    private val switch = Scheme(core, cables + inside)
    private val served = mapOf(Goal.SERVED to 95)
    private val routing = linkedMapOf("p" to PORTS, "n" to NAT, "r" to ROUTES, "a" to ARP, "w" to REWRITE, "c" to COPY)
    private val router = Scheme(routing, cables + listOf("p.rx > n.outside", "n.toInside > r.in", "r.route > n.inside", "n.toOutside > a.in", "a.known > w.in", "a.unknown > c.in", "c.all > p.tx", "w.ready > p.tx"))
    private val border = Scheme(linkedMapOf("p" to PORTS, "r" to ROUTES, "a" to ARP, "w" to REWRITE, "c" to COPY),
        listOf("p.a1 > clients.line", "p.u1 > internet.line", "p.u2 > internet2.line", "p.rx > r.in", "r.route > a.in", "a.known > w.in", "a.unknown > c.in", "c.all > p.tx", "w.ready > p.tx"))

    private fun flats(n: Int) = SiteGroup(Segment.FLATS, n)
    private fun office(n: Int) = SiteGroup(Segment.OFFICE, n)
    private fun site(vararg groups: SiteGroup, exit: Int = 3, goals: Map<Goal, Int> = served, uplinks: List<Peer?> = listOf(null), building: Building = Building.HOUSE, attack: Int = 0) = Site(groups.toList(), exit, 30, 1, goals, attack, uplinks, building = building)

    /** In the order they are meant to be taken; the number of a task is its place here and the number of its texts. */
    val lessons: List<Lesson> = listOf(
        // 0: light in the first windows.
        Lesson(site(flats(12)), listOf(PORTS), listOf(Figure.ONLINE, Figure.DELIVERED), start = Scheme(mapOf("c" to COPY), emptyList()),
            answer = Scheme(mapOf("p" to PORTS), cables + listOf("p.rx > c.in", "c.all > p.tx"))),
        // 1: everybody hears everybody.
        Lesson(site(flats(12)), listOf(COPY), listOf(Figure.DELIVERED), start = Scheme(mapOf("p" to PORTS), cables), answer = Scheme(mapOf("c" to COPY), listOf("p.rx > c.in", "c.all > p.tx"))),
        // 2: who is behind which port.
        Lesson(site(flats(48), exit = 4, goals = served), listOf(MAC), listOf(Figure.DELIVERED),
            start = Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS, "c" to COPY), cables + listOf("p2.a1 > clients.line", "p.rx > c.in", "p2.rx > c.in", "c.all > p.tx")),
            answer = Scheme(mapOf("m" to MAC), listOf("p.rx > m.in", "p2.rx > m.in", "m.found > p.tx", "m.unknown > c.in"))),
        // 3: neighbours do not see each other.
        Lesson(site(flats(10), flats(10), goals = mapOf(Goal.SERVED to 90, Goal.PRIVATE to 1)), listOf(VLAN), listOf(Figure.LEAK),
            start = Scheme(linkedMapOf("p" to PORTS, "c" to COPY), cables + listOf("p.a13 > clients2.line", "p.rx > c.in", "c.all > p.tx")),
            answer = Scheme(mapOf("v" to VLAN), listOf("p.rx > v.in", "v.own > c.in"), mapOf("v" to Setup(vlans = mapOf("p.a1" to 10, "p.a13" to 20))))),
        // 4: the evening splash.
        Lesson(site(SiteGroup(Segment.SERVERS, 20), exit = 1, goals = mapOf(Goal.SERVED to 97), building = Building.OFFICE), listOf(MMU), listOf(Figure.DELIVERED), start = switch, answer = Scheme(mapOf("b" to MMU), listOf("m.found > b.in", "b.out > p.tx"))),
        // 5: a call and a film.
        Lesson(site(flats(70), exit = 1, goals = mapOf(Goal.VOICE_DELAY to 30)), listOf(CLASSIFIER, SCHEDULER), listOf(Figure.VOICE), points = 12,
            start = Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS, "p3" to PORTS, "m" to MAC, "c" to COPY), cables + listOf("p2.a1 > clients.line", "p3.a1 > clients.line") + inside + listOf("p2.rx > m.in", "p3.rx > m.in")),
            answer = Scheme(linkedMapOf("k" to CLASSIFIER, "s" to SCHEDULER), listOf("p.rx > k.in", "p2.rx > k.in", "p3.rx > k.in", "k.urgent > s.urgent", "k.important > s.important", "k.normal > s.normal", "s.out > m.in"), mapOf("s" to Setup(shape = 70)))),
        // 6: one cable is not enough.
        Lesson(site(flats(70), exit = 5, goals = mapOf(Goal.SERVED to 97)), listOf(LACP), listOf(Figure.DELIVERED), points = 12,
            start = Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS, "p3" to PORTS, "m" to MAC, "c" to COPY), listOf("p.a1 > clients.line", "p2.a1 > clients.line", "p3.a1 > clients.line", "p3.a24 > q.a1") + inside + listOf("p2.rx > m.in", "p3.rx > m.in")),
            second = Scheme(linkedMapOf("q" to PORTS48, "qm" to MAC, "ql" to LACP, "qc" to COPY), listOf("q.u1 > internet.line", "q.rx > qm.in", "qm.found > ql.in", "ql.out > q.tx", "qm.unknown > qc.in", "qc.all > q.tx")),
            answer = Scheme(mapOf("l" to LACP), listOf("m.found > l.in", "l.out > p.tx", "p3.a23 > q.a2"))),
        // 7: beyond the house.
        Lesson(site(office(16), goals = mapOf(Goal.SERVED to 95), building = Building.OFFICE), listOf(ARP, REWRITE), listOf(Figure.DELIVERED), points = 12,
            start = Scheme(linkedMapOf("p" to PORTS, "n" to NAT, "r" to ROUTES, "c" to COPY), cables + listOf("p.rx > n.outside", "n.toInside > r.in", "r.route > n.inside", "n.toOutside > p.tx", "c.all > p.tx")),
            answer = Scheme(linkedMapOf("a" to ARP, "w" to REWRITE), listOf("n.toOutside > a.in", "a.known > w.in", "a.unknown > c.in", "w.ready > p.tx"))),
        // 8: one address for all.
        Lesson(site(office(16), goals = mapOf(Goal.SERVED to 95, Goal.ONE_ADDRESS to 1), building = Building.OFFICE), listOf(NAT), listOf(Figure.DELIVERED, Figure.ADDRESSES), points = 12,
            start = Scheme(routing - "n", cables + listOf("p.rx > r.in", "r.route > a.in", "a.known > w.in", "a.unknown > c.in", "c.all > p.tx", "w.ready > p.tx")),
            answer = Scheme(mapOf("n" to NAT), listOf("p.rx > n.outside", "n.toInside > r.in", "r.route > n.inside", "n.toOutside > a.in"))),
        // 9: traffic nobody asked for.
        Lesson(site(flats(20), goals = mapOf(Goal.SERVED to 95, Goal.JUNK_BLOCKED to 1), building = Building.CLUB), listOf(ACL), listOf(Figure.JUNK, Figure.DELIVERED), start = switch,
            answer = Scheme(mapOf("l" to ACL), listOf("p.rx > l.in", "l.permit > m.in"), mapOf("l" to Setup(rules = listOf(Rule(Rule.Match.PORT_445, false), Rule(Rule.Match.ANY, true)))))),
        // 10: the processor has choked.
        Lesson(site(flats(20), goals = mapOf(Goal.SERVED to 90, Goal.SESSIONS to 2), uplinks = listOf(Peer.METRO, Peer.LONGHAUL), building = Building.CLINIC), listOf(COPP), listOf(Figure.SESSIONS, Figure.DELIVERED), points = 12, attackOnDevice = 60,
            start = Scheme(border.blocks + mapOf("u" to CPU, "b" to BGP), border.wires + listOf("r.self > u.in", "u.sessions > b.in")),
            answer = Scheme(mapOf("o" to COPP), listOf("r.self > o.in", "o.out > u.in"), mapOf("o" to Setup(limit = 10)))),
        // 11: two operators.
        Lesson(site(flats(20), goals = mapOf(Goal.SERVED to 92, Goal.SESSIONS to 2), uplinks = listOf(Peer.METRO, Peer.LONGHAUL), building = Building.CLINIC), listOf(CPU, BGP), listOf(Figure.SESSIONS), points = 12, start = border,
            answer = Scheme(linkedMapOf("u" to CPU, "b" to BGP), listOf("r.self > u.in", "u.sessions > b.in"))),
        // 12: films past the operator.
        Lesson(site(flats(20), goals = mapOf(Goal.SERVED to 92, Goal.PEERED to 90), uplinks = listOf(Peer.METRO, Peer.EXCHANGE), building = Building.SCHOOL), emptyList(), listOf(Figure.PEERED), subject = BGP, points = 12,
            start = Scheme(border.blocks + mapOf("u" to CPU, "b" to BGP), border.wires + listOf("r.self > u.in", "u.sessions > b.in"), sessions = mapOf("b" to mapOf("internet2" to Session(50, Session.Announce.NOTHING)))),
            answer = Scheme(emptyMap(), emptyList(), sessions = mapOf("b" to mapOf("internet2" to Session(200, Session.Announce.OWN))))),
        // 13: 32 flats on one port.
        Lesson(site(flats(64), exit = 4), listOf(PON), listOf(Figure.ONLINE, Figure.DELIVERED), points = 12, start = switch,
            answer = Scheme(mapOf("o" to PON), listOf("o.a1 > clients.line")))
    )

    /** The task that teaches the block. */
    fun about(type: BlockType): Int? = lessons.indexOfFirst { type in it.blocks || it.subject == type }.takeIf { it >= 0 }

    /** Task that a new piece of knowledge opens. */
    fun about(r: Research): Int? = BlockType.entries.filter { it.research == r }.firstNotNullOfOrNull { about(it) } ?: if (r == Research.EXCHANGE) 12 else null

    /** The task that shows this loss and its cure. */
    fun about(reason: Reason): Int? = when (reason) {
        Reason.NO_FREE_PORT, Reason.NO_CABLE -> 0
        Reason.NO_WIRE -> 1
        Reason.UNKNOWN_MAC, Reason.NO_PORT -> 2
        Reason.WRONG_VLAN, Reason.TAGGED, Reason.FOREIGN_VLAN -> 3
        Reason.OVERLOAD, Reason.QUEUE_LIMIT -> 4
        Reason.OVERFLOW, Reason.EARLY_DROP -> 5
        Reason.PORT_BUSY, Reason.LINE_BUSY -> 6
        Reason.WRONG_MAC, Reason.NO_ARP, Reason.NO_ROUTE -> 7
        Reason.PRIVATE_SOURCE, Reason.NOT_ROUTED, Reason.NO_ENTRY, Reason.TABLE_FULL -> 8
        Reason.DENIED -> 9
        Reason.OVER_LIMIT, Reason.TO_DEVICE -> 10
        Reason.NO_SESSION, Reason.OUTAGE, Reason.SESSION_CLOSED, Reason.NO_EXIT -> 11
        Reason.NO_RETURN, Reason.HIJACKED -> 12
        else -> null
    }

    /** Blocks that usually heal a loss. */
    fun cure(reason: Reason): List<BlockType> = when (reason) {
        Reason.NO_FREE_PORT -> listOf(PORTS, PORTS48, PON)
        Reason.UNKNOWN_MAC, Reason.NO_ARP -> listOf(COPY)
        Reason.NO_PORT -> listOf(MAC, COPY)
        Reason.OVERLOAD -> listOf(MAC, MMU)
        Reason.PORT_BUSY -> listOf(LACP, AGGREGATION)
        Reason.LINE_BUSY -> listOf(CACHE, SCHEDULER)
        Reason.QUEUE_LIMIT, Reason.OVERFLOW -> listOf(MMU, CLASSIFIER, SCHEDULER)
        Reason.WRONG_VLAN, Reason.TAGGED, Reason.FOREIGN_VLAN -> listOf(VLAN)
        Reason.WRONG_MAC -> listOf(ARP, REWRITE)
        Reason.NO_ROUTE -> listOf(ROUTES)
        Reason.PRIVATE_SOURCE, Reason.NOT_ROUTED, Reason.NO_ENTRY -> listOf(NAT)
        Reason.DENIED -> listOf(ACL)
        Reason.TO_DEVICE -> listOf(CPU, COPP)
        Reason.NO_SESSION, Reason.OUTAGE, Reason.NO_RETURN, Reason.HIJACKED -> listOf(BGP)
        else -> emptyList()
    }
}
