package com.warfarellen.netops.arena

import com.warfarellen.netops.arena.data.content.ProtocolTraceBank
import com.warfarellen.netops.arena.model.ProtocolStepper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolStepperTest {

    @Test
    fun bankTracesAreWellFormed() {
        assertTrue(ProtocolTraceBank.traces.size >= 4)
        for (t in ProtocolTraceBank.traces) {
            assertEquals(t.id, t.actors.toSet(), t.initialStates.keys)
            val all = t.steps + t.faults.flatMap { it.steps }
            for (s in all) {
                assertTrue("${t.id}: unknown sender ${s.from}", s.from in t.actors)
                assertTrue("${t.id}: unknown receiver ${s.to}", s.to in t.actors)
                assertTrue("${t.id}: unknown actor in states", t.actors.containsAll(s.statesAfter.keys))
            }
            t.faults.forEach { f -> assertTrue("${f.id} needs answers", f.answers.isNotEmpty()) }
        }
    }

    @Test
    fun predictionsMatchTheStateTheStepProduces() {
        for (t in ProtocolTraceBank.traces) {
            t.steps.forEachIndexed { i, step ->
                val p = step.predict ?: return@forEachIndexed
                val state = ProtocolStepper.statesAt(t.initialStates, t.steps, i + 1)[p.actor]
                assertTrue("${t.id} step $i: '$state' not accepted", ProtocolStepper.isCorrect(state.orEmpty(), p.answers))
            }
        }
    }

    @Test
    fun faultAnswersMatchTheFinalStateOfTheStuckSide() {
        val tcp = ProtocolTraceBank.byId("trace_tcp")!!
        val fault = tcp.faults.first { it.id == "tcp_syn_drop" }
        val end = ProtocolStepper.statesAt(tcp.initialStates, fault.steps, fault.steps.size)
        assertEquals("SYN-SENT", end["Client"])
        // The lost SYN never reaches the server.
        assertEquals("LISTEN", end["Server"])
        assertTrue(ProtocolStepper.isCorrect("syn sent", fault.answers))
    }

    @Test
    fun tcpHandshakeEndsEstablishedOnBothSides() {
        val tcp = ProtocolTraceBank.byId("trace_tcp")!!
        val after3 = ProtocolStepper.statesAt(tcp.initialStates, tcp.steps, 3)
        assertEquals("ESTABLISHED", after3["Client"])
        assertEquals("ESTABLISHED", after3["Server"])
        assertEquals(setOf("Server"), ProtocolStepper.changedActors(tcp.initialStates, tcp.steps, 2))
    }

    @Test
    fun answerMatchingIsForgiving() {
        assertTrue(ProtocolStepper.isCorrect("  syn_received ", listOf("SYN-RECEIVED")))
        assertTrue(ProtocolStepper.isCorrect("2way", listOf("2-Way", "2Way")))
        assertFalse(ProtocolStepper.isCorrect("", listOf("Init")))
    }
}
