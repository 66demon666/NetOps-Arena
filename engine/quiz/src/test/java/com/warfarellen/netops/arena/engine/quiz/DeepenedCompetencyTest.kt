package com.warfarellen.netops.arena.engine.quiz

import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.CompetencyAxis
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.model.TopicProgressRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepenedCompetencyTest {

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

    @Test
    fun `computeCompetencyProfile evaluates 4 engineering axes and recommends weak topic`() {
        val cat = CategoryInfo(
            id = "ROUTING_L3",
            titleRu = "Маршрутизация",
            shortCode = "BGP/OSPF",
            subtitleRu = "BGP & OSPF",
            builtInDomain = NetworkDomain.ROUTING_L3
        )
        val tStrong = TopicNode("t_strong", NetworkDomain.ROUTING_L3, "ROUTING_L3", "Маршрутизация", "BGP", 1, "BGP Hold", "BGP", "Desc")
        val tWeak = TopicNode("t_weak", NetworkDomain.ROUTING_L3, "ROUTING_L3", "Маршрутизация", "OSPF", 2, "OSPF Area", "OSPF", "Desc")

        val qCli = ChallengeQuestion(
            id = "q_cli",
            domain = NetworkDomain.ROUTING_L3,
            categoryId = "ROUTING_L3",
            topicId = "t_strong",
            modeTag = GameMode.INCIDENT_LAB,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "CLI Check",
            scenario = "Run",
            expectedAnswers = listOf("show ip bgp"),
            postMortem = "PM",
            standardRef = "RFC 4271"
        )
        val qTopo = ChallengeQuestion(
            id = "q_topo",
            domain = NetworkDomain.ROUTING_L3,
            categoryId = "ROUTING_L3",
            topicId = "t_weak",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = "OSPF Redundancy",
            scenario = "Fix",
            postMortem = "PM",
            standardRef = "RFC 2328"
        )

        val now = 1_000_000_000L
        val profile = engine.computeCompetencyProfile(
            categories = listOf(cat),
            topics = listOf(tStrong, tWeak),
            allQuestions = listOf(qCli, qTopo),
            progressById = mapOf(
                "q_cli" to TopicProgressRecord("q_cli", attempts = 1, correctCount = 1, lastResultCorrect = true, nextReviewAtMillis = now + 86_400_000L),
                "q_topo" to TopicProgressRecord("q_topo", attempts = 2, correctCount = 0, lastResultCorrect = false, nextReviewAtMillis = now - 1000L)
            ),
            profileXp = 400,
            nowMillis = now
        )

        assertEquals(4, profile.axes.size)
        val cliAxis = profile.axes.first { it.axis == CompetencyAxis.DIAGNOSTICS_CLI }
        val topoAxis = profile.axes.first { it.axis == CompetencyAxis.TOPOLOGY_ARCHITECTURE }
        assertTrue(cliAxis.scorePercent > topoAxis.scorePercent)
        assertEquals("t_weak", profile.recommendedTopicId)
        assertTrue(profile.overallIndex in 1..100)
    }

    @Test
    fun indexIgnoresXpAndBankSize() {
        val cat = CategoryInfo(id = "ROUTING_L3", titleRu = "R", shortCode = "R", subtitleRu = "R", builtInDomain = NetworkDomain.ROUTING_L3)
        val topic = TopicNode(id = "t1", domain = NetworkDomain.ROUTING_L3, tier = 1, titleRu = "T", shortLabel = "T", descriptionRu = "d")
        fun q(id: String) = ChallengeQuestion(
            id = id, domain = NetworkDomain.ROUTING_L3, categoryId = "ROUTING_L3", topicId = "t1",
            modeTag = GameMode.INCIDENT_LAB, difficulty = 2, challengeType = ChallengeType.EXACT_INPUT,
            title = id, scenario = "s", expectedAnswers = listOf("a"), postMortem = "pm", standardRef = ""
        )
        val now = 1_000_000_000L
        val progress = mapOf("q0" to TopicProgressRecord("q0", 1, 1, true, now + 86_400_000L))
        fun index(bank: Int, xp: Int) = engine.computeCompetencyProfile(
            categories = listOf(cat), topics = listOf(topic),
            allQuestions = (0 until bank).map { q("q$it") },
            progressById = progress, profileXp = xp, nowMillis = now
        )
        assertEquals(index(1, 0).overallIndex, index(1, 3000).overallIndex)
        // Ten more unattempted tasks in the bank must not lower the measured axis scores.
        assertEquals(
            index(1, 0).axes.first { it.axis == CompetencyAxis.DIAGNOSTICS_CLI }.scorePercent,
            index(11, 0).axes.first { it.axis == CompetencyAxis.DIAGNOSTICS_CLI }.scorePercent
        )
    }
}
