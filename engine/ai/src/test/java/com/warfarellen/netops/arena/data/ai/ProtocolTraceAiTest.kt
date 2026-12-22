package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.ProtocolTraceCodec
import com.warfarellen.netops.arena.model.ProtocolTraceGuard
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TracePrediction
import com.warfarellen.netops.arena.model.TraceStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTraceAiTest {
    private fun step(from: String, to: String, msg: String, states: Map<String, String>, predict: TracePrediction? = null, lost: Boolean = false) =
        TraceStep(from, to, msg, "detail $msg", states, lost, predict)

    private val trace = ProtocolTrace(
        "t", "Mini TCP", "RFC 9293", "summary", listOf("A", "B"), mapOf("A" to "CLOSED", "B" to "LISTEN"),
        steps = listOf(
            step("A", "B", "SYN", mapOf("A" to "SYN-SENT", "B" to "SYN-RECEIVED"), TracePrediction("B", "State of B?", listOf("WRONG"))),
            step("B", "A", "SYN-ACK", mapOf("A" to "ESTABLISHED"), TracePrediction("B", "B again?", listOf("X"))), // B does not change: dropped
            step("A", "B", "ACK", mapOf("B" to "ESTABLISHED")),
            step("A", "B", "DATA", mapOf("A" to "ESTABLISHED"))
        ),
        faults = listOf(
            TraceFault("f1", "Lost SYN-ACK", "hangs", listOf(
                step("A", "B", "SYN", mapOf("A" to "SYN-SENT", "B" to "SYN-RECEIVED")),
                step("B", "A", "SYN-ACK", mapOf("B" to "SYN-RECEIVED"), lost = true),
                step("A", "B", "SYN", mapOf("A" to "SYN-SENT"))
            ), "State of A?", listOf("syn sent", "made up"), "why"),
            TraceFault("f2", "Bad", "x", listOf(step("A", "B", "x", mapOf("A" to "S"))), "q", listOf("nope"), "e")
        )
    )

    @Test
    fun codeDerivesPredictionAnswersAndDropsUntrustedFaults() {
        val fixed = ProtocolTraceGuard.repair(trace)
        assertEquals(listOf("SYN-RECEIVED"), fixed.steps[0].predict!!.answers)
        assertEquals(null, fixed.steps[1].predict)
        assertEquals(listOf("f1"), fixed.faults.map { it.id })
        assertEquals(listOf("syn sent"), fixed.faults[0].answers)
        assertTrue(ProtocolTraceGuard.problems(fixed).isEmpty())
    }

    @Test
    fun structuralProblemsAreReported() {
        val bad = trace.copy(actors = listOf("A"), steps = trace.steps.take(2))
        val p = ProtocolTraceGuard.problems(bad)
        assertTrue(p.any { "actors" in it } && p.any { "from/to" in it })
    }

    /** Shapes a live Gemini really returned for RARP and QUIC; all of them used to be rejected. */
    @Test
    fun shortExchangesLocalActionsAndUnchangedStatesAreAccepted() {
        val rarp = trace.copy(
            initialStates = mapOf("A" to "INIT", "B" to "RUNNING"),
            steps = listOf(
                step("A", "B", "RARP request", mapOf("A" to "WAITING")),
                step("B", "A", "RARP reply", emptyMap()),
                step("A", "A", "apply address", mapOf("A" to "CONFIGURED"), TracePrediction("A", "State of A?", listOf("X")))
            ),
            faults = listOf(TraceFault("f", "No mapping", "silence",
                listOf(step("A", "B", "RARP request", mapOf("A" to "WAITING", "B" to "GOT-IT"), lost = true)),
                "State of A?", listOf("WAITING", "RUNNING"), "why"))
        )
        val fixed = ProtocolTraceGuard.repair(rarp)
        assertEquals(emptyList<String>(), ProtocolTraceGuard.problems(fixed))
        assertEquals(2, fixed.steps.size)
        assertEquals(listOf("CONFIGURED"), fixed.steps[1].predict!!.answers)
        // The other side's state was only a wrong option, not an accepted answer.
        assertEquals(listOf("WAITING"), fixed.faults.single().answers)
        assertEquals(mapOf("A" to "WAITING"), fixed.faults.single().steps.single().statesAfter)
    }

    @Test
    fun aMissingPredictionIsDerivedFromTheStates() {
        val fixed = ProtocolTraceGuard.repair(trace.copy(steps = trace.steps.map { it.copy(predict = null) }))
        val p = fixed.steps.mapNotNull { it.predict }.single()
        assertEquals("B", p.actor)
        assertEquals(listOf("ESTABLISHED"), p.answers)
    }

    @Test
    fun contentMustBeAboutTheRequestedProtocol() {
        assertEquals(null, ProtocolTraceAi.requestProblem("добавь TCP", trace))
        assertTrue(ProtocolTraceAi.requestProblem("QUIC", trace)!!.contains("QUIC"))
        assertEquals(null, RequestMatch.problem("что-нибудь интересное", listOf("x")))
        assertEquals(null, RequestMatch.problem("TLS 1.3", listOf("Рукопожатие TLS1.3")))
        assertEquals(listOf("quic"), RequestMatch.protocolNames(" quic "))
    }

    @Test
    fun codecRoundTrips() {
        val back = ProtocolTraceCodec.decodeAll(ProtocolTraceCodec.encodeAll(listOf(ProtocolTraceGuard.repair(trace)))).single()
        assertEquals(ProtocolTraceGuard.repair(trace), back)
    }

    @Test
    fun snapshotNeverContainsUnrevealedAnswers() {
        val fixed = ProtocolTraceGuard.repair(trace)
        val atStart = StepperSnapshot.text(fixed, StepperProgress(null, 0, emptyMap(), false))
        assertTrue(atStart.contains("State of B?"))
        assertFalse(atStart.contains("SYN-RECEIVED"))
        val hint = ProtocolTraceAi.coachPrompt(fixed, StepperProgress(null, 0, emptyMap(), false), hint = true)
        assertFalse(hint.contains("SYN-RECEIVED"))
        val f = fixed.faults[0]
        val before = StepperSnapshot.text(fixed, StepperProgress(f, 3, emptyMap(), false))
        assertTrue(before.contains("State of A?") && before.contains("Not answered yet"))
        assertFalse(before.contains("why"))
        val explain = ProtocolTraceAi.coachPrompt(fixed, StepperProgress(f, 3, emptyMap(), true), hint = false)
        assertTrue(explain.contains("Diagnosis: syn sent") && explain.contains("why"))
        val explainBefore = ProtocolTraceAi.coachPrompt(fixed, StepperProgress(f, 3, emptyMap(), false), hint = false)
        assertFalse(explainBefore.contains("Diagnosis: syn sent"))
    }
}
