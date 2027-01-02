package com.warfarellen.netops.arena.game.events

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private class Stage(val numbers: Map<String, Int> = mapOf("fame" to 40, "energy" to 60, "money" to 500, "hours" to 10, "subs" to 100, "done" to 3, "know" to 12, "talk" to 5), val isFull: Boolean = true, override val people: List<Person> = listOf(Person(7, "Anna", "fitter", Dept.INSTALL, 50, 60))) : Scene {
    override fun number(key: String) = numbers[key] ?: 0
    override fun has(key: String) = isFull
}

class EventsTest {
    private val bank = Bank.of("ru")
    private val life = Life(bank)
    private fun ids() = generateSequence(1) { it + 1 }.iterator()

    @Test fun `both languages tell the same stories with the same consequences`() {
        val en = Bank.of("en")
        fun Story.bones() = listOf(id, from, isUrgent, hours, isOnce, isChained, needs, likelier, onArrival, fixed?.effects, ignored.effects, choices.map { listOf(it.hours, it.money, it.needs, it.chance, it.success.effects, it.failure?.effects) }, cast.map { c -> c.map { it.keys } })
        assertEquals(bank.stories.map { it.bones() }, en.stories.map { it.bones() })
        fun Plan.bones() = listOf(id, level, pay, hours, exercise, topic, questions, hint.isEmpty())
        assertEquals(bank.plans.map { it.bones() }, en.plans.map { it.bones() })
        assertEquals(bank.faces.map { it.dept }, en.faces.map { it.dept })
        assertTrue(en.stories.none { s -> (listOf(s.title, s.text, s.ignored.text) + s.choices.map { it.text + it.success.text }).any { t -> t.any { it in 'а'..'я' } } })
    }

    @Test fun `silence never pays and every story can be answered without money`() = bank.stories.forEach { s ->
        fun worth(o: Outcome) = o.effects.sumOf { when (it.verb) { Verb.FAME -> it.value * 8; Verb.MONEY -> it.value; Verb.ENERGY -> it.value * 2; Verb.MOOD -> it.value * 3; else -> 0 } }
        assertTrue(s.id, s.choices.any { it.money == 0 } || s.isChained)
        assertTrue("${s.id}: silence is the best answer", s.choices.any { worth(it.success) - it.money > worth(s.ignored) - 1 } || s.ignored.effects.isEmpty())
        s.choices.flatMap { it.success.effects + it.failure?.effects.orEmpty() }.filter { it.verb == Verb.LATER }.forEach { assertNotNull("${s.id}: ${it.target}", bank.story(it.target)) }
        s.needs.filter { it.key.startsWith("debt:") }.forEach { d -> assertTrue(d.key, bank.stories.any { x -> (x.choices.flatMap { it.success.effects } + x.ignored.effects).any { it.verb == Verb.DEBT && it.target == d.key.drop(5) } }) }
    }

    @Test fun `a day has a few events and the night is quiet`() {
        var e = Events(nextAt = 9 * Clock.HOUR)
        var came = 0; var night = 0; var offers = 0
        val r = Random(5); val ids = ids()
        for (minute in 0 until 20 * 24 * 60 step 10) {
            val t = minute * Clock.MINUTE
            if (t % Clock.DAY == 0L) e = life.midnight(e)
            val before = e.orders.size
            life.pass(e, t, Stage(), 20, false, ids, r).forEach { m -> e = m.events; came += m.arrived.size; if (Clock.isNight(t)) night += m.arrived.size }
            if (e.orders.size > before) offers++
        }
        assertTrue("$came", came in 40..110)
        assertTrue("$night of $came", night < came / 6)
        assertTrue("$offers", offers > 10)
    }

    @Test fun `a decision has its effects, the same story does not come back soon`() {
        val m = life.arrive(Events(), "net_tear", null, null, 0, Stage(), ids(), Random(1))!!
        assertEquals(listOf(Effect(Verb.TEAR)), m.effects)
        val open = m.events.copy(open = m.events.open.map { it.copy(fault = 55) })
        val done = life.fixed(open, 55, 1, Stage(), ids())!!
        assertTrue(done.events.open.isEmpty())
        assertEquals(32, done.events.fame)
        assertEquals(listOf(Effect(Verb.KNOW, "cables", 2)), done.effects)
    }

    @Test fun `unfinished work costs the name`() {
        val e = life.offer(Events(fame = 40), Stage(), 0, ids(), Random(2))!!
        val taken = life.take(e, e.orders.single().id, 0)
        val late = life.pass(taken.copy(nextAt = Long.MAX_VALUE), 5 * Clock.DAY, Stage(), 0, false, ids(), Random(1)).last()
        assertEquals(37, late.events.fame)
        assertEquals(1, late.lostOrders.size)
    }

    @Test fun `a model works only with what is allowed`() {
        fun story(happens: String, effect: String, ignored: String = "fame-3") = """{"title":"Кабель мешает дворнику","text":"Дворник просит убрать провод с дорожки у третьего подъезда.","from":"city","happens":[$happens],
            "choices":[{"text":"Убрать","hours":1,"effects":["$effect"],"result":"Убрали до обеда."},{"text":"Объяснить","chance":60,"effects":["fame+1"],"result":"Понял и ушёл.","fail_effects":["fame-1"],"fail_result":"Не понял."}],"ignored":{"effects":["$ignored"],"result":"Он убрал сам."}}"""
        val wrong = mutableListOf<String>()
        assertNotNull(Director.read(story("\"spoil\"", "fame+2"), Stage(), Events(), "ai_1", wrong))
        assertEquals(emptyList<String>(), wrong)
        listOf(story("", "money+900"), story("", "tear"), story("\"explode\"", "fame+1"), story("", "fame+1", ignored = "fame+1")).forEach { raw ->
            val p = mutableListOf<String>()
            val got = Director.read(raw, Stage(), Events(), "ai_1", p)
            assertTrue(raw, p.isNotEmpty())
            assertTrue(got == null || got.first.choices.all { c -> c.success.effects.none { it.verb == Verb.TEAR || it.value > 150 } })
        }
        val twice = Director.read(story("", "money-30").replace("\"hours\":1", "\"hours\":1,\"money\":30"), Stage(), Events(), "ai_1", mutableListOf())!!.first.choices.first()
        assertEquals(30 to emptyList<Effect>(), twice.money to twice.success.effects)
        assertNull(Director.read("not json", Stage(), Events(), "a", mutableListOf()))
    }

    @Test fun `effects are read back as they are written`() = bank.stories.flatMap { s -> s.onArrival + s.ignored.effects + s.choices.flatMap { it.success.effects } }.forEach { assertEquals(it, Effect.parse(it.text())) }
}
