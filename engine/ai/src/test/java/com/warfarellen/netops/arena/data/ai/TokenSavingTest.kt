package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What the app does itself instead of paying a model for it. */
@RunWith(AndroidJUnit4::class)
class TokenSavingTest {
    private val engine = ModularTopologyEngine()
    private val sent = mutableListOf<JSONObject>()

    private fun client(vararg answers: String): LiveNetworkSimulatorClient {
        val left = ArrayDeque(answers.toList())
        val http = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            sent += JSONObject(Buffer().also { chain.request().body!!.writeTo(it) }.readUtf8())
            val text = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", left.removeFirst())))).toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("m").body(text.toResponseBody("application/json".toMediaType())).build()
        }).build()
        return LiveNetworkSimulatorClient(engine, ModularSubnetEngine(), LlmHttp(http, 1, 1L, { }))
    }

    private fun config(model: String = "o-test") = AiConfig(AiProvider.OPENAI_COMPATIBLE, "key", model, "https://api.example.com/v1")

    private val graph: TopologyGraph = engine.parseGraphObject(JSONObject("""{"nodes":[
        {"id":"c1","label":"Client","type":"CLIENT","x":0.1,"y":0.5,"config":{"managementIp":"10.0.0.5/24","mtu":1500}},
        {"id":"r1","label":"R1","type":"ROUTER","x":0.7,"y":0.4,"status":"SUSPECT","config":{"bgpAsn":65010,"mtu":1500}}],
        "links":[{"id":"l1","from":"c1","to":"r1","cost":20,"status":"UP"}]}"""))
    private val hops = listOf(TopologyHop("Client", "10.0.0.5", HopStatus.OK), TopologyHop("R1", "AS65010", HopStatus.SUSPECT))
    private val opening = listOf(SimTurnMessage("user", "go"), SimTurnMessage("model", """{"terminalOutput":"boot","hiddenState":{"rootCause":"mtu"}}"""))

    private fun turn(command: String, output: String) = listOf(SimTurnMessage("user", command), SimTurnMessage("model", """{"terminalOutput":"$output","changes":{}}"""))

    private fun step(client: LiveNetworkSimulatorClient, history: List<SimTurnMessage>, command: String) = runBlocking {
        client.stepSimulation(config(), QuizDifficulty.L1_NOC, "MTU", "", history, command, graph = graph, hops = hops).getOrThrow()
    }

    private fun messages(i: Int) = sent[i].getJSONArray("messages").let { m -> (0 until m.length()).map { m.getJSONObject(it).getString("content") } }

    @Test
    fun `only the named fields of the diagram change`() {
        val p = step(client("""{"terminalOutput":"ok","changes":{"nodes":[{"id":"r1","status":"FAIL","config":{"mtu":1400}},{"id":"ghost","status":"FAIL"}],"links":[{"id":"l1","status":"DOWN"}]}}"""), opening, "show interfaces")
        val r1 = p.topologyGraph!!.nodes.single { it.id == "r1" }
        assertEquals(2, p.topologyGraph!!.nodes.size)
        assertEquals(HopStatus.FAIL, r1.status)
        assertEquals(1400, r1.config.mtu)
        assertEquals(65010, r1.config.bgpAsn)
        assertEquals(0.7f, r1.x, 0.01f)
        assertEquals(TopologyLinkStatus.DOWN to 20, p.topologyGraph!!.links.single().let { it.status to it.cost })
        assertEquals(listOf(HopStatus.OK, HopStatus.FAIL), p.topologyHops.map { it.status })
        assertEquals("", p.incidentTitle)
    }

    @Test
    fun `a solved incident leaves a healthy diagram`() {
        val p = step(client("""{"terminalOutput":"done","changes":{},"incidentResolved":true}""", """{"fixed":true}"""), opening, "ip link set eth0 mtu 1400")
        assertTrue(p.incidentResolved && p.topologyGraph!!.nodes.all { it.status == HopStatus.OK } && p.topologyHops.all { it.status == HopStatus.OK })
    }

    @Test
    fun `every request starts with the whole previous one`() {
        val c = client("""{"terminalOutput":"a","changes":{}}""", """{"terminalOutput":"b","changes":{}}""")
        val first = step(c, opening, "show ip route")
        step(c, opening + SimTurnMessage("user", "show ip route") + SimTurnMessage("model", first.rawModelText), "ping 10.0.0.5")
        assertEquals(messages(0), messages(1).take(messages(0).size))
    }

    @Test
    fun `a long talk keeps the fixes and the diagram`() {
        val history = opening + turn("ip link set eth0 mtu 1400", "ok") + (1..20).flatMap { turn("show ip route $it", "r") }
        step(client("""{"terminalOutput":"a"}"""), history, "ping 10.0.0.5")
        val last = messages(0).last()
        assertTrue(last.startsWith("ping 10.0.0.5") && "- ip link set eth0 mtu 1400" in last && "\"bgpAsn\"" in last)
    }

    @Test
    fun `a read command is not asked twice until something changes`() {
        val c = client()
        val history = opening + turn("show ip route", "R") + turn("ping 10.0.0.1", "P")
        assertEquals("R", c.repeatedStep(history, "show  ip route ")!!.terminalOutput)
        assertNull(c.repeatedStep(history, "show ip bgp"))
        assertNull("a change came in between", c.repeatedStep(history + turn("ip link set eth0 mtu 1400", "ok"), "show ip route"))
        assertNull("not known to be harmless", c.repeatedStep(history + turn("reboot", "ok"), "show ip route"))
        assertNull(c.repeatedStep(opening + turn("clear counters", "ok") + turn("clear counters", "ok"), "clear counters"))
        assertNull(c.repeatedStep(opening + turn("why?", "ok"), "why?"))
        assertEquals(0, sent.size)
    }

    @Test
    fun `a model that thinks long by itself is kept short, others are left alone`() {
        assertEquals(ReasoningChoice.Level(ReasoningEffort.LOW), config("deepseek-v4-pro").let { it.reasoningSupport.fit(it.reasoning) })
        assertEquals(ReasoningChoice.Level(ReasoningEffort.HIGH), config("deepseek-v4-pro").reasoningSupport.fit(AiReasoning(effort = ReasoningEffort.HIGH)))
        assertEquals(ReasoningChoice.ModelDefault, config("gemini-3.5-flash").let { it.reasoningSupport.fit(it.reasoning) })
        assertEquals(ReasoningChoice.Off, config("deepseek-v4-pro").withoutThinking().let { it.reasoningSupport.fit(it.reasoning) })
        assertEquals(config("my-own-model"), config("my-own-model").withoutThinking())
    }

    @Test
    fun `rfc numbers are checked by the app`() {
        fun right(s: String) = (RfcIndex.check(s) as RfcIndex.Check.Right).source
        assertEquals("RFC 2328: OSPF Version 2", right("RFC 2328"))
        assertEquals("RFC 2328: OSPF Version 2", right("RFC 2328 - Open Shortest Path First (ietf.org)"))
        assertEquals("RFC 2328: OSPF Version 2", right("RFC2328, протокол OSPF"))
        assertEquals("RFC 9293 — Transmission Control Protocol (TCP), section 3.5", right("RFC 9293 — Transmission Control Protocol (TCP), section 3.5"))
        assertEquals(RfcIndex.Check.Wrong, RfcIndex.check("RFC 10000: OSPF"))
        assertTrue((RfcIndex.check("RFC 2328: DHCP relay") as RfcIndex.Check.Unknown).source.contains("OSPF Version 2"))
        listOf("Cisco IOS XE Routing Guide", "RFC 99999: Future").forEach { assertEquals(RfcIndex.Check.Unknown(it), RfcIndex.check(it)) }
        assertNotNull(RfcIndex.title(791))
    }

    @Test
    fun `corrections go exactly where the reviewer points`() {
        val writer = LessonWriter(client())
        fun fix(wrong: String, right: String) = JSONObject().put("wrong", wrong).put("right", right)
        val text = "Hello every 10 s.\n\nDead is 30 s. Dead matters."
        assertEquals("Hello every 10 s.\n\nDead is 40 s. Dead matters.", writer.corrected(text, listOf(fix("Dead is 30 s", "Dead is 40 s"))))
        assertEquals("a lost line break does not matter", "Hello. Dead matters.", writer.corrected(text, listOf(fix("Hello every 10 s. Dead is 30 s.", "Hello."))))
        assertEquals("ambiguous, absent and empty ones are skipped", text, writer.corrected(text, listOf(fix("Dead", "X"), fix("BGP", "X"), fix("", "X"))))
        assertEquals("$1 costs", writer.corrected("a costs", listOf(fix("a", "$1"))))
    }

    @Test
    fun `the assistant sees the saved models before it proposes settings`() {
        val blind = """{"reply":"ok","actions":[{"tool":"set_ai_settings","label":"x","args":{"changes":[{"activities":["ALL"],"model":"best"}]}}]}"""
        val informed = """{"reply":"done","actions":[{"tool":"set_ai_settings","label":"x","args":{"changes":[{"activities":["ALL"],"model":"id1"}]}}]}"""
        val asks = """{"lookups":[{"tool":"get_settings"},{"tool":"get_lesson"}]}"""
        listOf(blind, asks).forEach { first ->
            sent.clear()
            val asked = mutableListOf<String>()
            val r = runBlocking { AssistantAgent(client(first, informed)).reply(config(), listOf(SimTurnMessage("user", "tune")), "{}", "") { tool, _ -> asked += tool; "MODELS id1" } }.getOrThrow()
            assertEquals("done", r.text)
            assertEquals("only the settings are free to ask at this depth", listOf("get_settings"), asked)
            assertTrue("MODELS id1" in messages(1).last())
        }
        sent.clear()
        runBlocking { AssistantAgent(client("""{"reply":"hi"}""")).reply(config(), listOf(SimTurnMessage("user", "hi")), "{}", "") { _, _ -> "" } }.getOrThrow()
        assertEquals("an ordinary answer takes one request", 1, sent.size)
    }
}
