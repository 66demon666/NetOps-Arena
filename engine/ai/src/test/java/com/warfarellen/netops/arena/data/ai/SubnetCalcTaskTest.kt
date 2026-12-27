package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.ChallengeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SubnetCalcTaskTest {

    private val client = LiveNetworkSimulatorClient()

    private fun parse(vararg tasks: String) =
        client.parseAiQuizQuestions("""{"questions":[${tasks.joinToString(",")}]}""", "test")

    private fun calc(ask: String, ip: String = "10.24.18.67", prefix: Int = 26, extra: String = "") =
        """{"challengeType":"SUBNET_CALC","title":"t","scenario":"s","postMortem":"pm","ip":"$ip","prefix":$prefix,"ask":"$ask"$extra}"""

    @Test
    fun answersComeFromTheSubnetEngineNotFromTheModel() {
        // The model even tries to supply a wrong answer: it must be ignored.
        val q = parse(calc("BROADCAST", extra = ""","expectedAnswers":["1.2.3.4"]""")).getOrThrow().single()
        assertEquals(ChallengeType.EXACT_INPUT, q.challengeType)
        assertEquals(listOf("10.24.18.127"), q.expectedAnswers)
    }

    @Test
    fun coversAllAskKinds() {
        val expected = mapOf(
            "NETWORK" to "10.24.18.64", "FIRST_HOST" to "10.24.18.65", "LAST_HOST" to "10.24.18.126",
            "MASK" to "255.255.255.192", "WILDCARD" to "0.0.0.63", "HOSTS" to "62"
        )
        for ((ask, answer) in expected) {
            val q = parse(calc(ask)).getOrThrow().single()
            assertTrue("$ask: ${q.expectedAnswers}", answer in q.expectedAnswers)
        }
    }

    @Test
    fun invalidInputsAreDropped() {
        assertTrue(parse(calc("NETWORK", ip = "999.1.1.1")).isFailure)
        assertTrue(parse(calc("NETWORK", prefix = 40)).isFailure)
        assertTrue(parse(calc("SOMETHING")).isFailure)
    }
}
