package com.example.engine.topology

import com.example.model.TopologyGraph
import com.example.model.TopologyNodeType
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
        Expectation(TopologyNodeType.FIREWALL, "межсетевой экран (FIREWALL)",
            listOf("firewall", "файрвол", "фаервол", "межсетев", "ngfw", "dmz", "дмз")),
        Expectation(TopologyNodeType.CLOUD, "внешняя сеть / ISP (CLOUD)",
            listOf("isp", "интернет", "internet", "провайдер", "wan", "облак", "cloud")),
        Expectation(TopologyNodeType.SWITCH, "коммутатор (SWITCH)",
            listOf("коммутатор", "switch", "vlan", "leaf", "spine", "campus", "кампус")),
        Expectation(TopologyNodeType.SERVER, "сервер (SERVER)",
            listOf("сервер", "server", "цод", "датацентр", "data center", "datacenter", "kubernetes", "k8s", "database", "база данных")),
        Expectation(TopologyNodeType.CLIENT, "клиент / хост (CLIENT)",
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
            issues += "Слишком мало узлов (${graph.nodes.size}); для такого запроса нужно не меньше $minNodes: " +
                "перечисли каждое устройство и сегмент, упомянутые в запросе, и добавь недостающие уровни (access/distribution/core, edge)."
        }

        val linked = graph.links.flatMap { listOf(it.fromId, it.toId) }.toSet()
        val isolated = graph.nodes.filter { it.id !in linked }
        if (isolated.isNotEmpty()) {
            issues += "Узлы без единой связи: ${isolated.joinToString { it.id }}. Каждый узел должен быть подключён."
        }
        if (graph.nodes.isNotEmpty() && graph.links.isNotEmpty() && !isConnected(graph)) {
            issues += "Граф распадается на несвязанные части: соедини их так, чтобы трафик мог пройти между любыми узлами."
        }
        if (graph.links.size < graph.nodes.size - 1) {
            issues += "Связей (${graph.links.size}) меньше, чем нужно для связного графа из ${graph.nodes.size} узлов."
        }
        if (graph.nodes.size >= 5 && graph.links.size == graph.nodes.size - 1 &&
            redundancyWords.any { it in req }
        ) {
            issues += "В запросе есть требование резервирования, а схема — дерево без второго пути. Добавь резервные узлы и линки (dual-homing, ECMP, второй uplink)."
        }

        for (e in expectations) {
            val mentioned = e.keywords.any { it in req }
            if (mentioned && graph.nodes.none { it.type == e.type }) {
                issues += "В запросе упомянуто «${e.title}», но на схеме нет узла этого типа."
            }
        }

        if (graph.nodes.size >= 3) {
            val deviceTypes = graph.nodes.map { it.type }.toSet()
            if (deviceTypes.size == 1) {
                issues += "Все узлы одного типа (${deviceTypes.first().name}); реальная сеть состоит из разных ролей."
            }
        }

        val labelDupes = graph.nodes.groupBy { it.label.lowercase(Locale.ROOT) }.filter { it.value.size > 1 }.keys
        if (labelDupes.isNotEmpty()) {
            issues += "Повторяющиеся имена узлов: ${labelDupes.joinToString()}. У каждого устройства своё hostname."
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
