package com.warfarellen.netops.arena.game.economy

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** Lines of the day book, in the order the player reads them. */
enum class Entry(val isIncome: Boolean) {
    HOMES(true), BUSINESS(true), ORDERS(true), HELP(true), SOLD(true),
    WAGES(false), OPERATORS(false), RENT(false), POWER(false), LIVING(false), WORKS(false), FINES(false), TAX(false), INTEREST(false), TRAINING(false), OTHER(false),
    /** Equipment and cables: money that turns into things, so it does not count as a loss of the day. */ PURCHASES(false)
}

/** A house with its subscribers or a business with its contract. */
@Serializable
data class Client(val building: Int, /** People who pay, with the part of the next one. */ val subscribers: Double = 0.0, /** How content they are, from 0 to 1; it follows the quality slowly. */ val mood: Double = 0.8, /** What a business pays for a day; 0 for a house. */ val fee: Int = 0, val since: Long = 0, /** Hours in a row without what was promised. */ val badHours: Double = 0.0, /** The first people of a house have come. */ val isOpened: Boolean = false) {
    val isBusiness: Boolean get() = fee > 0
    val people: Int get() = subscribers.toInt()
}

@Serializable data class DayBook(val day: Int, val lines: Map<Entry, Double>, /** What the equipment has lost in value. */ val wear: Double) {
    val income: Double get() = lines.filterKeys { it.isIncome && it != Entry.HELP && it != Entry.SOLD }.values.sum()
    val costs: Double get() = -lines.filterKeys { !it.isIncome && it != Entry.PURCHASES }.values.sum() + wear
    val profit: Double get() = income - costs
}

@Serializable
data class Economy(
    val money: Double = 0.0, /** What a flat pays for a day. */ val tariff: Double = 7.0, val loan: Double = 0.0, val clients: List<Client> = emptyList(), val today: Map<Entry, Double> = emptyMap(), val history: List<DayBook> = emptyList(),
    /** Midnights in a row with a debt that is too large. */ val redDays: Int = 0, val helped: Int = 0
) {
    fun client(building: Int): Client? = clients.firstOrNull { it.building == building }
    val subscribers: Int get() = clients.filter { !it.isBusiness }.sumOf { it.people }
    fun with(entry: Entry, sum: Double): Economy = if (sum == 0.0) this else copy(money = money + sum, today = today + (entry to (today[entry] ?: 0.0) + sum))
}

/** What the rest of the game tells the economy about one client. [quality] is 0 when nothing gets there. */
class Market(val building: Int, val seats: Int, /** Sockets that can be used now. */ val wired: Int, val rivalFlats: Int, val quality: Double, /** A business: does the network do what its contract asks. */ val isKept: Boolean = true)

class Facts(val rivalTariff: Double, val fame: Int, val markets: List<Market>, /** For a day. */ val wages: Double, val rent: Double, val watts: Int, val wear: Double, /** New connections the fitters can make in a day. */ val installs: Double, /** 1 is enough support, 2 is twice as many calls as people. */ val supportLoad: Double, /** Sellers bring people faster. */ val sales: Double = 0.0)

/** Tariffs, bills, credit and the day book. Works with hours, so an open and a closed game are the same. */
object Ledger {
    const val LIVING = 24.0
    const val WATT = 0.17
    const val TAX = 0.06
    const val INTEREST = 0.012
    private const val HELP_DAYS = 7
    private const val WAITING = 4.0

    /** Which part of the flats would like to be with the player. */
    fun attraction(tariff: Double, rival: Double, mood: Double, fame: Int, hasRival: Boolean): Double =
        (0.60 + (rival - tariff) * 0.11 + (mood - 0.85) * 0.8 + (fame - 40) * 0.004 + (if (hasRival) 0.0 else 0.12)).coerceIn(0.0, 0.95)

    /** How many subscribers the player would have in the end with [tariff]: for the slider. */
    fun outlook(e: Economy, f: Facts, tariff: Double): Int = f.markets.sumOf { m -> e.client(m.building)?.takeIf { !it.isBusiness }?.let { c -> minOf(m.wired.toDouble(), m.seats * attraction(tariff, f.rivalTariff, c.mood, f.fame, m.rivalFlats > 0)).roundToInt() } ?: 0 }

    /** [hours] of ordinary life. */
    fun pass(e: Economy, f: Facts, hours: Double): Economy {
        val day = hours / 24
        var homes = 0.0; var business = 0.0; var fines = 0.0
        var room = f.installs * day
        val clients = e.clients.map { c ->
            val m = f.markets.firstOrNull { it.building == c.building } ?: return@map c
            // Bad service is noticed at once, a good one has to be proved.
            val calls = m.quality - (f.supportLoad - 1).coerceIn(0.0, 1.5) * 0.25
            val mood = c.mood + (calls.coerceAtLeast(0.0) - c.mood) * (hours * if (calls < c.mood) 0.10 else 0.04).coerceAtMost(1.0)
            if (c.isBusiness) {
                val isBad = !m.isKept || m.quality < 0.7
                if (isBad) fines += c.fee * day * 0.8 else business += c.fee * day
                return@map c.copy(mood = mood, badHours = if (isBad) c.badHours + hours else 0.0)
            }
            homes += c.subscribers * e.tariff * day * (m.quality / 0.35).coerceAtMost(1.0)
            val target = minOf(m.wired.toDouble(), m.seats * attraction(e.tariff, f.rivalTariff, mood, f.fame, m.rivalFlats > 0))
            val now = if (target > c.subscribers) {
                val wish = (target - c.subscribers) * (1 - Math.exp(-day * (0.7 + f.sales * 0.5)))
                (if (m.quality > 0.5) minOf(wish, room) else 0.0).let { room -= it; c.subscribers + it }
            } else c.subscribers - (c.subscribers - target) * (1 - Math.exp(-day * 0.35))
            c.copy(subscribers = now.coerceAtLeast(0.0), mood = mood)
        }
        return e.copy(clients = clients).with(Entry.HOMES, homes).with(Entry.BUSINESS, business).with(Entry.FINES, -fines).with(Entry.WAGES, -f.wages * day).with(Entry.RENT, -f.rent * day)
            .with(Entry.POWER, -f.watts * WATT * day).with(Entry.LIVING, -LIVING * day).with(Entry.INTEREST, -e.loan * INTEREST * day)
    }

    /** A few neighbours have waited for the cable: they come as soon as the internet of the house works. */
    fun welcome(e: Economy, f: Facts): Economy = e.copy(clients = e.clients.map { c ->
        val m = f.markets.firstOrNull { it.building == c.building }
        if (c.isBusiness || c.isOpened || m == null || m.quality < 0.5) c else c.copy(subscribers = c.subscribers + minOf(WAITING, m.wired - c.subscribers, m.seats * attraction(e.tariff, f.rivalTariff, c.mood, f.fame, m.rivalFlats > 0) - c.subscribers).coerceAtLeast(0.0), isOpened = true)
    })

    enum class Midnight { NOTHING, HELP, WARNING, BANKRUPT }

    /** Closes the day: the bill of the operators for the peak, the tax, a part of the credit. */
    fun midnight(e: Economy, day: Int, operators: Double, wear: Double): Pair<Economy, Midnight> {
        val earned = e.today.filterKeys { it == Entry.HOMES || it == Entry.BUSINESS || it == Entry.ORDERS }.values.sum()
        var next = e.with(Entry.OPERATORS, -operators).with(Entry.TAX, -earned * TAX)
        val back = minOf(next.loan, maxOf(next.loan / 20, 10.0)).coerceAtMost(next.money.coerceAtLeast(0.0))
        next = next.copy(loan = next.loan - back, money = next.money - back)
        var what = Midnight.NOTHING
        if (next.money < 0 && day <= HELP_DAYS && next.helped < 2) { next = next.with(Entry.HELP, 150 - next.money).copy(helped = next.helped + 1); what = Midnight.HELP }
        val isRed = next.money < -limit(next)
        next = next.copy(redDays = if (isRed) next.redDays + 1 else 0)
        if (isRed) what = if (next.redDays >= 3) Midnight.BANKRUPT else Midnight.WARNING
        return next.copy(history = (next.history + DayBook(day, next.today, wear)).takeLast(60), today = emptyMap()) to what
    }

    private fun turnover(e: Economy): Double = e.history.takeLast(3).let { l -> if (l.isEmpty()) 0.0 else l.sumOf { it.income } / l.size }
    /** How deep a debt the suppliers and the people bear. */
    fun limit(e: Economy): Double = 200 + turnover(e)
    fun creditLimit(e: Economy): Double = (400 + turnover(e) * 6 - e.loan).coerceAtLeast(0.0)
    fun borrow(e: Economy, sum: Double): Economy? = if (sum <= 0 || sum > creditLimit(e) + 0.5) null else e.copy(money = e.money + sum, loan = e.loan + sum)
    fun repay(e: Economy, sum: Double): Economy? = minOf(sum, e.loan).let { s -> if (s <= 0 || s > e.money) null else e.copy(money = e.money - s, loan = e.loan - s) }
    fun tariff(e: Economy, value: Double): Economy = e.copy(tariff = (value.coerceIn(3.0, 14.0) * 10).roundToInt() / 10.0)

    fun open(e: Economy, building: Int, fee: Int, time: Long): Economy = if (e.client(building) != null) e else e.copy(clients = e.clients + Client(building, fee = fee, since = time))
    fun close(e: Economy, building: Int): Economy = e.copy(clients = e.clients.filter { it.building != building })
    /** A business does not wait for ever. */
    fun leaving(e: Economy): List<Int> = e.clients.filter { it.isBusiness && (it.badHours > 60 || it.mood < 0.2) }.map { it.building }

    /** The day as it goes now, for the screen of money: what has passed and what an hour brings. */
    fun rate(e: Economy, f: Facts): Map<Entry, Double> = pass(e.copy(today = emptyMap()), f, 1.0).today.mapValues { it.value * 24 }
}
