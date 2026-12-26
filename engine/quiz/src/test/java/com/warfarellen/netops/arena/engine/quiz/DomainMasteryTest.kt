package com.warfarellen.netops.arena.engine.quiz

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopicProgressRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DomainMasteryTest {

    private val engine: QuizEngineContract = ModularQuizEngine()

    @Test
    fun `weighted domain mastery penalizes overdue sm2 reviews and rewards higher rigor`() {
        val cat = CategoryInfo(
            id = "ROUTING_L3",
            titleRu = "Маршрутизация",
            shortCode = "BGP/OSPF",
            subtitleRu = "BGP & OSPF",
            builtInDomain = NetworkDomain.ROUTING_L3
        )
        val l1Match = ChallengeQuestion(
            id = "q_l1",
            domain = NetworkDomain.ROUTING_L3,
            categoryId = "ROUTING_L3",
            topicId = "bgp_path",
            modeTag = GameMode.PROTOCOL_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "L1 Pairs",
            scenario = "Match",
            matchPairs = listOf("a" to "b", "c" to "d"),
            postMortem = "PM",
            standardRef = "RFC 4271"
        )
        val l3Topo = ChallengeQuestion(
            id = "q_l3",
            domain = NetworkDomain.ROUTING_L3,
            categoryId = "ROUTING_L3",
            topicId = "bgp_path",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "L3 Topo",
            scenario = "Build",
            postMortem = "PM",
            standardRef = "RFC 4271"
        )

        val now = 1_000_000_000L
        val freshMastery = engine.computeDomainMastery(
            categories = listOf(cat),
            allQuestions = listOf(l1Match, l3Topo),
            progressById = mapOf(
                "q_l3" to TopicProgressRecord("q_l3", attempts = 1, correctCount = 1, lastResultCorrect = true, nextReviewAtMillis = now + 86_400_000L)
            ),
            nowMillis = now
        ).first()

        // L3 + TOPOLOGY_BUILD weight (2.0 * 1.5 = 3.0) vs L1 + MATCH_PAIRS (1.0 * 1.0 = 1.0) -> 75% weighted mastery
        assertTrue(freshMastery.weightedMasteryRatio > 0.70f)
        assertEquals(1, freshMastery.l3SolvedCount)
        assertEquals(100, freshMastery.retentionPercent)

        val overdueMastery = engine.computeDomainMastery(
            categories = listOf(cat),
            allQuestions = listOf(l1Match, l3Topo),
            progressById = mapOf(
                "q_l3" to TopicProgressRecord("q_l3", attempts = 1, correctCount = 1, lastResultCorrect = true, nextReviewAtMillis = now - 5L * 86_400_000L)
            ),
            nowMillis = now
        ).first()

        assertTrue(overdueMastery.retentionPercent < freshMastery.retentionPercent)
        assertTrue(overdueMastery.weightedMasteryRatio < freshMastery.weightedMasteryRatio)
    }
}
