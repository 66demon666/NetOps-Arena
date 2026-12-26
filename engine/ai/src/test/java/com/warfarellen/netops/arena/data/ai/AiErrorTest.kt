package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.model.LessonSectionsCodec
import com.warfarellen.netops.arena.model.QuizDifficulty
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
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Collections
import org.junit.runner.RunWith

/** What goes wrong at the provider is named, repeated when that can help, and costs as little finished work as possible. */
@RunWith(AndroidJUnit4::class)
class AiErrorTest {
    private val requests: MutableList<JSONObject> = Collections.synchronizedList(mutableListOf())

    private fun client(answer: (JSONObject) -> Pair<Int, String>) = LiveNetworkSimulatorClient(
        ModularTopologyEngine(), ModularSubnetEngine(),
        LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val sent = JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8())
            requests += sent
            val (code, body) = answer(sent)
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("m")
                .body(body.toResponseBody("text/plain".toMediaType())).build()
        }).build(), 1, 1L, { })
    )

    private fun config(url: String = "https://api.example.com/v1", depth: AiDepth = AiDepth.FAST, reasoning: AiReasoning = AiReasoning()) = AiConfig(
        AiProvider.OPENAI_COMPATIBLE, "k", "m", url,
        AiDepthPrefs().with(AiActivity.QUIZ, depth).with(AiActivity.CURRICULUM, AiDepth.STANDARD), reasoning
    )

    private fun reply(text: Any?, finish: String = "stop") = JSONObject().put(
        "choices", JSONArray().put(JSONObject().put("finish_reason", finish).put("message", JSONObject().put("content", text ?: JSONObject.NULL)))
    ).toString()

    private fun kindOf(code: Int, body: String) = AiErrors.http("API", code, body).kind

    private fun ask(answer: (JSONObject) -> Pair<Int, String>) =
        runBlocking { client(answer).completeJson(config(), "s", listOf(SimTurnMessage("user", "json"))) }

    private fun failure(answer: Pair<Int, String>) = (ask { answer }.exceptionOrNull() as AiException).kind

    @Test
    fun `errors of the providers are told apart`() {
        assertEquals(AiErrorKind.BAD_KEY, kindOf(401, """{"error":{"message":"Authentication Fails"}}"""))
        assertEquals(AiErrorKind.BAD_KEY, kindOf(400, """{"error":{"message":"API key not valid. Please pass a valid API key."}}"""))
        assertEquals(AiErrorKind.NO_BALANCE, kindOf(402, """{"error":{"message":"Insufficient Balance"}}"""))
        assertEquals(AiErrorKind.NO_BALANCE, kindOf(400, """{"error":{"message":"Your credit balance is too low to access the Anthropic API"}}"""))
        assertEquals(AiErrorKind.NO_BALANCE, kindOf(429, """{"error":{"code":"insufficient_quota"}}"""))
        // Gemini mentions billing in the message of every limit.
        val quota = "You exceeded your current quota, please check your plan and billing details."
        assertEquals(AiErrorKind.RATE_LIMIT, kindOf(429, """{"error":{"message":"$quota limit: 15"}}"""))
        assertEquals(AiErrorKind.DAILY_LIMIT, kindOf(429, """{"error":{"message":"$quota limit: 0, model: gemini-pro"}}"""))
        assertEquals(AiErrorKind.DAILY_LIMIT, kindOf(429, """{"error":{"details":[{"quotaId":"GenerateRequestsPerDayPerProject"}]}}"""))
        assertEquals(AiErrorKind.REGION, kindOf(400, """{"error":{"message":"User location is not supported for the API use."}}"""))
        assertEquals(AiErrorKind.MODEL_NOT_FOUND, kindOf(404, """{"error":{"message":"models/x is not found"}}"""))
        assertEquals(AiErrorKind.MODEL_NOT_FOUND, kindOf(400, """{"error":{"message":"Model Not Exist"}}"""))
        assertEquals(AiErrorKind.TOO_LONG, kindOf(400, """{"error":{"message":"This model's maximum context length is 65536 tokens"}}"""))
        assertEquals(AiErrorKind.OVERLOADED, kindOf(529, "{}"))
        assertEquals(AiErrorKind.TIMEOUT, kindOf(504, "<html>"))
        assertEquals(AiErrorKind.WRONG_ADDRESS, kindOf(405, "<!doctype html>"))
        assertEquals(AiErrorKind.BAD_REQUEST, kindOf(422, """{"error":"top_p is wrong"}"""))
        assertTrue(AiErrors.http("API", 422, """{"error":"top_p is wrong"}""").message!!.endsWith("top_p is wrong"))
    }

    @Test
    fun `network failures are told apart`() {
        assertEquals(AiErrorKind.NO_NETWORK, AiErrors.of(UnknownHostException("x")).kind)
        assertEquals(AiErrorKind.NO_NETWORK, AiErrors.of(SocketTimeoutException("failed to connect to x")).kind)
        assertEquals(AiErrorKind.TIMEOUT, AiErrors.of(SocketTimeoutException("timeout")).kind)
        assertEquals(AiErrorKind.INTERRUPTED, AiErrors.of(IOException("unexpected end of stream")).kind)
        assertEquals(AiErrorKind.CERTIFICATE, AiErrors.of(badCertificate).kind)
        assertEquals(AiErrorKind.CERTIFICATE, AiErrors.of(javax.net.ssl.SSLPeerUnverifiedException("Hostname not verified")).kind)
        assertEquals(AiErrorKind.NO_NETWORK, AiErrors.of(javax.net.ssl.SSLHandshakeException("connection closed")).kind)
    }

    @Test
    fun `a successful reply can still carry a failure`() {
        assertEquals(AiErrorKind.CUT_OFF, failure(200 to reply("""{"a":"b""", "length")))
        assertEquals(AiErrorKind.DECLINED, failure(200 to reply("", "content_filter")))
        assertEquals(AiErrorKind.INTERRUPTED, failure(200 to reply("{", "insufficient_system_resource")))
        // DeepSeek sends spaces when the model did not produce JSON.
        assertEquals(AiErrorKind.EMPTY, failure(200 to reply("   ")))
        assertEquals("not the word null", AiErrorKind.EMPTY, failure(200 to reply(null)))
        assertEquals(AiErrorKind.OVERLOADED, failure(200 to """{"error":{"code":502,"message":"Provider returned error"}}"""))
        assertEquals(AiErrorKind.WRONG_ADDRESS, failure(200 to "<!doctype html><html></html>"))
        assertEquals(AiErrorKind.WRONG_ADDRESS, (runBlocking { client { 200 to "" }.completeJson(config("not a url"), "s", listOf(SimTurnMessage("user", "x"))) }.exceptionOrNull() as AiException).kind)
    }

    @Test
    fun `typical syntax errors of models are mended`() {
        fun text(raw: String) = JSONObject(ModelJson.clean(raw).also { assertTrue(it, ModelJson.isObject(it)) })
        assertEquals("the \"root\" bridge, then", text("""{"a":"the "root" bridge, then"}""").getString("a"))
        assertEquals("a \"b\", \"c\" d", text("""{"a":"a "b", "c" d","n":1}""").getString("a"))
        assertEquals("""^\d+\.""", text("""{"a":"^\d+\."}""").getString("a"))
        assertEquals("one\ntwo", text("{\"a\":\"one\ntwo\"}").getString("a"))
        assertEquals(2, text("""Here it is: {"a":[1,2,],} Good luck!""").getJSONArray("a").length())
        assertEquals(1, text("<think>maybe {\"a\":0}?</think>```json\n{\"a\":1}\n```").getInt("a"))
        val fine = """{"a":"x \"y\" \u0041","b":[true,null,-1,{"c":"d"}]}"""
        assertEquals(fine, ModelJson.clean(fine))
        assertEquals(fine, ModelJson.mend(fine))
        val quotedKey = """{"a":"x","say \"hi\"":"y"}"""
        assertEquals(quotedKey, ModelJson.clean(quotedKey))
        assertFalse(ModelJson.isObject(ModelJson.clean("""{"a":"never closed""")))
    }

    private val task = """{"questions":[{"challengeType":"EXACT_INPUT","title":"Q","scenario":"which code","expectedAnswers":["9"]}]}"""

    private fun quiz(answer: (JSONObject) -> Pair<Int, String>) =
        runBlocking { client(answer).generateAiQuizSession(config(), QuizDifficulty.ADAPTIVE, "BGP", "", 1) }

    @Test
    fun `an unusable reply is asked for once more with an explanation`() {
        assertEquals("Q", quiz { if (requests.size == 1) 200 to reply("""{"questions":[{"title":"Q""", "length") else 200 to reply(task) }.getOrThrow().single().title)
        assertTrue(requests[1].toString().contains("cut off"))
        requests.clear()
        assertTrue(quiz { if (requests.size == 1) 200 to reply("""{"questions":[]}""") else 200 to reply(task) }.isSuccess)
        assertTrue(requests[1].toString().contains("could not be used"))
        requests.clear()
        assertEquals(AiErrorKind.BAD_ANSWER, (quiz { 200 to reply("""{"questions":[]}""") }.exceptionOrNull() as AiException).kind)
        assertEquals(2, requests.size)
    }

    @Test
    fun `what a repeat cannot cure is not repeated`() {
        assertEquals(AiErrorKind.NO_BALANCE, (quiz { 402 to "{}" }.exceptionOrNull() as AiException).kind)
        assertEquals(1, requests.size)
    }

    @Test
    fun `broken JSON never reaches the live terminal`() {
        fun step(answer: (JSONObject) -> Pair<Int, String>) = runBlocking {
            client(answer).stepSimulation(config(), QuizDifficulty.L1_NOC, "BGP", "", emptyList(), "show ip bgp")
        }
        assertTrue(step { 200 to reply("""{"terminalOutput": oops""") }.isFailure)
        assertEquals("BGP table version is 1", step { 200 to reply("BGP table version is 1") }.getOrThrow().terminalOutput)
    }

    @Test
    fun `DeepSeek without thinking gets room for long replies`() {
        val off = AiReasoning(enabled = false)
        runBlocking { client { 200 to reply("{}") }.completeJson(config("https://api.deepseek.com", reasoning = off), "s", listOf(SimTurnMessage("user", "json"))) }
        assertEquals(65_536, requests.last().getInt("max_tokens"))
        ask { 200 to reply("{}") }
        assertFalse(requests.last().has("max_tokens"))
    }

    private fun lesson(isBroken: (String) -> Boolean): Pair<Result<ImportedCurriculumPackDto>, LiveLesson> {
        val titles = listOf("One", "Two", "Three", "Four")
        val plan = JSONObject().put("title", "T").put("intro", "I")
            .put("sections", JSONArray(titles.map { JSONObject().put("title", it).put("goal", "g") })).toString()
        var last = LiveLesson()
        val result = runBlocking {
            client { sent ->
                val prompt = sent.getJSONArray("messages").getJSONObject(1).getString("content")
                val title = prompt.substringAfter("Write the section \"", "").substringBefore('"')
                200 to when {
                    prompt.contains("Plan an EXHAUSTIVE") -> reply(plan)
                    title.isNotEmpty() -> if (isBroken(title)) reply("") else reply("""{"body":"text"}""")
                    prompt.contains("Write the tasks") -> reply(JSONObject(task).put("topic", JSONObject().put("titleRu", "T")).toString())
                    else -> reply("{}")
                }
            }.generateCurriculumPack(config(), "BGP", "ROUTING_L3", "Routing", false, 2, onDraft = { last = it })
        }
        return result to last
    }

    @Test
    fun `a lesson survives a section that could not be written`() {
        val (pack, draft) = lesson { it == "Two" }
        assertEquals(listOf("One", "Three", "Four"), LessonSectionsCodec.decode(pack.getOrThrow().article!!.sectionsJson).map { it.title })
        assertEquals(listOf("Two"), draft.sections.filter { it.failed }.map { it.title })
        assertEquals(AiErrorKind.EMPTY, (lesson { it != "One" }.first.exceptionOrNull() as AiException).kind)
    }

    private val badCertificate = javax.net.ssl.SSLHandshakeException("handshake").apply {
        initCause(java.security.cert.CertificateException("Trust anchor for certification path not found."))
    }
}
