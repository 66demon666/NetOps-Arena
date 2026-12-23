package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.PacketBuilder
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
        val bad = scenario.copy(distractors = emptyList(), layers = scenario.layers.take(1))
        val problems = PacketScenarioGuard.problems(bad)
        assertTrue(problems.any { "2-7 layers" in it })
        assertTrue(problems.any { "distractor" in it })
    }

    private fun typed(id: String, correct: String) = f(id, correct)

    private fun withTcp(vararg fields: BuilderField, spec: List<String>) = PacketScenarioGuard.repair(
        scenario.copy(layers = scenario.layers.map { if (it.id == "tcp") it.copy(fields = fields.toList()) else it }, spec = spec)
    )

    @Test
    fun aTypedValueMustBeFoundInTheSpec() {
        fun task(port: String, spec: String) = withTcp(typed("sport", port), spec = listOf(spec))
        assertEquals(1, task("51514", "The client uses port 51514").spec.size)
        // The brief forgot the port, so the code adds it.
        val added = task("51514", "The client is 10.0.0.5")
        assertTrue(added.spec.last().contains("51514"))
        assertEquals(emptyList<String>(), PacketScenarioGuard.problems(added))
        assertTrue(PacketScenarioGuard.problems(added.copy(spec = emptyList())).single().contains("not in the spec"))
        assertTrue(PacketScenarioGuard.problems(task("515140", "The client uses port 515140")).single().contains("not a valid value"))
        // Flags are knowledge: they are switched on, not copied.
        assertTrue(PacketScenarioGuard.problems(withTcp(typed("flags", "SYN, ACK"), spec = listOf("x"))).isEmpty())
    }

    @Test
    fun aSpecMayNotAskForACellThatIsNotChecked() {
        val spec = listOf("TTL 10")
        assertTrue(PacketScenarioGuard.problems(withTcp(typed("flags", "SYN"), spec = spec)).single().contains("ttl"))
    }

    @Test
    fun aPortNamedInTheSpecWinsOverTheWellKnownOne() {
        val s = withTcp(typed("dport", "8080"), spec = listOf("The server listens on 8080"))
        assertEquals("8080", s.layers.first { it.id == "tcp" }.fields[0].correct)
        val silent = withTcp(typed("dport", "8080"), spec = listOf("A web server"))
        assertEquals("80", silent.layers.first { it.id == "tcp" }.fields[0].correct)
    }

    @Test
    fun aTunnelMayRepeatAHeader() {
        fun eth(name: String) = BuilderLayer("eth", name, "r", listOf(f("ethertype", "0x86DD", "0x0800", "0x86DD", "0x0806")))
        val s = PacketScenarioGuard.repair(scenario.copy(layers = listOf(
            eth("Outer Ethernet"), BuilderLayer("ip4", "IPv4", "r"), BuilderLayer("udp", "UDP", "r", listOf(typed("dport", "8472"))),
            BuilderLayer("vxlan", "VXLAN", "r"), eth("Inner Ethernet"), BuilderLayer("arp", "ARP", "r")
        ), distractors = listOf(BuilderLayer("tcp", "TCP", "", whyNotRu = "no"))))
        assertEquals(emptyList<String>(), PacketScenarioGuard.problems(s))
        assertEquals(listOf("eth", "ip4", "udp", "vxlan", "eth_2", "arp"), s.layers.map { it.id })
        assertEquals("0x0806", s.layers[4].fields[0].correct)
        assertEquals("4789", s.layers[2].fields[0].correct)
        assertTrue(PacketBuilder.cells(s).any { it.key == "eth_2.dst" })
    }

    @Test
    fun aTaskSavedBeforeBriefsExistedStillOpens() {
        val old = PacketScenarioCodec.encode(PacketScenarioGuard.repair(scenario)).apply { remove("spec") }
        val s = PacketScenarioCodec.decode(old)!!
        assertEquals(emptyList<String>(), s.spec)
        val answers = s.layers.flatMap { l -> l.fields.map { "${l.id}.${it.id}" to it.correct } }.toMap()
        assertTrue(PacketBuilder.solved(s, answers))
    }

    @Test
    fun coachIsToldAboutUsualValues() {
        val s = PacketScenarioGuard.repair(scenario.copy(layers = scenario.layers.map {
            if (it.id == "ip4") it.copy(fields = it.fields + typed("ttl", "5")) else it
        }, spec = listOf("TTL 5")))
        val prompt = PacketBuilderAi.coachPrompt(s, PacketBuilderProgress(s.layers.map { it.id }, true, mapOf("ip4.dscp" to "46")), hint = true)
        assertTrue(prompt.contains("TTL: wrong (left at the usual value 64)"))
        assertTrue(prompt.contains("DSCP: changed to 46 for no reason"))
        assertTrue(prompt.contains("- TTL 5"))
    }

    @Test
    fun codecRoundTrips() {
        val back = PacketScenarioCodec.decodeAll(PacketScenarioCodec.encodeAll(listOf(scenario))).single()
        assertEquals(scenario, back)
        val withSpec = scenario.copy(spec = listOf("a", "b"))
        assertEquals(withSpec, PacketScenarioCodec.decodeAll(PacketScenarioCodec.encodeAll(listOf(withSpec))).single())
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
