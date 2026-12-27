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
class CareerEngineTest {
    private val bank = EventBank.builtIn
    private val engine = CareerEngine()
    private val day0 = 20_000L * DAY
    /** The game from the day the first big client is served. */
    private fun start(seed: Long = 1) = engine.start(seed, day0 + 9 * HOUR).withOffice()

    /** Waits until something comes; a player can only wait too. */
    private fun next(from: CareerState, hasAi: Boolean = false): CareerState {
        var s = from
        repeat(300) {
            val tick = engine.tick(s, engine.wallOf(s, engine.nextMoment(s) ?: return s), 0, hasAi)
            s = tick.state
            if (s.aiWantedAt != null || tick.happenings.any { it.kind == Happening.Kind.ARRIVED }) return s
        }
        return s
    }

    /** Every {word} of an event is explained by its cast, and every row of the cast is used. */
    @Test
    fun `the words that change are all known`() {
        val known = setOf("who", "complaint", "symptom", "place", "cut", "promise")
        bank.events.forEach { e ->
            val texts = listOf(e.title, e.text) + e.choices.flatMap { listOfNotNull(it.text, it.success.text, it.failure?.text) } + e.ignored.text
            val named = texts.flatMap { Regex("\\{(\\w+)}").findAll(it).map { m -> m.groupValues[1] } }.toSet()
            val cast = e.cast.flatMap { it.first().keys }.toSet()
            assertEquals("${e.id}: a word without a cast", emptySet<String>(), named - cast - known - "client")
            assertEquals("${e.id}: a cast nobody names", emptySet<String>(), cast - named)
            if ("client" in named) assertTrue("${e.id}: there may be no client yet", e.needs.any { it.verb == "done" && !it.isNegative && it.arg.toInt() >= 1 })
            if (e.cast.isNotEmpty()) assertTrue("${e.id}: a title up to 70 characters", e.cast.first().all { row -> row.entries.fold(e.title) { t, (k, v) -> t.replace("{$k}", v) }.length <= 70 })
        }
    }

    @Test
    fun `every reference in the base exists`() {
        val ids = bank.entities.map { it.id }.toSet() + "\$who" + Firm.shop.map { it.node.id } + Gear.all.map { it.id }
        val places = Net.nodes.map { it.id }.toSet()
        assertEquals(bank.events.size, bank.events.map { it.id }.toSet().size)
        val added = bank.events.flatMap { e -> e.choices.flatMap { it.success.effects + it.failure?.effects.orEmpty() } + e.ignored.effects + e.onArrival }
        val first = start().entities.map { it.id } + Firm.shop.map { it.node.id }
        bank.events.forEach { e ->
            fun check(ok: Boolean, what: Any) = assertTrue("${e.id}: $what", ok)
            check(e.from in ids + setOf("self", "monitor"), e.from)
            check(e.choices.isNotEmpty() && e.ignored.text.isNotBlank(), "choices")
            if (e.from == "\$who") check(e.with != null, "with")
            (e.needs + e.likelier).filter { n -> (n.verb == "<" || n.verb == ">") && EntityKind.entries.any { it.name.lowercase() == n.arg } }.forEach { n -> check(EntityKind.valueOf(n.arg.uppercase()) in n.stat!!.kinds, n) }
            (e.needs + e.likelier).filter { n -> EntityKind.entries.none { it.name.lowercase() == n.arg } || n.arg in ids }.forEach { n ->
                when (n.verb) {
                    "debt" -> { check(n.arg in bank.debts, n); if (!n.isNegative) check(Effect.AddDebt(n.arg) in added, "nobody makes the debt ${n.arg}") }
                    "fact" -> check(Effect.AddFact(n.arg) in added, "nobody makes the fact ${n.arg}")
                    "has", "<", ">" -> { check(n.arg in ids, n); if (!n.isNegative) check(n.arg in first || Effect.Buy(n.arg) in added || Effect.Add(n.arg) in added, "nobody adds ${n.arg}") }
                }
            }
            e.choices.forEach { c -> check(c.work == null || bank.work(c.work) != null, "work ${c.work}") }
            (e.choices.flatMap { listOfNotNull(it.success, it.failure) } + e.ignored + Outcome(e.onArrival, "on")).forEach { o ->
                check(o.text.isNotBlank(), "text")
                o.effects.forEach { f ->
                    fun stat(t: String, st: Stat) = check(t in ids && (if (t == "\$who") e.with else bank.entity(t)?.kind ?: if (Gear.of(t) != null) EntityKind.TOOL else EntityKind.OWN) in st.kinds, f)
                    when (f) {
                        is Effect.Change -> { stat(f.target, f.stat); check(kotlin.math.abs(f.delta) <= f.stat.maxStep, f) }
                        is Effect.SetTo -> stat(f.target, f.stat)
                        is Effect.Power -> check(f.target in ids, f)
                        is Effect.Add -> check(f.entity in ids, f)
                        is Effect.Remove -> check(f.target in ids, f)
                        is Effect.Reveal -> check(f.target in ids, f)
                        is Effect.AddDebt -> check(f.id in bank.debts, f)
                        is Effect.PayDebt -> check(f.id in bank.debts, f)
                        is Effect.Offer -> check(f.plan == "any" || JobPlan.of(f.plan) != null, f)
                        is Effect.Candidate -> check(f.who == "any" || Firm.people.any { it.id == f.who }, f)
                        is Effect.Buy -> check(Firm.shop.any { it.node.id == f.node } || Gear.of(f.node) != null, f)
                        is Effect.Hire, is Effect.Assign -> check(false, f)
                        is Effect.Schedule -> check(bank[f.event] != null, f)
                        is Effect.Rewire -> when (val c = f.change) {
                            is NetChange.Wire -> check(listOf(c.a, c.b).all { it == "gw" || it in places }, c)
                            is NetChange.Vlan -> check(c.node in places && c.vlan in Net.VLANS, c)
                            is NetChange.Stp -> check(c.node in places, c)
                            is NetChange.Limit -> check(c.node in places, c)
                            is NetChange.Pass, is NetChange.Wide, is NetChange.Split -> Unit
                        }
                        is Effect.Outbreak -> check(f.node in places, f)
                        is Effect.AddFact, is Effect.Orders, Effect.Promote, Effect.Contract, Effect.BreakLoops, Effect.Clean, is Effect.Break, is Effect.Mend, is Effect.Practise, is Effect.Rate -> Unit
                    }
                }
            }
        }
        // A debt that never comes back would make a bad decision free.
        bank.debts.keys.forEach { d -> assertTrue(d, bank.events.any { e -> e.needs.any { it.verb == "debt" && it.arg == d } }) }
        assertEquals((1..4).toList(), bank.events.filter { it.id.startsWith("promo_") }.map { it.chapters.first }.sorted())
    }

    @Test
    fun `time never stops and follows the clock of the player`() {
        val s = start().copy(nextEventAt = 1000 * DAY)
        assertEquals(9 * HOUR, s.time)
        assertEquals(23 * HOUR, engine.tick(s, day0 + 23 * HOUR, 0).state.time)
        val morning = engine.tick(s, day0 + DAY + 7 * HOUR, 0)
        assertEquals(DAY + 7 * HOUR, morning.state.time)
        assertEquals(2, morning.state.day)
        // Turning the clock back gives nothing and breaks nothing.
        assertEquals(morning.state.time, engine.tick(morning.state, day0, 0).state.time)
        assertEquals("local midnight counts", 12 * HOUR, engine.start(1, day0 + 9 * HOUR, 3 * HOUR).time)
    }

    @Test
    fun `nobody waits for an answer at night`() {
        assertEquals(12 * HOUR, engine.due(10 * HOUR, 2.0))
        assertEquals("the rest of the time comes in the morning", DAY + 9 * HOUR, engine.due(20 * HOUR, 2.0))
        assertEquals(DAY + 10 * HOUR, engine.due(23 * HOUR, 2.0))
        assertEquals(10 * HOUR, engine.due(3 * HOUR, 2.0))
    }

    @Test
    fun `moments are random, stay within limits and come more often under pressure`() {
        fun gaps(change: (CareerState) -> CareerState): List<Long> = (1L..60L).flatMap { seed ->
            var s = change(start(seed))
            buildList {
                repeat(6) {
                    // Always from the same hour, with nothing waiting.
                    s = engine.tick(s.copy(open = emptyList(), planned = emptyList()), s.lastWall + (s.nextEventAt - s.time), 0).state
                    add(s.nextEventAt - s.time)
                    s = change(s.copy(time = 9 * HOUR, nextEventAt = 9 * HOUR + (s.nextEventAt - s.time), incidents = emptyList()))
                }
            }
        }
        val calm = gaps { it }
        assertTrue("${calm.min() / 60_000} ${calm.max() / 60_000}", calm.all { it >= 5 * 60_000L && it <= 26 * HOUR })
        assertTrue("hardly two alike", calm.distinct().size > calm.size * 0.95)
        assertTrue("both bursts and quiet", calm.any { it < 20 * 60_000L } && calm.any { it > 5 * HOUR })
        val hard = gaps { s -> s.copy(debts = bank.debts.keys.take(8).map { Debt(it, 0, 1) }, entities = s.entities.map { if (it.kind == EntityKind.DEVICE) it.with(Stat.CONDITION, 20) else it }) }
        assertTrue("${hard.average()} ${calm.average()}", hard.average() < calm.average() * 0.8)
    }

    @Test
    fun `at night only machines make trouble`() {
        val night = (1L..150L).flatMap { seed ->
            var s = start(seed).copy(usedEvents = listOf("x"), debts = bank.debts.keys.map { Debt(it, 0, 1) }, time = 23 * HOUR, nextEventAt = 23 * HOUR)
            s = engine.tick(s, s.lastWall, 0).state
            s.open.map { bank[it.eventId]!!.from }
        }
        assertTrue(night.isNotEmpty())
        assertEquals(setOf("monitor"), night.toSet())
    }

    @Test
    fun `an ignored event resolves itself and is remembered`() {
        val first = next(start())
        val open = first.open.single()
        val late = engine.tick(first, engine.wallOf(first, open.deadline) + 1, 0)
        assertTrue(late.happenings.any { it.kind == Happening.Kind.EXPIRED && it.uid == open.uid })
        val entry = late.state.log.first { it.kind != LogEntry.Kind.DAY }
        assertEquals(LogEntry.Kind.IGNORED, entry.kind)
        assertEquals("the incident finds its end", first.incidents.single().uid, entry.event)
    }

    @Test
    fun `a day away costs trust, weeks away cost the job`() {
        val days = (1L..100L).map { engine.tick(start(it), day0 + 33 * HOUR, 0).state }
        assertTrue("${days.count { it.isLost }}", days.count { it.isLost } <= 5)
        assertTrue((1L..30L).all { engine.tick(start(it), day0 + 30 * DAY, 0).state.isLost })
    }

    @Test
    fun `an older game goes on by the clock`() {
        val old = org.json.JSONObject(CareerCodec.encode(start().copy(time = 14 * HOUR, nextEventAt = 15 * HOUR, open = listOf(OpenEvent(5, "loop", 13 * HOUR, 16 * HOUR)))))
        old.remove("onClock"); old.put("from", 9); old.put("to", 21); old.put("paused", "PLAYER")
        val read = CareerCodec.decode(old.toString())!!
        assertEquals("the second hour of the second day", DAY + 11 * HOUR, read.time)
        val now = engine.tick(read, day0 + 50 * DAY + 15 * HOUR, 0).state
        assertEquals(DAY + 15 * HOUR, now.time)
        assertEquals("the time left is the same", 2 * HOUR, now.open.single().deadline - now.time)
        assertTrue(now.isOnClock && now.isRunning)
    }

    @Test
    fun `the slider decides who invents an incident`() {
        fun asked(share: Int, hasAi: Boolean = true) = (1L..200L).count { engine.tick(start(it).copy(aiShare = share), day0 + 9 * HOUR, 0, hasAi).state.aiWantedAt != null }
        assertEquals(0, asked(0))
        assertEquals(200, asked(100))
        assertEquals("no key, no model", 0, asked(100, hasAi = false))
        assertTrue(asked(25) < asked(50) && asked(50) < asked(75))
        assertTrue(asked(50) in 70..130)
        // What was due while the phone was off comes from the base.
        val late = engine.tick(start().copy(aiShare = 100, nextEventAt = 10 * HOUR), day0 + 14 * HOUR, 0, true).state
        assertEquals(Incident.Source.BASE, late.incidents.first().source)
    }

    @Test
    fun `a silent model is replaced by the base`() {
        val asked = engine.tick(start().copy(aiShare = 100), day0 + 9 * HOUR, 0, true).state
        assertTrue(asked.open.isEmpty())
        val failed = engine.aiFailed(asked, "Квота кончилась", "m").state
        assertEquals("Квота кончилась", failed.incidents.single().error)
        assertTrue(failed.incidents.single().isInstead && failed.open.size == 1)
        assertEquals("only one incident for one moment", failed, engine.aiFailed(failed, "x").state)
        val late = engine.tick(asked, day0 + 9 * HOUR + CareerEngine.AI_WAIT, 0, true).state
        assertTrue(late.incidents.single().isInstead && late.open.size == 1 && late.aiWantedAt == null)
    }

    @Test
    fun `a debt comes back and points at the decision`() {
        var s = start()
        val id = bank["default_password"]!!
        s = s.copy(open = listOf(OpenEvent(50, id.id, 0, HOUR)), nextId = 51)
        s = engine.decide(s, 50, 1).state
        val cause = s.log.single()
        assertEquals("open_admin", s.debts.single().id)
        val back = generateSequence(s) { p -> next(p.open.fold(p) { a, o -> act(a, o.uid, a.let { engine.event(a, o)!!.choices.indexOfFirst { c -> engine.block(a, c) == null } }) }) }
            .take(60).flatMap { it.open }.firstOrNull { it.eventId == "router_hacked" }
        assertNotNull(back)
        assertEquals(cause.id, back!!.cause)
    }

    @Test
    fun `other modes change the company, each kind once a day and each case once a game`() {
        val s = start()
        val taught = engine.gain(s, CareerEngine.Gain.TAUGHT, "explain:arp", 3, "ARP").state
        assertEquals("nobody to teach, so the users are the ones who understand", s["users"]!![Stat.TRUST] + 4, taught["users"]!![Stat.TRUST])
        assertEquals(taught, engine.gain(taught, CareerEngine.Gain.TAUGHT, "explain:nat", 4, "NAT").state)
        val tomorrow = taught.copy(time = taught.time + DAY)
        assertEquals("the same case again", tomorrow, engine.gain(tomorrow, CareerEngine.Gain.TAUGHT, "explain:arp", 4, "ARP").state)
        assertTrue(engine.canGain(tomorrow, CareerEngine.Gain.TAUGHT, "explain:nat"))

        val caught = engine.gain(taught, CareerEngine.Gain.CAUGHT, "lie:1", 2, "x").state
        assertTrue(caught["supplier1"]!![Stat.PRICE] < s["supplier1"]!![Stat.PRICE])
        val offered = engine.gain(caught, CareerEngine.Gain.HIRED, "interview:1", 4, "x").state
        assertTrue("the offer comes later, not at once", offered.open.none { it.eventId == "job_offer" })
        assertEquals(3, offered.log.size - s.log.size)
        assertEquals(offered, CareerCodec.decode(CareerCodec.encode(offered)))
        val came = generateSequence(offered) { next(it) }.take(8).any { x -> x.open.any { it.eventId == "job_offer" } }
        assertTrue(came)
        assertEquals("a finished game is left alone", s.copy(status = CareerStatus.FIRED), engine.gain(s.copy(status = CareerStatus.FIRED), CareerEngine.Gain.CAUGHT, "lie:2", 2, "x").state)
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

    private fun CareerState.me(stat: Stat, value: Int) = copy(entities = entities.map { if (it.id == "me") it.with(stat, value) else it })

    @Test
    fun `without hours nothing that can wait is done`() {
        val rich = start().let { s -> s.copy(nextEventAt = 1000 * DAY, candidates = listOf(Candidate("emp_gleb", 50, 2, 100 * DAY)), entities = s.entities.map { if (it.id == "company") it.with(Stat.MONEY, 300) else it }) }
            .let { s -> listOf("add:pavel", "buy:my_router", "my_router.condition-50", "offer:flower_shop", "offer:help_addresses").fold(s) { n, e -> engine.apply(n, Effect.parse(e)!!, 0).first } }
            .let { s -> s.jobs.fold(s) { n, j -> engine.take(n, j.id).state } }
            .let { s -> s.copy(entities = s.entities.map { if (it.id == "pavel") it.with(Stat.SALARY, 2) else it }) }
        val map = rich.jobs.first { it.of.kind == JobPlan.Kind.MAP }
        val help = rich.jobs.first { it.of.kind == JobPlan.Kind.HELP }
        val plan = bank.work("split_guests")!!.solution.fold(rich.net) { n, c -> n.with(c, rich) }
        val acts: Map<String, (CareerState) -> CareerState> = mapOf(
            "search" to { s -> engine.search(s).state }, "hand over" to { s -> engine.finish(s, map.id, map.of.start).state }, "advice" to { s -> engine.answer(s, help.id, true).state },
            "rebuild" to { s -> engine.rebuild(s, plan, "x").state }, "tune" to { s -> engine.tune(s, NetChange.Limit("guests", true), "x").state }, "care" to { s -> engine.care(s, "router1", "x").state },
            "ask" to { s -> engine.ask(s, "boss", 0).state }, "talk" to { s -> if (engine.canTalk(s, "pavel")) engine.finishTalk(s, "pavel", Talk(listOf(Talk.Mark.LISTENED)), "x").state else s },
            "buy" to { s -> engine.buy(s, "my_lab", "x").state }, "renew" to { s -> engine.renew(s, "my_router", "x").state }, "recruit" to { s -> engine.recruit(s, "x").state },
            "hire" to { s -> engine.hire(s, "emp_gleb", Dept.INSTALL, "x").state }, "dismiss" to { s -> engine.dismiss(s, "pavel", "x").state },
            "wire" to { s -> engine.rebuildBase(s, Net(), "x").state }
        )
        val empty = rich.me(Stat.HOURS, 0)
        acts.forEach { (name, act) ->
            assertTrue("$name works in the working day", act(rich) != rich)
            assertEquals("$name after it", empty, act(empty))
        }
        val short = rich.me(Stat.HOURS, Growth.hours(rich, map.of) - 1)
        assertEquals("a job that is longer than what is left", short, engine.finish(short, map.id, map.of.start).state)
        val answered = (1..help.of.questions).fold(rich) { s, _ -> engine.answer(s, help.id, true).state }.me(Stat.HOURS, 0)
        assertEquals("the bill waits for the morning", answered, engine.settle(answered, help.id).state)
        assertTrue(engine.settle(answered.me(Stat.HOURS, 8), help.id).state.money > answered.money)
    }

    @Test
    fun `people in trouble are helped at the cost of sleep but not of life`() {
        val loop = bank["no_scheme"]!!.choices[0]
        assertNull(engine.block(start().me(Stat.HOURS, 0), loop))
        assertEquals(CareerEngine.Block.ENERGY, engine.block(start().me(Stat.HOURS, 0).me(Stat.ENERGY, loop.hours * CareerEngine.OVERTIME_ENERGY), loop))
        val sick = engine.apply(start().me(Stat.HOURS, 0), Effect.Outbreak("guests"), 1).first
        assertTrue(engine.cure(sick, "x").state.infected.isEmpty())
        assertEquals(sick.me(Stat.ENERGY, 5), engine.cure(sick.me(Stat.ENERGY, 5), "x").state)
        // Work by hand can fail, and there must be strength for that too.
        assertEquals(CareerEngine.Block.ENERGY, engine.block(start().me(Stat.HOURS, 0).me(Stat.ENERGY, 3), bank["net_fault"]!!.choices[0]))
        val fault = engine.apply(start().me(Stat.HOURS, 0).me(Stat.ENERGY, 3).copy(open = listOf(OpenEvent(9, "net_fault", 0, HOUR)), nextId = 10), Effect.parse("fault:any")!!, 9).first
        assertEquals(fault, engine.look(fault, 9, Tool.PING, "sales", "internet").state)
        fault.faults.single().let { f -> assertEquals(fault, engine.repair(fault, 9, 0, f.kind, f.at).state) }
    }

    @Test
    fun `a request takes as many hours as it says`() {
        val s = start().let { s -> engine.apply(s, Effect.Add("pavel"), 0).first }.let { s -> s.copy(entities = s.entities.map { if (it.id == "pavel") it.with(Stat.TRUST, 100) else it }) }
        val asked = (1L..40L).map { engine.ask(s.copy(seed = it), "pavel", 2).state["me"]!![Stat.HOURS] }.toSet()
        assertTrue("$asked", asked == setOf(6) || asked == setOf(6, 7))
        assertEquals(s.me(Stat.HOURS, 1), engine.ask(s.me(Stat.HOURS, 1), "pavel", 2).state)
    }

    @Test
    fun `an event is about somebody it fits`() {
        val s = start().let { s -> listOf("add:pavel", "add:oleg", "add:irina").fold(s) { n, e -> engine.apply(n, Effect.parse(e)!!, 0).first } }
            .let { s -> s.copy(chapter = 3, entities = s.entities.map { if (it.kind == EntityKind.STAFF) it.with(Stat.STRESS, if (it.id == "irina") 60 else 30) else it }) }
        fun whom(id: String, from: CareerState) = (1L..40L).mapNotNull { seed -> next(from.copy(seed = seed, nextEventAt = 1000 * DAY, planned = listOf(Planned(id, from.time + HOUR)))).open.firstOrNull { it.eventId == id }?.who }.toSet()
        assertEquals(setOf("irina"), whom("team_burnout", s))
        assertEquals(setOf("oleg"), whom("team_mistake", s.copy(roles = mapOf("oleg" to Dept.INSTALL, "pavel" to Dept.SALES))))
    }

    @Test
    fun `the same event comes back in other words`() {
        fun told(n: Int): String {
            val s = start().copy(usedEvents = List(n) { "life_flat" }, planned = listOf(Planned("life_flat", 10 * HOUR)), nextEventAt = 1000 * DAY)
            val came = next(s).let { CareerCodec.decode(CareerCodec.encode(it))!!.also { back -> assertEquals(it, back) } }
            return came.open.single().let { engine.text(came, bank["life_flat"]!!.text, it.who, it.uid) }
        }
        val all = (0..3).map(::told)
        assertEquals(4, all.toSet().size)
        assertTrue(all.none { '{' in it })
    }

    @Test
    fun `a saved game is read back as it was`() {
        val s = play(3) { _, options -> options.first() }
        assertEquals(s, CareerCodec.decode(CareerCodec.encode(s)))
        assertNull(CareerCodec.decode("{}"))
        assertNull(CareerCodec.decode("junk"))
    }

    /** Takes a choice; a work is done the way the base suggests. */
    internal fun act(s: CareerState, uid: Int, index: Int): CareerState {
        val work = engine.work(engine.event(s, s.open.first { it.uid == uid })!!.choices[index]) ?: return engine.decide(s, uid, index).state
        engine.fault(s, uid)?.let { f ->
            // A usual search: a handful of looks, then the right repair.
            val looked = (1..5).fold(s) { n, _ -> engine.look(n, uid, Tool.PING, Lab(n).sources(Tool.PING).first(), "internet").state }
            return if (looked.isRunning) engine.repair(looked, uid, index, f.kind, f.at).state else looked
        }
        val net = work.solution.fold(s.net) { n, c -> n.with(c, s) }
        val after = engine.attempt(s, uid, index, net).state
        assertTrue("${work.id}: ${engine.check(s, work, net.within(s)).filter { !it.second }.map { it.first }} in ${s.net}", after.open.none { it.uid == uid })
        return after
    }

    @Test
    fun `the usual wiring gives everyone the network and has no loops`() {
        var s = start()
        val v = NetView.of(s, s.net)
        assertEquals(emptyList<String>(), v.cutOff())
        assertFalse(v.hasLoop())
        assertTrue(v.reach("guests", "server1"))
        bank.entities.filter { !s.has(it.id) && it.id != "core2" }.forEach { s = engine.apply(s, Effect.Add(it.id), 0).first }
        val all = NetView.of(s, s.net)
        assertFalse(all.hasLoop())
        assertEquals("the new floor and the small switch wait for a cable", listOf("meeting", "floor2"), all.cutOff())
        assertTrue(s.net.cables.none { "router1" in listOf(it.first, it.second) })
        assertFalse("one core holds everyone", all.reach("sales", "internet", without = "core1"))
        val off = engine.apply(s, Effect.Power("core1", false), 0).first
        assertTrue("sales" in NetView.of(off, off.net).cutOff())
    }

    @Test
    fun `a VLAN alone separates nobody, a closed pass does`() {
        val s = start()
        fun v(vararg c: String) = NetView.of(s, c.fold(s.net) { n, x -> n.with(NetChange.parse(x)!!, s) })
        assertTrue(v("vlan:guests@30").reach("guests", "server1"))
        assertFalse(v("vlan:guests@30", "close:1-30").reach("guests", "server1"))
        assertTrue(v("vlan:guests@30", "close:1-30").reach("guests", "internet"))
        assertFalse(v("vlan:guests@30", "close:0-30").reach("guests", "internet"))
        assertFalse("two VLANs need a router", v("vlan:guests@30", "unwire:router1-switch1").reach("guests", "server1"))
    }

    @Test
    fun `a ring is a loop until one of its switches runs STP`() {
        var s = start()
        s = s.copy(open = listOf(OpenEvent(9, "loop_blind", 0, HOUR)), facts = setOf("managed"))
        listOf("add:mini1", "wire:switch1-mini1", "wire:mini1-wifi1").forEach { s = engine.apply(s, Effect.parse(it)!!, 0).first }
        assertTrue(NetView.of(s, s.net).hasLoop())
        assertFalse(NetView.of(s, s.net.with(NetChange.Stp("switch1", true), s)).hasLoop())
        val cut = engine.apply(s, Effect.BreakLoops, 0).first
        assertFalse(NetView.of(cut, cut.net).hasLoop())
        assertEquals(s.net.cables.size - 1, cut.net.cables.size)
    }

    @Test
    fun `a failed attempt costs, a planned work pays the debt, a careless one makes a loop`() {
        var s = start().copy(open = listOf(OpenEvent(9, "office_party_speaker", 0, 6 * HOUR)), nextId = 10, nextEventAt = 100 * DAY)
        val failed = engine.attempt(s, 9, 0, s.net).state
        assertEquals(1, failed.open.single().tries)
        assertEquals(7, failed["me"]!![Stat.HOURS])
        assertEquals("a work cannot be taken without doing it", s, engine.decide(s, 9, 0).state)
        s = engine.apply(s.copy(open = emptyList()), Effect.AddDebt("flat_network"), 0).first
        val plan = bank.work("split_guests")!!.solution.fold(s.net) { n, c -> n.with(c, s) }
        val done = engine.rebuild(s, plan, "works").state
        assertTrue(done.debts.isEmpty())
        assertEquals(7, done["me"]!![Stat.HOURS])
        assertEquals(LogEntry.Kind.INFO, done.log.single().kind)
        s = engine.apply(s, Effect.Add("mini1"), 0).first
        val ring = s.net.with(NetChange.Wire("mini1", "switch1", true), s).with(NetChange.Wire("mini1", "wifi1", true), s)
        val bad = engine.rebuild(s, ring, "works").state
        assertEquals("own_loop", bad.planned.single().eventId)
        assertEquals("own_loop", next(bad).open.single().eventId)
    }

    @Test
    fun `an impossible map is cut down to what exists`() {
        val s = start()
        val net = Net(setOf("guests" to "internet", "router1" to "core2", "switch1" to "switch1", "switch1" to "wifi1"), mapOf("router1" to 20, "sales" to 77, "guests" to 30), setOf(1 to 999, 1 to 30), setOf("switch1", "wifi1"))
        assertEquals(Net(setOf("switch1" to "wifi1"), mapOf("guests" to 30), setOf(1 to 30), setOf("wifi1")), net.within(s))
    }

    @Test
    fun `every effect is written and read back the same`() {
        val all = bank.events.flatMap { e -> e.choices.flatMap { listOfNotNull(it.success, it.failure) } + e.ignored + Outcome(e.onArrival, "") }.flatMap { it.effects }.distinct()
        all.forEach { assertEquals(it, Effect.parse(it.text())) }
        bank.events.filter { e -> !e.id.startsWith("ask_") && e.needs.isEmpty() && e.choices.none { it.work != null } && e.onArrival.isEmpty() }.forEach { e ->
            val back = EventJson.decode(org.json.JSONObject(EventJson.encode(e).toString()))
            assertEquals(e.choices, back.choices)
            assertEquals(e.ignored, back.ignored)
        }
    }

    private val written = """{"title":"Кофе на сервере","text":"Стажёр пролил кофе на стойку, и пахнет горелым.","from":"users","choices":[{"text":"Протереть","hours":1,"effects":["users.trust+3"],"result":"Высохло."},{"text":"Ничего","effects":["users.trust-4"],"result":"Пахнет."}],"ignored":{"effects":["users.trust-8"],"result":"Задымилось."}}"""
    private fun answer(vararg acts: String, event: String = written) = org.json.JSONObject("""{"acts":[${acts.joinToString { "{\"do\":\"$it\",\"why\":\"Причина.\"}" }}],"event":$event}""")

    @Test
    fun `a model acts for any entity but only inside the list`() {
        val s = start().copy(chapter = 3, entities = bank.entities)
        // Every number of every entity can be moved.
        s.entities.forEach { e -> Stat.entries.filter { e.kind in it.kinds }.forEach { st -> assertNull(Director.problem(s, Effect.Change(e.id, st, 1))) } }
        s.entities.filter { it.kind == EntityKind.DEVICE || it.kind == EntityKind.LINK }.forEach { assertNull(Director.problem(s, Effect.Power(it.id, false))) }
        s.entities.forEach { assertTrue(it.id, "- ${it.id} (" in Director.actions(s, bank)) }
        listOf("boss.trust-50", "me.trust+1", "ghost.trust+1", "boss.trust=0", "promote", "fact:managed", "later:promo_3@1", "drop:boss", "drop:pavel", "reveal:oleg", "vlan:router1@20", "wire:switch1-mars").forEach {
            assertNotNull(it, Director.problem(s, Effect.parse(it)!!))
        }
        val weak = s.copy(entities = s.entities.map { if (it.id == "boss") it.with(Stat.TRUST, 12) else it })
        assertNotNull("the model must not end the game", Director.problem(weak, Effect.parse("boss.trust-5")!!))
    }

    @Test
    fun `a turn of the model is applied, saved and leads to its event`() {
        val problems = mutableListOf<String>()
        var s = engine.tick(start().copy(aiShare = 100), day0 + 9 * HOUR, 0, true).state
        val raw = answer("down:wifi1", "boss.trust-3", "boss.trust-99", "nonsense")
        val turn = Director.read(raw, s, problems)!!
        assertEquals(2, problems.size)
        s = engine.arrive(s, turn, "Мир", "m", 4, problems.size).state
        assertFalse(s["wifi1"]!!.isUp)
        assertEquals("Причина. Причина.", s.log.single().result)
        val incident = s.incidents.single()
        assertEquals(listOf<Any>("Кофе на сервере", Incident.Source.AI, "m", 4, 2), listOf(incident.title, incident.source, incident.model, incident.seconds, incident.refused))
        assertEquals(2, incident.acts.size)
        assertEquals("a second answer for the same moment is dropped", s, engine.arrive(s, turn, "Мир").state)
        s = CareerCodec.decode(CareerCodec.encode(s))!!.also { assertEquals(s, it) }
        assertEquals("Кофе на сервере", engine.event(s, s.open.single())!!.title)
        val before = s["users"]!![Stat.TRUST]
        s = engine.decide(s, s.open.single().uid, 0).state
        assertEquals(before + 3, s["users"]!![Stat.TRUST])
        assertTrue("a decided event is not kept", s.custom.isEmpty())
        s = next(s.copy(nextEventAt = 100 * DAY))
        assertEquals("a thing switched off brings its repair", "repair", s.open.single().eventId)
        assertEquals(Incident.Source.CHAIN, s.incidents.last().source)
        s = engine.decide(s, s.open.single().uid, 0).state
        assertTrue(s["wifi1"]!!.isUp)
    }

    @Test
    fun `an event with a gift for silence or a wrong target is refused`() {
        val s = start()
        val twice = Director.read(answer(event = written.replace("\"hours\":1,\"effects\":[", "\"hours\":1,\"money\":10,\"effects\":[\"company.money-10\",")), s, mutableListOf())!!.event
        assertEquals("the price is taken once", listOf<Effect>(Effect.Change("users", Stat.TRUST, 3)), twice.choices[0].success.effects)
        fun problems(json: String) = mutableListOf<String>().also { Director.read(answer(event = json), s, it) }
        assertTrue(problems(written).isEmpty())
        assertTrue(problems(written.replace("users.trust-8", "users.trust+8")).any { "ignoring" in it })
        assertTrue(problems(written.replace("users.trust+3", "ghost.trust+3")).any { "ghost" in it })
        assertTrue(problems(written.replace("users.trust+3", "users.trust+30")).any { "at most" in it })
        assertTrue(problems(written.replace("users.trust+3", "fly")).any { "fly" in it })
        assertTrue(problems("""{"title":"x"}""").isNotEmpty())
        val again = s.copy(incidents = listOf(Incident(1, 0, "«Кофе на сервере!»", Incident.Source.AI)))
        val refused = mutableListOf<String>()
        assertNull(Director.read(answer(), again, refused))
        assertTrue("$refused", refused.any { "already happened" in it })
    }

    @Test
    fun `a talk changes trust once a day and a promise comes back`() {
        var s = start().copy(nextEventAt = 1000 * DAY, entities = bank.entities.filter { it.id in setOf("company", "me", "boss", "users", "router1", "pavel") })
        val talk = Talk(listOf(Talk.Mark.LISTENED, Talk.Mark.LISTENED, Talk.Mark.PROMISED), Talk.PromiseKind.TRAINING to "Отправлю вас на курс", isSecretTold = true)
        assertFalse(engine.canTalk(s, "users"))
        s = engine.finishTalk(s, "pavel", talk, "Разговор").state
        assertEquals("a repeated mark counts once", 55 + 6, s["pavel"]!![Stat.TRUST])
        assertTrue(s["pavel"]!!.isSecretKnown)
        assertEquals(7, s["me"]!![Stat.HOURS])
        assertEquals("only one talk a day", s, engine.finishTalk(s, "pavel", talk, "Разговор").state)
        assertEquals(1, s.promises.size)
        s = CareerCodec.decode(CareerCodec.encode(s))!!
        s = next(s)
        val event = engine.event(s, s.open.single())!!
        assertTrue("Отправлю вас на курс" in event.text)
        assertEquals("pavel", s.open.single().who)
        assertEquals(12, event.choices[0].money)
        val trust = s["pavel"]!![Stat.TRUST]
        val kept = engine.decide(s, s.open.single().uid, 0).state
        assertEquals(trust + 8, kept["pavel"]!![Stat.TRUST])
        assertTrue(kept.promises.isEmpty() && kept.custom.isEmpty())
        val late = generateSequence(1L) { it + 1 }.map { engine.decide(s.copy(seed = it), s.open.single().uid, 1).state }.first { it.planned.isNotEmpty() }
        assertEquals("the delayed promise is the same one", s.open.single().eventId, late.planned.single().eventId)
        assertEquals("pavel", late.planned.single().who)
        assertEquals(1, late.promises.size)
        val rude = engine.finishTalk(start().copy(entities = bank.entities), "oleg", Talk(listOf(Talk.Mark.BLAMED), isSecretTold = true), "Разговор").state
        assertFalse("nobody opens up to an accuser", rude["oleg"]!!.isSecretKnown)
        assertEquals(45 - 7, rude["oleg"]!![Stat.TRUST])
    }

    private fun grown(): CareerState = bank.entities.fold(start().copy(nextEventAt = 1000 * DAY)) { s, e -> if (s.has(e.id)) s else engine.apply(s, Effect.Add(e.id), 0).first }

    @Test
    fun `a breakdown hurts as many people as the wiring leaves without the network`() {
        fun lost(s: CareerState, id: String) = s["users"]!![Stat.TRUST] - engine.apply(s, Effect.Power(id, false), 1).first["users"]!![Stat.TRUST]
        val s = engine.apply(grown(), Effect.parse("wire:core1-switch2")!!, 0).first
        assertTrue(lost(s, "core1") > lost(s, "switch2") && lost(s, "switch2") > 0)
        val ring = listOf("wire:gw-core2", "wire:core2-switch1", "wire:core2-switch2", "wire:core1-core2", "stp:core1", "stp:core2").fold(s) { now, c -> engine.apply(now, Effect.parse(c)!!, 0).first }
        assertEquals("a second core hides the failure of the first", 0, lost(ring, "core1"))
        assertTrue(engine.weakSpots(s).any { "Ядро, первый узел" == it.name })
        assertFalse(engine.weakSpots(ring).any { "Ядро, первый узел" == it.name })
        fun told(from: CareerState): String {
            val down = engine.apply(from, Effect.Power("core1", false), 1).first
            return engine.text(down, bank["device_dies"]!!.text, "core1")
        }
        assertTrue(told(s), "Бухгалтерия" in told(s))
        assertTrue(told(ring), "ничего не заметили" in told(ring))
    }

    @Test
    fun `the worn thing is the one that breaks`() {
        val s = grown().let { g -> g.copy(entities = g.entities.map { if (it.kind == EntityKind.DEVICE) it.with(Stat.CONDITION, if (it.id == "wifi1") 5 else 100).with(Stat.LOAD, 10) else it }) }
        val hits = (1L..100L).mapNotNull { seed -> next(s.copy(seed = seed, planned = listOf(Planned("device_dies", s.time + HOUR)))).open.firstOrNull()?.who }
        assertEquals(100, hits.size)
        assertTrue("${hits.count { it == "wifi1" }}", hits.count { it == "wifi1" } > 40)
    }

    @Test
    fun `a virus goes where the map lets it and is cured by the player`() {
        val s = start().copy(nextEventAt = 1000 * DAY)
        val open = engine.apply(s, Effect.Outbreak("guests"), 1).first
        assertEquals(setOf("guests", "accounting", "sales", "server1"), open.infected)
        assertEquals(40, open["server1"]!![Stat.CONDITION])
        assertTrue(engine.exposed(s).isNotEmpty())
        val split = listOf("vlan:guests@30", "close:1-30").fold(s) { now, c -> engine.apply(now, Effect.parse(c)!!, 0).first }
        val held = engine.apply(split, Effect.Outbreak("guests"), 1).first
        assertEquals(setOf("guests"), held.infected)
        assertEquals(s["users"], held["users"])
        // Opened again, the untreated virus goes on at midnight.
        val leak = engine.apply(held, Effect.parse("open:1-30")!!, 0).first
        assertEquals(4, engine.tick(leak, day0 + DAY + HOUR, 0).state.infected.size)
        val cured = engine.cure(open, "Лечение").state
        assertTrue(cured.infected.isEmpty())
        assertEquals(8 - 5, cured["me"]!![Stat.HOURS])
    }

    @Test
    fun `equipment is cared for once a day and ordered through the supplier`() {
        var s = start().copy(nextEventAt = 1000 * DAY)
        val cared = engine.care(s, "router1", "x").state
        assertEquals(80, cared["router1"]!![Stat.CONDITION])
        assertEquals(cared, engine.care(cared, "router1", "x").state)
        fun trust(n: Int) = s.copy(entities = s.entities.map { if (it.id == "supplier1") it.with(Stat.TRUST, n) else it })
        assertTrue(engine.orderPrice(trust(90)) < engine.orderPrice(trust(20)))
        assertEquals(listOf(1, 2, 4), listOf(90, 50, 20).map { engine.orderDays(trust(it)) })
        s = engine.order(s, "router1", "x").state
        assertFalse(engine.canOrder(s, "router1"))
        assertEquals(40 - 22, s.money)
        val at = s.orders.single().at
        assertEquals(at - DAY, engine.apply(s, Effect.Orders(false), 1).first.orders.single().at)
        s = CareerCodec.decode(CareerCodec.encode(s))!!
        val tick = engine.tick(s, engine.wallOf(s, at), 0)
        assertTrue(tick.happenings.any { it.kind == Happening.Kind.DELIVERED })
        assertEquals(100, tick.state["router1"]!![Stat.CONDITION])
        assertTrue(tick.state.orders.isEmpty())
    }

    @Test
    fun `people give what is asked if they trust, once a day`() {
        fun trust(n: Int) = start().let { s -> s.copy(nextEventAt = 1000 * DAY, entities = s.entities.map { if (it.id == "boss") it.with(Stat.TRUST, n) else it }) }
        val budget = engine.asks(start(), "boss")!!.choices[0]
        assertTrue(engine.askChance(trust(80), "boss", budget) > engine.askChance(trust(20), "boss", budget))
        fun given(n: Int) = (1L..200L).count { engine.ask(trust(n).copy(seed = it), "boss", 0).state.money == 70 }
        assertTrue("${given(80)} ${given(20)}", given(80) > 150 && given(20) < 80)
        val once = engine.ask(trust(80), "boss", 0).state
        assertEquals(once, engine.ask(once, "boss", 1).state)
        assertEquals(LogEntry.Kind.DECISION, once.log.single().kind)
        assertFalse("nothing to bring sooner", engine.isAskable(trust(50), engine.asks(start(), "supplier1")!!.choices[1]))
        assertTrue(engine.bossBudget(trust(90)) > 0 && engine.bossBudget(trust(10)) < 0)
    }

    /** Plays to the end, deciding every event as soon as it comes. */
    private fun play(seed: Long, choose: (CareerState, List<Int>) -> Int?): CareerState {
        var s = start(seed)
        repeat(600) {
            if (!s.isRunning) return s
            val open = s.open.firstOrNull()
            s = if (open == null) next(s) else {
                val event = engine.event(s, open)!!
                val options = event.choices.indices.filter { engine.block(s, event.choices[it]) == null }
                val pick = if (options.isEmpty()) null else choose(s.copy(open = listOf(open)), options)
                if (pick == null) engine.tick(s, engine.wallOf(s, open.deadline) + 1, 0).state else act(s, open.uid, pick)
            }
        }
        return s
    }

    internal fun value(s: CareerState, index: Int): Int {
        val c = engine.event(s, s.open.single())!!.choices[index]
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

    @Test
    fun `trouble comes from where the company is weak`() {
        fun firsts(change: (Entity) -> Entity) = (1L..400L).map { seed ->
            val s = start(seed)
            next(s.copy(entities = s.entities.map(change), usedEvents = listOf("promo_0"), chapter = 1)).usedEvents[1]
        }
        fun share(id: String, change: (Entity) -> Entity) = firsts(change).count { it == id }
        val calm: (Entity) -> Entity = { it }
        val angryBoss: (Entity) -> Entity = { if (it.id == "boss") it.with(Stat.TRUST, 25) else it }
        val tired: (Entity) -> Entity = { if (it.id == "me") it.with(Stat.ENERGY, 15) else it }
        assertEquals(0, share("boss_cuts", calm) + share("tired_mistake", calm))
        assertTrue(share("boss_cuts", angryBoss) > 20)
        assertTrue(share("tired_mistake", tired) > 20)
        assertTrue(share("wifi_slow") { if (it.id == "wifi1") it.with(Stat.LOAD, 95) else it } > 1.5 * share("wifi_slow", calm))
    }
}
