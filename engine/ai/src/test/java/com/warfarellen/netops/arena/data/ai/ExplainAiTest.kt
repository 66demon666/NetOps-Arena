package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.ExplainAnswer
import com.warfarellen.netops.arena.model.ExplainGuard
import com.warfarellen.netops.arena.model.ExplainResult
import com.warfarellen.netops.arena.model.TalkLine
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ExplainAiTest {
    private val config = AiConfig(apiKey = "k")
    private val prompts = mutableListOf<Pair<String, String>>()

    private fun plan(answer: String = "A") = JSONObject().put("novice", "Аня").put("opening", "Привет, что такое ARP?").put(
        "problems", JSONArray((1..3).map { n ->
            JSONObject().put("question", "ARP situation number $n, what happens?").put("options", JSONArray(listOf("right $n", "b $n", "c $n", "d $n")))
                .put("answer", answer).put("idea", "secret idea $n").put("why", "because $n")
        })
    ).toString()

    private fun answers(vararg choices: String) =
        JSONObject().put("answers", JSONArray(choices.mapIndexed { i, c -> JSONObject().put("number", i + 1).put("choice", c).put("thinking", "t") })).toString()

    /** Answers like an expert: finds "right N" wherever the app has put it. */
    private fun expert(prompt: String): String =
        answers(*Regex("([A-D])\\) right").findAll(prompt).map { it.groupValues[1] }.toList().toTypedArray())

    private fun ai(replies: (Int, String) -> String): ExplainAi {
        var n = 0
        return ExplainAi(Random(1)) { _, system, prompt, _ -> prompts += system to prompt; Result.success(replies(n++, prompt)) }
    }

    @Test
    fun `options are shuffled and the key follows`() = runTest {
        val plan = ai { n, p -> if (n == 0) plan() else expert(p) }.prepare(config, "ARP", "Junior", "").getOrThrow()
        plan.problems.forEachIndexed { i, p -> assertEquals("right ${i + 1}", p.options[p.answer]) }
        assertTrue(plan.problems.any { it.answer != 0 })
        assertEquals(emptyList<String>(), ExplainGuard.problems(plan))
        assertFalse("secret idea" in prompts[1].second)
    }

    @Test
    fun `without a topic the model invents a case unlike the known ones`() = runTest {
        val raw = JSONObject(plan()).put("topic", "MTU").put("title", "Почта застряла в туннеле").toString()
        val plan = ai { n, p -> if (n == 0) raw else expert(p) }.prepare(config, "", "Junior", "", known = listOf("Old case")).getOrThrow()
        assertEquals("MTU" to "Почта застряла в туннеле", plan.topic to plan.title)
        assertTrue("Old case" in prompts[0].second)
        prompts.clear()
        repeat(8) { runCatching { ai { _, _ -> "{}" }.prepare(config, "", "Junior", "", known = listOf("Два ноутбука (NAT)")) } }
        val areas = prompts.map { Regex("from this area: ([^.]+)").find(it.second)!!.groupValues[1] }
        assertTrue("the direction changes and is not the last one: $areas", areas.distinct().size > 1 && areas.none { it.startsWith("NAT") })
    }

    @Test
    fun `problems with a doubtful key are written again`() = runTest {
        ai { n, p -> when (n) { 0, 2 -> plan(); 1 -> answers("NONE", "NONE", "NONE"); else -> expert(p) } }.prepare(config, "ARP", "Junior", "").getOrThrow()
        assertEquals(4, prompts.size)
        assertTrue("an expert chose another answer" in prompts[2].second)
    }

    @Test
    fun `the key decides, silence is not a wrong answer and the exam gets no key`() = runTest {
        val plan = ai { n, p -> if (n == 0) plan() else expert(p) }.prepare(config, "ARP", "Junior", "").getOrThrow()
        prompts.clear()
        val right = "ABCD"[plan.problems[0].answer].toString()
        val wrong = "ABCD"[(plan.problems[1].answer + 1) % 4].toString()
        val r = ai { _, _ -> answers(right, wrong, "NOT_TOLD") }.exam(config, plan, listOf(TalkLine(false, "q"), TalkLine(true, "my words"))).getOrThrow()
        assertEquals(listOf(true, false, false), r.solved)
        assertEquals(null, r.answers[2].choice)
        assertTrue("TEACHER: my words" in prompts.single().second)
        assertFalse("secret idea" in prompts.single().second || "because 1" in prompts.single().second)
    }

    @Test
    fun `deep counts only what was solved twice`() = runTest {
        val plan = ai { n, p -> if (n == 0) plan() else expert(p) }.prepare(config, "ARP", "Junior", "").getOrThrow()
        val deep = config.copy(depth = AiDepthPrefs().with(AiActivity.EXPLAIN, AiDepth.DEEP))
        val r = ai { n, p -> if (n == 0) expert(p) else answers("NOT_TOLD", "ABCD"[plan.problems[1].answer].toString(), "NOT_TOLD") }.exam(deep, plan, emptyList()).getOrThrow()
        assertEquals(listOf(false, true, false), r.solved)
        assertEquals(ExplainAnswer(null, "t"), r.answers[0])
    }

    @Test
    fun `XP grows with the score and nothing solved gives nothing`() {
        fun r(n: Int) = ExplainResult(List(3) { ExplainAnswer(null, "") }, List(3) { it < n })
        assertEquals(listOf(0, 15, 30, 60), (0..3).map { r(it).xp(1) })
        assertEquals(120, r(3).xp(3))
    }
}
