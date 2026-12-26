package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.NetworkDomain
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import org.junit.runner.RunWith

/** What is actually sent to the provider, checked without a network. */
@RunWith(AndroidJUnit4::class)
class LlmClientRequestTest {

    private val config = AiConfig(AiProvider.OPENAI_COMPATIBLE, "key", "o-test", "https://api.example.com/v1")
    private val sent: MutableList<JSONObject> = Collections.synchronizedList(mutableListOf())

    private fun client(answer: (JSONObject) -> Pair<Int, String>): LiveNetworkSimulatorClient {
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val buffer = Buffer().also { chain.request().body!!.writeTo(it) }
            val body = JSONObject(buffer.readUtf8()).also { sent += it }
            val (code, text) = answer(body)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("m")
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }).build()
        return LiveNetworkSimulatorClient(ModularTopologyEngine(), ModularSubnetEngine(), LlmHttp(http, 1, 1L, { }))
    }

    private fun ok(content: String): Pair<Int, String> = 200 to JSONObject().put(
        "choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))
    ).toString()

    private fun exactTasks(vararg answers: String): String = JSONObject().put("questions", JSONArray().apply {
        answers.forEachIndexed { i, a ->
            put(
                JSONObject().put("domain", "ROUTING_L3").put("challengeType", "EXACT_INPUT").put("title", "Task $i")
                    .put("scenario", "Scenario $i").put("expectedAnswers", JSONArray().put(a)).put("difficulty", 2)
            )
        }
    }).toString()

    private fun chat(client: LiveNetworkSimulatorClient) = runBlocking {
        client.completeJson(config, "Return JSON.", listOf(SimTurnMessage("user", "hi")))
    }

    @Test
    fun `a refused optional field is dropped once and remembered`() {
        val client = client { body ->
            if (body.has("temperature")) 400 to """{"error":{"message":"Unsupported value: 'temperature'"}}""" else ok("{}")
        }
        assertTrue(chat(client).isSuccess)
        assertTrue(chat(client).isSuccess)
        assertEquals(listOf(true, false, false), sent.map { it.has("temperature") })
        assertTrue("JSON mode was not the problem and stays", sent.all { it.has("response_format") })
    }

    @Test
    fun `an unrelated client error is not retried`() {
        val client = client { 400 to """{"error":{"message":"model not found"}}""" }
        assertTrue(chat(client).isFailure)
        assertEquals(1, sent.size)
    }

    @Test
    fun `a set of tasks is solved in one request`() = runBlocking {
        val client = client { ok("""{"answers":[{"task":1,"answer":"right"},{"task":3,"answer":"other"},{"task":2,"answer":"right"}]}""") }
        val tasks = client.parseAiQuizQuestions(exactTasks("right", "right", "right"), "m").getOrThrow()
        assertEquals(listOf("Task 0", "Task 1"), client.verifyQuestions(config, tasks).map { it.title })
        assertEquals(1, sent.size)
        val text = sent.single().getJSONArray("messages").getJSONObject(1).getString("content")
        assertTrue("=== TASK 3 ===" in text && "Scenario 2" in text)
        assertFalse("the key is not shown", "right" in text)
    }

    @Test
    fun `answers left out of the set are asked one by one`() = runBlocking {
        val client = client { if (sent.size == 1) ok("""{"answers":[{"task":1,"answer":"right"}]}""") else ok("""{"answer":"other"}""") }
        val tasks = client.parseAiQuizQuestions(exactTasks("right", "right"), "m").getOrThrow()
        assertEquals(listOf("Task 0"), client.verifyQuestions(config, tasks).map { it.title })
        assertEquals(2, sent.size)
    }

    @Test
    fun `answers are verified in parallel but never more than the limit`() = runBlocking {
        val running = AtomicInteger()
        val peak = AtomicInteger()
        val client = client {
            peak.accumulateAndGet(running.incrementAndGet()) { a, b -> maxOf(a, b) }
            Thread.sleep(80)
            running.decrementAndGet()
            ok("""{"answer":"right"}""")
        }
        val tasks = client.parseAiQuizQuestions(exactTasks("right", "wrong", "right", "right", "wrong", "right"), "m").getOrThrow()
        val kept = client.verifyQuestions(config, tasks)
        assertEquals("order is kept, wrong answers are dropped", listOf("Task 0", "Task 2", "Task 3", "Task 5"), kept.map { it.title })
        assertTrue("peak ${peak.get()}", peak.get() in 2..LiveNetworkSimulatorClient.VERIFY_PARALLELISM)
    }

    private fun single(client: LiveNetworkSimulatorClient, type: ChallengeType) = runBlocking {
        client.generateOrEditSingleQuestion(config, "make one", null, NetworkDomain.ROUTING_L3, "ROUTING_L3", "t", type, 2)
    }

    @Test
    fun `a single task of another type is an error, not a silent swap`() {
        assertTrue(single(client { ok(exactTasks("right")) }, ChallengeType.ORDERED_SEQUENCE).isFailure)
    }

    @Test
    fun `a single task with an unconfirmed answer is rejected`() {
        val calls = AtomicInteger()
        val wrong = client { if (calls.incrementAndGet() == 1) ok(exactTasks("right")) else ok("""{"answer":"other"}""") }
        assertTrue(single(wrong, ChallengeType.EXACT_INPUT).isFailure)
        calls.set(0)
        val good = client { if (calls.incrementAndGet() == 1) ok(exactTasks("right")) else ok("""{"answer":"right"}""") }
        assertTrue(single(good, ChallengeType.EXACT_INPUT).isSuccess)
    }

    @Test
    fun `compact history keeps the first and last replies and only the newest diagram`() {
        fun reply(n: Int) = SimTurnMessage("model", """{"terminalOutput":"out$n","hiddenState":"s","topologyGraph":{"nodes":[$n]}}""")
        fun action(n: Int) = SimTurnMessage("user", "cmd$n\n\n[Engineer edited the diagram on the bench, current state (JSON): {$n}]")
        val history = listOf(SimTurnMessage("user", "start"), reply(1), action(1), reply(2), action(2), reply(3))
        val compact = LiveNetworkSimulatorClient.compactHistory(history)

        assertEquals(history.map { it.role }, compact.map { it.role })
        assertEquals(history[1], compact[1])
        assertEquals(history[5], compact[5])
        assertFalse(compact[3].rawText.contains("topologyGraph"))
        assertTrue(compact[3].rawText.contains("out2") && compact[3].rawText.contains("hiddenState"))
        assertTrue(compact[2].rawText.startsWith("cmd1") && !compact[2].rawText.contains("{1}"))
        assertTrue("still counts as an edited diagram", compact[2].rawText.contains("Engineer edited the diagram"))
        assertEquals(history[4], compact[4])
    }

    @Test
    fun `assistant chat is cut to the latest messages and starts with a question`() {
        val history = (0 until 41).map { SimTurnMessage(if (it % 2 == 0) "user" else "model", "m$it") }
        val cut = AssistantAgent.trimChat(history)
        assertEquals("user", cut.first().role)
        assertEquals("m40", cut.last().rawText)
        assertTrue(cut.size <= 16)
        assertFalse(cut.any { it.rawText == "m0" })
    }
}
