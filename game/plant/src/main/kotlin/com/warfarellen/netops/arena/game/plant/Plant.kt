package com.warfarellen.netops.arena.game.plant

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Need
import com.warfarellen.netops.arena.game.core.WorkKind
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** Things that can be bought. [units] is the height in a rack, 0 for what needs no place there. [life] is in days. */
enum class Gear(val units: Int, val watts: Int, val price: Int, val life: Int) {
    SWITCH(1, 30, 190, 90), SWITCH48(1, 55, 340, 90), ROUTER(2, 70, 420, 100), CORE(3, 160, 1700, 120), OLT(2, 90, 950, 100), CACHE(2, 120, 1100, 70), ANALYZER(1, 25, 260, 120),
    PATCH(1, 0, 25, 0), ORGANIZER(1, 0, 15, 0), CROSS(1, 0, 40, 0), UPS(2, 5, 220, 60), FANS(1, 20, 60, 50),
    CABINET(0, 0, 90, 0), RACK(0, 0, 260, 0), SFP1(0, 1, 25, 0), SFP10(0, 2, 140, 0);
    /** Something a scheme can be drawn in, or a block of it. */
    val isActive: Boolean get() = this <= ANALYZER
    val isSmall: Boolean get() = units == 0
}

/** Cable on a reel. [reach] is how many metres it works, [meter] the price of one. */
enum class Reel(val reach: Int, val meter: Double, val isGlass: Boolean) { COPPER(90, 0.15, false), SHIELDED(90, 0.3, false), MULTI(400, 0.6, true), SINGLE(20_000, 0.35, true) }

enum class Supplier(val days: Int, val percent: Int) { TOWN(1, 120), WHOLESALE(3, 92) }

/** A place for equipment: a cabinet or a rack. [zone] is the hall it stands in, null for the usual room of the building. */
@Serializable data class Room(val id: Int, val building: Int, val units: Int, val zone: Int? = null, /** Rent for a day. */ val rent: Int = 0)

/** One bought thing. Without a [room] it lies on the shelf. [device] is its frame or block in the scheme. */
@Serializable
data class Item(val id: Int, val gear: Gear, val room: Int? = null, val unit: Int = 0, val condition: Double = 100.0, val isBroken: Boolean = false, val device: Int? = null)

@Serializable data class Delivery(val gear: Gear, val count: Int, val at: Long)

/** Cables from the sockets of a floor or a hall to a room. */
@Serializable data class Run(val id: Int, val building: Int, val zone: Int, val room: Int, val reel: Reel, val meters: Int, val isReady: Boolean = false)

/** How a cable of the scheme lies in the world. [streets] is empty inside a building. */
@Serializable
data class Lay(
    val cable: Int, val from: Int, val to: Int, val reel: Reel, val meters: Int, val streets: List<Int> = emptyList(), /** In the ducts; otherwise on the poles, cheaper and more easily torn. */ val isDuct: Boolean = true,
    val isReady: Boolean = true, val isTidy: Boolean = false, val isTorn: Boolean = false, /** A spoiled contact: part of the packets is lost. */ val loss: Double = 0.0, val lanes: Int = 1, /** What is known about the fault. */ val isFound: Boolean = false
)

@Serializable data class Blackout(val building: Int, val from: Long, val until: Long)

@Serializable
data class Plant(val rooms: List<Room> = emptyList(), val items: List<Item> = emptyList(), val deliveries: List<Delivery> = emptyList(), val runs: List<Run> = emptyList(), val lays: List<Lay> = emptyList(), val blackouts: List<Blackout> = emptyList()) {
    fun room(id: Int?): Room? = rooms.firstOrNull { it.id == id }
    fun item(id: Int?): Item? = items.firstOrNull { it.id == id }
    fun inRoom(id: Int): List<Item> = items.filter { it.room == id }.sortedBy { it.unit }
    fun roomsOf(building: Int): List<Room> = rooms.filter { it.building == building }
    fun lay(cable: Int): Lay? = lays.firstOrNull { it.cable == cable }
    val shelf: List<Item> get() = items.filter { it.room == null }
    fun ofDevice(id: Int): Item? = items.firstOrNull { it.device == id }
}

/** A floor or a hall: [seats] sockets, [at] is how far along the building it lies, in metres. */
data class Zone(val index: Int, val floor: Int, val seats: Int, val at: Int, val isNoisy: Boolean = false, /** The network its people must be in. */ val vlan: Int = 1)

/** Kind of a building as the fitters see it. */
enum class Shape { FLATS, SMALL, CLASSES, FLOORS, HALL, SHOPS, TECHNICAL }

enum class Cannot { NO_SPACE, NOT_ON_SHELF, TOO_FAR, NO_PLACE, IN_USE, NO_MODULE }

/** What a rack is like now. */
class Climate(val watts: Int, val temperature: Int, /** How fast things age: 1 is normal. */ val aging: Double, val hanging: Int, /** Minutes without mains. */ val reserve: Int, val used: Int, val units: Int)

/** Buildings from inside, racks, cables and how they grow old. Knows nothing of packets and money. */
object Mounting {
    // ---------- a building from inside ----------

    fun zones(shape: Shape, floors: Int, seats: Int): List<Zone> = when (shape) {
        Shape.FLATS, Shape.FLOORS -> (0 until floors).map { Zone(it, it, seats / floors, 6 + it * 3 + if (shape == Shape.FLOORS) 24 else 0) }
        Shape.SMALL -> listOf(Zone(0, 0, seats, 8))
        // Teachers and classes must not see each other.
        Shape.CLASSES -> (0 until floors).flatMap { f -> listOf(Zone(f * 2, f, 4, 15 + f * 4, vlan = 10), Zone(f * 2 + 1, f, seats / floors - 4, 45 + f * 4, vlan = 20)) }
        Shape.HALL -> (0..3).map { Zone(it, 0, seats / 4, 25 + it * 50) }
        Shape.SHOPS -> (0..5).map { Zone(it, 0, seats / 6, 30 + it * 48, isNoisy = it in 1..3) }
        Shape.TECHNICAL -> emptyList()
    }

    /** From the sockets of [zone] to the room, with the cable that goes up, down and around. */
    fun distance(zone: Zone, room: Room, zones: List<Zone>): Int = when { room.zone == null -> zone.at; room.zone == zone.index -> 15; else -> abs(zones.first { it.index == room.zone }.at - zone.at) + 15 }

    fun fits(reel: Reel, meters: Int): Boolean = meters <= reel.reach
    /** What is lost on the way because of the wrong cable. */
    fun noise(reel: Reel, meters: Int, isNoisy: Boolean): Double = (if (meters > reel.reach) 0.3 else 0.0) + if (isNoisy && reel == Reel.COPPER) 0.08 else 0.0

    fun runPrice(reel: Reel, meters: Int, seats: Int): Int = (reel.meter * meters * seats).roundToInt().coerceAtLeast(3)

    fun run(p: Plant, id: Int, building: Int, zone: Zone, room: Room, reel: Reel, zones: List<Zone>): Pair<Plant, Need> {
        val meters = distance(zone, room, zones)
        val rest = p.runs.filter { it.building != building || it.zone != zone.index }
        return p.copy(runs = rest + Run(id, building, zone.index, room.id, reel, meters)) to Need(WorkKind.RUN, id, building, (20 + zone.seats * 1.2 + meters * 0.15).coerceAtMost(60.0) / 60)
    }

    /** Sockets that lead to rooms, by their network. */
    fun wired(p: Plant, building: Int, zones: List<Zone>, vlan: Int): Int = zones.filter { z -> z.vlan == vlan && p.runs.any { it.building == building && it.zone == z.index && it.isReady } }.sumOf { it.seats }

    /** Average damage of the cables inside a building. */
    fun indoorLoss(p: Plant, building: Int, zones: List<Zone>, vlan: Int): Double {
        val all = p.runs.filter { r -> r.building == building && r.isReady }.mapNotNull { r -> zones.firstOrNull { it.index == r.zone && it.vlan == vlan }?.let { z -> z.seats to noise(r.reel, r.meters, z.isNoisy) } }
        return all.sumOf { it.first }.let { n -> if (n == 0) 0.0 else all.sumOf { it.first * it.second } / n }
    }

    // ---------- the shelf and the racks ----------

    fun order(p: Plant, gear: Gear, count: Int, from: Supplier, time: Long): Plant = p.copy(deliveries = p.deliveries + Delivery(gear, count, Clock.midnight(time) + from.days * Clock.DAY + 9 * Clock.HOUR))
    fun price(gear: Gear, from: Supplier): Int = gear.price * from.percent / 100

    fun arrived(p: Plant, time: Long, ids: Iterator<Int>): Pair<Plant, List<Delivery>> {
        val (now, later) = p.deliveries.partition { it.at <= time }
        return if (now.isEmpty()) p to emptyList() else p.copy(deliveries = later, items = p.items + now.flatMap { d -> List(d.count) { Item(ids.next(), d.gear) } }) to now
    }

    fun isFree(p: Plant, room: Room, unit: Int, units: Int, except: Int? = null): Boolean = unit >= 0 && unit + units <= room.units && p.inRoom(room.id).none { it.id != except && unit < it.unit + it.gear.units && it.unit < unit + units }
    fun freeUnit(p: Plant, room: Room, units: Int): Int? = (0..room.units - units).firstOrNull { isFree(p, room, it, units) }

    fun mount(p: Plant, item: Int, room: Int, unit: Int?): Pair<Plant, Cannot?> {
        val i = p.item(item) ?: return p to Cannot.NOT_ON_SHELF
        val r = p.room(room) ?: return p to Cannot.NO_PLACE
        if (i.room != null && i.room != room) return p to Cannot.IN_USE
        val at = unit ?: freeUnit(p, r, i.gear.units) ?: return p to Cannot.NO_SPACE
        if (!isFree(p, r, at, i.gear.units, item)) return p to Cannot.NO_SPACE
        return p.copy(items = p.items.map { if (it.id == item) it.copy(room = room, unit = at) else it }) to null
    }
    fun unmount(p: Plant, item: Int): Plant = p.copy(items = p.items.map { if (it.id == item) it.copy(room = null, unit = 0, device = null) else it })
    fun bind(p: Plant, item: Int, device: Int): Plant = p.copy(items = p.items.map { if (it.id == item) it.copy(device = device) else it })
    /** Takes [count] small things off the shelf; null when there are too few. */
    fun spend(p: Plant, gear: Gear, count: Int): Plant? = p.shelf.filter { it.gear == gear }.take(count).takeIf { it.size == count }?.map { it.id }?.toSet()?.let { gone -> p.copy(items = p.items.filter { it.id !in gone }) }

    // ---------- cables ----------

    /** A cable of the scheme gets its place in the world. Inside one rack it is a cord and hangs at once. */
    fun lay(p: Plant, cable: Int, from: Room, to: Room, reel: Reel, meters: Int, streets: List<Int>, isDuct: Boolean, lanes: Int): Pair<Plant, Need?> {
        val isStreet = streets.isNotEmpty()
        val needs = if (isStreet) Need(WorkKind.STREET, cable, from.building, streetHours(meters, isDuct)) else if (from.id != to.id) Need(WorkKind.RUN, -cable, from.building, 0.5) else null
        return p.copy(lays = p.lays + Lay(cable, from.id, to.id, reel, meters, streets, isDuct, isReady = needs == null, lanes = lanes)) to needs
    }
    fun streetHours(meters: Int, isDuct: Boolean): Double = ((if (isDuct) 1.5 else 1.0) + meters / 350.0 * if (isDuct) 1.5 else 1.0).coerceIn(2.0, 12.0)
    fun streetPrice(meters: Int, isDuct: Boolean, crossesRail: Boolean, isOwnSkill: Boolean): Int = (meters * (Reel.SINGLE.meter + if (isDuct) 0.35 else 0.1) * (if (isOwnSkill) 1.0 else 1.8)).roundToInt() + if (crossesRail) 60 else 0
    /** Ducts and poles are rented by the street. */
    fun streetRent(l: Lay): Double = l.streets.size * if (l.isDuct) 0.9 else 0.35

    fun remove(p: Plant, cable: Int): Plant = p.copy(lays = p.lays.filter { it.cable != cable })
    fun lanes(p: Plant, cable: Int, lanes: Int): Plant = p.change(cable) { it.copy(lanes = lanes, isTidy = false) }
    private fun Plant.change(cable: Int, f: (Lay) -> Lay) = copy(lays = lays.map { if (it.cable == cable) f(it) else it })

    fun done(p: Plant, kind: WorkKind, target: Int): Plant = when (kind) {
        WorkKind.RUN -> if (target < 0) p.change(-target) { it.copy(isReady = true) } else p.copy(runs = p.runs.map { if (it.id == target) it.copy(isReady = true) else it })
        WorkKind.STREET -> p.change(target) { it.copy(isReady = true, isTidy = true) }
        WorkKind.SPLICE -> p.change(target) { it.copy(isTorn = false, loss = 0.0, isFound = false) }
        WorkKind.SERVICE -> p.copy(items = p.items.map { if (it.id == target) it.copy(condition = (it.condition + 55).coerceAtMost(95.0), isBroken = false) else it })
        WorkKind.SEARCH -> p.change(target) { it.copy(isFound = true) }
    }

    /** Cords go through an organizer: every organizer holds 48 of them. Gives false when there is no place left. */
    fun tidy(p: Plant, room: Int): Pair<Plant, Boolean> {
        val cords = p.lays.filter { it.from == room || it.to == room }
        var left = p.inRoom(room).count { it.gear == Gear.ORGANIZER } * 48 - cords.filter { it.isTidy }.sumOf { it.lanes }
        val done = cords.filter { !it.isTidy }.sortedBy { it.lanes }.filter { c -> (c.lanes <= left).also { if (it) left -= c.lanes } }.map { it.cable }.toSet()
        return p.copy(lays = p.lays.map { if (it.cable in done) it.copy(isTidy = true) else it }) to (cords.all { it.isTidy || it.cable in done })
    }
    fun tidyOne(p: Plant, cable: Int, room: Int): Plant? {
        val l = p.lay(cable) ?: return null
        val used = p.lays.filter { it.isTidy && (it.from == room || it.to == room) }.sumOf { it.lanes }
        return if (used + l.lanes > p.inRoom(room).count { it.gear == Gear.ORGANIZER } * 48) null else p.change(cable) { it.copy(isTidy = true) }
    }

    // ---------- power, heat and age ----------

    fun climate(p: Plant, room: Room): Climate {
        val here = p.inRoom(room.id)
        val works = here.filter { !it.isBroken }
        val watts = works.sumOf { it.gear.watts }
        val hanging = p.lays.filter { !it.isTidy && (it.from == room.id || it.to == room.id) }.sumOf { it.lanes }
        // Hanging cords shut the way for the air.
        val temperature = 22 + (watts / 11.0 * (1 + hanging / 60.0)).roundToInt() - works.count { it.gear == Gear.FANS } * 9
        val reserve = works.count { it.gear == Gear.UPS }.let { n -> if (watts == 0) 0 else (n * 3600 / watts).coerceAtMost(480) }
        return Climate(watts, temperature.coerceAtLeast(20), if (temperature <= 35) 1.0 else 1 + (temperature - 35) / 10.0, hanging, reserve, here.sumOf { it.gear.units }, room.units)
    }

    fun isPowered(p: Plant, room: Room, time: Long): Boolean = p.blackouts.none { b -> b.building == room.building && time >= b.from + climate(p, room).reserve * Clock.MINUTE && time < b.until }

    /** Frames and blocks of the scheme that do not work now. */
    fun dead(p: Plant, time: Long): Set<Int> {
        val dark = p.rooms.filter { !isPowered(p, it, time) }.map { it.id }.toSet()
        return p.items.filter { it.device != null && (it.isBroken || it.room in dark) }.map { it.device!! }.toSet()
    }

    /** Things grow old. Returns what has broken in this time; worn things break more often. */
    fun age(p: Plant, days: Double, r: Random, dust: (Int) -> Double = { 1.0 }): Pair<Plant, List<Int>> {
        val climates = p.rooms.associate { it.id to climate(p, it).aging * dust(it.building) }
        val broken = mutableListOf<Int>()
        val items = p.items.map { i ->
            if (i.room == null || i.gear.life == 0 || i.isBroken) return@map i
            val left = (i.condition - 100 * days * climates.getValue(i.room) / i.gear.life).coerceAtLeast(0.0)
            // Nothing breaks while it is healthy; from a quarter of its life on the risk grows every day.
            val breaks = left < 25 && r.nextDouble() < days * (0.04 + (25 - left) / 25 * 0.3)
            if (breaks) broken += i.id
            i.copy(condition = left, isBroken = breaks)
        }
        return p.copy(items = items) to broken
    }
    /** What everybody would have to put aside for a day to replace things when their time comes. */
    fun decline(p: Plant): Double = p.items.filter { it.room != null && it.gear.life > 0 }.sumOf { it.gear.price.toDouble() / it.gear.life }

    /** Every cable that lies in [street] is torn at once. */
    fun tear(p: Plant, street: Int): Pair<Plant, List<Int>> = p.lays.filter { street in it.streets && it.isReady && !it.isTorn }.map { it.cable }.let { l -> p.copy(lays = p.lays.map { if (it.cable in l) it.copy(isTorn = true) else it }) to l }
    fun spoil(p: Plant, cable: Int, loss: Double): Plant = p.change(cable) { it.copy(loss = loss, isFound = false) }
    /** The streets most at risk: on poles the wind tears three times more often. */
    fun risk(p: Plant): Map<Int, Double> = buildMap { p.lays.filter { it.isReady }.forEach { l -> l.streets.forEach { merge(it, if (l.isDuct) 1.0 else 3.0, ::maxOf) } } }

    fun spliceHours(l: Lay): Double = if (l.streets.isEmpty()) 0.5 else if (l.isDuct) 3.0 else 1.5
}
