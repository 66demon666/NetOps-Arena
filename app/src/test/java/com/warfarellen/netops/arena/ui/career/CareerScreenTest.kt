package com.warfarellen.netops.arena.ui.career

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.data.local.CareerGameEntity
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.career.CareerCodec
import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.CareerStatus
import com.warfarellen.netops.arena.engine.career.Fault
import com.warfarellen.netops.arena.engine.career.FaultKind
import com.warfarellen.netops.arena.engine.career.Field
import com.warfarellen.netops.arena.engine.career.Growth
import com.warfarellen.netops.arena.engine.career.Effect
import com.warfarellen.netops.arena.engine.career.OpenEvent
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import com.warfarellen.netops.arena.career.CareerWriter
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.CareerAi
import com.warfarellen.netops.arena.data.ai.DialogAi
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.duel.DialogController
import com.warfarellen.netops.arena.ui.duel.DialogUiState
import com.warfarellen.netops.arena.work.AiWork
import kotlinx.coroutines.launch

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class CareerScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, NetOpsDatabase::class.java).build()
    private val clock = 20_000 * 24 * CareerState.HOUR + 10 * CareerState.HOUR
    private val engine = CareerEngine()
    private val game = CareerGame(db.netOpsDao(), now = { clock }, zone = { 0 })

    /** The database stays open: the screen is still there and reads it, and an in-memory one goes away with the process. */
    @After fun close() { runBlocking { game.hold() } }

    /** The game with the first big client: its network, its director, its people. */
    private fun office() = engine.apply(engine.start(5, clock), Effect.Contract, 0).first.let { s ->
        s.copy(entities = s.entities.map { if (it.id == "company") it.with(Stat.MONEY, 40).with(Stat.INCOME, 4) else it })
    }

    private fun put(state: CareerState) = runBlocking { db.netOpsDao().upsertCareer(CareerGameEntity(stateJson = CareerCodec.encode(state), bestChapter = state.chapter, gamesStarted = 1)) }

    private val talkState = kotlinx.coroutines.flow.MutableStateFlow(DialogUiState(com.warfarellen.netops.arena.model.DialogRole.COLLEAGUE))
    private val asked = mutableListOf<String>()
    /** Answers of the model by what the prompt asks for. */
    private var turn = "{}"
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate)
    private val config by lazy { AiModel("m", apiKey = "k").let { AiConfig().with(it).copy(models = AiModels().save(it)) } }
    private fun answer(prompt: String): Result<String> {
        asked += prompt
        return Result.success(when {
            "next turn of the world" in prompt -> turn
            "Say your next line" in prompt -> """{"remark":"Ночью опять звонили. Я не жалуюсь.","told_reason":true}"""
            "Which of these" in prompt -> """{"marks":[{"mark":"LISTENED","quote":"звонили ночью"},{"mark":"PROMISED","quote":"возьму дежурство"},{"mark":"BLAMED","quote":"зря молчали"}],"promise":{"kind":"REST","text":"Возьму дежурство на себя"}}"""
            else -> """{"stands":false,"comment":"Это сожаление, а не обвинение."}"""
        })
    }
    private val talk by lazy {
        DialogController(
            scope, talkState, AiWork(scope), AiConfigStore(context), DialogAi { _, _, prompt, _ -> answer(prompt) }, { config },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, _, _, _, _ -> null }
        )
    }
    private fun write(game: CareerGame) { scope.launch { CareerWriter(game, CareerAi { _, _, prompt, _ -> answer(prompt) }, { config }).write() } }

    private val opened = mutableListOf<com.warfarellen.netops.arena.model.Evidence.Mode>()
    private fun show(hasModel: Boolean = false) {
        AppText.init(context)
        shadowOf(rule.activity.application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { CareerScreen(game, talk, ::write, hasModel, onOpenMode = { opened += it }, onExit = {}) } } }
    }

    private fun wait(tag: String): SemanticsNodeInteraction {
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        return rule.onNodeWithTag(tag)
    }

    private fun saved() = runBlocking { game.saved.first().state!! }

    @Test
    fun startDecideAndReadTheOutcome() {
        show()
        wait("career_start"); shot("career_start")
        rule.onNodeWithTag("career_start").performClick()
        wait("career_event_0"); shot("career_main")
        rule.onNodeWithTag("career_event_0").performClick()
        wait("career_choice_0")
        rule.onNodeWithTag("career_decide").assertIsNotEnabled()
        rule.onNodeWithTag("career_choice_0").performClick()
        shot("career_event")
        rule.onNodeWithTag("career_decide").performClick()
        wait("career_entry"); shot("career_outcome")
        assertEquals(1, saved().log.size)
        rule.onNodeWithTag("career_continue").performClick()
        wait("career_main")
        listOf("career_board", "career_people", "career_debts", "career_journal", "career_incidents").forEach { tag ->
            rule.onNodeWithTag("career_main").performScrollToNode(hasTestTag(tag))
            rule.onNodeWithTag(tag).performClick()
            rule.waitForIdle(); shot(tag)
            rule.onNodeWithTag("career_back").performClick()
            wait("career_main")
        }
        rule.onNodeWithTag("career_main").performScrollToNode(hasTestTag("career_pressure")); shot("career_pressure")
    }

    @Test
    fun aRichChapterShowsPeopleAndTheCauseOfAnEvent() {
        var s = office()
        // Decisions that leave debts and pain, then a chapter with people.
        s = s.copy(open = listOf(OpenEvent(900, "no_scheme", 0, CareerState.HOUR * 16)), nextId = 901)
        s = engine.decide(s, 900, 1).state
        val cause = s.log.last().id
        val add = listOf("pavel", "oleg", "irina").mapNotNull { com.warfarellen.netops.arena.engine.career.EventBank.builtIn.entity(it) }
        s = s.copy(chapter = 4, entities = s.entities + add.map { it.copy(isSecretKnown = it.id == "pavel") }, open = listOf(OpenEvent(902, "loop_blind", s.time, s.time + CareerState.HOUR / 2, cause = cause)), planned = emptyList())
        put(s)
        show()
        wait("career_event_0"); shot("career_late")
        rule.onNodeWithTag("career_event_0").performClick()
        wait("career_cause"); shot("career_urgent")
        rule.onNodeWithTag("career_cause").performClick()
        wait("career_entry")
        rule.onNodeWithTag("career_back").performClick()
        wait("career_cause")
        rule.onNodeWithTag("career_back").performClick()
        wait("career_main").performScrollToNode(hasTestTag("career_people"))
        rule.onNodeWithTag("career_people").performClick()
        rule.waitForIdle(); shot("career_team")
    }

    @Test
    fun anExaminationRaisesTheCeiling() {
        Growth.topics(1).plus(Growth.topics(2)).plus(Growth.topics(3)).plus(Growth.topics(4)).forEach { t ->
            assertTrue(t, com.warfarellen.netops.arena.data.content.BuiltInContent.questions.count { it.topicId == t && it.challengeType == com.warfarellen.netops.arena.model.ChallengeType.EXACT_INPUT } >= 3)
        }
        val s = engine.start(5, clock).let { s -> s.copy(entities = s.entities.map { if (it.id == "company") it.with(Stat.MONEY, 90) else it }, fields = mapOf(Field.SWITCHING to 12, Field.SERVICES to 34, Field.ROUTING to 5)) }
        put(listOf("review:5", "review:2").fold(s) { n, e -> engine.apply(n, Effect.parse(e)!!, 0).first }.copy(nextEventAt = CareerState.DAY * 50))
        show()
        wait("career_main").performScrollToNode(hasTestTag("career_me_row"))
        rule.onNodeWithTag("career_me_row").performClick()
        wait("career_exam_card"); shot("career_me")
        rule.onNodeWithTag("career_me").performScrollToNode(hasTestTag("career_buy_tool_kit")); shot("career_gear")
        rule.onNodeWithTag("career_buy_tool_kit").performClick()
        rule.waitUntil(10_000) { saved().has("tool_kit") }
        rule.onNodeWithTag("career_me").performScrollToNode(hasTestTag("career_reviews")); shot("career_reviews")
        rule.onNodeWithTag("career_me").performScrollToNode(hasTestTag("career_exam_sit"))
        rule.onNodeWithTag("career_exam_sit").performScrollTo().performClick()
        wait("career_answer")
        val questions = questionsOf(saved().exam!!)
        assertEquals(Growth.QUESTIONS, questions.size)
        questions.forEachIndexed { i, q ->
            rule.onNodeWithTag("career_answer").performTextInput(q.expectedAnswers.first())
            rule.onNodeWithTag("career_answer_send").performClick()
            wait("career_answer_why"); if (i == 0) shot("career_exam")
            rule.waitUntil(10_000) { saved().exam?.asked == i + 1 || saved().grade == 1 }
            rule.onNodeWithTag("career_answer_send").performClick()
            rule.waitForIdle()
        }
        wait("career_entry"); shot("career_exam_result")
        assertEquals(1, saved().grade)
    }

    @Test
    fun withoutHoursTheScreensSayWhyNothingCanBeDone() {
        val s = engine.start(5, clock)
        put(s.copy(entities = s.entities.map { if (it.id == "me") it.with(Stat.HOURS, 0) else it }, open = emptyList(), nextEventAt = CareerState.DAY * 50))
        show()
        wait("career_main").performScrollToNode(hasTestTag("career_board"))
        rule.onNodeWithTag("career_board").performClick()
        wait("career_no_hours"); shot("career_no_hours")
        rule.onNodeWithTag("career_search").assertIsNotEnabled()
    }

    @Test
    fun withoutHoursAndStrengthARequestCannotBeAnsweredByWork() {
        val s = engine.start(5, clock)
        val event = com.warfarellen.netops.arena.engine.career.EventBank.builtIn.events.first { it.isLife && !it.isUrgent && it.choices.first().let { c -> c.hours > 0 && c.money == 0 && c.needs == null } }
        put(s.copy(entities = s.entities.map { if (it.id == "me") it.with(Stat.HOURS, 0).with(Stat.ENERGY, 1) else it }, open = listOf(OpenEvent(900, event.id, 0, CareerState.HOUR * 16)), nextId = 901, nextEventAt = CareerState.DAY * 50))
        show()
        wait("career_event_0").performClick()
        wait("career_choice_0"); shot("career_no_energy")
        rule.onAllNodes(androidx.compose.ui.test.hasText("{", substring = true)).assertCountEquals(0)
        rule.onNodeWithTag("career_choice_0").performClick()
        rule.onNodeWithTag("career_decide").assertIsNotEnabled()
    }

    @Test
    fun endsShowWhatLedToThem() {
        var s = office()
        listOf("loop", "wifi_slow").forEachIndexed { i, id ->
            s = s.copy(open = listOf(OpenEvent(900 + i, id, s.time, s.time + 6 * CareerState.HOUR)), nextId = 950 + i * 10)
            s = engine.decide(s, 900 + i, if (i == 0) 1 else 2).state
        }
        put(s.copy(status = CareerStatus.FIRED, open = emptyList(), planned = emptyList()))
        show()
        wait("career_end"); shot("career_lost")
        rule.onNodeWithTag("career_again").performClick()
        wait("career_start").assertIsDisplayed()
    }

    @Test
    fun aNotificationOpensItsEvent() {
        put(office().copy(open = listOf(OpenEvent(900, "wifi_slow", 0, CareerState.HOUR * 16)), nextId = 901))
        game.eventToOpen.value = 900
        show()
        wait("career_event").assertIsDisplayed()
        assertTrue(game.eventToOpen.value == null)
    }

    @Test
    fun aWorkOnTheMapFailsThenSucceeds() {
        put(office().copy(open = listOf(OpenEvent(900, "office_party_speaker", 0, CareerState.HOUR * 16)), nextId = 901, nextEventAt = CareerState.DAY * 50))
        show()
        wait("career_event_0").performClick()
        wait("career_choice_0").performClick()
        rule.onNodeWithTag("career_decide").performClick()
        wait("career_apply").performClick()
        rule.waitUntil(10_000) { saved().open.single().tries == 1 }
        rule.waitForIdle(); shot("career_work_failed")
        rule.onNodeWithTag("career_work").performScrollToNode(hasTestTag("career_map"))
        shot("career_work_map")
        tapNode(0.10f, 0.89f)
        rule.onNodeWithTag("career_work").performScrollToNode(hasTestTag("career_vlan"))
        rule.onNodeWithTag("career_vlan").performClick()
        wait("career_vlan_30").performClick()
        rule.onNodeWithTag("career_work").performScrollToNode(hasTestTag("career_map"))
        tapNode(0.50f, 0.24f)
        rule.onNodeWithTag("career_work").performScrollToNode(hasTestTag("career_pass_1_30"))
        shot("career_work_router")
        rule.onNodeWithTag("career_pass_1_30").performScrollTo().performClick()
        rule.onNodeWithTag("career_apply").performClick()
        wait("career_entry"); shot("career_work_done")
        assertEquals(30, saved().net.vlan("guests"))
        assertTrue(saved().open.isEmpty())
    }

    @Test
    fun aGrownNetworkIsReadableAndCanBeRebuilt() {
        var s = office().copy(chapter = 4, open = emptyList(), nextEventAt = CareerState.DAY * 50)
        com.warfarellen.netops.arena.engine.career.EventBank.builtIn.entities.filter { !s.has(it.id) }.forEach { s = engine.apply(s, Effect.Add(it.id), 0).first }
        put(s)
        show()
        wait("career_main").performScrollToNode(hasTestTag("career_network"))
        rule.onNodeWithTag("career_network").performClick()
        wait("career_map"); shot("career_net_big")
        rule.onNodeWithTag("career_net_tab_1").performClick()
        wait("career_traffic"); shot("career_net_traffic")
        rule.onNodeWithTag("career_traffic").performScrollToNode(hasTestTag("career_wide_isp1"))
        rule.onNodeWithTag("career_wide_isp1").performClick()
        rule.waitUntil(10_000) { "isp1" in saved().net.wide }
        rule.onNodeWithTag("career_traffic").performScrollToNode(hasTestTag("career_limit_guests"))
        rule.onNodeWithTag("career_limit_guests").performClick()
        rule.waitUntil(10_000) { "guests" in saved().net.limited }
        rule.onNodeWithTag("career_net_tab_0").performClick()
        rule.onNodeWithTag("career_rebuild").performScrollTo().performClick()
        wait("career_apply").assertIsNotEnabled()
        shot("career_net_rebuild")
    }

    @Test
    fun aTalkIsMarkedDisputedAndRemembered() {
        val s = office()
        put(s.copy(entities = s.entities + com.warfarellen.netops.arena.engine.career.EventBank.builtIn.entity("pavel")!!, open = emptyList(), nextEventAt = CareerState.DAY * 50))
        show(hasModel = true)
        wait("career_main").performScrollToNode(hasTestTag("career_people"))
        rule.onNodeWithTag("career_people").performClick()
        wait("career_talk_pavel").performClick()
        wait("talk_input").performTextInput("Вам звонили ночью, вы зря молчали. Возьму дежурство на себя.")
        rule.onNodeWithTag("talk_send").performClick()
        wait("dialog_finish"); shot("career_talk")
        rule.onNodeWithTag("dialog_finish").performClick()
        wait("career_dispute_BLAMED").performClick()
        wait("career_dispute_input").performTextInput("Я пожалел его")
        rule.onNodeWithTag("career_dispute_send").performClick()
        rule.waitUntil(10_000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); talkState.value.review!!.findings.any { it.verdict != null } }
        rule.waitForIdle(); shot("career_talk_marks")
        rule.onNodeWithTag("career_talk_accept").performClick()
        wait("career_entry"); shot("career_talk_result")
        val after = saved()
        assertEquals("the removed mark does not count", 55 + 4 + 2, after["pavel"]!![com.warfarellen.netops.arena.engine.career.Stat.TRUST])
        assertTrue(after["pavel"]!!.isSecretKnown)
        assertEquals("Возьму дежурство на себя", after.promises.single().text)
        rule.onNodeWithTag("career_continue").performClick()
        rule.waitForIdle(); shot("career_talk_after")
        rule.onNodeWithTag("career_talk_pavel").assertDoesNotExist()
    }

    @Test
    fun theModelWritesAnIncidentAndTheJournalTellsAboutIt() {
        turn = """{"acts":[{"do":"wifi1.load+20","why":"Пришли гости с ноутбуками."}],"event":{"because":0,"title":"Кофе на сервере","text":"Стажёр пролил кофе на стойку, пахнет горелым.","from":"users","choices":[{"text":"Протереть","hours":1,"effects":["users.trust+3"],"result":"Высохло."},{"text":"Ничего","effects":["users.trust-4"],"result":"Пахнет."}],"ignored":{"effects":["users.trust-8"],"result":"Задымилось."}}}"""
        val s = office()
        put(s.copy(open = emptyList(), nextEventAt = CareerState.DAY * 50))
        show(hasModel = true)
        wait("career_main")
        assertTrue("nothing is due, nothing is asked", asked.isEmpty())
        put(s.copy(aiWantedAt = s.time, nextEventAt = CareerState.DAY * 50))
        rule.runOnUiThread { write(game) }
        wait("career_event_0")
        assertEquals(90, saved()["wifi1"]!![com.warfarellen.netops.arena.engine.career.Stat.LOAD])
        rule.onNodeWithTag("career_event_0").performClick()
        wait("career_author"); shot("career_ai_event")
        rule.onNodeWithTag("career_back").performClick()
        // Failures and the base are in the journal as well.
        put(saved().let { it.copy(incidents = listOf(com.warfarellen.netops.arena.engine.career.Incident(500, clock - CareerState.HOUR, "Медленный Wi-Fi", com.warfarellen.netops.arena.engine.career.Incident.Source.BASE, isInstead = true, error = "Модель перегружена. Попробуйте позже.")) + it.incidents) })
        wait("career_main").performScrollToNode(hasTestTag("career_incidents"))
        rule.onNodeWithTag("career_incidents").performClick()
        wait("career_incident_500"); shot("career_incidents_ai")
        rule.onNodeWithTag("career_source").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(0f) }
        rule.waitUntil(10_000) { saved().aiShare == 100 }
    }

    @Test
    fun theNetworkIsLookedAfterAndPeopleAreAsked() {
        var s = office().copy(open = emptyList(), nextEventAt = CareerState.DAY * 50)
        s = engine.apply(s, Effect.Outbreak("guests"), 1).first
        put(s)
        show()
        wait("career_main").performScrollToNode(hasTestTag("career_network"))
        rule.onNodeWithTag("career_network").performClick()
        wait("career_net").performScrollToNode(hasTestTag("career_infected")); shot("career_net_infected")
        rule.onNodeWithTag("career_cure").performScrollTo().performClick()
        wait("career_entry"); shot("career_cured")
        assertTrue(saved().infected.isEmpty())
        rule.onNodeWithTag("career_back").performClick()
        wait("career_net_tab_2").performClick()
        wait("career_devices").performScrollToNode(hasTestTag("career_order_router1")); shot("career_net_devices")
        rule.onNodeWithTag("career_order_router1").performClick()
        wait("career_entry")
        assertEquals("router1", saved().orders.single().target)
        rule.onNodeWithTag("career_back").performClick()
        wait("career_devices").performScrollToNode(hasTestTag("career_care_router1")); shot("career_net_ordered")
        rule.onNodeWithTag("career_back").performClick()
        wait("career_main").performScrollToNode(hasTestTag("career_people"))
        rule.onNodeWithTag("career_people").performClick()
        wait("career_ask_boss"); shot("career_people_asks")
        rule.onNodeWithTag("career_ask_boss").performClick()
        wait("career_ask_choice_0").performClick(); shot("career_ask")
        rule.onNodeWithTag("career_ask_send").performClick()
        wait("career_entry"); shot("career_asked")
        rule.onNodeWithTag("career_back").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("career_ask_boss").assertDoesNotExist()
    }

    @Test
    fun aTaughtColleagueKnowsMore() {
        var s = office().copy(open = emptyList(), nextEventAt = CareerState.DAY * 50)
        s = engine.apply(s, Effect.Add("oleg"), 1).first
        s = engine.apply(s, Effect.Add("irina"), 1).first
        put(s)
        show()
        wait("career_main").performScrollToNode(hasTestTag("career_people"))
        rule.onNodeWithTag("career_people").performClick()
        wait("career_mode_irina").performScrollTo(); shot("career_people_modes")
        rule.onNodeWithTag("career_mode_irina").performClick()
        val mode = com.warfarellen.netops.arena.model.Evidence.Mode.EXPLAIN
        assertEquals(listOf(mode), opened)
        val entry = runBlocking { game.gain(com.warfarellen.netops.arena.model.Evidence("explain:arp", mode, emptySet(), "ARP", "3 из 3", 3, clock)) }
        val skill = com.warfarellen.netops.arena.engine.career.Stat.SKILL
        assertEquals(s["irina"]!![skill] + 5, saved()["irina"]!![skill])
        assertTrue(entry!!.shown.isNotEmpty())
        // The screen hears about the change from the database.
        rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("career_mode_irina")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun aJobIsTakenAnsweredAndPaid() {
        var s = engine.start(5, clock).copy(open = emptyList(), nextEventAt = CareerState.DAY * 50)
        s = engine.apply(engine.apply(s, Effect.Offer("help_addresses"), 0).first, Effect.Offer("hostel"), 0).first
        val (advice, site) = s.jobs
        put(s)
        show()
        wait("career_main").performScrollToNode(hasTestTag("career_board")); shot("job_main")
        rule.onNodeWithTag("career_board").performClick()
        wait("career_job_${advice.id}"); shot("job_board")
        rule.onNodeWithTag("career_job_${advice.id}").performClick()
        wait("career_take").performClick()
        wait("career_advice")
        val questions = questionsOf(advice)
        assertEquals(3, questions.distinctBy { it.id }.size)
        questions.forEachIndexed { i, q ->
            rule.onNodeWithTag("career_advice").performScrollToNode(hasTestTag("career_answer"))
            rule.onNodeWithTag("career_answer").performTextInput(if (i == 1) "не знаю" else q.expectedAnswers.first())
            if (i == 0) shot("job_question")
            rule.onNodeWithTag("career_answer_send").performClick()
            rule.waitUntil(5000) { saved().jobs.first().asked == i + 1 }
            rule.waitForIdle()
            if (i == 1) { rule.onNodeWithTag("career_advice").performScrollToNode(hasTestTag("career_answer_why")); shot("job_wrong") }
            rule.onNodeWithTag("career_answer_send").performClick()
            rule.waitForIdle()
        }
        wait("career_entry"); shot("job_paid")
        assertEquals(s.money + advice.pay * 2 / 3, saved().money)
        rule.onNodeWithTag("career_back").performClick()
        wait("career_job_${site.id}").performClick()
        shot("job_offer")
        wait("career_take").performClick()
        wait("career_site"); shot("job_site")
        rule.onNodeWithTag("career_hand_over").performClick()
        rule.waitUntil(5000) { saved().jobs.single().tries == 1 }
        rule.waitForIdle(); shot("job_site_failed")
        rule.onNodeWithTag("career_site").performScrollToNode(hasTestTag("career_job_leave"))
        rule.onNodeWithTag("career_job_leave").performClick()
        wait("career_jobs")
        assertTrue(saved().jobs.isEmpty())
    }

    @Test
    fun anOwnNetworkIsBoughtWiredAndPeopleGetWork() {
        val e = engine
        var s = e.start(5, clock).copy(open = emptyList(), nextEventAt = CareerState.DAY * 50)
        s = s.copy(entities = s.entities.map { if (it.id == "company") it.with(Stat.MONEY, 300) else it })
        s = e.apply(e.apply(s, Effect.Candidate("emp_lev"), 0).first, Effect.Offer("hostel"), 0).first
        put(s)
        show()
        fun tap(list: String, tag: String) { wait(list).performScrollToNode(hasTestTag(tag)); rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
        tap("career_main", "career_base_row"); shot("firm_empty")
        tap("career_base", "career_buy_my_router")
        rule.waitUntil(5000) { saved().has("my_router") }
        tap("career_base", "career_buy_my_lab")
        rule.waitUntil(5000) { saved().has("my_lab") }
        rule.waitForIdle(); rule.onNodeWithTag("career_base").performScrollToIndex(0); shot("firm_base")
        rule.onNodeWithTag("career_base").performScrollToNode(hasTestTag("career_own_my_lab")); shot("firm_nodes")
        tap("career_base", "career_base_wire"); wait("career_base_editor"); shot("firm_wire")
        rule.onNodeWithTag("career_back").performClick()
        rule.onNodeWithTag("career_back").performClick()
        tap("career_main", "career_team_row"); shot("firm_team")
        tap("career_team", "career_hire_emp_lev"); wait("career_hire_install").performClick()
        rule.waitUntil(5000) { saved().roles.isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithTag("career_team").performScrollToNode(hasTestTag("career_dept_install")); shot("firm_dept")
        rule.onNodeWithTag("career_team").performScrollToNode(hasTestTag("career_staff_emp_lev")); shot("firm_staff")
        rule.onNodeWithTag("career_back").performClick()
        tap("career_main", "career_board")
        wait("career_job_${s.jobs.single().id}").performClick()
        wait("career_delegate_emp_lev"); shot("firm_delegate")
        rule.onNodeWithTag("career_delegate_emp_lev").performClick()
        rule.waitUntil(5000) { saved().jobs.single().worker == "emp_lev" }
        wait("career_given_${s.jobs.single().id}"); shot("firm_given")
        rule.onNodeWithTag("career_back").performClick()
        wait("career_main").performScrollToIndex(1); shot("firm_main")
    }

    /** Every topic a client may ask about has enough tasks to ask. */
    @Test
    fun everyAdviceHasQuestions() {
        com.warfarellen.netops.arena.engine.career.JobPlan.all.filter { it.kind == com.warfarellen.netops.arena.engine.career.JobPlan.Kind.HELP }.forEach { p ->
            val s = engine.start(1, clock).let { s -> s.copy(entities = s.entities.map { if (it.id == "city") it.with(Stat.TRUST, 90) else it }) }
            assertEquals(p.id, p.questions, questionsOf(engine.apply(s, Effect.Offer(p.id), 0).first.jobs.single()).size)
        }
    }

    @Test
    fun aHiddenBreakdownIsFoundWithInstruments() {
        val s = office().copy(open = emptyList(), nextEventAt = CareerState.DAY * 50)
        val broken = s.copy(faults = listOf(Fault(FaultKind.BAD_CABLE, "accounting-switch1", "accounting", s.time)), planned = listOf(com.warfarellen.netops.arena.engine.career.Planned("net_fault", s.time)))
        put(engine.tick(broken, clock + 1, 0).state)
        show()
        wait("career_event_0").performClick()
        wait("career_choice_0"); shot("career_fault_event")
        rule.onNodeWithTag("career_choice_0").performClick()
        rule.onNodeWithTag("career_decide").performClick()
        wait("career_fault"); shot("career_fault_map")
        fun choose(menu: String, option: String) {
            rule.onNodeWithTag("career_fault").performScrollToNode(hasTestTag(menu))
            rule.onNodeWithTag(menu).performClick()
            wait(option).performClick()
        }
        listOf("accounting" to "internet", "sales" to "internet").forEachIndexed { i, (from, to) ->
            choose("career_from", "career_from_$from"); choose("career_to", "career_to_$to")
            rule.onNodeWithTag("career_look").performScrollTo().performClick()
            rule.waitUntil(10_000) { saved().faults.single().readings.size == i + 1 }
        }
        rule.waitForIdle(); shot("career_fault_readings")
        choose("career_action", "career_action_BAD_CABLE"); choose("career_where", "career_where_sales-switch1")
        rule.onNodeWithTag("career_repair").performClick()
        rule.waitUntil(10_000) { saved().open.single().tries == 1 }
        rule.waitForIdle(); shot("career_fault_wrong")
        choose("career_action", "career_action_BAD_CABLE"); choose("career_where", "career_where_accounting-switch1"); shot("career_fault_fix")
        rule.onNodeWithTag("career_repair").performClick()
        wait("career_entry"); shot("career_fault_done")
        assertTrue(saved().faults.isEmpty())
    }

    private fun tapNode(x: Float, y: Float) {
        val canvas = rule.onNodeWithTag("topo_surface")
        canvas.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * x, height * y)); up() }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
