package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.LessonSectionsCodec
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/** Lessons are long, and their text is reported while the model writes it. */
class LessonStreamingTest {
    private val requests: MutableList<JSONObject> = Collections.synchronizedList(mutableListOf())

    private fun http(sleeps: MutableList<Long> = mutableListOf(), answer: (JSONObject) -> Pair<Int, String>) = LlmHttp(
        OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val sent = JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8())
            requests += sent
            val (code, body) = answer(sent)
            response(chain.request(), code, body)
        }).build(), 3, 1L, { sleeps += it }
    )

    private fun response(request: Request, code: Int, body: String) = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        .code(code).message("m").body(body.toResponseBody("text/plain".toMediaType())).build()

    private fun client(http: LlmHttp) = LiveNetworkSimulatorClient(ModularTopologyEngine(), ModularSubnetEngine(), http)

    private fun config(depth: AiDepth = AiDepth.STANDARD) =
        AiConfig(AiProvider.OPENAI_COMPATIBLE, "k", "m", "https://api.example.com/v1", AiDepthPrefs().with(AiActivity.CURRICULUM, depth))

    private fun plain(text: String) =
        JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", text)))).toString()

    private fun sse(text: String) = text.chunked(7).joinToString("") {
        "data: " + JSONObject().put("choices", JSONArray().put(JSONObject().put("delta", JSONObject().put("content", it)))) + "\n\n"
    } + "data: [DONE]\n\n"

    private val planJson = JSONObject().put("title", "Route reflectors").put("intro", "Why they exist")
        .put("sections", JSONArray(listOf("One", "Two", "Three", "Four").map { JSONObject().put("title", it).put("goal", "goal of $it") }))
        .put("keyPoints", JSONArray(listOf("fact"))).put("diagnostics", "show bgp").put("sources", JSONArray(listOf("RFC 4456"))).toString()

    private val tasksJson = """{"topic":{"titleRu":"RR"},"questions":[{"challengeType":"EXACT_INPUT","title":"Q","scenario":"which code","expectedAnswers":["9"]}]}"""

    private fun answerTo(sent: JSONObject, tasks: Pair<Int, String> = 200 to tasksJson): Pair<Int, String> {
        val prompt = sent.getJSONArray("messages").getJSONObject(1).getString("content")
        val text = when {
            prompt.contains("Plan an EXHAUSTIVE") -> planJson
            prompt.contains("Write the section") ->
                JSONObject().put("body", "## " + prompt.substringAfter("Write the section \"").substringBefore('"') + "\ntext \"quoted\"\n" + "x".repeat(900)).toString()
            prompt.contains("Source candidates") -> """{"sources":["RFC 4456"]}"""
            prompt.contains("Write the tasks") -> if (tasks.first != 200) return tasks else tasks.second
            else -> "{}"
        }
        return 200 to if (sent.optBoolean("stream")) sse(text) else plain(text)
    }

    private fun generate(http: LlmHttp, drafts: MutableList<LiveLesson> = mutableListOf()) = runBlocking {
        client(http).generateCurriculumPack(config(), "BGP RR", "ROUTING_L3", "Routing", false, 2, onDraft = { drafts += it })
    }

    @Test
    fun `a course lesson has every planned section and its text comes in parts`() {
        val drafts = Collections.synchronizedList(mutableListOf<LiveLesson>())
        val pack = generate(http { answerTo(it) }, drafts).getOrThrow()

        val sections = LessonSectionsCodec.decode(pack.article!!.sectionsJson)
        assertEquals(listOf("One", "Two", "Three", "Four"), sections.map { it.title })
        // The heading that repeats the section title is gone.
        assertTrue(sections.all { it.body.startsWith("text \"quoted\"") && it.body.length > 900 })
        assertEquals("Why they exist", pack.article!!.summary)
        assertEquals(1, pack.questions.size)
        assertEquals(pack.topic.id, pack.article!!.topicId)

        assertEquals("Route reflectors", drafts.last().title)
        assertTrue(drafts.last().sections.all { it.done })
        assertTrue("unfinished text is reported", drafts.any { d -> d.sections.any { !it.done && it.body.isNotEmpty() } })
    }

    @Test
    fun `a lesson is kept when its tasks failed`() {
        val pack = generate(http { answerTo(it, tasks = 400 to """{"error":{"message":"bad"}}""") }).getOrThrow()
        assertEquals(0, pack.questions.size)
        assertEquals(4, LessonSectionsCodec.decode(pack.article!!.sectionsJson).size)
        assertEquals("ROUTING_L3", pack.topic.categoryId)
    }

    @Test
    fun `a server without streaming still works`() {
        val refused = generate(http { if (it.optBoolean("stream")) 400 to """{"error":{"message":"stream is not supported"}}""" else answerTo(it) })
        assertTrue(refused.isSuccess)
        val ignored = generate(http { sent -> answerTo(JSONObject(sent.toString()).apply { remove("stream") }) })
        assertTrue(ignored.isSuccess)
    }

    @Test
    fun `background work waits for the minute limit but not for the daily one`() {
        val sleeps = mutableListOf<Long>()
        val waits = mutableListOf<Int>()
        var left = 4
        val limited = http(sleeps) { if (left-- > 0) 429 to """{"error":{"message":"slow down","details":[{"retryDelay":"23s"}]}}""" else 200 to plain("{}") }
        val ok = runBlocking { withContext(QuotaWait { waits += it }) { client(limited).completeJson(config(), "s", listOf(SimTurnMessage("user", "json"))) } }
        assertTrue(ok.isSuccess)
        assertEquals(List(4) { 24_000L }, sleeps)
        assertEquals(listOf(24, 0, 24, 0, 24, 0, 24, 0), waits)

        requests.clear()
        val daily = http { 429 to """{"error":{"message":"quota","details":[{"quotaId":"GenerateRequestsPerDayPerProject","retryDelay":"23s"}]}}""" }
        assertTrue(runBlocking { withContext(QuotaWait()) { client(daily).completeJson(config(), "s", emptyList()) } }.isFailure)
        assertEquals(1, requests.size)
    }

    @Test
    fun `an overload in the middle of a stream is waited out`() {
        val sleeps = mutableListOf<Long>()
        var failures = 2
        val texts = Collections.synchronizedList(mutableListOf<String>())
        val overloaded = http(sleeps) {
            if (failures-- > 0) 200 to sse("{\"a\":\"lost") .substringBefore("data: [DONE]") + "data: {\"error\":{\"code\":503,\"message\":\"high demand\"}}\n\n"
            else 200 to sse("{\"a\":\"kept\"}")
        }
        val reply = runBlocking {
            withContext(QuotaWait()) { client(overloaded).completeJson(config(), "s", listOf(SimTurnMessage("user", "json"))) { texts += it } }
        }
        assertEquals("{\"a\":\"kept\"}", reply.getOrThrow())
        assertEquals(listOf(6_000L, 12_000L), sleeps)
        assertEquals("the unfinished text is taken back", 2, texts.count { it.isEmpty() })
    }

    @Test
    fun `text is read from unfinished JSON`() {
        val raw = """{"title":"A \"b\"","tags":["x","y"],"sections":[{"title":"S1","body":"line\nnext \u0041"},{"title":"S2","body":"cut \"""
        assertEquals(
            listOf("title" to "A \"b\"", "tags" to "x", "tags" to "y", "title" to "S1", "body" to "line\nnext A", "title" to "S2", "body" to "cut "),
            PartialJson.strings(raw).map { it.key to it.value }
        )
        assertFalse(PartialJson.strings(raw).last().closed)
        // A key that is not finished is not text.
        assertEquals(1, PartialJson.strings("""{"title":"A","sec""").size)
    }

    @Test
    fun `text of Gemini and Claude streams is joined without thoughts, and errors are reported`() {
        val gemini = StreamText(StreamText.Format.GEMINI, {}).apply {
            start()
            event("""{"candidates":[{"content":{"parts":[{"text":"hidden","thought":true},{"text":"{\"a\":"}]}}]}""")
            event("""{"candidates":[{"content":{"parts":[{"text":"1}"}]},"finishReason":"STOP"}]}""")
        }
        assertEquals("{\"a\":1}", gemini.result().getOrThrow())
        val claude = StreamText(StreamText.Format.ANTHROPIC, {}).apply {
            start()
            event("""{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"hidden"}}""")
            event("""{"type":"content_block_delta","delta":{"type":"text_delta","text":"ok"}}""")
        }
        assertEquals("ok", claude.result().getOrThrow())
        claude.event("""{"type":"error","error":{"type":"overloaded_error","message":"Overloaded"}}""")
        assertTrue(claude.result().exceptionOrNull()!!.message!!.contains("Overloaded"))
        claude.start()
        claude.event("""{"type":"message_delta","delta":{"stop_reason":"max_tokens"}}""")
        assertTrue(claude.result().isFailure)
    }

    @Test
    fun `the course check corrects single sections of a long lesson`() {
        val old = CurriculumArticleDto(
            "a", "c", "t", title = "T", summary = "intro", cliSnippet = "",
            sectionsJson = LessonSectionsCodec.encode(listOf(LessonSection("One", "first text"), LessonSection("Two", "second text")))
        )
        val fixed = CategoryReviewer.mergeArticle(old, """{"article":{"sections":[{"title":"Two","body":"second text, corrected"},{"title":"One","body":"x"}]}}""")!!
        assertEquals(listOf("first text", "second text, corrected"), LessonSectionsCodec.decode(fixed.sectionsJson).map { it.body })
        assertEquals("intro", fixed.summary)
    }

    @Test
    fun `lesson sections survive a manual import`() {
        val json = """{"topic":{"titleRu":"T"},"article":{"title":"A","summary":"s","sections":[{"title":"One","body":"text"}]},"questions":[]}"""
        assertEquals("text", LessonSectionsCodec.decode(CurriculumTransfer.parseCurriculumPackJson(json).getOrThrow().article!!.sectionsJson).single().body)
    }
}
