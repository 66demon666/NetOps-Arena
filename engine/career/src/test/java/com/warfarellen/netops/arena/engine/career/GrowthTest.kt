package com.warfarellen.netops.arena.engine.career

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.DAY
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.HOUR
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GrowthTest {
    private val engine = CareerEngine()
    private fun start() = engine.start(1, 20_000L * DAY + 9 * HOUR).copy(nextEventAt = 1000 * DAY)
    private fun CareerState.with(id: String, stat: Stat, value: Int) = copy(entities = entities.map { if (it.id == id) it.with(stat, value) else it })
    private fun CareerState.act(vararg effects: String) = effects.fold(this) { s, e -> engine.apply(s, Effect.parse(e)!!, 0).first }
    private fun ready() = start().with("company", Stat.MONEY, 200).copy(fields = Field.entries.associateWith { 100 })
    private fun sat(s: CareerState, right: Int) = (1..Growth.QUESTIONS).fold(engine.sit(s, "x").state) { n, i -> engine.answerExam(n, i <= right, "x").state }

    @Test
    fun `a skill grows by practice, slower at the top and never above the ceiling`() {
        val s = start().with("me", Stat.TECH, 10)
        val (one, shown) = engine.apply(s, Effect.parse("me.tech+1")!!, 0)
        assertEquals(10, one["me"]!![Stat.TECH])
        assertEquals(Shown.Note.PRACTICE, shown.single().note)
        assertTrue(Growth.cost(80) > 2 * Growth.cost(10))
        val top = (1..100).fold(s) { n, _ -> n.act("me.tech+10") }
        assertEquals(25, top["me"]!![Stat.TECH])
        assertEquals("what is lost is lost at once", 20, top.act("me.tech-5")["me"]!![Stat.TECH])
        assertTrue(top.copy(grade = 1).act("me.tech+10")["me"]!![Stat.TECH] in 26..30)
    }

    @Test
    fun `good reviews let the name grow, bad ones take that back`() {
        val s = start()
        val stuck = (1..20).fold(s) { n, _ -> n.act("city.trust+10") }
        assertEquals(33, engine.reputation(stuck))
        val praised = stuck.act("review:5", "review:4", "city.trust+30")
        assertEquals(39, engine.reputation(praised))
        val scolded = praised.act("review:1", "city.trust+30")
        assertEquals("nothing is taken from what is there", 39, engine.reputation(scolded))
        assertEquals(1, scolded.fame)
        assertEquals(praised, CareerCodec.decode(CareerCodec.encode(praised)))
    }

    @Test
    fun `an examination needs practice, money and four right answers`() {
        assertFalse(engine.canSit(start().with("company", Stat.MONEY, 200)))
        val s = ready()
        val begun = engine.sit(s, "x").state
        assertEquals(s.money - Growth.examPrice(1), begun.money)
        assertEquals(begun, CareerCodec.decode(CareerCodec.encode(begun)))
        val passed = sat(s, 4)
        assertEquals(1, passed.grade)
        assertNull(passed.exam)
        val failed = sat(s, 3)
        assertEquals(0, failed.grade)
        assertEquals(Growth.EXAM_WAIT, engine.examWait(failed))
        assertFalse(engine.canSit(failed))
    }

    @Test
    fun `every direction has work of every difficulty the examinations count on`() {
        Field.entries.forEach { f -> assertTrue(f.name, JobPlan.all.count { Field.of(it) == f } >= 3) }
        assertTrue("two directions can be learnt before the first examination", JobPlan.all.filter { it.level == 1 }.groupBy { Field.of(it) }.count { it.value.size >= 2 } >= 2)
    }

    @Test
    fun `a tool saves time and money, wears out and can be renewed`() {
        val plan = JobPlan.of("print_house")!!
        val s = ready()
        val gear = Growth.missing(s, plan)
        assertEquals(listOf(Gear.KIT), gear.map { it.id })
        val own = engine.buy(s, Gear.KIT, "x").state
        assertEquals(Growth.hours(s, plan) - 1, Growth.hours(own, plan))
        assertTrue(Growth.pay(own, plan, 20) > Growth.pay(s, plan, 20))
        val worn = own.with(Gear.KIT, Stat.CONDITION, 10)
        assertEquals(gear, Growth.missing(worn, plan))
        assertEquals(emptyList<Gear>(), Growth.missing(engine.renew(worn, Gear.KIT, "x").state, plan))
        assertEquals(own, CareerCodec.decode(CareerCodec.encode(own)))
    }

    @Test
    fun `the same job teaches less the second time`() {
        fun done(s: CareerState) = s.act("offer:flower_shop").let { n -> engine.take(n, n.jobs.last().id).state }.let { n -> val j = n.jobs.last(); engine.finish(n, j.id, j.of.solution.fold(j.of.start) { net, c -> net.with(c, n.at(j)) }).state }
        val once = done(start())
        val twice = done(once)
        assertEquals(4, once.fields[Field.of(JobPlan.of("flower_shop")!!)])
        assertEquals(6, twice.fields[Field.of(JobPlan.of("flower_shop")!!)])
    }

    @Test
    fun `every job done leaves less work in town, and time brings it back`() {
        val s = start()
        val full = s.act("city.saturation+30", "city.saturation+30")
        assertTrue(engine.searchChance(full) < engine.searchChance(s) / 2 + 1)
        val job = s.act("offer:flower_shop").let { n -> engine.take(n, n.jobs.last().id).state }
        val done = job.jobs.last().let { j -> engine.finish(job, j.id, j.of.solution.fold(j.of.start) { net, c -> net.with(c, job.at(j)) }).state }
        assertEquals(CareerEngine.JOB_SATURATION, engine.saturation(done))
        val later = engine.tick(full, full.lastWall + 3 * DAY, 0).state
        assertTrue(engine.saturation(later) in 1 until 40)
    }

    @Test
    fun `an older game keeps what it has reached and can go on`() {
        val o = JSONObject(CareerCodec.encode(start().with("me", Stat.TECH, 58).with("city", Stat.TRUST, 80).copy(jobsDone = 9)))
        listOf("grade", "fame", "fields", "practice", "reviews").forEach { o.remove(it) }
        val s = CareerCodec.decode(o.toString())!!
        assertEquals(58, s["me"]!![Stat.TECH])
        assertEquals(2, s.grade)
        assertTrue(Growth.ceiling(s, "city", Stat.TRUST) >= 78)
    }

    @Test
    fun `the model can move practice, reviews and tools`() {
        val s = engine.buy(ready(), Gear.KIT, "x").state.copy(jobsDone = 1)
        listOf("practice:routing+2", "practice:security-3", "review:2", "tool_kit.condition-20").forEach { assertNull(it, Director.problem(s, Effect.parse(it)!!)) }
        assertNotNull(Director.problem(s, Effect.parse("practice:routing+9")!!))
        assertNull(Effect.parse("review:9"))
        val text = Director.actions(s, EventBank.builtIn)
        assertTrue("practice:direction" in text && "review:1..5" in text && "tool_kit" in text)
    }

    @Test
    fun `a day brings a few events at most`() {
        (1L..40L).forEach { seed ->
            var s = engine.start(seed, 20_000L * DAY + 9 * HOUR).withOffice().copy(debts = EventBank.builtIn.debts.keys.map { Debt(it, 0, 1) })
            repeat(24 * 5) {
                s = engine.tick(s, s.lastWall + HOUR, 0).state
                s.open.firstOrNull()?.let { o -> engine.event(s, o)!!.choices.indices.firstOrNull { i -> engine.event(s, o)!!.choices[i].let { it.work == null && engine.block(s, it) == null } }?.let { s = engine.decide(s, o.uid, it).state } }
            }
            val days = s.incidents.groupingBy { it.wall / DAY }.eachCount().values
            assertTrue("$seed: $days", days.all { it <= CareerEngine.DAY_LIMIT + 1 })
        }
    }
}
