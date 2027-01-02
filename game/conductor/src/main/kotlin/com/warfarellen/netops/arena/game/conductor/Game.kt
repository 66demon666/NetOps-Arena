package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.city.City
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Town
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dice
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.economy.Economy
import com.warfarellen.netops.arena.game.events.Events
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.learning.Learning
import com.warfarellen.netops.arena.game.peering.Peering
import com.warfarellen.netops.arena.game.people.People
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Item
import com.warfarellen.netops.arena.game.plant.Plant
import com.warfarellen.netops.arena.game.plant.Reel
import com.warfarellen.netops.arena.game.plant.Room
import com.warfarellen.netops.arena.game.plant.Run
import com.warfarellen.netops.arena.game.scheme.Scheme
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** People of a bench: how many of them and how many Mbit/s each block of homes wants, and what has to be reached. */
@Serializable data class Trial(val exercise: Exercise, val homes: Map<Int, Pair<Int, Double>>)

/** An attack that goes on. */
@Serializable data class Raid(val kind: Threat, val exit: Int, val until: Long)

/**
 * The whole game: one part for every engine. Only the conductor sees them all. [time] is real time since the midnight
 * before the first day by the clock of the player, [wall] is the moment of the phone clock it was counted to.
 */
@Serializable
data class Game(
    val city: City, val plant: Plant, val scheme: Scheme = Scheme(), val peering: Peering = Peering(), val economy: Economy = Economy(), val people: People = People(), val events: Events = Events(), val learning: Learning = Learning(),
    val time: Long, val wall: Long, val dice: Dice, val nextId: Int, val raids: List<Raid> = emptyList(), /** When the first subscriber came. */ val bornAt: Long? = null, val isOver: Boolean = false, /** This is a bench with an experiment, not the company. */ val trial: Trial? = null, val version: Int = VERSION
) {
    val day: Int get() = Clock.day(time)
    val office: Int get() = city.buildings.first { it.kind == Kind.BASE }.id

    companion object {
        const val VERSION = 1
        const val MONEY = 620.0
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }

        /** A person with a cabinet in a rented room, a switch on the shelf and a house across the street. */
        fun start(seed: Long, wall: Long, zone: Long): Game {
            val time = Math.floorMod(wall + zone, Clock.DAY)
            val city = Town.found(seed, time)
            val office = city.buildings[0].id
            val house = city.buildings[1].id
            val gear = listOf(Gear.SWITCH, Gear.PATCH, Gear.ORGANIZER, Gear.SFP1, Gear.SFP1)
            // Two floors of the first house were wired by somebody who is not there any more.
            val plant = Plant(rooms = listOf(Room(1, office, 12, rent = 8)), items = gear.mapIndexed { i, g -> Item(10 + i, g) }, runs = listOf(Run(30, house, 0, 2, Reel.COPPER, 6, true), Run(31, house, 1, 2, Reel.COPPER, 9, true)))
            return Game(city, plant, economy = Economy(money = MONEY), events = Events(nextAt = time + 90 * Clock.MINUTE), time = time, wall = wall, dice = Dice(seed), nextId = 100)
        }

        fun encode(g: Game): String = json.encodeToString(serializer(), g)
        /** Null when the text is not a game of this version. */
        fun decode(raw: String): Game? = runCatching { json.decodeFromString(serializer(), raw) }.getOrNull()?.takeIf { it.version == VERSION }
    }
}

/** Numbers for new things; the game takes back how far they have gone. */
class Ids(private var next: Int) : Iterator<Int> { override fun hasNext() = true; override fun next() = next++; val last get() = next }

/** Why something cannot be done. The app has words for every one. */
enum class Why {
    NO_MONEY, NO_HOURS, KIND, DIRECTION, SAME, FULL, NO_PORTS, NO_JACK, NEED_TECH, TWICE, FIXED, NO_SPACE, NOT_ON_SHELF, TOO_FAR, NO_PLACE, IN_USE, NO_MODULE, OTHER_BUILDING, NOT_WIRED, NO_WAY, NEEDS, BUSY, LIMIT, NO_ORGANIZER, OVER, GONE
}

/** What the player hears about, also as a notification. [args] are numbers and marks the app turns into words. */
@Serializable
data class News(val kind: Kind, val args: List<String> = emptyList(), val isUrgent: Boolean = false, val ref: Int? = null) {
    enum class Kind { INCIDENT, OFFER, ORDER_LOST, ARRIVED, WORK_DONE, TECH, CANDIDATE, WORKER_LEFT, BUILT, TENDER, WON, LOST, RIVAL, CLIENT_LEFT, BROKEN, HELP, WARNING, BANKRUPT, DAY, ROUTE_ADDED, STEP, FIRST }
}

class Turn(val game: Game, val why: Why? = null, val news: List<News> = emptyList(), /** The new thing, if there is one. */ val id: Int? = null) { val isDone: Boolean get() = why == null }
