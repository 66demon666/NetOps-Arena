package com.example.engine.topology

import com.example.model.HopStatus
import com.example.model.NodeConfigRequirement
import com.example.model.TopologyDeviceConfig
import com.example.model.TopologyGraph
import com.example.model.TopologyLinkSpec
import com.example.model.TopologyLinkStatus
import com.example.model.TopologyNodeSpec
import com.example.model.TopologyNodeType
import com.example.model.TopologyObjective
import com.example.model.withAutoPorts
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
                val fromId = l.optString("from").ifBlank { l.optString("fromId") }.ifBlank { l.optString("source") }.trim()
                val toId = l.optString("to").ifBlank { l.optString("toId") }.ifBlank { l.optString("target") }.trim()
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
Нарисуй сетевую топологию по запросу: "$request".

ПЕРЕД ОТВЕТОМ мысленно составь список ВСЕХ сущностей из запроса: площадки, сегменты, VLAN/подсети, типы устройств, внешние каналы, требования к резервированию. Каждая сущность должна быть на схеме отдельным узлом или явно отражена в config/role. Ничего из запроса не выбрасывай и не упрощай до цепочки из 3 узлов.

ПРАВИЛА ПРОЕКТИРОВАНИЯ
1. Масштаб: простой запрос — 5–8 узлов, типовая корпоративная/ЦОД-сеть — 8–14, сложная — до 18. Один тип устройства на всю схему недопустим.
2. Слои: внешняя сеть (CLOUD) → edge-маршрутизаторы → межсетевые экраны → core/distribution → access-коммутаторы → серверы и клиенты. Включай только то, что уместно запросу, но реальную иерархию соблюдай.
3. Резервирование: если в запросе есть «отказоустойчивость», «резерв», «HA», «два ISP», «dual», «ECMP», «Clos» — обязательно дублируй узлы и каналы (dual-homing, два uplink, полная связность leaf–spine), а не рисуй дерево.
4. Каждый узел подключён минимум одним линком, граф связный. Никаких висящих узлов.
5. У каждого узла уникальное hostname в label (например "edge-rtr1", "core-sw2"), в role — функция или подсеть. IP-адресация без пересечений, management-IP для всех устройств.
6. Параметры в config соответствуют роли: VLAN/STP на коммутаторах, OSPF area/BGP ASN на маршрутизаторах, firewallPolicy на межсетевых экранах (например ZERO_TRUST_DMZ, STRICT_DMZ), mtu 9000 для ЦОД-фабрики.
7. Линки: label — скорость (1G/10G/25G/100G), cost — метрика (меньше = предпочтительнее; резервным путям ставь больший cost). Укажи fromPort и toPort — реальные имена интерфейсов с обоих концов (Gi0/1, Te1/0/1, Eth1/1, eth0, port2, wan0). На одном устройстве имена не повторяются.
8. Координаты x и y (0.05..0.95): слои расположи по колонкам слева направо (x растёт от внешней сети к серверам), узлы одного слоя — на разных y, равномерно. Никаких одинаковых координат.
9. Поле description — 2–3 предложения: как идёт трафик и где резервирование.

Верни СТРОГО валидный JSON без лишнего текста и markdown. Формат (пример показывает только структуру — размер и состав схемы определяет запрос):
{
  "title": "Название топологии",
  "description": "Краткое инженерное описание схемы и потоков трафика",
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
Допустимые type: ROUTER, SWITCH, FIREWALL, SERVER, CLIENT, CLOUD.
Допустимые status узлов: OK, SUSPECT, FAIL.
Допустимые status линков: UP, DEGRADED, DOWN, BLOCKED.
Опционально в config можно указать customSettings: {"key": "value"} для доп. параметров устройства.
    """.trimIndent()

    fun buildTopologyChallengePromptTemplate(
        requirementsPrompt: String,
        buildFromScratch: Boolean,
        difficultyBadge: String = "MED"
    ): String {
        val modeNote = if (buildFromScratch) {
            "Режим «Построение с нуля»: размести в начальном графе только опорные конечные точки (например, клиента, сервер или WAN-аплинк, 2–3 узла БЕЗ готовых промежуточных устройств и БЕЗ готовых связей между ними), установи allowAddNode=true и allowDeleteNode=true, укажи требуемое количество промежуточных устройств в minNodeCountByType (например {\"ROUTER\": 2, \"FIREWALL\": 1}), а для проверки транзита или конфигурации добавляемых игроком узлов используй селекторы \"TYPE:FIREWALL\", \"ANY:FIREWALL\", \"ALL:ROUTER\"."
        } else {
            "Режим «Инженерная реконструкция стенда»: размести на схеме 4–6 узлов с дефектной/незавершённой коммутацией или неверными параметрами конфига, чтобы начальная топология НЕ проходила проверку до действий инженера."
        }
        return """
Спроектируй интерактивную практическую задачу на построение/настройку сетевой топологии (TOPOLOGY_BUILD) по теме/ТЗ: "$requirementsPrompt".
Уровень сложности: $difficultyBadge.
$modeNote
ЗАПРЕЩЕНО подсказывать готовое решение в названиях узлов или тексте сценария.
СООТВЕТСТВИЕ ОПИСАНИЮ: схема стенда должна отражать сценарий — каждое устройство, сегмент и канал из текста сценария присутствует на схеме с теми же именами; в тексте сценария нет сущностей, которых нет на схеме (кроме тех, что игрок должен добавить сам). Опорный контур включает ВСЕ конечные точки и внешние сети из ТЗ (площадки, серверы, ISP, клиентские сегменты); в режиме построения с нуля не хватает только промежуточных устройств и связей. Расположи узлы по слоям слева направо с разными координатами x/y в диапазоне 0.05..0.95.
У каждого линка стартовой схемы укажи fromPort и toPort (реальные имена интерфейсов: Gi0/1, Te1/0/1, eth0), уникальные в пределах устройства.

Верни СТРОГО один JSON-объект без markdown-блоков:
{
  "title": "Краткий инженерный заголовок задачи",
  "scenario": "Техническое задание для сетевого инженера: бизнес-контекст и архитектурные требования к сети.",
  "domain": "ROUTING_L3",
  "difficulty": "$difficultyBadge",
  "postMortem": "Подробный инженерный разбор эталонной архитектуры после успешной сдачи.",
  "standardRef": "RFC / IEEE / Best Practice",
  "topologyGraph": {
    "id": "topo_task",
    "title": "Схема стенда",
    "description": "Опорный контур сети",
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
      {"nodeId": "ANY:FIREWALL", "fieldKey": "firewallPolicy", "expectedValue": "STRICT_DMZ", "descriptionRu": "На межсетевом экране задать политику firewallPolicy = STRICT_DMZ"}
    ],
    "allowAddNode": ${if (buildFromScratch) "true" else "false"},
    "allowDeleteNode": ${if (buildFromScratch) "true" else "false"},
    "allowAddLink": true,
    "allowToggleLink": true,
    "allowDeleteLink": true,
    "allowEditNodeConfig": true,
    "hintRu": "Наводящая инженерная подсказка без прямого спойлера"
  }
}
Допустимые type узлов: ROUTER, SWITCH, FIREWALL, SERVER, CLIENT, CLOUD.
Допустимые fieldKey в requiredNodeConfigs: managementIp, vlanId, stpPriority, mtu (поддерживает ">=9000"), ospfArea, bgpAsn, firewallPolicy, adminUp.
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
