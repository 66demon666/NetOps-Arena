package com.warfarellen.netops.arena.data.content

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.LieTask

/** Built-in tasks of "catch the AI lying": checked by hand, they work without an AI key. */
object LieBank {

    private fun task(
        id: String, level: Int, topicId: String, title: String, intro: String,
        lie: Int, truth: String, proof: String, cost: String, vararg statements: String
    ) = LieTask("lie_$id", title, intro, statements.toList(), lie, truth, proof, cost, level, topicId)

    val tasks: List<LieTask> = listOf(
        task(
            "arp", 1, "top_ethernet_arp", AppText.get(R.string.lie_bank_how_a_host_finds_its_neighbor), AppText.get(R.string.lie_bank_what_happens_before_the_first_packet),
            lie = 3,
            truth = AppText.get(R.string.lie_bank_if_the_destination_is_in_another_subnet_2),
            proof = AppText.get(R.string.lie_bank_arp_does_not_leave_its_subnet_a_router),
            cost = AppText.get(R.string.lie_bank_an_engineer_looks_in_the_arp_table_for_a),
            AppText.get(R.string.lie_bank_before_sending_a_packet_to_a_neighbor_in),
            AppText.get(R.string.lie_bank_if_there_is_no_entry_the_host_sends_an_arp),
            AppText.get(R.string.lie_bank_the_owner_of_the_requested_ip_address),
            AppText.get(R.string.lie_bank_if_the_destination_is_in_another_subnet),
            AppText.get(R.string.lie_bank_a_switch_remembers_which_port_the_source)
        ),
        task(
            "ipfwd", 1, "top_ip_forwarding", AppText.get(R.string.lie_bank_the_path_of_a_packet_through_a_router), AppText.get(R.string.lie_bank_what_a_router_does_with_a_transit_packet),
            lie = 1,
            truth = AppText.get(R.string.lie_bank_the_destination_ip_address_does_not_change),
            proof = AppText.get(R.string.lie_bank_capture_traffic_before_and_after_the),
            cost = AppText.get(R.string.lie_bank_people_look_in_a_dump_for_the_address_of),
            AppText.get(R.string.lie_bank_of_all_matching_routes_the_one_with_the),
            AppText.get(R.string.lie_bank_when_forwarding_a_router_replaces_the),
            AppText.get(R.string.lie_bank_every_router_on_the_path_decreases_the_ttl),
            AppText.get(R.string.lie_bank_when_the_ttl_reaches_zero_the_packet_is),
            AppText.get(R.string.lie_bank_the_route_0_0_0_0_0_is_used_only_if_no)
        ),
        task(
            "cidr", 1, "top_cidr_vlsm", AppText.get(R.string.lie_bank_the_subnet_192_168_10_0_26), AppText.get(R.string.lie_bank_taking_one_subnet_apart_address_by_address),
            lie = 4,
            truth = AppText.get(R.string.lie_bank_the_address_192_168_10_70_is_in_the_next),
            proof = AppText.get(R.string.lie_bank_a_26_subnet_has_64_addresses_so_the),
            cost = AppText.get(R.string.lie_bank_a_server_gets_an_address_from_the),
            AppText.get(R.string.lie_bank_the_subnet_192_168_10_0_26_has_64),
            AppText.get(R.string.lie_bank_the_mask_of_this_subnet_in_decimal_form_is),
            AppText.get(R.string.lie_bank_the_broadcast_address_of_the_subnet_is_192),
            AppText.get(R.string.lie_bank_a_24_network_splits_into_exactly_four),
            AppText.get(R.string.lie_bank_the_address_192_168_10_70_belongs_to_this),
            AppText.get(R.string.lie_bank_the_first_address_192_168_10_0_stands_for)
        ),
        task(
            "dhcp", 1, "top_dhcp", AppText.get(R.string.lie_bank_how_a_computer_gets_its_address), AppText.get(R.string.lie_bank_the_four_dhcp_messages_and_what_is_around),
            lie = 2,
            truth = AppText.get(R.string.lie_bank_it_is_the_other_way_round_the_server),
            proof = AppText.get(R.string.lie_bank_rfc_2131_messages_to_the_server_go_to_port),
            cost = AppText.get(R.string.lie_bank_the_ports_get_swapped_in_a_firewall_rule),
            AppText.get(R.string.lie_bank_the_exchange_has_four_messages_discover),
            AppText.get(R.string.lie_bank_discover_is_sent_as_a_broadcast_because),
            AppText.get(R.string.lie_bank_the_server_listens_for_requests_on_udp),
            AppText.get(R.string.lie_bank_if_the_server_is_in_another_subnet_a_dhcp),
            AppText.get(R.string.lie_bank_normally_a_client_tries_to_renew_its_lease)
        ),
        task(
            "vlan", 1, "top_vlan_stp", AppText.get(R.string.lie_bank_vlans_on_one_switch), AppText.get(R.string.lie_bank_how_one_switch_turns_into_several),
            lie = 3,
            truth = AppText.get(R.string.lie_bank_frames_do_not_pass_between_different_vlans),
            proof = AppText.get(R.string.lie_bank_every_vlan_is_a_separate_broadcast_domain),
            cost = AppText.get(R.string.lie_bank_a_printer_is_moved_to_another_vlan_with),
            AppText.get(R.string.lie_bank_a_port_in_access_mode_gives_frames_to_the),
            AppText.get(R.string.lie_bank_a_trunk_carries_frames_of_several_vlans),
            AppText.get(R.string.lie_bank_the_802_1q_tag_takes_4_bytes_in_the_frame),
            AppText.get(R.string.lie_bank_two_computers_in_different_vlans_exchange),
            AppText.get(R.string.lie_bank_on_cisco_switches_frames_of_the_native)
        ),
        task(
            "dns", 1, "top_dns", AppText.get(R.string.lie_bank_who_is_responsible_for_names), AppText.get(R.string.lie_bank_how_a_website_name_turns_into_an_address),
            lie = 4,
            truth = AppText.get(R.string.lie_bank_dns_uses_tcp_too_port_53_tcp_carries),
            proof = AppText.get(R.string.lie_bank_if_a_reply_is_cut_short_the_server_sets),
            cost = AppText.get(R.string.lie_bank_the_port_gets_closed_almost_everything),
            AppText.get(R.string.lie_bank_a_recursive_server_goes_through_the_root),
            AppText.get(R.string.lie_bank_the_ttl_of_a_record_shows_for_how_many),
            AppText.get(R.string.lie_bank_a_cname_record_points_to_another_name_not),
            AppText.get(R.string.lie_bank_the_reply_that_a_name_does_not_exist_is),
            AppText.get(R.string.lie_bank_port_53_tcp_can_be_closed_on_the_firewall)
        ),
        task(
            "acl", 1, "top_acl_firewall", AppText.get(R.string.lie_bank_access_rules), AppText.get(R.string.lie_bank_how_a_device_decides_whether_to_let_a),
            lie = 0,
            truth = AppText.get(R.string.lie_bank_cisco_acl_rules_are_checked_from_top_to),
            proof = AppText.get(R.string.lie_bank_the_command_show_access_lists_shows_the),
            cost = AppText.get(R.string.lie_bank_a_deny_for_one_host_is_added_to_the_end_of),
            AppText.get(R.string.lie_bank_the_order_of_rules_in_a_cisco_acl_does_not),
            AppText.get(R.string.lie_bank_every_cisco_acl_ends_with_an_invisible),
            AppText.get(R.string.lie_bank_a_standard_cisco_acl_looks_only_at_the),
            AppText.get(R.string.lie_bank_the_wildcard_mask_0_0_0_255_describes_the),
            AppText.get(R.string.lie_bank_a_stateful_firewall_lets_replies_through)
        ),
        task(
            "stp", 2, "top_stp", AppText.get(R.string.lie_bank_stp_root_election), AppText.get(R.string.lie_bank_who_runs_the_tree_and_how_to_influence_it),
            lie = 2,
            truth = AppText.get(R.string.lie_bank_to_make_a_switch_the_root_you_lower_its),
            proof = AppText.get(R.string.lie_bank_the_bridge_with_the_lowest_identifier),
            cost = AppText.get(R.string.lie_bank_after_such_a_change_some_random_old_switch),
            AppText.get(R.string.lie_bank_a_bridge_identifier_is_made_of_a_priority),
            AppText.get(R.string.lie_bank_when_priorities_are_equal_the_switch_with),
            AppText.get(R.string.lie_bank_to_make_sure_a_switch_becomes_the_root_its),
            AppText.get(R.string.lie_bank_every_non_root_switch_has_one_root_port),
            AppText.get(R.string.lie_bank_bpdu_guard_shuts_down_a_port_that_has)
        ),
        task(
            "lacp", 2, "top_lacp_mtu", AppText.get(R.string.lie_bank_link_aggregation), AppText.get(R.string.lie_bank_two_links_together_what_it_really_gives),
            lie = 3,
            truth = AppText.get(R.string.lie_bank_one_tcp_connection_uses_one_link_and_is_no),
            proof = AppText.get(R.string.lie_bank_the_link_is_chosen_by_a_hash_of_addresses),
            cost = AppText.get(R.string.lie_bank_a_second_link_is_bought_for_fast),
            AppText.get(R.string.lie_bank_lacp_agrees_with_the_neighbor_which_ports),
            AppText.get(R.string.lie_bank_if_both_sides_are_set_to_passive_mode_lacp),
            AppText.get(R.string.lie_bank_frames_of_one_flow_go_over_one_link_so),
            AppText.get(R.string.lie_bank_two_10_gbit_s_links_in_a_bundle_speed_one),
            AppText.get(R.string.lie_bank_if_one_of_the_links_fails_the_logical_link)
        ),
        task(
            "nat", 2, "top_nat_conntrack", AppText.get(R.string.lie_bank_nat_and_the_connection_table), AppText.get(R.string.lie_bank_how_hundreds_of_computers_live_behind_one),
            lie = 1,
            truth = AppText.get(R.string.lie_bank_no_reverse_rule_is_needed_the_reply_finds),
            proof = AppText.get(R.string.lie_bank_on_linux_conntrack_l_shows_both_sides_of_a),
            cost = AppText.get(R.string.lie_bank_extra_reverse_rules_open_access_from),
            AppText.get(R.string.lie_bank_pat_tells_the_connections_of_many_hosts),
            AppText.get(R.string.lie_bank_for_reply_packets_the_administrator_has_to),
            AppText.get(R.string.lie_bank_when_the_conntrack_table_on_linux_is_full),
            AppText.get(R.string.lie_bank_the_range_100_64_0_0_10_is_reserved_for),
            AppText.get(R.string.lie_bank_static_nat_gives_an_internal_address_a)
        ),
        task(
            "ipv6", 2, "top_ipv6_nat", AppText.get(R.string.lie_bank_how_ipv6_differs_from_ipv4), AppText.get(R.string.lie_bank_not_only_by_the_length_of_the_address),
            lie = 2,
            truth = AppText.get(R.string.lie_bank_there_is_no_arp_in_ipv6_neighbors_are),
            proof = AppText.get(R.string.lie_bank_rfc_4861_on_a_host_ip_6_neigh_shows_the),
            cost = AppText.get(R.string.lie_bank_icmpv6_gets_blocked_completely_on_the),
            AppText.get(R.string.lie_bank_every_interface_with_ipv6_has_a_link_local),
            AppText.get(R.string.lie_bank_ipv6_routers_do_not_fragment_transit),
            AppText.get(R.string.lie_bank_to_find_a_neighbors_mac_address_ipv6_uses),
            AppText.get(R.string.lie_bank_any_link_with_ipv6_must_carry_packets_of),
            AppText.get(R.string.lie_bank_ipv6_has_no_broadcast_addresses_multicast)
        ),
        task(
            "ospf", 2, "top_ospf_core", AppText.get(R.string.lie_bank_ospf_adjacency), AppText.get(R.string.lie_bank_what_must_match_for_routers_to_become),
            lie = 3,
            truth = AppText.get(R.string.lie_bank_with_different_mtus_neighbors_usually_get),
            proof = AppText.get(R.string.lie_bank_the_database_description_packet_carries),
            cost = AppText.get(R.string.lie_bank_after_a_link_is_replaced_the_adjacency),
            AppText.get(R.string.lie_bank_neighbors_must_be_in_the_same_area_with),
            AppText.get(R.string.lie_bank_on_a_broadcast_segment_a_dr_and_a_bdr_are),
            AppText.get(R.string.lie_bank_all_areas_must_be_connected_to_area_0),
            AppText.get(R.string.lie_bank_different_mtus_on_the_two_ends_of_a_link),
            AppText.get(R.string.lie_bank_on_cisco_hello_is_sent_every_10_seconds_by)
        ),
        task(
            "bgp", 2, "top_bgp_ops", AppText.get(R.string.lie_bank_bgp_inside_and_outside), AppText.get(R.string.lie_bank_how_routes_spread_through_an_autonomous),
            lie = 1,
            truth = AppText.get(R.string.lie_bank_a_route_from_one_ibgp_neighbor_is_not),
            proof = AppText.get(R.string.lie_bank_this_is_loop_protection_inside_an_as_rfc),
            cost = AppText.get(R.string.lie_bank_a_router_with_a_single_ibgp_neighbor_is),
            AppText.get(R.string.lie_bank_a_bgp_session_runs_over_tcp_port_179),
            AppText.get(R.string.lie_bank_a_route_received_from_one_ibgp_neighbor_is),
            AppText.get(R.string.lie_bank_a_route_whose_as_path_already_has_your_own),
            AppText.get(R.string.lie_bank_ebgp_neighbors_are_in_different_autonomous),
            AppText.get(R.string.lie_bank_if_no_keepalive_or_update_arrives_for)
        ),
        task(
            "fhrp", 2, "top_fhrp_bfd", AppText.get(R.string.lie_bank_backup_gateway), AppText.get(R.string.lie_bank_how_hosts_survive_the_failure_of_a_router),
            lie = 2,
            truth = AppText.get(R.string.lie_bank_the_router_with_the_highest_priority),
            proof = AppText.get(R.string.lie_bank_rfc_5798_higher_means_more_important_255),
            cost = AppText.get(R.string.lie_bank_the_priority_of_the_main_router_is_lowered),
            AppText.get(R.string.lie_bank_hosts_get_a_virtual_address_as_their),
            AppText.get(R.string.lie_bank_the_virtual_mac_address_of_a_vrrp_group),
            AppText.get(R.string.lie_bank_the_router_with_the_lowest_priority),
            AppText.get(R.string.lie_bank_on_cisco_giving_the_role_back_to_a_more),
            AppText.get(R.string.lie_bank_with_an_interval_of_50_ms_and_a_multiplier)
        ),
        task(
            "clos", 2, "top_ecmp_clos", AppText.get(R.string.lie_bank_leaf_spine_fabric), AppText.get(R.string.lie_bank_why_all_paths_in_a_data_center_are_the),
            lie = 4,
            truth = AppText.get(R.string.lie_bank_connectivity_stays_traffic_spreads_over),
            proof = AppText.get(R.string.lie_bank_every_leaf_has_equal_routes_through_all),
            cost = AppText.get(R.string.lie_bank_maintenance_of_one_spine_is_put_off_for),
            AppText.get(R.string.lie_bank_every_leaf_switch_is_connected_to_every),
            AppText.get(R.string.lie_bank_between_servers_on_different_leaf_switches),
            AppText.get(R.string.lie_bank_ecmp_usually_picks_a_path_by_a_hash_so),
            AppText.get(R.string.lie_bank_a_leaf_with_48_ports_of_25_gbit_s_and_6),
            AppText.get(R.string.lie_bank_if_one_of_four_spines_fails_the_leaf)
        ),
        task(
            "vxlan", 2, "top_vxlan_base", AppText.get(R.string.lie_bank_vxlan_over_ip), AppText.get(R.string.lie_bank_how_to_stretch_a_segment_over_an_ordinary),
            lie = 3,
            truth = AppText.get(R.string.lie_bank_the_mtu_of_the_underlay_must_be_raised),
            proof = AppText.get(R.string.lie_bank_50_bytes_are_added_to_the_frame_and_a_1500),
            cost = AppText.get(R.string.lie_bank_connections_are_set_up_ping_works_but),
            AppText.get(R.string.lie_bank_the_segment_number_the_vni_takes_24_bits),
            AppText.get(R.string.lie_bank_vxlan_packets_go_over_udp_to_port_4789),
            AppText.get(R.string.lie_bank_over_ipv4_the_encapsulation_adds_50_bytes),
            AppText.get(R.string.lie_bank_the_mtu_in_the_underlay_does_not_have_to),
            AppText.get(R.string.lie_bank_underlay_routers_do_not_need_to_know_the)
        ),
        task(
            "wireguard", 2, "top_vpn_wireguard", AppText.get(R.string.lie_bank_a_wireguard_tunnel), AppText.get(R.string.lie_bank_a_simple_vpn_with_rules_that_are_not),
            lie = 2,
            truth = AppText.get(R.string.lie_bank_wireguard_silently_drops_packets_that_fail),
            proof = AppText.get(R.string.lie_bank_this_is_built_into_the_protocol_there_is),
            cost = AppText.get(R.string.lie_bank_with_a_wrong_key_people_wait_for_an_error),
            AppText.get(R.string.lie_bank_wireguard_carries_all_its_traffic_over_udp),
            AppText.get(R.string.lie_bank_every_node_has_its_own_key_pair_and_only),
            AppText.get(R.string.lie_bank_wireguard_answers_a_packet_with_a_wrong),
            AppText.get(R.string.lie_bank_allowedips_sets_both_what_to_send_to_the),
            AppText.get(R.string.lie_bank_persistentkeepalive_helps_a_node_behind)
        ),
        task(
            "ipsec", 2, "top_ipsec", AppText.get(R.string.lie_bank_what_ipsec_is_made_of), AppText.get(R.string.lie_bank_key_exchange_esp_and_ah),
            lie = 3,
            truth = AppText.get(R.string.lie_bank_ah_encrypts_nothing_it_only_signs_and_it),
            proof = AppText.get(R.string.lie_bank_rfc_4302_ah_protects_integrity_together),
            cost = AppText.get(R.string.lie_bank_branch_data_travels_in_clear_text_though),
            AppText.get(R.string.lie_bank_ike_negotiates_keys_over_udp_port_500),
            AppText.get(R.string.lie_bank_if_nat_is_found_on_the_path_the_exchange),
            AppText.get(R.string.lie_bank_every_esp_association_works_in_one),
            AppText.get(R.string.lie_bank_ah_encrypts_data_and_passes_through_nat),
            AppText.get(R.string.lie_bank_in_tunnel_mode_the_whole_original_packet)
        ),
        task(
            "tcp", 2, "top_dns_tcp", AppText.get(R.string.lie_bank_the_life_of_a_tcp_connection), AppText.get(R.string.lie_bank_from_the_first_syn_to_the_last_ack),
            lie = 4,
            truth = AppText.get(R.string.lie_bank_time_wait_stays_on_the_side_that_started),
            proof = AppText.get(R.string.lie_bank_rfc_9293_the_side_that_closes_actively),
            cost = AppText.get(R.string.lie_bank_thousands_of_time_wait_on_a_server_are),
            AppText.get(R.string.lie_bank_three_segments_open_a_connection_syn_syn),
            AppText.get(R.string.lie_bank_the_receive_window_limits_how_much_data),
            AppText.get(R.string.lie_bank_with_a_64_kb_window_and_a_100_ms_delay_one),
            AppText.get(R.string.lie_bank_an_rst_segment_breaks_the_connection_at),
            AppText.get(R.string.lie_bank_time_wait_stays_on_the_side_that_closed)
        ),
        task(
            "bgppol", 3, "top_bgp_policy", AppText.get(R.string.lie_bank_who_chooses_the_path_in_bgp), AppText.get(R.string.lie_bank_attributes_and_their_order),
            lie = 2,
            truth = AppText.get(R.string.lie_bank_local_preference_is_compared_much_earlier),
            proof = AppText.get(R.string.lie_bank_the_order_of_choice_local_preference_as),
            cost = AppText.get(R.string.lie_bank_to_change_the_exit_people_ask_the_neighbor),
            AppText.get(R.string.lie_bank_a_route_with_a_higher_local_preference_is),
            AppText.get(R.string.lie_bank_making_as_path_longer_with_your_own_number),
            AppText.get(R.string.lie_bank_med_is_compared_earlier_than_local),
            AppText.get(R.string.lie_bank_an_ordinary_community_is_a_label_until_a),
            AppText.get(R.string.lie_bank_a_route_with_the_community_no_export_is)
        ),
        task(
            "quic", 3, "top_quic_tls", AppText.get(R.string.lie_bank_quic_and_tls_1_3), AppText.get(R.string.lie_bank_what_has_changed_under_http_3),
            lie = 2,
            truth = AppText.get(R.string.lie_bank_in_quic_only_the_streams_whose_data_was_in),
            proof = AppText.get(R.string.lie_bank_rfc_9000_delivery_order_is_guaranteed),
            cost = AppText.get(R.string.lie_bank_http_3_gets_turned_off_on_mobile_clients),
            AppText.get(R.string.lie_bank_quic_works_over_udp_and_http_3_usually),
            AppText.get(R.string.lie_bank_a_full_tls_1_3_handshake_takes_one_round),
            AppText.get(R.string.lie_bank_the_loss_of_one_quic_packet_stops_all),
            AppText.get(R.string.lie_bank_without_encrypted_client_hello_the_site),
            AppText.get(R.string.lie_bank_thanks_to_the_connection_id_a_quic)
        ),
        task(
            "lb", 3, "top_load_balancing", AppText.get(R.string.lie_bank_load_balancing), AppText.get(R.string.lie_bank_how_requests_spread_over_servers),
            lie = 1,
            truth = AppText.get(R.string.lie_bank_with_modulo_hashing_adding_a_server_moves),
            proof = AppText.get(R.string.lie_bank_when_4_servers_become_5_the_remainder),
            cost = AppText.get(R.string.lie_bank_a_server_is_added_at_peak_time_caches_and),
            AppText.get(R.string.lie_bank_a_layer_4_load_balancer_sees_addresses_and),
            AppText.get(R.string.lie_bank_when_a_server_is_chosen_by_the_remainder),
            AppText.get(R.string.lie_bank_a_layer_7_load_balancer_terminates_the),
            AppText.get(R.string.lie_bank_with_dsr_server_replies_go_to_the_client),
            AppText.get(R.string.lie_bank_a_health_check_takes_a_server_that_has)
        ),
        task(
            "rpki", 3, "top_rpki_urpf", AppText.get(R.string.lie_bank_trust_in_routes), AppText.get(R.string.lie_bank_what_rpki_and_urpf_check_and_what_they_do),
            lie = 1,
            truth = AppText.get(R.string.lie_bank_rpki_origin_validation_looks_only_at_the),
            proof = AppText.get(R.string.lie_bank_rfc_6811_the_prefix_its_length_and_the),
            cost = AppText.get(R.string.lie_bank_after_rpki_is_turned_on_filters_and_prefix),
            AppText.get(R.string.lie_bank_a_roa_says_which_as_may_announce_a_prefix),
            AppText.get(R.string.lie_bank_rpki_origin_validation_checks_the_whole_as),
            AppText.get(R.string.lie_bank_a_route_without_a_roa_gets_the_status),
            AppText.get(R.string.lie_bank_strict_urpf_drops_a_packet_if_the_route),
            AppText.get(R.string.lie_bank_with_asymmetric_routing_strict_urpf_can)
        )
    )
}
