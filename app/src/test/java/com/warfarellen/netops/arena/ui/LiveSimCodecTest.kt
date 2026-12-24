package com.warfarellen.netops.arena.ui

import com.warfarellen.netops.arena.data.ai.SimTurnMessage
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopologyHop
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveSimCodecTest {
    private val engine = ModularTopologyEngine()
    private val codec = LiveSimCodec(engine)

    @Test
    fun `an incident comes back whole and its clock goes on`() {
        val graph = engine.fromPlacedJson("""{"id":"g","title":"G","nodes":[{"id":"a","label":"A","type":"ROUTER","x":0.137,"y":0.71},{"id":"b","label":"B","type":"SWITCH_L2","x":0.9,"y":0.2}],"links":[{"id":"l","from":"a","to":"b"}]}""")
        val sim = LiveSimSessionState(
            difficulty = QuizDifficulty.L1_NOC, focusLabel = "BGP", incidentTitle = "Down", alertSummary = "x",
            topologyHops = listOf(TopologyHop("A", "AS1", HopStatus.FAIL)), topologyGraph = graph, aiTopologyGraph = graph, suggestedCommands = listOf("ping"),
            logEntries = listOf(SimLogEntry(1, null, "boot", ""), SimLogEntry(2, "ping", "no", "note")),
            conversationHistory = listOf(SimTurnMessage("user", "ping")), isLoading = false, outcomeRecorded = true, awardedXp = 40, startedAtMillis = 1_000
        )
        val back = codec.decode(codec.encode(sim, now = 61_000), now = 500_000)!!
        assertEquals(sim.copy(startedAtMillis = 440_000), back)
        assertNull(codec.decode("{}"))
        assertNull(codec.decode(JSONObject(codec.encode(sim)).put("difficulty", "NEW").toString()))
    }
}
