package com.warfarellen.netops.arena

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import com.warfarellen.netops.arena.data.ai.LiveNetworkSimulatorClient
import com.warfarellen.netops.arena.data.content.ChallengeBank
import com.warfarellen.netops.arena.data.content.TheoryBank
import com.warfarellen.netops.arena.data.content.TopicMapBank
import com.warfarellen.netops.arena.data.content.TopologyChallengeBank
import com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.engine.anatomy.ProtocolLabCodec
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.SubnetEngine
import com.warfarellen.netops.arena.model.TopologyEngine
import com.warfarellen.netops.arena.model.TopologyNodeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SubnetEngineTest {

    @Test
    fun `cidr calculation slash 26 is accurate`() {
        val calc = SubnetEngine.calculate("10.24.18.67", 26)
        assertTrue(calc.isValid)
        assertEquals("10.24.18.64", calc.networkAddress)
        assertEquals("10.24.18.127", calc.broadcastAddress)
        assertEquals("255.255.255.192", calc.subnetMask)
        assertEquals("0.0.0.63", calc.wildcardMask)
        assertEquals("10.24.18.65", calc.firstHost)
        assertEquals("10.24.18.126", calc.lastHost)
        assertEquals(62L, calc.usableHosts)
    }

    @Test
    fun `rfc 3021 slash 31 point to point yields 2 usable hosts`() {
        val calc = SubnetEngine.calculate("172.16.0.1", 31)
        assertTrue(calc.isValid)
        assertEquals("172.16.0.0", calc.networkAddress)
        assertEquals("172.16.0.1", calc.broadcastAddress)
        assertEquals(2L, calc.usableHosts)
    }

    @Test
    fun `invalid ip returns invalid calculation`() {
        val calc = SubnetEngine.calculate("999.10.0.1", 24)
        assertFalse(calc.isValid)
    }

    @Test
    fun `cidr route summarization produces exact minimal supernet`() {
        val summary = SubnetEngine.summarizeCidrs(
            listOf(
                "172.20.32.0" to 22,
                "172.20.36.0" to 22,
                "172.20.40.0" to 22,
                "172.20.44.0" to 22
            )
        )
        assertEquals("172.20.32.0/20", summary)
    }

    @Test
    fun `procedural subnet blitz generates zero choice questions across all difficulties`() {
        QuizDifficulty.entries.forEach { diff ->
            val questions = SubnetEngine.generateSubnetBlitzSession(
                count = 6,
                difficulty = diff,
                seed = 42L
            )
            assertEquals(6, questions.size)
            questions.forEach { q ->
                assertTrue(
                    "Only EXACT_INPUT or MATCH_PAIRS allowed on ${q.id}",
                    q.challengeType == ChallengeType.EXACT_INPUT || q.challengeType == ChallengeType.MATCH_PAIRS
                )
                if (q.challengeType == ChallengeType.EXACT_INPUT) {
                    assertTrue("Expected non-empty answers for ${q.id}", q.expectedAnswers.isNotEmpty())
                } else {
                    assertTrue("Expected >= 2 match pairs for ${q.id}", q.matchPairs.size >= 2)
                }
            }
        }
    }

    @Test
    fun `curated and hardcore challenge banks have zero choice questions and valid type invariants`() {
        val ids = ChallengeBank.allQuestions.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        val validTopicIds = TopicMapBank.topics.map { it.id }.toSet()

        ChallengeBank.allQuestions.forEach { q ->
            assertTrue("Unknown topicId ${q.topicId} on ${q.id}", q.topicId in validTopicIds)
            when (q.challengeType) {
                ChallengeType.EXACT_INPUT -> {
                    assertTrue("expectedAnswers empty on ${q.id}", q.expectedAnswers.isNotEmpty())
                }
                ChallengeType.ORDERED_SEQUENCE -> {
                    assertTrue("Need >=3 options on ${q.id}", q.options.size >= 3)
                    assertEquals(
                        "correctOrderIndices must be a permutation of option indices on ${q.id}",
                        q.options.indices.toSet(),
                        q.correctOrderIndices.toSet()
                    )
                    assertEquals(q.options.size, q.correctOrderIndices.size)
                }
                ChallengeType.MATCH_PAIRS -> {
                    assertTrue("Need >=2 pairs on ${q.id}", q.matchPairs.size >= 2)
                    assertTrue(
                        "Pairs must have non-blank left/right on ${q.id}",
                        q.matchPairs.all { it.first.isNotBlank() && it.second.isNotBlank() }
                    )
                }
                ChallengeType.TOPOLOGY_FAULT_TAP -> {
                    assertTrue("Need >=2 hops on ${q.id}", q.topologyHops.size >= 2)
                    assertTrue(
                        "faultHopIndex out of range on ${q.id}",
                        q.faultHopIndex in q.topologyHops.indices
                    )
                }
                ChallengeType.TOPOLOGY_BUILD -> {
                    val g = q.topologyGraph
                    val obj = q.topologyObjective
                    val minInitialNodes = if (obj?.allowAddNode == true) 2 else 3
                    assertTrue("Missing topologyGraph on ${q.id}", g != null && g.nodes.size >= minInitialNodes)
                    assertTrue("Missing topologyObjective on ${q.id}", obj != null)
                }
            }
        }

        TopicMapBank.topics.forEach { topic ->
            val count = ChallengeBank.questionsByTopic(topic.id).size
            assertTrue("Topic ${topic.id} has no questions", count >= 1)
        }

        assertTrue(ChallengeBank.questionsForMode(GameMode.HARDCORE_LAB).let { q -> q.size >= 20 && q.all { it.difficulty == 3 } })
        assertTrue(TopologyChallengeBank.topologyQuestions.size >= 10)
        assertTrue(ChallengeBank.questionsForMode(GameMode.TOPOLOGY_LAB).size >= 10)
    }

    @Test
    fun `protocol header bank blueprints and packet challenges are internally consistent`() {
        val protocols = com.warfarellen.netops.arena.data.content.ProtocolHeaderBank.protocols
        assertTrue("Expected at least 6 protocols", protocols.size >= 6)

        protocols.forEach { proto ->
            assertTrue("${proto.id} needs sampleBytes", proto.sampleBytes.isNotEmpty())
            assertTrue("${proto.id} needs rows", proto.rows.isNotEmpty())
            assertTrue("${proto.id} needs challenges", proto.challenges.isNotEmpty())

            proto.rows.flatMap { it.fields }.forEach { field ->
                if (!field.byteIndices.isEmpty()) {
                    assertTrue(
                        "byteIndices out of range for ${proto.id}.${field.id}",
                        field.byteIndices.first >= 0 && field.byteIndices.last < proto.sampleBytes.size
                    )
                }
            }

            proto.challenges.forEach { ch ->
                when (ch.kind) {
                    com.warfarellen.netops.arena.model.PacketChallengeKind.TAP_FIELD -> {
                        val field = ch.targetFieldId?.let { proto.findField(it) }
                        assertTrue("Missing targetFieldId on ${ch.id}", field != null)
                    }
                    com.warfarellen.netops.arena.model.PacketChallengeKind.DECODE_HEX -> {
                        assertTrue("Empty expectedAnswers on ${ch.id}", ch.expectedAnswers.isNotEmpty())
                    }
                    com.warfarellen.netops.arena.model.PacketChallengeKind.FLIP_BITS -> {
                        assertEquals("Expected 8 bit labels on ${ch.id}", 8, ch.bitLabels.size)
                        assertTrue("Invalid targetBitMask on ${ch.id}", ch.targetBitMask in 1..255)
                    }
                }
            }
        }
    }

    @Test
    fun `field manual covers all built-in topics and every article has primary sources`() {
        val articles = com.warfarellen.netops.arena.data.content.FieldManualBank.articles
        val engines = com.warfarellen.netops.arena.engine.NetOpsEngines()
        assertTrue(articles.size >= TopicMapBank.topics.size)
        articles.forEach { article ->
            assertTrue("Article ${article.id} missing primary sources", article.sources.isNotEmpty())
            assertTrue("Article ${article.id} missing keyPoints", article.keyPoints.isNotEmpty())
            val scenId = article.anatomyScenarioId
            if (!scenId.isNullOrBlank()) {
                assertTrue(
                    "Unknown anatomyScenarioId $scenId on ${article.id}",
                    engines.anatomy.findScenarioById(scenId) != null
                )
            }
        }
        val coveredTopicIds = articles.mapNotNull { it.topicId }.toSet()
        TopicMapBank.topics.forEach { topic ->
            assertTrue("Topic ${topic.id} missing FieldManualBank article", topic.id in coveredTopicIds)
        }
    }

    @Test
    fun `topology engine evaluates paths cycles n1 redundancy and device configs`() {
        // Every curated topology challenge must start UNSOLVED before player action
        TopologyChallengeBank.topologyQuestions.forEach { q ->
            val g = q.topologyGraph!!
            val obj = q.topologyObjective!!
            val initialEval = TopologyEngine.evaluateObjective(g, obj)
            assertFalse("Topology challenge ${q.id} should not start already solved", initialEval.passed)
        }

        // Verify solving STP Root Bridge & loop task using device configs
        val stpCfgTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_cfg_stp_root_and_loop" }
        var stpCfgFixed = TopologyEngine.toggleLinkStatus(stpCfgTask.topologyGraph!!, "l3")
        val coreCfg = stpCfgFixed.nodes.first { it.id == "sw_core" }.config.copy(stpPriority = 4096)
        val leaf2Cfg = stpCfgFixed.nodes.first { it.id == "sw_leaf2" }.config.copy(stpPriority = 32768)
        stpCfgFixed = TopologyEngine.updateNodeConfig(stpCfgFixed, "sw_core", coreCfg)
        stpCfgFixed = TopologyEngine.updateNodeConfig(stpCfgFixed, "sw_leaf2", leaf2Cfg)
        assertTrue(TopologyEngine.evaluateObjective(stpCfgFixed, stpCfgTask.topologyObjective!!).passed)

        // Verify solving VXLAN MTU + adminUp + custom vni setting task
        val vxlanTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_cfg_vxlan_mtu" }
        var vxlanFixed = vxlanTask.topologyGraph!!
        val pe1Cfg = vxlanFixed.nodes.first { it.id == "pe1" }.config.copy(mtu = 9000)
        val pe2Cfg = vxlanFixed.nodes.first { it.id == "pe2" }.config.copy(
            adminUp = true,
            customSettings = mapOf("vni" to "10500")
        )
        vxlanFixed = TopologyEngine.updateNodeConfig(vxlanFixed, "pe1", pe1Cfg)
        vxlanFixed = TopologyEngine.updateNodeConfig(vxlanFixed, "pe2", pe2Cfg)
        assertTrue(TopologyEngine.evaluateObjective(vxlanFixed, vxlanTask.topologyObjective!!).passed)

        // Verify OSPF Area & BGP AS node config task evaluates properly
        val ospfTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_cfg_ospf_area_bgp_branch" }
        val ospfGraph = ospfTask.topologyGraph!!
        val ospfObjective = ospfTask.topologyObjective!!
        assertFalse(TopologyEngine.evaluateObjective(ospfGraph, ospfObjective).passed)
        var ospfFixed = TopologyEngine.toggleLinkStatus(ospfGraph, "l2")
        ospfFixed = TopologyEngine.updateNodeConfig(
            ospfFixed,
            "branch_rtr",
            ospfFixed.nodes.first { it.id == "branch_rtr" }.config.copy(ospfArea = 0, bgpAsn = 65020)
        )
        assertTrue(TopologyEngine.evaluateObjective(ospfFixed, ospfObjective).passed)

        // Verify solving Clos N+1 task
        val closTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_clos_n1_redundancy" }
        val closFixed = TopologyEngine.addLink(closTask.topologyGraph!!, "leaf1", "spine2")
        assertTrue(TopologyEngine.evaluateObjective(closFixed, closTask.topologyObjective!!).passed)

        // Verify solving DMZ Firewall bypass task (link + firewallPolicy config)
        val dmzTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_dmz_firewall_chokepoint" }
        var dmzFixed = TopologyEngine.toggleLinkStatus(dmzTask.topologyGraph!!, "l4")
        val fwCfg = dmzFixed.nodes.first { it.id == "fw" }.config.copy(firewallPolicy = "STRICT_DMZ")
        dmzFixed = TopologyEngine.updateNodeConfig(dmzFixed, "fw", fwCfg)
        assertTrue(TopologyEngine.evaluateObjective(dmzFixed, dmzTask.topologyObjective!!).passed)

        // Verify WireGuard forbidden direct link rejection vs hub connection
        val wgTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_wireguard_branch_hub" }
        val wgGraph = wgTask.topologyGraph!!
        val wgObjective = wgTask.topologyObjective!!
        val wgBypassAttempt = TopologyEngine.addLink(wgGraph, "branch", "hq_erp")
        assertFalse(TopologyEngine.evaluateObjective(wgBypassAttempt, wgObjective).passed)
        val wgProper = TopologyEngine.addLink(wgGraph, "branch", "wg_hub")
        assertTrue(TopologyEngine.evaluateObjective(wgProper, wgObjective).passed)

        // Verify greenfield build-from-scratch DMZ perimeter task (minNodeCountByType + TYPE:FIREWALL + ANY:FIREWALL)
        val dmzScratchTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_build_dmz_from_scratch" }
        var dmzScratchGraph = dmzScratchTask.topologyGraph!!
        val dmzScratchObj = dmzScratchTask.topologyObjective!!
        assertTrue(dmzScratchObj.describeRequirementsRu().isNotEmpty())
        assertFalse(TopologyEngine.evaluateObjective(dmzScratchGraph, dmzScratchObj).passed)
        dmzScratchGraph = TopologyEngine.addNode(dmzScratchGraph, "Edge-RTR", TopologyNodeType.ROUTER)
        val addedRtrId = dmzScratchGraph.nodes.last().id
        dmzScratchGraph = TopologyEngine.addNode(dmzScratchGraph, "NGFW-1", TopologyNodeType.FIREWALL)
        val addedFwId = dmzScratchGraph.nodes.last().id
        dmzScratchGraph = TopologyEngine.addLink(dmzScratchGraph, "wan_in", addedRtrId)
        dmzScratchGraph = TopologyEngine.addLink(dmzScratchGraph, addedRtrId, addedFwId)
        dmzScratchGraph = TopologyEngine.addLink(dmzScratchGraph, addedFwId, "fin_srv")
        // Still fails until firewallPolicy == STRICT_DMZ
        assertFalse(TopologyEngine.evaluateObjective(dmzScratchGraph, dmzScratchObj).passed)
        val fwNodeCfg = dmzScratchGraph.nodes.first { it.id == addedFwId }.config.copy(firewallPolicy = "STRICT_DMZ")
        dmzScratchGraph = TopologyEngine.updateNodeConfig(dmzScratchGraph, addedFwId, fwNodeCfg)
        assertTrue(TopologyEngine.evaluateObjective(dmzScratchGraph, dmzScratchObj).passed)

        // Verify greenfield dual-core N+1 Jumbo MTU fabric task (ALL:ROUTER >=9000 + minLinkDisjointPaths=2 + maxPathCost)
        val jumboScratchTask = TopologyChallengeBank.topologyQuestions.first { it.id == "topo_build_dual_core_jumbo_scratch" }
        var jumboGraph = jumboScratchTask.topologyGraph!!
        val jumboObj = jumboScratchTask.topologyObjective!!
        jumboGraph = TopologyEngine.addNode(jumboGraph, "Core-R1", TopologyNodeType.ROUTER)
        val r1Id = jumboGraph.nodes.last().id
        jumboGraph = TopologyEngine.addNode(jumboGraph, "Core-R2", TopologyNodeType.ROUTER)
        val r2Id = jumboGraph.nodes.last().id
        jumboGraph = TopologyEngine.addLink(jumboGraph, "app_n", r1Id)
        jumboGraph = TopologyEngine.addLink(jumboGraph, r1Id, "nvme_t")
        jumboGraph = TopologyEngine.addLink(jumboGraph, "app_n", r2Id)
        jumboGraph = TopologyEngine.addLink(jumboGraph, r2Id, "nvme_t")
        // Fails when only one router has MTU 9000 because selector is ALL:ROUTER
        jumboGraph = TopologyEngine.updateNodeConfig(
            jumboGraph,
            r1Id,
            jumboGraph.nodes.first { it.id == r1Id }.config.copy(mtu = 9000)
        )
        assertFalse(TopologyEngine.evaluateObjective(jumboGraph, jumboObj).passed)
        jumboGraph = TopologyEngine.updateNodeConfig(
            jumboGraph,
            r2Id,
            jumboGraph.nodes.first { it.id == r2Id }.config.copy(mtu = 9216)
        )
        assertTrue(TopologyEngine.evaluateObjective(jumboGraph, jumboObj).passed)
    }

    @Test
    fun `modular device anatomy engine validates detailed components, tables, and target tap checks`() {
        val engines = com.warfarellen.netops.arena.engine.NetOpsEngines()
        val allArchs = engines.anatomy.getAllArchitectures()
        assertEquals(3, allArchs.size)

        allArchs.forEach { arch ->
            val compIds = arch.components.map { it.id }.toSet()
            assertTrue("Architecture ${arch.type} must have >= 8 detailed components", compIds.size >= 8)
            arch.buses.forEach { bus ->
                assertTrue("Invalid bus fromId ${bus.fromId}", bus.fromId in compIds)
                assertTrue("Invalid bus toId ${bus.toId}", bus.toId in compIds)
            }
            arch.scenarios.forEach { scen ->
                assertTrue("Scenario ${scen.id} empty steps", scen.steps.isNotEmpty())
                assertTrue("Scenario ${scen.id} missing hardware tables", scen.hardwareTables.isNotEmpty())
                assertTrue(
                    "Invalid checkTargetComponentId ${scen.checkTargetComponentId} on ${scen.id}",
                    scen.checkTargetComponentId in compIds
                )
                scen.steps.forEach { step ->
                    assertTrue("Step references unknown component ${step.componentId}", step.componentId in compIds)
                }
            }
        }

        // Verify Router CEF Fast Path bypasses CPU while ARP Incomplete punts to CPU
        val routerArch = engines.anatomy.getArchitecture(com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType.ROUTER_L3)
        val fastPath = routerArch.scenarios.first { it.id == "rtr_cef_fast" }
        val fastSummary = engines.anatomy.summarizeStep(routerArch, fastPath, fastPath.steps.lastIndex)
        assertFalse("CEF Fast Path must bypass Control Plane CPU", fastSummary.usesControlPlaneCpu)

        val arpPunt = routerArch.scenarios.first { it.id == "rtr_arp_punt" }
        val puntSummary = engines.anatomy.summarizeStep(routerArch, arpPunt, arpPunt.steps.lastIndex)
        assertTrue("ARP Incomplete scenario must punt to Control Plane CPU", puntSummary.usesControlPlaneCpu)
    }

    @Test
    fun `ai quiz mode templates and device configs preserve zero choice and cloud-only policies`() {
        assertEquals(1.0f, GameMode.AI_QUIZ.xpMultiplier, 0.01f)
        val prompt = CurriculumTransfer.buildExternalAiPromptTemplate("EVPN VXLAN", "OVERLAY_CLOUD")
        assertTrue(prompt.contains("EXACT_INPUT"))
        assertTrue(prompt.contains("MATCH_PAIRS"))
        assertTrue(prompt.contains("ORDERED_SEQUENCE"))
        assertFalse(prompt.contains("SINGLE_CHOICE"))
        assertFalse(prompt.contains("MULTI_SELECT"))

        val topoPrompt = com.warfarellen.netops.arena.data.ai.AiPrompt.TOPOLOGY_DRAW.text("request" to "Dual-ISP Edge")
        assertTrue(topoPrompt.contains("managementIp"))
        assertTrue(topoPrompt.contains("firewallPolicy"))
        assertTrue(topoPrompt.contains("customSettings"))
    }

    @Test
    fun `question banks do not leak answers via suspect hop badges or input hints`() {
        val allQuestions = ChallengeBank.allQuestions
        allQuestions.filter { it.challengeType == ChallengeType.TOPOLOGY_FAULT_TAP }.forEach { q ->
            val suspectCount = q.topologyHops.count { it.status == com.warfarellen.netops.arena.model.HopStatus.SUSPECT }
            assertEquals(
                "TOPOLOGY_FAULT_TAP ${q.id} must not highlight only the faulty hop with SUSPECT",
                0,
                suspectCount
            )
        }
        allQuestions.filter { it.challengeType == ChallengeType.EXACT_INPUT }.forEach { q ->
            val hint = q.inputHint.lowercase().trim()
            if (hint.isNotBlank()) {
                q.expectedAnswers.forEach { ans ->
                    val normalizedAns = ans.lowercase().trim()
                    if (normalizedAns.length >= 3) {
                        assertFalse(
                            "inputHint '${q.inputHint}' leaks expected answer '$ans' on ${q.id}",
                            hint == normalizedAns || hint.contains("($normalizedAns)")
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `theory bank covers device theory with unique ids and valid anatomy links`() {
        val engines = com.warfarellen.netops.arena.engine.NetOpsEngines()
        val theory = TheoryBank.articles
        assertTrue("TheoryBank should have >= 4 articles", theory.size >= 4)
        assertTrue(theory.all { it.section == ManualSection.THEORY_DEVICE })

        val combinedIds = (com.warfarellen.netops.arena.data.content.FieldManualBank.articles + theory).map { it.id }
        assertEquals("Manual + Theory article IDs must be unique", combinedIds.size, combinedIds.distinct().size)

        theory.forEach { article ->
            assertTrue("Theory article ${article.id} missing sources", article.sources.isNotEmpty())
            assertTrue("Theory article ${article.id} missing keyPoints", article.keyPoints.isNotEmpty())
            assertTrue("Theory article ${article.id} missing summary", article.summary.isNotBlank())
            val scenId = article.anatomyScenarioId
            if (!scenId.isNullOrBlank()) {
                assertTrue(
                    "Unknown anatomyScenarioId $scenId on ${article.id}",
                    engines.anatomy.findScenarioById(scenId) != null
                )
            }
        }
    }

    @Test
    fun `protocol header bank and manual sections meet domain and structure invariants`() {
        val protocols = com.warfarellen.netops.arena.data.content.ProtocolHeaderBank.protocols
        assertTrue("ProtocolHeaderBank must not be empty", protocols.size >= 4)
        assertEquals(protocols.size, protocols.map { it.id }.distinct().size)
        protocols.forEach { proto ->
            assertTrue("Protocol ${proto.id} missing sampleBytes", proto.sampleBytes.isNotEmpty())
            assertTrue("Protocol ${proto.id} missing header rows", proto.rows.isNotEmpty())
            assertTrue("Protocol ${proto.id} missing challenges", proto.challenges.isNotEmpty())
        }
        assertEquals(3, ManualSection.entries.size)
        assertTrue(ManualSection.entries.contains(ManualSection.THEORY_NETWORK))
        assertTrue(ManualSection.entries.contains(ManualSection.THEORY_DEVICE))
        assertTrue(ManualSection.entries.contains(ManualSection.GUIDE))
    }
}
