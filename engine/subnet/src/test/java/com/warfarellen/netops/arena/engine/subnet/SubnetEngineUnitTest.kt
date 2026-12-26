package com.warfarellen.netops.arena.engine.subnet

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.QuizDifficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SubnetEngineUnitTest {

    private val engine: SubnetEngineContract = ModularSubnetEngine()

    @Test
    fun `cidr calculation and summarization are accurate`() {
        val calc = engine.calculate("10.24.18.67", 26)
        assertTrue(calc.isValid)
        assertEquals("10.24.18.64", calc.networkAddress)
        assertEquals("10.24.18.127", calc.broadcastAddress)
        assertEquals("255.255.255.192", calc.subnetMask)
        assertEquals("0.0.0.63", calc.wildcardMask)
        assertEquals(62L, calc.usableHosts)

        assertEquals(
            "172.20.32.0/20",
            engine.summarizeCidrs(
                listOf(
                    "172.20.32.0" to 22,
                    "172.20.36.0" to 22,
                    "172.20.40.0" to 22,
                    "172.20.44.0" to 22
                )
            )
        )
    }

    @Test
    fun `generated subnet questions do not leak exact answers in hints`() {
        QuizDifficulty.entries.forEach { diff ->
            val questions = engine.generateSubnetBlitzSession(count = 6, difficulty = diff, seed = 99L)
            assertEquals(6, questions.size)
            questions.forEach { q ->
                assertTrue(q.challengeType == ChallengeType.EXACT_INPUT || q.challengeType == ChallengeType.MATCH_PAIRS)
                if (q.challengeType == ChallengeType.EXACT_INPUT) {
                    q.expectedAnswers.forEach { ans ->
                        assertFalse(
                            "inputHint must not contain expected answer '$ans' on ${q.id}",
                            q.inputHint.contains(ans, ignoreCase = true)
                        )
                    }
                    assertFalse("Hint must not leak /20", q.inputHint.contains("/20"))
                    assertFalse("Hint must not leak 0.0.", q.inputHint.contains("0.0."))
                }
            }
        }
    }

    @Test
    fun `summarization handles addresses above 128_0_0_0 unsigned`() {
        // Signed Int ordering would treat 192.168.x as lower than 10.x.
        assertEquals("0.0.0.0/0", engine.summarizeCidrs(listOf("10.0.0.0" to 24, "192.168.1.0" to 24)))
        assertEquals(
            "192.168.0.0/23",
            engine.summarizeCidrs(listOf("192.168.0.0" to 24, "192.168.1.0" to 24))
        )
    }

    @Test
    fun interfaceAddressIsAlwaysAssignable() {
        val calc = IpCidrCalculator()
        org.junit.Assert.assertEquals("10.1.1.9", calc.usableHostNear("10.1.1.8", 29))
        org.junit.Assert.assertEquals("10.1.1.14", calc.usableHostNear("10.1.1.15", 29))
        org.junit.Assert.assertEquals("10.1.1.10", calc.usableHostNear("10.1.1.10", 29))
        val onInterface = Regex("inet (\\S+)/(\\d+) brd")
        for (seed in 0L until 500L) SubnetQuizGenerator(calc).generateSession(5, seed = seed).forEach { q ->
            val m = onInterface.find(q.cliOutput.orEmpty()) ?: return@forEach
            val res = calc.calculate(m.groupValues[1], m.groupValues[2].toInt())
            org.junit.Assert.assertNotEquals(res.networkAddress, m.groupValues[1])
            org.junit.Assert.assertNotEquals(res.broadcastAddress, m.groupValues[1])
        }
    }

    @Test
    fun addressParsingAndNotes() {
        val calc = IpCidrCalculator()
        listOf("+1.2.3.4", "010.0.0.1", "1..2.3", "1.2.3").forEach { org.junit.Assert.assertNull(it, calc.parseIpToInt(it)) }
        org.junit.Assert.assertNotNull(calc.parseIpToInt("0.0.0.0"))
        mapOf("127.0.0.1" to "Loopback", "224.0.0.5" to "Multicast", "203.0.113.7" to "Documentation", "8.8.8.8" to "Public").forEach { (ip, note) ->
            org.junit.Assert.assertTrue(ip, calc.calculate(ip, 24).ipClassNote.contains(note))
        }
    }
}
