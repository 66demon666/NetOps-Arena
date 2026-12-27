package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.ai.SamplingParam.FREQUENCY_PENALTY
import com.warfarellen.netops.arena.data.ai.SamplingParam.PRESENCE_PENALTY
import com.warfarellen.netops.arena.data.ai.SamplingParam.TEMPERATURE
import com.warfarellen.netops.arena.data.ai.SamplingParam.TOP_P
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import kotlinx.coroutines.runBlocking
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiSamplingTest {
    private val sent = mutableListOf<JSONObject>()
    private val off = ReasoningChoice.Off
    private val low = ReasoningChoice.Level(ReasoningEffort.LOW)
    private val warm = AiSampling(mapOf(TEMPERATURE to 1.3, TOP_P to 0.8))

    private fun client(answer: (JSONObject) -> Pair<Int, String>) = LiveNetworkSimulatorClient(
        ModularTopologyEngine(), ModularSubnetEngine(), LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val body = JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8()).also { sent += it }
            val (code, text) = answer(body)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("x")
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }).build(), 1, 1L, { })
    )

    private val ok = 200 to """{"choices":[{"message":{"content":"{}"}}]}"""

    private fun config(model: String, thinks: Boolean, url: String = "https://llm.example.com/v1") = AiConfig(
        provider = AiProvider.OPENAI_COMPATIBLE, apiKey = "k", modelName = model, baseUrl = url,
        reasoning = AiReasoning(enabled = thinks), sampling = warm
    )

    private fun LiveNetworkSimulatorClient.ask(config: AiConfig, temperature: Double = 0.5) =
        runBlocking { completeJson(config, "Return JSON.", listOf(SimTurnMessage("user", "hi")), temperature) }

    @Test
    fun `settings survive saving, and an empty one is not kept`() {
        val prefs = AiSamplingPrefs().with(AiActivity.LESSON, warm).with(AiActivity.QUIZ, AiSampling(mapOf(PRESENCE_PENALTY to 0.4)))
        assertEquals(prefs, AiSamplingPrefs.decode(prefs.encode()))
        assertEquals("", prefs.with(AiActivity.LESSON, AiSampling()).with(AiActivity.QUIZ, AiSampling()).encode())
        assertEquals(AiSamplingPrefs(), AiSamplingPrefs.decode("LESSON=TEMPERATURE:abc,NOPE=TOP_P:1"))
        assertEquals(warm, AiConfig(samplings = prefs).forActivity(AiActivity.LESSON).sampling)
        assertEquals(AiSampling(), AiConfig(samplings = prefs).forActivity(AiActivity.LIE).sampling)
    }

    @Test
    fun `only parameters that work are offered`() {
        fun offered(model: String, choice: ReasoningChoice) = SamplingSupport.of(model, choice).keys
        val both = setOf(TEMPERATURE, TOP_P)
        assertEquals(emptySet<SamplingParam>(), offered("deepseek-v4-pro", low))
        assertEquals(both, offered("deepseek-v4-pro", off))
        assertEquals(setOf(TOP_P), offered("deepseek-flash", low))
        assertEquals(setOf(TEMPERATURE), offered("deepseek-flash", off))
        assertEquals(emptySet<SamplingParam>(), offered("openai/gpt-6.1-terra", low))
        assertEquals(both, offered("openai/gpt-6.1-terra", off))
        listOf("claude-sonnet-5-6", "gemini-3.5-flash-lite", "gemini-helium", "gemini-4-neon", "gemini-3.6-flash", "kimi-k3.1-pro", "MiniMax-M4", "o3")
            .forEach { assertEquals(it, emptySet<SamplingParam>(), offered(it, low)) }
        assertEquals(both, offered("gemini-3.5-flash", low))
        assertEquals(1.0, SamplingSupport.of("grok-4.7", low).getValue(TEMPERATURE).endInclusive, 0.0)
        assertEquals(SamplingParam.entries.toSet(), offered("my-model", low))
        assertEquals(SamplingParam.entries.toSet(), offered("gpt-4o-mini", low))
    }

    @Test
    fun `sliders stop at round values inside the limits`() {
        assertEquals(listOf(0.95, 0.96, 0.97, 0.98, 0.99, 1.0), SamplingSupport.steps(TOP_P, 0.95..1.0))
        val steps = SamplingSupport.steps(TEMPERATURE, 0.0..1.9)
        assertEquals(20, steps.size)
        assertEquals(0.3, steps[3], 0.0)
        assertEquals(1.9, steps.last(), 0.0)
    }

    @Test
    fun `the player's values are sent, but a checking step keeps its own temperature`() {
        val client = client { ok }
        client.ask(config("my-model", true))
        client.ask(config("my-model", true), LiveNetworkSimulatorClient.VERIFY_TEMPERATURE)
        client.ask(config("my-model", true).copy(sampling = AiSampling()))
        assertEquals(listOf(1.3, 0.1, 0.5), sent.map { it.getDouble("temperature") })
        assertEquals(listOf(true, false, false), sent.map { it.has("top_p") })
    }

    @Test
    fun `a model gets them only while they work`() {
        val client = client { ok }
        val url = "https://api.deepseek.com"
        client.ask(config("deepseek-v4-pro", true, url))
        client.ask(config("deepseek-v4-pro", false, url))
        client.ask(config("grok-4.7", true, "https://api.x.ai/v1"))
        assertEquals(listOf(false, true, true), sent.map { it.has("temperature") })
        assertEquals("lowered to the limit of the service", 1.0, sent.last().getDouble("temperature"), 0.0)
    }

    @Test
    fun `gemini uses its own names`() {
        val client = client { 200 to """{"candidates":[{"content":{"parts":[{"text":"{}"}]}}]}""" }
        fun ask(model: String) = client.ask(AiConfig(apiKey = "k", modelName = model, sampling = warm)).also { assertTrue(it.isSuccess) }
        ask("gemini-3.5-flash")
        ask("gemini-3.5-flash-lite")
        val (old, new) = sent.map { it.getJSONObject("generationConfig") }
        assertEquals(0.8, old.getDouble("topP"), 0.0)
        assertEquals(1.3, old.getDouble("temperature"), 0.0)
        assertFalse(new.has("temperature") || new.has("topP"))
    }

    @Test
    fun `a refused parameter is dropped and reported`() {
        val client = client { if (it.has("top_p")) 400 to """{"error":{"message":"top_p is not supported"}}""" else ok }
        val config = config("my-model", true)
        assertTrue(client.ask(config).isSuccess)
        assertTrue(sent.last().has("temperature"))
        assertEquals(setOf(TOP_P), client.refusedSampling(config))
        assertEquals(emptySet<SamplingParam>(), client.refusedSampling(config.copy(sampling = AiSampling(mapOf(FREQUENCY_PENALTY to 1.0)))))
    }
}
