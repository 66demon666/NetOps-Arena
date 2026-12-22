package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.PacketScenario
import com.warfarellen.netops.arena.model.PacketScenarioCodec
import com.warfarellen.netops.arena.model.PacketScenarioGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketBuilderAiTest {
    private fun f(id: String, correct: String, vararg opts: String) = BuilderField(id, id, opts.toList(), correct, "why")
    private val scenario = PacketScenario(
        "s", "T", "Task",
        layers = listOf(
            // The model got EtherType, protocol and port wrong; code must fix them.
            BuilderLayer("eth", "Ethernet II", "r", listOf(f("ethertype", "0x86DD", "0x0800", "0x86DD", "0x0806"))),
            BuilderLayer("ip4", "IPv4", "r", listOf(f("protocol", "17", "1", "6", "17"))),
            BuilderLayer("tcp", "TCP", "r", listOf(f("dport", "8080", "80", "443", "8080"))),
            BuilderLayer("http", "HTTP", "r")
        ),
        distractors = listOf(BuilderLayer("udp", "UDP", "", whyNotRu = "no"))
    )

    @Test
    fun codeOverridesModelFacts() {
        val fixed = PacketScenarioGuard.repair(scenario)
        fun correct(layer: String, field: String) = fixed.layers.first { it.id == layer }.fields.first { it.id == field }
        assertEquals("0x0800", correct("eth", "ethertype").correct)
        assertEquals("6", correct("ip4", "protocol").correct)
        assertEquals("80", correct("tcp", "dport").correct)
        fixed.layers.flatMap { it.fields }.forEach { assertTrue(it.correct in it.options) }
        assertTrue(PacketScenarioGuard.problems(fixed).isEmpty())
    }

    @Test
    fun structuralProblemsAreReported() {
        val bad = scenario.copy(distractors = emptyList(), layers = scenario.layers.take(2))
        val problems = PacketScenarioGuard.problems(bad)
        assertTrue(problems.any { "3-7 layers" in it })
        assertTrue(problems.any { "distractor" in it })
    }

    @Test
    fun codecRoundTrips() {
        val back = PacketScenarioCodec.decodeAll(PacketScenarioCodec.encodeAll(listOf(scenario))).single()
        assertEquals(scenario, back)
    }

    @Test
    fun parseAssignsAFreshIdAndRepairs() {
        val raw = PacketScenarioCodec.encode(scenario).toString()
        val s = PacketBuilderAi.parseScenario(raw)
        assertTrue(s.id.startsWith("ai_"))
        assertEquals("0x0800", s.layers[0].fields[0].correct)
    }

    @Test
    fun hintPromptHasVerdictsButNoAnswers() {
        val fixed = PacketScenarioGuard.repair(scenario)
        val progress = PacketBuilderProgress(listOf("eth", "tcp", "udp"), orderLocked = false, answers = emptyMap())
        val prompt = PacketBuilderAi.coachPrompt(fixed, progress, hint = true)
        assertTrue(prompt.contains("wrong place at positions 2"))
        assertTrue(prompt.contains("do not belong: UDP"))
        assertFalse("hint must not carry the solution", prompt.contains("Reference solution"))
        assertFalse(prompt.contains("0x0800"))
        val explain = PacketBuilderAi.coachPrompt(fixed, progress.copy(orderLocked = true), hint = false)
        assertTrue(explain.contains("Reference solution"))
        assertTrue(explain.contains("not set"))
    }

    @Test
    fun anHttpTaskIsNotAcceptedForADhcpRequest() {
        assertTrue(PacketBuilderAi.requestProblem("добавь DHCP пакеты", scenario)!!.contains("DHCP"))
        assertEquals(null, PacketBuilderAi.requestProblem("HTTP", scenario))
        // DHCP mentioned only as a distractor is still not a DHCP task.
        val decoy = scenario.copy(distractors = listOf(BuilderLayer("dhcp", "DHCP", "", whyNotRu = "no")))
        assertTrue(PacketBuilderAi.requestProblem("DHCP", decoy) != null)
    }

    @Test
    fun dhcpToTheClientKeepsPort68() {
        fun port(correct: String) = PacketScenarioGuard.repair(scenario.copy(layers = listOf(
            BuilderLayer("udp", "UDP", "r", listOf(f("dport", correct, "67", "68", "53"))), BuilderLayer("dhcp", "DHCP", "r")
        ))).layers[0].fields[0].correct
        assertEquals("68", port("68"))
        assertEquals("67", port("53"))
    }

    @Test
    fun bareOpenButtonIsDroppedNextToCreate() {
        val r = AssistantAgent.parse("""{"reply":"ok","actions":[{"tool":"create_packet_task","args":{"request":"DHCP"}},{"tool":"open_packet_builder"}]}""")
        assertEquals(listOf("create_packet_task"), r.actions.map { it.tool })
    }
}
