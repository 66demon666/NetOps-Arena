package com.warfarellen.netops.arena.ui.game

import android.Manifest
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.DialogAi
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.game.Firm
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.conductor.Turn
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Dept
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.people.Worker
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.game.solveAll
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.ui.duel.DialogController
import com.warfarellen.netops.arena.ui.duel.DialogUiState
import com.warfarellen.netops.arena.work.AiWork
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-xhdpi")
class GameScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, NetOpsDatabase::class.java).build()
    private var clock = 20_000 * Clock.DAY + 10 * Clock.HOUR
    private val firm = Firm(db.netOpsDao(), { clock }, { 0 })
    private val game get() = firm.live.value!!.game

    // The game saves itself once more after its screen has gone; the base in memory simply goes away with the test.
    @After fun close() = rule.activityRule.scenario.close()

    private fun show(isDark: Boolean = true, hasAi: Boolean = false, prepare: suspend Firm.() -> Unit = { start(7) }) {
        AppText.init(context)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { firm.prepare() }
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        val talk = DialogController(
            scope = scope, state = MutableStateFlow(DialogUiState(DialogRole.COLLEAGUE)), work = AiWork(scope), store = AiConfigStore(context), ai = DialogAi { _, _, _, _ -> Result.failure(IllegalStateException()) }, config = { AiConfig() },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, _, _, _, _ -> null }
        )
        rule.setContent { GameScreen(firm, talk, isDark, hasAi, {}, {}, {}) }
        rule.onNodeWithTag("game_screen").assertIsDisplayed()
    }

    private fun shot(name: String) {
        val dir = System.getenv("SHOTS") ?: return
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun isThere(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun until(what: () -> Boolean) { rule.waitUntil(8000) { what() }; rule.waitForIdle() }
    private fun tap(tag: String) { until { isThere(tag) }; rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }
    private fun scrollTap(tag: String) { until { isThere(tag) }; rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun find(page: String, tag: String) { rule.onNodeWithTag(page).performScrollToNode(hasTestTag(tag)); tap(tag) }
    private fun back() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private val grown: suspend Firm.() -> Unit = { start(7); play { Play.agree(it, 2) }; solveAll({ clock += it }); play { Turn(it.copy(economy = it.economy.copy(money = it.economy.money + 900), people = it.people.copy(workers = listOf(Worker(900, 0, Dept.INSTALL, 45, 24, 70), Worker(901, 3, Dept.SUPPORT, 30, 18, 42))))) } }

    @Test fun aNewPlayerStartsAndConnectsTheFirstHouse() {
        show { refresh() }
        shot("start")
        tap("game_start"); until { firm.live.value != null }
        // The first step leads to the map and to the house.
        tap("game_step"); tap("game_step_show"); shot("city")
        scrollTap("game_agree"); until { game.economy.clients.isNotEmpty() }
        shot("city_agreed")
    }

    @Test fun aSwitchIsMountedByTouchesAndIsSeenOnTheScheme() {
        show { start(7); play { Play.agree(it, 2) } }
        val room = game.plant.rooms.last()
        rule.runOnIdle { }
        tap("game_tab_PHYSICS"); shot("physics")
        tap("game_step"); tap("game_step_show")
        until { isThere("game_rack") }
        tap("game_shelf_SWITCH"); shot("rack_armed")
        rule.onNodeWithTag("game_rack").performTouchInput { click(Offset(width / 2f, 60 * 2f)) }
        until { game.plant.inRoom(room.id).any { it.gear == Gear.SWITCH } }
        shot("rack")
        tap("game_tab_LOGIC"); shot("logic_empty")
        tap("game_add"); shot("blocks")
        val device = game.scheme.devices.single().id
        scrollTap("game_usual"); until { game.scheme.inside(device).size > 2 }
        shot("logic_device")
        assertNotNull(game.scheme.part(device, Part.MMU))
    }

    @Test fun aWorkingNetworkLooksWellOnEveryTabInBothStyles() {
        show(prepare = grown)
        assertTrue(game.economy.subscribers > 0)
        fun tour(style: String) {
            tap("game_tab_LOGIC"); shot("${style}_logic")
            tap("game_add"); shot("${style}_sheet"); back()
            tap("game_tab_PHYSICS"); shot("${style}_physics")
            tap("game_buy"); shot("${style}_shop"); back()
            tap("game_tab_COMPANY"); shot("${style}_company")
            listOf("people", "lab", "money", "clients", "orders", "log", "settings").forEach { p -> find("game_company", "game_go_$p"); rule.onNodeWithTag("game_$p").assertIsDisplayed(); shot("${style}_$p"); if (p != "settings") back() }
        }
        tour("draft")
        tap("game_style_LIGHT"); back(); tour("light")
        tap("game_day"); tap("game_run_EVENING"); shot("day")
        assertTrue(isThere("game_run_result"))
    }

    @Test fun theBuildingAndTheRackOpenFromTheMap() {
        show(prepare = grown)
        rule.runOnIdle { }
        tap("game_tab_COMPANY"); find("game_company", "game_go_clients"); shot("clients")
        rule.onAllNodesWithTag("game_clients").fetchSemanticsNodes()
        tap("game_tab_PHYSICS"); tap("game_step"); tap("game_step_show")
        shot("after_step")
        assertTrue(isThere("game_building"))
        val room = game.plant.rooms.first { r -> r.building == game.economy.clients.first().building }
        tap("game_crumb_room_${room.id}"); shot("rack_cords")
        assertTrue(isThere("game_rack"))
    }

    @Test fun anExperimentIsOpenedHintedAndLeft() {
        show()
        tap("game_tab_COMPANY"); find("game_company", "game_go_lab"); find("game_lab", "game_go_bench"); find("game_bench", "game_lesson_${Exercise.entries.first().name}")
        until { firm.live.value?.practice != null }
        shot("bench")
        tap("game_bench_hint"); until { firm.live.value?.practice?.hints == 1 }; shot("bench_hint")
        tap("game_bench_hint"); until { firm.live.value?.practice?.hints == 2 }; shot("bench_solution")
        tap("game_bench_finish"); until { firm.live.value?.practice == null }
        assertTrue(isThere("game_tab_LOGIC"))
    }

    @Test fun anOrderIsTakenAndTheAnswersArePaid() {
        show(isDark = false) { start(7); repeat(30) { if (live.value!!.game.events.orders.none { o -> bank.plan(o.plan)!!.questions > 0 }) { play(isQuiet = true) { search(it.copy(people = it.people.copy(hours = 8.0), events = it.events.copy(orders = emptyList()))) } } } }
        val o = game.events.orders.first { firm.bank.plan(it.plan)!!.questions > 0 }
        val plan = firm.bank.plan(o.plan)!!
        tap("game_tab_COMPANY"); find("game_company", "game_go_orders"); shot("orders"); find("game_orders", "game_order_${o.id}"); find("game_order_offer", "game_order_take")
        until { game.events.orders.first { it.id == o.id }.isTaken }
        val questions = questionsOf(plan.topic, plan.questions, plan.level, if (o.seed != 0L) o.seed else o.id.toLong())
        assertEquals(plan.questions, questions.size)
        questions.forEachIndexed { i, q ->
            rule.onNodeWithTag("game_questions").performScrollToNode(hasTestTag("game_answer")); rule.onNodeWithTag("game_answer").performTextInput(q.expectedAnswers.first()); if (i == 0) shot("question")
            find("game_questions", "game_answer_send"); until { game.events.orders.first { it.id == o.id }.right == i + 1 }
            if (i == 0) shot("answered")
            find("game_questions", "game_answer_send")
        }
        find("game_questions", "game_order_pay"); until { game.events.orders.none { it.id == o.id } }
        shot("paid")
        assertTrue(isThere("game_order_done"))
    }

    @Test fun anEventIsDecided() {
        show { start(7); arrive(bank.stories.first { s -> !s.isUrgent && s.choices.size > 1 && "worker" !in s.text && "{" !in s.text }, null) }
        val e = game.events.open.first()
        tap("game_tab_COMPANY"); shot("company_event"); find("game_company", "game_event_${e.id}"); shot("event")
        val n = (0..3).first { isThere("game_choice_$it") }
        find("game_event", "game_choice_$n"); until { game.events.open.none { it.id == e.id } }
        shot("decided")
    }
}
