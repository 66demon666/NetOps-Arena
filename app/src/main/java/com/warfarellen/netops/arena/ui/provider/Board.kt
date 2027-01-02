package com.warfarellen.netops.arena.ui.provider

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Streets
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import kotlin.math.abs
import kotlin.math.hypot

/** Which page of the network is open: the map of the city, an object from inside, one rack, the inside of one device, or one of its queues. */
internal sealed interface View {
    data object City : View
    /** The house, the streets, the hall, the building or the floor of a client. */
    data class Object(val id: Int) : View
    /** A rack. */
    data class Point(val id: Int) : View
    data class Inside(val id: Int) : View
    /** One queue of a device: [ref] is the port, see [com.warfarellen.netops.arena.engine.provider.Report.queues]. */
    data class Queue(val id: Int, val ref: String) : View

    val key: String get() = when (this) { City -> "c"; is Object -> "o$id"; is Point -> "p$id"; is Inside -> "d$id"; is Queue -> "q$id/$ref" }

    /** One level up, null from the map. */
    fun up(w: World): View? = when (this) {
        City -> null
        is Object -> City
        is Point -> w.place(id)?.let { Object(it.parent ?: id) } ?: City
        is Inside -> w.device(id)?.let { Point(it.place) } ?: City
        is Queue -> Inside(id)
    }

    /** The same page, or the map when a point or a device has gone. */
    fun alive(w: World): View = when (this) {
        City -> this
        is Object -> if (w.place(id) != null) this else City
        is Point -> if (w.place(id) != null) this else City
        is Inside -> if (w.device(id) != null) this else City
        is Queue -> if (w.device(id) != null) this else City
    }

    /** The point the page belongs to. */
    fun place(w: World): Int? = when (this) { City -> null; is Object -> id; is Point -> id; is Inside -> w.device(id)?.place; is Queue -> w.device(id)?.place }

    /** The device that is open, also while one of its queues is. */
    val device: Int? get() = when (this) { is Inside -> id; is Queue -> id; else -> null }

    companion object {
        fun of(key: String): View = when (key.firstOrNull()) { 'o' -> Object(key.drop(1).toInt()); 'p' -> Point(key.drop(1).toInt()); 'd' -> Inside(key.drop(1).toInt()); 'q' -> Queue(key.drop(1).substringBefore('/').toInt(), key.substringAfter('/')); else -> City }
        /** The page a block is on. */
        fun of(b: Block): View = b.device?.let { Inside(it) } ?: Point(b.place)
    }
}

/** The place on the edge of a card of the map from which a channel or a contract is led. */
internal class Spot(val end: End, val x: Float, val y: Float)

/** A card on the map: an own point or somebody else's network. */
internal class Node(val x: Float, val y: Float, val spot: Spot?, inside: List<Block>, val place: Place? = null, val peer: Peer? = null) {
    val width = Place.WIDTH
    val height = Place.HEIGHT
    /** All blocks the card stands for. */
    val ids: Set<Int> = inside.map { it.id }.toSet()
    val key: String = place?.let { "p${it.id}" } ?: peer!!.name
    fun holds(px: Float, py: Float) = px in x..x + width && py in y..y + height
}

/** A line between two cards: a channel is a [wire], a contract is the [cable] of another network. */
internal class Line(val wire: Wire?, val cable: Block?, val a: Node, val b: Node, private val shape: (Pair<Float, Float>, Pair<Float, Float>) -> Curve) {
    private val still = shape(0f to 0f, 0f to 0f)
    fun trail(shift: (Node) -> Pair<Float, Float> = { 0f to 0f }): Curve { val p = shift(a); val q = shift(b); return if (p.first == 0f && p.second == 0f && q.first == 0f && q.second == 0f) still else shape(p, q) }
}

/** What is under a finger. */
internal sealed interface Hit {
    data class OnSpot(val spot: Spot) : Hit
    data class OnNode(val node: Node) : Hit
    data class OnLine(val line: Line) : Hit
    data class OnStreet(val street: Int) : Hit
    data object Nothing : Hit
}

/** What the map of the city is about: cables in streets, or agreements with other networks. */
internal enum class CityLayer(val title: Int) { CABLES(R.string.provider_layer_cables), JOINTS(R.string.provider_layer_joints) }

/** Where everything stands on the map of the city, in units of the canvas. Built again after every change. */
internal class Board(val world: World, val layer: CityLayer = CityLayer.CABLES) {
    val hasStreets: Boolean get() = layer == CityLayer.CABLES
    /** Streets where a break would take several of our cables at once. */
    val shared: Map<Int, List<Wire>> = Streets.shared(world)
    /** Other networks stand at crossings that are free now. Among the cables only those we are joined to are seen. */
    private val peers: List<Pair<Peer, Int>> = HashSet(world.onMap.map { Streets.of(it) }).let { busy ->
        Peer.entries.map { p ->
            val c = Streets.nearest(p.x + Place.WIDTH / 2, p.y + Place.HEIGHT / 2)
            val free = (0..6).firstNotNullOf { r -> (-r..r).flatMap { i -> (-r..r).map { j -> i to j } }.filter { (i, j) -> maxOf(abs(i), abs(j)) == r }.map { (i, j) -> Streets.crossing(Streets.i(c) + i, Streets.j(c) + j) }.firstOrNull { it !in busy } }
            busy += free
            p to free
        }
    }
    val nodes: List<Node> = world.onMap.map(::card) + peers.filter { (p, _) -> !hasStreets || p == Peer.METRO || world.blocks.any { it.peer == p && !world.isSite(it.place) } }.map { (p, at) -> card(p, at) }
    val spots: Map<End, Spot> = nodes.mapNotNull { it.spot }.associateBy { it.end }
    val lines: List<Line> = ways()

    private fun card(p: Place) = Node(p.x, p.y, if (p.kind == PlaceKind.CLIENT) null else Spot(spotOf(p.id), p.x + Place.WIDTH / 2, p.y + Place.HEIGHT), world.blocks.filter { b -> b.place == p.id || world.place(b.place)?.parent == p.id }, place = p)

    private fun card(p: Peer, at: Int) = Streets.corner(at).let { (x, y) -> Node(x, y, Spot(spotOf(p), x + Place.WIDTH / 2, y + Place.HEIGHT), world.blocks.filter { it.peer == p && !world.isSite(it.place) }, peer = p) }

    /** Channels and contracts. Several between the same two cards go side by side. */
    private fun ways(): List<Line> {
        val count = HashMap<Set<String>, Int>()
        fun line(w: Wire?, cable: Block?, a: Node, b: Node): Line {
            val n = count.merge(setOf(a.key, b.key), 1, Int::plus)!! - 1
            val bend = if (n == 0) 0f else (if (n % 2 == 1) 1 else -1) * (n + 1) / 2 * 46f
            return Line(w, cable, a, b) { (ax, ay), (bx, by) -> Curve.between(a.x + a.width / 2 + ax, a.y + a.height / 2 + ay, b.x + b.width / 2 + bx, b.y + b.height / 2 + by, bend) }
        }
        val own = nodes.filter { it.place != null }
        fun node(block: Int) = own.firstOrNull { block in it.ids }
        var lane = 0
        val channels = world.wires.filter { Streets.isCity(world, it) }.mapNotNull { w -> if (hasStreets && w.link == Link.FIBRE && w.path.size > 1) Line(w, null, node(w.a.block) ?: return@mapNotNull null, node(w.b.block) ?: return@mapNotNull null, (lane++).let { n -> Curve.street(w.path, ((n % 5) - 2) * 9f).let { c -> { _, _ -> c } } }) else line(w, null, node(w.a.block) ?: return@mapNotNull null, node(w.b.block) ?: return@mapNotNull null) }
        val cables = world.blocks.filter { it.peer != null && !world.isSite(it.place) }.mapNotNull { b -> line(null, b, node(b.id) ?: return@mapNotNull null, nodes.first { it.peer == b.peer }) }
        return (if (hasStreets) channels else channels.filter { it.wire!!.link == Link.LEASED }) + cables
    }

    fun hit(x: Float, y: Float, slop: Float): Hit {
        nodes.asReversed().firstNotNullOfOrNull { n -> n.spot?.takeIf { abs(it.x - x) <= maxOf(20f, slop) && abs(it.y - y) <= maxOf(18f, slop) } }?.let { return Hit.OnSpot(it) }
        nodes.lastOrNull { it.holds(x, y) }?.let { return Hit.OnNode(it) }
        lines.map { l -> l to l.trail().far(x, y) }.filter { it.second <= slop * 0.6f }.minByOrNull { it.second }?.let { return Hit.OnLine(it.first) }
        if (hasStreets) street(x, y)?.let { return Hit.OnStreet(it) }
        return Hit.Nothing
    }

    private fun street(x: Float, y: Float): Int? {
        val i = x / Streets.STEP_X; val j = y / Streets.STEP_Y
        if (abs(i) > Streets.HALF || abs(j) > Streets.HALF) return null
        val isAlong = abs(j - Math.round(j)) * Streets.STEP_Y < 26
        val isAcross = abs(i - Math.round(i)) * Streets.STEP_X < 26
        return if (isAlong == isAcross) null else if (isAlong) Math.floor(i.toDouble()).toInt().let { a -> if (a >= Streets.HALF) null else Streets.street(Streets.crossing(a, Math.round(j)), Streets.crossing(a + 1, Math.round(j))) }
        else Math.floor(j.toDouble()).toInt().let { a -> if (a >= Streets.HALF) null else Streets.street(Streets.crossing(Math.round(i), a), Streets.crossing(Math.round(i), a + 1)) }
    }

    /** A way led by a finger grows crossing by crossing, and gets shorter when the finger goes back. */
    fun follow(path: List<Int>, x: Float, y: Float): List<Int> {
        val c = Streets.nearest(x, y)
        if (path.isEmpty() || c == path.last() || hypot(Streets.x(c) - x, Streets.y(c) - y) > 110) return path
        path.indexOf(c).let { if (it >= 0) return path.take(it + 1) }
        val next = path.toMutableList()
        while (next.last() != c) {
            val last = next.last()
            val di = Streets.i(c) - Streets.i(last)
            val n = if (di != 0) Streets.crossing(Streets.i(last) + if (di > 0) 1 else -1, Streets.j(last)) else Streets.crossing(Streets.i(last), Streets.j(last) + if (Streets.j(c) > Streets.j(last)) 1 else -1)
            val at = next.indexOf(n)
            if (at >= 0) while (next.size > at + 1) next.removeAt(next.lastIndex) else next += n
        }
        return next
    }

    /** The rectangle around everything that matters: strangers far away must not make the own points small. */
    fun bounds(): FloatArray {
        val list = nodes.filter { n -> n.place != null || n.ids.isNotEmpty() || n.peer == Peer.METRO && world.places.size == 1 }
        return floatArrayOf(list.minOf { it.x } - 30, list.minOf { it.y } - 30, list.maxOf { it.x + it.width } + 30, list.maxOf { it.y + it.height } + 80)
    }

    companion object {
        /** Pseudo sockets of the cards. */
        fun spotOf(place: Int) = End(-place, "place")
        fun spotOf(peer: Peer) = End(-1 - peer.ordinal, "peer")
        fun placeOf(e: End): Int? = if (e.socket == "place") -e.block else null
        fun peerOf(e: End): Peer? = if (e.socket == "peer") Peer.entries[-1 - e.block] else null
    }
}

/** Whether a line may be led between two cards. */
internal fun fits(board: Board, a: End, b: End): Boolean {
    val w = board.world
    fun isOwn(place: Int?) = place != null && w.place(place)?.let { it.kind != PlaceKind.CLIENT } == true
    val (p, q) = Board.placeOf(a) to Board.placeOf(b)
    return if (p != null && q != null) p != q && isOwn(p) && isOwn(q) else isOwn(p ?: q) && (Board.peerOf(a) ?: Board.peerOf(b)) != null
}

/** A smooth line, or one with corners when [corners] are given. */
internal class Curve(val ax: Float, val ay: Float, val cx: Float, val cy: Float, val dx: Float, val dy: Float, val bx: Float, val by: Float, val corners: List<Offset>? = null) {
    fun at(t: Float): Pair<Float, Float> {
        corners?.let { l ->
            val parts = l.zipWithNext()
            var left = parts.sumOf { (a, b) -> (b - a).getDistance().toDouble() }.toFloat() * t
            parts.forEach { (a, b) -> val d = (b - a).getDistance(); if (left <= d && d > 0) return (a + (b - a) * (left / d)).let { it.x to it.y }; left -= d }
            return l.last().x to l.last().y
        }
        val u = 1 - t
        val p = u * u * u
        val q = 3 * u * u * t
        val r = 3 * u * t * t
        val s = t * t * t
        return p * ax + q * cx + r * dx + s * bx to p * ay + q * cy + r * dy + s * by
    }

    val box = if (corners != null) floatArrayOf(corners.minOf { it.x }, corners.minOf { it.y }, corners.maxOf { it.x }, corners.maxOf { it.y }) else floatArrayOf(minOf(minOf(ax, bx), minOf(cx, dx)), minOf(minOf(ay, by), minOf(cy, dy)), maxOf(maxOf(ax, bx), maxOf(cx, dx)), maxOf(maxOf(ay, by), maxOf(cy, dy)))
    fun path() = if (corners != null) bent(corners, 14f) else Path().apply { moveTo(ax, ay); cubicTo(cx, cy, dx, dy, bx, by) }
    fun far(x: Float, y: Float) = if (corners != null) far(corners, x, y) else (0..24).minOf { i -> at(i / 24f).let { hypot(it.first - x, it.second - y) } }

    companion object {
        /** A cable in the streets; [shift] keeps several of them apart. */
        fun street(path: List<Int>, shift: Float): Curve = path.map { Offset(Streets.x(it) + shift, Streets.y(it) + shift) }.let { l -> Curve(l[0].x, l[0].y, l[0].x, l[0].y, l.last().x, l.last().y, l.last().x, l.last().y, l) }
        fun between(ax: Float, ay: Float, bx: Float, by: Float, bend: Float): Curve {
            val d = hypot(bx - ax, by - ay).coerceAtLeast(1f)
            val nx = -(by - ay) / d * bend
            val ny = (bx - ax) / d * bend
            return Curve(ax, ay, ax + (bx - ax) / 3 + nx, ay + (by - ay) / 3 + ny, ax + (bx - ax) * 2 / 3 + nx, ay + (by - ay) * 2 / 3 + ny, bx, by)
        }
    }
}

/** The first steps of a new player: one thing to do now, on which scheme, and what to touch for it. */
internal class Step(val text: Int, val view: View, val from: End? = null, val to: End? = null, /** A contract to sign. */ val peer: Peer? = null, /** A device to put into the point. */ val isCase: Boolean = false) {
    val isDone: Boolean get() = from == null && peer == null && !isCase
}

internal fun firstStep(w: World): Step? {
    if (w.ordersDone > 0 || w.places.size > 1) return null
    val place = w.places.firstOrNull()?.id ?: return null
    fun of(t: BlockType) = w.blocks.firstOrNull { it.type == t }?.id
    val people = of(BlockType.SUBSCRIBERS) ?: return null
    if (of(BlockType.MAC) != null) return null
    val net = of(BlockType.UPLINK) ?: return Step(R.string.provider_step_contract, View.City, peer = Peer.METRO)
    val ports = w.blocks.firstOrNull { it.type.isBoard }?.id ?: return Step(R.string.provider_step_case, View.Point(place), isCase = true)
    if (w.wireAt(net, "line") == null) return Step(R.string.provider_step_cable_net, View.Point(place), from = End(net, "line"), to = End(ports, "u1"))
    if (w.wireAt(people, "line") == null) return Step(R.string.provider_step_cable_people, View.Point(place), from = End(people, "line"), to = End(ports, "a1"))
    return Step(R.string.provider_step_done, View.Point(place))
}
