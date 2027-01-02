package com.warfarellen.netops.arena.engine.provider

/**
 * Addresses and ways of the network: who has which address, which device routes, through which jack a place is nearest and
 * what every cable to another network is good for. Built once for one look at the network.
 */
class Net(val world: World) {
    private val ends = HashMap<End, Pair<Wire, End>>()
    val blocks: Map<Int, Block> = world.blocks.associateBy { it.id }
    private val byDevice: Map<Int?, List<Block>> = world.blocks.groupBy { it.device }
    val subscribers: List<Block> = world.blocks.filter { it.type == BlockType.SUBSCRIBERS }
    private val order: Map<Int, Int> = subscribers.withIndex().associate { (i, b) -> b.id to i + 1 }
    private val byAddress = HashMap<String, String>()

    init {
        world.wires.forEach { w -> ends[w.a] = w to w.b; ends[w.b] = w to w.a }
        subscribers.forEach { byAddress[ip(it)] = groupKey(it.id) }
        world.blocks.forEach { if (it.type == BlockType.NAT) byAddress[natIp(it.id)] = "n${it.id}" }
        world.devices.forEach { byAddress[deviceIp(it.id)] = "r${it.id}" }
    }

    fun far(block: Int, socket: String): Pair<Wire, End>? = ends[End(block, socket)]
    fun at(device: Int?, type: BlockType): List<Block> = byDevice[device].orEmpty().filter { it.type == type }

    /** A cable that carries something now. */
    fun cable(block: Int, jack: String): Pair<Wire, End>? = far(block, jack)?.takeIf { it.first.brokenUntil <= world.time }

    fun ip(subscribers: Block): String {
        val n = order.getValue(subscribers.id)
        val net = n % 250 + 1
        return when (subscribers.segment) {
            Segment.OFFICE -> "192.168.$net.10"
            Segment.SERVERS -> "198.19.$net.10"
            Segment.ISP -> "192.0.2.${193 + n % 60}"
            else -> "198.18.$net.10"
        }
    }

    fun mac(subscribers: Int): String = "02:00:0A:00:%02X:10".format(order.getValue(subscribers) % 256)

    /** Where a packet with this address goes: "g12" for subscribers, "n5" for a NAT, "r3" for a device itself, "i:VIDEO" for another network. */
    fun key(ip: String): String = byAddress[ip] ?: outside(Dest.entries.firstOrNull { it.host == ip } ?: Dest.REST)

    private val routers = HashMap<Int, Boolean>()
    fun isRouter(device: Int): Boolean = routers.getOrPut(device) { at(device, BlockType.ROUTES).any { far(it.id, "in") != null } }

    /** Next step of a packet: through which jack and whose MAC address it gets. [isDirect] is when no other router stands between. */
    data class Hop(val jack: String, val mac: String, val cost: Double, val target: Int, val isDirect: Boolean)

    private val hops = HashMap<String, Hop?>()

    /** The cheapest way from [device] to [key], through [via] when it is given. */
    fun hop(device: Int, key: String, via: String? = null): Hop? = hops.getOrPut("$device>$key>$via") { search(device, key, via) }

    private class Mark(val block: Int, val jack: String, val router: Int?, val cost: Double)

    /** What the cable in [jack] leads to. An own channel is a cable between two points, its ends are passed through. */
    private fun reach(block: Int, jack: String): Pair<Int, Double>? {
        var cost = 1.0
        var at = cable(block, jack) ?: return null
        repeat(8) {
            val b = blocks[at.second.block] ?: return null
            if (b.type != BlockType.TRUNK) return b.id to cost
            at = cable(b.id, if (at.second.socket == "line") "far" else "line") ?: return null
            if (at.first.link != Link.LOCAL) cost += 1000 / at.first.speed
        }
        return null
    }

    private fun search(device: Int, key: String, via: String?): Hop? {
        val queue = java.util.PriorityQueue<Mark>(compareBy<Mark> { it.cost }.thenBy { it.jack }.thenBy { it.block })
        val seen = HashSet<Int>()
        fun spread(ports: Block, mark: Mark?) = BlockType.JACKS.forEach { j ->
            val ref = "${ports.id}:$j"
            if (mark == null && via != null && ref != via) return@forEach
            val (far, cost) = reach(ports.id, j) ?: return@forEach
            if (far !in seen) queue += Mark(far, mark?.jack ?: ref, mark?.router, (mark?.cost ?: 0.0) + cost)
        }
        at(device, BlockType.PORTS).forEach { seen += it.id }
        at(device, BlockType.PORTS).forEach { spread(it, null) }
        val id = key.drop(1).toIntOrNull()
        while (queue.isNotEmpty()) {
            val m = queue.poll() ?: break
            if (!seen.add(m.block)) continue
            val b = blocks.getValue(m.block)
            val isThere = when (key[0]) {
                'g', 'u' -> b.id == id
                'n' -> b.type == BlockType.PORTS && blocks[id]?.device == b.device
                'r' -> b.type == BlockType.PORTS && b.device == id
                else -> false
            }
            if (isThere) return Hop(m.jack, when {
                m.router != null -> routerMac(m.router)
                b.type == BlockType.SUBSCRIBERS -> mac(b.id)
                b.type == BlockType.PORTS -> routerMac(b.device ?: 0)
                else -> GATEWAY
            }, m.cost, b.id, m.router == null)
            if (b.type != BlockType.PORTS) continue
            val next = Mark(b.id, m.jack, m.router ?: b.device?.takeIf { isRouter(it) }, m.cost)
            // Boards of one device work together.
            at(b.device, BlockType.PORTS).forEach { p -> if (p.id == b.id || seen.add(p.id)) spread(p, next) }
        }
        return null
    }

    // ---------------------------------------------------------------- other networks

    /** A cable to another network. [device] is the border router that holds the session over it, null without BGP. */
    class Exit(val block: Block, val device: Int?, val session: Session?, /** Why nothing goes through it now. */ val fault: Reason?, val isHijacked: Boolean) {
        val kind: Peer.Kind get() = block.peer?.kind ?: Peer.Kind.TRANSIT
        val preference: Int get() = session?.preference ?: 100
        /** Our own addresses are known behind it. Without BGP the operator gives the addresses itself. */
        val isKnown: Boolean get() = session == null || session.announce != Session.Announce.NOTHING
        fun carries(d: Dest): Boolean = block.type == BlockType.UPLINK && (block.peer?.carries ?: Dest.entries.toSet()).contains(d)
    }

    /** A route table that gives its own packets to a processor with a BGP block behind it. */
    fun isSpeaker(device: Int): Boolean = at(device, BlockType.ROUTES).any { far(it.id, "in") != null && speaker(it) != null }

    fun speaker(routes: Block): Block? = far(routes.id, "self")?.second?.let { blocks[it.block] }?.takeIf { it.type == BlockType.CPU }
        ?.let { far(it.id, "sessions")?.second?.let { e -> blocks[e.block] } }?.takeIf { it.type == BlockType.BGP }

    /** The first border router behind a cable, through switches if there are any. */
    private fun border(block: Int): Int? {
        val queue = ArrayDeque<Int>()
        val seen = HashSet<Int>()
        reach(block, "line")?.let { queue += it.first }
        while (queue.isNotEmpty()) {
            val b = blocks.getValue(queue.removeFirst())
            val device = b.device ?: continue
            if (b.type != BlockType.PORTS || !seen.add(device)) continue
            if (isSpeaker(device)) return device
            if (isRouter(device)) continue
            at(device, BlockType.PORTS).forEach { p -> BlockType.JACKS.forEach { j -> reach(p.id, j)?.let { queue += it.first } } }
        }
        return null
    }

    val exits: List<Exit> by lazy {
        world.blocks.filter { it.type == BlockType.UPLINK || it.type == BlockType.SUBSCRIBERS && it.peer != null }.map { b ->
            val device = border(b.id)
            val session = device?.let { d -> at(d, BlockType.BGP).firstNotNullOfOrNull { it.setup.sessions[b.id] } ?: Session.of(b.peer) }
            val needsSession = b.peer != null && b.peer.kind != Peer.Kind.TRANSIT
            val fault = when {
                !world.isSite(b.place) && b.peer != null && world.events.any { it.kind == EventKind.OUTAGE && it.target == b.peer.ordinal && it.from <= world.time } -> Reason.OUTAGE
                (world.meters[b.id]?.closedUntil ?: 0) > world.time -> Reason.SESSION_CLOSED
                needsSession && session == null -> Reason.NO_SESSION
                cable(b.id, "line") == null -> Reason.NO_CABLE
                else -> null
            }
            Exit(b, device, session, fault, session?.isFiltered != true && world.events.any { it.kind == EventKind.HIJACK && it.target == b.id && it.from <= world.time })
        }
    }

    fun exit(block: Int): Exit? = exits.firstOrNull { it.block.id == block }

    /**
     * The way from [device] to another network. [hears] is a router that holds sessions itself, [knowsFar] one that learns from
     * its neighbours over OSPF. Whoever knows preferences follows them, the others take the nearest operator.
     */
    fun exitFrom(device: Int, d: Dest, hears: Boolean, knowsFar: Boolean): Hop? {
        val isWise = hears || knowsFar
        return exits.asSequence().filter { it.fault == null && (it.carries(d) || it.isHijacked && d == Dest.REST && isWise) && (isWise || it.kind == Peer.Kind.TRANSIT) }
            .mapNotNull { e -> hop(device, "u${e.block.id}")?.takeIf { it.isDirect || knowsFar }?.let { e to it } }
            // A false route is more exact than the true one, so it wins whatever the preference.
            .minWithOrNull(compareBy({ (e, _) -> if (!isWise) 0 else if (e.isHijacked && d == Dest.REST) -1000 else -e.preference }, { it.second.cost }, { it.first.block.id }))?.second
    }

    /** Any way out through the given jack, for a route written by hand. */
    fun exitVia(device: Int, jack: String): Hop = exits.mapNotNull { hop(device, "u${it.block.id}", jack) }.minByOrNull { it.cost } ?: Hop(jack, GATEWAY, 0.0, 0, true)

    /** Through which cable an answer from [d] to a request that left over [exit] comes back: the other side takes the best way it has been told about. */
    fun back(exit: Exit, d: Dest): Exit? {
        if (exit.session == null) return exit
        return exits.filter { it.session != null && it.isKnown && it.fault == null && it.carries(d) }
            .minWithOrNull(compareBy({ when (it.kind) { Peer.Kind.PRIVATE -> 0; Peer.Kind.EXCHANGE -> 1; else -> 2 } }, { it.block.id != exit.block.id }, { it.block.id }))
    }

    /** Where a flow that begins outside enters the network: the cable and the MAC address of the first receiver. */
    fun entry(key: String, d: Dest = Dest.REST): Pair<Block, String>? = exits.filter { it.fault == null && it.isKnown && it.carries(d) }.mapNotNull { e ->
        val device = reach(e.block.id, "line")?.first?.let { blocks[it]?.device } ?: return@mapNotNull null
        if (isRouter(device)) Triple(e.block, routerMac(device), if (key == "r$device") 0.0 else hop(device, key)?.cost ?: return@mapNotNull null)
        else hop(device, key)?.let { Triple(e.block, it.mac, it.cost) }
    }.minWithOrNull(compareBy({ it.third }, { it.first.id }))?.let { it.first to it.second }

    /** Cables over which we announce what we have heard from others to somebody who is not our customer. */
    val leaks: List<Exit> by lazy { exits.filter { e -> e.fault == null && e.kind != Peer.Kind.CUSTOMER && e.session?.announce == Session.Announce.ALL && exits.any { it !== e && it.fault == null && it.kind != Peer.Kind.CUSTOMER && world.isSite(it.block.place) == world.isSite(e.block.place) } } }

    companion object {
        /** All other networks at once: the default route in the settings of a route table. */
        const val INTERNET = "internet"
        /** The common virtual address of the gateway, as VRRP has it. Every router and every operator answer to it. */
        const val GATEWAY = "00:00:5E:00:01:01"
        const val BROADCAST = "FF:FF:FF:FF:FF:FF"
        const val ATTACKER = "198.51.100.66"

        fun outside(d: Dest) = "i:${d.name}"
        fun isOutside(key: String) = key[0] == 'i'
        fun dest(key: String): Dest = Dest.entries.firstOrNull { key == outside(it) } ?: Dest.REST
        fun groupKey(block: Int) = "g$block"
        fun natIp(block: Int) = "203.0.${113 + block / 250}.${block % 250 + 1}"
        fun deviceIp(device: Int) = "203.1.${113 + device / 250}.${device % 250 + 1}"
        fun routerMac(device: Int) = "02:00:0F:00:%02X:%02X".format(device / 256 % 256, device % 256)
        fun isPrivate(ip: String) = ip.startsWith("192.168.") || ip.startsWith("10.")
    }
}
