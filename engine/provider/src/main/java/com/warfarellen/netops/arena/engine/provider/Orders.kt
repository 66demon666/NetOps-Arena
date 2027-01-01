package com.warfarellen.netops.arena.engine.provider

/** What an order asks for. The goals of the own network come first, then the goals of a client's site. */
enum class Goal(val isSite: Boolean = false) {
    CONNECT, HOSTS, TRAFFIC, NO_COPIES, TWO_PLACES, OFFICE, FEW_ADDRESSES, CLEAN_VOICE, NO_JUNK, SECRET, RESERVE, CACHED,
    /** Percent of the traffic of every group that must arrive. */
    SERVED(true),
    /** Milliseconds a voice packet may wait on its way. */
    VOICE_DELAY(true),
    JUNK_BLOCKED(true),
    ATTACK_BLOCKED(true),
    /** Everybody goes out through one public address. */
    ONE_ADDRESS(true),
    /** Nobody gets the traffic of the neighbours. */
    PRIVATE(true)
}

data class SiteGroup(val segment: Segment, val hosts: Int)

/** The network of a client: who sits there, how fast the exit is and what may be used. The player builds it from nothing. */
data class Site(val groups: List<SiteGroup>, val exitLevel: Int, val slots: Int, val blockLevel: Int, val goals: Map<Goal, Int>, /** Mbit/s of an attack from the internet on the first group, 0 when there is none. */ val attack: Int = 0)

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
                Goal.SERVED -> good.isNotEmpty() && good.all { it.share * 100 >= need }
                Goal.VOICE_DELAY -> good.filter { it.flow.traffic == Traffic.VOICE }.let { v -> v.isNotEmpty() && v.all { it.delay <= need && it.share > 0.98 } }
                Goal.JUNK_BLOCKED -> flows.filter { it.flow.traffic == Traffic.JUNK }.all { it.share < 0.05 }
                Goal.ATTACK_BLOCKED -> flows.filter { it.flow.traffic == Traffic.ATTACK }.all { it.share < 0.1 }
                Goal.ONE_ADDRESS -> good.filter { it.flow.to == null }.let { f -> f.isNotEmpty() && f.all { it.success?.path()?.any { s -> s.packet.nat != null } == true } }
                Goal.PRIVATE -> good.any { it.share > 0.5 } && groups.all { (report.leaks[it.id] ?: 0.0) < 0.05 }
                else -> true
            }
        }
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
            Goal.HOSTS -> good.sumOf { world.group(it.first.id)?.count ?: 0.0 } / need
            Goal.TRAFFIC -> report.flows.filter { it.flow.traffic !in setOf(Traffic.JUNK, Traffic.ATTACK, Traffic.NOISE) }.sumOf { it.rate * it.share } / need
            Goal.NO_COPIES -> yes(good.isNotEmpty() && world.blocks.any { b -> b.type == BlockType.MAC && report.note(b.id, "records") > 0 && report.note(b.id, "miss") < 0.2 * (report.load[b.id] ?: 0.0) })
            Goal.TWO_PLACES -> good.map { it.first.place }.distinct().size / 2.0
            Goal.OFFICE -> (groups.filter { it.first.segment == Segment.OFFICE }.maxOfOrNull { it.second } ?: 0.0) / 0.8
            Goal.FEW_ADDRESSES -> yes(good.isNotEmpty() && report.publicHosts < 0.1 * world.groups.sumOf { it.count })
            Goal.CLEAN_VOICE -> report.flows.filter { it.flow.traffic == Traffic.VOICE }.let { v -> if (v.isEmpty()) 0.0 else v.count { Service.voice(it) > 0.95 }.toDouble() / v.size }
            Goal.NO_JUNK -> report.flows.filter { it.flow.traffic == Traffic.JUNK }.let { v -> if (v.isEmpty() || good.isEmpty()) 0.0 else v.count { it.share < 0.05 }.toDouble() / v.size }
            Goal.SECRET -> report.flows.filter { it.flow.traffic == Traffic.BRANCH }.let { v -> if (v.isEmpty()) 0.0 else v.count { it.share > 0.9 && !it.isExposed }.toDouble() / v.size }
            Goal.RESERVE -> yes(hasReserve(world))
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
        val hosts = world.groups.sumOf { it.count }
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
            Goal.HOSTS !in taken -> Goal.HOSTS to 1.0
            Goal.TRAFFIC !in taken -> Goal.TRAFFIC to 1.0
            else -> return null
        }
        val need = when (goal.first) {
            Goal.HOSTS -> Math.ceil((hosts * 1.35).coerceAtLeast(30.0) / 5) * 5
            Goal.TRAFFIC -> Math.ceil((traffic * 1.4).coerceAtLeast(50.0) / 10) * 10
            Goal.CACHED -> Math.ceil((traffic * 0.15).coerceAtLeast(10.0) / 5) * 5
            else -> 1.0
        }
        return Order(0, goal = goal.first, need = need, money = Math.round(reward(goal.second) / 5) * 5.0, points = Math.round(points(goal.second)).toDouble())
    }

    /** Jobs of clients the app knows, from simple to hard. The texts are in the resources under the same number. */
    val sites: List<Site> = listOf(
        Site(listOf(SiteGroup(Segment.FLATS, 60)), 3, 6, 1, mapOf(Goal.SERVED to 95)),
        Site(listOf(SiteGroup(Segment.FLATS, 30), SiteGroup(Segment.FLATS, 30)), 3, 8, 1, mapOf(Goal.SERVED to 94, Goal.PRIVATE to 1)),
        Site(listOf(SiteGroup(Segment.FLATS, 50)), 3, 8, 1, mapOf(Goal.SERVED to 94, Goal.JUNK_BLOCKED to 1)),
        Site(listOf(SiteGroup(Segment.OFFICE, 30)), 2, 9, 1, mapOf(Goal.SERVED to 95, Goal.ONE_ADDRESS to 1)),
        Site(listOf(SiteGroup(Segment.OFFICE, 25), SiteGroup(Segment.OFFICE, 25)), 2, 12, 1, mapOf(Goal.SERVED to 90, Goal.JUNK_BLOCKED to 1, Goal.ONE_ADDRESS to 1)),
        Site(listOf(SiteGroup(Segment.FLATS, 70)), 1, 12, 1, mapOf(Goal.VOICE_DELAY to 30)),
        Site(listOf(SiteGroup(Segment.FLATS, 30)), 4, 9, 1, mapOf(Goal.SERVED to 90, Goal.ATTACK_BLOCKED to 1), attack = 160)
    )

    /** Private addresses need NAT; a request from the internet finds a server behind a VLAN only through a route. */
    fun isRouted(site: Site): Boolean = Goal.ONE_ADDRESS in site.goals || site.groups.any { it.segment == Segment.OFFICE } || Goal.PRIVATE in site.goals && site.groups.any { it.segment == Segment.SERVERS }

    /** What block types a site needs knowledge of. */
    fun needs(site: Site): Set<Research> = buildSet {
        add(Research.SWITCHING)
        if (Goal.PRIVATE in site.goals && site.groups.size > 1 && !isRouted(site)) add(Research.VLAN)
        if (Goal.JUNK_BLOCKED in site.goals || Goal.ATTACK_BLOCKED in site.goals) add(Research.ACL)
        if (isRouted(site)) { add(Research.ROUTING); add(Research.NAT) }
        if (Goal.VOICE_DELAY in site.goals) { add(Research.QUEUES); add(Research.PRIORITY) }
    }

    /** An empty world with nothing but the site, for checking an order and its solution. */
    fun sandbox(site: Site): World {
        var w = World(nextId = 2, places = listOf(Place(1, PlaceKind.CLIENT, "", 0f, 0f)), research = Research.entries.toSet())
        w = furnish(w, 1, site)
        return w
    }

    /** Puts the subscribers and the exit of the client into the place. */
    fun furnish(world: World, place: Int, site: Site): World {
        val p = world.place(place) ?: return world
        var id = world.nextId
        val blocks = mutableListOf<Block>()
        val groups = mutableListOf<Group>()
        site.groups.forEachIndexed { i, g ->
            blocks += Block(id, BlockType.SUBSCRIBERS, place, p.x + 24, p.y + 70 + i * 190, segment = g.segment)
            groups += Group(id, g.hosts.toDouble(), 1.0)
            id++
        }
        blocks += Block(id++, BlockType.INTERNET, place, p.x + p.width - Shape.WIDTH - 24, p.y + 70, level = site.exitLevel)
        val events = if (site.attack > 0) listOf(Event(EventKind.ATTACK, 0, Long.MAX_VALUE, blocks.first().id, site.attack.toDouble())) else emptyList()
        return world.copy(blocks = world.blocks + blocks, groups = world.groups + groups, events = world.events + events, nextId = id)
    }
}

/** Size of blocks on the canvas, shared by the rules of placing and by the screen. */
object Shape {
    const val WIDTH = 190f
    const val HEAD = 46f
    const val ROW = 22f

    /** Inlets are on the left and outlets on the right; ports have jacks on both sides. */
    private fun isLeft(type: BlockType, s: Socket): Boolean = when {
        type == BlockType.SUBSCRIBERS -> false
        type == BlockType.PORTS && s.way == Way.LINE -> s.id <= "j3"
        else -> s.way != Way.OUT
    }

    fun rows(type: BlockType): Int = type.sockets.partition { isLeft(type, it) }.let { maxOf(it.first.size, it.second.size) }
    fun body(type: BlockType): Float = when (type) {
        BlockType.MAC, BlockType.ARP, BlockType.NAT, BlockType.ACL, BlockType.ROUTES, BlockType.VLAN -> 76f
        BlockType.SCHEDULER, BlockType.CLASSIFIER, BlockType.CPU, BlockType.DROP, BlockType.ANALYZER, BlockType.SUBSCRIBERS -> 62f
        BlockType.PORTS -> 34f
        else -> 46f
    }
    fun height(type: BlockType): Float = HEAD + body(type) + rows(type) * ROW + 10

    /** Centre of a socket from the left top corner of the block. */
    fun at(type: BlockType, socket: String): Pair<Float, Float> {
        val s = type.socket(socket) ?: return 0f to 0f
        val isLeft = isLeft(type, s)
        val list = type.sockets.filter { isLeft(type, it) == isLeft }
        return (if (isLeft) 0f else WIDTH) to HEAD + body(type) + list.indexOf(s) * ROW + ROW / 2
    }
}
