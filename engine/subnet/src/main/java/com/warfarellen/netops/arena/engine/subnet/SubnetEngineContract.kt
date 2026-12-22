package com.warfarellen.netops.arena.engine.subnet

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.SubnetCalculation

/**
 * Modular contract for IPv4 CIDR calculation and procedural subnet challenge generation.
 */
interface SubnetEngineContract {
    fun parseIpToInt(ip: String): Int?
    fun intToIp(value: Int): String
    fun intToBinaryOctets(value: Int): List<String>
    fun prefixToMaskInt(prefix: Int): Int
    fun calculate(ipText: String, prefix: Int): SubnetCalculation
    fun summarizeCidrs(cidrs: List<Pair<String, Int>>): String

    fun generateSubnetBlitzSession(
        count: Int = 6,
        difficulty: QuizDifficulty = QuizDifficulty.ADAPTIVE,
        seed: Long = System.currentTimeMillis()
    ): List<ChallengeQuestion>
}
