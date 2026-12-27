package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiUsageTest {
    private val calls = mutableListOf<AiCall>()
    private val deepSeek = AiConfig(AiProvider.OPENAI_COMPATIBLE, "secret", "deepseek-flash", "https://api.deepseek.com")

    private fun client(code: Int = 200, body: (JSONObject?) -> String): LiveNetworkSimulatorClient {
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val sent = chain.request().body?.let { b -> JSONObject(Buffer().also { b.writeTo(it) }.readUtf8()) }
            val text = body(sent)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).message("m")
                .code(if (text.startsWith("400")) 400 else code)
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }).build()
        return LiveNetworkSimulatorClient(ModularTopologyEngine(), ModularSubnetEngine(), LlmHttp(http, 1, 1L, { }))
            .apply { onCall = { calls += it } }
    }

    private fun ask(client: LiveNetworkSimulatorClient, config: AiConfig = deepSeek, onText: ((String) -> Unit)? = null) = runBlocking {
        client.completeJson(config, "Return JSON.", listOf(SimTurnMessage("user", "hi")), onText = onText)
    }

    @Test
    fun `a reply of DeepSeek is logged with its tokens, activity and generation`() = runBlocking {
        val client = client {
            """{"choices":[{"message":{"content":"{}"},"finish_reason":"stop"}],"usage":{"prompt_tokens":1000,"completion_tokens":500,
               "prompt_cache_hit_tokens":600,"prompt_cache_miss_tokens":400,"completion_tokens_details":{"reasoning_tokens":200}}}"""
        }
        withContext(AiRun("r", "BGP")) { client.completeJson(deepSeek.forActivity(AiActivity.LESSON), "Return JSON.", listOf(SimTurnMessage("user", "hi"))) }
        val call = calls.single()
        assertEquals(TokenUsage(1000, 600, 500, 200), call.usage)
        assertEquals(AiActivity.LESSON, call.activity)
        assertEquals("api.deepseek.com" to "deepseek-flash", call.host to call.model)
        assertEquals("r" to "BGP", call.run?.let { it.id to it.title })
        assertFalse(call.toString().contains("secret"))
    }

    @Test
    fun `a stream is asked for the tokens and they are read from its last event`() {
        val sent = mutableListOf<JSONObject>()
        val client = client {
            sent += it!!
            "data: {\"usage\":null,\"choices\":[{\"delta\":{\"content\":\"{}\"}}]}\n\n" +
                "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\n\n" +
                "data: {\"choices\":[],\"usage\":{\"prompt_tokens\":7,\"completion_tokens\":3}}\n\ndata: [DONE]\n\n"
        }
        assertTrue(ask(client) { }.isSuccess)
        assertTrue(sent.single().getJSONObject("stream_options").getBoolean("include_usage"))
        assertEquals(TokenUsage(7, 0, 3), calls.single().usage)
    }

    @Test
    fun `a server that refuses the token count still streams`() {
        val sent = mutableListOf<JSONObject>()
        val client = client {
            sent += it!!
            if (it.has("stream_options")) "400 unknown field stream_options" else "data: {\"choices\":[{\"delta\":{\"content\":\"{}\"},\"finish_reason\":\"stop\"}]}\n\n"
        }
        assertTrue(ask(client) { }.isSuccess)
        assertTrue(sent.last().getBoolean("stream"))
        assertNull(calls.single().usage)
    }

    @Test
    fun `thoughts of Gemini and cached input of Claude are counted the same way as elsewhere`() {
        val gemini = JSONObject("""{"usageMetadata":{"promptTokenCount":10,"cachedContentTokenCount":4,"candidatesTokenCount":5,"thoughtsTokenCount":20}}""")
        assertEquals(TokenUsage(10, 4, 25, 20), TokenUsage.of(gemini, StreamText.Format.GEMINI))
        val stream = StreamText(StreamText.Format.ANTHROPIC, {})
        stream.start()
        stream.event("""{"type":"message_start","message":{"usage":{"input_tokens":10,"cache_read_input_tokens":90,"output_tokens":1}}}""")
        stream.event("""{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":40}}""")
        assertEquals(TokenUsage(100, 90, 40), stream.usage)
    }

    @Test
    fun `failed and stopped requests are logged too`() = runBlocking {
        ask(client(401) { """{"error":{"message":"no"}}""" })
        assertEquals(AiErrorKind.BAD_KEY, calls.single().error?.kind)
        calls.clear()
        val asked = CompletableDeferred<Unit>()
        val slow = client { asked.complete(Unit); Thread.sleep(300); "{}" }
        val job = launch { slow.completeJson(deepSeek, "s", listOf(SimTurnMessage("user", "hi"))) }
        asked.await()
        job.cancelAndJoin()
        assertTrue(calls.single().isStopped)
        assertNull(calls.single().usage)
    }

    @Test
    fun `DeepSeek costs twice as much in its peak hours`() {
        val monday = 1_798_416_000_000L // 2026-12-28 00:00 UTC
        val hour = 3_600_000L
        val peak = (0L until 24L).filter { AiPrices.isDeepSeekPeak(monday + it * hour) }
        assertEquals(listOf(1L, 2L, 3L, 6L, 7L, 8L, 9L), peak)
        assertFalse(AiPrices.isDeepSeekPeak(monday - 24 * hour + 2 * hour))
        val usage = TokenUsage(1_000_000, 500_000, 1_000_000)
        assertEquals(0.075 + 0.0015 + 0.6, AiPrices.at("api.deepseek.com", "deepseek-flash", monday)!!.cost(usage), 1e-9)
        assertEquals(2 * 0.6765, AiPrices.at("api.deepseek.com", "deepseek-flash", monday + 2 * hour)!!.cost(usage), 1e-9)
        assertNull(AiPrices.at("example.com", "deepseek-flash", monday))
    }

    @Test
    fun `every suggested model has a price, except those of OpenRouter`() {
        AiService.entries.filter { it != AiService.OPENROUTER }.forEach { s ->
            s.models.forEach { assertTrue(it.name, AiPrices.standard(AiService.hostOf(s.baseUrl), it.name) != null) }
        }
    }

    @Test
    fun `typed prices survive saving and broken ones are skipped`() {
        val edits = AiPriceEdits().with("h", "m", AiPrice(1.0, 0.5, 2.0))
        assertEquals(edits, AiPriceEdits.decode(edits.encode()))
        assertEquals(AiPriceEdits(), edits.with("h", "m", null))
        assertEquals(AiPriceEdits(), AiPriceEdits.decode("""{"h|m":{"input":-1,"cached":0,"output":1},"x":3}"""))
    }

    @Test
    fun `balances of the services are read`() = runBlocking {
        val body = """{"is_available":true,"balance_infos":[{"currency":"CNY","total_balance":"0.00","granted_balance":"0.00","topped_up_balance":"0.00"},
            {"currency":"USD","total_balance":"4.21","granted_balance":"0.00","topped_up_balance":"4.21"}]}"""
        assertEquals(AiBalance.Left(listOf(AiBalance.Amount(4.21, "USD"))), client { body }.balance(deepSeek).getOrThrow())
        assertEquals(AiBalance.Left(listOf(AiBalance.Amount(-1.5, "USD"))), AiBalance.parse(AiService.KIMI, """{"code":0,"data":{"available_balance":-1.5}}"""))
        assertEquals(AiBalance.KeyLimit(3.0, 5.0), AiBalance.parse(AiService.OPENROUTER, """{"data":{"limit":5,"limit_remaining":3,"usage":2}}"""))
        assertEquals(AiBalance.Spent(2.0), AiBalance.parse(AiService.OPENROUTER, """{"data":{"limit":null,"limit_remaining":null,"usage":2}}"""))
        assertTrue(client { body }.balance(AiConfig(apiKey = "k")).isFailure)
        assertTrue("asking for the balance is not a generation", calls.isEmpty())
    }
}
