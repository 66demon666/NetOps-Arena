package com.example.data.content

import com.example.model.NetworkDomain
import com.example.model.TopicNode

object TopicMapBank {
    val topics: List<TopicNode> = listOf(
        // Tier 1: Фундамент
        TopicNode(
            id = "top_vlan_stp",
            domain = NetworkDomain.SWITCHING_L2,
            tier = 1,
            titleRu = "VLAN 802.1Q и RSTP",
            shortLabel = "VLAN/STP",
            descriptionRu = "Транки, Native VLAN, защита BPDU Guard и предотвращение петель L2",
            linkedProtocolId = "proto_eth_8021q"
        ),
        TopicNode(
            id = "top_cidr_vlsm",
            domain = NetworkDomain.SUBNETTING_IP,
            tier = 1,
            titleRu = "CIDR, VLSM и /31 P2P",
            shortLabel = "CIDR/VLSM",
            descriptionRu = "Маски подсетей, адресация RFC 1918/6598 и точечные линки RFC 3021",
            linkedProtocolId = "proto_ipv4"
        ),
        TopicNode(
            id = "top_ospf_core",
            domain = NetworkDomain.ROUTING_L3,
            tier = 1,
            titleRu = "OSPF и петли L3",
            shortLabel = "OSPF/L3",
            descriptionRu = "Состояния соседства OSPF, проверка MTU в ExStart, LSA и TTL loops",
            linkedProtocolId = "proto_ospfv2"
        ),
        TopicNode(
            id = "top_nac_ports",
            domain = NetworkDomain.SECURITY_VPN,
            tier = 1,
            titleRu = "802.1X, MAB и DDoS-гигиена",
            shortLabel = "NAC/DNS",
            descriptionRu = "Портовая аутентификация, защита открытых DNS-резолверов и BCP 38"
        ),
        TopicNode(
            id = "top_dns_tcp",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            tier = 1,
            titleRu = "TCP/Сокеты и шифрованный DNS",
            shortLabel = "TCP/DoH",
            descriptionRu = "Анализ состояний ss (SYN-RECV), DoT (853) и DoH (443)",
            linkedProtocolId = "proto_tcp"
        ),

        // Tier 2: Боевой NetOps
        TopicNode(
            id = "top_lacp_mtu",
            domain = NetworkDomain.SWITCHING_L2,
            tier = 2,
            titleRu = "LACP, CAM и Jumbo MTU",
            shortLabel = "LACP/MTU",
            descriptionRu = "Агрегация 802.3ad, MAC flapping, multicast snooping и сквозной Jumbo MTU",
            prerequisites = listOf("top_vlan_stp"),
            linkedProtocolId = "proto_eth_8021q"
        ),
        TopicNode(
            id = "top_ipv6_nat",
            domain = NetworkDomain.SUBNETTING_IP,
            tier = 2,
            titleRu = "IPv6 SLAAC/ULA и Conntrack",
            shortLabel = "IPv6/NAT",
            descriptionRu = "NDP Router Advertisement, префиксы ULA fc00::/7, PMTUD и таблица nf_conntrack",
            prerequisites = listOf("top_cidr_vlsm"),
            linkedProtocolId = "proto_ipv6"
        ),
        TopicNode(
            id = "top_bgp_ops",
            domain = NetworkDomain.ROUTING_L3,
            tier = 2,
            titleRu = "BGP Best Path, iBGP и BFD",
            shortLabel = "BGP/BFD",
            descriptionRu = "LocalPref, Route Reflectors, отладка Active state и субсекундный BFD",
            prerequisites = listOf("top_ospf_core"),
            linkedProtocolId = "proto_bgp4"
        ),
        TopicNode(
            id = "top_vpn_wireguard",
            domain = NetworkDomain.SECURITY_VPN,
            tier = 2,
            titleRu = "WireGuard и IPsec NAT-T",
            shortLabel = "VPN/WG",
            descriptionRu = "Cryptokey Routing (AllowedIPs), инкапсуляция ESP в UDP/4500 и IKEv2"
        ),
        TopicNode(
            id = "top_vxlan_base",
            domain = NetworkDomain.OVERLAY_CLOUD,
            tier = 2,
            titleRu = "VXLAN Underlay и VNI",
            shortLabel = "VXLAN",
            descriptionRu = "Оверхед инкапсуляции +50B, настройка VTEP и сопоставление VNI",
            prerequisites = listOf("top_lacp_mtu", "top_ospf_core"),
            linkedProtocolId = "proto_vxlan"
        ),
        TopicNode(
            id = "top_quic_tls",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            tier = 2,
            titleRu = "HTTP/3 QUIC и TLS 1.3",
            shortLabel = "QUIC/TLS",
            descriptionRu = "Транспорт UDP/443, Happy Eyeballs и ускоренное рукопожатие 1-RTT/0-RTT",
            prerequisites = listOf("top_dns_tcp"),
            linkedProtocolId = "proto_quic"
        ),

        // Tier 3: Современный стек и архитектура
        TopicNode(
            id = "top_bgp_evpn",
            domain = NetworkDomain.OVERLAY_CLOUD,
            tier = 3,
            titleRu = "BGP EVPN, eBPF/Cilium и FW",
            shortLabel = "EVPN/eBPF",
            descriptionRu = "Маршруты EVPN Type-2/Type-5, Hubble/Cilium policy drops и асимметрия на FW",
            prerequisites = listOf("top_vxlan_base", "top_bgp_ops"),
            linkedProtocolId = "proto_vxlan"
        ),
        TopicNode(
            id = "top_ecmp_clos",
            domain = NetworkDomain.ROUTING_L3,
            tier = 3,
            titleRu = "Clos ECMP и Anti-Polarization",
            shortLabel = "Clos/ECMP",
            descriptionRu = "5-tuple flow hashing, выравнивание нагрузки в Spine-Leaf фабриках",
            prerequisites = listOf("top_bgp_ops"),
            linkedProtocolId = "proto_ipv6"
        ),
        TopicNode(
            id = "top_rpki_urpf",
            domain = NetworkDomain.SECURITY_VPN,
            tier = 3,
            titleRu = "BGP RPKI (ROV) и uRPF",
            shortLabel = "RPKI/uRPF",
            descriptionRu = "Валидация ROA, защита от BGP Hijacking и Loose vs Strict uRPF",
            prerequisites = listOf("top_bgp_ops", "top_vpn_wireguard"),
            linkedProtocolId = "proto_bgp4"
        ),
        TopicNode(
            id = "top_telemetry_srv6",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            tier = 3,
            titleRu = "DNSSEC, gNMI и SRv6",
            shortLabel = "gNMI/SRv6",
            descriptionRu = "Потоковая телеметрия OpenConfig, зависимость DNSSEC от NTP и Segment Routing",
            prerequisites = listOf("top_quic_tls"),
            linkedProtocolId = "proto_quic"
        )
    )

    fun findTopic(topicId: String): TopicNode? = topics.firstOrNull { it.id == topicId }
}
