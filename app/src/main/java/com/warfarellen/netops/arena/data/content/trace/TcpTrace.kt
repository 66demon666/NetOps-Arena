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

private const val C = "Client"
private const val S = "Server"
private const val RFC = "https://www.rfc-editor.org/rfc/rfc9293"

/** Client 10.0.0.5 opens and closes a connection to 10.0.0.80:443; no data in between, to keep the numbers readable. */
internal fun tcpTrace() = ProtocolTrace(
    id = "trace_tcp", titleRu = AppText.get(R.string.trace_tcp_tcp_handshake_and_close), rfcRef = "RFC 9293",
    summaryRu = AppText.get(R.string.trace_tcp_three_segments_open_a_connection_four),
    actors = listOf(C, S),
    initialStates = mapOf(C to "CLOSED", S to "LISTEN"),
    steps = listOf(
        TraceStep(C, S, "SYN seq=1000", AppText.get(R.string.trace_tcp_the_client_opens_the_connection_and_gives),
            mapOf(C to "SYN-SENT", S to "SYN-RECEIVED"),
            fields = listOf(
                TraceField("Flags", "SYN", AppText.get(R.string.trace_tcp_the_only_segment_of_a_connection_with_syn)),
                TraceField("Seq", "1000", AppText.get(R.string.trace_tcp_in_real_life_the_isn_is_random_by_default)),
                TraceField("MSS", "1460", AppText.get(R.string.trace_tcp_how_many_bytes_of_data_this_side_is_ready)),
                TraceField("Window scale", "7 (×128)", AppText.get(R.string.trace_tcp_this_option_exists_only_in_segments_with))
            )),
        TraceStep(S, C, "SYN, ACK seq=5000 ack=1001", AppText.get(R.string.trace_tcp_the_server_acknowledges_the_clients_syn),
            mapOf(C to "ESTABLISHED", S to "SYN-RECEIVED"),
            fields = listOf(
                TraceField("Flags", "SYN, ACK", AppText.get(R.string.trace_tcp_one_segment_does_two_things_it)),
                TraceField("Seq", "5000", AppText.get(R.string.trace_tcp_the_servers_initial_number_each_direction)),
                TraceField("Ack", "1001", AppText.get(R.string.trace_tcp_i_expect_byte_1001_a_syn_takes_one_number)),
                TraceField("MSS", "1460", AppText.get(R.string.trace_tcp_the_sides_do_not_agree_on_a_common_mss))
            )),
        TraceStep(C, S, "ACK seq=1001 ack=5001", AppText.get(R.string.trace_tcp_the_last_segment_of_the_handshake_now_the),
            mapOf(C to "ESTABLISHED", S to "ESTABLISHED"),
            fields = listOf(
                TraceField("Flags", "ACK", AppText.get(R.string.trace_tcp_from_this_moment_ack_is_set_in_every)),
                TraceField("Seq", "1001", AppText.get(R.string.trace_tcp_the_next_number_after_the_syn_a_pure_ack)),
                TraceField("Ack", "5001", AppText.get(R.string.trace_tcp_the_servers_syn_is_acknowledged_5000_1)),
                TraceField("Window", "502", AppText.get(R.string.trace_tcp_the_real_window_502_128_64_256_bytes_if))
            )),
        TraceStep(C, S, "FIN, ACK seq=1001 ack=5001", AppText.get(R.string.trace_tcp_the_client_has_nothing_more_to_send_the),
            mapOf(C to "FIN-WAIT-1", S to "CLOSE-WAIT"),
            fields = listOf(
                TraceField("Flags", "FIN, ACK", AppText.get(R.string.trace_tcp_fin_closes_only_one_direction_from_the)),
                TraceField("Seq", "1001", AppText.get(R.string.trace_tcp_there_was_no_data_so_the_number_has_not)),
                TraceField("Ack", "5001", AppText.get(R.string.trace_tcp_nothing_new_has_come_from_the_server))
            )),
        TraceStep(S, C, "ACK seq=5001 ack=1002", AppText.get(R.string.trace_tcp_the_server_has_acknowledged_the_fin_the),
            mapOf(C to "FIN-WAIT-2", S to "CLOSE-WAIT"),
            fields = listOf(
                TraceField("Flags", "ACK", AppText.get(R.string.trace_tcp_this_ack_is_often_merged_with_the_servers)),
                TraceField("Ack", "1002", AppText.get(R.string.trace_tcp_the_clients_fin_is_acknowledged_1001_1))
            )),
        TraceStep(S, C, "FIN, ACK seq=5001 ack=1002", AppText.get(R.string.trace_tcp_the_application_on_the_server_has_called),
            mapOf(C to "TIME-WAIT", S to "LAST-ACK"),
            fields = listOf(
                TraceField("Flags", "FIN, ACK", AppText.get(R.string.trace_tcp_the_second_direction_is_closing)),
                TraceField("Seq", "5001", AppText.get(R.string.trace_tcp_the_server_has_not_sent_any_data_either)),
                TraceField("Ack", "1002", AppText.get(R.string.trace_tcp_repeats_the_last_acknowledgment))
            )),
        TraceStep(C, S, "ACK seq=1002 ack=5002", AppText.get(R.string.trace_tcp_the_server_has_received_the_last_ack_and),
            mapOf(C to "TIME-WAIT", S to "CLOSED"),
            fields = listOf(
                TraceField("Seq", "1002", AppText.get(R.string.trace_tcp_the_clients_fin_took_number_1001)),
                TraceField("Ack", "5002", AppText.get(R.string.trace_tcp_the_servers_fin_is_acknowledged_5001_1_if))
            ))
    ),
    faults = listOf(
        TraceFault(
            "tcp_syn_drop", AppText.get(R.string.trace_tcp_the_syn_does_not_reach_the_server),
            AppText.get(R.string.trace_tcp_the_client_sends_a_syn_there_is_no_answer),
            listOf(
                TraceStep(C, S, "SYN seq=1000", AppText.get(R.string.trace_tcp_the_first_syn_is_dropped_on_the_way_for), mapOf(C to "SYN-SENT"), lost = true),
                TraceStep(C, S, AppText.get(R.string.trace_tcp_syn_seq_1000_retry_after_1_s), AppText.get(R.string.trace_tcp_the_retransmission_timer_fired_the_number), mapOf(C to "SYN-SENT"), lost = true),
                TraceStep(C, S, AppText.get(R.string.trace_tcp_syn_seq_1000_after_2_s_more), AppText.get(R.string.trace_tcp_the_interval_doubles_the_server_still_sees), mapOf(C to "SYN-SENT"), lost = true)
            ),
            AppText.get(R.string.trace_tcp_the_client_stays_in_syn_sent_until_the),
            evidence = "$ ss -tn state syn-sent\nLocal Address:Port  Peer Address:Port\n10.0.0.5:51514      10.0.0.80:443"
        ),
        TraceFault(
            "tcp_refused", AppText.get(R.string.trace_tcp_the_port_is_closed_the_server_answers_rst),
            AppText.get(R.string.trace_tcp_the_application_says_connection_refused_at),
            listOf(
                TraceStep(C, S, "SYN seq=1000", AppText.get(R.string.trace_tcp_the_syn_has_arrived_but_nobody_listens_on), mapOf(C to "SYN-SENT")),
                TraceStep(S, C, "RST, ACK seq=0 ack=1001", AppText.get(R.string.trace_tcp_the_host_answers_with_a_reset_the_client), mapOf(C to "CLOSED"),
                    fields = listOf(
                        TraceField("Flags", "RST, ACK", AppText.get(R.string.trace_tcp_rst_means_i_have_no_such_connection_or)),
                        TraceField("Ack", "1001", AppText.get(R.string.trace_tcp_by_this_number_the_client_tells_a_real))
                    ))
            ),
            AppText.get(R.string.trace_tcp_an_instant_refusal_says_that_the_network),
            evidence = "10.0.0.5.51514 > 10.0.0.80.443:\n  Flags [S], seq 1000, win 64240\n10.0.0.80.443 > 10.0.0.5.51514:\n  Flags [R.], seq 0, ack 1001, win 0",
            initialStates = mapOf(S to "CLOSED")
        ),
        TraceFault(
            "tcp_ack_lost", AppText.get(R.string.trace_tcp_the_last_ack_does_not_arrive),
            AppText.get(R.string.trace_tcp_the_client_is_sure_the_connection_is_open),
            listOf(
                TraceStep(C, S, "SYN seq=1000", AppText.get(R.string.trace_tcp_the_syn_has_arrived), mapOf(C to "SYN-SENT", S to "SYN-RECEIVED")),
                TraceStep(S, C, "SYN, ACK seq=5000 ack=1001", AppText.get(R.string.trace_tcp_the_syn_ack_has_arrived_and_the_client), mapOf(C to "ESTABLISHED", S to "SYN-RECEIVED")),
                TraceStep(C, S, "ACK seq=1001 ack=5001", AppText.get(R.string.trace_tcp_the_ack_is_lost_from_here_on_the_clients), mapOf(C to "ESTABLISHED"), lost = true),
                TraceStep(S, C, AppText.get(R.string.trace_tcp_syn_ack_seq_5000_ack_1001_retry), AppText.get(R.string.trace_tcp_the_server_has_not_received_the_ack_and), mapOf(S to "SYN-RECEIVED"))
            ),
            AppText.get(R.string.trace_tcp_the_server_waits_in_syn_received_and),
            evidence = "$ ss -tn state syn-recv\nLocal Address:Port  Peer Address:Port\n10.0.0.80:443       10.0.0.5:51514"
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("CLOSED", AppText.get(R.string.trace_tcp_there_is_no_connection), AppText.get(R.string.trace_tcp_the_application_calls_connect_or_listen)),
            TraceState("LISTEN", AppText.get(R.string.trace_tcp_the_server_waits_for_a_syn_from_any_client), AppText.get(R.string.trace_tcp_a_syn_has_arrived_send_syn_ack_and_move_to)),
            TraceState("SYN-SENT", AppText.get(R.string.trace_tcp_the_client_has_sent_a_syn_and_waits_for_an), AppText.get(R.string.trace_tcp_syn_ack_leads_to_established_rst_or_the)),
            TraceState("SYN-RECEIVED", AppText.get(R.string.trace_tcp_the_server_has_answered_syn_ack_and_waits), AppText.get(R.string.trace_tcp_ack_leads_to_established)),
            TraceState("ESTABLISHED", AppText.get(R.string.trace_tcp_the_connection_is_open_data_flows_both), AppText.get(R.string.trace_tcp_your_own_close_leads_to_fin_wait_1_the)),
            TraceState("FIN-WAIT-1", AppText.get(R.string.trace_tcp_this_side_has_sent_a_fin_and_waits_for_its), AppText.get(R.string.trace_tcp_ack_leads_to_fin_wait_2_a_fin_from_the)),
            TraceState("FIN-WAIT-2", AppText.get(R.string.trace_tcp_our_fin_is_acknowledged_we_wait_for_the), AppText.get(R.string.trace_tcp_the_neighbors_fin_leads_to_time_wait)),
            TraceState("CLOSE-WAIT", AppText.get(R.string.trace_tcp_the_neighbor_has_closed_its_side_and_our), AppText.get(R.string.trace_tcp_close_leads_to_last_ack_if_there_are_more)),
            TraceState("CLOSING", AppText.get(R.string.trace_tcp_both_sides_closed_at_the_same_time_the), AppText.get(R.string.trace_tcp_ack_leads_to_time_wait)),
            TraceState("LAST-ACK", AppText.get(R.string.trace_tcp_the_side_that_closed_second_waits_for_its), AppText.get(R.string.trace_tcp_ack_leads_to_closed)),
            TraceState("TIME-WAIT", AppText.get(R.string.trace_tcp_the_side_that_closed_first_waits_for_old), AppText.get(R.string.trace_tcp_after_2_msl_it_moves_to_closed))
        ),
        timers = listOf(
            TraceTimer(AppText.get(R.string.trace_tcp_rto_retry), AppText.get(R.string.trace_tcp_1_s_at_first), AppText.get(R.string.trace_tcp_no_acknowledgment_the_segment_is_sent)),
            TraceTimer(AppText.get(R.string.trace_tcp_syn_retries), AppText.get(R.string.trace_tcp_6_on_linux), AppText.get(R.string.trace_tcp_tcp_syn_retries_the_application_gets_an)),
            TraceTimer("TIME-WAIT", "2×MSL", AppText.get(R.string.trace_tcp_by_the_rfc_the_msl_is_2_minutes_on_linux)),
            TraceTimer("Keepalive", AppText.get(R.string.trace_tcp_2_hours), AppText.get(R.string.trace_tcp_off_by_default_the_application_turns_it_on))
        ),
        links = listOf(
            TraceLink(AppText.get(R.string.trace_tcp_rfc_9293_3_3_2_state_machine), "$RFC#section-3.3.2"),
            TraceLink(AppText.get(R.string.trace_tcp_rfc_9293_3_5_establishing_a_connection), "$RFC#section-3.5"),
            TraceLink(AppText.get(R.string.trace_tcp_rfc_9293_3_6_closing_a_connection), "$RFC#section-3.6"),
            TraceLink(AppText.get(R.string.trace_tcp_rfc_6298_retransmission_timer), "https://www.rfc-editor.org/rfc/rfc6298")
        ),
        topicId = "top_dns_tcp"
    )
)
