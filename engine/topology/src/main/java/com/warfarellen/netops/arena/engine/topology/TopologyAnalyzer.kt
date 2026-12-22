package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.NodeConfigRequirement
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyEvaluation
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import java.util.Locale

class TopologyAnalyzer {

    private fun isNodeOperational(node: TopologyNodeSpec?): Boolean {
        return node != null && node.status != HopStatus.FAIL && node.config.adminUp
    }

    fun shortestPathWithCost(
        graph: TopologyGraph,
        sourceId: String,
        targetId: String
    ): Pair<List<String>, Int>? {
        val nodeById = graph.nodes.associateBy { it.id }
        val src = nodeById[sourceId]
        val dst = nodeById[targetId]
        if (!isNodeOperational(src) || !isNodeOperational(dst)) return null
        if (sourceId == targetId) return listOf(sourceId) to 0

        val adj = buildAdjacency(graph, nodeById)
        val dist = mutableMapOf(sourceId to 0)
        val prev = mutableMapOf<String, String>()
        val unvisited = nodeById.keys.toMutableSet()

        while (unvisited.isNotEmpty()) {
            val current = unvisited.minByOrNull { dist[it] ?: Int.MAX_VALUE } ?: break
            val curDist = dist[current] ?: Int.MAX_VALUE
            if (curDist == Int.MAX_VALUE) break
            unvisited.remove(current)
            if (current == targetId) break

            for ((neighbor, weight) in adj[current].orEmpty()) {
                if (neighbor !in unvisited) continue
                val alt = curDist + weight
                if (alt < (dist[neighbor] ?: Int.MAX_VALUE)) {
                    dist[neighbor] = alt
                    prev[neighbor] = current
                }
            }
        }

        if (targetId !in prev) return null
        val path = mutableListOf<String>()
        var step: String? = targetId
        while (step != null) {
            path.add(step)
            step = prev[step]
        }
        val finalCost = dist[targetId] ?: return null
        return path.reversed() to finalCost
    }

    fun shortestPath(graph: TopologyGraph, sourceId: String, targetId: String): List<String> {
        return shortestPathWithCost(graph, sourceId, targetId)?.first.orEmpty()
    }

    fun isReachable(graph: TopologyGraph, sourceId: String, targetId: String): Boolean {
        return shortestPathWithCost(graph, sourceId, targetId) != null
    }

    fun hasCycle(graph: TopologyGraph): Boolean {
        val nodeById = graph.nodes.associateBy { it.id }
        val activeLinks = graph.links.filter { link ->
            link.isActive &&
                isNodeOperational(nodeById[link.fromId]) &&
                isNodeOperational(nodeById[link.toId])
        }

        val pairSet = mutableSetOf<Pair<String, String>>()
        for (link in activeLinks) {
            val normalized = if (link.fromId <= link.toId) link.fromId to link.toId else link.toId to link.fromId
            if (!pairSet.add(normalized)) return true
        }

        val parent = mutableMapOf<String, String>()
        fun find(x: String): String {
            var cur = parent[x] ?: x
            if (cur != x) {
                cur = find(cur)
                parent[x] = cur
            }
            return cur
        }

        for (link in activeLinks) {
            val ra = find(link.fromId)
            val rb = find(link.toId)
            if (ra == rb) return true
            parent[ra] = rb
        }
        return false
    }

    fun hasSingleLinkRedundancy(graph: TopologyGraph, sourceId: String, targetId: String): Boolean {
        val path = shortestPathWithCost(graph, sourceId, targetId)?.first ?: return false
        val hops = path.zipWithNext { a, b -> setOf(a, b) }.toSet()
        // Only a link of the current path can break the connection. Links are cut by position, one at a time:
        // AI-made and imported diagrams may repeat link ids.
        if (hops.isEmpty()) return false
        return graph.links.indices
            .filter { graph.links[it].isActive && setOf(graph.links[it].fromId, graph.links[it].toId) in hops }
            .all { cut -> isReachable(graph.copy(links = graph.links.filterIndexed { i, _ -> i != cut }), sourceId, targetId) }
    }

    fun mustPassThrough(
        graph: TopologyGraph,
        sourceId: String,
        targetId: String,
        requiredNodeId: String
    ): Boolean {
        if (!isReachable(graph, sourceId, targetId)) return false
        if (requiredNodeId.startsWith("TYPE:", ignoreCase = true)) {
            val typeName = requiredNodeId.substringAfter(':').trim().uppercase(Locale.US)
            val targetType = TopologyNodeType.entries.firstOrNull { it.name == typeName } ?: return false
            val matchingOperationalIds = graph.nodes
                .filter { it.type == targetType && isNodeOperational(it) && it.id != sourceId && it.id != targetId }
                .map { it.id }
                .toSet()
            if (matchingOperationalIds.isEmpty()) return false
            val withoutTypeNodes = graph.copy(
                nodes = graph.nodes.filterNot { it.id in matchingOperationalIds },
                links = graph.links.filterNot { it.fromId in matchingOperationalIds || it.toId in matchingOperationalIds }
            )
            return !isReachable(withoutTypeNodes, sourceId, targetId)
        }
        val withoutChokepoint = graph.copy(
            nodes = graph.nodes.filterNot { it.id == requiredNodeId },
            links = graph.links.filterNot { it.fromId == requiredNodeId || it.toId == requiredNodeId }
        )
        return !isReachable(withoutChokepoint, sourceId, targetId)
    }

    private fun areAllOperationalNodesConnected(
        graph: TopologyGraph,
        operationalNodes: List<TopologyNodeSpec>
    ): Boolean {
        if (operationalNodes.size <= 1) return true
        val nodeById = operationalNodes.associateBy { it.id }
        val adj = buildAdjacency(graph, nodeById)
        val visited = mutableSetOf<String>()
        val queue = ArrayDeque<String>()
        val firstId = operationalNodes.first().id
        visited.add(firstId)
        queue.add(firstId)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            for ((next, _) in adj[cur].orEmpty()) {
                if (visited.add(next)) {
                    queue.add(next)
                }
            }
        }
        return visited.size == operationalNodes.size
    }

    fun evaluateObjective(
        graph: TopologyGraph,
        objective: TopologyObjective
    ): TopologyEvaluation {
        val passed = mutableListOf<String>()
        val failed = mutableListOf<String>()
        val nodeById = graph.nodes.associateBy { it.id }
        fun nameOf(id: String): String {
            if (id.startsWith("TYPE:", ignoreCase = true)) {
                val typeName = id.substringAfter(':').trim().uppercase(Locale.US)
                return TopologyNodeType.entries.firstOrNull { it.name == typeName }?.titleRu ?: typeName
            }
            return nodeById[id]?.label ?: id
        }

        val operationalNodes = graph.nodes.filter { isNodeOperational(it) }

        objective.minNodeCountByType.forEach { (type, minCount) ->
            if (minCount > 0) {
                val actual = operationalNodes.count { it.type == type }
                if (actual >= minCount) {
                    passed.add("Состав узлов «${type.titleRu}»: $actual/$minCount")
                } else {
                    failed.add("Недостаточно активных узлов «${type.titleRu}»: сейчас $actual, требуется ≥ $minCount")
                }
            }
        }

        if (objective.requireAllNodesConnected) {
            if (areAllOperationalNodesConnected(graph, operationalNodes)) {
                passed.add("Все активные узлы объединены в единый связный контур (${operationalNodes.size})")
            } else {
                failed.add("Есть изолированные сегменты: не все активные узлы соединены в общую сеть")
            }
        }

        val cycleFound = hasCycle(graph)
        if (objective.forbidCycles) {
            if (cycleFound) {
                failed.add("Обнаружена замкнутая петля (цикл) в активных линках")
            } else {
                passed.add("Топология свободна от петель (Loop-Free)")
            }
        }

        val src = objective.sourceNodeId
        val dst = objective.targetNodeId

        val pairsToCheck = buildList {
            if (src != null && dst != null) {
                add(src to dst)
            }
            addAll(objective.requiredReachablePairs)
        }.distinct()

        var primaryPathResult: Pair<List<String>, Int>? = null

        for ((fromId, toId) in pairsToCheck) {
            val pathWithCost = shortestPathWithCost(graph, fromId, toId)
            if (fromId == src && toId == dst) {
                primaryPathResult = pathWithCost
            }
            if (pathWithCost != null && pathWithCost.first.isNotEmpty()) {
                val pathStr = pathWithCost.first.joinToString(" -> ") { nameOf(it) }
                passed.add("Связность ${nameOf(fromId)} ↔ ${nameOf(toId)} есть ($pathStr, cost=${pathWithCost.second})")
            } else {
                failed.add("Нет рабочего маршрута ${nameOf(fromId)} → ${nameOf(toId)}")
            }
        }

        val maxCostBudget = objective.maxPathCost
        if (maxCostBudget != null && src != null && dst != null) {
            val res = primaryPathResult ?: shortestPathWithCost(graph, src, dst)
            if (res == null) {
                failed.add("Бюджет метрики Cost ≤ $maxCostBudget не выполнен: маршрут отсутствует")
            } else if (res.second <= maxCostBudget) {
                passed.add("Метрика маршрута в бюджете (Cost ${res.second} ≤ $maxCostBudget)")
            } else {
                failed.add("Превышен бюджет метрики маршрута: Cost ${res.second} (лимит ≤ $maxCostBudget)")
            }
        }

        for ((fromId, toId) in objective.forbiddenReachablePairs) {
            if (isReachable(graph, fromId, toId)) {
                failed.add("Нарушена изоляция: ${nameOf(fromId)} всё ещё достигает ${nameOf(toId)}")
            } else {
                passed.add("Изоляция подтверждена: ${nameOf(fromId)} ✕ ${nameOf(toId)}")
            }
        }

        if (objective.minLinkDisjointPaths >= 2 && src != null && dst != null) {
            if (hasSingleLinkRedundancy(graph, src, dst)) {
                passed.add("Резервирование N+1: путь выдерживает обрыв любого одного линка")
            } else {
                failed.add("Нет резервирования N+1: при обрыве одного из линков связь ${nameOf(src)} → ${nameOf(dst)} рвётся")
            }
        }

        val requiredHop = objective.requiredIntermediateNodeId
        if (requiredHop != null && src != null && dst != null) {
            if (mustPassThrough(graph, src, dst, requiredHop)) {
                passed.add("Весь трафик контролируется через ${nameOf(requiredHop)}")
            } else {
                failed.add("Трафик обходит ${nameOf(requiredHop)} или отсутствует сквозная связь")
            }
        }

        val activeCount = graph.links.count { it.isActive }
        objective.maxActiveLinks?.let { maxAllowed ->
            if (activeCount <= maxAllowed) {
                passed.add("Лимит активных линков соблюдён ($activeCount/$maxAllowed)")
            } else {
                failed.add("Превышен лимит активных линков: $activeCount при максимуме $maxAllowed")
            }
        }

        objective.requiredActiveLinkCountMin?.let { minReq ->
            if (activeCount >= minReq) {
                passed.add("Достаточно активных соединений ($activeCount ≥ $minReq)")
            } else {
                failed.add("Недостаточно активных линков: $activeCount (нужно ≥ $minReq)")
            }
        }

        for ((a, b) in objective.forbiddenActiveLinks) {
            val activeForbidden = graph.links.any { link ->
                link.isActive && ((link.fromId == a && link.toId == b) || (link.fromId == b && link.toId == a))
            }
            if (activeForbidden) {
                failed.add("Линк ${nameOf(a)} — ${nameOf(b)} должен быть отключён или заблокирован")
            } else {
                passed.add("Прямой запрещённый линк ${nameOf(a)} — ${nameOf(b)} нейтрализован")
            }
        }

        for (req in objective.requiredNodeConfigs) {
            val selector = req.nodeId.trim()
            if (selector.startsWith("ANY:", ignoreCase = true) || selector.startsWith("ALL:", ignoreCase = true)) {
                val requireAll = selector.startsWith("ALL:", ignoreCase = true)
                val typeName = selector.substringAfter(':').trim().uppercase(Locale.US)
                val targetType = TopologyNodeType.entries.firstOrNull { it.name == typeName }
                val candidates = if (targetType != null) {
                    operationalNodes.filter { it.type == targetType }
                } else {
                    emptyList()
                }
                val label = req.descriptionRu.ifBlank {
                    "$selector: ${req.fieldKey} = ${req.expectedValue}"
                }
                if (candidates.isEmpty()) {
                    failed.add("Нет активных узлов для проверки параметра: $label")
                    continue
                }
                val matched = if (requireAll) {
                    candidates.all { matchesNodeConfigRequirement(it.config, req) }
                } else {
                    candidates.any { matchesNodeConfigRequirement(it.config, req) }
                }
                if (matched) {
                    passed.add("Конфиг ОК: $label")
                } else {
                    failed.add("Не выполнено требование конфигурации: $label")
                }
                continue
            }

            val node = nodeById[selector]
            if (node == null) {
                failed.add("Узел $selector не найден в топологии")
                continue
            }
            val matched = matchesNodeConfigRequirement(node.config, req)
            val label = req.descriptionRu.ifBlank {
                "${node.label}: ${req.fieldKey} = ${req.expectedValue}"
            }
            if (matched) {
                passed.add("Конфиг ОК: $label")
            } else {
                val actual = readNodeConfigValue(node.config, req.fieldKey).ifBlank { "не задано" }
                failed.add("Параметр узла ${node.label}: $label (сейчас: $actual)")
            }
        }

        val mainPath = if (src != null && dst != null) {
            (primaryPathResult ?: shortestPathWithCost(graph, src, dst))?.first.orEmpty()
        } else {
            emptyList()
        }

        // An objective without a single checkable requirement can not be "solved".
        if (passed.isEmpty() && failed.isEmpty()) {
            failed.add("В задаче нет проверяемых требований — решение не может быть засчитано")
        }

        return TopologyEvaluation(
            passed = failed.isEmpty(),
            passedChecks = passed,
            failedChecks = failed,
            activePathNodeIds = mainPath,
            hasLoop = cycleFound
        )
    }

    private fun readNodeConfigValue(config: TopologyDeviceConfig, fieldKey: String): String {
        return when (fieldKey.trim().lowercase(Locale.US)) {
            "managementip", "mgmt_ip", "ip" -> config.managementIp
            "vlan", "vlanid", "vlan_id" -> config.vlanId?.toString() ?: ""
            "stppriority", "stp_priority", "priority" -> config.stpPriority?.toString() ?: ""
            "mtu" -> config.mtu.toString()
            "ospfarea", "ospf_area", "area" -> config.ospfArea?.toString() ?: ""
            "bgpasn", "bgp_asn", "asn" -> config.bgpAsn?.toString() ?: ""
            "firewallpolicy", "firewall_policy", "policy" -> config.firewallPolicy
            "adminup", "admin_up", "admin" -> config.adminUp.toString()
            else -> config.customSettings.entries.firstOrNull {
                it.key.equals(fieldKey.trim(), ignoreCase = true)
            }?.value ?: ""
        }
    }

    private fun matchesNodeConfigRequirement(
        config: TopologyDeviceConfig,
        req: NodeConfigRequirement
    ): Boolean {
        val rawExpected = req.expectedValue.trim()
        val actual = readNodeConfigValue(config, req.fieldKey).trim()
        if (rawExpected.startsWith(">=")) {
            val minVal = rawExpected.removePrefix(">=").trim().toIntOrNull() ?: return false
            val actualInt = actual.toIntOrNull() ?: return false
            return actualInt >= minVal
        }
        if (rawExpected.startsWith("<=")) {
            val maxVal = rawExpected.removePrefix("<=").trim().toIntOrNull() ?: return false
            val actualInt = actual.toIntOrNull() ?: return false
            return actualInt <= maxVal
        }
        return actual.equals(rawExpected, ignoreCase = true)
    }

    private fun buildAdjacency(
        graph: TopologyGraph,
        nodeById: Map<String, TopologyNodeSpec>
    ): Map<String, List<Pair<String, Int>>> {
        val map = mutableMapOf<String, MutableList<Pair<String, Int>>>()
        graph.links.forEach { link ->
            if (!link.isActive) return@forEach
            val a = nodeById[link.fromId] ?: return@forEach
            val b = nodeById[link.toId] ?: return@forEach
            if (!isNodeOperational(a) || !isNodeOperational(b)) return@forEach
            val penalty = if (link.status == TopologyLinkStatus.DEGRADED) 100 else 0
            val w = link.cost.coerceAtLeast(1) + penalty
            map.getOrPut(a.id) { mutableListOf() }.add(b.id to w)
            map.getOrPut(b.id) { mutableListOf() }.add(a.id to w)
        }
        return map
    }
}
