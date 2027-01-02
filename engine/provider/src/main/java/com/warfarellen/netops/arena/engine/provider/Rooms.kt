package com.warfarellen.netops.arena.engine.provider

// ---------------------------------------------------------------- the rack: cords, power, heat

enum class GearKind(val units: Int, val price: Double) {
    /** A shelf with rings beside a device: the cords of its neighbours above and below go through it. */
    ORGANIZER(1, 15.0),
    /** Rings along the side of the rack, for cords that go far up or down. */
    COMB(0, 30.0),
    /** Batteries of the input A. */
    UPS(2, 140.0),
    FAN(1, 50.0)
}

/** [unit] is the lowest unit, 0 for what hangs at the side. */
data class Gear(val id: Int, val kind: GearKind, val unit: Int)

/** Patch cords of a rack and how tidy they are. */
object Cords {
    const val CAPACITY = 48
    /** So many cords may hang freely without any harm. */
    const val FEW = 12
    private const val FAR = 8

    /** [panel] and [device] are units of both ends; [isNeat] cords lie in an organizer. */
    data class Cord(val wire: Wire, val count: Int, val panel: Int, val device: Int, val isNeat: Boolean) { val units: Int get() = Math.abs(panel - device) }

    fun unitOf(w: World, place: Int, block: Int): Int {
        val b = w.block(block) ?: return 1
        w.device(b.device)?.let { d -> return d.unit + d.size.units - 1 - w.boards(d.id).indexOfFirst { it.id == block }.coerceAtLeast(0) }
        val panels = Rack.panels(w, place)
        if (b.type != BlockType.SUBSCRIBERS || b.peer != null) return panels.firstOrNull { it.kind == Rack.Panel.CROSS }?.unit ?: 1
        val before = Rack.lines(w, place).entries.takeWhile { it.key != block }.sumOf { it.value }
        return panels.filter { it.kind == Rack.Panel.PATCH }.let { l -> l.getOrNull(before / Rack.SOCKETS) ?: l.lastOrNull() }?.unit ?: 1
    }

    fun of(w: World, place: Int): List<Cord> {
        val p = w.place(place) ?: return emptyList()
        val room = p.gear.filter { it.kind == GearKind.ORGANIZER }.associate { it.unit to CAPACITY }.toMutableMap()
        val hasComb = p.gear.any { it.kind == GearKind.COMB }
        return w.wires.filter { x -> x.link == Link.LOCAL && Pipeline.isCable(w, x) && w.block(x.a.block)?.place == place }.map { x ->
            val (a, b) = if (w.block(x.a.block)?.device != null && w.block(x.b.block)?.device == null) x.b to x.a else x.a to x.b
            val n = x.ports.size.coerceAtLeast(1)
            val from = unitOf(w, place, a.block); val to = unitOf(w, place, b.block)
            val d = w.device(w.block(b.block)?.device)
            val at = if (d == null) null else listOf(d.unit + d.size.units, d.unit - 1).firstOrNull { (room[it] ?: 0) >= n }
            val isNeat = !x.isLoose && at != null && (Math.abs(from - to) <= FAR || hasComb)
            if (isNeat) room[at!!] = room.getValue(at) - n
            Cord(x, n, from, to, isNeat)
        }
    }

    /** From 0 to 1: the part of the cords that hang in a tangle. */
    fun mess(w: World, place: Int): Double {
        val all = of(w, place)
        val loose = all.filter { !it.isNeat }.sumOf { it.count }
        return if (loose <= FEW) 0.0 else (loose - FEW).toDouble() / (all.sumOf { it.count } - FEW)
    }
}

object Power {
    const val INPUT_PRICE = 160.0
    const val INPUT_RENT = 0.1

    fun watts(w: World, d: Device): Double = 20.0 + 30 * d.size.units + w.inside(d.id).filter { it.type !in Pipeline.builtIn }.sumOf { 14 * (1 + 0.1 * (it.level - 1)) }
    fun watts(w: World, place: Int): Double = w.devices.filter { it.place == place }.sumOf { watts(w, it) }

    /** Seconds the batteries of a point hold everything that hangs on the input A. */
    fun holds(w: World, place: Int): Int {
        val n = w.place(place)?.gear?.count { it.kind == GearKind.UPS } ?: 0
        val load = w.devices.filter { it.place == place && 0 in it.feeds }.sumOf { watts(w, it) }
        return if (n == 0) 0 else (n * 36_000 / load.coerceAtLeast(40.0)).toInt()
    }

    /** Inputs that give nothing now. */
    fun dead(w: World, place: Int): Set<Int> = w.events.filter { it.kind == EventKind.POWER && it.target == place && it.from <= w.time && it.until > w.time }
        .map { it to it.power.toInt() }.filter { (e, input) -> input != 0 || w.time - e.from >= holds(w, place) }.map { it.second }.toSet()

    fun isOff(w: World, d: Device): Boolean = dead(w, d.place).let { dead -> dead.isNotEmpty() && d.feeds.all { it in dead } }
}

object Heat {
    /** From here on devices slow down. */
    const val LIMIT = 55.0
    const val FAN = 260.0

    /** Watts the air of the point carries away. */
    fun cooling(w: World, place: Int): Double {
        val p = w.place(place) ?: return 1.0
        val base = when (p.kind) { PlaceKind.CABINET -> 260.0 + 140 * (p.level - 1); PlaceKind.CLOSET -> 260.0 + 200 * (p.level - 1); PlaceKind.DISTRICT -> 1100.0 + 500 * (p.level - 1); PlaceKind.PLANT -> 800.0 + 500 * (p.level - 1); PlaceKind.DATACENTER -> 5000.0 + 2000 * (p.level - 1); PlaceKind.CLIENT -> 4000.0 }
        return (base + FAN * p.gear.count { it.kind == GearKind.FAN }) * (1 - 0.45 * Cords.mess(w, place))
    }

    /** Degrees in every device of a point. A device gets warm from those right above and below it. */
    fun of(w: World, place: Int): Map<Int, Double> {
        val devices = w.devices.filter { it.place == place }
        if (devices.isEmpty()) return emptyMap()
        val watts = devices.associate { it.id to Power.watts(w, it) }
        val room = 22 + 30 * watts.values.sum() / cooling(w, place)
        return devices.associate { d -> d.id to room + devices.filter { it.id != d.id && (it.unit == d.unit + d.size.units || it.unit + it.size.units == d.unit) }.sumOf { watts.getValue(it.id) * 0.03 } }
    }

    fun pace(degrees: Double): Double = (1 - (degrees - LIMIT) / 40).coerceIn(0.3, 1.0)
}

// ---------------------------------------------------------------- a big building

enum class RoomKind(val isNoisy: Boolean = false) { OFFICE, STORE, ASSEMBLY, FOUNDRY(true), CORRIDOR, WARD, RECEPTION, XRAY(true), SURGERY, LECTURE, LIBRARY, LAB(true), DEAN, SORTING, DOCK, COLD(true) }

/** A rectangle of cells. */
data class Room(val kind: RoomKind, val col: Int, val row: Int, val width: Int, val height: Int) { fun has(c: Int, r: Int) = c in col until col + width && r in row until row + height }

/** A place with [seats] sockets at one wall. */
data class Outlet(val cell: Int, val seats: Int)

enum class RunKind(val price: Double) {
    /** Ordinary twisted pair: cheap, afraid of furnaces and motors. */
    COPPER(1.0),
    SHIELDED(1.9),
    /** Fibre with a converter at the desks: nothing disturbs it and any length will do. */
    FIBRE(0.0)
}

/** A cable from a node to an [outlet] through the trays [cells]. It works when the fitters are done. */
data class Run(val outlet: Int, val kind: RunKind, val cells: List<Int>, val isReady: Boolean = true)

/** Big objects. The plan is the same every time, the player decides where cabinets, trays and cables go. */
enum class Hall(val rooms: List<Room>, private val seats: List<Triple<Int, Int, Int>>, /** Cells with a tray from the beginning. */ private val corridor: IntRange, val corridorRow: Int) {
    FACTORY(
        listOf(Room(RoomKind.OFFICE, 0, 0, 5, 5), Room(RoomKind.STORE, 5, 0, 7, 5), Room(RoomKind.CORRIDOR, 0, 5, 12, 2), Room(RoomKind.ASSEMBLY, 0, 7, 7, 9), Room(RoomKind.FOUNDRY, 7, 7, 5, 9)),
        listOf(Triple(1, 1, 8), Triple(3, 1, 8), Triple(1, 3, 8), Triple(7, 1, 4), Triple(10, 2, 4), Triple(2, 9, 6), Triple(5, 11, 6), Triple(1, 13, 6), Triple(4, 15, 6), Triple(9, 9, 4), Triple(10, 12, 4), Triple(8, 15, 4)), 0..11, 5
    ),
    HOSPITAL(
        listOf(Room(RoomKind.RECEPTION, 0, 0, 6, 4), Room(RoomKind.XRAY, 6, 0, 6, 4), Room(RoomKind.CORRIDOR, 0, 4, 12, 2), Room(RoomKind.WARD, 0, 6, 6, 10), Room(RoomKind.SURGERY, 6, 6, 6, 5), Room(RoomKind.LAB, 6, 11, 6, 5)),
        listOf(Triple(1, 1, 10), Triple(4, 2, 8), Triple(8, 1, 4), Triple(10, 2, 4), Triple(2, 7, 6), Triple(4, 9, 6), Triple(1, 11, 6), Triple(4, 14, 6), Triple(8, 8, 8), Triple(10, 9, 4), Triple(8, 12, 6), Triple(10, 15, 6)), 0..11, 4
    ),
    UNIVERSITY(
        listOf(Room(RoomKind.DEAN, 0, 0, 4, 5), Room(RoomKind.LIBRARY, 4, 0, 8, 5), Room(RoomKind.LECTURE, 0, 5, 6, 5), Room(RoomKind.CORRIDOR, 6, 5, 2, 11), Room(RoomKind.LAB, 8, 5, 4, 11), Room(RoomKind.LECTURE, 0, 10, 6, 6)),
        listOf(Triple(1, 1, 10), Triple(2, 3, 6), Triple(6, 1, 10), Triple(10, 2, 10), Triple(1, 6, 8), Triple(4, 8, 8), Triple(10, 6, 8), Triple(9, 9, 8), Triple(10, 13, 8), Triple(1, 11, 8), Triple(4, 13, 8), Triple(1, 15, 8)), 5..11, -6
    ),
    WAREHOUSE(
        listOf(Room(RoomKind.OFFICE, 0, 0, 4, 4), Room(RoomKind.DOCK, 4, 0, 8, 4), Room(RoomKind.SORTING, 0, 4, 12, 7), Room(RoomKind.COLD, 0, 11, 6, 5), Room(RoomKind.STORE, 6, 11, 6, 5)),
        listOf(Triple(1, 1, 8), Triple(6, 1, 4), Triple(10, 1, 4), Triple(2, 6, 6), Triple(6, 7, 6), Triple(10, 6, 6), Triple(3, 9, 6), Triple(9, 9, 6), Triple(2, 13, 4), Triple(4, 15, 4), Triple(8, 13, 4), Triple(10, 15, 4)), 0..11, 4
    );

    val outlets: List<Outlet> get() = seats.map { (c, r, n) -> Outlet(Floor.cell(c, r), n) }
    val total: Int get() = seats.sumOf { it.third }
    /** The building comes with one tray along the corridor; a minus is a corridor from top to bottom. */
    fun trays(): Map<Int, Int> = corridor.associate { (if (corridorRow >= 0) Floor.cell(it, corridorRow) else Floor.cell(-corridorRow, it)) to 1 }
    val price: Double get() = total * 14.0
}

/** Rules of a big building: cells of ten metres, trays, lengths. */
object Floor {
    const val COLUMNS = 12
    const val ROWS = 16
    const val METRES = 10
    const val TRAY = 7.0
    /** Cables one tray holds. */
    const val CAPACITY = 30
    const val MAX_TRAYS = 3
    const val CLOSETS = 5

    fun cell(c: Int, r: Int) = r * COLUMNS + c
    fun col(cell: Int) = cell % COLUMNS
    fun row(cell: Int) = cell / COLUMNS
    fun near(cell: Int): List<Int> = listOfNotNull((cell - 1).takeIf { col(cell) > 0 }, (cell + 1).takeIf { col(cell) < COLUMNS - 1 }, (cell - COLUMNS).takeIf { it >= 0 }, (cell + COLUMNS).takeIf { it < COLUMNS * ROWS })
    fun room(hall: Hall, cell: Int): Room? = hall.rooms.firstOrNull { it.has(col(cell), row(cell)) }

    fun root(w: World, place: Int): Place? = w.place(place)?.let { p -> p.parent?.let { w.place(it) } ?: p }

    /** Cables in every cell of the trays: a pair for every desk, one fibre for a room or a node. */
    fun load(w: World, root: Int): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        val hall = w.place(root)?.hall ?: return out
        w.nodes(root).forEach { n -> n.runs.forEach { r -> r.cells.forEach { c -> out.merge(c, if (r.kind == RunKind.FIBRE) 1 else hall.outlets[r.outlet].seats, Int::plus) } } }
        val ids = w.nodes(root).map { it.id }.toSet()
        w.wires.filter { it.link == Link.FIBRE && isInside(w, it, ids) }.forEach { x -> x.path.forEach { c -> out.merge(c, 1, Int::plus) } }
        return out
    }

    private fun isInside(w: World, x: Wire, ids: Set<Int>) = w.block(x.a.block)?.place in ids && w.block(x.b.block)?.place in ids

    /** The shortest way through trays that still have room for [cables]. Both ends may be one cell beside a tray. Null when there is none. */
    fun way(w: World, root: Int, from: Int, to: Int, cables: Int): List<Int>? {
        val p = w.place(root) ?: return null
        if (from == to || to in near(from)) return listOf(from, to).distinct()
        val load = load(w, root)
        fun isOpen(c: Int) = (p.trays[c] ?: 0) * CAPACITY - (load[c] ?: 0) >= cables
        val seen = hashMapOf(from to -1)
        val queue = ArrayDeque(listOf(from))
        while (queue.isNotEmpty()) {
            val c = queue.removeFirst()
            near(c).forEach { n -> if (n !in seen && (n == to || isOpen(n))) { seen[n] = c; if (n == to) return generateSequence(n) { seen[it]?.takeIf { s -> s >= 0 } }.toList().asReversed(); queue += n } }
        }
        return null
    }

    fun metres(cells: List<Int>): Int = (cells.size - 1).coerceAtLeast(0) * METRES + 5

    fun noisy(hall: Hall, cells: List<Int>): Int = cells.count { room(hall, it)?.kind?.isNoisy == true }

    /** Share of the traffic motors and furnaces spoil. */
    fun loss(hall: Hall, r: Run): Double = if (r.kind != RunKind.COPPER) 0.0 else (noisy(hall, r.cells) * 0.15).coerceAtMost(0.75)

    /** Share of the traffic of a node that is spoiled. */
    fun loss(p: Place): Double { val h = p.hall ?: return 0.0; val ready = p.runs.filter { it.isReady }; val all = ready.sumOf { h.outlets[it.outlet].seats }; return if (all == 0) 0.0 else ready.sumOf { h.outlets[it.outlet].seats * loss(h, it) } / all }

    fun price(hall: Hall, outlet: Int, kind: RunKind, cells: List<Int>): Double = if (kind == RunKind.FIBRE) 60 + 4.0 * cells.size else 0.5 * kind.price * hall.outlets[outlet].seats * (cells.size + 1)

    /** Everything that is known about a cable before it is bought. */
    data class Offer(val cells: List<Int>, val metres: Int, val noisy: Int, val price: Double, val problem: Problem?)

    fun offer(w: World, node: Int, outlet: Int, kind: RunKind): Offer {
        val p = w.place(node); val root = p?.let { root(w, node) }; val hall = root?.hall
        val o = hall?.outlets?.getOrNull(outlet)
        if (p == null || o == null) return Offer(emptyList(), 0, 0, 0.0, Problem.GONE)
        val cables = if (kind == RunKind.FIBRE) 1 else o.seats
        val cells = way(w, root.id, p.cell, o.cell, cables) ?: return Offer(emptyList(), 0, 0, 0.0, if (way(w.copy(places = w.places.map { if (it.id == root.id) it.copy(trays = it.trays.mapValues { 99 }) else it }), root.id, p.cell, o.cell, cables) == null) Problem.NO_TRAY else Problem.TRAY_FULL)
        val price = price(hall, outlet, kind, cells)
        return Offer(cells, metres(cells), noisy(hall, cells), price, when {
            w.nodes(root.id).any { n -> n.runs.any { it.outlet == outlet } } -> Problem.GONE
            kind != RunKind.FIBRE && metres(cells) > 90 -> Problem.TOO_FAR
            w.money < price -> Problem.NO_MONEY
            else -> null
        })
    }

    /** Places without a cable, by number of the outlet. */
    fun unserved(w: World, root: Int): List<Int> { val hall = w.place(root)?.hall ?: return emptyList(); val done = w.nodes(root).flatMap { it.runs }.map { it.outlet }.toSet(); return hall.outlets.indices.filter { it !in done } }
}
