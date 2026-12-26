package com.warfarellen.netops.arena.data.content.trace

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceField
import com.warfarellen.netops.arena.model.TraceGuide
import com.warfarellen.netops.arena.model.TraceLink
import com.warfarellen.netops.arena.model.TraceState
import com.warfarellen.netops.arena.model.TraceStep
import com.warfarellen.netops.arena.model.TraceTimer

private const val A = "R1 (AS65001)"
private const val B = "R2 (AS65002)"
private const val RFC = "https://www.rfc-editor.org/rfc/rfc4271"

/** eBGP between 10.0.12.1 and 10.0.12.2. R2 only listens (passive), which avoids the collision of two connections. */
internal fun bgpTrace() = ProtocolTrace(
    id = "trace_bgp", titleRu = AppText.get(R.string.trace_bgp_bgp_setting_up_a_session), rfcRef = AppText.get(R.string.trace_bgp_rfc_4271_sec_8),
    summaryRu = AppText.get(R.string.trace_bgp_tcp_to_port_179_an_exchange_of_open_and),
    actors = listOf(A, B),
    initialStates = mapOf(A to "Idle", B to "Idle"),
    steps = listOf(
        TraceStep(A, B, "TCP SYN → :179", AppText.get(R.string.trace_bgp_r1_opens_a_tcp_connection_r2_waits_for_an),
            mapOf(A to "Connect", B to "Active"),
            fields = listOf(
                TraceField("Dst port", "179", AppText.get(R.string.trace_bgp_open_only_on_the_side_that_accepts_the)),
                TraceField("IP", "10.0.12.1 → 10.0.12.2", AppText.get(R.string.trace_bgp_the_source_address_must_match_neighbor_in)),
                TraceField("TTL", "1", AppText.get(R.string.trace_bgp_the_usual_value_for_ebgp_if_the_neighbor))
            )),
        TraceStep(A, B, "OPEN (AS 65001, hold 90)", AppText.get(R.string.trace_bgp_tcp_is_up_both_sides_have_sent_open_r2_has),
            mapOf(A to "OpenSent", B to "OpenConfirm"),
            fields = listOf(
                TraceField("My AS", "65001", AppText.get(R.string.trace_bgp_compared_with_remote_as_in_the_neighbors)),
                TraceField("Hold Time", AppText.get(R.string.trace_bgp_90_s), AppText.get(R.string.trace_bgp_the_sides_take_the_smaller_of_the_two)),
                TraceField("BGP Identifier", "1.1.1.1", AppText.get(R.string.trace_bgp_router_id_must_differ_between_neighbors)),
                TraceField("Capabilities", "IPv4 unicast, route refresh, 4-byte AS", AppText.get(R.string.trace_bgp_only_what_both_sides_have_announced_works))
            )),
        TraceStep(B, A, "OPEN (AS 65002, hold 90)", AppText.get(R.string.trace_bgp_r1_has_checked_the_neighbors_open_and_sent),
            mapOf(A to "OpenConfirm", B to "OpenConfirm"),
            fields = listOf(
                TraceField("My AS", "65002", AppText.get(R.string.trace_bgp_the_as_differs_from_ours_so_the_session_is)),
                TraceField("Hold Time", AppText.get(R.string.trace_bgp_90_s), AppText.get(R.string.trace_bgp_90_is_agreed_so_a_keepalive_goes_every_30)),
                TraceField("BGP Identifier", "2.2.2.2", AppText.get(R.string.trace_bgp_when_two_connections_are_opened_towards))
            )),
        TraceStep(B, A, "KEEPALIVE", AppText.get(R.string.trace_bgp_the_first_keepalive_confirms_the_open_for),
            mapOf(A to "Established", B to "OpenConfirm"),
            fields = listOf(
                TraceField("Length", AppText.get(R.string.headers_19_bytes), AppText.get(R.string.trace_bgp_just_the_bgp_header_16_bytes_of_marker_2)),
                TraceField("Type", "4", "1 = OPEN, 2 = UPDATE, 3 = NOTIFICATION, 4 = KEEPALIVE.")
            )),
        TraceStep(A, B, "KEEPALIVE", AppText.get(R.string.trace_bgp_r2_has_received_a_keepalive_from_r1_the),
            mapOf(A to "Established", B to "Established"),
            fields = listOf(TraceField("Type", "4", AppText.get(R.string.trace_bgp_from_now_on_such_messages_keep_the_hold)))),
        TraceStep(A, B, "UPDATE (10.0.0.0/24)", AppText.get(R.string.trace_bgp_r1_announces_its_network_first_the_whole),
            mapOf(A to "Established", B to "Established"),
            fields = listOf(
                TraceField("ORIGIN", "IGP", AppText.get(R.string.trace_bgp_the_route_was_added_with_the_network)),
                TraceField("AS_PATH", "65001", AppText.get(R.string.trace_bgp_every_as_adds_itself_when_passing_a_route)),
                TraceField("NEXT_HOP", "10.0.12.1", AppText.get(R.string.trace_bgp_if_this_address_is_unreachable_the_route)),
                TraceField("NLRI", "10.0.0.0/24", AppText.get(R.string.trace_bgp_the_network_the_attributes_belong_to))
            ))
    ),
    faults = listOf(
        TraceFault(
            "bgp_tcp179", AppText.get(R.string.trace_bgp_tcp_to_port_179_does_not_get_through),
            AppText.get(R.string.trace_bgp_the_neighbor_answers_ping_but_the_session),
            listOf(
                TraceStep(A, B, "TCP SYN → :179", AppText.get(R.string.trace_bgp_an_acl_on_the_path_drops_the_syn), mapOf(A to "Connect"), lost = true),
                TraceStep(A, B, "TCP SYN → :179 (ConnectRetry)", AppText.get(R.string.trace_bgp_connectretrytimer_has_expired_r1_gives_up), mapOf(A to "Connect"), lost = true)
            ),
            AppText.get(R.string.trace_bgp_it_never_gets_as_far_as_open_so_the_as_and),
            evidence = "R1# show ip bgp summary\nNeighbor   AS     Up/Down  State/PfxRcd\n10.0.12.2  65002  never    Active",
            initialStates = mapOf(B to "Active")
        ),
        TraceFault(
            "bgp_bad_as", AppText.get(R.string.trace_bgp_the_as_number_does_not_match),
            AppText.get(R.string.trace_bgp_the_session_is_reset_again_and_again_with),
            listOf(
                TraceStep(A, B, "OPEN (AS 65001)", AppText.get(R.string.trace_bgp_in_r2s_configuration_this_neighbor_has), mapOf(A to "OpenSent", B to "OpenSent"),
                    fields = listOf(TraceField("My AS", "65001", AppText.get(R.string.trace_bgp_r2_expected_65010)))),
                TraceStep(B, A, "NOTIFICATION 2/2 (Bad Peer AS)", AppText.get(R.string.trace_bgp_r2_gives_the_reason_and_closes_tcp_both), mapOf(A to "Idle", B to "Idle"),
                    fields = listOf(
                        TraceField("Error code", "2 (OPEN Message Error)", AppText.get(R.string.trace_bgp_error_group)),
                        TraceField("Error subcode", "2 (Bad Peer AS)", AppText.get(R.string.trace_bgp_the_exact_reason_it_also_goes_into_the_log))
                    ))
            ),
            AppText.get(R.string.trace_bgp_tcp_works_the_argument_is_about_the_open),
            evidence = "%BGP-3-NOTIFICATION:\n  sent to neighbor 10.0.12.1 2/2\n  (peer in wrong AS) 2 bytes FDE9",
            initialStates = mapOf(A to "Connect", B to "Active")
        ),
        TraceFault(
            "bgp_hold", AppText.get(R.string.trace_bgp_the_session_goes_down_by_hold_time),
            AppText.get(R.string.trace_bgp_the_session_comes_up_lives_for_a_minute),
            listOf(
                TraceStep(B, A, AppText.get(R.string.trace_bgp_update_segments_of_1460_bytes), AppText.get(R.string.trace_bgp_the_mtu_on_the_path_is_less_than_1500_and), mapOf(B to "Established"), lost = true),
                TraceStep(B, A, AppText.get(R.string.trace_bgp_update_tcp_retry), AppText.get(R.string.trace_bgp_tcp_repeats_the_same_large_segment), mapOf(B to "Established"), lost = true),
                TraceStep(A, B, "NOTIFICATION 4/0 (Hold Timer Expired)", AppText.get(R.string.trace_bgp_r1_has_received_neither_keepalive_nor), mapOf(A to "Idle", B to "Idle"),
                    fields = listOf(TraceField("Error code", "4 (Hold Timer Expired)", AppText.get(R.string.trace_bgp_sent_by_the_side_that_has_stopped_hearing))))
            ),
            AppText.get(R.string.trace_bgp_the_small_open_and_keepalive_get_through),
            evidence = "%BGP-3-NOTIFICATION:\n  sent to neighbor 10.0.12.2 4/0\n  (hold time expired) 0 bytes\n%BGP-5-ADJCHANGE:\n  neighbor 10.0.12.2 Down\n  BGP Notification sent",
            initialStates = mapOf(A to "Established", B to "Established")
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("Idle", AppText.get(R.string.trace_bgp_the_session_is_not_started_or_was_reset), AppText.get(R.string.trace_bgp_start_connect_or_active_on_the_passive)),
            TraceState("Connect", AppText.get(R.string.trace_bgp_the_router_waits_for_its_tcp_connection_to), AppText.get(R.string.trace_bgp_tcp_is_up_send_open_and_move_to_opensent)),
            TraceState("Active", AppText.get(R.string.trace_bgp_the_router_listens_on_port_179_and_waits), AppText.get(R.string.trace_bgp_tcp_is_up_opensent_connectretry_expired)),
            TraceState("OpenSent", AppText.get(R.string.trace_bgp_there_is_tcp_our_open_is_sent_we_wait_for), AppText.get(R.string.trace_bgp_the_open_fits_keepalive_and_openconfirm_it)),
            TraceState("OpenConfirm", AppText.get(R.string.trace_bgp_the_parameters_are_accepted_we_wait_for), "KEEPALIVE → Established. NOTIFICATION → Idle."),
            TraceState("Established", AppText.get(R.string.trace_bgp_the_session_works_update_and_keepalive_are), AppText.get(R.string.trace_bgp_an_error_a_tcp_break_or_the_hold_timer))
        ),
        timers = listOf(
            TraceTimer("Hold Time", AppText.get(R.string.trace_bgp_90_s), AppText.get(R.string.trace_bgp_neither_keepalive_nor_update_the_session)),
            TraceTimer("Keepalive", AppText.get(R.string.trace_bgp_30_s), AppText.get(R.string.trace_bgp_a_third_of_the_hold_time_the_default_on)),
            TraceTimer("ConnectRetry", AppText.get(R.string.trace_bgp_120_s), AppText.get(R.string.trace_bgp_how_long_to_wait_before_a_new_tcp_attempt)),
            TraceTimer("MRAI", AppText.get(R.string.trace_bgp_30_s_ebgp_5_s_ibgp), AppText.get(R.string.trace_bgp_the_minimum_pause_between_announcements_of))
        ),
        links = listOf(
            TraceLink(AppText.get(R.string.trace_bgp_rfc_4271_8_2_2_state_machine), "$RFC#section-8.2.2"),
            TraceLink(AppText.get(R.string.trace_bgp_rfc_4271_4_2_open_format), "$RFC#section-4.2"),
            TraceLink(AppText.get(R.string.trace_bgp_rfc_4271_6_notification_error_codes), "$RFC#section-6"),
            TraceLink(AppText.get(R.string.trace_bgp_rfc_4271_10_timers), "$RFC#section-10")
        ),
        topicId = "top_bgp_ops"
    )
)
