package com.example.model

import androidx.compose.runtime.Immutable

enum class TopologyNodeType(
    val titleRu: String,
    val shortBadge: String
) {
    ROUTER("Маршрутизатор", "RTR"),
    SWITCH("Коммутатор L2", "SW"),
    FIREWALL("Межсетевой экран", "FW"),
    SERVER("Сервер", "SRV"),
    CLIENT("Клиент / Хост", "HOST"),
    CLOUD("Облако / ISP", "WAN")
}

enum class TopologyLinkStatus(val titleRu: String) {
    UP("Активен"),
    DEGRADED("Деградация"),
    DOWN("Обрыв"),
    BLOCKED("Блокирован")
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
    val status: TopologyLinkStatus = TopologyLinkStatus.UP
) {
    val isActive: Boolean
        get() = status == TopologyLinkStatus.UP || status == TopologyLinkStatus.DEGRADED
}

@Immutable
data class TopologyGraph(
    val id: String = "topo_custom",
    val title: String = "Сетевая топология",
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
                    "ALL" -> "все узлы «$base»"
                    "ANY" -> "любой узел «$base»"
                    else -> base
                }
            }
            return nodeLabelsById[id] ?: id
        }

        minNodeCountByType.forEach { (type, minCount) ->
            if (minCount > 0) {
                add("Разместить на схеме: ${type.titleRu} — не менее $minCount шт.")
            }
        }
        if (sourceNodeId != null && targetNodeId != null) {
            add("Обеспечить рабочую связность: ${label(sourceNodeId)} ↔ ${label(targetNodeId)}")
        }
        requiredReachablePairs.forEach { (a, b) ->
            if (a != sourceNodeId || b != targetNodeId) {
                add("Маршрут должен работать: ${label(a)} ↔ ${label(b)}")
            }
        }
        if (minLinkDisjointPaths >= 2 && sourceNodeId != null && targetNodeId != null) {
            add("Отказоустойчивость N+1: минимум 2 независимых пути без общей точки отказа линка")
        }
        if (forbidCycles) {
            add("Отсутствие активных петель коммутации (Loop-Free топология)")
        }
        requiredIntermediateNodeId?.let { hop ->
            add("Обязательный транзит трафика через: ${label(hop)}")
        }
        maxPathCost?.let { budget ->
            add("Бюджет метрики кратчайшего маршрута (Cost): ≤ $budget")
        }
        forbiddenReachablePairs.forEach { (a, b) ->
            add("Строгая сегментация / изоляция: ${label(a)} ✕ ${label(b)}")
        }
        forbiddenActiveLinks.forEach { (a, b) ->
            add("Запрещён прямой активный линк: ${label(a)} — ${label(b)}")
        }
        if (requireAllNodesConnected) {
            add("Все активные узлы схемы включены в единый связный контур")
        }
        requiredActiveLinkCountMin?.let { minL ->
            add("Минимум активных каналов связи: ≥ $minL")
        }
        maxActiveLinks?.let { maxL ->
            add("Лимит активных каналов связи: ≤ $maxL")
        }
        requiredNodeConfigs.forEach { cfg ->
            if (cfg.descriptionRu.isNotBlank()) {
                add("Конфигурация: ${cfg.descriptionRu}")
            } else {
                add("Настройка ${label(cfg.nodeId)}: параметр ${cfg.fieldKey}")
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
