package com.warfarellen.netops.arena.engine.provider

/** What an order asks for. The goals of the own network come first, then the goals of a client's site. */
enum class Goal(val isSite: Boolean = false) {
    CONNECT, HOSTS, TRAFFIC, NO_COPIES, TWO_PLACES, OFFICE, FEW_ADDRESSES, CLEAN_VOICE, NO_JUNK, SECRET, RESERVE, CACHED, SECOND_OPERATOR, OFF_TRANSIT, RESELL,
    /** Percent of the traffic of every group that must arrive. */
    SERVED(true),
    /** Milliseconds a voice packet may wait on its way. */
    VOICE_DELAY(true),
    JUNK_BLOCKED(true),
    ATTACK_BLOCKED(true),
    /** Everybody goes out through one public address. */
    ONE_ADDRESS(true),
    /** Nobody gets the traffic of the neighbours. */
    PRIVATE(true),
    /** Number of other networks with which a session is open. */
    SESSIONS(true),
    /** Percent of video that comes past the operators who take money for it. */
    PEERED(true),
    /** Nobody is told about networks that are not ours to offer. */
    NO_LEAK(true)
}

/** [name] is how the client calls the department, empty for groups of the built-in jobs. */
data class SiteGroup(val segment: Segment, val hosts: Int, val name: String = "")

/** What the place of a client looks like: the plan of the floor is drawn from it. */
enum class Building { HOUSE, OFFICE, SCHOOL, CLINIC, WAREHOUSE, CLUB }

/** The network of a client: who sits there, how fast the exit is and what may be used. The player builds it from nothing. */
data class Site(val groups: List<SiteGroup>, val exitLevel: Int, val slots: Int, val blockLevel: Int, val goals: Map<Goal, Int>, /** Mbit/s of an attack from the internet on the first group, 0 when there is none. */ val attack: Int = 0,
    /** Cables that already come to the client, null is an operator about whom nothing is known. */ val uplinks: List<Peer?> = listOf(null),
    /** What already stands there: number of a scheme from [Orders.presets] plus one, 0 for an empty device. */ val preset: Int = 0,
    val building: Building = Building.OFFICE)

data class Order(
    val id: Int,
    /** Null for a goal in the own network. */
    val site: Site? = null,
    val goal: Goal? = null,
    val need: Double = 0.0,
    val money: Double = 0.0,
    val points: Double = 0.0,
    /** Texts of an order written by a model; empty for the others, theirs are in the resources. */
    val title: String = "",
    val text: String = "",
    val client: String = "",
    val isAi: Boolean = false,
    /** Place of the client on the canvas while the player works there. */
    val place: Int? = null,
    /** Seconds in a row everything has been right. */
    val held: Int = 0
)

object Orders {
    const val HOLD = 8

    /** Each goal of the site and whether it is reached now. */
    fun check(world: World, report: Report, place: Int, site: Site): Map<Goal, Boolean> {
        val groups = world.blocks.filter { it.place == place && it.type == BlockType.SUBSCRIBERS }
        val ids = groups.map { it.id }.toSet()
        val flows = report.flows.filter { it.flow.from in ids || it.flow.to in ids && !it.flow.isDevice }
        val good = flows.filter { it.flow.traffic !in setOf(Traffic.NOISE, Traffic.JUNK, Traffic.ATTACK) }
        return site.goals.mapValues { (goal, need) ->
            when (goal) {
                // A desk without a port is not served at all.
                Goal.SERVED -> good.isNotEmpty() && groups.all { b -> (report.lines[b.id] ?: Lines.of(world, b)).let { it.served >= it.wanted * 0.99 } } && good.all { it.share * 100 >= need }
                Goal.VOICE_DELAY -> good.filter { it.flow.traffic == Traffic.VOICE }.let { v -> v.isNotEmpty() && v.all { it.delay <= need && it.share > 0.98 } }
                Goal.JUNK_BLOCKED -> flows.filter { it.flow.traffic == Traffic.JUNK }.all { it.share < 0.05 }
                Goal.ATTACK_BLOCKED -> flows.filter { it.flow.traffic == Traffic.ATTACK }.all { it.share < 0.1 }
                Goal.ONE_ADDRESS -> good.filter { it.flow.to == null }.let { f -> f.isNotEmpty() && f.all { it.success?.path()?.any { s -> s.packet.nat != null } == true } }
                Goal.SESSIONS -> sessions(world, place, report).size >= need
                Goal.PEERED -> offTransit(world, flows) * 100 >= need
                Goal.NO_LEAK -> leaks(world, place).isEmpty()
                Goal.PRIVATE -> good.any { it.share > 0.5 } && groups.all { (report.leaks[it.id] ?: 0.0) < 0.05 }
                else -> true
            }
        }
    }

    /** Open sessions with different operators and peers in one point, or in the whole own network. */
    internal fun sessions(world: World, place: Int?, report: Report): Set<Peer> = if (world.blocks.none { it.type == BlockType.BGP }) emptySet() else
        Net(world).exits.filter { it.session != null && it.fault == null && it.isKnown && world.blocks.none { b -> b.device == it.device && b.type == BlockType.CPU && (report.loss[b.id] ?: 0.0) > 0.3 } && (if (place == null) !world.isSite(it.block.place) else it.block.place == place) }.mapNotNull { it.block.peer }.toSet()

    private fun leaks(world: World, place: Int) = Net(world).leaks.filter { it.block.place == place }

    /** Share of the video that arrives past the paid operators. */
    internal fun offTransit(world: World, flows: List<FlowResult>): Double {
        val video = flows.filter { it.flow.traffic == Traffic.VIDEO && it.flow.from != null }
        val free = video.filter { f -> f.success?.path()?.mapNotNull { world.block(it.block)?.takeIf { b -> b.type == BlockType.UPLINK } }.orEmpty().let { u -> u.isNotEmpty() && u.all { b -> b.peer != null && b.peer.kind != Peer.Kind.TRANSIT } } }
        return if (video.isEmpty()) 0.0 else free.sumOf { it.rate * it.share } / video.sumOf { it.rate }.coerceAtLeast(0.001)
    }

    private fun served(world: World, report: Report): List<Pair<Block, Double>> = world.blocks
        .filter { it.type == BlockType.SUBSCRIBERS && world.place(it.place)?.kind != PlaceKind.CLIENT }.map { it to Service.of(world, report, it).quality }

    /** How far a goal of the own network is, from 0 to 1. */
    fun progress(world: World, report: Report, goal: Goal, need: Double): Double {
        val groups = served(world, report)
        val good = groups.filter { it.second > 0.8 }
        fun yes(v: Boolean) = if (v) 1.0 else 0.0
        return when (goal) {
            Goal.CONNECT -> (groups.maxOfOrNull { it.second } ?: 0.0) / 0.8
            Goal.HOSTS -> good.sumOf { report.lines[it.first.id]?.served ?: 0.0 } / need
            Goal.TRAFFIC -> report.flows.filter { it.flow.traffic !in setOf(Traffic.JUNK, Traffic.ATTACK, Traffic.NOISE) }.sumOf { it.rate * it.share } / need
            Goal.NO_COPIES -> yes(good.isNotEmpty() && world.blocks.any { b -> b.type == BlockType.MAC && report.note(b.id, "records") > 0 && report.note(b.id, "miss") < 0.2 * (report.load[b.id] ?: 0.0) })
            Goal.TWO_PLACES -> good.map { it.first.place }.distinct().size / 2.0
            Goal.OFFICE -> (groups.filter { it.first.segment == Segment.OFFICE }.maxOfOrNull { it.second } ?: 0.0) / 0.8
            Goal.FEW_ADDRESSES -> yes(good.isNotEmpty() && report.publicHosts < 0.1 * world.groups.sumOf { it.count })
            Goal.CLEAN_VOICE -> report.flows.filter { it.flow.traffic == Traffic.VOICE }.let { v -> if (v.isEmpty()) 0.0 else v.count { Service.voice(it) > 0.95 }.toDouble() / v.size }
            Goal.NO_JUNK -> report.flows.filter { it.flow.traffic == Traffic.JUNK }.let { v -> if (v.isEmpty() || good.isEmpty()) 0.0 else v.count { it.share < 0.05 }.toDouble() / v.size }
            Goal.SECRET -> report.flows.filter { it.flow.traffic == Traffic.BRANCH }.let { v -> if (v.isEmpty()) 0.0 else v.count { it.share > 0.9 && !it.isExposed }.toDouble() / v.size }
            Goal.RESERVE -> yes(hasReserve(world))
            Goal.SECOND_OPERATOR -> sessions(world, null, report).count { it.kind == Peer.Kind.TRANSIT } / 2.0
            Goal.OFF_TRANSIT -> offTransit(world, report.flows.filter { f -> world.block(f.flow.from ?: 0)?.let { !world.isSite(it.place) } == true }) / need
            Goal.RESELL -> (groups.filter { it.first.segment == Segment.ISP }.maxOfOrNull { it.second } ?: 0.0) / 0.8
            Goal.CACHED -> world.blocks.filter { it.type == BlockType.CACHE }.sumOf { report.note(it.id, "hit") } / need
            else -> 0.0
        }.coerceIn(0.0, 1.0)
    }

    /** Cuts every backbone link in turn and looks whether everybody is still served. */
    fun hasReserve(world: World): Boolean {
        val links = world.wires.filter { it.link != Link.LOCAL }
        if (links.size < 2) return false
        val calm = world.copy(events = emptyList(), wires = world.wires.map { it.copy(brokenUntil = 0) })
        return links.all { cut ->
            val w = calm.copy(wires = calm.wires.map { if (it.id == cut.id) it.copy(brokenUntil = Long.MAX_VALUE) else it })
            served(w, Engine(w).run()).let { s -> s.isNotEmpty() && s.all { it.second > 0.6 } }
        }
    }

    /** The next useful goal of the own network, so that an order is also a hint what to build. */
    fun next(world: World, report: Report, taken: Set<Goal>, done: Set<Goal>): Order? {
        val hosts = report.lines.entries.filter { (id, _) -> world.block(id)?.let { world.isSite(it.place) } == false }.sumOf { it.value.served }
        val traffic = report.flows.sumOf { it.rate * it.share }
        fun reward(k: Double) = (60 + world.earned * 0.06).coerceAtMost(20_000.0) * k
        fun points(k: Double) = 10 + 8 * k * Math.sqrt(world.ordersDone + 1.0)
        fun isNew(g: Goal) = g !in taken && g !in done
        val offices = world.blocks.any { it.segment == Segment.OFFICE }
        val goal = when {
            isNew(Goal.CONNECT) -> Goal.CONNECT to 1.0
            Goal.CONNECT in taken -> return null
            isNew(Goal.NO_COPIES) && world.ordersDone >= 1 -> Goal.NO_COPIES to 1.0
            isNew(Goal.TWO_PLACES) && world.ordersDone >= 2 -> Goal.TWO_PLACES to 2.0
            isNew(Goal.NO_JUNK) && Research.ACL in world.research -> Goal.NO_JUNK to 1.0
            isNew(Goal.CLEAN_VOICE) && Research.QUEUES in world.research && world.ordersDone >= 3 -> Goal.CLEAN_VOICE to 1.5
            isNew(Goal.OFFICE) && offices -> Goal.OFFICE to 2.0
            isNew(Goal.FEW_ADDRESSES) && Research.NAT in world.research -> Goal.FEW_ADDRESSES to 1.5
            isNew(Goal.SECRET) && Research.CRYPTO in world.research && report.flows.any { it.flow.traffic == Traffic.BRANCH } -> Goal.SECRET to 2.0
            isNew(Goal.CACHED) && Research.CACHE in world.research -> Goal.CACHED to 1.5
            isNew(Goal.RESERVE) && Research.DYNAMIC in world.research -> Goal.RESERVE to 3.0
            isNew(Goal.SECOND_OPERATOR) && Research.OWN_AS in world.research -> Goal.SECOND_OPERATOR to 2.0
            isNew(Goal.OFF_TRANSIT) && Research.EXCHANGE in world.research -> Goal.OFF_TRANSIT to 2.5
            isNew(Goal.RESELL) && Research.RESALE in world.research -> Goal.RESELL to 2.5
            Goal.HOSTS !in taken -> Goal.HOSTS to 1.0
            Goal.TRAFFIC !in taken -> Goal.TRAFFIC to 1.0
            else -> return null
        }
        val need = when (goal.first) {
            Goal.HOSTS -> Math.ceil((hosts * 1.35).coerceAtLeast(30.0) / 5) * 5
            Goal.TRAFFIC -> Math.ceil((traffic * 1.4).coerceAtLeast(50.0) / 10) * 10
            Goal.CACHED -> Math.ceil((traffic * 0.15).coerceAtLeast(10.0) / 5) * 5
            Goal.OFF_TRANSIT -> 0.8
            else -> 1.0
        }
        return Order(0, goal = goal.first, need = need, money = Math.round(reward(goal.second) / 5) * 5.0, points = Math.round(points(goal.second)).toDouble())
    }

    /** Jobs of clients the app knows, from simple to hard. The texts are in the resources under the same number. */
    val sites: List<Site> = listOf(
        Site(listOf(SiteGroup(Segment.FLATS, 60)), 3, 9, 1, mapOf(Goal.SERVED to 95), building = Building.HOUSE),
        Site(listOf(SiteGroup(Segment.FLATS, 30), SiteGroup(Segment.FLATS, 30)), 3, 11, 1, mapOf(Goal.SERVED to 94, Goal.PRIVATE to 1), building = Building.HOUSE),
        Site(listOf(SiteGroup(Segment.FLATS, 50)), 3, 11, 1, mapOf(Goal.SERVED to 94, Goal.JUNK_BLOCKED to 1), building = Building.HOUSE),
        Site(listOf(SiteGroup(Segment.OFFICE, 30)), 2, 11, 1, mapOf(Goal.SERVED to 95, Goal.ONE_ADDRESS to 1)),
        Site(listOf(SiteGroup(Segment.OFFICE, 25), SiteGroup(Segment.OFFICE, 25)), 2, 14, 1, mapOf(Goal.SERVED to 90, Goal.JUNK_BLOCKED to 1, Goal.ONE_ADDRESS to 1)),
        Site(listOf(SiteGroup(Segment.FLATS, 70)), 1, 14, 1, mapOf(Goal.VOICE_DELAY to 30)),
        Site(listOf(SiteGroup(Segment.FLATS, 30)), 4, 11, 1, mapOf(Goal.SERVED to 90, Goal.ATTACK_BLOCKED to 1), attack = 160, building = Building.CLUB),
        // Two operators, video past the operator, somebody else's leak to close.
        Site(listOf(SiteGroup(Segment.FLATS, 40)), 2, 14, 1, mapOf(Goal.SERVED to 92, Goal.SESSIONS to 2), uplinks = listOf(Peer.METRO, Peer.LONGHAUL), building = Building.CLINIC),
        Site(listOf(SiteGroup(Segment.FLATS, 45)), 1, 14, 1, mapOf(Goal.SERVED to 92, Goal.PEERED to 90), uplinks = listOf(Peer.METRO, Peer.EXCHANGE), building = Building.SCHOOL),
        Site(listOf(SiteGroup(Segment.FLATS, 30)), 2, 14, 1, mapOf(Goal.SERVED to 92, Goal.SESSIONS to 2, Goal.NO_LEAK to 1), uplinks = listOf(Peer.METRO, Peer.LONGHAUL), preset = 1)
    )

    /** A border router: everything for the outside goes through the route table, the processor keeps the sessions. */
    val border = Scheme(
        linkedMapOf("ports" to BlockType.PORTS, "ports2" to BlockType.PORTS, "routes" to BlockType.ROUTES, "arp" to BlockType.ARP, "rewrite" to BlockType.REWRITE, "copy" to BlockType.COPY, "cpu" to BlockType.CPU, "bgp" to BlockType.BGP),
        listOf("ports.a1 > clients.line", "ports2.a1 > clients.line", "ports.u1 > internet.line", "ports.u2 > internet2.line", "ports.rx > routes.in", "ports2.rx > routes.in", "routes.route > arp.in", "routes.self > cpu.in", "cpu.sessions > bgp.in",
            "arp.known > rewrite.in", "arp.unknown > copy.in", "copy.all > ports.tx", "rewrite.ready > ports.tx")
    )

    private val presets: List<Scheme> = listOf(
        border.copy(sessions = mapOf("bgp" to mapOf("internet" to Session(100, Session.Announce.ALL), "internet2" to Session(100, Session.Announce.ALL))))
    )

    /** Sites that cannot be built without sessions with other networks. */
    fun isBorder(site: Site): Boolean = listOf(Goal.SESSIONS, Goal.PEERED, Goal.NO_LEAK).any { it in site.goals }

    /** Private addresses need NAT; a request from the internet finds a server behind a VLAN only through a route. */
    fun isRouted(site: Site): Boolean = isBorder(site) || Goal.ONE_ADDRESS in site.goals || site.groups.any { it.segment == Segment.OFFICE } || Goal.PRIVATE in site.goals && site.groups.any { it.segment == Segment.SERVERS }

    /** The cables a client must have for these goals: a second operator, or an exchange that brings the video. */
    fun uplinksFor(goals: Set<Goal>): List<Peer?> = when {
        Goal.PEERED in goals -> listOf(Peer.METRO, Peer.EXCHANGE)
        Goal.SESSIONS in goals -> listOf(Peer.METRO, Peer.LONGHAUL)
        else -> listOf(null)
    }

    /** What block types a site needs knowledge of. */
    fun needs(site: Site): Set<Research> = buildSet {
        add(Research.SWITCHING)
        if (Goal.PRIVATE in site.goals && site.groups.size > 1 && !isRouted(site)) add(Research.VLAN)
        if (Goal.JUNK_BLOCKED in site.goals || Goal.ATTACK_BLOCKED in site.goals) add(Research.ACL)
        if (isRouted(site)) { add(Research.ROUTING); add(Research.NAT) }
        if (isBorder(site)) add(Research.OWN_AS)
        if (Peer.EXCHANGE in site.uplinks) add(Research.EXCHANGE)
        if (Goal.VOICE_DELAY in site.goals) { add(Research.QUEUES); add(Research.PRIORITY) }
    }

    /** An empty world with nothing but the site, for checking an order and its solution. */
    fun sandbox(site: Site): World {
        var w = World(nextId = 2, places = listOf(Place(1, PlaceKind.CLIENT, "", 0f, 0f)), research = Research.entries.toSet())
        w = furnish(w, 1, site)
        return w
    }

    /** Puts the subscribers and the cables of the client into the place, and an empty case for the work. */
    fun furnish(world: World, place: Int, site: Site): World {
        if (world.place(place) == null) return world
        var id = world.nextId
        val blocks = mutableListOf<Block>()
        val groups = mutableListOf<Group>()
        site.groups.forEach { g ->
            blocks += Block(id, BlockType.SUBSCRIBERS, place, 0f, 0f, segment = g.segment)
            groups += Group(id, g.hosts.toDouble(), 1.0)
            id++
        }
        site.uplinks.forEach { peer -> blocks += Block(id++, BlockType.UPLINK, place, 0f, 0f, level = site.exitLevel, peer = peer) }
        val device = Device(id++, "", place, 1, Chassis.LARGE)
        val events = if (site.attack > 0) listOf(Event(EventKind.ATTACK, 0, Long.MAX_VALUE, blocks.first().id, site.attack.toDouble())) else emptyList()
        val w = world.copy(blocks = world.blocks + blocks, groups = world.groups + groups, devices = world.devices + device, events = world.events + events, nextId = id)
        return presets.getOrNull(site.preset - 1)?.build(w, place) ?: w
    }
}

/** Size of blocks on the canvas, shared by the rules of placing and by the screen. Everything stands on a grid of [CELL]. */
object Shape {
    const val CELL = 20f
    const val WIDTH = 200f
    const val HEAD = 40f
    const val ROW = 20f
    /** Free columns between two blocks: wires run there. */
    const val GAP = 60f
    private const val BOARD = 80f

    private fun sockets(type: BlockType) = type.sockets.filter { it.way != Way.LINE && it.id != "tx" }

    fun rows(type: BlockType): Int = sockets(type).partition { it.way == Way.IN }.let { maxOf(1, it.first.size, it.second.size) }
    fun body(type: BlockType): Float = when {
        type.isBoard || type == BlockType.MMU -> BOARD
        type in listOf(BlockType.MAC, BlockType.ARP, BlockType.NAT, BlockType.ACL, BlockType.ROUTES, BlockType.VLAN) -> 80f
        type in listOf(BlockType.SCHEDULER, BlockType.CLASSIFIER, BlockType.CPU, BlockType.DROP, BlockType.ANALYZER, BlockType.BGP) -> 60f
        else -> 40f
    }
    fun height(type: BlockType): Float = HEAD + body(type) + rows(type) * ROW
    /** The half of a board that sends has one inlet. */
    fun sendHeight(): Float = HEAD + BOARD + ROW

    /** Centre of a socket from the left top corner of the block; "tx" is counted from the corner of the half that sends. */
    fun at(type: BlockType, socket: String): Pair<Float, Float> {
        if (socket == "tx") return 0f to HEAD + BOARD + ROW / 2
        val s = sockets(type).firstOrNull { it.id == socket } ?: return 0f to 0f
        val isLeft = s.way == Way.IN
        val list = sockets(type).filter { (it.way == Way.IN) == isLeft }
        return (if (isLeft) 0f else WIDTH) to HEAD + body(type) + list.indexOf(s) * ROW + ROW / 2
    }
}
