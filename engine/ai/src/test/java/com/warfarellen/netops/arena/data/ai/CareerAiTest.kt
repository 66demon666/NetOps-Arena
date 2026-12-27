package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.EventBank
import com.warfarellen.netops.arena.engine.career.Incident
import com.warfarellen.netops.arena.engine.career.OpenEvent
import com.warfarellen.netops.arena.model.DialogRun
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CareerAiTest {
    private val engine = CareerEngine()
    private val state = engine.apply(engine.start(1, 1_700_000_000_000), com.warfarellen.netops.arena.engine.career.Effect.Contract, 0).first.copy(entities = EventBank.builtIn.entities, chapter = 4)
    private val oleg = state["oleg"]!!
    private val prompts = mutableListOf<String>()
    private fun ai(vararg replies: String) = CareerAi { _, _, prompt, _ -> prompts += prompt; Result.success(replies[(prompts.size - 1).coerceAtMost(replies.size - 1)]) }
    private val event = """{"title":"Кофе на сервере","text":"Стажёр пролил кофе на стойку, пахнет.","from":"users","choices":[{"text":"Протереть","hours":1,"effects":["users.trust+3"],"result":"Высохло."},{"text":"Ничего","effects":["users.trust-4"],"result":"Пахнет."}],"ignored":{"effects":["users.trust-8"],"result":"Задымилось."}}"""

    @Test
    fun `the world is asked again when nothing in its turn can be used`() = runBlocking {
        val turn = ai("""{"acts":[{"do":"boss.trust-90","why":"x"}],"event":{}}""", """{"acts":[{"do":"boss.trust-3","why":"Директор ждал звонка."}],"event":$event}""").turn(AiConfig(), state).getOrThrow()
        assertEquals(2, prompts.size)
        assertTrue(prompts[1], "at most" in prompts[1])
        assertEquals(1, turn.turn.acts.size)
        assertEquals("Кофе на сервере", turn.turn.event.title)
        assertTrue(ai("""{"acts":[]}""").turn(AiConfig(), state).isFailure)
    }

    @Test
    fun `the prompt lists every entity and keeps secrets out of the player's sight`() {
        val p = CareerAi.turnPrompt(state)
        state.entities.forEach { assertTrue(it.id, "- ${it.id} (" in p) }
        assertTrue("does not know it" in p)
        val talk = DialogPrompts.reply(DialogRun.start(CareerAi.talk(state, oleg, "")), "")
        assertTrue(oleg.secret in talk)
        assertFalse(state.of(EntityKind.STAFF).filter { it.id != "oleg" }.any { it.secret in talk })
    }

    @Test
    fun `the prompt names what has happened and rolls the kind of situation`() {
        val hour = CareerState.HOUR
        val day = state.copy(time = 10 * hour, incidents = (1..30).map { Incident(it, 0, "История $it", Incident.Source.AI) })
        val p = CareerAi.turnPrompt(day)
        assertTrue(p, "История 30" in p && "История 6;" in p)
        assertFalse("only the latest", "История 5;" in p)
        fun kind(s: CareerState, seed: Int) = CareerAi.turnPrompt(s, random = kotlin.random.Random(seed)).substringAfter("The kind of situation: ", "").substringBefore(";")
        assertTrue((1..60).map { kind(day, it) }.distinct().size > 8)
        assertEquals("at night things only break", "", kind(day.copy(time = 2 * hour), 1))
        val event = EventBank.builtIn.events.first { it.cast.isNotEmpty() && '{' in it.title }
        val open = OpenEvent(900, event.id, 0, hour, cast = event.cast.fold(emptyMap()) { all, rows -> all + rows.first() })
        assertFalse("changing words are filled in", Regex("Already waiting.*\\{").containsMatchIn(CareerAi.turnPrompt(day.copy(open = listOf(open)))))
    }

    @Test
    fun `the subject of an incident is rolled and follows the state of the company`() {
        fun subjects(s: com.warfarellen.netops.arena.engine.career.CareerState) = (1..400).map { CareerAi.subject(s, kotlin.random.Random(it)) }
        val hour = com.warfarellen.netops.arena.engine.career.CareerState.HOUR
        val night = state.copy(time = 2 * hour)
        assertTrue("nobody asks for anything at night", subjects(night).none { it.startsWith("boss") || it.startsWith("users") })
        val state = state.copy(time = 10 * hour)
        val usual = subjects(state)
        assertTrue(usual.distinct().size > 8)
        assertTrue("nothing prevails", usual.groupingBy { it }.eachCount().values.max() < 100)
        val angry = state.copy(entities = state.entities.map { if (it.id == "boss") it.copy(stats = it.stats + (com.warfarellen.netops.arena.engine.career.Stat.TRUST to 5)) else it })
        assertTrue(subjects(angry).count { it.startsWith("boss") } > usual.count { it.startsWith("boss") })
        val withFault = (1..60).map { CareerAi.turnPrompt(state, random = kotlin.random.Random(it)) }.count { "This time include the act \"fault:" in it }
        assertTrue("$withFault", withFault in 5..30)
    }
}
