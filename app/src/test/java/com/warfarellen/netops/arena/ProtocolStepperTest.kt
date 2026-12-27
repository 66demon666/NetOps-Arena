package com.warfarellen.netops.arena

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.data.content.ProtocolTraceBank
import com.warfarellen.netops.arena.model.ProtocolStepper
import com.warfarellen.netops.arena.model.ProtocolTraceGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProtocolStepperTest {

    @Test
    fun bankTracesAreWellFormed() {
        assertTrue(ProtocolTraceBank.traces.size >= 4)
        for (t in ProtocolTraceBank.traces) {
            assertEquals(t.id, emptyList<String>(), ProtocolTraceGuard.problems(t))
            for (s in t.steps + t.faults.flatMap { it.steps }) assertTrue("${t.id}: unknown actor in states", t.actors.containsAll(s.statesAfter.keys))
            t.steps.forEach { assertTrue("${t.id}, ${it.message}: no fields", it.fields.isNotEmpty()) }
            t.faults.forEach { f ->
                assertTrue("${f.id} needs an explanation and evidence", f.explanationRu.isNotBlank() && f.evidence.isNotBlank())
                assertTrue("${f.id}: unknown actor", t.actors.containsAll(f.initialStates.keys))
            }
        }
    }

    @Test
    fun everyStateOfABankTraceIsExplained() {
        for (t in ProtocolTraceBank.traces) {
            assertEquals(t.id, emptyList<String>(), ProtocolTraceGuard.guideProblems(t, t.guide))
            assertTrue(t.id, t.guide.timers.isNotEmpty() && t.guide.links.all { it.url.startsWith("https://www.rfc-editor.org/rfc/rfc") })
        }
    }

    @Test
    fun relatedTopicsExist() {
        val topics = BuiltInContent.topics.map { it.topic.id }.toSet()
        for (t in ProtocolTraceBank.traces) assertTrue("${t.id}: ${t.guide.topicId}", t.guide.topicId in topics)
    }

    @Test
    fun faultStartsFromItsOwnStates() {
        val bgp = ProtocolTraceBank.byId("trace_bgp")!!
        val hold = bgp.faults.first { it.id == "bgp_hold" }
        assertEquals(setOf("Established"), bgp.initialFor(hold).values.toSet())
        assertEquals(setOf("Idle"), ProtocolStepper.statesAt(bgp.initialFor(hold), hold.steps, hold.steps.size).values.toSet())
        assertEquals(bgp.initialStates, bgp.initialFor(null))
    }

    @Test
    fun aLostMessageNeverChangesTheReceiver() {
        val tcp = ProtocolTraceBank.byId("trace_tcp")!!
        val fault = tcp.faults.first { it.id == "tcp_syn_drop" }
        val end = ProtocolStepper.statesAt(tcp.initialFor(fault), fault.steps, fault.steps.size)
        assertEquals("SYN-SENT", end["Client"])
        assertEquals("LISTEN", end["Server"])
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
    fun stateLookupIgnoresCaseAndDashes() {
        val guide = ProtocolTraceBank.byId("trace_tcp")!!.guide
        assertNotNull(ProtocolStepper.describe(guide, " syn_received "))
        assertEquals(null, ProtocolStepper.describe(guide, ""))
    }
}
