package com.warfarellen.netops.arena.engine.provider

/** A torn place: everything in the ground of [street], or everything on its poles. */
data class Cut(val street: Int, val isPole: Boolean, val since: Long)

/** Streets of the city: a grid of crossings with manholes. A point stands at a crossing. */
object Streets {
    const val STEP_X = 300f
    const val STEP_Y = 240f
    /** Crossings in both directions from the middle. */
    const val HALF = 9
    private const val N = 100
    const val METRES = 600
    /** Crossings a laser still shines through: every metre of glass and every splice takes some light. */
    const val LIGHT = 14.0
    const val CABLE = 110.0
    const val POLE = 45.0
    const val DUCT = 240.0

    fun crossing(i: Int, j: Int) = (i + 50) * N + j + 50
    fun i(c: Int) = c / N - 50
    fun j(c: Int) = c % N - 50
    fun x(c: Int): Float = i(c) * STEP_X
    fun y(c: Int): Float = j(c) * STEP_Y
    fun nearest(x: Float, y: Float): Int = crossing(Math.round(x / STEP_X).coerceIn(-HALF, HALF), Math.round(y / STEP_Y).coerceIn(-HALF, HALF))
    fun of(p: Place): Int = nearest(p.x + Place.WIDTH / 2, p.y + Place.HEIGHT / 2)
    fun corner(c: Int): Pair<Float, Float> = x(c) - Place.WIDTH / 2 to y(c) - Place.HEIGHT / 2

    /** A street between two neighbouring crossings. */
    fun street(a: Int, b: Int): Int = minOf(a, b) * 2 + if (i(a) == i(b)) 1 else 0
    fun ends(street: Int): Pair<Int, Int> { val a = street / 2; return a to if (street % 2 == 1) crossing(i(a), j(a) + 1) else crossing(i(a) + 1, j(a)) }
    fun streets(path: List<Int>): List<Int> = path.zipWithNext().map { (a, b) -> street(a, b) }
    fun near(c: Int): List<Int> = listOf(1 to 0, 0 to 1, -1 to 0, 0 to -1).map { (di, dj) -> i(c) + di to j(c) + dj }.filter { (i, j) -> Math.abs(i) <= HALF && Math.abs(j) <= HALF }.map { (i, j) -> crossing(i, j) }

    /** The city has dug ducts under most of its streets, not under all. */
    fun hasPublic(street: Int): Boolean { var h = street * 73_856_093; h = h xor (h ushr 13); h *= 1_274_126_177; return ((h xor (h ushr 16)) and 0x7fffffff) % 100 >= 18 }
    fun hasDuct(w: World, street: Int): Boolean = street in w.ducts || hasPublic(street)

    /** The cheapest way. Streets in [avoid] are taken only when there is no other. */
    fun way(w: World, from: Int, to: Int, isPole: Boolean, avoid: Set<Int> = emptySet()): List<Int>? {
        if (from == to) return null
        val cost = hashMapOf(from to 0)
        val back = HashMap<Int, Int>()
        val queue = java.util.PriorityQueue<Pair<Int, Int>>(compareBy({ it.second }, { it.first })).also { it += from to 0 }
        while (queue.isNotEmpty()) {
            val (c, k) = queue.poll()!!
            if (c == to) return generateSequence(c) { back[it] }.toList().asReversed()
            if (k > cost.getValue(c)) continue
            near(c).forEach { n ->
                val s = street(c, n)
                if (!isPole && !hasDuct(w, s)) return@forEach
                val next = k + 10 + (if (s in avoid) 400 else 0) - if (!isPole && s in w.ducts) 1 else 0
                if (next < (cost[n] ?: Int.MAX_VALUE)) { cost[n] = next; back[n] = c; queue += n to next }
            }
        }
        return null
    }

    /** Light that is lost on the way, in parts of what a laser has. */
    fun light(path: List<Int>): Double = (path.size - 1) * 0.55 + path.size * 0.3

    fun price(w: World, path: List<Int>, isPole: Boolean): Double = (path.size - 1) * (if (isPole) POLE else CABLE) * w.city.link
    fun rent(w: World, path: List<Int>, isPole: Boolean): Double = streets(path).sumOf { if (isPole) 0.012 else if (it in w.ducts) 0.0 else 0.035 } * w.city.link

    fun problem(w: World, path: List<Int>, isPole: Boolean): Problem? = when {
        path.size < 2 || path.zipWithNext().any { (a, b) -> b !in near(a) } || path.toSet().size != path.size -> Problem.NO_WAY
        !isPole && streets(path).any { !hasDuct(w, it) } -> Problem.NO_DUCT
        light(path) > LIGHT -> Problem.DARK
        else -> null
    }

    /** Streets in which two or more cables of ours lie together: the spare one is torn with the other. */
    fun shared(w: World): Map<Int, List<Wire>> = w.wires.filter { it.link == Link.FIBRE && it.path.isNotEmpty() && isCity(w, it) }.flatMap { x -> streets(x.path).map { (it to x.isPole) to x } }
        .groupBy({ it.first }, { it.second }).filter { it.value.size > 1 }.entries.associate { it.key.first to it.value }

    fun isCity(w: World, x: Wire): Boolean = x.link != Link.LOCAL && w.place(w.block(x.a.block)?.place ?: 0)?.let { it.parent ?: it.id } != w.place(w.block(x.b.block)?.place ?: 0)?.let { it.parent ?: it.id }

    fun isCut(w: World, x: Wire): Boolean = w.cuts.isNotEmpty() && x.path.size > 1 && isCity(w, x) && streets(x.path).toSet().let { s -> w.cuts.any { it.isPole == x.isPole && it.street in s } }
}
