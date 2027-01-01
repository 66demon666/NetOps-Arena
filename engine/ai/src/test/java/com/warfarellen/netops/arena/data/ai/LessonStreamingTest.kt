package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.runner.RunWith

/** Lessons are long, and their text is reported while the model writes it. */
@RunWith(AndroidJUnit4::class)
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

    /** Answers a request for tasks with one task for each of [sections]. */
    private fun tasksFor(vararg sections: Int) = JSONObject(tasksJson).put(
        "questions",
        JSONArray(sections.map { JSONObject().put("section", it).put("challengeType", "EXACT_INPUT").put("title", "Q$it").put("scenario", "scenario $it").put("expectedAnswers", JSONArray(listOf("answer$it"))) })
    ).toString()

    @Test
    fun `every section of a lesson gets its tasks`() {
        val prompts = Collections.synchronizedList(mutableListOf<String>())
        val pack = generate(http { sent ->
            val prompt = sent.getJSONArray("messages").getJSONObject(1).getString("content")
            if (prompt.contains("Write the tasks")) prompts += prompt
            // The first reply is broken, the second one stops halfway, the third one is asked only for the rest.
            answerTo(sent, 200 to listOf("[", tasksFor(1, 2, 0), tasksFor(3, 4))[(prompts.size - 1).coerceIn(0, 2)])
        }).getOrThrow()
        assertEquals(3, prompts.size)
        assertTrue("for each of these sections only: 3, 4" in prompts[2] && "Q1; Q2" in prompts[2])
        assertEquals(listOf(1, 2, 0, 3, 4), pack.questions.map { it.section })
        assertEquals(null, pack.tasksError)
    }

    @Test
    fun `the programme of the course fixes the sections and every author sees the other lessons`() {
        val syllabus = CategorySyllabus(
            CurriculumCategoryDto("C", "Course", "C", ""),
            listOf(
                SyllabusLesson("First", 1, "", listOf("Hello" to "timers", "Areas" to "", "Cost" to "")),
                SyllabusLesson("Second", 2, "", listOf("LSA types" to "what they carry", "Flooding" to "", "SPF" to ""))
            )
        )
        val prompts = Collections.synchronizedList(mutableListOf<String>())
        val pack = runBlocking {
            client(http { sent ->
                prompts += sent.getJSONArray("messages").getJSONObject(1).getString("content")
                val prompt = prompts.last()
                if (prompt.contains("Plan a lesson")) 200 to sse(planJson) else answerTo(sent, 200 to tasksFor(1, 2, 3))
            }).generateCurriculumPack(config(), "OSPF", "C", "Course", false, 2, CategorySeries.coursePlace(syllabus, 1, emptyList()))
        }.getOrThrow()
        assertEquals(listOf("LSA types", "Flooding", "SPF"), LessonSectionsCodec.decode(pack.article!!.sectionsJson).map { it.title })
        val authors = prompts.filter { "Plan a lesson" in it || "Write the section" in it || "Write the tasks" in it }
        assertEquals(5, authors.size)
        assertTrue(authors.all { "- Lesson 1 \"First\": Hello; Areas; Cost" in it })
        assertTrue(authors.filter { "Write the section" in it }.all { "lesson 2 of the course, \"Second\"" in it })
        // A service charges little for a beginning it has seen, so nothing of this lesson may stand before the shared part.
        val shared = CategorySeries.coursePlace(syllabus, 0, emptyList()).prompt()
        assertTrue(authors.all { it.startsWith(shared) })
        val sections = authors.filter { "Write the section" in it }
        assertEquals("the sections of a lesson differ only at the end", 1, sections.map { it.substringBefore("Write the section \"") }.toSet().size)
    }

    @Test
    fun `a plan that breaks off or is in another language is asked for once more`() {
        fun lesson(title: String, vararg sections: String) =
            JSONObject().put("title", title).put("sections", JSONArray(sections.map { JSONObject().put("title", it).put("goal", "g") }))
        fun plan(vararg lessons: JSONObject) = JSONObject().put("lessons", JSONArray(lessons.toList())).toString()
        val broken = plan(lesson("Урок А", "One"), lesson("Урок Б"))
        fun titles(vararg answers: String): Pair<Int, List<String>> {
            requests.clear()
            val left = answers.toMutableList()
            val result = runBlocking { client(http { 200 to sse(left.removeAt(0)) }).generateCategorySyllabus(config(AiDepth.FAST), "BGP") }
            return requests.size to result.getOrThrow().lessons.map { it.title }
        }
        assertEquals(2 to listOf("Урок А", "Урок В"), titles(broken, plan(lesson("Урок А", "One"), lesson("Урок В", "Two"))))
        assertEquals("the player can edit it", 2 to listOf("Урок А", "Урок Б"), titles(broken, broken))
        assertEquals("one section is enough", 1 to listOf("Урок А"), titles(plan(lesson("Урок А", "One"))))
        assertEquals("titles in another language", 2 to listOf("Урок А"), titles(plan(lesson("Basics", "One")), plan(lesson("Урок А", "One"))))
    }

    @Test
    fun `a repeated section gets other material or is removed`() {
        fun lesson(vararg sections: String) = SyllabusLesson(sections.first(), 1, "", sections.map { it to "" })
        val plan = CategorySyllabus(
            CurriculumCategoryDto("C", "Course", "C", ""),
            listOf(lesson("Hello packets", "Areas", "Cost"), lesson("LSA", "Hello and dead timers", "Areas", "SPF", "Flooding"), lesson("Areas", "NSSA", "Stub"))
        )
        assertEquals(mapOf("2.3" to "1.2", "3.1" to "1.2"), CategorySeries.repeatedSections(plan.lessons))
        val reply = JSONObject("""{"changes":[{"section":"2.2","sameAs":"1.1","title":"BFD","goal":"fast failure"},{"section":"2.4","title":""},{"section":"9.9"}]}""")
        val checked = CategorySeries.withoutRepeats(plan, reply).lessons.map { l -> l.sections.map { it.first } }
        assertEquals(listOf("LSA", "BFD", "Flooding"), checked[1])
        assertEquals(listOf("NSSA", "Stub"), checked[2])
        val short = CategorySeries.withoutRepeats(plan.copy(lessons = listOf(lesson("Hello packets", "Areas"), lesson("Areas"))), null)
        assertEquals("a lesson never becomes empty", listOf("Areas"), short.lessons[1].sections.map { it.first })
    }

    @Test
    fun `a lesson is kept when its tasks failed`() {
        val pack = generate(http { answerTo(it, tasks = 400 to """{"error":{"message":"bad"}}""") }).getOrThrow()
        assertEquals(0, pack.questions.size)
        assertTrue(pack.tasksError != null)
        assertEquals("the same bad request is not sent again", 1, requests.count { "Write the tasks" in it.toString() })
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
        // Models put the list next to the article as well.
        val beside = CategoryReviewer.mergeArticle(old, """{"article":{"summary":"other"},"sections":[{"title":"Two","body":"second text, corrected"}]}""")!!
        assertEquals("second text, corrected", LessonSectionsCodec.decode(beside.sectionsJson)[1].body)
    }

    @Test
    fun `lesson sections survive a manual import`() {
        val json = """{"topic":{"titleRu":"T"},"article":{"title":"A","summary":"s","sections":[{"title":"One","body":"text"}]},"questions":[]}"""
        assertEquals("text", LessonSectionsCodec.decode(CurriculumTransfer.parseCurriculumPackJson(json).getOrThrow().article!!.sectionsJson).single().body)
    }
}
