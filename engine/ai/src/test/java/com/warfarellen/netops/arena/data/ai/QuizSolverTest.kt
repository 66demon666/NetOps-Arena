package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopologyHop
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class QuizSolverTest {
    private fun q(type: ChallengeType, build: (ChallengeQuestion) -> ChallengeQuestion = { it }) = build(
        ChallengeQuestion(
            id = "t", domain = NetworkDomain.ROUTING_L3, topicId = "x", modeTag = GameMode.HARDCORE_LAB, difficulty = 2,
            challengeType = type, title = "T", scenario = "S", postMortem = "pm", standardRef = "RFC"
        )
    )

    @Test
    fun orderedSequenceComparesTheIndexOrder() {
        val task = q(ChallengeType.ORDERED_SEQUENCE) { it.copy(options = listOf("b", "a", "c"), correctOrderIndices = listOf(1, 0, 2)) }
        assertTrue(QuizSolver.canSolve(task))
        assertTrue(QuizSolver.agrees(task, """{"order":[1,0,2]}"""))
        assertFalse(QuizSolver.agrees(task, """{"order":[0,1,2]}"""))
        assertFalse(QuizSolver.agrees(task, "not json"))
    }

    @Test
    fun matchPairsAccountForShuffledRights() {
        val task = q(ChallengeType.MATCH_PAIRS) { it.copy(matchPairs = listOf("a" to "A", "b" to "B", "c" to "C")) }
        val shown = listOf(2, 0, 1) // R0=C, R1=A, R2=B
        assertTrue(QuizSolver.agrees(task, """{"pairs":[{"left":0,"right":1},{"left":1,"right":2},{"left":2,"right":0}]}""", shown))
        assertFalse(QuizSolver.agrees(task, """{"pairs":[{"left":0,"right":0},{"left":1,"right":1},{"left":2,"right":2}]}""", shown))
    }

    @Test
    fun faultHopAndExactAnswer() {
        val hops = List(4) { TopologyHop("n$it", "r", HopStatus.OK) }
        val tap = q(ChallengeType.TOPOLOGY_FAULT_TAP) { it.copy(topologyHops = hops, faultHopIndex = 2) }
        assertTrue(QuizSolver.agrees(tap, """{"faultHop":2}"""))
        assertFalse(QuizSolver.agrees(tap, """{"faultHop":1}"""))
        val exact = q(ChallengeType.EXACT_INPUT) { it.copy(expectedAnswers = listOf("show ip route")) }
        assertTrue(QuizSolver.agrees(exact, """{"answer":"Show IP Route"}"""))
        assertFalse(QuizSolver.canSolve(exact.copy(id = "gen_ai_calc_1")))
    }

    @Test
    fun solverPromptNeverContainsTheKey() {
        val task = q(ChallengeType.EXACT_INPUT) { it.copy(expectedAnswers = listOf("SECRET-KEY"), postMortem = "SECRET-KEY") }
        assertFalse(QuizSolver.userPrompt(task).contains("SECRET-KEY"))
    }

    @Test
    fun directorPlanAndCritic() {
        val plan = QuizDeepPrompts.planLines("""{"plan":[{"type":"EXACT_INPUT","skill":"ospf cost","genre":"incident","trap":"reference bandwidth"},{"type":"x"}]}""")
        assertTrue(plan.size == 1 && plan[0].contains("reference bandwidth"))
        assertTrue(QuizDeepPrompts.criticAccepts("""{"leaksAnswer":false,"ambiguous":false}"""))
        assertFalse(QuizDeepPrompts.criticAccepts("""{"leaksAnswer":true}"""))
        assertTrue(QuizDeepPrompts.criticAccepts("garbage"))
    }
}
