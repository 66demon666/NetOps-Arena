package com.warfarellen.netops.arena.engine.provider

import kotlin.random.Random

/** Why an action of the player cannot be done. */
enum class Problem {
    NO_MONEY, NO_POINTS,
    /** No units left in the rack of the point. */
    NO_SPACE,
    /** The case of the device is full. */
    FULL,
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
    LITTLE_TRAFFIC, GONE
}

/** Something the player should hear about. */
data class News(val kind: Kind, val block: Int = 0, val reason: Reason? = null, val event: Event? = null, val order: Order? = null) {
    enum class Kind { EVENT, EVENT_OVER, ORDER_DONE, FIXED, LEAVING, BROKE, SESSION_CLOSED }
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
        val place = p.copy(laid = Area.first(p.kind))
        val blocks = p.kind.segments.mapIndexed { i, s -> Block(id + i, BlockType.SUBSCRIBERS, p.id, 0f, 0f, segment = s) }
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
    private fun spreadOut(w: World, place: Int): World = w.blocks.filter { it.place == place && it.type == BlockType.SUBSCRIBERS && it.peer == null }.flatMap { w.bundles(it.id) }.fold(w) { now, x -> fill(now, x.id) }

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
        fun isNear(x: Float, y: Float) = p.x < x + Place.WIDTH + GAP && x < p.x + Place.WIDTH + GAP && p.y < y + Place.HEIGHT + GAP && y < p.y + Place.HEIGHT + GAP
        return w.places.any { it.id != p.id && isNear(it.x, it.y) } || Peer.entries.any { isNear(it.x, it.y) }
    }

    /** The next point of a kind costs more than the one before, as good floors in a city end. */
    fun priceOfPlace(w: World, kind: PlaceKind): Double = kind.price * Math.pow(1.35, w.places.count { it.kind == kind }.toDouble() - if (kind == PlaceKind.CABINET) 1 else 0) * w.city.rent

    /** The nearest spot of the map that is free. */
    fun freeSpot(w: World, p: Place): Place {
        if (!overlaps(w, p)) return p
        for (r in 1..60) for (dy in -r..r) for (dx in -r..r) {
            if (maxOf(Math.abs(dx), Math.abs(dy)) != r) continue
            val q = p.copy(x = snap(p.x + dx * 80f), y = snap(p.y + dy * 60f))
            if (!overlaps(w, q)) return q
        }
        return p
    }

    fun openPlace(w: World, kind: PlaceKind, name: String, x: Float, y: Float): Turn {
        val price = priceOfPlace(w, kind)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(addPlace(w.copy(money = w.money - price), freeSpot(w, Place(w.nextId, kind, name, x, y))).edited())
    }

    /** Closes a point: its rent ends and a part of the price of its blocks comes back. */
    fun closePlace(w: World, place: Int): Turn {
        if (w.place(place) == null) return no(w, Problem.GONE)
        if (w.places.count { it.kind != PlaceKind.CLIENT } <= 1 && !isSite(w, place)) return no(w, Problem.LAST_PLACE)
        val ids = withFarEnds(w, w.blocks.filter { it.place == place }.map { it.id }.toSet())
        val devices = w.devices.filter { it.place == place }
        val wires = w.wires.filter { it.a.block in ids || it.b.block in ids }
        val targets = ids + devices.map { it.id } + wires.map { it.id }
        val back = if (isSite(w, place)) 0.0 else w.blocks.filter { it.id in ids }.sumOf { refundOf(it) } + devices.sumOf { refundOf(it) }
        return Turn(w.copy(
            money = w.money + back, places = w.places.filter { it.id != place }, blocks = w.blocks.filter { it.id !in ids }, groups = w.groups.filter { it.block !in ids },
            wires = w.wires - wires.toSet(), devices = w.devices - devices.toSet(), meters = w.meters - ids, troubles = w.troubles.filter { it.block !in ids },
            events = w.events.filter { it.kind == EventKind.OUTAGE || it.target !in targets }, orders = w.orders.mapNotNull { o -> if (o.place != place) o else null }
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
        val q = p.copy(x = snap(x), y = snap(y))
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
    fun snap(v: Float): Float = (Math.round(v / Shape.CELL) * Shape.CELL).coerceIn(-EDGE, EDGE)

    private fun isFree(x: Float, y: Float, width: Float, height: Float, others: List<Box>) =
        others.none { o -> x < o.x + o.width + Shape.GAP && o.x < x + width + Shape.GAP && y < o.y + o.height + Shape.CELL && o.y < y + height + Shape.CELL }

    /** Whether the blocks could stand there, for the shadow under a finger. */
    fun canStand(w: World, positions: Map<Int, Pair<Float, Float>>): Boolean = move(w, positions).problem == null

    /** The spot nearest to ([x], [y]) that nothing covers. */
    private fun spot(others: List<Box>, width: Float, height: Float, x: Float, y: Float): Pair<Float, Float> {
        val cx = snap(x)
        val cy = snap(y)
        if (isFree(cx, cy, width, height, others)) return cx to cy
        for (r in 1..80) {
            val ring = (-r..r).flatMap { dy -> (-r..r).mapNotNull { dx -> if (maxOf(Math.abs(dx), Math.abs(dy)) == r) cx + dx * 2 * Shape.CELL to cy + dy * 2 * Shape.CELL else null } }
            ring.filter { isFree(it.first, it.second, width, height, others) }.minByOrNull { Math.hypot((it.first - cx).toDouble(), (it.second - cy).toDouble()) }?.let { return it }
        }
        return cx to cy
    }

    private class Box(val x: Float, val y: Float, val width: Float, val height: Float)
    /** A board stands on the scheme twice: what it receives and what it sends. */
    private fun boxes(b: Block): List<Box> = if (!b.type.isBoard) listOf(Box(b.x, b.y, Shape.WIDTH, Shape.height(b.type))) else listOf(Box(b.x, b.y, Shape.WIDTH, Shape.height(b.type)), Box(b.tx, b.ty, Shape.WIDTH, Shape.sendHeight()))

    /** A free spot for a block inside [device]. */
    fun spot(w: World, device: Int, type: BlockType, x: Float, y: Float): Pair<Float, Float> = spot(w.inside(device).flatMap(::boxes), Shape.WIDTH, Shape.height(type), x, y)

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

    private fun refundOf(d: Device) = (d.size.price - Chassis.SMALL.price) * REFUND
    /** What comes back for a device with everything in it. */
    fun refund(w: World, d: Device): Double = if (isSite(w, d.place)) 0.0 else refundOf(d) + w.inside(d.id).sumOf { refundOf(it) }

    /** Puts an empty case into the rack, as near to [unit] as it fits; 0 is right under the panels. */
    fun addDevice(w: World, place: Int, size: Chassis, unit: Int = 0, name: String = ""): Turn {
        if (w.place(place) == null) return no(w, Problem.OUTSIDE)
        val at = Rack.spot(w, place, size.units, unit) ?: return no(w, Problem.NO_SPACE)
        val price = priceOfDevice(w, place, size)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, devices = w.devices + Device(w.nextId, name, place, at, size), nextId = w.nextId + 1).edited())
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
        val own = d.size.slots - w.inside(d.id).size
        val limit = w.orders.firstOrNull { it.place == d.place }?.site?.slots ?: return own
        return minOf(own, limit - w.blocks.count { it.place == d.place && it.device != null })
    }

    fun build(w: World, type: BlockType, device: Int, x: Float, y: Float): Turn {
        val d = w.device(device) ?: return no(w, Problem.OUTSIDE)
        if (type.isOnPanel) return no(w, Problem.OUTSIDE)
        if (!w.has(type.research) && !isSite(w, d.place)) return no(w, Problem.NOT_STUDIED)
        if (room(w, d) <= 0) return no(w, Problem.FULL)
        val boards = w.boards(device)
        if (type.isBoard && boards.size >= d.size.units) return no(w, Problem.NO_FRONT)
        val price = if (isSite(w, d.place)) 0.0 else type.priceAt(0)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val (bx, by) = spot(w, device, type, x, y)
        var b = Block(w.nextId, type, d.place, bx, by, device = device, setup = if (type == BlockType.COPP) Setup(limit = 10) else Setup())
        if (type.isBoard) b = sendHalf(w, device, b)
        val next = w.copy(money = w.money - price, blocks = w.blocks + b, nextId = w.nextId + 1).edited()
        // One more board works like the first: what it receives goes the same way, and everything sent reaches its ports over the bus.
        val way = boards.firstNotNullOfOrNull { o -> w.wireAt(o.id, "rx")?.other(o.id, "rx") }
        return if (type.isBoard && way != null) Turn(next.copy(wires = next.wires + Wire(next.nextId, End(b.id, "rx"), way), nextId = next.nextId + 1)) else Turn(next)
    }

    /** Builds a block to the right of an outlet and joins the two: the quick way to draw a scheme. */
    fun buildAfter(w: World, type: BlockType, from: End): Turn {
        val b = w.block(from.block) ?: return no(w, Problem.GONE)
        val device = b.device ?: return no(w, Problem.OUTSIDE)
        val inlet = Flowchart.inlet(type, from.socket) ?: return no(w, Problem.SAME_WAY)
        val dy = Shape.at(b.type, from.socket).second - Shape.at(type, inlet).second
        val x = b.x + Shape.WIDTH + 100f
        val y = b.y + if (type.isBoard) 0f else dy
        // The sending halves are the end of a scheme: they give way, so that it goes on to the right. Other blocks stay, and a second branch goes below them.
        val ends = w.boards(device).filter { it.tx >= b.x + Shape.WIDTH && it.tx < x + Shape.WIDTH + Shape.GAP }
        val isOpen = ends.isNotEmpty() && isFree(snap(x), snap(y), Shape.WIDTH, Shape.height(type), w.inside(device).map { Box(it.x, it.y, Shape.WIDTH, Shape.height(it.type)) })
        val step = if (isOpen) snap(x + Shape.WIDTH + 100f) - ends.minOf { it.tx } else 0f
        val edge = ends.minOfOrNull { it.tx } ?: 0f
        val roomy = if (!isOpen) w else w.copy(blocks = w.blocks.map { o -> if (o.device != device) o else o.copy(x = if (o.x >= edge) snap(o.x + step) else o.x, tx = if (o.type.isBoard && o.tx >= edge) snap(o.tx + step) else o.tx) })
        val t = build(roomy, type, device, x, y)
        if (t.problem != null) return Turn(w, t.problem)
        return join(t.world, from, End(w.nextId, inlet)).let { j -> if (j.problem != null) Turn(w, j.problem) else Turn(j.world.copy(edits = w.edits + 1)) }
    }

    /** Puts a block into a wire. Whatever stands further on makes room for it. */
    fun insertInto(w: World, wire: Int, type: BlockType): Turn {
        val x = w.wires.firstOrNull { it.id == wire } ?: return no(w, Problem.GONE)
        val a = w.block(x.a.block) ?: return no(w, Problem.GONE)
        val b = w.block(x.b.block) ?: return no(w, Problem.GONE)
        val device = a.device ?: return no(w, Problem.OUTSIDE)
        val (inlet, outlet) = Flowchart.through(type, x.a.socket) ?: return no(w, Problem.SAME_WAY)
        if (a.type.socket(x.a.socket)?.way == Way.LINE || b.device != device) return no(w, Problem.SAME_WAY)
        val step = Shape.WIDTH + 100f
        val from = if (x.b.socket == "tx") b.tx else b.x
        val isTight = from - a.x - Shape.WIDTH < step + Shape.GAP
        // A wire that leads back has nobody to push.
        val moved = if (!isTight || from <= a.x) w else w.copy(blocks = w.blocks.map { o ->
            if (o.device != device) o else o.copy(x = if (o.x >= from && o.id != a.id) snap(o.x + step) else o.x, tx = if (o.type.isBoard && o.tx >= from) snap(o.tx + step) else o.tx)
        })
        val dy = Shape.at(a.type, x.a.socket).second - Shape.at(type, inlet).second
        val t = build(moved, type, device, a.x + step, a.y + dy)
        if (t.problem != null) return Turn(w, t.problem)
        val id = w.nextId
        val cut = t.world.copy(wires = t.world.wires.filter { it.id != wire })
        val one = join(cut, x.a, End(id, inlet))
        if (one.problem != null) return Turn(w, one.problem)
        val two = join(one.world, End(id, outlet), x.b)
        return if (two.problem != null) Turn(w, two.problem) else Turn(two.world.copy(edits = w.edits + 1))
    }

    /** Puts the scheme of a device in order. */
    fun arrange(w: World, device: Int): Turn = if (w.device(device) == null) no(w, Problem.GONE) else Turn(Layout.arrange(w, device).edited())

    /** The stand gives points for the first time a task is done. */
    fun passLesson(w: World, number: Int): World = if (number in w.lessons) w else w.copy(lessons = w.lessons + number, points = w.points + (Stand.lessons.getOrNull(number)?.points ?: 0))

    /** Finds a place for the half of a board that sends: to the right of everything. */
    private fun sendHalf(w: World, device: Int, b: Block): Block {
        val others = w.inside(device).flatMap(::boxes) + Box(b.x, b.y, Shape.WIDTH, Shape.height(b.type))
        val first = w.boards(device).firstOrNull()
        val (x, y) = if (first != null) first.tx to first.ty + Shape.sendHeight() + 2 * Shape.CELL else b.x + 2 * (Shape.WIDTH + Shape.GAP) to b.y
        return spot(others, Shape.WIDTH, Shape.sendHeight(), x, y).let { b.copy(tx = it.first, ty = it.second) }
    }

    /** Moves blocks on the grid. Where something stands already nothing moves. Keys below zero are the halves of boards that send. */
    fun move(w: World, positions: Map<Int, Pair<Float, Float>>): Turn {
        val next = w.blocks.map { b ->
            val at = positions[b.id]
            val send = positions[-b.id]
            b.copy(x = at?.let { snap(it.first) } ?: b.x, y = at?.let { snap(it.second) } ?: b.y, tx = send?.let { snap(it.first) } ?: b.tx, ty = send?.let { snap(it.second) } ?: b.ty)
        }
        val devices = next.filter { it.id in positions || -it.id in positions }.mapNotNull { it.device }.toSet()
        val isCovered = devices.any { d ->
            val all = next.filter { it.device == d }.flatMap { b -> boxes(b).mapIndexed { i, o -> (if (i == 0) b.id else -b.id) to o } }
            val (moved, still) = all.partition { it.first in positions }
            moved.any { (_, a) -> still.any { (_, o) -> a.x < o.x + o.width && o.x < a.x + a.width && a.y < o.y + o.height && o.y < a.y + a.height } }
        }
        return if (isCovered) no(w, Problem.OVERLAP) else Turn(w.copy(blocks = next))
    }

    /** Takes away blocks, contracts with other networks and channels. People of a point and what belongs to a client stay. */
    fun remove(w: World, ids: Set<Int>): Turn {
        val all = withFarEnds(w, ids.filter { w.block(it)?.type == BlockType.TRUNK }.toSet()) + ids
        val gone = w.blocks.filter { it.id in all && !it.isNative && !(it.type == BlockType.UPLINK && isSite(w, it.place)) }
        if (gone.isEmpty()) return no(w, Problem.GONE)
        val set = gone.map { it.id }.toSet()
        return Turn(w.copy(
            money = w.money + gone.sumOf { refund(w, it) }, blocks = w.blocks.filter { it.id !in set }, wires = w.wires.filter { it.a.block !in set && it.b.block !in set },
            groups = w.groups.filter { it.block !in set }, meters = w.meters - set, troubles = w.troubles.filter { it.block !in set }
        ).edited())
    }

    fun upgradePrice(w: World, b: Block): Double = if (isSite(w, b.place)) 0.0 else priceAt(b, b.level)

    fun upgrade(w: World, id: Int): Turn {
        val b = w.block(id) ?: return no(w, Problem.GONE)
        if (b.type.speed <= 0 || b.level >= BlockType.MAX_LEVEL) return no(w, Problem.MAX_LEVEL)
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
        val b = Block(w.nextId, type, place, 0f, 0f, segment = if (isCustomer) Segment.ISP else null, peer = peer)
        return Turn(w.copy(money = w.money - peer.price, blocks = w.blocks + b, groups = if (isCustomer) w.groups + Group(b.id, 60.0) else w.groups, nextId = w.nextId + 1).edited())
    }

    /** Orders a channel between two points: its ends come to the cross panels of both. */
    fun channel(w: World, a: Int, b: Int, link: Link): Turn {
        if (a == b || w.place(a) == null || w.place(b) == null) return no(w, Problem.SAME_WAY)
        if (isSite(w, a) || isSite(w, b)) return no(w, Problem.CLIENT_LIMIT)
        if (link == Link.FIBRE && Research.FIBRE !in w.research) return no(w, Problem.NOT_STUDIED)
        val price = Money.linkPrice(w, a, b, link)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        var id = w.nextId
        val ends = listOf(a, b).map { p -> Block(id++, BlockType.TRUNK, p, 0f, 0f) }
        val wire = Wire(id++, End(ends[0].id, "far"), End(ends[1].id, "far"), link)
        return Turn(w.copy(money = w.money - price, blocks = w.blocks + ends, wires = w.wires + wire, nextId = id).edited())
    }

    fun upgradeWirePrice(w: World, x: Wire): Double = Money.linkPrice(w, w.block(x.a.block)?.place ?: 0, w.block(x.b.block)?.place ?: 0, x.link, x.level + 1)

    fun upgradeWire(w: World, wire: Int): Turn {
        val x = w.wires.firstOrNull { it.id == wire && it.link != Link.LOCAL } ?: return no(w, Problem.GONE)
        val price = upgradeWirePrice(w, x)
        if (w.money < price) return no(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - price, wires = w.wires.map { if (it.id == wire) it.copy(level = it.level + 1) else it }).edited())
    }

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
        if (s.way == t.way) return Problem.SAME_WAY
        return if (x.device != y.device) Problem.INSIDE_ONLY else null
    }

    /** Joins two sockets in any order. A wire that stood in an outlet or a jack gives way. */
    fun join(w: World, from: End, to: End): Turn {
        fits(w, from, to)?.let { return no(w, it) }
        val way = w.block(from.block)!!.type.socket(from.socket)!!.way
        val isLine = way == Way.LINE
        if (isLine) plug(w, from, to)?.let { return it }
        val (a, b) = if (isLine || way == Way.OUT) from to to else to to from
        val stays = w.wires.filter { o -> if (isLine) listOf(a, b).none { o.a == it || o.b == it } else o.a != a }
        return Turn(w.copy(wires = stays + Wire(w.nextId, a, b), nextId = w.nextId + 1).edited())
    }

    /** A cable that goes to access ports. A bundle of subscribers takes a port for every line as long as there are free ones, a device takes one. Null for other cables. */
    private fun plug(w: World, a: End, b: End): Turn? {
        val jack = listOf(a, b).firstOrNull { w.block(it.block)!!.type.isBoard && it.socket.startsWith("a") } ?: return null
        val other = if (jack === a) b else a
        val people = w.block(other.block)!!.takeIf { it.isNative }
        val wish = jack.socket.drop(1).toInt()
        val free = free(w, jack.block).sortedBy { if (it >= wish) it - wish else it + 1000 }
        val same = people?.let { w.bundles(it.id).firstOrNull { x -> x.a.block == jack.block || x.b.block == jack.block } }
        if (people != null) {
            if (free.isEmpty()) return no(w, Problem.NO_PORTS)
            val n = lack(w, people.id, jack.block).coerceIn(1, free.size)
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
        return if (x.link == Link.LOCAL) Turn(w.copy(wires = w.wires - x).edited()) else remove(w, setOf(x.a.block, x.b.block))
    }

    // ---------------------------------------------------------------- the catalogue

    /** The blocks with the wires between them. Settings that name what is outside are not kept. */
    private fun schemeOf(w: World, ids: Set<Int>, name: String): Blueprint? {
        val own = w.blocks.filter { it.id in ids && it.device != null }
        if (own.isEmpty() || own.any { it.device != own.first().device }) return null
        val set = own.map { it.id }.toSet()
        val x = own.minOf { it.x }
        val y = own.minOf { it.y }
        return Blueprint(name, own.map { it.copy(x = it.x - x, y = it.y - y, tx = if (it.type.isBoard) it.tx - x else 0f, ty = if (it.type.isBoard) it.ty - y else 0f, place = 0, device = null, dead = emptySet(), setup = it.setup.copy(routes = emptyMap(), sessions = emptyMap(), off = emptySet())) }, w.wires.filter { it.a.block in set && it.b.block in set })
    }

    fun save(w: World, ids: Set<Int>, name: String): Turn {
        val scheme = schemeOf(w, ids, name) ?: return no(w, Problem.TOO_FEW)
        return Turn(w.copy(blueprints = (w.blueprints.filter { it.name != name } + scheme).takeLast(MAX_BLUEPRINTS)))
    }

    fun forget(w: World, name: String): Turn = Turn(w.copy(blueprints = w.blueprints.filter { it.name != name }))

    fun copyOf(w: World, ids: Set<Int>, x: Float, y: Float): Turn {
        val device = w.blocks.firstOrNull { it.id in ids }?.device ?: return no(w, Problem.TOO_FEW)
        return schemeOf(w, ids, "")?.let { insert(w, it, device, x, y) } ?: no(w, Problem.TOO_FEW)
    }

    /** The same device once more, in the same point. */
    fun copyDevice(w: World, device: Int): Turn {
        val d = w.device(device) ?: return no(w, Problem.GONE)
        val scheme = schemeOf(w, w.inside(device).map { it.id }.toSet(), d.name) ?: return addDevice(w, d.place, d.size, d.unit, d.name)
        return stamp(w, scheme, d.place, d.unit, d.size)
    }

    /** The smallest case the scheme fits into, null when none is big enough. */
    fun caseFor(scheme: Blueprint): Chassis? = Chassis.entries.firstOrNull { it.slots >= scheme.blocks.size && it.units >= scheme.blocks.count { b -> b.type.isBoard } }

    fun priceOf(w: World, scheme: Blueprint, place: Int): Double = if (isSite(w, place)) 0.0 else scheme.price + priceOfDevice(w, place, caseFor(scheme) ?: Chassis.LARGE)

    /** Puts a saved device into a point: the case with all blocks and wires. */
    fun stamp(w: World, scheme: Blueprint, place: Int, unit: Int = 0, size: Chassis = caseFor(scheme) ?: Chassis.LARGE): Turn {
        val case = addDevice(w, place, size, unit, scheme.name)
        if (case.problem != null) return case
        val t = insert(case.world, scheme, case.world.devices.last().id, 0f, 0f)
        return if (t.problem != null) no(w, t.problem) else t
    }

    /** Builds the blocks of a saved scheme inside a device. */
    fun insert(w: World, scheme: Blueprint, device: Int, x: Float, y: Float): Turn {
        val d = w.device(device) ?: return no(w, Problem.OUTSIDE)
        val isSite = isSite(w, d.place)
        if (!isSite && scheme.blocks.any { !w.has(it.type.research) }) return no(w, Problem.NOT_STUDIED)
        if (scheme.blocks.size > room(w, d)) return no(w, Problem.FULL)
        if (w.boards(device).size + scheme.blocks.count { it.type.isBoard } > d.size.units) return no(w, Problem.NO_FRONT)
        val price = if (isSite) 0.0 else scheme.price
        if (w.money < price) return no(w, Problem.NO_MONEY)
        val limit = if (isSite) w.orders.firstOrNull { it.place == d.place }?.site?.blockLevel ?: 1 else Int.MAX_VALUE
        // The scheme keeps its shape, so a spot is looked for all of it at once.
        val parts = scheme.blocks.flatMap(::boxes)
        val (sx, sy) = spot(w.inside(device).flatMap(::boxes), parts.maxOf { it.x + it.width }, parts.maxOf { it.y + it.height }, x, y)
        var id = w.nextId
        val ids = scheme.blocks.associate { it.id to id++ }
        fun jack(ref: String) = ids[ref.substringBefore(':').toIntOrNull()]?.let { "$it:${ref.substringAfter(':')}" }
        val blocks = scheme.blocks.map { b ->
            b.copy(id = ids.getValue(b.id), place = d.place, device = device, x = sx + b.x, y = sy + b.y, tx = if (b.type.isBoard) sx + b.tx else 0f, ty = if (b.type.isBoard) sy + b.ty else 0f, level = b.level.coerceAtMost(limit),
                setup = b.setup.copy(vlans = b.setup.vlans.mapNotNull { (k, v) -> jack(k)?.let { it to v } }.toMap()))
        }
        val wires = scheme.wires.map { Wire(id++, it.a.copy(block = ids.getValue(it.a.block)), it.b.copy(block = ids.getValue(it.b.block))) }
        return Turn(w.copy(money = w.money - price, blocks = w.blocks + blocks, wires = w.wires + wires, nextId = id).edited())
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
            if (b.place in sites || w.earned <= 0 && s.quality < 0.5) return@map g
            val market = reachOf(w.place(b.place) ?: return@map g, b.segment)
            // Nobody waits for a port for ever.
            val gone = (s.lines?.waiting ?: 0.0) * 0.005
            val patience = if (b.segment == Segment.FLATS || b.segment == Segment.ISP) 0.03 else 0.06
            val mood = (g.mood + (s.quality - g.mood) * patience).coerceIn(0.0, 1.0)
            val count = (when {
                mood > 0.7 -> g.count + market * 0.006 * (mood - 0.6) / 0.4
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
                o.site != null -> o.place != null && Orders.check(w, report, o.place, o.site).values.all { it }
                // Looking for a spare way takes a walk through the network for every link, so it is not done every second.
                o.goal == Goal.RESERVE && w.time % 5 != 0L -> return@forEach
                else -> Orders.progress(w, report, o.goal!!, o.need) >= 1
            }
            val held = if (isRight) o.held + 1 else 0
            val limit = if (o.goal == Goal.RESERVE) 1 else Orders.HOLD
            next = if (held >= limit) {
                news += News(News.Kind.ORDER_DONE, order = o)
                val closed = o.place?.let { closePlace(next, it).world } ?: next
                closed.copy(orders = closed.orders.filter { it.id != o.id }, money = closed.money + o.money, earned = closed.earned + o.money, points = closed.points + o.points, ordersDone = closed.ordersDone + 1)
            } else next.copy(orders = next.orders.map { if (it.id == o.id) it.copy(held = held) else it })
        }
        if (w.time % 5 != 0L) return next
        // Two goals of the own network and one job of a client are on offer. What was done once comes back only as a bigger number.
        val own = next.orders.filter { it.site == null }
        if (own.size < 2) Orders.next(next, report, own.mapNotNull { it.goal }.toSet(), doneGoals(next, report))?.let { next = offer(next, it) }
        if (next.ordersDone >= 3 && next.orders.none { it.site != null } && w.time % 60 == 0L) {
            val index = Orders.sites.indices.filter { Orders.needs(Orders.sites[it]).all { r -> r in next.research } }.randomOrNull(random(w))
            if (index != null) next = offer(next, Order(0, site = Orders.sites[index], need = index.toDouble(), money = Math.round((90 + next.earned * 0.05).coerceAtMost(15_000.0) / 5) * 5.0 * (1 + index * 0.15), points = 15.0 + index * 8))
        }
        return next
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
        if (w.time % 60 != 0L || w.earned < 1500 || going.any { it.until != Long.MAX_VALUE }) return next
        val random = random(w)
        if (random.nextInt(100) >= 22) return next
        val groups = w.blocks.filter { it.isNative && !isSite(w, it.place) && (w.group(it.id)?.mood ?: 0.0) > 0.6 }
        val exits = w.blocks.filter { it.type == BlockType.UPLINK && it.peer != null && !isSite(w, it.place) }
        val open = exits.filter { Dest.REST in it.peer!!.carries }
        val closed = if (w.blocks.any { it.type == BlockType.BGP }) Net(w).exits.filter { it.session != null && it.fault == null && it.block.type == BlockType.UPLINK && !it.carries(Dest.REST) && !isSite(w, it.block.place) } else emptyList()
        val routers = w.blocks.filter { it.type == BlockType.ROUTES && it.device != null && !isSite(w, it.place) }
        val links = w.wires.filter { it.link != Link.LOCAL }
        val streets = w.places.filter { it.kind == PlaceKind.DISTRICT && it.laid.isNotEmpty() }
        val boards = w.blocks.filter { b -> b.type.isBoard && !isSite(w, b.place) && w.wires.any { it.ports.size > 3 && Lines.board(w, it)?.id == b.id } }
        val kinds = buildList {
            add(EventKind.VIRAL)
            if (w.earned > 4000 && groups.any { it.segment != Segment.OFFICE } && open.isNotEmpty()) add(EventKind.ATTACK)
            if (w.earned > 9000 && routers.isNotEmpty()) add(EventKind.ATTACK_DEVICE)
            if (w.earned > 9000 && links.isNotEmpty()) add(EventKind.CUT)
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
            EventKind.CUT -> links.random(random).let { Event(EventKind.CUT, from, from + if (it.link == Link.FIBRE) 90 else 50, it.id) }
            EventKind.OUTAGE -> Event(EventKind.OUTAGE, from, from + 45, exits.map { it.peer!! }.distinct().random(random).ordinal)
            EventKind.DIG -> streets.random(random).let { p -> Event(EventKind.DIG, from, from + 60, p.id, p.laid.keys.sorted().random(random).toDouble()) }
            EventKind.BURN -> Event(EventKind.BURN, from, from + 5, boards.random(random).id, 2.0 + random.nextInt(4))
            EventKind.HIJACK -> Event(EventKind.HIJACK, from, from + 60, closed.random(random).block.id)
        }
        news += News(News.Kind.EVENT, event = event)
        next = next.copy(events = next.events + event)
        return next
    }

    /** Cables of cuts that have begun and ports that have burnt. Called before every look at the network. */
    fun weather(w0: World): World {
        val w = w0.events.filter { it.kind == EventKind.BURN && it.from == w0.time }.fold(w0) { now, e ->
            val busy = now.wires.filter { Lines.board(now, it)?.id == e.target && it.ports.size > 1 }.flatMap { it.ports }
            now.copy(blocks = now.blocks.map { b -> if (b.id == e.target) b.copy(dead = b.dead + busy.filter { b.isAlive(it) }.take(e.power.toInt())) else b })
        }
        val cuts = w.events.filter { it.kind == EventKind.CUT && it.from <= w.time }.associate { it.target to it.until }
        if (w.wires.none { (cuts[it.id] ?: 0L) != it.brokenUntil }) return w
        return w.copy(wires = w.wires.map { it.copy(brokenUntil = cuts[it.id] ?: 0L) })
    }

    /** Time with the app closed: half of the usual profit, eight hours at most, nothing bad happens. */
    fun away(w: World, wall: Long): Pair<World, Away> {
        val seconds = ((wall - w.lastWall) / 1000).coerceAtLeast(0)
        val counted = seconds.coerceAtMost(AWAY_LIMIT)
        if (seconds < 5) return w.copy(lastWall = if (seconds > 0) wall else w.lastWall) to Away(seconds, 0, 0.0, 0.0)
        val quarter = World.DAY / 4
        val calm = w.copy(events = w.events.filter { it.until == Long.MAX_VALUE }, time = w.time - w.time % World.DAY + quarter, meters = w.meters.mapValues { it.value.copy(closedUntil = 0) }, wires = w.wires.map { it.copy(brokenUntil = 0) })
        val report = Engine(calm).run()
        val money = (Money.of(calm, report).net * counted * 0.5).coerceAtLeast(0.0)
        val points = calm.blocks.filter { it.type == BlockType.ANALYZER }.sumOf { 0.028 * Math.sqrt((report.load[it.id] ?: 0.0).coerceAtMost(it.speed)) } * counted * 0.25
        return w.copy(money = w.money + money, earned = w.earned + money, points = w.points + points, lastWall = wall) to Away(seconds, counted, money, points)
    }

    private const val GAP = 60f
    /** How far from the middle of a canvas something may stand. */
    const val EDGE = 6000f
    private const val ISP_MARKET = 250.0
}
