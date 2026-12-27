package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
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
    fun readingTheNetworkIsNotAChange() {
        listOf(
            "show ip route", "R1#show interfaces", "R1: show vlan brief", "sh ip bgp neighbors", "show run | include router ospf",
            "ip route", "ip route get 10.0.0.1", "ip -br addr show", "ip link show eth0", "systemctl status frr", "sysctl net.ipv4.ip_forward",
            "sudo iptables -nvL FORWARD", "iptables -S", "nft list ruleset", "wg show", "ifconfig eth0", "kubectl get networkpolicy -A",
            "vtysh -c 'show ip ospf neighbor'", "clear counters", "ping 10.0.0.1; show interface eth0", "Какой mtu на интерфейсе R1?"
        ).forEach { assertFalse(it, EngineerCommandClassifier.isChange(it)) }
    }

    @Test
    fun configurationIsAChange() {
        listOf(
            "ip route add 10.0.0.0/8 via 10.1.1.1", "ip route 10.0.0.0 255.0.0.0 10.1.1.1", "R1(config-if)# ip mtu 1400",
            "interface Gi0/1", "no shutdown", "sudo sysctl -w net.ipv4.ip_forward=1", "iptables -A FORWARD -s 10.0.0.0/8 -j ACCEPT",
            "systemctl restart frr", "wg set wg0 peer abc allowed-ips 10.0.0.2/32", "kubectl apply -f np.yaml", "clear ip bgp *",
            "vtysh -c 'conf t' -c 'router ospf 1'", "show ip route\nconf t", "поднять mtu на R1 до 1500"
        ).forEach { assertTrue(it, EngineerCommandClassifier.isChange(it)) }
    }

    @Test
    fun brokenTasksAreRejected() {
        val steps = listOf("a", "b", "c")
        assertTrue(isValidSequence(steps, listOf(2, 0, 1)))
        assertFalse(isValidSequence(steps, listOf(0, 0, 2)))
        assertFalse(isValidSequence(steps, listOf(1, 2, 3)))
        assertTrue(areValidPairs(listOf("a" to "1", "b" to "2")))
        assertFalse(areValidPairs(listOf("a" to "1", "b" to "1")))
    }

    @Test
    fun trimKeepsOpeningScenarioAndHiddenState() {
        val history = (0 until 40).map { SimTurnMessage(if (it % 2 == 0) "user" else "model", "m$it") }
        val trimmed = LiveNetworkSimulatorClient.trimHistory(history)
        assertTrue(trimmed.size in 16..LiveNetworkSimulatorClient.MAX_HISTORY_MESSAGES)
        assertEquals(listOf("m0", "m1"), trimmed.take(2).map { it.rawText })
        assertEquals("m39", trimmed.last().rawText)
        assertEquals("the start stays the same for several commands", trimmed[2].rawText, LiveNetworkSimulatorClient.trimHistory(history + history.take(2))[2].rawText)
        assertEquals(history.take(32), LiveNetworkSimulatorClient.trimHistory(history.take(32)))
    }
}
