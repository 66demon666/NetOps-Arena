package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

enum class NetworkDomain(
    val titleRu: String,
    val shortCode: String,
    val subtitleRu: String
) {
    SWITCHING_L2(
        titleRu = "L2 Коммутация",
        shortCode = "L2/STP",
        subtitleRu = "VLAN, 802.1Q, RSTP, LACP, ARP, Storm Control"
    ),
    ROUTING_L3(
        titleRu = "Маршрутизация",
        shortCode = "BGP/OSPF",
        subtitleRu = "eBGP/iBGP, LocalPref, OSPF LSA, BFD, ECMP"
    ),
    SUBNETTING_IP(
        titleRu = "IP & Адресация",
        shortCode = "CIDR/v6",
        subtitleRu = "CIDR, VLSM, Wildcard, IPv6 SLAAC/NDP, NAT"
    ),
    OVERLAY_CLOUD(
        titleRu = "Overlay & Cloud",
        shortCode = "EVPN/CNI",
        subtitleRu = "VXLAN, BGP EVPN, Kubernetes CNI, Cilium, MTU"
    ),
    SECURITY_VPN(
        titleRu = "Безопасность",
        shortCode = "Sec/VPN",
        subtitleRu = "WireGuard, IPsec IKEv2, RPKI/ROA, ACL, 802.1X"
    ),
    MODERN_PROTOCOLS(
        titleRu = "Стек и Сервисы",
        shortCode = "QUIC/DNS",
        subtitleRu = "HTTP/3 QUIC, TLS 1.3, DNSSEC/DoH, gNMI, SNMPv3"
    ),
    /** Lessons about real outages, told from public reports. */
    INCIDENTS(
        titleRu = "Крупные аварии",
        shortCode = "Аварии",
        subtitleRu = "YouTube 2008, Verizon 2019, Cloudflare 2020, Facebook 2021"
    )
}

@Immutable
data class CategoryInfo(
    val id: String,
    val titleRu: String,
    val shortCode: String,
    val subtitleRu: String,
    val isCustom: Boolean = false,
    val isOverridden: Boolean = false,
    val builtInDomain: NetworkDomain? = null,
    val sourceLabel: String = "Built-in",
    /** Specialization names (see Specialization) whose track includes this category. */
    val trackTags: Set<String> = emptySet()
)

enum class QuizDifficulty(
    val titleRu: String,
    val badge: String,
    val descriptionRu: String
) {
    ADAPTIVE(
        titleRu = "Адаптивный",
        badge = "AUTO",
        descriptionRu = "Задачи и ИИ-контент под ваш измеренный уровень по каждой теме; правила подсказок — как у этого уровня"
    ),
    L1_NOC(
        titleRu = "Junior",
        badge = "Junior",
        descriptionRu = "Задачи 1 уровня, подсказки формата видны, в инцидентах одна явная неисправность и готовые команды"
    ),
    L2_MIDDLE(
        titleRu = "Middle",
        badge = "Middle",
        descriptionRu = "Задачи 1–3 с упором на 2, подсказка по кнопке, причина + отвлекающий симптом, XP ×1.15"
    ),
    L3_SENIOR(
        titleRu = "Senior+",
        badge = "Senior",
        descriptionRu = "Только задачи 2–3, без подсказок и готовых команд, каскадные сбои и ложные следы, XP ×1.35"
    )
}

enum class GameMode(
    val titleRu: String,
    val subtitleRu: String,
    val xpMultiplier: Float
) {
    DAILY_INCIDENT(
        titleRu = "Дежурный инцидент дня",
        subtitleRu = "5 кейсов: слабые места, повтор и новое • +50 XP за серию",
        xpMultiplier = 1.0f
    ),
    AI_QUIZ(
        titleRu = "Квиз с нейросетью",
        subtitleRu = "ИИ генерирует уникальные CLI/пары/семы",
        xpMultiplier = 1.0f
    ),
    HARDCORE_LAB(
        titleRu = "Senior Hardcore Lab",
        subtitleRu = "Без угадывания: CLI-ввод, пары RFC, порядок, графы",
        xpMultiplier = 1.0f
    ),
    INCIDENT_LAB(
        titleRu = "Инциденты NOC",
        subtitleRu = "Разбор CLI-логов, CLI-ввод и поиск первопричины",
        xpMultiplier = 1.0f
    ),
    PACKET_PATH(
        titleRu = "Трассировка пакета",
        subtitleRu = "Укажи сбойный узел прямо на схеме",
        xpMultiplier = 1.0f
    ),
    TOPOLOGY_LAB(
        titleRu = "Топологические задачи",
        subtitleRu = "Сборка, резервирование N+1 и настройка устройств",
        xpMultiplier = 1.0f
    ),
    SUBNET_BLITZ(
        titleRu = "Калькулятор-блиц",
        subtitleRu = "LPM, Route Summarization, VLSM и ручной расчёт",
        xpMultiplier = 1.0f
    ),
    PROTOCOL_BLITZ(
        titleRu = "Квиз: Стандарты и RFC",
        subtitleRu = "Сопоставление протоколов, портов, флагов и ввод",
        xpMultiplier = 1.0f
    ),
    TRACK_DRILL(
        titleRu = "Квиз по слабым темам",
        subtitleRu = "Прицельное повторение и закрытие пробелов",
        xpMultiplier = 1.0f
    )
}

enum class ChallengeType {
    EXACT_INPUT,        // Точный ручной ввод (CIDR, Next-Hop IP, CLI-команда, число)
    ORDERED_SEQUENCE,   // Расставить шаги/цепочку в точном порядке
    MATCH_PAIRS,        // Сопоставить левые и правые инженерные сущности 1-к-1
    TOPOLOGY_FAULT_TAP, // Найти и тапнуть проблемный узел прямо на схеме топологии
    TOPOLOGY_BUILD      // Интерактивно построить/отремонтировать 2D-топологию и параметры устройств
}

enum class TopicHealth(val labelRu: String) {
    STRONG("Сильная"),
    WEAK("Слабая"),
    REVIEW_DUE("Повторить"),
    UNEXPLORED("Изучить")
}

@Immutable
data class TopicNode(
    val id: String,
    val domain: NetworkDomain,
    val categoryId: String = domain.name,
    val categoryTitle: String = domain.titleRu,
    val categoryShortCode: String = domain.shortCode,
    val tier: Int,
    val titleRu: String,
    val shortLabel: String,
    val descriptionRu: String,
    val prerequisites: List<String> = emptyList(),
    val isCustom: Boolean = false,
    val isOverridden: Boolean = false,
    val sourceLabel: String = "Built-in",
    val linkedProtocolId: String? = null
)

@Immutable
data class TopicMasteryState(
    val topic: TopicNode,
    val totalQuestions: Int,
    val attempts: Int,
    val correctCount: Int,
    val masteredQuestions: Int,
    val accuracyPercent: Int,
    val health: TopicHealth,
    val isUnlocked: Boolean
)

@Immutable
data class TopologyHop(
    val label: String,
    val role: String,
    val status: HopStatus = HopStatus.OK
)

enum class HopStatus { OK, SUSPECT, FAIL }

@Immutable
data class ChallengeQuestion(
    val id: String,
    val domain: NetworkDomain,
    val categoryId: String = domain.name,
    val topicId: String,
    val modeTag: GameMode,
    val difficulty: Int, // 1 = L1 NOC, 2 = L2 NetOps, 3 = L3 Senior
    val challengeType: ChallengeType = ChallengeType.EXACT_INPUT,
    val title: String,
    val scenario: String,
    val cliOutput: String? = null,
    val topologyHops: List<TopologyHop> = emptyList(),
    val options: List<String> = emptyList(),
    val expectedAnswers: List<String> = emptyList(), // normalized acceptable inputs for EXACT_INPUT
    val inputHint: String = "",
    val correctOrderIndices: List<Int> = emptyList(), // e.g. [2, 0, 3, 1] for ORDERED_SEQUENCE
    val matchPairs: List<Pair<String, String>> = emptyList(), // 1:1 left -> right pairs for MATCH_PAIRS
    val faultHopIndex: Int = -1, // target index in topologyHops for TOPOLOGY_FAULT_TAP
    val topologyGraph: TopologyGraph? = null, // initial graph for TOPOLOGY_BUILD
    val topologyObjective: TopologyObjective? = null, // verification rules for TOPOLOGY_BUILD
    val postMortem: String,
    val standardRef: String,
    val isCustom: Boolean = false,
    val isOverridden: Boolean = false,
    val sourceLabel: String = "Built-in",
    /** Non-empty when the task checks one step of a topic course ("articleId#sectionIndex"). */
    val lessonStepKey: String = ""
)

@Immutable
data class LessonSection(
    val title: String,
    val body: String
)

/** JSON codec for lesson sections (shared by storage, import/export and AI). */
object LessonSectionsCodec {
    fun encode(sections: List<LessonSection>): String {
        if (sections.isEmpty()) return ""
        val arr = org.json.JSONArray()
        sections.forEach { arr.put(org.json.JSONObject().put("title", it.title).put("body", it.body)) }
        return arr.toString()
    }

    fun decode(raw: String?): List<LessonSection> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val title = o.optString("title").trim()
                val body = o.optString("body").trim()
                if (title.isBlank() && body.isBlank()) null else LessonSection(title, body)
            }
        }.getOrDefault(emptyList())
    }
}

@Immutable
data class EngineerRank(
    val level: Int,
    val titleRu: String,
    val minXp: Int,
    val nextLevelXp: Int
) {
    companion object {
        private val tiers = listOf(
            EngineerRank(1, "L1 NOC Стажёр", 0, 250),
            EngineerRank(2, "L1 Дежурный инженер", 250, 650),
            EngineerRank(3, "L2 NetOps Инженер", 650, 1250),
            EngineerRank(4, "L3 Core Специалист", 1250, 2100),
            EngineerRank(5, "Senior Routing Архитектор", 2100, 3400),
            EngineerRank(6, "Principal NetOps Лид", 3400, 5000)
        )

        fun fromXp(xp: Int): EngineerRank {
            return tiers.lastOrNull { xp >= it.minXp } ?: tiers.first()
        }
    }
}

enum class ManualSection(
    val titleRu: String,
    val shortBadge: String
) {
    THEORY_NETWORK("Теория сетей", "Сети L1–L7"),
    THEORY_DEVICE("Устройства и ASIC", "Устройства"),
    GUIDE("Полевые гайды", "Гайд")
}

@Immutable
data class ManualArticle(
    val id: String,
    val domain: NetworkDomain,
    val categoryId: String = domain.name,
    val topicId: String? = null,
    val section: ManualSection = ManualSection.GUIDE,
    val title: String,
    val summary: String,
    val cliSnippet: String,
    val keyPoints: List<String>,
    val sources: List<String> = emptyList(),
    val anatomyScenarioId: String? = null,
    val anatomyEmbedJson: String = "",
    val isCustom: Boolean = false,
    val isOverridden: Boolean = false,
    val sourceLabel: String = "Built-in",
    /** Long-form lesson body: ordered sections in a light markdown (### headings, lists, ``` code, | tables). */
    val sections: List<LessonSection> = emptyList()
)
