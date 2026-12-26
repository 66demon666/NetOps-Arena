package com.warfarellen.netops.arena.engine.topology

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.NodeConfigRequirement
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyNodeType.CLIENT
import com.warfarellen.netops.arena.model.TopologyNodeType.CLOUD
import com.warfarellen.netops.arena.model.TopologyNodeType.FIREWALL
import com.warfarellen.netops.arena.model.TopologyNodeType.ROUTER
import com.warfarellen.netops.arena.model.TopologyNodeType.SERVER
import com.warfarellen.netops.arena.model.TopologyNodeType.SWITCH
import com.warfarellen.netops.arena.model.TopologyObjective
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TopologySolverTest {
    private val engine = ModularTopologyEngine()
    private val solver = TopologySolver(engine)

    private fun graph(vararg nodes: Pair<String, TopologyNodeType>, links: List<Pair<String, String>> = emptyList()) = TopologyGraph(
        nodes = nodes.map { (id, type) -> TopologyNodeSpec(id, id, type = type, x = 0.5f, y = 0.5f) },
        links = links.mapIndexed { i, (a, b) -> TopologyLinkSpec("l$i", a, b) }
    )

    private fun assertSolved(g: TopologyGraph, o: TopologyObjective) {
        val solution = solver.solve(g, o)
        assertTrue("no solution found", solution != null)
        assertTrue(engine.evaluateObjective(solution!!, o).failedChecks.toString(), engine.evaluateObjective(solution, o).passed)
    }

    @Test
    fun `a redundant office behind firewalls built from scratch`() = assertSolved(
        graph("lan" to CLIENT, "srv" to SERVER, "isp" to CLOUD),
        TopologyObjective(
            sourceNodeId = "lan", targetNodeId = "srv", requiredReachablePairs = listOf("lan" to "srv", "lan" to "isp"), requireAllNodesConnected = true,
            minLinkDisjointPaths = 2, requiredIntermediateNodeId = "TYPE:FIREWALL", maxPathCost = 40, minNodeCountByType = mapOf(FIREWALL to 2, ROUTER to 2),
            forbiddenActiveLinks = listOf("lan" to "srv"), requiredNodeConfigs = listOf(NodeConfigRequirement("ALL:FIREWALL", "firewallPolicy", "STRICT_DMZ"), NodeConfigRequirement("ANY:ROUTER", "mtu", ">=9000")),
            allowAddNode = true, allowEditNodeConfig = true
        )
    )

    @Test
    fun `a loop is cut and a guest network isolated`() = assertSolved(
        graph("a" to SWITCH, "b" to SWITCH, "c" to SWITCH, "pc" to CLIENT, "guest" to CLIENT, "srv" to SERVER, "r" to ROUTER,
            links = listOf("a" to "b", "b" to "c", "c" to "a", "pc" to "a", "guest" to "b", "srv" to "c")),
        TopologyObjective(sourceNodeId = "pc", targetNodeId = "srv", forbidCycles = true, forbiddenReachablePairs = listOf("guest" to "srv"), requiredIntermediateNodeId = "r", maxActiveLinks = 5)
    )

    @Test
    fun `twelve nodes with redundancy and a limit of links`() = assertSolved(
        graph("s" to CLIENT, "d" to SERVER, "f1" to FIREWALL, "f2" to FIREWALL, *(1..8).map { "r$it" to ROUTER }.toTypedArray()),
        TopologyObjective(sourceNodeId = "s", targetNodeId = "d", requireAllNodesConnected = true, minLinkDisjointPaths = 2, requiredIntermediateNodeId = "TYPE:FIREWALL", maxActiveLinks = 14, maxPathCost = 60)
    )

    @Test
    fun `an impossible task has no solution`() = assertNull(
        solver.solve(graph("a" to CLIENT, "b" to SERVER), TopologyObjective(sourceNodeId = "a", targetNodeId = "b", forbiddenReachablePairs = listOf("a" to "b")))
    )
}
