package com.warfarellen.netops.arena.engine.provider

/** Puts a scheme in order, like a flowchart: what is received on the left, what is sent on the right, every block after the one that feeds it. */
object Layout {
    /** New corners of blocks; the half of a board that sends has the number of the board with a minus. */
    fun arrange(blocks: List<Block>, wires: List<Wire>): Map<Int, Pair<Float, Float>> {
        if (blocks.isEmpty()) return emptyMap()
        val ids = blocks.associateBy { it.id }
        val links = wires.filter { it.a.block in ids && it.b.block in ids }.map { (if (it.b.socket == "tx") -it.b.block else it.b.block).let { to -> it.a.block to to } }.distinct()
        val next = links.groupBy({ it.first }, { it.second })
        val column = HashMap<Int, Int>()
        // The longest way from the boards decides the column; a wire that leads back is passed over.
        fun walk(id: Int, depth: Int, way: Set<Int>) {
            if (id in way || (column[id] ?: -1) >= depth || id < 0) return
            column[id] = depth
            next[id].orEmpty().forEach { walk(it, depth + 1, way + id) }
        }
        val boards = blocks.filter { it.type.isBoard }.map { it.id }
        boards.forEach { walk(it, 0, emptySet()) }
        val fed = links.map { it.second }.toSet()
        blocks.filter { it.id !in column && it.id !in fed }.forEach { walk(it.id, if (boards.isEmpty()) 0 else 1, emptySet()) }
        blocks.filter { it.id !in column }.forEach { column[it.id] = 1 }
        val last = (column.values.maxOrNull() ?: 0) + 1
        boards.forEach { column[-it] = last }

        val before = links.groupBy({ it.second }, { it.first })
        val result = HashMap<Int, Pair<Float, Float>>()
        fun height(id: Int) = if (id < 0) Shape.sendHeight() else Shape.height(ids.getValue(id).type)
        for (c in 0..last) {
            // Blocks stand at the height of those that feed them, as near as the others allow.
            var y = 0f
            column.filter { it.value == c }.keys.sortedWith(compareBy({ id -> before[id].orEmpty().mapNotNull { result[it]?.second }.takeIf { it.isNotEmpty() }?.average() ?: 0.0 }, { -it })).forEach { id ->
                val wish = before[id].orEmpty().mapNotNull { result[it]?.second }.minOrNull() ?: 0f
                val at = Provider.snap(maxOf(y, if (c == last) y else wish))
                result[id] = c * (Shape.WIDTH + STEP) to at
                y = at + height(id) + 2 * Shape.CELL
            }
        }
        return result
    }

    fun put(b: Block, at: Map<Int, Pair<Float, Float>>): Block = b.copy(x = at[b.id]?.first ?: b.x, y = at[b.id]?.second ?: b.y, tx = at[-b.id]?.first ?: b.tx, ty = at[-b.id]?.second ?: b.ty)

    fun arrange(w: World, device: Int): World {
        val inside = w.inside(device)
        val at = arrange(inside, w.wires.filter { x -> inside.any { it.id == x.a.block } && inside.any { it.id == x.b.block } })
        return w.copy(blocks = w.blocks.map { if (it.device == device) put(it, at) else it })
    }

    private const val STEP = 100f
}

/** Leads wires over the grid: along the lines, around blocks, beside each other. */
object Tracks {
    class Way(val wire: Int, val points: List<Pair<Float, Float>>)
    class Box(val x: Float, val y: Float, val width: Float, val height: Float)
    /** [from] leaves to the right, [to] is entered from the left. */
    class Need(val wire: Int, val from: Pair<Float, Float>, val to: Pair<Float, Float>, /** Wires with the same target may run together. */ val target: String)

    private const val C = Shape.CELL
    private const val TURN = 6
    private const val CROSS = 3
    private const val SAME = 40
    private val DX = intArrayOf(1, 0, -1, 0)
    private val DY = intArrayOf(0, 1, 0, -1)

    private fun cell(v: Float) = Math.floor((v / C).toDouble()).toInt()
    private fun mid(c: Int) = c * C + C / 2

    fun route(boxes: List<Box>, needs: List<Need>): List<Way> {
        if (needs.isEmpty()) return emptyList()
        val xs = boxes.flatMap { listOf(it.x, it.x + it.width) } + needs.flatMap { listOf(it.from.first, it.to.first) }
        val ys = boxes.flatMap { listOf(it.y, it.y + it.height) } + needs.flatMap { listOf(it.from.second, it.to.second) }
        val left = cell(xs.min()) - 6
        val up = cell(ys.min()) - 6
        val w = cell(xs.max()) + 7 - left
        val h = cell(ys.max()) + 7 - up
        if (w.toLong() * h > 400_000) return needs.map { straight(it) }
        val solid = BooleanArray(w * h)
        boxes.forEach { b -> for (y in cell(b.y)..cell(b.y + b.height - 1)) for (x in cell(b.x)..cell(b.x + b.width - 1)) solid[(y - up) * w + x - left] = true }
        // What already runs through a cell: who goes along it and who up and down.
        val across = arrayOfNulls<String>(w * h)
        val along = arrayOfNulls<String>(w * h)
        val done = HashMap<Int, Way>()
        // Short wires first: they have the least choice.
        needs.sortedWith(compareBy({ Math.abs(it.from.first - it.to.first) + Math.abs(it.from.second - it.to.second) }, { it.wire })).forEach { n ->
            val start = (cell(n.from.second) - up) * w + cell(n.from.first + 1) - left
            val goal = (cell(n.to.second) - up) * w + cell(n.to.first - 1) - left
            val way = search(start, goal, w, h, solid, across, along, n.target)
            if (way == null) { done[n.wire] = straight(n); return@forEach }
            way.forEachIndexed { i, c ->
                val isFlat = i > 0 && Math.abs(way[i - 1] - c) == 1 || i < way.lastIndex && Math.abs(way[i + 1] - c) == 1 || way.size == 1
                val isSteep = i > 0 && Math.abs(way[i - 1] - c) == w || i < way.lastIndex && Math.abs(way[i + 1] - c) == w
                if (isFlat) across[c] = n.target
                if (isSteep) along[c] = n.target
            }
            val points = listOf(n.from) + way.map { mid(it % w + left) to mid(it / w + up) } + n.to
            done[n.wire] = Way(n.wire, corners(points))
        }
        return needs.map { done.getValue(it.wire) }
    }

    /** Only the points where the line turns. */
    private fun corners(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> = p.filterIndexed { i, c ->
        i == 0 || i == p.lastIndex || !(p[i - 1].first == c.first && c.first == p[i + 1].first || p[i - 1].second == c.second && c.second == p[i + 1].second)
    }

    /** A line with corners that looks at nobody: for a wire that is being moved. */
    fun simple(from: Pair<Float, Float>, to: Pair<Float, Float>): List<Pair<Float, Float>> = straight(Need(0, from, to, "")).points

    private fun straight(n: Need): Way {
        val (ax, ay) = n.from
        val (bx, by) = n.to
        if (bx >= ax + 2 * C) { val m = mid(cell((ax + bx) / 2)); return Way(n.wire, corners(listOf(n.from, m to ay, m to by, n.to))) }
        val y = mid(cell((ay + by) / 2))
        return Way(n.wire, corners(listOf(n.from, ax + C to ay, ax + C to y, bx - C to y, bx - C to by, n.to)))
    }

    private fun search(start: Int, goal: Int, w: Int, h: Int, solid: BooleanArray, across: Array<String?>, along: Array<String?>, target: String): List<Int>? {
        if (solid[start] || solid[goal]) return null
        val best = IntArray(w * h * 4) { Int.MAX_VALUE }
        val from = IntArray(w * h * 4) { -1 }
        val queue = java.util.PriorityQueue<Long>()
        fun far(c: Int) = Math.abs(c % w - goal % w) + Math.abs(c / w - goal / w)
        best[start * 4] = 0
        queue += far(start).toLong() shl 32 or (start * 4).toLong()
        while (queue.isNotEmpty()) {
            val s = (queue.poll()!! and 0xffffffffL).toInt()
            val c = s / 4
            val d = s % 4
            if (c == goal) {
                val way = ArrayList<Int>()
                var at = s
                while (at >= 0) { way += at / 4; at = from[at] }
                return way.asReversed()
            }
            val cost = best[s]
            for (k in 0..3) {
                if (Math.abs(k - d) == 2) continue
                val x = c % w + DX[k]
                val y = c / w + DY[k]
                if (x < 0 || y < 0 || x >= w || y >= h) continue
                val next = y * w + x
                if (solid[next]) continue
                val isFlat = k % 2 == 0
                val same = if (isFlat) across else along
                val other = if (isFlat) along else across
                var price = 1 + if (k != d) TURN else 0
                if (same[next] != null && same[next] != target) price += SAME
                // A turn in a cell where somebody else runs would look like a joint.
                if (k != d && (if (isFlat) across[c] else along[c]).let { it != null && it != target }) price += SAME
                if (other[next] != null && other[next] != target) price += CROSS
                if (next == goal && !isFlat) price += TURN
                val to = next * 4 + k
                if (cost + price >= best[to]) continue
                best[to] = cost + price
                from[to] = s
                queue += (cost + price + far(next)).toLong() shl 32 or to.toLong()
            }
        }
        return null
    }

    /** The wires of one device. */
    fun of(blocks: List<Block>, wires: List<Wire>): List<Way> {
        val ids = blocks.associateBy { it.id }
        val boxes = blocks.flatMap { b -> listOf(Box(b.x, b.y, Shape.WIDTH, Shape.height(b.type))) + if (b.type.isBoard) listOf(Box(b.tx, b.ty, Shape.WIDTH, Shape.sendHeight())) else emptyList() }
        fun at(e: End): Pair<Float, Float> { val b = ids.getValue(e.block); val (dx, dy) = Shape.at(b.type, e.socket); return if (e.socket == "tx") b.tx + dx to b.ty + dy else b.x + dx to b.y + dy }
        return route(boxes, wires.filter { it.a.block in ids && it.b.block in ids && ids.getValue(it.a.block).type.socket(it.a.socket)?.way == com.warfarellen.netops.arena.engine.provider.Way.OUT }.map { Need(it.id, at(it.a), at(it.b), "${it.b.block}:${it.b.socket}") })
    }
}
