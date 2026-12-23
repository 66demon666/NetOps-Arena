package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.withAutoPorts
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class TopologyMutator {

    fun autoLayout(graph: TopologyGraph): TopologyGraph {
        if (graph.nodes.isEmpty()) return graph
        val needsLayout = graph.nodes.any { it.x !in 0.04f..0.96f || it.y !in 0.04f..0.96f } ||
            hasTooCloseNodes(graph.nodes)
        return if (needsLayout) arrange(graph) else graph
    }

    /** Lays the whole scheme out again, whatever the positions of its nodes are. */
    fun arrange(graph: TopologyGraph): TopologyGraph {
        if (graph.nodes.isEmpty()) return graph
        val n = graph.nodes.size
        val positioned = if (n == 1) {
            listOf(graph.nodes.first().copy(x = 0.5f, y = 0.5f))
        } else {
            val layerOrder = graph.nodes.sortedBy { typeColumnWeight(it.type) }
            val distinctCols = layerOrder.groupBy { typeColumnWeight(it.type) }.toSortedMap()
            if (distinctCols.size >= 3 && n <= 12) {
                val cols = distinctCols.values.toList()
                val result = mutableListOf<TopologyNodeSpec>()
                cols.forEachIndexed { colIdx, colNodes ->
                    val x = 0.14f + (colIdx.toFloat() / (cols.size - 1).coerceAtLeast(1)) * 0.72f
                    colNodes.forEachIndexed { rowIdx, node ->
                        val y = if (colNodes.size == 1) 0.5f
                        else 0.18f + (rowIdx.toFloat() / (colNodes.size - 1)) * 0.64f
                        result.add(node.copy(x = x, y = y))
                    }
                }
                val byId = result.associateBy { it.id }
                graph.nodes.map { byId[it.id] ?: it }
            } else {
                graph.nodes.mapIndexed { idx, node ->
                    val angle = (-PI / 2.0) + (2.0 * PI * idx / n)
                    val rx = 0.34f
                    val ry = 0.32f
                    node.copy(
                        x = (0.5f + rx * cos(angle).toFloat()).coerceIn(0.1f, 0.9f),
                        y = (0.5f + ry * sin(angle).toFloat()).coerceIn(0.12f, 0.88f)
                    )
                }
            }
        }
        return graph.copy(nodes = positioned)
    }

    private fun typeColumnWeight(type: TopologyNodeType): Int = when (type) {
        TopologyNodeType.CLIENT -> 0
        TopologyNodeType.SWITCH -> 1
        TopologyNodeType.FIREWALL -> 2
        TopologyNodeType.ROUTER -> 3
        TopologyNodeType.CLOUD -> 4
        TopologyNodeType.SERVER -> 5
    }

    private fun hasTooCloseNodes(nodes: List<TopologyNodeSpec>): Boolean {
        for (i in nodes.indices) {
            for (j in i + 1 until nodes.size) {
                if (hypot((nodes[i].x - nodes[j].x).toDouble(), (nodes[i].y - nodes[j].y).toDouble()) < 0.06) {
                    return true
                }
            }
        }
        return false
    }

    fun moveNode(graph: TopologyGraph, nodeId: String, nx: Float, ny: Float): TopologyGraph {
        val clampedX = nx.coerceIn(0.05f, 0.95f)
        val clampedY = ny.coerceIn(0.05f, 0.95f)
        return graph.copy(
            nodes = graph.nodes.map { if (it.id == nodeId) it.copy(x = clampedX, y = clampedY) else it }
        )
    }

    fun addNode(
        graph: TopologyGraph,
        label: String,
        type: TopologyNodeType,
        role: String = "",
        x: Float = 0.5f,
        y: Float = 0.5f
    ): TopologyGraph {
        val existingIds = graph.nodes.map { it.id }.toSet()
        var idx = graph.nodes.size + 1
        var candidateId = "${type.shortBadge.lowercase(Locale.US)}_$idx"
        while (candidateId in existingIds) {
            idx++
            candidateId = "${type.shortBadge.lowercase(Locale.US)}_$idx"
        }
        val cleanLabel = label.trim().ifBlank { "${type.shortBadge}-$idx" }
        val spot = TopologyGrid.freeSpot(graph.nodes, x, y)
        val newNode = TopologyNodeSpec(
            id = candidateId,
            label = cleanLabel,
            role = role.ifBlank { type.titleRu },
            type = type,
            x = spot.x,
            y = spot.y,
            status = HopStatus.OK
        )
        return graph.copy(nodes = graph.nodes + newNode)
    }

    fun removeNode(graph: TopologyGraph, nodeId: String): TopologyGraph {
        return graph.copy(
            nodes = graph.nodes.filterNot { it.id == nodeId },
            links = graph.links.filterNot { it.fromId == nodeId || it.toId == nodeId }
        )
    }

    fun addLink(
        graph: TopologyGraph,
        fromId: String,
        toId: String,
        label: String = "10G",
        cost: Int = 10
    ): TopologyGraph {
        if (fromId == toId) return graph
        val hasFrom = graph.nodes.any { it.id == fromId }
        val hasTo = graph.nodes.any { it.id == toId }
        if (!hasFrom || !hasTo) return graph

        val existing = graph.links.firstOrNull {
            (it.fromId == fromId && it.toId == toId) || (it.fromId == toId && it.toId == fromId)
        }
        if (existing != null) {
            return if (!existing.isActive) {
                graph.copy(
                    links = graph.links.map {
                        if (it.id == existing.id) it.copy(status = TopologyLinkStatus.UP) else it
                    }
                )
            } else {
                graph
            }
        }

        val existingIds = graph.links.map { it.id }.toSet()
        var idx = graph.links.size + 1
        var linkId = "lnk_${fromId}_${toId}_$idx"
        while (linkId in existingIds) {
            idx++
            linkId = "lnk_${fromId}_${toId}_$idx"
        }
        val link = TopologyLinkSpec(
            id = linkId,
            fromId = fromId,
            toId = toId,
            label = label.ifBlank { "10G" },
            cost = cost.coerceAtLeast(1),
            status = TopologyLinkStatus.UP
        )
        return graph.copy(links = graph.links + link).withAutoPorts()
    }

    fun removeLink(graph: TopologyGraph, linkId: String): TopologyGraph {
        return graph.copy(links = graph.links.filterNot { it.id == linkId })
    }

    fun toggleLinkStatus(graph: TopologyGraph, linkId: String): TopologyGraph {
        return graph.copy(
            links = graph.links.map { link ->
                if (link.id != linkId) link
                else {
                    val nextStatus = when (link.status) {
                        TopologyLinkStatus.UP -> TopologyLinkStatus.BLOCKED
                        TopologyLinkStatus.DEGRADED -> TopologyLinkStatus.BLOCKED
                        TopologyLinkStatus.BLOCKED, TopologyLinkStatus.DOWN -> TopologyLinkStatus.UP
                    }
                    link.copy(status = nextStatus)
                }
            }
        )
    }

    fun cycleNodeStatus(graph: TopologyGraph, nodeId: String): TopologyGraph {
        return graph.copy(
            nodes = graph.nodes.map { node ->
                if (node.id != nodeId) node
                else {
                    val next = when (node.status) {
                        HopStatus.OK -> HopStatus.SUSPECT
                        HopStatus.SUSPECT -> HopStatus.FAIL
                        HopStatus.FAIL -> HopStatus.OK
                    }
                    node.copy(status = next)
                }
            }
        )
    }

    fun updateNodeConfig(
        graph: TopologyGraph,
        nodeId: String,
        config: TopologyDeviceConfig
    ): TopologyGraph {
        return graph.copy(
            nodes = graph.nodes.map { node ->
                if (node.id == nodeId) {
                    val nextStatus = if (!config.adminUp) {
                        HopStatus.FAIL
                    } else if (node.status == HopStatus.FAIL) {
                        HopStatus.OK
                    } else {
                        node.status
                    }
                    node.copy(config = config, status = nextStatus)
                } else {
                    node
                }
            }
        )
    }
}
