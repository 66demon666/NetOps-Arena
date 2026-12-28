package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.ai.ReasoningEffort.HIGH
import com.warfarellen.netops.arena.data.ai.ReasoningEffort.LOW
import com.warfarellen.netops.arena.data.ai.ReasoningEffort.MAX
import com.warfarellen.netops.arena.data.ai.ReasoningEffort.MEDIUM
import com.warfarellen.netops.arena.data.ai.ReasoningEffort.XHIGH
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import org.junit.runner.RunWith

/** The thinking switch and effort level: what a model offers and what is sent to each provider. */
@RunWith(AndroidJUnit4::class)
class AiReasoningTest {

    private val off = AiReasoning(enabled = false)
    private fun level(effort: ReasoningEffort) = AiReasoning(effort = effort)

    private val sent = mutableListOf<Pair<Request, JSONObject>>()
    private val bodies get() = sent.map { it.second }

    private fun client(answer: (JSONObject) -> Pair<Int, String>): LiveNetworkSimulatorClient {
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val body = JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8())
            sent += chain.request() to body
            val (code, text) = answer(body)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("m")
                .body(text.toResponseBody("application/json".toMediaType())).build()
        }).build()
        return LiveNetworkSimulatorClient(ModularTopologyEngine(), ModularSubnetEngine(), LlmHttp(http, 1, 1L, { }))
    }

    private val openAiOk = 200 to """{"choices":[{"message":{"content":"{}"}}]}"""
    private val geminiOk = 200 to """{"candidates":[{"content":{"parts":[{"text":"{}"}]}}]}"""
    private val claudeOk = 200 to """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":"hm {1}"},{"type":"text","text":"{\"a\":1}"}]}"""

    private fun openAi(model: String, wish: AiReasoning, url: String = "https://api.openai.com/v1") =
        AiConfig(AiProvider.OPENAI_COMPATIBLE, "key", model, url, reasoning = wish)

    private fun claude(model: String, wish: AiReasoning) = openAi(model, wish, "https://api.anthropic.com/v1")
    private fun gemini(model: String, wish: AiReasoning) = AiConfig(modelName = model, apiKey = "key", reasoning = wish)

    private fun LiveNetworkSimulatorClient.ask(config: AiConfig) =
        runBlocking { completeJson(config, "Return JSON.", listOf(SimTurnMessage("user", "hi"))) }

    private fun thinkingConfig(model: String, wish: AiReasoning): String? {
        sent.clear()
        assertTrue(client { geminiOk }.ask(gemini(model, wish)).isSuccess)
        return bodies.single().getJSONObject("generationConfig").optJSONObject("thinkingConfig")?.toString()
    }

    @Test
    fun `the setting survives saving, and an old install has the model default`() {
        listOf(AiReasoning(), off, level(MAX), AiReasoning(false, HIGH), AiReasoning(byDepth = true), AiReasoning(false, HIGH, byDepth = true)).forEach { assertEquals(it, AiReasoning.decode(it.encode())) }
        listOf(null, "", "garbage", "ON:HUGE").forEach { assertEquals(AiReasoning(), AiReasoning.decode(it)) }
    }

    @Test
    fun `models offer their own levels`() {
        fun check(model: String, canTurnOff: Boolean, vararg levels: ReasoningEffort) {
            val support = ReasoningSupport.of(model)
            assertEquals(model, levels.toList(), support.levels)
            assertEquals(model, canTurnOff, support.canTurnOff)
            assertTrue(model, support.isKnown)
        }
        check("claude-sonnet-5-6", false, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("anthropic/claude-sonnet-5.6", false, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("claude-sonnet-5-5", true, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("claude-sonnet-5", true, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("claude-sonnet-4-6", true, LOW, MEDIUM, HIGH, MAX)
        check("claude-sonnet-4-20250514", true, LOW, MEDIUM, HIGH)
        check("claude-haiku-4-5-20251001", true, LOW, MEDIUM, HIGH)
        check("claude-opus-5-5", false, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("claude-fable-5", false, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("gemini-3.5-flash-lite", true, LOW, MEDIUM, HIGH)
        check("gemini-3.8-flash", false, LOW, MEDIUM, HIGH)
        check("gemini-3.1-pro-preview", false, LOW, MEDIUM, HIGH)
        check("gemini-flash-latest", false, LOW, MEDIUM, HIGH)
        check("gemini-4-neon", false, LOW, MEDIUM, HIGH, XHIGH)
        check("gemini-2.5-pro", false, LOW, MEDIUM, HIGH)
        check("gemini-2.5-flash", true, LOW, MEDIUM, HIGH)
        check("gpt-5-2025-08-07", true, LOW, MEDIUM, HIGH)
        check("gpt-5.4-mini", true, LOW, MEDIUM, HIGH, XHIGH)
        check("gpt-6-sol", true, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("gpt-6.2-sol", false, LOW, MEDIUM, HIGH, XHIGH, MAX)
        check("o4-mini", false, LOW, MEDIUM, HIGH)
        check("gpt-4o-mini", false)
        check("gpt-4.1", false)
        check("deepseek-v4-pro", true, LOW, HIGH, MAX)
        check("deepseek-flash", true, LOW, HIGH, MAX)
        check("gemini-helium", true, LOW, MEDIUM, HIGH, XHIGH)
        check("grok-4.7", false, LOW, MEDIUM, HIGH, XHIGH)
        check("grok-4.3", true, LOW, MEDIUM)
        check("kimi-k3.1-pro-highspeed", false, LOW, HIGH, MAX)
        check("moonshotai/kimi-k3.1-pro", false, LOW, HIGH, MAX)
        check("qwen4-max", true, LOW, HIGH, XHIGH)
        check("glm-5.4", false, LOW, HIGH, MAX)
        check("mistral-large-4", false, LOW, MEDIUM, HIGH)
        check("MiniMax-M4", false, LOW, MEDIUM, HIGH, XHIGH, MAX)
        assertFalse(ReasoningSupport.of("my-local-model").isKnown)
        assertFalse("its effort is a number of agents", ReasoningSupport.of("grok-4.20-multi-agent").isKnown)
    }

    @Test
    fun `a wish is fitted to the model`() {
        val sonnet = ReasoningSupport.of("claude-sonnet-5-6")
        assertEquals("cannot be switched off", ReasoningChoice.Level(LOW), sonnet.fit(off))
        assertEquals(ReasoningChoice.Level(HIGH), ReasoningSupport.of("gemini-3.5-flash").fit(level(MAX)))
        assertEquals(ReasoningChoice.Level(HIGH), ReasoningSupport.of("gpt-5-pro").fit(level(LOW)))
        assertEquals(ReasoningChoice.ModelDefault, ReasoningSupport.of("gpt-4o-mini").fit(level(HIGH)))
        assertEquals(ReasoningChoice.ModelDefault, sonnet.fit(AiReasoning()))
    }

    @Test
    fun `linked thinking follows the depth of each activity`() {
        val prefs = AiDepthPrefs().with(AiActivity.ASSISTANT, AiDepth.FAST).with(AiActivity.LESSON, AiDepth.DEEP)
        fun choices(model: String, wish: AiReasoning): List<ReasoningChoice> {
            val saved = AiModel("a", AiProvider.OPENAI_COMPATIBLE, "key", model, "https://api.deepseek.com", wish)
            val config = AiConfig(depth = prefs, models = AiModels().save(saved))
            return listOf(AiActivity.ASSISTANT, AiActivity.QUIZ, AiActivity.LESSON)
                .map { config.forActivity(it) }.map { it.reasoningSupport.fit(it.reasoning) }
        }
        val linked = AiReasoning(false, MAX, byDepth = true)
        val (low, medium, high) = listOf(LOW, MEDIUM, HIGH).map { ReasoningChoice.Level(it) }
        assertEquals(listOf(ReasoningChoice.Off, medium, high), choices("gpt-6-sol", linked))
        assertEquals("no medium level", listOf(ReasoningChoice.Off, low, high), choices("deepseek-v4-pro", linked))
        assertEquals("cannot be switched off", listOf(low, medium, high), choices("claude-sonnet-5-6", linked))
        assertEquals(List(3) { ReasoningChoice.ModelDefault }, choices("gpt-4o-mini", linked))
        assertEquals("not linked", List(3) { high }, choices("gpt-6-sol", level(HIGH)))
    }

    @Test
    fun `linked deepseek switches thinking off for fast work and on for deep work`() {
        val client = client { openAiOk }
        val saved = AiModel("a", AiProvider.OPENAI_COMPATIBLE, "key", "deepseek-v4-pro", "https://api.deepseek.com", AiReasoning(byDepth = true))
        AiDepth.entries.forEach { depth ->
            val config = AiConfig(depth = AiDepthPrefs().with(AiActivity.QUIZ, depth), models = AiModels().save(saved))
            assertTrue(client.ask(config.forActivity(AiActivity.QUIZ)).isSuccess)
        }
        assertEquals(listOf("disabled", "enabled", "enabled"), bodies.map { it.getJSONObject("thinking").getString("type") })
        assertEquals(listOf("", "low", "high"), bodies.map { it.optString("reasoning_effort") })
    }

    @Test
    fun `gemini 3 gets a level and gemini 2_5 a budget`() {
        assertNull("nothing is sent by default", thinkingConfig("gemini-3.5-flash-lite", AiReasoning()))
        assertEquals("""{"thinkingLevel":"high"}""", thinkingConfig("gemini-3.5-flash-lite", level(HIGH)))
        assertEquals("""{"thinkingLevel":"minimal"}""", thinkingConfig("gemini-3.5-flash-lite", off))
        assertEquals("""{"thinkingBudget":8192}""", thinkingConfig("gemini-2.5-flash", level(MEDIUM)))
        assertEquals("""{"thinkingBudget":0}""", thinkingConfig("gemini-2.5-flash", off))
        assertEquals("""{"thinkingBudget":2048}""", thinkingConfig("gemini-2.5-pro", off))
    }

    @Test
    fun `openai gets reasoning_effort and openrouter its own field`() {
        val client = client { openAiOk }
        client.ask(openAi("gpt-6-sol", level(XHIGH)))
        client.ask(openAi("gpt-6-sol", off))
        client.ask(openAi("gpt-5-mini", off))
        assertEquals(listOf("xhigh", "none", "minimal"), bodies.map { it.getString("reasoning_effort") })
        sent.clear()
        client.ask(openAi("gpt-6-sol", AiReasoning()))
        client.ask(openAi("gpt-4o-mini", level(HIGH)))
        assertTrue(bodies.none { it.has("reasoning_effort") })
        sent.clear()
        client.ask(openAi("anthropic/claude-sonnet-5.6", level(HIGH), "https://openrouter.ai/api/v1"))
        assertEquals("high", bodies.single().getJSONObject("reasoning").getString("effort"))
        assertFalse(bodies.single().has("reasoning_effort"))
    }

    @Test
    fun `deepseek has its own switch for thinking`() {
        val client = client { openAiOk }
        fun body(wish: AiReasoning): JSONObject {
            sent.clear()
            assertTrue(client.ask(openAi("deepseek-v4-pro", wish, "https://api.deepseek.com")).isSuccess)
            return bodies.single()
        }
        body(off).let {
            assertEquals("disabled", it.getJSONObject("thinking").getString("type"))
            assertFalse(it.has("reasoning_effort"))
        }
        body(level(MAX)).let {
            assertEquals("enabled", it.getJSONObject("thinking").getString("type"))
            assertEquals("max", it.getString("reasoning_effort"))
        }
        // Left alone it would think at "high".
        assertEquals("low", body(AiReasoning()).getString("reasoning_effort"))
    }

    @Test
    fun `qwen has its own switch for thinking too`() {
        val client = client { openAiOk }
        val url = AiService.QWEN.baseUrl
        listOf(off, level(HIGH)).forEach { assertTrue(client.ask(openAi("qwen4-max", it, url)).isSuccess) }
        assertFalse(bodies[0].getBoolean("enable_thinking"))
        assertFalse(bodies[0].has("reasoning_effort"))
        assertEquals("high", bodies[1].getString("reasoning_effort"))
        assertFalse(bodies[1].has("enable_thinking"))
    }

    @Test
    fun `thoughts in an answer with thinking off are noticed`() {
        var message = """{"content":"{}","reasoning_content":"hm"}"""
        var tokens = 0
        val client = client {
            200 to """{"choices":[{"message":$message}],"usage":{"completion_tokens_details":{"reasoning_tokens":$tokens}}}"""
        }
        val config = openAi("deepseek-v4-pro", off, "https://api.deepseek.com")
        fun ignored(): Boolean {
            assertTrue(client.ask(config).isSuccess)
            return client.ignoresThinkingOff(config)
        }
        assertTrue(ignored())
        message = """{"content":"{}","reasoning_content":null}"""
        assertFalse(ignored())
        tokens = 7
        assertTrue(ignored())
    }

    @Test
    fun `claude is called through its own api, where the effort level works`() {
        val client = client { claudeOk }
        assertEquals("""{"a":1}""", client.ask(claude("claude-sonnet-5-6", level(MEDIUM))).getOrThrow())
        val (request, body) = sent.single()
        assertEquals("https://api.anthropic.com/v1/messages", request.url.toString())
        assertEquals("key", request.header("x-api-key"))
        assertNull(request.header("Authorization"))
        assertEquals("medium", body.getJSONObject("output_config").getString("effort"))
        assertEquals("adaptive", body.getJSONObject("thinking").getString("type"))
        assertEquals("Return JSON.", body.getString("system"))
        assertFalse("current Claude models refuse it", body.has("temperature"))

        sent.clear()
        client.ask(claude("claude-sonnet-5-6", AiReasoning()))
        client.ask(claude("claude-sonnet-5-5", off))
        client.ask(claude("claude-sonnet-5", off))
        client.ask(claude("claude-haiku-4-5", level(LOW)))
        assertFalse(bodies[0].has("thinking") || bodies[0].has("output_config"))
        assertEquals("between_tools", bodies[1].getJSONObject("thinking").getString("type"))
        assertEquals("disabled", bodies[2].getJSONObject("thinking").getString("type"))
        assertEquals(2048, bodies[3].getJSONObject("thinking").getInt("budget_tokens"))
        assertFalse(bodies[3].has("output_config"))
    }

    @Test
    fun `a cut off or declined claude reply is an error`() {
        listOf("max_tokens", "refusal").forEach { reason ->
            val reply = JSONObject().put("stop_reason", reason)
                .put("content", JSONArray().put(JSONObject().put("type", "text").put("text", "{\"a\":")))
            assertTrue(reason, client { 200 to reply.toString() }.ask(claude("claude-sonnet-5-6", AiReasoning())).isFailure)
        }
    }

    @Test
    fun `a refused level steps down, is remembered and reported`() {
        val client = client { body ->
            if (body.optString("reasoning_effort") in setOf("max", "xhigh")) 400 to """{"error":{"message":"Unsupported value: 'reasoning_effort'"}}"""
            else openAiOk
        }
        val config = openAi("my-model", level(MAX), "https://llm.example.com/v1")
        assertEquals(ReasoningChoice.Level(MAX), client.reasoningInUse(config))
        assertTrue(client.ask(config).isSuccess)
        assertTrue(client.ask(config).isSuccess)
        assertEquals(listOf("max", "xhigh", "high", "high"), bodies.map { it.getString("reasoning_effort") })
        assertEquals(ReasoningChoice.Level(HIGH), client.reasoningInUse(config))
    }

    @Test
    fun `a server without the field still answers, together with other refused fields`() {
        val client = client { body ->
            when {
                body.has("reasoning_effort") -> 400 to """{"error":{"message":"Unrecognized request argument: reasoning_effort"}}"""
                body.has("temperature") -> 400 to """{"error":{"message":"temperature is not supported"}}"""
                else -> openAiOk
            }
        }
        assertTrue(client.ask(openAi("my-model", off, "https://llm.example.com/v1")).isSuccess)
        assertFalse(bodies.last().has("reasoning_effort"))
    }

    @Test
    fun `a request with a limit waits for that long and is not repeated after a timeout`() = runBlocking {
        val timeouts = mutableListOf<Int>()
        val http = LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            timeouts += chain.readTimeoutMillis()
            throw SocketTimeoutException("timeout")
        }).build(), 3, 1L, { })
        val request = Request.Builder().url("https://llm.example.com/").build()
        listOf(AnswerLimits(600_000, 1_800_000), null).forEach { limits ->
            try {
                http.execute(request, limits)
            } catch (_: IOException) {
            }
        }
        assertEquals(listOf(600_000, 10_000, 10_000, 10_000), timeouts)
    }

    @Test
    fun `an activity has its own thinking, others keep the one of the model`() {
        val model = AiModel("a", apiKey = "k", modelName = "gemini-3.5-flash", reasoning = AiReasoning(effort = ReasoningEffort.LOW))
        val efforts = AiEffortPrefs().with(AiActivity.QUIZ, AiReasoning(effort = ReasoningEffort.HIGH, byDepth = true)).with(AiActivity.LESSON, AiReasoning(enabled = false))
        val config = AiConfig(models = AiModels().save(model), efforts = AiEffortPrefs.decode(efforts.encode()), depth = AiDepthPrefs().with(AiActivity.QUIZ, AiDepth.STANDARD))
        assertEquals(efforts, config.efforts)
        assertEquals(AiReasoning(effort = ReasoningEffort.MEDIUM), config.forActivity(AiActivity.QUIZ).reasoning)
        assertEquals(AiReasoning(enabled = false), config.forActivity(AiActivity.LESSON).reasoning)
        assertEquals(AiReasoning(effort = ReasoningEffort.LOW), config.forActivity(AiActivity.INCIDENT).reasoning)
    }

    @Test
    fun `broken effort settings are skipped`() {
        assertEquals(AiEffortPrefs(), AiEffortPrefs.decode(null))
        assertEquals(setOf(AiActivity.QUIZ), AiEffortPrefs.decode("NOPE=ON,,QUIZ=ON:HIGH").byActivity.keys)
    }
}
