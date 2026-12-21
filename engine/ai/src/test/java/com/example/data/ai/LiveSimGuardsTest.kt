package com.example.data.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveSimGuardsTest {

    @Test
    fun verifierMatchesNormalisedAnswers() {
        assertTrue(QuizVerifier.matches("  255.255.255.192 ", listOf("/26", "255.255.255.192")))
        assertTrue(QuizVerifier.matches("Show  IP Route", listOf("show ip route")))
        assertFalse(QuizVerifier.matches("10.0.0.1", listOf("10.0.0.2")))
    }

    @Test
    fun resolutionNeedsAnActualChange() {
        val readOnly = listOf(
            SimTurnMessage("user", "start"), SimTurnMessage("model", "{}"),
            SimTurnMessage("user", "show ip bgp summary"), SimTurnMessage("model", "{}")
        )
        assertFalse(LiveNetworkSimulatorClient.engineerMadeChange(readOnly, "ping -c 3 10.0.0.1"))
        assertTrue(LiveNetworkSimulatorClient.engineerMadeChange(readOnly, "ip link set eth0 mtu 1400"))
        assertTrue(LiveNetworkSimulatorClient.engineerMadeChange(readOnly, "conf t"))
        assertTrue(
            LiveNetworkSimulatorClient.engineerMadeChange(readOnly, "show run\n\n[Engineer edited the diagram on the bench, current state (JSON): {}]")
        )
    }

    @Test
    fun trimKeepsOpeningScenarioAndHiddenState() {
        val history = (0 until 40).map { SimTurnMessage(if (it % 2 == 0) "user" else "model", "m$it") }
        val trimmed = LiveNetworkSimulatorClient.trimHistory(history)
        assertEquals(LiveNetworkSimulatorClient.MAX_HISTORY_MESSAGES, trimmed.size)
        assertEquals(listOf("m0", "m1"), trimmed.take(2).map { it.rawText })
        assertEquals("m39", trimmed.last().rawText)
    }
}
