package com.warfarellen.netops.arena.data.content

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.AppText

/**
 * "Кругозор": short windows into areas next to classic networking, so the engineer does not get stuck
 * in one niche. Each card says why it matters to a network engineer and offers an AI deep-dive prompt.
 */
@Immutable
data class HorizonCard(
    val id: String,
    val area: String,
    val title: String,
    val summary: String,
    val whyItMatters: String,
    val relatedTopicId: String? = null,
    val aiPrompt: String
)

object HorizonBank {

    val areas: List<String> get() = cards.map { it.area }.distinct()

    val cards: List<HorizonCard> = listOf(
        HorizonCard(
            id = "hz_ptp",
            area = AppText.get(R.string.horizon_time_and_synchronization),
            title = AppText.get(R.string.horizon_ptp_time_accurate_to_nanoseconds),
            summary = AppText.get(R.string.horizon_the_precision_time_protocol_ieee_1588),
            whyItMatters = AppText.get(R.string.horizon_stock_exchanges_5g_fronthaul_and),
            aiPrompt = AppText.get(R.string.horizon_explain_how_ptp_compensates_for_the_delay)
        ),
        HorizonCard(
            id = "hz_rdma",
            area = AppText.get(R.string.horizon_storage_networks_and_ai_clusters),
            title = AppText.get(R.string.horizon_rocev2_and_lossless_ethernet),
            summary = AppText.get(R.string.horizon_rdma_over_converged_ethernet_moves_memory),
            whyItMatters = AppText.get(R.string.horizon_neural_network_training_and_nvme_of_are),
            relatedTopicId = "top_ecmp_clos",
            aiPrompt = AppText.get(R.string.horizon_tell_me_why_a_pfc_storm_is_dangerous_in_a)
        ),
        HorizonCard(
            id = "hz_p4",
            area = AppText.get(R.string.horizon_programmable_networks),
            title = AppText.get(R.string.horizon_p4_programming_the_asic_pipeline),
            summary = AppText.get(R.string.horizon_p4_describes_how_a_device_parses_headers),
            whyItMatters = AppText.get(R.string.horizon_it_lets_you_add_your_own_protocols_and),
            aiPrompt = AppText.get(R.string.horizon_show_a_minimal_p4_program_for_l2)
        ),
        HorizonCard(
            id = "hz_ebpf",
            area = AppText.get(R.string.horizon_linux_and_the_kernel),
            title = AppText.get(R.string.horizon_ebpf_xdp_networking_inside_the_linux),
            summary = AppText.get(R.string.horizon_ebpf_runs_verified_programs_right_in_the),
            whyItMatters = AppText.get(R.string.horizon_kubernetes_networking_cilium_observability),
            relatedTopicId = "top_k8s_net",
            aiPrompt = AppText.get(R.string.horizon_compare_the_path_of_a_packet_through)
        ),
        HorizonCard(
            id = "hz_sre_slo",
            area = AppText.get(R.string.horizon_sre_and_reliability),
            title = AppText.get(R.string.horizon_slos_and_an_error_budget_for_the_network),
            summary = AppText.get(R.string.horizon_an_slo_is_a_target_level_of_service_for),
            whyItMatters = AppText.get(R.string.horizon_it_translates_the_network_works_into_the),
            aiPrompt = AppText.get(R.string.horizon_help_me_define_slis_and_slos_for_a)
        ),
        HorizonCard(
            id = "hz_observability",
            area = AppText.get(R.string.horizon_observability),
            title = AppText.get(R.string.horizon_metrics_logs_traces_three_signals),
            summary = AppText.get(R.string.horizon_metrics_show_trends_logs_show_events),
            whyItMatters = AppText.get(R.string.horizon_half_of_the_network_incidents_turn_out_to),
            relatedTopicId = "top_telemetry_srv6",
            aiPrompt = AppText.get(R.string.horizon_take_apart_the_case_the_site_is_slow_how)
        ),
        HorizonCard(
            id = "hz_iac",
            area = AppText.get(R.string.horizon_automation),
            title = AppText.get(R.string.horizon_network_as_code_gitops_for_configurations),
            summary = AppText.get(R.string.horizon_configurations_are_kept_in_git_changes_go),
            whyItMatters = AppText.get(R.string.horizon_it_cuts_the_number_of_mistakes_in_manual),
            aiPrompt = AppText.get(R.string.horizon_suggest_a_ci_pipeline_for_network_configs)
        ),
        HorizonCard(
            id = "hz_zero_trust",
            area = AppText.get(R.string.horizon_security),
            title = AppText.get(R.string.horizon_zero_trust_instead_of_a_perimeter),
            summary = AppText.get(R.string.horizon_access_is_given_not_by_ip_segment_but_by),
            whyItMatters = AppText.get(R.string.horizon_it_changes_the_role_of_the_network_vlans),
            relatedTopicId = "top_nac_ports",
            aiPrompt = AppText.get(R.string.horizon_compare_vpn_access_and_ztna_for_a_remote)
        ),
        HorizonCard(
            id = "hz_wifi",
            area = AppText.get(R.string.horizon_wireless_networks),
            title = AppText.get(R.string.horizon_wi_fi_6_7_ofdma_mlo_and_the_air_as_a),
            summary = AppText.get(R.string.horizon_the_air_is_a_half_duplex_medium_all),
            whyItMatters = AppText.get(R.string.horizon_most_users_are_connected_over_wi_fi_a_slow),
            aiPrompt = AppText.get(R.string.horizon_explain_why_there_are_only_three_non)
        ),
        HorizonCard(
            id = "hz_optics",
            area = AppText.get(R.string.horizon_physical_layer),
            title = AppText.get(R.string.horizon_optics_power_budget_and_fec),
            summary = AppText.get(R.string.horizon_the_link_holds_while_the_power_at_the),
            whyItMatters = AppText.get(R.string.horizon_100g_400g_flaps_are_often_caused_by_a),
            aiPrompt = AppText.get(R.string.horizon_calculate_the_power_budget_for_a_10_km)
        ),
        HorizonCard(
            id = "hz_cdn_anycast",
            area = AppText.get(R.string.horizon_internet_scale),
            title = AppText.get(R.string.horizon_anycast_and_cdn),
            summary = AppText.get(R.string.horizon_one_ip_is_announced_from_many_points_of),
            whyItMatters = AppText.get(R.string.horizon_it_shows_bgp_as_a_tool_for_content),
            relatedTopicId = "top_load_balancing",
            aiPrompt = AppText.get(R.string.horizon_how_does_anycast_spread_a_ddos_attack_over)
        ),
        HorizonCard(
            id = "hz_k8s_net",
            area = AppText.get(R.string.horizon_clouds_and_containers),
            title = AppText.get(R.string.horizon_kubernetes_networking_pod_service_ingress),
            summary = AppText.get(R.string.horizon_every_pod_gets_its_own_ip_a_service_gives),
            whyItMatters = AppText.get(R.string.horizon_network_engineers_are_more_and_more_often),
            relatedTopicId = "top_k8s_net",
            aiPrompt = AppText.get(R.string.horizon_follow_the_path_of_a_packet_from_pod_a_on)
        ),
        HorizonCard(
            id = "hz_cloud_vpc",
            area = AppText.get(R.string.horizon_clouds_and_containers),
            title = AppText.get(R.string.horizon_vpc_in_a_public_cloud),
            summary = AppText.get(R.string.horizon_a_cloud_network_is_software_route_tables),
            whyItMatters = AppText.get(R.string.horizon_hybrid_networks_connect_a_data_center_and),
            aiPrompt = AppText.get(R.string.horizon_compare_a_vpc_with_a_classic_data_center)
        ),
        HorizonCard(
            id = "hz_sdwan",
            area = "WAN",
            title = AppText.get(R.string.horizon_sd_wan_choosing_a_link_by_quality),
            summary = AppText.get(R.string.horizon_sd_wan_builds_an_overlay_on_top_of_any),
            whyItMatters = AppText.get(R.string.horizon_it_changes_the_design_of_branch_networks),
            relatedTopicId = "top_vpn_wireguard",
            aiPrompt = AppText.get(R.string.horizon_explain_how_sd_wan_measures_link_quality)
        ),
        HorizonCard(
            id = "hz_qos_voice",
            area = AppText.get(R.string.horizon_quality_of_service),
            title = AppText.get(R.string.horizon_qos_for_voice_and_video),
            summary = AppText.get(R.string.horizon_voice_cares_about_delay_150_ms_jitter_and),
            whyItMatters = AppText.get(R.string.horizon_a_user_notices_a_bad_call_instantly_qos_is),
            aiPrompt = AppText.get(R.string.horizon_design_a_qos_policy_for_a_50_mbit_s_branch)
        ),
        HorizonCard(
            id = "hz_mobile_5g",
            area = AppText.get(R.string.horizon_mobile_networks),
            title = AppText.get(R.string.horizon_5g_core_and_network_slices),
            summary = AppText.get(R.string.horizon_the_5g_core_is_built_from_cloud_functions),
            whyItMatters = AppText.get(R.string.horizon_5g_transport_needs_precise_time_segment),
            relatedTopicId = "top_telemetry_srv6",
            aiPrompt = AppText.get(R.string.horizon_tell_me_how_the_upf_is_connected_to_the)
        ),
        HorizonCard(
            id = "hz_ddos",
            area = AppText.get(R.string.horizon_security),
            title = AppText.get(R.string.horizon_ddos_volumetric_protocol_and_l7_attacks),
            summary = AppText.get(R.string.horizon_volumetric_attacks_fill_the_link),
            whyItMatters = AppText.get(R.string.horizon_a_network_engineer_is_the_first_line_of),
            relatedTopicId = "top_rpki_urpf",
            aiPrompt = AppText.get(R.string.horizon_compare_rtbh_and_bgp_flowspec_for_stopping)
        ),
        HorizonCard(
            id = "hz_tls_pki",
            area = AppText.get(R.string.horizon_cryptography),
            title = AppText.get(R.string.horizon_pki_certificate_chains_and_how_they_fail),
            summary = AppText.get(R.string.horizon_a_certificate_is_signed_by_an_intermediate),
            whyItMatters = AppText.get(R.string.horizon_an_expired_certificate_is_one_of_the_most),
            relatedTopicId = "top_quic_tls",
            aiPrompt = AppText.get(R.string.horizon_how_do_i_find_a_certificate_chain_error_in)
        ),
        HorizonCard(
            id = "hz_dns_ops",
            area = AppText.get(R.string.horizon_services),
            title = AppText.get(R.string.horizon_dns_in_operation_ttl_caches_split_horizon),
            summary = AppText.get(R.string.horizon_dns_replies_are_cached_at_every_level),
            whyItMatters = AppText.get(R.string.horizon_it_is_always_dns_in_incidents_name),
            relatedTopicId = "top_dns",
            aiPrompt = AppText.get(R.string.horizon_plan_the_migration_of_a_service_to_a_new)
        ),
        HorizonCard(
            id = "hz_capacity",
            area = AppText.get(R.string.horizon_planning),
            title = AppText.get(R.string.horizon_capacity_planning_and_the_95th_percentile),
            summary = AppText.get(R.string.horizon_links_are_planned_for_peak_traffic_not),
            whyItMatters = AppText.get(R.string.horizon_it_lets_you_justify_an_upgrade_budget_in),
            aiPrompt = AppText.get(R.string.horizon_how_do_i_calculate_the_95th_percentile)
        ),
        HorizonCard(
            id = "hz_incident_mgmt",
            area = AppText.get(R.string.horizon_processes),
            title = AppText.get(R.string.horizon_incident_management_and_blameless),
            summary = AppText.get(R.string.horizon_roles_incident_commander_communications),
            whyItMatters = AppText.get(R.string.horizon_a_senior_engineer_or_architect_is),
            aiPrompt = AppText.get(R.string.horizon_help_me_write_a_postmortem_for_a_bgp)
        ),
        HorizonCard(
            id = "hz_ipv6_only",
            area = AppText.get(R.string.horizon_addressing),
            title = AppText.get(R.string.horizon_ipv6_only_and_nat64_dns64),
            summary = AppText.get(R.string.horizon_large_networks_are_moving_to_ipv6_only),
            whyItMatters = AppText.get(R.string.horizon_it_saves_addresses_and_makes_the_network),
            relatedTopicId = "top_ipv6_nat",
            aiPrompt = AppText.get(R.string.horizon_explain_the_path_of_a_request_to_an_ipv4)
        ),
        HorizonCard(
            id = "hz_mpls",
            area = AppText.get(R.string.horizon_transport),
            title = AppText.get(R.string.horizon_mpls_l3vpn_vrf_rd_and_rt),
            summary = AppText.get(R.string.horizon_the_provider_isolates_customers_with_vrfs),
            whyItMatters = AppText.get(R.string.horizon_a_classic_of_service_provider_networks_and),
            relatedTopicId = "top_mpls_sr",
            aiPrompt = AppText.get(R.string.horizon_compare_rd_and_rt_using_two_customers_with)
        ),
        HorizonCard(
            id = "hz_green",
            area = AppText.get(R.string.horizon_infrastructure),
            title = AppText.get(R.string.horizon_network_power_consumption),
            summary = AppText.get(R.string.horizon_400g_optics_and_large_asics_use_hundreds),
            whyItMatters = AppText.get(R.string.horizon_an_architect_has_to_count_watts_per_port),
            aiPrompt = AppText.get(R.string.horizon_how_do_i_compare_two_spine_switches_by)
        ),
        HorizonCard(
            id = "hz_llm_netops",
            area = AppText.get(R.string.horizon_ai_in_operations),
            title = AppText.get(R.string.horizon_llm_assistants_for_netops),
            summary = AppText.get(R.string.horizon_language_models_help_parse_logs_and_write),
            whyItMatters = AppText.get(R.string.horizon_setting_tasks_for_ai_and_checking_the),
            aiPrompt = AppText.get(R.string.horizon_suggest_a_safe_process_in_which_ai)
        )
    )

    /** Deterministic card of the day so the screen is stable within a day. */
    fun cardForDay(epochDay: Long, exclude: Set<String> = emptySet()): HorizonCard {
        val pool = cards.filter { it.id !in exclude }.ifEmpty { cards }
        return pool[(epochDay % pool.size).toInt()]
    }
}
