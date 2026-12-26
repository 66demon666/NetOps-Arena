package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.NodeConfigRequirement
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import com.warfarellen.netops.arena.model.withAutoPorts
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class TopologyJsonCodec(
    private val mutator: TopologyMutator = TopologyMutator()
) {

    fun exportJson(graph: TopologyGraph): String {
        val nodesArr = JSONArray()
        graph.nodes.forEach { n ->
            val cfgObj = JSONObject()
                .put("managementIp", n.config.managementIp)
                .put("mtu", n.config.mtu)
                .put("adminUp", n.config.adminUp)
            n.config.vlanId?.let { cfgObj.put("vlanId", it) }
            n.config.stpPriority?.let { cfgObj.put("stpPriority", it) }
            n.config.ospfArea?.let { cfgObj.put("ospfArea", it) }
            n.config.bgpAsn?.let { cfgObj.put("bgpAsn", it) }
            if (n.config.firewallPolicy.isNotBlank()) {
                cfgObj.put("firewallPolicy", n.config.firewallPolicy)
            }
            if (n.config.customSettings.isNotEmpty()) {
                val customObj = JSONObject()
                n.config.customSettings.forEach { (k, v) -> customObj.put(k, v) }
                cfgObj.put("customSettings", customObj)
            }

            nodesArr.put(
                JSONObject()
                    .put("id", n.id)
                    .put("label", n.label)
                    .put("role", n.role)
                    .put("type", n.type.name)
                    .put("x", String.format(Locale.US, "%.3f", n.x).toDouble())
                    .put("y", String.format(Locale.US, "%.3f", n.y).toDouble())
                    .put("status", n.status.name)
                    .put("config", cfgObj)
            )
        }
        val linksArr = JSONArray()
        graph.links.forEach { l ->
            linksArr.put(
                JSONObject()
                    .put("id", l.id)
                    .put("from", l.fromId)
                    .put("to", l.toId)
                    .put("label", l.label)
                    .put("cost", l.cost)
                    .put("status", l.status.name)
                    .put("fromPort", l.fromPort)
                    .put("toPort", l.toPort)
            )
        }
        return JSONObject()
            .put("id", graph.id)
            .put("title", graph.title)
            .put("description", graph.description)
            .put("nodes", nodesArr)
            .put("links", linksArr)
            .toString(2)
    }

    fun exportObjectiveObject(objective: TopologyObjective): JSONObject {
        fun pairsToJson(pairs: List<Pair<String, String>>): JSONArray {
            val arr = JSONArray()
            pairs.forEach { (a, b) -> arr.put(JSONArray().put(a).put(b)) }
            return arr
        }
        val reqConfigsArr = JSONArray()
        objective.requiredNodeConfigs.forEach { cfg ->
            reqConfigsArr.put(
                JSONObject()
                    .put("nodeId", cfg.nodeId)
                    .put("fieldKey", cfg.fieldKey)
                    .put("expectedValue", cfg.expectedValue)
                    .put("descriptionRu", cfg.descriptionRu)
            )
        }
        val minByTypeObj = JSONObject()
        objective.minNodeCountByType.forEach { (type, count) ->
            if (count > 0) minByTypeObj.put(type.name, count)
        }
        return JSONObject().apply {
            objective.sourceNodeId?.let { put("sourceNodeId", it) }
            objective.targetNodeId?.let { put("targetNodeId", it) }
            if (objective.requiredReachablePairs.isNotEmpty()) {
                put("requiredReachablePairs", pairsToJson(objective.requiredReachablePairs))
            }
            if (objective.forbiddenReachablePairs.isNotEmpty()) {
                put("forbiddenReachablePairs", pairsToJson(objective.forbiddenReachablePairs))
            }
            if (objective.forbiddenActiveLinks.isNotEmpty()) {
                put("forbiddenActiveLinks", pairsToJson(objective.forbiddenActiveLinks))
            }
            if (reqConfigsArr.length() > 0) {
                put("requiredNodeConfigs", reqConfigsArr)
            }
            if (minByTypeObj.length() > 0) {
                put("minNodeCountByType", minByTypeObj)
            }
            put("forbidCycles", objective.forbidCycles)
            put("requireAllNodesConnected", objective.requireAllNodesConnected)
            put("minLinkDisjointPaths", objective.minLinkDisjointPaths)
            objective.requiredIntermediateNodeId?.let { put("requiredIntermediateNodeId", it) }
            objective.maxActiveLinks?.let { put("maxActiveLinks", it) }
            objective.requiredActiveLinkCountMin?.let { put("requiredActiveLinkCountMin", it) }
            objective.maxPathCost?.let { put("maxPathCost", it) }
            put("allowAddNode", objective.allowAddNode)
            put("allowDeleteNode", objective.allowDeleteNode)
            put("allowAddLink", objective.allowAddLink)
            put("allowToggleLink", objective.allowToggleLink)
            put("allowDeleteLink", objective.allowDeleteLink)
            put("allowToggleNodeStatus", objective.allowToggleNodeStatus)
            put("allowEditNodeConfig", objective.allowEditNodeConfig)
            put("hintRu", objective.hintRu)
        }
    }

    fun fromJson(rawText: String, fallbackTitle: String = AppText.get(R.string.topology_file_topology)): Result<TopologyGraph> {
        return try {
            val cleaned = extractJsonObject(rawText)
            val root = JSONObject(cleaned)
            val graphObj = root.optJSONObject("topologyGraph") ?: root
            val parsed = parseGraphObject(graphObj, fallbackTitle)
            if (parsed.nodes.isEmpty()) {
                Result.failure(IllegalArgumentException(AppText.get(R.string.topology_file_no_nodes_found_in_the_json_the_nodes_array)))
            } else {
                Result.success(mutator.autoLayout(parsed))
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException(AppText.get(R.string.topology_file_could_not_parse_the_topology_json, e.message)))
        }
    }

    fun fromPlacedJson(rawText: String): TopologyGraph? =
        runCatching { parseGraphObject(JSONObject(rawText)) }.getOrNull()
            ?.takeIf { g -> g.nodes.isNotEmpty() && g.nodes.all { it.x in 0f..1f && it.y in 0f..1f } }

    fun parseGraphObject(obj: JSONObject, fallbackTitle: String = AppText.get(R.string.topology_file_topology)): TopologyGraph {
        val nodesArr = obj.optJSONArray("nodes") ?: JSONArray()
        val parsedNodes = buildList {
            for (i in 0 until nodesArr.length()) {
                val n = nodesArr.optJSONObject(i) ?: continue
                val id = n.optString("id").trim().ifBlank { "n_${i + 1}" }
                val label = n.optString("label").trim().ifBlank { id }
                val role = n.optString("role").trim()
                val type = parseNodeType(n.optString("type", role))
                val x = if (n.has("x")) n.optDouble("x", -1.0).toFloat() else -1f
                val y = if (n.has("y")) n.optDouble("y", -1.0).toFloat() else -1f
                val status = when (n.optString("status", "OK").uppercase(Locale.US)) {
                    "FAIL", "DOWN", "ERROR" -> HopStatus.FAIL
                    "SUSPECT", "WARN", "DEGRADED" -> HopStatus.SUSPECT
                    else -> HopStatus.OK
                }
                val config = parseDeviceConfig(n.optJSONObject("config"))
                add(
                    TopologyNodeSpec(
                        id = id,
                        label = label,
                        role = role,
                        type = type,
                        x = x,
                        y = y,
                        status = status,
                        config = config
                    )
                )
            }
        }

        val validIds = parsedNodes.map { it.id }.toSet()
        val linksArr = obj.optJSONArray("links") ?: obj.optJSONArray("edges") ?: JSONArray()
        val parsedLinks = buildList {
            for (i in 0 until linksArr.length()) {
                val l = linksArr.optJSONObject(i) ?: continue
                // Models mix these names freely (the objective next to the graph uses sourceNodeId/targetNodeId).
                fun endpoint(vararg keys: String) = keys.firstNotNullOfOrNull { k -> l.optString(k).trim().ifBlank { null } }.orEmpty()
                val fromId = endpoint("from", "fromId", "source", "fromNodeId", "sourceNodeId", "sourceId", "fromNode")
                val toId = endpoint("to", "toId", "target", "toNodeId", "targetNodeId", "targetId", "toNode")
                if (fromId !in validIds || toId !in validIds || fromId == toId) continue
                val status = when (l.optString("status", "UP").uppercase(Locale.US)) {
                    "DOWN", "BROKEN", "CUT" -> TopologyLinkStatus.DOWN
                    "BLOCKED", "STP_BLK", "DISABLED" -> TopologyLinkStatus.BLOCKED
                    "DEGRADED", "SLOW", "LOSS" -> TopologyLinkStatus.DEGRADED
                    else -> TopologyLinkStatus.UP
                }
                add(
                    TopologyLinkSpec(
                        id = l.optString("id").trim().ifBlank { "lnk_${i + 1}" },
                        fromId = fromId,
                        toId = toId,
                        label = l.optString("label", "10G").ifBlank { "10G" },
                        cost = l.optInt("cost", 10).coerceAtLeast(1),
                        status = status,
                        fromPort = l.optString("fromPort").ifBlank { l.optString("fromIface") }
                            .ifBlank { l.optString("fromInterface") }.trim().take(16),
                        toPort = l.optString("toPort").ifBlank { l.optString("toIface") }
                            .ifBlank { l.optString("toInterface") }.trim().take(16)
                    )
                )
            }
        }

        return TopologyGraph(
            id = obj.optString("id", "topo_ai").ifBlank { "topo_ai" },
            title = obj.optString("title", fallbackTitle).ifBlank { fallbackTitle },
            description = obj.optString("description", "").trim(),
            nodes = parsedNodes,
            links = parsedLinks
        ).withAutoPorts()
    }

    private fun parseDeviceConfig(cfg: JSONObject?): TopologyDeviceConfig {
        if (cfg == null) return TopologyDeviceConfig()
        val customObj = cfg.optJSONObject("customSettings")
        val customMap = buildMap {
            if (customObj != null) {
                val keys = customObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    put(key, customObj.optString(key, ""))
                }
            }
        }
        return TopologyDeviceConfig(
            managementIp = cfg.optString("managementIp", "").trim(),
            vlanId = if (cfg.has("vlanId") && !cfg.isNull("vlanId")) cfg.optInt("vlanId") else null,
            stpPriority = if (cfg.has("stpPriority") && !cfg.isNull("stpPriority")) cfg.optInt("stpPriority") else null,
            mtu = cfg.optInt("mtu", 1500).coerceIn(576, 9216),
            ospfArea = if (cfg.has("ospfArea") && !cfg.isNull("ospfArea")) cfg.optInt("ospfArea") else null,
            bgpAsn = if (cfg.has("bgpAsn") && !cfg.isNull("bgpAsn")) cfg.optInt("bgpAsn") else null,
            firewallPolicy = cfg.optString("firewallPolicy", "").trim(),
            adminUp = cfg.optBoolean("adminUp", true),
            customSettings = customMap
        )
    }

    fun parseObjectiveObject(obj: JSONObject?): TopologyObjective? {
        if (obj == null) return null
        val reqPairs = parsePairsArray(obj.optJSONArray("requiredReachablePairs"))
        val forbPairs = parsePairsArray(obj.optJSONArray("forbiddenReachablePairs"))
        val forbLinks = parsePairsArray(obj.optJSONArray("forbiddenActiveLinks"))
        val reqConfigsArr = obj.optJSONArray("requiredNodeConfigs")
        val reqConfigs = buildList {
            if (reqConfigsArr != null) {
                for (i in 0 until reqConfigsArr.length()) {
                    val item = reqConfigsArr.optJSONObject(i) ?: continue
                    val nodeId = item.optString("nodeId").trim()
                    val fieldKey = item.optString("fieldKey").trim()
                    val expected = item.optString("expectedValue").trim()
                    if (nodeId.isNotBlank() && fieldKey.isNotBlank() && expected.isNotBlank()) {
                        add(
                            NodeConfigRequirement(
                                nodeId = nodeId,
                                fieldKey = fieldKey,
                                expectedValue = expected,
                                descriptionRu = item.optString("descriptionRu", "").trim()
                            )
                        )
                    }
                }
            }
        }
        val minByTypeObj = obj.optJSONObject("minNodeCountByType")
        val minByType = buildMap {
            if (minByTypeObj != null) {
                val keys = minByTypeObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val count = minByTypeObj.optInt(key, 0)
                    if (count > 0) {
                        val nodeType = parseNodeType(key)
                        put(nodeType, maxOf(get(nodeType) ?: 0, count))
                    }
                }
            }
        }
        return TopologyObjective(
            sourceNodeId = obj.optString("sourceNodeId").takeIf { it.isNotBlank() && it != "null" },
            targetNodeId = obj.optString("targetNodeId").takeIf { it.isNotBlank() && it != "null" },
            requiredReachablePairs = reqPairs,
            forbiddenReachablePairs = forbPairs,
            forbidCycles = obj.optBoolean("forbidCycles", false),
            minLinkDisjointPaths = obj.optInt("minLinkDisjointPaths", 1).coerceAtLeast(1),
            requiredIntermediateNodeId = obj.optString("requiredIntermediateNodeId")
                .takeIf { it.isNotBlank() && it != "null" },
            maxActiveLinks = if (obj.has("maxActiveLinks") && !obj.isNull("maxActiveLinks")) {
                obj.optInt("maxActiveLinks")
            } else null,
            requiredActiveLinkCountMin = if (obj.has("requiredActiveLinkCountMin") && !obj.isNull("requiredActiveLinkCountMin")) {
                obj.optInt("requiredActiveLinkCountMin")
            } else null,
            maxPathCost = if (obj.has("maxPathCost") && !obj.isNull("maxPathCost")) {
                obj.optInt("maxPathCost")
            } else null,
            minNodeCountByType = minByType,
            requireAllNodesConnected = obj.optBoolean("requireAllNodesConnected", false),
            forbiddenActiveLinks = forbLinks,
            requiredNodeConfigs = reqConfigs,
            allowAddNode = obj.optBoolean("allowAddNode", minByType.isNotEmpty()),
            allowDeleteNode = obj.optBoolean("allowDeleteNode", minByType.isNotEmpty()),
            allowAddLink = obj.optBoolean("allowAddLink", true),
            allowToggleLink = obj.optBoolean("allowToggleLink", true),
            allowDeleteLink = obj.optBoolean("allowDeleteLink", true),
            allowToggleNodeStatus = obj.optBoolean("allowToggleNodeStatus", false),
            allowEditNodeConfig = obj.optBoolean("allowEditNodeConfig", reqConfigs.isNotEmpty()),
            hintRu = obj.optString("hintRu", "")
        )
    }

    private fun parsePairsArray(arr: JSONArray?): List<Pair<String, String>> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val inner = arr.optJSONArray(i)
                if (inner != null && inner.length() >= 2) {
                    val a = inner.optString(0).trim()
                    val b = inner.optString(1).trim()
                    if (a.isNotBlank() && b.isNotBlank()) add(a to b)
                }
            }
        }
    }

    private fun parseNodeType(raw: String): TopologyNodeType {
        val up = raw.uppercase(Locale.US)
        return when {
            "FIREWALL" in up || up == "FW" || "NGFW" in up -> TopologyNodeType.FIREWALL
            "SWITCH" in up || up.startsWith("SW") || "LEAF" in up || "SPINE" in up -> TopologyNodeType.SWITCH
            "SERVER" in up || "SRV" in up || "DB" in up || "WEB" in up -> TopologyNodeType.SERVER
            "CLIENT" in up || "HOST" in up || "USER" in up || "PC" in up -> TopologyNodeType.CLIENT
            "CLOUD" in up || "ISP" in up || "WAN" in up || "INTERNET" in up -> TopologyNodeType.CLOUD
            else -> TopologyNodeType.ROUTER
        }
    }

    private fun extractJsonObject(raw: String): String {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        return if (start >= 0 && end > start) cleaned.substring(start, end + 1) else cleaned
    }
}
