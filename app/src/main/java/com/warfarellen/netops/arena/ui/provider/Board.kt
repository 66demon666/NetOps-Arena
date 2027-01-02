package com.warfarellen.netops.arena.ui.provider

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Shape
import com.warfarellen.netops.arena.engine.provider.Socket
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import kotlin.math.abs
import kotlin.math.hypot

/** Which scheme is open: the map of the city, one point, or the inside of one device. */
internal sealed interface View {
    data object City : View
    data class Point(val id: Int) : View
    data class Inside(val id: Int) : View

    /** Name for the memory of where the player looked. */
    val key: String get() = when (this) { City -> "c"; is Point -> "p$id"; is Inside -> "d$id" }

    /** One level up, null from the map. */
    fun up(w: World): View? = when (this) {
        City -> null
        is Point -> City
        is Inside -> w.device(id)?.let { Point(it.place) } ?: City
    }

    /** The same scheme, or the nearest one above it when a point or a device has gone. */
    fun alive(w: World): View = when (this) {
        City -> this
        is Point -> if (w.place(id) != null) this else City
        is Inside -> if (w.device(id) != null) this else City
    }

    companion object {
        fun of(key: String): View = when (key.firstOrNull()) { 'p' -> Point(key.drop(1).toInt()); 'd' -> Inside(key.drop(1).toInt()); else -> City }
        /** The scheme a block stands on. */
        fun of(b: Block): View = b.device?.let { Inside(it) } ?: Point(b.place)
    }
}

internal enum class Side { LEFT, RIGHT, DOWN }

/** A socket on the canvas. On the map every card has one without a [socket]: a channel or a contract begins there. */
internal class Spot(val end: End, val socket: Socket?, val type: BlockType?, val x: Float, val y: Float, val side: Side)

/** A box on the canvas. Exactly one of [block], [device], [place] and [peer] is there. */
internal class Node(val x: Float, val y: Float, val width: Float, val height: Float, val spots: List<Spot>, inside: List<Block>, val block: Block? = null, val device: Device? = null, val place: Place? = null, val peer: Peer? = null) {
    /** All blocks the box stands for, so that a packet and its loss are seen on every level. */
    val ids: Set<Int> = inside.map { it.id }.toSet()
    val key: String = block?.let { "b${it.id}" } ?: device?.let { "d${it.id}" } ?: place?.let { "p${it.id}" } ?: peer!!.name
    /** The scheme behind a double tap. */
    val door: View? get() = device?.let { View.Inside(it.id) } ?: place?.let { View.Point(it.id) }
    fun holds(px: Float, py: Float) = px in x..x + width && py in y..y + height
}

/** A line between two boxes: a [wire], or on the map the [cable] of a contract. */
internal class Line(val wire: Wire?, val cable: Block?, val a: Node, val b: Node, private val shape: (Pair<Float, Float>, Pair<Float, Float>) -> Curve) {
    fun curve(shift: (Node) -> Pair<Float, Float> = { 0f to 0f }): Curve = shape(shift(a), shift(b))
}

/** What is under a finger. */
internal sealed interface Hit {
    data class OnSpot(val spot: Spot) : Hit
    data class OnNode(val node: Node) : Hit
    data class OnLine(val line: Line) : Hit
    /** The red mark on a box: the block where packets are lost. */
    data class OnFault(val block: Int) : Hit
    data object Nothing : Hit
}

/** Where everything stands on the open scheme, in units of the canvas. Built again after every change. */
internal class Board(val world: World, val view: View = View.City) {
    val nodes: List<Node> = when (view) {
        View.City -> world.places.map(::card) + Peer.entries.map(::card)
        is View.Point -> world.blocks.filter { it.place == view.id && it.device == null }.map(::box) + world.devices.filter { it.place == view.id }.map(::case)
        is View.Inside -> world.inside(view.id).map(::box)
    }
    val spots: Map<End, Spot> = nodes.flatMap { it.spots }.associateBy { it.end }
    private val byBlock: Map<Int, Node> = HashMap<Int, Node>().apply { nodes.forEach { n -> if (n.peer == null) n.ids.forEach { put(it, n) } } }
    val lines: List<Line> = if (view == View.City) ways() else world.wires.mapNotNull(::wire)

    private fun box(b: Block) = Node(b.x, b.y, Shape.WIDTH, Shape.height(b.type), b.type.sockets.filter { it.id != "far" }.map { s ->
        val (dx, dy) = Shape.at(b.type, s.id)
        Spot(End(b.id, s.id), s, b.type, b.x + dx, b.y + dy, if (dx == 0f) Side.LEFT else Side.RIGHT)
    }, listOf(b), block = b)

    private fun case(d: Device): Node {
        val inside = world.inside(d.id)
        val boards = inside.filter { it.type == BlockType.PORTS }
        return Node(d.x, d.y, Shape.DEVICE, Shape.deviceHeight(boards.size), boards.flatMapIndexed { i, b ->
            BlockType.JACKS.map { j -> Shape.jackAt(i, j).let { (dx, dy) -> Spot(End(b.id, j), b.type.socket(j), b.type, d.x + dx, d.y + dy, Side.DOWN) } }
        }, inside, device = d)
    }

    private fun card(p: Place) = Node(p.x, p.y, Place.WIDTH, Place.HEIGHT, if (p.kind == PlaceKind.CLIENT) emptyList() else listOf(Spot(spotOf(p.id), null, null, p.x + Place.WIDTH / 2, p.y + Place.HEIGHT, Side.DOWN)),
        world.blocks.filter { it.place == p.id }, place = p)

    private fun card(p: Peer) = Node(p.x, p.y, Place.WIDTH, Place.HEIGHT, listOf(Spot(spotOf(p), null, null, p.x + Place.WIDTH / 2, p.y + Place.HEIGHT, Side.DOWN)), world.blocks.filter { it.peer == p && !world.isSite(it.place) }, peer = p)

    private fun wire(w: Wire): Line? {
        val a = spots[w.a] ?: return null
        val b = spots[w.b] ?: return null
        return Line(w, null, node(w.a.block) ?: return null, node(w.b.block) ?: return null) { (ax, ay), (bx, by) -> Curve.of(a.x + ax, a.y + ay, a.side, b.x + bx, b.y + by, b.side) }
    }

    /** Channels and contracts on the map. Several between the same two cards go side by side. */
    private fun ways(): List<Line> {
        val count = HashMap<Set<String>, Int>()
        fun line(w: Wire?, cable: Block?, a: Node, b: Node): Line {
            val n = count.merge(setOf(a.key, b.key), 1, Int::plus)!! - 1
            val bend = if (n == 0) 0f else (if (n % 2 == 1) 1 else -1) * (n + 1) / 2 * 46f
            return Line(w, cable, a, b) { (ax, ay), (bx, by) -> Curve.between(a.x + a.width / 2 + ax, a.y + a.height / 2 + ay, b.x + b.width / 2 + bx, b.y + b.height / 2 + by, bend) }
        }
        val channels = world.wires.filter { it.link != Link.LOCAL }.mapNotNull { w -> line(w, null, node(w.a.block) ?: return@mapNotNull null, node(w.b.block) ?: return@mapNotNull null) }
        val cables = world.blocks.filter { it.peer != null && !world.isSite(it.place) }.mapNotNull { b -> line(null, b, node(b.id) ?: return@mapNotNull null, nodes.first { it.peer == b.peer }) }
        return channels + cables
    }

    fun node(block: Int): Node? = byBlock[block]

    /** [faults] are blocks with a red mark now. */
    fun hit(x: Float, y: Float, slop: Float, faults: Set<Int> = emptySet()): Hit {
        nodes.asReversed().forEach { n ->
            if (hypot(x - (n.x + n.width), y - n.y) <= maxOf(slop, FAULT + 4)) fault(n, faults)?.let { return Hit.OnFault(it) }
            n.spots.filter { s ->
                when (s.side) {
                    // The whole label of a socket can be touched, not the small dot alone.
                    Side.LEFT -> abs(s.y - y) <= Shape.ROW / 2 + 1 && x in s.x - slop..s.x + n.width * 0.42f
                    Side.RIGHT -> abs(s.y - y) <= Shape.ROW / 2 + 1 && x in s.x - n.width * 0.42f..s.x + slop
                    Side.DOWN -> abs(s.x - x) <= 20 && abs(s.y - y) <= Shape.JACK_ROW / 2
                }
            }.minByOrNull { hypot(it.x - x, it.y - y) }?.let { return Hit.OnSpot(it) }
        }
        nodes.lastOrNull { it.holds(x, y) }?.let { return Hit.OnNode(it) }
        spots.values.filter { hypot(it.x - x, it.y - y) <= slop }.minByOrNull { hypot(it.x - x, it.y - y) }?.let { return Hit.OnSpot(it) }
        lines.map { l -> l.curve().let { c -> l to (0..24).minOf { i -> c.at(i / 24f).let { hypot(it.first - x, it.second - y) } } } }.filter { it.second <= slop }.minByOrNull { it.second }?.let { return Hit.OnLine(it.first) }
        return Hit.Nothing
    }

    /** The first block with a fault in a box. */
    fun fault(n: Node, faults: Set<Int>): Int? = if (n.peer != null) null else n.ids.firstOrNull { it in faults }

    /** The rectangle around everything on the scheme. */
    fun bounds(): FloatArray {
        // On the map strangers far away must not make the own points small.
        val list = if (view == View.City) nodes.filter { n -> n.place != null || n.ids.isNotEmpty() || n.peer == Peer.METRO } else nodes
        if (list.isEmpty()) return floatArrayOf(-40f, -40f, 460f, 420f)
        return floatArrayOf(list.minOf { it.x } - 30, list.minOf { it.y } - 30, list.maxOf { it.x + it.width } + 30, list.maxOf { it.y + it.height } + 30)
    }

    companion object {
        const val FAULT = 12f
        /** Pseudo sockets of the cards on the map. */
        fun spotOf(place: Int) = End(-place, "place")
        fun spotOf(peer: Peer) = End(-1 - peer.ordinal, "peer")
        fun placeOf(e: End): Int? = if (e.socket == "place") -e.block else null
        fun peerOf(e: End): Peer? = if (e.socket == "peer") Peer.entries[-1 - e.block] else null
    }
}

/** Whether a line may be led between two sockets, real ones or those of the map. */
internal fun fits(board: Board, a: End, b: End): Boolean {
    val w = board.world
    fun isOwn(place: Int?) = place != null && w.place(place)?.let { it.kind != PlaceKind.CLIENT } == true
    val (p, q) = Board.placeOf(a) to Board.placeOf(b)
    return when {
        a.block >= 0 && b.block >= 0 -> Provider.fits(w, a, b) == null
        p != null && q != null -> p != q && isOwn(p) && isOwn(q)
        else -> isOwn(p ?: q) && (Board.peerOf(a) ?: Board.peerOf(b)) != null
    }
}

/** A smooth line. */
internal class Curve(val ax: Float, val ay: Float, val cx: Float, val cy: Float, val dx: Float, val dy: Float, val bx: Float, val by: Float) {
    fun at(t: Float): Pair<Float, Float> {
        val u = 1 - t
        val p = u * u * u
        val q = 3 * u * u * t
        val r = 3 * u * t * t
        val s = t * t * t
        return p * ax + q * cx + r * dx + s * bx to p * ay + q * cy + r * dy + s * by
    }

    companion object {
        /** Leaves every socket the way it looks. */
        fun of(ax: Float, ay: Float, aSide: Side, bx: Float, by: Float, bSide: Side): Curve {
            val reach = (hypot(bx - ax, by - ay) * 0.4f).coerceIn(28f, 260f)
            fun x(v: Float, s: Side) = when (s) { Side.LEFT -> v - reach; Side.RIGHT -> v + reach; Side.DOWN -> v }
            fun y(v: Float, s: Side) = if (s == Side.DOWN) v + reach else v
            return Curve(ax, ay, x(ax, aSide), y(ay, aSide), x(bx, bSide), y(by, bSide), bx, by)
        }

        fun between(ax: Float, ay: Float, bx: Float, by: Float, bend: Float): Curve {
            val d = hypot(bx - ax, by - ay).coerceAtLeast(1f)
            val nx = -(by - ay) / d * bend
            val ny = (bx - ax) / d * bend
            return Curve(ax, ay, ax + (bx - ax) / 3 + nx, ay + (by - ay) / 3 + ny, ax + (bx - ax) * 2 / 3 + nx, ay + (by - ay) * 2 / 3 + ny, bx, by)
        }
    }
}

/** The first steps of a new player: one thing to do now, on which scheme, and what to touch for it. */
internal class Step(val text: Int, val view: View, val build: BlockType? = null, val from: End? = null, val to: End? = null, /** A contract to sign. */ val peer: Peer? = null, /** An empty case to put into the point. */ val isCase: Boolean = false) {
    val isDone: Boolean get() = build == null && from == null && peer == null && !isCase
}

internal fun firstStep(w: World): Step? {
    if (w.ordersDone > 0 || w.places.size > 1) return null
    val place = w.places.firstOrNull()?.id ?: return null
    fun of(t: BlockType) = w.blocks.firstOrNull { it.type == t }?.id
    val people = of(BlockType.SUBSCRIBERS) ?: return null
    if (of(BlockType.MAC) != null) return null
    val net = of(BlockType.UPLINK) ?: return Step(R.string.provider_step_contract, View.City, peer = Peer.METRO)
    val device = w.devices.firstOrNull()?.id ?: return Step(R.string.provider_step_case, View.Point(place), isCase = true)
    val inside = View.Inside(device)
    val ports = of(BlockType.PORTS) ?: return Step(R.string.provider_step_ports, inside, build = BlockType.PORTS)
    val copy = of(BlockType.COPY) ?: return Step(R.string.provider_step_copy, inside, build = BlockType.COPY)
    if (w.wireAt(ports, "rx") == null) return Step(R.string.provider_step_rx, inside, from = End(ports, "rx"), to = End(copy, "in"))
    if (w.wireAt(copy, "all") == null) return Step(R.string.provider_step_tx, inside, from = End(copy, "all"), to = End(ports, "tx"))
    fun free(from: Int) = BlockType.JACKS.drop(from).firstOrNull { w.wireAt(ports, it) == null }?.let { End(ports, it) }
    if (w.wireAt(people, "line") == null) return Step(R.string.provider_step_cable_people, View.Point(place), from = End(people, "line"), to = free(0))
    if (w.wireAt(net, "line") == null) return Step(R.string.provider_step_cable_net, View.Point(place), from = End(net, "line"), to = free(3))
    return Step(R.string.provider_step_done, View.Point(place))
}
