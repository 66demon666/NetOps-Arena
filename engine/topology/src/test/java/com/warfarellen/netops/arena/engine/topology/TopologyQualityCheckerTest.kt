package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import org.junit.Assert.assertTrue
import org.junit.Test

class TopologyQualityCheckerTest {
    private val checker = TopologyQualityChecker()

    private fun node(id: String, type: TopologyNodeType) = TopologyNodeSpec(id, id, type = type)
    private fun link(a: String, b: String) = TopologyLinkSpec("$a-$b", a, b)

    @Test
    fun `primitive chain fails against a rich request`() {
        val g = TopologyGraph(
            nodes = listOf(node("a", TopologyNodeType.CLIENT), node("b", TopologyNodeType.ROUTER), node("c", TopologyNodeType.SERVER)),
            links = listOf(link("a", "b"), link("b", "c"))
        )
        val r = checker.check(g, "Отказоустойчивая сеть филиала с двумя ISP, межсетевым экраном и DMZ для серверов приложений")
        assertTrue(r.issues.any { "Too few nodes" in it })
        assertTrue(r.issues.any { "FIREWALL" in it })
        assertTrue(r.issues.any { "CLOUD" in it })
    }

    @Test
    fun `redundant layered design passes`() {
        val types = listOf(
            "isp1" to TopologyNodeType.CLOUD, "isp2" to TopologyNodeType.CLOUD,
            "r1" to TopologyNodeType.ROUTER, "r2" to TopologyNodeType.ROUTER,
            "fw1" to TopologyNodeType.FIREWALL, "sw1" to TopologyNodeType.SWITCH,
            "srv" to TopologyNodeType.SERVER, "pc" to TopologyNodeType.CLIENT
        )
        val g = TopologyGraph(
            nodes = types.map { (id, t) -> node(id, t) },
            links = listOf(
                link("isp1", "r1"), link("isp2", "r2"), link("r1", "fw1"), link("r2", "fw1"),
                link("fw1", "sw1"), link("sw1", "srv"), link("sw1", "pc"), link("r1", "r2")
            )
        )
        val r = checker.check(g, "Сеть с двумя ISP, firewall и сервером, с резервированием")
        assertTrue(r.issues.toString(), r.ok)
    }

    @Test
    fun `isolated node and disconnected graph are reported`() {
        val g = TopologyGraph(
            nodes = listOf(node("a", TopologyNodeType.ROUTER), node("b", TopologyNodeType.SWITCH), node("c", TopologyNodeType.SERVER), node("d", TopologyNodeType.CLIENT)),
            links = listOf(link("a", "b"), link("b", "c"))
        )
        val r = checker.check(g, "Небольшая сеть")
        assertTrue(r.issues.any { "without any link" in it })
    }

    @Test
    fun `everything sent to the model is in English except the request itself`() {
        val cyrillic = Regex("[А-Яа-яЁё]")
        val codec = ModularTopologyEngine()
        val draw = codec.buildTopologyDrawPromptTemplate("Dual-ISP edge")
        assertTrue(cyrillic.find(draw)?.value.toString(), !cyrillic.containsMatchIn(draw))
        assertTrue(draw.contains("Output language:"))
        listOf(true, false).forEach {
            val p = codec.buildTopologyChallengePromptTemplate("Dual-ISP edge", buildFromScratch = it)
            assertTrue(cyrillic.find(p)?.value.toString(), !cyrillic.containsMatchIn(p))
        }
        val g = TopologyGraph(nodes = listOf(node("a", TopologyNodeType.ROUTER), node("b", TopologyNodeType.ROUTER), node("c", TopologyNodeType.ROUTER)))
        val issues = checker.check(g, "отказоустойчивая сеть с двумя ISP, firewall, коммутатор, сервер, клиент").issues
        assertTrue(issues.size > 5)
        assertTrue(issues.toString(), issues.none { cyrillic.containsMatchIn(it) })
    }
}
