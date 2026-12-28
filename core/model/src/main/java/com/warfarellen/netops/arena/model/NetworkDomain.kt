package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.core.model.R

enum class NetworkDomain(
    val titleRu: String,
    val shortCode: String,
    val subtitleRu: String
) {
    SWITCHING_L2(
        titleRu = AppText.get(R.string.domain_l2_switching),
        shortCode = "L2/STP",
        subtitleRu = "VLAN, 802.1Q, RSTP, LACP, ARP, Storm Control"
    ),
    ROUTING_L3(
        titleRu = AppText.get(R.string.domain_routing),
        shortCode = "BGP/OSPF",
        subtitleRu = "eBGP/iBGP, LocalPref, OSPF LSA, BFD, ECMP"
    ),
    SUBNETTING_IP(
        titleRu = AppText.get(R.string.domain_ip_addressing),
        shortCode = "CIDR/v6",
        subtitleRu = "CIDR, VLSM, Wildcard, IPv6 SLAAC/NDP, NAT"
    ),
    OVERLAY_CLOUD(
        titleRu = "Overlay & Cloud",
        shortCode = "EVPN/CNI",
        subtitleRu = "VXLAN, BGP EVPN, Kubernetes CNI, Cilium, MTU"
    ),
    SECURITY_VPN(
        titleRu = AppText.get(R.string.domain_security),
        shortCode = "Sec/VPN",
        subtitleRu = "WireGuard, IPsec IKEv2, RPKI/ROA, ACL, 802.1X"
    ),
    MODERN_PROTOCOLS(
        titleRu = AppText.get(R.string.domain_stack_and_services),
        shortCode = "QUIC/DNS",
        subtitleRu = "HTTP/3 QUIC, TLS 1.3, DNSSEC/DoH, gNMI, SNMPv3"
    ),
    /** Lessons about real outages, told from public reports. */
    INCIDENTS(
        titleRu = AppText.get(R.string.domain_major_outages),
        shortCode = AppText.get(R.string.domain_outages),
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
        titleRu = AppText.get(R.string.domain_adaptive),
        badge = "AUTO",
        descriptionRu = AppText.get(R.string.domain_tasks_and_ai_content_at_your_measured)
    ),
    L1_NOC(
        titleRu = "Junior",
        badge = "Junior",
        descriptionRu = AppText.get(R.string.domain_level_1_tasks_format_hints_are_visible)
    ),
    L2_MIDDLE(
        titleRu = "Middle",
        badge = "Middle",
        descriptionRu = AppText.get(R.string.domain_level_1_3_tasks_mostly_2_a_hint_on_request)
    ),
    L3_SENIOR(
        titleRu = "Senior+",
        badge = "Senior",
        descriptionRu = AppText.get(R.string.domain_only_level_2_3_tasks_no_hints_or_ready)
    )
}

enum class GameMode(
    val titleRu: String,
    val subtitleRu: String,
    val xpMultiplier: Float
) {
    DAILY_INCIDENT(
        titleRu = AppText.get(R.string.domain_incident_shift_of_the_day),
        subtitleRu = AppText.get(R.string.domain_5_cases_weak_spots_review_and_something),
        xpMultiplier = 1.0f
    ),
    AI_QUIZ(
        titleRu = AppText.get(R.string.domain_ai_quiz),
        subtitleRu = AppText.get(R.string.domain_ai_generates_unique_cli_tasks_pairs_and),
        xpMultiplier = 1.0f
    ),
    HARDCORE_LAB(
        titleRu = "Senior Hardcore Lab",
        subtitleRu = AppText.get(R.string.domain_no_guessing_cli_input_rfc_pairs_ordering),
        xpMultiplier = 1.0f
    ),
    INCIDENT_LAB(
        titleRu = AppText.get(R.string.domain_noc_incidents),
        subtitleRu = AppText.get(R.string.domain_cli_log_analysis_cli_input_and_root_cause),
        xpMultiplier = 1.0f
    ),
    PACKET_PATH(
        titleRu = AppText.get(R.string.domain_packet_trace),
        subtitleRu = AppText.get(R.string.domain_point_to_the_faulty_node_right_on_the),
        xpMultiplier = 1.0f
    ),
    TOPOLOGY_LAB(
        titleRu = AppText.get(R.string.domain_topology_tasks),
        subtitleRu = AppText.get(R.string.domain_building_n_1_redundancy_and_device),
        xpMultiplier = 1.0f
    ),
    SUBNET_BLITZ(
        titleRu = AppText.get(R.string.domain_calculator_blitz),
        subtitleRu = AppText.get(R.string.domain_lpm_route_summarization_vlsm_and),
        xpMultiplier = 1.0f
    ),
    PROTOCOL_BLITZ(
        titleRu = AppText.get(R.string.domain_quiz_standards_and_rfcs),
        subtitleRu = AppText.get(R.string.domain_matching_protocols_ports_and_flags_and),
        xpMultiplier = 1.0f
    ),
    TRACK_DRILL(
        titleRu = AppText.get(R.string.domain_weak_topics_quiz),
        subtitleRu = AppText.get(R.string.domain_targeted_review_that_closes_gaps),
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
    STRONG(AppText.get(R.string.domain_strong)),
    WEAK(AppText.get(R.string.domain_weak)),
    REVIEW_DUE(AppText.get(R.string.domain_review)),
    UNEXPLORED(AppText.get(R.string.domain_study))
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
    val isUnlocked: Boolean,
    /** Tasks whose last answer was wrong. */
    val openMistakes: Int = 0,
    /** All lessons and the final check are passed. Later answers and due reviews don't take it away. */
    val isCompleted: Boolean = false,
    /** A lesson is opened or a task is answered. */
    val isStarted: Boolean = attempts > 0,
    /** Completed, but at least one check of the topic was skipped: such a topic counts for a half. */
    val isTestSkipped: Boolean = false
) {
    /** What the topic adds to the progress of its course. */
    val credit: Float get() = if (!isCompleted) 0f else if (isTestSkipped) 0.5f else 1f
}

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
) {
    /** Written by AI and kept in the bank. A built-in task edited with AI stays a task of the base. */
    val isAiMade: Boolean get() = isCustom && sourceLabel.startsWith("AI", ignoreCase = true)
}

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
            EngineerRank(1, AppText.get(R.string.domain_l1_noc_trainee), 0, 250),
            EngineerRank(2, AppText.get(R.string.domain_l1_on_call_engineer), 250, 650),
            EngineerRank(3, AppText.get(R.string.domain_l2_netops_engineer), 650, 1250),
            EngineerRank(4, AppText.get(R.string.domain_l3_core_specialist), 1250, 2100),
            EngineerRank(5, AppText.get(R.string.domain_senior_routing_architect), 2100, 3400),
            EngineerRank(6, AppText.get(R.string.domain_principal_netops_lead), 3400, 5000)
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
    THEORY_NETWORK(AppText.get(R.string.domain_network_theory), AppText.get(R.string.domain_networks_l1_l7)),
    THEORY_DEVICE(AppText.get(R.string.domain_devices_and_asics), AppText.get(R.string.domain_devices)),
    GUIDE(AppText.get(R.string.domain_field_guides), AppText.get(R.string.domain_guide))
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
