package com.example.engine.topology

import com.example.model.NodeConfigRequirement
import com.example.model.TopologyDeviceConfig
import com.example.model.TopologyGraph
import com.example.model.TopologyLinkSpec
import com.example.model.TopologyLinkStatus
import com.example.model.TopologyNodeSpec
import com.example.model.TopologyNodeType
import com.example.model.TopologyObjective
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopologyEngineUnitTest {

    private val engine: TopologyEngineContract = ModularTopologyEngine()

    @Test
    fun `mutator and analyzer verify loop detection redundancy and node configs`() {
        val base = TopologyGraph(
            id = "test_g",
            title = "Redundancy & Config",
            nodes = listOf(
                TopologyNodeSpec("c", "Client", type = TopologyNodeType.CLIENT, x = 0.1f, y = 0.5f),
                TopologyNodeSpec(
                    "fw", "FW", type = TopologyNodeType.FIREWALL, x = 0.5f, y = 0.5f,
                    config = TopologyDeviceConfig(firewallPolicy = "ANY_ALLOW", mtu = 1500)
                ),
                TopologyNodeSpec("s", "Server", type = TopologyNodeType.SERVER, x = 0.9f, y = 0.5f)
            ),
            links = listOf(
                TopologyLinkSpec("l1", "c", "fw"),
                TopologyLinkSpec("l2", "fw", "s"),
                TopologyLinkSpec("l3", "c", "s", status = TopologyLinkStatus.UP)
            )
        )

        val objective = TopologyObjective(
            sourceNodeId = "c",
            targetNodeId = "s",
            forbidCycles = true,
            requiredIntermediateNodeId = "fw",
            requiredNodeConfigs = listOf(
                NodeConfigRequirement("fw", "firewallPolicy", "STRICT_DMZ"),
                NodeConfigRequirement("fw", "mtu", ">=1600")
            ),
            allowEditNodeConfig = true
        )

        assertTrue(engine.hasCycle(base))
        assertFalse(engine.evaluateObjective(base, objective).passed)

        var fixed = engine.toggleLinkStatus(base, "l3")
        fixed = engine.updateNodeConfig(
            fixed,
            "fw",
            TopologyDeviceConfig(firewallPolicy = "STRICT_DMZ", mtu = 9000)
        )
        val eval = engine.evaluateObjective(fixed, objective)
        assertTrue(eval.passed)
        assertFalse(eval.hasLoop)
        assertEquals(listOf("c", "fw", "s"), eval.activePathNodeIds)
    }

    @Test
    fun `objective without checks is never passed`() {
        val g = TopologyGraph(
            id = "g", title = "t",
            nodes = listOf(TopologyNodeSpec("a", "A", type = TopologyNodeType.CLIENT, x = 0.1f, y = 0.5f)),
            links = emptyList()
        )
        val eval = engine.evaluateObjective(g, TopologyObjective())
        assertFalse(eval.passed)
        assertTrue(eval.failedChecks.isNotEmpty())
    }

    @Test
    fun `links get unique interface names and keep explicit ones through json`() {
        val json = """
            {"nodes":[
              {"id":"a","label":"A","type":"ROUTER"},
              {"id":"b","label":"B","type":"SWITCH"},
              {"id":"c","label":"C","type":"SERVER"}],
             "links":[
              {"id":"l1","from":"a","to":"b","label":"10G","fromPort":"Te0/5"},
              {"id":"l2","from":"a","to":"c","label":"1G"},
              {"id":"l3","from":"b","to":"c","label":"1G"}]}
        """.trimIndent()
        val g = engine.fromJson(json).getOrThrow()
        val l1 = g.links.first { it.id == "l1" }
        assertEquals("Te0/5", l1.fromPort)
        assertEquals("Te0/0", l1.toPort)
        val perNode = g.links.flatMap { listOf(it.fromId to it.fromPort, it.toId to it.toPort) }
        assertTrue(perNode.all { it.second.isNotBlank() })
        assertEquals(perNode.size, perNode.toSet().size)

        val again = engine.fromJson(engine.exportJson(g)).getOrThrow()
        assertEquals(g.links.map { it.fromPort to it.toPort }, again.links.map { it.fromPort to it.toPort })
    }
}
