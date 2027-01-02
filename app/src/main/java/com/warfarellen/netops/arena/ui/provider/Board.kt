package com.warfarellen.netops.arena.ui.provider

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.Shape
import com.warfarellen.netops.arena.engine.provider.Socket
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import kotlin.math.abs
import kotlin.math.hypot

/** A socket on the canvas. */
internal class Spot(val end: End, val socket: Socket, val type: BlockType, val x: Float, val y: Float, val isLeft: Boolean)

/** A box on the canvas: a block, or an own device with several blocks inside. */
internal class Node(val block: Block?, val device: Device?, val inside: List<Block>, val x: Float, val y: Float, val height: Float, val spots: List<Spot>) {
    val width: Float get() = Shape.WIDTH
    /** Blocks that move with the box. */
    val ids: Set<Int> = inside.map { it.id }.toSet()
    fun holds(px: Float, py: Float) = px in x..x + width && py in y..y + height
}

/** What is under a finger. */
internal sealed interface Hit {
    data class OnSpot(val spot: Spot) : Hit
    data class OnNode(val node: Node) : Hit
    data class OnHeader(val place: Place) : Hit
    data class OnWire(val wire: Wire) : Hit
    data class OnPlace(val place: Place) : Hit
    data object Nothing : Hit
}

/** Where everything stands, in units of the canvas. Built again after every change of the scheme. */
internal class Board(val world: World) {
    val nodes: List<Node> = build()
    val spots: Map<End, Spot> = nodes.flatMap { it.spots }.associateBy { it.end }
    private val places: Map<Int, Place> = world.places.associateBy { it.id }

    private fun build(): List<Node> {
        val single = world.blocks.filter { it.device == null }.map { b ->
            Node(b, null, listOf(b), b.x, b.y, Shape.height(b.type), b.type.sockets.map { s ->
                val (dx, dy) = Shape.at(b.type, s.id)
                Spot(End(b.id, s.id), s, b.type, b.x + dx, b.y + dy, dx == 0f)
            })
        }
        val folded = world.devices.mapNotNull { d ->
            val inside = world.blocks.filter { it.device == d.id }
            if (inside.isEmpty()) return@mapNotNull null
            val ids = inside.map { it.id }.toSet()
            // Outside an own device has its jacks and whatever is joined to blocks around it.
            val open = inside.flatMap { b ->
                b.type.sockets.filter { s ->
                    val w = world.wireAt(b.id, s.id)
                    s.way == Way.LINE || w != null && w.other(b.id, s.id)!!.block !in ids
                }.map { b to it }
            }
            val (left, right) = open.partition { it.second.way != Way.OUT }
            fun row(list: List<Pair<Block, Socket>>, isLeft: Boolean) = list.mapIndexed { i, (b, s) ->
                Spot(End(b.id, s.id), s, b.type, d.x + if (isLeft) 0f else Shape.WIDTH, d.y + DEVICE_HEAD + i * Shape.ROW + Shape.ROW / 2, isLeft)
            }
            Node(null, d, inside, d.x, d.y, DEVICE_HEAD + maxOf(left.size, right.size) * Shape.ROW + 10, row(left, true) + row(right, false))
        }
        return single + folded
    }

    fun node(block: Int): Node? = nodes.firstOrNull { block in it.ids }

    fun hit(x: Float, y: Float, slop: Float, isFar: Boolean): Hit {
        if (!isFar) {
            // The whole label of a socket can be touched, not the small dot alone.
            nodes.asReversed().forEach { n ->
                val near = n.spots.filter { s -> abs(s.y - y) <= Shape.ROW / 2 + 1 && if (s.isLeft) x in s.x - slop..s.x + Shape.WIDTH * 0.42f else x in s.x - Shape.WIDTH * 0.42f..s.x + slop }
                near.minByOrNull { abs(it.y - y) }?.let { return Hit.OnSpot(it) }
            }
            spots.values.filter { hypot(it.x - x, it.y - y) <= slop }.minByOrNull { hypot(it.x - x, it.y - y) }?.let { return Hit.OnSpot(it) }
        }
        nodes.lastOrNull { it.holds(x, y) }?.let { return Hit.OnNode(it) }
        world.wires.mapNotNull { w -> curve(w)?.let { c -> w to (0..24).minOf { i -> c.at(i / 24f).let { hypot(it.first - x, it.second - y) } } } }
            .filter { it.second <= slop }.minByOrNull { it.second }?.let { return Hit.OnWire(it.first) }
        world.places.lastOrNull { it.holds(x, y) }?.let { return if (isFar || y <= it.y + HEADER) Hit.OnHeader(it) else Hit.OnPlace(it) }
        return Hit.Nothing
    }

    /** The shape of a wire, null when it is hidden inside an own device. */
    fun curve(w: Wire, shift: (Int) -> Pair<Float, Float> = { 0f to 0f }): Curve? {
        val a = spots[w.a] ?: return null
        val b = spots[w.b] ?: return null
        if (node(w.a.block)?.device != null && node(w.a.block) === node(w.b.block)) return null
        val (ax, ay) = shift(w.a.block)
        val (bx, by) = shift(w.b.block)
        return Curve(a.x + ax, a.y + ay, a.isLeft, b.x + bx, b.y + by, b.isLeft)
    }

    /** The place nearest to a point, for a block that is built from the list. */
    fun placeNear(x: Float, y: Float): Place? = world.places.firstOrNull { it.holds(x, y) }
        ?: world.places.minByOrNull { p -> hypot(x - (p.x + p.width / 2), y - (p.y + p.height / 2)) }

    /** Left, top, right and bottom of the network. */
    /** The rectangle around all points, for the small map. */
    fun area(): FloatArray = if (places.isEmpty()) floatArrayOf(0f, 0f, 1000f, 800f) else floatArrayOf(
        world.places.minOf { it.x }, world.places.minOf { it.y }, world.places.maxOf { it.x + it.width }, world.places.maxOf { it.y + it.height }
    )

    /** The rectangle around the blocks of one point, or of all. Empty room does not count: it only makes the blocks small. */
    fun bounds(place: Int? = null): FloatArray {
        val list = nodes.filter { n -> place == null || n.inside.first().place == place }
        if (list.isEmpty()) return world.place(place ?: -1)?.let { floatArrayOf(it.x, it.y, it.x + 600, it.y + 400) } ?: floatArrayOf(0f, 0f, 600f, 400f)
        return floatArrayOf(list.minOf { it.x } - 30, list.minOf { it.y } - HEADER, list.maxOf { it.x + it.width } + 30, list.maxOf { it.y + it.height } + 20)
    }

    companion object {
        const val HEADER = 48f
        const val DEVICE_HEAD = 74f
    }
}

/** A smooth line that leaves a socket sideways. */
internal class Curve(val ax: Float, val ay: Float, aLeft: Boolean, val bx: Float, val by: Float, bLeft: Boolean) {
    private val reach = (hypot(bx - ax, by - ay) * 0.4f).coerceIn(28f, 260f)
    val cx = if (aLeft) ax - reach else ax + reach
    val dx = if (bLeft) bx - reach else bx + reach

    fun at(t: Float): Pair<Float, Float> {
        val u = 1 - t
        val p = u * u * u
        val q = 3 * u * u * t
        val r = 3 * u * t * t
        val s = t * t * t
        return p * ax + q * cx + r * dx + s * bx to p * ay + q * ay + r * by + s * by
    }
}

/** The first steps of a new player: one thing to do now, and what to touch for it. */
internal class Step(val text: Int, val build: BlockType? = null, val from: End? = null, val to: End? = null)

internal fun firstStep(w: World): Step? {
    if (w.ordersDone > 0 || w.places.size > 1) return null
    fun of(t: BlockType) = w.blocks.firstOrNull { it.type == t }?.id
    val people = of(BlockType.SUBSCRIBERS) ?: return null
    val net = of(BlockType.INTERNET) ?: return Step(R.string.provider_step_internet, build = BlockType.INTERNET)
    val ports = of(BlockType.PORTS) ?: return Step(R.string.provider_step_ports, build = BlockType.PORTS)
    if (w.blocks.any { it.type == BlockType.MAC }) return null
    val copy = of(BlockType.COPY) ?: return Step(R.string.provider_step_copy, build = BlockType.COPY)
    fun free(from: Int) = BlockType.JACKS.drop(from).firstOrNull { w.wireAt(ports, it) == null }?.let { End(ports, it) }
    if (w.wireAt(people, "line") == null) return Step(R.string.provider_step_cable_people, from = End(people, "line"), to = free(0))
    if (w.wireAt(net, "line") == null) return Step(R.string.provider_step_cable_net, from = End(net, "line"), to = free(3))
    if (w.wireAt(ports, "rx") == null) return Step(R.string.provider_step_rx, from = End(ports, "rx"), to = End(copy, "in"))
    if (w.wireAt(copy, "all") == null) return Step(R.string.provider_step_tx, from = End(copy, "all"), to = End(ports, "tx"))
    return Step(R.string.provider_step_done)
}
