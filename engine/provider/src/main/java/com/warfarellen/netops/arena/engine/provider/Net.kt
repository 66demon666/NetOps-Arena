package com.warfarellen.netops.arena.engine.provider

/** Subscribers behind one cable: everybody in one bundle goes the same way. [id] is the number of the cable, or of the block while it has none. */
class Party(val id: Int, val block: Block, val wire: Wire?, val hosts: Double, /** Number among the cables of the block. */ val index: Int)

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
    val lines: Map<Int, Lines> = subscribers.associate { it.id to Lines.of(world, it) }
    val parties: Map<Int, Party>
    /** Cables that LACP has made one, by the cable that stands for all of them. */
    val trunks: Map<Int, List<Wire>>
    private val jacks: Map<Int, List<String>>

    init {
        // A bundle ends at one block of subscribers together with others, so its end is known by the number of the cable.
        fun exact(e: End, w: Wire) = if (e.socket == "line" && blocks[e.block]?.type == BlockType.SUBSCRIBERS) End(e.block, "line:${w.id}") else e
        trunks = bundles()
        val hidden = trunks.values.flatMap { it.drop(1) }.map { it.id }.toSet()
        world.wires.forEach { w ->
            if (w.id in hidden) return@forEach
            val a = exact(w.a, w)
            val b = exact(w.b, w)
            ends[a] = w to b; ends[b] = w to a
            if (a != w.a) ends.putIfAbsent(w.a, w to b)
            if (b != w.b) ends.putIfAbsent(w.b, w to a)
        }
        jacks = ends.keys.filter { blocks[it.block]?.type?.isBoard == true && (it.socket[0] == 'a' || it.socket[0] == 'u') }.groupBy { it.block }.mapValues { (_, l) -> l.map { it.socket }.sortedWith(compareBy({ it[0] }, { it.drop(1).toInt() })) }
        parties = subscribers.flatMap { b ->
            val served = lines.getValue(b.id).byWire.entries.filter { it.value > 0 }.mapIndexed { i, (wire, n) -> Party(wire, b, world.wires.first { it.id == wire }, n, i) }
            served.ifEmpty { listOf(Party(b.id, b, null, world.group(b.id)?.count ?: 0.0, 0)) }
        }.associateBy { it.id }
        parties.values.forEach { byAddress[ip(it)] = groupKey(it.id) }
        world.blocks.forEach { if (it.type == BlockType.NAT) byAddress[natIp(it.id)] = "n${it.id}" }
        world.devices.forEach { byAddress[deviceIp(it.id)] = "r${it.id}" }
    }

    fun far(block: Int, socket: String): Pair<Wire, End>? = ends[End(block, socket)]
    fun at(device: Int?, type: BlockType): List<Block> = byDevice[device].orEmpty().filter { it.type == type }

    /** A cable that carries something now. */
    fun cable(block: Int, jack: String): Pair<Wire, End>? = far(block, jack)?.takeIf { it.first.brokenUntil <= world.time && !isOff(block) && !isOff(it.second.block) }

    private val off: Set<Int?> = world.devices.filter { it.isOff }.map { it.id }.toSet()
    /** The device of the block has no power. */
    fun isOff(block: Int): Boolean = off.isNotEmpty() && blocks[block]?.device.let { it != null && it in off }

    /** A block that stands on the way of packets, not only in the case. */
    fun isOn(b: Block): Boolean = b.type.sockets.isEmpty() || joined.contains(b.id)
    private val joined: Set<Int> by lazy { world.wires.map { it.b.block }.toSet() }

    /** Jacks of a board with a cable. */
    fun jacks(board: Int): List<String> = jacks[board].orEmpty()
    fun boards(device: Int?): List<Block> = byDevice[device].orEmpty().filter { it.type.isBoard }

    /** The address of one of the subscribers of a block. */
    fun ip(subscribers: Block): String = ip(subscribers, 0)
    fun ip(p: Party): String = ip(p.block, p.index)
    private fun ip(b: Block, index: Int): String {
        val n = order.getValue(b.id)
        val net = n % 250 + 1
        return when (b.segment) {
            Segment.OFFICE -> "192.168.$net.${10 + index}"
            Segment.SERVERS -> "198.19.$net.${10 + index}"
            Segment.ISP -> "192.0.2.${193 + n % 60}"
            else -> "198.18.$net.${10 + index}"
        }
    }

    fun mac(p: Party): String = "02:00:0A:%02X:%02X:%02X".format(order.getValue(p.block.id) / 256, order.getValue(p.block.id) % 256, 16 + p.index)
    fun mac(party: Int): String = mac(parties.getValue(party))
    /** Subscribers with this key, see [key]. */
    fun party(key: String): Party? = if (key[0] == 'g') parties[key.drop(1).toInt()] else null

    /** Mbit/s of a cable in one direction: the slower of its two ends, or the speed of the channel. */
    fun speed(w: Wire): Double = speeds.getOrPut(w.id) { trunks[w.id]?.sumOf { one(it) } ?: one(w) }
    private val speeds = HashMap<Int, Double>()
    private fun one(w: Wire): Double = if (w.link != Link.LOCAL) w.speed else minOf(port(w.a, w), port(w.b, w))
    private fun port(e: End, w: Wire): Double {
        val b = blocks[e.block]?.takeIf { it.type.isBoard } ?: return Double.MAX_VALUE
        return when (e.socket[0]) { 'a' -> b.type.accessSpeed * Lines.alive(b, w); 'u' -> b.type.fastSpeed; else -> Double.MAX_VALUE }
    }

    /** Parallel cables between two devices that both have a working LACP block. */
    private fun bundles(): Map<Int, List<Wire>> {
        val able = world.blocks.filter { b -> b.type == BlockType.LACP && world.wires.any { it.b == End(b.id, "in") } }.map { it.device }.toSet()
        if (able.size < 2) return emptyMap()
        return world.wires.filter { w -> w.link == Link.LOCAL && listOf(w.a, w.b).all { blocks[it.block]?.type?.isBoard == true && (it.socket[0] == 'u' || it.socket[0] == 'a') && blocks[it.block]?.device in able } }
            .groupBy { w -> setOf(blocks.getValue(w.a.block).device, blocks.getValue(w.b.block).device) }.values.filter { it.size > 1 }.associateBy { it.first().id }
    }

    /** Where a packet with this address goes: "g12" for subscribers, "n5" for a NAT, "r3" for a device itself, "i:VIDEO" for another network. */
    fun key(ip: String): String = byAddress[ip] ?: outside(Dest.entries.firstOrNull { it.host == ip } ?: Dest.REST)

    private val routers = HashMap<Int, Boolean>()
    fun isRouter(device: Int): Boolean = routers.getOrPut(device) { at(device, BlockType.ROUTES).any { far(it.id, "in") != null } }

    /** Next step of a packet: through which jack and whose MAC address it gets. [isDirect] is when no other router stands between. */
    data class Hop(val jack: String, val mac: String, val cost: Double, val target: Int, val isDirect: Boolean)

    private val hops = HashMap<String, Hop?>()

    /** The cheapest way from [device] to [key], through [via] when it is given. */
    fun hop(device: Int, key: String, via: String? = null): Hop? = hops.getOrPut("$device>$key>$via") { search(device, key, via) }

    /** [block] is the cable for subscribers: a block of them has many. */
    private class Mark(val block: Int, val jack: String, val router: Int?, val cost: Double)

    /** What the cable in [jack] leads to. An own channel is a cable between two points, its ends are passed through. */
    private fun reach(block: Int, jack: String): Triple<Int, Double, Int>? {
        var cost = 1.0
        var at = cable(block, jack) ?: return null
        repeat(8) {
            val b = blocks[at.second.block] ?: return null
            if (b.type != BlockType.TRUNK) return Triple(b.id, cost, if (b.type == BlockType.SUBSCRIBERS) at.first.id else b.id)
            at = cable(b.id, if (at.second.socket == "line") "far" else "line") ?: return null
            if (at.first.link != Link.LOCAL) cost += 1000 / at.first.speed
        }
        return null
    }

    private fun search(device: Int, key: String, via: String?): Hop? {
        val queue = java.util.PriorityQueue<Mark>(compareBy<Mark> { it.cost }.thenBy { it.jack }.thenBy { it.block })
        val seen = HashSet<Int>()
        val people = HashMap<Int, Int>()
        fun spread(ports: Block, mark: Mark?) = jacks(ports.id).forEach { j ->
            val ref = "${ports.id}:$j"
            if (mark == null && via != null && ref != via) return@forEach
            val (block, cost, far) = reach(ports.id, j) ?: return@forEach
            if (far != block) people[far] = block
            if (far !in seen) queue += Mark(far, mark?.jack ?: ref, mark?.router, (mark?.cost ?: 0.0) + cost)
        }
        boards(device).forEach { seen += it.id }
        boards(device).forEach { spread(it, null) }
        val id = key.drop(1).toIntOrNull()
        while (queue.isNotEmpty()) {
            val m = queue.poll() ?: break
            if (!seen.add(m.block)) continue
            val b = blocks.getValue(people[m.block] ?: m.block)
            val isThere = when (key[0]) {
                'g' -> m.block == id
                'u' -> b.id == id
                'n' -> b.type.isBoard && blocks[id]?.device == b.device
                'r' -> b.type.isBoard && b.device == id
                else -> false
            }
            if (isThere) return Hop(m.jack, when {
                m.router != null -> routerMac(m.router)
                b.type == BlockType.SUBSCRIBERS -> parties[m.block]?.let { mac(it) } ?: GATEWAY
                b.type.isBoard -> routerMac(b.device ?: 0)
                else -> GATEWAY
            }, m.cost, b.id, m.router == null)
            if (!b.type.isBoard) continue
            val next = Mark(b.id, m.jack, m.router ?: b.device?.takeIf { isRouter(it) }, m.cost)
            // Boards of one device work together.
            boards(b.device).forEach { p -> if (p.id == b.id || seen.add(p.id)) spread(p, next) }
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

    /** The processor that gets the packets for the device itself, past a list or a guard in front of it. */
    fun cpu(routes: Block): Block? {
        var at = far(routes.id, "self")?.second?.let { blocks[it.block] }
        repeat(5) {
            val b = at ?: return null
            if (b.type == BlockType.CPU) return b
            val out = b.type.sockets.firstOrNull { it.way == Way.OUT && !it.isSide } ?: return null
            at = far(b.id, out.id)?.second?.let { blocks[it.block] }
        }
        return null
    }

    fun speaker(routes: Block): Block? = cpu(routes)
        ?.let { far(it.id, "sessions")?.second?.let { e -> blocks[e.block] } }?.takeIf { it.type == BlockType.BGP }

    /** The first border router behind a cable, through switches if there are any. */
    private fun border(block: Int): Int? {
        val queue = ArrayDeque<Int>()
        val seen = HashSet<Int>()
        reach(block, "line")?.let { queue += it.first }
        while (queue.isNotEmpty()) {
            val b = blocks.getValue(queue.removeFirst())
            val device = b.device ?: continue
            if (!b.type.isBoard || !seen.add(device)) continue
            if (isSpeaker(device)) return device
            if (isRouter(device)) continue
            boards(device).forEach { p -> jacks(p.id).forEach { j -> reach(p.id, j)?.let { queue += it.first } } }
        }
        return null
    }

    val exits: List<Exit> by lazy {
        world.blocks.filter { it.type == BlockType.UPLINK || it.type == BlockType.SUBSCRIBERS && it.peer != null }.map { b ->
            val device = border(b.id)
            val session = device?.let { d -> at(d, BlockType.BGP).firstNotNullOfOrNull { it.setup.sessions[b.id] } }
            val needsSession = b.peer != null && b.peer.kind != Peer.Kind.TRANSIT
            val fault = when {
                (!world.isSite(b.place) || world.places.size == 1) && b.peer != null && world.events.any { it.kind == EventKind.OUTAGE && it.target == b.peer.ordinal && it.from <= world.time } -> Reason.OUTAGE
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
    fun exitFrom(device: Int, d: Dest, hears: Boolean, knowsFar: Boolean): Hop? = waysFrom(device, d, hears, knowsFar).firstOrNull()

    /** All equally good ways out, the first is the one that is taken without [BlockType.BALANCER]. */
    fun waysFrom(device: Int, d: Dest, hears: Boolean, knowsFar: Boolean): List<Hop> {
        val isWise = hears || knowsFar
        // A session tells that the neighbour is gone; a route written by hand goes on sending into the void.
        val known = exits.filter { it.session != null }.takeIf { isWise && it.isNotEmpty() } ?: exits
        val all = known.filter { (it.fault == null || it.fault == Reason.OUTAGE && it.session == null) && (it.carries(d) || it.isHijacked && d == Dest.REST && isWise) && (isWise || it.kind == Peer.Kind.TRANSIT) }
            .mapNotNull { e -> hop(device, "u${e.block.id}")?.takeIf { it.isDirect || knowsFar }?.let { e to it } }
        // A false route is more exact than the true one, so it wins whatever the preference.
        fun rank(e: Exit) = if (!isWise) 0 else if (e.isHijacked && d == Dest.REST) -1000 else -e.preference
        val sorted = all.sortedWith(compareBy({ (e, _) -> rank(e) }, { it.second.cost }, { it.first.block.id }))
        val (first, hop) = sorted.firstOrNull() ?: return emptyList()
        return sorted.filter { (e, h) -> rank(e) == rank(first) && h.cost == hop.cost }.map { it.second }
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
