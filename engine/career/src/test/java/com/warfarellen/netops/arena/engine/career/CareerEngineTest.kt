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
        val places = Net.nodes.map { it.id }.toSet()
        assertEquals(bank.events.size, bank.events.map { it.id }.toSet().size)
        val added = bank.events.flatMap { e -> e.choices.flatMap { it.success.effects + it.failure?.effects.orEmpty() } + e.ignored.effects + e.onArrival }
        val first = start().entities.map { it.id }
        bank.events.forEach { e ->
            fun check(ok: Boolean, what: Any) = assertTrue("${e.id}: $what", ok)
            check(e.from in ids + setOf("self", "monitor"), e.from)
            check(e.choices.isNotEmpty() && e.ignored.text.isNotBlank(), "choices")
            if (e.from == "\$who") check(e.with != null, "with")
            e.needs.forEach { n ->
                when (n.verb) {
                    "debt" -> { check(n.arg in bank.debts, n); if (!n.isNegative) check(Effect.AddDebt(n.arg) in added, "nobody makes the debt ${n.arg}") }
                    "fact" -> check(Effect.AddFact(n.arg) in added, "nobody makes the fact ${n.arg}")
                    "has", "<", ">" -> { check(n.arg in ids, n); if (!n.isNegative) check(n.arg in first || Effect.Add(n.arg) in added, "nobody adds ${n.arg}") }
                }
            }
            e.choices.forEach { c -> check(c.work == null || bank.work(c.work) != null, "work ${c.work}") }
            (e.choices.flatMap { listOfNotNull(it.success, it.failure) } + e.ignored + Outcome(e.onArrival, "on")).forEach { o ->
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
                        is Effect.Rewire -> when (val c = f.change) {
                            is NetChange.Wire -> check(listOf(c.a, c.b).all { it == "gw" || it in places }, c)
                            is NetChange.Vlan -> check(c.node in places && c.vlan in Net.VLANS, c)
                            is NetChange.Stp -> check(c.node in places, c)
                            is NetChange.Pass -> Unit
                        }
                        is Effect.AddFact, Effect.Promote, Effect.BreakLoops -> Unit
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
        val back = generateSequence(s) { p -> engine.skip(p.open.fold(engine.seen(p)) { a, o -> act(a, o.uid, a.let { engine.event(a, o)!!.choices.indexOfFirst { c -> engine.block(a, c) == null } }) }).state }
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

    /** Takes a choice; a work is done the way the base suggests. */
    private fun act(s: CareerState, uid: Int, index: Int): CareerState {
        val work = engine.work(engine.event(s, s.open.first { it.uid == uid })!!.choices[index]) ?: return engine.decide(s, uid, index).state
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
        var s = start().copy(open = listOf(OpenEvent(9, "office_party_speaker", 0, 6 * HOUR)), nextId = 10, nextEventAt = 100 * HOUR)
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
        assertEquals("own_loop", engine.skip(bad).state.open.single().eventId)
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
        bank.events.filter { e -> e.needs.isEmpty() && e.choices.none { it.work != null } && e.onArrival.isEmpty() }.forEach { e ->
            val back = EventJson.decode(org.json.JSONObject(EventJson.encode(e).toString()))
            assertEquals(e.choices, back.choices)
            assertEquals(e.ignored, back.ignored)
        }
    }

    private fun answer(vararg acts: String, events: String = "") = org.json.JSONObject("""{"acts":[${acts.joinToString { "{\"do\":\"$it\",\"why\":\"Причина.\"}" }}],"events":[$events]}""")
    private val written = """{"title":"Кофе на сервере","text":"Стажёр пролил кофе на стойку, и пахнет горелым.","from":"users","in_hours":2,"choices":[{"text":"Протереть","hours":1,"effects":["users.trust+3"],"result":"Высохло."},{"text":"Ничего","effects":["users.trust-4"],"result":"Пахнет."}],"ignored":{"effects":["users.trust-8"],"result":"Задымилось."}}"""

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
        var s = engine.direct(start(), true).copy(nextEventAt = 100 * HOUR)
        val turn = Director.read(answer("down:wifi1", "boss.trust-3", "boss.trust-99", "nonsense", events = written), s, problems)
        assertEquals(2, problems.size)
        s = engine.direct(s, turn, "Мир").state
        assertFalse(s["wifi1"]!!.isUp)
        assertEquals("Причина. Причина.", s.log.single().result)
        s = CareerCodec.decode(CareerCodec.encode(s))!!.also { assertEquals(s, it) }
        s = engine.skip(s).state
        assertEquals("a thing switched off brings its repair", "repair", s.open.single().eventId)
        assertEquals(s.log.single().id, s.open.single().cause)
        s = engine.decide(s, s.open.single().uid, 0).state
        assertTrue(s["wifi1"]!!.isUp)
        s = engine.skip(s.copy(nextEventAt = 100 * HOUR)).state
        assertEquals("Кофе на сервере", engine.event(s, s.open.single())!!.title)
        val before = s["users"]!![Stat.TRUST]
        s = engine.decide(s, s.open.single().uid, 0).state
        assertEquals(before + 3, s["users"]!![Stat.TRUST])
        assertTrue("a decided event is not kept", s.custom.isEmpty())
    }

    @Test
    fun `an event with a gift for silence or a wrong target is refused`() {
        val s = start()
        val twice = Director.read(answer(events = written.replace("\"hours\":1,\"effects\":[", "\"hours\":1,\"money\":10,\"effects\":[\"company.money-10\",")), s, mutableListOf()).events.single().first
        assertEquals("the price is taken once", listOf<Effect>(Effect.Change("users", Stat.TRUST, 3)), twice.choices[0].success.effects)
        fun problems(json: String) = mutableListOf<String>().also { Director.read(answer(events = json), s, it) }
        assertTrue(problems(written).isEmpty())
        assertTrue(problems(written.replace("users.trust-8", "users.trust+8")).any { "ignoring" in it })
        assertTrue(problems(written.replace("users.trust+3", "ghost.trust+3")).any { "ghost" in it })
        assertTrue(problems(written.replace("users.trust+3", "users.trust+30")).any { "at most" in it })
        assertTrue(problems(written.replace("users.trust+3", "fly")).any { "fly" in it })
        assertTrue(problems("""{"title":"x"}""").isNotEmpty())
    }

    @Test
    fun `a talk changes trust once a day and a promise comes back`() {
        var s = start().copy(nextEventAt = 1000 * HOUR, entities = bank.entities.filter { it.id in setOf("company", "me", "boss", "users", "router1", "pavel") })
        val talk = Talk(listOf(Talk.Mark.LISTENED, Talk.Mark.LISTENED, Talk.Mark.PROMISED), Talk.PromiseKind.TRAINING to "Отправлю вас на курс", isSecretTold = true)
        assertFalse(engine.canTalk(s, "users"))
        s = engine.finishTalk(s, "pavel", talk, "Разговор").state
        assertEquals("a repeated mark counts once", 55 + 6, s["pavel"]!![Stat.TRUST])
        assertTrue(s["pavel"]!!.isSecretKnown)
        assertEquals(7, s["me"]!![Stat.HOURS])
        assertEquals("only one talk a day", s, engine.finishTalk(s, "pavel", talk, "Разговор").state)
        assertEquals(1, s.promises.size)
        s = CareerCodec.decode(CareerCodec.encode(s))!!
        s = generateSequence(s) { engine.skip(engine.seen(it)).state }.first { it.open.isNotEmpty() }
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

    /** Plays to the end, deciding every event as soon as it comes. */
    private fun play(seed: Long, pace: Pace = Pace.NORMAL, choose: (CareerState, List<Int>) -> Int?): CareerState {
        var s = start(seed, pace)
        repeat(600) {
            if (!s.isRunning) return s
            s = engine.seen(s)
            val open = s.open.firstOrNull()
            s = if (open == null) engine.skip(s).state else {
                val event = engine.event(s, open)!!
                val options = event.choices.indices.filter { engine.block(s, event.choices[it]) == null }
                val pick = if (options.isEmpty()) null else choose(s.copy(open = listOf(open)), options)
                if (pick == null) engine.tick(s, engine.wallOf(s, open.deadline, 0) + 1, 0).state else act(s, open.uid, pick)
            }
        }
        return s
    }

    private fun value(s: CareerState, index: Int): Int {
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
}
