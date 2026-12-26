package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.ProtocolStepper
import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.ProtocolTraceCodec
import com.warfarellen.netops.arena.model.ProtocolTraceGuard
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceField
import com.warfarellen.netops.arena.model.TraceGuide
import com.warfarellen.netops.arena.model.TraceState
import com.warfarellen.netops.arena.model.TraceStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtocolTraceAiTest {
    private fun step(from: String, to: String, msg: String, states: Map<String, String>, lost: Boolean = false) =
        TraceStep(from, to, msg, "detail $msg", states, lost, listOf(TraceField("Seq", "1000", "note")))

    private val trace = ProtocolTrace(
        "t", "Mini TCP", "RFC 9293", "summary", listOf("A", "B"), mapOf("A" to "CLOSED", "B" to "LISTEN"),
        steps = listOf(
            step("A", "B", "SYN", mapOf("A" to "SYN-SENT", "B" to "SYN-RECEIVED")),
            step("B", "A", "SYN-ACK", mapOf("A" to "ESTABLISHED")),
            step("A", "B", "ACK", mapOf("B" to "ESTABLISHED"))
        ),
        faults = listOf(
            TraceFault("f1", "Lost SYN-ACK", "hangs", listOf(
                step("A", "B", "SYN", mapOf("A" to "SYN-SENT", "B" to "SYN-RECEIVED")),
                step("B", "A", "SYN-ACK", mapOf("B" to "SYN-RECEIVED", "A" to "ESTABLISHED"), lost = true)
            ), "why it hangs", evidence = "SYN-RECV"),
            TraceFault("f2", "No explanation", "x", listOf(step("A", "B", "x", mapOf("A" to "S"))), "")
        )
    )

    @Test
    fun aLostMessageLeavesTheReceiverAloneAndUnexplainedFaultsAreDropped() {
        val fixed = ProtocolTraceGuard.repair(trace)
        assertEquals(listOf("f1"), fixed.faults.map { it.id })
        assertEquals(mapOf("B" to "SYN-RECEIVED"), fixed.faults[0].steps[1].statesAfter)
        assertTrue(ProtocolTraceGuard.problems(fixed).isEmpty())
    }

    @Test
    fun structuralProblemsAreReported() {
        val p = ProtocolTraceGuard.problems(trace.copy(actors = listOf("A")))
        assertTrue(p.any { "actors" in it } && p.any { "from/to" in it })
        val still = trace.copy(steps = trace.steps.map { it.copy(statesAfter = emptyMap()) })
        assertTrue(ProtocolTraceGuard.problems(still).any { "change the state" in it })
    }

    /** Shapes a live Gemini really returned for RARP; all of them used to be rejected. */
    @Test
    fun shortExchangesLocalActionsAndUnchangedStatesAreAccepted() {
        val rarp = trace.copy(
            initialStates = mapOf("A" to "INIT", "B" to "RUNNING"),
            steps = listOf(
                step("A", "B", "RARP request", mapOf("A" to "WAITING")),
                step("B", "A", "RARP reply", emptyMap()),
                step("A", "A", "apply address", mapOf("A" to "CONFIGURED"))
            )
        )
        val fixed = ProtocolTraceGuard.repair(rarp)
        assertEquals(emptyList<String>(), ProtocolTraceGuard.problems(fixed))
        assertEquals(2, fixed.steps.size)
        assertEquals("CONFIGURED", ProtocolStepper.statesAt(fixed.initialStates, fixed.steps, 2)["A"])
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
        val full = ProtocolTraceGuard.repair(trace).copy(guide = TraceGuide(states = listOf(TraceState("LISTEN", "m", "e"))))
        assertEquals(full, ProtocolTraceCodec.decodeAll(ProtocolTraceCodec.encodeAll(listOf(full))).single())
    }

    @Test
    fun tracesSavedWithQuestionsStillOpen() {
        val saved = """[{"id":"ai_x","title":"X","rfc":"RFC 826","summary":"s","actors":["A","B"],"initial":{"A":"I","B":"I"},
            "steps":[{"from":"A","to":"B","message":"m","detail":"d","states":{"A":"J"},"lost":false,"predict":{"actor":"A","prompt":"?","answers":["J"]}}],
            "faults":[{"id":"f","title":"t","symptom":"s","steps":[{"from":"A","to":"B","message":"m","detail":"d","states":{}}],"question":"q","answers":["J"],"explanation":"e"}]}]"""
        val t = ProtocolTraceCodec.decodeAll(saved).single()
        assertEquals("e", t.faults.single().explanationRu)
        assertTrue(t.guide.isEmpty)
        assertEquals("https://www.rfc-editor.org/rfc/rfc826", ProtocolStepper.links(t).single().url)
    }

    @Test
    fun theGuideMustCoverEveryStateAndCannotBringLinks() {
        val guide = ProtocolTraceAi.parseGuide("""{"states":[{"name":"syn_sent","meaning":"m","exit":"e"},{"name":"LISTEN","meaning":""}],
            "timers":[{"name":"RTO","value":"1 s","effect":"resend"}],"links":[{"label":"x","url":"https://example.com"}],"topic":"t"}""")
        assertEquals(1, guide.states.size)
        assertTrue(guide.links.isEmpty() && guide.topicId == null)
        val problem = ProtocolTraceGuard.guideProblems(trace, guide).single()
        assertTrue("LISTEN" in problem && "SYN-SENT" !in problem)
    }

    @Test
    fun promptsAskNoQuestionsAndTheAiSeesTheOpenStep() {
        val generation = ProtocolTraceAi.generationPrompt("TCP", "Junior", emptyList())
        assertFalse("predict" in generation || "answers" in generation)
        val fixed = ProtocolTraceGuard.repair(trace)
        val explain = ProtocolTraceAi.explainPrompt(fixed, StepperProgress(null, 1), "")
        assertTrue("B: LISTEN -> SYN-RECEIVED" in explain && "Seq=1000" in explain)
        val asked = ProtocolTraceAi.explainPrompt(fixed, StepperProgress(fixed.faults[0], 2), "Why SYN-RECV?")
        assertTrue("Why SYN-RECV?" in asked && "why it hangs" in asked)
    }
}
