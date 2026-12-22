package com.warfarellen.netops.arena

import com.warfarellen.netops.arena.data.ai.LiveNetworkSimulatorClient
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import com.warfarellen.netops.arena.model.ChallengeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ParseFaultTapQuizTest {
    private val client = LiveNetworkSimulatorClient()

    @Test
    fun `fault tap question is parsed from model output`() {
        val raw = """
            {"questions":[{
              "challengeType":"TOPOLOGY_FAULT_TAP","domain":"ROUTING_L3","difficulty":2,
              "title":"Где теряется трафик","scenario":"Пакет не доходит до сервера",
              "topologyHops":[
                {"label":"Edge","role":"BGP","status":"OK"},
                {"label":"FW","role":"ACL","status":"FAIL"},
                {"label":"Leaf","role":"L2","status":"OK"}],
              "faultHopIndex":1,"postMortem":"ACL режет TCP/443"}]}
        """.trimIndent()
        val q = client.parseAiQuizQuestions(raw, "test").getOrThrow().single()
        assertEquals(ChallengeType.TOPOLOGY_FAULT_TAP, q.challengeType)
        assertEquals(3, q.topologyHops.size)
        assertEquals(1, q.faultHopIndex)
    }

    @Test
    fun `fault tap with out of range index is rejected`() {
        val raw = """
            {"questions":[{"challengeType":"TOPOLOGY_FAULT_TAP","title":"t","scenario":"s",
              "topologyHops":[{"label":"a"},{"label":"b"},{"label":"c"}],"faultHopIndex":7}]}
        """.trimIndent()
        assertTrue(client.parseAiQuizQuestions(raw, "test").isFailure)
    }
}
