package com.warfarellen.netops.arena.game.city

import kotlinx.serialization.Serializable
import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

enum class District { SLEEPING, CENTRE, INDUSTRIAL }

class Crossing(val id: Int, val x: Float, val y: Float)

/** A piece of a street between two crossings. */
class Street(val id: Int, val a: Int, val b: Int, val meters: Int, val isMain: Boolean, val isBridge: Boolean, /** Crosses the railway: digging there is dearer. */ val isRail: Boolean, /** Index of its name. */ val name: Int) { fun other(c: Int) = if (c == a) b else a }

/** One unit of the map is this many metres. */
const val METERS = 14f

/** What never changes: streets, water and land. Built from a number, so the same number always gives the same city. */
class CityMap private constructor(val seed: Long) {
    val width = 100f
    val height = 140f
    val crossings: List<Crossing>
    val streets: List<Street>
    /** The middle of the river from left to right. */
    val river: List<Pair<Float, Float>>
    val railway: List<Pair<Float, Float>>
    /** Districts by quarters: left top, right top, left bottom, right bottom. */
    val quarters: List<District>
    /** Small houses that only fill the picture. */
    val scenery: List<Pair<Float, Float>>
    private val at: Map<Int, List<Street>>

    init {
        val r = Random(seed)
        val riverRow = 3 + r.nextInt(3)
        val riverAt = 8f + (riverRow + 0.5f) * STEP_Y
        val wave = r.nextFloat() * 6
        fun riverY(x: Float) = riverAt + sin(x / 100.0 * PI * 2 + wave).toFloat() * 3.4f
        river = (0..20).map { it * 5f to riverY(it * 5f) }
        crossings = (0 until ROWS).flatMap { row -> (0 until COLS).map { col ->
            val x = 8f + col * STEP_X + (r.nextFloat() - 0.5f) * 5
            var y = 8f + row * STEP_Y + (r.nextFloat() - 0.5f) * 5
            // Nobody builds a crossing in the water.
            val water = riverY(x)
            if (y > water - 6 && y <= water && row <= riverRow) y = water - 6
            if (y < water + 6 && y > water && row > riverRow) y = water + 6
            Crossing(row * COLS + col, x, y)
        } }
        val mainCol = 1 + r.nextInt(COLS - 2)
        val mainRows = listOf(riverRow - 2, riverRow + 3).map { it.coerceIn(0, ROWS - 1) }
        val bridges = (setOf(mainCol) + generateSequence { r.nextInt(COLS) }.first { kotlin.math.abs(it - mainCol) >= 2 }).toSet()
        val railRow = if (riverRow < 5) ROWS - 2 else 1
        val railAt = 8f + (railRow + 0.5f) * STEP_Y
        railway = (0..10).map { it * 10f to railAt + (it - 5) * 0.5f }
        val list = mutableListOf<Street>()
        fun street(a: Int, b: Int, name: Int, isMain: Boolean, isBridge: Boolean = false, isRail: Boolean = false) {
            val (p, q) = crossings[a] to crossings[b]
            list += Street(list.size, a, b, (hypot(p.x - q.x, p.y - q.y) * METERS).toInt(), isMain, isBridge, isRail, name)
        }
        for (row in 0 until ROWS) for (col in 0 until COLS) {
            val here = row * COLS + col
            if (col < COLS - 1 && (row in mainRows || r.nextInt(100) < 86)) street(here, here + 1, row, row in mainRows)
            if (row < ROWS - 1) {
                val isBridge = row == riverRow
                if (isBridge && col !in bridges) continue
                if (isBridge || col == mainCol || r.nextInt(100) < 86) street(here, here + COLS, ROWS + col, col == mainCol, isBridge, row == railRow)
            }
        }
        // Whatever chance has cut off gets its street back.
        while (true) {
            // Each bank has to be whole without the bridges, or one torn bridge would cut off half a city.
            val reached = hashSetOf(0, crossings.last().id)
            val line = ArrayDeque(reached.toList())
            while (line.isNotEmpty()) { val c = line.removeFirst(); list.forEach { s -> if (s.isBridge) return@forEach; if (s.a == c && reached.add(s.b)) line += s.b; if (s.b == c && reached.add(s.a)) line += s.a } }
            val lost = crossings.firstOrNull { it.id !in reached } ?: break
            val near = listOf(lost.id - 1, lost.id + 1, lost.id - COLS, lost.id + COLS).filter { n ->
                n in crossings.indices && (n / COLS == lost.id / COLS || n % COLS == lost.id % COLS) && list.none { it.a == minOf(n, lost.id) && it.b == maxOf(n, lost.id) } && !(minOf(n, lost.id) / COLS == riverRow && n % COLS == lost.id % COLS && n / COLS != lost.id / COLS)
            }
            val n = near.firstOrNull { it in reached } ?: near.first()
            street(minOf(n, lost.id), maxOf(n, lost.id), if (n / COLS == lost.id / COLS) n / COLS else ROWS + n % COLS, false)
        }
        streets = list
        at = buildMap<Int, MutableList<Street>> { list.forEach { s -> getOrPut(s.a) { mutableListOf() } += s; getOrPut(s.b) { mutableListOf() } += s } }
        quarters = listOf(District.SLEEPING, District.CENTRE, District.INDUSTRIAL, District.SLEEPING).shuffled(r)
        scenery = list.flatMap { s ->
            val (p, q) = crossings[s.a] to crossings[s.b]
            val length = hypot(p.x - q.x, p.y - q.y)
            if (s.isBridge) emptyList() else listOf(0.3f, 0.7f).flatMap { t -> listOf(-1, 1).mapNotNull { side ->
                if (r.nextInt(100) < 35) null else {
                    val x = p.x + (q.x - p.x) * t - (q.y - p.y) / length * 3.6f * side
                    val y = p.y + (q.y - p.y) * t + (q.x - p.x) / length * 3.6f * side
                    if (kotlin.math.abs(y - riverY(x)) < 6) null else x to y
                }
            } }
        }
    }

    /** The river divides the city, the middle line divides the banks. */
    fun district(x: Float, y: Float): District = quarters[(if (y > river.minBy { kotlin.math.abs(it.first - x) }.second) 2 else 0) + if (x > width / 2) 1 else 0]
    fun streetsAt(crossing: Int): List<Street> = at[crossing].orEmpty()
    fun street(id: Int): Street = streets[id]
    fun near(x: Float, y: Float): Crossing = crossings.minBy { hypot(it.x - x, it.y - y) }

    /** The shortest way along the streets that does not use [avoid], as streets in order. Null when there is none. */
    fun way(from: Int, to: Int, avoid: Set<Int> = emptySet()): List<Street>? {
        if (from == to) return emptyList()
        val best = HashMap<Int, Int>().apply { put(from, 0) }
        val by = HashMap<Int, Street>()
        val line = PriorityQueue<Pair<Int, Int>>(compareBy { it.second }).apply { add(from to 0) }
        while (line.isNotEmpty()) {
            val (c, d) = line.remove()
            if (c == to) break
            if (d > best.getValue(c)) continue
            streetsAt(c).forEach { s ->
                if (s.id in avoid) return@forEach
                val n = s.other(c); val v = d + s.meters
                if (v < (best[n] ?: Int.MAX_VALUE)) { best[n] = v; by[n] = s; line += n to v }
            }
        }
        if (to !in by) return null
        val out = mutableListOf<Street>()
        var c = to
        while (c != from) { val s = by.getValue(c); out += s; c = s.other(c) }
        return out.asReversed()
    }

    companion object {
        const val COLS = 6
        const val ROWS = 9
        private const val STEP_X = 17f
        private const val STEP_Y = 15.5f
        private var last: CityMap? = null
        /** Building a map takes milliseconds, but screens ask for it all the time. */
        fun of(seed: Long): CityMap = synchronized(this) { last?.takeIf { it.seed == seed } ?: CityMap(seed).also { last = it } }
    }
}

/** What can stand on the map. */
enum class Kind { HOUSE, CAFE, SCHOOL, OFFICE, WAREHOUSE, PLANT, CENTER, /** The office of the player. */ BASE }

/** Who serves a building now. */
enum class Owner { NONE, RIVAL, OURS }

@Serializable
data class Building(
    val id: Int, val kind: Kind, val x: Float, val y: Float, /** The crossing its cables begin at. */ val crossing: Int, val district: District, val floors: Int, /** Flats or workplaces. */ val seats: Int,
    /** Name of the street and the number of the house. */ val street: Int, val number: Int,
    /** When it is built or begins to look for a provider. */ val since: Long = 0,
    val owner: Owner = Owner.NONE, /** Flats that belong to the rival. */ val rival: Int = 0,
    /** A tender: until when a big client chooses, and for what price the player offers to work. */ val tenderUntil: Long? = null, val bid: Int? = null,
    val decidedAt: Long? = null
) { val isBusiness: Boolean get() = kind != Kind.HOUSE && kind != Kind.BASE && kind != Kind.CENTER }

/** The other provider. */
@Serializable data class Rival(val tariff: Double = 7.0, val quality: Double = 0.85)
@Serializable data class City(val seed: Long, val buildings: List<Building>, val rival: Rival = Rival(), val grownAt: Long = 0) {
    val map: CityMap get() = CityMap.of(seed)
    fun building(id: Int?): Building? = buildings.firstOrNull { it.id == id }
}

/** What a building asks of its provider before it talks at all. */
sealed interface Need {
    data class Subscribers(val count: Int) : Need
    data class Served(val kind: Kind) : Need
    data class Fame(val level: Int) : Need
    data class Grade(val level: Int) : Need
    data class Knows(val tech: com.warfarellen.netops.arena.game.core.Tech) : Need
    data object Fitter : Need
}
