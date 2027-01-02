package com.warfarellen.netops.arena.game.scheme

import com.warfarellen.netops.arena.game.core.Side
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Something a wire has to go around. */
class Box(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** A wire from one socket to another; the sides say which way it leaves them. */
data class Ask(val id: Int, val ax: Float, val ay: Float, val from: Side, val bx: Float, val by: Float, val to: Side)

/** Finds ways for wires with right angles: around the boxes, with few bends, not one over another. */
object Wires {
    private const val BEND = 5
    private const val SHARED = 7
    private const val CROSSED = 2
    private const val MARGIN = 9

    private val Side.dx get() = when (this) { Side.LEFT -> -1; Side.RIGHT -> 1; else -> 0 }
    private val Side.dy get() = when (this) { Side.TOP -> -1; Side.BOTTOM -> 1; else -> 0 }

    fun lay(boxes: List<Box>, asks: List<Ask>, step: Float): Map<Int, List<Pair<Float, Float>>> {
        // Cells another wire has taken: 1 along, 2 across.
        val taken = HashMap<Long, Int>()
        return asks.sortedBy { abs(it.ax - it.bx) + abs(it.ay - it.by) }.associate { it.id to way(boxes, it, step, taken) }
    }

    /** The plain way without looking at anything: while a finger still pulls the wire. */
    fun simple(a: Ask, out: Float): List<Pair<Float, Float>> {
        val p = a.ax + a.from.dx * out to a.ay + a.from.dy * out
        val q = a.bx + a.to.dx * out to a.by + a.to.dy * out
        val middle = if (a.from.dx != 0 && a.to.dx != 0) { val x = (p.first + q.first) / 2; listOf(x to p.second, x to q.second) } else if (a.from.dx == 0 && a.to.dx == 0) { val y = (p.second + q.second) / 2; listOf(p.first to y, q.first to y) } else if (a.from.dx != 0) listOf(q.first to p.second) else listOf(p.first to q.second)
        return clean(listOf(a.ax to a.ay, p) + middle + listOf(q, a.bx to a.by))
    }

    private fun way(boxes: List<Box>, a: Ask, step: Float, taken: HashMap<Long, Int>, margin: Int = MARGIN): List<Pair<Float, Float>> {
        fun cell(v: Float) = (v / step).roundToInt()
        fun outward(v: Float, d: Int) = if (d > 0) ceil(v / step + 0.3f).toInt() else if (d < 0) -ceil(-v / step + 0.3f).toInt() else cell(v)
        val sx = outward(a.ax, a.from.dx); val sy = outward(a.ay, a.from.dy); val tx = outward(a.bx, a.to.dx); val ty = outward(a.by, a.to.dy)
        val left = minOf(sx, tx) - margin; val top = minOf(sy, ty) - margin
        val w = maxOf(sx, tx) + margin - left + 1; val h = maxOf(sy, ty) + margin - top + 1
        val wall = BooleanArray(w * h)
        val gap = step * 0.45f
        boxes.forEach { b ->
            for (x in maxOf(0, cell(b.left) - left - 1)..minOf(w - 1, cell(b.right) - left + 1)) for (y in maxOf(0, cell(b.top) - top - 1)..minOf(h - 1, cell(b.bottom) - top + 1)) {
                val cx = (x + left) * step; val cy = (y + top) * step
                if (cx > b.left - gap && cx < b.right + gap && cy > b.top - gap && cy < b.bottom + gap) wall[y * w + x] = true
            }
        }
        fun key(x: Int, y: Int) = (x + left).toLong() shl 32 xor ((y + top).toLong() and 0xffffffffL)
        // A state is a cell and the way it was entered: 0 right, 1 down, 2 left, 3 up.
        val dx = intArrayOf(1, 0, -1, 0); val dy = intArrayOf(0, 1, 0, -1)
        val best = IntArray(w * h * 4) { Int.MAX_VALUE }
        val back = IntArray(w * h * 4) { -1 }
        fun side(s: Side) = when (s) { Side.RIGHT -> 0; Side.BOTTOM -> 1; Side.LEFT -> 2; Side.TOP -> 3 }
        val start = ((sy - top) * w + (sx - left)) * 4 + side(a.from)
        val goal = (ty - top) * w + (tx - left)
        val last = (side(a.to) + 2) % 4
        val line = PriorityQueue<Long>()
        best[start] = 0
        line += start.toLong()
        var end = -1
        while (line.isNotEmpty()) {
            val top1 = line.poll()
            val cost = (top1 shr 32).toInt(); val state = (top1 and 0xffffffffL).toInt()
            if (cost > best[state]) continue
            val at = state / 4; val d = state % 4
            if (at == goal) { end = state; break }
            for (n in 0..3) {
                if (n == (d + 2) % 4) continue
                val x = at % w + dx[n]; val y = at / w + dy[n]
                if (x < 0 || y < 0 || x >= w || y >= h) continue
                val to = y * w + x
                if (wall[to] && to != goal) continue
                val other = taken[key(x, y)] ?: 0
                val mine = if (n % 2 == 0) 1 else 2
                val next = cost + 1 + (if (n != d) BEND else 0) + (if (other and mine != 0) SHARED else if (other != 0) CROSSED else 0) + if (to == goal && n != last) BEND else 0
                if (next < best[to * 4 + n]) { best[to * 4 + n] = next; back[to * 4 + n] = state; line += next.toLong() shl 32 or (to * 4 + n).toLong() }
            }
        }
        // Something tall stands in the way: look farther, then give up.
        if (end < 0) return if (margin == MARGIN) way(boxes, a, step, taken, MARGIN * 5) else simple(a, step)
        val cells = generateSequence(end) { back[it].takeIf { b -> b >= 0 } }.toList().reversed()
        cells.forEach { s -> val k = key(s / 4 % w, s / 4 / w); taken[k] = (taken[k] ?: 0) or if (s % 4 % 2 == 0) 1 else 2 }
        val points = corners(cells.map { (it / 4 % w + left) * step to (it / 4 / w + top) * step })
        return clean(listOf(a.ax to a.ay) + aligned(points, a) + listOf(a.bx to a.by))
    }

    /** The ends of a way stand on the grid, sockets do not: the first and the last part are moved to them. */
    private fun aligned(p: List<Pair<Float, Float>>, a: Ask): List<Pair<Float, Float>> {
        val out = p.toMutableList()
        if (out.size == 1) return if (a.from.dx != 0) listOf(out[0].first to a.ay, out[0].first to a.by) else listOf(a.ax to out[0].second, a.bx to out[0].second)
        fun shift(i: Int, j: Int, isFlat: Boolean, v: Float) { if (isFlat) { out[i] = out[i].first to v; out[j] = out[j].first to v } else { out[i] = v to out[i].second; out[j] = v to out[j].second } }
        fun flat(i: Int, j: Int) = out[i].second == out[j].second
        val isStraight = out.size == 2
        if (isStraight) {
            val (x1, y1) = out[0]; val (x2, y2) = out[1]
            return if (y1 == y2 && a.from.dx != 0 && a.to.dx != 0) { val m = (x1 + x2) / 2; listOf(x1 to a.ay, m to a.ay, m to a.by, x2 to a.by) } else if (x1 == x2 && a.from.dy != 0 && a.to.dy != 0) { val m = (y1 + y2) / 2; listOf(a.ax to y1, a.ax to m, a.bx to m, a.bx to y2) } else simple(a, 0f)
        }
        val first = flat(0, 1); val last = flat(out.size - 2, out.size - 1)
        if (first == (a.from.dx != 0)) shift(0, 1, first, if (first) a.ay else a.ax) else out.add(0, if (a.from.dx != 0) out[0].first to a.ay else a.ax to out[0].second)
        if (last == (a.to.dx != 0)) shift(out.size - 2, out.size - 1, last, if (last) a.by else a.bx) else out.add(if (a.to.dx != 0) out.last().first to a.by else a.bx to out.last().second)
        return out
    }

    private fun corners(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> = p.filterIndexed { i, c -> i == 0 || i == p.size - 1 || (p[i - 1].first == c.first) != (c.first == p[i + 1].first) }
    private fun clean(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val out = mutableListOf<Pair<Float, Float>>()
        p.forEach { c ->
            if (out.lastOrNull() == c) return@forEach
            if (out.size > 1) { val (a, b) = out[out.size - 2] to out.last(); if (a.first == b.first && b.first == c.first || a.second == b.second && b.second == c.second) out.removeAt(out.size - 1) }
            out += c
        }
        return out
    }
}
