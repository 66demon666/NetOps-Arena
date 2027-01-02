package com.warfarellen.netops.arena.engine.provider

import kotlin.random.Random

enum class Role { /** The player: does everything a little. */ FOUNDER, /** Lays cables. */ FITTER, /** Repairs. */ ENGINEER, /** Brings clients. */ SALES }

/** Somebody of the company. [skill] and [mood] are from 0 to 1, [energy] up to 100. */
data class Worker(val id: Int, val name: Int, val role: Role, val skill: Double, val pay: Double, val energy: Double = 100.0, val mood: Double = 0.75, /** Second when the worker comes back. */ val awayUntil: Long = 0, /** Skill at the last raise. */ val paidSkill: Double = skill) {
    fun isHere(w: World) = awayUntil <= w.time
}

enum class JobKind(val role: Role) {
    /** A cable in the city: the target is the wire. */ CHANNEL(Role.FITTER),
    /** Cables of a building: the target is the outlet. */ RUN(Role.FITTER),
    /** Lays cords anew into organizers. */ TIDY(Role.FITTER),
    /** A torn street: the target is the street. */ CUT(Role.ENGINEER),
    /** A cord somebody has pulled out. */ CORD(Role.ENGINEER),
    /** A bad splice. */ SPLICE(Role.ENGINEER)
}

/** [work] is in seconds of a perfect worker. */
data class Job(val id: Int, val kind: JobKind, val target: Int, val place: Int, val work: Double, val done: Double = 0.0, val worker: Int? = null, val isPole: Boolean = false)

enum class DecisionKind(val options: Int) { RAISE(3), TIRED(3), DIGGERS(2), SHARED(3), RIVAL(3), GUARANTEE(2), POACH(3), COURSE(2), HOT(2), JOINT(2), CONFERENCE(2), POLES(3), NIGHT(3), INSPECTOR(3), DEADLINE(2), SPARE(2) }

/** A question only the player can answer; the time stands still. [target] is a worker, a street or a point, [sum] is the money it is about. */
data class Decision(val kind: DecisionKind, val target: Int = 0, val sum: Double = 0.0)

/** Something that will happen later because of a decision. */
data class Promise(val kind: Kind, val at: Long, val target: Int = 0, val sum: Double = 0.0) { enum class Kind { CUT, GUARANTEE, SPARE, BURN } }

data class Company(
    val staff: List<Worker> = listOf(Worker(0, 0, Role.FOUNDER, 0.6, 0.0)),
    val jobs: List<Job> = emptyList(),
    /** Who looks for work now. */
    val applicants: List<Worker> = emptyList(),
    val decision: Decision? = null,
    val lastDecision: Long = 0,
    /** Kinds of the last decisions, so that they do not repeat. */
    val past: List<DecisionKind> = emptyList(),
    val promises: List<Promise> = emptyList(),
    /** Part of the usual price the clients pay, until the given second. */
    val tariff: Double = 1.0,
    val tariffUntil: Long = 0
)

object Staff {
    const val NAMES = 24
    const val MAX = 10
    const val DECISION_GAP = 150L

    fun worker(w: World, id: Int): Worker? = w.company.staff.firstOrNull { it.id == id }
    fun update(w: World, id: Int, f: (Worker) -> Worker): World = w.copy(company = w.company.copy(staff = w.company.staff.map { if (it.id == id) f(it) else it }))
    fun wages(w: World): Double = w.company.staff.sumOf { it.pay }
    fun tariff(w: World): Double = if (w.company.tariffUntil > w.time) w.company.tariff else 1.0

    /** How much of a job somebody does in a second. */
    fun speed(worker: Worker, kind: JobKind): Double = worker.skill * (if (worker.role == kind.role || worker.role == Role.FOUNDER) 1.0 else 0.35) * if (worker.energy < 20) 0.5 else 1.0

    /** How much sooner people hear about the provider. */
    fun fame(w: World): Double = 1 + w.company.staff.filter { it.role == Role.SALES && it.isHere(w) }.sumOf { 0.6 * it.skill }

    fun payFor(skill: Double): Double = Math.round((0.15 + skill * 0.75) * 100) / 100.0
    fun hirePrice(a: Worker): Double = Math.round(a.pay * 60).toDouble()

    private fun applicants(w: World, random: Random): List<Worker> {
        val taken = w.company.staff.map { it.name }.toSet()
        return listOf(Role.FITTER, Role.ENGINEER, Role.SALES).mapIndexed { i, r -> (0.25 + random.nextInt(13) * 0.05).let { s -> Worker(w.nextId + i, (1 until NAMES).filter { it !in taken }.let { l -> l[(random.nextInt(l.size / 3) + i * (l.size / 3)).coerceAtMost(l.size - 1)] }, r, s, payFor(s)) } }
    }

    fun hire(w: World, id: Int): Turn {
        val a = w.company.applicants.firstOrNull { it.id == id } ?: return Turn(w, Problem.GONE)
        if (w.company.staff.size >= MAX) return Turn(w, Problem.FULL)
        if (w.money < hirePrice(a)) return Turn(w, Problem.NO_MONEY)
        return Turn(w.copy(money = w.money - hirePrice(a), company = w.company.copy(staff = w.company.staff + a, applicants = w.company.applicants - a)))
    }

    fun fire(w: World, id: Int): Turn = if (worker(w, id)?.role.let { it == null || it == Role.FOUNDER }) Turn(w, Problem.GONE) else Turn(leave(w, id))
    private fun leave(w: World, id: Int): World = w.copy(company = w.company.copy(staff = w.company.staff.filter { it.id != id }, jobs = w.company.jobs.map { if (it.worker == id) it.copy(worker = null) else it }))

    /** Sends somebody to a job; who was there stops. */
    fun assign(w: World, job: Int, worker: Int): World = w.copy(company = w.company.copy(jobs = w.company.jobs.map { if (it.id == job) it.copy(worker = worker) else if (it.worker == worker) it.copy(worker = null) else it }))
    /** Does a job before the others. */
    fun first(w: World, job: Int): World = w.copy(company = w.company.copy(jobs = w.company.jobs.sortedBy { if (it.id == job) 0 else 1 }))

    /** Seconds until the job is done, null while nobody does it. */
    fun left(w: World, j: Job): Int? = worker(w, j.worker ?: return null)?.let { Math.ceil((j.work - j.done) / speed(it, j.kind)).toInt() }

    fun add(w: World, kind: JobKind, target: Int, place: Int, work: Double, isPole: Boolean = false): World =
        if (w.company.jobs.any { it.kind == kind && it.target == target && (kind != JobKind.TIDY || it.place == place) }) w
        else w.copy(nextId = w.nextId + 1, company = w.company.copy(jobs = w.company.jobs + Job(w.nextId, kind, target, place, work, isPole = isPole)))

    /** One second of everybody's work. */
    fun tick(w0: World, report: Report, news: MutableList<News>, random: Random): World {
        var w = w0
        if (w.time % World.DAY == 1L || w.company.applicants.isEmpty() && w.time % 60 == 1L) w = w.copy(company = w.company.copy(applicants = applicants(w, random)), nextId = w.nextId + 3)
        w = work(w, news, random)
        w.company.staff.filter { it.role != Role.FOUNDER && it.mood < 0.08 }.forEach { p -> news += News(News.Kind.QUIT, p.name); w = leave(w, p.id) }
        w = keep(w, report, news)
        if (w.company.decision == null && w.time % 15 == 0L && w.time - w.company.lastDecision >= DECISION_GAP && w.earned > 400) Decisions.next(w, report, random)?.let { d -> w = w.copy(company = w.company.copy(decision = d, lastDecision = w.time)); news += News(News.Kind.DECISION) }
        return w
    }

    /** In a task of the stand people work six times faster and nothing else happens. */
    fun drill(w0: World): World { var w = w0; repeat(6) { w = work(w, mutableListOf(), Random(1)) }; return w }

    private fun work(w0: World, news: MutableList<News>, random: Random): World {
        var w = w0
        // Free hands take the first job of their kind; a job nobody can do waits for somebody else.
        w.company.jobs.filter { it.worker == null }.forEach { j ->
            val busy = w.company.jobs.mapNotNull { it.worker }.toSet()
            val free = w.company.staff.filter { it.id !in busy && it.isHere(w) }
            (free.filter { it.role == j.kind.role || it.role == Role.FOUNDER }.maxByOrNull { speed(it, j.kind) })?.let { w = assign(w, j.id, it.id) }
        }
        val at = w.company.jobs.mapNotNull { j -> j.worker?.let { it to j } }.toMap()
        w = w.copy(company = w.company.copy(
            jobs = w.company.jobs.map { j -> val who = j.worker?.let { worker(w, it) }; if (who == null || !who.isHere(w)) j.copy(worker = null) else j.copy(done = j.done + speed(who, j.kind)) },
            staff = w.company.staff.map { p ->
                val job = at[p.id]
                if (p.role == Role.FOUNDER) p.copy(skill = (p.skill + if (job != null) 0.00005 else 0.0).coerceAtMost(0.8))
                else if (job != null || p.role == Role.SALES) p.copy(energy = (p.energy - if (p.role == Role.SALES) 0.05 else 0.3).coerceAtLeast(0.0), skill = (p.skill + 0.00025).coerceAtMost(1.0), mood = (p.mood - if (p.energy < 20) 0.002 else 0.0).coerceAtLeast(0.0))
                else p.copy(energy = (p.energy + 0.25).coerceAtMost(100.0), mood = (p.mood + 0.0002).coerceAtMost(1.0))
            }
        ))
        w.company.jobs.filter { it.done >= it.work }.forEach { w = finish(w, it, random); news += News(News.Kind.JOB_DONE, it.target, job = it) }
        return w
    }

    private fun finish(w: World, j: Job, random: Random): World {
        val who = j.worker?.let { worker(w, it) }
        // A novice makes a bad splice and leaves the cords as they fall.
        val isClumsy = who != null && who.skill < 0.5 && random.nextDouble() < 0.9 - who.skill
        val done = w.copy(company = w.company.copy(jobs = w.company.jobs.filter { it.id != j.id }))
        return when (j.kind) {
            JobKind.CHANNEL -> if (!isClumsy) done else add(done.copy(wires = done.wires.map { if (it.id == j.target) it.copy(isFlawed = true) else it }), JobKind.SPLICE, j.target, j.place, 25.0)
            JobKind.SPLICE -> done.copy(wires = done.wires.map { if (it.id == j.target) it.copy(isFlawed = false) else it })
            JobKind.RUN -> {
                val seats = Floor.root(done, j.place)?.hall?.outlets?.getOrNull(j.target)?.seats ?: 0
                val ready = done.copy(places = done.places.map { p -> if (p.id == j.place) p.copy(runs = p.runs.map { if (it.outlet == j.target) it.copy(isReady = true) else it }, laid = p.laid + (j.target to Cable.DIRECT)) else p },
                    groups = done.groups.map { g -> if (done.block(g.block)?.let { it.place == j.place && it.segment == Segment.OFFICE } == true) g.copy(count = g.count + seats) else g })
                Provider.spreadOut(Rack.settle(ready, j.place) ?: ready, j.place).let { s -> if (!isClumsy) s else s.copy(wires = s.wires.map { x -> if (x.ports.size > 1 && s.block(x.a.block)?.place == j.place) x.copy(isLoose = true) else x }) }
            }
            JobKind.TIDY -> done.copy(wires = done.wires.map { x -> if (x.link == Link.LOCAL && done.block(x.a.block)?.place == j.place) x.copy(isLoose = false) else x })
            JobKind.CUT -> done.copy(cuts = done.cuts.filter { it.street != j.target || it.isPole != j.isPole })
            JobKind.CORD -> done.copy(events = done.events.filter { it.kind != EventKind.PULLED || it.target != j.target })
        }
    }

    /** What was promised comes true. */
    private fun keep(w0: World, report: Report, news: MutableList<News>): World {
        var w = w0
        val (due, later) = w.company.promises.partition { it.at <= w.time }
        if (due.isEmpty()) return w
        w = w.copy(company = w.company.copy(promises = later))
        due.forEach { p ->
            when (p.kind) {
                Promise.Kind.CUT -> w = tear(w, p.target, false).also { news += News(News.Kind.TORN, p.target) }
                Promise.Kind.GUARANTEE -> {
                    val isKept = w.blocks.filter { it.type == BlockType.SUBSCRIBERS && it.segment == Segment.OFFICE && !w.isSite(it.place) }.all { Service.of(w, report, it).quality > 0.85 }
                    w = pay(w, if (isKept) p.sum else -p.sum); news += News(if (isKept) News.Kind.KEPT else News.Kind.BROKEN, sum = p.sum)
                }
                Promise.Kind.SPARE -> {
                    val isKept = hasSpare(w, p.target)
                    w = pay(w, if (isKept) p.sum else -p.sum / 2); news += News(if (isKept) News.Kind.KEPT else News.Kind.BROKEN, sum = if (isKept) p.sum else p.sum / 2)
                }
                Promise.Kind.BURN -> w.blocks.filter { it.type.isBoard && it.place == p.target }.maxByOrNull { b -> w.wires.filter { Lines.board(w, it)?.id == b.id }.sumOf { it.ports.size } }?.let { b -> w = w.copy(events = w.events + Event(EventKind.BURN, w.time + 1, w.time + 5, b.id, 3.0)) }
            }
        }
        return w
    }

    /** Two cables of a point leave it through different streets and never lie together. */
    fun hasSpare(w: World, place: Int): Boolean {
        val own = w.wires.filter { x -> x.link == Link.FIBRE && Streets.isCity(w, x) && listOf(x.a, x.b).any { w.block(it.block)?.place == place } }.map { x -> Streets.streets(x.path).map { it to x.isPole }.toSet() }
        return own.indices.any { a -> own.indices.any { b -> a < b && own[a].none { it in own[b] } } }
    }

    internal fun pay(w: World, sum: Double): World = w.copy(money = (w.money + sum).coerceAtLeast(0.0), earned = w.earned + sum.coerceAtLeast(0.0))

    /** Tears a street. People have to mend it; a tangle and nothing else makes it longer. */
    fun tear(w: World, street: Int, isPole: Boolean): World = if (w.cuts.any { it.street == street && it.isPole == isPole }) w else
        add(w.copy(cuts = w.cuts + Cut(street, isPole, w.time)), JobKind.CUT, street, 0, if (isPole) 14.0 else 30.0, isPole)
}

object Decisions {
    private fun street(w: World, isPole: Boolean): Int? = w.wires.filter { it.link == Link.FIBRE && it.isPole == isPole && Streets.isCity(w, it) }.flatMap { Streets.streets(it.path) }.firstOrNull { s -> w.cuts.none { it.street == s } }

    /** What the network and the people give a reason for now. */
    fun next(w: World, report: Report, random: Random): Decision? {
        val c = w.company
        val own = c.staff.filter { it.role != Role.FOUNDER && it.isHere(w) }
        val income = Money.of(w, report).income
        fun sum(seconds: Int, least: Int) = (Math.round(maxOf(least.toDouble(), income * seconds) / 5) * 5).toDouble()
        val points = w.onMap.filter { it.kind != PlaceKind.CLIENT }
        val list = buildList {
            own.firstOrNull { it.energy < 15 }?.let { add(Decision(DecisionKind.TIRED, it.id, 30.0)) }
            if (c.jobs.any { it.kind == JobKind.CUT && it.done < it.work / 2 }) add(Decision(DecisionKind.NIGHT, c.jobs.first { it.kind == JobKind.CUT }.id, sum(45, 60)))
            w.orders.firstOrNull { it.hall != null && it.place != null && it.deadline in 1..w.time }?.let { add(Decision(DecisionKind.DEADLINE, it.id, it.money * 0.15)) }
            own.firstOrNull { it.skill - it.paidSkill > 0.1 }?.let { add(Decision(DecisionKind.RAISE, it.id, 60.0)) }
            Streets.shared(w).keys.firstOrNull { s -> w.cuts.none { it.street == s } }?.let { add(Decision(DecisionKind.SHARED, it, sum(40, 80))) }
            points.firstOrNull { Cords.mess(w, it.id) > 0.3 }?.let { add(Decision(DecisionKind.INSPECTOR, it.id, sum(25, 40))) }
            points.firstOrNull { p -> Heat.of(w, p.id).values.any { it > Heat.LIMIT - 5 } }?.let { add(Decision(DecisionKind.HOT, it.id, GearKind.FAN.price * 1.5)) }
            if (size > 0) return@buildList
            street(w, false)?.let { add(Decision(DecisionKind.DIGGERS, it, sum(20, 40))) }
            street(w, true)?.let { add(Decision(DecisionKind.POLES, it, sum(30, 50))) }
            if (w.groups.sumOf { it.count } > 60) add(Decision(DecisionKind.RIVAL, 0, sum(90, 80)))
            if (w.blocks.any { it.segment == Segment.OFFICE && it.peer == null && !w.isSite(it.place) && (report.lines[it.id]?.served ?: 0.0) > 0 }) add(Decision(DecisionKind.GUARANTEE, 0, sum(120, 150)))
            own.filter { it.skill > 0.55 }.maxByOrNull { it.skill }?.let { add(Decision(DecisionKind.POACH, it.id, 50.0)) }
            own.filter { it.skill < 0.7 }.minByOrNull { it.skill }?.let { add(Decision(DecisionKind.COURSE, it.id, 110.0)) }
            if (own.isNotEmpty()) add(Decision(DecisionKind.CONFERENCE, own.first().id, 70.0))
            if (Research.FIBRE in w.research) points.firstOrNull()?.let { p -> val a = Streets.of(p); Streets.near(a).map { Streets.street(a, it) }.firstOrNull { it !in w.ducts }?.let { add(Decision(DecisionKind.JOINT, it, 90.0)) } }
            points.firstOrNull { p -> p.kind != PlaceKind.CABINET && w.wires.any { x -> x.link == Link.FIBRE && Streets.isCity(w, x) && listOf(x.a, x.b).any { w.block(it.block)?.place == p.id } } && !Staff.hasSpare(w, p.id) }?.let { add(Decision(DecisionKind.SPARE, it.id, sum(200, 300))) }
        }
        return list.filter { it.kind !in c.past || it.kind == DecisionKind.DEADLINE }.let { l -> l.firstOrNull { it.kind.ordinal < 2 || it.kind == DecisionKind.DEADLINE } ?: l.randomOrNull(random) }
    }

    /** What an option costs at once. */
    fun price(w: World, d: Decision, option: Int): Double = when (d.kind to option) {
        DecisionKind.RAISE to 2, DecisionKind.TIRED to 2, DecisionKind.DIGGERS to 0, DecisionKind.SHARED to 0, DecisionKind.RIVAL to 2, DecisionKind.COURSE to 0, DecisionKind.HOT to 0, DecisionKind.JOINT to 0,
        DecisionKind.CONFERENCE to 0, DecisionKind.POLES to 0, DecisionKind.NIGHT to 1, DecisionKind.INSPECTOR to 1, DecisionKind.DEADLINE to 0 -> d.sum
        else -> 0.0
    }

    /** Does what the player has chosen. */
    fun choose(w0: World, option: Int): Turn {
        val d = w0.company.decision ?: return Turn(w0, Problem.GONE)
        val price = price(w0, d, option)
        if (w0.money < price) return Turn(w0, Problem.NO_MONEY)
        val w = w0.copy(money = w0.money - price, company = w0.company.copy(decision = null, lastDecision = w0.time, past = (w0.company.past + d.kind).takeLast(5)))
        fun who(f: (Worker) -> Worker) = Staff.update(w, d.target, f)
        fun promise(kind: Promise.Kind, seconds: Int, target: Int = d.target, sum: Double = d.sum, from: World = w) = from.copy(company = from.company.copy(promises = from.company.promises + Promise(kind, w.time + seconds, target, sum)))
        fun moods(add: Double) = w.copy(groups = w.groups.map { it.copy(mood = (it.mood + add).coerceIn(0.0, 1.0)) })
        return Turn(when (d.kind) {
            DecisionKind.RAISE -> when (option) { 0 -> who { it.copy(pay = Staff.payFor(it.skill) * 1.05, mood = 0.9, paidSkill = it.skill) }; 1 -> who { it.copy(mood = it.mood - 0.35, paidSkill = it.skill) }; else -> who { it.copy(mood = (it.mood + 0.1).coerceAtMost(1.0), paidSkill = it.skill - 0.05) } }
            DecisionKind.TIRED -> when (option) { 0 -> who { it.copy(energy = 100.0, mood = (it.mood + 0.1).coerceAtMost(1.0), awayUntil = w.time + 150) }; 1 -> who { it.copy(energy = it.energy + 15, mood = it.mood - 0.3) }; else -> who { it.copy(energy = it.energy + 30) } }
            DecisionKind.DIGGERS -> if (option == 0) w else promise(Promise.Kind.CUT, 45)
            DecisionKind.SHARED -> when (option) { 0 -> w; 1 -> promise(Promise.Kind.CUT, 300); else -> promise(Promise.Kind.CUT, 60) }
            DecisionKind.RIVAL -> when (option) { 0 -> moods(0.1).let { it.copy(company = it.company.copy(tariff = 0.88, tariffUntil = w.time + World.DAY)) }; 1 -> w.copy(groups = w.groups.map { it.copy(count = it.count * 0.9) }); else -> moods(0.15) }
            DecisionKind.GUARANTEE -> if (option == 0) promise(Promise.Kind.GUARANTEE, 300) else w
            DecisionKind.POACH -> when (option) { 0 -> who { it.copy(pay = it.pay * 1.4, mood = 0.95) }; 1 -> if ((Staff.worker(w, d.target)?.mood ?: 0.0) >= 0.7) w else Staff.fire(w, d.target).world; else -> Staff.fire(w, d.target).world }
            DecisionKind.COURSE -> if (option == 0) who { it.copy(skill = (it.skill + 0.15).coerceAtMost(1.0), paidSkill = it.skill + 0.1, awayUntil = w.time + 90, mood = (it.mood + 0.1).coerceAtMost(1.0)) } else w
            DecisionKind.HOT -> if (option == 0) w.copy(nextId = w.nextId + 1, places = w.places.map { p -> if (p.id == d.target) p.copy(gear = p.gear + Gear(w.nextId, GearKind.FAN, 0)) else p }) else promise(Promise.Kind.BURN, 60)
            DecisionKind.JOINT -> if (option == 0) w.copy(ducts = w.ducts + d.target) else w
            DecisionKind.CONFERENCE -> if (option == 0) who { it.copy(awayUntil = w.time + 90, mood = (it.mood + 0.15).coerceAtMost(1.0)) }.let { it.copy(points = it.points + 30) } else w
            DecisionKind.POLES -> when (option) { 0 -> w; 1 -> intoDucts(w, d.target); else -> Staff.tear(w, d.target, true) }
            DecisionKind.NIGHT -> when (option) { 0 -> w.company.jobs.firstOrNull { it.id == d.target }?.let { j -> w.copy(company = w.company.copy(jobs = w.company.jobs.map { if (it.id == j.id) it.copy(done = it.done + it.work * 0.5) else it }, staff = w.company.staff.map { if (it.id == j.worker && it.role != Role.FOUNDER) it.copy(energy = (it.energy - 35).coerceAtLeast(0.0), mood = it.mood - 0.1) else it })) } ?: w
                1 -> w.copy(company = w.company.copy(jobs = w.company.jobs.map { if (it.id == d.target) it.copy(done = it.work) else it })); else -> moods(-0.1) }
            DecisionKind.INSPECTOR -> when (option) { 0 -> Staff.first(Staff.add(w, JobKind.TIDY, 0, d.target, 20.0), w.nextId); 1 -> w; else -> promise(Promise.Kind.BURN, 90) }
            DecisionKind.DEADLINE -> if (option == 0) w.copy(orders = w.orders.map { if (it.id == d.target) it.copy(deadline = w.time + 400) else it }) else w.copy(orders = w.orders.filter { it.id != d.target })
            DecisionKind.SPARE -> if (option == 0) promise(Promise.Kind.SPARE, 900) else w
        })
    }

    /** Cables of a street go from the poles into ducts, where there are ducts. */
    private fun intoDucts(w: World, street: Int): World = w.copy(wires = w.wires.map { x ->
        if (!x.isPole || street !in Streets.streets(x.path)) x else Streets.way(w, x.path.first(), x.path.last(), false)?.let { x.copy(isPole = false, path = it) } ?: x
    }).let { n -> if (n.wires == w.wires) Staff.tear(w, street, true) else n.copy(money = (n.money - 120).coerceAtLeast(0.0)) }
}
