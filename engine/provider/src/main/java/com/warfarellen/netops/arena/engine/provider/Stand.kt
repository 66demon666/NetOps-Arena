package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*

/** What a task of the stand measures. Percents, Mbit/s, milliseconds or pieces. */
enum class Figure { DELIVERED, VOICE, VOICE_WAIT, LEAK, ATTACK, ADDRESSES, PEERED, ONLINE, SESSIONS, PROCESSOR,
    /** Percent of the cords that hang in a tangle, and degrees in the hottest device. */ TANGLE, DEGREES,
    /** Percent of the traffic that arrives while the input A is dead, and while the worst street is torn. */ DARK, TORN,
    /** Percent of the lines of a building that motors spoil. */ SPOILED,
    /** Torn streets. */ CUTS }

/** Where a task happens. */
enum class Level { DEVICE, RACK, BUILDING, CITY, COMPANY }

/** The figure has to become at least [value], or at most when [isMost]. */
data class Target(val figure: Figure, val value: Double, val isMost: Boolean = false) {
    fun isMet(v: Double): Boolean = if (isMost) v <= value + 1e-6 else v >= value - 1e-6
}

/**
 * A task of the training stand: a small network that loses something. It is done when all figures reach their targets, no
 * matter how. [answer] is one way to do it, [subject] the block it is about and [stage] the step of the device to look at.
 */
class Lesson(val site: Site, val subject: BlockType, val targets: List<Target>, val answer: Scheme, val stage: Stage = Stage.of(subject)!!, val points: Int = 8, internal val start: Scheme,
    /** The neighbour device, when there are two. */ internal val second: Scheme? = null, private val attackOnDevice: Int = 0, /** This network has an accident all the time. */ private val outage: Peer? = null, /** The device cannot even copy yet. */ private val isBare: Boolean = false,
    val level: Level = Level.DEVICE, /** The network of a task that is not about one device, and what heals it. */ private val scene: (() -> World)? = null, private val cure: ((World) -> World)? = null) {

    /** Blocks the player has to build. */
    val blocks: List<BlockType> get() = if (scene != null) emptyList() else answer.blocks.filter { (name, type) -> start.blocks[name] != type && type != MMU }.values.distinct()

    /** The network of the task before anything has been done. [names] gets the numbers of the blocks. */
    fun world(names: MutableMap<String, Int> = HashMap()): World {
        scene?.let { return Provider.weather(it().copy(money = 1e6, earned = 1.0, seed = 5, edits = 0)) }
        val problems = mutableListOf<String>()
        var w = Orders.sandbox(site)
        val first = w.devices.single().id
        if (second != null) {
            w = Provider.addDevice(w, PLACE, Chassis.LARGE, isEmpty = true).world
            val own = HashMap<String, Int>()
            w = second.build(w, PLACE, problems, own, w.devices.last().id)
            names += own - "mmu" - "copy"
        }
        w = start.build(w, PLACE, problems, names, first)
        check(problems.isEmpty()) { problems.toString() }
        if (isBare) w = Pipeline.wire(w.copy(blocks = w.blocks.filter { it.type != COPY }), first).also { names -= "copy" }
        if (attackOnDevice > 0) w = w.copy(events = w.events + Event(EventKind.ATTACK_DEVICE, 0, Long.MAX_VALUE, first, attackOnDevice.toDouble()))
        if (outage != null) w = w.copy(events = w.events + Event(EventKind.OUTAGE, 0, Long.MAX_VALUE, outage.ordinal))
        return w.copy(money = 1e6, earned = 1.0, seed = 5, edits = 0)
    }

    /** The device the task is about. */
    fun device(w: World): Int = w.devices.minOf { it.id }

    /** Nothing essential is missing, so the figures already mean something. */
    fun isComplete(w: World): Boolean = scene != null || w.devices.all { Pipeline.gaps(w, it.id).isEmpty() }

    fun isDone(w: World, r: Report): Boolean = measure(w, r).let { m -> targets.all { it.isMet(m.getValue(it.figure)) } }

    fun solved(problems: MutableList<String> = mutableListOf()): World { val names = HashMap<String, Int>(); cure?.let { c -> return c(world()).let { w -> var n = w; repeat(40) { n = Provider.weather(Staff.drill(n)) }; n } }; return world(names).let { answer.build(it, PLACE, problems, names, device(it)) } }

    /** Where packets die: the biggest loss of useful traffic. */
    fun trouble(r: Report): FlowResult? = r.flows.filter { it.flow.traffic !in USELESS && it.losses.isNotEmpty() }.maxByOrNull { f -> f.losses.first().share * f.rate }

    fun measure(w: World, r: Report): Map<Figure, Double> = targets.associate { it.figure to figure(it.figure, w, r) }

    private fun figure(f: Figure, w: World, r: Report): Double {
        val good = r.flows.filter { it.flow.traffic !in USELESS }
        val calls = good.filter { it.flow.traffic == Traffic.VOICE }
        return when (f) {
            Figure.DELIVERED -> 100 * good.sumOf { it.rate * it.share * portion(r, it) } / good.sumOf { it.rate }.coerceAtLeast(0.001)
            Figure.VOICE -> 100 * (calls.minOfOrNull { it.share } ?: 0.0)
            Figure.VOICE_WAIT -> calls.maxOfOrNull { if (it.share > 0) it.delay else 999.0 } ?: 999.0
            Figure.LEAK -> r.leaks.values.sum()
            Figure.ATTACK -> r.flows.filter { it.flow.traffic == Traffic.ATTACK }.sumOf { it.rate * it.share }
            Figure.ADDRESSES -> r.publicHosts
            Figure.PEERED -> 100 * Orders.offTransit(w, good)
            Figure.ONLINE -> r.lines.values.sumOf { it.served }
            Figure.SESSIONS -> Orders.sessions(w, PLACE, r).size.toDouble()
            Figure.TANGLE -> 100 * (w.places.maxOfOrNull { Cords.mess(w, it.id) } ?: 0.0)
            Figure.DEGREES -> w.places.flatMap { Heat.of(w, it.id).values }.maxOrNull() ?: 0.0
            Figure.DARK -> share(w.copy(events = w.places.map { Event(EventKind.POWER, w.time - 9000, w.time + 9000, it.id, 0.0) }))
            Figure.TORN -> w.wires.filter { it.link == Link.FIBRE && Streets.isCity(w, it) }.flatMap { x -> Streets.streets(x.path).map { it to x.isPole } }.distinct().minOfOrNull { (s, isPole) -> share(w.copy(cuts = w.cuts + Cut(s, isPole, 0))) } ?: 0.0
            Figure.SPOILED -> 100 * (w.places.maxOfOrNull { Floor.loss(it) } ?: 0.0)
            Figure.CUTS -> w.cuts.size.toDouble()
            Figure.PROCESSOR -> 100 * (w.blocks.filter { it.type == BlockType.CPU }.maxOfOrNull { r.use(it) } ?: 0.0)
        }
    }

    /** Useful traffic that arrives in another weather. */
    private fun share(w: World): Double = Engine(Provider.weather(w)).run().flows.filter { it.flow.traffic !in USELESS }.let { l -> 100 * l.sumOf { it.rate * it.share } / l.sumOf { it.rate }.coerceAtLeast(0.001) }

    /** People without a port get nothing, though no flow shows it. */
    private fun portion(r: Report, f: FlowResult): Double = r.lines[f.flow.from ?: f.flow.to]?.let { if (it.wanted <= 0) 1.0 else it.served / it.wanted } ?: 1.0

    companion object {
        const val PLACE = 1
        private val USELESS = setOf(Traffic.NOISE, Traffic.JUNK, Traffic.ATTACK, Traffic.FOREIGN)
    }
}

object Stand {
    private val cables = listOf("p.a1 > clients.line", "p.u1 > internet.line")
    private val switch = Scheme(linkedMapOf("p" to PORTS, "m" to MAC), cables)
    private val routing = linkedMapOf("p" to PORTS, "r" to ROUTES, "n" to NAT, "a" to ARP, "w" to REWRITE)
    private val border = Scheme(linkedMapOf("p" to PORTS, "r" to ROUTES, "a" to ARP, "w" to REWRITE, "u" to BlockType.CPU, "b" to BGP), listOf("p.a1 > clients.line", "p.u1 > internet.line", "p.u2 > internet2.line"))
    private val building = linkedMapOf("p" to PORTS, "p2" to PORTS, "p3" to PORTS, "m" to MAC)
    private val homes = listOf("p.a1 > clients.line", "p2.a1 > clients.line", "p3.a1 > clients.line")

    private fun flats(n: Int) = SiteGroup(Segment.FLATS, n)
    private fun office(n: Int) = SiteGroup(Segment.OFFICE, n)
    private fun servers(n: Int) = SiteGroup(Segment.SERVERS, n)
    private fun site(vararg groups: SiteGroup, exit: Int = 3, uplinks: List<Peer?> = listOf(null), building: Building = Building.HOUSE, attack: Int = 0) = Site(groups.toList(), exit, 30, 1, emptyMap(), attack, uplinks, building = building)
    private fun least(f: Figure, v: Int) = Target(f, v.toDouble())
    private fun most(f: Figure, v: Double) = Target(f, v, isMost = true)
    private val delivered = least(Figure.DELIVERED, 95)

    /** In the order they are meant to be taken; the number of a task is its place here and the number of its texts. */
    val lessons: List<Lesson> = listOf(
        // 0: light in the first windows.
        Lesson(site(flats(12)), PORTS, listOf(least(Figure.ONLINE, 12), delivered), Scheme(mapOf("p" to PORTS), cables), start = Scheme(emptyMap(), emptyList())),
        // 1: a frame for everybody.
        Lesson(site(flats(12)), COPY, listOf(delivered), Scheme(mapOf("c" to COPY), emptyList()), start = Scheme(mapOf("p" to PORTS), cables), isBare = true),
        // 2: who is behind which port.
        Lesson(site(flats(48), exit = 4), MAC, listOf(delivered), Scheme(mapOf("m" to MAC), emptyList()), start = Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS), cables + "p2.a1 > clients.line")),
        // 3: neighbours do not see each other.
        Lesson(site(flats(10), flats(10)), VLAN, listOf(most(Figure.LEAK, 0.05), delivered), Scheme(mapOf("v" to VLAN), emptyList(), mapOf("v" to Setup(vlans = mapOf("p.a1" to 10, "p.a13" to 20)))),
            start = switch.copy(cables = cables + "p.a13 > clients2.line")),
        // 4: a queue that is always full needs a faster port, not memory.
        Lesson(site(flats(70), exit = 5), MMU, listOf(delivered), Scheme(emptyMap(), listOf("p.u1 > q.a1")), start = Scheme(building, homes + "p3.a24 > q.a1"),
            second = Scheme(linkedMapOf("q" to PORTS48, "qm" to MAC), listOf("q.u1 > internet.line"))),
        // 5: a burst that does not fit: the memory is there, but the port may not take it.
        Lesson(site(servers(23), exit = 1, building = Building.OFFICE), MMU, listOf(least(Figure.DELIVERED, 98)), Scheme(mapOf("mmu" to MMU), emptyList(), mapOf("mmu" to Setup(alpha = 1.0))),
            start = switch.copy(setups = mapOf("mmu" to Setup(reserve = 2, alpha = 0.02)))),
        // 6: a call waits behind files.
        Lesson(site(flats(20), servers(24), exit = 1), SCHEDULER, listOf(least(Figure.VOICE, 99), most(Figure.VOICE_WAIT, 10.0), least(Figure.DELIVERED, 90)), Scheme(linkedMapOf("k" to CLASSIFIER, "s" to SCHEDULER), emptyList()), points = 12,
            start = Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS, "m" to MAC), cables + "p2.a1 > clients2.line")),
        // 7: drop a little in time.
        Lesson(site(flats(20), servers(24), exit = 1), WRED, listOf(least(Figure.VOICE, 99), most(Figure.VOICE_WAIT, 40.0), least(Figure.DELIVERED, 85)), Scheme(linkedMapOf("e" to WRED), emptyList()), points = 12,
            start = Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS, "m" to MAC), cables + "p2.a1 > clients2.line")),
        // 8: one cable is not enough and there is no faster port.
        Lesson(site(flats(70), exit = 5, uplinks = listOf(null, null, null, null)), LACP, listOf(delivered), Scheme(mapOf("l" to LACP), listOf("p3.a23 > q.a2")), points = 12, start = Scheme(building, homes + "p3.a24 > q.a1"),
            second = Scheme(linkedMapOf("q" to PORTS, "qm" to MAC, "ql" to LACP), listOf("q.u1 > internet.line", "q.u2 > internet2.line", "q.u3 > internet3.line", "q.u4 > internet4.line"))),
        // 9: beyond the house.
        Lesson(site(office(16), building = Building.OFFICE), ARP, listOf(delivered), Scheme(linkedMapOf("a" to ARP, "w" to REWRITE), emptyList()), points = 12, start = Scheme(routing - "a" - "w", cables)),
        // 10: one address for all.
        Lesson(site(office(16), building = Building.OFFICE), NAT, listOf(delivered, most(Figure.ADDRESSES, 1.0)), Scheme(mapOf("n" to NAT), emptyList()), points = 12, start = Scheme(routing - "n", cables)),
        // 11: packets nobody asked for.
        Lesson(site(flats(20), attack = 80, building = Building.CLUB), ACL, listOf(most(Figure.ATTACK, 1.0), delivered), Scheme(mapOf("l" to ACL), emptyList(), mapOf("l" to Setup(rules = listOf(Rule(Rule.Match.PORT_23, false), Rule(Rule.Match.ANY, true))))), start = switch),
        // 12: the operator is silent, the second one has a cable but no session.
        Lesson(site(flats(20), uplinks = listOf(Peer.METRO, Peer.LONGHAUL), building = Building.CLINIC), BGP, listOf(delivered), Scheme(mapOf("b" to BGP), emptyList()), points = 12, outage = Peer.METRO,
            start = border.copy(sessions = mapOf("b" to mapOf("internet2" to null)))),
        // 13: films past the operator.
        Lesson(site(flats(20), uplinks = listOf(Peer.METRO, Peer.EXCHANGE), building = Building.SCHOOL), BGP, listOf(least(Figure.PEERED, 90), delivered), Scheme(mapOf("b" to BGP), emptyList(), sessions = mapOf("b" to mapOf("internet2" to Session(200, Session.Announce.OWN)))), points = 12,
            start = border.copy(sessions = mapOf("b" to mapOf("internet2" to Session(50, Session.Announce.NOTHING))))),
        // 14: the processor has choked.
        Lesson(site(flats(20), uplinks = listOf(Peer.METRO, Peer.LONGHAUL), building = Building.CLINIC), COPP, listOf(least(Figure.SESSIONS, 2), most(Figure.PROCESSOR, 60.0), delivered), Scheme(mapOf("o" to COPP), emptyList()), points = 12, start = border, attackOnDevice = 60),
        // 15: 32 flats on one port.
        Lesson(site(flats(64), exit = 4), PON, listOf(least(Figure.ONLINE, 64), delivered), Scheme(mapOf("o" to PON), listOf("o.a1 > clients.line")), points = 12, start = switch),
        // 16: thirty cords and no organizer.
        level(Level.RACK, listOf(most(Figure.TANGLE, 0.0), delivered), { Scenes.house(devices = 1) }, { w -> w.devices.single().let { d -> Provider.addGear(w, d.place, GearKind.ORGANIZER, d.unit + 1).world } }),
        // 17: three devices in a small cabinet, one above another.
        level(Level.RACK, listOf(most(Figure.DEGREES, 55.0), delivered), { Scenes.hot() }, { w -> Provider.addGear(w, w.places.single().id, GearKind.FAN).world }),
        // 18: one input for everything.
        level(Level.RACK, listOf(least(Figure.DARK, 95), delivered), { Scenes.house(devices = 2) }, { w -> w.devices.fold(Provider.addInput(w, w.places.single().id).world) { n, d -> Provider.addSupply(n, d.id).world } }),
        // 19: a hall without trays.
        level(Level.BUILDING, listOf(least(Figure.ONLINE, 36)), { Scenes.factory() }, { w -> val p = w.places.first().id; listOf(5, 6).fold(Provider.tray(w, p, (6..11).map { Floor.cell(4, it) } + Floor.cell(3, 9)).world) { n, o -> Provider.run(n, p, o, RunKind.COPPER).world } }),
        // 20: copper beside a furnace.
        level(Level.BUILDING, listOf(most(Figure.SPOILED, 0.0), least(Figure.ONLINE, 28)), { Scenes.furnace() }, { w -> val p = w.places.first().id; Provider.run(Provider.cutRun(w, p, 9).world, p, 9, RunKind.SHIELDED).world }),
        // 21: too far for copper: one more cabinet.
        level(Level.BUILDING, listOf(least(Figure.ONLINE, 36), delivered), { Scenes.far() }, { w -> Scenes.closet(w) }, 15),
        // 22: a house without a cable.
        level(Level.CITY, listOf(delivered), { Scenes.city(0) }, { w -> Scenes.lay(w, false) }, 12),
        // 23: both cables in one duct.
        level(Level.CITY, listOf(least(Figure.TORN, 95), delivered), { Scenes.city(2) }, { w -> val x = w.wires.last { it.link == Link.FIBRE }; Scenes.lay(Provider.cut(w, x.id).world, true) }, 15),
        // 24: films past the operator, through the meet-me room.
        level(Level.CITY, listOf(least(Figure.PEERED, 90), delivered), { Scenes.centre() }, { w -> Scenes.peer(w) }, 15),
        // 25: three torn streets and one pair of hands.
        level(Level.COMPANY, listOf(most(Figure.CUTS, 0.0), delivered), { Scenes.storm() }, { w -> Staff.hire(w, w.company.applicants.first { it.role == Role.ENGINEER }.id).world.let { n -> Staff.assign(n, n.company.jobs.first { it.target == Scenes.mainStreet(n) }.id, n.company.staff.last().id) } }, 12)
    )

    private fun level(level: Level, targets: List<Target>, scene: () -> World, cure: (World) -> World, points: Int = 10) =
        Lesson(site(flats(1)), PORTS, targets, Scheme(emptyMap(), emptyList()), points = points, start = Scheme(emptyMap(), emptyList()), level = level, scene = scene, cure = cure)

    /** The task that teaches the block. */
    fun about(type: BlockType): Int? = lessons.indexOfFirst { it.subject == type || type in it.blocks }.takeIf { it >= 0 } ?: when (type) { CLASSIFIER -> 6; ROUTES -> 9; BlockType.CPU -> 14; PORTS48 -> 0; else -> null }

    /** Task that a new piece of knowledge opens. */
    fun about(r: Research): Int? = BlockType.entries.filter { it.research == r }.firstNotNullOfOrNull { about(it) } ?: if (r == Research.EXCHANGE) 13 else null

    /** The task that shows this loss and its cure. */
    fun about(reason: Reason): Int? = when (reason) {
        Reason.NO_FREE_PORT, Reason.NO_CABLE -> 0
        Reason.NO_WIRE, Reason.NO_PORT -> 1
        Reason.UNKNOWN_MAC, Reason.OVERLOAD -> 2
        Reason.WRONG_VLAN, Reason.TAGGED, Reason.FOREIGN_VLAN -> 3
        Reason.PORT_BUSY -> 4
        Reason.QUEUE_LIMIT -> 5
        Reason.OVERFLOW, Reason.LINE_BUSY -> 6
        Reason.EARLY_DROP -> 7
        Reason.WRONG_MAC, Reason.NO_ARP, Reason.NO_ROUTE -> 9
        Reason.PRIVATE_SOURCE, Reason.NOT_ROUTED, Reason.NO_ENTRY, Reason.TABLE_FULL -> 10
        Reason.DENIED -> 11
        Reason.NO_SESSION, Reason.OUTAGE, Reason.SESSION_CLOSED, Reason.NO_EXIT -> 12
        Reason.NO_RETURN, Reason.HIJACKED -> 13
        Reason.OVER_LIMIT, Reason.TO_DEVICE -> 14
        Reason.NO_POWER -> 18
        Reason.LINE_DOWN -> 23
        else -> null
    }

    /** Blocks that usually heal a loss. */
    fun cure(reason: Reason): List<BlockType> = when (reason) {
        Reason.NO_FREE_PORT -> listOf(PORTS, PORTS48, PON)
        Reason.UNKNOWN_MAC, Reason.NO_ARP -> listOf(COPY)
        Reason.NO_PORT -> listOf(MAC, COPY)
        Reason.OVERLOAD -> listOf(MAC)
        Reason.PORT_BUSY -> listOf(MAC, LACP, AGGREGATION, SCHEDULER)
        Reason.LINE_BUSY -> listOf(SCHEDULER, CACHE)
        Reason.QUEUE_LIMIT, Reason.OVERFLOW, Reason.EARLY_DROP -> listOf(MMU, WRED, SCHEDULER)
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
