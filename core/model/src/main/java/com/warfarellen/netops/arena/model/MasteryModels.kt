package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.core.model.R

@Immutable
data class DomainMastery(
    val domain: NetworkDomain,
    val category: CategoryInfo = CategoryInfo(
        id = domain.name,
        titleRu = domain.titleRu,
        shortCode = domain.shortCode,
        subtitleRu = domain.subtitleRu,
        builtInDomain = domain
    ),
    val totalQuestions: Int,
    val masteredCount: Int,
    val needsReviewCount: Int,
    val accuracyPercent: Int,
    val weightedMasteryRatio: Float = if (totalQuestions == 0) 0f else (masteredCount.toFloat() / totalQuestions).coerceIn(0f, 1f),
    val retentionPercent: Int = 100,
    val l3SolvedCount: Int = 0,
    val totalAttempts: Int = 0
) {
    val masteryRatio: Float
        get() = if (totalQuestions == 0) 0f else weightedMasteryRatio.coerceIn(0f, 1f)
}

@Immutable
data class TopicProgressRecord(
    val questionId: String,
    val attempts: Int,
    val correctCount: Int,
    val lastResultCorrect: Boolean,
    val nextReviewAtMillis: Long
)

/** Career ladder used across the app instead of bare L1–L3 labels. */
enum class EngineerLevel(
    val titleRu: String,
    val shortRu: String,
    val descriptionRu: String,
    /** Skill rating from which the level is reached (see AdaptiveSkill). */
    val minRating: Double,
    /** Question difficulty (1..3) that dominates this level's challenges. */
    val taskDifficulty: Int
) {
    JUNIOR(
        "Junior", "J",
        AppText.get(R.string.level_basic_protocols_addressing_typical_access),
        0.0, 1
    ),
    MIDDLE(
        "Middle", "M",
        AppText.get(R.string.level_diagnosis_from_logs_and_dumps_building),
        1150.0, 2
    ),
    SENIOR(
        "Senior", "S",
        AppText.get(R.string.level_multi_step_incidents_fault_tolerance_evpn),
        1300.0, 3
    ),
    ARCHITECT(
        "Architect", "A",
        AppText.get(R.string.level_designing_networks_from_scratch_justifying),
        1450.0, 3
    );

    val next: EngineerLevel? get() = entries.getOrNull(ordinal + 1)

    companion object {
        fun fromRating(rating: Double): EngineerLevel =
            entries.last { rating >= it.minRating }
    }
}

/** Per-topic adaptive skill as shown in the UI. */
@Immutable
data class TopicSkill(
    val topicId: String,
    val rating: Double,
    val answered: Int,
    val correct: Int
) {
    val level: EngineerLevel get() = EngineerLevel.fromRating(rating)
}

/**
 * Engineer specialisation: steers task selection and the plan toward its domains, while the
 * "кругозор" items deliberately pick areas outside it.
 */
enum class Specialization(
    val titleRu: String,
    val descriptionRu: String,
    val domains: Set<NetworkDomain>
) {
    GENERALIST(
        AppText.get(R.string.level_generalist),
        AppText.get(R.string.level_evenly_across_all_areas_from_l1_to),
        NetworkDomain.entries.toSet()
    ),
    LOW_LEVEL(
        AppText.get(R.string.level_l1_l2_and_hardware),
        AppText.get(R.string.level_switching_vlan_stp_lacp_addressing),
        setOf(NetworkDomain.SWITCHING_L2, NetworkDomain.SUBNETTING_IP)
    ),
    ROUTING(
        AppText.get(R.string.level_routing_and_transport),
        AppText.get(R.string.level_ospf_bgp_ip_addressing_ecmp_service),
        setOf(NetworkDomain.ROUTING_L3, NetworkDomain.SUBNETTING_IP)
    ),
    DATACENTER_CLOUD(
        AppText.get(R.string.level_data_center_and_clouds),
        AppText.get(R.string.level_clos_fabrics_vxlan_evpn_kubernetes),
        setOf(NetworkDomain.OVERLAY_CLOUD, NetworkDomain.ROUTING_L3, NetworkDomain.SWITCHING_L2)
    ),
    SECURITY(
        AppText.get(R.string.level_network_security),
        AppText.get(R.string.level_vpn_nac_802_1x_firewalls_rpki_protection),
        setOf(NetworkDomain.SECURITY_VPN, NetworkDomain.MODERN_PROTOCOLS)
    ),
    APPLICATION(
        AppText.get(R.string.level_l5_l7_protocols),
        AppText.get(R.string.level_tcp_tls_quic_http3_dns_dnssec_load),
        setOf(NetworkDomain.MODERN_PROTOCOLS, NetworkDomain.SECURITY_VPN)
    );

    /** Track membership is data-driven: custom/AI categories carry their own tags. */
    fun covers(category: CategoryInfo?): Boolean =
        this == GENERALIST || (category != null && name in category.trackTags)

    /** Category ids that belong to this track among [categories]. */
    fun trackCategoryIds(categories: List<CategoryInfo>): Set<String> =
        categories.filter { covers(it) }.map { it.id }.toSet()

    companion object {
        fun fromName(name: String?): Specialization = entries.firstOrNull { it.name == name } ?: GENERALIST

        /** Default tags of a built-in domain: every specialization that lists the domain. */
        fun defaultTagsFor(domain: NetworkDomain): Set<String> =
            entries.filter { it != GENERALIST && domain in it.domains }.map { it.name }.toSet()

        /**
         * Applies a stored CSV of "SPEC" (include) / "!SPEC" (exclude) tokens on top of [defaults].
         */
        fun resolveTags(defaults: Set<String>, csv: String): Set<String> {
            val tokens = csv.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            val add = tokens.filterNot { it.startsWith("!") }.toSet()
            val remove = tokens.filter { it.startsWith("!") }.map { it.drop(1) }.toSet()
            return (defaults + add) - remove
        }

        private val KEYWORDS: Map<Specialization, List<String>> = mapOf(
            LOW_LEVEL to listOf("vlan", "stp", "lacp", "mtu", "ethernet", "коммутац", "switch", "asic", "трансив", "sfp", "оптик", "кабел", "phy", "l2", "mac", "qos", "буфер", "transceiver", "optic", "cable", "buffer"),
            ROUTING to listOf("ospf", "bgp", "is-is", "isis", "маршрут", "routing", "ecmp", "mpls", "rib", "fib", "cidr", "vlsm", "ipv6", "subnet", "подсет", "транспорт", "провайдер", "пиринг", "route", "provider", "peering"),
            DATACENTER_CLOUD to listOf("vxlan", "evpn", "clos", "цод", "фабрик", "fabric", "kubernetes", "k8s", "cni", "облак", "cloud", "overlay", "underlay", "spine", "leaf", "srv6", "aws", "azure", "data center", "datacenter"),
            SECURITY to listOf("vpn", "ipsec", "wireguard", "firewall", "межсетев", "802.1x", "nac", "rpki", "urpf", "ddos", "безопас", "security", "acl", "zero trust", "атак", "шифр", "attack", "encrypt"),
            APPLICATION to listOf("tcp", "udp", "tls", "quic", "http", "dns", "dnssec", "балансир", "load balanc", "прилож", "application", "cdn", "api", "grpc", "smtp", "nginx", "envoy")
        )

        /** Specializations whose vocabulary appears in [text] (title, subtitle, topic names of an AI category). */
        fun inferTags(text: String): Set<String> = matchedKeywords(text).keys.map { it.name }.toSet()

        /** Vocabulary of each specialization found in [text] (used for tags and for the specialization detector). */
        fun matchedKeywords(text: String): Map<Specialization, List<String>> {
            val low = text.lowercase()
            if (low.isBlank()) return emptyMap()
            return KEYWORDS.mapValues { (_, words) -> words.filter { containsWord(low, it) } }.filterValues { it.isNotEmpty() }
        }

        /**
         * Word-start match; short Latin tokens ("mac", "api", "nac", "l2") must also end at a word boundary,
         * so they do not fire inside "machine", "capital" or "finance". Long/Russian stems match as prefixes.
         */
        internal fun containsWord(lowText: String, word: String): Boolean {
            val exactEnd = word.length <= 4 && word.all { it.isLetterOrDigit() && it.code < 128 }
            var from = 0
            while (true) {
                val i = lowText.indexOf(word, from)
                if (i < 0) return false
                val startOk = i == 0 || !lowText[i - 1].isLetterOrDigit()
                val end = i + word.length
                val endOk = !exactEnd || end >= lowText.length || !lowText[end].isLetterOrDigit()
                if (startOk && endOk) return true
                from = i + 1
            }
        }

        fun toggleToken(csv: String, spec: Specialization, inTrack: Boolean, defaultIn: Boolean): String {
            val tokens = csv.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != spec.name && it != "!${spec.name}" }
            val extra = when {
                inTrack && !defaultIn -> listOf(spec.name)
                !inTrack && defaultIn -> listOf("!${spec.name}")
                else -> emptyList()
            }
            return (tokens + extra).joinToString(",")
        }
    }
}
