package com.warfarellen.netops.arena.ui.tour

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.NetOpsApp
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.CategorySyllabus
import com.warfarellen.netops.arena.data.ai.CurriculumCategoryDto
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import com.warfarellen.netops.arena.data.ai.LiveLesson
import com.warfarellen.netops.arena.data.ai.LiveSection
import com.warfarellen.netops.arena.data.ai.SeriesPlan
import com.warfarellen.netops.arena.data.ai.SyllabusLesson
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.ui.NetOpsViewModel
import com.warfarellen.netops.arena.ui.AiBackground
import com.warfarellen.netops.arena.work.AiTask
import java.io.File
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Walks through the main screens and dumps PNGs (phone portrait) when NETOPS_SCREENSHOT_DIR is set.
 * Not an assertion test: it is a visual review harness that also catches crashes while composing.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class ScreenTourTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NetOpsDatabase
    private lateinit var vm: NetOpsViewModel
    private val background by lazy { AiBackground() }
    private val outDir: String? = System.getenv("NETOPS_SCREENSHOT_DIR")

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.warfarellen.netops.arena.model.AppText.init(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        val engines = NetOpsEngines()
        vm = NetOpsViewModel(NetOpsRepository(db.netOpsDao(), engines), AiConfigStore(ctx), engines, background, voices = com.warfarellen.netops.arena.podcast.VoiceLibrary.shared(ctx))
        rule.mainClock.autoAdvance = false
        rule.setContent { NetOpsApp(vm) }
        // The content is read in the background; the loading page stays till then.
        val deadline = System.currentTimeMillis() + 20_000
        while (!vm.uiState.value.isLoaded && System.currentTimeMillis() < deadline) settle(300)
        settle()
    }

    @After
    fun tearDown() {
        com.warfarellen.netops.arena.podcast.PodcastController.stop()
        db.close()
        Dispatchers.resetMain()
    }

    private fun settle(ms: Long = 1500) {
        repeat(6) {
            rule.mainClock.advanceTimeBy(ms / 6)
            Thread.sleep(40)
            // A sheet lives in a window of its own, which is laid out by the looper, not by the test clock.
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
    }

    private fun shot(name: String, view: android.view.View = rule.activity.window.decorView) {
        settle()
        val dir = outDir ?: return
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tab(route: String) {
        rule.onNodeWithTag("nav_$route").performClick()
        settle()
    }

    @Test
    fun referenceArticleOpensFullScreenAndReturnsToTheSameList() {
        tab("learn")
        rule.onNodeWithTag("learn_tab_manual").performClick()
        settle()
        rule.onNodeWithTag("manual_tab_guides").performClick()
        settle()
        val guide = vm.uiState.value.manualArticles.first { it.section == com.warfarellen.netops.arena.model.ManualSection.GUIDE }
        rule.onNodeWithTag("manual_search_input").performTextInput(guide.title)
        settle()
        shot("32_reference_list")
        rule.onNode(androidx.compose.ui.test.hasText(guide.title) and androidx.compose.ui.test.hasSetTextAction().not()).performClick()
        shot("33_reference_article")
        rule.onNodeWithTag("manual_article_reader").assertExists()
        rule.onNodeWithTag("nav_learn").assertDoesNotExist()
        rule.onNodeWithTag("manual_reader_back").performClick()
        settle()
        rule.onNodeWithTag("manual_article_reader").assertDoesNotExist()
        rule.onNodeWithTag("manual_tab_guides").assertIsSelected()
        rule.onNodeWithTag("manual_search_input").assertTextContains(guide.title)
    }

    private fun waitForPlayer() {
        val deadline = System.currentTimeMillis() + 10_000
        while (!com.warfarellen.netops.arena.podcast.PodcastController.state.value.isActive && System.currentTimeMillis() < deadline) settle(300)
        settle()
        rule.onNodeWithTag("podcast_player").assertExists()
    }

    /** The player stays at the bottom of every page and its button works as pause on the page being read. */
    @Test
    fun theoryReadAloud() {
        shot("70_today")
        val topic = vm.uiState.value.topicMastery.first { t -> vm.uiState.value.manualArticles.any { it.topicId == t.topic.id && it.sections.isNotEmpty() } }.topic
        rule.runOnIdle { vm.openTopicPage(topic.id) }
        shot("71_topic_listen")
        val step = com.warfarellen.netops.arena.ui.coach.CourseBuilder
            .build(topic.id, vm.uiState.value.manualArticles, emptyMap(), emptyMap()).steps.first { !it.isIntro }
        rule.runOnIdle { vm.openCourseStep(topic.id, step.key) }
        settle()
        rule.onNodeWithTag("step_listen").performClick()
        waitForPlayer()
        shot("72_step_player")
        rule.onNodeWithTag("podcast_player").performTouchInput { click(androidx.compose.ui.geometry.Offset(40f, 40f)) }
        settle()
        rule.onNodeWithTag("podcast_details").assertExists()
        shot("73_player_details")
        rule.onNodeWithTag("step_listen").performClick()
        settle()
        org.junit.Assert.assertFalse(com.warfarellen.netops.arena.podcast.PodcastController.state.value.isPlaying)
        rule.runOnIdle { vm.closeCourseStep(); vm.closeTopicPage() }
        settle()
        rule.onNodeWithTag("podcast_player").assertExists()
        shot("74_today_player")
        rule.onNodeWithTag("podcast_close").performClick()
        settle()
        rule.onNodeWithTag("podcast_player").assertDoesNotExist()
        rule.runOnIdle { vm.listenOnTheGo(20) }
        waitForPlayer()
    }

    @Test
    fun backgroundWork() {
        rule.runOnIdle {
            background.work.start(AiTask.QUIZ, "Квиз: OSPF", "ИИ готовит задачи…", id = "quiz") { ready("Задачи готовы: 4", "{}") }
            background.work.dismiss("quiz")
            background.work.start(AiTask.COURSE, "Курс: MPLS и Segment Routing", "", id = "course") {
                step("Урок 3 из 6: «LDP и распределение меток»…", 2, 7)
                savePoint("{}")
                awaitCancellation()
            }
        }
        shot("60_work_today")
        rule.runOnIdle { vm.startSession(GameMode.SUBNET_BLITZ) }
        shot("61_work_session")
        rule.runOnIdle { background.work.start(AiTask.QUIZ, "Квиз: OSPF", "", id = "quiz") { ready("Задачи готовы: 4", "{}") } }
        shot("62_work_ready_in_session")
        rule.runOnIdle { vm.closeSession() }
        shot("63_work_ready")
        rule.onNodeWithTag("work_bar").assertExists()
        rule.onNodeWithTag("work_bar_open").assertExists()
        rule.runOnIdle { background.work.dismiss("quiz") }
        settle()
        rule.onNodeWithText("Курс: MPLS и Segment Routing").performClick()
        shot("64_work_list")
        rule.runOnIdle { background.work.stop("course") }
        shot("65_work_stopped")
    }

    @Test
    fun aCourseIsStudiedWhileItIsBeingWritten() {
        val titles = listOf("Метки и коммутация MPLS", "LDP и распределение меток", "Segment Routing")
        val plan = SeriesPlan(
            CategorySyllabus(CurriculumCategoryDto("CAT_MPLS", "MPLS и Segment Routing", "MPLS", "LDP, SR-MPLS"), titles.map { SyllabusLesson(it, 1, "") }), "tour"
        )
        val lesson = CurriculumTransfer.parseCurriculumPackJson(
            """{"category":{"id":"CAT_MPLS","titleRu":"MPLS и Segment Routing"},"topic":{"id":"${plan.topicId(0)}","categoryId":"CAT_MPLS","titleRu":"${titles[0]}"},
                "article":{"title":"${titles[0]}","summary":"Зачем нужны метки","sections":[{"title":"Формат метки","body":"Метка занимает 20 бит."}]},
                "questions":[{"challengeType":"EXACT_INPUT","section":1,"title":"Длина метки","scenario":"Сколько бит занимает поле метки?","expectedAnswers":["20"]}]}"""
        ).getOrThrow()
        kotlinx.coroutines.runBlocking { NetOpsRepository(db.netOpsDao(), NetOpsEngines()).importCurriculumPack(lesson) }
        rule.runOnIdle {
            background.work.start(AiTask.COURSE, "Курс: MPLS и Segment Routing", "", id = "course") {
                savePoint(org.json.JSONObject().put("categoryId", "CAT_MPLS").put("plan", plan.toJson()).toString())
                step("Урок 2 из 3: «${titles[1]}»…", 140, 400)
                draft(LiveLesson(titles[1], "Как соседи договариваются о метках", listOf(LiveSection("Сессия LDP", "Соседи находят друг друга…"))), 1)
                awaitCancellation()
            }
        }
        settle()
        rule.onNodeWithTag("work_bar_open").performClick()
        shot("66_course_in_progress")
        rule.onNodeWithTag("category_planned_2").performClick()
        shot("67_course_draft")
        rule.onNodeWithTag("live_lesson").assertExists()
        rule.runOnIdle { vm.closeWorkReader() }
        settle()
        rule.onNodeWithTag("category_topic_0").performClick()
        shot("68_course_first_lesson")
        rule.onNodeWithTag("work_bar").assertExists()
    }

    @Test
    fun aResultOpensFromItsNotification() {
        rule.runOnIdle {
            background.work.start(AiTask.TOPIC, "Тема: OSPF", "", id = "topic") { ready("Урок готов", vm.uiState.value.topicMastery.first().topic.id) }
            background.openRequest.value = "topic"
        }
        settle()
        rule.onNodeWithTag("work_bar").assertDoesNotExist()
        org.junit.Assert.assertNotNull(vm.coachState.value.topicPageId)
    }

    @Test
    fun backupCard() {
        rule.runOnIdle { vm.openProfile() }
        settle()
        rule.onNodeWithTag("profile_section_2").performClick()
        settle()
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("profile_backup_collapsible"))
        rule.onNodeWithTag("profile_backup_collapsible").performClick()
        rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("reset_progress_button"))
        rule.onNodeWithTag("backup_save").assertExists()
        rule.onNodeWithTag("backup_load").assertExists()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        shot("10_profile_backup")
    }

    @Test
    fun tabs() {
        shot("01_today")
        tab("learn"); shot("02_learn")
        tab("lab"); shot("03_lab")
        tab("today")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("horizon_open_all"))
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        shot("05_today_warmup")
        // Practice modes and their launchers live in the Lab tab now.
        tab("lab")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("start_topology_lab"))
        rule.onNodeWithTag("start_topology_lab").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        // The launcher is a bottom sheet in its own window: decorView.draw cannot capture it,
        // this step only checks that opening it composes without crashing.
        rule.onNodeWithTag("ai_topo_confirm_start").assertExists()
    }

    @Test
    fun topicAndHorizon() {
        val topicId = vm.uiState.value.topicMastery.firstOrNull { it.topic.id == "top_ospf_core" }?.topic?.id
        assumeTrue(topicId != null)
        rule.runOnIdle {
            vm.saveManualArticle(
                com.warfarellen.netops.arena.model.ManualArticle(
                    id = "art_tour_deep", domain = com.warfarellen.netops.arena.model.NetworkDomain.ROUTING_L3, topicId = topicId,
                    section = com.warfarellen.netops.arena.model.ManualSection.THEORY_NETWORK,
                    title = "Тестовый урок: OSPF по шагам", summary = "Вступление к уроку.", cliSnippet = "# FRR\nshow ip ospf neighbor",
                    keyPoints = listOf("Факт 1"), isCustom = true, sourceLabel = "AI урок",
                    sections = listOf(
                        com.warfarellen.netops.arena.model.LessonSection("Состояния соседства", "### От Down до Full\nМаршрутизаторы проходят **8 состояний**.\n\n1. Down\n2. Init\n3. 2-Way\n\n| Состояние | Что происходит |\n|---|---|\n| ExStart | выбор master/slave |\n| Exchange | обмен DBD |"),
                        com.warfarellen.netops.arena.model.LessonSection("Диагностика", "- проверьте MTU\n- сверьте `hello`/`dead`\n\n```\n# Cisco IOS-XE\nshow ip ospf neighbor detail\n```")
                    )
                )
            )
        }
        settle()
        rule.runOnIdle { vm.openTopicPage(topicId!!) }; shot("30_topic")
        rule.mainClock.autoAdvance = true
        // Full texts are folded under the course list; unfold them first.
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("topic_toggle_articles"))
        rule.onNodeWithTag("topic_toggle_articles").performClick()
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasText("Тестовый урок: OSPF по шагам"))
        rule.onNodeWithText("Тестовый урок: OSPF по шагам").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        // Tapping a theory block opens the reference page instead of expanding it in place.
        shot("30b_topic_lesson")
        rule.runOnIdle { org.junit.Assert.assertNotNull(vm.articleReaderId.value); vm.closeArticle() }
        settle()
        rule.runOnIdle { vm.openCourseStep(topicId!!, "art_tour_deep#0") }
        shot("30c_course_step")
        rule.runOnIdle { vm.openCourseStep(topicId!!, "$topicId#final") }
        shot("30h_topic_end")
        rule.runOnIdle { vm.closeCourseStep() }
        // Built-in step with a packet diagram (1-bit field), italics and wrapped list items; then the full-screen reader.
        rule.runOnIdle { vm.openCourseStep("top_vlan_stp", "course_top_vlan_stp#1"); vm.openTopicPage("top_vlan_stp") }
        settle()
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("lesson_visual_packet").performScrollTo()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        shot("30e_packet_step")
        rule.runOnIdle { vm.closeCourseStep(); vm.openArticle("course_top_vlan_stp") }
        shot("30f_article_reader")
        rule.runOnIdle { vm.closeArticle(); vm.openArticle("man_ospf_states") }
        shot("30g_cheat_sheet")
        rule.runOnIdle { vm.closeArticle() }
        // Built-in course step with a native sequence diagram and a callout.
        rule.runOnIdle { vm.closeTopicPage(); vm.openTopicPage("top_dns_tcp"); vm.openCourseStep("top_dns_tcp", "course_top_dns_tcp#0") }
        settle()
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("lesson_visual_sequence"))
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        shot("30d_course_visual")
        rule.runOnIdle { vm.closeCourseStep() }
        rule.runOnIdle { vm.closeTopicPage(); vm.openHorizon() }; shot("31_horizon")
        rule.runOnIdle { vm.closeHorizon(); vm.setSpecialization(com.warfarellen.netops.arena.model.Specialization.SECURITY); vm.openCurriculumManager() }
        shot("32_curriculum")
        rule.runOnIdle { vm.closeCurriculumManager() }
    }

    @Test
    fun lightTheme() {
        rule.runOnIdle { vm.toggleTheme() }
        shot("06_today_light")
        rule.runOnIdle { vm.startSession(GameMode.PROTOCOL_BLITZ) }
        shot("07_session_light")
    }

    @Test
    fun readingAloudSettings() {
        rule.runOnIdle { vm.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.Main) }; settle()
        shot("80_ai_settings")
        rule.onNodeWithTag("ai_settings_voice").performScrollTo().performClick(); settle()
        shot("81_voice")
        rule.onNodeWithTag("voice_recordings").performClick(); settle()
        shot("82_recordings")
        rule.onNodeWithTag("recordings_page").assertExists()
    }

    @Test
    fun aiSettingsInsideModes() {
        rule.runOnIdle { vm.aiModelActions.save(com.warfarellen.netops.arena.data.ai.AiModel("tour", apiKey = "k")) }
        rule.runOnIdle { vm.openTopologyStudio() }; settle()
        rule.onNodeWithTag("ai_mode_button").performClick(); settle()
        shot("20_ai_mode_studio", org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView)
        // The store outlives the test and the others expect it empty.
        rule.runOnIdle { vm.aiModelActions.delete("tour") }; settle()
    }

    @Test
    fun overlays() {
        rule.runOnIdle { vm.openProfile() }; shot("10_profile")
        rule.runOnIdle { vm.openProfile(com.warfarellen.netops.arena.ui.screens.PROFILE_SETTINGS_SECTION) }; shot("10b_profile_settings")
        rule.runOnIdle { vm.closeProfile(); vm.openQuizManager() }; shot("11_quiz_manager")
        rule.runOnIdle { vm.closeQuizManager(); vm.openTopologyStudio() }; shot("12_topology_studio")
        rule.runOnIdle { vm.closeTopologyStudio() }
        val proto = vm.uiState.value.protocols.firstOrNull()?.id
        assumeTrue(proto != null)
        rule.runOnIdle { vm.openPacketLab(proto!!) }; shot("13_packet_lab")
        rule.runOnIdle { vm.closePacketLab(); vm.openDeviceAnatomy(DeviceArchitectureType.SWITCH_L2) }; shot("14_anatomy")
    }

    @Test
    fun sessions() {
        rule.runOnIdle { vm.startSession(GameMode.SUBNET_BLITZ) }; shot("20_session_subnet")
        rule.runOnIdle { vm.closeSession() }; settle()
        rule.runOnIdle { vm.startSession(GameMode.TOPOLOGY_LAB) }; shot("21_session_topology")
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("session_topo_tab_canvas").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("session_topo_tab_canvas").assertIsSelected()
        shot("21b_session_topology_canvas")
        rule.runOnIdle { vm.closeSession() }; settle()
        rule.runOnIdle { vm.startSession(GameMode.PACKET_PATH) }; shot("22_session_packet")
        rule.runOnIdle { vm.closeSession() }; settle()
        rule.runOnIdle { vm.startSession(GameMode.INCIDENT_LAB) }; shot("23_session_incident")
        rule.runOnIdle { vm.closeSession() }; settle()
        rule.runOnIdle { vm.startSession(GameMode.PROTOCOL_BLITZ) }; shot("24_session_protocol")
        rule.runOnIdle { vm.closeSession() }; settle()
        rule.runOnIdle { vm.startSession(GameMode.HARDCORE_LAB) }; shot("25_session_hardcore")
    }

    @Test
    fun packetBuilder() {
        fun tap(tag: String) {
            rule.mainClock.autoAdvance = true
            rule.onNodeWithTag(tag).performClick()
            rule.waitForIdle()
            rule.mainClock.autoAdvance = false
        }
        tab("lab")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("open_packet_builder"))
        rule.onNodeWithTag("open_packet_builder").performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        shot("70_builder_list")
        rule.runOnIdle { background.packetAi.value = background.packetAi.value.copy(custom = listOf(
            com.warfarellen.netops.arena.data.content.PacketBuilderBank.byId("build_syn_ack")!!.copy(id = "ai_1", titleRu = "Сборка первого сегмента TCP (SYN)"),
            com.warfarellen.netops.arena.data.content.PacketBuilderBank.byId("build_ping")!!.copy(id = "ai_2", titleRu = "Пинг через VXLAN")
        )) }
        shot("70b_builder_own_tasks")
        rule.mainClock.autoAdvance = true
        rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())[0]
            .performScrollToNode(androidx.compose.ui.test.hasTestTag("builder_open_build_http_get"))
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        tap("builder_open_build_http_get")
        shot("71_builder_empty")
        listOf("eth", "tcp", "udp").forEach { tap("builder_pool_$it") }
        tap("builder_check_order")
        shot("72_builder_wrong_order")
        tap("builder_remove_udp")
        val block = rule.onNodeWithTag("builder_pool_ip4")
        val from = block.fetchSemanticsNode().boundsInRoot
        val to = rule.onNodeWithTag("builder_chosen_1").fetchSemanticsNode().boundsInRoot
        block.performTouchInput {
            down(center); moveBy(androidx.compose.ui.geometry.Offset(0f, -60f))
            moveTo(androidx.compose.ui.geometry.Offset(to.center.x - from.left, to.top - from.top + 2f))
        }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        shot("73_builder_drag")
        block.performTouchInput { up() }
        settle()
        tap("builder_pool_http")
        shot("74_builder_nested")
        tap("builder_check_order")
        shot("75_builder_fields")
        fun trayTap(tag: String) {
            rule.mainClock.autoAdvance = true
            rule.onNodeWithTag(tag).performScrollTo()
            tap(tag)
        }
        listOf(
            "eth_dst_00:1B:17:00:01:01", "eth_src_3C:52:82:4A:10:0A", "eth_ethertype_0x0800",
            "ip4_protocol_17", "ip4_src_192.168.1.10", "ip4_dst_203.0.113.80"
        ).forEach { trayTap("builder_opt_$it") }
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("builder_input").performScrollTo().performTextReplacement("51514")
        rule.onNodeWithTag("builder_input").performImeAction()
        shot("75b_builder_typed")
        trayTap("builder_opt_tcp_dport_80")
        trayTap("builder_flag_tcp_flags_PSH")
        trayTap("builder_flag_tcp_flags_ACK")
        shot("75c_builder_flags")
        trayTap("builder_check_fields")
        shot("76_builder_field_errors")
        trayTap("builder_opt_ip4_protocol_6")
        trayTap("builder_check_fields")
        rule.onNodeWithTag("builder_done").assertExists()
        shot("77_builder_done")
        rule.runOnIdle { vm.toggleTheme() }
        shot("78_builder_light")
    }
}
