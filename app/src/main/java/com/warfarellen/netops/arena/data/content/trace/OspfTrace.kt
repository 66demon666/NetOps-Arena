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

private const val A = "R1"
private const val B = "R2"
private const val RFC = "https://www.rfc-editor.org/rfc/rfc2328"

/** Point-to-point link 10.0.12.0/30; R1 is 1.1.1.1, R2 is 2.2.2.2, so R2 becomes master. Links to RFC 2328 use page anchors: it has none for sections. */
internal fun ospfTrace() = ProtocolTrace(
    id = "trace_ospf", titleRu = AppText.get(R.string.trace_ospf_ospf_forming_an_adjacency), rfcRef = AppText.get(R.string.trace_ospf_rfc_2328_sec_10),
    summaryRu = AppText.get(R.string.trace_ospf_from_the_first_hello_to_full_on_a_point_to),
    actors = listOf(A, B),
    initialStates = mapOf(A to "Down", B to "Down"),
    steps = listOf(
        TraceStep(A, B, AppText.get(R.string.trace_ospf_hello_no_neighbors), AppText.get(R.string.trace_ospf_r1_sends_a_hello_to_224_0_0_5_r2_has),
            mapOf(A to "Down", B to "Init"),
            fields = listOf(
                TraceField("Router ID", "1.1.1.1", AppText.get(R.string.trace_ospf_the_same_id_on_two_routers_keeps_the)),
                TraceField("Area ID", "0.0.0.0", AppText.get(R.string.trace_ospf_must_match_on_both_sides)),
                TraceField("Hello / Dead", AppText.get(R.string.trace_ospf_10_40_s), AppText.get(R.string.trace_ospf_must_match_otherwise_the_hello_is_dropped)),
                TraceField("Neighbor", AppText.get(R.string.trace_ospf_empty), AppText.get(R.string.trace_ospf_the_list_of_router_ids_whose_hellos_the))
            )),
        TraceStep(B, A, AppText.get(R.string.trace_ospf_hello_i_see_1_1_1_1), AppText.get(R.string.trace_ospf_r1_has_found_itself_in_the_list_so_the),
            mapOf(A to "2-Way", B to "Init"),
            fields = listOf(
                TraceField("Router ID", "2.2.2.2", AppText.get(R.string.trace_ospf_higher_than_r1s_this_will_decide_who)),
                TraceField("Neighbor", "1.1.1.1", AppText.get(R.string.trace_ospf_r2_hears_r1))
            )),
        TraceStep(A, B, AppText.get(R.string.trace_ospf_hello_i_see_2_2_2_2), AppText.get(R.string.trace_ospf_now_r2_is_also_sure_that_the_link_is_two),
            mapOf(A to "2-Way", B to "2-Way"),
            fields = listOf(TraceField("Neighbor", "2.2.2.2", AppText.get(R.string.trace_ospf_r1_hears_r2)))),
        TraceStep(A, B, "DBD (I, M, MS) seq=100", AppText.get(R.string.trace_ospf_at_first_each_one_declares_itself_the),
            mapOf(A to "ExStart", B to "ExStart"),
            fields = listOf(
                TraceField("Interface MTU", "1500", AppText.get(R.string.trace_ospf_if_the_neighbors_mtu_is_larger_than_ours)),
                TraceField("I, M, MS", "1, 1, 1", AppText.get(R.string.trace_ospf_first_packet_more_to_come_i_consider)),
                TraceField("DD sequence", "100", AppText.get(R.string.trace_ospf_r1s_offer_the_number_of_whoever_becomes)),
                TraceField("LSA headers", AppText.get(R.string.trace_ospf_none), AppText.get(R.string.trace_ospf_the_first_dbd_is_always_empty))
            )),
        TraceStep(B, A, "DBD (I, M, MS) seq=500", AppText.get(R.string.trace_ospf_r1_sees_a_higher_router_id_and_agrees_to),
            mapOf(A to "Exchange", B to "ExStart"),
            fields = listOf(
                TraceField("Router ID", "2.2.2.2", AppText.get(R.string.trace_ospf_the_router_with_the_higher_id_becomes_the)),
                TraceField("DD sequence", "500", AppText.get(R.string.trace_ospf_the_exchange_will_start_with_this_number))
            )),
        TraceStep(A, B, AppText.get(R.string.trace_ospf_dbd_seq_500_lsa_headers), AppText.get(R.string.trace_ospf_r1_answers_with_the_masters_number_and),
            mapOf(A to "Exchange", B to "Exchange"),
            fields = listOf(
                TraceField("I, M, MS", "0, 0, 0", AppText.get(R.string.trace_ospf_not_the_first_my_last_one_i_am_the_slave)),
                TraceField("DD sequence", "500", AppText.get(R.string.trace_ospf_the_slave_repeats_the_masters_number_and)),
                TraceField("LSA headers", "1.1.1.1, seq 0x80000004", AppText.get(R.string.trace_ospf_headers_only_from_them_the_neighbor))
            )),
        TraceStep(B, A, AppText.get(R.string.trace_ospf_dbd_ms_seq_501_lsa_headers), AppText.get(R.string.trace_ospf_r2_describes_its_database_r1_acknowledges),
            mapOf(A to "Loading", B to "Exchange"),
            fields = listOf(
                TraceField("I, M, MS", "0, 0, 1", AppText.get(R.string.trace_ospf_nothing_more_to_come_the_sender_is_the)),
                TraceField("DD sequence", "501", AppText.get(R.string.trace_ospf_only_the_master_increases_the_number))
            )),
        TraceStep(A, B, AppText.get(R.string.trace_ospf_dbd_seq_501_empty), AppText.get(R.string.trace_ospf_acknowledgment_of_the_last_dbd_r2_has),
            mapOf(A to "Loading", B to "Loading"),
            fields = listOf(TraceField("DD sequence", "501", AppText.get(R.string.trace_ospf_repeating_the_masters_number_works_as_an)))),
        TraceStep(A, B, AppText.get(R.string.trace_ospf_lsr_lsa_2_2_2_2_needed), AppText.get(R.string.trace_ospf_r1_asks_for_full_versions_of_the_lsas_it),
            mapOf(A to "Loading", B to "Loading"),
            fields = listOf(
                TraceField("LS type", "1 (Router-LSA)", AppText.get(R.string.trace_ospf_description_of_the_router_and_its_links)),
                TraceField("Link State ID", "2.2.2.2", AppText.get(R.string.trace_ospf_which_lsa_exactly_to_send)),
                TraceField("Advertising Router", "2.2.2.2", AppText.get(R.string.trace_ospf_who_created_it))
            )),
        TraceStep(B, A, "LSU (LSA 2.2.2.2)", AppText.get(R.string.trace_ospf_r1_has_received_everything_it_asked_for),
            mapOf(A to "Full", B to "Loading"),
            fields = listOf(
                TraceField("LS age", AppText.get(R.string.trace_ospf_1_s), AppText.get(R.string.trace_ospf_the_age_grows_up_to_3600_s_after_which_the)),
                TraceField("LS sequence", "0x80000007", AppText.get(R.string.trace_ospf_a_higher_number_means_a_fresher_lsa)),
                TraceField("Links", "10.0.12.0/30, cost 1", AppText.get(R.string.trace_ospf_spf_will_build_a_path_from_this))
            )),
        TraceStep(A, B, "LSU (LSA 1.1.1.1)", AppText.get(R.string.trace_ospf_the_answer_to_r2s_request_both_databases),
            mapOf(A to "Full", B to "Full"),
            fields = listOf(TraceField("LS sequence", "0x80000004", AppText.get(R.string.trace_ospf_the_same_number_that_was_in_the_header)))),
        TraceStep(B, A, "LSAck", AppText.get(R.string.trace_ospf_every_lsa_must_be_acknowledged_otherwise),
            mapOf(A to "Full", B to "Full"),
            fields = listOf(TraceField("LSA headers", "1.1.1.1, seq 0x80000004", AppText.get(R.string.trace_ospf_a_specific_version_of_the_lsa_is))))
    ),
    faults = listOf(
        TraceFault(
            "ospf_mtu", AppText.get(R.string.trace_ospf_different_mtu_stuck_in_exstart),
            AppText.get(R.string.trace_ospf_hellos_go_through_ping_works_but_the),
            listOf(
                TraceStep(A, B, "DBD (I, M, MS) MTU=1500", AppText.get(R.string.trace_ospf_r2_accepts_the_packet_1500_is_less_than), mapOf(A to "ExStart", B to "ExStart")),
                TraceStep(B, A, "DBD (I, M, MS) MTU=9000", AppText.get(R.string.trace_ospf_r1_drops_the_packet_the_neighbor_may_send), mapOf(B to "ExStart"), lost = true,
                    fields = listOf(TraceField("Interface MTU", "9000", AppText.get(R.string.trace_ospf_the_r1_interface_is_set_to_1500)))),
                TraceStep(A, B, AppText.get(R.string.trace_ospf_dbd_i_m_ms_mtu_1500_retry), AppText.get(R.string.trace_ospf_every_5_seconds_both_sides_repeat_the_same), mapOf(A to "ExStart", B to "ExStart"))
            ),
            AppText.get(R.string.trace_ospf_hellos_are_small_and_do_not_carry_the_mtu),
            evidence = "R1# show ip ospf neighbor\nNeighbor ID  State       Interface\n2.2.2.2      EXSTART/ -  Gi0/0\n\nR1# debug ip ospf adj\nNbr 2.2.2.2 has larger interface MTU",
            initialStates = mapOf(A to "2-Way", B to "2-Way")
        ),
        TraceFault(
            "ospf_oneway", AppText.get(R.string.trace_ospf_hellos_go_only_one_way),
            AppText.get(R.string.trace_ospf_r2_sees_r1_but_r1_does_not_see_r2),
            listOf(
                TraceStep(A, B, AppText.get(R.string.trace_ospf_hello_no_neighbors), AppText.get(R.string.trace_ospf_r2_receives_a_hello_from_r1), mapOf(B to "Init")),
                TraceStep(B, A, AppText.get(R.string.trace_ospf_hello_i_see_1_1_1_1), AppText.get(R.string.trace_ospf_the_inbound_acl_on_r1_does_not_let_ospf), mapOf(B to "Init"), lost = true),
                TraceStep(A, B, AppText.get(R.string.trace_ospf_hello_no_neighbors), AppText.get(R.string.trace_ospf_r1_has_still_not_heard_r2_so_the_neighbor), mapOf(B to "Init"))
            ),
            AppText.get(R.string.trace_ospf_init_reads_like_this_i_hear_the_neighbor),
            evidence = AppText.get(R.string.trace_ospf_r2_show_ip_ospf_neighbor_neighbor_id_state)
        ),
        TraceFault(
            "ospf_timers", AppText.get(R.string.trace_ospf_hello_timers_do_not_match),
            AppText.get(R.string.trace_ospf_the_link_is_up_but_neither_side_has_a),
            listOf(
                TraceStep(A, B, "Hello (Hello 30, Dead 120)", AppText.get(R.string.trace_ospf_r2_compared_the_timers_with_its_own_and), mapOf(A to "Down"), lost = true,
                    fields = listOf(TraceField("Hello / Dead", AppText.get(R.string.trace_ospf_30_120_s), AppText.get(R.string.trace_ospf_r2_is_set_to_10_40)))),
                TraceStep(B, A, "Hello (Hello 10, Dead 40)", AppText.get(R.string.trace_ospf_r1_does_the_same), mapOf(B to "Down"), lost = true)
            ),
            AppText.get(R.string.trace_ospf_an_empty_list_on_a_working_link_means_that),
            evidence = "R2# debug ip ospf hello\nMismatched hello parameters\n  from 10.0.12.1\nDead R 120 C 40, Hello R 30 C 10"
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("Down", AppText.get(R.string.trace_ospf_nothing_has_been_heard_from_the_neighbor), AppText.get(R.string.trace_ospf_a_hello_arrives_init)),
            TraceState("Attempt", AppText.get(R.string.trace_ospf_only_for_nbma_the_neighbor_is_set_by_hand), AppText.get(R.string.trace_ospf_a_hello_arrives_init)),
            TraceState("Init", AppText.get(R.string.trace_ospf_the_neighbors_hellos_arrive_but_our_router), AppText.get(R.string.trace_ospf_our_id_appears_in_the_list_2_way_or)),
            TraceState("2-Way", AppText.get(R.string.trace_ospf_the_link_is_two_way_on_a_broadcast_network), AppText.get(R.string.trace_ospf_full_adjacency_is_needed_exstart)),
            TraceState("ExStart", AppText.get(R.string.trace_ospf_the_sides_decide_who_is_the_master_and), AppText.get(R.string.trace_ospf_the_roles_are_agreed_exchange)),
            TraceState("Exchange", AppText.get(R.string.trace_ospf_lsa_headers_are_being_exchanged_in_dbd), AppText.get(R.string.trace_ospf_the_exchange_is_over_loading_or_full_at)),
            TraceState("Loading", AppText.get(R.string.trace_ospf_the_router_requests_the_missing_lsas_in), AppText.get(R.string.trace_ospf_the_request_list_is_empty_full)),
            TraceState("Full", AppText.get(R.string.trace_ospf_the_databases_match_the_adjacency_takes), AppText.get(R.string.trace_ospf_hellos_are_gone_down_an_error_in_the_dbd))
        ),
        timers = listOf(
            TraceTimer("HelloInterval", AppText.get(R.string.trace_ospf_10_s), AppText.get(R.string.trace_ospf_30_s_on_nbma_the_value_must_match_on_both)),
            TraceTimer("RouterDeadInterval", AppText.get(R.string.trace_ospf_40_s), AppText.get(R.string.trace_ospf_usually_four_hellos_this_is_how_long_ospf)),
            TraceTimer("RxmtInterval", AppText.get(R.string.trace_ospf_5_s), AppText.get(R.string.trace_ospf_retry_of_unacknowledged_dbd_lsr_and_lsu)),
            TraceTimer("LSRefreshTime / MaxAge", AppText.get(R.string.trace_ospf_30_60_min), AppText.get(R.string.trace_ospf_a_router_refreshes_its_lsas_every_30))
        ),
        links = listOf(
            TraceLink(AppText.get(R.string.trace_ospf_rfc_2328_10_1_neighbor_states), "$RFC#page-83"),
            TraceLink(AppText.get(R.string.trace_ospf_rfc_2328_10_3_adjacency_state_machine), "$RFC#page-89"),
            TraceLink(AppText.get(R.string.trace_ospf_rfc_2328_10_6_receiving_a_dbd_and_the_mtu), "$RFC#page-99"),
            TraceLink(AppText.get(R.string.trace_ospf_rfc_2328_a_3_packet_formats), "$RFC#page-190")
        ),
        topicId = "top_ospf_core"
    )
)
