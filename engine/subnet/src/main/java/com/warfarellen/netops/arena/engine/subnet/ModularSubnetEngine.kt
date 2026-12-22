package com.warfarellen.netops.arena.engine.subnet

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.SubnetCalculation

class ModularSubnetEngine(
    private val calculator: IpCidrCalculator = IpCidrCalculator(),
    private val quizGenerator: SubnetQuizGenerator = SubnetQuizGenerator(calculator)
) : SubnetEngineContract {

    override fun parseIpToInt(ip: String): Int? = calculator.parseIpToInt(ip)

    override fun intToIp(value: Int): String = calculator.intToIp(value)

    override fun intToBinaryOctets(value: Int): List<String> = calculator.intToBinaryOctets(value)

    override fun prefixToMaskInt(prefix: Int): Int = calculator.prefixToMaskInt(prefix)

    override fun calculate(ipText: String, prefix: Int): SubnetCalculation =
        calculator.calculate(ipText, prefix)

    override fun summarizeCidrs(cidrs: List<Pair<String, Int>>): String =
        calculator.summarizeCidrs(cidrs)

    override fun generateSubnetBlitzSession(
        count: Int,
        difficulty: QuizDifficulty,
        seed: Long
    ): List<ChallengeQuestion> = quizGenerator.generateSession(count, difficulty, seed)
}
