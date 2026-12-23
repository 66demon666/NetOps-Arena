package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.engine.career.CareerState.Companion.DAY
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.HOUR
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** Something the player should hear about, also as a notification. */
data class Happening(val kind: Kind, val title: String, val text: String, val uid: Int? = null, val isUrgent: Boolean = false) {
    enum class Kind { ARRIVED, EXPIRED, DAY, CHAPTER, OVER }
}

data class Tick(val state: CareerState, val happenings: List<Happening>)

/** Why an effect was refused; a model gets it back as the answer. */
class Refused(message: String) : Exception(message)

/** Rules of the career game. Pure: the same state, clock and choices always give the same game. */
class CareerEngine(private val bank: EventBank = EventBank.builtIn) {

    fun start(seed: Long, wall: Long, zone: Long = 0, aiShare: Int = 0): CareerState {
        val own = setOf("company", "me", "boss", "users", "router1", "switch1", "wifi1", "server1", "isp1", "supplier1")
        val time = Math.floorMod(wall + zone, DAY)
        return CareerState(seed = seed, time = time, lastWall = wall, aiShare = aiShare, entities = bank.entities.filter { it.id in own }, nextEventAt = time)
            .let { it.copy(net = Net.default(it)) }
    }

    // ---------- time ----------

    /** Clock moment when the game time becomes [time]. Nothing stops it, so it is simply as far away. */
    fun wallOf(s: CareerState, time: Long): Long = s.lastWall + (time - s.time).coerceAtLeast(0)

    /** Brings the game up to the clock moment [wall]. With [hasAi] a model can be asked for an incident. */
    fun tick(s: CareerState, wall: Long, zone: Long, hasAi: Boolean = false): Tick {
        if (!s.isOnClock) return Tick(onClock(s, wall, zone), emptyList())
        // A clock turned back must not repeat what has happened.
        val passed = if (s.isRunning) (wall - s.lastWall).coerceAtLeast(0) else 0
        return advance(s.copy(lastWall = wall - passed), passed, hasAi).let { it.copy(state = it.state.copy(lastWall = wall)) }
    }

    /** An older game goes on from its day, at the hour the clock shows now. */
    private fun onClock(s: CareerState, wall: Long, zone: Long): CareerState {
        val now = Math.floorDiv(s.time, DAY) * DAY + Math.floorMod(wall + zone, DAY)
        return s.moved { it + now - s.time }.copy(lastWall = wall, isOnClock = true)
    }

    private fun hour(time: Long): Int = (Math.floorMod(time, DAY) / HOUR).toInt()
    fun isNight(time: Long): Boolean = hour(time).let { it < DAY_FROM || it >= DAY_TO }

    /** The moment [hours] of the working day after [from]: at night nobody waits for an answer. */
    fun due(from: Long, hours: Double): Long {
        var at = from
        var left = (hours * HOUR).toLong()
        while (true) {
            val midnight = Math.floorDiv(at, DAY) * DAY
            at = maxOf(at, midnight + DAY_FROM * HOUR)
            val today = (midnight + DAY_TO * HOUR - at).coerceAtLeast(0)
            if (left <= today) return at + left
            left -= today
            at = midnight + DAY
        }
    }

    /** When something will happen next without the player. For the alarm only: the player must not see it. */
    fun nextMoment(s: CareerState): Long? {
        if (!s.isRunning) return null
        return listOfNotNull(
            s.nextEventAt.takeIf { s.aiWantedAt == null && canCome(s) }, s.aiWantedAt?.plus(AI_WAIT),
            s.planned.minOfOrNull { it.at }, s.open.minOfOrNull { it.deadline }, (s.time / DAY + 1) * DAY
        ).min()
    }

    private fun canCome(s: CareerState) = s.open.size < MAX_OPEN && !waitsForPromotion(s)

    private fun advance(start: CareerState, passed: Long, hasAi: Boolean): Tick {
        val until = start.time + passed
        var s = start
        val out = mutableListOf<Happening>()
        // Every round handles one moment; the limit only guards against a mistake in the rules.
        repeat(5000) {
            val at = nextMoment(s)
            if (at == null || at > until) { return Tick(if (s.isRunning) s.copy(time = maxOf(s.time, until)) else s, out) }
            val dayBefore = s.time / DAY
            s = s.copy(time = maxOf(s.time, at), lastWall = s.lastWall + (at - s.time).coerceAtLeast(0))
            if (s.time / DAY > dayBefore) s = newDay(s, out)
            if (!s.isRunning) return@repeat
            s.open.filter { it.deadline <= s.time }.forEach { e -> if (s.isRunning) s = expire(s, e, out) }
            s.planned.filter { it.at <= s.time }.forEach { p ->
                s = s.copy(planned = s.planned - p)
                if (s.isRunning) s = arrive(s, p.eventId, p.who, p.cause, out)
            }
            val asked = s.aiWantedAt
            if (s.isRunning && asked != null && asked + AI_WAIT <= s.time) s = pickEvent(s.copy(aiWantedAt = null), out, isInstead = true)
            if (s.isRunning && s.aiWantedAt == null && s.nextEventAt <= s.time && canCome(s)) {
                val (rolled, random) = roll(s)
                // What should have come while the phone was off is not worth asking a model about.
                s = if (hasAi && until - s.time < AI_WAIT && random.nextInt(100) < s.aiShare) rolled.copy(aiWantedAt = s.time) else pickEvent(rolled, out)
            }
        }
        return Tick(s, out)
    }

    /** How hard the company presses now, from 0 to 100, and by what. */
    fun pressure(s: CareerState): Pair<Int, List<Pair<Pressure, Int>>> {
        val devices = s.of(EntityKind.DEVICE)
        val silence = silence(s)
        val parts = listOf(
            Pressure.DOWN to s.entities.count { !it.isUp } * 12,
            Pressure.WORN to devices.count { it[Stat.CONDITION] < 40 } * 8,
            Pressure.OVERLOAD to (devices + s.of(EntityKind.LINK)).count { it[Stat.LOAD] > 80 } * 5,
            Pressure.DEBTS to s.debts.sumOf { 3 + ((s.time - it.since) / DAY).toInt().coerceIn(0, 4) }.coerceAtMost(30),
            Pressure.BOSS to if ((s["boss"]?.get(Stat.TRUST) ?: 50) < 30) 10 else 0,
            Pressure.USERS to if ((s["users"]?.get(Stat.TRUST) ?: 50) < 30) 10 else 0,
            Pressure.TEAM to s.of(EntityKind.STAFF).count { it[Stat.STRESS] > 65 } * 8,
            Pressure.MONEY to if (s.money < 0) 12 else 0,
            Pressure.TIRED to if ((s["me"]?.get(Stat.ENERGY) ?: 50) < 25) 8 else 0,
            Pressure.SILENCE to (silence * 5).coerceAtMost(15)
        ).filter { it.second > 0 }.sortedByDescending { it.second }
        return (10 + 4 * s.chapter + 3 * s.of(EntityKind.CLIENT).size + parts.sumOf { it.second }).coerceAtMost(100) to parts
    }

    /** How many events in a row have gone unanswered. */
    private fun silence(s: CareerState): Int = s.log.asReversed().filter { it.kind == LogEntry.Kind.DECISION || it.kind == LogEntry.Kind.IGNORED }.takeWhile { it.kind == LogEntry.Kind.IGNORED }.size

    /**
     * A random moment for the next incident. The gaps are those of independent accidents, with bursts, and get shorter
     * under pressure. Few things happen at night, and people stop coming to someone who never answers.
     */
    private fun later(s: CareerState, random: Random): Long {
        val pressure = pressure(s).first
        val quiet = silence(s)
        val mean = (200 - 1.3 * pressure) * (1 + 1.5 * quiet)
        val minutes = if (quiet == 0 && random.nextInt(100) < 12) 5 + 20 * random.nextDouble() else {
            // The long tail is cut off without piling up at the limit.
            val longest = 420.0 * (1 + quiet / 2)
            8 - ln(1 - random.nextDouble() * (1 - exp(-longest / mean))) * mean
        }
        val at = s.time + (minutes * 60_000).toLong()
        if (!isNight(at) || random.nextInt(100) < 5 + pressure / 5) return at
        return due(at, 0.05 + 2.3 * random.nextDouble())
    }

    // ---------- events ----------

    private fun roll(s: CareerState): Pair<CareerState, Random> = s.copy(seed = s.seed * 6364136223846793005L + 1442695040888963407L) to Random(s.seed)

    /** The chapter is finished by its own last event, so nothing new comes while it waits. */
    private fun waitsForPromotion(s: CareerState) = s.open.any { it.eventId.startsWith("promo_") } || s.planned.any { it.eventId.startsWith("promo_") }

    private fun pickEvent(state: CareerState, out: MutableList<Happening>, isInstead: Boolean = false, error: String = "", model: String = ""): CareerState {
        val (s0, random) = roll(state)
        var s = s0.copy(nextEventAt = later(s0, random))
        val recent = s.usedEvents.takeLast(10).toSet()
        // At night there is nobody around: only things that break by themselves. The very first event comes at any hour.
        val isNight = isNight(s.time) && s.usedEvents.isNotEmpty()
        val fits = bank.events.filter { e ->
            !e.isChained && s.chapter in e.chapters && e.id !in recent && (!e.isOnce || e.id !in s.usedEvents) && (!isNight || e.from == "monitor") &&
                s.open.none { it.eventId == e.id } && e.needs.all { it.holds(s) } && (e.with == null || s.of(e.with).isNotEmpty())
        }
        if (fits.isEmpty()) return s
        val weights = fits.map { e -> weight(s, e) }
        var point = random.nextDouble() * weights.sum()
        val event = fits.withIndex().firstOrNull { (i, _) -> point -= weights[i]; point <= 0 }?.value ?: fits.last()
        val debt = e(event)?.let { id -> s.debts.firstOrNull { it.id == id } }
        val uid = s.nextId
        s = arrive(s, event.id, null, debt?.cause, out, Incident.Source.BASE)
        return s.copy(incidents = s.incidents.map { if (it.uid == uid) it.copy(isInstead = isInstead, error = error, model = model) else it })
    }

    /** Debt an event grows from. */
    private fun e(event: CareerEvent): String? = event.needs.firstOrNull { it.verb == "debt" && !it.isNegative }?.arg

    private fun weight(s: CareerState, event: CareerEvent): Double {
        val debt = e(event)?.let { id -> s.debts.firstOrNull { it.id == id } }
        // An old debt comes due sooner; repeated small things give way to events not seen yet.
        val age = debt?.let { (s.time - it.since).toDouble() / DAY }
        return (if (age != null) 0.5 + 1.5 * age else 1.0) / (1 + s.usedEvents.count { it == event.id }) * if (event.isOnce) 1.5 else 1.0
    }

    private fun arrive(state: CareerState, id: String, who: String?, cause: Int?, out: MutableList<Happening>, source: Incident.Source = Incident.Source.CHAIN): CareerState {
        val event = find(state, id) ?: return state
        if (state.open.any { it.eventId == id && it.who == who } || !event.needs.all { it.holds(state) }) return state
        val (s, random) = roll(state)
        val person = who?.takeIf { s.has(it) } ?: event.with?.let { k -> s.of(k).takeIf { it.isNotEmpty() }?.random(random)?.id ?: return s }
        val open = OpenEvent(s.nextId, id, s.time, due(s.time, event.hours), person, cause)
        out += Happening(Happening.Kind.ARRIVED, text(s, event.title, person), text(s, event.text, person), open.uid, event.isUrgent)
        var next = s.copy(open = s.open + open, nextId = s.nextId + 1, usedEvents = s.usedEvents + id,
            incidents = (s.incidents + Incident(open.uid, s.lastWall, text(s, event.title, person), source)).takeLast(MAX_INCIDENTS))
        event.onArrival.forEach { e -> runCatching { apply(next, bind(e, person), open.uid) }.onSuccess { next = it.first } }
        return next
    }

    fun text(s: CareerState, raw: String, who: String?): String = if (who == null) raw else raw.replace("{who}", s[who]?.name ?: "…")

    /** Id of the entity the event comes from; null for monitoring and own thoughts. */
    fun sender(s: CareerState, open: OpenEvent): Entity? = find(s, open.eventId)?.from?.let { if (it == "\$who") s[open.who] else s[it] }

    fun event(s: CareerState, open: OpenEvent): CareerEvent? = find(s, open.eventId)

    private fun find(s: CareerState, id: String): CareerEvent? = bank[id] ?: s.custom.firstOrNull { it.id == id }

    enum class Block { MONEY, SKILL }

    /** Why a choice cannot be taken now. */
    fun block(s: CareerState, choice: Choice): Block? = when {
        choice.money > 0 && s.money < choice.money -> Block.MONEY
        choice.needs?.let { (stat, min) -> (s["me"]?.get(stat) ?: 0) < min } == true -> Block.SKILL
        else -> null
    }

    /** Hours above the working day are taken from sleep. */
    fun overtime(s: CareerState, choice: Choice): Int = (choice.hours - (s["me"]?.get(Stat.HOURS) ?: 0)).coerceAtLeast(0)

    /** What a work asks for and which of it holds in [net]. */
    fun check(s: CareerState, work: Work, net: Net): List<Pair<Goal, Boolean>> = NetView.of(s, net).let { v -> work.goals.filter { it.isAbout(v) }.map { it to it.holds(v) } }

    fun work(choice: Choice): Work? = bank.work(choice.work)

    /** A choice with a work: done when every goal holds in [net]; otherwise the attempt costs an hour and some trust. */
    fun attempt(state: CareerState, uid: Int, index: Int, net: Net): Tick {
        val none = Tick(state, emptyList())
        val open = state.open.firstOrNull { it.uid == uid } ?: return none
        val choice = find(state, open.eventId)?.choices?.getOrNull(index)?.takeIf { block(state, it) == null } ?: return none
        val work = work(choice) ?: return none
        val plan = net.within(state)
        if (check(state, work, plan).all { it.second }) return decide(state.copy(net = plan), uid, index, isDone = true).let { it.copy(state = settled(it.state)) }
        val hour = if ((state["me"]?.get(Stat.HOURS) ?: 0) > 0) Effect.Change("me", Stat.HOURS, -1) else Effect.Change("me", Stat.ENERGY, -OVERTIME_ENERGY)
        var s = state.copy(open = state.open.map { if (it.uid == uid) it.copy(tries = it.tries + 1) else it })
        listOf(hour, Effect.Change("users", Stat.TRUST, -FAILED_TRUST)).forEach { s = apply(s, it, uid).first }
        val out = mutableListOf<Happening>()
        return Tick(checkEnd(s, out), out)
    }

    /** Hours for changes the player makes without any event. */
    fun hoursFor(s: CareerState, net: Net): Int = ((s.net.changesTo(net.within(s)).size + 1) / 2)

    /** Planned works: any change of the map, good or bad. Its consequences come later. */
    fun rebuild(state: CareerState, net: Net, title: String): Tick {
        val plan = net.within(state)
        val changes = state.net.changesTo(plan)
        if (changes.isEmpty() || !state.isRunning) return Tick(state, emptyList())
        val hours = hoursFor(state, plan)
        val extra = (hours - (state["me"]?.get(Stat.HOURS) ?: 0)).coerceAtLeast(0)
        val logId = state.nextId
        val view = NetView.of(state, plan)
        val shown = changes.map { view.shown(it) }.toMutableList()
        var s = state.copy(net = plan, nextId = logId + 1)
        listOf(Effect.Change("me", Stat.HOURS, -hours), Effect.Change("me", Stat.ENERGY, -extra * OVERTIME_ENERGY)).forEach { e -> apply(s, e, logId).let { (n, w) -> s = n; shown += w } }
        s = settled(s, shown)
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day, LogEntry.Kind.INFO, title, shown = shown)).takeLast(MAX_LOG))
        val out = mutableListOf<Happening>()
        return Tick(checkEnd(s, out), out)
    }

    /** A map that already meets a work closes the debt the work was for; a loop makes itself known within the hour. */
    private fun settled(state: CareerState, shown: MutableList<Shown> = mutableListOf()): CareerState {
        var s = state
        bank.works.forEach { w ->
            val owed = w.solves.filter { d -> s.debts.any { it.id == d } }
            if (owed.isNotEmpty() && check(s, w, s.net).all { it.second }) owed.forEach { d -> apply(s, Effect.PayDebt(d), 0).let { (n, sh) -> s = n; shown += sh } }
        }
        if (NetView.of(s, s.net).hasLoop() && s.open.none { it.eventId == OWN_LOOP } && s.planned.none { it.eventId == OWN_LOOP }) s = s.copy(planned = s.planned + Planned(OWN_LOOP, s.time + HOUR / 2))
        return s
    }

    fun decide(state: CareerState, uid: Int, index: Int): Tick = decide(state, uid, index, isDone = false)

    private fun decide(state: CareerState, uid: Int, index: Int, isDone: Boolean): Tick {
        val open = state.open.firstOrNull { it.uid == uid } ?: return Tick(state, emptyList())
        val event = find(state, open.eventId) ?: return Tick(state, emptyList())
        val choice = event.choices.getOrNull(index)?.takeIf { block(state, it) == null && (it.work == null || isDone) } ?: return Tick(state, emptyList())
        val out = mutableListOf<Happening>()
        val (s0, random) = roll(state)
        val percent = choice.chance?.let { c -> c.stat?.let { st -> (s0[open.who] ?: sender(s0, open))?.get(st) ?: 50 } ?: c.percent } ?: 100
        val outcome = if (random.nextInt(100) < percent) choice.success else choice.failure ?: choice.success
        val costs = buildList {
            if (choice.money > 0) add(Effect.Change("company", Stat.MONEY, -choice.money))
            if (choice.hours > 0) add(Effect.Change("me", Stat.HOURS, -choice.hours))
            overtime(s0, choice).takeIf { it > 0 }?.let { add(Effect.Change("me", Stat.ENERGY, -it * OVERTIME_ENERGY)) }
        }
        return Tick(close(s0, open, event, choice.text, costs, outcome, LogEntry.Kind.DECISION, out), out)
    }

    private fun expire(s: CareerState, open: OpenEvent, out: MutableList<Happening>): CareerState {
        val event = find(s, open.eventId) ?: return s.copy(open = s.open - open)
        out += Happening(Happening.Kind.EXPIRED, text(s, event.title, open.who), text(s, event.ignored.text, open.who), open.uid)
        return close(s, open, event, "", emptyList(), event.ignored, LogEntry.Kind.IGNORED, out)
    }

    private fun close(
        state: CareerState, open: OpenEvent, event: CareerEvent, choice: String, costs: List<Effect>, outcome: Outcome, kind: LogEntry.Kind, out: MutableList<Happening>
    ): CareerState {
        val logId = state.nextId
        var s = state.copy(open = state.open - open, nextId = logId + 1)
        val title = text(s, event.title, open.who)
        val result = text(s, outcome.text, open.who)
        val shown = mutableListOf<Shown>()
        (costs + outcome.effects).forEach { e ->
            runCatching { apply(s, bind(e, open.who), logId) }.onSuccess { (next, what) -> s = next; shown += what }
        }
        s = s.copy(
            handled = s.handled + if (event.isChained) 0 else 1,
            custom = s.custom.filter { c -> c.id != event.id || s.planned.any { it.eventId == c.id } },
            promises = s.promises.filter { p -> p.eventId != event.id || s.planned.any { it.eventId == p.eventId } },
            log = (s.log + LogEntry(logId, s.time, s.day, kind, title, text(s, choice, open.who), result, shown, open.cause, open.uid)).takeLast(MAX_LOG)
        )
        if (event.id.startsWith("promo_")) s = promoted(s, state.chapter, out)
        else if (!s.isFreePlay && s.handled >= CHAPTER_EVENTS[s.chapter - 1] && !waitsForPromotion(s)) {
            s = s.copy(planned = s.planned + Planned("promo_${s.chapter}", due(s.time, 1.0)))
        }
        return checkEnd(s, out)
    }

    private fun promoted(s: CareerState, before: Int, out: MutableList<Happening>): CareerState {
        if (before >= CareerState.LAST_CHAPTER) {
            out += Happening(Happening.Kind.OVER, "", "")
            return s.copy(status = CareerStatus.WON)
        }
        out += Happening(Happening.Kind.CHAPTER, "", "")
        return s
    }

    // ---------- a model as the director ----------

    /** The incident a model has written for this moment, with what it did in the world meanwhile. */
    fun arrive(state: CareerState, turn: Director.Turn, title: String, model: String = "", seconds: Int = 0, refused: Int = 0): Tick {
        if (state.aiWantedAt == null || !state.isRunning) return Tick(state, emptyList())
        val out = mutableListOf<Happening>()
        val (s0, random) = roll(state)
        val logId = s0.nextId
        var s = s0.copy(aiWantedAt = null, nextId = logId + 1)
        val shown = mutableListOf<Shown>()
        val told = mutableListOf<String>()
        turn.acts.forEach { act ->
            // The game went on while the model was thinking, so each act is checked again.
            if (Director.problem(s, act.effect) != null) return@forEach
            runCatching { apply(s, act.effect, logId) }.onSuccess { (next, what) ->
                s = next; shown += what
                if (act.why.isNotBlank()) told += act.why
                (act.effect as? Effect.Power)?.takeIf { !it.isUp }?.let { p -> s = s.copy(planned = s.planned + Planned(if (s[p.target]?.kind == EntityKind.LINK) "repair_link" else "repair", s.time + 60_000, p.target, logId)) }
            }
        }
        s = settled(s, shown)
        if (shown.isNotEmpty()) s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day, LogEntry.Kind.INFO, title, result = told.joinToString(" "), shown = shown)).takeLast(MAX_LOG))
        val own = turn.event.copy(id = "${Director.PREFIX}${s.nextId}")
        val uid = s.nextId + 1
        s = s.copy(nextId = uid, custom = s.custom + own)
        s = arrive(s, own.id, null, turn.cause?.takeIf { s.entry(it) != null } ?: logId.takeIf { shown.isNotEmpty() }, out, Incident.Source.AI)
        s = s.copy(incidents = s.incidents.map { if (it.uid == uid) it.copy(model = model, seconds = seconds, acts = shown, refused = refused) else it })
        return Tick(s.copy(nextEventAt = later(s, random)), out)
    }

    /** The model did not answer: the base takes over at once. */
    fun aiFailed(state: CareerState, error: String, model: String = ""): Tick {
        if (state.aiWantedAt == null || !state.isRunning) return Tick(state, emptyList())
        val out = mutableListOf<Happening>()
        return Tick(pickEvent(state.copy(aiWantedAt = null), out, isInstead = true, error = error, model = model), out)
    }

    // ---------- talks ----------

    fun canTalk(s: CareerState, who: String): Boolean = s.isRunning && s[who]?.kind in Talk.KINDS && s.talks[who] != s.day

    /** Consequences of a talk by the marks the player agreed with. A promise comes back as an event in a day or two. */
    fun finishTalk(state: CareerState, who: String, talk: Talk, title: String): Tick {
        val person = state[who] ?: return Tick(state, emptyList())
        if (!canTalk(state, who)) return Tick(state, emptyList())
        val logId = state.nextId
        var s = state.copy(nextId = logId + 1, talks = state.talks + (who to state.day))
        val shown = mutableListOf<Shown>()
        fun change(e: Effect) { runCatching { apply(s, e, logId) }.onSuccess { (n, w) -> s = n; shown += w } }
        change(if ((s["me"]?.get(Stat.HOURS) ?: 0) > 0) Effect.Change("me", Stat.HOURS, -1) else Effect.Change("me", Stat.ENERGY, -OVERTIME_ENERGY))
        val marks = talk.marks.distinct()
        change(Effect.Change(who, Stat.TRUST, marks.sumOf { it.trust }.coerceIn(-Talk.MAX_TRUST, Talk.MAX_TRUST)))
        if (person.kind == EntityKind.STAFF) change(Effect.Change(who, Stat.STRESS, marks.sumOf { it.stress }))
        change(Effect.Change("me", Stat.SOFT, marks.count { it.trust > 0 }.coerceAtMost(3)))
        // People open up to those who listen, whatever the model has blurted out.
        if (talk.isSecretTold && (Talk.Mark.LISTENED in marks || Talk.Mark.ASKED in marks)) change(Effect.Reveal(who))
        val promise = talk.promise?.takeIf { Talk.Mark.PROMISED in marks }
        if (promise != null) {
            val base = checkNotNull(bank["promise_due"])
            val id = "promise_${s.nextId}"
            val keep = base.choices.first().copy(hours = promise.first.hours, money = promise.first.money)
            // A delay brings back the same promise, not an empty one.
            val delay = base.choices[1].let { c -> c.copy(success = c.success.copy(effects = c.success.effects.map { if (it is Effect.Schedule) it.copy(event = id) else it })) }
            val event = base.copy(id = id, text = base.text.replace("{promise}", promise.second), choices = listOf(keep, delay))
            val due = due(s.time + DAY, 2.0)
            s = s.copy(nextId = s.nextId + 1, custom = s.custom + event, planned = s.planned + Planned(id, due, who, logId), promises = s.promises + Promise(who, promise.second, id, due))
        }
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day, LogEntry.Kind.INFO, title, shown = shown)).takeLast(MAX_LOG))
        val out = mutableListOf<Happening>()
        return Tick(checkEnd(s, out), out)
    }

    // ---------- effects ----------

    private fun bind(e: Effect, who: String?): Effect {
        fun id(t: String) = if (t == "\$who") who ?: t else t
        return when (e) {
            is Effect.Change -> e.copy(target = id(e.target))
            is Effect.SetTo -> e.copy(target = id(e.target))
            is Effect.Power -> e.copy(target = id(e.target))
            is Effect.Remove -> e.copy(target = id(e.target))
            is Effect.Reveal -> e.copy(target = id(e.target))
            else -> e
        }
    }

    /**
     * The only door through which the world changes. Checks that the target exists, the number belongs to it and the
     * step is within its limit. [cause] is the log entry the change comes from.
     */
    fun apply(s: CareerState, effect: Effect, cause: Int): Pair<CareerState, List<Shown>> {
        fun target(id: String) = s[id] ?: throw Refused("no entity $id")
        fun put(e: Entity) = s.copy(entities = s.entities.map { if (it.id == e.id) e else it })
        return when (effect) {
            is Effect.Change -> {
                val e = target(effect.target)
                if (e.kind !in effect.stat.kinds) throw Refused("${e.id} has no ${effect.stat.key}")
                val next = e.with(effect.stat, e[effect.stat] + effect.delta.coerceIn(-effect.stat.maxStep, effect.stat.maxStep))
                put(next) to listOf(Shown(e.name, effect.stat, next[effect.stat] - e[effect.stat])).filter { it.delta != 0 }
            }
            is Effect.SetTo -> {
                val e = target(effect.target)
                if (e.kind !in effect.stat.kinds) throw Refused("${e.id} has no ${effect.stat.key}")
                val next = e.with(effect.stat, effect.value)
                put(next) to listOf(Shown(e.name, effect.stat, next[effect.stat] - e[effect.stat])).filter { it.delta != 0 }
            }
            is Effect.Power -> {
                val e = target(effect.target)
                if (e.kind != EntityKind.DEVICE && e.kind != EntityKind.LINK) throw Refused("${e.id} cannot be switched")
                put(e.copy(isUp = effect.isUp)) to if (e.isUp == effect.isUp) emptyList() else listOf(Shown(e.name, null, 0, if (effect.isUp) Shown.Note.UP else Shown.Note.DOWN))
            }
            is Effect.Add -> {
                val e = bank.entity(effect.entity) ?: throw Refused("unknown entity ${effect.entity}")
                if (s.has(e.id)) throw Refused("${e.id} is already here")
                Net.joined(s.copy(entities = s.entities + e), e.id) to listOf(Shown(e.name, null, 0, Shown.Note.JOINED))
            }
            is Effect.Remove -> {
                val e = target(effect.target)
                if (e.kind in setOf(EntityKind.COMPANY, EntityKind.PLAYER, EntityKind.BOSS, EntityKind.USERS)) throw Refused("${e.id} cannot leave")
                s.copy(entities = s.entities - e).let { it.copy(net = it.net.within(it)) } to listOf(Shown(e.name, null, 0, Shown.Note.LEFT))
            }
            is Effect.Reveal -> {
                val e = target(effect.target)
                if (e.secret.isBlank() || e.isSecretKnown) s to emptyList()
                else put(e.copy(isSecretKnown = true)) to listOf(Shown(e.name, null, 0, Shown.Note.SECRET))
            }
            is Effect.AddDebt -> {
                val name = bank.debts[effect.id] ?: throw Refused("unknown debt ${effect.id}")
                if (s.debts.any { it.id == effect.id }) s to emptyList()
                else s.copy(debts = s.debts + Debt(effect.id, s.time, cause)) to listOf(Shown(name, null, 0, Shown.Note.DEBT))
            }
            is Effect.PayDebt -> {
                if (s.debts.none { it.id == effect.id }) s to emptyList()
                else s.copy(debts = s.debts.filter { it.id != effect.id }) to listOf(Shown(bank.debts[effect.id].orEmpty(), null, 0, Shown.Note.DEBT_PAID))
            }
            is Effect.AddFact -> s.copy(facts = s.facts + effect.id) to emptyList()
            is Effect.Schedule -> {
                if (find(s, effect.event) == null) throw Refused("unknown event ${effect.event}")
                // A promise belongs to a person, and so does its delay.
                val who = s.promises.firstOrNull { it.eventId == effect.event }?.who
                s.copy(planned = s.planned + Planned(effect.event, due(s.time, effect.hours.coerceIn(1, 72).toDouble()), who, cause)) to emptyList()
            }
            is Effect.Rewire -> {
                val next = s.net.with(effect.change, s).within(s)
                val view = NetView.of(s, next)
                s.copy(net = next) to s.net.changesTo(next).map { view.shown(it) }
            }
            Effect.BreakLoops -> {
                val next = NetView.of(s, s.net).withoutLoops()
                val view = NetView.of(s, next)
                s.copy(net = next) to s.net.changesTo(next).map { view.shown(it) }
            }
            Effect.Promote -> s.copy(chapter = (s.chapter + 1).coerceAtMost(CareerState.LAST_CHAPTER), handled = 0) to emptyList()
        }
    }

    // ---------- day ----------

    private fun newDay(state: CareerState, out: MutableList<Happening>): CareerState {
        val logId = state.nextId
        var s = state.copy(nextId = logId + 1)
        val shown = mutableListOf<Shown>()
        fun change(id: String, stat: Stat, delta: Int) {
            if (delta != 0) runCatching { apply(s, Effect.Change(id, stat, delta), logId) }.onSuccess { (n, w) -> s = n; shown += w }
        }
        change("company", Stat.MONEY, s["company"]?.get(Stat.INCOME) ?: 0)
        s = s.copy(entities = s.entities.map { if (it.kind == EntityKind.PLAYER) it.with(Stat.HOURS, 8) else it })
        change("me", Stat.ENERGY, 16)
        // People get used to good work: yesterday's success is not worth as much today.
        change("users", Stat.TRUST, if (s["users"]!![Stat.TRUST] > 30) -5 else -2)
        change("boss", Stat.TRUST, if (s["boss"]!![Stat.TRUST] > 30) -5 else -2)
        s.of(EntityKind.DEVICE).forEach { change(it.id, Stat.CONDITION, if (it[Stat.LOAD] > 80) -4 else -2) }
        s.entities.filter { !it.isUp }.forEach { _ -> change("users", Stat.TRUST, -6) }
        // People without a network do not wait silently.
        NetView.of(s, s.net).cutOff().forEach { place -> if (place == "pharmacy" && s.has("client1")) change("client1", Stat.TRUST, -8) else change("users", Stat.TRUST, -5) }
        s = settled(s, shown)
        s.of(EntityKind.STAFF).forEach { p ->
            change(p.id, Stat.STRESS, -4)
            if (p[Stat.STRESS] > 80) change(p.id, Stat.TRUST, -5)
        }
        if (s.money < 0) change("boss", Stat.TRUST, -8)
        val worn = s.of(EntityKind.DEVICE).filter { it[Stat.CONDITION] < 25 }.minByOrNull { it[Stat.CONDITION] }
        if (worn != null) s = s.copy(planned = s.planned + Planned("device_worn", due(s.time, 2.0), worn.id))
        val leaving = s.of(EntityKind.STAFF).firstOrNull { it[Stat.TRUST] < 20 || it[Stat.STRESS] >= 90 }
        if (leaving != null && s.open.none { it.eventId == "staff_quits" }) s = s.copy(planned = s.planned + Planned("staff_quits", due(s.time, 1.0), leaving.id))
        val decided = s.log.count { it.day == s.day - 1 && it.kind == LogEntry.Kind.DECISION }
        val ignored = s.log.count { it.day == s.day - 1 && it.kind == LogEntry.Kind.IGNORED }
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day - 1, LogEntry.Kind.DAY, "", "$decided", "$ignored", shown.filter { it.stat != Stat.CONDITION })).takeLast(MAX_LOG))
        out += Happening(Happening.Kind.DAY, "", "")
        return checkEnd(s, out)
    }

    private fun checkEnd(s: CareerState, out: MutableList<Happening>): CareerState {
        if (s.status != CareerStatus.PLAYING || s.isFreePlay) return s
        val hadStaff = s.chapter >= 3 && s.log.any { l -> l.shown.any { it.note == Shown.Note.LEFT } }
        val status = when {
            (s["boss"]?.get(Stat.TRUST) ?: 1) <= 0 -> CareerStatus.FIRED
            (s["users"]?.get(Stat.TRUST) ?: 1) <= 0 -> CareerStatus.REVOLT
            s.money < -MAX_LOSS[s.chapter - 1] -> CareerStatus.BANKRUPT
            (s["me"]?.get(Stat.ENERGY) ?: 1) <= 0 -> CareerStatus.BURNOUT
            hadStaff && s.of(EntityKind.STAFF).isEmpty() -> CareerStatus.ALONE
            else -> return s
        }
        out += Happening(Happening.Kind.OVER, "", "")
        return s.copy(status = status, open = emptyList(), planned = emptyList())
    }

    /** After the good end: the same company, no chapters and no defeat. */
    fun freePlay(s: CareerState): CareerState =
        if (s.status == CareerStatus.WON) s.copy(isFreePlay = true, nextEventAt = s.time) else s

    /** Decisions that cost the most: "what led to this". */
    fun turningPoints(s: CareerState, count: Int = 3): List<LogEntry> = s.log
        .filter { it.kind == LogEntry.Kind.DECISION || it.kind == LogEntry.Kind.IGNORED }
        .map { l -> l to l.shown.sumOf { sh -> if (sh.stat == Stat.TRUST || sh.stat == Stat.ENERGY) sh.delta else 0 } }
        .filter { it.second < 0 }.sortedBy { it.second }.take(count).map { it.first }

    companion object {
        /** Hours when people work and wait for answers. */
        const val DAY_FROM = 8
        const val DAY_TO = 21
        const val MAX_OPEN = 5
        /** A model that is silent for so long is not waited for. */
        const val AI_WAIT = 10 * 60_000L
        private const val MAX_INCIDENTS = 150
        const val OVERTIME_ENERGY = 3
        const val FAILED_TRUST = 2
        private const val OWN_LOOP = "own_loop"
        private const val MAX_LOG = 400
        val CHAPTER_EVENTS = listOf(8, 11, 13, 16)
        val MAX_LOSS = listOf(40, 80, 150, 300)
    }
}
