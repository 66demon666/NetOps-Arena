package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import java.util.Locale
import kotlin.math.exp
import kotlin.random.Random

/**
 * Looks for a diagram that meets an objective, with the moves the player has: set parameters, add nodes, switch links.
 * A found diagram proves that the task can be solved. Nothing found proves nothing: the search is limited.
 */
class TopologySolver(private val engine: TopologyEngineContract = ModularTopologyEngine()) {

    fun solve(start: TopologyGraph, objective: TopologyObjective): TopologyGraph? {
        val base = configured(withNodes(start, objective, extra = 0), objective)
        search(base, objective, Random(SEED))?.let { return it }
        if (!objective.allowAddNode) return null
        // Redundancy often needs one more transit device than the objective counts.
        return search(configured(withNodes(start, objective, extra = 2), objective), objective, Random(SEED))
    }

    /** Failed checks weigh most; the rest leads the search across steps that fix nothing by themselves. */
    private fun badness(g: TopologyGraph, o: TopologyObjective): Double {
        val failed = engine.evaluateObjective(g, o).failedChecks.size
        if (failed == 0) return 0.0
        val active = g.links.filter { it.isActive }
        val limit = o.maxActiveLinks ?: Int.MAX_VALUE
        return failed + 0.2 * (islands(g, active) - 1) + 0.05 * (active.size - limit).coerceAtLeast(0) + 0.01 * active.size
    }

    private fun islands(g: TopologyGraph, active: List<TopologyLinkSpec>): Int {
        val group = g.nodes.associateTo(HashMap()) { it.id to it.id }
        active.forEach { l ->
            val a = group[l.fromId] ?: return@forEach
            val b = group[l.toId] ?: return@forEach
            if (a != b) group.entries.forEach { if (it.value == b) it.setValue(a) }
        }
        return group.values.toSet().size
    }

    private fun search(base: TopologyGraph, o: TopologyObjective, random: Random): TopologyGraph? {
        val ids = base.nodes.map { it.id }
        val forbidden = o.forbiddenActiveLinks.map { (a, b) -> setOf(a, b) }.toSet()
        val pairs = ids.indices.flatMap { i -> (i + 1 until ids.size).map { ids[i] to ids[it] } }.filter { (a, b) -> setOf(a, b) !in forbidden }
        if (pairs.isEmpty()) return base.takeIf { engine.evaluateObjective(it, o).passed }
        val clean = base.copy(links = base.links.map { if (setOf(it.fromId, it.toId) in forbidden) it.copy(status = TopologyLinkStatus.DOWN) else it })
        repeat(STARTS) { round ->
            var now = if (round == 0) clean else clean.copy(links = clean.links.map { it.copy(status = TopologyLinkStatus.DOWN) })
            var bad = badness(now, o)
            for (step in 0 until STEPS) {
                if (bad == 0.0) return now
                val heat = 0.6 * (1 - step.toDouble() / STEPS) + 0.02
                var next = toggled(now, pairs[random.nextInt(pairs.size)])
                // Moving a link is one step, otherwise a limit on links would stop the search.
                if (random.nextInt(3) == 0) next = toggled(next, pairs[random.nextInt(pairs.size)])
                val nextBad = badness(next, o)
                if (nextBad <= bad || random.nextDouble() < exp((bad - nextBad) / heat)) { now = next; bad = nextBad }
            }
        }
        return null
    }

    private fun toggled(g: TopologyGraph, pair: Pair<String, String>): TopologyGraph {
        val (a, b) = pair
        fun joins(l: TopologyLinkSpec) = (l.fromId == a && l.toId == b) || (l.fromId == b && l.toId == a)
        val old = g.links.filter(::joins)
        if (old.isEmpty()) return g.copy(links = g.links + TopologyLinkSpec("solve_${a}_$b", a, b))
        val status = if (old.any { it.isActive }) TopologyLinkStatus.DOWN else TopologyLinkStatus.UP
        return g.copy(links = g.links.map { if (joins(it)) it.copy(status = status) else it })
    }

    private fun withNodes(g: TopologyGraph, o: TopologyObjective, extra: Int): TopologyGraph {
        if (!o.allowAddNode) return g
        val needed = HashMap<TopologyNodeType, Int>()
        o.minNodeCountByType.forEach { (type, count) -> needed[type] = count }
        (listOfNotNull(o.requiredIntermediateNodeId) + o.requiredNodeConfigs.map { it.nodeId }).filter { ':' in it }
            .mapNotNull { typeOf(it) }.forEach { needed[it] = maxOf(needed[it] ?: 0, 1) }
        val missing = needed.flatMap { (type, count) -> List((count - g.nodes.count { it.type == type && it.config.adminUp }).coerceAtLeast(0)) { type } }.toMutableList()
        if (extra > 0) {
            val transit = o.requiredIntermediateNodeId?.takeIf { ':' in it }?.let(::typeOf)
            missing += List(extra) { TopologyNodeType.ROUTER } + listOfNotNull(transit)
        }
        return g.copy(nodes = g.nodes + missing.mapIndexed { i, type -> TopologyNodeSpec("solve_node_$i", "N$i", type = type, x = 0.5f, y = 0.5f) })
    }

    private fun typeOf(selector: String): TopologyNodeType? =
        selector.substringAfter(':').trim().uppercase(Locale.US).let { name -> TopologyNodeType.entries.firstOrNull { it.name == name } }

    private fun configured(g: TopologyGraph, o: TopologyObjective): TopologyGraph {
        if (!o.allowEditNodeConfig) return g
        return o.requiredNodeConfigs.fold(g) { graph, req ->
            val value = req.expectedValue.trim().removePrefix(">=").removePrefix("<=").trim()
            val type = if (':' in req.nodeId) typeOf(req.nodeId) else null
            graph.copy(nodes = graph.nodes.map { n ->
                val isMeant = if (type != null) n.type == type else n.id == req.nodeId.trim()
                if (isMeant) n.copy(config = with(n.config, req.fieldKey, value)) else n
            })
        }
    }

    /** The names are those the check reads. */
    private fun with(c: TopologyDeviceConfig, key: String, value: String): TopologyDeviceConfig = when (key.trim().lowercase(Locale.US)) {
        "managementip", "mgmt_ip", "ip" -> c.copy(managementIp = value)
        "vlan", "vlanid", "vlan_id" -> c.copy(vlanId = value.toIntOrNull())
        "stppriority", "stp_priority", "priority" -> c.copy(stpPriority = value.toIntOrNull())
        "mtu" -> c.copy(mtu = value.toIntOrNull() ?: c.mtu)
        "ospfarea", "ospf_area", "area" -> c.copy(ospfArea = value.toIntOrNull())
        "bgpasn", "bgp_asn", "asn" -> c.copy(bgpAsn = value.toIntOrNull())
        "firewallpolicy", "firewall_policy", "policy" -> c.copy(firewallPolicy = value)
        "adminup", "admin_up", "admin" -> c.copy(adminUp = value.toBoolean())
        else -> c.copy(customSettings = c.customSettings + (key.trim() to value))
    }

    private companion object {
        const val SEED = 7
        const val STARTS = 4
        const val STEPS = 2500
    }
}
