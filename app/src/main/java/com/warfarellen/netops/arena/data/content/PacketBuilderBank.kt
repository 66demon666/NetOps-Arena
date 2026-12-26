package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.PacketScenario

/**
 * Built-in packet-building tasks: assemble the headers in order, then fill them in according to the brief.
 * Fields with options ask for knowledge (a protocol number, a type); fields without options are typed from the brief.
 */
object PacketBuilderBank {

    /** From simple to hard. */
    val scenarios: List<PacketScenario> by lazy {
        listOf(
            arpRequest(), ping(), dnsQuery(), httpGet(), synAck(), tlsHello(), dhcpDiscover(), tracerouteProbe(), voiceInVlan(), secondFragment()
        )
    }

    fun byId(id: String): PacketScenario? = scenarios.firstOrNull { it.id == id }

    private const val PC_MAC = "3C:52:82:4A:10:0A"
    private const val GW_MAC = "00:1B:17:00:01:01"
    private val PC = AppText.get(R.string.packet_tasks_pc_ip_192_168_1_10_24_mac, PC_MAC)
    private val GATEWAY = AppText.get(R.string.packet_tasks_gateway_ip_192_168_1_1_mac, GW_MAC)
    private val VIA_GATEWAY = AppText.get(R.string.packet_tasks_the_receiver_is_in_another_network_so_the)

    /** A value the learner types, taken or worked out from the brief. */
    private fun typed(id: String, name: String, correct: String, why: String) = BuilderField(id, name, emptyList(), correct, why)

    private fun choice(id: String, name: String, correct: String, why: String, vararg options: String) =
        BuilderField(id, name, options.toList(), correct, why)

    private fun eth(dst: String, whyDst: String, src: String, whySrc: String, type: String, whyType: String) = BuilderLayer(
        "eth", "Ethernet II", AppText.get(R.string.packet_tasks_link_layer_frame_mac_addresses_and_the),
        listOf(
            typed("dst", AppText.get(R.string.packet_tasks_destination_mac), dst, whyDst),
            typed("src", AppText.get(R.string.packet_tasks_source_mac), src, whySrc),
            choice("ethertype", "EtherType", type, whyType, "0x0800", "0x0806", if (type == "0x8100") "0x8100" else "0x86DD")
        )
    )

    private fun ethIpv4(dst: String, whyDst: String, src: String = PC_MAC, whySrc: String = AppText.get(R.string.packet_tasks_the_pc_sends_the_frame_so_the_source_is)) =
        eth(dst, whyDst, src, whySrc, "0x0800", AppText.get(R.string.packet_tasks_0x0800_means_there_is_an_ipv4_packet))

    private fun ipv4(src: String, dst: String, proto: String, whyProto: String, whyDst: String, vararg extra: BuilderField, whySrc: String = AppText.get(R.string.packet_tasks_the_source_is_the_address_of_the_node_that)) = BuilderLayer(
        "ip4", "IPv4", AppText.get(R.string.packet_tasks_network_layer_sender_and_receiver),
        extra.toList() + listOf(
            choice("protocol", "Protocol", proto, whyProto, "1", "6", "17"),
            typed("src", AppText.get(R.string.packet_tasks_source_ip), src, whySrc),
            typed("dst", AppText.get(R.string.packet_tasks_destination_ip), dst, whyDst)
        )
    )

    private val TCP_ROLE = AppText.get(R.string.packet_tasks_transport_layer_ports_sequence_numbers)
    private val UDP_ROLE = AppText.get(R.string.packet_tasks_connectionless_transport_layer_ports_and)

    private val tcpDistractor = BuilderLayer("tcp", "TCP", "", whyNotRu = AppText.get(R.string.packet_tasks_tcp_is_not_needed_this_exchange_works))
    private val udpDistractor = BuilderLayer("udp", "UDP", "", whyNotRu = AppText.get(R.string.packet_tasks_udp_is_not_needed_this_exchange_needs))
    private val arpDistractor = BuilderLayer("arp", "ARP", "", whyNotRu = AppText.get(R.string.packet_tasks_arp_works_without_ip_and_does_not_carry))
    private val icmpDistractor = BuilderLayer("icmp", "ICMP", "", whyNotRu = AppText.get(R.string.packet_tasks_icmp_is_for_diagnostics_and_errors_not_for))
    private val ip4Distractor = BuilderLayer("ip4", "IPv4", "", whyNotRu = AppText.get(R.string.packet_tasks_there_is_no_ipv4_in_this_packet_the))

    private fun arpRequest() = PacketScenario(
        "build_arp_request", AppText.get(R.string.packet_tasks_arp_request),
        AppText.get(R.string.packet_tasks_the_pc_wants_to_send_a_packet_through_the),
        layers = listOf(
            eth(
                "FF:FF:FF:FF:FF:FF", AppText.get(R.string.packet_tasks_the_gateways_mac_is_still_unknown_so_the),
                PC_MAC, AppText.get(R.string.packet_tasks_the_pc_sends_the_frame_and_the_reply_will),
                "0x0806", AppText.get(R.string.packet_tasks_arp_has_the_ethertype_0x0806_0x0800_is)
            ),
            BuilderLayer("arp", "ARP", AppText.get(R.string.packet_tasks_maps_an_ip_address_to_a_mac_address), listOf(
                choice("opcode", AppText.get(R.string.packet_tasks_operation_code), "1", AppText.get(R.string.packet_tasks_a_request_is_1_a_reply_is_2_code_3_belongs), "1", "2", "3"),
                typed("sha", AppText.get(R.string.packet_tasks_sender_mac), PC_MAC, AppText.get(R.string.packet_tasks_the_sender_names_itself_so_that_it_can_be)),
                typed("spa", AppText.get(R.string.packet_tasks_sender_ip), "192.168.1.10", AppText.get(R.string.packet_tasks_the_sender_of_the_request_is_the_pc_with)),
                typed("tha", AppText.get(R.string.packet_tasks_target_mac), "00:00:00:00:00:00", AppText.get(R.string.packet_tasks_this_is_the_very_address_being_asked_for)),
                typed("tpa", AppText.get(R.string.packet_tasks_target_ip), "192.168.1.1", AppText.get(R.string.packet_tasks_the_pc_is_looking_for_the_gateways_mac_and))
            ))
        ),
        distractors = listOf(ip4Distractor, icmpDistractor),
        spec = listOf(PC, AppText.get(R.string.packet_tasks_gateway_ip_192_168_1_1_mac_unknown))
    )

    private fun ping() = PacketScenario(
        "build_ping", AppText.get(R.string.packet_tasks_ping_with_a_given_ttl),
        AppText.get(R.string.packet_tasks_the_administrator_started_a_ping_to_a),
        layers = listOf(
            ethIpv4("9C:93:4E:00:00:20", AppText.get(R.string.packet_tasks_the_printer_is_in_the_same_network_192_168)),
            ipv4(
                "192.168.1.10", "192.168.1.20", "1", AppText.get(R.string.packet_tasks_icmp_has_protocol_number_1_tcp_is_6_udp_is), AppText.get(R.string.packet_tasks_the_printer_is_being_pinged_its_ip_is_192),
                typed("ttl", "TTL", "5", AppText.get(R.string.packet_tasks_the_brief_says_the_ttl_is_5_not_the_usual))
            ),
            BuilderLayer("icmp", "ICMP", AppText.get(R.string.packet_tasks_network_service_messages_type_code), listOf(
                choice("type", AppText.get(R.string.packet_tasks_message_type), "8", AppText.get(R.string.packet_tasks_echo_request_has_type_8_echo_reply_is_0), "0", "3", "8"),
                choice("code", AppText.get(R.string.packet_tasks_code), "0", AppText.get(R.string.packet_tasks_the_code_of_an_echo_request_and_an_echo), "0", "1", "3"),
                typed("id", AppText.get(R.string.packet_tasks_identifier), "4097", AppText.get(R.string.packet_tasks_there_is_one_identifier_for_the_whole_ping)),
                typed("seq", AppText.get(R.string.packet_tasks_number), "3", AppText.get(R.string.packet_tasks_numbering_starts_at_1_so_the_third_request))
            ))
        ),
        distractors = listOf(tcpDistractor, udpDistractor),
        spec = listOf(
            PC, GATEWAY, AppText.get(R.string.packet_tasks_printer_ip_192_168_1_20_24_mac_9c_93_4e_00), "TTL 5",
            AppText.get(R.string.packet_tasks_run_identifier_4097_requests_are_numbered)
        )
    )

    private fun dnsQuery() = PacketScenario(
        "build_dns_query", AppText.get(R.string.packet_tasks_dns_query_for_an_address),
        AppText.get(R.string.packet_tasks_the_pc_opens_a_website_and_first_asks_the),
        layers = listOf(
            ethIpv4("00:0C:29:5D:00:35", AppText.get(R.string.packet_tasks_the_dns_server_is_in_the_same_network_so)),
            ipv4("192.168.1.10", "192.168.1.53", "17", AppText.get(R.string.packet_tasks_an_ordinary_dns_query_goes_over_udp), AppText.get(R.string.packet_tasks_the_query_is_addressed_to_the_dns_server)),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                typed("sport", AppText.get(R.string.packet_tasks_source_port), "53124", AppText.get(R.string.packet_tasks_the_clients_temporary_port_from_the_brief_2)),
                choice("dport", AppText.get(R.string.packet_tasks_destination_port), "53", AppText.get(R.string.packet_tasks_dns_servers_listen_on_port_53_67_is_a_dhcp), "53", "67", "123")
            )),
            BuilderLayer("dns", "DNS", AppText.get(R.string.packet_tasks_application_layer_a_header_with_flags_and), listOf(
                choice("qr", AppText.get(R.string.packet_tasks_qr_bit), "0", AppText.get(R.string.packet_tasks_qr_0_in_a_query_qr_1_in_a_reply), "0", "1"),
                typed("flags", AppText.get(R.string.packet_tasks_flags), "RD", AppText.get(R.string.packet_tasks_rd_recursion_desired_asks_the_server_to_go)),
                typed("qname", AppText.get(R.string.packet_tasks_name_qname), "www.example.com", AppText.get(R.string.packet_tasks_the_name_whose_address_the_pc_needs)),
                choice("qtype", AppText.get(R.string.packet_tasks_record_type_qtype), "1", AppText.get(R.string.packet_tasks_an_ipv4_address_is_kept_in_an_a_record_its), "1", "15", "28")
            ))
        ),
        distractors = listOf(tcpDistractor, icmpDistractor),
        spec = listOf(
            PC, GATEWAY, AppText.get(R.string.packet_tasks_dns_server_ip_192_168_1_53_24_mac_00_0c_29), AppText.get(R.string.packet_tasks_client_port_53124),
            AppText.get(R.string.packet_tasks_the_ipv4_address_of_the_name_www_example)
        )
    )

    private fun httpGet() = PacketScenario(
        "build_http_get", AppText.get(R.string.packet_tasks_http_get_through_the_gateway),
        AppText.get(R.string.packet_tasks_the_pc_asks_a_web_server_on_the_internet),
        layers = listOf(
            ethIpv4(GW_MAC, VIA_GATEWAY),
            ipv4("192.168.1.10", "203.0.113.80", "6", AppText.get(R.string.packet_tasks_http_works_over_tcp_and_tcp_has_protocol), AppText.get(R.string.packet_tasks_the_packet_is_addressed_to_the_web_server)),
            BuilderLayer("tcp", "TCP", TCP_ROLE, listOf(
                typed("sport", AppText.get(R.string.packet_tasks_source_port), "51514", AppText.get(R.string.packet_tasks_the_clients_temporary_port_from_the_brief)),
                choice("dport", AppText.get(R.string.packet_tasks_destination_port), "80", AppText.get(R.string.packet_tasks_plain_http_listens_on_port_80_443_is_https), "53", "80", "443"),
                typed("flags", AppText.get(R.string.packet_tasks_flags), "PSH, ACK", AppText.get(R.string.packet_tasks_the_connection_is_open_so_ack_is_set_in))
            )),
            BuilderLayer("http", "HTTP", AppText.get(R.string.packet_tasks_application_layer_the_request_text_get))
        ),
        distractors = listOf(udpDistractor, arpDistractor),
        spec = listOf(
            PC, GATEWAY, AppText.get(R.string.packet_tasks_web_server_ip_203_0_113_80_standard_port), AppText.get(R.string.packet_tasks_client_port_51514),
            AppText.get(R.string.packet_tasks_the_request_fits_into_one_segment_and_the)
        )
    )

    private fun synAck() = PacketScenario(
        "build_syn_ack", AppText.get(R.string.packet_tasks_the_second_step_of_the_tcp_handshake),
        AppText.get(R.string.packet_tasks_a_client_has_sent_a_syn_to_the_server),
        layers = listOf(
            ethIpv4(
                PC_MAC, AppText.get(R.string.packet_tasks_the_server_is_replying_so_the_receiver_is),
                src = "00:50:56:AA:00:05", whySrc = AppText.get(R.string.packet_tasks_the_server_sends_the_frame)
            ),
            ipv4("192.168.1.5", "192.168.1.10", "6", AppText.get(R.string.packet_tasks_the_handshake_goes_over_tcp_protocol), AppText.get(R.string.packet_tasks_the_reply_goes_to_the_client_so_the), whySrc = AppText.get(R.string.packet_tasks_the_server_sends_the_reply_its_ip_is_192)),
            BuilderLayer("tcp", "TCP", TCP_ROLE, listOf(
                typed("sport", AppText.get(R.string.packet_tasks_source_port), "8443", AppText.get(R.string.packet_tasks_the_server_replies_from_the_port_the_syn)),
                typed("dport", AppText.get(R.string.packet_tasks_destination_port), "50600", AppText.get(R.string.packet_tasks_the_reply_goes_to_the_clients_temporary)),
                typed("seq", AppText.get(R.string.packet_tasks_sequence_number), "7000", AppText.get(R.string.packet_tasks_the_server_starts_its_own_numbering_with)),
                typed("ack", AppText.get(R.string.packet_tasks_acknowledgment_number), "1001", AppText.get(R.string.packet_tasks_a_syn_takes_one_number_so_the_server)),
                typed("flags", AppText.get(R.string.packet_tasks_flags), "SYN, ACK", AppText.get(R.string.packet_tasks_ack_acknowledges_the_clients_syn_syn_opens)),
                typed("window", AppText.get(R.string.packet_tasks_window), "8192", AppText.get(R.string.packet_tasks_the_size_of_the_servers_window_is_given_in))
            ))
        ),
        distractors = listOf(
            udpDistractor,
            BuilderLayer("tls", "TLS", "", whyNotRu = AppText.get(R.string.packet_tasks_tls_starts_only_after_the_tcp_handshake))
        ),
        spec = listOf(
            AppText.get(R.string.packet_tasks_client_ip_192_168_1_10_24_mac_port_50600, PC_MAC), AppText.get(R.string.packet_tasks_server_ip_192_168_1_5_24_mac_00_50_56_aa),
            AppText.get(R.string.packet_tasks_the_clients_syn_came_with_sequence_number), AppText.get(R.string.packet_tasks_the_server_starts_with_its_own_number_7000)
        )
    )

    private fun tlsHello() = PacketScenario(
        "build_tls_ipv6", AppText.get(R.string.packet_tasks_tls_handshake_over_ipv6),
        AppText.get(R.string.packet_tasks_the_pc_opens_an_https_website_in_an_ipv6),
        layers = listOf(
            eth(
                GW_MAC, VIA_GATEWAY, PC_MAC, AppText.get(R.string.packet_tasks_the_pc_sends_the_frame_so_the_source_is),
                "0x86DD", AppText.get(R.string.packet_tasks_0x86dd_means_there_is_an_ipv6_packet)
            ),
            BuilderLayer("ip6", "IPv6", AppText.get(R.string.packet_tasks_network_layer_128_bit_addresses_a_next), listOf(
                choice("nexthdr", "Next Header", "6", AppText.get(R.string.packet_tasks_tcp_has_number_6_just_like_in_ipv4_17_is), "6", "17", "58"),
                typed("src", AppText.get(R.string.packet_tasks_source_ip), "2001:db8:1::10", AppText.get(R.string.packet_tasks_a_global_address_is_used_to_reach_the)),
                typed("dst", AppText.get(R.string.packet_tasks_destination_ip), "2001:db8:80::443", AppText.get(R.string.packet_tasks_the_packet_is_addressed_to_the_server))
            )),
            BuilderLayer("tcp", "TCP", TCP_ROLE, listOf(
                typed("sport", AppText.get(R.string.packet_tasks_source_port), "52044", AppText.get(R.string.packet_tasks_the_clients_temporary_port_from_the_brief)),
                choice("dport", AppText.get(R.string.packet_tasks_destination_port), "443", AppText.get(R.string.packet_tasks_https_listens_on_port_443_80_is_http), "22", "80", "443"),
                typed("flags", AppText.get(R.string.packet_tasks_flags), "PSH, ACK", AppText.get(R.string.packet_tasks_the_connection_is_open_so_ack_is_set_the))
            )),
            BuilderLayer("tls", "TLS", AppText.get(R.string.packet_tasks_a_tls_record_type_version_length_then_the), listOf(
                choice("rectype", AppText.get(R.string.packet_tasks_record_type), "22", AppText.get(R.string.packet_tasks_clienthello_is_carried_in_a_record_of_type), "21", "22", "23"),
                typed("version", AppText.get(R.string.packet_tasks_version), "0x0301", AppText.get(R.string.packet_tasks_the_code_from_the_brief_clients_still))
            ))
        ),
        distractors = listOf(ip4Distractor, udpDistractor),
        spec = listOf(
            AppText.get(R.string.packet_tasks_pc_ip_2001_db8_1_10_64_and_fe80_10_mac, PC_MAC), AppText.get(R.string.packet_tasks_gateway_ip_fe80_1_mac, GW_MAC),
            AppText.get(R.string.packet_tasks_server_ip_2001_db8_80_443_standard_port), AppText.get(R.string.packet_tasks_client_port_52044_pass_the_data_to_the),
            AppText.get(R.string.packet_tasks_version_in_the_tls_record_0x0301_for)
        )
    )

    private fun dhcpDiscover() = PacketScenario(
        "build_dhcp_discover", AppText.get(R.string.packet_tasks_looking_for_a_dhcp_server),
        AppText.get(R.string.packet_tasks_a_laptop_has_just_been_plugged_into_the),
        layers = listOf(
            ethIpv4(
                "FF:FF:FF:FF:FF:FF", AppText.get(R.string.packet_tasks_nobody_knows_where_the_server_is_so),
                src = "A4:5E:60:C1:22:33", whySrc = AppText.get(R.string.packet_tasks_a_laptop_always_has_a_mac_even_without_an)
            ),
            ipv4(
                "0.0.0.0", "255.255.255.255", "17", AppText.get(R.string.packet_tasks_dhcp_works_over_udp_protocol_number_17_tcp),
                AppText.get(R.string.packet_tasks_the_servers_address_is_unknown_so_the), whySrc = AppText.get(R.string.packet_tasks_there_is_no_own_address_yet_and_zeros)
            ),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                choice("sport", AppText.get(R.string.packet_tasks_source_port), "68", AppText.get(R.string.packet_tasks_a_dhcp_client_works_from_port_68_and_the), "53", "67", "68"),
                choice("dport", AppText.get(R.string.packet_tasks_destination_port), "67", AppText.get(R.string.packet_tasks_a_dhcp_server_listens_on_port_67_68_is_the), "53", "67", "68")
            )),
            BuilderLayer("dhcp", "DHCP", AppText.get(R.string.packet_tasks_application_layer_exchange_number), listOf(
                choice("op", "op", "1", AppText.get(R.string.packet_tasks_op_1_in_client_messages_bootrequest_op_2), "1", "2"),
                typed("xid", AppText.get(R.string.packet_tasks_exchange_number_xid), "0x3903F326", AppText.get(R.string.packet_tasks_the_client_uses_this_number_to_recognize))
            ))
        ),
        distractors = listOf(arpDistractor, tcpDistractor),
        spec = listOf(AppText.get(R.string.packet_tasks_laptop_mac_a4_5e_60_c1_22_33_no_ip_address), AppText.get(R.string.packet_tasks_exchange_number_0x3903f326))
    )

    private fun tracerouteProbe() = PacketScenario(
        "build_traceroute", AppText.get(R.string.packet_tasks_a_traceroute_probe),
        AppText.get(R.string.packet_tasks_the_traceroute_command_on_linux_looks_for),
        layers = listOf(
            ethIpv4(GW_MAC, VIA_GATEWAY),
            ipv4(
                "192.168.1.10", "198.51.100.7", "17", AppText.get(R.string.packet_tasks_traceroute_probes_on_linux_go_over_udp),
                AppText.get(R.string.packet_tasks_all_probes_have_the_same_destination),
                typed("ttl", "TTL", "3", AppText.get(R.string.packet_tasks_every_node_decreases_the_ttl_by_1_with_ttl))
            ),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                typed("sport", AppText.get(R.string.packet_tasks_source_port), "47001", AppText.get(R.string.packet_tasks_the_source_port_from_the_brief)),
                typed("dport", AppText.get(R.string.packet_tasks_destination_port), "33440", AppText.get(R.string.packet_tasks_before_this_probe_2_nodes_took_3_probes))
            ))
        ),
        distractors = listOf(
            BuilderLayer("icmp", "ICMP", "", whyNotRu = AppText.get(R.string.packet_tasks_the_replies_of_the_nodes_come_in_icmp_the)),
            BuilderLayer("tcp", "TCP", "", whyNotRu = AppText.get(R.string.packet_tasks_an_ordinary_traceroute_probe_on_linux_does))
        ),
        spec = listOf(
            PC, GATEWAY, AppText.get(R.string.packet_tasks_server_ip_198_51_100_7), AppText.get(R.string.packet_tasks_3_probes_go_to_every_node),
            AppText.get(R.string.packet_tasks_the_port_of_the_first_probe_is_33434_and), AppText.get(R.string.packet_tasks_source_port_47001)
        )
    )

    private fun voiceInVlan() = PacketScenario(
        "build_voice_vlan", AppText.get(R.string.packet_tasks_voice_in_a_tagged_frame),
        AppText.get(R.string.packet_tasks_an_ip_phone_is_talking_to_a_phone_in),
        layers = listOf(
            eth(
                "00:1B:17:00:14:01", VIA_GATEWAY, "80:5E:C0:12:34:56", AppText.get(R.string.packet_tasks_the_phone_sends_the_frame),
                "0x8100", AppText.get(R.string.packet_tasks_0x8100_means_that_an_802_1q_tag_follows)
            ),
            BuilderLayer("vlan", "802.1Q", AppText.get(R.string.packet_tasks_the_vlan_tag_priority_vlan_number_and_the), listOf(
                typed("pcp", "PCP", "5", AppText.get(R.string.packet_tasks_the_priority_of_the_frame_on_the_link)),
                typed("vid", "VLAN ID", "20", AppText.get(R.string.packet_tasks_the_voice_vlan_from_the_brief)),
                choice("ethertype", "EtherType", "0x0800", AppText.get(R.string.packet_tasks_there_is_an_ipv4_packet_inside_the_tag), "0x0800", "0x0806", "0x8100")
            )),
            ipv4(
                "10.20.0.15", "10.30.0.15", "17", AppText.get(R.string.packet_tasks_voice_goes_over_udp_protocol_number_17), AppText.get(R.string.packet_tasks_the_packet_is_addressed_to_the_second),
                typed("dscp", "DSCP", "46", AppText.get(R.string.packet_tasks_the_ef_class_expedited_forwarding_has_the))
            ),
            BuilderLayer("udp", "UDP", UDP_ROLE, listOf(
                typed("sport", AppText.get(R.string.packet_tasks_source_port), "16384", AppText.get(R.string.packet_tasks_the_port_of_the_first_phone)),
                typed("dport", AppText.get(R.string.packet_tasks_destination_port), "16390", AppText.get(R.string.packet_tasks_the_port_of_the_second_phone_agreed_when))
            )),
            BuilderLayer("rtp", "RTP", AppText.get(R.string.packet_tasks_voice_codec_type_packet_number_and), listOf(
                choice("pt", AppText.get(R.string.packet_tasks_payload_type), "8", "8 — G.711 A-law (PCMA). 0 — G.711 µ-law (PCMU), 18 — G.729.", "0", "8", "18"),
                typed("seq", AppText.get(R.string.packet_tasks_number), "501", AppText.get(R.string.packet_tasks_the_number_grows_by_1_with_every_packet)),
                typed("timestamp", AppText.get(R.string.packet_tasks_timestamp), "80160", AppText.get(R.string.packet_tasks_the_timestamp_grows_by_the_number_of))
            ))
        ),
        distractors = listOf(tcpDistractor, arpDistractor),
        spec = listOf(
            AppText.get(R.string.packet_tasks_phone_ip_10_20_0_15_24_mac_80_5e_c0_12_34), AppText.get(R.string.packet_tasks_gateway_ip_10_20_0_1_mac_00_1b_17_00_14_01),
            AppText.get(R.string.packet_tasks_second_phone_ip_10_30_0_15_port_16390), AppText.get(R.string.packet_tasks_voice_vlan_20_priority_pcp_5_class_dscp_ef),
            AppText.get(R.string.packet_tasks_codec_g_711_a_law_8000_samples_per_second), AppText.get(R.string.packet_tasks_previous_packet_number_500_timestamp_80000)
        )
    )

    private fun secondFragment() = PacketScenario(
        "build_fragment", AppText.get(R.string.packet_tasks_the_second_ip_fragment),
        AppText.get(R.string.packet_tasks_the_pc_has_sent_over_udp_a_block_that_does),
        layers = listOf(
            ethIpv4(GW_MAC, VIA_GATEWAY),
            ipv4(
                "192.168.1.10", "198.51.100.7", "17", AppText.get(R.string.packet_tasks_the_protocol_field_is_the_same_in_all), AppText.get(R.string.packet_tasks_the_addresses_in_all_fragments_are_the),
                typed("length", AppText.get(R.string.packet_tasks_packet_length), "1500", AppText.get(R.string.packet_tasks_the_length_of_this_fragment_with_its)),
                typed("identification", AppText.get(R.string.packet_tasks_identification), "7777", AppText.get(R.string.packet_tasks_all_fragments_share_the_identifier_it_is)),
                typed("flags", AppText.get(R.string.packet_tasks_flags), "MF", AppText.get(R.string.packet_tasks_one_more_fragment_follows_this_one_so_mf)),
                typed("fragmentoffset", AppText.get(R.string.packet_tasks_offset), "185", AppText.get(R.string.packet_tasks_there_are_1480_bytes_of_data_before_this))
            ),
            BuilderLayer("data", AppText.get(R.string.packet_tasks_data), AppText.get(R.string.packet_tasks_the_continuation_of_the_block_bytes_1480))
        ),
        distractors = listOf(
            BuilderLayer("udp", "UDP", "", whyNotRu = AppText.get(R.string.packet_tasks_the_udp_header_stayed_in_the_first)),
            icmpDistractor
        ),
        spec = listOf(
            PC, GATEWAY, AppText.get(R.string.packet_tasks_server_ip_198_51_100_7), AppText.get(R.string.packet_tasks_mtu_1500_the_ip_header_takes_20_bytes_no),
            AppText.get(R.string.packet_tasks_ip_cuts_4000_bytes_the_udp_header_and_the), AppText.get(R.string.packet_tasks_identifier_of_the_original_packet_7777)
        )
    )
}
