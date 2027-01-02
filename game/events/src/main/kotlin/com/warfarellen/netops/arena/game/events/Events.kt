package com.warfarellen.netops.arena.game.events

import com.warfarellen.netops.arena.game.core.Clock
import kotlinx.serialization.Serializable
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** An incident that waits for a decision. [fault] is the cable, the thing or the building it has really happened to. */
@Serializable
data class Open(val id: Int, val story: String, val at: Long, val until: Long, val worker: Int? = null, val cast: Map<String, String> = emptyMap(), val fault: Int? = null, /** The log entry it has grown from. */ val cause: Int? = null)
@Serializable data class Planned(val story: String, val at: Long, val worker: Int? = null, val cause: Int? = null)
@Serializable data class Debt(val id: String, val since: Long, val cause: Int = 0)

/** What an effect has done, for the player. [what] names the thing: money, fame, a field of experience. */
@Serializable data class Trace(val verb: Verb, val what: String = "", val by: Int = 0)
@Serializable
data class Entry(val id: Int, val at: Long, val title: String, val choice: String = "", val result: String = "", val traces: List<Trace> = emptyList(), val kind: Kind = Kind.DECISION, val cause: Int? = null) { enum class Kind { DECISION, IGNORED, FIXED, ORDER, INFO } }

/** Work for a client: an offer, then a term. The client sits in [building]. */
@Serializable
data class Order(val id: Int, val plan: String, val client: String, val title: String, val text: String, val pay: Int, val until: Long, val building: Int? = null, val isTaken: Boolean = false, val tries: Int = 0, val asked: Int = 0, val right: Int = 0, val seed: Long = 0)
@Serializable data class Promise(val worker: Int, val text: String, val kind: String, val due: Long)

@Serializable
data class Events(
    val open: List<Open> = emptyList(), val planned: List<Planned> = emptyList(), val debts: List<Debt> = emptyList(), val facts: Set<String> = emptySet(), val log: List<Entry> = emptyList(), val used: List<String> = emptyList(),
    val orders: List<Order> = emptyList(), val done: Int = 0, val nextAt: Long = 0, /** Stories of a model live here until they are decided. */ val written: List<Story> = emptyList(), /** Percent of incidents a model writes. */ val aiShare: Int = 0, val aiWantedAt: Long? = null,
    val promises: List<Promise> = emptyList(), /** Days of the last talks. */ val talks: Map<Int, Int> = emptyMap(), /** Attacks that go on. */ val fame: Int = 30, /** How many events came today. */ val today: Int = 0
)

class Move(val events: Events, val effects: List<Effect>, val entry: Entry? = null, val worker: Int? = null, val arrived: List<Open> = emptyList(), val lostOrders: List<Order> = emptyList())

/** Incidents, decisions, orders and what the city thinks of the player. The effects are only named here, the conductor applies them. */
class Life(private val bank: Bank) {
    fun story(e: Events, id: String): Story? = bank.story(id) ?: e.written.firstOrNull { it.id == id }

    fun text(raw: String, o: Open, s: Scene): String {
        var t = raw
        o.cast.forEach { (k, v) -> t = t.replace("{$k}", v) }
        s.people.firstOrNull { it.id == o.worker }?.let { t = t.replace("{who}", it.name) }
        return t
    }

    fun next(e: Events): Long = listOfNotNull(e.nextAt.takeIf { e.aiWantedAt == null && e.open.size < MAX_OPEN }, e.aiWantedAt?.plus(AI_WAIT), e.planned.minOfOrNull { it.at }, e.open.minOfOrNull { it.until }, e.orders.minOfOrNull { it.until }).minOrNull() ?: Long.MAX_VALUE

    /** The gaps are those of independent accidents, with a rare burst. Few things happen at night. */
    private fun later(e: Events, time: Long, trouble: Int, r: Random): Long {
        if (e.today >= DAY_EVENTS) return Clock.due(Clock.midnight(time) + Clock.DAY, 0.2 + 8 * r.nextDouble())
        val mean = 260.0 - trouble
        val minutes = if (r.nextInt(100) < 7) 6 + 20 * r.nextDouble() else 15 - ln(1 - r.nextDouble() * (1 - exp(-600 / mean))) * mean
        val at = time + (minutes * Clock.MINUTE).toLong()
        return if (!Clock.isNight(at) || r.nextInt(100) < 6) at else Clock.due(at, 0.05 + 2.5 * r.nextDouble())
    }

    /** What has come by [time]. [trouble] from 0 to 120 makes incidents more frequent. [names] are words of the city for the texts. */
    fun pass(e: Events, time: Long, s: Scene, trouble: Int, hasAi: Boolean, ids: Iterator<Int>, r: Random): List<Move> {
        val out = mutableListOf<Move>()
        var now = e
        fun push(m: Move) { out += m; now = m.events }
        now.open.filter { it.until <= time }.forEach { o -> push(close(now, o, story(now, o.story)?.ignored ?: Outcome(), "", Entry.Kind.IGNORED, time, s, ids)) }
        now.orders.filter { it.until <= time }.let { gone -> if (gone.isNotEmpty()) push(Move(now.copy(orders = now.orders - gone.toSet(), fame = (now.fame - 3 * gone.count { it.isTaken }).coerceAtLeast(0)), emptyList(), lostOrders = gone.filter { it.isTaken })) }
        now.planned.filter { it.at <= time }.forEach { p -> now = now.copy(planned = now.planned - p); arrive(now, p.story, p.worker, p.cause, time, s, ids, r)?.let(::push) }
        if (now.aiWantedAt?.let { it + AI_WAIT <= time } == true) { now = now.copy(aiWantedAt = null); pick(now, time, s, trouble, ids, r)?.let(::push) }
        if (now.aiWantedAt == null && now.nextAt <= time && now.open.size < MAX_OPEN) {
            now = now.copy(nextAt = later(now, time, trouble, r))
            if (hasAi && !Clock.isNight(time) && r.nextInt(100) < now.aiShare) { now = now.copy(aiWantedAt = time); out += Move(now, emptyList()) }
            else pick(now, time, s, trouble, ids, r)?.let(::push) ?: run { out += Move(now, emptyList()) }
        }
        return out
    }

    private fun pick(e: Events, time: Long, s: Scene, trouble: Int, ids: Iterator<Int>, r: Random): Move? {
        // Work comes by itself more often to those who are spoken well of.
        if (!Clock.isNight(time) && r.nextInt(100) < 18 + e.fame / 5 && e.orders.count { !it.isTaken } < MAX_OFFERS) return offer(e, s, time, ids, r)?.let { Move(it, emptyList()) }
        val recent = e.used.takeLast(REMEMBERED).toSet()
        val night = Clock.isNight(time)
        val fit = bank.stories.filter { x -> !x.isChained && (!x.isOnce || x.id !in e.used) && x.id !in recent && (!night || x.from == "monitor" && x.isUrgent) && e.open.none { it.story == x.id } && x.needs.all { it.holds(s, e) } && (!x.isPersonal || people(x, s).isNotEmpty()) && (x.onArrival.none { it.verb.isWorld } || e.open.none { it.fault != null }) }
        if (fit.isEmpty()) return null
        val weights = fit.map { x -> (if (x.likelier.any { it.holds(s, e) }) 4.0 else 1.0) * (if (x.onArrival.any { it.verb.isWorld }) 1.3 + trouble / 60.0 else 1.0) * (x.needs.firstOrNull { it.key.startsWith("debt:") }?.let { d -> 2.0 + (time - (e.debts.firstOrNull { it.id == d.key.drop(5) }?.since ?: time)).toDouble() / Clock.DAY } ?: 1.0) / (1 + e.used.count { it == x.id }).let { it * it } }
        var point = r.nextDouble() * weights.sum()
        val x = fit.withIndex().firstOrNull { (i, _) -> point -= weights[i]; point <= 0 }?.value ?: fit.last()
        return arrive(e, x.id, null, null, time, s, ids, r)
    }

    private fun people(x: Story, s: Scene) = s.people.filter { p -> (x.needs + x.likelier).filter { !it.isNot }.all { it.fits(p) } && x.needs.filter { it.key.startsWith("dept:") }.all { d -> d.key.drop(5).equals(p.dept.name, true) } }

    fun arrive(e: Events, id: String, worker: Int?, cause: Int?, time: Long, s: Scene, ids: Iterator<Int>, r: Random): Move? {
        val x = story(e, id) ?: return null
        if (!x.needs.all { it.holds(s, e) } || e.open.any { it.story == id }) return null
        val who = worker ?: if (x.isPersonal) people(x, s).ifEmpty { s.people }.randomOrNull(r)?.id ?: return null else null
        val cast = x.cast.flatMap { it.random(r).entries }.associate { it.key to it.value } + ("client" to bank.plans.random(r).client)
        val o = Open(ids.next(), id, time, Clock.due(time, x.hours).let { if (x.isUrgent) minOf(it, time + 12 * Clock.HOUR) else it }, who, cast, cause = cause)
        return Move(e.copy(open = e.open + o, used = (e.used + id).takeLast(200), today = e.today + 1), x.onArrival, worker = who, arrived = listOf(o))
    }

    fun chance(c: Choice, s: Scene): Int = c.chance?.let { k -> if (k.by.isEmpty()) k.percent else (35 + s.number(k.by) * 3).coerceIn(20, 92) } ?: 100
    /** Why a choice cannot be made now: "hours", "money" or the skill that is missing. */
    fun missing(c: Choice, s: Scene): String? = when { c.hours > s.number("hours") -> "hours"; c.money > s.number("money") -> "money"; c.needs != null && s.number(c.needs.first) < c.needs.second -> c.needs.first; else -> null }

    fun decide(e: Events, open: Int, choice: Int, time: Long, s: Scene, ids: Iterator<Int>, r: Random): Move? {
        val o = e.open.firstOrNull { it.id == open } ?: return null
        val x = story(e, o.story) ?: return null
        val c = x.choices.getOrNull(choice)?.takeIf { missing(it, s) == null } ?: return null
        val won = r.nextInt(100) < chance(c, s)
        return close(e, o, if (won || c.failure == null) c.success else c.failure, c.text, Entry.Kind.DECISION, time, s, ids)
    }

    /** The real fault has been mended: the incident about it ends well. */
    fun fixed(e: Events, fault: Int, time: Long, s: Scene, ids: Iterator<Int>): Move? = e.open.firstOrNull { it.fault == fault }?.let { o -> story(e, o.story)?.fixed?.let { close(e, o, it, "", Entry.Kind.FIXED, time, s, ids) } }

    private fun close(e: Events, o: Open, out: Outcome, choice: String, kind: Entry.Kind, time: Long, s: Scene, ids: Iterator<Int>): Move {
        val x = story(e, o.story)
        val entry = Entry(ids.next(), time, text(x?.title.orEmpty(), o, s), text(choice, o, s), text(out.text, o, s), kind = kind, cause = o.cause)
        var now = e.copy(open = e.open - o, written = e.written.filter { it.id != o.story }, log = (e.log + entry).takeLast(MAX_LOG))
        out.effects.forEach { f -> now = own(now, f, entry.id, o.worker, time) }
        return Move(now, out.effects.filter { !isOwn(it) }, entry, o.worker)
    }

    fun isOwn(f: Effect): Boolean = f.verb in setOf(Verb.FAME, Verb.LATER, Verb.DEBT, Verb.PAY, Verb.FACT, Verb.DROP, Verb.REVIEW)
    /** Effects that change only the memory of the events themselves. */
    fun own(e: Events, f: Effect, cause: Int?, worker: Int?, time: Long): Events = when (f.verb) {
        Verb.FAME -> e.copy(fame = (e.fame + gain(e.fame, f.value)).coerceIn(0, 100)); Verb.REVIEW -> e.copy(fame = (e.fame + listOf(-3, -2, 0, 1, 2)[(f.value - 1).coerceIn(0, 4)]).coerceIn(0, 100))
        Verb.LATER -> e.copy(planned = e.planned + Planned(f.target, Clock.due(time, f.value / 2.0), worker, cause)); Verb.DEBT -> if (e.debts.any { it.id == f.target }) e else e.copy(debts = e.debts + Debt(f.target, time, cause ?: 0))
        Verb.PAY -> e.copy(debts = e.debts.filter { it.id != f.target }); Verb.FACT -> e.copy(facts = e.facts + f.target); Verb.DROP -> e.copy(facts = e.facts - f.target); else -> e
    }
    /** The better the name, the harder it is to surprise the city. */
    private fun gain(fame: Int, by: Int) = if (by <= 0 || fame < 60) by else if (fame < 80) (by + 1) / 2 else (by + 1) / 3
    fun trace(e: Events, entry: Int, traces: List<Trace>): Events = e.copy(log = e.log.map { if (it.id == entry) it.copy(traces = it.traces + traces) else it })

    // ---------- orders ----------

    /** Hard work is given to those who have passed examinations. */
    fun level(s: Scene): Int = 1 + (s.number("know") / 6).coerceAtMost(2)
    fun offer(e: Events, s: Scene, time: Long, ids: Iterator<Int>, r: Random, draft: Plan? = null): Events? {
        val here = e.orders.map { it.plan }
        val all = bank.plans.filter { it.level <= level(s) && it.id !in here }
        fun seen(p: Plan) = e.used.count { it == "order:${p.id}" }
        val p = draft ?: all.filter { seen(it) == all.minOf(::seen) }.randomOrNull(r) ?: return null
        val pay = p.pay * (88 + r.nextInt(25)) / 100
        return e.copy(orders = e.orders + Order(ids.next(), p.id, p.client, p.title, p.text, pay, Clock.due(time, 8.0 + r.nextInt(10)), seed = r.nextLong()), used = (e.used + "order:${p.id}").takeLast(200))
    }
    fun searchChance(e: Events): Int = (45 + e.fame / 2 - e.orders.size * 10).coerceIn(15, 85)
    fun take(e: Events, id: Int, time: Long): Events = e.copy(orders = e.orders.map { if (it.id == id) it.copy(isTaken = true, until = Clock.due(time, 24.0)) else it })
    fun drop(e: Events, id: Int): Events = e.orders.firstOrNull { it.id == id }?.let { o -> e.copy(orders = e.orders - o, fame = if (o.isTaken) (e.fame - 2).coerceAtLeast(0) else e.fame) } ?: e
    fun answer(e: Events, id: Int, isRight: Boolean): Events = e.copy(orders = e.orders.map { if (it.id == id) it.copy(asked = it.asked + 1, right = it.right + if (isRight) 1 else 0) else it })
    fun failed(e: Events, id: Int): Events = e.copy(orders = e.orders.map { if (it.id == id) it.copy(tries = it.tries + 1) else it })
    /** Every attempt the client has seen costs a fifth. */
    fun worth(o: Order): Int { val p = bank.plan(o.plan) ?: return o.pay; return if (p.questions > 0) o.pay * o.right / p.questions else (o.pay * (10 - 2 * o.tries).coerceAtLeast(4) / 10) }
    /** The work is handed over: money, name, experience. */
    fun paid(e: Events, id: Int, time: Long, ids: Iterator<Int>): Move? {
        val o = e.orders.firstOrNull { it.id == id } ?: return null
        val p = bank.plan(o.plan) ?: return null
        val isGood = if (p.questions > 0) o.right * 2 > p.questions else true
        val isBest = if (p.questions > 0) o.right == p.questions else o.tries == 0
        val know = if (p.questions > 0) "service" else when (p.exercise) { "cut", "copy", "vlan", "queue" -> "switching"; "flood" -> "protection"; else -> "routes" }
        val effects = listOf(Effect(Verb.MONEY, value = worth(o)), Effect(Verb.KNOW, know, if (isGood) 1 + p.level else 0)).filter { it.value != 0 }
        val fame = if (isBest) 1 + p.level else if (isGood) 1 else -2
        val entry = Entry(ids.next(), time, o.title, o.client, kind = Entry.Kind.ORDER, traces = listOf(Trace(Verb.FAME, by = fame)))
        return Move(e.copy(orders = e.orders - o, done = e.done + if (isGood) 1 else 0, fame = (e.fame + fame).coerceIn(0, 100), log = (e.log + entry).takeLast(MAX_LOG)), effects, entry)
    }

    // ---------- talks ----------

    fun canTalk(e: Events, worker: Int, day: Int): Boolean = (e.talks[worker] ?: 0) < day
    fun talked(e: Events, worker: Int, day: Int, promise: Promise?): Events = e.copy(talks = e.talks + (worker to day), promises = e.promises + listOfNotNull(promise))

    fun midnight(e: Events): Events = e.copy(today = 0)
    /** The good name fades slowly when nothing is heard of the player, and a bad one is forgotten too. */
    fun fade(e: Events): Events = e.copy(fame = if (e.fame > 60) e.fame - 1 else if (e.fame < 25) e.fame + 1 else e.fame)

    companion object {
        const val MAX_OPEN = 4
        const val MAX_OFFERS = 4
        const val DAY_EVENTS = 6
        const val AI_WAIT = 20 * Clock.MINUTE
        private const val REMEMBERED = 30
        private const val MAX_LOG = 120
    }
}
