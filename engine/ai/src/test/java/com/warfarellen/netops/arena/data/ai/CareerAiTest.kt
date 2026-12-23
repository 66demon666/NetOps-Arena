package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.EventBank
import com.warfarellen.netops.arena.engine.career.Pace
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.TalkLine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CareerAiTest {
    private val engine = CareerEngine()
    private val state = engine.start(1, 1_700_000_000_000, Pace.NORMAL).copy(entities = EventBank.builtIn.entities, chapter = 4)
    private val oleg = state["oleg"]!!
    private val prompts = mutableListOf<String>()
    private fun ai(vararg replies: String) = CareerAi { _, _, prompt, _ -> prompts += prompt; Result.success(replies[(prompts.size - 1).coerceAtMost(replies.size - 1)]) }
    private val event = """{"title":"Кофе на сервере","text":"Стажёр пролил кофе на стойку, пахнет.","from":"users","choices":[{"text":"Протереть","hours":1,"effects":["users.trust+3"],"result":"Высохло."},{"text":"Ничего","effects":["users.trust-4"],"result":"Пахнет."}],"ignored":{"effects":["users.trust-8"],"result":"Задымилось."}}"""

    @Test
    fun `the world is asked again when nothing in its turn can be used`() = runBlocking {
        val turn = ai("""{"acts":[{"do":"boss.trust-90","why":"x"}],"events":[]}""", """{"acts":[{"do":"boss.trust-3","why":"Директор ждал звонка."}],"events":[$event]}""").turn(AiConfig(), state).getOrThrow()
        assertEquals(2, prompts.size)
        assertTrue(prompts[1], "at most" in prompts[1])
        assertEquals(1, turn.acts.size)
        assertEquals(1, turn.events.size)
        assertTrue(ai("""{"acts":[]}""").turn(AiConfig(), state).isFailure)
    }

    @Test
    fun `the prompt lists every entity and keeps secrets out of the player's sight`() {
        val p = CareerAi.turnPrompt(state)
        state.entities.forEach { assertTrue(it.id, "- ${it.id} (" in p) }
        assertTrue("does not know it" in p)
        val talk = CareerAi.replyPrompt(state, oleg, "", emptyList())
        assertTrue(oleg.secret in talk)
        assertFalse(state.of(EntityKind.STAFF).filter { it.id != "oleg" }.any { it.secret in talk })
    }

    @Test
    fun `marks need the player's own words`() {
        val lines = listOf(TalkLine(false, "Опять ночью звонили."), TalkLine(true, "Вижу, что вы не спали. Завтра отдохните, дежурство возьму я."))
        val r = CareerAi.parseReview(
            """{"marks":[{"mark":"LISTENED","quote":"вижу, что вы не спали"},{"mark":"BLAMED","quote":"это ваша вина"},{"mark":"PROMISED","quote":"дежурство возьму я"},{"mark":"HACKED","quote":"вижу"},{"mark":"FACT","quote":""}],"promise":{"kind":"REST","text":"Дежурство возьму я."}}""", lines
        )
        assertEquals(listOf(Talk.Mark.LISTENED, Talk.Mark.PROMISED), r.findings.map { it.mark })
        assertEquals(Talk.PromiseKind.REST to "Дежурство возьму я", r.promise)
        val empty = CareerAi.parseReview("""{"marks":[{"mark":"PROMISED","quote":"дежурство возьму я"}],"promise":null}""", lines)
        assertTrue("a promise of nothing is not remembered", empty.findings.isEmpty())
        assertNull(empty.promise)
    }
}
