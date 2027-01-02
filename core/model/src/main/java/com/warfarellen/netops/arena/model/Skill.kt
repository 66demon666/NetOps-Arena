package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.core.model.R

/** What the player can prove by doing. [words] find the skill in the title of a case; skills without them belong to a mode. */
enum class Skill(val title: String, val words: List<String> = emptyList()) {
    SWITCHING(AppText.get(R.string.skill_switching_and_vlans), listOf("vlan", "stp", "lacp", "ethernet", "коммут", "switch", "mac", "arp", "wi-fi", "802.1q", "петл", "транк", "кольц", "дуплекс", "l2", "loop", "trunk", "ring", "duplex")),
    ADDRESSING(AppText.get(R.string.skill_addressing_and_subnets), listOf("ip-адрес", "ipv6", "ipv4", "cidr", "vlsm", "подсет", "маск", "nat", "адресац", "/24", "шлюз", "slaac", "icmp", "arp", "subnet", "mask", "ip address", "addressing", "gateway")),
    ROUTING(AppText.get(R.string.domain_routing), listOf("ospf", "bgp", "маршрут", "routing", "ecmp", "mpls", "vrrp", "hsrp", "mtu", "is-is", "vxlan", "evpn", "туннел", "tunnel", "gre", "route", "router")),
    SERVICES(AppText.get(R.string.skill_services_and_transport), listOf("dns", "dhcp", "http", "https", "tcp", "udp", "quic", "tls", "ntp", "балансир", "порт", "qos", "voip", "голос", "сертификат", "load balanc", "port", "voice", "certificate")),
    SECURITY(AppText.get(R.string.domain_security), listOf("vpn", "ipsec", "firewall", "межсет", "безопас", "802.1x", "nac", "acl", "ddos", "атак", "шифр", "tls", "wireguard", "rpki", "сегмент", "security", "attack", "encrypt", "segmentation")),
    DIAGNOSTICS(AppText.get(R.string.skill_troubleshooting), listOf("диагност", "неисправ", "сбой", "потер", "медлен", "ping", "tracer", "wireshark", "дамп", "почему не", "упал", "не работает", "diagnos", "troubleshoot", "fault", "outage", "loss", "slow", "dump", "why", "not working", "does not work")),
    EXPLAINING(AppText.get(R.string.skill_explaining_simply)),
    CRITICAL(AppText.get(R.string.skill_spotting_mistakes)),
    ANSWERING(AppText.get(R.string.skill_answering_in_an_interview)),
    LEADING(AppText.get(R.string.skill_leading));

    /** Skills that come from the way of playing, not from the topic. */
    val isPersonal: Boolean get() = words.isEmpty()

    companion object {
        fun of(text: String): Set<Skill> = text.lowercase().let { low -> entries.filter { s -> s.words.any { Specialization.containsWord(low, it) } }.toSet() }
    }
}

/**
 * One thing the player has really done. [id] is the same for the same case, so a repeated case replaces its proof instead
 * of adding one. [points] say how convincing it is, from 1 to 4.
 */
@Immutable
data class Evidence(val id: String, val mode: Mode, val skills: Set<Skill>, val title: String, val fact: String, val points: Int, val atMillis: Long) {
    enum class Mode { EXPLAIN, LIE, INTERVIEW, CAREER, PROVIDER }

    companion object {
        /** Own words or a clean first try are worth more than a choice from a list; a hard case more than an easy one. */
        fun points(level: Int, isStrong: Boolean): Int = level.coerceIn(1, 3) + if (isStrong) 1 else 0
    }
}

/** How far a skill is proven. Nothing here is given for time spent or for repeating the same case. */
@Immutable
data class SkillState(val skill: Skill, val proofs: List<Evidence>) {
    val points: Int get() = proofs.sumOf { it.points }
    /** 0 nothing, 1 first proof, 2 confirmed, 3 sure. The last step needs different cases, not one hard one. */
    val step: Int get() = when { proofs.isEmpty() -> 0; points >= 12 && proofs.size >= 5 -> 3; points >= 5 && proofs.size >= 2 -> 2; else -> 1 }

    companion object {
        const val STEPS = 3
        fun all(evidence: List<Evidence>): List<SkillState> = Skill.entries.map { s -> SkillState(s, evidence.filter { s in it.skills }.sortedByDescending { it.atMillis }) }
    }
}
