package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The suggested services: what choosing one fills in, and that their peculiarities do not break a request. */
@RunWith(AndroidJUnit4::class)
class AiServiceTest {
    private val sent = mutableListOf<JSONObject>()
    private val timeouts = mutableListOf<Int>()

    private fun ask(config: AiConfig, onText: ((String) -> Unit)? = null, answer: String): Result<String> {
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            timeouts += chain.readTimeoutMillis()
            sent += JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("m")
                .body(answer.toResponseBody("application/json".toMediaType())).build()
        }).build()
        val client = LiveNetworkSimulatorClient(ModularTopologyEngine(), ModularSubnetEngine(), LlmHttp(http, 1, 1L, { }))
        return runBlocking { client.completeJson(config, "Return JSON.", listOf(SimTurnMessage("user", "hi")), onText = onText) }
    }

    private fun config(service: AiService) = AiConfig().with(AiModel("a", apiKey = "k").at(service))

    @Test
    fun `every service is found by its address and knows the thinking of its models`() {
        AiService.entries.forEach { service ->
            val model = AiModel(apiKey = "k").at(service)
            assertEquals(service, model.service)
            assertEquals(service, model.copy(baseUrl = service.baseUrl + "/").service)
            assertEquals(service.models.size, service.models.map { it.name }.distinct().size)
            service.models.forEach { assertTrue(it.name, ReasoningSupport.of(it.name).isKnown) }
        }
        assertNull(AiService.of(AiProvider.OPENAI_COMPATIBLE, "https://llm.example.com/v1"))
        assertNull("not the format of this address", AiService.of(AiProvider.OPENAI_COMPATIBLE, AiService.GEMINI.baseUrl))
        assertNull(AiService.of(AiProvider.OPENAI_COMPATIBLE, ""))
    }

    @Test
    fun `leaving a service keeps only a name typed by hand`() {
        val kimi = AiModel(apiKey = "k").at(AiService.KIMI)
        assertEquals("" to "", kimi.manual(AiProvider.OPENAI_COMPATIBLE).let { it.baseUrl to it.modelName })
        assertEquals("mine", kimi.copy(modelName = "mine").manual(AiProvider.GEMINI).modelName)
    }

    @Test
    fun `services with one fixed temperature do not get another one`() {
        val ok = """{"choices":[{"message":{"content":"{}"}}]}"""
        listOf(AiService.KIMI, AiService.MINIMAX, AiService.GROK).forEach { assertTrue(ask(config(it), answer = ok).isSuccess) }
        assertEquals(listOf(false, false, true), sent.map { it.has("temperature") })
        assertEquals("Kimi and MiniMax are asked to think briefly, so nobody needs a long wait", listOf(180_000, 180_000, 240_000), timeouts)
    }

    @Test
    fun `an answer in parts is read without the thoughts`() {
        val parts = """[{"type":"thinking","thinking":[{"type":"text","text":"hm {1}"}]},{"type":"text","text":"{\"a\":1}"}]"""
        assertEquals("""{"a":1}""", ask(config(AiService.MISTRAL), answer = """{"choices":[{"message":{"content":$parts}}]}""").getOrThrow())
        val stream = listOf("""[{"type":"thinking","thinking":[{"type":"text","text":"hm"}]}]""", """[{"type":"text","text":"{\"a\""}]""", """":1}"""", "null")
            .joinToString("") { """data: {"choices":[{"delta":{"content":$it}}]}""" + "\n\n" }
        val texts = mutableListOf<String>()
        assertEquals("""{"a":1}""", ask(config(AiService.MISTRAL), { texts += it }, stream).getOrThrow())
        assertFalse(texts.any { "hm" in it })
    }

    @Test
    fun `a wrong key of grok is reported as a wrong key`() {
        val body = """{"code":"invalid-argument","error":"Incorrect API key provided. You can obtain an API key from https://console.x.ai."}"""
        assertEquals(AiErrorKind.BAD_KEY, AiErrors.http("API", 400, body).kind)
    }
}
