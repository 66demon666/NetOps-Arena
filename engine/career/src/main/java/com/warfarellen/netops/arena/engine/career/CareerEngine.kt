package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.engine.career.CareerState.Companion.DAY
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.HOUR
import com.warfarellen.netops.arena.model.AppText
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

/** Something the player should hear about, also as a notification. */
data class Happening(val kind: Kind, val title: String, val text: String, val uid: Int? = null, val isUrgent: Boolean = false) {
    enum class Kind { ARRIVED, EXPIRED, DAY, CHAPTER, OVER, DELIVERED, OFFER, JOB_LOST, JOB_DONE, CANDIDATE }
}

data class Tick(val state: CareerState, val happenings: List<Happening>)

/** Why an effect was refused; a model gets it back as the answer. */
class Refused(message: String) : Exception(message)

/** Rules of the career game. Pure: the same state, clock and choices always give the same game. */
class CareerEngine(bank: EventBank? = null) {
    /** Read at the first move, not when the screen creates the game: the events are a large file. */
    private val bank: EventBank by lazy { bank ?: EventBank.builtIn }

    /** One person, some savings and a town that knows nothing about them. */
    fun start(seed: Long, wall: Long, zone: Long = 0, aiShare: Int = 0, from: Start = Start.TECH): CareerState {
        val own = listOf("company", "me", "city").map { bank.entity(it)!! }.map { e ->
            when (e.id) {
                "company" -> e.with(Stat.MONEY, from.money)
                "me" -> e.with(Stat.TECH, from.tech).with(Stat.SOFT, from.soft).with(Stat.ENERGY, from.energy)
                else -> e
            }
        }
        val time = Math.floorMod(wall + zone, DAY)
        return CareerState(seed = seed, time = time, lastWall = wall, aiShare = aiShare, chapter = 0, entities = own, nextEventAt = time)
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
            s.planned.minOfOrNull { it.at }, s.orders.minOfOrNull { it.at }, s.jobs.minOfOrNull { it.until }, s.candidates.minOfOrNull { it.until }, s.open.minOfOrNull { it.deadline }, (s.time / DAY + 1) * DAY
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
            s.jobs.filter { it.until <= s.time }.forEach { j -> if (s.isRunning) s = if (j.worker == null) overdue(s, j, out) else delegated(s, j, out) }
            s = s.copy(candidates = s.candidates.filter { it.until > s.time })
            s.orders.filter { it.at <= s.time }.forEach { o -> if (s.isRunning) s = delivered(s, o, out) }
            s.planned.filter { it.at <= s.time }.forEach { p ->
                s = s.copy(planned = s.planned - p)
                if (today(s) >= DAY_LIMIT && p.eventId !in AT_ONCE && find(s, p.eventId)?.isUrgent != true) {
                    val (rolled, random) = roll(s)
                    s = rolled.copy(planned = rolled.planned + p.copy(at = tomorrow(rolled, random)))
                    return@forEach
                }
                if (s.isRunning) s = arrive(s, p.eventId, p.who, p.cause, out)
            }
            val asked = s.aiWantedAt
            if (s.isRunning && asked != null && asked + AI_WAIT <= s.time) s = pickEvent(s.copy(aiWantedAt = null), out, isInstead = true)
            if (s.isRunning && s.aiWantedAt == null && s.nextEventAt <= s.time && canCome(s)) {
                val (rolled, random) = roll(s)
                // What should have come while the phone was off is not worth asking a model about.
                s = if (hasAi && (s.hasContract || !isNight(s.time)) && until - s.time < AI_WAIT && random.nextInt(100) < s.aiShare) rolled.copy(aiWantedAt = s.time) else pickEvent(rolled, out)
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
            Pressure.TROUBLE to s.faults.size * 8,
            Pressure.INFECTED to (s.infected.size * 6).coerceAtMost(24),
            Pressure.WORN to devices.count { it[Stat.CONDITION] < 40 } * 8,
            Pressure.OVERLOAD to ((devices + s.of(EntityKind.LINK)).count { it[Stat.LOAD] > 80 } + Lab(s).flows.values.count { it.isFull }) * 5,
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
        if (today(s) >= DAY_EVENTS) return tomorrow(s, random)
        val mean = (330 - 1.8 * pressure) * (1 + 2.5 * quiet)
        val minutes = if (quiet == 0 && random.nextInt(100) < 8) 5 + 20 * random.nextDouble() else {
            // The long tail is cut off without piling up at the limit.
            val longest = 600.0 * (1 + quiet / 2)
            8 - ln(1 - random.nextDouble() * (1 - exp(-longest / mean))) * mean
        }
        val at = s.time + (minutes * 60_000).toLong()
        if (!isNight(at) || random.nextInt(100) < 5 + pressure / 5) return at
        return due(at, 0.05 + 2.3 * random.nextDouble())
    }

    /** Events that have come since midnight. */
    fun today(s: CareerState): Int = (s.lastWall - Math.floorMod(s.time, DAY)).let { midnight -> s.incidents.count { it.wall >= midnight } }
    private fun tomorrow(s: CareerState, random: Random): Long = due((s.time / DAY + 1) * DAY, 0.2 + 9 * random.nextDouble())

    // ---------- events ----------

    internal fun roll(s: CareerState): Pair<CareerState, Random> = s.copy(seed = s.seed * 6364136223846793005L + 1442695040888963407L) to Random(s.seed)

    /** The chapter is finished by its own last event, so nothing new comes while it waits. */
    private fun waitsForPromotion(s: CareerState) = s.open.any { it.eventId.startsWith("promo_") } || s.planned.any { it.eventId.startsWith("promo_") }

    private fun pickEvent(state: CareerState, out: MutableList<Happening>, isInstead: Boolean = false, error: String = "", model: String = ""): CareerState {
        val (s0, random) = roll(state)
        var s = s0.copy(nextEventAt = later(s0, random))
        // Work comes by itself too: more often to those who are spoken well of.
        if (!isNight(s.time) && !isInstead && s.usedEvents.isNotEmpty() && s.jobs.count { !it.isTaken } < MAX_OFFERS && random.nextInt(100) < ((if (s.hasContract) 8 else 25) + reputation(s) / 4 + if (Firm(s).works("my_phone")) 20 else 0) * free(s) / 100) return offered(s, null, out, random)
        // The same story must not come back while it is remembered. Breakdowns are all different, and a debt has the right to remind of itself.
        val recent = s.usedEvents.takeLast(10).toSet()
        val remembered = s.usedEvents.takeLast(REMEMBERED).toSet()
        // At night there is nobody around: only things that break by themselves. The very first event comes at any hour.
        val isNight = isNight(s.time) && s.usedEvents.isNotEmpty()
        val all = bank.events.filter { e ->
            !e.isChained && (e.isLife || s.hasContract) && s.chapter in e.chapters && e.id !in recent && (!e.isOnce || e.id !in s.usedEvents) && (!isNight || e.from == "monitor") &&
                s.open.none { it.eventId == e.id } && e.needs.all { it.holds(s) } && (e.with == null || subjects(s, e).isNotEmpty()) && canCome(s, e)
        }
        val fits = all.filter { x -> x.id !in remembered || e(x) != null || x.onArrival.any { it is Effect.Break } }.ifEmpty { all }
        if (fits.isEmpty()) return s
        val weights = fits.map { e -> weight(s, e) }
        var point = random.nextDouble() * weights.sum()
        val event = fits.withIndex().firstOrNull { (i, _) -> point -= weights[i]; point <= 0 }?.value ?: fits.last()
        val debt = e(event)?.let { id -> s.debts.firstOrNull { it.id == id } }
        val uid = s.nextId
        s = arrive(s, event.id, null, debt?.cause, out, Incident.Source.BASE)
        return s.copy(incidents = s.incidents.map { if (it.uid == uid) it.copy(isInstead = isInstead, error = error, model = model) else it })
    }

    // ---------- jobs ----------

    fun reputation(s: CareerState): Int = s["city"]?.get(Stat.TRUST) ?: 0

    /** Puts an offer on the board: the one a model has told, the one asked for, or one the player has seen least. */
    private fun offered(state: CareerState, draft: Job.Draft?, out: MutableList<Happening>, random: Random, plan: JobPlan? = null, isPromised: Boolean = false): CareerState {
        val here = state.jobs.map { it.plan }
        fun seen(p: JobPlan) = state.facts.count { it.startsWith("job:${p.id}:") }
        val p = draft?.plan ?: plan ?: JobPlan.all.filter { it.level <= jobLevel(state) && it.id !in here }.let { all -> all.filter { p -> seen(p) == all.minOf(::seen) } }.ifEmpty { return state }.random(random)
        if (p.id in here || !isPromised && state.jobs.count { !it.isTaken } >= MAX_OFFERS) return state
        val pay = draft?.pay ?: (p.pay * (85 + random.nextInt(31)) / 100)
        val id = state.nextId
        val job = Job(id, p.id, draft?.client ?: p.client, draft?.title ?: p.title, draft?.text ?: p.text, pay, due(state.time, OFFER_HOURS + random.nextInt(8) + if (Firm(state).works("my_phone")) 6 else 0), seed = random.nextLong())
        out += Happening(Happening.Kind.OFFER, job.title, job.text, id)
        return state.copy(nextId = id + 1, jobs = state.jobs + job, facts = state.facts + "job:${p.id}:$id")
    }

    /** An hour of ads, calls and messages. Known and sociable people find more. */
    fun searchChance(s: CareerState): Int = ((25 + reputation(s) / 3 + (s["me"]?.get(Stat.SOFT) ?: 0) / 4) * free(s) / 100).coerceIn(5, 75)

    /** Every job done leaves less work in town. It grows back in time, and sellers look for it farther away. */
    fun saturation(s: CareerState): Int = s["city"]?.get(Stat.SATURATION) ?: 0
    private fun free(s: CareerState): Int = 100 - saturation(s)
    fun canSearch(s: CareerState): Boolean = s.isRunning && s.jobs.count { !it.isTaken } < MAX_OFFERS && hasHours(s, 1)

    fun search(state: CareerState): Tick {
        if (!canSearch(state)) return Tick(state, emptyList())
        val (rolled, random) = roll(state)
        val s = apply(rolled, hourOfWork(rolled), 0).first
        val found = if (random.nextInt(100) < searchChance(state)) offered(s, null, mutableListOf(), random) else s
        return mutableListOf<Happening>().let { out -> Tick(checkEnd(found, out), out) }
    }

    fun canTake(s: CareerState, job: Job): Boolean = s.isRunning && !job.isTaken && s.jobs.count { it.isTaken && it.worker == null } < MAX_TAKEN

    /** From now on there is a term, and the client counts on the player. */
    fun take(state: CareerState, id: Int): Tick {
        val job = state.jobs.firstOrNull { it.id == id }?.takeIf { canTake(state, it) } ?: return Tick(state, emptyList())
        return Tick(state.copy(jobs = state.jobs.map { if (it.id == id) it.copy(isTaken = true, until = due(state.time, JOB_HOURS[job.of.level - 1])) else it }), emptyList())
    }

    /** Giving a job up in time is better than letting the client wait for nothing. */
    fun giveUp(state: CareerState, id: Int, title: String): Tick {
        val job = state.jobs.firstOrNull { it.id == id } ?: return Tick(state, emptyList())
        if (!job.isTaken) return Tick(state.copy(jobs = state.jobs - job), emptyList())
        return step(state, title, 0) { s, log -> apply(s.copy(jobs = s.jobs.filter { it.id != id }), Effect.Change("city", Stat.TRUST, -3), log) }
    }

    /** The visit takes its hours at once, so they have to be there. */
    fun canWorkOn(s: CareerState, job: Job): Boolean = s.isRunning && hasHours(s, Growth.hours(s, job.of))

    /** The network of a client is ready, as the player thinks. Paid when every goal holds, otherwise the client pays less next time. */
    fun finish(state: CareerState, id: Int, net: Net): Tick {
        val job = state.jobs.firstOrNull { it.id == id && it.isTaken && it.worker == null && it.of.kind == JobPlan.Kind.MAP } ?: return Tick(state, emptyList())
        if (!canWorkOn(state, job)) return Tick(state, emptyList())
        if (checkJob(state, job, net).all { it.second }) {
            val seen = Growth.triesSeen(state, job)
            return paid(state, job, job.payAfter(seen), 2 + job.of.level - seen.coerceAtMost(2), if (seen == 0) 5 else if (seen == 1) 4 else 3)
        }
        val out = mutableListOf<Happening>()
        val s = apply(state.copy(jobs = state.jobs.map { if (it.id == id) it.copy(tries = it.tries + 1) else it }), if (job.tries == 0 && Firm(state).works("my_lab")) Effect.Change("me", Stat.HOURS, 0) else hourOfWork(state), 0).first
        return Tick(checkEnd(s, out), out)
    }

    fun checkJob(s: CareerState, job: Job, net: Net): List<Pair<Goal, Boolean>> = s.at(job).let { w -> NetView.of(w, net.within(w)) }.let { v -> job.of.goals.map { it to it.holds(v) } }

    /** One question of an advice. The client hears an answer only once. */
    fun answer(state: CareerState, id: Int, isRight: Boolean): Tick {
        val job = state.jobs.firstOrNull { it.id == id && it.isTaken && it.of.kind == JobPlan.Kind.HELP && it.asked < it.of.questions } ?: return Tick(state, emptyList())
        // A talk that has begun is finished; only the bill can wait for the next day.
        if (!state.isRunning || job.asked == 0 && !canWorkOn(state, job)) return Tick(state, emptyList())
        val next = job.copy(asked = job.asked + 1, right = job.right + if (isRight) 1 else 0)
        return Tick(state.copy(jobs = state.jobs.map { if (it.id == id) next else it }), emptyList())
    }

    /** All questions are answered: the client pays for what was right. */
    fun settle(state: CareerState, id: Int): Tick {
        val job = state.jobs.firstOrNull { it.id == id && it.isTaken && it.of.kind == JobPlan.Kind.HELP && it.asked >= it.of.questions } ?: return Tick(state, emptyList())
        if (!canWorkOn(state, job)) return Tick(state, emptyList())
        val all = job.of.questions
        return paid(state, job, job.pay * job.right / all, if (job.right == all) 2 + job.of.level else if (job.right * 2 >= all) 1 else -5, if (job.right == all) 5 else if (job.right * 2 >= all) 3 else 1)
    }

    /** Closes the job. The title of the entry is the job itself. */
    private fun paid(state: CareerState, job: Job, money: Int, trust: Int, stars: Int): Tick {
        val isGood = trust > 0
        val tick = step(state, job.title, Growth.hours(state, job.of), kind = LogEntry.Kind.JOB, choice = job.client) { s0, log ->
            var s = s0.copy(jobs = s0.jobs.filter { it.id != job.id }, jobsDone = s0.jobsDone + if (isGood) 1 else 0)
            val shown = mutableListOf<Shown>()
            reviewed(s, job.client to job.title, stars).let { (n, w) -> s = n; shown += w }
            // Advice is work with a person as much as with a network.
            val teaches = if (job.of.kind == JobPlan.Kind.MAP) listOf(Stat.TECH to 1 + job.of.level) else listOf(Stat.TECH to job.of.level, Stat.SOFT to 1 + job.of.level)
            val wear = Gear.neededFor(job.of).filter { Growth.works(s, it.id) }.map { Effect.Change(it.id, Stat.CONDITION, -GEAR_WEAR) }
            (listOf(Effect.Change("company", Stat.MONEY, Growth.pay(s, job.of, money)), Effect.Change("city", Stat.TRUST, trust), Effect.Change("city", Stat.SATURATION, JOB_SATURATION)) + wear +
                if (isGood) teaches.map { (stat, n) -> Effect.Change("me", stat, n) } + Effect.Practise(Field.of(job.of), Growth.points(s, job.of)) else emptyList())
                .forEach { e -> apply(s, e, log).let { (n, w) -> s = n; shown += w } }
            (if (isGood) s.copy(facts = s.facts + "done:${job.of.id}") else s) to shown
        }
        return tick.copy(state = noticed(tick.state))
    }

    /** The ceiling of the name moves first, so a good review is worth something at once. */
    private fun reviewed(s: CareerState, about: Pair<String, String>, stars: Int): Pair<CareerState, List<Shown>> {
        val by = if (stars >= Review.GOOD) 1 else if (stars <= Review.BAD) -1 else 0
        return s.copy(reviews = (s.reviews + Review(about.first, about.second, stars, s.day)).takeLast(MAX_REVIEWS), fame = (s.fame + by).coerceAtLeast(0)) to
            if (by == 0) emptyList() else listOf(Shown(about.first, null, 0, if (by > 0) Shown.Note.PRAISED else Shown.Note.SCOLDED))
    }

    /** A fitter comes back from a client. Every job teaches them something. */
    private fun delegated(state: CareerState, job: Job, out: MutableList<Happening>): CareerState {
        val worker = state[job.worker] ?: return state.copy(jobs = state.jobs.map { if (it.id == job.id) it.copy(worker = null, until = due(state.time, JOB_HOURS[job.of.level - 1])) else it })
        val (rolled, random) = roll(state)
        val isGood = random.nextInt(100) < workerChance(state, worker, job.of)
        val logId = rolled.nextId
        var s = rolled.copy(nextId = logId + 1, jobs = rolled.jobs.filter { it.id != job.id }, jobsDone = rolled.jobsDone + if (isGood) 1 else 0)
        val shown = mutableListOf<Shown>()
        reviewed(s, job.client to job.title, if (isGood) 4 + random.nextInt(2) else 2).let { (n, w) -> s = n; shown += w }
        // Easy work teaches nothing to those who are good already.
        val isHard = job.of.level * 25 + 10 >= worker[Stat.SKILL]
        listOf(
            Effect.Change("company", Stat.MONEY, if (isGood) (job.pay * WORKER_SHARE / 100).coerceAtLeast(1) else 0), Effect.Change("city", Stat.TRUST, if (isGood) 1 + job.of.level else -4), Effect.Change("city", Stat.SATURATION, JOB_SATURATION),
            Effect.Change(worker.id, Stat.SKILL, if (isHard) 1 else 0), Effect.Change(worker.id, Stat.STRESS, if (isGood) 5 else 10)
        ).forEach { e -> apply(s, e, logId).let { (n, w) -> s = n; shown += w } }
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day, LogEntry.Kind.JOB, job.title, "${worker.name} · ${job.client}", shown = shown)).takeLast(MAX_LOG))
        out += Happening(Happening.Kind.JOB_DONE, job.title, worker.name, job.id)
        return noticed(s)
    }

    /** Good work is heard of: the first company comes with a permanent contract. */
    private fun noticed(s: CareerState): CareerState =
        if (s.hasContract || s.jobsDone < CONTRACT_JOBS || reputation(s) < CONTRACT_TRUST || s.open.any { it.eventId.startsWith(CONTRACT_EVENT) } || s.planned.any { it.eventId.startsWith(CONTRACT_EVENT) }) s
        else s.copy(planned = s.planned + Planned(CONTRACT_EVENT, due(s.time, 2.0)))

    /** An offer just goes to somebody else; a taken job that is not done is remembered. */
    private fun overdue(state: CareerState, job: Job, out: MutableList<Happening>): CareerState {
        val s = state.copy(jobs = state.jobs - job)
        if (!job.isTaken) return s
        out += Happening(Happening.Kind.JOB_LOST, job.title, job.client, job.id)
        val (told, words) = reviewed(s.copy(nextId = s.nextId + 1), job.client to job.title, 1)
        val (next, lost) = apply(told, Effect.Change("city", Stat.TRUST, -8), s.nextId)
        val shown = words + lost
        return next.copy(log = (next.log + LogEntry(s.nextId, s.time, s.day, LogEntry.Kind.JOB, job.title, shown = shown)).takeLast(MAX_LOG))
    }

    /** Debt an event grows from. */
    private fun e(event: CareerEvent): String? = event.needs.firstOrNull { it.verb == "debt" && !it.isNegative }?.arg

    private fun weight(s: CareerState, event: CareerEvent): Double {
        val push = if (event.likelier.any { it.holds(s) }) 5.0 else 1.0
        // The breakdowns are all different, so the event about them does not grow old.
        if (event.onArrival.any { it is Effect.Break }) return push * 1.6 * if (s.usedEvents.lastOrNull { it.startsWith("net_fault") } == event.id) 0.7 else 1.0
        val debt = e(event)?.let { id -> s.debts.firstOrNull { it.id == id } }
        // An old debt comes due sooner; repeated small things give way to events not seen yet.
        val age = debt?.let { (s.time - it.since).toDouble() / DAY }
        return push * (if (age != null) 0.5 + 1.5 * age else if (event.with == EntityKind.DEVICE || event.with == EntityKind.LINK || event.with == EntityKind.OWN) s.of(event.with).sumOf { wear(it) } / 60 else 1.0) / (1 + s.usedEvents.count { it == event.id }).let { it * it } * if (event.isOnce) 1.5 else 1.0
    }

    private fun arrive(state: CareerState, id: String, who: String?, cause: Int?, out: MutableList<Happening>, source: Incident.Source = Incident.Source.CHAIN): CareerState {
        val event = find(state, id) ?: return state
        if (state.open.any { it.eventId == id && it.who == who } || !event.needs.all { it.holds(state) }) return state
        val (s, random) = roll(state)
        val person = who?.takeIf { s.has(it) } ?: event.with?.let { k -> victim(subjects(s, event), k, random) ?: return s }
        val open = OpenEvent(s.nextId, id, s.time, due(s.time, event.hours * if (Firm(s).works("my_monitor") && (event.from == "monitor" || event.onArrival.any { it is Effect.Break })) 1.5 else 1.0), person, cause, cast = cast(s, event))
        var next = s.copy(open = s.open + open, nextId = s.nextId + 1, usedEvents = s.usedEvents + id,
            incidents = (s.incidents + Incident(open.uid, s.lastWall, text(s, event.title, person), source)).takeLast(MAX_INCIDENTS))
        event.onArrival.forEach { e -> runCatching { apply(next, bind(e, person), open.uid) }.onSuccess { next = it.first } }
        // Everything that could break is broken already or there is nobody to notice it.
        if (event.onArrival.any { it is Effect.Break } && next.faults.none { it.ticket == open.uid }) return state
        next = next.copy(incidents = next.incidents.map { if (it.uid == open.uid) it.copy(title = text(next, event.title, person, open.uid)) else it })
        out += Happening(Happening.Kind.ARRIVED, text(next, event.title, person, open.uid), text(next, event.text, person, open.uid), open.uid, event.isUrgent)
        return next
    }

    /** The more worn and loaded a thing is, the likelier it is the one to break. */
    private fun wear(e: Entity): Double {
        val state = if (e.kind == EntityKind.LINK) e[Stat.QUALITY] else e[Stat.CONDITION]
        return if (!e.isUp) 0.0 else 5.0 + (80 - state).coerceAtLeast(0) + (e[Stat.LOAD] - 60).coerceAtLeast(0)
    }

    /** Those [event] can be about: a person who falls asleep at the desk is a tired one, and a cable is cut by a fitter. */
    private fun subjects(s: CareerState, event: CareerEvent): List<Entity> {
        val depts = event.needs.filter { it.verb == "dept" && !it.isNegative }.mapNotNull { Dept.of(it.arg) }
        return s.of(event.with ?: return emptyList()).filter { e -> event.needs.all { it.fits(s, e) } && (e.kind != EntityKind.STAFF || depts.isEmpty() || s.roles[e.id] in depts) }
    }

    /** An event that brings a person has nothing to bring when everybody has come already. */
    private fun canCome(s: CareerState, event: CareerEvent): Boolean = event.choices.none { c -> c.success.effects.any { it is Effect.Candidate } } ||
        s.candidates.size < MAX_CANDIDATES && Firm.people.any { p -> !s.has(p.id) && "hired:${p.id}" !in s.facts && s.candidates.none { it.id == p.id } }

    /** The words for this time. Every next time takes the next row, so the same story never comes twice in a row in the same words. */
    private fun cast(s: CareerState, event: CareerEvent): Map<String, String> {
        val times = s.usedEvents.count { it == event.id }
        val start = Math.floorDiv(s.lastWall - s.time, DAY) + event.id.hashCode()
        val words = event.cast.fold(emptyMap<String, String>()) { all, rows -> all + rows[Math.floorMod(start + times, rows.size.toLong()).toInt()] }
        // A client is one of those the player has really worked for.
        val clients = s.reviews.map { it.client }.filter { it.isNotBlank() }.distinct().takeLast(8)
        return if (clients.isEmpty()) words else words + (CLIENT to clients[Math.floorMod(start + times, clients.size.toLong()).toInt()])
    }

    /** The more tired a person is, the likelier the trouble is about them. */
    private fun victim(all: List<Entity>, kind: EntityKind, random: Random): String? {
        if (kind != EntityKind.DEVICE && kind != EntityKind.LINK && kind != EntityKind.OWN) return worst(all, random) { e -> if (kind == EntityKind.STAFF) 10.0 + e[Stat.STRESS] + (60 - e[Stat.TRUST]).coerceAtLeast(0) else 1.0 }
        return worst(all.filter { it.isUp }, random, ::wear)
    }

    /** A random one, where the weight makes trouble likelier. */
    private fun worst(all: List<Entity>, random: Random, weight: (Entity) -> Double): String? {
        var point = random.nextDouble() * all.sumOf(weight)
        return (all.firstOrNull { point -= weight(it); point <= 0 } ?: all.lastOrNull())?.id
    }

    /** [uid] is the event the text belongs to: a complaint about the network takes its words from the breakdown. */
    fun text(s: CareerState, raw: String, who: String?, uid: Int? = null): String {
        // An event saved before its words began to change has none of its own and takes the first row.
        val open = if ('{' in raw && uid != null) s.open.firstOrNull { it.uid == uid } else null
        val words = open?.let { o -> mapOf(CLIENT to AppText.get(R.string.code_former_client)) + event(s, o)?.cast.orEmpty().fold(emptyMap()) { all, rows -> all + rows.first() } + o.cast }
        val raw = words.orEmpty().entries.fold(raw) { t, (key, word) -> t.replace("{$key}", word) }
        val fault = if ('{' in raw) s.faults.firstOrNull { it.ticket != null && it.ticket == uid } else null
        val symptom = fault?.kind?.symptom
        val said = if (fault == null) raw else raw.replace("{complaint}", symptom!!.title).replace("{symptom}", symptom.text + if (fault.returns > 0) AppText.get(R.string.code_we_have_already_written_about_this_and_it) else "").replace("{place}", NetView.of(s, s.net).name(fault.who))
        val named = if (who == null) said else said.replace("{who}", s[who]?.name ?: "…")
        return if ("{cut}" !in named) named else named.replace("{cut}", outage(s, who.orEmpty()))
    }

    /** Whom the breakdown of [id] has left without the network: it depends on how the player has wired it. */
    private fun outage(s: CareerState, id: String): String {
        val view = NetView.of(s, s.net)
        val before = NetView.of(s.copy(entities = s.entities.map { if (it.id == id) it.copy(isUp = true) else it }), s.net).cutOff(withGuests = true)
        val cut = view.cutOff(withGuests = true) - before.toSet()
        return when {
            s[id]?.isUp != false -> AppText.get(R.string.code_everything_is_working_again_now)
            view.nodes.any { it.id == id && it.kind == NodeKind.SERVER } -> AppText.get(R.string.code_everything_that_runs_on_it_is_unavailable)
            s[id]?.ends?.contains("dc") == true -> AppText.get(R.string.code_the_data_center_site_is_unavailable)
            cut.isNotEmpty() -> AppText.get(R.string.code_left_without_a_network, cut.joinToString(", ") { view.name(it) })
            else -> AppText.get(R.string.code_people_noticed_nothing_traffic_took)
        }
    }

    /** Id of the entity the event comes from; null for monitoring and own thoughts. */
    fun sender(s: CareerState, open: OpenEvent): Entity? = find(s, open.eventId)?.from?.let { if (it == "\$who") s[open.who] else s[it] }

    fun event(s: CareerState, open: OpenEvent): CareerEvent? = find(s, open.eventId)

    private fun find(s: CareerState, id: String): CareerEvent? = bank[id] ?: s.custom.firstOrNull { it.id == id }

    // ---------- hours and strength ----------

    fun hoursLeft(s: CareerState): Int = s["me"]?.get(Stat.HOURS) ?: 0

    /** What can wait is done in working hours only: when they are over, it waits for the next day. */
    fun hasHours(s: CareerState, hours: Int): Boolean = hoursLeft(s) >= hours

    /** People in trouble are helped at the cost of sleep, but not beyond the last strength. */
    fun canStayLate(s: CareerState, hours: Int): Boolean = (hours - hoursLeft(s)).let { it <= 0 || (s["me"]?.get(Stat.ENERGY) ?: 0) > it * OVERTIME_ENERGY }

    enum class Block { MONEY, SKILL, ENERGY }

    /** Why a choice cannot be taken now. */
    fun block(s: CareerState, choice: Choice): Block? = when {
        choice.money > 0 && s.money < choice.money -> Block.MONEY
        choice.needs?.let { (stat, min) -> (s["me"]?.get(stat) ?: 0) < min } == true -> Block.SKILL
        // Work by hand can fail, and a failed attempt takes an hour.
        !canStayLate(s, if (choice.work != null) choice.hours.coerceAtLeast(1) else choice.hours) -> Block.ENERGY
        else -> null
    }

    /** Hours above the working day are taken from sleep. */
    fun overtime(s: CareerState, choice: Choice): Int = (choice.hours - hoursLeft(s)).coerceAtLeast(0)

    /** What a work asks for and which of it holds in [net]. */
    fun check(s: CareerState, work: Work, net: Net): List<Pair<Goal, Boolean>> = NetView.of(s, net).let { v -> work.goals.filter { it.isAbout(v) }.map { it to it.holds(v) } }

    fun work(choice: Choice): Work? = bank.work(choice.work)

    /** A choice with a work: done when every goal holds in [net]; otherwise the attempt costs an hour and some trust. */
    fun attempt(state: CareerState, uid: Int, index: Int, net: Net): Tick {
        val none = Tick(state, emptyList())
        val open = state.open.firstOrNull { it.uid == uid } ?: return none
        val choice = find(state, open.eventId)?.choices?.getOrNull(index)?.takeIf { block(state, it) == null } ?: return none
        val work = work(choice)?.takeIf { it.goals.isNotEmpty() } ?: return none
        val plan = net.within(state)
        if (check(state, work, plan).all { it.second }) return decide(apply(state.copy(net = plan), Effect.Practise(Field.of(work.goals), 4), uid).first, uid, index, isDone = true).let { it.copy(state = settled(it.state)) }
        val hour = hourOfWork(state)
        var s = state.copy(open = state.open.map { if (it.uid == uid) it.copy(tries = it.tries + 1) else it })
        listOf(hour, Effect.Change("users", Stat.TRUST, -mistakeCost(state))).forEach { s = apply(s, it, uid).first }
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
        val price = changes.sumOf { priceOf(it) }
        if (price > 0 && state.money < price || !hasHours(state, hours)) return Tick(state, emptyList())
        val logId = state.nextId
        val view = NetView.of(state, plan)
        val shown = changes.map { view.shown(it) }.toMutableList()
        var s = state.copy(net = plan, nextId = logId + 1)
        val tariffs = changes.sumOf { c -> if (c is NetChange.Wide && state[c.link] != null) (if (c.isOn) -1 else 1) else 0 }
        listOf(
            Effect.Change("me", Stat.HOURS, -hours), Effect.Change("company", Stat.MONEY, -price), Effect.Change("company", Stat.INCOME, tariffs)
        ).forEach { e -> apply(s, e, logId).let { (n, w) -> s = n; shown += w } }
        s = settled(s, shown)
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day, LogEntry.Kind.INFO, title, shown = shown)).takeLast(MAX_LOG))
        val out = mutableListOf<Happening>()
        return Tick(checkEnd(s, out), out)
    }

    /** A map that already meets a work closes the debt the work was for; a loop makes itself known within the hour. */
    private fun settled(state: CareerState, shown: MutableList<Shown> = mutableListOf()): CareerState {
        var s = state
        // A breakdown goes away with the thing it was in.
        val lab = Lab(s)
        val gone = s.faults.filter { f -> f.at !in lab.points(f.kind) }
        if (gone.isNotEmpty()) {
            shown += gone.map { Shown(NetView.of(s, s.net).name(it.who), null, 0, Shown.Note.MENDED) }
            s = s.copy(faults = s.faults - gone.toSet(), open = s.open.filter { o -> gone.none { it.ticket == o.uid } })
        }
        bank.works.filter { it.goals.isNotEmpty() }.forEach { w ->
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
        val percent = choice.chance?.let { c -> c.stat?.let { st -> if (st == Stat.TECH || st == Stat.SOFT) (s0["me"]!![st] + 35).coerceAtMost(95) else (s0[open.who] ?: sender(s0, open))?.get(st) ?: 50 } ?: c.percent } ?: 100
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
        handled(s, open, event, out)?.let { return it }
        out += Happening(Happening.Kind.EXPIRED, text(s, event.title, open.who, open.uid), text(s, event.ignored.text, open.who, open.uid), open.uid)
        // In the first two days a newcomer is forgiven a part of it: one busy day must not end the game.
        val ignored = if (s.day > 2) event.ignored else event.ignored.copy(effects = event.ignored.effects.map { if (it is Effect.Change && it.stat == Stat.TRUST && it.delta < 0) it.copy(delta = it.delta * 6 / 10) else it })
        return close(s, open, event, "", emptyList(), ignored, LogEntry.Kind.IGNORED, out)
    }

    /** The support answers what the player has not. With a head it takes urgent calls too. Null when nobody could. */
    private fun handled(state: CareerState, open: OpenEvent, event: CareerEvent, out: MutableList<Happening>): CareerState? {
        val firm = Firm(state)
        val worker = firm.staff(Dept.SUPPORT).filter { it.id != open.who && it[Stat.STRESS] < 85 }.minByOrNull { it[Stat.STRESS] } ?: return null
        // Contracts and promotions are signed only by the owner.
        if (event.isUrgent && firm.head(Dept.SUPPORT) == null || event.id.startsWith("promo_") || event.id.startsWith(CONTRACT_EVENT)) return null
        val (s, random) = roll(state)
        if (random.nextInt(100) >= 35 + firm.power(Dept.SUPPORT) * 55) return null
        fun value(o: Outcome) = o.effects.sumOf { e -> if (e is Effect.Change && e.stat == Stat.TRUST) e.delta * 2 else if (e is Effect.AddDebt) -6 else if (e is Effect.PayDebt) 4 else 0 }
        val choice = event.choices.filter { it.work == null && (it.money == 0 || it.money <= state.money / 3) && it.success.effects.none { e -> e is Effect.Promote } }.maxByOrNull { value(it.success) - it.money / 3 } ?: return null
        val skill = worker[Stat.SKILL]
        val isGood = choice.needs.let { it == null || it.second <= skill } && random.nextInt(100) < (choice.chance?.let { it.stat?.let { skill + 20 } ?: it.percent } ?: 100)
        val outcome = if (isGood) choice.success else choice.failure ?: event.ignored
        return close(s, open, event, "${worker.name}: ${text(s, choice.text, open.who, open.uid)}", listOf(Effect.Change("company", Stat.MONEY, -choice.money), Effect.Change(worker.id, Stat.STRESS, 5)), outcome, LogEntry.Kind.HANDLED, out)
    }

    private fun close(
        state: CareerState, open: OpenEvent, event: CareerEvent, choice: String, costs: List<Effect>, outcome: Outcome, kind: LogEntry.Kind, out: MutableList<Happening>
    ): CareerState {
        val logId = state.nextId
        var s = state.copy(open = state.open - open, nextId = logId + 1)
        val title = text(state, event.title, open.who, open.uid)
        val result = text(state, outcome.text, open.who, open.uid)
        val shown = mutableListOf<Shown>()
        val fault = s.faults.firstOrNull { it.ticket == open.uid }
        (costs + outcome.effects).forEach { e ->
            val bound = if (e is Effect.Mend && e.at.isEmpty()) Effect.Mend(fault?.at ?: return@forEach) else bind(e, open.who)
            runCatching { apply(s, bound, logId) }.onSuccess { (next, what) -> s = next; shown += what }
        }
        // What was not repaired is still broken, and the same people will write again.
        s.faults.firstOrNull { it.ticket == open.uid }?.let { f -> s = s.copy(
            faults = s.faults.map { if (it.ticket == open.uid) it.copy(ticket = null, returns = it.returns + 1) else it }, planned = s.planned + Planned("net_fault", due(s.time, 4.0 * (1 + f.returns)), null, logId)
        ) }
        s = s.copy(
            handled = s.handled + if (event.isChained) 0 else 1,
            custom = s.custom.filter { c -> c.id != event.id || s.planned.any { it.eventId == c.id } },
            promises = s.promises.filter { p -> p.eventId != event.id || s.planned.any { it.eventId == p.eventId } },
            log = (s.log + LogEntry(logId, s.time, s.day, kind, title, text(state, choice, open.who, open.uid), result, shown, open.cause, open.uid)).takeLast(MAX_LOG)
        )
        if (event.id.startsWith("promo_")) s = promoted(s, state.chapter, out)
        else if (!s.isFreePlay && s.chapter > 0 && s.handled >= CHAPTER_EVENTS[s.chapter - 1] && !waitsForPromotion(s)) {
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
                // The reason of a hidden breakdown is for the player to find.
                if (act.effect is Effect.Break) s = s.copy(planned = s.planned + Planned("net_fault", s.time + 60_000, null, logId))
                else if (act.why.isNotBlank()) told += act.why
                (act.effect as? Effect.Power)?.takeIf { !it.isUp }?.let { p -> s = s.copy(planned = s.planned + Planned(when (s[p.target]?.kind) { EntityKind.LINK -> "repair_link"; EntityKind.OWN -> "own_down"; else -> "repair" }, s.time + 60_000, p.target, logId)) }
            }
        }
        turn.offer?.let { s = offered(s, it, out, random) }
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

    /** An hour is needed to begin; a talk that has begun counts even if something has taken that hour meanwhile. */
    fun canTalk(s: CareerState, who: String): Boolean = canFinishTalk(s, who) && hasHours(s, 1)
    fun canFinishTalk(s: CareerState, who: String): Boolean = s.isRunning && s[who]?.kind in Talk.KINDS && s.talks[who] != s.day

    /** Consequences of a talk by the marks the player agreed with. A promise comes back as an event in a day or two. */
    fun finishTalk(state: CareerState, who: String, talk: Talk, title: String): Tick {
        val person = state[who] ?: return Tick(state, emptyList())
        if (!canFinishTalk(state, who)) return Tick(state, emptyList())
        val logId = state.nextId
        var s = state.copy(nextId = logId + 1, talks = state.talks + (who to state.day))
        val shown = mutableListOf<Shown>()
        fun change(e: Effect) { runCatching { apply(s, e, logId) }.onSuccess { (n, w) -> s = n; shown += w } }
        change(hourOfWork(s))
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
            is Effect.Assign -> e.copy(who = id(e.who))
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
                val delta = effect.delta.coerceIn(-effect.stat.maxStep, effect.stat.maxStep)
                // Skills grow by practice, the more the slower, and nothing grows above its ceiling.
                if (e.kind == EntityKind.PLAYER && delta > 0 && (effect.stat == Stat.TECH || effect.stat == Stat.SOFT)) {
                    val (grown, levels) = Growth.practise(s, effect.stat, delta)
                    return grown to listOf(Shown(e.name, effect.stat, levels, if (levels == 0) Shown.Note.PRACTICE else null))
                }
                val top = maxOf(Growth.ceiling(s, e.id, effect.stat), e[effect.stat])
                val next = e.with(effect.stat, (e[effect.stat] + delta).coerceAtMost(top))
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
                if (e.kind != EntityKind.DEVICE && e.kind != EntityKind.LINK && e.kind != EntityKind.OWN) throw Refused("${e.id} cannot be switched")
                val next = put(e.copy(isUp = effect.isUp))
                if (e.isUp == effect.isUp) next to emptyList()
                else if (e.kind == EntityKind.OWN) next to listOf(Shown(e.name, null, 0, if (effect.isUp) Shown.Note.UP else Shown.Note.DOWN))
                else if (effect.isUp) next to listOf(Shown(e.name, null, 0, Shown.Note.UP))
                else hurt(next, NetView.of(next, next.net).cutOff() - NetView.of(s, s.net).cutOff().toSet(), if (Net.nodes(s).any { it.id == e.id && it.kind == NodeKind.SERVER } && !Firm(s).works("my_backup")) 3 else 0)
                    .let { (n, what) -> n to listOf(Shown(e.name, null, 0, Shown.Note.DOWN)) + what }
            }
            is Effect.Add -> {
                val e = bank.entity(effect.entity) ?: throw Refused("unknown entity ${effect.entity}")
                if (s.has(e.id)) throw Refused("${e.id} is already here")
                Net.joined(s.copy(entities = s.entities + e), e.id) to listOf(Shown(e.name, null, 0, Shown.Note.JOINED))
            }
            is Effect.Remove -> {
                val e = target(effect.target)
                if (e.kind in setOf(EntityKind.COMPANY, EntityKind.PLAYER, EntityKind.BOSS, EntityKind.USERS, EntityKind.CITY)) throw Refused("${e.id} cannot leave")
                s.copy(entities = s.entities - e, roles = s.roles - e.id, heads = s.heads.filterValues { it != e.id }).let { it.copy(net = it.net.within(it), base = it.base.within(Firm.world(it, it.base))) } to listOf(Shown(e.name, null, 0, Shown.Note.LEFT))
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
            is Effect.Buy -> {
                Gear.of(effect.node)?.let { g ->
                    if (s.has(g.id)) throw Refused("${g.id} is already here")
                    return s.copy(entities = s.entities + Entity(g.id, EntityKind.TOOL, g.name, g.gives, mapOf(Stat.CONDITION to 100))) to listOf(Shown(g.name, null, 0, Shown.Note.BOUGHT))
                }
                val item = Firm.shop.firstOrNull { it.node.id == effect.node } ?: throw Refused("there is no ${effect.node} to buy")
                if (s.has(effect.node)) throw Refused("${effect.node} is already here")
                val own = Entity(effect.node, EntityKind.OWN, item.node.name, item.gives, mapOf(Stat.CONDITION to 100))
                // The very first cable is plugged in by itself, the rest is up to the player.
                s.copy(entities = s.entities + own, base = if (effect.node == "my_router") s.base.copy(cables = s.base.cables + Net.pair("my_desk", "my_router")) else s.base) to listOf(Shown(own.name, null, 0, Shown.Note.BOUGHT))
            }
            is Effect.Candidate -> {
                val (rolled, random) = roll(s)
                val free = Firm.people.filter { p -> !s.has(p.id) && "hired:${p.id}" !in s.facts && s.candidates.none { it.id == p.id } && (effect.who == "any" || effect.who == p.id) }
                val p = free.randomOrNull(random) ?: throw Refused("nobody to come: ${effect.who}")
                val skill = (p[Stat.SKILL] + random.nextInt(-5, 6)).coerceIn(15, 80)
                rolled.copy(candidates = s.candidates + Candidate(p.id, skill, p[Stat.SALARY], due(s.time, 20.0))) to listOf(Shown(p.name, null, 0, Shown.Note.CANDIDATE))
            }
            is Effect.Hire -> {
                val c = s.candidates.firstOrNull { it.id == effect.who } ?: throw Refused("${effect.who} does not ask for a job")
                s.copy(entities = s.entities + c.of.with(Stat.SKILL, c.skill).with(Stat.SALARY, c.salary), candidates = s.candidates - c, facts = s.facts + "hired:${c.id}") to listOf(Shown(c.of.name, null, 0, Shown.Note.JOINED))
            }
            is Effect.Assign -> {
                val p = target(effect.who).takeIf { it.kind == EntityKind.STAFF } ?: throw Refused("${effect.who} is not on the staff")
                val d = effect.dept
                if (effect.isHead) {
                    if (d == null || s.roles[p.id] != d) throw Refused("${p.id} does not work there")
                    put(p.with(Stat.SALARY, p[Stat.SALARY] + 1).with(Stat.TRUST, p[Stat.TRUST] + 8)).copy(heads = s.heads + (d to p.id)) to listOf(Shown(p.name, null, 0, Shown.Note.HEAD))
                } else {
                    val next = s.copy(roles = if (d == null) s.roles - p.id else s.roles + (p.id to d), heads = s.heads.filterValues { it != p.id })
                    next.copy(base = next.base.within(Firm.world(next, next.base))) to listOf(Shown(p.name, null, 0, d?.let { Shown.Note.valueOf(it.name) } ?: Shown.Note.NO_DEPT))
                }
            }
            is Effect.Rewire -> if (Firm.isOwn(effect.change)) {
                val world = Firm.world(s, s.base)
                val next = s.base.with(effect.change, world).within(world)
                if (Firm.overfull(s, next).isNotEmpty()) throw Refused("${effect.change.text()}: no free sockets")
                val view = NetView.of(world, next)
                s.copy(base = next) to s.base.changesTo(next).map { view.shown(it) }
            } else {
                val next = s.net.with(effect.change, s).within(s)
                val view = NetView.of(s, next)
                s.copy(net = next) to s.net.changesTo(next).map { view.shown(it) }
            }
            Effect.BreakLoops -> {
                val next = NetView.of(s, s.net).withoutLoops()
                val view = NetView.of(s, next)
                s.copy(net = next) to s.net.changesTo(next).map { view.shown(it) }
            }
            is Effect.Outbreak -> {
                if (Net.nodes(s).none { it.id == effect.node && it.hasVlan }) throw Refused("no place ${effect.node}")
                infect(s, setOf(effect.node))
            }
            Effect.Clean -> NetView.of(s, s.net).let { v -> s.copy(infected = emptySet()) to s.infected.map { Shown(v.name(it), null, 0, Shown.Note.CLEANED) } }
            is Effect.Orders -> {
                if (s.orders.isEmpty()) throw Refused("nothing is ordered")
                s.copy(orders = s.orders.map { it.copy(at = if (effect.isLate) it.at + DAY else maxOf(s.time + HOUR, it.at - DAY)) }) to
                    s.orders.mapNotNull { o -> s[o.target]?.let { Shown(it.name, null, 0, if (effect.isLate) Shown.Note.LATE else Shown.Note.SOONER) } }
            }
            is Effect.Break -> {
                val waiting = s.faults.firstOrNull { it.ticket == null }
                if (effect.kind == null && waiting != null) s.copy(faults = s.faults.map { if (it == waiting) it.copy(ticket = cause) else it }) to emptyList()
                else {
                    if (s.faults.size >= MAX_FAULTS) throw Refused("enough is broken already")
                    val lab = Lab(s)
                    val (rolled, random) = roll(s)
                    // First the kind, then the point: otherwise cables, being many, would hide everything else.
                    val (kind, at) = lab.candidates().filter { effect.kind == null || it == (effect.kind to effect.at) }.groupBy { it.first }.values.randomOrNull(random)?.random(random)
                        ?: throw Refused("${effect.text()}: nothing can break there")
                    val all = lab.affected(kind, at)
                    val who = (all - "guests").ifEmpty { all }.random(random)
                    rolled.copy(faults = s.faults + Fault(kind, at, who, s.time, cause.takeIf { effect.kind == null })) to listOf(Shown(NetView.of(s, s.net).name(who), null, 0, Shown.Note.TROUBLE))
                }
            }
            is Effect.Mend -> {
                val fault = s.faults.firstOrNull { it.at == effect.at } ?: throw Refused("nothing is broken at ${effect.at}")
                s.copy(faults = s.faults - fault) to listOf(Shown(Lab(s).nameOf(fault.at), null, 0, Shown.Note.MENDED))
            }
            is Effect.Offer -> {
                val plan = if (effect.plan == "any") null else JobPlan.of(effect.plan) ?: throw Refused("no job ${effect.plan}")
                val (rolled, random) = roll(s)
                val next = offered(rolled, null, mutableListOf(), random, plan, isPromised = true)
                next to (next.jobs - s.jobs.toSet()).map { Shown(it.title, null, 0, Shown.Note.OFFER) }
            }
            is Effect.Practise -> {
                val before = s.fields[effect.field] ?: 0
                val next = s.copy(fields = s.fields + (effect.field to (before + effect.delta).coerceAtLeast(0)))
                // Points are seen on the page of the player; the journal tells about a new rank.
                next to if (Growth.rank(next, effect.field) > Growth.rank(s, effect.field)) listOf(Shown(s["me"]!!.name, null, 0, Shown.Note.valueOf(effect.field.name))) else emptyList()
            }
            is Effect.Rate -> reviewed(s, s.log.lastOrNull { it.kind == LogEntry.Kind.JOB && it.choice.isNotBlank() }?.let { it.choice to it.title } ?: (s["city"]!!.name to ""), effect.stars)
            Effect.Contract -> if (s.hasContract) throw Refused("there is a contract already") else {
                val office = s.copy(entities = s.entities + bank.entities.filter { it.id in OFFICE && !s.has(it.id) }, chapter = 1, handled = 0)
                office.copy(net = Net.default(office)) to listOf(Shown(office["boss"]!!.name, null, 0, Shown.Note.CONTRACT))
            }
            Effect.Promote -> s.copy(chapter = (s.chapter + 1).coerceAtMost(CareerState.LAST_CHAPTER), handled = 0) to emptyList()
        }
    }

    /** People who lost the network or their files are angry at once. The last bit of trust is lost only by decisions. */
    private fun hurt(state: CareerState, places: List<String>, more: Int = 0): Pair<CareerState, List<Shown>> {
        var s = state
        val shown = mutableListOf<Shown>()
        fun lose(id: String, by: Int) {
            val e = s[id] ?: return
            val delta = -minOf(by, (e[Stat.TRUST] - 5).coerceAtLeast(0))
            if (delta != 0) { s = s.copy(entities = s.entities.map { if (it.id == id) it.with(Stat.TRUST, it[Stat.TRUST] + delta) else it }); shown += Shown(e.name, Stat.TRUST, delta) }
        }
        lose("users", (places.count { it != "pharmacy" } * 2 + more).coerceAtMost(5))
        if ("pharmacy" in places) lose("client1", 6)
        return s to shown
    }

    /** The virus takes everything it can reach from [from]. */
    private fun infect(s: CareerState, from: Set<String>): Pair<CareerState, List<Shown>> {
        val view = NetView.of(s, s.net)
        val fresh = from.filter { it in view }.flatMap { view.spread(it) }.distinct().filter { it !in s.infected }
        val sick = s.copy(infected = s.infected + fresh, entities = s.entities.map { if (it.id in fresh && it.kind == EntityKind.DEVICE) it.with(Stat.CONDITION, it[Stat.CONDITION] - 20) else it })
        val (next, lost) = hurt(sick, fresh.filter { id -> id != "guests" && s[id] == null }, fresh.count { s[it] != null } * 2)
        return next to fresh.map { Shown(view.name(it), null, 0, Shown.Note.INFECTED) } + lost
    }

    // ---------- the player looks for a breakdown ----------

    private fun hourOfWork(s: CareerState) =
        if (hasHours(s, 1)) Effect.Change("me", Stat.HOURS, -1) else Effect.Change("me", Stat.ENERGY, -OVERTIME_ENERGY.coerceAtMost((s["me"]?.get(Stat.ENERGY) ?: 0) - 1).coerceAtLeast(0))

    fun checksPerHour(s: CareerState): Int = if (Growth.works(s, Gear.ANALYZER)) 2 * CHECKS_PER_HOUR else CHECKS_PER_HOUR

    fun fault(s: CareerState, uid: Int): Fault? = s.faults.firstOrNull { it.ticket == uid }

    fun canLook(s: CareerState): Boolean = s.isRunning && canStayLate(s, 1)

    /** One look through an instrument. Every [CHECKS_PER_HOUR] looks take an hour. */
    fun look(state: CareerState, uid: Int, tool: Tool, from: String, to: String?): Tick {
        val fault = fault(state, uid) ?: return Tick(state, emptyList())
        if (!canLook(state)) return Tick(state, emptyList())
        val lab = Lab(state)
        if (from !in lab.sources(tool) || lab.targets(tool).let { it.isNotEmpty() && to !in it }) return Tick(state, emptyList())
        val reading = lab.read(tool, from, to)
        var s = state.copy(faults = state.faults.map { if (it == fault) it.copy(checks = it.checks + 1, readings = (listOf(reading) + it.readings.filter { r -> r != reading }).take(MAX_READINGS)) else it })
        if ((fault.checks + 1) % checksPerHour(state) == 0) s = apply(s, hourOfWork(s), uid).first
        val out = mutableListOf<Happening>()
        return Tick(checkEnd(s, out), out)
    }

    /** With a copy of the settings at hand a wrong step is taken back before people notice it. */
    fun mistakeCost(s: CareerState): Int = if (Firm(s).works("my_backup")) 0 else FAILED_TRUST

    /** The player repairs what they think is broken. A wrong guess costs an hour and some trust, as any failed work. */
    fun repair(state: CareerState, uid: Int, index: Int, kind: FaultKind, at: String): Tick {
        val fault = fault(state, uid) ?: return Tick(state, emptyList())
        val choice = state.open.firstOrNull { it.uid == uid }?.let { find(state, it.eventId) }?.choices?.getOrNull(index)
        if (choice == null || block(state, choice) != null || at !in Lab(state).points(kind)) return Tick(state, emptyList())
        if (fault.kind == kind && fault.at == at) return decide(apply(state, Effect.Practise(Field.of(kind), 4), uid).first, uid, index, isDone = true)
        var s = state.copy(open = state.open.map { if (it.uid == uid) it.copy(tries = it.tries + 1) else it })
        // It may have been another breakdown, one that somebody else complains about.
        s.faults.firstOrNull { it.kind == kind && it.at == at }?.let { other -> s = s.copy(faults = s.faults - other, open = s.open.filter { it.uid != other.ticket }, planned = if (other.ticket == null) s.planned - s.planned.filter { it.eventId == "net_fault" }.take(1).toSet() else s.planned) }
        listOf(hourOfWork(s), Effect.Change("users", Stat.TRUST, -mistakeCost(state))).forEach { s = apply(s, it, uid).first }
        val out = mutableListOf<Happening>()
        return Tick(checkEnd(s, out), out)
    }

    // ---------- the player's own steps in the network ----------

    /** What a change of the map costs in money. */
    fun priceOf(c: NetChange): Int = if (c is NetChange.Wide && c.isOn) (if ('-' in c.link) 3 else 2) else 0

    /** One setting changed at once, without the plan of works. */
    fun canTune(s: CareerState, c: NetChange): Boolean = s.isRunning && s.net.with(c, s).within(s).let { it != s.net && s.net.changesTo(it).size == 1 } && (priceOf(c) == 0 || s.money >= priceOf(c)) && hasHours(s, 1)
    fun tune(state: CareerState, c: NetChange, title: String): Tick = if (canTune(state, c)) rebuild(state, state.net.with(c, state), title) else Tick(state, emptyList())

    /** What stops working if this one thing breaks. */
    data class WeakSpot(val name: String, val cut: List<String>)

    fun weakSpots(s: CareerState): List<WeakSpot> {
        val v = NetView.of(s, s.net)
        val now = v.cutOff().toSet()
        val devices = v.nodes.filter { (it.kind == NodeKind.SWITCH || it.kind == NodeKind.ROUTER) && v.isUp(it.id) }.map { it.id to v.cutOff(without = it.id) }
        val links = v.links.filter { it.isProvider && it.isUp }.map { it.id to v.cutOff(withoutLink = it.id) }
        return (devices + links).map { (id, cut) -> WeakSpot(v.name(id), (cut - now).map { v.name(it) }) }.filter { it.cut.isNotEmpty() }.sortedByDescending { it.cut.size }
    }

    /** Where a virus from the guests' phones would get. */
    fun exposed(s: CareerState): List<String> = NetView.of(s, s.net).let { v -> if ("guests" in v) v.spread("guests").drop(1).map { v.name(it) } else emptyList() }

    /** One step the player takes without any event: its price in hours and money, and a line in the journal. Without the hours nothing happens; only an [isUrgent] one can be done at night. */
    internal fun step(state: CareerState, title: String, hours: Int, money: Int = 0, kind: LogEntry.Kind = LogEntry.Kind.INFO, choice: String = "", isUrgent: Boolean = false, change: (CareerState, Int) -> Pair<CareerState, List<Shown>>): Tick {
        if (!state.isRunning || !(if (isUrgent) canStayLate(state, hours) else hasHours(state, hours))) return Tick(state, emptyList())
        val logId = state.nextId
        var s = state.copy(nextId = logId + 1)
        val shown = mutableListOf<Shown>()
        val extra = (hours - hoursLeft(s)).coerceAtLeast(0)
        listOf(Effect.Change("me", Stat.HOURS, -hours), Effect.Change("me", Stat.ENERGY, -extra * OVERTIME_ENERGY), Effect.Change("company", Stat.MONEY, -money)).forEach { e -> apply(s, e, logId).let { (n, w) -> s = n; shown += w } }
        change(s, logId).let { (n, w) -> s = n; shown += w }
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day, kind, title, choice, shown = shown)).takeLast(MAX_LOG))
        val out = mutableListOf<Happening>()
        return Tick(checkEnd(s, out), out)
    }

    /** Once a day a device can be cleaned and checked, and a provider can be pressed. */
    fun canCare(s: CareerState, id: String): Boolean = s.isRunning && s[id]?.let { it.isUp && s.talks[id] != s.day && (if (it.kind == EntityKind.DEVICE) it[Stat.CONDITION] else it[Stat.QUALITY]) < 95 } == true

    fun care(state: CareerState, id: String, title: String): Tick {
        val e = state[id] ?: return Tick(state, emptyList())
        if (!canCare(state, id) || !hasHours(state, careHours(state, e))) return Tick(state, emptyList())
        val effect = if (e.kind == EntityKind.DEVICE) Effect.Change(id, Stat.CONDITION, 20) else Effect.Change(id, Stat.QUALITY, 12)
        return step(state, title, careHours(state, e)) { s, log -> apply(s.copy(talks = s.talks + (id to s.day)), effect, log) }
    }

    fun careHours(s: CareerState, e: Entity): Int = if (e.kind == EntityKind.DEVICE && !Firm(s).works("my_monitor")) 2 else 1

    /** A supplier who trusts the player sells cheaper and brings sooner. */
    fun orderPrice(s: CareerState): Int = (22 * (s["supplier1"]?.get(Stat.PRICE) ?: 100) / 100.0 * (1.2 - (s["supplier1"]?.get(Stat.TRUST) ?: 50) / 250.0)).toInt()
    fun orderDays(s: CareerState): Int = (s["supplier1"]?.get(Stat.TRUST) ?: 50).let { if (it >= 70) 1 else if (it >= 40) 2 else 4 }
    fun canOrder(s: CareerState, id: String): Boolean = s.isRunning && s[id]?.kind == EntityKind.DEVICE && s.orders.none { it.target == id } && s.money >= orderPrice(s)

    fun order(state: CareerState, id: String, title: String): Tick {
        if (!canOrder(state, id)) return Tick(state, emptyList())
        return step(state, title, 0, orderPrice(state)) { s, _ -> s.copy(orders = s.orders + Order(id, due(s.time + orderDays(state) * DAY, 1.0))) to listOf(Shown(s[id]!!.name, null, 0, Shown.Note.ORDERED)) }
    }

    private fun delivered(state: CareerState, o: Order, out: MutableList<Happening>): CareerState {
        val s = state.copy(orders = state.orders - o)
        val e = s[o.target] ?: return s
        val fresh = e.with(Stat.CONDITION, 100).with(Stat.LOAD, e[Stat.LOAD] - 20).copy(isUp = true)
        val shown = listOf(Shown(e.name, null, 0, Shown.Note.DELIVERED), Shown(e.name, Stat.CONDITION, 100 - e[Stat.CONDITION]), Shown(e.name, Stat.LOAD, fresh[Stat.LOAD] - e[Stat.LOAD])).filter { it.stat == null || it.delta != 0 }
        out += Happening(Happening.Kind.DELIVERED, e.name, "", s.nextId)
        return s.copy(
            nextId = s.nextId + 1, entities = s.entities.map { if (it.id == e.id) fresh else it }, planned = s.planned.filterNot { it.who == e.id && it.eventId in setOf("repair", "device_worn") },
            log = (s.log + LogEntry(s.nextId, s.time, s.day, LogEntry.Kind.INFO, e.name, shown = shown)).takeLast(MAX_LOG)
        )
    }

    fun cureHours(s: CareerState): Int = (s.infected.size + 1).coerceAtMost(6)
    /** A virus does not wait for the morning. */
    fun canCure(s: CareerState): Boolean = s.isRunning && s.infected.isNotEmpty() && canStayLate(s, cureHours(s))
    fun cure(state: CareerState, title: String): Tick = if (!canCure(state)) Tick(state, emptyList()) else step(state, title, cureHours(state), isUrgent = true) { s, log -> apply(s, Effect.Clean, log) }

    // ---------- requests ----------

    /** What the player can ask this person for: choices of a built-in event, so the same rules decide them. */
    fun asks(s: CareerState, who: String): CareerEvent? = s[who]?.let { bank["ask_${it.kind.name.lowercase()}"] }
    fun canAsk(s: CareerState, who: String): Boolean = s.isRunning && asks(s, who) != null && !hasAsked(s, who) && hasHours(s, 1)
    fun hasAsked(s: CareerState, who: String): Boolean = s.talks["ask:$who"] == s.day
    /** The talk itself takes an hour, and so much more goes only on what was agreed. */
    fun askHours(choice: Choice): Int = choice.hours.coerceAtLeast(1)
    fun askChance(s: CareerState, who: String, choice: Choice): Int = ((s[who]?.get(Stat.TRUST) ?: 50) + (choice.chance?.percent ?: 0) - 100).coerceIn(5, 95)
    /** A request about something that is not there makes no sense. */
    fun isAskable(s: CareerState, choice: Choice): Boolean = choice.success.effects.none { it is Effect.Orders && s.orders.isEmpty() || it is Effect.Schedule && s.planned.any { p -> p.eventId == it.event } }

    fun ask(state: CareerState, who: String, index: Int): Tick {
        val none = Tick(state, emptyList())
        val event = asks(state, who)?.takeIf { canAsk(state, who) } ?: return none
        val choice = event.choices.getOrNull(index)?.takeIf { block(state, it) == null && hasHours(state, askHours(it)) && isAskable(state, it) } ?: return none
        val (s0, random) = roll(state)
        val isGiven = random.nextInt(100) < askChance(state, who, choice)
        val s = s0.copy(nextId = s0.nextId + 1, talks = s0.talks + ("ask:$who" to s0.day))
        val out = mutableListOf<Happening>()
        val costs = listOf(Effect.Change("me", Stat.HOURS, -if (isGiven) askHours(choice) else 1)) +
            listOfNotNull(choice.money.takeIf { it > 0 && isGiven }?.let { Effect.Change("company", Stat.MONEY, -it) })
        return Tick(close(s, OpenEvent(s0.nextId, event.id, s.time, s.time, who), event, choice.text, costs, if (isGiven) choice.success else choice.failure ?: choice.success, LogEntry.Kind.DECISION, out), out)
    }

    /** What the boss adds to the budget each day or takes from it. */
    fun bossBudget(s: CareerState): Int = ((s["boss"]?.get(Stat.TRUST) ?: 50) - 50) / 12

    // ---------- what the player proves outside the game ----------

    /** A result of another mode of the app that means something in the company. */
    enum class Gain { TAUGHT, CAUGHT, HIRED }

    /** Each kind counts once a day and each case once a game, so that repeating an easy one brings nothing. */
    fun canGain(s: CareerState, what: Gain, ref: String? = null): Boolean = s.isRunning && s.talks["gain:$what"] != s.day && (ref == null || "gain:$ref" !in s.facts)

    /** [points] say how convincing the result was, 1..4. [who] is the person the player taught; without one it is whoever needs it most. */
    fun gain(state: CareerState, what: Gain, ref: String, points: Int, title: String, who: String? = null): Tick {
        if (!canGain(state, what, ref)) return Tick(state, emptyList())
        val p = points.coerceIn(1, 4)
        val logId = state.nextId
        var s = state.copy(nextId = logId + 1, facts = state.facts + "gain:$ref", talks = state.talks + ("gain:$what" to state.day))
        val effects = when (what) {
            Gain.TAUGHT -> {
                val student = s[who]?.takeIf { it.kind == EntityKind.STAFF } ?: s.of(EntityKind.STAFF).minByOrNull { it[Stat.SKILL] }
                if (student == null) listOf(Effect.Change(if (s.has("users")) "users" else "city", Stat.TRUST, 1 + p), Effect.Change("me", Stat.SOFT, p))
                else listOf(Effect.Change(student.id, Stat.SKILL, 2 + p), Effect.Change(student.id, Stat.TRUST, 2 + p))
            }
            Gain.CAUGHT -> listOfNotNull(if (s.has("supplier1")) Effect.Change("supplier1", Stat.PRICE, -(2 + 2 * p)) else Effect.Change("city", Stat.TRUST, 1 + p), Effect.Change("me", Stat.TECH, p))
            Gain.HIRED -> listOf(Effect.Change("me", Stat.SOFT, 1 + p), if (s.hasContract) Effect.Schedule("job_offer", 2) else Effect.Offer("any"))
        }
        val shown = mutableListOf<Shown>()
        effects.forEach { e -> runCatching { apply(s, e, logId) }.onSuccess { (n, w) -> s = n; shown += w } }
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day, LogEntry.Kind.INFO, title, shown = shown)).takeLast(MAX_LOG))
        return Tick(s, emptyList())
    }

    // ---------- day ----------

    private fun newDay(state: CareerState, out: MutableList<Happening>): CareerState {
        val logId = state.nextId
        var s = state.copy(nextId = logId + 1)
        val shown = mutableListOf<Shown>()
        fun change(id: String, stat: Stat, delta: Int) {
            if (delta != 0) runCatching { apply(s, Effect.Change(id, stat, delta), logId) }.onSuccess { (n, w) -> s = n; shown += w }
        }
        val firm = Firm(s)
        change("company", Stat.MONEY, firm.day.sumOf { it.second })
        change("city", Stat.SATURATION, -(4 + saturation(s) / 6 + (firm.power(Dept.SALES) * 10).toInt()).coerceAtMost(saturation(s)))
        // An untreated virus goes on spreading along the wiring of today.
        if (s.infected.isNotEmpty()) {
            change("users", Stat.TRUST, -3)
            infect(s, s.infected).let { (n, w) -> s = n; shown += w }
        }
        s = idle(s, firm.isWhole)
        if (s.idleDays > 0) {
            // Each day in a row costs more: one is forgiven soon, a week is not.
            val lost = (IDLE_TRUST * s.idleDays).coerceAtMost(4 * IDLE_TRUST)
            shown += Shown(s["me"]!!.name, null, 0, Shown.Note.IDLE)
            listOf("city", "boss", "users").filter { s.has(it) }.forEach { change(it, Stat.TRUST, -lost) }
        }
        s = s.copy(entities = s.entities.map { if (it.kind == EntityKind.PLAYER) it.with(Stat.HOURS, WORK_HOURS) else it })
        change("me", Stat.ENERGY, 16)
        // People get used to good work: yesterday's success is not worth as much today.
        if (reputation(s) > 50) change("city", Stat.TRUST, -1)
        if (s.hasContract) change("users", Stat.TRUST, if (s["users"]!![Stat.TRUST] > 30) -2 else -1)
        if (s.hasContract) change("boss", Stat.TRUST, if (s["boss"]!![Stat.TRUST] > 30) -3 else -1)
        s.of(EntityKind.DEVICE).forEach { change(it.id, Stat.CONDITION, if (it[Stat.LOAD] > 80) -4 else -2) }
        s.of(EntityKind.OWN).forEach { change(it.id, Stat.CONDITION, -2) }
        if (s.hasContract) s.entities.filter { !it.isUp && it.kind != EntityKind.OWN }.forEach { _ -> change("users", Stat.TRUST, -6) }
        // People without a network do not wait silently.
        NetView.of(s, s.net).cutOff().forEach { place -> if (place == "pharmacy" && s.has("client1")) change("client1", Stat.TRUST, -8) else change("users", Stat.TRUST, -5) }
        s.faults.forEach { f -> if (f.who == "pharmacy" && s.has("client1")) change("client1", Stat.TRUST, -5) else change("users", Stat.TRUST, -2) }
        // A cable that cannot carry the busy hour is felt by everyone, and so is a limit by those who are limited.
        change("users", Stat.TRUST, -(2 * Lab(s).flows.values.count { it.isFull }).coerceAtMost(4) - (s.net.limited - "guests").size)
        s = settled(s, shown)
        s.of(EntityKind.STAFF).forEach { p ->
            // A head takes the pressure off the others and onto themselves.
            val led = s.roles[p.id]?.let { s.heads[it] }
            change(p.id, Stat.STRESS, if (led == p.id) -2 else if (led != null) -7 else -4)
            if (p[Stat.STRESS] > 80) change(p.id, Stat.TRUST, -5)
        }
        if (s.money < 0) change("boss", Stat.TRUST, -8)
        val worn = s.of(EntityKind.DEVICE).filter { it[Stat.CONDITION] < 25 }.minByOrNull { it[Stat.CONDITION] }
        if (worn != null) s = s.copy(planned = s.planned + Planned("device_worn", due(s.time, 2.0), worn.id))
        val leaving = s.of(EntityKind.STAFF).firstOrNull { it[Stat.TRUST] < 20 || it[Stat.STRESS] >= 90 }
        if (leaving != null && s.open.none { it.eventId == "staff_quits" }) s = s.copy(planned = s.planned + Planned("staff_quits", due(s.time, 1.0), leaving.id))
        val decided = s.log.count { it.day == s.day - 1 && it.kind == LogEntry.Kind.DECISION }
        val ignored = s.log.count { it.day == s.day - 1 && it.kind == LogEntry.Kind.IGNORED }
        s = morning(s, out)
        val isFree = firm.isWhole && ignored == 0 && s.money >= 0 && firm.day.sumOf { it.second } > 0
        s = s.copy(freeDays = if (isFree) s.freeDays + 1 else 0)
        s = s.copy(log = (s.log + LogEntry(logId, s.time, s.day - 1, LogEntry.Kind.DAY, "", "$decided", "$ignored", shown.filter { it.stat != Stat.CONDITION })).takeLast(MAX_LOG))
        out += Happening(Happening.Kind.DAY, "", "")
        if (s.freeDays >= FREE_DAYS && s.status == CareerStatus.PLAYING) {
            out += Happening(Happening.Kind.OVER, "", "")
            return s.copy(status = CareerStatus.FREE, open = emptyList(), planned = emptyList())
        }
        return checkEnd(s, out)
    }

    /** Yesterday counts as idle when almost no hours went on work. The first day is short, and a company with heads may do without its owner. */
    private fun idle(s: CareerState, isWhole: Boolean): CareerState {
        val worked = WORK_HOURS - s["me"]!![Stat.HOURS]
        return s.copy(idleDays = if (s.day <= 2 || isWhole || worked >= MIN_WORK) 0 else s.idleDays + 1)
    }

    /** What the departments do by themselves: sellers bring work, a head of the fitters gives it out. */
    private fun morning(state: CareerState, out: MutableList<Happening>): CareerState {
        val firm = Firm(state)
        val sales = firm.power(Dept.SALES)
        val (rolled, random) = roll(state)
        var s = rolled
        // The sellers go round their clients in the evening, so the offers are there in the morning.
        repeat(if (firm.head(Dept.SALES) != null) 2 else 1) { if (sales > 0 && random.nextInt(100) < (25 + sales * 50) * free(s) / 100) s = offered(s, null, out, random) }
        if (firm.head(Dept.SALES) != null && s.candidates.size < MAX_CANDIDATES && random.nextInt(100) < 30) runCatching { apply(s, Effect.Candidate("any"), 0) }.onSuccess { s = it.first }
        if (firm.head(Dept.INSTALL) != null) s.jobs.filter { !it.isTaken }.sortedByDescending { it.pay }.forEach { j ->
            freeFitters(s).filter { it[Stat.STRESS] < 70 && workerChance(s, it, j.of) >= 50 }.maxByOrNull { workerChance(s, it, j.of) }?.let { w -> s = delegate(s, j.id, w.id).state }
        }
        return s
    }

    private fun checkEnd(s: CareerState, out: MutableList<Happening>): CareerState {
        if (s.status != CareerStatus.PLAYING || s.isFreePlay) return s
        val hadStaff = s.chapter >= 3 && s.log.any { l -> l.shown.any { it.note == Shown.Note.LEFT } }
        val status = when {
            (s["boss"]?.get(Stat.TRUST) ?: 1) <= 0 -> CareerStatus.FIRED
            (s["users"]?.get(Stat.TRUST) ?: 1) <= 0 -> CareerStatus.REVOLT
            !s.hasContract && reputation(s) <= 0 -> CareerStatus.FORGOTTEN
            s.money < -maxLoss(s) -> CareerStatus.BANKRUPT
            (s["me"]?.get(Stat.ENERGY) ?: 1) <= 0 -> CareerStatus.BURNOUT
            hadStaff && s.of(EntityKind.STAFF).isEmpty() -> CareerStatus.ALONE
            else -> return s
        }
        out += Happening(Happening.Kind.OVER, "", "")
        return s.copy(status = status, open = emptyList(), planned = emptyList())
    }

    /** After the good end: the same company, no chapters and no defeat. */
    fun freePlay(s: CareerState): CareerState =
        if (s.isWon) s.copy(isFreePlay = true, nextEventAt = s.time) else s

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
        const val WORK_HOURS = 8
        /** Fewer hours of work than this make a day idle. */
        const val MIN_WORK = 2
        /** Trust that the first idle day costs; the second costs twice as much. */
        const val IDLE_TRUST = 3
        /** So many last events are not told again: about ten days. */
        const val REMEMBERED = 40
        internal const val CLIENT = "client"
        /** So many days in a row without the owner win the game. */
        const val FREE_DAYS = 5
        /** Of the pay for a job done by a fitter: the rest goes on the way, materials and the second visit. */
        const val WORKER_SHARE = 60
        const val MAX_FAULTS = 3
        const val CHECKS_PER_HOUR = 5
        private const val MAX_READINGS = 12
        /** A model that is silent for so long is not waited for. */
        const val AI_WAIT = 10 * 60_000L
        private const val MAX_INCIDENTS = 150
        const val OVERTIME_ENERGY = 3
        const val FAILED_TRUST = 2
        private const val OWN_LOOP = "own_loop"
        private const val MAX_LOG = 400
        val CHAPTER_EVENTS = listOf(8, 11, 13, 16)
        private val MAX_LOSS = listOf(8, 40, 80, 150, 300)
        fun maxLoss(s: CareerState): Int = MAX_LOSS[s.chapter]

        private val OFFICE = setOf("boss", "users", "router1", "switch1", "wifi1", "server1", "isp1", "supplier1")
        const val MAX_OFFERS = 4
        const val GEAR_WEAR = 6
        const val JOB_SATURATION = 10
        private const val MAX_REVIEWS = 40
        /** Things that come in a day by themselves, and together with the consequences of decisions. */
        const val DAY_EVENTS = 3
        const val DAY_LIMIT = 5
        /** They repair something, so they cannot wait. */
        private val AT_ONCE = setOf("repair", "repair_link", "own_down")
        const val MAX_TAKEN = 2
        const val CONTRACT_JOBS = 8
        const val CONTRACT_TRUST = 45
        private const val CONTRACT_EVENT = "first_contract"
        /** Working hours an offer waits and a taken job may last, by its level. */
        private const val OFFER_HOURS = 8.0
        private val JOB_HOURS = listOf(13.0, 18.0, 26.0)
        /** Nobody trusts a beginner with a hard job: it takes a name and an examination. */
        fun jobLevel(s: CareerState): Int = (s["city"]?.get(Stat.TRUST) ?: 0).let { if (it >= 60) 3 else if (it >= 38) 2 else 1 }.coerceAtMost(s.grade + 1)
    }
}
