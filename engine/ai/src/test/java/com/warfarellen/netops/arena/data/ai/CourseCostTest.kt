package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import java.util.Collections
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What a lesson of a course may cost: how many requests, and which of them think. */
@RunWith(AndroidJUnit4::class)
class CourseCostTest {
    private val sent = Collections.synchronizedList(mutableListOf<JSONObject>())
    private val titles = listOf("Hello", "Areas", "Cost", "SPF")

    private fun prompt(body: JSONObject) = body.getJSONArray("messages").getJSONObject(1).getString("content")

    private fun answer(prompt: String): String = when {
        "Plan a lesson" in prompt -> """{"title":"OSPF","intro":"i","keyPoints":["k"],"diagnostics":"d","sources":["Vendor guide"]}"""
        "Write the section" in prompt -> JSONObject().put("body", "text ".repeat(200)).toString()
        "Write the tasks" in prompt -> JSONObject().put("topic", JSONObject().put("titleRu", "OSPF")).put(
            "questions",
            JSONArray((1..4).map { JSONObject().put("section", it).put("challengeType", "EXACT_INPUT").put("title", "Q$it").put("scenario", "scenario $it").put("expectedAnswers", JSONArray(listOf("a$it"))) })
        ).toString()
        "sameAs" in prompt -> """{"tasks":[{"n":1,"shortcut":"","basic":true,"facts":[],"interacting":false}]}"""
        else -> """{"fixes":[],"sources":[]}"""
    }

    private val client = LiveNetworkSimulatorClient(
        ModularTopologyEngine(), ModularSubnetEngine(),
        LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val body = JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8())
            sent += body
            val reply = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", answer(prompt(body)))))).toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("m").body(reply.toResponseBody("application/json".toMediaType())).build()
        }).build(), 1, 1L, { })
    )

    @Test
    fun `a deep lesson thinks only about its tasks`() {
        val syllabus = CategorySyllabus(
            CurriculumCategoryDto("C", "Course", "C", ""),
            listOf(SyllabusLesson("OSPF", 1, "", titles.map { it to "" }), SyllabusLesson("BGP", 2, "", listOf("A" to "", "B" to "", "C" to "")))
        )
        val config = AiConfig(
            AiProvider.OPENAI_COMPATIBLE, "k", "deepseek-v4-pro", "https://api.deepseek.com",
            AiDepthPrefs().with(AiActivity.CURRICULUM, AiDepth.DEEP), reasoning = AiReasoning(effort = ReasoningEffort.HIGH)
        )
        runBlocking { client.generateCurriculumPack(config, "OSPF", "C", "Course", false, 1, CategorySeries.coursePlace(syllabus, 0, emptyList())) }.getOrThrow()
        // Plan, sources, text and fact check of every section, tasks with their check and level.
        assertEquals(2 + 2 * titles.size + 3, sent.size)
        val thinking = sent.filter { it.getJSONObject("thinking").getString("type") == "enabled" }.map(::prompt)
        assertEquals(2, thinking.size)
        assertTrue(thinking.any { "Write the tasks" in it } && thinking.any { "Review this learning module" in it })
    }

    @Test
    fun `the order of the player survives the sorting by tier`() {
        val lessons = listOf(3, 1, 2).map { SyllabusLesson("L$it", it, "") }
        val plan = CategorySeries.inPlayersOrder(CategorySyllabus(CurriculumCategoryDto("C", "Course", "C", ""), lessons))
        assertEquals(listOf("L3" to 1, "L1" to 2, "L2" to 3), plan.lessons.map { it.title to it.tier })
    }
}
