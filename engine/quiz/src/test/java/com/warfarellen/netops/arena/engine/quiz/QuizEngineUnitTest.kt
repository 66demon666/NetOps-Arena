package com.warfarellen.netops.arena.engine.quiz

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.model.TopicProgressRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuizEngineUnitTest {

    private val engine: QuizEngineContract = ModularQuizEngine()

    @Test
    fun `evaluators handle exact input sequence pairs and zero xp rule`() {
        assertTrue(engine.evaluateExactInput("  10.99.0.0/24  ", listOf("10.99.0.0/24")))
        assertFalse(engine.evaluateExactInput("   ", listOf("")))
        assertTrue(engine.evaluateSequence(listOf(2, 0, 1), listOf(2, 0, 1)))
        assertFalse(engine.evaluateSequence(listOf(0, 1, 2), listOf(2, 0, 1)))
        assertTrue(engine.evaluateMatchPairs(mapOf(0 to 0, 1 to 1, 2 to 2), 3))
        assertFalse(engine.evaluateMatchPairs(mapOf(0 to 1, 1 to 0, 2 to 2), 3))

        assertEquals(0, engine.calculateSessionXp(GameMode.HARDCORE_LAB, 0, 0, QuizDifficulty.L3_SENIOR))
        assertTrue(engine.calculateSessionXp(GameMode.HARDCORE_LAB, 2, 2, QuizDifficulty.L3_SENIOR) > 0)
        assertEquals(0, engine.calculateLabXp(0, 120))
    }

    @Test
    fun `a topic is weak only when few of its tasks are solved now`() {
        val now = 1_000_000_000L
        val topic = TopicNode("t", NetworkDomain.ROUTING_L3, tier = 1, titleRu = "T", shortLabel = "T", descriptionRu = "")
        // Each task was failed once before: only the last answer counts.
        fun health(solved: Int, failed: Int): TopicHealth {
            val ids = (1..solved + failed).map { "q$it" }
            val questions = ids.map {
                ChallengeQuestion(
                    id = it, domain = NetworkDomain.ROUTING_L3, topicId = "t", modeTag = GameMode.TRACK_DRILL, difficulty = 1,
                    challengeType = ChallengeType.EXACT_INPUT, title = it, scenario = "S", expectedAnswers = listOf("a"), postMortem = "", standardRef = ""
                )
            }
            val progress = ids.withIndex().associate { (i, id) ->
                val ok = i < solved
                id to TopicProgressRecord(id, attempts = 2, correctCount = if (ok) 1 else 0, lastResultCorrect = ok, nextReviewAtMillis = now + 1000)
            }
            return engine.computeTopicMastery(listOf(topic), questions, progress, now).single().health
        }
        assertEquals(TopicHealth.STRONG, health(5, 0))
        assertEquals(TopicHealth.REVIEW_DUE, health(20, 1))
        assertEquals(TopicHealth.REVIEW_DUE, health(4, 2))
        assertEquals(TopicHealth.WEAK, health(3, 2))
    }

    @Test
    fun `sm2 scheduler and topic mastery prioritize failed and due items`() {
        val now = 1_000_000_000L
        val t1 = TopicNode("t1", NetworkDomain.ROUTING_L3, tier = 1, titleRu = "T1", shortLabel = "T1", descriptionRu = "")
        val t2 = TopicNode("t2", NetworkDomain.ROUTING_L3, tier = 2, titleRu = "T2", shortLabel = "T2", descriptionRu = "", prerequisites = listOf("t1"))

        val q1 = ChallengeQuestion(
            id = "q1", domain = NetworkDomain.ROUTING_L3, topicId = "t1",
            modeTag = GameMode.INCIDENT_LAB, difficulty = 2, challengeType = ChallengeType.EXACT_INPUT,
            title = "Q1", scenario = "S1", expectedAnswers = listOf("a"), postMortem = "PM", standardRef = "RFC"
        )
        val q2 = q1.copy(id = "q2", topicId = "t2")

        val progress = mapOf(
            "q1" to TopicProgressRecord("q1", attempts = 2, correctCount = 0, lastResultCorrect = false, nextReviewAtMillis = now + 1000)
        )

        val mastery = engine.computeTopicMastery(listOf(t1, t2), listOf(q1, q2), progress, now)
        assertEquals("one mistake is a reason to review", TopicHealth.REVIEW_DUE, mastery[0].health)
        assertEquals(1, mastery[0].openMistakes)
        assertEquals(TopicHealth.UNEXPLORED, mastery[1].health)
        assertTrue(mastery[1].isUnlocked)

        val selected = engine.selectPrioritizedQuestions(
            mode = GameMode.TRACK_DRILL,
            allQuestions = listOf(q2, q1),
            mergedTopics = listOf(t1, t2),
            progressById = progress,
            profileXp = 0,
            nowMillis = now
        )
        assertEquals("q1", selected.first().id)
    }

    @Test
    fun `fixed level is a hard window with fallback`() {
        val t = TopicNode("t", NetworkDomain.ROUTING_L3, tier = 1, titleRu = "T", shortLabel = "T", descriptionRu = "")
        val base = ChallengeQuestion(
            id = "x", domain = NetworkDomain.ROUTING_L3, topicId = "t",
            modeTag = GameMode.INCIDENT_LAB, difficulty = 1, challengeType = ChallengeType.EXACT_INPUT,
            title = "Q", scenario = "S", expectedAnswers = listOf("a"), postMortem = "PM", standardRef = "RFC"
        )
        val pool = (1..3).flatMap { d -> (1..4).map { i -> base.copy(id = "q${d}_$i", difficulty = d) } }
        fun pick(d: QuizDifficulty, count: Int) = engine.selectPrioritizedQuestions(
            mode = GameMode.TRACK_DRILL, allQuestions = pool, mergedTopics = listOf(t),
            progressById = emptyMap(), profileXp = 0, difficulty = d, count = count, nowMillis = 1L
        )
        assertTrue(pick(QuizDifficulty.L1_NOC, 4).all { it.difficulty == 1 })
        assertTrue(pick(QuizDifficulty.L3_SENIOR, 6).all { it.difficulty >= 2 })
        // Not enough Junior tasks: falls back to 1..2, never 3.
        assertTrue(pick(QuizDifficulty.L1_NOC, 6).all { it.difficulty <= 2 })
        assertTrue(
            engine.calculateSessionXp(GameMode.TRACK_DRILL, 3, 0, QuizDifficulty.L3_SENIOR) >
                engine.calculateSessionXp(GameMode.TRACK_DRILL, 3, 0, QuizDifficulty.L1_NOC)
        )
    }

    @Test
    fun rightColumnIsNeverAlreadyMatched() {
        val quiz = ModularQuizEngine()
        for (n in 2..5) repeat(200) { i ->
            val order = quiz.shuffledRightIndices("q_$i", n)
            org.junit.Assert.assertEquals((0 until n).toList(), order.sorted())
            org.junit.Assert.assertNotEquals((0 until n).toList(), order)
        }
    }

    @Test
    fun typographyOfAnAnswerDoesNotMatter() {
        val quiz = ModularQuizEngine()
        org.junit.Assert.assertTrue(quiz.evaluateExactInput(" Allowed\u2013IPs. ", listOf("allowed-ips")))
        org.junit.Assert.assertFalse(quiz.evaluateExactInput(".", listOf("10.0.0.1")))
    }

    @Test
    fun streakSurvivesFlyingWest() {
        org.junit.Assert.assertEquals(7, ModularQuizEngine().computeUpdatedStreak(lastPlayedEpochDay = 101, currentStreak = 7, todayEpochDay = 100))
    }

    @Test
    fun dayRollsOverAtLocalMidnight() {
        val msk = java.util.TimeZone.getTimeZone("GMT+03:00")
        val midnightMsk = 20_000L * 86_400_000L - 3 * 3_600_000L
        org.junit.Assert.assertEquals(19_999L, com.warfarellen.netops.arena.model.localEpochDay(midnightMsk - 1, msk))
        org.junit.Assert.assertEquals(20_000L, com.warfarellen.netops.arena.model.localEpochDay(midnightMsk, msk))
    }

    @Test
    fun `ai share sets how many saved ai tasks are in the set and tops up a short source`() {
        val t = TopicNode("t", NetworkDomain.ROUTING_L3, tier = 1, titleRu = "T", shortLabel = "T", descriptionRu = "")
        fun task(id: String, ai: Boolean) = ChallengeQuestion(
            id = id, domain = NetworkDomain.ROUTING_L3, topicId = "t", modeTag = GameMode.INCIDENT_LAB, difficulty = 1,
            title = id, scenario = "S", expectedAnswers = listOf("a"), postMortem = "PM", standardRef = "RFC",
            isCustom = ai, sourceLabel = if (ai) "AI cache • m" else "Built-in"
        )
        fun aiCount(share: Int?, ai: Int, base: Int): Pair<Int, Int> {
            val set = engine.selectPrioritizedQuestions(
                mode = GameMode.TRACK_DRILL,
                allQuestions = List(ai) { task("ai$it", true) } + List(base) { task("b$it", false) },
                mergedTopics = listOf(t), progressById = emptyMap(), profileXp = 0, focusTopicId = "t", count = 5, aiShare = share
            )
            assertEquals(set.size, set.map { it.id }.distinct().size)
            return set.count { it.isAiMade } to set.size
        }
        repeat(20) {
            assertEquals(0 to 5, aiCount(0, ai = 10, base = 10))
            assertEquals(2 to 5, aiCount(40, ai = 10, base = 10))
            assertEquals(5 to 5, aiCount(100, ai = 10, base = 10))
            assertTrue(aiCount(30, ai = 10, base = 10).first in 1..2)
            assertEquals(1 to 5, aiCount(100, ai = 1, base = 10))
            assertEquals(3 to 5, aiCount(0, ai = 10, base = 2))
            assertEquals(3 to 3, aiCount(0, ai = 3, base = 0))
            assertEquals(5, aiCount(null, ai = 10, base = 10).second)
        }
    }
}
