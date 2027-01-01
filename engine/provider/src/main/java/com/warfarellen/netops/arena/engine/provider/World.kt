package com.warfarellen.netops.arena.engine.provider

/** One line of an access list. The first line that fits decides; what fits no line is denied, like in a real device. */
data class Rule(val match: Match, val isPermit: Boolean) {
    enum class Match { ANY, PORT_445, PORT_23, ATTACKER_NET, PRIVATE_SOURCE, VOICE }
}

/** Settings of a block. Each type reads only its own. */
data class Setup(
    /** VLAN block: number of the VLAN by jack "portsBlock:jack". A jack that is not here is a trunk. */
    val vlans: Map<String, Int> = emptyMap(),
    val rules: List<Rule> = listOf(Rule(Rule.Match.ANY, true)),
    /** Route table: jack "portsBlock:jack" by destination, see [Net.key]. */
    val routes: Map<String, String> = emptyMap(),
    val isAuto: Boolean = false,
    /** Limiter: Mbit/s for one source. */
    val limit: Int = 50,
    /** Queue and scheduler: let out no more than this, Mbit/s, 0 for their own speed. */
    val shape: Int = 0
)

data class Block(
    val id: Int,
    val type: BlockType,
    /** Point of presence the block stands in. */
    val place: Int,
    /** Left top corner on the canvas. */
    val x: Float,
    val y: Float,
    val level: Int = 1,
    val setup: Setup = Setup(),
    /** Own device the block is folded into. */
    val device: Int? = null,
    val segment: Segment? = null
) {
    val speed: Double get() = type.speedAt(level)
    /** Speed with the limit the player has set. */
    val capacity: Double get() = if (setup.shape > 0) minOf(setup.shape.toDouble(), speed) else speed
}

data class End(val block: Int, val socket: String)

enum class Link {
    /** Inside a point of presence: a process in a device or a short cable. Costs nothing. */
    LOCAL,
    /** Rented channel between points: cheap to start, expensive to keep. */
    LEASED,
    /** Own fibre: the opposite. */
    FIBRE
}

data class Wire(val id: Int, val a: End, val b: End, val link: Link = Link.LOCAL, val level: Int = 1, /** Second of the game when a cut cable works again. */ val brokenUntil: Long = 0) {
    fun other(block: Int, socket: String): End? = when {
        a.block == block && a.socket == socket -> b
        b.block == block && b.socket == socket -> a
        else -> null
    }

    val speed: Double get() = when (link) {
        Link.LOCAL -> Double.MAX_VALUE
        Link.LEASED -> 100.0 * Math.pow(1.6, level - 1.0)
        Link.FIBRE -> 1000.0 * Math.pow(2.0, level - 1.0)
    }
}

enum class Segment { FLATS, OFFICE, SERVERS }

enum class PlaceKind(val segments: List<Segment>, val slots: Int, val price: Double, val rent: Double, val market: Int) {
    /** A cabinet in a house. */
    CABINET(listOf(Segment.FLATS), 10, 150.0, 0.25, 40),
    /** A node of a district. */
    DISTRICT(listOf(Segment.FLATS, Segment.OFFICE), 18, 900.0, 1.6, 60),
    /** A data centre: servers of clients, cheaper internet. */
    DATACENTER(listOf(Segment.SERVERS), 26, 3200.0, 6.0, 30),
    /** The place of a client who has ordered a job. No rent, its blocks are the client's. */
    CLIENT(listOf(Segment.OFFICE), 14, 0.0, 0.0, 30)
}

data class Place(val id: Int, val kind: PlaceKind, val name: String, val x: Float, val y: Float, val level: Int = 1) {
    val slots: Int get() = kind.slots + (level - 1) * (kind.slots * 2 / 5)
    val rent: Double get() = kind.rent * Math.pow(1.7, level - 1.0)
    /** How many subscribers live around. */
    val market: Int get() = (kind.market * Math.pow(1.7, level - 1.0)).toInt()
    val priceOfNext: Double get() = (if (kind == PlaceKind.CABINET) 260.0 else kind.price * 0.8) * Math.pow(2.0, level - 1.0)
    val width: Float get() = WIDTH + (level - 1) * 130f
    val height: Float get() = HEIGHT + (level - 1) * 100f

    fun holds(px: Float, py: Float): Boolean = px >= x && py >= y && px <= x + width && py <= y + height

    companion object {
        const val WIDTH = 1180f
        const val HEIGHT = 760f
        const val MAX_LEVEL = 6
    }
}

/** An own device: several blocks drawn as one. */
data class Device(val id: Int, val name: String, val place: Int, val x: Float, val y: Float)

/** A saved scheme that can be built again with one tap. It survives a move to a new city. */
data class Blueprint(val name: String, val blocks: List<Block>, val wires: List<Wire>) {
    val price: Double get() = blocks.sumOf { b -> (0 until b.level).sumOf { b.type.priceAt(it) } }
}

/** Subscribers of one block: how many there are and how content they are. */
data class Group(val block: Int, val count: Double, val mood: Double = 0.7)

/** A breakdown a group suffers from: it becomes a proof of skill when the player repairs it. */
data class Trouble(val block: Int, val reason: Reason, val since: Long, val editsAt: Int)

enum class EventKind { VIRAL, ATTACK, ATTACK_DEVICE, CUT }

/** [target] is a block for an attack and a wire for a cut. */
data class Event(val kind: EventKind, val from: Long, val until: Long, val target: Int = 0, val power: Double = 1.0)

/** Changes the economy of one city. */
enum class City(val rent: Double, val flats: Double, val office: Double, val link: Double) {
    HOME(1.0, 1.0, 1.0, 1.0),
    /** Expensive floors, many offices. */
    CAPITAL(1.5, 1.0, 1.5, 1.0),
    /** Many flats, few offices. */
    SUBURB(0.75, 1.3, 0.7, 1.0),
    /** Long distances between points. */
    NORTH(0.9, 1.15, 1.2, 1.8)
}

/** The whole game. Everything the player can change goes through [Provider], which returns a new one. */
data class World(
    /** Seconds the network has worked. */
    val time: Long = 0,
    val money: Double = 0.0,
    val points: Double = 0.0,
    /** All money earned in this city, a measure for orders and for a new city. */
    val earned: Double = 0.0,
    val places: List<Place> = emptyList(),
    val blocks: List<Block> = emptyList(),
    val wires: List<Wire> = emptyList(),
    val devices: List<Device> = emptyList(),
    val groups: List<Group> = emptyList(),
    val research: Set<Research> = emptySet(),
    val blueprints: List<Blueprint> = emptyList(),
    val events: List<Event> = emptyList(),
    val orders: List<Order> = emptyList(),
    val troubles: List<Trouble> = emptyList(),
    val city: City = City.HOME,
    /** Stars of earlier cities: 10% more income for each. */
    val stars: Int = 0,
    val cities: Int = 1,
    val ordersDone: Int = 0,
    val nextId: Int = 1,
    /** Grows with every change of the scheme made by the player. */
    val edits: Int = 0,
    val seed: Long = 1,
    /** Clock time of the last step, for the income of a closed app. */
    val lastWall: Long = 0
) {
    fun block(id: Int): Block? = blocks.firstOrNull { it.id == id }
    fun place(id: Int): Place? = places.firstOrNull { it.id == id }
    fun group(block: Int): Group? = groups.firstOrNull { it.block == block }
    fun has(r: Research?): Boolean = r == null || r in research
    fun used(place: Int): Int = blocks.count { it.place == place && !it.type.isOwnedByPlace }
    fun wireAt(block: Int, socket: String): Wire? = wires.firstOrNull { it.other(block, socket) != null }

    /** Evening peak: from 0.7 at night to 1.3 in the evening, one day takes ten minutes. */
    val peak: Double get() = 1.0 + 0.3 * Math.sin(2 * Math.PI * (time % DAY) / DAY - Math.PI / 2)

    /** Hour of the day shown to the player: the peak is at 20:00. */
    val hour: Int get() = (((time % DAY) * 24 / DAY + 8) % 24).toInt()

    companion object {
        const val DAY = 600L
    }
}
