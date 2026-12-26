package com.warfarellen.netops.arena.data.content

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.SubnetEngine
import com.warfarellen.netops.arena.ui.HintSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Every shipped content file must parse, keep the ids that hold players' progress and give enough tasks per level. */
@RunWith(AndroidJUnit4::class)
open class BuiltInContentTest {
    private val topics = BuiltInContent.topics
    private val tasks = BuiltInContent.questions

    /** Ids shipped before the 2026-12 rewrite: progress, bookmarks and user edits are stored under them. */
    private val oldTaskIds = """
        hc_bgp_bestpath_tiebreaker hc_bgp_graceful_shutdown_order hc_bgp_rr_drop_pairs hc_cilium_dsr_pairs
        hc_evpn_silent_host_pairs hc_gre_ipsec_mss_math hc_netfilter_packet_flow hc_ospf_fsm_order
        hc_ospf_nssa_translator hc_tap_anycast_bgp_node hc_tap_mpls_qinq_mtu hc_tcp_ss_ti_bufferbloat
        ip_cgnat_range ip_ipv6_ndp_slaac ip_ipv6_ula_vs_gua ip_nat_conntrack_exhaustion ip_pmtud_icmp_blackhole
        ip_rfc3021_p2p l2_arp_proxy_mac_flap l2_bpdu_guard_errdisable l2_igmp_snooping_multicast
        l2_lacp_suspended l2_mtu_jumbo_drop l2_native_vlan_mismatch l2_storm_control_multicast
        l3_bfd_fast_failover l3_bgp_active_idle_firewall l3_bgp_best_path_local_pref l3_bgp_ibgp_split_horizon
        l3_ecmp_polarization l3_ospf_area0_hello l3_ospf_stuck_exstart l3_ttl_loop_icmp_11
        mod_dnssec_servfail_time mod_doh_dot_ports mod_gnmi_vs_snmp mod_http3_quic_udp443
        mod_srv6_segment_routing mod_tcp_timewait_vs_syn mod_tls13_0rtt_handshake ovl_asym_routing_stateful
        ovl_bgp_evpn_type2_type5 ovl_k8s_cilium_ebpf ovl_vtep_vni_mismatch ovl_vxlan_mtu_overhead
        sec_8021x_mab_fallback sec_dns_amplification sec_ipsec_nat_t_4500 sec_rpki_rov_invalid
        sec_urpf_loose_vs_strict sec_wireguard_allowedips
    """.trim().split(Regex("\\s+"))

    private val oldTopicIds = """
        top_bgp_evpn top_bgp_ops top_cidr_vlsm top_dns_tcp top_ecmp_clos top_ipv6_nat top_lacp_mtu
        top_nac_ports top_ospf_core top_quic_tls top_rpki_urpf top_telemetry_srv6 top_vlan_stp
        top_vpn_wireguard top_vxlan_base
    """.trim().split(Regex("\\s+"))

    @Test
    fun oldTopicAndTaskIdsAreKept() {
        assertEquals(emptyList<String>(), oldTaskIds - tasks.map { it.id }.toSet())
        assertEquals(emptyList<String>(), oldTopicIds - topics.map { it.topic.id }.toSet())
    }

    @Test
    fun idsAreUniqueAndLinksExist() {
        val topicIds = topics.map { it.topic.id }
        assertEquals(topicIds.size, topicIds.toSet().size)
        assertEquals(tasks.size, tasks.map { it.id }.toSet().size)
        val protocols = ProtocolHeaderBank.protocols.map { it.id }.toSet()
        topics.forEach { t ->
            assertEquals("${t.topic.id}: needs", emptyList<String>(), t.topic.prerequisites - topicIds.toSet())
            t.topic.linkedProtocolId?.let { assertTrue("${t.topic.id}: $it", it in protocols) }
        }
        HorizonBank.cards.mapNotNull { it.relatedTopicId }.forEach { assertTrue(it, it in topicIds) }
    }

    @Test
    fun topicsDoNotNeedEachOtherInACircle() {
        val needs = topics.associate { it.topic.id to it.topic.prerequisites }
        fun walk(id: String, path: List<String>) {
            assertFalse("circle: ${path + id}", id in path)
            needs.getValue(id).forEach { walk(it, path + id) }
        }
        needs.keys.forEach { walk(it, emptyList()) }
    }

    @Test
    fun everyTopicHasTasksForEveryLevel() {
        topics.forEach { t ->
            (1..3).forEach { level ->
                val count = t.questions.count { it.difficulty == level }
                assertTrue("${t.topic.id}: $count tasks of level $level", count >= 2)
            }
            assertTrue("${t.topic.id}: task types", t.questions.map { it.challengeType }.toSet().size >= 2)
        }
    }

    @Test
    fun tasksAreCompleteAndDoNotGiveTheAnswerAway() {
        tasks.forEach { q ->
            assertTrue(q.id, q.title.isNotBlank() && q.scenario.isNotBlank() && q.postMortem.length > 60)
            when (q.challengeType) {
                ChallengeType.EXACT_INPUT -> {
                    assertFalse("${q.id}: hint", HintSanitizer.leaks(q.inputHint, q.expectedAnswers))
                    // A title may name a number or a device by chance, but never the whole answer.
                    assertFalse("${q.id}: title", HintSanitizer.leaks(q.title, q.expectedAnswers))
                    if (q.difficulty == 1) assertTrue("${q.id}: hint for Junior", q.inputHint.isNotBlank())
                    if (q.difficulty == 3) assertTrue("${q.id}: no format hint for Senior", q.inputHint.isBlank())
                }
                ChallengeType.MATCH_PAIRS -> {
                    assertEquals(q.id, q.matchPairs.size, q.matchPairs.map { it.first }.toSet().size)
                    assertEquals(q.id, q.matchPairs.size, q.matchPairs.map { it.second }.toSet().size)
                }
                ChallengeType.ORDERED_SEQUENCE ->
                    assertFalse("${q.id}: shown already solved", q.correctOrderIndices == q.options.indices.toList())
                else -> Unit
            }
        }
    }

    /** Addressing answers are checked with the calculator the app itself uses. */
    @Test
    fun subnetAnswersMatchTheCalculator() {
        fun answers(id: String) = tasks.first { it.id == id }.expectedAnswers
        fun fitsFrom(hosts: Long) = (30 downTo 8).first { SubnetEngine.calculate("10.0.0.0", it).usableHosts >= hosts }

        mapOf(
            "ip_subnet_gateway_check" to SubnetEngine.calculate("192.168.40.130", 26).firstHost,
            "ip_acl_wildcard" to SubnetEngine.calculate("10.12.64.0", 19).wildcardMask,
            "acl_wildcard" to SubnetEngine.calculate("10.8.16.0", 22).wildcardMask,
            "ip_hosts_fit" to "/${fitsFrom(118L + 4 + 2 + 3)}",
            "ip_vlsm_plan" to "172.20.19.0/${fitsFrom(230)}",
            "ip_overlap_find" to "${SubnetEngine.calculate("10.8.33.20", 22).networkAddress}/22"
        ).forEach { (id, computed) -> assertTrue("$id: $computed", computed in answers(id)) }
        assertEquals(
            "10.8.16.0/22",
            SubnetEngine.summarizeCidrs((16..19).map { "10.8.$it.0" to 24 })
        )
    }

    @Test
    fun juniorTasksStayShort() {
        tasks.filter { it.difficulty == 1 }.forEach { q ->
            assertTrue("${q.id}: long output", (q.cliOutput?.lines()?.size ?: 0) <= 15)
        }
    }

    @Test
    fun lessonFactsAreAnswerable() {
        topics.forEach { t ->
            t.course.sections.forEach { s ->
                val where = "${t.topic.id} / ${s.title}"
                assertTrue("$where: fences", s.body.lines().count { it.trimStart().startsWith("```") } % 2 == 0)
                assertEquals("$where: right sides", s.pairs.size, s.pairs.map { it.right }.toSet().size)
                assertTrue("$where: explanations", s.values.all { it.explanation.isNotBlank() })
                assertTrue("$where: numbers", s.values.isNotEmpty())
            }
            assertTrue(t.topic.id, t.course.keyPoints.size >= 5 && t.course.sources.isNotEmpty())
        }
    }

    @Test
    fun everyTopicHasACheatSheet() {
        topics.forEach { t ->
            assertEquals(t.topic.id, t.guide.topicId)
            assertTrue("${t.topic.id}: symptoms", t.guide.sections.size >= 3)
            assertTrue("${t.topic.id}: numbers", t.guide.keyPoints.size >= 3)
        }
        assertEquals(topics.size, topics.map { it.guide.id }.toSet().size)
    }
}
