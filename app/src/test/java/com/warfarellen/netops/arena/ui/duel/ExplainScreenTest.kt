package com.warfarellen.netops.arena.ui.duel

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.ExplainAi
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.data.content.ExplainBank
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.ExplainCodec
import com.warfarellen.netops.arena.model.ExplainGuard
import com.warfarellen.netops.arena.model.ExplainMove
import com.warfarellen.netops.arena.model.ExplainPlan
import com.warfarellen.netops.arena.model.ExplainProblem
import com.warfarellen.netops.arena.model.TalkLine
import com.warfarellen.netops.arena.ui.text.AppText
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import com.warfarellen.netops.arena.work.AiWork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-hdpi")
class ExplainScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val plan = ExplainPlan(
        "ARP", "Аня", "Привет! Роутер всё время пишет про какой-то ARP. Что это такое?",
        listOf(
            ExplainProblem("Принтер заменили, а IP-адрес оставили старым. Почему ПК ещё пару минут не может печатать?", listOf("В таблице ПК остался старый MAC", "Принтер греется", "IP сменился сам", "Кабель занят"), 0, "Соответствие IP и MAC хранится в кэше", "ПК шлёт кадры на прежний MAC, пока запись не устареет."),
            ExplainProblem("Кто получит вопрос «чей это адрес?» в сети из 20 ПК?", listOf("Только роутер", "Все", "Никто", "Сервер"), 1, "Запрос широковещательный", "Адрес назначения ff:ff:ff:ff:ff:ff."),
            ExplainProblem("ПК открывает сайт в другой стране. Чей MAC он ищет?", listOf("Сайта", "Своего соседа", "Шлюза", "Свой"), 2, "Для чужой сети нужен MAC шлюза", "ARP не выходит за пределы подсети.")
        )
    )
    private val state = MutableStateFlow(ExplainUiState())
    private val company = com.warfarellen.netops.arena.engine.career.LogEntry(1, 0, 1, com.warfarellen.netops.arena.engine.career.LogEntry.Kind.INFO, "", shown = listOf(com.warfarellen.netops.arena.engine.career.Shown("Павел", com.warfarellen.netops.arena.engine.career.Stat.TRUST, 5)))
    private val jobs = kotlinx.coroutines.SupervisorJob()

    /** A write that outlives its test would block the shared store for the next one. */
    @org.junit.After
    fun finishWrites() = rule.waitUntil(5000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        jobs.children.none { it.isActive }
    }

    private val awards = mutableListOf<Pair<Int, Int>>()
    private var reply: Result<String> = Result.success("")

    private lateinit var controller: ExplainController

    private fun show(withAi: Boolean = true) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppText.init(ctx)
        val store = AiConfigStore(ctx)
        // Results of other tests stay in the same store.
        runBlocking { store.writeCache("explain_best", ""); store.writeCache("explain_cases", "") }
        val config = if (withAi) AiModel("m", apiKey = "k").let { AiConfig().with(it).copy(models = AiModels().save(it)) } else AiConfig()
        val scope = CoroutineScope(jobs + Dispatchers.Main.immediate)
        controller = ExplainController(
            scope, state, AiWork(scope), store, ExplainAi { _, _, _, _ -> reply }, { config },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, proof, score, _, _ -> awards += (proof?.points ?: 0) to score ; company }
        )
        if (withAi) state.value = ExplainUiState(plan = plan, talk = listOf(TalkLine(false, plan.opening)))
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { ExplainScreen(controller, EngineerLevel.JUNIOR, withAi, onExit = {}, onOpenTopic = {}) } }
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `talk, exam and result`() {
        show()
        rule.onNodeWithTag("explain_exam").assertIsNotEnabled()
        reply = Result.success("""{"reply":"А кому компьютер задаёт этот вопрос?","understood":[{"idea":1,"quote":"запоминает его в таблице"},{"idea":2,"quote":"спрашивает всех сразу"}]}""")
        rule.onNodeWithTag("talk_input").performTextInput("ARP по IP-адресу узнаёт MAC-адрес соседа и запоминает его в таблице.")
        rule.onNodeWithTag("talk_send").performClick()
        rule.waitUntil(5000) { state.value.talk.size == 3 }
        rule.waitForIdle()
        assertEquals("only what was really said counts", setOf(0), state.value.understood)
        rule.onNodeWithTag("explain_understood").assertExists()
        shot("explain_talk")
        reply = Result.success("""{"answers":[{"number":1,"choice":"A","thinking":"Мне сказали, что адрес запоминается в таблице, значит, там остался старый."},{"number":2,"choice":"NOT_TOLD","thinking":"Мне не сказали, кто получает вопрос."},{"number":3,"choice":"A","thinking":"Раз ищут MAC соседа, наверное, ищут MAC сайта."}]}""")
        rule.onNodeWithTag("explain_exam").performClick()
        rule.waitUntil(5000) { awards.isNotEmpty() }
        rule.waitForIdle()
        assertEquals(listOf(0 to 1), awards)
        shot("explain_result")
        rule.onNodeWithTag("explain_result").performScrollToNode(hasTestTag("explain_problem_2"))
        shot("explain_result_2")
    }

    private fun play(kinds: List<ExplainMove.Kind>) {
        kinds.forEach { kind ->
            val s = state.value
            rule.onNodeWithTag("explain_move_${s.plan!!.steps[s.run!!.step].moves.indexOfFirst { it.kind == kind }}").performScrollTo().performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithTag("explain_exam").performClick()
        rule.waitForIdle()
    }

    @Test
    fun `without AI a case is played by choosing and what was taught decides`() {
        show(withAi = false)
        shot("explain_cases")
        rule.onNodeWithTag("explain_continue").performClick()
        rule.waitForIdle()
        shot("explain_choices")
        play(listOf(ExplainMove.Kind.UNCLEAR, ExplainMove.Kind.CLEAR, ExplainMove.Kind.WRONG, ExplainMove.Kind.UNCLEAR))
        rule.waitUntil(5000) { state.value.best.isNotEmpty() }
        assertEquals(listOf(true, false, false), state.value.result!!.solved)
        assertEquals("a lost explanation is not a wrong one", null, state.value.result!!.answers[2].choice)
        shot("explain_choice_result")
        val first = awards.single().first
        rule.runOnIdle { controller.open(state.value.plan!!.id) }
        rule.waitForIdle()
        play(List(3) { ExplainMove.Kind.CLEAR })
        rule.waitUntil(5000) { state.value.best.values.single().percent == 100 }
        assertEquals("one problem of three proves nothing", 0, first)
        assertEquals(1, awards.last().first)
    }

    @Test
    fun `every built-in case is complete`() {
        val topics = BuiltInContent.topics.map { it.topic.id }
        ExplainBank.cases.forEach { c ->
            assertEquals(c.id, emptyList<String>(), ExplainGuard.problems(c))
            assertTrue(c.id, c.lessonId in topics && c.level in 1..3 && c.novice.isNotBlank())
            assertEquals(c.id, c.problems.size, c.steps.size)
            c.steps.forEachIndexed { i, s ->
                assertEquals(c.id, ExplainMove.Kind.entries.toSet(), s.moves.map { it.kind }.toSet())
                val p = c.problems[i]
                assertTrue(c.id, s.moves.first { it.kind == ExplainMove.Kind.CLEAR }.choice == p.answer)
                assertTrue(c.id, s.moves.first { it.kind == ExplainMove.Kind.WRONG }.choice.let { it in p.options.indices && it != p.answer })
            }
            assertEquals(c.copy(steps = emptyList(), lessonId = null), ExplainCodec.decodeAll(ExplainCodec.encodeAll(listOf(c))).single())
        }
        assertEquals(ExplainBank.cases.size, ExplainBank.cases.map { it.id }.distinct().size)
    }

    @Test
    fun `a line that was not delivered comes back to the field`() {
        show()
        reply = Result.failure(java.io.IOException("no network"))
        rule.onNodeWithTag("talk_input").performTextInput("мой текст")
        rule.onNodeWithTag("talk_send").performClick()
        // The repeat after a failure waits on the main looper, whose clock stands still in tests.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(5, java.util.concurrent.TimeUnit.SECONDS)
        rule.waitUntil(5000) { state.value.error != null }
        rule.waitForIdle()
        rule.onNodeWithTag("talk_input").assertTextContains("мой текст")
        assertEquals(0, state.value.turns)
    }
}
