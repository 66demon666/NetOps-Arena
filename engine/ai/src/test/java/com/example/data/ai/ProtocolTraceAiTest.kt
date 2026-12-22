package com.example.data.ai

import com.example.model.ProtocolTrace
import com.example.model.ProtocolTraceCodec
import com.example.model.ProtocolTraceGuard
import com.example.model.TraceFault
import com.example.model.TracePrediction
import com.example.model.TraceStep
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
        assertTrue(p.any { "actors" in it } && p.any { "4-14 steps" in it })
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
