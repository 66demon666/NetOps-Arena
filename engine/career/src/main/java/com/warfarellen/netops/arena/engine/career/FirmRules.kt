package com.warfarellen.netops.arena.engine.career

/** What the player does as an owner: buys nodes, wires them, looks for people and gives them work. */

const val RECRUIT_HOURS = 2
private const val RECRUIT_MONEY = 2
const val MAX_CANDIDATES = 3
/** From these numbers on a person can lead others. */
const val HEAD_SKILL = 55
const val HEAD_TRUST = 45

fun CareerEngine.canBuy(s: CareerState, id: String): Boolean = s.isRunning && !s.has(id) && (Gear.of(id)?.let { it.price <= s.money } ?: (hasHours(s, 1) && Firm.shop.any { it.node.id == id && it.price <= s.money } && (id == "my_router" || s.has("my_router"))))
fun CareerEngine.buy(state: CareerState, id: String, title: String): Tick =
    if (!canBuy(state, id)) Tick(state, emptyList()) else step(state, title, if (Gear.of(id) != null) 0 else 1, Gear.of(id)?.price ?: Firm.of(id)!!.price) { s, log -> apply(s, Effect.Buy(id), log) }

fun CareerEngine.hoursForBase(s: CareerState, net: Net): Int = (s.base.changesTo(net.within(Firm.world(s, net))).size + 1) / 2

/** New wiring of the own network. Nobody but the player is hurt by a mistake here: a node just gives nothing. */
fun CareerEngine.rebuildBase(state: CareerState, net: Net, title: String): Tick {
    val world = Firm.world(state, net)
    val plan = net.within(world)
    val changes = state.base.changesTo(plan)
    val price = changes.sumOf { priceOf(it) }
    if (changes.isEmpty() || price > state.money || Firm.overfull(state, plan).isNotEmpty()) return Tick(state, emptyList())
    val view = NetView.of(world, plan)
    return step(state, title, hoursForBase(state, net), price) { s, _ -> s.copy(base = plan) to changes.map { view.shown(it) } }
}

/** Repair or a new one in place of a worn one, for a part of the price. */
fun CareerEngine.renewPrice(s: CareerState, id: String): Int = ((Gear.of(id)?.price ?: Firm.of(id)?.price ?: 0) * (if (s[id]?.isUp == false) 5 else 3) / 10).coerceAtLeast(2)
fun CareerEngine.canRenew(s: CareerState, id: String): Boolean = s.isRunning && s[id]?.let { (it.kind == EntityKind.OWN || it.kind == EntityKind.TOOL) && (!it.isUp || it[Stat.CONDITION] < 80) } == true && s.money >= renewPrice(s, id) && hasHours(s, 1)
fun CareerEngine.renew(state: CareerState, id: String, title: String): Tick =
    if (!canRenew(state, id)) Tick(state, emptyList()) else step(state, title, 1, renewPrice(state, id)) { s, log ->
        val (a, up) = if (state[id]!!.isUp) s to emptyList() else apply(s, Effect.Power(id, true), log)
        val (b, fresh) = apply(a, Effect.SetTo(id, Stat.CONDITION, 100), log)
        b to up + fresh
    }

fun CareerEngine.canRecruit(s: CareerState): Boolean = s.isRunning && s.candidates.size < MAX_CANDIDATES && s.money >= RECRUIT_MONEY && hasHours(s, RECRUIT_HOURS) && Firm.people.any { p -> !s.has(p.id) && "hired:${p.id}" !in s.facts && s.candidates.none { it.id == p.id } }
fun CareerEngine.recruit(state: CareerState, title: String): Tick =
    if (!canRecruit(state)) Tick(state, emptyList()) else step(state, title, RECRUIT_HOURS, RECRUIT_MONEY) { s, log -> apply(s, Effect.Candidate("any"), log) }

/** The first day is paid at once, so that people are not hired by the dozen without money. */
fun CareerEngine.canHire(s: CareerState, c: Candidate): Boolean = s.isRunning && s.money >= c.salary * 2 && hasHours(s, 1)
fun CareerEngine.hire(state: CareerState, id: String, dept: Dept, title: String): Tick {
    val c = state.candidates.firstOrNull { it.id == id }?.takeIf { canHire(state, it) } ?: return Tick(state, emptyList())
    return step(state, title, 1, c.salary) { s, log ->
        val (a, joined) = apply(s, Effect.Hire(id), log)
        val (b, seated) = apply(a, Effect.Assign(id, dept, isHead = false), log)
        b to joined + seated
    }
}
fun CareerEngine.refuse(state: CareerState, id: String): Tick = Tick(state.copy(candidates = state.candidates.filter { it.id != id }), emptyList())

/** Parting costs three days of pay, and those who stay notice it. */
fun CareerEngine.canDismiss(s: CareerState, id: String): Boolean = s.isRunning && s[id]?.let { it.kind == EntityKind.STAFF && it[Stat.SALARY] > 0 && s.money >= it[Stat.SALARY] * 3 } == true && hasHours(s, 1)
fun CareerEngine.dismiss(state: CareerState, id: String, title: String): Tick {
    if (!canDismiss(state, id)) return Tick(state, emptyList())
    return step(state, title, 1, state[id]!![Stat.SALARY] * 3) { s, log ->
        val mates = s.roles[id]?.let { d -> Firm(s).staff(d).map { it.id } }.orEmpty() - id
        var now = s
        val shown = mutableListOf<Shown>()
        (listOf(Effect.Remove(id)) + mates.map { Effect.Change(it, Stat.TRUST, -5) }).forEach { e -> apply(now, e, log).let { (n, w) -> now = n; shown += w } }
        now to shown
    }
}

fun CareerEngine.assign(state: CareerState, id: String, dept: Dept?, title: String): Tick =
    if (!state.isRunning || state[id]?.kind != EntityKind.STAFF || state.roles[id] == dept) Tick(state, emptyList()) else step(state, title, 0) { s, log -> apply(s, Effect.Assign(id, dept, isHead = false), log) }

/** A head needs somebody to lead, and the others must believe in them. The pay grows with the duties. */
fun CareerEngine.canPromote(s: CareerState, id: String): Boolean = canLead(s, id) && hasHours(s, 1)
fun CareerEngine.canLead(s: CareerState, id: String): Boolean = s.isRunning && s[id]?.let { p ->
    val d = s.roles[id] ?: return@let false
    s.heads[d] != id && p[Stat.SKILL] >= HEAD_SKILL && p[Stat.TRUST] >= HEAD_TRUST && Firm(s).staff(d).size >= 2
} == true
fun CareerEngine.promote(state: CareerState, id: String, title: String): Tick =
    if (!canPromote(state, id)) Tick(state, emptyList()) else step(state, title, 1) { s, log -> apply(s, Effect.Assign(id, s.roles[id], isHead = true), log) }

// ---------- jobs in other hands ----------

/** Fitters who have nothing to do now. */
fun CareerEngine.freeFitters(s: CareerState): List<Entity> = Firm(s).staff(Dept.INSTALL).filter { p -> s.jobs.none { it.worker == p.id } }

fun CareerEngine.workerChance(s: CareerState, worker: Entity, plan: JobPlan): Int =
    (worker[Stat.SKILL] + 30 - 14 * (plan.level - 1) + (if (Firm(s).isEquipped(Dept.INSTALL)) 10 else 0) - if (worker[Stat.STRESS] > 70) 15 else 0).coerceIn(10, 95)

fun CareerEngine.canDelegate(s: CareerState, job: Job): Boolean = s.isRunning && job.worker == null && job.asked == 0 && freeFitters(s).isNotEmpty()
fun CareerEngine.delegate(state: CareerState, id: Int, worker: String): Tick {
    val job = state.jobs.firstOrNull { it.id == id }?.takeIf { canDelegate(state, it) && freeFitters(state).any { w -> w.id == worker } } ?: return Tick(state, emptyList())
    val ready = due(state.time, job.of.hours * 2.0 + 1)
    return Tick(state.copy(jobs = state.jobs.map { if (it.id == id) it.copy(isTaken = true, worker = worker, until = ready) else it }), emptyList())
}
