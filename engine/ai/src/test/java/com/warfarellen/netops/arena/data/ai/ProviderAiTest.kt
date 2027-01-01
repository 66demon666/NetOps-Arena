package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Goal
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.engine.provider.WorldCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Jobs written by a model: only those whose own solution works in the engine reach the player. */
@RunWith(AndroidJUnit4::class)
class ProviderAiTest {
    private val config = AiConfig(apiKey = "k")
    private val world = Provider.newGame(1, 0, "Home").copy(research = Research.entries.toSet())

    private fun job(wires: List<String>, goals: String = """{"SERVED":92,"ONE_ADDRESS":1}""") = """{"title":"Notary","client":"Anna","text":"We have 25 computers and only one public address.",
        "groups":[{"segment":"OFFICE","hosts":25}],"exit_level":3,"attack":0,"goals":$goals,
        "solution":{"blocks":{"p":"PORTS","n":"NAT","r":"ROUTES","a":"ARP","c":"COPY","w":"REWRITE"},"wires":[${wires.joinToString { "\"$it\"" }}]}}"""
    private val router = listOf("p.j1 > clients.line", "p.j2 > internet.line", "p.rx > n.outside", "n.toInside > r.in", "r.route > n.inside", "n.toOutside > a.in", "a.known > w.in", "a.unknown > c.in", "c.all > p.tx", "w.ready > p.tx")

    private fun ask(vararg answers: String, world: World = this.world): Pair<Result<com.warfarellen.netops.arena.engine.provider.Order>, List<String>> {
        val prompts = mutableListOf<String>()
        val ai = ProviderAi { _, _, prompt, _ -> prompts += prompt; Result.success(answers[minOf(prompts.size, answers.size) - 1]) }
        return runBlocking { ai.order(config, world, "a notary", "MIDDLE") } to prompts
    }

    @Test fun aWorkingJobIsAcceptedAndPaid() {
        val (result, prompts) = ask(job(router))
        val order = result.getOrThrow()
        assertEquals(1, prompts.size)
        assertTrue("a notary" in prompts[0] && "MIDDLE" in prompts[0] && "NAT" in prompts[0])
        assertTrue(order.isAi && order.money > 0 && order.points > 0)
        assertEquals(mapOf(Goal.SERVED to 92, Goal.ONE_ADDRESS to 1), order.site!!.goals)
        val offered = Provider.offer(world, order)
        val back = WorldCodec.decode(WorldCodec.encode(offered))
        assertEquals("Notary", back!!.orders.last().title)
    }

    @Test fun aBrokenSolutionGoesBackWithTheReason() {
        val (result, prompts) = ask(job(router - "c.all > p.tx"), job(router))
        assertTrue(result.isSuccess)
        assertEquals(2, prompts.size)
        assertTrue(prompts[1], "does not reach" in prompts[1] && "%" in prompts[1])
    }

    @Test fun aJobThatNeverWorksIsNotOffered() {
        val (result, prompts) = ask(job(listOf("p.j1 > nowhere.line")))
        assertTrue(result.isFailure)
        assertTrue(prompts.size in 2..3)
    }

    @Test fun blocksThatAreNotStudiedAreRefused() {
        val fresh = world.copy(research = emptySet())
        assertFalse(BlockType.NAT in ProviderAi.known(fresh))
        assertTrue(ask(job(router), world = fresh).second[1].contains("not allowed: NAT"))
    }
}
