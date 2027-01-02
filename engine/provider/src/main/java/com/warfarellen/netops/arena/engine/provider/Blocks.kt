package com.warfarellen.netops.arena.engine.provider

/** How a socket is used: [LINE] is a physical jack and takes a cable with both directions, the others are processes inside a device. */
enum class Way { IN, OUT, LINE }

/** [isSide] marks an outlet for packets the block could not serve: it is drawn apart, and a loss there has a reason of its own. */
data class Socket(val id: String, val way: Way, val isSide: Boolean = false)

private fun line(id: String) = Socket(id, Way.LINE)
private fun into(id: String) = Socket(id, Way.IN)
private fun out(id: String) = Socket(id, Way.OUT)
private fun side(id: String) = Socket(id, Way.OUT, isSide = true)

/**
 * Blocks of the game. [speed] is Mbit/s of the first level, 0 for blocks that do not limit anything; [price] is the price
 * of the first level. Names and explanations are in the resources of the app.
 */
enum class BlockType(val sockets: List<Socket>, val speed: Double, val price: Double, val research: Research? = null) {
    SUBSCRIBERS(listOf(line("line")), 0.0, 0.0),
    /** End of a cable from another network on the cross panel of a point, see [Peer]. Its speed is that of the ordered port. */
    UPLINK(listOf(line("line")), 100.0, 60.0),
    /** End of an own channel to another point. */
    TRUNK(listOf(line("line"), line("far")), 0.0, 0.0),
    PORTS(listOf(line("j1"), line("j2"), line("j3"), line("j4"), line("j5"), line("j6"), into("tx"), out("rx"), out("mirror")), 400.0, 40.0),
    COPY(listOf(into("in"), out("all")), 800.0, 10.0),
    DROP(listOf(into("in")), 0.0, 5.0),
    MAC(listOf(into("in"), out("found"), side("unknown")), 800.0, 60.0, Research.SWITCHING),
    VLAN(listOf(into("in"), out("own"), side("foreign")), 800.0, 90.0, Research.VLAN),
    QUEUE(listOf(into("in"), out("out"), side("over")), 400.0, 80.0, Research.QUEUES),
    ROUTES(listOf(into("in"), out("route"), side("none"), side("self")), 600.0, 220.0, Research.ROUTING),
    ARP(listOf(into("in"), out("known"), side("unknown")), 800.0, 90.0, Research.ROUTING),
    REWRITE(listOf(into("in"), out("ready"), side("expired")), 800.0, 90.0, Research.ROUTING),
    NAT(listOf(into("outside"), into("inside"), out("toInside"), out("toOutside"), side("none")), 500.0, 300.0, Research.NAT),
    ACL(listOf(into("in"), out("permit"), side("deny")), 600.0, 160.0, Research.ACL),
    CPU(listOf(into("in"), out("sessions")), 20.0, 150.0, Research.ROUTING),
    /** Sessions with other networks. It works behind a processor that the route table feeds. */
    BGP(listOf(into("in")), 0.0, 260.0, Research.OWN_AS),
    CLASSIFIER(listOf(into("in"), out("urgent"), out("important"), out("normal")), 800.0, 140.0, Research.PRIORITY),
    SCHEDULER(listOf(into("urgent"), into("important"), into("normal"), out("out"), side("over")), 400.0, 200.0, Research.PRIORITY),
    LIMITER(listOf(into("in"), out("ok"), side("over")), 800.0, 130.0, Research.LIMITER),
    ANALYZER(listOf(into("in")), 100.0, 70.0),
    CACHE(listOf(into("in"), out("miss"), out("hit")), 400.0, 450.0, Research.CACHE),
    CRYPTO(listOf(into("in"), out("out")), 200.0, 350.0, Research.CRYPTO),
    BALANCER(listOf(into("in"), out("a"), out("b")), 2000.0, 180.0, Research.BALANCER);

    fun socket(id: String): Socket? = sockets.firstOrNull { it.id == id }
    /** Stands in a point itself: people and the ends of cables from outside. Everything else lives inside a device. */
    val isOnPanel: Boolean get() = this == SUBSCRIBERS || this == UPLINK || this == TRUNK

    /** Speed at [level]; a level adds 60%. */
    fun speedAt(level: Int): Double = speed * Math.pow(1.6, level - 1.0)

    /** Price of the step from [level] to the next one; level 0 is the purchase. It grows faster than the speed, so a better scheme beats a faster one. */
    fun priceAt(level: Int): Double = if (level <= 0) price else price * 0.75 * Math.pow(2.2, level.toDouble())

    /** How many records the table of the block holds at [level]. */
    fun recordsAt(level: Int): Int = when (this) {
        MAC -> 128
        ARP -> 96
        NAT -> 160
        else -> 0
    }.let { (it * Math.pow(1.8, level - 1.0)).toInt() }

    companion object {
        const val MAX_LEVEL = 20
        val JACKS = PORTS.sockets.filter { it.way == Way.LINE }.map { it.id }
    }
}

enum class Branch { SWITCHING, ROUTING, EXTERNAL, QUALITY, PROTECTION }

/** What the player can find out. Every branch can be taken at once, inside a branch a step needs the one before it. */
enum class Research(val branch: Branch, val cost: Int, val needs: String? = null) {
    SWITCHING(Branch.SWITCHING, 15),
    VLAN(Branch.SWITCHING, 60, "SWITCHING"),
    LOOP_GUARD(Branch.SWITCHING, 140, "VLAN"),
    FIBRE(Branch.SWITCHING, 260, "VLAN"),
    ROUTING(Branch.ROUTING, 80),
    NAT(Branch.ROUTING, 120, "ROUTING"),
    DYNAMIC(Branch.ROUTING, 300, "NAT"),
    BALANCER(Branch.ROUTING, 420, "DYNAMIC"),
    QUEUES(Branch.QUALITY, 30),
    PRIORITY(Branch.QUALITY, 150, "QUEUES"),
    LIMITER(Branch.QUALITY, 220, "PRIORITY"),
    CACHE(Branch.QUALITY, 380, "LIMITER"),
    ACL(Branch.PROTECTION, 70),
    CRYPTO(Branch.PROTECTION, 280, "ACL"),
    /** An own number and own addresses: a second operator, BGP. */
    OWN_AS(Branch.EXTERNAL, 130, "ROUTING"),
    EXCHANGE(Branch.EXTERNAL, 220, "OWN_AS"),
    PRIVATE_PEERING(Branch.EXTERNAL, 340, "EXCHANGE"),
    RESALE(Branch.EXTERNAL, 420, "EXCHANGE");

    val before: Research? get() = needs?.let { valueOf(it) }
}
