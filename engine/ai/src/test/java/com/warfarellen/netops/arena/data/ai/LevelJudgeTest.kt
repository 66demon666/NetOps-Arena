package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopologyObjective
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LevelJudgeTest {
    private val config = AiConfig(AiProvider.OPENAI_COMPATIBLE, "k", "m", "https://api.example.com/v1")

    /** Answers the judge requests one after another with the given level lists. */
    private fun client(vararg replies: List<Int>): LiveNetworkSimulatorClient {
        val queue = ArrayDeque(replies.toList())
        return LiveNetworkSimulatorClient(
            ModularTopologyEngine(), ModularSubnetEngine(),
            LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
                val levels = queue.removeFirst().mapIndexed { i, l -> JSONObject().put("n", i + 1).put("basic", l == 1)
                    .put("shortcut", if (l == 3) "" else "r$i").put("facts", JSONArray(listOf("x", "y"))).put("interacting", l == 3) }
                val content = JSONObject().put("tasks", JSONArray(levels)).toString()
                val body = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))).toString()
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("m")
                    .body(body.toResponseBody("application/json".toMediaType())).build()
            }).build(), 1, 1L, { })
        )
    }

    private fun q(title: String) = ChallengeQuestion(
        id = title, domain = NetworkDomain.ROUTING_L3, topicId = "t", modeTag = GameMode.AI_QUIZ, difficulty = 3,
        title = title, scenario = "s", expectedAnswers = listOf("a"), postMortem = "p", standardRef = "r"
    )

    @Test
    fun offLevelTasksAreReplaced() = runBlocking {
        var note = ""
        val out = client(listOf(3, 1), listOf(3)).ensureLevel(config, listOf(q("a"), q("b")), level = 3, count = 2, rounds = 1) { missing, n, avoid ->
            assertEquals(1, missing); assertTrue("b" in avoid); note = n
            listOf(q("c"))
        }
        assertEquals(listOf("a", "c"), out.fitting.map { it.title })
        assertTrue(note.contains("\"b\": level 1; one known fact is enough: r1"))
    }

    @Test
    fun whenNothingFitsTheTasksKeepTheirRealLevel() = runBlocking {
        val out = client(listOf(1, 2)).ensureLevel(config, listOf(q("a"), q("b")), level = 3, count = 2, rounds = 1) { _, _, _ -> emptyList() }
        assertEquals(listOf(1, 2), out.others.map { it.difficulty })
    }

    @Test
    fun anUnreadableJudgeTrustsTheRequestedLevel() = runBlocking {
        val out = client(emptyList(), emptyList()).ensureLevel(config, listOf(q("a")), level = 1, count = 1, rounds = 1) { _, _, _ -> error("must not regenerate") }
        assertEquals(listOf(1), out.fitting.map { it.difficulty })
        assertEquals(emptyMap<Int, LevelJudge.Verdict>(), LevelJudge.parse("garbage", 2))
        assertEquals(setOf(1), LevelJudge.parse("""{"tasks":[{"n":2,"basic":true},{"n":9,"basic":true},{"n":1}]}""", 2).keys)
    }

    @Test
    fun levelIsDerivedFromTheDescriptionNotFromTheStory() {
        assertEquals(1, LevelJudge.level("standard order of states", basic = true, facts = 5, interacting = true))
        assertEquals(2, LevelJudge.level("EXSTART means MTU mismatch", basic = false, facts = 4, interacting = false))
        assertEquals(2, LevelJudge.level("", basic = false, facts = 3, interacting = false))
        assertEquals(3, LevelJudge.level("", basic = false, facts = 3, interacting = true))
        assertTrue(LevelJudge.parse("""{"tasks":[{"n":2,"basic":false,"sameAs":1}]}""", 2).getValue(1).duplicate)
        assertEquals(1, LevelJudge.parse("```json\n[{\"n\":1,\"basic\":true,\"shortcut\":\"x\"}]\n```", 1).getValue(0).level)
    }

    @Test
    fun topologyLevelIsCountedByCode() {
        val one = TopologyObjective(requiredReachablePairs = listOf("a" to "b"))
        val five = one.copy(forbidCycles = true, minLinkDisjointPaths = 2, maxPathCost = 40, requiredIntermediateNodeId = "TYPE:FIREWALL")
        assertEquals(null, TopologyLevel.problem(one, 1))
        assertEquals(1, TopologyLevel.actual(one, 3))
        assertEquals(3, TopologyLevel.actual(five, 3))
        assertEquals(3, TopologyLevel.actual(five, 1))
        assertTrue(TopologyLevel.problem(five, 1)!!.contains("5 requirements"))
    }
}
