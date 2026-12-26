package com.warfarellen.netops.arena.engine.anatomy

import com.warfarellen.netops.arena.model.AppText


interface DeviceAnatomyContract {
    fun getAllArchitectures(): List<DeviceArchitectureSpec>
    fun getArchitecture(type: DeviceArchitectureType): DeviceArchitectureSpec
    fun findScenarioById(scenarioId: String): Pair<DeviceArchitectureSpec, PacketTraversalScenario>?
    fun summarizeStep(
        architecture: DeviceArchitectureSpec,
        scenario: PacketTraversalScenario,
        stepIndex: Int
    ): TraversalSummary
    fun formatLatency(totalNs: Int): String
}

class ModularDeviceAnatomyEngine : DeviceAnatomyContract {

    private val architectures: List<DeviceArchitectureSpec> = listOf(
        buildSwitchL2Architecture(),
        buildRouterL3Architecture(),
        buildMultilayerSwitchArchitecture()
    )

    override fun getAllArchitectures(): List<DeviceArchitectureSpec> = architectures

    override fun getArchitecture(type: DeviceArchitectureType): DeviceArchitectureSpec =
        architectures.first { it.type == type }

    override fun findScenarioById(scenarioId: String): Pair<DeviceArchitectureSpec, PacketTraversalScenario>? {
        for (arch in architectures) {
            val found = arch.scenarios.firstOrNull { it.id == scenarioId }
            if (found != null) return arch to found
        }
        return null
    }

    override fun summarizeStep(
        architecture: DeviceArchitectureSpec,
        scenario: PacketTraversalScenario,
        stepIndex: Int
    ): TraversalSummary {
        val clamped = stepIndex.coerceIn(0, (scenario.steps.size - 1).coerceAtLeast(0))
        val slice = scenario.steps.take(clamped + 1)
        val visited = slice.map { it.componentId }.toSet()
        val busKeys = mutableSetOf<Pair<String, String>>()
        for (i in 0 until slice.lastIndex) {
            val a = slice[i].componentId
            val b = slice[i + 1].componentId
            busKeys.add(a to b)
            busKeys.add(b to a)
        }
        val cpuIds = architecture.components
            .filter { it.plane == HardwarePlane.CONTROL_PLANE }
            .map { it.id }
            .toSet()

        return TraversalSummary(
            currentStep = slice.last(),
            visitedComponentIds = visited,
            traversedBusKeys = busKeys,
            cumulativeLatencyNs = slice.sumOf { it.stepLatencyNs },
            usesControlPlaneCpu = slice.any { it.componentId in cpuIds }
        )
    }

    override fun formatLatency(totalNs: Int): String {
        return if (totalNs >= 1_000) {
            val us = totalNs / 1_000.0
            String.format(java.util.Locale.US, AppText.get(R.string.device_1f_s), us)
        } else {
            AppText.get(R.string.device_ns, totalNs)
        }
    }

    private fun buildSwitchL2Architecture(): DeviceArchitectureSpec {
        val components = listOf(
            HardwareComponentSpec(
                id = "sw_copp",
                shortTitle = "CoPP Limiter",
                fullTitle = "Control Plane Policing (CoPP) & Punt Queue",
                memoryChipLabel = "Hw Rate-Limit",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.27f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_protects_the_processor_from_overload_arp),
                telemetryMetricRu = "Punt Drop: 0 pps • Limit: 2000 pps",
                latencyNsLabel = AppText.get(R.string.device_1_2_s)
            ),
            HardwareComponentSpec(
                id = "sw_cpu",
                shortTitle = "STP / LACP CPU",
                fullTitle = "Control Plane CPU: RSTP 802.1w, LACP, IGMP, LLDP",
                memoryChipLabel = "NOS ARM/x86",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.55f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_runs_the_topology_control_protocols_does),
                telemetryMetricRu = "CPU Load: 4% • RSTP Sync: OK",
                latencyNsLabel = AppText.get(R.string.device_380_s)
            ),
            HardwareComponentSpec(
                id = "sw_mgmt",
                shortTitle = "Mgmt / CLI",
                fullTitle = "Management Engine: SSH, gNMI, SNMP, Syslog",
                memoryChipLabel = "Out-of-Band",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.82f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_manages_the_vlan_configuration_collects),
                telemetryMetricRu = "Telemetry Push: 1s • Active",
                latencyNsLabel = "OOB"
            ),
            HardwareComponentSpec(
                id = "sw_phy_in",
                shortTitle = "Ingress PHY",
                fullTitle = AppText.get(R.string.device_ingress_sfp_transceiver_and_mac_serdes_gi1),
                memoryChipLabel = "10G SerDes",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.11f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_recovers_the_clock_from_the_optical_signal),
                telemetryMetricRu = "Rx Power: -2.4 dBm • FCS Err: 0",
                latencyNsLabel = AppText.get(R.string.device_40_ns)
            ),
            HardwareComponentSpec(
                id = "sw_parser",
                shortTitle = "Parser / PACL",
                fullTitle = "Ingress Packet Parser, VLAN Filter & Port ACL",
                memoryChipLabel = "ASIC TCAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.30f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_parses_the_802_1q_tag_src_dst_mac_and),
                telemetryMetricRu = "PACL TCAM: 14% • Cut-Through",
                latencyNsLabel = AppText.get(R.string.device_90_ns)
            ),
            HardwareComponentSpec(
                id = "sw_cam",
                shortTitle = "CAM / STP Table",
                fullTitle = AppText.get(R.string.device_hardware_mac_address_table_cam_and_stp),
                memoryChipLabel = "128K CAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.51f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_maps_vlan_dst_mac_egress_port_in_1_clock),
                telemetryMetricRu = "MAC Used: 4,120 / 128K • Aging: 300s",
                latencyNsLabel = AppText.get(R.string.device_120_ns)
            ),
            HardwareComponentSpec(
                id = "sw_crossbar",
                shortTitle = "Crossbar + MMU",
                fullTitle = AppText.get(R.string.device_non_blocking_crossbar_and_shared_memory),
                memoryChipLabel = "Shared SRAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.72f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_moves_the_frame_to_the_target_egress),
                telemetryMetricRu = "Fabric BW: 1.6 Tbps • Buffer Free: 96%",
                latencyNsLabel = AppText.get(R.string.device_180_ns)
            ),
            HardwareComponentSpec(
                id = "sw_egress",
                shortTitle = "CoS / Tx PHY",
                fullTitle = AppText.get(R.string.device_egress_802_1p_cos_queues_tagging_and_tx),
                memoryChipLabel = "8x CoS VOQ",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.90f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_prioritizes_traffic_by_wrr_strict_priority),
                telemetryMetricRu = "Q0..Q7 Tail Drops: 0 • Wire-Speed",
                latencyNsLabel = AppText.get(R.string.device_110_ns)
            )
        )

        val buses = listOf(
            HardwareBusSpec("sw_phy_in", "sw_parser", "XGMII"),
            HardwareBusSpec("sw_parser", "sw_cam", "L2 Key"),
            HardwareBusSpec("sw_cam", "sw_crossbar", "PortVec"),
            HardwareBusSpec("sw_crossbar", "sw_egress", "VOQ Tx"),
            HardwareBusSpec("sw_parser", "sw_copp", "Punt"),
            HardwareBusSpec("sw_copp", "sw_cpu", "CoPP"),
            HardwareBusSpec("sw_cpu", "sw_cam", "STP State"),
            HardwareBusSpec("sw_cpu", "sw_mgmt", "IPC")
        )

        val scenarios = listOf(
            PacketTraversalScenario(
                id = "sw_unicast_fast",
                titleRu = "Known Unicast (Fast Path)",
                subtitleRu = AppText.get(R.string.device_the_destination_mac_is_in_the_cam_instant),
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        AppText.get(R.string.device_receiving_a_frame_on_gi1_0_1_cut_through),
                        AppText.get(R.string.device_the_sfp_transceiver_decodes_a_1518_byte),
                        "RX • 0x0800",
                        "Src aa:11:.. → Dst bb:22:.. (VLAN 10)",
                        AppText.get(R.string.device_ip_10_10_1_5_10_10_1_20_not_parsed_at_l2),
                        PacketFlowOutcome.FAST_PATH,
                        40,
                        listOf("Gi1/0/1")
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        AppText.get(R.string.device_802_1q_parsing_and_pacl_check),
                        AppText.get(R.string.device_the_parser_checks_whether_vlan_10_is),
                        "PARSE OK",
                        "VLAN 10 • Port Gi1/0/1 → MAC Learn",
                        "PACL: PERMIT ANY",
                        PacketFlowOutcome.FAST_PATH,
                        90,
                        listOf("aa:11")
                    ),
                    PacketStepState(
                        2, "sw_cam",
                        AppText.get(R.string.device_lookup_in_the_hardware_cam_table_hit),
                        AppText.get(R.string.device_the_associative_cam_memory_returns_in_one),
                        "CAM HIT",
                        "Match: bb:22:.. → Egress Gi1/0/24",
                        AppText.get(R.string.device_ttl_and_ip_addresses_do_not_change),
                        PacketFlowOutcome.FAST_PATH,
                        120,
                        listOf("bb:22")
                    ),
                    PacketStepState(
                        3, "sw_crossbar",
                        AppText.get(R.string.device_transfer_through_the_crossbar),
                        AppText.get(R.string.device_the_non_blocking_fabric_opens_a_channel),
                        "CROSSBAR",
                        "Fabric Path: Port 1 → Port 24",
                        AppText.get(R.string.device_a_deterministic_delay_of_180_ns),
                        PacketFlowOutcome.FAST_PATH,
                        180,
                        listOf("bb:22")
                    ),
                    PacketStepState(
                        4, "sw_egress",
                        AppText.get(R.string.device_cos_scheduler_and_output_to_gi1_0_24),
                        AppText.get(R.string.device_the_frame_passes_the_egress_queue_and_goes),
                        "TX 540ns",
                        "Src aa:11:.. → Dst bb:22:.. (Forwarded)",
                        AppText.get(R.string.device_cpu_load_0_for_transit),
                        PacketFlowOutcome.FAST_PATH,
                        110,
                        listOf("Gi1/0/24")
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = AppText.get(R.string.device_hardware_cam_table_mac_address_table),
                        columns = listOf("VLAN", "MAC Address", "Port", "Type/Age"),
                        rows = listOf(
                            HardwareTableRow(listOf("10", "aa:11:22:33:44:01", "Gi1/0/1", "Dynamic / 298s")),
                            HardwareTableRow(listOf("10", "bb:22:33:44:55:24", "Gi1/0/24", "Dynamic / 241s"), isHighlighted = true),
                            HardwareTableRow(listOf("20", "cc:33:44:55:66:08", "Po1 (Trunk)", "Dynamic / 180s"))
                        )
                    ),
                    HardwareTableSnapshot(
                        tableTitleRu = "STP Port State (IEEE 802.1w)",
                        columns = listOf("Port", "VLAN", "STP Role", "State"),
                        rows = listOf(
                            HardwareTableRow(listOf("Gi1/0/1", "10", "Designated", "Forwarding")),
                            HardwareTableRow(listOf("Gi1/0/24", "10", "Root/Trunk", "Forwarding"), isHighlighted = true),
                            HardwareTableRow(listOf("Gi1/0/23", "10", "Alternate", "Discarding"), isAlert = true)
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_hardware_memory_block_in_the),
                checkTargetComponentId = "sw_cam",
                checkExplanationRu = AppText.get(R.string.device_it_is_the_cam_stp_table_block_hardware_cam)
            ),
            PacketTraversalScenario(
                id = "sw_unknown_flood",
                titleRu = "Unknown Unicast Flood",
                subtitleRu = AppText.get(R.string.device_the_dst_mac_is_not_in_the_cam_the_frame_is),
                outcome = PacketFlowOutcome.FLOOD,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        AppText.get(R.string.device_receiving_a_frame_for_the_new_host_dd_99),
                        AppText.get(R.string.device_a_host_sends_its_first_frame_to_the_server),
                        "RX NEW DST",
                        "Src aa:11:.. → Dst dd:99:.. (VLAN 10)",
                        AppText.get(R.string.device_trigger_unknown_unicast),
                        PacketFlowOutcome.FLOOD,
                        40,
                        listOf("Gi1/0/1")
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        "MAC Learning + Storm Control Check",
                        AppText.get(R.string.device_the_parser_refreshes_the_timer_of_src_mac),
                        "LEARN SRC",
                        "CAM Refresh: aa:11 → Gi1/0/1",
                        AppText.get(R.string.device_storm_control_below_the_threshold),
                        PacketFlowOutcome.FLOOD,
                        95,
                        listOf("aa:11")
                    ),
                    PacketStepState(
                        2, "sw_cam",
                        AppText.get(R.string.device_cam_miss_generating_a_flood_vector),
                        AppText.get(R.string.device_there_is_no_entry_for_dd_99_the_cam_builds),
                        "CAM MISS!",
                        "Flood Vector = VLAN 10 \\ {Gi1/0/1, BLK}",
                        AppText.get(R.string.device_stp_discarding_ports_protect_from_a_storm),
                        PacketFlowOutcome.FLOOD,
                        130,
                        listOf("MISS")
                    ),
                    PacketStepState(
                        3, "sw_crossbar",
                        AppText.get(R.string.device_replication_in_the_mmu_fabric),
                        AppText.get(R.string.device_the_fabric_copies_the_frame_descriptor_to),
                        "REPLICATE",
                        "MMU Multicast/Flood Copy Engine",
                        AppText.get(R.string.device_without_stp_a_loop_starts_here),
                        PacketFlowOutcome.FLOOD,
                        220,
                        listOf("Flood")
                    ),
                    PacketStepState(
                        4, "sw_egress",
                        AppText.get(R.string.device_output_to_the_target_ports_of_vlan_10),
                        AppText.get(R.string.device_when_dd_99_answers_the_switch_writes_its),
                        "FLOOD TX",
                        AppText.get(R.string.device_sent_to_all_forwarding_ports_of_vlan_10),
                        AppText.get(R.string.device_from_here_on_the_ordinary_fast_path_works),
                        PacketFlowOutcome.FLOOD,
                        115
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = AppText.get(R.string.device_cam_lookup_state_vlan_10),
                        columns = listOf("Target Key", "Lookup Result", "Action Vector"),
                        rows = listOf(
                            HardwareTableRow(listOf("(10, aa:11:22:33:44:01)", "SRC LEARN / REFRESH", "Port Gi1/0/1")),
                            HardwareTableRow(listOf("(10, dd:99:88:77:66:55)", "CAM MISS", "Flood to Forwarding Ports"), isAlert = true)
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_internal_switching_node_that),
                checkTargetComponentId = "sw_crossbar",
                checkExplanationRu = AppText.get(R.string.device_the_crossbar_mmu_shared_memory_replicates)
            ),
            PacketTraversalScenario(
                id = "sw_stp_bpdu",
                titleRu = "STP BPDU → CPU Punt",
                subtitleRu = AppText.get(R.string.device_a_spanning_tree_service_frame_is),
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        AppText.get(R.string.device_receiving_a_bpdu_on_gi1_0_1),
                        AppText.get(R.string.device_a_frame_to_l2_multicast_01_80_c2_00_00_00),
                        "RX BPDU",
                        "Dst 01:80:C2:00:00:00 (IEEE 802.1w)",
                        AppText.get(R.string.device_a_control_plane_service_frame),
                        PacketFlowOutcome.CPU_PUNT,
                        40
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        AppText.get(R.string.device_tcam_intercepts_the_bpdu_punt),
                        AppText.get(R.string.device_an_ingress_tcam_rule_recognizes_the),
                        "TRAP CPU",
                        "TCAM Hit: Bridge-Group MAC → PUNT",
                        AppText.get(R.string.device_ordinary_transit_is_not_affected),
                        PacketFlowOutcome.CPU_PUNT,
                        110
                    ),
                    PacketStepState(
                        2, "sw_copp",
                        AppText.get(R.string.device_filtering_by_the_copp_limiter),
                        AppText.get(R.string.device_copp_control_plane_policing_checks_the_pps),
                        "COPP OK",
                        "Class: L2-Control • Rate 12/2000 pps",
                        AppText.get(R.string.device_the_cpu_is_protected_from_dos),
                        PacketFlowOutcome.CPU_PUNT,
                        1200
                    ),
                    PacketStepState(
                        3, "sw_cpu",
                        AppText.get(R.string.device_rstp_recalculation_on_the_processor),
                        AppText.get(R.string.device_the_rstp_daemon_compares_the_root_bridge),
                        "CPU RSTP",
                        "Root Pri: 4096 • New Alternate Port",
                        AppText.get(R.string.device_slow_path_processing_380_s),
                        PacketFlowOutcome.CPU_PUNT,
                        380_000
                    ),
                    PacketStepState(
                        4, "sw_cam",
                        AppText.get(R.string.device_programming_stp_blocking_into_the_asic),
                        AppText.get(R.string.device_the_cpu_puts_port_gi1_0_23_into_the),
                        "PORT BLK",
                        "Gi1/0/23 → STP DISCARDING (Loop-Free)",
                        AppText.get(R.string.device_the_loop_is_neutralized),
                        PacketFlowOutcome.CPU_PUNT,
                        140
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = AppText.get(R.string.device_copp_control_plane_policing_classes),
                        columns = listOf("Class", "Match Criteria", "Rate Limit", "Status"),
                        rows = listOf(
                            HardwareTableRow(listOf("copp-stp-lacp", "01:80:c2:00:00:00..02", "2000 pps", "Conforming (OK)"), isHighlighted = true),
                            HardwareTableRow(listOf("copp-arp", "EtherType 0x0806", "1500 pps", "Conforming (OK)"))
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_block_in_the_diagram_that_protects),
                checkTargetComponentId = "sw_copp",
                checkExplanationRu = AppText.get(R.string.device_the_copp_limiter_control_plane_policing)
            ),
            PacketTraversalScenario(
                id = "sw_acl_drop",
                titleRu = "VLAN / PACL Drop",
                subtitleRu = AppText.get(R.string.device_a_forbidden_vlan_or_a_port_acl_drops_the),
                outcome = PacketFlowOutcome.DROP,
                steps = listOf(
                    PacketStepState(
                        0, "sw_phy_in",
                        AppText.get(R.string.device_receiving_a_frame_with_the_vlan_99_tag),
                        AppText.get(R.string.device_a_frame_with_a_foreign_802_1q_tag_vlan_99),
                        "RX VID=99",
                        "802.1Q Tag VID=99 (Unauthorized)",
                        AppText.get(R.string.device_anomaly_a_vlan_hopping_attempt),
                        PacketFlowOutcome.DROP,
                        40
                    ),
                    PacketStepState(
                        1, "sw_parser",
                        AppText.get(R.string.device_instant_drop_in_the_ingress_parser_pacl),
                        AppText.get(R.string.device_the_ingress_port_filter_checks_allowed),
                        "INGRESS DROP",
                        "Drop Reason: Port VLAN Membership",
                        AppText.get(R.string.device_counter_rx_vlan_drops_the_fabric_is_clean),
                        PacketFlowOutcome.DROP,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = AppText.get(R.string.device_ingress_asic_drop_counters),
                        columns = listOf("Interface", "Drop Counter", "Value", "Reason"),
                        rows = listOf(
                            HardwareTableRow(listOf("Gi1/0/1", "rx_vlan_drop", "142 pkts", "VID 99 not in port VLANs"), isAlert = true),
                            HardwareTableRow(listOf("Gi1/0/1", "pacl_deny", "0 pkts", "Clean"))
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_pipeline_block_that_drops_a_frame),
                checkTargetComponentId = "sw_parser",
                checkExplanationRu = AppText.get(R.string.device_the_ingress_parser_pacl_checks_vlan)
            ),
            PacketTraversalScenario(
                id = "sw_lacp_hash",
                titleRu = "LACP Port-Channel & Trunk Hash",
                subtitleRu = AppText.get(R.string.device_802_1ax_lacpdu_negotiation_in_the_cpu_and),
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "sw_cpu",
                        AppText.get(R.string.device_802_1ax_lacpdu_has_negotiated_po1_active),
                        AppText.get(R.string.device_the_lacp_daemon_on_the_control_plane_cpu),
                        "LACP UP",
                        "Port-Channel 1: Active Members = 2",
                        AppText.get(R.string.device_the_control_plane_sets_the_table_of_hash),
                        PacketFlowOutcome.CPU_PUNT,
                        380_000,
                        listOf("Po1")
                    ),
                    PacketStepState(
                        1, "sw_phy_in",
                        AppText.get(R.string.device_receiving_a_client_flow_on_gi1_0_1),
                        AppText.get(R.string.device_the_ingress_interface_accepts_a_tcp_frame),
                        "RX FLOW",
                        "Src aa:11 → Dst Po1-Server (VLAN 20)",
                        "10.20.1.5:50112 → 10.20.1.99:443",
                        PacketFlowOutcome.FAST_PATH,
                        40
                    ),
                    PacketStepState(
                        2, "sw_parser",
                        AppText.get(R.string.device_extracting_l2_l3_l4_keys_for_the_lacp_hash),
                        AppText.get(R.string.device_the_parser_reads_src_dst_mac_and_src_dst),
                        "HASH KEY",
                        "Hash(10.20.1.5, 10.20.1.99) = Bucket #5",
                        AppText.get(R.string.device_one_tcp_flow_always_goes_through_1),
                        PacketFlowOutcome.FAST_PATH,
                        95
                    ),
                    PacketStepState(
                        3, "sw_cam",
                        AppText.get(R.string.device_the_cam_resolves_po1_gi1_0_24_is_chosen),
                        AppText.get(R.string.device_the_cam_points_to_the_logical_interface),
                        "PO1 → G24",
                        "Logical Po1 → Member Gi1/0/24",
                        AppText.get(R.string.device_if_g23_is_cut_the_asic_excludes_it_in_10),
                        PacketFlowOutcome.FAST_PATH,
                        120,
                        listOf("Po1")
                    ),
                    PacketStepState(
                        4, "sw_egress",
                        AppText.get(R.string.device_sending_without_reordering_out_of_order),
                        AppText.get(R.string.device_all_frames_of_this_session_leave_the),
                        "TX LACP",
                        "Balanced on Gi1/0/24 (10G Member)",
                        AppText.get(R.string.device_bandwidth_of_one_flow_10g),
                        PacketFlowOutcome.FAST_PATH,
                        110
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = AppText.get(R.string.device_hardware_port_channel_table_po1_trunk_mask),
                        columns = listOf("Po ID", "Active Members", "Hash Method", "Bucket #5 Target"),
                        rows = listOf(
                            HardwareTableRow(listOf("Po1", "Gi1/0/23, Gi1/0/24", "src-dst-ip", "Gi1/0/24 (Selected)"), isHighlighted = true),
                            HardwareTableRow(listOf("Po2", "Gi1/0/21 (Down)", "src-dst-mac", "Link Down / Removed"), isAlert = true)
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_switching_table_block_that_maps_a),
                checkTargetComponentId = "sw_cam",
                checkExplanationRu = AppText.get(R.string.device_the_cam_keeps_the_mapping_to_the_logical)
            )
        )

        return DeviceArchitectureSpec(
            type = DeviceArchitectureType.SWITCH_L2,
            titleRu = AppText.get(R.string.device_l2_switch_architecture),
            chipsetNote = DeviceArchitectureType.SWITCH_L2.chipsetSummaryRu,
            throughputSpecRu = AppText.get(R.string.device_1_6_tbps_non_blocking_540_ns_cut_through),
            components = components,
            buses = buses,
            scenarios = scenarios
        )
    }

    private fun buildRouterL3Architecture(): DeviceArchitectureSpec {
        val components = listOf(
            HardwareComponentSpec(
                id = "rtr_copp",
                shortTitle = "CoPP / Punt",
                fullTitle = "Control Plane Policing & Receive-ACL Queue",
                memoryChipLabel = "Punt Policer",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.27f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_filters_and_limits_traffic_towards_the_cpu),
                telemetryMetricRu = "CoPP ICMP Limit: 500 pps • BGP Prio: High",
                latencyNsLabel = AppText.get(R.string.device_2_s)
            ),
            HardwareComponentSpec(
                id = "rtr_cpu",
                shortTitle = "CPU & RIB",
                fullTitle = "Routing Engine CPU: BGP / OSPF / RIB / ARP / ICMP",
                memoryChipLabel = "Control DRAM",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.56f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_keeps_bgp_ospf_neighbors_calculates_the),
                telemetryMetricRu = "RIB Prefixes: 940K (Full View) • BGP Estab",
                latencyNsLabel = AppText.get(R.string.device_450_s)
            ),
            HardwareComponentSpec(
                id = "rtr_rib_sync",
                shortTitle = "RIB → FIB Sync",
                fullTitle = "FIB Download Manager & Adjacency Compiler",
                memoryChipLabel = "DMA Sync",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.83f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_compiles_the_winning_routes_from_the),
                telemetryMetricRu = "FIB Sync: 0 pending • Hardware Programmed",
                latencyNsLabel = AppText.get(R.string.device_150_s)
            ),
            HardwareComponentSpec(
                id = "rtr_phy_in",
                shortTitle = "Rx PHY / DMA",
                fullTitle = AppText.get(R.string.device_ingress_wan_lan_interface_and_strip_l2),
                memoryChipLabel = "NIC Rx Ring",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.11f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_checks_the_dst_mac_is_it_this_router),
                telemetryMetricRu = "Rx 40G • FCS Err: 0 • MTU: 1500",
                latencyNsLabel = AppText.get(R.string.device_120_ns)
            ),
            HardwareComponentSpec(
                id = "rtr_acl",
                shortTitle = "ACL / NAT / uRPF",
                fullTitle = "Ingress Policy: TCAM ACL, uRPF & Stateful NAT",
                memoryChipLabel = "TCAM Policy",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.31f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_checks_the_ingress_acl_and_anti_spoofing),
                telemetryMetricRu = "uRPF: Loose • Conntrack: 42K flows",
                latencyNsLabel = AppText.get(R.string.device_220_ns)
            ),
            HardwareComponentSpec(
                id = "rtr_fib",
                shortTitle = "TCAM FIB / Adj",
                fullTitle = "CEF / FIB (Longest Prefix Match) & Adjacency Table",
                memoryChipLabel = "TCAM + SRAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.52f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_in_one_cycle_finds_the_longest_mask_lpm),
                telemetryMetricRu = "LPM Lookup • Adjacency Cache Hit: 99.9%",
                latencyNsLabel = AppText.get(R.string.device_280_ns)
            ),
            HardwareComponentSpec(
                id = "rtr_rewrite",
                shortTitle = "TTL−1 & Rewrite",
                fullTitle = "TTL Decrement, Checksum & L2 Header Rewrite",
                memoryChipLabel = "Header ASIC",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.73f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_decreases_the_ip_ttl_by_1_recalculates_the),
                telemetryMetricRu = "IPv4 Checksum Recalc • Encap Ready",
                latencyNsLabel = AppText.get(R.string.device_140_ns)
            ),
            HardwareComponentSpec(
                id = "rtr_qos",
                shortTitle = "HQoS / Tx Ring",
                fullTitle = AppText.get(R.string.device_hierarchical_qos_shaper_wred_egress),
                memoryChipLabel = "Deep Buffer",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.91f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_manages_dscp_queues_and_deep_buffers_on),
                telemetryMetricRu = "WRED Drop: 0 • Shaper 10Gbps",
                latencyNsLabel = AppText.get(R.string.device_190_ns)
            )
        )

        val buses = listOf(
            HardwareBusSpec("rtr_phy_in", "rtr_acl", "IP Pkt"),
            HardwareBusSpec("rtr_acl", "rtr_fib", "Lookup"),
            HardwareBusSpec("rtr_fib", "rtr_rewrite", "AdjPtr"),
            HardwareBusSpec("rtr_rewrite", "rtr_qos", "TxFrame"),
            HardwareBusSpec("rtr_acl", "rtr_copp", "For-Us"),
            HardwareBusSpec("rtr_fib", "rtr_copp", "Excep"),
            HardwareBusSpec("rtr_copp", "rtr_cpu", "CoPP"),
            HardwareBusSpec("rtr_cpu", "rtr_rib_sync", "BestPath"),
            HardwareBusSpec("rtr_rib_sync", "rtr_fib", "FIB Sync")
        )

        val scenarios = listOf(
            PacketTraversalScenario(
                id = "rtr_cef_fast",
                titleRu = "CEF / FIB Fast Path",
                subtitleRu = AppText.get(R.string.device_hardware_routing_by_longest_prefix_match),
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        AppText.get(R.string.device_receiving_a_frame_and_stripping_the_old_l2),
                        AppText.get(R.string.device_dst_mac_router_gi0_0_the_old_ethernet),
                        "RX L3",
                        "Src Host-MAC → Dst Router-Gi0/0 (Stripped)",
                        "Src 10.1.0.10 → Dst 172.16.40.73 | TTL=64",
                        PacketFlowOutcome.FAST_PATH,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        AppText.get(R.string.device_ingress_acl_and_urpf_check),
                        AppText.get(R.string.device_the_acl_allows_tcp_443_the_urpf_reverse),
                        "ACL PERMIT",
                        AppText.get(R.string.device_waiting_for_a_new_l2_frame),
                        "172.16.40.73 (TCP:443) • uRPF OK",
                        PacketFlowOutcome.FAST_PATH,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_fib",
                        AppText.get(R.string.device_longest_prefix_match_in_the_tcam_fib),
                        AppText.get(R.string.device_among_24_26_and_28_for_172_16_40_73_the),
                        "LPM /28",
                        "Adjacency Hit: MAC de:ad:be:ef:00:03",
                        "Match: 172.16.40.64/28 via 10.0.0.3",
                        PacketFlowOutcome.FAST_PATH,
                        280,
                        listOf("/28")
                    ),
                    PacketStepState(
                        3, "rtr_rewrite",
                        AppText.get(R.string.device_ttl_1_checksum_and_a_new_l2_header),
                        AppText.get(R.string.device_the_asic_decreases_the_ttl_64_63_updates),
                        "TTL 64→63",
                        "New Src Gi0/1 → Dst de:ad:be:ef:00:03",
                        "10.1.0.10 → 172.16.40.73 | TTL=63",
                        PacketFlowOutcome.FAST_PATH,
                        140
                    ),
                    PacketStepState(
                        4, "rtr_qos",
                        AppText.get(R.string.device_hqos_queue_and_output_to_the_line),
                        AppText.get(R.string.device_the_packet_leaves_with_dscp_af41_without),
                        "TX 950ns",
                        "Encapsulated Frame Sent",
                        AppText.get(R.string.device_fast_path_complete_0_95_s),
                        PacketFlowOutcome.FAST_PATH,
                        190
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "TCAM FIB — Longest Prefix Match (Dst: 172.16.40.73)",
                        columns = listOf("Prefix", "Next-Hop IP", "Out Intf", "Adjacency MAC"),
                        rows = listOf(
                            HardwareTableRow(listOf("0.0.0.0/0", "192.0.2.1", "Gi0/2", "aa:bb:cc:00:00:01")),
                            HardwareTableRow(listOf("172.16.40.0/24", "10.0.0.1", "Gi0/1", "11:22:33:44:55:01")),
                            HardwareTableRow(listOf("172.16.40.64/26", "10.0.0.2", "Gi0/1", "22:33:44:55:66:02")),
                            HardwareTableRow(listOf("172.16.40.64/28", "10.0.0.3", "Gi0/1", "de:ad:be:ef:00:03"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_block_in_the_router_diagram_that),
                checkTargetComponentId = "rtr_rewrite",
                checkExplanationRu = AppText.get(R.string.device_the_ttl_1_rewrite_block_decrements_the_ttl)
            ),
            PacketTraversalScenario(
                id = "rtr_arp_punt",
                titleRu = "ARP Incomplete → CPU Punt",
                subtitleRu = AppText.get(R.string.device_the_first_packet_to_a_new_server_triggers),
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        AppText.get(R.string.device_receiving_a_packet_for_a_local_segment),
                        AppText.get(R.string.device_the_first_packet_to_192_168_50_88_arrives),
                        "RX NEW",
                        "Dst Router-Gi0/0 (Stripped)",
                        "Dst 192.168.50.88 | TTL=64",
                        PacketFlowOutcome.CPU_PUNT,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        AppText.get(R.string.device_passing_the_acl),
                        AppText.get(R.string.device_the_ingress_policy_allows_traffic_to_the),
                        "ACL OK",
                        AppText.get(R.string.device_a_transit_flow),
                        "Dst 192.168.50.88",
                        PacketFlowOutcome.CPU_PUNT,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_fib",
                        AppText.get(R.string.device_fib_hit_but_adjacency_incomplete_glean),
                        AppText.get(R.string.device_the_connected_route_192_168_50_0_24_is),
                        "ADJ MISS",
                        "Next-Hop MAC = INCOMPLETE",
                        AppText.get(R.string.device_exception_punt_to_the_cpu),
                        PacketFlowOutcome.CPU_PUNT,
                        280
                    ),
                    PacketStepState(
                        3, "rtr_copp",
                        AppText.get(R.string.device_passing_the_exception_through_copp_punt),
                        AppText.get(R.string.device_copp_lets_the_glean_arp_request_through_to),
                        "PUNT ARP",
                        "Queue: arp-glean",
                        "Rate: 14 / 1500 pps",
                        PacketFlowOutcome.CPU_PUNT,
                        2000
                    ),
                    PacketStepState(
                        4, "rtr_cpu",
                        "CPU: ARP Request → Reply",
                        AppText.get(R.string.device_the_processor_sends_a_broadcast_arp_who),
                        "ARP CPU",
                        "Resolved: .88 = 44:55:66:77:88:99",
                        AppText.get(R.string.device_slow_path_460_s),
                        PacketFlowOutcome.CPU_PUNT,
                        460_000
                    ),
                    PacketStepState(
                        5, "rtr_rib_sync",
                        AppText.get(R.string.device_compiling_the_adjacency_into_the_asic_fib),
                        AppText.get(R.string.device_the_rib_fib_manager_writes_the_ready_l2),
                        "ADJ SYNC",
                        "Adjacency Updated in Hardware",
                        AppText.get(R.string.device_the_next_packets_will_go_without_the_cpu),
                        PacketFlowOutcome.FAST_PATH,
                        150_000
                    ),
                    PacketStepState(
                        6, "rtr_rewrite",
                        AppText.get(R.string.device_building_the_frame_ttl_1_and_output),
                        AppText.get(R.string.device_now_rewrite_puts_in_44_55_66_77_88_99_and),
                        "TX OK",
                        "Src Gi0/2 → Dst 44:55:66:77:88:99",
                        AppText.get(R.string.device_ttl_63_the_fast_path_is_unlocked),
                        PacketFlowOutcome.FAST_PATH,
                        140
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "ARP / Adjacency Table (Connected 192.168.50.0/24)",
                        columns = listOf("IP Address", "MAC / Status", "Interface", "Path"),
                        rows = listOf(
                            HardwareTableRow(listOf("192.168.50.10", "aa:cc:dd:11:22:33", "Gi0/2", "Fast Path (Valid)")),
                            HardwareTableRow(listOf("192.168.50.88", "INCOMPLETE → 44:55:66:77:88:99", "Gi0/2", "Glean → Resolved"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_hardware_l3_lookup_block_that),
                checkTargetComponentId = "rtr_fib",
                checkExplanationRu = AppText.get(R.string.device_the_tcam_fib_adj_block_holds_both_the_lpm)
            ),
            PacketTraversalScenario(
                id = "rtr_ttl_expired",
                titleRu = "TTL = 1 → ICMP Time Exceeded",
                subtitleRu = AppText.get(R.string.device_how_traceroute_works_the_ttl_1_exception),
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        AppText.get(R.string.device_receiving_a_traceroute_probe_with_ttl_1),
                        AppText.get(R.string.device_the_incoming_udp_icmp_packet_has_the),
                        "RX TTL=1",
                        "Src Probe → Dst Router-Gi0/0",
                        "TTL = 1",
                        PacketFlowOutcome.CPU_PUNT,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        AppText.get(R.string.device_the_acl_check_has_passed),
                        AppText.get(R.string.device_the_ipv4_syntax_is_correct_the_ingress_acl),
                        "ACL OK",
                        "IPv4 Header Valid",
                        AppText.get(R.string.device_ttl_1_before_the_decrement),
                        PacketFlowOutcome.CPU_PUNT,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_fib",
                        AppText.get(R.string.device_ttl_expired_in_transit_exception),
                        AppText.get(R.string.device_during_the_route_lookup_the_asic_sees_ttl),
                        "TTL EXC!",
                        "Exception: TTL Expired",
                        AppText.get(R.string.device_the_transit_packet_does_not_reach_rewrite),
                        PacketFlowOutcome.CPU_PUNT,
                        250
                    ),
                    PacketStepState(
                        3, "rtr_copp",
                        AppText.get(R.string.device_copp_limiter_for_icmp_replies),
                        AppText.get(R.string.device_copp_strictly_limits_the_rate_of_icmp_time),
                        "COPP ICMP",
                        "Policer: ICMP-TTL 500 pps",
                        AppText.get(R.string.device_above_the_copp_limit_the_reply_is_dropped),
                        PacketFlowOutcome.CPU_PUNT,
                        2000
                    ),
                    PacketStepState(
                        4, "rtr_cpu",
                        AppText.get(R.string.device_the_cpu_builds_icmp_type_11_code_0),
                        AppText.get(R.string.device_the_processor_sends_a_time_exceeded_packet),
                        "ICMP T11",
                        "Src Router-Gi0/0 → Dst Probe",
                        "ICMP Type 11 Code 0",
                        PacketFlowOutcome.CPU_PUNT,
                        420_000
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "Exception & CoPP Statistics",
                        columns = listOf("Exception Type", "Trigger", "CoPP Limit", "Action"),
                        rows = listOf(
                            HardwareTableRow(listOf("TTL_EXPIRED", "IPv4 TTL <= 1", "500 pps", "Punt CPU -> ICMP T11"), isAlert = true),
                            HardwareTableRow(listOf("MTU_EXCEEDED", "DF=1 & Size > MTU", "500 pps", "Punt CPU -> ICMP T3 C4"))
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_block_in_the_diagram_whose_limit),
                checkTargetComponentId = "rtr_copp",
                checkExplanationRu = AppText.get(R.string.device_copp_punt_limits_exactly_the_flow_of)
            ),
            PacketTraversalScenario(
                id = "rtr_bgp_update",
                titleRu = "BGP UPDATE → RIB → FIB",
                subtitleRu = AppText.get(R.string.device_a_route_update_from_a_provider_changes_the),
                outcome = PacketFlowOutcome.CPU_PUNT,
                steps = listOf(
                    PacketStepState(
                        0, "rtr_phy_in",
                        AppText.get(R.string.device_receiving_a_bgp_update_tcp_179),
                        AppText.get(R.string.device_the_neighboring_provider_as3356_sends_a),
                        "RX TCP:179",
                        "Src AS3356-Edge → Dst Router-WAN",
                        "Dst IP = Our Router | TCP Port 179",
                        PacketFlowOutcome.CPU_PUNT,
                        120
                    ),
                    PacketStepState(
                        1, "rtr_acl",
                        AppText.get(R.string.device_the_receive_acl_classifies_the_packet_as),
                        AppText.get(R.string.device_the_packet_is_addressed_to_the_router),
                        "FOR-US",
                        "Matched Receive-ACL: BGP",
                        "GTSM TTL=255 Verified",
                        PacketFlowOutcome.CPU_PUNT,
                        220
                    ),
                    PacketStepState(
                        2, "rtr_copp",
                        AppText.get(R.string.device_the_copp_priority_queue_for_bgp),
                        AppText.get(R.string.device_bgp_ospf_session_traffic_goes_with_a_high),
                        "COPP HI",
                        "Queue: Control-Routing (Priority)",
                        "0 drops",
                        PacketFlowOutcome.CPU_PUNT,
                        1800
                    ),
                    PacketStepState(
                        3, "rtr_cpu",
                        AppText.get(R.string.device_processing_bgp_best_path_and_rpki_in_the),
                        AppText.get(R.string.device_the_bgp_daemon_on_the_cpu_checks_the_rpki),
                        "BGP RIB",
                        "RIB Table Updated",
                        "Best Path: 198.51.100.0/24 via AS50952",
                        PacketFlowOutcome.CPU_PUNT,
                        510_000
                    ),
                    PacketStepState(
                        4, "rtr_rib_sync",
                        AppText.get(R.string.device_downloading_the_route_from_the_rib_to_the),
                        AppText.get(R.string.device_the_fib_download_manager_builds_a_new_lpm),
                        "RIB→FIB",
                        "Hardware Update Prepared",
                        "Delta Push: +198.51.100.0/24",
                        PacketFlowOutcome.CPU_PUNT,
                        150_000
                    ),
                    PacketStepState(
                        5, "rtr_fib",
                        AppText.get(R.string.device_writing_the_prefix_into_the_tcam_fib),
                        AppText.get(R.string.device_the_new_route_is_active_in_silicon_from),
                        "FIB LIVE",
                        "TCAM Updated in Real-Time",
                        AppText.get(R.string.device_the_data_plane_was_not_interrupted_for),
                        PacketFlowOutcome.FAST_PATH,
                        280
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = AppText.get(R.string.device_synchronization_of_the_control_plane_rib),
                        columns = listOf("Prefix", "RIB Candidate Paths", "Winner (Best)", "FIB State"),
                        rows = listOf(
                            HardwareTableRow(listOf("198.51.100.0/24", "AS3356 (LP 100) vs AS50952 (LP 200)", "via AS50952", "Programmed in TCAM"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_block_in_the_diagram_that),
                checkTargetComponentId = "rtr_rib_sync",
                checkExplanationRu = AppText.get(R.string.device_the_rib_fib_sync_module_translates_changes)
            )
        )

        return DeviceArchitectureSpec(
            type = DeviceArchitectureType.ROUTER_L3,
            titleRu = AppText.get(R.string.device_l3_router_architecture),
            chipsetNote = DeviceArchitectureType.ROUTER_L3.chipsetSummaryRu,
            throughputSpecRu = AppText.get(R.string.device_full_bgp_view_tcam_0_95_s_hardware_cef),
            components = components,
            buses = buses,
            scenarios = scenarios
        )
    }

    private fun buildMultilayerSwitchArchitecture(): DeviceArchitectureSpec {
        val components = listOf(
            HardwareComponentSpec(
                id = "mls_copp",
                shortTitle = "CoPP / Telemetry",
                fullTitle = "CoPP Limiter & gNMI / INT Streaming Telemetry",
                memoryChipLabel = "Punt + gNMI",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.28f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_protects_the_control_plane_from_overload),
                telemetryMetricRu = "ECN Marks: 12/s • gNMI Active",
                latencyNsLabel = AppText.get(R.string.device_1_5_s)
            ),
            HardwareComponentSpec(
                id = "mls_cpu",
                shortTitle = "EVPN / OSPF CPU",
                fullTitle = "NOS Control Plane: BGP EVPN, OSPF, VRRP/Anycast GW",
                memoryChipLabel = "Linux / SONiC",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.56f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_exchanges_evpn_type_2_5_and_ospf_routes),
                telemetryMetricRu = "EVPN Peers: 4/4 UP • Anycast GW OK",
                latencyNsLabel = AppText.get(R.string.device_320_s)
            ),
            HardwareComponentSpec(
                id = "mls_svi_mgr",
                shortTitle = "SVI & ECMP Sync",
                fullTitle = "Unified TCAM & ECMP Group Programmer",
                memoryChipLabel = "ASIC SDK",
                plane = HardwarePlane.CONTROL_PLANE,
                x = 0.83f,
                y = 0.22f,
                roleRu = AppText.get(R.string.device_programs_the_router_mac_for_all_svis_and),
                telemetryMetricRu = "ECMP Groups: 64 • BFD Failover <50ms",
                latencyNsLabel = AppText.get(R.string.device_120_s)
            ),
            HardwareComponentSpec(
                id = "mls_phy",
                shortTitle = "QSFP28 100G",
                fullTitle = AppText.get(R.string.device_ingress_port_100g_qsfp28_trunk_vxlan),
                memoryChipLabel = "100G SerDes",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.11f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_accepts_802_1q_or_vxlan_frames_at_100g),
                telemetryMetricRu = "100GbE FEC: RS-FEC • CRC Err: 0",
                latencyNsLabel = AppText.get(R.string.device_35_ns)
            ),
            HardwareComponentSpec(
                id = "mls_pipeline",
                shortTitle = "SVI / 5-Tuple",
                fullTitle = "Ingress Pipeline: My-MAC (SVI) Match & 5-Tuple Hash",
                memoryChipLabel = "Ingress ASIC",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.31f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_compares_the_dst_mac_with_the_router_mac),
                telemetryMetricRu = "Mode: L3 SVI Route • Hash Seed: 0x7A21",
                latencyNsLabel = AppText.get(R.string.device_85_ns)
            ),
            HardwareComponentSpec(
                id = "mls_tcam",
                shortTitle = "Unified TCAM",
                fullTitle = AppText.get(R.string.device_unified_tcam_l2_cam_l3_lpm_fib_ecmp),
                memoryChipLabel = "Unified TCAM",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.52f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_does_a_single_hardware_lookup_at_l2_l3_and),
                telemetryMetricRu = "L3 Hit • ECMP Width: 4x100G",
                latencyNsLabel = AppText.get(R.string.device_140_ns)
            ),
            HardwareComponentSpec(
                id = "mls_fabric",
                shortTitle = "Fabric + Swap",
                fullTitle = "Crossbar Matrix + VLAN Swap & L2 Rewrite",
                memoryChipLabel = "Wire-Speed",
                plane = HardwarePlane.DATA_PLANE,
                x = 0.73f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_decrements_the_ttl_changes_the_vlan_tag_e),
                telemetryMetricRu = "Tag Swap 10→20 • TTL−1",
                latencyNsLabel = AppText.get(R.string.device_160_ns)
            ),
            HardwareComponentSpec(
                id = "mls_tx",
                shortTitle = "Shared MMU/ECN",
                fullTitle = "Shared Buffer MMU (ECN / RoCE) & Egress QSFP28",
                memoryChipLabel = "Shared MMU",
                plane = HardwarePlane.IO_FABRIC,
                x = 0.91f,
                y = 0.67f,
                roleRu = AppText.get(R.string.device_absorbs_microbursts_in_the_shared_buffer),
                telemetryMetricRu = "Shared Pool: 32MB • ECN Ready",
                latencyNsLabel = AppText.get(R.string.device_90_ns)
            )
        )

        val buses = listOf(
            HardwareBusSpec("mls_phy", "mls_pipeline", "100G"),
            HardwareBusSpec("mls_pipeline", "mls_tcam", "SVI+Hash"),
            HardwareBusSpec("mls_tcam", "mls_fabric", "ECMPIdx"),
            HardwareBusSpec("mls_fabric", "mls_tx", "TxBus"),
            HardwareBusSpec("mls_pipeline", "mls_copp", "Punt"),
            HardwareBusSpec("mls_copp", "mls_cpu", "CoPP"),
            HardwareBusSpec("mls_cpu", "mls_svi_mgr", "EVPN"),
            HardwareBusSpec("mls_svi_mgr", "mls_tcam", "TCAM Sync")
        )

        val scenarios = listOf(
            PacketTraversalScenario(
                id = "mls_intervlan",
                titleRu = "Inter-VLAN Routing (SVI 10→20)",
                subtitleRu = AppText.get(R.string.device_routing_between_vlans_in_silicon_in_510_ns),
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "mls_phy",
                        AppText.get(R.string.device_receiving_a_frame_from_vlan_10_on_a_100g),
                        AppText.get(R.string.device_the_host_10_10_10_5_sends_a_packet_to_its),
                        "RX V10",
                        "Dst MAC = SVI Vlan10 | Tag 10",
                        "10.10.10.5 → 10.10.20.50 | TTL=64",
                        PacketFlowOutcome.FAST_PATH,
                        35
                    ),
                    PacketStepState(
                        1, "mls_pipeline",
                        AppText.get(R.string.device_router_mac_match_svi_10_match),
                        AppText.get(R.string.device_the_parser_sees_dst_mac_the_local_address),
                        "MY-MAC!",
                        "Trigger: SVI Router-MAC Hit",
                        AppText.get(R.string.device_moving_to_l3_tcam_lookup),
                        PacketFlowOutcome.FAST_PATH,
                        85
                    ),
                    PacketStepState(
                        2, "mls_tcam",
                        AppText.get(R.string.device_looking_up_10_10_20_0_24_in_the_unified),
                        AppText.get(R.string.device_the_tcam_finds_svi_vlan20_connected_and),
                        "L3 HIT",
                        "Target VLAN 20 • MAC srv20",
                        "Match: 10.10.20.0/24 (Direct SVI)",
                        PacketFlowOutcome.FAST_PATH,
                        140,
                        listOf("VLAN 20")
                    ),
                    PacketStepState(
                        3, "mls_fabric",
                        AppText.get(R.string.device_vlan_swap_10_20_ttl_1_and_mac_rewrite),
                        AppText.get(R.string.device_in_silicon_the_vlan_tag_changes_10_20_the),
                        "REWRITE",
                        "Src SVI-20 → Dst srv20 (VLAN 20)",
                        "10.10.10.5 → 10.10.20.50 | TTL=63",
                        PacketFlowOutcome.FAST_PATH,
                        160
                    ),
                    PacketStepState(
                        4, "mls_tx",
                        AppText.get(R.string.device_output_at_line_rate_100g),
                        AppText.get(R.string.device_the_inter_network_move_took_510_ns_the),
                        "TX 510ns",
                        AppText.get(R.string.device_delivered_to_vlan_20),
                        "Wire-Speed Hardware Routing",
                        PacketFlowOutcome.FAST_PATH,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "SVI (Switched Virtual Interface) L3 Gateway Table",
                        columns = listOf("SVI", "Gateway IP", "Router-MAC", "VRF"),
                        rows = listOf(
                            HardwareTableRow(listOf("Vlan10", "10.10.10.1/24", "00:1c:73:00:00:10", "prod-vrf")),
                            HardwareTableRow(listOf("Vlan20", "10.10.20.1/24", "00:1c:73:00:00:20", "prod-vrf"), isHighlighted = true)
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_ingress_block_of_the_pipeline_that),
                checkTargetComponentId = "mls_pipeline",
                checkExplanationRu = AppText.get(R.string.device_the_ingress_pipeline_svi_5_tuple_detects)
            ),
            PacketTraversalScenario(
                id = "mls_ecmp_hash",
                titleRu = "5-Tuple ECMP Spine Hash",
                subtitleRu = AppText.get(R.string.device_even_spread_of_flows_over_4_spine_uplinks),
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "mls_phy",
                        AppText.get(R.string.device_receiving_a_tcp_flow_from_a_leaf_rack),
                        AppText.get(R.string.device_the_server_10_0_1_5_sends_data_to_10_0_9_8),
                        "RX FLOW",
                        "Src Host → Dst Leaf-SVI",
                        "10.0.1.5:51422 → 10.0.9.8:443 (TCP)",
                        PacketFlowOutcome.FAST_PATH,
                        35
                    ),
                    PacketStepState(
                        1, "mls_pipeline",
                        AppText.get(R.string.device_computing_the_5_tuple_hash_anti),
                        AppText.get(R.string.device_the_asic_takes_src_ip_dst_ip_proto_6_src),
                        "5-TUPLE",
                        "Hash Key = 0x9B42 (Bucket #2)",
                        AppText.get(R.string.device_the_same_for_all_packets_of_the_tcp),
                        PacketFlowOutcome.FAST_PATH,
                        85
                    ),
                    PacketStepState(
                        2, "mls_tcam",
                        AppText.get(R.string.device_choosing_the_path_ecmp_bucket_2_spine_2),
                        AppText.get(R.string.device_the_unified_tcam_returns_a_group_of_4),
                        "ECMP #2",
                        "Selected Uplink: Eth1/50 (Spine-2)",
                        AppText.get(R.string.device_all_packets_of_the_flow_stay_on_one_spine),
                        PacketFlowOutcome.FAST_PATH,
                        140,
                        listOf("#2")
                    ),
                    PacketStepState(
                        3, "mls_fabric",
                        AppText.get(R.string.device_l2_rewrite_for_spine_2_and_ttl_1),
                        AppText.get(R.string.device_the_mac_is_rewritten_for_the_port_to_spine),
                        "SPINE-2",
                        "Src Leaf-Eth1/50 → Dst Spine-2",
                        "TTL=63",
                        PacketFlowOutcome.FAST_PATH,
                        160
                    ),
                    PacketStepState(
                        4, "mls_tx",
                        AppText.get(R.string.device_sending_at_100g_ecn_buffer_control),
                        AppText.get(R.string.device_in_a_short_microburst_the_mmu_sets_an_ecn),
                        "TX 100G",
                        "Balanced via Spine-2",
                        "Line-Rate Fabric",
                        PacketFlowOutcome.FAST_PATH,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "ECMP Next-Hop Group (Prefix 10.0.9.0/24)",
                        columns = listOf("Bucket", "Next-Hop", "Egress Port", "Weight"),
                        rows = listOf(
                            HardwareTableRow(listOf("#0", "172.16.0.1", "Eth1/49 (Spine-1)", "25%")),
                            HardwareTableRow(listOf("#1", "172.16.0.3", "Eth1/51 (Spine-3)", "25%")),
                            HardwareTableRow(listOf("#2", "172.16.0.2", "Eth1/50 (Spine-2)", "25% (Active Flow)"), isHighlighted = true),
                            HardwareTableRow(listOf("#3", "172.16.0.4", "Eth1/52 (Spine-4)", "25%"))
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_block_in_the_diagram_that_holds),
                checkTargetComponentId = "mls_tcam",
                checkExplanationRu = AppText.get(R.string.device_the_unified_tcam_holds_lpm_routes_and)
            ),
            PacketTraversalScenario(
                id = "mls_vxlan_encap",
                titleRu = "VXLAN VTEP ASIC Encapsulation",
                subtitleRu = AppText.get(R.string.device_hardware_encapsulation_of_an_l2_frame_into),
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        0, "mls_phy",
                        AppText.get(R.string.device_receiving_a_servers_l2_frame_from_vlan_10),
                        AppText.get(R.string.device_a_virtual_machine_sends_an_ordinary_1500b),
                        "RX V10",
                        "Inner: Src VM-A → Dst VM-B (VLAN 10)",
                        "Inner IP: 10.10.10.5 → 10.10.10.99",
                        PacketFlowOutcome.FAST_PATH,
                        35
                    ),
                    PacketStepState(
                        1, "mls_pipeline",
                        AppText.get(R.string.device_mapping_vlan_10_vni_10010_and_inner_hash),
                        AppText.get(R.string.device_the_parser_maps_vlan_10_to_the_virtual),
                        "VNI 10010",
                        "Map VLAN 10 → VNI 10010",
                        AppText.get(R.string.device_udp_srcport_hash_51842_for_spine_ecmp),
                        PacketFlowOutcome.FAST_PATH,
                        85
                    ),
                    PacketStepState(
                        2, "mls_tcam",
                        AppText.get(R.string.device_evpn_lookup_dst_vm_b_lives_on_vtep_10_255),
                        AppText.get(R.string.device_the_unified_tcam_filled_by_bgp_evpn_type_2),
                        "VTEP HIT",
                        "Remote MAC VM-B → VTEP 10.255.0.12",
                        "Underlay Next-Hop: Spine-1 (Eth1/49)",
                        PacketFlowOutcome.FAST_PATH,
                        140,
                        listOf("10010")
                    ),
                    PacketStepState(
                        3, "mls_fabric",
                        AppText.get(R.string.device_hardware_vxlan_encapsulation_50_bytes),
                        AppText.get(R.string.device_the_rewrite_block_adds_outer_eth_outer_ip),
                        "ENCAP +50B",
                        "Outer Eth/IP/UDP:4789/VXLAN + Inner Frame",
                        AppText.get(R.string.device_the_total_frame_size_has_grown_1514_1564),
                        PacketFlowOutcome.FAST_PATH,
                        160
                    ),
                    PacketStepState(
                        4, "mls_tx",
                        AppText.get(R.string.device_jumbo_mtu_check_and_sending_to_the_spine),
                        AppText.get(R.string.device_the_qsfp28_egress_port_with_mtu_9216_sends),
                        "TX VXLAN",
                        "Wire-Speed VTEP Encap Complete",
                        "Underlay Jumbo MTU Verified (1564 <= 9216)",
                        PacketFlowOutcome.FAST_PATH,
                        90
                    )
                ),
                hardwareTables = listOf(
                    HardwareTableSnapshot(
                        tableTitleRu = "EVPN VXLAN Hardware Tunnel Table (NVE1)",
                        columns = listOf("VNI", "Inner Dst MAC", "Remote VTEP IP", "Encap / Underlay Port"),
                        rows = listOf(
                            HardwareTableRow(listOf("10010", "aa:bb:11:22:33:99", "10.255.0.12", "UDP 4789 → Eth1/49 (MTU 9216)"), isHighlighted = true),
                            HardwareTableRow(listOf("10020", "Broadcast BUM", "HER Flood List", "239.1.1.20 / Multicast"))
                        )
                    )
                ),
                checkQuestionRu = AppText.get(R.string.device_tap_the_block_of_the_mls_switch_pipeline),
                checkTargetComponentId = "mls_fabric",
                checkExplanationRu = AppText.get(R.string.device_the_fabric_swap_rewrite_module_adds_the)
            )
        )

        return DeviceArchitectureSpec(
            type = DeviceArchitectureType.MULTILAYER_SWITCH,
            titleRu = AppText.get(R.string.device_l3_switch_mls_architecture),
            chipsetNote = DeviceArchitectureType.MULTILAYER_SWITCH.chipsetSummaryRu,
            throughputSpecRu = "6.4 Tbps Spine/Leaf • Unified L2/L3 + ECN",
            components = components,
            buses = buses,
            scenarios = scenarios
        )
    }
}
