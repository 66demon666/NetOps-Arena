package com.warfarellen.netops.arena.engine.subnet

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
            title = if (askNetwork) "Расчёт адреса сети (Network ID)" else "Расчёт Broadcast-адреса",
            scenario = if (askNetwork) {
                "На интерфейсе настроен адрес $ip/$prefix. Вычислите и введите точный адрес сети (Network ID)."
            } else {
                "Узел имеет IP $ip/$prefix. Вычислите и введите точный широковещательный (Broadcast) адрес подсети."
            },
            cliOutput = "ip -4 addr show dev eth1\n  inet $ip/$prefix brd <?> scope global eth1",
            expectedAnswers = listOf(expected, expectedWithPrefix),
            inputHint = "IPv4-адрес",
            postMortem = "Маска /$prefix (${res.subnetMask}) даёт диапазон ${res.networkAddress} – ${res.broadcastAddress}. Верный ответ: $expected (пригодно хостов: ${res.usableHosts}).",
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
            title = "Агрегация маршрутов (Route Summarization)",
            scenario = "Вы настраиваете BGP/OSPF summary-address на ABR для четырёх смежных подсетей. Введите минимальный суммарный префикс CIDR, точно покрывающий все четыре сети:",
            cliOutput = """
                $sub1/22
                $sub2/22
                $sub3/22
                $sub4/22
            """.trimIndent(),
            expectedAnswers = listOf(summary),
            inputHint = "Формат: a.b.c.d/len",
            postMortem = "Четыре смежных /22 блока (от .$blockStart до .${blockStart + 15} в 3-м октете) объединяются ровно в один префикс $summary.",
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
            scenario = "На роутер поступил пакет с Destination IP = $targetIp. Определите по таблице маршрутизации точный IP Next-Hop (via ...), через который будет переслан пакет:",
            cliOutput = "ip route show\n$tableText",
            expectedAnswers = listOf(correctGw),
            inputHint = "IPv4 Next-Hop",
            postMortem = "Адрес $targetIp попадает в 0.0.0.0/0, $base.0/24, $base.64/26 и $base.64/28 (диапазон .64–.79). По правилу Longest Prefix Match выбирается самая длинная маска /28 -> шлюз $correctGw.",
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
            title = "Подбор минимальной маски VLSM",
            scenario = "Для нового VLAN требуется разместить минимум $needed рабочих хостов (включая шлюз). Введите самую экономную маску подсети (в формате префикса или десятичной маски):",
            expectedAnswers = listOf("/$bestPrefix", "$bestPrefix", bestMask),
            inputHint = "Префикс /N или 4 октета маски",
            postMortem = "Маска `/$bestPrefix` ($bestMask) даёт $usable доступных хост-адресов (2^${32 - bestPrefix} - 2), чего достаточно для $needed узлов без лишнего расхода адресов.",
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
            title = "Расчёт Wildcard-маски для ACL / OSPF",
            scenario = "Вы настраиваете OSPF network statement для подсети /$prefix. Вычислите и введите точную wildcard-маску:",
            cliOutput = "router ospf 1\n  network 10.10.0.0 <WILDCARD> area 0",
            expectedAnswers = listOf(res.wildcardMask),
            inputHint = "Четыре октета через точку",
            postMortem = "Wildcard-маска является побитовой инверсией маски подсети: 255.255.255.255 − ${res.subnetMask} = ${res.wildcardMask}.",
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
            title = "Сопоставление CIDR и Wildcard-масок",
            scenario = "Соедините каждый префикс подсети слева с соответствующей ему Wildcard-маской для OSPF/ACL справа:",
            matchPairs = pairs,
            postMortem = "Wildcard-маска рассчитывается инверсией: 255.255.255.255 минус обычная маска подсети (или (размер блока - 1) в соответствующем октете).",
            standardRef = "CIDR & OSPF Wildcard"
        )
    }

    private fun generatePrefixHostsPairsQuestion(rng: Random, idx: Int): ChallengeQuestion {
        val prefixes = listOf(24, 25, 26, 27, 28, 29, 30).shuffled(rng).take(4)
        val pairs = prefixes.map { p ->
            val usable = calc.calculate("192.168.1.0", p).usableHosts
            "/$p" to "$usable хостов"
        }
        return ChallengeQuestion(
            id = "gen_hosts_pairs_${idx}_${rng.nextInt(10000)}",
            domain = NetworkDomain.SUBNETTING_IP,
            topicId = "top_cidr_vlsm",
            modeTag = GameMode.SUBNET_BLITZ,
            difficulty = 1,
            challengeType = ChallengeType.MATCH_PAIRS,
            title = "Ёмкость подсетей CIDR",
            scenario = "Сопоставьте каждую длину префикса CIDR с точным числом доступных хост-адресов (2^(32-N) - 2):",
            matchPairs = pairs,
            postMortem = "Формула доступных хостов в стандартной IPv4-подсети (кроме P2P /31 по RFC 3021): 2^(32 - prefix) - 2.",
            standardRef = "RFC 4632 • CIDR"
        )
    }
}
