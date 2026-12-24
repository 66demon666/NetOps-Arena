package com.warfarellen.netops.arena.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import kotlin.math.hypot

/**
 * Pure geometry for the interactive topology canvas. Kept free of Compose UI so that it can be
 * unit-tested on the JVM (hit-testing, parallel-link fan-out, path direction).
 */
internal const val NODE_MIN_NORM = 0.05f
internal const val NODE_MAX_NORM = 0.95f

internal data class NodeBox(
    val node: TopologyNodeSpec,
    val center: Offset,
    /** Half extent of the device tile (without caption). */
    val tileHalf: Float,
    /** Height of caption area below the tile, in px. */
    val captionHeight: Float,
    /** Minimum touch target half extent in px (about 24dp). */
    val minTouchHalf: Float = 24f
) {
    val id: String get() = node.id
    val touchLeft: Float get() = center.x - maxOf(tileHalf, minTouchHalf)
    val touchRight: Float get() = center.x + maxOf(tileHalf, minTouchHalf)
    val touchTop: Float get() = center.y - maxOf(tileHalf, minTouchHalf)
    val touchBottom: Float get() = center.y + tileHalf + captionHeight

    fun contains(p: Offset): Boolean =
        p.x in touchLeft..touchRight && p.y in touchTop..touchBottom
}

internal data class LinkGeom(
    val link: TopologyLinkSpec,
    val start: Offset,
    val end: Offset,
    /** Quadratic control point; null for a straight link. */
    val control: Offset?,
    val highlighted: Boolean,
    /** True when the highlighted path travels `start -> end`. */
    val forward: Boolean
) {
    fun pointAt(t: Float): Offset {
        val c = control ?: return Offset(
            start.x + (end.x - start.x) * t,
            start.y + (end.y - start.y) * t
        )
        val u = 1f - t
        return Offset(
            u * u * start.x + 2f * u * t * c.x + t * t * end.x,
            u * u * start.y + 2f * u * t * c.y + t * t * end.y
        )
    }

    val mid: Offset get() = pointAt(0.5f)
}

internal sealed interface TopologyHit {
    data class Node(val id: String) : TopologyHit
    data class Link(val id: String) : TopologyHit
    data object Background : TopologyHit
}

internal fun normalizedPair(a: String, b: String): Pair<String, String> =
    if (a <= b) a to b else b to a

/**
 * Resolves link curves. Parallel links between the same pair of nodes are fanned out as
 * symmetric quadratic curves so none of them hides another; a lone link stays straight.
 *
 * @param positions node centres in px, keyed by node id (already contains drag overrides)
 * @param pathIds ordered ids of the highlighted path (may be empty)
 */
internal fun computeLinkGeometry(
    graph: TopologyGraph,
    positions: Map<String, Offset>,
    pathIds: List<String>,
    fanSpreadPx: Float
): List<LinkGeom> {
    val pathStep = HashMap<Pair<String, String>, Pair<String, String>>()
    pathIds.zipWithNext().forEach { (a, b) -> pathStep.putIfAbsent(normalizedPair(a, b), a to b) }

    val groups = graph.links.groupBy { normalizedPair(it.fromId, it.toId) }
    val out = ArrayList<LinkGeom>(graph.links.size)
    for (link in graph.links) {
        val from = positions[link.fromId] ?: continue
        val to = positions[link.toId] ?: continue
        val key = normalizedPair(link.fromId, link.toId)
        val siblings = groups.getValue(key)
        val control = if (siblings.size <= 1) {
            null
        } else {
            val a = positions[key.first] ?: from
            val b = positions[key.second] ?: to
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy).coerceAtLeast(1f)
            val nx = -dy / len
            val ny = dx / len
            val idx = siblings.indexOf(link)
            val offset = (idx - (siblings.size - 1) / 2f) * fanSpreadPx
            Offset(
                (from.x + to.x) / 2f + nx * offset * 2f,
                (from.y + to.y) / 2f + ny * offset * 2f
            )
        }
        val step = pathStep[key]
        out += LinkGeom(
            link = link,
            start = from,
            end = to,
            control = control,
            highlighted = false,
            forward = step == null || step.first == link.fromId
        )
    }
    return out
}

internal fun hitTest(
    point: Offset,
    nodes: List<NodeBox>,
    links: List<LinkGeom>,
    chipTouchSize: Size
): TopologyHit {
    // Nodes are painted in list order, so the last one is on top.
    for (i in nodes.indices.reversed()) {
        if (nodes[i].contains(point)) return TopologyHit.Node(nodes[i].id)
    }
    var best: LinkGeom? = null
    var bestDist = Float.MAX_VALUE
    for (g in links) {
        val m = g.mid
        val dx = kotlin.math.abs(point.x - m.x)
        val dy = kotlin.math.abs(point.y - m.y)
        if (dx <= chipTouchSize.width / 2f && dy <= chipTouchSize.height / 2f) {
            val d = hypot(dx, dy)
            if (d < bestDist) {
                bestDist = d
                best = g
            }
        }
    }
    return best?.let { TopologyHit.Link(it.link.id) } ?: TopologyHit.Background
}

/**
 * What a tap removes in the delete mode. The cross of a link lies on top of the tiles, so it wins even over a node it
 * overlaps; then the tile itself, then any point of a link's line, and last the caption of a node.
 */
internal fun hitTestForDelete(
    point: Offset,
    nodes: List<NodeBox>,
    links: List<LinkGeom>,
    crossRadius: Float,
    lineReach: Float
): TopologyHit {
    fun Offset.distance() = hypot(x - point.x, y - point.y)
    links.minByOrNull { it.mid.distance() }?.takeIf { it.mid.distance() <= crossRadius }?.let { return TopologyHit.Link(it.link.id) }
    nodes.lastOrNull { kotlin.math.abs(point.x - it.center.x) <= it.tileHalf && kotlin.math.abs(point.y - it.center.y) <= it.tileHalf }
        ?.let { return TopologyHit.Node(it.id) }
    links.map { it to distanceToLink(point, it) }.minByOrNull { it.second }?.takeIf { it.second <= lineReach }
        ?.let { return TopologyHit.Link(it.first.link.id) }
    return nodes.lastOrNull { it.contains(point) }?.let { TopologyHit.Node(it.id) } ?: TopologyHit.Background
}

private const val CURVE_PARTS = 16

private fun distanceToLink(p: Offset, g: LinkGeom): Float {
    val parts = if (g.control == null) 1 else CURVE_PARTS
    return (0 until parts).minOf { i ->
        val a = g.pointAt(i / parts.toFloat())
        val b = g.pointAt((i + 1) / parts.toFloat())
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lengthSquared = dx * dx + dy * dy
        val t = if (lengthSquared == 0f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSquared).coerceIn(0f, 1f)
        hypot(a.x + dx * t - p.x, a.y + dy * t - p.y)
    }
}

internal fun clampNorm(v: Float): Float = v.coerceIn(NODE_MIN_NORM, NODE_MAX_NORM)
