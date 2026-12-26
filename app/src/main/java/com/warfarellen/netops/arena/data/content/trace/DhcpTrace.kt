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
private const val RFC = "https://www.rfc-editor.org/rfc/rfc2131"

/** The server is 10.0.0.1. RFC 2131 has no server state machine: the server's states here name the fate of the address. */
internal fun dhcpTrace() = ProtocolTrace(
    id = "trace_dhcp", titleRu = AppText.get(R.string.trace_dhcp_dhcp_getting_and_renewing_an_address), rfcRef = "RFC 2131",
    summaryRu = AppText.get(R.string.trace_dhcp_dora_discover_offer_request_ack_and_lease),
    actors = listOf(C, S),
    initialStates = mapOf(C to "INIT", S to "IDLE"),
    steps = listOf(
        TraceStep(C, S, "DHCPDISCOVER (broadcast)", AppText.get(R.string.trace_dhcp_the_client_has_no_address_yet_and_does_not),
            mapOf(C to "SELECTING", S to "OFFERED"),
            fields = listOf(
                TraceField("IP / UDP", "0.0.0.0:68 → 255.255.255.255:67", AppText.get(R.string.trace_dhcp_the_client_is_always_on_port_68_the_server)),
                TraceField("xid", "0x3903f326", AppText.get(R.string.trace_dhcp_the_exchange_number_the_client_uses_it_to)),
                TraceField("chaddr", "52:54:00:ab:19:c2", AppText.get(R.string.trace_dhcp_the_clients_mac_by_it_or_by_the_client_id)),
                TraceField("Option 53", "1 (Discover)", AppText.get(R.string.trace_dhcp_the_dhcp_message_type_is_in_an_option_not)),
                TraceField("Option 55", "1, 3, 6, 15", AppText.get(R.string.trace_dhcp_what_the_client_wants_to_know_mask_gateway))
            )),
        TraceStep(S, C, "DHCPOFFER 10.0.0.50", AppText.get(R.string.trace_dhcp_the_server_offers_an_address_and),
            mapOf(C to "SELECTING", S to "OFFERED"),
            fields = listOf(
                TraceField("yiaddr", "10.0.0.50", AppText.get(R.string.trace_dhcp_your_ip_address_the_offered_address)),
                TraceField("Option 54", "10.0.0.1", AppText.get(R.string.trace_dhcp_server_identifier_the_client_uses_it_to)),
                TraceField("Option 51", AppText.get(R.string.trace_dhcp_28800_s), AppText.get(R.string.trace_dhcp_lease_time_8_hours)),
                TraceField("Option 3", "10.0.0.1", AppText.get(R.string.trace_dhcp_default_gateway_a_wrong_value_here_gives))
            )),
        TraceStep(C, S, "DHCPREQUEST 10.0.0.50 (broadcast)", AppText.get(R.string.trace_dhcp_the_client_has_chosen_an_offer_the_request),
            mapOf(C to "REQUESTING", S to "OFFERED"),
            fields = listOf(
                TraceField("ciaddr", "0.0.0.0", AppText.get(R.string.trace_dhcp_the_address_is_not_confirmed_yet_and_must)),
                TraceField("Option 50", "10.0.0.50", AppText.get(R.string.trace_dhcp_the_requested_address_the_yiaddr_value)),
                TraceField("Option 54", "10.0.0.1", AppText.get(R.string.trace_dhcp_whose_offer_is_accepted))
            )),
        TraceStep(S, C, "DHCPACK 10.0.0.50", AppText.get(R.string.trace_dhcp_the_server_has_recorded_the_lease_the),
            mapOf(C to "BOUND", S to "LEASED"),
            fields = listOf(
                TraceField("Option 53", "5 (ACK)", AppText.get(R.string.trace_dhcp_a_6_nak_could_have_come_instead_the)),
                TraceField("Option 51", AppText.get(R.string.trace_dhcp_28800_s), AppText.get(R.string.trace_dhcp_the_lease_time_counts_from_the_moment)),
                TraceField("Option 58 (T1)", AppText.get(R.string.trace_dhcp_14400_s), AppText.get(R.string.trace_dhcp_when_to_ask_your_own_server_for_renewal)),
                TraceField("Option 59 (T2)", AppText.get(R.string.trace_dhcp_25200_s), AppText.get(R.string.trace_dhcp_when_to_ask_any_server_87_5_of_the_lease))
            )),
        TraceStep(C, S, "DHCPREQUEST (unicast, T1)", AppText.get(R.string.trace_dhcp_half_of_the_lease_has_passed_the_client),
            mapOf(C to "RENEWING", S to "LEASED"),
            fields = listOf(
                TraceField("IP", "10.0.0.50 → 10.0.0.1", AppText.get(R.string.trace_dhcp_there_is_an_address_already_no_broadcast)),
                TraceField("ciaddr", "10.0.0.50", AppText.get(R.string.trace_dhcp_now_the_clients_address_is_here)),
                TraceField("Option 50, 54", AppText.get(R.string.trace_dhcp_absent_2), AppText.get(R.string.trace_dhcp_the_rfc_forbids_them_in_a_renewal_this_is))
            )),
        TraceStep(S, C, "DHCPACK 10.0.0.50", AppText.get(R.string.trace_dhcp_the_lease_is_extended_the_client_starts),
            mapOf(C to "BOUND", S to "LEASED"),
            fields = listOf(TraceField("Option 51", AppText.get(R.string.trace_dhcp_28800_s), AppText.get(R.string.trace_dhcp_the_new_lease_time_the_server_may_give_a))))
    ),
    faults = listOf(
        TraceFault(
            "dhcp_no_offer", AppText.get(R.string.trace_dhcp_discover_gets_no_answer),
            AppText.get(R.string.trace_dhcp_the_computer_is_connected_but_there_is_no),
            listOf(
                TraceStep(C, S, "DHCPDISCOVER", AppText.get(R.string.trace_dhcp_a_broadcast_does_not_leave_the_vlan_and), mapOf(C to "SELECTING"), lost = true),
                TraceStep(C, S, AppText.get(R.string.trace_dhcp_dhcpdiscover_retry_after_4_s), AppText.get(R.string.trace_dhcp_the_rfc_advises_waiting_4_seconds_and), mapOf(C to "SELECTING"), lost = true),
                TraceStep(C, S, AppText.get(R.string.trace_dhcp_dhcpdiscover_after_8_s_more), AppText.get(R.string.trace_dhcp_no_answer_windows_and_macos_will_take_an), mapOf(C to "SELECTING"), lost = true)
            ),
            AppText.get(R.string.trace_dhcp_the_client_chose_the_169_254_0_0_16),
            evidence = "C:\\> ipconfig\nAutoconfiguration IPv4 Address:\n  169.254.37.12\nSubnet Mask . . : 255.255.0.0\nDefault Gateway :"
        ),
        TraceFault(
            "dhcp_nak", AppText.get(R.string.trace_dhcp_the_server_answers_nak),
            AppText.get(R.string.trace_dhcp_a_laptop_was_moved_to_another_network),
            listOf(
                TraceStep(C, S, "DHCPREQUEST 10.0.0.50 (broadcast)", AppText.get(R.string.trace_dhcp_the_client_remembers_its_previous_lease), mapOf(C to "REBOOTING"),
                    fields = listOf(
                        TraceField("Option 50", "10.0.0.50", AppText.get(R.string.trace_dhcp_an_address_from_the_previous_network)),
                        TraceField("Option 54", AppText.get(R.string.trace_dhcp_absent), AppText.get(R.string.trace_dhcp_no_server_has_been_chosen_yet_this_is_how))
                    )),
                TraceStep(S, C, "DHCPNAK", AppText.get(R.string.trace_dhcp_the_server_of_the_new_network_10_20_0_0_24), mapOf(C to "INIT"),
                    fields = listOf(TraceField("Option 53", "6 (NAK)", AppText.get(R.string.trace_dhcp_the_address_is_not_valid))))
            ),
            AppText.get(R.string.trace_dhcp_when_the_network_changes_a_nak_is_useful),
            evidence = "DHCPREQUEST for 10.0.0.50 on eth0\n  to 255.255.255.255 port 67\nDHCPNAK from 10.20.0.1\nDHCPDISCOVER on eth0\n  to 255.255.255.255 port 67 interval 5",
            initialStates = mapOf(C to "INIT-REBOOT")
        )
    ),
    guide = TraceGuide(
        states = listOf(
            TraceState("INIT", AppText.get(R.string.trace_dhcp_no_address_the_client_starts_from_zero), AppText.get(R.string.trace_dhcp_discover_is_sent_selecting)),
            TraceState("SELECTING", AppText.get(R.string.trace_dhcp_the_client_collects_offers_from_servers), AppText.get(R.string.trace_dhcp_an_offer_is_chosen_and_a_request_is_sent)),
            TraceState("REQUESTING", AppText.get(R.string.trace_dhcp_the_client_waits_for_the_chosen_address_to), AppText.get(R.string.trace_dhcp_ack_leads_to_bound_nak_leads_to_init)),
            TraceState("BOUND", AppText.get(R.string.trace_dhcp_the_address_is_received_and_working), AppText.get(R.string.trace_dhcp_at_t1_it_moves_to_renewing)),
            TraceState("RENEWING", AppText.get(R.string.trace_dhcp_the_client_asks_its_own_server_directly), AppText.get(R.string.trace_dhcp_ack_returns_to_bound_nak_leads_to_init_at)),
            TraceState("REBINDING", AppText.get(R.string.trace_dhcp_its_own_server_is_silent_so_the_client), AppText.get(R.string.trace_dhcp_ack_returns_to_bound_nak_or_the_end_of_the)),
            TraceState("INIT-REBOOT", AppText.get(R.string.trace_dhcp_the_client_remembers_its_previous_address), AppText.get(R.string.trace_dhcp_a_request_is_sent_rebooting)),
            TraceState("REBOOTING", AppText.get(R.string.trace_dhcp_the_client_waits_for_an_answer_about_its), AppText.get(R.string.trace_dhcp_ack_leads_to_bound_nak_leads_to_init)),
            TraceState("IDLE", AppText.get(R.string.trace_dhcp_server_no_address_has_been_picked_for_the), AppText.get(R.string.trace_dhcp_a_discover_arrives)),
            TraceState("OFFERED", AppText.get(R.string.trace_dhcp_server_the_address_is_offered_and_held_for), AppText.get(R.string.trace_dhcp_a_request_with_its_server_id_secures_the)),
            TraceState("LEASED", AppText.get(R.string.trace_dhcp_server_the_lease_is_recorded_in_the), AppText.get(R.string.trace_dhcp_a_release_or_the_end_of_the_lease_frees))
        ),
        timers = listOf(
            TraceTimer("T1", AppText.get(R.string.trace_dhcp_50_of_the_lease), AppText.get(R.string.trace_dhcp_the_client_asks_its_own_server_for_renewal)),
            TraceTimer("T2", AppText.get(R.string.trace_dhcp_87_5_of_the_lease), AppText.get(R.string.trace_dhcp_the_client_asks_any_server_for_renewal)),
            TraceTimer(AppText.get(R.string.trace_dhcp_lease_time), AppText.get(R.string.trace_dhcp_set_by_the_server), AppText.get(R.string.trace_dhcp_the_lease_is_over_the_client_must_stop)),
            TraceTimer(AppText.get(R.string.trace_dhcp_discover_retry), AppText.get(R.string.trace_dhcp_4_8_16_64_s), AppText.get(R.string.trace_dhcp_the_rfc_recommendation_for_ethernet_with_a))
        ),
        links = listOf(
            TraceLink(AppText.get(R.string.trace_dhcp_rfc_2131_3_1_the_dora_exchange), "$RFC#section-3.1"),
            TraceLink(AppText.get(R.string.trace_dhcp_rfc_2131_4_4_client_states), "$RFC#section-4.4"),
            TraceLink(AppText.get(R.string.trace_dhcp_rfc_2131_4_4_5_lease_renewal), "$RFC#section-4.4.5"),
            TraceLink(AppText.get(R.string.trace_dhcp_rfc_3927_addresses_169_254_0_0_16), "https://www.rfc-editor.org/rfc/rfc3927")
        ),
        topicId = "top_dhcp"
    )
)
