package com.warfarellen.netops.arena.engine.provider

/** One line of an access list. The first line that fits decides; what fits no line is denied, like in a real device. */
data class Rule(val match: Match, val isPermit: Boolean) {
    enum class Match { ANY, PORT_445, PORT_23, ATTACKER_NET, PRIVATE_SOURCE, VOICE }
}

/** Kinds of packets for the processor of a device. */
enum class Control {
    /** BGP and OSPF: without them the sessions fall. */
    ROUTING, ARP,
    /** Management, pings and everything strangers send. */
    OTHER
}

/** Settings of a block. Each type reads only its own. */
data class Setup(
    /** VLAN block: number of the VLAN by jack "board:jack". A jack that is not here is a trunk. */
    val vlans: Map<String, Int> = emptyMap(),
    val rules: List<Rule> = listOf(Rule(Rule.Match.ANY, true)),
    /** Route table: jack "board:jack" by destination, see [Net.key]. */
    val routes: Map<String, String> = emptyMap(),
    val isAuto: Boolean = false,
    /** Limiter: Mbit/s for one source. */
    val limit: Int = 50,
    /** Scheduler: give the subscribers no more than this from other networks, Mbit/s, so that the queue is here and not at the operator. 0 is off. */
    val shape: Int = 0,
    /** Uplink with a tariff: Mbit/s that are paid whether used or not, 0 for the whole port. */
    val commit: Int = 0,
    /** BGP: agreement with every neighbour by the block its cable comes to. There is no session with a neighbour that is not here. */
    val sessions: Map<Int, Session> = emptyMap(),
    /** MMU: KB of memory every port has for itself, and how much of the free rest one queue may take. */
    val reserve: Int = 8,
    val alpha: Double = 1.0,
    /** Scheduler: shares of 60, 30 and 10 percent instead of strict order. */
    val isWeighted: Boolean = false,
    /** Protection of the processor: Mbit/s for every kind, see [limitOf]. */
    val guard: Map<Control, Int> = emptyMap(),
    /** Board: access ports the player has switched off. */
    val off: Set<Int> = emptySet()
) {
    fun limitOf(c: Control): Int = guard[c] ?: GUARD
    companion object { const val GUARD = 5 }
}

data class Block(
    val id: Int,
    val type: BlockType,
    /** Point of presence the block stands in. */
    val place: Int,
    val level: Int = 1,
    val setup: Setup = Setup(),
    /** Device the block is in, null for what stands in the point itself. */
    val device: Int? = null,
    val segment: Segment? = null,
    /** The other network at the end of the cable. Null for the operator of a client, about whom nothing is known. */
    val peer: Peer? = null,
    /** Board: burnt ports. */
    val dead: Set<Int> = emptySet(),
    /** Cell of the left top corner on the drawing of the device, see [Flowchart]. */
    val col: Int = 0, val row: Int = 0,
    /** Part of the speed that is left in the heat, see [Heat]. */
    val pace: Double = 1.0
) {
    val speed: Double get() = speedAt(level) * pace
    fun speedAt(level: Int): Double = if (type == BlockType.UPLINK && peer != null) peer.speedAt(level) else type.speedAt(level)
    /** People of the point itself, who came with it. A provider that buys from us has signed a contract. */
    val isNative: Boolean get() = type == BlockType.SUBSCRIBERS && peer == null
    /** Access ports that work. */
    fun isAlive(port: Int): Boolean = port !in setup.off && port !in dead
}

data class End(val block: Int, val socket: String)

enum class Link {
    /** Inside a point of presence: a way between blocks of a device or a short cable. Costs nothing. */
    LOCAL,
    /** Rented channel between points: cheap to start, expensive to keep. */
    LEASED,
    /** Own fibre: the opposite. */
    FIBRE
}

data class Wire(val id: Int, val a: End, val b: End, val link: Link = Link.LOCAL, val level: Int = 1, /** Second of the game when a cut cable works again. */ val brokenUntil: Long = 0,
    /** Access ports of the board the cable takes: one for a device, many for a bundle that goes to flats. */ val ports: List<Int> = emptyList(),
    /** What is in the fast ports at the ends. */ val module: Module? = null,
    /** Patch cords that were thrown in without order: they hang in front of the rack whatever organizers there are. */ val isLoose: Boolean = false,
    /** Crossings of the city, see [Streets], or cells of a building, see [Floor], the cable goes through. */ val path: List<Int> = emptyList(),
    /** It hangs on poles instead of lying in a duct. */ val isPole: Boolean = false,
    /** A bad splice: the line works at half of its speed until it is made anew. */ val isFlawed: Boolean = false) {
    fun other(block: Int, socket: String): End? = when {
        a.block == block && a.socket == socket -> b
        b.block == block && b.socket == socket -> a
        else -> null
    }

    val speed: Double get() = when (link) {
        Link.LOCAL -> Double.MAX_VALUE
        Link.LEASED -> 100.0 * Math.pow(1.6, level - 1.0)
        Link.FIBRE -> 1000.0 * Math.pow(2.0, level - 1.0) * if (isFlawed) 0.5 else 1.0
    }
}

/** What is put into a fast port. [reach] is in metres. */
enum class Module(val reach: Int, val price: Double) {
    /** A short copper cord with plugs on both ends: only inside one rack or to the next one. */
    COPPER(7, 4.0),
    /** Cheap light for a building. */
    MULTIMODE(300, 9.0),
    /** A laser for the city. What comes from an operator is always this fibre. */
    SINGLEMODE(10_000, 16.0)
}

enum class Segment {
    FLATS, OFFICE, SERVERS,
    /** A small provider that gets the whole internet from us. */
    ISP
}

/** [units] is the height of the rack at every level. */
enum class PlaceKind(val segments: List<Segment>, val units: List<Int>, val price: Double, val rent: Double) {
    /** A cabinet in a house. */
    CABINET(listOf(Segment.FLATS), listOf(6, 9, 12, 15, 15, 15), 150.0, 0.25),
    /** A node of a district: private houses and offices. */
    DISTRICT(listOf(Segment.FLATS, Segment.OFFICE), listOf(18, 24, 30, 36, 42, 42), 900.0, 1.6),
    /** A data centre: servers of clients, cheaper internet. */
    DATACENTER(listOf(Segment.SERVERS), listOf(24, 42, 42, 42, 42, 42), 1600.0, 3.5),
    /** A big object: a factory, a hospital. Its main node has a rack, more cabinets stand where copper does not reach, see [Floor]. */
    PLANT(listOf(Segment.OFFICE), listOf(15, 24, 42, 42, 42, 42), 1500.0, 1.0),
    /** A cabinet inside a big object. */
    CLOSET(listOf(Segment.OFFICE), listOf(9, 15, 24, 24, 24, 24), 120.0, 0.05),
    /** The place of a client who has ordered a job. No rent, its blocks are the client's. */
    CLIENT(listOf(Segment.OFFICE), listOf(18), 0.0, 0.0)
}

/** [x] and [y] are the left top corner of the card of the point on the map of the city. */
data class Place(val id: Int, val kind: PlaceKind, val name: String, val x: Float, val y: Float, val level: Int = 1,
    /** Floors, streets or rows with a cable, by the number of the [Zone]. */ val laid: Map<Int, Cable> = emptyMap(),
    /** The lines of a district are closed into a ring: a dug place leaves the other way. */ val isRing: Boolean = false,
    /** What stands in the rack beside devices. */ val gear: List<Gear> = emptyList(),
    /** Inputs of power: A, or A and B. */ val inputs: Int = 1,
    /** What the big object is, also for its cabinets. */ val hall: Hall? = null,
    /** The object the cabinet stands in. */ val parent: Int? = null,
    /** Cell of the building the node stands in. */ val cell: Int = 0,
    /** Cables from this node to the rooms. */ val runs: List<Run> = emptyList(),
    /** Trays of a big object: how many stand in a cell one above another. */ val trays: Map<Int, Int> = emptyMap()) {
    val units: Int get() = kind.units[(level - 1).coerceIn(kind.units.indices)]
    val rent: Double get() = kind.rent * Math.pow(1.7, level - 1.0) + (inputs - 1) * Power.INPUT_RENT
    val priceOfNext: Double get() = (if (kind == PlaceKind.CABINET) 260.0 else kind.price * 0.8) * Math.pow(2.0, level - 1.0)

    companion object {
        const val WIDTH = 220f
        const val HEIGHT = 132f
        const val MAX_LEVEL = 6
    }
}

/** The case of a device: how many blocks fit into it and how many units it takes in the rack. Every unit of its front holds one board of ports. */
enum class Chassis(val slots: Int, val units: Int, val price: Double) { SMALL(6, 1, 30.0), MEDIUM(12, 2, 90.0), LARGE(20, 4, 240.0) }

/** A device in a rack. What it does is decided by the blocks inside, see [Kind]. [unit] is its lowest unit, counted from 1 at the bottom. */
data class Device(val id: Int, val name: String, val place: Int, val unit: Int, val size: Chassis = Chassis.SMALL,
    /** Inputs its power cords are plugged into, 0 is A: one cord for every power supply. */ val feeds: List<Int> = listOf(0),
    /** It has no power now, see [Power]. */ val isOff: Boolean = false) {
    /** Power supplies that may be put in. */
    val supplies: Int get() = feeds.size
    companion object { const val SUPPLIES = 2; const val SUPPLY_PRICE = 45.0 }
}

/** A saved scheme that can be built again with one tap. It survives a move to a new city. */
data class Blueprint(val name: String, val blocks: List<Block>, /** Lines inside. Without them the blocks are joined in the usual way. */ val wires: List<Wire> = emptyList()) {
    val price: Double get() = blocks.sumOf { b -> (0 until b.level).sumOf { b.type.priceAt(it) } }
}

/** Subscribers of one block: how many have asked for the internet and how content they are. Who has no port yet waits, see [Lines]. */
data class Group(val block: Int, val count: Double, val mood: Double = 0.7)

/** A breakdown a group suffers from: it becomes a proof of skill when the player repairs it. */
data class Trouble(val block: Int, val reason: Reason, val since: Long, val editsAt: Int)

enum class EventKind {
    VIRAL, ATTACK, ATTACK_DEVICE, CUT,
    /** Another operator has an accident: all its cables are silent. */
    OUTAGE,
    /** A neighbour announces networks that are not its own. Whoever believes it loses their traffic. */
    HIJACK,
    /** An excavator digs up a street: everybody behind it is cut off. */
    DIG,
    /** Lightning burns several ports of a board. */
    BURN,
    /** An input of a point has no power: [Event.power] is its number. */
    POWER,
    /** Wind tears what hangs on poles in a street: [Event.target] is the street. */
    WIND,
    /** Somebody has pulled out a cord in a tangle: the wire [Event.target] is out until it is found. */
    PULLED
}

/** [target] is a block for an attack or a hijack, a device for an attack on it, a wire for a cut, the number of a [Peer] for an outage, a place for an excavator, which digs in the zone [power]. */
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
    /** What the other networks have counted, by the block of the cable. */
    val meters: Map<Int, Meter> = emptyMap(),
    val city: City = City.HOME,
    /** Stars of earlier cities: 10% more income for each. */
    val stars: Int = 0,
    val cities: Int = 1,
    val ordersDone: Int = 0,
    val nextId: Int = 1,
    /** Tasks of the training stand that have been done, see [Stand]. */
    val lessons: Set<Int> = emptySet(),
    /** Grows with every change of the scheme made by the player. */
    val edits: Int = 0,
    /** Streets where everything in the ground or on the poles is torn, see [Streets]; repaired by people. */
    val cuts: List<Cut> = emptyList(),
    /** Streets with a duct of our own. */
    val ducts: Set<Int> = emptySet(),
    val company: Company = Company(),
    val seed: Long = 1,
    /** Clock time of the last step, for the income of a closed app. */
    val lastWall: Long = 0
) {
    fun block(id: Int): Block? = blocks.firstOrNull { it.id == id }
    fun place(id: Int): Place? = places.firstOrNull { it.id == id }
    fun group(block: Int): Group? = groups.firstOrNull { it.block == block }
    fun has(r: Research?): Boolean = r == null || r in research
    fun device(id: Int?): Device? = devices.firstOrNull { it.id == id }
    fun inside(device: Int): List<Block> = blocks.filter { it.device == device }
    /** Units of the rack that are taken. */
    fun used(place: Int): Int = Rack.panels(this, place).size + devices.filter { it.place == place }.sumOf { it.size.units } + place(place)?.gear.orEmpty().sumOf { it.kind.units }
    fun boards(device: Int): List<Block> = blocks.filter { it.device == device && it.type.isBoard }
    fun isSite(place: Int): Boolean = place(place)?.kind == PlaceKind.CLIENT
    /** The object and all its cabinets, or the point alone. */
    fun nodes(place: Int): List<Place> { val root = place(place)?.let { it.parent ?: it.id } ?: return emptyList(); return places.filter { it.id == root || it.parent == root } }
    /** Points that are seen on the map of the city. */
    val onMap: List<Place> get() = places.filter { it.parent == null }
    fun wireAt(block: Int, socket: String): Wire? = if (socket.startsWith("line:")) wires.firstOrNull { it.id == socket.drop(5).toInt() } else wires.firstOrNull { it.other(block, socket) != null }
    /** Cables of subscribers: every board they are joined to has a bundle. */
    fun bundles(block: Int): List<Wire> = wires.filter { it.a == End(block, "line") || it.b == End(block, "line") }
    /** What is in an access port of a board. */
    fun wireIn(board: Int, port: Int): Wire? = wires.firstOrNull { port in it.ports && (it.a.block == board || it.b.block == board) }

    /** Evening peak: from 0.7 at night to 1.3 in the evening, one day takes ten minutes. */
    val peak: Double get() = 1.0 + 0.3 * Math.sin(2 * Math.PI * (time % DAY) / DAY - Math.PI / 2)

    /** Hour of the day shown to the player: the peak is at 20:00. */
    val hour: Int get() = (((time % DAY) * 24 / DAY + 8) % 24).toInt()

    companion object {
        const val DAY = 600L
    }
}
