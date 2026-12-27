package com.warfarellen.netops.arena.engine.career

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.DAY
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.HOUR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject
import kotlin.random.Random
import org.junit.runner.RunWith

/** The office of the first client as the tests of its network need it: nothing earned, nothing learnt. */
internal fun CareerState.withOffice(): CareerState = CareerEngine().apply(this, Effect.Contract, 0).first.let { s ->
    s.copy(entities = s.entities.map { if (it.id == "company") it.with(Stat.MONEY, 40).with(Stat.INCOME, 4) else if (it.id == "me") it.with(Stat.TECH, 10).with(Stat.SOFT, 10) else it })
}

/** Sits the examination and buys tools as soon as it is possible. [skill] percent of the answers are right. */
internal fun CareerEngine.studied(state: CareerState, random: Random, skill: Int): CareerState {
    var s = state
    if (canSit(s)) s = (1..Growth.QUESTIONS).fold(sit(s, "x").state) { n, _ -> answerExam(n, random.nextInt(100) < skill, "x").state }
    if (s.grade > 0) Gear.all.firstOrNull { !s.has(it.id) }?.takeIf { s.money > it.price + 15 }?.let { s = buy(s, it.id, "x").state }
    Gear.all.filter { s.has(it.id) && !Growth.works(s, it.id) }.forEach { s = renew(s, it.id, "x").state }
    return s
}

@RunWith(AndroidJUnit4::class)
class JobTest {
    private val engine = CareerEngine()
    private val wall = 20_000L * DAY + 9 * HOUR
    private fun start(seed: Long = 1, from: Start = Start.TECH) = engine.start(seed, wall, from = from)
    private fun offer(plan: String, s: CareerState = start()) = engine.apply(s, Effect.Offer(plan), 0).first
    private fun taken(plan: String, s: CareerState = start()) = offer(plan, s).let { engine.take(it, it.jobs.last().id).state }

    @Test
    fun `the game starts with one person and no network`() {
        val s = start()
        assertEquals(setOf("company", "me", "city"), s.entities.map { it.id }.toSet())
        assertTrue(Net.nodes(s).isEmpty() && s.net == Net())
        assertTrue(start(from = Start.SAVER).money > s.money && start(from = Start.PEOPLE)["me"]!![Stat.SOFT] > s["me"]!![Stat.SOFT])
        assertEquals(s, CareerCodec.decode(CareerCodec.encode(s)))
    }

    @Test
    fun `every network of a client is broken at first and can be repaired`() {
        JobPlan.all.filter { it.kind == JobPlan.Kind.MAP }.forEach { p ->
            val s = taken(p.id, start().let { s -> s.copy(entities = s.entities.map { if (it.id == "city") it.with(Stat.TRUST, 70) else it }) })
            val job = s.jobs.single()
            val world = s.at(job)
            assertEquals("${p.id}: a cable or a setting that cannot be", p.start, p.start.within(world))
            assertFalse(p.id, engine.checkJob(s, job, p.start).all { it.second })
            val done = p.solution.fold(p.start) { n, c -> n.with(c, world) }
            assertEquals(p.id, emptyList<String>(), engine.checkJob(s, job, done).filter { !it.second }.map { it.first.text })
            assertTrue(p.id, p.goals.all { it.text.isNotBlank() && it.isAbout(NetView.of(world, p.start)) })
        }
        assertEquals(setOf(1, 2, 3), JobPlan.all.map { it.level }.toSet())
        assertEquals(JobPlan.all.size, JobPlan.all.map { it.id }.toSet().size)
    }

    @Test
    fun `good work brings money and a name, failed attempts cost both`() {
        val s = taken("flower_shop")
        val job = s.jobs.single()
        val done = job.of.solution.fold(job.of.start) { n, c -> n.with(c, s.at(job)) }
        val paid = engine.finish(s, job.id, done).state
        assertEquals(s.money + job.pay, paid.money)
        assertTrue(engine.reputation(paid) > engine.reputation(s))
        assertTrue(paid.jobs.isEmpty() && paid.jobsDone == 1)
        val tried = engine.finish(s, job.id, job.of.start).state
        assertEquals(1, tried.jobs.single().tries)
        val late = engine.finish(tried, job.id, done).state
        assertTrue(late.money < paid.money && engine.reputation(late) < engine.reputation(paid))
    }

    @Test
    fun `advice is paid by the right answers and cannot be answered twice`() {
        fun after(vararg right: Boolean) = right.fold(taken("help_addresses")) { s, r -> engine.answer(s, s.jobs.single().id, r).state }.let { if (right.size == 3) engine.settle(it, it.jobs.single().id).state else it }
        val s = taken("help_addresses")
        assertEquals(s.jobs.single().seed, after(true).jobs.single().seed)
        assertEquals(s.jobs.single().copy(asked = 1, right = 1), CareerCodec.decode(CareerCodec.encode(after(true)))!!.jobs.single())
        assertEquals(s.money + s.jobs.single().pay, after(true, true, true).money)
        assertTrue(after(true, true, false).money < after(true, true, true).money)
        val bad = after(false, false, false)
        assertEquals(s.money, bad.money)
        assertTrue(engine.reputation(bad) < engine.reputation(s))
        assertEquals("nothing is paid before the last answer", after(true, true), engine.settle(after(true, true), s.jobs.single().id).state)
        assertEquals(bad, engine.answer(bad, s.jobs.single().id, true).state)
    }

    @Test
    fun `an offer goes away in silence, a job that was taken is remembered`() {
        val offered = offer("hostel").copy(nextEventAt = 100 * DAY)
        val gone = engine.tick(offered, engine.wallOf(offered, offered.jobs.single().until) + 1, 0).state
        assertTrue(gone.jobs.isEmpty())
        assertEquals(engine.reputation(offered), engine.reputation(gone))
        val s = taken("hostel").copy(nextEventAt = 100 * DAY)
        val tick = engine.tick(s, engine.wallOf(s, s.jobs.single().until) + 1, 0)
        assertTrue(tick.happenings.any { it.kind == Happening.Kind.JOB_LOST })
        assertTrue(engine.reputation(tick.state) < engine.reputation(s))
        val refused = engine.giveUp(s, s.jobs.single().id, "x").state
        assertTrue(engine.reputation(refused) in engine.reputation(tick.state) + 1 until engine.reputation(s))
    }

    @Test
    fun `hard jobs come only to those who are known`() {
        fun found(trust: Int, grade: Int = 2) = (1L..60L).mapNotNull { seed ->
            val s = start(seed).let { s -> s.copy(entities = s.entities.map { if (it.id == "city") it.with(Stat.TRUST, trust) else it }, grade = grade) }
            engine.search(s).state.jobs.singleOrNull()?.of?.level
        }
        assertEquals(setOf(1), found(25).toSet())
        assertEquals(setOf(1, 2, 3), found(75).toSet())
        assertEquals("a name alone is not enough", setOf(1, 2), found(75, 1).toSet())
        assertTrue(found(75).size > found(5).size)
    }

    @Test
    fun `a model offers only jobs from the list, with its own story`() {
        val problems = mutableListOf<String>()
        fun read(o: String) = Job.read(JSONObject(o), start(), problems)
        val story = """"client":"Пекарня Зои","title":"Печь не видит планшет","text":"Планшет у печи показывает рецепты и с утра пишет, что сети нет.""""
        val draft = read("""{"template":"flower_shop",$story,"pay":900}""")!!
        assertEquals(8, draft.pay)
        assertNull(read("""{"template":"castle",$story}"""))
        assertNull(read("""{"template":"warehouse",$story}"""))
        assertEquals(2, problems.size)
    }

    /** One player from nothing: solves [skill] percent of what they take. */
    private fun live(seed: Long, skill: Int, from: Start, days: Int = 14): CareerState {
        var s = start(seed, from)
        val random = Random(seed)
        repeat(days * 24 * 2) {
            if (!s.isRunning || s.hasContract) return s
            s.open.firstOrNull()?.let { o ->
                val e = engine.event(s, o)!!
                val can = e.choices.indices.filter { i -> engine.block(s, e.choices[i]) == null }
                if (can.isNotEmpty()) s = engine.decide(s, o.uid, can.random(random)).state
            }
            if (!engine.isNight(s.time) && s.isRunning) {
                s = engine.studied(s, random, skill)
                val job = s.jobs.firstOrNull { it.isTaken }
                when {
                    job != null && (s["me"]!![Stat.HOURS] >= Growth.hours(s, job.of)) -> {
                        val isRight = random.nextInt(100) < skill
                        s = if (job.of.kind == JobPlan.Kind.HELP) (1..job.of.questions).fold(s) { n, _ -> engine.answer(n, job.id, random.nextInt(100) < skill).state }.let { engine.settle(it, job.id).state }
                        else engine.finish(s, job.id, if (isRight) job.of.solution.fold(job.of.start) { n, c -> n.with(c, s.at(job)) } else job.of.start).state
                    }
                    job == null && s.jobs.isNotEmpty() -> s = engine.take(s, s.jobs.first().id).state
                    job == null && s["me"]!![Stat.HOURS] > 1 -> s = engine.search(s).state
                }
            }
            s = engine.tick(s, s.lastWall + HOUR / 2, 0).state
        }
        return s
    }

    @Test
    fun `work leads to the first big client, idleness to an empty pocket`() {
        Start.entries.forEach { from ->
            val ends = (1L..60L).map { live(it, 80, from) }
            println("SOLO $from contract ${ends.count { it.hasContract }}/60 lost ${ends.count { it.isLost }} days ${ends.map { it.day }.average()} jobs ${ends.map { it.jobsDone }.average()} money ${ends.map { it.money }.average()}")
            assertTrue(ends.count { it.hasContract } >= 50)
        }
        val bad = (1L..60L).map { live(it, 25, Start.TECH, 35) }
        println("SOLO bad ${bad.groupingBy { it.status }.eachCount()} contract ${bad.count { it.hasContract }} days ${bad.map { it.day }.average()}")
        assertTrue("bad work is not a way to live either", bad.count { it.isLost } >= 40)
        val poor = (1L..60L).map { live(it, 25, Start.TECH) }
        println("SOLO poor contract ${poor.count { it.hasContract }}/60 lost ${poor.count { it.isLost }} days ${poor.map { it.day }.average()}")
        val idle = (1L..60L).map { seed -> generateSequence(start(seed)) { s -> engine.tick(s, s.lastWall + 6 * HOUR, 0).state }.take(4 * 40).last() }
        println("SOLO idle lost ${idle.count { it.isLost }} days ${idle.map { it.day }.average()} ${idle.groupingBy { it.status }.eachCount()}")
        assertTrue(idle.all { it.isLost })
    }

    /** Small favours between jobs are a help, not a living. */
    @Test
    fun `nobody lives on events alone`() {
        val ends = (1L..60L).map { seed ->
            var s = start(seed)
            repeat(4 * 90) {
                s = engine.tick(s, s.lastWall + 6 * HOUR, 0).state
                s.open.forEach { o -> engine.event(s, o)?.let { e -> e.choices.firstOrNull { engine.block(s, it) == null && engine.work(it) == null }?.let { c -> s = engine.decide(s, o.uid, e.choices.indexOf(c)).state } } }
            }
            s
        }
        println("SOLO events lost ${ends.count { it.isLost }}/60 contract ${ends.count { it.hasContract }} days ${ends.map { it.day }.average()} money ${ends.map { it.money }.average()}")
        assertTrue(ends.count { it.isLost } >= 45)
    }

    /** Without those a decision brings back. */
    private fun List<String>.own() = filter { !EventBank.builtIn[it]!!.isChained }

    @Test
    fun `a beginner hardly hears the same story twice`() {
        val games = (1L..60L).map { live(it, 80, Start.TECH) }.map { it.usedEvents.own() } + (1L..60L).map { live(it, 25, Start.TECH) }.map { it.usedEvents.own() }
        val again = games.sumOf { it.size - it.toSet().size }
        println("REPEAT ${again * 100 / games.sumOf { it.size }}% of ${games.sumOf { it.size }}, different ${games.flatten().toSet().size}, the most ${games.flatMap { g -> g.groupingBy { it }.eachCount().filterValues { n -> n > 1 }.toList() }.groupBy({ it.first }, { it.second }).toList().sortedByDescending { it.second.sum() }.take(8)}")
        assertTrue(again * 100 / games.sumOf { it.size } <= 5)
    }
}
