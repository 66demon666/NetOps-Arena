package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.core.model.R

enum class TopologyNodeType(
    val titleRu: String,
    val shortBadge: String
) {
    ROUTER(AppText.get(R.string.topology_router), "RTR"),
    SWITCH(AppText.get(R.string.topology_l2_switch), "SW"),
    FIREWALL(AppText.get(R.string.topology_firewall), "FW"),
    SERVER(AppText.get(R.string.topology_server), "SRV"),
    CLIENT(AppText.get(R.string.topology_client_host), "HOST"),
    CLOUD(AppText.get(R.string.topology_cloud_isp), "WAN")
}

enum class TopologyLinkStatus(val titleRu: String) {
    UP(AppText.get(R.string.topology_active)),
    DEGRADED(AppText.get(R.string.topology_degraded)),
    DOWN(AppText.get(R.string.topology_down)),
    BLOCKED(AppText.get(R.string.topology_blocked))
}

@Immutable
data class TopologyDeviceConfig(
    val managementIp: String = "",
    val vlanId: Int? = null,
    val stpPriority: Int? = null,
    val mtu: Int = 1500,
    val ospfArea: Int? = null,
    val bgpAsn: Int? = null,
    val firewallPolicy: String = "",
    val adminUp: Boolean = true,
    val customSettings: Map<String, String> = emptyMap()
) {
    fun firstSummaryBadge(): String? {
        if (!adminUp) return "ADM:DOWN"
        if (managementIp.isNotBlank()) return managementIp
        if (mtu != 1500) return "MTU $mtu"
        vlanId?.let { return "VLAN $it" }
        stpPriority?.let { return "STP $it" }
        ospfArea?.let { return "Area $it" }
        bgpAsn?.let { return "AS$it" }
        if (firewallPolicy.isNotBlank()) return firewallPolicy
        customSettings.entries.firstOrNull()?.let { (k, v) -> return "$k=$v" }
        return null
    }

    fun summaryBadges(): List<String> = buildList {
        if (!adminUp) add("ADM:DOWN")
        if (managementIp.isNotBlank()) add(managementIp)
        if (mtu != 1500) add("MTU $mtu")
        vlanId?.let { add("VLAN $it") }
        stpPriority?.let { add("STP $it") }
        ospfArea?.let { add("Area $it") }
        bgpAsn?.let { add("AS$it") }
        if (firewallPolicy.isNotBlank()) add(firewallPolicy)
        customSettings.entries.take(2).forEach { (k, v) -> add("$k=$v") }
    }
}

@Immutable
data class TopologyNodeSpec(
    val id: String,
    val label: String,
    val role: String = "",
    val type: TopologyNodeType = TopologyNodeType.ROUTER,
    val x: Float = -1f,
    val y: Float = -1f,
    val status: HopStatus = HopStatus.OK,
    val config: TopologyDeviceConfig = TopologyDeviceConfig()
)

@Immutable
data class TopologyLinkSpec(
    val id: String,
    val fromId: String,
    val toId: String,
    val label: String = "10G",
    val cost: Int = 10,
    val status: TopologyLinkStatus = TopologyLinkStatus.UP,
    /** Interface name on the [fromId] side, e.g. "Gi0/1". Blank = not set (see [withAutoPorts]). */
    val fromPort: String = "",
    /** Interface name on the [toId] side. */
    val toPort: String = ""
) {
    val isActive: Boolean
        get() = status == TopologyLinkStatus.UP || status == TopologyLinkStatus.DEGRADED
}

@Immutable
data class TopologyGraph(
    val id: String = "topo_custom",
    val title: String = AppText.get(R.string.topology_network_topology),
    val description: String = "",
    val nodes: List<TopologyNodeSpec> = emptyList(),
    val links: List<TopologyLinkSpec> = emptyList()
)

@Immutable
data class NodeConfigRequirement(
    val nodeId: String,
    val fieldKey: String,
    val expectedValue: String,
    val descriptionRu: String = ""
)

@Immutable
data class TopologyObjective(
    val sourceNodeId: String? = null,
    val targetNodeId: String? = null,
    val requiredReachablePairs: List<Pair<String, String>> = emptyList(),
    val forbiddenReachablePairs: List<Pair<String, String>> = emptyList(),
    val forbidCycles: Boolean = false,
    val minLinkDisjointPaths: Int = 1,
    val requiredIntermediateNodeId: String? = null,
    val maxActiveLinks: Int? = null,
    val requiredActiveLinkCountMin: Int? = null,
    val maxPathCost: Int? = null,
    val minNodeCountByType: Map<TopologyNodeType, Int> = emptyMap(),
    val requireAllNodesConnected: Boolean = false,
    val forbiddenActiveLinks: List<Pair<String, String>> = emptyList(),
    val requiredNodeConfigs: List<NodeConfigRequirement> = emptyList(),
    val allowAddNode: Boolean = false,
    val allowDeleteNode: Boolean = false,
    val allowAddLink: Boolean = true,
    val allowToggleLink: Boolean = true,
    val allowDeleteLink: Boolean = true,
    val allowToggleNodeStatus: Boolean = false,
    val allowEditNodeConfig: Boolean = false,
    val hintRu: String = ""
) {
    fun describeRequirementsRu(nodeLabelsById: Map<String, String> = emptyMap()): List<String> = buildList {
        fun label(id: String): String {
            if (id.startsWith("TYPE:", ignoreCase = true) ||
                id.startsWith("ANY:", ignoreCase = true) ||
                id.startsWith("ALL:", ignoreCase = true)
            ) {
                val prefix = id.substringBefore(':').uppercase()
                val tName = id.substringAfter(':').trim().uppercase()
                val t = TopologyNodeType.entries.firstOrNull { it.name == tName }
                val base = t?.titleRu ?: tName
                return when (prefix) {
                    "ALL" -> AppText.get(R.string.topology_all_nodes, base)
                    "ANY" -> AppText.get(R.string.topology_any_node, base)
                    else -> base
                }
            }
            return nodeLabelsById[id] ?: id
        }

        minNodeCountByType.forEach { (type, minCount) ->
            if (minCount > 0) {
                add(AppText.get(R.string.topology_place_on_the_diagram_at_least, type.titleRu, minCount))
            }
        }
        if (sourceNodeId != null && targetNodeId != null) {
            add(AppText.get(R.string.topology_provide_a_working_connection, label(sourceNodeId), label(targetNodeId)))
        }
        requiredReachablePairs.forEach { (a, b) ->
            if (a != sourceNodeId || b != targetNodeId) {
                add(AppText.get(R.string.topology_the_route_must_work, label(a), label(b)))
            }
        }
        if (minLinkDisjointPaths >= 2 && sourceNodeId != null && targetNodeId != null) {
            add(AppText.get(R.string.topology_n_1_fault_tolerance_at_least_2_independent))
        }
        if (forbidCycles) {
            add(AppText.get(R.string.topology_no_active_switching_loops_loop_free))
        }
        requiredIntermediateNodeId?.let { hop ->
            add(AppText.get(R.string.topology_traffic_must_pass_through, label(hop)))
        }
        maxPathCost?.let { budget ->
            add(AppText.get(R.string.topology_metric_budget_of_the_shortest_path_cost, budget))
        }
        forbiddenReachablePairs.forEach { (a, b) ->
            add(AppText.get(R.string.topology_strict_segmentation_isolation, label(a), label(b)))
        }
        forbiddenActiveLinks.forEach { (a, b) ->
            add(AppText.get(R.string.topology_no_direct_active_link, label(a), label(b)))
        }
        if (requireAllNodesConnected) {
            add(AppText.get(R.string.topology_all_active_nodes_are_connected_into_one))
        }
        requiredActiveLinkCountMin?.let { minL ->
            add(AppText.get(R.string.topology_minimum_active_links, minL))
        }
        maxActiveLinks?.let { maxL ->
            add(AppText.get(R.string.topology_maximum_active_links, maxL))
        }
        requiredNodeConfigs.forEach { cfg ->
            if (cfg.descriptionRu.isNotBlank()) {
                add(AppText.get(R.string.topology_configuration, cfg.descriptionRu))
            } else {
                add(AppText.get(R.string.topology_settings_of_parameter, label(cfg.nodeId), cfg.fieldKey))
            }
        }
    }
}

@Immutable
data class TopologyEvaluation(
    val passed: Boolean,
    val passedChecks: List<String>,
    val failedChecks: List<String>,
    val activePathNodeIds: List<String>,
    val hasLoop: Boolean
)

/** Interface-name prefix that a device of this type typically uses for a link of the given speed label. */
fun TopologyNodeType.portPrefix(speedLabel: String = ""): String {
    val up = speedLabel.uppercase()
    return when (this) {
        TopologyNodeType.SERVER, TopologyNodeType.CLIENT -> "eth"
        TopologyNodeType.CLOUD -> "wan"
        TopologyNodeType.FIREWALL -> "port"
        TopologyNodeType.ROUTER, TopologyNodeType.SWITCH -> when {
            "400G" in up -> "Hu0/"
            "100G" in up -> "Hu0/"
            "40G" in up -> "Fo0/"
            "25G" in up -> "Twe0/"
            "10G" in up -> "Te0/"
            "1G" in up && this == TopologyNodeType.ROUTER -> "Gi0/"
            else -> "Gi0/"
        }
    }
}

/**
 * Returns a graph in which every link has interface names on both ends. Existing (non-blank) names
 * are kept; missing ones get the next free port of that device, numbered from 0 (eth0, Gi0/0, ...).
 */
fun TopologyGraph.withAutoPorts(): TopologyGraph {
    if (links.none { it.fromPort.isBlank() || it.toPort.isBlank() }) return this
    val nodeById = nodes.associateBy { it.id }
    val used = HashMap<String, MutableSet<String>>()
    links.forEach { l ->
        if (l.fromPort.isNotBlank()) used.getOrPut(l.fromId) { mutableSetOf() }.add(l.fromPort)
        if (l.toPort.isNotBlank()) used.getOrPut(l.toId) { mutableSetOf() }.add(l.toPort)
    }
    fun next(nodeId: String, label: String): String {
        val type = nodeById[nodeId]?.type ?: TopologyNodeType.ROUTER
        val prefix = type.portPrefix(label)
        val taken = used.getOrPut(nodeId) { mutableSetOf() }
        var i = 0
        while ("$prefix$i" in taken) i++
        return "$prefix$i".also { taken.add(it) }
    }
    return copy(
        links = links.map { l ->
            if (l.fromPort.isNotBlank() && l.toPort.isNotBlank()) l
            else l.copy(
                fromPort = l.fromPort.ifBlank { next(l.fromId, l.label) },
                toPort = l.toPort.ifBlank { next(l.toId, l.label) }
            )
        }
    )
}
