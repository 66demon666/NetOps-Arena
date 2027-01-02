package com.warfarellen.netops.arena.engine.provider

/** How a socket is used: [LINE] is a physical jack and takes a cable with both directions, the others are processes inside a device. */
enum class Way { IN, OUT, LINE }

/** [isSide] marks an outlet for packets the block could not serve: it is drawn apart, and a loss there has a reason of its own. */
data class Socket(val id: String, val way: Way, val isSide: Boolean = false)

private fun line(id: String) = Socket(id, Way.LINE)
private fun into(id: String) = Socket(id, Way.IN)
private fun out(id: String) = Socket(id, Way.OUT)
private fun board(fast: Int) = (1..fast).map { line("u$it") } + listOf(into("tx"), out("rx"), out("mirror"))
private fun side(id: String) = Socket(id, Way.OUT, isSide = true)

/**
 * Blocks of the game. [speed] is Mbit/s of the first level, 0 for blocks that do not limit anything; [price] is the price
 * of the first level. Names and explanations are in the resources of the app.
 */
enum class BlockType(val sockets: List<Socket>, val speed: Double, val price: Double, val research: Research? = null,
    /** Board: number and speed of access ports "a1", "a2"..., number and speed of fast ports "u1"..., for cables to other devices and networks. */
    val access: Int = 0, val accessSpeed: Double = 0.0, val fast: Int = 0, val fastSpeed: Double = 0.0) {
    SUBSCRIBERS(listOf(line("line")), 0.0, 0.0),
    /** End of a cable from another network on the cross panel of a point, see [Peer]. Its speed is that of the ordered port. */
    UPLINK(listOf(line("line")), 100.0, 60.0),
    /** End of an own channel to another point. */
    TRUNK(listOf(line("line"), line("far")), 0.0, 0.0),
    PORTS(board(4), 400.0, 40.0, null, 24, 100.0, 4, 1000.0),
    PORTS48(board(4), 1000.0, 150.0, Research.VLAN, 48, 1000.0, 4, 10_000.0),
    /** Gathers other devices: every port is fast. */
    AGGREGATION(board(0), 4000.0, 420.0, Research.FIBRE, 12, 10_000.0),
    /** One port and one fibre for 32 flats: a splitter in the house shares the light. */
    PON(board(2), 1600.0, 260.0, Research.PON, 8, 1000.0, 2, 10_000.0),
    COPY(listOf(into("in"), out("all")), 800.0, 10.0),
    /** Only in games saved before 1.1 beta got its pipeline. */
    DROP(listOf(into("in")), 0.0, 5.0),
    MAC(listOf(into("in"), out("found"), side("unknown")), 800.0, 60.0, Research.SWITCHING),
    VLAN(listOf(into("in"), out("own"), side("foreign")), 800.0, 90.0, Research.VLAN),
    /** Only in old games: every port has its queue in the [MMU] now. */
    QUEUE(listOf(into("in"), out("out"), side("over")), 400.0, 80.0, Research.QUEUES),
    ROUTES(listOf(into("in"), out("route"), side("none"), side("self"), side("bridge")), 600.0, 220.0, Research.ROUTING),
    ARP(listOf(into("in"), out("known"), side("unknown")), 800.0, 90.0, Research.ROUTING),
    REWRITE(listOf(into("in"), out("ready"), side("expired")), 800.0, 90.0, Research.ROUTING),
    NAT(listOf(into("outside"), into("inside"), out("toInside"), out("toOutside"), side("none")), 500.0, 300.0, Research.NAT),
    ACL(listOf(into("in"), out("permit"), side("deny")), 600.0, 160.0, Research.ACL),
    CPU(listOf(into("in"), out("sessions")), 20.0, 150.0, Research.ROUTING),
    /** Sessions with other networks. It works behind a processor that the route table feeds. */
    BGP(listOf(into("in")), 0.0, 260.0, Research.OWN_AS),
    CLASSIFIER(listOf(into("in"), out("urgent"), out("important"), out("normal")), 800.0, 140.0, Research.PRIORITY),
    /** Memory with the queues of all ports of the device. Every device has it, its level is the size of the memory. */
    MMU(listOf(into("in"), out("out")), 0.0, 120.0),
    /** Drops a few packets before the queue is full, so that senders slow down in time. */
    WRED(listOf(into("in"), out("out"), side("early")), 0.0, 110.0, Research.QUEUES),
    /** Makes several cables between two devices one wide cable. */
    LACP(listOf(into("in"), out("out")), 0.0, 100.0, Research.LACP),
    /** Lets only so much of every kind to the processor, see [Control]. */
    COPP(listOf(into("in"), out("out"), side("over")), 0.0, 90.0, Research.COPP),
    /** Three queues on every port instead of one, and who goes first. */
    SCHEDULER(listOf(into("in"), out("out")), 0.0, 200.0, Research.PRIORITY),
    LIMITER(listOf(into("in"), out("ok"), side("over")), 800.0, 130.0, Research.LIMITER),
    ANALYZER(listOf(into("in")), 100.0, 70.0),
    CACHE(listOf(into("in"), out("miss"), out("hit")), 400.0, 450.0, Research.CACHE),
    CRYPTO(listOf(into("in"), out("out")), 200.0, 350.0, Research.CRYPTO),
    /** The route table uses all equally good ways at once (ECMP). */
    BALANCER(emptyList(), 0.0, 180.0, Research.BALANCER);

    fun socket(id: String): Socket? = sockets.firstOrNull { it.id == id } ?: when {
        isBoard && id.startsWith("a") && id.drop(1).toIntOrNull()?.let { it in 1..access } == true -> line(id)
        this == SUBSCRIBERS && id.startsWith("line:") -> line(id)
        else -> null
    }
    /** A board of ports: the only blocks that are seen on the front panel. */
    val isBoard: Boolean get() = access > 0
    /** Lines that many subscribers share come to this board: fibres with a splitter, or switches in the rows of a data centre. */
    fun takesShared(s: Segment?): Boolean = this == PON && s == Segment.FLATS || this == AGGREGATION && s == Segment.SERVERS
    /** Stands in a point itself: people and the ends of cables from outside. Everything else lives inside a device. */
    val isOnPanel: Boolean get() = this == SUBSCRIBERS || this == UPLINK || this == TRUNK

    /** Not built any more. */
    val isRetired: Boolean get() = this == DROP || this == QUEUE
    val isUpgradable: Boolean get() = speed > 0 || this == MMU

    /** Speed at [level]; a level adds 60%. */
    fun speedAt(level: Int): Double = speed * Math.pow(1.6, level - 1.0)

    /** Price of the step from [level] to the next one; level 0 is the purchase. It grows faster than the speed, so a better scheme beats a faster one. */
    fun priceAt(level: Int): Double = if (level <= 0) (if (this == MMU) 0.0 else price) else price * 0.75 * Math.pow(2.2, level.toDouble())

    /** How many records the table of the block holds at [level]. */
    fun recordsAt(level: Int): Int = when (this) {
        MAC -> 128
        ARP -> 96
        NAT -> 160
        else -> 0
    }.let { (it * Math.pow(1.8, level - 1.0)).toInt() }

    /** KB of the memory for bursts at [level]. */
    fun memoryAt(level: Int): Double = if (this == MMU) 2048 * Math.pow(1.6, level - 1.0) else 0.0

    companion object {
        const val MAX_LEVEL = 20
    }
}

enum class Branch { SWITCHING, ROUTING, EXTERNAL, QUALITY, PROTECTION }

/** What the player can find out. Every branch can be taken at once, inside a branch a step needs the one before it. */
enum class Research(val branch: Branch, val cost: Int, val needs: String? = null) {
    SWITCHING(Branch.SWITCHING, 15),
    VLAN(Branch.SWITCHING, 60, "SWITCHING"),
    LOOP_GUARD(Branch.SWITCHING, 140, "VLAN"),
    LACP(Branch.SWITCHING, 110, "VLAN"),
    FIBRE(Branch.SWITCHING, 260, "VLAN"),
    /** Optical lines with splitters. */
    PON(Branch.SWITCHING, 200, "VLAN"),
    ROUTING(Branch.ROUTING, 80),
    NAT(Branch.ROUTING, 120, "ROUTING"),
    DYNAMIC(Branch.ROUTING, 300, "NAT"),
    BALANCER(Branch.ROUTING, 420, "DYNAMIC"),
    QUEUES(Branch.QUALITY, 30),
    PRIORITY(Branch.QUALITY, 150, "QUEUES"),
    LIMITER(Branch.QUALITY, 220, "PRIORITY"),
    CACHE(Branch.QUALITY, 380, "LIMITER"),
    ACL(Branch.PROTECTION, 70),
    COPP(Branch.PROTECTION, 120, "ACL"),
    CRYPTO(Branch.PROTECTION, 280, "ACL"),
    /** An own number and own addresses: a second operator, BGP. */
    OWN_AS(Branch.EXTERNAL, 130, "ROUTING"),
    EXCHANGE(Branch.EXTERNAL, 220, "OWN_AS"),
    PRIVATE_PEERING(Branch.EXTERNAL, 340, "EXCHANGE"),
    RESALE(Branch.EXTERNAL, 420, "EXCHANGE");

    val before: Research? get() = needs?.let { valueOf(it) }
}
