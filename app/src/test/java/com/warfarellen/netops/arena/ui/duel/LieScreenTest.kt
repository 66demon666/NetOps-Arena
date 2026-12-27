package com.warfarellen.netops.arena.ui.duel

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsEnabled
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
import com.warfarellen.netops.arena.data.ai.LieAi
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.data.content.LieBank
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.LieTaskGuard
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
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class LieScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val company = com.warfarellen.netops.arena.engine.career.LogEntry(1, 0, 1, com.warfarellen.netops.arena.engine.career.LogEntry.Kind.INFO, "", shown = listOf(com.warfarellen.netops.arena.engine.career.Shown("Павел", com.warfarellen.netops.arena.engine.career.Stat.TRUST, 5)))
    private val jobs = kotlinx.coroutines.SupervisorJob()

    /** A write that outlives its test would block the shared store for the next one. */
    @org.junit.After
    fun finishWrites() = rule.waitUntil(5000) {
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        jobs.children.none { it.isActive }
    }

    private val awards = mutableListOf<Pair<Int, Boolean>>()
    private val state = MutableStateFlow(LieUiState())
    private var reply = ""
    private val task = LieBank.tasks.first()

    private fun show(withAi: Boolean = false) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        AppText.init(ctx)
        val store = AiConfigStore(ctx)
        // Results of other tests stay in the same store.
        runBlocking { store.writeCache("lie_won", "") }
        val config = if (withAi) AiConfig().let { c -> AiModel("m", apiKey = "k").let { c.with(it).copy(models = AiModels().save(it)) } } else AiConfig()
        val scope = CoroutineScope(jobs + Dispatchers.Main.immediate)
        val controller = LieController(
            scope, state, AiWork(scope), store, LieAi { _, _, _, _ -> Result.success(reply) }, { config },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, proof, won, _ -> awards += (proof?.points ?: 0) to won ; company }
        )
        state.value = LieUiState()
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                Surface { LieScreen(controller, EngineerLevel.JUNIOR, withAi, onExit = {}, onOpenTopic = {}) }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { controller.open(task.id) }
        rule.waitForIdle()
    }

    private fun accuse(index: Int, words: String = "") {
        rule.onNodeWithTag("lie_round").performScrollToNode(hasTestTag("lie_statement_$index"))
        rule.onNodeWithTag("lie_statement_$index").performClick()
        if (words.isNotEmpty()) rule.onNodeWithTag("lie_correction").performScrollTo().performTextInput(words)
        shot("lie_picked")
        rule.onNodeWithTag("lie_accuse").performScrollTo().performClick()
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
    fun `built-in tasks are well formed and lead to existing topics`() {
        val topics = BuiltInContent.topics.map { it.topic.id }.toSet()
        LieBank.tasks.forEach {
            assertEquals(it.id, emptyList<String>(), LieTaskGuard.problems(it))
            assertTrue(it.id, it.topicId in topics)
        }
        assertEquals(LieBank.tasks.size, LieBank.tasks.map { it.id }.distinct().size)
        assertTrue("The place of the lie must not be predictable", LieBank.tasks.groupBy { it.lieIndex }.values.all { it.size < LieBank.tasks.size / 2 })
    }

    @Test
    fun `without AI a miss and then the right statement give the weakest proof`() {
        show()
        accuse(0)
        rule.onNodeWithTag("lie_dispute_0").assertDoesNotExist()
        rule.onNodeWithTag("lie_verdict").assertDoesNotExist()
        accuse(task.lieIndex)
        rule.onNodeWithTag("lie_verdict").assertExists()
        rule.onNodeWithTag("lie_next").performScrollTo().assertIsEnabled()
        shot("lie_verdict")
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); awards.isNotEmpty() }
        assertEquals(listOf(1 to true), awards)
    }

    @Test
    fun `the bar follows the checked statements and the last suspect stays`() {
        show()
        val n = task.statements.size
        rule.onNodeWithTag("lie_suspects").assertTextContains("$n из $n", substring = true)
        repeat(n) { i ->
            rule.onNodeWithTag("lie_round").performScrollToNode(hasTestTag("lie_statement_$i"))
            rule.onNodeWithTag("lie_clear_$i", useUnmergedTree = true).performClick()
            if (i == 1) shot("lie_progress")
        }
        assertEquals(listOf(n - 1), state.value.run!!.suspects(task))
        accuse(0)
        assertEquals(1, state.value.run!!.triesLeft)
        rule.onNodeWithTag("lie_suspects").assertTextContains("1 из $n", substring = true)
        rule.runOnIdle { state.value = state.value.copy(run = null) }
        rule.waitForIdle()
        shot("lie_list")
    }

    @Test
    fun `a good explanation is a stronger proof`() {
        reply = """{"grade":"RIGHT","comment":"Да"}"""
        show(withAi = true)
        accuse(task.lieIndex, "MAC шлюза")
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); awards.isNotEmpty() }
        assertEquals(listOf(2 to true), awards)
        assertEquals("Да", state.value.review?.comment)
    }

    @Test
    fun `a dispute wins when the model finds a second mistake`() {
        reply = """{"comment":"Ошибка","isFalse":true}"""
        show(withAi = true)
        accuse(0, "это неверно")
        rule.onNodeWithTag("lie_dispute_0").performScrollTo().performClick()
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); awards.isNotEmpty() }
        assertTrue(state.value.run!!.disputeWon)
        assertEquals(1 to true, awards.single())
    }
}
