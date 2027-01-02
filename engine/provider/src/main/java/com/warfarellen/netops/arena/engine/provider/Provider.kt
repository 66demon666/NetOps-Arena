package com.warfarellen.netops.arena.engine.provider

import kotlin.random.Random

/** Why an action of the player cannot be done. */
enum class Problem {
    NO_MONEY, NO_POINTS,
    /** No units left in the rack of the point. */
    NO_SPACE,
    /** The case of the device is full. */
    FULL,
    /** There is one already: a device needs only one of each. */
    ALREADY,
    /** It does nothing without another block, see [Pipeline.needs]. */
    NEEDS_OTHER,
    /** Every unit of the front panel already has a board. */
    NO_FRONT,
    /** All access ports are taken. */
    NO_PORTS,
    /** Subscribers go to access ports, fast ports are for devices. */
    FAST_PORT,
    /** A PON board works only with lines that have a splitter, and those lines only with it. */
    NEEDS_SPLITTER, NEEDS_PON,
    /** Twisted pair is too long. */
    TOO_FAR,
    /** The street before this one has no cable. */
    NOT_REACHED,
    /** Nobody here has a cable yet. */
    NO_CABLES,
    NOT_STUDIED, OUTSIDE, SAME_WAY, NEEDS_PORTS, INSIDE_ONLY, ONE_LINK, MAX_LEVEL, OVERLAP, LAST_PLACE, TOO_FEW, CLIENT_LIMIT,
    /** A private peer does not see enough traffic with us yet. */
    LITTLE_TRAFFIC, GONE,
    /** What is sent goes only through the memory with the queues. */
    THROUGH_MEMORY,
    /** The packet would go round for ever. */
    CIRCLE,
    /** Only an outlet and an inlet can be joined. */
    WRONG_ENDS,
    /** The module does not reach so far, or it is for another fibre. */
    SHORT_REACH, WRONG_FIBRE,
    NO_TRAY, TRAY_FULL,
    /** No way along the streets, no duct under one of them, too much light lost on the way. */
    NO_WAY, NO_DUCT, DARK,
    /** Exchanges and big networks are met only in a data centre. */
    NEEDS_DATACENTRE,
    /** A point with a cable of its own cannot be moved. */
    HAS_CABLES,
    /** There is no second input or no second power supply. */
    NO_INPUT
}

/** Something the player should hear about. */
data class News(val kind: Kind, val block: Int = 0, val reason: Reason? = null, val event: Event? = null, val order: Order? = null, val job: Job? = null, val sum: Double = 0.0) {
    enum class Kind { EVENT, EVENT_OVER, ORDER_DONE, FIXED, LEAVING, BROKE, SESSION_CLOSED,
        /** People of the company: [job] is done, somebody has left, a question waits. */ JOB_DONE, QUIT, DECISION,
        /** A street is torn, a promise to a client is kept or broken. */ TORN, KEPT, BROKEN }
}

data class Turn(val world: World, val problem: Problem? = null, val news: List<News> = emptyList())

/** What a closed app has earned. */
data class Away(val seconds: Long, val counted: Long, val money: Double, val points: Double)

/** Rules of the game. Every function takes the world as it is and returns a new one, or the same one with the reason why not. */
object Provider {
    const val START_MONEY = 260.0
    const val REFUND = 0.6
    const val AWAY_LIMIT = 8 * 3600L
    private const val MAX_BLUEPRINTS = 30
    const val NEW_CITY = 60_000.0

    fun newGame(seed: Long, wall: Long, cabinet: String): World = openFirst(World(money = START_MONEY, seed = seed, lastWall = wall), cabinet)

    private fun openFirst(w: World, cabinet: String): World = addPlace(w, Place(w.nextId, PlaceKind.CABINET, cabinet, 0f, 0f))

    private fun no(w: World, p: Problem) = Turn(w, p)
    private fun isSite(w: World, place: Int) = w.place(place)?.kind == PlaceKind.CLIENT
    private fun World.edited() = copy(edits = edits + 1)

    // ---------------------------------------------------------------- places

    private fun addPlace(world: World, p: Place): World {
        var id = world.nextId + 1
        val (x, y) = if (p.parent != null) p.x to p.y else Streets.corner(Streets.of(p))
        val place = p.copy(laid = Area.first(p.kind), x = x, y = y)
        val blocks = p.kind.segments.mapIndexed { i, s -> Block(id + i, BlockType.SUBSCRIBERS, p.id, segment = s) }
        id += blocks.size
        val groups = blocks.map { Group(it.id, Area.homes(place, it.segment) * if (world.places.isEmpty()) 0.75 else 0.5) }
        return world.copy(places = world.places + place, blocks = world.blocks + blocks, groups = world.groups + groups, nextId = id)
    }

    /** Everybody around, with and without a cable. */
    fun marketOf(p: Place, s: Segment?): Double = if (s == Segment.ISP) ISP_MARKET else Area.market(p, s)
    /** Only who has a cable can become a subscriber. */
    fun reachOf(p: Place, s: Segment?): Double = if (s == Segment.ISP) ISP_MARKET else Area.homes(p, s).toDouble()

    /** Lays a cable to a floor, a street or a row, or replaces it with the other kind. New lines go to free ports of boards that already serve the point. */
    fun lay(w: World, place: Int, zone: Int, cable: Cable): Turn {
        val p = w.place(place) ?: return no(w, Problem.GONE)
        val z = Area.zones(p).getOrNull(zone) ?: return no(w, Problem.GONE)
        Area.refuses(w, p, z, cable)?.let { return no(w, it) }
        val next = w.copy(money = w.money - Area.price(p, z, cable), places = w.places.map { if (it.id == place) it.copy(laid = it.laid + (zone to cable)) else it })
        val settled = Rack.settle(next, place) ?: return no(w, Problem.NO_SPACE)
        return Turn(spreadOut(settled, place).edited())
    }

    /** Closes the lines of a district into a ring. */
    fun ring(w: World, place: Int): Turn {
        val p = w.place(place)?.takeIf { it.kind == PlaceKind.DISTRICT && !it.isRing } ?: return no(w, Problem.GONE)
        if (Research.FIBRE !in w.research) return no(w, Problem.NOT_STUDIED)
        if (w.money < Area.RING) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - Area.RING, places = w.places.map { if (it.id == p.id) it.copy(isRing = true) else it }).edited())
    }

    /** Bundles of a point grow into free ports of their boards, as far as there are lines for them. */
    internal fun spreadOut(w: World, place: Int): World = w.blocks.filter { it.place == place && it.type == BlockType.SUBSCRIBERS && it.peer == null }.flatMap { w.bundles(it.id) }.fold(w) { now, x -> fill(now, x.id) }

    private fun fill(w: World, wire: Int): World {
        val x = w.wires.firstOrNull { it.id == wire } ?: return w
        val (people, jack) = if (x.a.socket == "line") x.a to x.b else x.b to x.a
        val n = lack(w, people.block, jack.block)
        return if (n <= 0) w else w.copy(wires = w.wires.map { if (it.id == wire) it.copy(ports = (it.ports + free(w, jack.block).take(n)).sorted()) else it })
    }

    /** Access ports of a board without a cable, healthy ones only. */
    fun free(w: World, board: Int): List<Int> {
        val b = w.block(board) ?: return emptyList()
        val taken = w.wires.filter { it.a.block == board || it.b.block == board }.flatMap { it.ports }.toSet()
        return (1..b.type.access).filter { it !in taken && b.isAlive(it) }
    }

    /** How many more ports of this board the lines of a group could take: one for every home with a cable, subscriber or not. */
    fun lack(w: World, people: Int, board: Int): Int {
        val b = w.block(people) ?: return 0
        val type = w.block(board)?.type ?: return 0
        val p = w.place(b.place) ?: return 0
        val isShared = type.takesShared(b.segment)
        val homes = if (p.kind == PlaceKind.CLIENT) Math.ceil(w.group(people)?.count ?: 0.0).toInt() else Area.homes(p, b.segment, if (isShared) Cable.SHARED else Cable.DIRECT)
        val covered = w.bundles(people).sumOf { x -> Lines.board(w, x)?.let { o -> if (p.kind == PlaceKind.CLIENT || o.type.takesShared(b.segment) == isShared) Lines.alive(o, x) * Lines.perPort(w, b, o.type) else 0 } ?: 0 }
        val per = Lines.perPort(w, b, type)
        return ((homes - covered + per - 1) / per).coerceAtLeast(0)
    }

    private fun overlaps(w: World, p: Place): Boolean {
        return w.places.any { it.id != p.id && it.parent == null && Streets.of(it) == Streets.of(p) }
    }

    /** The next point of a kind costs more than the one before, as good floors in a city end. */
    fun priceOfPlace(w: World, kind: PlaceKind): Double = kind.price * Math.pow(1.35, w.places.count { it.kind == kind }.toDouble() - if (kind == PlaceKind.CABINET) 1 else 0) * w.city.rent

    /** The nearest spot of the map that is free. */
    fun freeSpot(w: World, p: Place): Place {
        if (!overlaps(w, p)) return p
        val at = Streets.of(p)
        for (r in 1..2 * Streets.HALF) for (dj in -r..r) for (di in -r..r) {
            if (maxOf(Math.abs(di), Math.abs(dj)) != r || Math.abs(Streets.i(at) + di) > Streets.HALF || Math.abs(Streets.j(at) + dj) > Streets.HALF) continue
            val (x, y) = Streets.corner(Streets.crossing(Streets.i(at) + di, Streets.j(at) + dj))
            val q = p.copy(x = x, y = y)
            if (!overlaps(w, q)) return q
        }
        return p
    }

    fun openPlace(w: World, kind: PlaceKind, name: String, x: Float, y: Float): Turn {
        val price = priceOfPlace(w, kind)
        if (kind == PlaceKind.PLANT || kind == PlaceKind.CLOSET) return no(w, Problem.GONE)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(addPlace(w.copy(money = w.money - price), freeSpot(w, Place(w.nextId, kind, name, x, y))).edited())
    }

    /** Closes a point: its rent ends and a part of the price of its blocks comes back. */
    fun closePlace(w: World, place: Int): Turn {
        val p = w.place(place) ?: return no(w, Problem.GONE)
        // The cabinets of an object go with it.
        if (p.hall != null && p.parent == null) w.places.filter { it.parent == place }.takeIf { it.isNotEmpty() }?.let { inner -> return closePlace(inner.fold(w) { now, c -> closePlace(now, c.id).world }, place) }
        if (w.places.count { it.kind != PlaceKind.CLIENT && it.parent == null } <= 1 && p.parent == null && !isSite(w, place)) return no(w, Problem.LAST_PLACE)
        val ids = withFarEnds(w, w.blocks.filter { it.place == place }.map { it.id }.toSet())
        val devices = w.devices.filter { it.place == place }
        val wires = w.wires.filter { it.a.block in ids || it.b.block in ids }
        val targets = ids + devices.map { it.id } + wires.map { it.id }
        val back = if (isSite(w, place)) 0.0 else w.blocks.filter { it.id in ids }.sumOf { refundOf(it) } + devices.sumOf { refundOf(it) }
        return Turn(w.copy(
            money = w.money + back, places = w.places.filter { it.id != place }, blocks = w.blocks.filter { it.id !in ids }, groups = w.groups.filter { it.block !in ids },
            wires = w.wires - wires.toSet(), devices = w.devices - devices.toSet(), meters = w.meters - ids, troubles = w.troubles.filter { it.block !in ids },
            events = w.events.filter { it.kind == EventKind.OUTAGE || it.target !in targets }, orders = w.orders.filter { it.place != place },
            company = w.company.copy(jobs = w.company.jobs.filter { j -> j.place != place && wires.none { it.id == j.target && (j.kind == JobKind.CHANNEL || j.kind == JobKind.SPLICE || j.kind == JobKind.CORD) } })
        ).edited())
    }

    fun upgradePlace(w: World, place: Int): Turn {
        val p = w.place(place) ?: return no(w, Problem.GONE)
        if (p.level >= Place.MAX_LEVEL || p.kind == PlaceKind.CLIENT) return no(w, Problem.MAX_LEVEL)
        if (w.money < p.priceOfNext) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - p.priceOfNext, places = w.places.map { if (it.id == place) it.copy(level = it.level + 1) else it }).let { Rack.settle(it, place) ?: it })
    }

    fun movePlace(w: World, place: Int, x: Float, y: Float): Turn {
        val p = w.place(place) ?: return no(w, Problem.GONE)
        if (w.wires.any { x0 -> x0.link == Link.FIBRE && Streets.isCity(w, x0) && listOf(x0.a, x0.b).any { w.block(it.block)?.place == place } }) return no(w, Problem.HAS_CABLES)
        val (cx, cy) = Streets.corner(Streets.nearest(x + Place.WIDTH / 2, y + Place.HEIGHT / 2))
        val q = p.copy(x = cx, y = cy)
        if (overlaps(w, q)) return no(w, Problem.OVERLAP)
        return Turn(w.copy(places = w.places.map { if (it.id == place) q else it }))
    }

    fun renamePlace(w: World, place: Int, name: String): Turn = Turn(w.copy(places = w.places.map { if (it.id == place) it.copy(name = name.trim().take(40).ifEmpty { it.name }) else it }))

    // ---------------------------------------------------------------- what stands on a canvas

    /** Price of the level after [level]; 0 is the first purchase. */
    private fun priceAt(b: Block, level: Int): Double = b.peer?.priceAt(level) ?: b.type.priceAt(level)
    private fun refundOf(b: Block) = (0 until b.level).sumOf { priceAt(b, it) } * REFUND

    fun refund(w: World, b: Block): Double = if (isSite(w, b.place)) 0.0 else refundOf(b)

    /** The nearest line of the grid. */
    fun snap(v: Float): Float = (Math.round(v / CELL) * CELL).coerceIn(-EDGE, EDGE)

    /** Both ends of a channel go together. */
    private fun withFarEnds(w: World, ids: Set<Int>): Set<Int> =
        ids + w.wires.filter { it.link != Link.LOCAL && (it.a.block in ids || it.b.block in ids) }.flatMap { listOf(it.a.block, it.b.block) }

    // ---------------------------------------------------------------- devices

    /** The small case costs nothing for the very first device. */
    fun priceOfDevice(w: World, place: Int, size: Chassis): Double = when {
        isSite(w, place) -> 0.0
        w.devices.none { !isSite(w, it.place) } -> size.price - Chassis.SMALL.price
        else -> size.price
    }

    /** What a device costs that works at once: the case, a board of ports and copying to all of them. */
    fun priceOfReady(w: World, place: Int, size: Chassis): Double = priceOfDevice(w, place, size) + if (isSite(w, place)) 0.0 else BlockType.COPY.priceAt(0) + BlockType.PORTS.priceAt(0)

    private fun refundOf(d: Device) = (d.size.price - Chassis.SMALL.price) * REFUND
    /** What comes back for a device with everything in it. */
    fun refund(w: World, d: Device): Double = if (isSite(w, d.place)) 0.0 else refundOf(d) + w.inside(d.id).sumOf { refundOf(it) }

    /** Puts a device into the rack, as near to [unit] as it fits; 0 is right under the panels. An [isEmpty] one has only what is built in. */
    fun addDevice(w: World, place: Int, size: Chassis, unit: Int = 0, name: String = "", isEmpty: Boolean = false): Turn {
        if (w.place(place) == null) return no(w, Problem.OUTSIDE)
        val at = Rack.spot(w, place, size.units, unit) ?: return no(w, Problem.NO_SPACE)
        val price = if (isEmpty) priceOfReady(w, place, size) - (if (isSite(w, place)) 0.0 else BlockType.PORTS.priceAt(0)) else priceOfReady(w, place, size)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val types = Pipeline.builtIn + if (isEmpty) emptyList() else listOf(BlockType.PORTS)
        val blocks = types.mapIndexed { i, t -> Block(w.nextId + 1 + i, t, place, device = w.nextId) }
        val next = w.copy(money = w.money - price, devices = w.devices + Device(w.nextId, name, place, at, size), blocks = w.blocks + blocks, nextId = w.nextId + 1 + blocks.size)
        return Turn(Pipeline.wire(next, w.nextId).edited())
    }

    fun growPrice(w: World, d: Device): Double = if (isSite(w, d.place)) 0.0 else Chassis.entries.getOrNull(d.size.ordinal + 1)?.let { it.price - d.size.price } ?: 0.0

    /** Moves everything into a bigger case. */
    fun growDevice(w: World, device: Int): Turn {
        val d = w.device(device) ?: return no(w, Problem.GONE)
        val next = Chassis.entries.getOrNull(d.size.ordinal + 1) ?: return no(w, Problem.MAX_LEVEL)
        val at = Rack.spot(w, d.place, next.units, d.unit, d.id) ?: return no(w, Problem.NO_SPACE)
        val price = growPrice(w, d)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, devices = w.devices.map { if (it.id == device) it.copy(size = next, unit = at) else it }).edited())
    }

    fun removeDevice(w: World, device: Int): Turn {
        val d = w.device(device) ?: return no(w, Problem.GONE)
        val ids = w.inside(device).map { it.id }.toSet()
        return Turn(w.copy(
            money = w.money + refund(w, d), devices = w.devices - d, blocks = w.blocks.filter { it.id !in ids }, wires = w.wires.filter { it.a.block !in ids && it.b.block !in ids },
            events = w.events.filter { it.kind != EventKind.ATTACK_DEVICE || it.target != device }
        ).edited())
    }

    fun renameDevice(w: World, device: Int, name: String): Turn = Turn(w.copy(devices = w.devices.map { if (it.id == device) it.copy(name = name.trim().take(40)) else it }))

    /** Moves a device to the free units nearest to [unit]. */
    fun moveDevice(w: World, device: Int, unit: Int): Turn {
        val d = w.device(device) ?: return no(w, Problem.GONE)
        val at = Rack.spot(w, d.place, d.size.units, unit.coerceAtLeast(1), device) ?: return no(w, Problem.NO_SPACE)
        return Turn(w.copy(devices = w.devices.map { if (it.id == device) it.copy(unit = at) else it }))
    }

    // ---------------------------------------------------------------- blocks

    /** Blocks that still fit into the device. A client limits the whole job, not one case. */
    fun room(w: World, d: Device): Int {
        val own = d.size.slots - w.inside(d.id).count { it.type !in Pipeline.builtIn }
        val limit = w.orders.firstOrNull { it.place == d.place }?.site?.slots ?: return own
        return minOf(own, limit - w.blocks.count { it.place == d.place && it.device != null && it.type !in Pipeline.builtIn })
    }

    /** Price of a block with everything it needs beside it. */
    fun priceOf(w: World, type: BlockType, device: Int): Double = if (w.device(device)?.let { isSite(w, it.place) } != false) 0.0 else (Pipeline.companions(w, type, device) + type).sumOf { it.priceAt(0) }

    /**
     * Puts a block into a device. Without more words the game joins it the usual way. [wire] is a line it is put into, [at] the
     * cell where it stands; a block put by hand ([isLoose]) is joined by hand.
     */
    fun build(w: World, type: BlockType, device: Int, isLoose: Boolean = false, at: Pair<Int, Int>? = null, wire: Int? = null): Turn {
        val d = w.device(device) ?: return no(w, Problem.OUTSIDE)
        if (type.isOnPanel) return no(w, Problem.OUTSIDE)
        val inside = w.inside(device).map { it.type }
        if (!type.isBoard && type in inside) return no(w, Problem.ALREADY)
        val all = Pipeline.companions(w, type, device) + type
        if (!isSite(w, d.place) && all.any { !w.has(it.research) }) return no(w, Problem.NOT_STUDIED)
        if (all.any { t -> Pipeline.needs(t).let { it != null && it !in inside && it !in all } }) return no(w, Problem.NEEDS_OTHER)
        if (room(w, d) < all.count { it !in Pipeline.builtIn }) return no(w, Problem.FULL)
        if (type.isBoard && w.boards(device).size >= d.size.units) return no(w, Problem.NO_FRONT)
        val price = priceOf(w, type, device)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val blocks = all.mapIndexed { i, t -> Block(w.nextId + i, t, d.place, device = device) }
        val ids = blocks.map { it.id }.toSet()
        var next = w.copy(money = w.money - price, blocks = w.blocks + blocks, nextId = w.nextId + blocks.size)
        val line = wire?.let { id -> Flowchart.inner(w, device).firstOrNull { it.id == id } }
        next = when {
            line != null -> into(next, blocks.sortedBy { Pipeline.orderOf(it.type) }, line)
            type.isBoard && isLoose -> {
                // All boards hang on one bus, so a new one receives for the same block as the others.
                val first = w.boards(device).firstNotNullOfOrNull { b -> w.wires.firstOrNull { it.a == End(b.id, "rx") } }
                if (first == null) Pipeline.attach(next, device, ids) else next.copy(wires = next.wires + Wire(next.nextId, End(blocks.single().id, "rx"), first.b), nextId = next.nextId + 1)
            }
            isLoose -> blocks.fold(next) { now, b -> val (c, r) = Flowchart.spot(now.inside(device).filter { it.id == b.id || it.id !in ids || it.row > 0 }, b.type, at?.first ?: 5, at?.second ?: Flowchart.TOP, b.id); place(now, b.id, c, r) }
            else -> Flowchart.align(Pipeline.attach(next, device, ids), device)
        }
        return Turn(next.edited())
    }

    private fun place(w: World, block: Int, col: Int, row: Int) = w.copy(blocks = w.blocks.map { if (it.id == block) it.copy(col = col, row = row) else it })

    /** Puts new blocks one after another into a line and moves what is below down. */
    private fun into(w0: World, blocks: List<Block>, line: Wire): World {
        val device = blocks.first().device!!
        var w = w0.copy(wires = w0.wires.filter { it.id != line.id })
        val above = w.block(line.a.block)!!.let { if (it.type.isBoard) Flowchart.TOP - 1 else Flowchart.box(it).bottom }
        val step = Flowchart.HEIGHT + 2
        val row = above + 2
        w = w.copy(blocks = w.blocks.map { b -> if (b.device == device && !b.type.isBoard && b.row + 1 >= row && blocks.none { it.id == b.id }) b.copy(row = b.row + step * blocks.size) else b })
        val col = Flowchart.cell(w.inside(device), line.a)?.first?.let { (it - 1).coerceIn(0, Flowchart.COLUMNS - Flowchart.WIDTH) } ?: 0
        var from = line.a
        blocks.forEachIndexed { i, b ->
            w = place(w, b.id, col, row + step * i)
            val (a, z) = Flowchart.through(b.type, from.socket) ?: return@forEachIndexed
            w = w.copy(wires = w.wires + Wire(w.nextId, from, End(b.id, a)), nextId = w.nextId + 1)
            from = End(b.id, z)
            // Marked packets of all three kinds go on the same way.
            if (b.type == BlockType.CLASSIFIER || b.type == BlockType.CACHE) b.type.sockets.filter { it.way == Way.OUT && !it.isSide && it.id != z }.forEach { s -> w = w.copy(wires = w.wires + Wire(w.nextId, End(b.id, s.id), line.b), nextId = w.nextId + 1) }
        }
        return w.copy(wires = w.wires + Wire(w.nextId, from, line.b), nextId = w.nextId + 1)
    }

    /** Moves a block on the drawing of its device to the free cells nearest to the wish. */
    fun moveBlock(w: World, block: Int, col: Int, row: Int): Turn {
        val b = w.block(block)?.takeIf { it.device != null && !it.type.isBoard } ?: return no(w, Problem.GONE)
        val (c, r) = Flowchart.spot(w.inside(b.device!!), b.type, col, row, block)
        return Turn(place(w, block, c, r))
    }

    /** Puts the drawing in order. The lines stay as they are. */
    fun align(w: World, device: Int): Turn = Turn(Flowchart.align(w, device))

    /** What a task of the stand is worth after this many hints: less with every one, nothing for the shown solution. */
    fun worth(number: Int, hints: Int): Int = ((Stand.lessons.getOrNull(number)?.points ?: 0) * listOf(1.0, 0.75, 0.5, 0.0)[hints.coerceIn(0, 3)]).toInt()

    /** The stand gives points for the first time a task is done. */
    fun passLesson(w: World, number: Int, hints: Int = 0): World = if (number in w.lessons || worth(number, hints) == 0) w else w.copy(lessons = w.lessons + number, points = w.points + worth(number, hints))

    /** Takes away blocks, contracts with other networks and channels. People of a point and what belongs to a client stay. */
    fun remove(w: World, ids: Set<Int>): Turn {
        val all = withFarEnds(w, ids.filter { w.block(it)?.type == BlockType.TRUNK }.toSet()) + ids
        val gone = w.blocks.filter { it.id in all && !it.isNative && it.type !in Pipeline.builtIn && !(it.type == BlockType.UPLINK && isSite(w, it.place)) }
        if (gone.isEmpty()) return no(w, Problem.GONE)
        val set = gone.map { it.id }.toSet()
        // What came into the block goes on past it.
        val past = gone.filter { it.device != null && !it.type.isBoard }.fold(w) { now, b ->
            val out = Flowchart.past(b.type)?.let { s -> now.wires.firstOrNull { it.a == End(b.id, s) }?.b }
            now.copy(wires = now.wires.mapNotNull { x -> if (x.b.block != b.id) x else if (out == null || Flowchart.isCircle(now.copy(wires = now.wires - x), x.a, out)) null else x.copy(b = out) }.filter { it.a.block != b.id })
        }.let { now -> gone.filter { it.type.isBoard }.fold(now) { n, b -> val heir = n.inside(b.device ?: 0).firstOrNull { it.type.isBoard && it.id !in set }; n.copy(wires = n.wires.mapNotNull { x -> if (x.b == End(b.id, "tx")) heir?.let { x.copy(b = End(it.id, "tx")) } else x }) } }
        return Turn(past.copy(
            money = w.money + gone.sumOf { refund(w, it) }, blocks = w.blocks.filter { it.id !in set }, wires = past.wires.filter { it.a.block !in set && it.b.block !in set },
            groups = w.groups.filter { it.block !in set }, meters = w.meters - set, troubles = w.troubles.filter { it.block !in set }
        ).edited())
    }

    fun upgradePrice(w: World, b: Block): Double = if (isSite(w, b.place)) 0.0 else priceAt(b, b.level)

    fun upgrade(w: World, id: Int): Turn {
        val b = w.block(id) ?: return no(w, Problem.GONE)
        if (!b.type.isUpgradable || b.level >= BlockType.MAX_LEVEL) return no(w, Problem.MAX_LEVEL)
        if (isSite(w, b.place)) {
            val limit = w.orders.firstOrNull { it.place == b.place }?.site?.blockLevel ?: 1
            if (b.type == BlockType.UPLINK || b.level >= limit) return no(w, Problem.CLIENT_LIMIT)
        }
        val price = upgradePrice(w, b)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, blocks = w.blocks.map { if (it.id == id) it.copy(level = it.level + 1) else it }).edited())
    }

    fun set(w: World, id: Int, setup: Setup): Turn = Turn(w.copy(blocks = w.blocks.map { if (it.id == id) it.copy(setup = setup) else it }).edited())

    // ---------------------------------------------------------------- cables from outside

    /** Signs a contract with another network: its cable comes to the cross panel of [place]. */
    fun sign(w: World, report: Report?, peer: Peer, place: Int): Turn {
        Peers.refuses(w, report, peer, place)?.let { return no(w, it) }
        val isCustomer = peer.kind == Peer.Kind.CUSTOMER
        val type = if (isCustomer) BlockType.SUBSCRIBERS else BlockType.UPLINK
        val b = Block(w.nextId, type, place, segment = if (isCustomer) Segment.ISP else null, peer = peer)
        return Turn(w.copy(money = w.money - peer.price, blocks = w.blocks + b, groups = if (isCustomer) w.groups + Group(b.id, 60.0) else w.groups, nextId = w.nextId + 1).edited())
    }

    /** Orders a channel between two points: its ends come to the cross panels of both. An own cable takes the shortest way through the ducts. */
    fun channel(w: World, a: Int, b: Int, link: Link): Turn {
        val p = w.place(a) ?: return no(w, Problem.SAME_WAY)
        val q = w.place(b) ?: return no(w, Problem.SAME_WAY)
        if (link == Link.FIBRE) return if (Floor.root(w, a)?.id == Floor.root(w, b)?.id) trunk(w, a, b) else fibre(w, a, b, Streets.way(w, Streets.of(p), Streets.of(q), false) ?: return no(w, Problem.NO_DUCT), false)
        linkProblem(w, a, b)?.let { return no(w, it) }
        val price = Money.linkPrice(w, a, b, link)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(ends(w.copy(money = w.money - price), a, b) { id, x, y -> Wire(id, x, y, link) }.edited())
    }

    private fun linkProblem(w: World, a: Int, b: Int): Problem? = when {
        a == b || w.place(a) == null || w.place(b) == null -> Problem.SAME_WAY
        isSite(w, a) || isSite(w, b) -> Problem.CLIENT_LIMIT
        else -> null
    }

    private fun ends(w: World, a: Int, b: Int, wire: (Int, End, End) -> Wire): World {
        val (x, y) = listOf(a, b).mapIndexed { i, p -> Block(w.nextId + i, BlockType.TRUNK, p) }
        return w.copy(blocks = w.blocks + x + y, wires = w.wires + wire(w.nextId + 2, End(x.id, "far"), End(y.id, "far")), nextId = w.nextId + 3)
    }

    /** Lays an own cable along the streets of [path], from crossing to crossing. The fitters need time for it. */
    fun fibre(w: World, a: Int, b: Int, path: List<Int>, isPole: Boolean): Turn {
        linkProblem(w, a, b)?.let { return no(w, it) }
        if (Research.FIBRE !in w.research && !isPole) return no(w, Problem.NOT_STUDIED)
        if (path.firstOrNull() != Streets.of(w.place(a)!!) || path.last() != Streets.of(w.place(b)!!)) return no(w, Problem.NO_WAY)
        Streets.problem(w, path, isPole)?.let { return no(w, it) }
        val price = Streets.price(w, path, isPole)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val next = ends(w.copy(money = w.money - price), a, b) { id, x, y -> Wire(id, x, y, Link.FIBRE, path = path, isPole = isPole) }
        return Turn(weather(Staff.add(next, JobKind.CHANNEL, next.wires.last().id, a, (path.size - 1) * if (isPole) 3.0 else 6.0)).edited())
    }

    /** Digs an own duct under a street: no rent, and a way where the city has none. */
    fun dig(w: World, street: Int): Turn = when {
        street in w.ducts -> no(w, Problem.GONE)
        w.money < Streets.DUCT * w.city.link -> no(w, Problem.NO_MONEY)
        else -> Turn(w.copy(money = w.money - Streets.DUCT * w.city.link, ducts = w.ducts + street).edited())
    }

    fun upgradeWirePrice(w: World, x: Wire): Double = Money.linkPrice(w, w.block(x.a.block)?.place ?: 0, w.block(x.b.block)?.place ?: 0, x.link, x.level + 1)

    fun upgradeWire(w: World, wire: Int): Turn {
        val x = w.wires.firstOrNull { it.id == wire && it.link != Link.LOCAL } ?: return no(w, Problem.GONE)
        val price = upgradeWirePrice(w, x)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, wires = w.wires.map { if (it.id == wire) it.copy(level = it.level + 1) else it }).edited())
    }

    // ---------------------------------------------------------------- big buildings

    private fun World.at(place: Int, f: (Place) -> Place) = copy(places = places.map { if (it.id == place) f(it) else it })

    /** Signs a contract with a big object: its plan, a corridor with a tray and an empty main node. */
    fun plant(w: World, order: Int, name: String): Turn {
        val o = w.orders.firstOrNull { it.id == order && it.hall != null && it.place == null } ?: return no(w, Problem.GONE)
        val hall = o.hall!!
        val home = w.onMap.first()
        val spot = freeSpot(w, Place(w.nextId, PlaceKind.PLANT, name, home.x + Streets.STEP_X * 2, home.y + Streets.STEP_Y, hall = hall, trays = hall.trays(), cell = hall.trays().keys.sorted().let { it[it.size / 3] }))
        val next = addPlace(w, spot).let { n -> n.copy(groups = n.groups.map { g -> if (n.block(g.block)?.place == spot.id) g.copy(count = 0.0, mood = 0.9) else g }) }
        return Turn(next.copy(orders = next.orders.map { if (it.id == order) it.copy(place = spot.id, deadline = w.time + DEADLINE) else it }).edited())
    }

    /** Stands one more cabinet into a cell of the building. */
    fun closet(w: World, root: Int, cell: Int, name: String): Turn {
        val p = w.place(root)?.takeIf { it.hall != null } ?: return no(w, Problem.GONE)
        val nodes = w.nodes(p.id)
        if (nodes.size > Floor.CLOSETS || cell !in 0 until Floor.COLUMNS * Floor.ROWS) return no(w, Problem.NO_SPACE)
        if (nodes.any { it.cell == cell } || p.hall!!.outlets.any { it.cell == cell }) return no(w, Problem.OVERLAP)
        if (w.money < PlaceKind.CLOSET.price) return no(w, Problem.NO_MONEY)
        val next = addPlace(w.copy(money = w.money - PlaceKind.CLOSET.price), Place(w.nextId, PlaceKind.CLOSET, name, p.x, p.y, hall = p.hall, parent = p.id, cell = cell))
        return Turn(next.copy(groups = next.groups.map { g -> if (next.block(g.block)?.place == w.nextId) g.copy(count = 0.0, mood = 0.9) else g }).edited())
    }

    /** Moves a node while no cable goes to it. */
    fun moveNode(w: World, place: Int, cell: Int): Turn {
        val p = w.place(place)?.takeIf { it.hall != null } ?: return no(w, Problem.GONE)
        if (p.runs.isNotEmpty() || trunks(w, place).isNotEmpty()) return no(w, Problem.HAS_CABLES)
        if (w.nodes(place).any { it.id != place && it.cell == cell } || p.hall!!.outlets.any { it.cell == cell } || cell !in 0 until Floor.COLUMNS * Floor.ROWS) return no(w, Problem.OVERLAP)
        return Turn(w.at(place) { it.copy(cell = cell) })
    }

    internal fun moveOnly(w: World, place: Int, cell: Int): World = w.at(place) { it.copy(cell = cell) }

    private fun trunks(w: World, place: Int) = w.wires.filter { x -> x.link == Link.FIBRE && !Streets.isCity(w, x) && listOf(x.a, x.b).any { w.block(it.block)?.place == place } }

    /** Hangs trays into cells, one more above those that hang there already. */
    fun tray(w: World, root: Int, cells: List<Int>, isMore: Boolean = false): Turn {
        val p = w.place(root)?.takeIf { it.hall != null } ?: return no(w, Problem.GONE)
        val fresh = cells.distinct().filter { c -> c in 0 until Floor.COLUMNS * Floor.ROWS && (p.trays[c] ?: 0).let { it == 0 || isMore && it < Floor.MAX_TRAYS } }
        if (fresh.isEmpty()) return no(w, Problem.GONE)
        if (w.money < fresh.size * Floor.TRAY) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - fresh.size * Floor.TRAY).at(root) { it.copy(trays = it.trays + fresh.associateWith { c -> (it.trays[c] ?: 0) + 1 }) }.edited())
    }

    /** Pulls the cables of an outlet to a node. They work when the fitters are done. */
    fun run(w: World, node: Int, outlet: Int, kind: RunKind): Turn {
        val offer = Floor.offer(w, node, outlet, kind)
        offer.problem?.let { return no(w, it) }
        val next = w.copy(money = w.money - offer.price).at(node) { it.copy(runs = it.runs + Run(outlet, kind, offer.cells, false)) }
        return Turn(Staff.add(next, JobKind.RUN, outlet, node, 2.0 + offer.cells.size * 0.5).edited())
    }

    fun cutRun(w: World, node: Int, outlet: Int): Turn {
        val p = w.place(node) ?: return no(w, Problem.GONE)
        val r = p.runs.firstOrNull { it.outlet == outlet } ?: return no(w, Problem.GONE)
        val seats = if (r.isReady) p.hall!!.outlets[outlet].seats else 0
        return Turn(w.at(node) { it.copy(runs = it.runs - r, laid = it.laid - outlet) }.copy(groups = w.groups.map { g -> if (w.block(g.block)?.let { it.place == node && it.segment == Segment.OFFICE && it.peer == null } == true) g.copy(count = (g.count - seats).coerceAtLeast(0.0)) else g },
            company = w.company.copy(jobs = w.company.jobs.filter { it.kind != JobKind.RUN || it.place != node || it.target != outlet })).edited())
    }

    const val FIBRE_RUN = 25.0
    private const val DEADLINE = 900L

    /** Fibre between two nodes of a building, through the trays. */
    fun trunk(w: World, a: Int, b: Int): Turn {
        linkProblem(w, a, b)?.let { return no(w, it) }
        val root = Floor.root(w, a) ?: return no(w, Problem.GONE)
        val path = Floor.way(w, root.id, w.place(a)!!.cell, w.place(b)!!.cell, 1) ?: return no(w, Problem.NO_TRAY)
        val price = FIBRE_RUN + 2.0 * path.size
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(ends(w.copy(money = w.money - price), a, b) { id, x, y -> Wire(id, x, y, Link.FIBRE, path = path) }.edited())
    }

    // ---------------------------------------------------------------- the rack

    /** Puts an organizer, batteries or a fan into the rack, as near to [unit] as it fits. */
    fun addGear(w: World, place: Int, kind: GearKind, unit: Int = 0): Turn {
        val p = w.place(place) ?: return no(w, Problem.GONE)
        if (kind == GearKind.COMB && p.gear.any { it.kind == kind }) return no(w, Problem.ALREADY)
        val at = if (kind.units == 0) 0 else Rack.spot(w, place, kind.units, unit) ?: return no(w, Problem.NO_SPACE)
        val price = if (isSite(w, place)) 0.0 else kind.price
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, nextId = w.nextId + 1).at(place) { it.copy(gear = it.gear + Gear(w.nextId, kind, at)) }.edited())
    }

    fun moveGear(w: World, place: Int, gear: Int, unit: Int): Turn {
        val g = w.place(place)?.gear?.firstOrNull { it.id == gear } ?: return no(w, Problem.GONE)
        val at = Rack.spot(w, place, g.kind.units, unit.coerceAtLeast(1), gear) ?: return no(w, Problem.NO_SPACE)
        return Turn(w.at(place) { it.copy(gear = it.gear.map { x -> if (x.id == gear) x.copy(unit = at) else x }) })
    }

    fun removeGear(w: World, place: Int, gear: Int): Turn {
        val g = w.place(place)?.gear?.firstOrNull { it.id == gear } ?: return no(w, Problem.GONE)
        return Turn(w.copy(money = w.money + if (isSite(w, place)) 0.0 else g.kind.price * REFUND).at(place) { it.copy(gear = it.gear - g) }.edited())
    }

    /** Brings a second input of power from another substation. */
    fun addInput(w: World, place: Int): Turn {
        val p = w.place(place)?.takeIf { it.inputs < 2 } ?: return no(w, Problem.GONE)
        val price = if (isSite(w, place)) 0.0 else Power.INPUT_PRICE
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price).at(p.id) { it.copy(inputs = 2) }.edited())
    }

    /** Puts a second power supply into a device; its cord goes to the other input when there is one. */
    fun addSupply(w: World, device: Int): Turn {
        val d = w.device(device)?.takeIf { it.supplies < Device.SUPPLIES } ?: return no(w, Problem.GONE)
        val price = if (isSite(w, d.place)) 0.0 else Device.SUPPLY_PRICE
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val other = if ((w.place(d.place)?.inputs ?: 1) > 1) 1 - d.feeds.first() else d.feeds.first()
        return Turn(w.copy(money = w.money - price, devices = w.devices.map { if (it.id == device) it.copy(feeds = it.feeds + other) else it }).edited())
    }

    /** Plugs the cord of a power supply into another input. */
    fun feed(w: World, device: Int, supply: Int, input: Int): Turn {
        val d = w.device(device)?.takeIf { supply in it.feeds.indices } ?: return no(w, Problem.GONE)
        if (input !in 0 until (w.place(d.place)?.inputs ?: 1)) return no(w, Problem.NO_INPUT)
        return Turn(w.copy(devices = w.devices.map { if (it.id == device) it.copy(feeds = it.feeds.mapIndexed { i, f -> if (i == supply) input else f }) else it }).edited())
    }

    /** Asks the fitters to lay the cords of a rack anew. */
    fun tidy(w: World, place: Int): Turn = Turn(Staff.add(w, JobKind.TIDY, 0, place, 5.0 + Cords.of(w, place).sumOf { it.count } * 0.2))

    // ---------------------------------------------------------------- wires

    /** Whether the two sockets fit each other. Null when they do. */
    fun fits(w: World, a: End, b: End): Problem? {
        val x = w.block(a.block) ?: return Problem.GONE
        val y = w.block(b.block) ?: return Problem.GONE
        val s = x.type.socket(a.socket) ?: return Problem.GONE
        val t = y.type.socket(b.socket) ?: return Problem.GONE
        if (x.id == y.id) return Problem.SAME_WAY
        if (s.way == Way.LINE || t.way == Way.LINE) {
            if (s.way != t.way || x.device != null && x.device == y.device) return Problem.SAME_WAY
            if (!x.type.isBoard && !y.type.isBoard) return Problem.NEEDS_PORTS
            if (x.place != y.place || s.id == "far" || t.id == "far") return Problem.INSIDE_ONLY
            val people = listOf(x, y).firstOrNull { it.isNative } ?: return null
            val board = if (people === x) y else x
            if ((if (people === x) t else s).id.startsWith("u")) return Problem.FAST_PORT
            val p = w.place(people.place) ?: return Problem.GONE
            if (p.kind == PlaceKind.CLIENT) return null
            return when {
                Area.homes(p, people.segment) == 0 -> Problem.NO_CABLES
                board.type.takesShared(people.segment) -> if (Area.homes(p, people.segment, Cable.SHARED) == 0) Problem.NEEDS_SPLITTER else null
                board.type == BlockType.PON -> Problem.NEEDS_SPLITTER
                else -> if (Area.homes(p, people.segment, Cable.DIRECT) == 0) Problem.NEEDS_PON else null
            }
        }
        if (x.device != y.device) return Problem.INSIDE_ONLY
        if (s.way == t.way) return Problem.WRONG_ENDS
        val (from, to) = if (s.way == Way.OUT) a to b else b to a
        val out = w.block(from.block)!!.type
        return when {
            from.socket == "mirror" && w.block(to.block)!!.type != BlockType.ANALYZER -> Problem.WRONG_ENDS
            to.socket == "tx" && out != BlockType.MMU && out != BlockType.SCHEDULER && out != BlockType.LACP -> Problem.THROUGH_MEMORY
            Flowchart.isCircle(w.copy(wires = w.wires.filter { it.a != from }), from, to) -> Problem.CIRCLE
            else -> null
        }
    }

    /** What may be put into the fast ports for this cable, and why not. Empty when no fast port takes part. */
    fun modules(w: World, a: End, b: End): List<Pair<Module, Problem?>> {
        if (listOf(a, b).none { w.block(it.block)?.type?.isBoard == true && it.socket.startsWith("u") }) return emptyList()
        val far = listOf(a, b).mapNotNull { w.block(it.block) }.firstOrNull { !it.type.isBoard } ?: return Module.entries.map { it to null }
        val line = w.wires.firstOrNull { it.a == End(far.id, "far") || it.b == End(far.id, "far") }
        val metres = if (line != null && line.link == Link.FIBRE && !Streets.isCity(w, line)) Floor.metres(line.path) else Module.MULTIMODE.reach + 1
        return Module.entries.map { m -> m to if (m == Module.COPPER) Problem.WRONG_FIBRE else if (metres > m.reach) Problem.SHORT_REACH else null }
    }

    /** Lays a cable between two jacks, in any order. A cable that stood in a jack gives way. */
    fun join(w0: World, from: End, to: End, module: Module? = null, count: Int = 0): Turn {
        fits(w0, from, to)?.let { return no(w0, it) }
        val x = w0.block(from.block)!!
        if (x.type.socket(from.socket)!!.way != Way.LINE) {
            // An outlet has one line, an inlet takes many.
            val (a, b) = if (x.type.socket(from.socket)!!.way == Way.OUT) from to to else to to from
            return Turn(w0.copy(wires = w0.wires.filter { it.a != a } + Wire(w0.nextId, a, b), nextId = w0.nextId + 1).edited())
        }
        val choice = modules(w0, from, to)
        val use = if (choice.isEmpty()) null else module ?: choice.first { it.second == null }.first
        choice.firstOrNull { it.first == use }?.second?.let { return no(w0, it) }
        val price = if (use == null || isSite(w0, x.place)) 0.0 else use.price
        if (w0.money < price) return no(w0, Problem.NO_MONEY)
        val w = w0.copy(money = w0.money - price)
        plug(w, from, to, count)?.let { t -> return if (t.problem != null) no(w0, t.problem) else t.copy(world = t.world.copy(wires = t.world.wires.map { if (use != null && it.id == w0.nextId) it.copy(module = use) else it })) }
        val stays = w.wires.filter { o -> listOf(from, to).none { o.a == it || o.b == it } }
        return Turn(w.copy(wires = stays + Wire(w.nextId, from, to, module = use), nextId = w.nextId + 1).edited())
    }

    /** A cable that goes to access ports. A bundle of subscribers takes a port for every line as long as there are free ones, a device takes one. Null for other cables. */
    private fun plug(w: World, a: End, b: End, count: Int = 0): Turn? {
        val jack = listOf(a, b).firstOrNull { w.block(it.block)!!.type.isBoard && it.socket.startsWith("a") } ?: return null
        val other = if (jack === a) b else a
        val people = w.block(other.block)!!.takeIf { it.isNative }
        val wish = jack.socket.drop(1).toInt()
        val free = free(w, jack.block).sortedBy { if (it >= wish) it - wish else it + 1000 }
        val same = people?.let { w.bundles(it.id).firstOrNull { x -> x.a.block == jack.block || x.b.block == jack.block } }
        if (people != null) {
            if (free.isEmpty()) return no(w, Problem.NO_PORTS)
            val n = lack(w, people.id, jack.block).let { if (count > 0) minOf(it, count) else it }.coerceIn(1, free.size)
            if (same != null) return Turn(w.copy(wires = w.wires.map { if (it.id == same.id) it.copy(ports = (it.ports + free.take(n)).sorted()) else it }).edited())
            return Turn(w.copy(wires = w.wires + Wire(w.nextId, End(people.id, "line"), End(jack.block, name(w, jack.block, free.first())), ports = free.take(n).sorted()), nextId = w.nextId + 1).edited())
        }
        // The cable of a device may take the port of another device, but not one of a bundle. Between two boards the other end may be an access port too.
        val stays = w.wires.filter { o -> listOf(a, b).none { o.a == it || o.b == it } }
        val now = w.copy(wires = stays)
        val ports = listOf(a, b).filter { now.block(it.block)!!.type.isBoard && it.socket.startsWith("a") }.map { e ->
            val n = e.socket.drop(1).toInt()
            e to (free(now, e.block).let { f -> f.firstOrNull { it == n } ?: f.sortedBy { if (it >= n) it - n else it + 1000 }.firstOrNull() } ?: return no(w, Problem.NO_PORTS))
        }.toMap()
        fun end(e: End) = ports[e]?.let { End(e.block, name(now, e.block, it)) } ?: e
        return Turn(now.copy(wires = stays + Wire(w.nextId, end(a), end(b), ports = listOf(ports.getValue(jack))), nextId = w.nextId + 1).edited())
    }

    /** Name of the jack of a new cable: usually its first port, unless an older bundle that began there keeps the name. */
    private fun name(w: World, board: Int, port: Int): String {
        val taken = w.wires.flatMap { listOf(it.a, it.b) }.filter { it.block == board }.map { it.socket }.toSet()
        return (listOf(port) + (1..w.block(board)!!.type.access)).map { "a$it" }.first { it !in taken }
    }

    /** Gives a bundle so many ports, as far as the board has them. */
    fun setPorts(w: World, wire: Int, count: Int): Turn {
        val x = w.wires.firstOrNull { it.id == wire && it.ports.isNotEmpty() } ?: return no(w, Problem.GONE)
        val board = Lines.board(w, x) ?: return no(w, Problem.GONE)
        val n = count.coerceAtLeast(1)
        val ports = if (n <= x.ports.size) x.ports.sortedBy { if (board.isAlive(it)) 0 else 1 }.take(n) else x.ports + free(w, board.id).take(n - x.ports.size)
        return Turn(w.copy(wires = w.wires.map { if (it.id == wire) it.copy(ports = ports.sorted()) else it }).edited())
    }

    /** Switches one access port on or off. */
    fun switchPort(w: World, board: Int, port: Int): Turn = w.block(board)?.let { b -> set(w, board, b.setup.copy(off = if (port in b.setup.off) b.setup.off - port else b.setup.off + port)) } ?: no(w, Problem.GONE)

    /** Moves the lines of a bundle from burnt and closed ports to free ones. */
    fun movePorts(w: World, wire: Int): Turn {
        val x = w.wires.firstOrNull { it.id == wire && it.ports.isNotEmpty() } ?: return no(w, Problem.GONE)
        val board = Lines.board(w, x) ?: return no(w, Problem.GONE)
        val (good, bad) = x.ports.partition { board.isAlive(it) }
        val free = free(w, board.id)
        if (bad.isEmpty() || free.isEmpty()) return no(w, Problem.NO_PORTS)
        return Turn(w.copy(wires = w.wires.map { if (it.id == wire) it.copy(ports = (good + free.take(bad.size)).sorted()) else it }).edited())
    }

    fun repairPrice(w: World, b: Block): Double = if (isSite(w, b.place)) 0.0 else Math.ceil(b.type.price * 0.05 * b.dead.size)

    /** Solders new ports in place of the burnt ones. */
    fun repair(w: World, board: Int): Turn {
        val b = w.block(board)?.takeIf { it.dead.isNotEmpty() } ?: return no(w, Problem.GONE)
        val price = repairPrice(w, b)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, blocks = w.blocks.map { if (it.id == board) it.copy(dead = emptySet()) else it }).edited())
    }

    /** Takes a wire out. A channel is given up as a whole, with its ends. */
    fun cut(w: World, wire: Int): Turn {
        val x = w.wires.firstOrNull { it.id == wire } ?: return no(w, Problem.GONE)
        if (w.block(x.a.block)?.type?.socket(x.a.socket)?.way != Way.LINE) return Turn(w.copy(wires = w.wires - x).edited())
        return if (x.link == Link.LOCAL) Turn(w.copy(wires = w.wires - x, company = w.company.copy(jobs = w.company.jobs.filter { it.kind != JobKind.CORD || it.target != wire })).edited()) else remove(w, setOf(x.a.block, x.b.block))
    }

    // ---------------------------------------------------------------- the catalogue

    /** What is inside a device. Settings that name what is outside are not kept. */
    private fun schemeOf(w: World, device: Int, name: String): Blueprint? = w.inside(device).takeIf { it.isNotEmpty() }?.let { own ->
        Blueprint(name, own.map { it.copy(place = 0, device = null, dead = emptySet(), setup = it.setup.copy(routes = emptyMap(), sessions = emptyMap(), off = emptySet())) }, Flowchart.inner(w, device))
    }

    fun save(w: World, device: Int, name: String): Turn {
        val scheme = schemeOf(w, device, name) ?: return no(w, Problem.TOO_FEW)
        return Turn(w.copy(blueprints = (w.blueprints.filter { it.name != name } + scheme).takeLast(MAX_BLUEPRINTS)))
    }

    fun forget(w: World, name: String): Turn = Turn(w.copy(blueprints = w.blueprints.filter { it.name != name }))

    /** The same device once more, in the same point. */
    fun copyDevice(w: World, device: Int): Turn {
        val d = w.device(device) ?: return no(w, Problem.GONE)
        return stamp(w, schemeOf(w, device, d.name) ?: return no(w, Problem.TOO_FEW), d.place, d.unit, d.size)
    }

    /** The smallest case the scheme fits into, null when none is big enough. */
    fun caseFor(scheme: Blueprint): Chassis? = Chassis.entries.firstOrNull { it.slots >= scheme.blocks.count { b -> b.type !in Pipeline.builtIn } && it.units >= scheme.blocks.count { b -> b.type.isBoard } }

    fun priceOf(w: World, scheme: Blueprint, place: Int): Double = if (isSite(w, place)) 0.0 else scheme.price + priceOfDevice(w, place, caseFor(scheme) ?: Chassis.LARGE)

    /** Puts a saved device into a point: the case with all blocks. */
    fun stamp(w: World, scheme: Blueprint, place: Int, unit: Int = 0, size: Chassis = caseFor(scheme) ?: Chassis.LARGE): Turn {
        val isSite = isSite(w, place)
        if (!isSite && scheme.blocks.any { !w.has(it.type.research) }) return no(w, Problem.NOT_STUDIED)
        val case = addDevice(w, place, size, unit, scheme.name, isEmpty = true)
        if (case.problem != null) return no(w, case.problem)
        val d = case.world.devices.last()
        // The scheme brings what is built in itself.
        val empty = case.world.copy(money = case.world.money + if (isSite) 0.0 else BlockType.COPY.priceAt(0), blocks = w.blocks, wires = w.wires)
        if (scheme.blocks.count { it.type !in Pipeline.builtIn } > room(empty, d)) return no(w, Problem.FULL)
        if (scheme.blocks.count { it.type.isBoard } > size.units) return no(w, Problem.NO_FRONT)
        val price = if (isSite) 0.0 else scheme.price
        if (empty.money < price) return no(w, Problem.NO_MONEY)
        val limit = if (isSite) w.orders.firstOrNull { it.place == place }?.site?.blockLevel ?: 1 else Int.MAX_VALUE
        var id = empty.nextId
        val ids = scheme.blocks.associate { it.id to id++ }
        fun jack(ref: String) = ids[ref.substringBefore(':').toIntOrNull()]?.let { "$it:${ref.substringAfter(':')}" }
        val blocks = scheme.blocks.map { b ->
            b.copy(id = ids.getValue(b.id), place = place, device = d.id, level = b.level.coerceAtMost(limit), setup = b.setup.copy(vlans = b.setup.vlans.mapNotNull { (k, v) -> jack(k)?.let { it to v } }.toMap()))
        }
        val put = empty.copy(money = empty.money - price, blocks = empty.blocks + blocks, nextId = id)
        if (scheme.wires.isEmpty()) return Turn(Pipeline.wire(put, d.id).copy(edits = w.edits + 1))
        val lines = scheme.wires.mapNotNull { x -> val a = ids[x.a.block]; val b = ids[x.b.block]; if (a == null || b == null) null else Wire(id++, End(a, x.a.socket), End(b, x.b.socket)) }
        return Turn(put.copy(wires = put.wires + lines, nextId = id, edits = w.edits + 1))
    }

    // ---------------------------------------------------------------- research, orders, city

    fun study(w: World, r: Research): Turn = when {
        r in w.research -> no(w, Problem.GONE)
        r.before?.let { it !in w.research } == true -> no(w, Problem.NOT_STUDIED)
        w.points < r.cost -> no(w, Problem.NO_POINTS)
        else -> Turn(w.copy(points = w.points - r.cost, research = w.research + r))
    }

    /** Opens the site of a client: its place appears on the canvas. */
    fun take(w: World, order: Int, name: String, x: Float, y: Float): Turn {
        val o = w.orders.firstOrNull { it.id == order && it.site != null && it.place == null } ?: return no(w, Problem.GONE)
        if (w.orders.any { it.place != null }) return no(w, Problem.CLIENT_LIMIT)
        val site = o.site!!
        val p = freeSpot(w, Place(w.nextId, PlaceKind.CLIENT, name, x, y))
        val next = w.copy(places = w.places + p, nextId = w.nextId + 1, orders = w.orders.map { if (it.id == order) it.copy(place = p.id) else it })
        return Turn(Orders.furnish(next, p.id, site).edited())
    }

    fun drop(w: World, order: Int): Turn {
        val o = w.orders.firstOrNull { it.id == order } ?: return no(w, Problem.GONE)
        val closed = o.place?.let { closePlace(w, it).world } ?: w
        return Turn(closed.copy(orders = closed.orders.filter { it.id != order }))
    }

    fun offer(w: World, o: Order): World = w.copy(orders = w.orders + o.copy(id = w.nextId), nextId = w.nextId + 1)

    fun starsFor(w: World): Int = Math.floor(Math.sqrt(w.earned / 15_000)).toInt()

    /** Begins in a new city: money and the network stay behind, stars, saved schemes and finished research go along. */
    fun newCity(w: World, city: City, cabinet: String): Turn {
        if (w.earned < NEW_CITY) return no(w, Problem.NO_MONEY)
        val fresh = World(
            money = START_MONEY * (1 + w.stars + starsFor(w)), points = 30.0, research = w.research.filter { it.before == null }.toSet(), blueprints = w.blueprints,
            city = city, stars = w.stars + starsFor(w), cities = w.cities + 1, seed = w.seed * 31 + 7, lastWall = w.lastWall, ordersDone = w.ordersDone, lessons = w.lessons
        )
        return Turn(openFirst(fresh, cabinet))
    }

    // ---------------------------------------------------------------- time

    /** One second of work. [report] is what the network does now, see [Engine.run]. */
    fun tick(w: World, report: Report, wall: Long = w.lastWall + 1000): Turn {
        val news = mutableListOf<News>()
        val sites = w.places.filter { it.kind == PlaceKind.CLIENT }.map { it.id }.toSet()
        val services = w.blocks.filter { it.type == BlockType.SUBSCRIBERS }.associateWith { Service.of(w, report, it) }
        val money = Money.of(w, report)
        val time = w.time + 1

        val groups = w.groups.map { g ->
            val (b, s) = services.entries.firstOrNull { it.key.id == g.block } ?: return@map g
            val p0 = w.place(b.place)
            // People of a big object come with its cables and stay as long as the contract.
            if (p0?.hall != null && b.segment == Segment.OFFICE) return@map g.copy(count = Area.homes(p0, b.segment).toDouble(), mood = (g.mood + (s.quality - g.mood) * 0.03).coerceIn(0.0, 1.0))
            if (b.place in sites || w.earned <= 0 && s.quality < 0.5) return@map g
            val market = reachOf(w.place(b.place) ?: return@map g, b.segment)
            // Nobody waits for a port for ever.
            val gone = (s.lines?.waiting ?: 0.0) * 0.005
            val patience = if (b.segment == Segment.FLATS || b.segment == Segment.ISP) 0.03 else 0.06
            val mood = (g.mood + (s.quality - g.mood) * patience).coerceIn(0.0, 1.0)
            val count = (when {
                mood > 0.7 -> g.count + market * 0.006 * Staff.fame(w) * (mood - 0.6) / 0.4
                mood < 0.5 -> g.count - g.count * 0.012 * (0.6 - mood) / 0.6
                else -> g.count
            } - gone).coerceIn(minOf(g.count, market * 0.1), maxOf(g.count, market))
            if (mood < 0.5 && g.mood >= 0.5) news += News(News.Kind.LEAVING, g.block, s.worst?.reason)
            g.copy(count = count, mood = mood)
        }

        // A long breakdown that ends after the player has changed the scheme is a repair.
        val isCalm = w.events.none { it.kind != EventKind.VIRAL && it.from <= w.time && it.until != Long.MAX_VALUE }
        val troubles = services.filter { it.key.place !in sites }.mapNotNull { (b, s) ->
            val old = w.troubles.firstOrNull { it.block == b.id }
            when {
                old != null && s.quality > 0.85 -> {
                    if (w.edits > old.editsAt && time - old.since >= 15 && isCalm) news += News(News.Kind.FIXED, b.id, old.reason)
                    null
                }
                old != null -> old
                s.quality < 0.65 && s.worst != null && isCalm -> Trouble(b.id, s.worst.reason, time, w.edits)
                else -> null
            }
        }

        val studied = w.blocks.filter { it.type == BlockType.ANALYZER && it.place !in sites }.sumOf { b ->
            val kinds = report.notes[b.id].orEmpty().keys.count { it.startsWith("kind:") }
            0.028 * Math.sqrt((report.load[b.id] ?: 0.0).coerceAtMost(b.speed)) * (1 + 0.15 * kinds)
        } + if (money.income > 0) 0.03 else 0.0

        var next = w.copy(
            time = time, lastWall = wall, groups = groups, troubles = troubles, points = w.points + studied + news.count { it.kind == News.Kind.FIXED } * 10,
            money = (w.money + money.net).coerceAtLeast(0.0), earned = w.earned + money.income
        )
        if (w.money > 0 && next.money <= 0.0 && money.net < 0) news += News(News.Kind.BROKE)
        next = meters(next, report, news)
        next = orders(next, report, news)
        next = events(next, news)
        next = Staff.tick(next, report, news, Random(w.seed * 7_919 + next.time))
        return Turn(next, null, news)
    }

    /** What the other networks count: traffic for the bill, and leaks, which they do not bear for long. */
    private fun meters(w: World, report: Report, news: MutableList<News>): World {
        val uplinks = w.blocks.filter { it.peer != null && !isSite(w, it.place) }
        val hasLeak = w.blocks.any { b -> b.type == BlockType.BGP && b.setup.sessions.values.any { it.announce == Session.Announce.ALL } }
        val isStep = w.time % Meter.STEP == 0L
        if (!isStep && !hasLeak && w.meters.values.none { it.leakSince > 0 }) return w
        val leaks = if (hasLeak) Net(w).leaks.map { it.block.id }.toSet() else emptySet()
        return w.copy(meters = uplinks.mapNotNull { b ->
            var m = w.meters[b.id] ?: Meter()
            if (isStep && b.type == BlockType.UPLINK) m = m.copy(samples = (m.samples + (report.load[b.id] ?: 0.0).coerceAtMost(b.speed).toFloat()).takeLast(Meter.SIZE))
            m = when {
                b.id !in leaks -> m.copy(leakSince = 0)
                m.leakSince == 0L -> m.copy(leakSince = w.time)
                w.time - m.leakSince >= Meter.PATIENCE -> { news += News(News.Kind.SESSION_CLOSED, b.id); m.copy(leakSince = 0, closedUntil = w.time + Meter.CLOSED) }
                else -> m
            }
            if (m == Meter()) null else b.id to m
        }.toMap())
    }

    private fun orders(w: World, report: Report, news: MutableList<News>): World {
        var next = w
        w.orders.forEach { o ->
            val isRight = when {
                o.hall != null -> o.place != null && isOnline(w, report, o.place)
                o.site != null -> o.place != null && Orders.check(w, report, o.place, o.site).values.all { it }
                // Looking for a spare way takes a walk through the network for every link, so it is not done every second.
                o.goal == Goal.RESERVE && w.time % 5 != 0L -> return@forEach
                else -> Orders.progress(w, report, o.goal!!, o.need) >= 1
            }
            val held = if (isRight) o.held + 1 else 0
            val limit = if (o.goal == Goal.RESERVE) 1 else Orders.HOLD
            next = if (held >= limit) {
                news += News(News.Kind.ORDER_DONE, order = o)
                val closed = o.place?.takeIf { o.hall == null }?.let { closePlace(next, it).world } ?: next
                closed.copy(orders = closed.orders.filter { it.id != o.id }, money = closed.money + o.money, earned = closed.earned + o.money, points = closed.points + o.points, ordersDone = closed.ordersDone + 1)
            } else next.copy(orders = next.orders.map { if (it.id == o.id) it.copy(held = held) else it })
        }
        if (w.time % 5 != 0L) return next
        // Two goals of the own network and one job of a client are on offer. What was done once comes back only as a bigger number.
        val own = next.orders.filter { it.site == null && it.hall == null }
        if (own.size < 2) Orders.next(next, report, own.mapNotNull { it.goal }.toSet(), doneGoals(next, report))?.let { next = offer(next, it) }
        if (next.ordersDone >= 3 && next.orders.none { it.site != null } && w.time % 60 == 0L) {
            val index = Orders.sites.indices.filter { Orders.needs(Orders.sites[it]).all { r -> r in next.research } }.randomOrNull(random(w))
            if (index != null) next = offer(next, Order(0, site = Orders.sites[index], need = index.toDouble(), money = Math.round((90 + next.earned * 0.05).coerceAtMost(15_000.0) / 5) * 5.0 * (1 + index * 0.15), points = 15.0 + index * 8))
        }
        // Big objects look for a provider that is known already; people of the sales find them sooner.
        val step = if (w.company.staff.any { it.role == Role.SALES && it.isHere(w) }) 120L else 300L
        if (next.earned > 1200 && Research.VLAN in next.research && next.orders.none { it.hall != null } && w.time % step == 0L) {
            val hall = Hall.entries.filter { h -> next.places.count { it.hall == h && it.parent == null } == next.places.filter { it.parent == null && it.hall != null }.groupingBy { it.hall }.eachCount().let { m -> Hall.entries.minOf { m[it] ?: 0 } } }.random(random(w))
            next = offer(next, Order(0, hall = hall, money = Math.round((hall.price + next.earned * 0.04).coerceAtMost(9000.0) / 10) * 10.0, points = 40.0))
        }
        return next
    }

    /** Everybody in a big object works. */
    private fun isOnline(w: World, report: Report, place: Int): Boolean = Floor.unserved(w, place).isEmpty() && w.nodes(place).all { n ->
        n.runs.all { it.isReady } && (n.runs.isEmpty() || w.blocks.filter { it.place == n.id && it.segment == Segment.OFFICE && it.peer == null }.all { Service.of(w, report, it).quality > 0.8 })
    }

    /** Goals the network already meets are not offered as new. */
    private fun doneGoals(w: World, report: Report): Set<Goal> =
        Goal.entries.filter { !it.isSite && it != Goal.HOSTS && it != Goal.TRAFFIC && it != Goal.RESERVE && it != Goal.CACHED && Orders.progress(w, report, it, 1.0) >= 1 }.toSet() +
            listOfNotNull(Goal.RESERVE.takeIf { Research.DYNAMIC in w.research && Orders.hasReserve(w) }, Goal.CACHED.takeIf { w.blocks.any { it.type == BlockType.CACHE && report.note(it.id, "hit") > 0 } }, Goal.CONNECT.takeIf { w.ordersDone > 0 })

    private fun random(w: World) = Random(w.seed * 1_000_003 + w.time)

    private fun events(w: World, news: MutableList<News>): World {
        val (over, going) = w.events.partition { it.until <= w.time }
        over.forEach { news += News(News.Kind.EVENT_OVER, event = it) }
        var next = w.copy(events = going)
        if (w.time % 60 != 0L || w.earned < 1500 || going.any { it.until != Long.MAX_VALUE || it.kind == EventKind.PULLED }) return next
        val random = random(w)
        if (random.nextInt(100) >= 22) return next
        val groups = w.blocks.filter { it.isNative && !isSite(w, it.place) && (w.group(it.id)?.mood ?: 0.0) > 0.6 }
        val exits = w.blocks.filter { it.type == BlockType.UPLINK && it.peer != null && !isSite(w, it.place) }
        val open = exits.filter { Dest.REST in it.peer!!.carries }
        val closed = if (w.blocks.any { it.type == BlockType.BGP }) Net(w).exits.filter { it.session != null && it.fault == null && it.block.type == BlockType.UPLINK && !it.carries(Dest.REST) && !isSite(w, it.block.place) } else emptyList()
        val routers = w.blocks.filter { it.type == BlockType.ROUTES && it.device != null && !isSite(w, it.place) }
        val (poles, ground) = w.wires.filter { it.link == Link.FIBRE && it.path.size > 1 && Streets.isCity(w, it) && it.brokenUntil <= w.time }.partition { it.isPole }
        val tangled = w.places.filter { Cords.mess(w, it.id) > 0.15 }
        val streets = w.places.filter { it.kind == PlaceKind.DISTRICT && it.laid.isNotEmpty() }
        val boards = w.blocks.filter { b -> b.type.isBoard && !isSite(w, b.place) && w.wires.any { it.ports.size > 3 && Lines.board(w, it)?.id == b.id } }
        val kinds = buildList {
            add(EventKind.VIRAL)
            if (w.earned > 4000 && groups.any { it.segment != Segment.OFFICE } && open.isNotEmpty()) add(EventKind.ATTACK)
            if (w.earned > 9000 && routers.isNotEmpty()) add(EventKind.ATTACK_DEVICE)
            if (w.earned > 3000 && ground.isNotEmpty()) add(EventKind.CUT)
            if (w.earned > 2000 && poles.isNotEmpty()) { add(EventKind.WIND); add(EventKind.WIND) }
            if (w.earned > 2500) add(EventKind.POWER)
            if (w.earned > 1500 && tangled.isNotEmpty()) { add(EventKind.PULLED); add(EventKind.PULLED) }
            if (w.earned > 8000 && exits.isNotEmpty()) add(EventKind.OUTAGE)
            if (w.earned > 5000 && streets.isNotEmpty()) add(EventKind.DIG)
            if (w.earned > 3000 && boards.isNotEmpty()) add(EventKind.BURN)
            if (w.earned > 9000 && closed.isNotEmpty()) add(EventKind.HIJACK)
        }
        // The warning comes first, the trouble half a minute later.
        val from = w.time + 30
        val event = when (kinds.random(random)) {
            EventKind.VIRAL -> Event(EventKind.VIRAL, from, from + 90)
            EventKind.ATTACK -> Event(EventKind.ATTACK, from, from + 75, groups.filter { it.segment != Segment.OFFICE }.random(random).id, open.maxOf { it.speed } * 0.7)
            EventKind.ATTACK_DEVICE -> Event(EventKind.ATTACK_DEVICE, from, from + 75, routers.random(random).device!!, 60.0)
EventKind.CUT -> Event(EventKind.CUT, from, from + 5, Streets.streets(ground.random(random).path).random(random))
            EventKind.WIND -> Event(EventKind.WIND, from, from + 5, Streets.streets(poles.random(random).path).random(random))
            EventKind.POWER -> Event(EventKind.POWER, from, from + 90, w.places.filter { it.kind != PlaceKind.CLIENT }.random(random).id, 0.0)
            EventKind.PULLED -> Event(EventKind.PULLED, from, Long.MAX_VALUE, tangled.random(random).let { p -> Cords.of(w, p.id).filter { !it.isNeat }.random(random).wire.id })
            EventKind.OUTAGE -> Event(EventKind.OUTAGE, from, from + 45, exits.map { it.peer!! }.distinct().random(random).ordinal)
            EventKind.DIG -> streets.random(random).let { p -> Event(EventKind.DIG, from, from + 60, p.id, p.laid.keys.sorted().random(random).toDouble()) }
            EventKind.BURN -> Event(EventKind.BURN, from, from + 5, boards.random(random).id, 2.0 + random.nextInt(4))
            EventKind.HIJACK -> Event(EventKind.HIJACK, from, from + 60, closed.random(random).block.id)
        }
        news += News(News.Kind.EVENT, event = event)
        next = next.copy(events = next.events + event)
        return next
    }

    /** What events, people, heat and power make of the network now. Called before every look at it. */
    fun weather(w0: World, /** A second has passed. After a change of the player nothing strikes once more. */ isNew: Boolean = true): World {
        var w = w0
        if (isNew) w0.events.filter { it.from == w0.time }.forEach { e ->
            when (e.kind) {
                EventKind.BURN -> {
                    val busy = w.wires.filter { Lines.board(w, it)?.id == e.target && it.ports.size > 1 }.flatMap { it.ports }
                    w = w.copy(blocks = w.blocks.map { b -> if (b.id == e.target) b.copy(dead = b.dead + busy.filter { b.isAlive(it) }.take(e.power.toInt())) else b })
                }
                EventKind.CUT, EventKind.WIND -> w = Staff.tear(w, e.target, e.kind == EventKind.WIND)
                // The worse the tangle, the longer somebody looks for the cord.
                EventKind.PULLED -> w.wires.firstOrNull { it.id == e.target }?.let { x -> w.block(x.a.block)?.place?.let { p -> w = Staff.add(w, JobKind.CORD, x.id, p, 8 + 30 * Cords.mess(w, p)) } }
                else -> Unit
            }
        }
        val waits = w.company.jobs.filter { it.kind == JobKind.CHANNEL || it.kind == JobKind.CORD }.map { it.target }.toSet()
        fun isDown(x: Wire) = x.id in waits || x.link == Link.FIBRE && Streets.isCut(w, x)
        if (w.wires.any { (isDown(it)) != (it.brokenUntil > w.time) }) w = w.copy(wires = w.wires.map { it.copy(brokenUntil = if (isDown(it)) Long.MAX_VALUE else 0) })
        if (w.devices.any { Power.isOff(w, it) != it.isOff }) w = w.copy(devices = w.devices.map { it.copy(isOff = Power.isOff(w, it)) })
        val pace = w.places.flatMap { p -> Heat.of(w, p.id).entries }.associate { it.key to Math.round(Heat.pace(it.value) * 100) / 100.0 }
        if (w.blocks.any { b -> b.device != null && (pace[b.device] ?: 1.0) != b.pace }) w = w.copy(blocks = w.blocks.map { b -> if (b.device == null) b else b.copy(pace = pace[b.device] ?: 1.0) })
        return w
    }

    /** Time with the app closed: half of the usual profit, eight hours at most, nothing bad happens. */
    fun away(w: World, wall: Long): Pair<World, Away> {
        val seconds = ((wall - w.lastWall) / 1000).coerceAtLeast(0)
        val counted = seconds.coerceAtMost(AWAY_LIMIT)
        if (seconds < 5) return w.copy(lastWall = if (seconds > 0) wall else w.lastWall) to Away(seconds, 0, 0.0, 0.0)
        val quarter = World.DAY / 4
        val calm = w.copy(events = w.events.filter { it.until == Long.MAX_VALUE }, time = w.time - w.time % World.DAY + quarter, meters = w.meters.mapValues { it.value.copy(closedUntil = 0) }, wires = w.wires.map { it.copy(brokenUntil = 0) }, devices = w.devices.map { it.copy(isOff = false) })
        val report = Engine(calm).run()
        val money = (Money.of(calm, report).net * counted * 0.5).coerceAtLeast(0.0)
        val points = calm.blocks.filter { it.type == BlockType.ANALYZER }.sumOf { 0.028 * Math.sqrt((report.load[it.id] ?: 0.0).coerceAtMost(it.speed)) } * counted * 0.25
        return w.copy(money = w.money + money, earned = w.earned + money, points = w.points + points, lastWall = wall) to Away(seconds, counted, money, points)
    }

    /** The grid of the map. */
    const val CELL = 20f
    /** How far from the middle of a canvas something may stand. */
    const val EDGE = 6000f
    private const val ISP_MARKET = 250.0
}
