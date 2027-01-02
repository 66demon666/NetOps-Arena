package com.warfarellen.netops.arena.ui.provider

import androidx.compose.ui.graphics.Path
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import kotlin.math.abs
import kotlin.math.hypot

/** Which page of the network is open: the map of the city, a point with its rack, the inside of one device, or one of its queues. */
internal sealed interface View {
    data object City : View
    /** The house, the streets, the hall or the floor of a client, and the rack under them. */
    data class Point(val id: Int) : View
    data class Inside(val id: Int) : View
    /** One queue of a device: [ref] is the port, see [com.warfarellen.netops.arena.engine.provider.Report.queues]. */
    data class Queue(val id: Int, val ref: String) : View

    val key: String get() = when (this) { City -> "c"; is Point -> "p$id"; is Inside -> "d$id"; is Queue -> "q$id/$ref" }

    /** One level up, null from the map. */
    fun up(w: World): View? = when (this) {
        City -> null
        is Point -> City
        is Inside -> w.device(id)?.let { Point(it.place) } ?: City
        is Queue -> Inside(id)
    }

    /** The same page, or the map when a point or a device has gone. */
    fun alive(w: World): View = when (this) {
        City -> this
        is Point -> if (w.place(id) != null) this else City
        is Inside -> if (w.device(id) != null) this else City
        is Queue -> if (w.device(id) != null) this else City
    }

    /** The point the page belongs to. */
    fun place(w: World): Int? = when (this) { City -> null; is Point -> id; is Inside -> w.device(id)?.place; is Queue -> w.device(id)?.place }

    /** The device that is open, also while one of its queues is. */
    val device: Int? get() = when (this) { is Inside -> id; is Queue -> id; else -> null }

    companion object {
        fun of(key: String): View = when (key.firstOrNull()) { 'p' -> Point(key.drop(1).toInt()); 'd' -> Inside(key.drop(1).toInt()); 'q' -> Queue(key.drop(1).substringBefore('/').toInt(), key.substringAfter('/')); else -> City }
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
    data object Nothing : Hit
}

/** Where everything stands on the map of the city, in units of the canvas. Built again after every change. */
internal class Board(val world: World) {
    val nodes: List<Node> = world.places.map(::card) + Peer.entries.map(::card)
    val spots: Map<End, Spot> = nodes.mapNotNull { it.spot }.associateBy { it.end }
    val lines: List<Line> = ways()

    private fun card(p: Place) = Node(p.x, p.y, if (p.kind == PlaceKind.CLIENT) null else Spot(spotOf(p.id), p.x + Place.WIDTH / 2, p.y + Place.HEIGHT), world.blocks.filter { it.place == p.id }, place = p)

    private fun card(p: Peer) = Node(p.x, p.y, Spot(spotOf(p), p.x + Place.WIDTH / 2, p.y + Place.HEIGHT), world.blocks.filter { it.peer == p && !world.isSite(it.place) }, peer = p)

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
        val channels = world.wires.filter { it.link != Link.LOCAL }.mapNotNull { w -> line(w, null, node(w.a.block) ?: return@mapNotNull null, node(w.b.block) ?: return@mapNotNull null) }
        val cables = world.blocks.filter { it.peer != null && !world.isSite(it.place) }.mapNotNull { b -> line(null, b, node(b.id) ?: return@mapNotNull null, nodes.first { it.peer == b.peer }) }
        return channels + cables
    }

    fun hit(x: Float, y: Float, slop: Float): Hit {
        nodes.asReversed().firstNotNullOfOrNull { n -> n.spot?.takeIf { abs(it.x - x) <= maxOf(20f, slop) && abs(it.y - y) <= maxOf(18f, slop) } }?.let { return Hit.OnSpot(it) }
        nodes.lastOrNull { it.holds(x, y) }?.let { return Hit.OnNode(it) }
        lines.map { l -> l to l.trail().far(x, y) }.filter { it.second <= slop }.minByOrNull { it.second }?.let { return Hit.OnLine(it.first) }
        return Hit.Nothing
    }

    /** The rectangle around everything that matters: strangers far away must not make the own points small. */
    fun bounds(): FloatArray {
        val list = nodes.filter { n -> n.place != null || n.ids.isNotEmpty() || n.peer == Peer.METRO }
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

    val box = floatArrayOf(minOf(minOf(ax, bx), minOf(cx, dx)), minOf(minOf(ay, by), minOf(cy, dy)), maxOf(maxOf(ax, bx), maxOf(cx, dx)), maxOf(maxOf(ay, by), maxOf(cy, dy)))
    fun path() = Path().apply { moveTo(ax, ay); cubicTo(cx, cy, dx, dy, bx, by) }
    fun far(x: Float, y: Float) = (0..24).minOf { i -> at(i / 24f).let { hypot(it.first - x, it.second - y) } }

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
