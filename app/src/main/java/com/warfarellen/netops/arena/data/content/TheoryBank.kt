package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain

/**
 * Reference articles about what is inside network devices: switch, router, multilayer switch, firewall and load
 * balancer. Protocol theory lives in the lessons ([BuiltInContent]).
 */
object TheoryBank {

    val articles: List<ManualArticle> = listOf(
        // =========================================================================
        // THEORY_DEVICE: Устройство сетевого оборудования (ASIC, CPU, NGFW, LB)
        // =========================================================================
        ManualArticle(
            id = "th_dev_switch_asic",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_ethernet_arp",
            section = ManualSection.THEORY_DEVICE,
            title = AppText.get(R.string.theory_articles_inside_an_l2_switch_phy_parser_cam_and_mmu),
            summary = AppText.get(R.string.theory_articles_a_modern_switch_is_split_into_a_hardware),
            cliSnippet = AppText.get(R.string.theory_articles_rx_phy_serdes_ingress_parser_pacl_cam_128k).trimIndent(),
            keyPoints = listOf(
                AppText.get(R.string.theory_articles_cut_through_starts_sending_as_soon_as_it),
                AppText.get(R.string.theory_articles_cam_keeps_exact_binary_matches_mac_vlan),
                AppText.get(R.string.theory_articles_overflow_of_the_shared_mmu_buffer_a)
            ),
            sources = listOf(
                "Cisco / Arista Campus & DC Switch Architecture Whitepapers",
                "IEEE 802.1Qbb / 802.1AX — Priority Flow Control & Link Aggregation"
            ),
            anatomyScenarioId = "sw_unicast_fast"
        ),
        ManualArticle(
            id = "th_dev_router_cef",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ip_forwarding",
            section = ManualSection.THEORY_DEVICE,
            title = AppText.get(R.string.theory_articles_router_architecture_rib_fib_adjacency),
            summary = AppText.get(R.string.theory_articles_a_router_separates_calculating_routes_from),
            cliSnippet = AppText.get(R.string.theory_articles_rx_nic_acl_urpf_nat_tcam_fib_adjacency_ttl).trimIndent(),
            keyPoints = listOf(
                AppText.get(R.string.theory_articles_if_traceroute_shows_a_high_rtt_or_on_an),
                AppText.get(R.string.theory_articles_an_incomplete_adjacency_glean_makes_the),
                AppText.get(R.string.theory_articles_border_wan_routers_use_deep_buffers_and)
            ),
            sources = listOf(
                "Cisco Express Forwarding (CEF) Architecture & Punt/Inject Pipeline",
                "RFC 6192 — Protecting the Router Control Plane (CoPP)"
            ),
            anatomyScenarioId = "rtr_arp_punt"
        ),
        ManualArticle(
            id = "th_dev_mls_fabric",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            section = ManualSection.THEORY_DEVICE,
            title = AppText.get(R.string.theory_articles_l3_switch_mls_and_clos_fabric_asic_svi),
            summary = AppText.get(R.string.theory_articles_a_multilayer_switch_mls_leaf_spine_asic),
            cliSnippet = AppText.get(R.string.theory_articles_qsfp28_100g_my_mac_svi_5_tuple_hash).trimIndent(),
            keyPoints = listOf(
                AppText.get(R.string.theory_articles_for_ecmp_and_lacp_different_hash_seeds_at),
                AppText.get(R.string.theory_articles_vxlan_encapsulation_adds_exactly_50_bytes),
                AppText.get(R.string.theory_articles_an_anycast_gateway_in_bgp_evpn_lets_all)
            ),
            sources = listOf(
                "RFC 7348 — Virtual eXtensible Local Area Network (VXLAN)",
                "RFC 7432 / RFC 8365 — BGP MPLS/NVO EVPN Architecture"
            ),
            anatomyScenarioId = "mls_vxlan_encap"
        ),
        ManualArticle(
            id = "th_dev_ngfw_lb",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_acl_firewall",
            section = ManualSection.THEORY_DEVICE,
            title = AppText.get(R.string.theory_articles_architecture_of_a_stateful_ngfw_and_l4_l7),
            summary = AppText.get(R.string.theory_articles_unlike_a_stateless_router_a_firewall_ngfw),
            cliSnippet = AppText.get(R.string.theory_articles_check_the_connection_table_and_conntrack).trimIndent(),
            keyPoints = listOf(
                AppText.get(R.string.theory_articles_in_l4_dsr_direct_server_return_the_load),
                AppText.get(R.string.theory_articles_overflow_of_nf_conntrack_max_silently),
                AppText.get(R.string.theory_articles_a_stateful_ha_pair_active_standby_or_state)
            ),
            sources = listOf(
                "Linux Netfilter / nftables Conntrack & eBPF XDP Documentation",
                "Google Maglev — A Fast and Reliable Software Network Load Balancer (NSDI)"
            ),
            anatomyScenarioId = "sw_acl_drop"
        )
    )
}
