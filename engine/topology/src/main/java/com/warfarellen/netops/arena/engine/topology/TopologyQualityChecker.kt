package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyNodeType
import java.util.Locale

/**
 * Heuristic sanity check of an AI-drawn topology against the request it was drawn for.
 * It finds the typical failure of small models: a 3-node chain that ignores most of the brief.
 * Pure Kotlin so it can be unit-tested on the JVM.
 */
class TopologyQualityChecker {

    data class Report(val issues: List<String>) {
        val ok: Boolean get() = issues.isEmpty()
    }

    private data class Expectation(
        val type: TopologyNodeType,
        val title: String,
        val keywords: List<String>
    )

    private val expectations = listOf(
        Expectation(TopologyNodeType.FIREWALL, "firewall (FIREWALL)",
            listOf("firewall", "файрвол", "фаервол", "межсетев", "ngfw", "dmz", "дмз")),
        Expectation(TopologyNodeType.CLOUD, "external network / ISP (CLOUD)",
            listOf("isp", "интернет", "internet", "провайдер", "wan", "облак", "cloud")),
        Expectation(TopologyNodeType.SWITCH, "switch (SWITCH)",
            listOf("коммутатор", "switch", "vlan", "leaf", "spine", "campus", "кампус")),
        Expectation(TopologyNodeType.SERVER, "server (SERVER)",
            listOf("сервер", "server", "цод", "датацентр", "data center", "datacenter", "kubernetes", "k8s", "database", "база данных")),
        Expectation(TopologyNodeType.CLIENT, "client / host (CLIENT)",
            listOf("клиент", "client", "пользовател", "офис", "office", "филиал", "branch"))
    )

    private val redundancyWords = listOf(
        "резерв", "redundan", "отказоустойчив", "failover", "fail-over", "ha ", "dual", "два ", "две ",
        "двумя", "multi-homed", "multihomed", "ecmp", "clos", "n+1", "backup", "бэкап", "дублир"
    )

    fun check(graph: TopologyGraph, request: String): Report {
        val req = " " + request.lowercase(Locale.ROOT) + " "
        val issues = mutableListOf<String>()

        val minNodes = when {
            req.length > 140 -> 8
            req.length > 60 -> 6
            else -> 4
        }
        if (graph.nodes.size < minNodes) {
            issues += "Too few nodes (${graph.nodes.size}); this request needs at least $minNodes: " +
                "include every device and segment mentioned in the request and add the missing layers (access/distribution/core, edge)."
        }

        val linked = graph.links.flatMap { listOf(it.fromId, it.toId) }.toSet()
        val isolated = graph.nodes.filter { it.id !in linked }
        if (isolated.isNotEmpty()) {
            issues += "Nodes without any link: ${isolated.joinToString { it.id }}. Every node must be connected."
        }
        if (graph.nodes.isNotEmpty() && graph.links.isNotEmpty() && !isConnected(graph)) {
            issues += "The graph falls apart into disconnected parts: join them so that traffic can pass between any two nodes."
        }
        if (graph.links.size < graph.nodes.size - 1) {
            issues += "Fewer links (${graph.links.size}) than a connected graph of ${graph.nodes.size} nodes needs."
        }
        if (graph.nodes.size >= 5 && graph.links.size == graph.nodes.size - 1 &&
            redundancyWords.any { it in req }
        ) {
            issues += "The request asks for redundancy, but the diagram is a tree with no second path. Add redundant nodes and links (dual-homing, ECMP, a second uplink)."
        }

        for (e in expectations) {
            val mentioned = e.keywords.any { it in req }
            if (mentioned && graph.nodes.none { it.type == e.type }) {
                issues += "The request mentions a ${e.title}, but the diagram has no node of this type."
            }
        }

        if (graph.nodes.size >= 3) {
            val deviceTypes = graph.nodes.map { it.type }.toSet()
            if (deviceTypes.size == 1) {
                issues += "All nodes have the same type (${deviceTypes.first().name}); a real network has different roles."
            }
        }

        val labelDupes = graph.nodes.groupBy { it.label.lowercase(Locale.ROOT) }.filter { it.value.size > 1 }.keys
        if (labelDupes.isNotEmpty()) {
            issues += "Duplicate node names: ${labelDupes.joinToString()}. Every device needs its own hostname."
        }

        return Report(issues)
    }

    private fun isConnected(graph: TopologyGraph): Boolean {
        val adj = HashMap<String, MutableList<String>>()
        graph.links.forEach { l ->
            adj.getOrPut(l.fromId) { mutableListOf() }.add(l.toId)
            adj.getOrPut(l.toId) { mutableListOf() }.add(l.fromId)
        }
        val start = graph.nodes.first().id
        val seen = mutableSetOf(start)
        val stack = ArrayDeque(listOf(start))
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            adj[cur].orEmpty().forEach { if (seen.add(it)) stack.add(it) }
        }
        return graph.nodes.all { it.id in seen }
    }
}
