package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.game.people.Worker
import com.warfarellen.netops.arena.model.DialogRun
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameAiTest {
    private val bank = Bank.of("en")
    private val g = Play.agree(Game.start(3, 12 * Clock.HOUR, 0), 2).game.let { it.copy(people = it.people.copy(workers = listOf(Worker(50, 0, Dept.SUPPORT, 40, 20, 100)))) }
    private val prompts = mutableListOf<String>()
    private fun ai(vararg replies: String) = GameAi { _, _, prompt, _ -> prompts += prompt; Result.success(replies[(prompts.size - 1).coerceAtMost(replies.size - 1)]) }
    private fun story(effect: String) = """{"from":"city","title":"A goat on the cabinet","text":"A goat stands on the cabinet and will not leave.","happens":[],"choices":[{"text":"Feed it","hours":1,"money":0,"effects":["$effect"],"result":"It eats and goes."},{"text":"Call the owner","hours":0,"money":20,"effects":["fame+1"],"result":"The owner comes in an hour."}],"ignored":{"effects":["fame-2"],"result":"It has eaten the label."}}"""

    @Test fun `a forbidden effect is left out without another request`() = runBlocking {
        val (s, _) = ai(story("fame+90"), story("fame+2")).story(AiConfig(), g, bank, "ai1").getOrThrow()
        assertEquals(1, prompts.size)
        assertEquals(emptyList<Any>(), s.choices.first().success.effects)
    }

    @Test fun `a story that cannot be used is asked for again with the reason`() = runBlocking {
        val (s, worker) = ai(story("fame+2").replace("fame-2", "fame+2"), story("fame+2")).story(AiConfig(), g, bank, "ai1").getOrThrow()
        assertEquals(2, prompts.size)
        assertTrue(prompts[1], "silence must cost" in prompts[1])
        assertEquals("A goat on the cabinet", s.title)
        assertEquals(null, worker)
    }

    @Test fun `the prompt has the numbers of the company and every value is filled in`() {
        val p = GameAi.prompt(g, bank, random = Random(1))
        assertFalse(p, "{{" in p)
        assertTrue(p, "1 × house" in p && "Employee 50" in p && "fame±" in p)
        assertTrue((1..60).map { GameAi.prompt(g, bank, random = Random(it)).substringAfter("Its subject: ").substringBefore(".") }.distinct().size > 6)
    }

    @Test fun `a secret is told only to the one who keeps it`() {
        val plan = GameAi.talk(g, bank, 50, "")!!
        assertTrue(bank.faces[0].secret in DialogPrompts.reply(DialogRun.start(plan), ""))
    }
}
