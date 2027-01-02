package com.warfarellen.netops.arena.engine.provider

/** The drawing of a device on a grid: where a block stands, where its sockets are and how a line goes round the others. Everything is counted in cells. */
object Flowchart {
    const val COLUMNS = 14
    const val WIDTH = 4
    const val HEIGHT = 3
    /** The memory is as wide as the chip and has room for the queues. */
    const val MEMORY = 8
    /** The strip with the ports that receive, and the row under it where blocks begin. */
    const val TOP = 4
    const val STRIP = 3
    private const val GAP = 2
    private val lanes = listOf(0, 5, 10)

    data class Box(val col: Int, val row: Int, val width: Int, val height: Int) {
        val bottom: Int get() = row + height
        fun hits(o: Box, gap: Int = 0) = col < o.col + o.width + gap && o.col < col + width + gap && row < o.bottom + gap && o.row < bottom + gap
    }

    fun box(b: Block): Box = if (b.type == BlockType.MMU) Box(0, b.row, COLUMNS, MEMORY) else Box(b.col, b.row, WIDTH, HEIGHT)
    fun box(type: BlockType, col: Int, row: Int): Box = if (type == BlockType.MMU) Box(0, row, COLUMNS, MEMORY) else Box(col.coerceIn(0, COLUMNS - WIDTH), row.coerceAtLeast(TOP), WIDTH, HEIGHT)

    /** Blocks that are drawn as boxes: boards are the strips above and below. */
    fun boxes(inside: List<Block>): List<Block> = inside.filter { !it.type.isBoard && it.type != BlockType.BALANCER }

    /** The row of the strip with the ports that send. */
    fun bottom(inside: List<Block>): Int = (boxes(inside).maxOfOrNull { box(it).bottom } ?: TOP) + GAP + 1

    private fun strip(boards: List<Block>, id: Int): Pair<Int, Int> { val n = boards.size.coerceAtLeast(1); val i = boards.indexOfFirst { it.id == id }.coerceAtLeast(0); return COLUMNS * i / n to COLUMNS * (i + 1) / n }

    /** The cell a line begins or ends in, just outside the block. */
    fun cell(inside: List<Block>, e: End): Pair<Int, Int>? {
        val b = inside.firstOrNull { it.id == e.block } ?: return null
        val s = b.type.socket(e.socket) ?: return null
        if (b.type.isBoard) {
            val (from, to) = strip(inside.filter { it.type.isBoard }, b.id)
            return when (s.id) { "rx" -> (from + to - 1) / 2 to STRIP; "mirror" -> to - 1 to STRIP; "tx" -> COLUMNS / 2 to bottom(inside) - 1; else -> null }
        }
        val x = box(b)
        val same = b.type.sockets.filter { it.way == s.way }
        val i = same.indexOf(s)
        val at = when {
            s.way == Way.IN -> x.width * (2 * i + 1) / (2 * same.size)
            same.size == 1 -> x.width / 2
            same.size == 2 -> if (i == 0) 1 else x.width - 1
            same.size == 3 -> listOf(0, 1, 3)[i]
            else -> i
        }
        return x.col + at to if (s.way == Way.IN) x.row - 1 else x.bottom
    }

    fun isFree(inside: List<Block>, id: Int, type: BlockType, col: Int, row: Int): Boolean = box(type, col, row).let { x -> row >= TOP && boxes(inside).none { it.id != id && box(it).hits(x) } }

    /** The free spot nearest to the wish. */
    fun spot(inside: List<Block>, type: BlockType, col: Int, row: Int, id: Int = 0): Pair<Int, Int> {
        val r0 = row.coerceAtLeast(TOP)
        for (d in 0..60) for (r in listOf(r0 + d, r0 - d)) {
            if (r < TOP) continue
            val cols = if (type == BlockType.MMU) listOf(0) else (0..COLUMNS - WIDTH).sortedBy { Math.abs(it - col) }
            cols.firstOrNull { isFree(inside, id, type, it, r) }?.let { return it to r }
        }
        return 0 to bottom(inside)
    }

    /** Puts the scheme in order: every block under the one that feeds it, the processor at the right. */
    fun align(inside: List<Block>, wires: List<Wire>): Map<Int, Pair<Int, Int>> {
        val drawn = boxes(inside).associateBy { it.id }
        val feeds = wires.filter { it.a.block in drawn && it.b.block in drawn }.map { it.a to it.b }
        val boards = inside.filter { it.type.isBoard }.map { it.id }.toSet()
        val first = wires.filter { it.a.block in boards }.map { it.b.block }.filter { it in drawn }
        val rank = HashMap<Int, Int>()
        fun walk(id: Int, depth: Int, way: Set<Int>) {
            if (id in way || (rank[id] ?: -1) >= depth || depth > 30) return
            rank[id] = depth
            feeds.filter { it.first.block == id && !(drawn[id]?.type == BlockType.NAT && it.first.socket == "toInside" && drawn[it.second.block]?.type != BlockType.ROUTES) }.forEach { walk(it.second.block, depth + 1, way + id) }
        }
        first.forEach { walk(it, 0, emptySet()) }
        drawn.keys.filter { it !in rank }.sorted().forEach { id -> if (feeds.none { it.second.block == id }) walk(id, 0, emptySet()) }
        drawn.keys.forEach { rank.putIfAbsent(it, 0) }
        val result = HashMap<Int, Pair<Int, Int>>()
        var row = TOP + 1
        rank.entries.groupBy({ it.value }, { it.key }).toSortedMap().values.forEach { layer ->
            val (memory, rest) = layer.partition { drawn.getValue(it).type == BlockType.MMU }
            rest.sortedBy { Pipeline.orderOf(drawn.getValue(it).type) }.chunked(3).forEach { part ->
                val free = lanes.toMutableList()
                part.forEach { id ->
                    val t = drawn.getValue(id).type
                    val parents = feeds.filter { it.second.block == id }.mapNotNull { (a, _) -> result[a.block]?.let { p -> p.first + if (drawn.getValue(a.block).type.socket(a.socket)?.isSide == true) 5 else 0 } }
                    val wish = if (Stage.of(t) == Stage.CPU) 10.0 else if (parents.isEmpty()) 0.0 else parents.average()
                    val lane = free.minBy { Math.abs(it - wish) }
                    free -= lane
                    result[id] = lane to row
                }
                row += HEIGHT + GAP
            }
            memory.forEach { result[it] = 0 to row; row += MEMORY + GAP }
        }
        return result
    }

    fun align(w: World, device: Int): World {
        val at = align(w.inside(device), inner(w, device))
        return w.copy(blocks = w.blocks.map { b -> at[b.id]?.let { b.copy(col = it.first, row = it.second) } ?: b })
    }

    /** Lines inside a device. */
    fun inner(w: World, device: Int): List<Wire> { val ids = w.inside(device).map { it.id }.toSet(); return w.wires.filter { it.a.block in ids && it.b.block in ids && !Pipeline.isCable(w, it) } }

    /** Every line as corners, in the middle of cells, round the blocks and with few bends. */
    fun tracks(inside: List<Block>, wires: List<Wire>): Map<Int, List<Pair<Int, Int>>> {
        val last = bottom(inside)
        val rows = last + 1
        val blocked = BooleanArray(COLUMNS * rows)
        boxes(inside).map { box(it) }.forEach { x -> for (r in x.row until minOf(x.bottom, rows)) for (c in x.col until minOf(x.col + x.width, COLUMNS)) blocked[r * COLUMNS + c] = true }
        for (c in 0 until COLUMNS) { for (r in 0 until STRIP) blocked[r * COLUMNS + c] = true; blocked[last * COLUMNS + c] = true }
        // Who already runs through a cell, by direction: lines with the same target may share the way.
        val used = HashMap<Int, String>()
        val out = LinkedHashMap<Int, List<Pair<Int, Int>>>()
        wires.mapNotNull { x -> val a = cell(inside, x.a); val b = cell(inside, x.b); if (a == null || b == null) null else Triple(x, a, b) }
            .sortedBy { (_, a, b) -> Math.abs(a.first - b.first) + Math.abs(a.second - b.second) }.forEach { (x, a, b) ->
                val target = "${x.b.block}.${x.b.socket}"
                val path = path(a, b, rows, blocked) { cell, isFlat -> val u = used[cell * 2 + if (isFlat) 1 else 0]; if (u == null || u == target) 0 else 6 }
                path.zipWithNext().forEach { (p, q) -> listOf(p, q).forEach { used.putIfAbsent((it.second * COLUMNS + it.first) * 2 + if (p.second == q.second) 1 else 0, target) } }
                out[x.id] = corners(path)
            }
        return out
    }

    private fun corners(p: List<Pair<Int, Int>>) = p.filterIndexed { i, c -> i == 0 || i == p.size - 1 || !(p[i - 1].first == c.first && c.first == p[i + 1].first || p[i - 1].second == c.second && c.second == p[i + 1].second) }

    private val steps = listOf(0 to 1, 1 to 0, 0 to -1, -1 to 0)

    private fun path(a: Pair<Int, Int>, b: Pair<Int, Int>, rows: Int, blocked: BooleanArray, toll: (Int, Boolean) -> Int): List<Pair<Int, Int>> {
        fun key(c: Int, r: Int, d: Int) = (r * COLUMNS + c) * 4 + d
        if (a.second !in 0 until rows || b.second !in 0 until rows) return listOf(a, b)
        val cost = IntArray(COLUMNS * rows * 4) { Int.MAX_VALUE }
        val from = IntArray(cost.size) { -1 }
        val queue = java.util.PriorityQueue<Pair<Int, Int>>(compareBy { it.second })
        cost[key(a.first, a.second, 0)] = 0
        queue += key(a.first, a.second, 0) to 0
        while (queue.isNotEmpty()) {
            val (k, c) = queue.poll()!!
            if (c > cost[k]) continue
            val x = k / 4 % COLUMNS; val y = k / 4 / COLUMNS; val d = k % 4
            if (x == b.first && y == b.second) {
                val way = generateSequence(k) { from[it].takeIf { p -> p >= 0 } }.map { it / 4 % COLUMNS to it / 4 / COLUMNS }.toList().asReversed()
                return if (way.size == 1) way + way else way
            }
            steps.forEachIndexed { i, (dx, dy) ->
                if ((i + 2) % 4 == d) return@forEachIndexed
                val nx = x + dx; val ny = y + dy
                if (nx !in 0 until COLUMNS || ny !in 0 until rows || blocked[ny * COLUMNS + nx]) return@forEachIndexed
                // The line comes into an inlet from above, so the last step sideways is a bend too.
                val n = c + 1 + (if (i != d) 4 else 0) + toll(ny * COLUMNS + nx, dy == 0) + if (nx == b.first && ny == b.second && dy == 0) 4 else 0
                val t = key(nx, ny, i)
                if (n < cost[t]) { cost[t] = n; from[t] = k; queue += t to n }
            }
        }
        return listOf(a, b)
    }

    // ---------------------------------------------------------------- joining

    /** Inlet and outlet of the straight way through a block that is put into a line. */
    fun through(type: BlockType, from: String = ""): Pair<String, String>? = when {
        type.isBoard || type.isOnPanel -> null
        type == BlockType.NAT -> if (from == "route") "inside" to "toOutside" else "outside" to "toInside"
        else -> type.sockets.firstOrNull { it.way == Way.IN }?.id?.let { a -> type.sockets.firstOrNull { it.way == Way.OUT && !it.isSide }?.let { a to it.id } }
    }

    /** Where traffic goes when the block is taken away. */
    internal fun past(type: BlockType): String? = when (type) { BlockType.MAC -> "unknown"; BlockType.ROUTES -> "bridge"; else -> through(type)?.second }

    /** Whether a line from [a] to [b] would close a circle a packet never leaves. */
    fun isCircle(w: World, a: End, b: End): Boolean {
        val next = w.wires.groupBy { it.a.block }
        val seen = HashSet<String>()
        val queue = ArrayDeque(listOf(b))
        while (queue.isNotEmpty()) {
            val e = queue.removeFirst()
            val block = w.block(e.block) ?: continue
            if (block.type.isBoard) continue
            // Both directions of NAT are separate ways.
            val side = if (block.type == BlockType.NAT) e.socket else ""
            if (!seen.add("${e.block}$side")) continue
            val outs = if (side == "inside") setOf("toOutside", "none") else if (side == "outside") setOf("toInside", "none") else null
            if (e.block == a.block && (outs == null || a.socket in outs)) return true
            next[e.block].orEmpty().filter { outs == null || it.a.socket in outs }.forEach { queue += it.b }
        }
        return false
    }

    /** An outlet nobody has joined. */
    data class Open(val block: Int, val socket: String, /** Without it the block does nothing; the others only drop what they do not want. */ val isMain: Boolean)

    fun open(w: World, device: Int): List<Open> = w.inside(device).flatMap { b ->
        b.type.sockets.filter { s -> s.way == Way.OUT && s.id != "mirror" && w.wires.none { it.a == End(b.id, s.id) } }.map { s ->
            Open(b.id, s.id, !s.isSide && !(b.type == BlockType.CPU) && !(b.type == BlockType.NAT && s.id == "toInside" && w.wires.none { it.b == End(b.id, "outside") }) || s.id == "unknown")
        }
    }

    /** Blocks nothing leads to. */
    fun idle(w: World, device: Int): List<Block> = boxes(w.inside(device)).filter { b -> w.wires.none { it.b.block == b.id } }
}
