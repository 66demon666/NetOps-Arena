package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.provider.Building
import com.warfarellen.netops.arena.engine.provider.Goal
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.engine.provider.WorldCodec
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Jobs written by a model: only those that can be done reach the player. */
@RunWith(AndroidJUnit4::class)
class ProviderAiTest {
    private val config = AiConfig(apiKey = "k")
    private val world = Provider.newGame(1, 0, "Home").copy(research = Research.entries.toSet())

    private fun job(segment: String = "OFFICE", hosts: Int = 25, goals: String = """{"SERVED":92,"ONE_ADDRESS":1}""") =
        """{"title":"Notary","client":"Anna","text":"We have $hosts computers and only one public address.","building":"clinic","groups":[{"segment":"$segment","name":"Archive","hosts":$hosts}],"exit_level":3,"goals":$goals}"""

    private fun ask(vararg answers: String, world: World = this.world): Pair<Result<Order>, List<String>> {
        val prompts = mutableListOf<String>()
        val ai = ProviderAi { _, _, prompt, _ -> prompts += prompt; Result.success(answers[minOf(prompts.size, answers.size) - 1]) }
        return runBlocking { ai.order(config, world, "a notary", "MIDDLE") } to prompts
    }

    @Test fun aPossibleJobIsAcceptedAndPaid() {
        val (result, prompts) = ask(job())
        val order = result.getOrThrow()
        assertEquals(1, prompts.size)
        assertTrue("a notary" in prompts[0] && "MIDDLE" in prompts[0] && "ONE_ADDRESS" in prompts[0])
        assertTrue(order.isAi && order.money > 0 && order.points > 0)
        assertEquals(mapOf(Goal.SERVED to 92, Goal.ONE_ADDRESS to 1), order.site!!.goals)
        val back = WorldCodec.decode(WorldCodec.encode(Provider.offer(world, order)))
        assertEquals("Notary", back!!.orders.last().title)
        assertEquals(Building.CLINIC, back.orders.last().site!!.building)
        assertEquals("Archive", back.orders.last().site!!.groups.single().name)
    }

    @Test fun aWrongJobGoesBackWithTheReason() {
        val (result, prompts) = ask(job(hosts = 500), job())
        assertTrue(result.isSuccess)
        assertEquals(2, prompts.size)
        assertTrue(prompts[1], "3-90 hosts" in prompts[1])
    }

    @Test fun aTrivialJobIsNotOffered() {
        val (result, prompts) = ask(job("FLATS", 3, """{"SERVED":85}"""))
        assertTrue(result.isFailure)
        assertTrue("plain hub" in prompts[1])
    }

    @Test fun goalsThatAreNotStudiedAreRefused() {
        val fresh = world.copy(research = emptySet())
        assertEquals(listOf(Goal.SERVED), ProviderAi.goals(fresh))
        assertTrue("ONE_ADDRESS is not allowed" in ask(job(), world = fresh).second[1])
    }

    @Test fun jobsWithOtherNetworksBringTheirCables() {
        val goals = ProviderAi.goals(world)
        assertTrue(Goal.SESSIONS in goals && Goal.PEERED in goals)
        assertTrue("a leak needs a network that already exists", Goal.NO_LEAK !in goals)
        assertEquals(listOf(Peer.METRO, Peer.LONGHAUL), ask(job(goals = """{"SERVED":90,"SESSIONS":2}""")).first.getOrThrow().site!!.uplinks)
        assertEquals(listOf(Peer.METRO, Peer.EXCHANGE), ask(job("FLATS", 40, """{"PEERED":85}""")).first.getOrThrow().site!!.uplinks)
        assertTrue("go only with" in ask(job(goals = """{"SESSIONS":2,"VOICE_DELAY":40}""")).second[1])
    }
}
