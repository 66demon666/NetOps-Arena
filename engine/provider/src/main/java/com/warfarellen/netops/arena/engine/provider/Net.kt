package com.warfarellen.netops.arena.engine.provider

/**
 * Addresses and ways of the network: who has which address, which point has a router and through which jack a place is
 * nearest. Built once for one look at the network.
 */
class Net(val world: World) {
    private val ends = HashMap<End, Pair<Wire, End>>()
    val blocks: Map<Int, Block> = world.blocks.associateBy { it.id }
    private val byPlace: Map<Int, List<Block>> = world.blocks.groupBy { it.place }
    val subscribers: List<Block> = world.blocks.filter { it.type == BlockType.SUBSCRIBERS }
    private val order: Map<Int, Int> = subscribers.withIndex().associate { (i, b) -> b.id to i + 1 }
    private val nats: List<Block> = world.blocks.filter { it.type == BlockType.NAT }
    private val byAddress = HashMap<String, String>()

    init {
        world.wires.forEach { w -> ends[w.a] = w to w.b; ends[w.b] = w to w.a }
        subscribers.forEach { byAddress[ip(it)] = groupKey(it.id) }
        nats.forEach { byAddress[natIp(it.id)] = "n${it.id}" }
        world.places.forEach { byAddress[deviceIp(it.id)] = "r${it.id}" }
    }

    fun far(block: Int, socket: String): Pair<Wire, End>? = ends[End(block, socket)]
    fun at(place: Int, type: BlockType): List<Block> = byPlace[place].orEmpty().filter { it.type == type }

    /** A cable that carries something now. */
    fun cable(block: Int, jack: String): Pair<Wire, End>? = far(block, jack)?.takeIf { it.first.brokenUntil <= world.time }

    fun ip(subscribers: Block): String {
        val n = order.getValue(subscribers.id)
        val net = n % 250 + 1
        return when (subscribers.segment) {
            Segment.OFFICE -> "192.168.$net.10"
            Segment.SERVERS -> "198.19.$net.10"
            else -> "198.18.$net.10"
        }
    }

    fun mac(subscribers: Int): String = "02:00:0A:00:%02X:10".format(order.getValue(subscribers) % 256)

    /** Where a packet with this address goes: "g12" for subscribers, "n5" for a NAT, "r3" for a router itself, "internet" for the rest. */
    fun key(ip: String): String = byAddress[ip] ?: INTERNET

    private val routers = HashMap<Int, Boolean>()
    fun isRouter(place: Int): Boolean = routers.getOrPut(place) { at(place, BlockType.ROUTES).any { far(it.id, "in") != null } }

    /** Next step of a packet: through which jack and whose MAC address it gets. */
    data class Hop(val jack: String, val mac: String, val cost: Double, val target: Int)

    private val hops = HashMap<String, Hop?>()

    /** The cheapest way from [place] to [key], through [via] when it is given. */
    fun hop(place: Int, key: String, via: String? = null): Hop? = hops.getOrPut("$place>$key>$via") { search(place, key, via) }

    private class Mark(val block: Int, val jack: String, val router: Int?, val cost: Double)

    private fun search(place: Int, key: String, via: String?): Hop? {
        val queue = java.util.PriorityQueue<Mark>(compareBy<Mark> { it.cost }.thenBy { it.jack }.thenBy { it.block })
        val seen = HashSet<Int>()
        fun spread(ports: Block, mark: Mark?) {
            BlockType.JACKS.forEach { j ->
                val ref = "${ports.id}:$j"
                if (mark == null && via != null && ref != via) return@forEach
                val (wire, far) = cable(ports.id, j) ?: return@forEach
                if (far.block in seen) return@forEach
                val cost = (mark?.cost ?: 0.0) + 1 + if (wire.link == Link.LOCAL) 0.0 else 1000 / wire.speed
                queue += Mark(far.block, mark?.jack ?: ref, mark?.router, cost)
            }
        }
        at(place, BlockType.PORTS).forEach { seen += it.id }
        at(place, BlockType.PORTS).forEach { spread(it, null) }
        while (queue.isNotEmpty()) {
            val m = queue.poll() ?: break
            if (!seen.add(m.block)) continue
            val b = blocks.getValue(m.block)
            val isThere = when (key[0]) {
                'g' -> b.type == BlockType.SUBSCRIBERS && groupKey(b.id) == key
                'n' -> b.type == BlockType.PORTS && blocks[key.drop(1).toIntOrNull()]?.place == b.place && b.place != place && b.type == BlockType.PORTS
                'r' -> b.type == BlockType.PORTS && "r${b.place}" == key
                else -> b.type == BlockType.INTERNET
            } && !(key == INTERNET && b.type != BlockType.INTERNET)
            if (isThere) return Hop(m.jack, when {
                m.router != null -> routerMac(m.router)
                b.type == BlockType.SUBSCRIBERS -> mac(b.id)
                b.type == BlockType.PORTS -> routerMac(b.place)
                else -> GATEWAY
            }, m.cost, b.id)
            if (b.type != BlockType.PORTS) continue
            val next = Mark(b.id, m.jack, m.router ?: b.place.takeIf { isRouter(it) }, m.cost)
            // Boards of one point work together.
            at(b.place, BlockType.PORTS).forEach { p -> if (p.id == b.id || seen.add(p.id)) spread(p, next) }
        }
        return null
    }

    /** Where a flow that begins in the internet enters the network: the exit and the MAC address of the first receiver. */
    fun entry(key: String): Pair<Block, String>? = world.blocks.filter { it.type == BlockType.INTERNET }.mapNotNull { b ->
        val ports = cable(b.id, "line")?.second?.block?.let { blocks[it] } ?: return@mapNotNull null
        if (isRouter(ports.place)) Triple(b, routerMac(ports.place), if (key == "r${ports.place}") 0.0 else hop(ports.place, key)?.cost ?: return@mapNotNull null)
        else hop(ports.place, key)?.let { Triple(b, it.mac, it.cost) }
    }.minWithOrNull(compareBy({ it.third }, { it.first.id }))?.let { it.first to it.second }

    companion object {
        const val INTERNET = "internet"
        /** The common virtual address of the gateway, as VRRP has it. Every router and the internet exit answer to it. */
        const val GATEWAY = "00:00:5E:00:01:01"
        const val BROADCAST = "FF:FF:FF:FF:FF:FF"
        const val INTERNET_HOST = "192.0.2.80"
        const val ATTACKER = "198.51.100.66"

        fun groupKey(block: Int) = "g$block"
        fun natIp(block: Int) = "203.0.${113 + block / 250}.${block % 250 + 1}"
        fun deviceIp(place: Int) = "203.1.${113 + place / 250}.${place % 250 + 1}"
        fun routerMac(place: Int) = "02:00:0F:00:00:%02X".format(place % 256)
        fun isPrivate(ip: String) = ip.startsWith("192.168.") || ip.startsWith("10.")
    }
}
