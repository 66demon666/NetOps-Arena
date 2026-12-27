package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A model that thinks without end keeps the connection alive, so no read timeout ever ends the request. */
@RunWith(AndroidJUnit4::class)
class ThinkingLimitTest {
    private var now = 0L
    private val sent = mutableListOf<JSONObject>()

    /** Repeats [line] for ever; every piece takes ten seconds. */
    private inner class Endless(private val line: String) : Source {
        override fun read(sink: Buffer, byteCount: Long): Long {
            check(now < 3_600_000) { "nobody stopped the request" }
            now += 10_000
            sink.writeUtf8(line)
            return line.toByteArray().size.toLong()
        }

        override fun timeout() = Timeout.NONE
        override fun close() = Unit
    }

    /** Sends one piece every ten seconds. */
    private inner class Paced(pieces: List<String>) : Source {
        private val left = ArrayDeque(pieces)

        override fun read(sink: Buffer, byteCount: Long): Long {
            val piece = left.removeFirstOrNull() ?: return -1
            now += 10_000
            sink.writeUtf8(piece)
            return piece.toByteArray().size.toLong()
        }

        override fun timeout() = Timeout.NONE
        override fun close() = Unit
    }

    private fun client(answer: (JSONObject) -> Source) = LiveNetworkSimulatorClient(
        ModularTopologyEngine(), ModularSubnetEngine(),
        LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val body = JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8())
            sent += body
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("m")
                .body(answer(body).buffer().asResponseBody("text/event-stream".toMediaType())).build()
        }).build(), 3, 1L, { }, { now })
    )

    private fun delta(field: String, text: String) =
        "data: " + JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", JSONObject().put(field, text)))) + "\n\n"

    private fun deepSeek(reasoning: AiReasoning) =
        AiConfig(AiProvider.OPENAI_COMPATIBLE, "k", "deepseek-v4-pro", "https://api.deepseek.com", reasoning = reasoning)

    private fun thinking(body: JSONObject) = body.getJSONObject("thinking").getString("type")

    private fun lesson(title: String) =
        """{"title":"$title","tier":1,"focus":"about $title","sections":[${(1..3).joinToString(",") { """{"title":"$title$it","goal":"goal $title$it"}""" }}]}"""

    private val planJson = """{"category":{"id":"CAT_X","titleRu":"X"},"lessons":[${lesson("A")},${lesson("B")}]}"""

    @Test
    fun `long thinking is shown and waited for`() {
        val seen = mutableListOf<AiThought?>()
        val steps = mutableListOf<SyllabusProgress>()
        var isPlanned = false
        val client = client {
            val answer = if (isPlanned) """{"changes":[]}""" else planJson
            isPlanned = true
            // Twenty minutes of thoughts, then the answer.
            Paced((1..120).map { delta("reasoning_content", "step $it. ") } + answer.chunked(40).map { delta("content", it) } + "data: [DONE]\n\n")
        }
        val config = deepSeek(AiReasoning(effort = ReasoningEffort.HIGH))
        val plan = runBlocking {
            withContext(ThinkingProgress { _, thought -> seen += thought }) { client.generateCategorySyllabus(config, "long topic", 4) { steps += it } }
        }.getOrThrow()

        assertEquals(listOf("A", "B"), plan.lessons.map { it.title })
        assertEquals("the plan and its check, both with thinking", listOf("enabled", "enabled"), sent.map(::thinking))
        assertTrue(sent.all { it.getInt("max_tokens") > 65_536 })
        val thoughts = seen.filterNotNull()
        assertTrue(thoughts.any { it.seconds >= 1190 && it.text.endsWith("step 120. ") })
        assertTrue(thoughts.all { it.text.length <= 3_000 })
        assertEquals("hidden once the answer begins", null, seen.last())
        assertTrue(steps.any { it is SyllabusProgress.Writing && it.total == 4 })
        assertEquals(SyllabusProgress.Checking, steps.last())
    }

    @Test
    fun `thinking without end is stopped and not paid for twice`() {
        val result = runBlocking {
            client { Endless(delta("reasoning_content", "hm")) }.completeJson(deepSeek(AiReasoning()), "Return JSON.", listOf(SimTurnMessage("user", "hi")))
        }
        assertEquals(AiErrorKind.TIMEOUT, AiErrors.of(result.exceptionOrNull()!!).kind)
        assertEquals(1, sent.size)
        assertTrue("stopped after $now ms", now in 1_800_000L..1_830_000L)
    }

    @Test
    fun `blank lines and spaces do not keep a request alive`() {
        listOf(": keep-alive\n\n", delta("content", "   ")).forEach { line ->
            now = 0
            sent.clear()
            val result = runBlocking {
                client { Endless(line) }.completeJson(deepSeek(AiReasoning(enabled = false)), "Return JSON.", listOf(SimTurnMessage("user", "hi")))
            }
            assertEquals(AiErrorKind.TIMEOUT, AiErrors.of(result.exceptionOrNull()!!).kind)
            assertEquals("not repeated", 1, sent.size)
        }
    }

    @Test
    fun `a long answer that keeps growing is not cut`() {
        val growing = Paced(listOf(delta("content", "{\"a\":\"")) + List(200) { delta("content", "x") } + delta("content", "\"}"))
        val result = runBlocking { client { growing }.completeJson(deepSeek(AiReasoning()), "Return JSON.", listOf(SimTurnMessage("user", "hi"))) }
        assertEquals(200, JSONObject(result.getOrThrow()).getString("a").length)
    }
}
