package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.HeaderField
import com.warfarellen.netops.arena.model.HeaderRow
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.PacketChallengeKind
import com.warfarellen.netops.arena.model.PacketDissectChallenge
import com.warfarellen.netops.arena.model.ProtocolBlueprint

object ProtocolHeaderBank {

    val protocols: List<ProtocolBlueprint> = listOf(
        // 1. Ethernet II + 802.1Q
        ProtocolBlueprint(
            id = "proto_eth_8021q",
            name = "Ethernet II + 802.1Q",
            layerBadge = "L2 • Frame",
            rfcRef = "IEEE 802.3 / 802.1Q",
            domain = NetworkDomain.SWITCHING_L2,
            summaryRu = AppText.get(R.string.headers_the_structure_of_an_l2_frame_with_a_vlan),
            sampleBytes = listOf(
                "00", "1b", "21", "bb", "4a", "10", // 0..5 Dst MAC
                "52", "54", "00", "ab", "19", "c2", // 6..11 Src MAC
                "81", "00",                         // 12..13 TPID 0x8100
                "20", "64",                         // 14..15 TCI: PCP=1, DEI=0, VID=0x064 (100)
                "08", "00"                          // 16..17 EtherType 0x0800 (IPv4)
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bytes 0..5",
                    fields = listOf(
                        HeaderField(
                            id = "eth_dmac",
                            name = AppText.get(R.string.headers_destination_mac_48_bits),
                            shortLabel = "Dst MAC (6B)",
                            bitOffsetLabel = "Bytes 0..5 (48b)",
                            bitWidthWeight = 32f,
                            byteIndices = 0..5,
                            sampleDecodedValue = AppText.get(R.string.headers_00_1b_21_bb_4a_10_unicast_i_g_bit_0),
                            descriptionRu = AppText.get(R.string.headers_hardware_address_of_the_receiver_the),
                            failurePitfallRu = AppText.get(R.string.headers_if_the_cam_table_is_full_or_ages_out),
                            wiresharkFilter = "eth.dst == 00:1b:21:bb:4a:10",
                            accentTag = "cyan"
                        )
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 6..11",
                    fields = listOf(
                        HeaderField(
                            id = "eth_smac",
                            name = AppText.get(R.string.headers_source_mac_48_bits),
                            shortLabel = "Src MAC (6B)",
                            bitOffsetLabel = "Bytes 6..11 (48b)",
                            bitWidthWeight = 32f,
                            byteIndices = 6..11,
                            sampleDecodedValue = "52:54:00:ab:19:c2 (KVM/QEMU OUI)",
                            descriptionRu = AppText.get(R.string.headers_mac_of_the_sender_this_is_the_field_a),
                            failurePitfallRu = AppText.get(R.string.headers_the_same_source_mac_on_two_ports_causes),
                            wiresharkFilter = "eth.src == 52:54:00:ab:19:c2",
                            accentTag = "emerald"
                        )
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 12..15 (802.1Q)",
                    fields = listOf(
                        HeaderField(
                            id = "eth_tpid",
                            name = AppText.get(R.string.headers_tpid_16_bits),
                            shortLabel = "TPID 0x8100",
                            bitOffsetLabel = "Bytes 12..13 (16b)",
                            bitWidthWeight = 16f,
                            byteIndices = 12..13,
                            sampleDecodedValue = AppText.get(R.string.headers_0x8100_802_1q_c_tag_0x88a8_for_the_qinq_s),
                            descriptionRu = AppText.get(R.string.headers_the_tag_protocol_identifier_tells_the),
                            failurePitfallRu = AppText.get(R.string.headers_if_the_device_is_set_to_s_tag_0x88a8_802),
                            wiresharkFilter = "eth.type == 0x8100",
                            accentTag = "amber"
                        ),
                        HeaderField(
                            id = "eth_pcp",
                            name = AppText.get(R.string.headers_pcp_3_bits),
                            shortLabel = "PCP",
                            bitOffsetLabel = "Bits 0..2 of TCI",
                            bitWidthWeight = 3f,
                            byteIndices = 14..14,
                            sampleDecodedValue = "1 (CoS / 802.1p Priority)",
                            descriptionRu = AppText.get(R.string.headers_priority_code_point_3_bits_of_l2_qos),
                            failurePitfallRu = AppText.get(R.string.headers_voice_or_control_traffic_without_cos_trust),
                            wiresharkFilter = "vlan.priority == 1",
                            accentTag = "indigo"
                        ),
                        HeaderField(
                            id = "eth_dei",
                            name = AppText.get(R.string.headers_dei_1_bit),
                            shortLabel = "D",
                            bitOffsetLabel = "Bit 3 of TCI",
                            bitWidthWeight = 1f,
                            byteIndices = 14..14,
                            sampleDecodedValue = "0 (Drop Eligible Indicator)",
                            descriptionRu = AppText.get(R.string.headers_marks_a_frame_that_may_be_dropped_under),
                            failurePitfallRu = AppText.get(R.string.headers_frames_with_dei_1_are_the_first_to_hit),
                            wiresharkFilter = "vlan.dei == 0",
                            accentTag = "rose"
                        ),
                        HeaderField(
                            id = "eth_vid",
                            name = AppText.get(R.string.headers_vlan_id_12_bits),
                            shortLabel = "VID (12b)",
                            bitOffsetLabel = "Bits 4..15 of TCI",
                            bitWidthWeight = 12f,
                            byteIndices = 14..15,
                            sampleDecodedValue = "0x064 -> VLAN 100",
                            descriptionRu = AppText.get(R.string.headers_12_bit_vlan_identifier_range_1_4094_0),
                            failurePitfallRu = AppText.get(R.string.headers_adds_4_bytes_to_a_standard_frame_1518_1522),
                            wiresharkFilter = "vlan.id == 100",
                            accentTag = "cyan"
                        )
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 16..17+",
                    fields = listOf(
                        HeaderField(
                            id = "eth_ethertype",
                            name = AppText.get(R.string.headers_ethertype_16_bits),
                            shortLabel = "EtherType (2B)",
                            bitOffsetLabel = "Bytes 16..17 (16b)",
                            bitWidthWeight = 16f,
                            byteIndices = 16..17,
                            sampleDecodedValue = "0x0800 (IPv4; 0x86DD=IPv6, 0x0806=ARP, 0x8847=MPLS)",
                            descriptionRu = AppText.get(R.string.headers_says_which_l3_protocol_is_carried_inside),
                            failurePitfallRu = AppText.get(R.string.headers_in_raw_dumps_0x8100_stands_where_the),
                            wiresharkFilter = "eth.type == 0x0800",
                            accentTag = "emerald"
                        ),
                        HeaderField(
                            id = "eth_payload",
                            name = "Payload + FCS (CRC-32)",
                            shortLabel = "L3 Payload + 4B FCS",
                            bitOffsetLabel = "46..1500B + 4B FCS",
                            bitWidthWeight = 16f,
                            byteIndices = IntRange.EMPTY,
                            sampleDecodedValue = "IPv4 Packet + 4-byte Ethernet CRC",
                            descriptionRu = AppText.get(R.string.headers_the_minimum_payload_is_46b_42b_with_802_1q),
                            failurePitfallRu = AppText.get(R.string.headers_a_growing_fcs_crc_error_counter_almost),
                            wiresharkFilter = "eth.fcs_bad == 1",
                            accentTag = "indigo"
                        )
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_eth_tap_tpid",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_detecting_a_qinq_tag_on_a_trunk),
                    promptRu = AppText.get(R.string.headers_before_parsing_vlan_tags_the_switch_reads),
                    targetFieldId = "eth_tpid",
                    postMortemRu = AppText.get(R.string.headers_tpid_tag_protocol_identifier_sits_at_byte)
                ),
                PacketDissectChallenge(
                    id = "ch_eth_decode_vid",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_decoding_the_vlan_id_from_a_dump),
                    promptRu = AppText.get(R.string.headers_look_at_the_2_highlighted_tci_bytes_20_64),
                    highlightBytes = 14..15,
                    expectedAnswers = listOf("100", "vlan 100"),
                    inputHint = AppText.get(R.string.headers_enter_the_decimal_vlan_id),
                    postMortemRu = AppText.get(R.string.headers_bytes_14_15_0x2064_the_mask_of_the_lower)
                ),
                PacketDissectChallenge(
                    id = "ch_eth_decode_ethertype",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_identify_the_l3_protocol_by_ethertype),
                    promptRu = AppText.get(R.string.headers_bytes_16_17_are_08_00_which_protocol_type),
                    highlightBytes = 16..17,
                    expectedAnswers = listOf("ipv4", "ip"),
                    inputHint = "IPv4 / IPv6 / ARP / MPLS",
                    postMortemRu = "0x0800 — IPv4, 0x0806 — ARP, 0x86DD — IPv6, 0x8847 — MPLS Unicast."
                )
            )
        ),

        // 2. IPv4 Header
        ProtocolBlueprint(
            id = "proto_ipv4",
            name = AppText.get(R.string.headers_ipv4_header_rfc_791),
            layerBadge = "L3 • IPv4",
            rfcRef = "RFC 791 / RFC 3168",
            domain = NetworkDomain.SUBNETTING_IP,
            summaryRu = AppText.get(R.string.headers_the_basic_20_byte_ipv4_header_32_bit_words),
            sampleBytes = listOf(
                "45", "b8", "00", "54", // Word 0: Ver=4, IHL=5, DSCP=46(EF=101110b), ECN=0, Len=84
                "1c", "46", "40", "00", // Word 1: ID=0x1c46, Flags=010 (DF=1), FragOff=0
                "40", "06", "b1", "e6", // Word 2: TTL=64(0x40), Proto=6(TCP), Checksum
                "0a", "18", "12", "43", // Word 3: Src 10.24.18.67
                "c6", "33", "64", "0a"  // Word 4: Dst 198.51.100.10
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("ip4_ver", "Version (4b)", "Ver", "Bits 0..3", 4f, 0..0, "4 (0x4)", AppText.get(R.string.headers_protocol_version_4_for_ipv4), AppText.get(R.string.headers_a_wrong_version_is_dropped_at_once_by_the), "ip.version == 4", "cyan"),
                        HeaderField("ip4_ihl", "IHL (4b)", "IHL", "Bits 4..7", 4f, 0..0, AppText.get(R.string.headers_5_5_4_20_bytes), AppText.get(R.string.headers_internet_header_length_in_32_bit_words), AppText.get(R.string.headers_with_ip_options_ihl_5_makes_some_older), "ip.hdr_len == 20", "emerald"),
                        HeaderField("ip4_dscp", "DSCP (6b)", "DSCP", "Bits 8..13", 6f, 1..1, "46 (EF — Expedited Forwarding)", AppText.get(R.string.headers_diffserv_code_point_for_qos_marking_of), AppText.get(R.string.headers_mismatched_qos_policies_on_a_trunk_reset), "ip.dsfield.dscp == 46", "amber"),
                        HeaderField("ip4_ecn", "ECN (2b)", "ECN", "Bits 14..15", 2f, 1..1, "00 (Not-ECT)", AppText.get(R.string.headers_explicit_congestion_notification_10_01_ecn), AppText.get(R.string.headers_broken_middleboxes_clear_the_ect_flag_or), "ip.dsfield.ecn == 3", "rose"),
                        HeaderField("ip4_len", "Total Length (16b)", "Total Length", "Bits 16..31", 16f, 2..3, AppText.get(R.string.headers_0x0054_84_bytes_ip_hdr_payload), AppText.get(R.string.headers_full_size_of_the_ipv4_packet_header_data), AppText.get(R.string.headers_lets_you_tell_the_real_l3_size_from), "ip.len == 84", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..63 (Word 1)",
                    fields = listOf(
                        HeaderField("ip4_id", "Identification (16b)", "Identification", "Bits 0..15", 16f, 4..5, "0x1c46 (7238)", AppText.get(R.string.headers_datagram_identifier_that_the_receiver_uses), AppText.get(R.string.headers_above_10g_the_16_bit_id_wraps_so_fast_that), "ip.id == 0x1c46", "cyan"),
                        HeaderField("ip4_flags", "Flags (3b)", "RF/DF/MF", "Bits 16..18", 4f, 6..6, "010 -> DF=1 (Don't Fragment), MF=0", AppText.get(R.string.headers_bit_0_reserved_0_bit_1_df_dont_fragment), AppText.get(R.string.headers_df_1_plus_icmp_type_3_code_4_blocked_on_a), "ip.flags.df == 1", "rose"),
                        HeaderField("ip4_frag", "Fragment Offset (13b)", "Fragment Offset", "Bits 19..31", 12f, 6..7, AppText.get(R.string.headers_0_one_unit_8_bytes), AppText.get(R.string.headers_fragment_offset_in_8_byte_blocks_from_the), AppText.get(R.string.headers_a_firewall_without_fragment_reassembly), "ip.frag_offset > 0", "amber")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 64..95 (Word 2)",
                    fields = listOf(
                        HeaderField("ip4_ttl", "TTL (8b)", "TTL", "Bits 0..7", 8f, 8..8, "0x40 -> 64", AppText.get(R.string.headers_time_to_live_every_l3_router_decreases_it), AppText.get(R.string.headers_with_ebgp_gtsm_ttl_security_the_router), "ip.ttl == 64", "emerald"),
                        HeaderField("ip4_proto", "Protocol (8b)", "Proto", "Bits 8..15", 8f, 9..9, "0x06 -> TCP (1=ICMP, 17=UDP, 47=GRE, 50=ESP, 89=OSPF)", AppText.get(R.string.headers_says_which_l4_protocol_or_tunnel_is_inside), AppText.get(R.string.headers_an_acl_for_ipsec_must_allow_not_only_udp), "ip.proto == 6", "cyan"),
                        HeaderField("ip4_csum", "Header Checksum (16b)", "Header Checksum", "Bits 16..31", 16f, 10..11, "0xb1e6", AppText.get(R.string.headers_checksum_of_the_ipv4_header_only), AppText.get(R.string.headers_in_ipv6_this_field_was_removed_completely), "ip.checksum.status == 1", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 96..159 (Words 3 & 4)",
                    fields = listOf(
                        HeaderField("ip4_src", "Source IPv4 (32b)", "Src IP: 10.24.18.67", "Bytes 12..15", 16f, 12..15, "0a 18 12 43 -> 10.24.18.67", AppText.get(R.string.headers_ipv4_address_of_the_sender_subject_to_snat), AppText.get(R.string.headers_with_strict_urpf_and_asymmetric_routing), "ip.src == 10.24.18.67", "cyan"),
                        HeaderField("ip4_dst", "Destination IPv4 (32b)", "Dst IP: 198.51.100.10", "Bytes 16..19", 16f, 16..19, "c6 33 64 0a -> 198.51.100.10", AppText.get(R.string.headers_destination_ipv4_address_used_for_the), AppText.get(R.string.headers_changed_by_dnat_in_the_prerouting_chain), "ip.dst == 198.51.100.10", "emerald")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_ip4_tap_ttl",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_decrement_at_every_hop_and_the_new),
                    promptRu = AppText.get(R.string.headers_every_l3_router_decreases_this_8_bit_field),
                    targetFieldId = "ip4_ttl",
                    postMortemRu = AppText.get(R.string.headers_ttl_time_to_live_byte_8_goes_down_at_every)
                ),
                PacketDissectChallenge(
                    id = "ch_ip4_flip_df",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = AppText.get(R.string.headers_build_the_flags_byte_for_pmtud_df_1),
                    promptRu = AppText.get(R.string.headers_byte_6_of_the_ipv4_header_holds_the_3_top),
                    registerTitle = "Byte 6: IPv4 Flags (bits 7..5) + FragOff[12:8]",
                    bitLabels = listOf("RF(0)", "DF", "MF", "FO12", "FO11", "FO10", "FO9", "FO8"),
                    targetBitMask = 0x40,
                    postMortemRu = AppText.get(R.string.headers_bit_6_second_from_the_left_weight_0x40_is)
                ),
                PacketDissectChallenge(
                    id = "ch_ip4_decode_proto",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_first_byte_analysis_ipv4_header_length),
                    promptRu = AppText.get(R.string.headers_if_the_first_byte_of_an_ipv4_packet_in_a),
                    highlightBytes = 0..0,
                    expectedAnswers = listOf("28", "28 bytes", AppText.get(R.string.headers_28_bytes)),
                    inputHint = AppText.get(R.string.headers_enter_the_number_of_bytes),
                    postMortemRu = AppText.get(R.string.headers_the_low_nibble_0x7_is_ihl_7_32_bit_words)
                )
            )
        ),

        // 3. TCP Header
        ProtocolBlueprint(
            id = "proto_tcp",
            name = AppText.get(R.string.headers_tcp_header_and_flags),
            layerBadge = "L4 • Transport",
            rfcRef = "RFC 9293 / RFC 7323",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            summaryRu = AppText.get(R.string.headers_20_bytes_of_the_tcp_header_32_bit_seq_ack),
            sampleBytes = listOf(
                "bc", "da", "01", "bb", // Src 48346 -> Dst 443 (0x01bb)
                "a1", "00", "12", "34", // Seq
                "00", "00", "00", "00", // Ack (SYN packet)
                "a0", "02", "fa", "f0", // DataOff=10(40B), Flags=0x02(SYN), Win=64240
                "4d", "21", "00", "00"  // Checksum + Urgent Ptr
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("tcp_sport", "Source Port (16b)", "Src Port: 48346", "Bytes 0..1", 16f, 0..1, "0xbcda -> 48346 (ephemeral)", AppText.get(R.string.headers_ephemeral_port_of_the_client_on_linux), AppText.get(R.string.headers_running_out_of_ephemeral_ports_on_a_snat), "tcp.srcport == 48346", "cyan"),
                        HeaderField("tcp_dport", "Destination Port (16b)", "Dst Port: 443", "Bytes 2..3", 16f, 2..3, "0x01bb -> 443 (HTTPS)", AppText.get(R.string.headers_port_of_the_target_service_part_of_the_5), AppText.get(R.string.headers_used_to_find_the_connection_state_in_the), "tcp.dstport == 443", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..63 (Word 1)",
                    fields = listOf(
                        HeaderField("tcp_seq", "Sequence Number (32b)", "Sequence Number (32b)", "Bytes 4..7", 32f, 4..7, "0xa1001234", AppText.get(R.string.headers_the_isn_in_a_syn_packet_or_the_number_of), AppText.get(R.string.headers_an_rst_attack_is_possible_if_the_attacker), "tcp.seq_raw", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 64..95 (Word 2)",
                    fields = listOf(
                        HeaderField("tcp_ack", "Acknowledgment Number (32b)", "Acknowledgment Number (32b)", "Bytes 8..11", 32f, 8..11, AppText.get(R.string.headers_0x00000000_valid_with_ack_1), AppText.get(R.string.headers_the_next_byte_expected_from_the_other_side), AppText.get(R.string.headers_valid_only_when_the_ack_flag_is_1_on_loss), "tcp.ack_raw", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 96..127 (Word 3)",
                    fields = listOf(
                        HeaderField("tcp_doff", "Data Offset (4b)", "Off", "Byte 12 hi", 4f, 12..12, AppText.get(R.string.headers_0xa_10_words_40_bytes_20b_20b_options), AppText.get(R.string.headers_tcp_header_length_in_32_bit_words_minimum), AppText.get(R.string.headers_the_payload_starts_where_data_offset), "tcp.hdr_len == 40", "amber"),
                        HeaderField("tcp_res", "Res (4b)", "Res", "Byte 12 lo", 4f, 12..12, "0x0 (Reserved)", AppText.get(R.string.headers_4_reserved_bits_ns_used_to_be_the_9th_bit), AppText.get(R.string.headers_non_standard_use_gets_broken_by_strict_dpi), "tcp.flags.res == 0", "indigo"),
                        HeaderField("tcp_flags", "Control Flags (8b)", "C E U A P R S F", "Byte 13", 8f, 13..13, "0x02 -> SYN=1", AppText.get(R.string.headers_8_control_flags_cwr_ece_urg_ack_psh_rst), "SYN+ACK = 0x12, PSH+ACK = 0x18, RST+ACK = 0x14, FIN+ACK = 0x11.", "tcp.flags == 0x02", "rose"),
                        HeaderField("tcp_win", "Window Size (16b)", "Window (RWIN)", "Bytes 14..15", 16f, 14..15, "0xfaf0 -> 64240 B (* 2^WScale)", AppText.get(R.string.headers_advertised_receive_window_rwin_after_the), AppText.get(R.string.headers_if_ss_ti_shows_rwnd_limited_the_client_has), "tcp.window_size_value", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 128..159+ (Word 4 & Options)",
                    fields = listOf(
                        HeaderField("tcp_csum", "Checksum (16b)", "Checksum", "Bytes 16..17", 16f, 16..17, AppText.get(R.string.headers_0x4d21_includes_the_ip_pseudo_header), AppText.get(R.string.headers_covers_the_tcp_header_the_data_and_the_ip), AppText.get(R.string.headers_with_snat_dnat_the_router_must_recalculate), "tcp.checksum.status", "cyan"),
                        HeaderField("tcp_opts", "Options (MSS / WScale / SACK / TS)", "Options: MSS, WScale, SACK, TS", "Bytes 20..39", 16f, IntRange.EMPTY, "MSS=1460, SACK_PERM, TS, WScale=7", AppText.get(R.string.headers_sent_in_syn_syn_ack_they_negotiate_mss), AppText.get(R.string.headers_if_a_nat_or_load_balancer_loses_wscale), "tcp.options.mss_val", "amber")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_tcp_flip_synack",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = AppText.get(R.string.headers_build_the_tcp_flags_byte_for_syn_ack),
                    promptRu = AppText.get(R.string.headers_the_client_has_sent_a_syn_0x02_set_the),
                    registerTitle = "Byte 13: TCP Control Flags (MSB -> LSB)",
                    bitLabels = listOf("CWR", "ECE", "URG", "ACK", "PSH", "RST", "SYN", "FIN"),
                    targetBitMask = 0x12,
                    postMortemRu = AppText.get(R.string.headers_syn_bit_1_0x02_ack_bit_4_0x10_together)
                ),
                PacketDissectChallenge(
                    id = "ch_tcp_flip_pshack",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = AppText.get(R.string.headers_build_the_flags_for_pushing_data_at_once),
                    promptRu = AppText.get(R.string.headers_the_application_has_sent_an_http_request),
                    registerTitle = "Byte 13: TCP Control Flags",
                    bitLabels = listOf("CWR", "ECE", "URG", "ACK", "PSH", "RST", "SYN", "FIN"),
                    targetBitMask = 0x18,
                    postMortemRu = AppText.get(R.string.headers_psh_0x08_bit_3_ack_0x10_bit_4_the_sum_0x18)
                ),
                PacketDissectChallenge(
                    id = "ch_tcp_tap_win",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_finding_the_rwin_field_when_the_sender_is),
                    promptRu = AppText.get(R.string.headers_tap_the_tcp_header_field_through_which_the),
                    targetFieldId = "tcp_win",
                    postMortemRu = AppText.get(R.string.headers_the_16_bit_window_size_field_bytes_14_15)
                ),
                PacketDissectChallenge(
                    id = "ch_tcp_decode_dport",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_decode_the_destination_port_from_hex),
                    promptRu = AppText.get(R.string.headers_look_at_the_highlighted_bytes_2_3_01_bb),
                    highlightBytes = 2..3,
                    expectedAnswers = listOf("443"),
                    inputHint = AppText.get(R.string.headers_enter_the_decimal_port),
                    postMortemRu = "0x01BB = 1*256 + 11*16 + 11 = 256 + 176 + 11 = 443 (HTTPS)."
                )
            )
        ),

        // 4. IPv6 Header
        ProtocolBlueprint(
            id = "proto_ipv6",
            name = AppText.get(R.string.headers_ipv6_header_rfc_8200),
            layerBadge = "L3 • IPv6",
            rfcRef = "RFC 8200 / RFC 6437",
            domain = NetworkDomain.SUBNETTING_IP,
            summaryRu = AppText.get(R.string.headers_the_fixed_40_byte_ipv6_header_with_no),
            sampleBytes = listOf(
                "60", "0a", "3f", "12", // Ver=6, TC=0, FlowLabel=0xA3F12
                "00", "28", "3a", "40", // PayloadLen=40, NextHdr=58(0x3a ICMPv6), HopLimit=64(0x40)
                "fe", "80", "00", "00", // Src IPv6 prefix
                "20", "01", "0d", "b8"  // Dst IPv6 prefix (2001:db8::)
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("ip6_ver", "Version (4b)", "Ver=6", "Bits 0..3", 4f, 0..0, "6", AppText.get(R.string.headers_ipv6_version), AppText.get(R.string.headers_the_ethertype_in_ethernet_must_be_0x86dd), "ip6.version == 6", "cyan"),
                        HeaderField("ip6_tc", "Traffic Class (8b)", "TC (DSCP+ECN)", "Bits 4..11", 8f, 0..1, "0x00 (6b DSCP + 2b ECN)", AppText.get(R.string.headers_the_exact_counterpart_of_tos_dscp_ecn_in), AppText.get(R.string.headers_allows_end_to_end_qos_without), "ipv6.tclass", "amber"),
                        HeaderField("ip6_fl", "Flow Label (20b)", "Flow Label (20b)", "Bits 12..31", 20f, 1..3, "0xa3f12", AppText.get(R.string.headers_a_20_bit_flow_label_clos_fabrics_and_lsrs), AppText.get(R.string.headers_devices_on_the_way_that_clear_the_flow), "ipv6.flow == 0xa3f12", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..63 (Word 1)",
                    fields = listOf(
                        HeaderField("ip6_plen", "Payload Length (16b)", "Payload Length (16b)", "Bits 0..15", 16f, 4..5, AppText.get(R.string.headers_0x0028_40_bytes_extension_hdrs_l4), AppText.get(R.string.headers_length_of_everything_after_the_fixed_40), AppText.get(R.string.headers_if_there_are_extension_headers_inside_they), "ipv6.plen == 40", "indigo"),
                        HeaderField("ip6_nh", "Next Header (8b)", "Next Hdr", "Bits 16..23", 8f, 6..6, "0x3a -> 58 (ICMPv6; 6=TCP, 17=UDP, 44=Fragment, 43=Routing/SRH)", AppText.get(R.string.headers_gives_the_type_of_the_next_header_l4_or_an), AppText.get(R.string.headers_some_acls_on_asics_break_on_a_long_chain), "ipv6.nxt == 58", "rose"),
                        HeaderField("ip6_hlim", "Hop Limit (8b)", "Hop Limit", "Bits 24..31", 8f, 7..7, "0x40 -> 64", AppText.get(R.string.headers_the_counterpart_of_the_ipv4_ttl_on), AppText.get(R.string.headers_for_ndp_ra_rs_ns_na_rfc_4861_requires_a), "ipv6.hlim == 64", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bytes 8..39 (128-bit Addresses)",
                    fields = listOf(
                        HeaderField("ip6_src", AppText.get(R.string.headers_source_ipv6_128_bits), "Source Address (16B)", "Bytes 8..23", 16f, 8..11, "fe80::... (Link-Local)", AppText.get(R.string.headers_128_bit_address_of_the_sender), AppText.get(R.string.headers_slaac_ndp_often_uses_the_fe80_link_local), "ipv6.src", "cyan"),
                        HeaderField("ip6_dst", AppText.get(R.string.headers_destination_ipv6_128_bits), "Destination Address (16B)", "Bytes 24..39", 16f, 12..15, AppText.get(R.string.headers_2001_db8_or_ff02_1_for_all_nodes), AppText.get(R.string.headers_128_bit_destination_address_including_an), AppText.get(R.string.headers_srv6_puts_128_bit_sids_from_the_segment), "ipv6.dst", "emerald")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_ip6_tap_fl",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_ecmp_hashing_of_encrypted_traffic_in_ipv6),
                    promptRu = AppText.get(R.string.headers_when_l4_ports_are_hidden_inside_ipsec_esp),
                    targetFieldId = "ip6_fl",
                    postMortemRu = AppText.get(R.string.headers_the_20_bit_flow_label_rfc_6437_together)
                ),
                PacketDissectChallenge(
                    id = "ch_ip6_decode_nh",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_identify_next_header_by_hex),
                    promptRu = AppText.get(R.string.headers_byte_6_is_0x3a_58_in_decimal_which_vital),
                    highlightBytes = 6..6,
                    expectedAnswers = listOf("icmpv6", "icmp6"),
                    inputHint = AppText.get(R.string.headers_enter_the_protocol_name),
                    postMortemRu = AppText.get(R.string.headers_next_header_58_0x3a_is_icmpv6_blocking)
                )
            )
        ),

        // 5. VXLAN
        ProtocolBlueprint(
            id = "proto_vxlan",
            name = AppText.get(R.string.headers_vxlan_encapsulation_rfc_7348),
            layerBadge = "Overlay • L2-over-L3",
            rfcRef = "RFC 7348 / EVPN",
            domain = NetworkDomain.OVERLAY_CLOUD,
            summaryRu = AppText.get(R.string.headers_the_8_byte_vxlan_header_on_top_of_outer),
            sampleBytes = listOf(
                "d4", "31", "12", "b5", // Outer UDP: Src Port=54321 (hash!), Dst Port=4789 (0x12b5)
                "00", "40", "00", "00", // UDP Len=64, UDP Checksum=0x0000
                "08", "00", "00", "00", // VXLAN Word 0: Flags=0x08 (I=1), Reserved
                "00", "27", "74", "00"  // VXLAN Word 1: VNI=0x002774 (10100), Reserved=0x00
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Outer UDP Header (8 Bytes)",
                    fields = listOf(
                        HeaderField("vx_usport", "Outer UDP Src Port (16b)", "UDP Src (Flow Hash)", "Bytes 0..1", 10f, 0..1, "0xd431 -> 54321 (Hash of Inner L2/L3/L4)", AppText.get(R.string.headers_the_vtep_hashes_the_inner_flow_and_puts), AppText.get(R.string.headers_if_the_src_port_is_fixed_a_broken_vtep_all), "udp.srcport", "emerald"),
                        HeaderField("vx_udport", "Outer UDP Dst Port (16b)", "UDP Dst: 4789", "Bytes 2..3", 8f, 2..3, "0x12b5 -> 4789 (IANA VXLAN)", AppText.get(R.string.headers_the_standard_vxlan_port_is_udp_4789_old), AppText.get(R.string.headers_different_ports_4789_vs_8472_on_a_linux), "udp.dstport == 4789", "cyan"),
                        HeaderField("vx_ucsum", "Outer UDP Checksum (16b)", "UDP Csum=0x0000", "Bytes 4..5 + 6..7", 14f, 4..7, AppText.get(R.string.headers_0x0000_ignored_for_ipv4_vxlan), AppText.get(R.string.headers_rfc_7348_recommends_0x0000_for_vxlan_over), AppText.get(R.string.headers_for_ipv6_under_rfc_8200_the_udp_checksum), "udp.checksum", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "VXLAN Word 0 (Bytes 8..11)",
                    fields = listOf(
                        HeaderField("vx_flags", "Flags (8b): RRRRIRRR", "Flags (I=1)", "Byte 8", 8f, 8..8, AppText.get(R.string.headers_0x08_i_bit_bit_3_0000_1000_1), AppText.get(R.string.headers_the_only_mandatory_bit_in_standard_vxlan), AppText.get(R.string.headers_if_the_i_bit_is_0_the_receiving_vtep_must), "vxlan.flags == 0x08", "rose"),
                        HeaderField("vx_res1", "Reserved (24b)", "Reserved (24 bits = 0)", "Bytes 9..11", 24f, 9..11, "0x000000", AppText.get(R.string.headers_three_reserved_bytes_filled_with_zeros_gbp), AppText.get(R.string.headers_uninitialized_bits_in_this_area_lead_to), "vxlan", "amber")
                    )
                ),
                HeaderRow(
                    wordLabel = "VXLAN Word 1 (Bytes 12..15)",
                    fields = listOf(
                        HeaderField("vx_vni", "VNI — VXLAN Network Identifier (24b)", "VNI (24 bits -> 16M segments)", "Bytes 12..14", 24f, 12..14, "0x002774 -> VNI 10100", AppText.get(R.string.headers_24_bit_segment_identifier_up_to_16_777_216), AppText.get(R.string.headers_a_mismatched_vni_or_evpn_route_target_on), "vxlan.vni == 10100", "cyan"),
                        HeaderField("vx_res2", "Reserved (8b)", "Res (8b)", "Byte 15", 8f, 15..15, "0x00", AppText.get(R.string.headers_the_last_reserved_byte_before_the_inner), AppText.get(R.string.headers_the_header_of_the_inner_guest_l2_frame), "vxlan", "indigo")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_vx_flip_ibit",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = AppText.get(R.string.headers_build_the_first_byte_of_vxlan_flags),
                    promptRu = AppText.get(R.string.headers_in_the_8_bit_flags_field_of_the_vxlan),
                    registerTitle = "Byte 8: VXLAN Flags (bit 7 .. bit 0)",
                    bitLabels = listOf("R7", "R6", "R5", "R4", "I", "R2", "R1", "R0"),
                    targetBitMask = 0x08,
                    postMortemRu = AppText.get(R.string.headers_the_i_bit_is_at_position_3_value_0x08)
                ),
                PacketDissectChallenge(
                    id = "ch_vx_tap_entropy",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_how_is_vxlan_balanced_over_ecmp_in_a_spine),
                    promptRu = AppText.get(R.string.headers_the_outer_vtep_ips_are_the_same_for_all),
                    targetFieldId = "vx_usport",
                    postMortemRu = AppText.get(R.string.headers_the_outer_udp_source_port_is_filled_with_a)
                ),
                PacketDissectChallenge(
                    id = "ch_vx_decode_vni",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_decode_the_24_bit_vni_from_a_dump),
                    promptRu = AppText.get(R.string.headers_the_3_highlighted_vni_bytes_are_00_27_74),
                    highlightBytes = 12..14,
                    expectedAnswers = listOf("10100", "vni 10100"),
                    inputHint = AppText.get(R.string.headers_enter_the_decimal_vni),
                    postMortemRu = "0x002774 = 2*4096 (8192) + 7*256 (1792) + 7*16 (112) + 4 = 10100."
                )
            )
        ),

        // 6. BGP-4 Message
        ProtocolBlueprint(
            id = "proto_bgp4",
            name = AppText.get(R.string.headers_bgp_4_header_and_update),
            layerBadge = "Control • TCP/179",
            rfcRef = "RFC 4271 • BGP-4",
            domain = NetworkDomain.ROUTING_L3,
            summaryRu = AppText.get(R.string.headers_the_19_byte_bgp_4_header_16b_marker_length),
            sampleBytes = listOf(
                "ff", "ff", "ff", "ff", "ff", "ff", "ff", "ff", // 0..7 Marker part 1
                "ff", "ff", "ff", "ff", "ff", "ff", "ff", "ff", // 8..15 Marker part 2
                "00", "3b", "02",                               // 16..17 Length=59, 18 Type=2 (UPDATE)
                "40"                                            // 19 Attr Flags: Optional=0, Transitive=1 (0x40)
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "BGP Common Header (Bytes 0..18)",
                    fields = listOf(
                        HeaderField("bgp_marker", AppText.get(R.string.headers_marker_16_bytes_0xff_ff), "Marker (16 bytes 0xFF)", "Bytes 0..15", 16f, 0..15, AppText.get(R.string.headers_16_bytes_of_solid_0xff_synchronization_in), AppText.get(R.string.headers_filled_with_ones_so_that_bgp_message), AppText.get(R.string.headers_losing_marker_synchronization_leads_to_a), "bgp", "indigo"),
                        HeaderField("bgp_len", "Length (16b)", "Len: 59B", "Bytes 16..17", 8f, 16..17, AppText.get(R.string.headers_0x003b_59_bytes_max_4096b_or_65535_with), AppText.get(R.string.headers_total_length_of_the_bgp_message_from_19_to), AppText.get(R.string.headers_a_keepalive_is_always_exactly_19_bytes), "bgp.length", "cyan"),
                        HeaderField("bgp_type", "Type (8b)", "Type=2 (UPDATE)", "Byte 18", 8f, 18..18, "1=OPEN, 2=UPDATE, 3=NOTIFICATION, 4=KEEPALIVE, 5=ROUTE-REFRESH", AppText.get(R.string.headers_bgp_message_type), AppText.get(R.string.headers_notification_type_3_means_the_session_is), "bgp.type == 2", "emerald")
                    )
                ),
                HeaderRow(
                    wordLabel = "UPDATE: Path Attribute Header",
                    fields = listOf(
                        HeaderField("bgp_aflags", "Attr Flags (8b): O T P E 0000", "Flags (O T P E)", "Byte 19", 10f, 19..19, AppText.get(R.string.headers_0x40_optional_0_transitive_1_well_known), AppText.get(R.string.headers_the_4_top_bits_o_optional_t_transitive), AppText.get(R.string.headers_an_unknown_optional_non_transitive), "bgp.update.path_attribute.flags", "rose"),
                        HeaderField("bgp_acode", "Attr Type Code (8b)", "Code (1..14+)", "Type Code", 11f, IntRange.EMPTY, "1=ORIGIN, 2=AS_PATH, 3=NEXT_HOP, 4=MED, 5=LOCAL_PREF, 8=COMMUNITY, 14=MP_REACH", AppText.get(R.string.headers_path_attribute_code_local_pref_5_is), AppText.get(R.string.headers_a_syntax_error_in_a_path_attribute_from), "bgp.update.path_attribute.type_code", "amber"),
                        HeaderField("bgp_nlri", "Withdrawn + NLRI Prefixes", "NLRI (Length+Prefix)", "Variable", 11f, IntRange.EMPTY, AppText.get(R.string.headers_compact_encoding_masklen_1b_prefix_bytes), AppText.get(R.string.headers_a_24_prefix_takes_1_3_4_bytes_in_mp_bgp), AppText.get(R.string.headers_if_the_address_family_is_not_negotiated), "bgp.nlri_prefix", "cyan")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_bgp_flip_attr",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = AppText.get(R.string.headers_build_path_attribute_flags_for_optional),
                    promptRu = AppText.get(R.string.headers_bgp_community_code_8_and_large_community),
                    registerTitle = "BGP Attribute Flags (O T P E 0 0 0 0)",
                    bitLabels = listOf("Opt(O)", "Trans(T)", "Part(P)", "Ext(E)", "0", "0", "0", "0"),
                    targetBitMask = 0xC0,
                    postMortemRu = AppText.get(R.string.headers_optional_bit_7_0x80_transitive_bit_6_0x40)
                ),
                PacketDissectChallenge(
                    id = "ch_bgp_tap_type",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_how_do_you_tell_a_route_announcement_from),
                    promptRu = AppText.get(R.string.headers_tap_the_field_of_the_common_bgp_header),
                    targetFieldId = "bgp_type",
                    postMortemRu = AppText.get(R.string.headers_the_type_field_byte_18_1_open_2_update_3)
                ),
                PacketDissectChallenge(
                    id = "ch_bgp_decode_keepalive_len",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_length_of_a_bgp_keepalive_message),
                    promptRu = AppText.get(R.string.headers_look_at_the_bgp_4_header_bytes_0_18_how),
                    highlightBytes = 0..18,
                    expectedAnswers = listOf("19", "19 bytes", AppText.get(R.string.headers_19_bytes)),
                    inputHint = AppText.get(R.string.headers_enter_the_number_of_bytes),
                    postMortemRu = AppText.get(R.string.headers_16_bytes_of_marker_2_bytes_of_length_1)
                )
            )
        ),

        // 7. OSPFv2 Header
        ProtocolBlueprint(
            id = "proto_ospfv2",
            name = AppText.get(R.string.headers_ospfv2_header_and_hello),
            layerBadge = "IGP • IP Proto 89",
            rfcRef = "RFC 2328 • OSPFv2",
            domain = NetworkDomain.ROUTING_L3,
            summaryRu = AppText.get(R.string.headers_the_24_byte_ospfv2_header_goes_directly),
            sampleBytes = listOf(
                "02", "01", "00", "2c", // Ver=2, Type=1 (Hello), Len=44
                "0a", "ff", "00", "01", // Router ID: 10.255.0.1
                "00", "00", "00", "00", // Area ID: 0.0.0.0 (Backbone)
                "a2", "1b", "00", "00", // Checksum, AuType=0 (Null)
                "00", "0a", "02", "01"  // Sample Hello snippet: HelloInt=10s, Opt=0x02(E-bit), Pri=1
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Bits 0..31 (Word 0)",
                    fields = listOf(
                        HeaderField("ospf_ver", "Version (8b)", "Ver=2", "Byte 0", 8f, 0..0, AppText.get(R.string.headers_2_ospfv2_for_ipv4_3_for_ospfv3), AppText.get(R.string.headers_ospf_version), AppText.get(R.string.headers_the_ip_protocol_number_is_89_here), "ospf.version == 2", "cyan"),
                        HeaderField("ospf_type", "Type (8b)", "Type=1 (Hello)", "Byte 1", 8f, 1..1, "1=Hello, 2=DBD, 3=LSR, 4=LSU, 5=LSAck", AppText.get(R.string.headers_ospf_packet_type), AppText.get(R.string.headers_it_is_in_type_2_dbd_that_the_interface_mtu), "ospf.msg == 1", "emerald"),
                        HeaderField("ospf_len", "Packet Length (16b)", "Length: 44B", "Bytes 2..3", 16f, 2..3, AppText.get(R.string.headers_0x002c_44_bytes), AppText.get(R.string.headers_length_of_the_ospf_packet_without_the_ip), AppText.get(R.string.headers_must_fit_into_the_interface_ip_mtu_or_be), "ospf.packet_length", "indigo")
                    )
                ),
                HeaderRow(
                    wordLabel = "Bits 32..95 (Words 1 & 2)",
                    fields = listOf(
                        HeaderField("ospf_rid", "Router ID (32b)", "Router ID: 10.255.0.1", "Bytes 4..7", 16f, 4..7, "10.255.0.1", AppText.get(R.string.headers_unique_32_bit_router_identifier_in_the), AppText.get(R.string.headers_a_duplicate_router_id_within_one_area_or), "ospf.srcrouter == 10.255.0.1", "amber"),
                        HeaderField("ospf_area", "Area ID (32b)", "Area ID: 0.0.0.0", "Bytes 8..11", 16f, 8..11, "0.0.0.0 (Area 0)", AppText.get(R.string.headers_ospf_area_identifier_must_match_exactly_on), AppText.get(R.string.headers_an_area_id_mismatch_silently_drops_hello), "ospf.area_id == 0.0.0.0", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Auth & Hello Options",
                    fields = listOf(
                        HeaderField("ospf_auth", "Checksum + AuType + Auth (12B)", "Csum + Auth", "Bytes 12..15+", 16f, 12..15, "AuType: 0=Null, 1=Plain, 2=MD5/SHA", AppText.get(R.string.headers_ospf_checksum_and_cryptographic), AppText.get(R.string.headers_a_wrong_md5_key_blocks_the_adjacency), "ospf.auth.type", "indigo"),
                        HeaderField("ospf_opts", "Options (8b): DC|EA|N/P|MC|E|...", "Hello Options (E / N-bit)", "Byte 18", 16f, 16..19, "0x02 -> E-bit = 1 (Normal Area; 0=Stub, N-bit=NSSA)", AppText.get(R.string.headers_area_capability_flags_the_e_bit), AppText.get(R.string.headers_if_the_area_is_a_stub_on_one_side_e_0_and), "ospf.v2.options.e == 1", "rose")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_ospf_flip_ebit",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = AppText.get(R.string.headers_build_the_options_byte_for_a_normal_not),
                    promptRu = AppText.get(R.string.headers_in_the_ospfv2_options_byte_dn_o_dc_ea_n_p),
                    registerTitle = "OSPF Options Byte (bit 7 .. bit 0)",
                    bitLabels = listOf("DN", "O", "DC", "EA", "N/P", "MC", "E", "MT"),
                    targetBitMask = 0x02,
                    postMortemRu = AppText.get(R.string.headers_the_e_bit_0x02_means_the_ability_to_accept)
                ),
                PacketDissectChallenge(
                    id = "ch_ospf_tap_rid",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_dr_bdr_and_nssa_translator_election),
                    promptRu = AppText.get(R.string.headers_tap_the_ospfv2_header_field_that_decides),
                    targetFieldId = "ospf_rid",
                    postMortemRu = AppText.get(R.string.headers_the_router_id_32_bits_bytes_4_7_must_be)
                ),
                PacketDissectChallenge(
                    id = "ch_ospf_decode_area",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_which_ip_protocol_does_ospfv2_use),
                    promptRu = AppText.get(R.string.headers_ospfv2_uses_neither_tcp_nor_udp_it_is),
                    highlightBytes = 0..3,
                    expectedAnswers = listOf("89"),
                    inputHint = AppText.get(R.string.headers_enter_the_ip_protocol_number),
                    postMortemRu = AppText.get(R.string.headers_ospf_runs_directly_over_ip_protocol_89_to)
                )
            )
        ),

        // 8. QUIC (HTTP/3)
        ProtocolBlueprint(
            id = "proto_quic",
            name = AppText.get(R.string.headers_quic_header_rfc_9000),
            layerBadge = "L4/L5 • UDP/443",
            rfcRef = "RFC 9000 • HTTP/3",
            domain = NetworkDomain.MODERN_PROTOCOLS,
            summaryRu = AppText.get(R.string.headers_a_modern_encrypted_transport_over_udp_443),
            sampleBytes = listOf(
                "c3",                   // Byte 0: Form=1(Long), Fixed=1, Type=00(Initial), Res=0, PktNumLen=11(4B)
                "00", "00", "00", "01", // Bytes 1..4: QUIC Version 1
                "08",                   // Byte 5: DCID Length = 8
                "9a", "bc", "11", "22", "33", "44", "55", "66", // Bytes 6..13: DCID (8 bytes)
                "00"                    // Byte 14: SCID Length = 0
            ),
            rows = listOf(
                HeaderRow(
                    wordLabel = "Byte 0 (QUIC Header Flags)",
                    fields = listOf(
                        HeaderField("q_form", "Header Form (1b)", "Form=1", "Bit 7", 6f, 0..0, "1 = Long Header (Initial/Handshake), 0 = Short Header (1-RTT Data)", AppText.get(R.string.headers_switches_the_format_the_long_header), AppText.get(R.string.headers_some_dpi_firewalls_mistakenly_cut_all), "quic.header_form == 1", "rose"),
                        HeaderField("q_fixed", "Fixed Bit (1b)", "Fix=1", "Bit 6", 6f, 0..0, AppText.get(R.string.headers_1_must_be_1_under_rfc_9000), AppText.get(R.string.headers_lets_you_tell_quic_from_stun_rtp_dtls_on), AppText.get(R.string.headers_packets_with_fixed_0_are_dropped_except), "quic.fixed_bit == 1", "amber"),
                        HeaderField("q_ltype", "Long Type (2b) + Specific (4b)", "Type (Initial/0RTT/HS) + PN Len", "Bits 5..0", 20f, 0..0, "00 = Initial, 01 = 0-RTT, 10 = Handshake, 11 = Retry", AppText.get(R.string.headers_sets_the_phase_of_the_tls_1_3_handshake), AppText.get(R.string.headers_the_first_initial_packet_must_be_padded_to), "quic.long.packet_type == 0", "cyan")
                    )
                ),
                HeaderRow(
                    wordLabel = "Version & Connection IDs",
                    fields = listOf(
                        HeaderField("q_ver", "Version (32b)", "Version: 0x00000001 (QUICv1)", "Bytes 1..4", 12f, 1..4, "0x00000001 (RFC 9000)", AppText.get(R.string.headers_quic_protocol_version_0x00000001_v1), AppText.get(R.string.headers_lets_the_transport_evolve_safely_without), "quic.version == 1", "emerald"),
                        HeaderField("q_dcid", "DCID Len (8b) + Destination Connection ID", "DCID (8B): 9abc112233445566", "Bytes 5..13", 20f, 5..13, "Len=8, DCID=9abc112233445566", AppText.get(R.string.headers_the_main_connection_identifier_instead_of), AppText.get(R.string.headers_l4_anycast_nlb_load_balancers_must_take), "quic.dcid", "indigo")
                    )
                )
            ),
            challenges = listOf(
                PacketDissectChallenge(
                    id = "ch_quic_tap_dcid",
                    kind = PacketChallengeKind.TAP_FIELD,
                    title = AppText.get(R.string.headers_connection_migration_on_a_switch_from_wi),
                    promptRu = AppText.get(R.string.headers_in_tcp_a_session_is_tied_to_the_4_tuple_ip),
                    targetFieldId = "q_dcid",
                    postMortemRu = AppText.get(R.string.headers_the_destination_connection_id_dcid)
                ),
                PacketDissectChallenge(
                    id = "ch_quic_decode_ver",
                    kind = PacketChallengeKind.DECODE_HEX,
                    title = AppText.get(R.string.headers_minimum_size_of_a_quic_initial_packet),
                    promptRu = AppText.get(R.string.headers_to_prevent_udp_amplification_ddos_and),
                    highlightBytes = 0..4,
                    expectedAnswers = listOf("1200", "1200 bytes", AppText.get(R.string.headers_1200_bytes)),
                    inputHint = AppText.get(R.string.headers_enter_the_minimum_size_in_bytes),
                    postMortemRu = AppText.get(R.string.headers_rfc_9000_section_14_1_requires_at_least)
                ),
                PacketDissectChallenge(
                    id = "ch_quic_flip_header",
                    kind = PacketChallengeKind.FLIP_BITS,
                    title = AppText.get(R.string.headers_build_the_first_byte_of_the_quic_long),
                    promptRu = AppText.get(R.string.headers_build_the_first_flags_byte_of_a_quic),
                    registerTitle = "Byte 0: QUIC Long Header Flags",
                    bitLabels = listOf("Form", "Fix", "Type1", "Type0", "Res1", "Res0", "PN1", "PN0"),
                    targetBitMask = 0xC3,
                    postMortemRu = AppText.get(R.string.headers_form_128_fix_64_pn1_2_pn0_1_0xc3_binary)
                )
            )
        )
    )

    fun findById(id: String): ProtocolBlueprint? = protocols.firstOrNull { it.id == id }
}
