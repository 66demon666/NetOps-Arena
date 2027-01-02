package com.warfarellen.netops.arena.ui.provider

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Area
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Cable
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Rack
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Shape
import com.warfarellen.netops.arena.engine.provider.Socket
import com.warfarellen.netops.arena.engine.provider.Tracks
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import androidx.compose.ui.graphics.Path
import kotlin.math.abs
import kotlin.math.hypot

/** Which scheme is open: the map of the city, what lies around a point, its rack, or the inside of one device. */
internal sealed interface View {
    data object City : View
    /** The house, the streets, the hall or the floor of a client. */
    data class Around(val id: Int) : View
    /** The rack. */
    data class Point(val id: Int) : View
    data class Inside(val id: Int) : View

    /** Name for the memory of where the player looked. */
    val key: String get() = when (this) { City -> "c"; is Around -> "o$id"; is Point -> "p$id"; is Inside -> "d$id" }

    /** One level up, null from the map. */
    fun up(w: World): View? = when (this) {
        City -> null
        is Around, is Point -> City
        is Inside -> w.device(id)?.let { Point(it.place) } ?: City
    }

    /** The same scheme, or the nearest one above it when a point or a device has gone. */
    fun alive(w: World): View = when (this) {
        City -> this
        is Around -> if (w.place(id) != null) this else City
        is Point -> if (w.place(id) != null) this else City
        is Inside -> if (w.device(id) != null) this else City
    }

    /** The point the scheme belongs to. */
    fun place(w: World): Int? = when (this) { City -> null; is Around -> id; is Point -> id; is Inside -> w.device(id)?.place }

    companion object {
        fun of(key: String): View = when (key.firstOrNull()) { 'o' -> Around(key.drop(1).toInt()); 'p' -> Point(key.drop(1).toInt()); 'd' -> Inside(key.drop(1).toInt()); else -> City }
        /** The scheme a block stands on. */
        fun of(b: Block): View = b.device?.let { Inside(it) } ?: Point(b.place)
    }
}

internal enum class Side { LEFT, RIGHT, DOWN }

/**
 * A socket on the canvas. On the map every card has one without a [socket]: a channel or a contract begins there.
 * In the rack sockets are ports and lines of patch panels: [index] is the number of the line, [width] and [height] are their size.
 */
internal class Spot(val end: End, val socket: Socket?, val type: BlockType?, val x: Float, val y: Float, val side: Side, val index: Int = 0, val width: Float = 0f, val height: Float = 0f)

/** A box on the canvas. One of [block], [device], [place], [peer] and [shelf] is there. */
internal class Node(val x: Float, val y: Float, val width: Float, val height: Float, val spots: List<Spot>, inside: List<Block>, val block: Block? = null, val device: Device? = null, val place: Place? = null, val peer: Peer? = null, val shelf: Rack.Shelf? = null,
    /** The half of a board that sends. */ val isSend: Boolean = false) {
    /** All blocks the box stands for, so that a packet and its loss are seen on every level. */
    val ids: Set<Int> = inside.map { it.id }.toSet()
    val key: String = block?.let { (if (isSend) "t" else "b") + it.id } ?: device?.let { "d${it.id}" } ?: place?.let { "p${it.id}" } ?: shelf?.let { "s${it.kind}${it.number}" } ?: peer!!.name
    /** The scheme behind a double tap. */
    val door: View? get() = device?.let { View.Inside(it.id) } ?: place?.let { View.Around(it.id) }
    /** Key of a block for moving: halves of a board move apart. */
    val moving: Int? get() = block?.let { if (isSend) -it.id else it.id }
    fun holds(px: Float, py: Float) = px in x..x + width && py in y..y + height
}

/** A line between two boxes: a [wire], or on the map the [cable] of a contract. */
internal class Line(val wire: Wire?, val cable: Block?, val a: Node, val b: Node, private val shape: (Pair<Float, Float>, Pair<Float, Float>) -> Trail) {
    private val still = shape(0f to 0f, 0f to 0f)
    fun trail(shift: (Node) -> Pair<Float, Float> = { 0f to 0f }): Trail { val p = shift(a); val q = shift(b); return if (p.first == 0f && p.second == 0f && q.first == 0f && q.second == 0f) still else shape(p, q) }
}

/** What is under a finger. */
internal sealed interface Hit {
    data class OnSpot(val spot: Spot) : Hit
    data class OnNode(val node: Node) : Hit
    data class OnLine(val line: Line) : Hit
    /** The red mark on a box: the block where packets are lost. */
    data class OnFault(val block: Int) : Hit
    /** A free unit of the rack. */
    data class OnUnit(val unit: Int) : Hit
    /** A floor, a street, a row or a room; [home] is the number of the flat, the house or the desk there, [block] the subscribers it belongs to. */
    data class OnZone(val zone: Int, val home: Int?, val block: Int?) : Hit
    /** The cabinet on the drawing of an object. */
    data object OnRack : Hit
    data object Nothing : Hit
}

/** Where everything stands on the open scheme, in units of the canvas. Built again after every change. */
internal class Board(val world: World, val view: View = View.City) {
    /** The drawing around a point. */
    val plan: Plan? = (view as? View.Around)?.let { v -> world.place(v.id) }?.let { Plan(world, it) }
    private val rack: Place? = (view as? View.Point)?.let { world.place(it.id) }
    val nodes: List<Node> = when (view) {
        View.City -> world.places.map(::card) + Peer.entries.map(::card)
        is View.Around -> emptyList()
        is View.Point -> rack?.let { p -> Rack.panels(world, p.id).map { shelf(p, it) } + world.devices.filter { it.place == p.id }.map { case(p, it) } }.orEmpty()
        is View.Inside -> world.inside(view.id).flatMap { b -> listOf(box(b)) + if (b.type.isBoard) listOf(sender(b)) else emptyList() }
    }
    val spots: Map<End, Spot> = HashMap<End, Spot>().apply { nodes.forEach { n -> n.spots.forEach { putIfAbsent(it.end, it) } } }
    private val byBlock: Map<Int, Node> = HashMap<Int, Node>().apply { nodes.forEach { n -> if (n.peer == null) n.ids.forEach { putIfAbsent(it, n) } } }
    val lines: List<Line> = when (view) { View.City -> ways(); is View.Around -> emptyList(); is View.Point -> cords(); is View.Inside -> drawn() }

    private fun box(b: Block) = Node(b.x, b.y, Shape.WIDTH, Shape.height(b.type), b.type.sockets.filter { it.way != Way.LINE && it.id != "tx" }.map { s ->
        val (dx, dy) = Shape.at(b.type, s.id)
        Spot(End(b.id, s.id), s, b.type, b.x + dx, b.y + dy, if (dx == 0f) Side.LEFT else Side.RIGHT)
    }, listOf(b), block = b)

    private fun sender(b: Block) = Node(b.tx, b.ty, Shape.WIDTH, Shape.sendHeight(), listOf(Shape.at(b.type, "tx").let { (dx, dy) -> Spot(End(b.id, "tx"), b.type.socket("tx"), b.type, b.tx + dx, b.ty + dy, Side.LEFT) }), listOf(b), block = b, isSend = true)

    // ---------------------------------------------------------------- the rack

    private fun top(p: Place, unit: Int, height: Int = 1) = (p.units - unit - height + 1) * Front.UNIT

    private fun case(p: Place, d: Device): Node {
        val inside = world.inside(d.id)
        val y = top(p, d.unit, d.size.units)
        return Node(Front.LEFT, y, Front.FACE, d.size.units * Front.UNIT, inside.filter { it.type.isBoard }.take(d.size.units).flatMapIndexed { i, b -> Front.ports(b, Front.LEFT, y + i * Front.UNIT) }, inside, device = d)
    }

    private fun shelf(p: Place, s: Rack.Shelf): Node {
        val y = top(p, s.unit)
        return if (s.kind == Rack.Panel.CROSS) {
            val ends = Front.outside(world, p)
            Node(Front.LEFT, y, Front.FACE, Front.UNIT, ends.mapIndexed { i, b -> Front.cell(i, ends.size).let { (x, dy, width, height) -> Spot(End(b.id, "line"), b.type.socket("line"), b.type, Front.LEFT + x + width / 2, y + dy + height / 2, Side.DOWN, -1, width, height) } }, ends, shelf = s)
        } else {
            val own = Front.lines(world, p).drop(s.number * Rack.SOCKETS).take(Rack.SOCKETS)
            val step = (Front.FACE - 16) / (Rack.SOCKETS / 2)
            Node(Front.LEFT, y, Front.FACE, Front.UNIT, own.mapIndexed { i, (b, n) -> Spot(End(b.id, "line"), b.type.socket("line"), b.type, Front.LEFT + 8 + step * (i / 2) + step / 2, y + Front.STRIP + Front.ROW * (i % 2) + Front.ROW / 2, Side.DOWN, n, step - 3, Front.ROW - 2) },
                own.map { it.first }.distinct(), shelf = s)
        }
    }

    /** Patch cords go out to the side, down the channel beside the rack and back: one cord for a whole bundle. */
    private fun cords(): List<Line> {
        var track = 0
        return world.wires.filter { it.link == Link.LOCAL }.mapNotNull { w ->
            fun place(e: End): Pair<Node, Spot>? {
                val b = world.block(e.block) ?: return null
                val n = nodes.filter { it.ids.contains(b.id) }
                return n.firstNotNullOfOrNull { x -> x.spots.firstOrNull { it.end == e && (b.type != BlockType.SUBSCRIBERS || (it.index < 0) == isShared(w, b)) }?.let { x to it } }
            }
            val (na, a) = place(w.a) ?: return@mapNotNull null
            val (nb, b) = place(w.b) ?: return@mapNotNull null
            val x = Front.LEFT + Front.FACE + 6 + (track++ % 8) * 4.5f
            val side = Front.LEFT + Front.FACE
            Line(w, null, na, nb) { (_, ay), (_, by) -> Poly(listOf(side to a.y + ay, x to a.y + ay, x to b.y + by, side to b.y + by)) }
        }
    }

    private fun isShared(w: Wire, people: Block): Boolean = people.segment == Segment.ISP || world.block(if (w.a.block == people.id) w.b.block else w.a.block)?.type?.takesShared(people.segment) == true && !world.isSite(people.place)

    /** The bundle a line of a patch panel goes into and its port there, null while it is free. */
    fun port(people: Int, index: Int): Pair<Wire, Int>? {
        var n = index
        world.bundles(people).forEach { w ->
            if (isShared(w, world.block(people) ?: return null)) return@forEach
            if (n < w.ports.size) return w to w.ports[n]
            n -= w.ports.size
        }
        return null
    }

    /** The line of a patch panel that is in a port. */
    fun line(wire: Wire, port: Int): Spot? {
        val people = listOf(wire.a, wire.b).firstOrNull { it.socket == "line" }?.block ?: return null
        val all = world.bundles(people).filter { !isShared(it, world.block(people) ?: return null) }
        val before = all.takeWhile { it.id != wire.id }.sumOf { it.ports.size }
        val n = before + wire.ports.indexOf(port)
        return nodes.flatMap { it.spots }.firstOrNull { it.end == End(people, "line") && it.index == n }
    }

    /** What is in a port: one of a bundle has no cable of its own name. */
    fun wireAt(s: Spot): Wire? = when {
        s.socket?.way != Way.LINE -> world.wireAt(s.end.block, s.end.socket)
        s.type?.isBoard == true -> if (s.end.socket[0] == 'a') world.wireIn(s.end.block, s.end.socket.drop(1).toInt()) else world.wireAt(s.end.block, s.end.socket)
        s.index >= 0 -> port(s.end.block, s.index)?.first
        s.type == BlockType.SUBSCRIBERS -> world.bundles(s.end.block).firstOrNull { isShared(it, world.block(s.end.block)!!) }
        else -> world.wireAt(s.end.block, s.end.socket)
    }

    // ---------------------------------------------------------------- the map

    private fun card(p: Place) = Node(p.x, p.y, Place.WIDTH, Place.HEIGHT, if (p.kind == PlaceKind.CLIENT) emptyList() else listOf(Spot(spotOf(p.id), null, null, p.x + Place.WIDTH / 2, p.y + Place.HEIGHT, Side.DOWN)),
        world.blocks.filter { it.place == p.id }, place = p)

    private fun card(p: Peer) = Node(p.x, p.y, Place.WIDTH, Place.HEIGHT, listOf(Spot(spotOf(p), null, null, p.x + Place.WIDTH / 2, p.y + Place.HEIGHT, Side.DOWN)), world.blocks.filter { it.peer == p && !world.isSite(it.place) }, peer = p)

    /** Wires of a device run along the grid and jump over each other. */
    private fun drawn(): List<Line> {
        val blocks = world.inside((view as View.Inside).id)
        val ways = Tracks.of(blocks, world.wires).associate { it.wire to it.points }
        val steep = ways.entries.flatMap { (id, p) -> p.zipWithNext().filter { (a, b) -> a.first == b.first }.map { Triple(id, it.first, it.second) } }
        val targets = world.wires.associate { it.id to it.b }
        return world.wires.mapNotNull { w ->
            val points = ways[w.id] ?: return@mapNotNull null
            val hops = points.zipWithNext().map { (a, b) ->
                if (a.second != b.second) emptyList() else steep.filter { (id, p, q) -> targets[id] != w.b && p.first > minOf(a.first, b.first) + 6 && p.first < maxOf(a.first, b.first) - 6 && a.second > minOf(p.second, q.second) + 2 && a.second < maxOf(p.second, q.second) - 2 }.map { it.second.first }.distinct()
            }
            Line(w, null, half(w.a), half(w.b)) { (ax, ay), (bx, by) -> if (ax == 0f && ay == 0f && bx == 0f && by == 0f) Poly(points, hops) else Poly(Tracks.simple(points.first().let { it.first + ax to it.second + ay }, points.last().let { it.first + bx to it.second + by })) }
        }
    }

    private fun half(e: End): Node = nodes.first { it.block?.id == e.block && it.isSend == (e.socket == "tx") }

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
        plan?.let { return it.hit(x, y) }
        nodes.asReversed().forEach { n ->
            if (hypot(x - (n.x + n.width), y - n.y) <= maxOf(slop, FAULT + 4)) fault(n, faults)?.let { return Hit.OnFault(it) }
            n.spots.filter { s ->
                when (s.side) {
                    // The whole label of a socket can be touched, not the small dot alone.
                    Side.LEFT -> abs(s.y - y) <= Shape.ROW / 2 + 1 && x in s.x - slop..s.x + n.width * 0.42f
                    Side.RIGHT -> abs(s.y - y) <= Shape.ROW / 2 + 1 && x in s.x - n.width * 0.42f..s.x + slop
                    Side.DOWN -> if (s.width > 0) abs(s.x - x) <= s.width / 2 + 2 && abs(s.y - y) <= s.height / 2 + 1 else abs(s.x - x) <= 20 && abs(s.y - y) <= 18
                }
            }.minByOrNull { hypot(it.x - x, it.y - y) }?.let { return Hit.OnSpot(it) }
        }
        nodes.lastOrNull { it.holds(x, y) }?.let { return Hit.OnNode(it) }
        if (rack != null) {
            if (x in 0f..Front.LEFT + Front.FACE && y in 0f..rack.units * Front.UNIT) return Hit.OnUnit(rack.units - (y / Front.UNIT).toInt())
        } else spots.values.filter { hypot(it.x - x, it.y - y) <= slop }.minByOrNull { hypot(it.x - x, it.y - y) }?.let { return Hit.OnSpot(it) }
        lines.map { l -> l to l.trail().far(x, y) }.filter { it.second <= slop }.minByOrNull { it.second }?.let { return Hit.OnLine(it.first) }
        return Hit.Nothing
    }

    /** The lowest unit of a device whose top has been dragged to [y]. */
    fun unit(d: Device, y: Float): Int = rack?.let { (it.units - Math.round(y / Front.UNIT) - d.size.units + 1).coerceIn(1, maxOf(1, it.units - d.size.units + 1)) } ?: d.unit

    /** The first block with a fault in a box. */
    fun fault(n: Node, faults: Set<Int>): Int? = if (n.peer != null || n.isSend) null else n.ids.firstOrNull { it in faults }

    /** The rectangle around everything on the scheme. */
    fun bounds(): FloatArray {
        plan?.let { return floatArrayOf(0f, 0f, it.width, it.height) }
        frame()?.let { return it }
        // On the map strangers far away must not make the own points small.
        val list = if (view == View.City) nodes.filter { n -> n.place != null || n.ids.isNotEmpty() || n.peer == Peer.METRO } else nodes
        if (list.isEmpty()) return floatArrayOf(-40f, -40f, 460f, 420f)
        return floatArrayOf(list.minOf { it.x } - 30, list.minOf { it.y } - 30, list.maxOf { it.x + it.width } + 30, list.maxOf { it.y + it.height } + 30)
    }

    /** The rack is always as wide as the screen: one can only go up and down. */
    fun frame(): FloatArray? = rack?.let { floatArrayOf(0f, 0f, Front.WIDTH, it.units * Front.UNIT) }

    companion object {
        const val FAULT = 12f
        /** Pseudo sockets of the cards on the map. */
        fun spotOf(place: Int) = End(-place, "place")
        fun spotOf(peer: Peer) = End(-1 - peer.ordinal, "peer")
        fun placeOf(e: End): Int? = if (e.socket == "place") -e.block else null
        fun peerOf(e: End): Peer? = if (e.socket == "peer") Peer.entries[-1 - e.block] else null
    }
}

/** Sizes of the front of a rack. */
internal object Front {
    const val UNIT = 56f
    /** Numbers of units stand on the left rail. */
    const val LEFT = 20f
    const val FACE = 300f
    const val WIDTH = 364f
    /** The line with the name above the ports. */
    const val STRIP = 17f
    const val ROW = 18f

    /** Ports of a board in two rows, odd ones above, as on real switches; fast ones to the right. */
    fun ports(b: Block, x: Float, y: Float): List<Spot> {
        val wide = if (b.type.fast > 0) 208f else FACE - 16
        val step = wide / ((b.type.access + 1) / 2)
        fun spot(id: String, n: Int, left: Float, w: Float) = Spot(End(b.id, id), b.type.socket(id), b.type, left + w * (n / 2) + w / 2, y + STRIP + ROW * (n % 2) + ROW / 2, Side.DOWN, n, w - if (w > 12) 3f else 1.5f, ROW - 2)
        val fast = (FACE - 8 - 8 - wide - 8) / ((b.type.fast + 1) / 2).coerceAtLeast(1)
        return (0 until b.type.access).map { spot("a${it + 1}", it, x + 8, step) } + (0 until b.type.fast).map { spot("u${it + 1}", it, x + 8 + wide + 8, fast) }
    }

    /** What comes on the optical cross: networks, channels, customers and fibres with a splitter. */
    fun outside(w: World, p: Place): List<Block> = w.blocks.filter { b -> b.place == p.id && (b.type == BlockType.UPLINK || b.type == BlockType.TRUNK || b.type == BlockType.SUBSCRIBERS && (b.peer != null || p.kind != PlaceKind.CLIENT && Area.homes(p, b.segment, Cable.SHARED) > 0)) }

    /** Lines of the patch panels: the block and the number of the line in it. */
    fun lines(w: World, p: Place): List<Pair<Block, Int>> = Rack.lines(w, p.id).entries.flatMap { (id, n) -> val b = w.block(id)!!; (0 until n).map { b to it } }

    /** Left, top, width and height of a place on the cross. */
    fun cell(i: Int, count: Int): List<Float> {
        val rows = if (count > 4) 2 else 1
        val columns = maxOf(3, (count + rows - 1) / rows)
        val step = (FACE - 16) / columns
        return listOf(8 + step * (i % columns), STRIP + if (rows == 1) 0f else ROW * (i / columns), step - 4, if (rows == 1) ROW * 2 - 2 else ROW - 2)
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

/** A line on the canvas. */
internal interface Trail {
    val ax: Float
    val ay: Float
    val bx: Float
    val by: Float
    /** Left, top, right and bottom. */
    val box: FloatArray
    fun at(t: Float): Pair<Float, Float>
    fun path(): Path
    /** How far a point is from the line. */
    fun far(x: Float, y: Float): Float
}

/** A line with corners. [hops] are places in every piece where it jumps over another line. */
internal class Poly(val points: List<Pair<Float, Float>>, private val hops: List<List<Float>> = emptyList()) : Trail {
    override val ax get() = points.first().first
    override val ay get() = points.first().second
    override val bx get() = points.last().first
    override val by get() = points.last().second
    override val box = floatArrayOf(points.minOf { it.first }, points.minOf { it.second }, points.maxOf { it.first }, points.maxOf { it.second })
    private val longest = points.zipWithNext().maxBy { (a, b) -> abs(a.first - b.first) * 1.5f + abs(a.second - b.second) }

    /** Only the middle is asked for: that of the longest piece, where a figure has room. */
    override fun at(t: Float) = longest.let { (a, b) -> a.first + (b.first - a.first) * t to a.second + (b.second - a.second) * t }

    override fun path() = Path().apply {
        moveTo(ax, ay)
        points.zipWithNext().forEachIndexed { i, (a, b) ->
            val length = abs(a.first - b.first) + abs(a.second - b.second)
            val next = points.getOrNull(i + 2)
            val cut = if (next == null) 0f else minOf(ROUND, length / 2, (abs(next.first - b.first) + abs(next.second - b.second)) / 2)
            val dx = if (length == 0f) 0f else (b.first - a.first) / length
            val dy = if (length == 0f) 0f else (b.second - a.second) / length
            hops.getOrNull(i).orEmpty().let { h -> if (dx > 0) h.sorted() else h.sortedDescending() }.forEach { x ->
                if (x in minOf(a.first, b.first) + ROUND..maxOf(a.first, b.first) - ROUND) { lineTo(x - HOP * dx, a.second); quadraticTo(x, a.second - HOP * 2, x + HOP * dx, a.second) }
            }
            lineTo(b.first - dx * cut, b.second - dy * cut)
            if (next != null) {
                val l = (abs(next.first - b.first) + abs(next.second - b.second)).coerceAtLeast(0.01f)
                quadraticTo(b.first, b.second, b.first + (next.first - b.first) / l * cut, b.second + (next.second - b.second) / l * cut)
            }
        }
    }

    override fun far(x: Float, y: Float) = points.zipWithNext().minOf { (a, b) -> hypot(x - x.coerceIn(minOf(a.first, b.first), maxOf(a.first, b.first)), y - y.coerceIn(minOf(a.second, b.second), maxOf(a.second, b.second))) }

    private companion object { const val ROUND = 8f; const val HOP = 5f }
}

/** A smooth line. */
internal class Curve(override val ax: Float, override val ay: Float, val cx: Float, val cy: Float, val dx: Float, val dy: Float, override val bx: Float, override val by: Float) : Trail {
    override fun at(t: Float): Pair<Float, Float> {
        val u = 1 - t
        val p = u * u * u
        val q = 3 * u * u * t
        val r = 3 * u * t * t
        val s = t * t * t
        return p * ax + q * cx + r * dx + s * bx to p * ay + q * cy + r * dy + s * by
    }

    override val box = floatArrayOf(minOf(minOf(ax, bx), minOf(cx, dx)), minOf(minOf(ay, by), minOf(cy, dy)), maxOf(maxOf(ax, bx), maxOf(cx, dx)), maxOf(maxOf(ay, by), maxOf(cy, dy)))
    override fun path() = Path().apply { moveTo(ax, ay); cubicTo(cx, cy, dx, dy, bx, by) }
    override fun far(x: Float, y: Float) = (0..24).minOf { i -> at(i / 24f).let { hypot(it.first - x, it.second - y) } }

    companion object {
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
    val ports = w.blocks.firstOrNull { it.type.isBoard }?.id ?: return Step(R.string.provider_step_ports, inside, build = BlockType.PORTS)
    val copy = of(BlockType.COPY) ?: return Step(R.string.provider_step_copy, inside, build = BlockType.COPY)
    if (w.wireAt(ports, "rx") == null) return Step(R.string.provider_step_rx, inside, from = End(ports, "rx"), to = End(copy, "in"))
    if (w.wireAt(copy, "all") == null) return Step(R.string.provider_step_tx, inside, from = End(copy, "all"), to = End(ports, "tx"))
    if (w.wireAt(people, "line") == null) return Step(R.string.provider_step_cable_people, View.Point(place), from = End(people, "line"), to = End(ports, "a1"))
    if (w.wireAt(net, "line") == null) return Step(R.string.provider_step_cable_net, View.Point(place), from = End(net, "line"), to = End(ports, "u1"))
    return Step(R.string.provider_step_done, View.Point(place))
}
