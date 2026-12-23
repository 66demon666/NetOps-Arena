package com.warfarellen.netops.arena.engine.topology

import com.warfarellen.netops.arena.model.AiLanguage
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

    fun fromJson(rawText: String, fallbackTitle: String = "Топология"): Result<TopologyGraph> {
        return try {
            val cleaned = extractJsonObject(rawText)
            val root = JSONObject(cleaned)
            val graphObj = root.optJSONObject("topologyGraph") ?: root
            val parsed = parseGraphObject(graphObj, fallbackTitle)
            if (parsed.nodes.isEmpty()) {
                Result.failure(IllegalArgumentException("В JSON не найдены узлы (массив nodes пуст)"))
            } else {
                Result.success(mutator.autoLayout(parsed))
            }
        } catch (e: Exception) {
            Result.failure(IllegalArgumentException("Ошибка разбора JSON топологии: ${e.message}"))
        }
    }

    fun fromPlacedJson(rawText: String): TopologyGraph? =
        runCatching { parseGraphObject(JSONObject(rawText)) }.getOrNull()
            ?.takeIf { g -> g.nodes.isNotEmpty() && g.nodes.all { it.x in 0f..1f && it.y in 0f..1f } }

    fun parseGraphObject(obj: JSONObject, fallbackTitle: String = "Топология"): TopologyGraph {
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

    fun buildTopologyDrawPromptTemplate(request: String): String = """
Draw a network topology for this request: "$request".

BEFORE ANSWERING, privately list ALL entities in the request: sites, segments, VLANs/subnets, device types, external links, redundancy requirements. Each entity must be a separate node on the diagram or be clearly reflected in config/role. Do not drop anything from the request and do not simplify it to a 3-node chain.

DESIGN RULES
1. Scale: a simple request - 5-8 nodes, a typical enterprise/data-centre network - 8-14, a complex one - up to 18. A single device type for the whole diagram is not acceptable.
2. Layers: external network (CLOUD) -> edge routers -> firewalls -> core/distribution -> access switches -> servers and clients. Include only what suits the request, but keep a real hierarchy.
3. Redundancy: if the request, in any language, asks for fault tolerance, backup, HA, two ISPs, dual links, ECMP or Clos, duplicate the nodes and links (dual-homing, two uplinks, full leaf-spine mesh) instead of drawing a tree.
4. Every node has at least one link and the graph is connected. No dangling nodes.
5. Every node has a unique hostname in label (for example "edge-rtr1", "core-sw2"); role holds its function or subnet. IP addressing does not overlap; every device has a management IP.
6. Parameters in config match the role: VLAN/STP on switches, OSPF area/BGP ASN on routers, firewallPolicy on firewalls (for example ZERO_TRUST_DMZ, STRICT_DMZ), mtu 9000 for a data-centre fabric.
7. Links: label is the speed (1G/10G/25G/100G), cost is the metric (lower is preferred; give backup paths a higher cost). Set fromPort and toPort to real interface names on both ends (Gi0/1, Te1/0/1, Eth1/1, eth0, port2, wan0). Names must not repeat within one device.
8. Coordinates x and y (0.05..0.95): arrange layers in columns from left to right (x grows from the external network to the servers), nodes of one layer at different y, evenly spaced. No identical coordinates.
9. The description field is 2-3 sentences: how traffic flows and where the redundancy is.

Return STRICTLY valid JSON with no extra text or markdown. Format (the example shows only the structure; the request determines the size and contents of the diagram):
{
  "title": "Topology name",
  "description": "Short engineering description of the diagram and traffic flows",
  "nodes": [
    {
      "id": "isp1", "label": "ISP-A", "role": "AS64500", "type": "CLOUD",
      "x": 0.08, "y": 0.30, "status": "OK",
      "config": {"managementIp": "203.0.113.1/30", "mtu": 1500, "adminUp": true}
    },
    {
      "id": "fw1", "label": "edge-fw1", "role": "DMZ Policy", "type": "FIREWALL",
      "x": 0.34, "y": 0.30, "status": "OK",
      "config": {"managementIp": "10.10.0.1/24", "mtu": 1500, "firewallPolicy": "ZERO_TRUST_DMZ", "adminUp": true}
    },
    {
      "id": "r1", "label": "core-rtr1", "role": "AS65010", "type": "ROUTER",
      "x": 0.60, "y": 0.30, "status": "OK",
      "config": {"managementIp": "172.16.0.1/32", "mtu": 9000, "ospfArea": 0, "bgpAsn": 65010, "adminUp": true}
    }
  ],
  "links": [
    {"id": "l1", "from": "isp1", "to": "fw1", "label": "1G", "cost": 10, "status": "UP", "fromPort": "wan0", "toPort": "port1"},
    {"id": "l2", "from": "fw1", "to": "r1", "label": "10G", "cost": 10, "status": "UP", "fromPort": "port2", "toPort": "Te0/0"}
  ]
}
Allowed type values: ROUTER, SWITCH, FIREWALL, SERVER, CLIENT, CLOUD.
Allowed node status values: OK, SUSPECT, FAIL.
Allowed link status values: UP, DEGRADED, DOWN, BLOCKED.
Optionally config may contain customSettings: {"key": "value"} for extra device parameters.
${AiLanguage.directive()}
    """.trimIndent()

    fun buildTopologyChallengePromptTemplate(
        requirementsPrompt: String,
        buildFromScratch: Boolean,
        difficultyBadge: String = "MED"
    ): String {
        val modeNote = if (buildFromScratch) {
            "\"Build from scratch\" mode: place only the anchor endpoints in the initial graph (for example a client, a server or a WAN uplink, 2-3 nodes WITHOUT ready intermediate devices and WITHOUT ready links between them), set allowAddNode=true and allowDeleteNode=true, give the required number of intermediate devices in minNodeCountByType (for example {\"ROUTER\": 2, \"FIREWALL\": 1}), and use these selectors to check transit through, or configuration of, nodes the player adds: \"TYPE:FIREWALL\", \"ANY:FIREWALL\", \"ALL:ROUTER\"."
        } else {
            "\"Lab reconstruction\" mode: place 4-6 nodes with faulty/unfinished cabling or wrong config parameters, so that the initial topology does NOT pass the check until the engineer acts."
        }
        return """
Design an interactive practical task on building/configuring a network topology (TOPOLOGY_BUILD) for this topic/brief: "$requirementsPrompt".
Difficulty level: $difficultyBadge.
$modeNote
It is FORBIDDEN to hint at the solution in node names or in the scenario text.
MATCH THE DESCRIPTION: the lab diagram must reflect the scenario. Every device, segment and link in the scenario text is on the diagram under the same name, and the scenario mentions nothing that is missing from the diagram (except what the player has to add). The initial graph includes ALL endpoints and external networks from the brief (sites, servers, ISPs, client segments); in build-from-scratch mode only intermediate devices and links are missing. Arrange nodes in layers from left to right with different x/y coordinates within 0.05..0.95.
Give every link of the initial diagram fromPort and toPort (real interface names: Gi0/1, Te1/0/1, eth0), unique within the device.

Return STRICTLY one JSON object without markdown blocks:
{
  "title": "Short engineering title of the task",
  "scenario": "Brief for the network engineer: business context and architectural requirements for the network.",
  "domain": "ROUTING_L3",
  "difficulty": "$difficultyBadge",
  "postMortem": "Detailed engineering review of the reference architecture, shown after success.",
  "standardRef": "RFC / IEEE / Best Practice",
  "topologyGraph": {
    "id": "topo_task",
    "title": "Lab diagram",
    "description": "Initial network outline",
    "nodes": [
      {"id": "branch", "label": "Branch-LAN", "role": "10.20.0.0/24", "type": "CLIENT", "x": 0.14, "y": 0.50, "status": "OK", "config": {"mtu": 1500, "adminUp": true}},
      {"id": "dc_srv", "label": "Core-App", "role": "10.90.0.10/32", "type": "SERVER", "x": 0.86, "y": 0.50, "status": "OK", "config": {"mtu": 1500, "adminUp": true}}
    ],
    "links": []
  },
  "topologyObjective": {
    "sourceNodeId": "branch",
    "targetNodeId": "dc_srv",
    "requiredReachablePairs": [["branch", "dc_srv"]],
    "forbiddenReachablePairs": [],
    "forbiddenActiveLinks": [["branch", "dc_srv"]],
    "forbidCycles": false,
    "requireAllNodesConnected": true,
    "minLinkDisjointPaths": 1,
    "requiredIntermediateNodeId": "TYPE:FIREWALL",
    "maxPathCost": 40,
    "minNodeCountByType": {"FIREWALL": 1, "ROUTER": 1},
    "requiredNodeConfigs": [
      {"nodeId": "ANY:FIREWALL", "fieldKey": "firewallPolicy", "expectedValue": "STRICT_DMZ", "descriptionRu": "Set firewallPolicy = STRICT_DMZ on the firewall"}
    ],
    "allowAddNode": ${if (buildFromScratch) "true" else "false"},
    "allowDeleteNode": ${if (buildFromScratch) "true" else "false"},
    "allowAddLink": true,
    "allowToggleLink": true,
    "allowDeleteLink": true,
    "allowEditNodeConfig": true,
    "hintRu": "A guiding engineering hint without a direct spoiler"
  }
}
Allowed node type values: ROUTER, SWITCH, FIREWALL, SERVER, CLIENT, CLOUD.
Allowed fieldKey values in requiredNodeConfigs: managementIp, vlanId, stpPriority, mtu (supports ">=9000"), ospfArea, bgpAsn, firewallPolicy, adminUp.
        """.trimIndent()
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
