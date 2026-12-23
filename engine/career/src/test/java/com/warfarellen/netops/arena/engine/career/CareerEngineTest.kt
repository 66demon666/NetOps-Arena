package com.warfarellen.netops.arena.engine.career

import com.warfarellen.netops.arena.engine.career.CareerState.Companion.HOUR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CareerEngineTest {
    private val bank = EventBank.builtIn
    private val engine = CareerEngine()
    private val day0 = 20_000L * 24 * HOUR
    private fun start(seed: Long = 1, pace: Pace = Pace.NORMAL) = engine.start(seed, day0 + 9 * HOUR, pace)

    @Test
    fun `every reference in the base exists`() {
        val ids = bank.entities.map { it.id }.toSet() + "\$who"
        assertEquals(bank.events.size, bank.events.map { it.id }.toSet().size)
        val added = bank.events.flatMap { e -> e.choices.flatMap { it.success.effects + it.failure?.effects.orEmpty() } + e.ignored.effects }
        bank.events.forEach { e ->
            fun check(ok: Boolean, what: Any) = assertTrue("${e.id}: $what", ok)
            check(e.from in ids + setOf("self", "monitor"), e.from)
            check(e.choices.isNotEmpty() && e.ignored.text.isNotBlank(), "choices")
            if (e.from == "\$who") check(e.with != null, "with")
            e.needs.forEach { n ->
                when (n.verb) {
                    "debt" -> { check(n.arg in bank.debts, n); if (!n.isNegative) check(Effect.AddDebt(n.arg) in added, "nobody makes the debt ${n.arg}") }
                    "fact" -> check(Effect.AddFact(n.arg) in added, "nobody makes the fact ${n.arg}")
                    "has", "<", ">" -> check(n.arg in ids, n)
                }
            }
            (e.choices.flatMap { listOfNotNull(it.success, it.failure) } + e.ignored).forEach { o ->
                check(o.text.isNotBlank(), "text")
                o.effects.forEach { f ->
                    fun stat(t: String, st: Stat) = check(t in ids && (if (t == "\$who") e.with else bank.entity(t)!!.kind) in st.kinds, f)
                    when (f) {
                        is Effect.Change -> { stat(f.target, f.stat); check(kotlin.math.abs(f.delta) <= f.stat.maxStep, f) }
                        is Effect.SetTo -> stat(f.target, f.stat)
                        is Effect.Power -> check(f.target in ids, f)
                        is Effect.Add -> check(f.entity in ids, f)
                        is Effect.Remove -> check(f.target in ids, f)
                        is Effect.Reveal -> check(f.target in ids, f)
                        is Effect.AddDebt -> check(f.id in bank.debts, f)
                        is Effect.PayDebt -> check(f.id in bank.debts, f)
                        is Effect.Schedule -> check(bank[f.event] != null, f)
                        is Effect.AddFact, Effect.Promote -> Unit
                    }
                }
            }
        }
        // A debt that never comes back would make a bad decision free.
        bank.debts.keys.forEach { d -> assertTrue(d, bank.events.any { e -> e.needs.any { it.verb == "debt" && it.arg == d } }) }
        assertEquals((1..4).toList(), bank.events.filter { it.id.startsWith("promo_") }.map { it.chapters.first }.sorted())
    }

    @Test
    fun `time stands still at night and on pause`() {
        val s = start().copy(nextEventAt = 1000 * HOUR)
        val evening = engine.tick(engine.seen(s), day0 + 23 * HOUR, 0).state
        assertEquals(12 * HOUR, evening.time)
        assertEquals(12 * HOUR + HOUR, engine.tick(engine.seen(evening), day0 + 34 * HOUR, 0).state.time)
        val paused = engine.pause(s, true)
        assertEquals(0, engine.tick(paused, day0 + 15 * HOUR, 0).state.time)
        // Turning the clock back gives nothing and breaks nothing.
        assertEquals(evening.time, engine.tick(evening, day0, 0).state.time)
    }

    @Test
    fun `an alarm is set for the right clock moment`() {
        val s = start()
        assertEquals(day0 + 12 * HOUR, engine.wallOf(s, 3 * HOUR, 0))
        assertEquals("the next morning", day0 + 24 * HOUR + 10 * HOUR, engine.wallOf(s, 13 * HOUR, 0))
        val zone = 3 * HOUR
        val local = engine.start(1, day0 + 9 * HOUR - zone, Pace.NORMAL)
        assertEquals(day0 + 24 * HOUR + 10 * HOUR - zone, engine.wallOf(local, 13 * HOUR, zone))
    }

    @Test
    fun `an ignored event resolves itself and is remembered`() {
        val first = engine.skip(start()).state
        val open = first.open.single()
        val late = engine.tick(first, engine.wallOf(first, open.deadline, 0) + 1, 0)
        assertTrue(late.happenings.any { it.kind == Happening.Kind.EXPIRED && it.uid == open.uid })
        assertEquals(LogEntry.Kind.IGNORED, late.state.log.first { it.kind != LogEntry.Kind.DAY }.kind)
    }

    @Test
    fun `a player who went away finds the game on pause, not lost`() {
        val s = engine.tick(start(), day0 + 30 * 24 * HOUR, 0).state
        assertEquals(PauseReason.AWAY, s.paused)
        assertFalse(s.isLost)
        assertTrue(s.day <= 3)
        assertTrue(engine.pause(s, false).isRunning)
    }

    @Test
    fun `a debt comes back and points at the decision`() {
        var s = start()
        val id = bank["default_password"]!!
        s = s.copy(open = listOf(OpenEvent(50, id.id, 0, HOUR)), nextId = 51)
        s = engine.decide(s, 50, 1).state
        val cause = s.log.single()
        assertEquals("open_admin", s.debts.single().id)
        val back = generateSequence(s) { p -> engine.skip(p.open.fold(engine.seen(p)) { a, o -> engine.decide(a, o.uid, a.let { engine.event(o)!!.choices.indexOfFirst { c -> engine.block(a, c) == null } }).state }).state }
            .take(60).flatMap { it.open }.firstOrNull { it.eventId == "router_hacked" }
        assertNotNull(back)
        assertEquals(cause.id, back!!.cause)
    }

    @Test
    fun `wrong effects are refused and big ones are cut`() {
        val s = start()
        fun refused(e: Effect) = runCatching { engine.apply(s, e, 1) }.exceptionOrNull() is Refused
        assertTrue(refused(Effect.Change("nobody", Stat.TRUST, 1)))
        assertTrue(refused(Effect.Change("boss", Stat.MONEY, 1)))
        assertTrue(refused(Effect.Remove("boss")))
        assertTrue(refused(Effect.Power("users", false)))
        assertTrue(refused(Effect.AddDebt("x")))
        assertEquals(20, engine.apply(s, Effect.Change("boss", Stat.TRUST, -999), 1).first["boss"]!![Stat.TRUST])
    }

    @Test
    fun `choices need money and skill, extra hours cost energy`() {
        val s = start()
        val buy = bank["loop"]!!.choices[2]
        assertEquals(CareerEngine.Block.SKILL, engine.block(s, buy))
        assertEquals(CareerEngine.Block.MONEY, engine.block(s.copy(entities = s.entities.map { if (it.id == "company") it.with(Stat.MONEY, 1) else it }), buy))
        val tired = s.copy(entities = s.entities.map { if (it.id == "me") it.with(Stat.HOURS, 1) else it }, open = listOf(OpenEvent(9, "no_scheme", 0, HOUR)), nextId = 10)
        val after = engine.decide(tired, 9, 0).state
        assertEquals(0, after["me"]!![Stat.HOURS])
        assertEquals(80 - 3 * CareerEngine.OVERTIME_ENERGY, after["me"]!![Stat.ENERGY])
        assertEquals("a second tap changes nothing", after, engine.decide(after, 9, 0).state)
    }

    @Test
    fun `a saved game is read back as it was`() {
        val s = play(3) { _, options -> options.first() }
        assertEquals(s, CareerCodec.decode(CareerCodec.encode(s)))
        assertNull(CareerCodec.decode("{}"))
        assertNull(CareerCodec.decode("junk"))
    }

    /** Plays to the end, deciding every event as soon as it comes. */
    private fun play(seed: Long, pace: Pace = Pace.NORMAL, choose: (CareerState, List<Int>) -> Int?): CareerState {
        var s = start(seed, pace)
        repeat(600) {
            if (!s.isRunning) return s
            s = engine.seen(s)
            val open = s.open.firstOrNull()
            s = if (open == null) engine.skip(s).state else {
                val event = engine.event(open)!!
                val options = event.choices.indices.filter { engine.block(s, event.choices[it]) == null }
                val pick = if (options.isEmpty()) null else choose(s.copy(open = listOf(open)), options)
                if (pick == null) engine.tick(s, engine.wallOf(s, open.deadline, 0) + 1, 0).state else engine.decide(s, open.uid, pick).state
            }
        }
        return s
    }

    private fun value(s: CareerState, index: Int): Int {
        val c = engine.event(s.open.single())!!.choices[index]
        fun sum(o: Outcome?) = o?.effects.orEmpty().sumOf { e ->
            when (e) {
                is Effect.Change -> if (e.stat == Stat.TRUST || e.stat == Stat.ENERGY) e.delta else if (e.stat == Stat.STRESS) -e.delta / 2 else 0
                is Effect.AddDebt -> -12
                is Effect.PayDebt -> 8
                is Effect.Remove -> -20
                else -> 0
            }.toInt()
        }
        val p = c.chance?.percent ?: 100
        return (sum(c.success) * p + sum(c.failure) * (100 - p)) / 100 - c.hours - engine.overtime(s, c) * 6 - c.money / 5
    }

    @Test
    fun `careful players mostly win, careless ones mostly do not, silent ones never`() {
        val seeds = 1L..200L
        fun share(name: String, choose: (CareerState, List<Int>) -> Int?): Int {
            val ends = seeds.map { play(it, choose = choose) }
            println("$name " + ends.groupingBy { it.status }.eachCount() + " days ${ends.map { it.day }.average()} chapter ${ends.map { it.chapter }.average()} events ${ends.map { it.usedEvents.size }.average()}")
            return ends.count { it.status == CareerStatus.WON } * 100 / ends.size
        }
        val careful = share("careful") { s, o -> o.maxBy { value(s, it) } }
        val random = Random(5)
        val careless = share("random") { _, o -> o.random(random) }
        val worst = share("worst") { s, o -> o.minBy { value(s, it) } }
        val silent = share("silent") { _, _ -> null }
        assertTrue("careful $careful", careful >= 80)
        assertTrue("careless $careless", careless in 5..70)
        assertTrue("worst $worst", worst <= 5)
        assertEquals(0, silent)
    }
}
