package com.warfarellen.netops.arena.engine.career

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.DAY
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.HOUR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirmTest {
    private val engine = CareerEngine()
    private fun start(seed: Long = 1) = engine.start(seed, 20_000L * DAY + 9 * HOUR).copy(nextEventAt = 1000 * DAY)
    private fun CareerState.with(id: String, stat: Stat, value: Int) = copy(entities = entities.map { if (it.id == id) it.with(stat, value) else it })
    private fun rich(seed: Long = 1) = start(seed).with("company", Stat.MONEY, 500)
    private fun CareerState.act(vararg effects: String) = effects.fold(this) { s, e -> engine.apply(s, Effect.parse(e)!!, 0).first }
    /** All of it takes more than one day; the tests are not about that. */
    private fun CareerState.rested() = with("me", Stat.HOURS, 24)
    private fun hired(s: CareerState, id: String, d: Dept) = s.rested().act("candidate:$id").let { engine.hire(it, id, d, "x").state }

    /** One way to wire everything: a VLAN for the closed servers, one for the sites. */
    private val wiring = "wire:my_router-my_switch, wire:my_desk-my_switch, wire:my_phone-my_switch, wire:my_lab-my_switch, wire:my_backup-my_switch, wire:my_monitor-my_switch, wire:my_hosting-my_router, " +
        "wire:my_install-my_switch, wire:my_support-my_switch, wire:my_sales-my_switch, vlan:my_lab@20, vlan:my_backup@20, close:0-20, vlan:my_hosting@30, close:1-30, close:20-30"
    private fun wired(s: CareerState): CareerState = wire(s.rested())
    /** Honestly: only with the hours that are left. */
    private fun wire(s: CareerState): CareerState {
        val world = Firm.world(s, s.base)
        val net = wiring.split(", ").fold(Net()) { n, c -> n.with(NetChange.parse(c)!!, world) }.within(world)
        return engine.rebuildBase(s, net, "x").state
    }
    private fun full(seed: Long = 1) = wired(Firm.shop.fold(rich(seed)) { s, n -> engine.buy(s.rested(), n.node.id, "x").state })

    @Test
    fun `nodes give nothing until they are wired, and all of them can work together`() {
        var s = engine.buy(rich(), "my_router", "x").state
        assertTrue("the first one is plugged in by itself", Firm(s).works("my_router"))
        assertEquals("advice is given from the desk", Growth.hours(rich(), JobPlan.of("help_nat")!!) - 1, Growth.hours(s, JobPlan.of("help_nat")!!))
        s = engine.buy(s, "my_hosting", "x").state
        assertFalse(Firm(s).works("my_hosting"))
        val open = engine.rebuildBase(s, s.base.copy(cables = s.base.cables + ("my_hosting" to "my_router")), "x").state
        assertFalse("a hacked site would reach the desk", Firm(open).works("my_hosting"))
        assertTrue("base:reach my_hosting my_desk".let { Condition.parse(it)!!.holds(open) })
        val all = full()
        Firm.shop.forEach { n -> assertEquals(n.node.id, emptyList<String>(), Firm(all).check(n.node.id).filter { !it.second }.map { it.first.text }); assertTrue(Firm(all).works(n.node.id)) }
        assertTrue("nobody hosts with a stranger", Firm(all).day.none { it.first == DayMoney.HOSTING })
        assertTrue(Firm(all.copy(fame = 7)).day.contains(DayMoney.HOSTING to 2))
        assertEquals(0, engine.mistakeCost(all))
        assertTrue(engine.mistakeCost(rich()) > 0)
        assertFalse(Firm(all.act("down:my_hosting")).works("my_hosting"))
        assertEquals(all, CareerCodec.decode(CareerCodec.encode(all)))
    }

    @Test
    fun `sockets run out`() {
        var s = listOf("my_router", "my_phone", "my_lab", "my_monitor").fold(rich()) { s, id -> engine.buy(s, id, "x").state }
        val net = s.base.copy(cables = s.base.cables + setOf("my_phone" to "my_router", "my_lab" to "my_router", "my_monitor" to "my_router"))
        assertEquals(listOf("my_router"), Firm.overfull(s, net).map { it.node.id })
        assertEquals(s, engine.rebuildBase(s, net, "x").state)
    }

    @Test
    fun `people work at full strength only with their tools`() {
        val bare = hired(rich(), "emp_gleb", Dept.INSTALL)
        assertEquals(Dept.INSTALL, bare.roles["emp_gleb"])
        val well = hired(full(), "emp_gleb", Dept.INSTALL).let(::wired)
        assertTrue(Firm(well).isEquipped(Dept.INSTALL) && !Firm(bare).isEquipped(Dept.INSTALL))
        assertEquals(2.0, Firm(well).power(Dept.INSTALL) / well["emp_gleb"]!![Stat.SKILL] / (Firm(bare).power(Dept.INSTALL) / bare["emp_gleb"]!![Stat.SKILL]), 0.01)
        assertTrue("the pay is worth it only with the tools", Firm(well).day.sumOf { it.second } > Firm(bare).day.sumOf { it.second })
        assertEquals(well, CareerCodec.decode(CareerCodec.encode(well)))
        val gone = engine.dismiss(well, "emp_gleb", "x").state
        assertTrue(gone.roles.isEmpty() && !gone.has("emp_gleb"))
        assertNull("nobody comes twice", runCatching { gone.act("candidate:emp_gleb") }.getOrNull())
    }

    @Test
    fun `a head needs skill, trust and people`() {
        var s = hired(full(), "emp_gleb", Dept.INSTALL).with("emp_gleb", Stat.TRUST, 60)
        assertFalse("nobody to lead", engine.canLead(s, "emp_gleb"))
        s = hired(s, "emp_kira", Dept.INSTALL)
        assertFalse(engine.canLead(s, "emp_kira"))
        val led = engine.promote(s.rested(), "emp_gleb", "x").state
        assertEquals("emp_gleb", led.heads[Dept.INSTALL])
        assertTrue(Firm(led).power(Dept.INSTALL) > Firm(s).power(Dept.INSTALL) && Firm(led).salaries == Firm(s).salaries + 1)
        assertTrue(engine.assign(led, "emp_gleb", Dept.SALES, "x").state.heads.isEmpty())
    }

    @Test
    fun `a fitter does the job alone`() {
        val s = hired(full(), "emp_lev", Dept.INSTALL).act("offer:flower_shop")
        val given = engine.delegate(s, s.jobs.single().id, "emp_lev").state
        assertTrue(engine.freeFitters(given).isEmpty())
        assertEquals(given, CareerCodec.decode(CareerCodec.encode(given)))
        val ends = (1L..100L).map { seed -> given.copy(seed = seed).let { engine.tick(it, engine.wallOf(it, it.jobs.single().until) + 1, 0) } }
        assertTrue(ends.all { it.state.jobs.isEmpty() && it.happenings.any { h -> h.kind == Happening.Kind.JOB_DONE } })
        assertTrue(ends.count { it.state.jobsDone == 1 } in 75..99)
    }

    @Test
    fun `the support answers what the player has not`() {
        fun ignored(s: CareerState) = (1L..60L).count { seed ->
            val now = s.copy(seed = seed, open = listOf(OpenEvent(900, "life_rival", s.time, s.time + HOUR)), nextId = 901)
            engine.tick(now, now.lastWall + HOUR + 1, 0).state.log.last { it.event == 900 }.kind == LogEntry.Kind.IGNORED
        }
        val alone = full()
        val helped = wired(hired(hired(alone, "emp_zoya", Dept.SUPPORT), "emp_asya", Dept.SUPPORT))
        assertEquals(60, ignored(alone))
        assertTrue("${ignored(helped)}", ignored(helped) < 15)
    }

    @Test
    fun `the model drives the own network and the people, but not the purse`() {
        val s = hired(full(), "emp_gleb", Dept.INSTALL)
        listOf("down:my_lab", "my_lab.condition-20", "unwire:my_lab-my_switch", "vlan:my_lab@40", "candidate:any", "assign:emp_gleb@sales", "emp_gleb.salary+1", "emp_gleb.stress+10", "offer:any").forEach { assertNull(it, Director.problem(s, Effect.parse(it)!!)) }
        listOf("buy:my_lab", "hire:emp_vera", "head:emp_gleb@install", "wire:my_lab-my_router", "assign:boss@sales").forEach { assertNotNull(it, Director.problem(s, Effect.parse(it)!!)) }
        val text = Director.actions(s, EventBank.builtIn)
        assertTrue("my_lab" in text && "works in install" in text)
    }

    private val hand = CareerEngineTest()

    /** An owner who does jobs, buys and hires with what is left. */
    private fun own(seed: Long, days: Int): Pair<CareerState, Int> {
        var s = engine.start(seed, 20_000L * DAY + 9 * HOUR)
        val random = Random(seed)
        val order = listOf("my_router", "my_switch", "my_lab", "my_phone", "my_monitor", "my_hosting", "my_backup")
        val staff = Dept.entries
        repeat(days * 24) {
            if (!s.isRunning) return s to s.day
            s.open.forEach { o ->
                val e = engine.event(s, o)!!
                val can = e.choices.indices.filter { i -> engine.block(s, e.choices[i]) == null }
                // A work can be out of reach while something else is down: then the next best answer.
                val calm = if (NetView.of(s, s.net).hasLoop()) s.act("unloop") else s
                if (s.open.any { it.uid == o.uid }) can.sortedByDescending { hand.value(s.copy(open = listOf(o)), it) }.asSequence()
                    .mapNotNull { i -> try { hand.act(calm, o.uid, i) } catch (_: AssertionError) { null } }.firstOrNull()?.let { s = it }
            }
            if (!engine.isNight(s.time) && s.isRunning && s["me"]!![Stat.HOURS] >= 3) {
                s = engine.studied(s, random, 80)
                s = wire(s)
                order.firstOrNull { !s.has(it) }?.let { id -> if (s.money > Firm.of(id)!!.price + 15) s = wire(engine.buy(s, id, "x").state) }
                s.of(EntityKind.OWN).forEach { if (!it.isUp || it[Stat.CONDITION] < 40) s = engine.renew(s, it.id, "x").state }
                if (s.has("my_lab") && s.money > 40 && s.of(EntityKind.STAFF).size < 8) {
                    if (s.candidates.isEmpty()) s = engine.recruit(s, "x").state
                    s.candidates.firstOrNull()?.let { c ->
                        val need = staff.minByOrNull { d -> Firm(s).staff(d).size * 10 + d.ordinal }!!
                        s = wire(engine.hire(s, c.id, need, "x").state)
                    }
                }
                Dept.entries.filter { s.heads[it] == null }.forEach { d -> Firm(s).staff(d).firstOrNull { engine.canLead(s, it.id) }?.let { s = engine.promote(s, it.id, "x").state } }
                s.jobs.filter { !it.isTaken }.forEach { j -> engine.freeFitters(s).maxByOrNull { engine.workerChance(s, it, j.of) }?.let { s = engine.delegate(s, j.id, it.id).state } }
                val job = s.jobs.firstOrNull { it.isTaken && it.worker == null }
                if (job != null && s["me"]!![Stat.HOURS] >= Growth.hours(s, job.of)) {
                    s = if (job.of.kind == JobPlan.Kind.HELP) (1..job.of.questions).fold(s) { n, _ -> engine.answer(n, job.id, random.nextInt(100) < 80).state }.let { engine.settle(it, job.id).state }
                    else engine.finish(s, job.id, job.of.solution.fold(job.of.start) { n, c -> n.with(c, s.at(job)) }).state
                } else if (job == null && s.jobs.any { !it.isTaken }) s = engine.take(s, s.jobs.first { !it.isTaken }.id).state
                else if (job == null && s["me"]!![Stat.HOURS] > 1) s = engine.search(s).state
            }
            s = engine.tick(s, s.lastWall + HOUR, 0).state
        }
        return s to s.day
    }

    @Test
    fun `a company can be grown until it needs nobody`() {
        val ends = (1L..60L).map { own(it, 60) }
        println("FIRM ${ends.groupingBy { it.first.status }.eachCount()} days ${ends.filter { it.first.status == CareerStatus.FREE }.map { it.second }.average()} money ${ends.map { it.first.money }.average()} staff ${ends.map { it.first.of(EntityKind.STAFF).size }.average()} contract ${ends.count { it.first.hasContract }}")
        val perDay = ends.flatMap { (s, _) -> s.incidents.groupingBy { it.wall / DAY }.eachCount().values }
        println("EVENTS a day: average ${perDay.average()} spread ${perDay.groupingBy { it }.eachCount().toSortedMap()}; tech ${ends.map { it.first["me"]!![Stat.TECH] }.average()} soft ${ends.map { it.first["me"]!![Stat.SOFT] }.average()} city ${ends.map { engine.reputation(it.first) }.average()}")
        println("GROWTH grade ${ends.map { it.first.grade }.groupingBy { it }.eachCount()} fields ${ends.map { it.first.fields.values.sum() }.average()} fame ${ends.map { it.first.fame }.average()} won on ${ends.filter { it.first.isWon }.map { it.second }.sorted()}")
        assertTrue(ends.count { it.first.isWon } >= 20)
        assertTrue("it is not a walk", ends.filter { it.first.status == CareerStatus.FREE }.minOf { it.second } >= 5)
    }

    @Test
    fun `whoever leaves the company to itself loses it in days`() {
        fun daysLeft(from: CareerState): Int = generateSequence(from) { engine.tick(it, it.lastWall + 6 * HOUR, 0).state }.take(4 * 14).last().let { if (it.isLost) it.day - from.day else 99 }
        val new = (1L..40L).map { daysLeft(engine.start(it, 20_000L * DAY + 9 * HOUR, from = Start.SAVER)) }
        val grown = (1L..40L).map { own(it, 9).first }.filter { it.isRunning }.map { daysLeft(it) }
        println("IDLE new ${new.groupingBy { it }.eachCount()} grown ${grown.groupingBy { it }.eachCount()}")
        assertTrue(new.all { it in 3..6 })
        assertTrue(grown.count { it <= 6 } >= grown.size * 9 / 10)
    }

    @Test
    fun `one idle day is forgiven, the next ones cost more and work ends the row`() {
        fun CareerState.night() = engine.tick(this, lastWall + DAY, 0).state
        val calm = rich().night()
        assertEquals("the first day is short", 0, calm.idleDays)
        val one = calm.night(); val two = one.night()
        assertEquals(listOf(1, 2), listOf(one.idleDays, two.idleDays))
        assertEquals(listOf(-3, -6), listOf(engine.reputation(one) - engine.reputation(calm), engine.reputation(two) - engine.reputation(one)))
        assertTrue(two.log.last { it.kind == LogEntry.Kind.DAY }.shown.any { it.note == Shown.Note.IDLE })
        assertEquals(two, CareerCodec.decode(CareerCodec.encode(two)))
        assertEquals(0, two.with("me", Stat.HOURS, 6).night().idleDays)
        assertEquals("an hour is not a day of work", 3, two.with("me", Stat.HOURS, 7).night().idleDays)
        assertTrue(engine.tick(rich(), rich().lastWall + 7 * DAY, 0).state.status == CareerStatus.FORGOTTEN)
    }
}
