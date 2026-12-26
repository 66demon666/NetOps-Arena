package com.warfarellen.netops.arena.engine.subnet

import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.QuizDifficulty
import kotlin.random.Random

class SubnetQuizGenerator(
    private val calc: IpCidrCalculator = IpCidrCalculator()
) {

    fun generateSession(
        count: Int = 6,
        difficulty: QuizDifficulty = QuizDifficulty.ADAPTIVE,
        seed: Long = System.currentTimeMillis()
    ): List<ChallengeQuestion> {
        val rng = Random(seed)
        val result = mutableListOf<ChallengeQuestion>()
        repeat(count) { idx ->
            val q = when (difficulty) {
                QuizDifficulty.L3_SENIOR -> when (idx % 4) {
                    0 -> generateExactSummarizationQuestion(rng, idx)
                    1 -> generateExactNetworkOrBroadcastInput(rng, idx, difficulty = 3)
                    2 -> generateLongestPrefixMatchQuestion(rng, idx)
                    else -> generateWildcardPairsQuestion(rng, idx)
                }
                QuizDifficulty.L2_MIDDLE,
                QuizDifficulty.ADAPTIVE -> when (idx % 5) {
                    0 -> generateExactNetworkOrBroadcastInput(rng, idx, difficulty = 2)
                    1 -> generateExactSummarizationQuestion(rng, idx)
                    2 -> generateLongestPrefixMatchQuestion(rng, idx)
                    3 -> generateExactVlsmPrefixQuestion(rng, idx)
                    else -> generateWildcardPairsQuestion(rng, idx)
                }
                QuizDifficulty.L1_NOC -> when (idx % 4) {
                    0 -> generateExactNetworkOrBroadcastInput(rng, idx, difficulty = 1)
                    1 -> generateExactVlsmPrefixQuestion(rng, idx)
                    2 -> generateExactWildcardInput(rng, idx)
                    else -> generatePrefixHostsPairsQuestion(rng, idx)
                }
            }
            result.add(q)
        }
        return result
    }

    private fun randomPrivateIpAndPrefix(rng: Random, prefixRange: IntRange): Pair<String, Int> {
        val prefix = rng.nextInt(prefixRange.first, prefixRange.last + 1)
        val base = when (rng.nextInt(3)) {
            0 -> "10.${rng.nextInt(1, 250)}.${rng.nextInt(1, 250)}.${rng.nextInt(1, 254)}"
            1 -> "172.${rng.nextInt(16, 31)}.${rng.nextInt(1, 250)}.${rng.nextInt(1, 254)}"
            else -> "192.168.${rng.nextInt(1, 250)}.${rng.nextInt(1, 254)}"
        }
        return calc.usableHostNear(base, prefix) to prefix
    }

    private fun generateExactNetworkOrBroadcastInput(rng: Random, idx: Int, difficulty: Int): ChallengeQuestion {
        val range = if (difficulty == 1) 24..28 else 20..29
        val (ip, prefix) = randomPrivateIpAndPrefix(rng, range)
        val res = calc.calculate(ip, prefix)
        val askNetwork = idx % 2 == 0
        val expected = if (askNetwork) res.networkAddress else res.broadcastAddress
        val expectedWithPrefix = "$expected/$prefix"

        return ChallengeQuestion(
            id = "gen_exact_ip_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = difficulty,
            challengeType = ChallengeType.EXACT_INPUT,
            title = if (askNetwork) AppText.get(R.string.subnet_quiz_calculate_the_network_address_network_id) else AppText.get(R.string.subnet_quiz_calculate_the_broadcast_address),
            scenario = if (askNetwork) {
                AppText.get(R.string.subnet_quiz_an_interface_is_configured_with_calculate, ip, prefix)
            } else {
                AppText.get(R.string.subnet_quiz_a_node_has_the_ip_calculate_and_enter_the, ip, prefix)
            },
            cliOutput = "ip -4 addr show dev eth1\n  inet $ip/$prefix brd <?> scope global eth1",
            expectedAnswers = listOf(expected, expectedWithPrefix),
            inputHint = AppText.get(R.string.subnet_quiz_ipv4_address),
            postMortem = AppText.get(R.string.subnet_quiz_the_mask_gives_the_range_the_right_answer, prefix, res.subnetMask, res.networkAddress, res.broadcastAddress, expected, res.usableHosts),
            standardRef = "RFC 4632 • Manual CIDR"
        )
    }

    private fun generateExactSummarizationQuestion(rng: Random, idx: Int): ChallengeQuestion {
        val secondOctet = rng.nextInt(16, 30)
        val blockStart = listOf(0, 16, 32, 64, 96, 128, 160, 192)[rng.nextInt(8)]
        val sub1 = "172.$secondOctet.$blockStart.0"
        val sub2 = "172.$secondOctet.${blockStart + 4}.0"
        val sub3 = "172.$secondOctet.${blockStart + 8}.0"
        val sub4 = "172.$secondOctet.${blockStart + 12}.0"
        val summary = calc.summarizeCidrs(
            listOf(sub1 to 22, sub2 to 22, sub3 to 22, sub4 to 22)
        )

        return ChallengeQuestion(
            id = "gen_sum_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = AppText.get(R.string.subnet_quiz_route_summarization),
            scenario = AppText.get(R.string.subnet_quiz_you_are_configuring_a_bgp_ospf_summary),
            cliOutput = """
                $sub1/22
                $sub2/22
                $sub3/22
                $sub4/22
            """.trimIndent(),
            expectedAnswers = listOf(summary),
            inputHint = AppText.get(R.string.subnet_quiz_format_a_b_c_d_len),
            postMortem = AppText.get(R.string.subnet_quiz_four_adjacent_22_blocks_from_to_in_the_3rd, blockStart, blockStart + 15, summary),
            standardRef = "CIDR Supernetting • RFC 4632"
        )
    }

    private fun generateLongestPrefixMatchQuestion(rng: Random, idx: Int): ChallengeQuestion {
        val base = "10.${rng.nextInt(10, 90)}.40"
        val targetIp = "$base.73"
        val gwNet = "10.${rng.nextInt(1, 50)}.0"
        val routes = listOf(
            "0.0.0.0/0" to "192.0.2.1",
            "$base.0/24" to "$gwNet.1",
            "$base.64/26" to "$gwNet.2",
            "$base.64/28" to "$gwNet.3",
            "$base.128/25" to "$gwNet.4"
        ).shuffled(rng)
        val correctGw = "$gwNet.3"
        val tableText = routes.joinToString("\n") { (pfx, gw) ->
            "${pfx.padEnd(18)} via $gw dev eth0"
        }

        return ChallengeQuestion(
            id = "gen_lpm_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.ROUTING_L3,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = 3,
            challengeType = ChallengeType.EXACT_INPUT,
            title = "Longest Prefix Match (RIB/FIB)",
            scenario = AppText.get(R.string.subnet_quiz_a_packet_with_destination_ip_has_reached, targetIp),
            cliOutput = "ip route show\n$tableText",
            expectedAnswers = listOf(correctGw),
            inputHint = "IPv4 Next-Hop",
            postMortem = AppText.get(R.string.subnet_quiz_the_address_falls_into_0_0_0_0_0_0_24_64, targetIp, base, correctGw),
            standardRef = "IPv4 FIB • Longest Prefix Match"
        )
    }

    private fun generateExactVlsmPrefixQuestion(rng: Random, idx: Int): ChallengeQuestion {
        val hostRequirements = listOf(12, 28, 50, 110, 220, 450, 1000)
        val needed = hostRequirements[rng.nextInt(hostRequirements.size)]
        val bestPrefix = (30 downTo 16).first { p ->
            ((1L shl (32 - p)) - 2L) >= needed
        }
        val bestMask = calc.calculate("10.0.0.0", bestPrefix).subnetMask
        val usable = (1L shl (32 - bestPrefix)) - 2L

        return ChallengeQuestion(
            id = "gen_vlsm_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = AppText.get(R.string.subnet_quiz_choose_the_smallest_vlsm_mask),
            scenario = AppText.get(R.string.subnet_quiz_a_new_vlan_must_hold_at_least_working, needed),
            expectedAnswers = listOf("/$bestPrefix", "$bestPrefix", bestMask),
            inputHint = AppText.get(R.string.subnet_quiz_prefix_n_or_a_mask_of_4_octets),
            postMortem = AppText.get(R.string.subnet_quiz_the_mask_gives_usable_host_addresses_2_2, bestPrefix, bestMask, usable, 32 - bestPrefix, needed),
            standardRef = "VLSM • RFC 1878"
        )
    }

    private fun generateExactWildcardInput(rng: Random, idx: Int): ChallengeQuestion {
        val prefix = rng.nextInt(22, 29)
        val res = calc.calculate("10.10.0.0", prefix)
        return ChallengeQuestion(
            id = "gen_wc_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.EXACT_INPUT,
            title = AppText.get(R.string.subnet_quiz_calculate_the_wildcard_mask_for_an_acl),
            scenario = AppText.get(R.string.subnet_quiz_you_are_configuring_an_ospf_network, prefix),
            cliOutput = "router ospf 1\n  network 10.10.0.0 <WILDCARD> area 0",
            expectedAnswers = listOf(res.wildcardMask),
            inputHint = AppText.get(R.string.subnet_quiz_four_octets_separated_by_dots),
            postMortem = AppText.get(R.string.subnet_quiz_a_wildcard_mask_is_the_bitwise_inverse_of, res.subnetMask, res.wildcardMask),
            standardRef = "OSPF / ACL Wildcard"
        )
    }

    private fun generateWildcardPairsQuestion(rng: Random, idx: Int): ChallengeQuestion {
        val prefixes = listOf(22, 24, 25, 26, 27, 28, 29).shuffled(rng).take(4)
        val pairs = prefixes.map { p ->
            val res = calc.calculate("10.0.0.0", p)
            "/$p (${res.subnetMask})" to res.wildcardMask
        }
        return ChallengeQuestion(
            id = "gen_wc_pairs_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = 2,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = AppText.get(R.string.subnet_quiz_match_cidr_prefixes_with_wildcard_masks),
            scenario = AppText.get(R.string.subnet_quiz_connect_each_subnet_prefix_on_the_left),
            matchPairs = pairs,
            postMortem = AppText.get(R.string.subnet_quiz_a_wildcard_mask_is_found_by_inversion_255),
            standardRef = "CIDR & OSPF Wildcard"
        )
    }

    private fun generatePrefixHostsPairsQuestion(rng: Random, idx: Int): ChallengeQuestion {
        val prefixes = listOf(24, 25, 26, 27, 28, 29, 30).shuffled(rng).take(4)
        val pairs = prefixes.map { p ->
            val usable = calc.calculate("192.168.1.0", p).usableHosts
            "/$p" to AppText.get(R.string.subnet_quiz_hosts, usable)
        }
        return ChallengeQuestion(
            id = "gen_hosts_pairs_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = AppText.get(R.string.subnet_quiz_capacity_of_cidr_subnets),
            scenario = AppText.get(R.string.subnet_quiz_match_each_cidr_prefix_length_with_the),
            matchPairs = pairs,
            postMortem = AppText.get(R.string.subnet_quiz_the_formula_for_usable_hosts_in_a_standard),
            standardRef = "RFC 4632 • CIDR"
        )
    }
}
