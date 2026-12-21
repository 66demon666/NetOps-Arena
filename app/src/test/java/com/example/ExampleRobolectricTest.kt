package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.ai.LiveNetworkSimulatorClient
import com.example.model.HopStatus
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("NetOps Arena", appName)
    }

    @Test
    fun `live simulator parses fenced json payload accurately`() {
        val client = LiveNetworkSimulatorClient()
        val raw = """
            ```json
            {
              "incidentTitle": "INC-901: BGP Hold Expired",
              "alertSummary": "Потеря связности с ЦОД-2",
              "terminalOutput": "BGP state: Active",
              "networkEventNote": "R1 syslog",
              "topology": [
                {"label": "R1", "role": "BGP", "status": "FAIL"},
                {"label": "R2", "role": "Core", "status": "OK"}
              ],
              "suggestedCommands": ["show ip bgp summary"],
              "incidentResolved": false,
              "postMortemVerdict": ""
            }
            ```
        """.trimIndent()
        val parsed = client.parseSimPayload(raw, "Fallback")
        assertEquals("INC-901: BGP Hold Expired", parsed.incidentTitle)
        assertEquals(2, parsed.topologyHops.size)
        assertEquals(HopStatus.FAIL, parsed.topologyHops[0].status)
        assertEquals(HopStatus.OK, parsed.topologyHops[1].status)
        assertFalse(parsed.incidentResolved)
    }

    @Test
    fun `curriculum transfer parses external json pack with match pairs and room v6`() {
        val rawJson = """
            ```json
            {
              "category": {
                "id": "CAT_OPTICAL",
                "titleRu": "Оптические сети DWDM",
                "shortCode": "DWDM/L1",
                "subtitleRu": "OTN, OSNR, FEC, трансиверы"
              },
              "topic": {
                "id": "top_dwdm_osnr",
                "categoryId": "CAT_OPTICAL",
                "tier": 3,
                "titleRu": "Бюджет OSNR и FEC в DWDM",
                "shortLabel": "DWDM/OSNR",
                "descriptionRu": "Расчёт затухания, хроматической дисперсии и порогов FEC"
              },
              "article": {
                "title": "Архитектура DWDM, OSNR и FEC",
                "summary": "Оптический бюджет пролёта, усиление EDFA и коррекция ошибок OFEC.",
                "cliSnippet": "show controllers optics 0/0/0/0",
                "keyPoints": ["OSNR измеряется в полосе 0.1 нм"],
                "sources": ["ITU-T G.694.1 — Spectral grids for WDM applications", "ITU-T G.975.1 — Forward error correction"]
              },
              "questions": [
                {
                  "challengeType": "EXACT_INPUT",
                  "difficulty": 3,
                  "title": "Стандартная длина волны C-Band",
                  "scenario": "Введите центр C-Band диапазона в нм (примерно 1550)",
                  "expectedAnswers": ["1550"],
                  "inputHint": "нм",
                  "postMortem": "C-band занимает 1530-1565 нм.",
                  "standardRef": "ITU-T G.694.1"
                },
                {
                  "challengeType": "MATCH_PAIRS",
                  "difficulty": 3,
                  "title": "Параметры оптики DWDM",
                  "scenario": "Сопоставьте метрику и назначение:",
                  "pairs": [
                    {"left": "OSNR", "right": "Отношение сигнал/шум в полосе 0.1 нм"},
                    {"left": "OFEC", "right": "Прямая коррекция битовых ошибок"}
                  ],
                  "postMortem": "Обе метрики определяют дальность пролёта 400G.",
                  "standardRef": "ITU-T G.692"
                }
              ]
            }
            ```
        """.trimIndent()

        val result = com.example.data.ai.CurriculumTransfer.parseCurriculumPackJson(rawJson)
        assertTrue(result.isSuccess)
        val pack = result.getOrThrow()
        assertEquals("CAT_OPTICAL", pack.category?.id)
        assertEquals("top_dwdm_osnr", pack.topic.id)
        assertEquals(2, pack.questions.size)
        assertEquals("EXACT_INPUT", pack.questions[0].challengeTypeName)
        assertEquals("MATCH_PAIRS", pack.questions[1].challengeTypeName)
        assertTrue(pack.article != null)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.NetOpsDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val repo = com.example.data.NetOpsRepository(db.netOpsDao())
            kotlinx.coroutines.runBlocking {
                repo.importCurriculumPack(pack)
                val cats = repo.mergeCategories(db.netOpsDao().getCustomCategoriesOnce())
                val topics = repo.mergeTopics(db.netOpsDao().getCustomTopicsOnce(), cats)
                val qs = repo.mergeQuestions(db.netOpsDao().getCustomQuestionsOnce(), cats)
                val articles = repo.mergeManualArticles(db.netOpsDao().getCustomArticlesOnce(), cats)

                assertTrue(cats.any { it.id == "CAT_OPTICAL" && it.isCustom })
                assertTrue(topics.any { it.id == "top_dwdm_osnr" && it.isCustom })
                assertTrue(qs.any { it.topicId == "top_dwdm_osnr" && it.isCustom })
                val customArticle = articles.firstOrNull { it.topicId == "top_dwdm_osnr" }
                assertTrue(customArticle != null && customArticle.isCustom)
                assertEquals(2, customArticle?.sources?.size)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `unsolved sessions and labs award strictly zero xp and saved topologies persist`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(
            context,
            com.example.data.local.NetOpsDatabase::class.java
        ).allowMainThreadQueries().build()

        try {
            val repo = com.example.data.NetOpsRepository(db.netOpsDao())
            kotlinx.coroutines.runBlocking {
                repo.ensureProfileInitialized()
                val sessionXp = repo.completeSession(
                    mode = com.example.model.GameMode.TOPOLOGY_LAB,
                    domainLabel = "Топологические задачи",
                    correctCount = 0,
                    totalCount = 5,
                    maxCombo = 0,
                    durationSec = 30
                )
                assertEquals(0, sessionXp)

                repo.awardLabXp(
                    modeTitle = "Анатомия пакетов",
                    topicLabel = "IPv4",
                    xpEarned = 100,
                    correctCount = 0,
                    totalCount = 3,
                    durationSec = 60
                )
                repo.awardSimulatorXp(
                    topicLabel = "BGP Incident",
                    xpEarned = 140,
                    solvedCleanly = false,
                    durationSec = 60
                )

                val profile = db.netOpsDao().getProfileOnce()!!
                assertEquals(0, profile.xp)

                val topo = com.example.model.TopologyGraph(
                    id = "saved_test",
                    title = "DMZ Test",
                    nodes = listOf(
                        com.example.model.TopologyNodeSpec("a", "Client", type = com.example.model.TopologyNodeType.CLIENT),
                        com.example.model.TopologyNodeSpec("b", "Server", type = com.example.model.TopologyNodeType.SERVER)
                    ),
                    links = listOf(
                        com.example.model.TopologyLinkSpec("l1", "a", "b")
                    )
                )
                repo.saveTopology(topo, sourceLabel = "Test")
                val savedList = db.netOpsDao().observeSavedTopologies().first()
                assertTrue(savedList.isNotEmpty())
                assertEquals("DMZ Test", savedList.first().title)
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun `ai quiz parser and topology device config json round-trip work under android org json`() {
        val client = LiveNetworkSimulatorClient()
        val rawAiQuiz = """
            ```json
            {
              "questions": [
                {
                  "challengeType": "MATCH_PAIRS",
                  "domain": "ROUTING_L3",
                  "difficulty": 2,
                  "title": "Типы маршрутов EVPN",
                  "scenario": "Сопоставьте Type и роль:",
                  "pairs": [
                    {"left": "Type-2", "right": "MAC/IP advertisement"},
                    {"left": "Type-5", "right": "IP Prefix route"}
                  ],
                  "postMortem": "RFC 7432 / RFC 9136"
                }
              ]
            }
            ```
        """.trimIndent()
        val quizRes = client.parseAiQuizQuestions(rawAiQuiz, "gemini-2.5-flash")
        assertTrue(quizRes.isSuccess)
        val parsedQuestions = quizRes.getOrThrow()
        assertEquals(1, parsedQuestions.size)
        assertEquals(com.example.model.ChallengeType.MATCH_PAIRS, parsedQuestions[0].challengeType)

        val vxlanTask = com.example.data.content.TopologyChallengeBank.topologyQuestions.first { it.id == "topo_cfg_vxlan_mtu" }
        val json = com.example.model.TopologyEngine.exportJson(vxlanTask.topologyGraph!!)
        val roundTrip = com.example.model.TopologyEngine.fromJson(json).getOrThrow()
        // The bank task deliberately ships pe1 with MTU 1522 (VXLAN overhead lab); the codec must preserve it.
        assertEquals(1522, roundTrip.nodes.first { it.id == "pe1" }.config.mtu)
    }

    @Test
    fun `protocol lab codec and anatomy scenario codec roundtrip cleanly under android org json`() {
        val originalProto = com.example.data.content.ProtocolHeaderBank.protocols.first()
        val protoJson = com.example.engine.anatomy.ProtocolLabCodec.toJson(originalProto)
        val decodedProto = com.example.engine.anatomy.ProtocolLabCodec.parseJson(
            raw = protoJson,
            isCustom = false,
            isOverridden = true,
            sourceLabel = "Edited"
        ).getOrThrow()
        assertEquals(originalProto.id, decodedProto.id)
        assertEquals(originalProto.name, decodedProto.name)
        // ProtocolLabCodec normalises hex bytes to upper case.
        assertEquals(originalProto.sampleBytes.map { it.uppercase() }, decodedProto.sampleBytes)
        assertEquals(originalProto.rows.size, decodedProto.rows.size)
        assertEquals(originalProto.challenges.size, decodedProto.challenges.size)

        val engines = com.example.engine.NetOpsEngines()
        val switchArch = engines.anatomy.getArchitecture(com.example.engine.anatomy.DeviceArchitectureType.SWITCH_L2)
        val originalScenario = switchArch.scenarios.first()
        val scenJson = com.example.engine.anatomy.AnatomyJsonCodec.scenarioToJson(
            com.example.engine.anatomy.DeviceArchitectureType.SWITCH_L2,
            originalScenario
        )
        val (archType, decodedScen) = com.example.engine.anatomy.AnatomyJsonCodec.parseScenarioJson(
            raw = scenJson,
            fallbackType = com.example.engine.anatomy.DeviceArchitectureType.SWITCH_L2,
            engine = engines.anatomy,
            isCustom = false,
            isOverridden = true,
            sourceLabel = "Edited"
        ).getOrThrow()
        assertEquals(com.example.engine.anatomy.DeviceArchitectureType.SWITCH_L2, archType)
        assertEquals(originalScenario.id, decodedScen.id)
        assertEquals(originalScenario.steps.size, decodedScen.steps.size)
        assertEquals(originalScenario.hardwareTables.size, decodedScen.hardwareTables.size)
    }
}
