package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.NodeConfigRequirement
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective

object TopologyChallengeBank {

    val topologyQuestions: List<ChallengeQuestion> = listOf(
        ChallengeQuestion(
            id = "topo_l2_stp_loop",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_stp",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 1,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_removing_an_l2_loop_in_a_switching),
            scenario = AppText.get(R.string.topology_tasks_the_switches_sw_core_sw_leaf1_and_sw_leaf2),
            topologyGraph = TopologyGraph(
                id = "g_stp_loop",
                title = "L2 Ring Storm",
                nodes = listOf(
                    TopologyNodeSpec(
                        "sw_core", "SW-CORE", "Dist Root", TopologyNodeType.SWITCH, 0.50f, 0.20f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.0.1/24", vlanId = 10, stpPriority = 4096)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf1", "SW-LEAF1", "Access 10", TopologyNodeType.SWITCH, 0.20f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.0.11/24", vlanId = 10, stpPriority = 32768)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf2", "SW-LEAF2", "Access 20", TopologyNodeType.SWITCH, 0.80f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.0.12/24", vlanId = 20, stpPriority = 32768)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "sw_core", "sw_leaf1", "10G Po1", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "sw_core", "sw_leaf2", "10G Po2", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "sw_leaf1", "sw_leaf2", "1G Access", 50, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "sw_leaf1",
                targetNodeId = "sw_core",
                requiredReachablePairs = listOf("sw_leaf2" to "sw_core"),
                forbidCycles = true,
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_tap_the_extra_link_between_sw_leaf1_and_sw)
            ),
            postMortem = AppText.get(R.string.topology_tasks_in_an_l2_domain_without_routing_a_closed),
            standardRef = "IEEE 802.1w • RSTP Loop-Free Tree"
        ),

        ChallengeQuestion(
            id = "topo_cfg_stp_root_and_loop",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_stp",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_rstp_root_bridge_election_and_opening_the),
            scenario = AppText.get(R.string.topology_tasks_after_the_access_switch_sw_leaf2_was),
            topologyGraph = TopologyGraph(
                id = "g_stp_root_cfg",
                title = "STP Priority Hijack",
                nodes = listOf(
                    TopologyNodeSpec(
                        "sw_core", "SW-CORE", "Core Agg", TopologyNodeType.SWITCH, 0.50f, 0.18f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.1/24", vlanId = 100, stpPriority = 32768)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf1", "SW-LEAF1", "Rack 1", TopologyNodeType.SWITCH, 0.20f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.11/24", vlanId = 100, stpPriority = 32768)
                    ),
                    TopologyNodeSpec(
                        "sw_leaf2", "SW-LEAF2", "Rack 2", TopologyNodeType.SWITCH, 0.80f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.12/24", vlanId = 100, stpPriority = 4096)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "sw_core", "sw_leaf1", "10G Up1", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "sw_core", "sw_leaf2", "10G Up2", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "sw_leaf1", "sw_leaf2", "1G Access", 40, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "sw_leaf1",
                targetNodeId = "sw_core",
                requiredReachablePairs = listOf("sw_leaf2" to "sw_core"),
                forbidCycles = true,
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("sw_core", "stpPriority", "4096", AppText.get(R.string.topology_tasks_sw_core_make_it_the_root_bridge_the_best)),
                    NodeConfigRequirement("sw_leaf2", "stpPriority", "32768", AppText.get(R.string.topology_tasks_sw_leaf2_restore_the_default_stp_priority))
                ),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_select_sw_core_and_sw_leaf2_in_the)
            ),
            postMortem = AppText.get(R.string.topology_tasks_in_stp_rstp_the_switch_with_the_lowest),
            standardRef = "IEEE 802.1w • STP Root Guard & Priority"
        ),

        ChallengeQuestion(
            id = "topo_clos_n1_redundancy",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ecmp_clos",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_n_1_redundancy_in_a_spine_leaf_fabric),
            scenario = AppText.get(R.string.topology_tasks_in_a_clos_fabric_the_server_racks_leaf_1),
            topologyGraph = TopologyGraph(
                id = "g_clos_n1",
                title = "Clos Spine-Leaf",
                nodes = listOf(
                    TopologyNodeSpec(
                        "spine1", "SPINE-1", "Core ECMP", TopologyNodeType.ROUTER, 0.34f, 0.22f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.0.1/32", bgpAsn = 65100, mtu = 9216)
                    ),
                    TopologyNodeSpec(
                        "spine2", "SPINE-2", "Core ECMP", TopologyNodeType.ROUTER, 0.66f, 0.22f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.0.2/32", bgpAsn = 65100, mtu = 9216)
                    ),
                    TopologyNodeSpec(
                        "leaf1", "LEAF-1", "Rack A", TopologyNodeType.SWITCH, 0.18f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.1.1/32", bgpAsn = 65101, mtu = 9216)
                    ),
                    TopologyNodeSpec(
                        "leaf2", "LEAF-2", "Rack B", TopologyNodeType.SWITCH, 0.82f, 0.76f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.1.2/32", bgpAsn = 65102, mtu = 9216)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "leaf1", "spine1", "100G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "spine1", "leaf2", "100G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "spine2", "leaf2", "100G", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "leaf1",
                targetNodeId = "leaf2",
                minLinkDisjointPaths = 2,
                maxActiveLinks = 4,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_turn_on_the_connect_mode_and_run_an_uplink)
            ),
            postMortem = AppText.get(R.string.topology_tasks_in_a_spine_leaf_architecture_every_leaf),
            standardRef = "RFC 7938 • BGP in Data Centers (Clos)"
        ),

        ChallengeQuestion(
            id = "topo_cfg_vxlan_mtu",
            domain = NetworkDomain.OVERLAY_CLOUD,
            topicId = "top_vxlan_base",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_vxlan_underlay_mtu_and_bringing_a_node_up),
            scenario = AppText.get(R.string.topology_tasks_l2vpn_connectivity_over_vxlan_qinq_is_lost),
            topologyGraph = TopologyGraph(
                id = "g_vxlan_mtu",
                title = "VXLAN Underlay Fabric",
                nodes = listOf(
                    TopologyNodeSpec(
                        "ce1", "CE-Branch", "LAN 10.10.0.0/24", TopologyNodeType.CLIENT, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.1/24", vlanId = 100, mtu = 1500)
                    ),
                    TopologyNodeSpec(
                        "pe1", "PE-Metro", "VTEP 1", TopologyNodeType.ROUTER, 0.42f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(
                            managementIp = "172.16.0.1/32",
                            mtu = 1522,
                            bgpAsn = 65200,
                            customSettings = mapOf("vni" to "10500")
                        )
                    ),
                    TopologyNodeSpec(
                        "p_core", "P-Core", "MPLS Transit", TopologyNodeType.ROUTER, 0.66f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "172.16.0.254/32", mtu = 9216, bgpAsn = 65200)
                    ),
                    TopologyNodeSpec(
                        "pe2", "PE-2", "VTEP 2", TopologyNodeType.ROUTER, 0.88f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(
                            managementIp = "172.16.0.2/32",
                            mtu = 9000,
                            bgpAsn = 65200,
                            adminUp = false,
                            customSettings = mapOf("vni" to "10200")
                        )
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "ce1", "pe1", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "pe1", "p_core", "100G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "p_core", "pe2", "100G", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "ce1",
                targetNodeId = "pe2",
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("pe1", "mtu", ">=1600", AppText.get(R.string.topology_tasks_pe_metro_raise_the_underlay_mtu_for_vxlan)),
                    NodeConfigRequirement("pe2", "adminUp", "true", AppText.get(R.string.topology_tasks_pe_2_enable_the_port_forwarding)),
                    NodeConfigRequirement("pe2", "vni", "10500", AppText.get(R.string.topology_tasks_pe_2_match_the_vni_with_the_reference))
                ),
                allowAddLink = false,
                allowToggleLink = false,
                allowDeleteLink = false,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_tap_pe_metro_set_mtu_1600_or_9000_and_pe_2)
            ),
            postMortem = AppText.get(R.string.topology_tasks_vxlan_adds_50_54_bytes_of_outer_header_on),
            standardRef = "RFC 7348 • VXLAN Underlay MTU & VNI"
        ),

        ChallengeQuestion(
            id = "topo_dmz_firewall_chokepoint",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_acl_firewall",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_removing_a_path_around_the_dmz_firewall),
            scenario = AppText.get(R.string.topology_tasks_a_security_audit_has_found_an_unauthorized),
            topologyGraph = TopologyGraph(
                id = "g_dmz_bypass",
                title = "DMZ Security Enforcement",
                nodes = listOf(
                    TopologyNodeSpec(
                        "wan", "Edge-WAN", "Untrusted", TopologyNodeType.CLOUD, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "198.51.100.1/30", bgpAsn = 65001)
                    ),
                    TopologyNodeSpec(
                        "r_border", "Border-RTR", "AS65010", TopologyNodeType.ROUTER, 0.38f, 0.26f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.1.1/30", bgpAsn = 65010)
                    ),
                    TopologyNodeSpec(
                        "fw", "DMZ-NGFW", "Stateful FW", TopologyNodeType.FIREWALL, 0.55f, 0.72f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.0.2.1/24", firewallPolicy = "ALLOW_ALL")
                    ),
                    TopologyNodeSpec(
                        "db", "Prod-DB", "10.90.5.10", TopologyNodeType.SERVER, 0.86f, 0.48f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.90.5.10/24", vlanId = 90)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "wan", "r_border", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "r_border", "fw", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "fw", "db", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l4", "r_border", "db", "10G VLAN 99", 5, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "wan",
                targetNodeId = "db",
                requiredIntermediateNodeId = "fw",
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("fw", "firewallPolicy", "STRICT_DMZ", AppText.get(R.string.topology_tasks_dmz_ngfw_enable_the_strict_dmz_profile))
                ),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_disable_the_direct_link_border_rtr_prod_db)
            ),
            postMortem = AppText.get(R.string.topology_tasks_shadow_transit_links_around_a_firewall),
            standardRef = "NIST SP 800-41 • Firewall Architecture"
        ),

        ChallengeQuestion(
            id = "topo_cfg_ospf_area_bgp_branch",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ospf_core",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_matching_ospf_area_0_and_the_bgp_as_when),
            scenario = AppText.get(R.string.topology_tasks_the_new_router_branch_rtr_the_dedicated),
            topologyGraph = TopologyGraph(
                id = "g_ospf_cfg_fix",
                title = "OSPF/BGP Provisioning",
                nodes = listOf(
                    TopologyNodeSpec(
                        "hq_srv", "HQ-Core-App", "10.50.0.10", TopologyNodeType.SERVER, 0.16f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.50.0.10/24", vlanId = 50)
                    ),
                    TopologyNodeSpec(
                        "core_rtr", "Core-RTR", "Backbone / AS65010", TopologyNodeType.ROUTER, 0.50f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.0.1/32", ospfArea = 0, bgpAsn = 65010, mtu = 1500)
                    ),
                    TopologyNodeSpec(
                        "branch_rtr", "Branch-RTR", "Branch WAN", TopologyNodeType.ROUTER, 0.84f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.255.2.1/32", ospfArea = 10, bgpAsn = 65099, mtu = 1500)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "hq_srv", "core_rtr", "10G", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "core_rtr", "branch_rtr", "1G WAN", 20, TopologyLinkStatus.DOWN)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "hq_srv",
                targetNodeId = "branch_rtr",
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement("branch_rtr", "ospfArea", "0", AppText.get(R.string.topology_tasks_branch_rtr_match_the_ospf_area_with_the)),
                    NodeConfigRequirement("branch_rtr", "bgpAsn", "65020", AppText.get(R.string.topology_tasks_branch_rtr_set_the_dedicated_branch_as))
                ),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = false,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_set_the_link_core_rtr_branch_rtr_to_up_and)
            ),
            postMortem = AppText.get(R.string.topology_tasks_for_an_ospf_adjacency_the_area_id_must),
            standardRef = "RFC 2328 / RFC 4271 • OSPF & eBGP Provisioning"
        ),

        ChallengeQuestion(
            id = "topo_bgp_corrupt_failover",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_bgp_ops",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_emergency_bgp_switchover_from_a_failed),
            scenario = AppText.get(R.string.topology_tasks_the_node_bgp_core2_has_failed_fail_and_cut),
            topologyGraph = TopologyGraph(
                id = "g_bgp_failover",
                title = "BGP Core Failover",
                nodes = listOf(
                    TopologyNodeSpec(
                        "dc_a", AppText.get(R.string.topology_tasks_dc_a), "10.10.0.0/16", TopologyNodeType.CLIENT, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.10.0.1/16", bgpAsn = 65001)
                    ),
                    TopologyNodeSpec(
                        "r_dead", "BGP-Core2", "Down / Hardware", TopologyNodeType.ROUTER, 0.50f, 0.22f, HopStatus.FAIL,
                        config = TopologyDeviceConfig(managementIp = "172.16.10.2/32", bgpAsn = 65010, adminUp = false)
                    ),
                    TopologyNodeSpec(
                        "r_bak", "BGP-Reserve", "Standby AS", TopologyNodeType.ROUTER, 0.50f, 0.78f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "172.16.10.3/32", bgpAsn = 65011, adminUp = true)
                    ),
                    TopologyNodeSpec(
                        "dc_b", AppText.get(R.string.topology_tasks_dc_b), "10.20.0.0/16", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.20.0.1/16", bgpAsn = 65002)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "dc_a", "r_dead", "10G Main", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "r_dead", "dc_b", "10G Main", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "dc_a", "r_bak", "10G Backup", 30, TopologyLinkStatus.DOWN),
                    TopologyLinkSpec("l4", "r_bak", "dc_b", "10G Backup", 30, TopologyLinkStatus.DOWN)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "dc_a",
                targetNodeId = "dc_b",
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = false,
                hintRu = AppText.get(R.string.topology_tasks_tap_both_disabled_down_backup_links)
            ),
            postMortem = AppText.get(R.string.topology_tasks_when_a_transit_bgp_ospf_router_fails),
            standardRef = "RFC 4271 / RFC 5880 • BFD Failover"
        ),

        ChallengeQuestion(
            id = "topo_compromised_host_isolation",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_nac_ports",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_quarantine_of_a_compromised_host_nac),
            scenario = AppText.get(R.string.topology_tasks_the_server_core_auth_has_recorded_abnormal),
            topologyGraph = TopologyGraph(
                id = "g_nac_quarantine",
                title = "Incident Containment",
                nodes = listOf(
                    TopologyNodeSpec(
                        "host_bad", "Host-B", "Workstation", TopologyNodeType.CLIENT, 0.16f, 0.24f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.30.0.45/24", vlanId = 30)
                    ),
                    TopologyNodeSpec(
                        "host_ok", "Admin-WS", "Trusted 802.1X", TopologyNodeType.CLIENT, 0.16f, 0.78f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.30.0.10/24", vlanId = 30)
                    ),
                    TopologyNodeSpec(
                        "sw_dist", "Dist-SW", "VLAN 30", TopologyNodeType.SWITCH, 0.52f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.30.0.2/24", vlanId = 30)
                    ),
                    TopologyNodeSpec(
                        "srv_auth", "Core-Auth", "Radius/AD", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.90.0.5/24", vlanId = 90)
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "host_bad", "sw_dist", "Gi1/0/5", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "host_ok", "sw_dist", "Gi1/0/8", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l3", "sw_dist", "srv_auth", "10G Trunk", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                requiredReachablePairs = listOf("host_ok" to "srv_auth"),
                forbiddenReachablePairs = listOf("host_bad" to "srv_auth", "host_bad" to "host_ok"),
                allowAddLink = false,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_disable_the_link_from_host_b_to_dist_sw_or)
            ),
            postMortem = AppText.get(R.string.topology_tasks_fast_containment_of_an_incident_needs_a),
            standardRef = "IEEE 802.1X • Dynamic Quarantine"
        ),

        ChallengeQuestion(
            id = "topo_wireguard_branch_hub",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_vpn_wireguard",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_connecting_a_branch_strictly_through_a_vpn),
            scenario = AppText.get(R.string.topology_tasks_the_new_branch_branch_siberia_must_get),
            topologyGraph = TopologyGraph(
                id = "g_wg_hub",
                title = "WireGuard Branch Integration",
                nodes = listOf(
                    TopologyNodeSpec(
                        "branch", "Branch-Siberia", "10.40.0.0/24", TopologyNodeType.CLIENT, 0.14f, 0.52f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.40.0.1/24", mtu = 1420)
                    ),
                    TopologyNodeSpec(
                        "wg_hub", "WG-Hub-HQ", "wg0 :51820", TopologyNodeType.FIREWALL, 0.50f, 0.52f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.8.0.1/24", mtu = 1420, firewallPolicy = "WG_CRYPTOKEY")
                    ),
                    TopologyNodeSpec(
                        "hq_erp", "HQ-ERP", "10.99.0.10", TopologyNodeType.SERVER, 0.86f, 0.52f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.99.0.10/24")
                    )
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "wg_hub", "hq_erp", "10G Corp", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "branch",
                targetNodeId = "hq_erp",
                requiredIntermediateNodeId = "wg_hub",
                forbiddenActiveLinks = listOf("branch" to "hq_erp"),
                maxActiveLinks = 2,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                hintRu = AppText.get(R.string.topology_tasks_tap_connect_then_branch_siberia_and_wg_hub)
            ),
            postMortem = AppText.get(R.string.topology_tasks_hub_and_spoke_with_traffic_control_on_the),
            standardRef = "WireGuard Cryptokey Routing"
        ),

        ChallengeQuestion(
            id = "topo_srv6_ring_resilience",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_mpls_sr",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_closing_the_backup_data_center_ring_n_1),
            scenario = AppText.get(R.string.topology_tasks_the_inter_site_ring_of_4_srv6_nodes_is),
            topologyGraph = TopologyGraph(
                id = "g_srv6_ring",
                title = "Backbone Ring Resilience",
                nodes = listOf(
                    TopologyNodeSpec("dc1", "DC-West", "SRv6 Locator ::1", TopologyNodeType.ROUTER, 0.22f, 0.24f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:1::1/48", mtu = 9216)),
                    TopologyNodeSpec("dc2", "DC-East", "SRv6 Locator ::2", TopologyNodeType.ROUTER, 0.78f, 0.24f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:2::1/48", mtu = 9216)),
                    TopologyNodeSpec("dc3", "DC-South", "SRv6 Locator ::3", TopologyNodeType.ROUTER, 0.78f, 0.78f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:3::1/48", mtu = 9216)),
                    TopologyNodeSpec("dc4", "DC-Core4", "SRv6 Locator ::4", TopologyNodeType.ROUTER, 0.22f, 0.78f, HopStatus.OK, config = TopologyDeviceConfig(managementIp = "2001:db8:4::1/48", mtu = 9216))
                ),
                links = listOf(
                    TopologyLinkSpec("l1", "dc1", "dc2", "100G North", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l2", "dc2", "dc3", "100G East", 10, TopologyLinkStatus.DOWN),
                    TopologyLinkSpec("l3", "dc3", "dc4", "100G South", 10, TopologyLinkStatus.UP),
                    TopologyLinkSpec("l4", "dc4", "dc1", "100G West", 10, TopologyLinkStatus.UP)
                )
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "dc1",
                targetNodeId = "dc3",
                requiredReachablePairs = listOf("dc2" to "dc4"),
                minLinkDisjointPaths = 2,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = false,
                hintRu = AppText.get(R.string.topology_tasks_enable_up_the_backbone_link_dc_east_dc)
            ),
            postMortem = AppText.get(R.string.topology_tasks_a_ring_or_partial_mesh_with_two),
            standardRef = "RFC 8986 / TI-LFA • Backbone Resilience"
        ),

        ChallengeQuestion(
            id = "topo_build_dmz_from_scratch",
            domain = NetworkDomain.SECURITY_VPN,
            topicId = "top_acl_firewall",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 2,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_built_from_scratch_a_dmz_perimeter_with),
            scenario = AppText.get(R.string.topology_tasks_the_diagram_has_only_the_external_isp_wan),
            topologyGraph = TopologyGraph(
                id = "g_build_dmz_scratch",
                title = "Greenfield DMZ Perimeter",
                nodes = listOf(
                    TopologyNodeSpec(
                        "wan_in", "ISP-WAN", "Untrusted Uplink", TopologyNodeType.CLOUD, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "203.0.113.1/30", bgpAsn = 65001)
                    ),
                    TopologyNodeSpec(
                        "fin_srv", "Fin-Core", "10.80.0.10/24", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.80.0.10/24", vlanId = 80)
                    )
                ),
                links = emptyList()
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "wan_in",
                targetNodeId = "fin_srv",
                minNodeCountByType = mapOf(
                    TopologyNodeType.ROUTER to 1,
                    TopologyNodeType.FIREWALL to 1
                ),
                requiredIntermediateNodeId = "TYPE:FIREWALL",
                forbiddenActiveLinks = listOf("wan_in" to "fin_srv"),
                requireAllNodesConnected = true,
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement(
                        nodeId = "ANY:FIREWALL",
                        fieldKey = "firewallPolicy",
                        expectedValue = "STRICT_DMZ",
                        descriptionRu = AppText.get(R.string.topology_tasks_enable_the_strict_dmz_policy_on_the)
                    )
                ),
                allowAddNode = true,
                allowDeleteNode = true,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_add_a_router_and_a_firewall_to_the_diagram)
            ),
            postMortem = AppText.get(R.string.topology_tasks_a_layered_perimeter_separates_border),
            standardRef = "NIST SP 800-41 • Greenfield DMZ Design"
        ),

        ChallengeQuestion(
            id = "topo_build_campus_tree_scratch",
            domain = NetworkDomain.SWITCHING_L2,
            topicId = "top_stp",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 1,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_built_from_scratch_a_loop_free_l2_campus),
            scenario = AppText.get(R.string.topology_tasks_two_departments_floor_1_and_floor_2_must),
            topologyGraph = TopologyGraph(
                id = "g_build_campus_l2",
                title = "Campus L2 Hierarchy",
                nodes = listOf(
                    TopologyNodeSpec("fl1", "Floor-1", "VLAN 10", TopologyNodeType.CLIENT, 0.16f, 0.26f, HopStatus.OK),
                    TopologyNodeSpec("fl2", "Floor-2", "VLAN 10", TopologyNodeType.CLIENT, 0.16f, 0.76f, HopStatus.OK),
                    TopologyNodeSpec("nas", "Corp-NAS", "Storage", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK)
                ),
                links = emptyList()
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "fl1",
                targetNodeId = "nas",
                requiredReachablePairs = listOf("fl2" to "nas"),
                forbidCycles = true,
                requireAllNodesConnected = true,
                minNodeCountByType = mapOf(TopologyNodeType.SWITCH to 2),
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement(
                        nodeId = "ANY:SWITCH",
                        fieldKey = "stpPriority",
                        expectedValue = "4096",
                        descriptionRu = AppText.get(R.string.topology_tasks_make_at_least_one_core_switch_the_root)
                    )
                ),
                allowAddNode = true,
                allowDeleteNode = true,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_add_2_switches_for_example_core_sw_and)
            ),
            postMortem = AppText.get(R.string.topology_tasks_a_tree_hierarchy_access_distribution_core),
            standardRef = "IEEE 802.1Q / 802.1w • Campus Switching Design"
        ),

        ChallengeQuestion(
            id = "topo_build_dual_core_jumbo_scratch",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_ecmp_clos",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = 3,
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = AppText.get(R.string.topology_tasks_built_from_scratch_a_fault_tolerant_n_1),
            scenario = AppText.get(R.string.topology_tasks_design_a_fault_tolerant_transport_fabric),
            topologyGraph = TopologyGraph(
                id = "g_build_dual_core",
                title = "NVMe-oF N+1 Fabric",
                nodes = listOf(
                    TopologyNodeSpec(
                        "app_n", "App-Node", "RoCEv2 Initiator", TopologyNodeType.CLIENT, 0.14f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.50.1.10/24", mtu = 9000)
                    ),
                    TopologyNodeSpec(
                        "nvme_t", "NVMe-Target", "Storage Array", TopologyNodeType.SERVER, 0.86f, 0.50f, HopStatus.OK,
                        config = TopologyDeviceConfig(managementIp = "10.50.2.10/24", mtu = 9000)
                    )
                ),
                links = emptyList()
            ),
            topologyObjective = TopologyObjective(
                sourceNodeId = "app_n",
                targetNodeId = "nvme_t",
                minLinkDisjointPaths = 2,
                maxPathCost = 30,
                forbiddenActiveLinks = listOf("app_n" to "nvme_t"),
                minNodeCountByType = mapOf(TopologyNodeType.ROUTER to 2),
                requireAllNodesConnected = true,
                requiredNodeConfigs = listOf(
                    NodeConfigRequirement(
                        nodeId = "ALL:ROUTER",
                        fieldKey = "mtu",
                        expectedValue = ">=9000",
                        descriptionRu = AppText.get(R.string.topology_tasks_enable_jumbo_frames_mtu_9000_on_all_fabric)
                    )
                ),
                allowAddNode = true,
                allowDeleteNode = true,
                allowAddLink = true,
                allowToggleLink = true,
                allowDeleteLink = true,
                allowEditNodeConfig = true,
                hintRu = AppText.get(R.string.topology_tasks_add_2_routers_the_upper_and_lower_ecmp)
            ),
            postMortem = AppText.get(R.string.topology_tasks_storage_traffic_nvme_of_iscsi_needs_two),
            standardRef = "RFC 7938 • High-Throughput Dual-Plane ECMP"
        )
    )
}

