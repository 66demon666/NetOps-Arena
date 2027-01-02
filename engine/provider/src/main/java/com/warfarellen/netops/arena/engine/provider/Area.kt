package com.warfarellen.netops.arena.engine.provider

/** How a zone is joined to the cabinet. */
enum class Cable {
    /** Every subscriber has an own line and takes an own port. */
    DIRECT,
    /** One line for many: a fibre with a splitter in a house, a switch in a row of a data centre. */
    SHARED
}

/** A part of an object that gets its cable at once: a floor of an entrance, a street with a well, a row of racks. */
data class Zone(val index: Int, /** Entrance, line of wells or 0. */ val column: Int, /** Floor, distance from the node or number of the row. */ val row: Int, val homes: Map<Segment, Int>)

/** What lies around a point and how cables go to it. Everything follows from the kind and the level of the point, so only the laid cables are saved. */
object Area {
    const val FLOORS = 9
    const val FLATS = 4
    /** Twisted pairs that fit into the riser of an entrance. More floors need a new hole through all ceilings. */
    const val RISER = 24
    /** Twisted pair works up to this length, metres. */
    const val REACH = 100
    /** Lines of wells that leave a district node. */
    const val LINES = 3
    const val HOUSES = 10
    const val DESKS = 12
    const val ROW = 10
    private val entrances = listOf(1, 2, 3, 5, 8, 14)
    private val streets = listOf(6, 9, 15, 27, 48, 81)
    private val rows = listOf(3, 5, 9, 15, 25, 42)

    fun entrances(p: Place): Int = entrances[(p.level - 1).coerceIn(entrances.indices)]

    fun zones(p: Place): List<Zone> = when (p.kind) {
        PlaceKind.CABINET -> (0 until entrances(p) * FLOORS).map { Zone(it, it / FLOORS, it % FLOORS, mapOf(Segment.FLATS to FLATS)) }
        PlaceKind.DISTRICT -> (0 until streets[(p.level - 1).coerceIn(streets.indices)]).map { Zone(it, it % LINES, it / LINES, if (it % 2 == 0) mapOf(Segment.FLATS to HOUSES, Segment.OFFICE to DESKS) else mapOf(Segment.FLATS to HOUSES)) }
        PlaceKind.DATACENTER -> (0 until rows[(p.level - 1).coerceIn(rows.indices)]).map { Zone(it, 0, it, mapOf(Segment.SERVERS to ROW)) }
        PlaceKind.PLANT, PlaceKind.CLOSET -> p.hall?.outlets.orEmpty().mapIndexed { i, o -> Zone(i, 0, i, mapOf(Segment.OFFICE to o.seats)) }
        PlaceKind.CLIENT -> emptyList()
    }

    /** Everybody who could become a subscriber. */
    fun market(p: Place, s: Segment?): Double = zones(p).sumOf { it.homes[s] ?: 0 }.toDouble()

    /** Everybody who has a cable at home. Offices always have a fibre of their own. */
    fun homes(p: Place, s: Segment?, cable: Cable? = null): Int = zones(p).filter { z -> p.laid[z.index]?.let { cable == null || kindOf(s, it) == cable } == true }.sumOf { it.homes[s] ?: 0 }

    fun kindOf(s: Segment?, laid: Cable): Cable = if (s == Segment.OFFICE) Cable.DIRECT else laid

    /** Metres of cable from the cabinet to the far end of a floor. */
    fun metres(p: Place, z: Zone): Int = if (p.kind == PlaceKind.CABINET) 15 + z.column * 22 + z.row * 3 else 0

    private fun pairs(p: Place, column: Int): Int = zones(p).count { it.column == column && p.laid[it.index] == Cable.DIRECT } * FLATS

    /** Twisted pairs that lie in the riser of an entrance. */
    fun riser(p: Place, column: Int): Int = pairs(p, column)

    fun needs(p: Place, cable: Cable): Research? = if (cable == Cable.DIRECT) null else if (p.kind == PlaceKind.DATACENTER) Research.SWITCHING else Research.PON

    fun price(p: Place, z: Zone, cable: Cable): Double = when (p.kind) {
        PlaceKind.CABINET -> if (cable == Cable.SHARED) 18.0 else if (pairs(p, z.column) + FLATS > RISER) 36.0 else 12.0
        PlaceKind.DISTRICT -> if (cable == Cable.SHARED) 70.0 else 90.0
        PlaceKind.DATACENTER -> if (cable == Cable.SHARED) 180.0 else 120.0
        PlaceKind.CLIENT, PlaceKind.PLANT, PlaceKind.CLOSET -> 0.0
    }

    const val RING = 600.0

    /** The zone a street gets its cable from, null when it is the nearest to the node. */
    fun before(p: Place, z: Zone): Zone? = if (p.kind != PlaceKind.DISTRICT) null else zones(p).firstOrNull { it.column == z.column && it.row == z.row - 1 }

    /** Why the cable cannot be laid, null when it can. */
    fun refuses(w: World, p: Place, z: Zone, cable: Cable): Problem? = when {
        p.laid[z.index] == cable -> Problem.GONE
        p.hall != null -> Problem.INSIDE_ONLY
        !w.has(needs(p, cable)) -> Problem.NOT_STUDIED
        cable == Cable.DIRECT && metres(p, z) > REACH -> Problem.TOO_FAR
        before(p, z)?.let { it.index !in p.laid } == true -> Problem.NOT_REACHED
        w.money < price(p, z, cable) -> Problem.NO_MONEY
        else -> null
    }

    /** What a new point has from the start. */
    fun first(kind: PlaceKind): Map<Int, Cable> = when (kind) {
        PlaceKind.CABINET -> (0..3).associateWith { Cable.DIRECT }
        PlaceKind.DISTRICT -> (0..2).associateWith { Cable.DIRECT }
        PlaceKind.DATACENTER -> mapOf(0 to Cable.DIRECT)
        PlaceKind.CLIENT, PlaceKind.PLANT, PlaceKind.CLOSET -> emptyMap()
    }

    /** Zones an excavator has cut off now. */
    fun dug(w: World, p: Place): Set<Int> {
        val at = w.events.filter { it.kind == EventKind.DIG && it.target == p.id && it.from <= w.time && it.until > w.time }.map { it.power.toInt() }
        if (at.isEmpty()) return emptySet()
        val zones = zones(p)
        return at.flatMap { i ->
            val z = zones.getOrNull(i) ?: return@flatMap emptyList()
            zones.filter { it.column == z.column && (if (p.isRing) it.row == z.row else it.row >= z.row) }.map { it.index }
        }.toSet()
    }

    // ---------------------------------------------------------------- who lives where

    /** How a subscriber at one place stands now. */
    enum class State { ONLINE, WAITS, NO_CABLE, STRANGER, DUG }

    /** What somebody does on the net, so that they notice different troubles. */
    enum class Resident { GAMER, FAMILY, WORKER }

    private fun mix(a: Int, b: Int): Int { var h = a * 73_856_093 xor b * 19_349_663; h = h xor (h ushr 13); h *= 1_274_126_177; return (h xor (h ushr 16)) and 0x7fffffff }

    fun resident(place: Int, zone: Int, home: Int): Resident = when (mix(place * 31 + zone, home) % 4) { 0 -> Resident.GAMER; 1 -> Resident.WORKER; else -> Resident.FAMILY }

    /** Homes with a cable, subscribers first: the number in this list is the number of the line on the patch panels. */
    fun order(p: Place, s: Segment?, cable: Cable): List<Pair<Int, Int>> = zones(p).filter { z -> (z.homes[s] ?: 0) > 0 && p.laid[z.index]?.let { kindOf(s, it) } == cable }
        .sortedWith(compareBy({ if (p.kind == PlaceKind.CABINET) 0 else mix(p.id, it.index) % 7 + it.row }, { it.index })).flatMap { z -> (0 until z.homes.getValue(s!!)).map { z.index to it } }

    /**
     * The state of every home of a segment, by zone. People hear about the provider from their neighbours, so subscribers
     * stand in clusters: the order of homes is fixed, the first ones are subscribers, and of them the first have a port.
     */
    fun states(w: World, p: Place, block: Block): Map<Int, List<State>> {
        val s = block.segment
        val lines = Lines.of(w, block)
        val mood = w.group(block.id)?.mood ?: 0.0
        val dug = dug(w, p)
        val zones = zones(p).filter { (it.homes[s] ?: 0) > 0 }
        val out = HashMap<Int, MutableList<State>>()
        zones.forEach { z -> out[z.index] = MutableList(z.homes.getValue(s!!)) { i -> if (z.index !in p.laid && mix(p.id * 7 + z.index, i) % 100 < mood * 55) State.NO_CABLE else State.STRANGER } }
        listOf(Cable.DIRECT to lines.direct, Cable.SHARED to lines.shared).forEach { (cable, part) ->
            order(p, s, cable).take(Math.round(part.wanted).toInt()).forEachIndexed { i, (zone, home) -> out.getValue(zone)[home] = if (zone in dug) State.DUG else if (i < Math.round(part.served)) State.ONLINE else State.WAITS }
        }
        return out
    }
}

/** How many of the subscribers of a block have a port. */
class Lines(val direct: Part, val shared: Part, /** Share of the cabled homes behind a dug place. */ val cut: Double, /** Subscribers with a second cable into another device. */ val twice: Double, /** Who is behind every bundle. */ val byWire: Map<Int, Double>) {
    class Part(val wanted: Double, val served: Double)

    val wanted: Double get() = direct.wanted + shared.wanted
    val served: Double get() = direct.served + shared.served
    val waiting: Double get() = (wanted - served).coerceAtLeast(0.0)

    companion object {
        /** Subscribers on one port of [board]. In a job of a client every desk has its own. */
        fun perPort(w: World, block: Block, board: BlockType): Int = when {
            w.isSite(block.place) -> if (board.takesShared(block.segment)) 32 else 1
            board.takesShared(block.segment) -> if (block.segment == Segment.SERVERS) Area.ROW else 32
            w.place(block.place)?.hall != null -> 1
            block.segment == Segment.OFFICE -> Area.DESKS
            else -> 1
        }

        /** The board at the other end of a bundle and its ports that work. */
        fun board(w: World, x: Wire): Block? = (if (x.a.socket == "line") x.b else x.a).let { w.block(it.block) }

        fun alive(board: Block, x: Wire): Int = x.ports.count { board.isAlive(it) }

        fun of(w: World, block: Block): Lines {
            val count = w.group(block.id)?.count ?: 0.0
            val p = w.place(block.place)
            val bundles = w.bundles(block.id)
            if (block.segment == Segment.ISP) return Part(count, if (bundles.isEmpty()) 0.0 else count).let { Lines(it, Part(0.0, 0.0), 0.0, 0.0, bundles.take(1).associate { x -> x.id to count }) }
            val isSite = p == null || p.kind == PlaceKind.CLIENT
            val all = if (isSite) 0 else Area.homes(p!!, block.segment)
            val shared = if (isSite || all == 0) 0.0 else count * Area.homes(p!!, block.segment, Cable.SHARED) / all
            val wanted = doubleArrayOf(count - shared, shared)
            // In a job of a client the cables lie as the player wants: a splitter stands wherever a PON board is.
            val left = if (isSite) doubleArrayOf(count, count) else wanted.copyOf()
            val served = DoubleArray(2)
            var spare = 0.0
            val devices = HashSet<Int?>()
            val byWire = LinkedHashMap<Int, Double>()
            bundles.forEach { x ->
                val b = board(w, x) ?: return@forEach
                val k = if (b.type.takesShared(block.segment)) 1 else 0
                val room = alive(b, x).toDouble() * perPort(w, block, b.type)
                val n = minOf(room, left[k])
                left[k] -= n; if (isSite) left[1 - k] = left[k]
                served[k] += n
                spare += if (k == 0) room - n else 0.0
                byWire[x.id] = n
                if (room > 0 && k == 0) devices += b.device
            }
            val dug = if (isSite) emptySet() else Area.dug(w, p!!)
            val cut = if (p?.hall != null) Floor.loss(p) else if (dug.isEmpty() || all == 0) 0.0 else Area.zones(p!!).filter { it.index in dug && it.index in p.laid }.sumOf { it.homes[block.segment] ?: 0 }.toDouble() / all
            if (cut > 0) byWire.keys.toList().forEach { byWire[it] = byWire.getValue(it) * (1 - cut) }
            val twice = if (block.segment == Segment.SERVERS && !isSite && devices.size > 1) minOf(served[0] * DEMANDING, spare) else 0.0
            return if (isSite) Lines(Part(count, served.sum()), Part(0.0, 0.0), cut, 0.0, byWire) else Lines(Part(wanted[0], served[0]), Part(wanted[1], served[1]), cut, twice, byWire)
        }

        /** Share of the clients of a data centre who pay more for a second cable, and how much more. */
        const val DEMANDING = 0.35
        const val BONUS = 0.6
    }
}

/** What stands in the rack of a point, in units counted from the bottom. */
object Rack {
    const val SOCKETS = 24

    enum class Panel { PATCH, CROSS }

    /** A panel 1U high. [number] is its number among panels of the same kind, from 0. */
    data class Shelf(val kind: Panel, val number: Int, val unit: Int)

    /** Lines that end on patch panels, by block: only lines with a port of their own. */
    fun lines(w: World, place: Int): Map<Int, Int> {
        val p = w.place(place) ?: return emptyMap()
        return w.blocks.filter { it.place == place && it.type == BlockType.SUBSCRIBERS && it.peer == null }.associate { b ->
            val n = if (p.kind == PlaceKind.CLIENT) (w.group(b.id)?.count ?: 0.0).toInt() else Area.homes(p, b.segment, Cable.DIRECT)
            b.id to (n + Lines.perPort(w, b, BlockType.PORTS) - 1) / Lines.perPort(w, b, BlockType.PORTS)
        }
    }

    /** Panels hang at the top: first the optical cross with everything from outside, then a patch panel for every 24 lines. */
    fun panels(w: World, place: Int): List<Shelf> {
        val p = w.place(place) ?: return emptyList()
        val cross = 1
        val patch = (lines(w, place).values.sum() + SOCKETS - 1) / SOCKETS
        return (0 until cross).map { Shelf(Panel.CROSS, it, p.units - it) } + (0 until patch).map { Shelf(Panel.PATCH, it, p.units - cross - it) }
    }

    private fun isFree(w: World, place: Int, unit: Int, height: Int, except: Int): Boolean {
        val top = (w.place(place)?.units ?: 0) - panels(w, place).size
        return unit >= 1 && w.place(place)?.gear.orEmpty().none { it.id != except && it.kind.units > 0 && it.unit < unit + height && unit < it.unit + it.kind.units } && unit + height - 1 <= top && w.devices.none { it.place == place && it.id != except && it.unit < unit + height && unit < it.unit + it.size.units }
    }

    /** Units where a device of [height] units fits. */
    fun free(w: World, place: Int, height: Int, except: Int = 0): List<Int> = (1..(w.place(place)?.units ?: 0)).filter { isFree(w, place, it, height, except) }

    /** The unit nearest to [wish] where a device of [height] units fits, null when there is none. Without a wish it goes right under the panels. */
    fun spot(w: World, place: Int, height: Int, wish: Int = 0, except: Int = 0): Int? {
        val units = w.place(place)?.units ?: return null
        return free(w, place, height, except).minWithOrNull(compareBy({ Math.abs(it - if (wish > 0) wish else units) }, { it }))
    }

    /** Devices give way to panels that have grown. Null when there is no room for all. */
    fun settle(w: World, place: Int): World? {
        val p = w.place(place) ?: return w
        if (w.used(place) > p.units) return null
        // What hangs at the side takes no units.
        val things = w.devices.filter { it.place == place }.map { Triple(it.id, it.unit, it.size.units) } + p.gear.filter { it.kind.units > 0 }.map { Triple(it.id, it.unit, it.kind.units) }
        if (things.all { (id, unit, height) -> isFree(w, place, unit, height, id) }) return w
        // Only as far down as needed, so that empty units stay where they were.
        var top = p.units - panels(w, place).size + 1
        var below = things.sumOf { it.third }
        val now = things.sortedByDescending { it.second }.associate { (id, unit, height) -> below -= height; top = minOf(top - height, maxOf(unit, below + 1)); id to top }
        return w.copy(devices = w.devices.map { d -> now[d.id]?.let { d.copy(unit = it) } ?: d }, places = w.places.map { q -> if (q.id == place) q.copy(gear = q.gear.map { g -> now[g.id]?.takeIf { g.kind.units > 0 }?.let { g.copy(unit = it) } ?: g }) else q })
    }
}
