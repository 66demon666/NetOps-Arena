package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.InterviewGuard
import com.warfarellen.netops.arena.model.InterviewPlan
import com.warfarellen.netops.arena.model.InterviewRun
import com.warfarellen.netops.arena.model.InterviewTopic
import com.warfarellen.netops.arena.model.InterviewTrack
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterviewAiTest {
    private val config = AiConfig(apiKey = "k")
    private val plan = InterviewPlan("Олег", "Сеть", "Инженер", "Здравствуйте.", (1..5).map { InterviewTopic("Topic $it", "Main question number $it?", listOf("a", "b")) })
    private fun ai(vararg replies: String): InterviewAi {
        val queue = ArrayDeque(replies.toList())
        return InterviewAi { _, _, _, _ -> Result.success(queue.removeFirst()) }
    }

    @Test
    fun `code limits follow-ups and takes the next question from the plan`() {
        var run = InterviewRun.start(plan).say("x")
        repeat(InterviewRun.MAX_FOLLOW_UPS) { run = run.reply("more?", wantsFollowUp = true).say("y") }
        assertEquals(0, run.topic)
        run = run.reply("one more?", wantsFollowUp = true)
        assertEquals(1, run.topic)
        assertTrue(run.lines.last().text.endsWith("Main question number 2?"))
        repeat(4) { run = run.next() }
        assertTrue(run.isOver)
        assertEquals(listOf(0), run.answered)
        assertEquals(run, run.say("late"))
    }

    @Test
    fun `invented quotes are dropped and skipped topics count as zero`() = runTest {
        val run = InterviewRun.start(plan).say("OSPF строит дерево, по-моему, Дейкстры").next().say("не знаю").copy(isOver = true)
        val reply = """{"topics":[{"number":1,"score":9,"quote":"«строит дерево, по-моему»"},{"number":2,"score":0,"quote":"я эксперт"}],"summary":"s","advice":["1","2","3","4"]}"""
        val f = ai(reply).assess(config, run, "Junior").getOrThrow()
        assertEquals(listOf("строит дерево, по-моему", ""), f.marks.map { it.quote })
        assertEquals(4, f.marks[0].score)
        assertEquals(20, f.percent(plan.topics.size))
        assertEquals(20, f.xp(1))
        assertEquals(3, f.advice.size)
    }

    @Test
    fun `an assessment without a topic is asked again`() = runTest {
        val run = InterviewRun.start(plan).say("a").next().say("b").copy(isOver = true)
        val f = ai("""{"topics":[{"number":1,"score":1}]}""", """{"topics":[{"number":1,"score":1},{"number":2,"score":2}]}""").assess(config, run, "Junior").getOrThrow()
        assertEquals(listOf(1, 2), f.marks.map { it.score })
    }

    @Test
    fun `deep takes the middle of two assessors`() = runTest {
        val run = InterviewRun.start(plan).say("a").copy(isOver = true)
        val deep = config.copy(depth = AiDepthPrefs().with(AiActivity.INTERVIEW, AiDepth.DEEP))
        assertEquals(3, ai("""{"topics":[{"number":1,"score":4}]}""", """{"topics":[{"number":1,"score":2}]}""").assess(deep, run, "Junior").getOrThrow().marks.single().score)
    }

    @Test
    fun `a poor plan is made again`() = runTest {
        val good = """{"opening":"Hi","topics":[${(1..6).joinToString(",") { """{"title":"T$it","question":"A long enough question $it?","expects":["a","b"]}""" }}]}"""
        assertEquals(6, ai("""{"opening":"Hi","topics":[]}""", good).prepare(config, InterviewTrack.GENERAL, "Junior", "").getOrThrow().topics.size)
        assertFalse(InterviewGuard.problems(plan.copy(topics = plan.topics + plan.topics.take(1))).isEmpty())
    }
}
