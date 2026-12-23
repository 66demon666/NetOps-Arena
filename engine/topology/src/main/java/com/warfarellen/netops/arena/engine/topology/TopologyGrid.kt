package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.TopologyNodeSpec
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sign

/**
 * The grid the nodes of a scheme line up on. It is given in normalised coordinates, so a node keeps its cell at any
 * zoom, on any screen size and in full screen. The centre of the scheme is always a grid point.
 */
object TopologyGrid {
    data class Point(val x: Float, val y: Float)

    private data class Cell(val col: Int, val row: Int) {
        val point get() = Point(0.5f + col * STEP_X, 0.5f + row * STEP_Y)
    }

    const val STEP_X = 1f / 12
    const val STEP_Y = 1f / 14

    /** Cells around the centre that leave room for the tile; the bottom also needs room for its caption. */
    private val COLS = -5..5
    private val ROWS = -6..5

    /** How far apart two devices must be, in cells, for their tiles not to overlap. */
    private const val TILE_CELLS = 2

    private val cells = COLS.flatMap { col -> ROWS.map { row -> Cell(col, row) } }

    val points: List<Point> = cells.map { it.point }

    /**
     * Grid point of every node. Two nodes never share a point: the one that is farther from it moves to the nearest
     * free one.
     */
    fun place(nodes: List<TopologyNodeSpec>): Map<String, Point> {
        val taken = HashSet<Cell>()
        val placed = HashMap<String, Point>()
        nodes.sortedBy { distance(cellAt(it.x, it.y), it.x, it.y) }.forEach { n ->
            val cell = nearest(n.x, n.y) { it !in taken }
            taken += cell
            placed[n.id] = cell.point
        }
        return placed
    }

    /** The grid point nearest to ([x], [y]) that none of [others] stands on. */
    fun snap(x: Float, y: Float, others: Collection<Point>): Point {
        val taken = others.mapTo(HashSet()) { cellAt(it.x, it.y) }
        return nearest(x, y) { it !in taken }.point
    }

    /** Place for a new device near ([x], [y]) where it covers no other device, if there is one. */
    fun freeSpot(nodes: List<TopologyNodeSpec>, x: Float, y: Float): Point {
        val taken = nodes.map { cellAt(it.x, it.y) }
        val open = cells.filter { c -> taken.none { abs(it.col - c.col) < TILE_CELLS && abs(it.row - c.row) < TILE_CELLS } }
        return (open.minByOrNull { distance(it, x, y) } ?: nearest(x, y) { it !in taken }).point
    }

    private fun nearest(x: Float, y: Float, isFree: (Cell) -> Boolean): Cell {
        val own = cellAt(x, y)
        if (isFree(own)) return own
        return cells.filter(isFree).minByOrNull { distance(it, x, y) } ?: own
    }

    private fun cellAt(x: Float, y: Float) = Cell(steps((x - 0.5f) / STEP_X).coerceIn(COLS), steps((y - 0.5f) / STEP_Y).coerceIn(ROWS))

    /** Halves round away from the centre on both sides, so a symmetric scheme stays symmetric. */
    private fun steps(v: Float): Int = (sign(v) * floor(abs(v) + 0.5f)).toInt()

    private fun distance(c: Cell, x: Float, y: Float): Float = c.point.let { hypot(it.x - x, it.y - y) }
}
