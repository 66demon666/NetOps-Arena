package com.warfarellen.netops.arena.game.city

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Tech
import kotlin.math.hypot
import kotlin.random.Random

/** What has happened in the city since the last look. */
sealed interface CityNews {
    data class Appeared(val building: Int) : CityNews
    data class Tender(val building: Int) : CityNews
    data class Won(val building: Int) : CityNews
    data class Lost(val building: Int) : CityNews
    data class RivalPrice(val tariff: Double, val isLower: Boolean) : CityNews
}

/** Buildings, their wishes and the rival. Knows nothing of cables and money. */
object Town {
    /** The city of the first day. The office stands in a sleeping district, and the first house is across the street. */
    fun found(seed: Long, time: Long): City {
        val map = CityMap.of(seed)
        val r = Random(seed * 31 + 7)
        val places = mutableListOf<Building>()
        fun free(x: Float, y: Float) = places.none { hypot(it.x - x, it.y - y) < 6.5f }
        val spots = map.streets.filter { !it.isBridge }.flatMap { s ->
            val (p, q) = map.crossings[s.a] to map.crossings[s.b]
            val length = hypot(p.x - q.x, p.y - q.y)
            listOf(0.5f to 1, 0.5f to -1).map { (t, side) -> Spot(s, p.x + (q.x - p.x) * t - (q.y - p.y) / length * 4.4f * side, p.y + (q.y - p.y) * t + (q.x - p.x) / length * 4.4f * side) }
        }.filter { s -> s.x in 4f..96f && s.y in 5f..135f && map.river.minBy { kotlin.math.abs(it.first - s.x) }.let { kotlin.math.abs(it.second - s.y) > 7 } }.shuffled(r)
        fun place(kind: Kind, s: Spot, since: Long) {
            val d = map.district(s.x, s.y)
            val near = listOf(s.street.a, s.street.b).minBy { c -> map.crossings[c].let { hypot(it.x - s.x, it.y - s.y) } }
            val floors = when (kind) { Kind.HOUSE -> if (d == District.SLEEPING) 4 + r.nextInt(3) * 2 else 4 + r.nextInt(2); Kind.SCHOOL -> 3; Kind.OFFICE -> 3 + r.nextInt(3); Kind.CENTER -> 2; Kind.PLANT -> 1; else -> 1 }
            val seats = when (kind) { Kind.HOUSE -> floors * (4 + r.nextInt(2) * 2); Kind.CAFE -> 4 + r.nextInt(5); Kind.SCHOOL -> 36 + r.nextInt(5) * 2; Kind.OFFICE -> floors * (12 + r.nextInt(3) * 2); Kind.WAREHOUSE -> 24 + r.nextInt(3) * 4; Kind.PLANT -> 72 + r.nextInt(4) * 6; else -> 0 }
            places += Building(places.size + 1, kind, s.x, s.y, near, d, floors, seats, s.street.name, 2 + r.nextInt(60), since)
        }
        val home = spots.first { map.district(it.x, it.y) == District.SLEEPING }
        place(Kind.BASE, home, 0)
        place(Kind.HOUSE, spots.filter { free(it.x, it.y) && map.district(it.x, it.y) == District.SLEEPING }.minBy { s -> (map.way(home.street.a, s.street.a)?.sumOf { it.meters } ?: 99_999) + hypot(s.x - home.x, s.y - home.y) }, 0)
        // The first house is never large: one switch is enough for it.
        places[1] = places[1].copy(floors = 4, seats = 24)
        fun some(kind: Kind, n: Int, district: District?, isSoon: Boolean) = repeat(n) { i ->
            val s = spots.firstOrNull { free(it.x, it.y) && (district == null || map.district(it.x, it.y) == district) } ?: spots.firstOrNull { free(it.x, it.y) } ?: return@repeat
            place(kind, s, if (isSoon) 0 else time + ((i + 1) * 2.5 + r.nextDouble() * 2).times(Clock.DAY).toLong())
        }
        some(Kind.CENTER, 1, District.CENTRE, true)
        some(Kind.PLANT, 1, District.INDUSTRIAL, true)
        some(Kind.WAREHOUSE, 2, District.INDUSTRIAL, true)
        some(Kind.SCHOOL, 2, District.SLEEPING, true)
        some(Kind.OFFICE, 2, District.CENTRE, true)
        some(Kind.CAFE, 5, null, true)
        some(Kind.HOUSE, 11, District.SLEEPING, true)
        some(Kind.HOUSE, 2, District.CENTRE, true)
        some(Kind.HOUSE, 8, District.SLEEPING, false)
        some(Kind.OFFICE, 2, District.CENTRE, false)
        some(Kind.CAFE, 3, null, false)
        some(Kind.PLANT, 1, District.INDUSTRIAL, false)
        // The rival has been here for a while.
        val taken = places.map { b -> if (b.kind == Kind.HOUSE && b.id != 2 && b.since == 0L && r.nextInt(100) < 45) b.copy(rival = b.seats * (30 + r.nextInt(25)) / 100) else b }
        return City(seed, taken, grownAt = time)
    }

    private class Spot(val street: Street, val x: Float, val y: Float)

    fun isThere(b: Building, time: Long): Boolean = b.since <= time

    fun needs(kind: Kind): List<Need> = when (kind) {
        Kind.SCHOOL -> listOf(Need.Knows(Tech.VLAN), Need.Served(Kind.HOUSE), Need.Fame(28))
        Kind.OFFICE -> listOf(Need.Subscribers(60), Need.Grade(1), Need.Fame(34))
        Kind.WAREHOUSE -> listOf(Need.Subscribers(90), Need.Fitter)
        Kind.PLANT -> listOf(Need.Served(Kind.WAREHOUSE), Need.Fitter, Need.Grade(2), Need.Knows(Tech.DYNAMIC))
        Kind.CENTER -> listOf(Need.Knows(Tech.BGP))
        else -> emptyList()
    }

    /** What a fair provider asks a business client for a day. */
    fun fairPrice(b: Building): Int = when (b.kind) { Kind.CAFE -> 20 + b.seats * 2; Kind.SCHOOL -> b.seats * 9 / 2; Kind.OFFICE -> b.seats * 6; Kind.WAREHOUSE -> 60 + b.seats * 7; Kind.PLANT -> 120 + b.seats * 7; else -> 0 }

    /** The client waits for offers till the term; the player may come at any moment before it. */
    fun bid(c: City, building: Int, price: Int, time: Long): City = c.with(building) { it.copy(bid = price, tenderUntil = it.tenderUntil ?: Clock.due(time, if (it.kind == Kind.CAFE) 1.0 else 5.0)) }
    fun take(c: City, building: Int): City = c.with(building) { it.copy(owner = Owner.OURS, tenderUntil = null, bid = null) }
    fun leave(c: City, building: Int): City = c.with(building) { it.copy(owner = Owner.NONE, rival = it.seats.takeIf { _ -> it.kind == Kind.HOUSE } ?: 0) }

    private fun City.with(id: Int, f: (Building) -> Building) = copy(buildings = buildings.map { if (it.id == id) f(it) else it })

    /** How likely the client chooses the player, in percent. */
    fun chance(c: City, b: Building, price: Int, fame: Int): Int {
        val fair = fairPrice(b).coerceAtLeast(1)
        return (62 + (fame - 40) / 2 - (price - fair) * 130 / fair - if (b.owner == Owner.RIVAL) 15 else 0).coerceIn(5, 95)
    }

    /**
     * Lets the city live from the last look to [time]: tenders end, buildings appear, the rival acts.
     * [fame] is what the city thinks of the player, [tariff] what the player takes for a flat.
     */
    fun live(c: City, time: Long, fame: Int, tariff: Double, r: Random): Pair<City, List<CityNews>> {
        val news = mutableListOf<CityNews>()
        val past = c.grownAt
        var city = c.copy(grownAt = time)
        c.buildings.filter { it.since in (past + 1)..time }.forEach { news += CityNews.Appeared(it.id) }
        c.buildings.filter { (it.tenderUntil ?: Long.MAX_VALUE) <= time }.forEach { b ->
            val won = b.bid != null && r.nextInt(100) < chance(c, b, b.bid, fame)
            city = city.with(b.id) { it.copy(owner = if (won) Owner.OURS else if (it.owner == Owner.NONE && it.kind != Kind.CAFE) Owner.RIVAL else it.owner, tenderUntil = null, decidedAt = time) }
            if (b.bid != null) news += if (won) CityNews.Won(b.id) else CityNews.Lost(b.id)
        }
        val days = (time - past).toDouble() / Clock.DAY
        if (r.nextDouble() < days * 0.5) {
            // The rival follows the price of the player, but not below what feeds it.
            val next = (city.rival.tariff + (tariff - 0.3 - city.rival.tariff) * 0.5 + (r.nextDouble() - 0.5)).coerceIn(5.2, 9.5).let { Math.round(it * 10) / 10.0 }
            if (next != city.rival.tariff) { news += CityNews.RivalPrice(next, next < city.rival.tariff); city = city.copy(rival = city.rival.copy(tariff = next)) }
        }
        if (r.nextDouble() < days * 0.35) city.buildings.filter { it.kind == Kind.HOUSE && it.rival == 0 && isThere(it, time) && it.owner == Owner.NONE && it.id != 2 }.randomOrNull(r)?.let { b -> city = city.with(b.id) { it.copy(rival = it.seats / 4) } }
        if (r.nextDouble() < days * 0.25) city.buildings.filter { it.isBusiness && it.owner == Owner.NONE && it.tenderUntil == null && isThere(it, time) && (it.decidedAt ?: 0) + 5 * Clock.DAY < time && it.kind != Kind.PLANT }.randomOrNull(r)?.let { b ->
            city = city.with(b.id) { it.copy(tenderUntil = Clock.due(time, 20.0)) }
            news += CityNews.Tender(b.id)
        }
        // A client of the rival may be tired of it.
        if (r.nextDouble() < days * 0.15) city.buildings.filter { it.owner == Owner.RIVAL && (it.decidedAt ?: 0) + 8 * Clock.DAY < time }.randomOrNull(r)?.let { b -> city = city.with(b.id) { it.copy(tenderUntil = Clock.due(time, 24.0)) }; news += CityNews.Tender(b.id) }
        return city to news
    }

    /** Flats the rival holds: it grows where the player is weak. */
    fun share(c: City, building: Int, rival: Int): City = c.with(building) { it.copy(rival = rival.coerceIn(0, it.seats)) }
}
