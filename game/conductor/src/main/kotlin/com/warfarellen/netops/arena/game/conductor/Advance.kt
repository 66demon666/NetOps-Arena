package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.city.CityNews
import com.warfarellen.netops.arena.game.city.Kind
import com.warfarellen.netops.arena.game.city.Owner
import com.warfarellen.netops.arena.game.city.Town
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Field
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.WorkKind
import com.warfarellen.netops.arena.game.economy.Entry
import com.warfarellen.netops.arena.game.economy.Ledger
import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.game.events.Effect
import com.warfarellen.netops.arena.game.events.Life
import com.warfarellen.netops.arena.game.events.Move
import com.warfarellen.netops.arena.game.events.Person
import com.warfarellen.netops.arena.game.events.Promise
import com.warfarellen.netops.arena.game.events.Scene
import com.warfarellen.netops.arena.game.events.Story
import com.warfarellen.netops.arena.game.events.Trace
import com.warfarellen.netops.arena.game.events.Verb
import com.warfarellen.netops.arena.game.learning.Step
import com.warfarellen.netops.arena.game.learning.Teacher
import com.warfarellen.netops.arena.game.peering.Meetings
import com.warfarellen.netops.arena.game.people.PeopleNews
import com.warfarellen.netops.arena.game.people.Staff
import com.warfarellen.netops.arena.game.plant.Blackout
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.plant.Mounting
import kotlin.random.Random

/** What events see of the game. */
class Window(private val g: Game, private val bank: Bank) : Scene {
    override fun number(key: String): Int = when (key) {
        "fame" -> g.events.fame; "energy" -> g.people.energy; "money" -> g.economy.money.toInt(); "hours" -> g.people.hours.toInt(); "subs" -> g.economy.subscribers; "done" -> g.events.done
        // What the player can do with devices and with people.
        "know" -> Field.entries.filter { it != Field.SERVICE }.sumOf { g.people.level(it) } / 3; "talk" -> g.people.level(Field.SERVICE); else -> 0
    }
    override fun has(key: String): Boolean = when (key) {
        "gear" -> Advance.working(g).isNotEmpty(); "cable" -> Advance.cables(g).isNotEmpty(); "street" -> Advance.cables(g).any { it.streets.isNotEmpty() }; "poles" -> Advance.cables(g).any { it.streets.isNotEmpty() && !it.isDuct }
        "neighbour" -> g.peering.deals.any { it.isUp(g.time) && g.scheme.cablesOf(it.id).isNotEmpty() }; "routed" -> g.scheme.blocks.any { it.part == Part.CPU } && g.peering.deals.isNotEmpty(); "big" -> g.economy.subscribers > 50 && Tech.FILTERS in g.people.techs || g.economy.subscribers > 120
        "order:taken" -> g.events.orders.any { it.isTaken }; "calm" -> g.events.open.isEmpty(); else -> if (key.startsWith("dept:")) Dept.entries.firstOrNull { it.name.equals(key.drop(5), true) }?.let { g.people.of(it).isNotEmpty() } == true else false
    }
    override val people: List<Person> = g.people.workers.map { w -> bank.faces[w.face % bank.faces.size].let { Person(w.id, it.name, it.role, w.dept, w.skill, w.mood, it.secret) } }
}

/** Lets time pass. The order of a step is always the same: the network, the money, the people, the things, the city, the events. */
class Advance(private val bank: Bank) {
    private val life = Life(bank)

    /**
     * Brings the game to the moment [wall] of the phone clock. Time goes in steps that end at round moments or when
     * something happens, so an open and a closed game are exactly the same. What is left over waits for the next
     * call; only before a command of the player the step is [isExact], because the work begins now.
     */
    fun to(g: Game, wall: Long, zone: Long, hasAi: Boolean = false, isExact: Boolean = false): Turn {
        if (g.isOver || wall < g.wall) return Turn(g.copy(wall = wall))
        val passed = (wall - g.wall).coerceAtMost(MAX_AWAY)
        val target = g.time + passed
        val news = mutableListOf<News>()
        var now = g
        while (!now.isOver) {
            val next = moment(now)
            if (next > target && !(isExact && target > now.time)) break
            now = step(now, minOf(next, target), hasAi && target - next < Clock.HOUR, news)
        }
        now = now.copy(wall = wall - (target - now.time))
        // A traveller keeps the hour of the new place, but time never goes back.
        val local = Math.floorMod(now.wall + zone, Clock.DAY)
        val shift = (local - Math.floorMod(now.time, Clock.DAY)).let { d -> if (d > 12 * Clock.HOUR) d - Clock.DAY else if (d < -12 * Clock.HOUR) d + Clock.DAY else d }
        if (shift > 20 * Clock.MINUTE && passed < MAX_AWAY && !now.isOver) now = now.copy(time = now.time + shift)
        return Turn(now, news = news)
    }

    /** After a command: people who have waited for the cable are connected at once, and the steps are ticked off. */
    fun settle(t: Turn): Turn {
        if (!t.isDone) return t
        val news = t.news.toMutableList()
        var now = t.game
        if (now.economy.clients.any { !it.isBusiness && !it.isOpened }) Look.of(now).let { look ->
            val isFirst = now.bornAt == null
            now = now.copy(economy = Ledger.welcome(now.economy, look.facts))
            if (isFirst && now.economy.subscribers > 0) { now = now.copy(bornAt = now.time); news += News(News.Kind.FIRST) }
        }
        return Turn(learn(now, news), null, news, t.id)
    }

    /** When something happens next by itself; the numbers of the traffic change all the time anyway. */
    fun moment(g: Game): Long = listOfNotNull(
        (g.time / STEP + 1) * STEP, life.next(g.events), Staff.next(g.people), g.plant.deliveries.minOfOrNull { it.at }, g.city.buildings.mapNotNull { it.tenderUntil }.minOrNull(), g.raids.minOfOrNull { it.until }, g.plant.blackouts.minOfOrNull { it.until }
    ).filter { it > g.time }.min()

    private fun step(g: Game, end: Long, hasAi: Boolean, news: MutableList<News>): Game {
        val hours = (end - g.time).toDouble() / Clock.HOUR
        val day = hours / 24
        val (dice, r) = g.dice.roll()
        var now = g.copy(dice = dice)
        // 1. The network as it is during this time, and what it brings.
        val look = Look.of(now)
        val before = now.economy.subscribers
        now = now.copy(economy = Ledger.pass(now.economy, look.facts, hours), peering = Meetings.measure(now.peering, look.report.exits.mapValues { it.value.first }))
        if (now.bornAt == null && now.economy.subscribers > 0) { now = now.copy(bornAt = end); news += News(News.Kind.FIRST) }
        // Neighbours tell each other about a provider that works.
        if (now.economy.subscribers / 25 > before / 25 && look.report.quality > 0.8) now = now.copy(events = now.events.copy(fame = (now.events.fame + 1).coerceAtMost(100)))
        // 2. People and things.
        val (people, said) = Staff.pass(now.people, hours, end, Look.loads(now), r)
        now = now.copy(people = people)
        said.forEach { n -> when (n) { is PeopleNews.Learned -> news += News(News.Kind.TECH, listOf(n.tech.name)); is PeopleNews.Left -> news += News(News.Kind.WORKER_LEFT, listOf("@w${n.worker.face}"), true); else -> Unit } }
        val (plant, broken) = Mounting.age(now.plant, day, r) { b -> if (now.city.building(b)?.kind == Kind.PLANT) 1.6 else 1.0 }
        now = now.copy(plant = plant)
        broken.forEach { i -> news += News(News.Kind.BROKEN, listOf("@g${now.plant.item(i)!!.gear.name}", "@b${now.plant.room(now.plant.item(i)!!.room)?.building}"), true, i) }
        now = now.copy(time = end)
        val (after, done) = Staff.finish(now.people, end)
        now = now.copy(people = after)
        done.forEach { w -> now = finished(now, w.kind, w.target, w.worker == 0); news += News(News.Kind.WORK_DONE, listOf(w.kind.name, "@b${w.building}"), ref = w.building) }
        val ids = Ids(now.nextId)
        val (got, came) = Mounting.arrived(now.plant, end, ids)
        if (came.isNotEmpty()) news += News(News.Kind.ARRIVED, came.map { "@g${it.gear.name}" })
        now = now.copy(plant = got.copy(blackouts = got.blackouts.filter { it.until > end }), nextId = ids.last, raids = now.raids.filter { it.until > end })
        now = now.copy(people = Staff.assign(now.people, end))
        // 3. The city.
        val (city, told) = Town.live(now.city, end, now.events.fame, now.economy.tariff, r)
        now = now.copy(city = city)
        told.forEach { n -> when (n) {
            is CityNews.Appeared -> news += News(News.Kind.BUILT, listOf("@b${n.building}"), ref = n.building); is CityNews.Tender -> news += News(News.Kind.TENDER, listOf("@b${n.building}"), ref = n.building)
            is CityNews.Won -> { val b = now.city.building(n.building)!!; now = Play.serve(now, b, b.bid ?: g.city.building(b.id)?.bid ?: Town.fairPrice(b)); news += News(News.Kind.WON, listOf("@b${b.id}"), true, b.id) }
            is CityNews.Lost -> news += News(News.Kind.LOST, listOf("@b${n.building}"), ref = n.building); is CityNews.RivalPrice -> news += News(News.Kind.RIVAL, listOf(n.tariff.toString(), if (n.isLower) "down" else "up"))
        } }
        // Flats that are tired of the player go to the rival.
        Ledger.leaving(now.economy).forEach { b -> now = Play.unserve(now, b).copy(events = now.events.copy(fame = (now.events.fame - 8).coerceAtLeast(0))); news += News(News.Kind.CLIENT_LEFT, listOf("@b$b"), true) }
        // 4. Midnight closes the books.
        if (Clock.day(end) > Clock.day(g.time)) now = midnight(now, Clock.day(g.time), news)
        if (now.isOver) return now
        // 5. Events.
        val eventIds = Ids(now.nextId)
        life.pass(now.events, end, Window(now, bank), look.trouble, hasAi, eventIds, r).forEach { m ->
            val offers = m.events.orders.size - now.events.orders.size
            now = now.copy(events = m.events)
            m.lostOrders.forEach { news += News(News.Kind.ORDER_LOST, listOf(it.title)) }
            if (offers > 0) m.events.orders.last().let { news += News(News.Kind.OFFER, listOf(it.title), ref = it.id) }
            now = act(now, m, r, eventIds)
            m.arrived.forEach { o -> now.events.open.firstOrNull { it.id == o.id }?.let { x -> val s = life.story(now.events, x.story)!!; news += News(News.Kind.INCIDENT, listOf(life.text(s.title, x, Window(now, bank)), life.text(s.text, x, Window(now, bank))), s.isUrgent, x.id) } }
        }
        now = now.copy(nextId = maxOf(now.nextId, eventIds.last))
        return learn(now, news)
    }

    private fun midnight(g: Game, day: Int, news: MutableList<News>): Game {
        val (peering, bill) = Meetings.midnight(g.peering)
        val (economy, what) = Ledger.midnight(g.economy, day, bill, Mounting.decline(g.plant))
        when (what) { Ledger.Midnight.HELP -> news += News(News.Kind.HELP, isUrgent = true); Ledger.Midnight.WARNING -> news += News(News.Kind.WARNING, listOf((3 - economy.redDays).toString()), true); Ledger.Midnight.BANKRUPT -> news += News(News.Kind.BANKRUPT, isUrgent = true); else -> Unit }
        news += News(News.Kind.DAY, listOf(day.toString(), economy.history.last().profit.toInt().toString()))
        // A promise that was not kept is remembered.
        val late = g.events.promises.filter { it.due <= g.time }
        var people = Staff.midnight(g.people)
        late.forEach { people = Staff.mood(people, it.worker, -18) }
        return g.copy(peering = peering, economy = economy, people = people, events = life.fade(life.midnight(g.events)).let { e -> e.copy(promises = e.promises - late.toSet()) }, isOver = what == Ledger.Midnight.BANKRUPT)
    }

    private fun finished(g: Game, kind: WorkKind, target: Int, isOwner: Boolean): Game {
        val now = g.copy(plant = Mounting.done(g.plant, kind, target)).let { x -> if (isOwner) x.copy(people = Staff.practise(x.people, if (kind == WorkKind.SERVICE) Field.SWITCHING else Field.CABLES, if (kind == WorkKind.STREET) 3 else 1)) else x }
        val tried = if (kind == WorkKind.STREET && isOwner) now.copy(people = Staff.tried(now.people, Tech.FIBRE)) else now
        return if (kind == WorkKind.SPLICE || kind == WorkKind.SERVICE) mended(tried, target) else tried
    }

    /** The lessons look at the game and tick off what is done. */
    fun learn(g: Game, news: MutableList<News>): Game {
        val (l, new) = Teacher.look(g.learning) { s -> done(g, s) }
        new.forEach { news += News(News.Kind.STEP, listOf(it.name)) }
        return if (new.isEmpty()) g else g.copy(learning = l)
    }

    private fun done(g: Game, s: Step): Boolean = when (s) {
        Step.HOUSE -> g.economy.clients.isNotEmpty(); Step.MOUNT -> g.scheme.devices.isNotEmpty()
        Step.SCHEME -> g.scheme.devices.any { com.warfarellen.netops.arena.game.scheme.Drawing.lacks(g.scheme, it.id).isEmpty() }
        Step.PORTS -> g.scheme.blocks.any { it.part == Part.HOME && g.scheme.cablesOf(it.id).isNotEmpty() }; Step.OPERATOR -> g.peering.deals.isNotEmpty(); Step.UPLINK -> g.peering.deals.any { g.scheme.cablesOf(it.id).isNotEmpty() }
        Step.FIRST_MONEY -> g.economy.subscribers > 0; Step.FLOORS -> g.plant.runs.count { it.isReady } > 2; Step.ORDER -> g.events.done > 0; Step.TIDY -> g.plant.lays.any { it.isTidy && it.streets.isEmpty() }
        Step.SECOND_HOUSE -> g.economy.clients.size > 1; Step.ROUTER -> g.scheme.devices.any { d -> g.scheme.part(d.id, Part.ROUTES) != null && com.warfarellen.netops.arena.game.scheme.Drawing.lacks(g.scheme, d.id).isEmpty() }; Step.HIRE -> g.people.workers.isNotEmpty(); Step.LAB -> g.people.lab != null || g.people.techs.isNotEmpty()
    }

    // ---------- events ----------

    fun scene(g: Game): Scene = Window(g, bank)
    fun story(g: Game, open: Int): Story? = g.events.open.firstOrNull { it.id == open }?.let { life.story(g.events, it.story) }

    fun decide(g: Game, open: Int, choice: Int): Turn {
        val c = story(g, open)?.choices?.getOrNull(choice) ?: return Turn(g, Why.GONE)
        val (dice, r) = g.dice.roll()
        val ids = Ids(g.nextId)
        val m = life.decide(g.events, open, choice, g.time, scene(g), ids, r) ?: return Turn(g, if (life.missing(c, scene(g)) == "money") Why.NO_MONEY else if (life.missing(c, scene(g)) == "hours") Why.NO_HOURS else Why.NEEDS)
        val paid = with(Play) { g.copy(dice = dice, people = Staff.spend(g.people, c.hours.toDouble())!!, events = m.events).pay(Entry.OTHER, c.money.toDouble()) }
        return Turn(act(paid, m, r, ids).let { it.copy(nextId = maxOf(it.nextId, ids.last)) }, id = m.entry?.id)
    }

    /** Applies effects one by one and writes down what each of them has really done. */
    private fun act(g: Game, m: Move, r: Random, ids: Ids): Game {
        var now = g
        val traces = mutableListOf<Trace>()
        m.effects.forEach { f -> effect(now, f, m, r, ids).let { (x, t) -> now = x; traces += t } }
        m.entry?.let { e -> now = now.copy(events = life.trace(now.events, e.id, traces)) }
        return now
    }

    private fun effect(g: Game, f: Effect, m: Move, r: Random, ids: Ids): Pair<Game, List<Trace>> {
        fun same() = g to emptyList<Trace>()
        fun one(x: Game, what: String = "", by: Int = f.value) = x to listOf(Trace(f.verb, what, by))
        /** Something real has happened: the incident remembers to what, and the text gets its place. */
        fun place(x: Game, fault: Int?, mark: String): Pair<Game, List<Trace>> = x.copy(events = x.events.copy(open = x.events.open.map { o -> if (m.arrived.any { it.id == o.id }) o.copy(fault = fault, cast = o.cast + ("place" to mark)) else o })) to listOf(Trace(f.verb, mark))
        fun end(cable: Int): String = "@b" + (g.scheme.cables.firstOrNull { it.id == cable }?.let { c -> listOf(c.a, c.b).mapNotNull { g.scheme.block(it) }.firstOrNull { it.part == Part.HOME }?.ref } ?: g.plant.lay(cable)?.let { g.plant.room(it.to)?.building })
        return when (f.verb) {
            Verb.MONEY -> one(g.copy(economy = g.economy.with(if (f.value > 0) Entry.ORDERS else Entry.OTHER, f.value.toDouble())))
            Verb.ENERGY -> one(g.copy(people = g.people.copy(energy = (g.people.energy + f.value).coerceIn(0, 100))))
            Verb.KNOW -> Field.entries.first { it.name.equals(f.target, true) }.let { one(g.copy(people = Staff.practise(g.people, it, f.value)), it.name) }
            Verb.MOOD -> m.worker?.let { one(g.copy(people = Staff.mood(g.people, it, f.value)), "@w${g.people.worker(it)?.face}") } ?: same()
            Verb.SKILL -> m.worker?.let { w -> one(g.copy(people = g.people.copy(workers = g.people.workers.map { if (it.id == w) it.copy(skill = (it.skill + f.value).coerceIn(5, 99)) else it })), "@w${g.people.worker(w)?.face}") } ?: same()
            Verb.SALARY -> m.worker?.let { w -> one(g.copy(people = g.people.copy(workers = g.people.workers.map { if (it.id == w) it.copy(salary = it.salary + f.value) else it })), "@w${g.people.worker(w)?.face}") } ?: same()
            Verb.LEAVE -> m.worker?.let { one(g.copy(people = Staff.dismiss(g.people, it)), "@w${g.people.worker(it)?.face}") } ?: same()
            Verb.CANDIDATE -> Staff.candidate(g.people, r, g.time)?.let { c -> one(g.copy(people = g.people.copy(candidates = g.people.candidates + c)), "@w${c.face}") } ?: same()
            Verb.OFFER -> life.offer(g.events, scene(g), g.time, ids, r)?.let { one(g.copy(events = it)) } ?: same()
            Verb.SUBS -> g.economy.clients.filter { !it.isBusiness }.randomOrNull(r)?.let { c ->
                val top = Look.of(g).homes(c.building).sumOf { Look.lanes(g, it.id) }.toDouble()
                one(g.copy(economy = g.economy.copy(clients = g.economy.clients.map { if (it === c) it.copy(subscribers = (it.subscribers + f.value).coerceIn(0.0, maxOf(top, it.subscribers))) else it })))
            } ?: same()
            Verb.RIVAL -> one(g.copy(city = g.city.copy(rival = g.city.rival.copy(tariff = (g.city.rival.tariff + f.value / 10.0).coerceIn(4.5, 10.0).let { Math.round(it * 10) / 10.0 }))))
            Verb.SHOWDOWN -> (if (Look.of(g, hour = 21.0).report.quality > 0.9) 6 else -6).let { by -> g.copy(events = g.events.copy(fame = (g.events.fame + by).coerceIn(0, 100))) to listOf(Trace(Verb.FAME, by = by)) }
            Verb.TEAR -> cables(g).filter { it.streets.isNotEmpty() && (f.target != "pole" || !it.isDuct) }.ifEmpty { return same() }.let { l ->
                val risks = Mounting.risk(g.plant.copy(lays = l)).entries.toList()
                var point = r.nextDouble() * risks.sumOf { it.value }
                val street = (risks.firstOrNull { point -= it.value; point <= 0 } ?: risks.last()).key
                val (plant, torn) = Mounting.tear(g.plant, street)
                place(called(g.copy(plant = plant), torn), torn.first(), end(torn.first()))
            }
            Verb.SPOIL -> cables(g).filter { it.loss == 0.0 }.randomOrNull(r)?.let { l -> place(g.copy(plant = Mounting.spoil(g.plant, l.cable, 0.03 + r.nextDouble() * 0.06)), l.cable, end(l.cable)) } ?: same()
            Verb.BREAK -> working(g).minByOrNull { it.condition + r.nextInt(40) }?.let { i -> place(g.copy(plant = g.plant.copy(items = g.plant.items.map { if (it.id == i.id) it.copy(isBroken = true, condition = minOf(it.condition, 40.0)) else it })), i.id, "@b${g.plant.room(i.room)?.building}") } ?: same()
            Verb.BLACKOUT -> working(g).mapNotNull { g.plant.room(it.room)?.building }.randomOrNull(r)?.let { b -> place(g.copy(plant = g.plant.copy(blackouts = g.plant.blackouts + Blackout(b, g.time, g.time + f.value * Clock.HOUR))), null, "@b$b") } ?: same()
            Verb.LIGHT -> one(g.copy(plant = g.plant.copy(blackouts = emptyList())))
            Verb.NEIGHBOUR -> g.peering.deals.filter { g.scheme.cablesOf(it.id).isNotEmpty() }.randomOrNull(r)?.let { d -> place(g.copy(peering = Meetings.fail(g.peering, d.id, g.time + f.value * Clock.HOUR)), null, "@p${d.partner.name}") } ?: same()
            Verb.ATTACK -> g.peering.deals.filter { g.scheme.cablesOf(it.id).isNotEmpty() }.maxByOrNull { it.mbps }?.let { d -> g.copy(raids = g.raids + Raid(Threat.entries.first { it.name.equals(f.target, true) }, d.id, g.time + f.value * Clock.HOUR)) to emptyList() } ?: same()
            Verb.CALM -> one(g.copy(raids = emptyList()))
            Verb.CLEAN -> one(g.copy(plant = g.plant.copy(items = g.plant.items.map { if (it.room != null && it.gear.life > 0) it.copy(condition = (it.condition + 12).coerceAtMost(100.0)) else it })))
            else -> same()
        }
    }

    /** Where there are people for emergencies, they go at once without being asked. */
    private fun called(g: Game, cables: List<Int>): Game = if (g.people.of(Dept.OPERATIONS).isEmpty()) g else cables.fold(g) { x, c -> Play.repair(x, c).game }

    /** A story written by a model comes like any other. */
    fun arrive(g: Game, s: Story, worker: Int?): Turn {
        val (dice, r) = g.dice.roll()
        val ids = Ids(g.nextId)
        val e = g.events.copy(aiWantedAt = null, written = g.events.written + s)
        val m = life.arrive(e, s.id, worker, null, g.time, scene(g), ids, r) ?: return Turn(g.copy(events = g.events.copy(aiWantedAt = null)), Why.GONE)
        return Turn(act(g.copy(dice = dice, events = m.events), m, r, ids).let { it.copy(nextId = maxOf(it.nextId, ids.last)) }, id = m.arrived.single().id)
    }

    // ---------- orders ----------

    fun search(g: Game): Turn {
        val p = Staff.spend(g.people, 1.0) ?: return Turn(g, Why.NO_HOURS)
        if (g.events.orders.count { !it.isTaken } >= Life.MAX_OFFERS) return Turn(g, Why.FULL)
        val (dice, r) = g.dice.roll()
        val ids = Ids(g.nextId)
        val e = if (r.nextInt(100) < life.searchChance(g.events)) life.offer(g.events, scene(g), g.time, ids, r) else null
        return Turn(g.copy(people = p, dice = dice, events = e ?: g.events, nextId = ids.last), id = e?.orders?.last()?.id)
    }
    fun take(g: Game, order: Int): Turn = if (g.events.orders.count { it.isTaken } >= 2) Turn(g, Why.BUSY) else Turn(g.copy(events = life.take(g.events, order, g.time)))
    fun drop(g: Game, order: Int): Turn = Turn(g.copy(events = life.drop(g.events, order)))
    fun answer(g: Game, order: Int, isRight: Boolean): Turn = Turn(g.copy(events = life.answer(g.events, order, isRight)))
    fun failed(g: Game, order: Int): Turn = Turn(g.copy(events = life.failed(g.events, order)))
    fun worth(g: Game, order: Int): Int = g.events.orders.firstOrNull { it.id == order }?.let { life.worth(it) } ?: 0
    /** The work is done and paid. The visit takes its hours now. */
    fun paid(g: Game, order: Int): Turn {
        val o = g.events.orders.firstOrNull { it.id == order } ?: return Turn(g, Why.GONE)
        val p = Staff.spend(g.people, bank.plan(o.plan)?.hours?.toDouble() ?: 2.0) ?: return Turn(g, Why.NO_HOURS)
        val ids = Ids(g.nextId)
        val m = life.paid(g.events, order, g.time, ids) ?: return Turn(g, Why.GONE)
        return Turn(act(g.copy(people = p, events = m.events, nextId = ids.last), m, Random(1), ids), id = m.entry?.id)
    }

    // ---------- talks ----------

    fun canTalk(g: Game, worker: Int): Boolean = life.canTalk(g.events, worker, g.day)
    /** What a talk has changed: the marks come from a model, their weight from the rules. */
    fun talked(g: Game, worker: Int, mood: Int, promise: Promise?, isOpen: Boolean): Turn = Turn(g.copy(people = Staff.mood(g.people, worker, mood.coerceIn(-16, 16)).let { p -> if (isOpen) p.copy(workers = p.workers.map { if (it.id == worker) it.copy(isOpen = true) else it }) else p }, events = life.talked(g.events, worker, g.day, promise)))
    fun keep(g: Game, p: Promise): Turn {
        val (money, hours) = promise(p.kind)
        if (g.economy.money < money) return Turn(g, Why.NO_MONEY)
        val spent = Staff.spend(g.people, hours) ?: return Turn(g, Why.NO_HOURS)
        return Turn(with(Play) { g.copy(people = Staff.mood(spent, p.worker, 14), events = g.events.copy(promises = g.events.promises - p)).pay(Entry.OTHER, money.toDouble()) })
    }

    companion object {
        /** What it takes to keep a promise: money and hours of the player. */
        fun promise(kind: String): Pair<Int, Double> = when (kind) { "MONEY" -> 80 to 0.0; "TRAINING" -> 50 to 1.0; "EQUIPMENT" -> 70 to 0.0; else -> 0 to 1.5 }

        private const val MAX_AWAY = 30 * Clock.DAY
        private const val STEP = 10 * Clock.MINUTE
        internal fun cables(g: Game) = g.plant.lays.filter { it.isReady && !it.isTorn }
        internal fun working(g: Game) = g.plant.items.filter { it.room != null && it.gear.isActive && !it.isBroken && it.gear != Gear.ANALYZER }

        /** The fault is gone: its incident ends by itself. */
        fun mended(g: Game, fault: Int): Game {
            val bank = Bank.of(language)
            val life = Life(bank)
            val ids = Ids(g.nextId)
            val m = life.fixed(g.events, fault, g.time, Window(g, bank), ids) ?: return g
            var now = g.copy(events = m.events, nextId = ids.last)
            val traces = m.effects.map { f -> if (f.verb == Verb.KNOW) Field.entries.first { it.name.equals(f.target, true) }.let { now = now.copy(people = Staff.practise(now.people, it, f.value)); Trace(f.verb, it.name, f.value) } else { now = now.copy(economy = now.economy.with(Entry.ORDERS, f.value.toDouble())); Trace(f.verb, by = f.value) } }
            return now.copy(events = life.trace(now.events, m.entry!!.id, traces))
        }
        /** The language of the texts that are written into the log. */
        @Volatile var language: String = "ru"
        fun isOurs(g: Game, building: Int) = g.city.building(building)?.owner == Owner.OURS
    }
}
