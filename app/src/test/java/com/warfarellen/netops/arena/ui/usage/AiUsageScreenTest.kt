package com.warfarellen.netops.arena.ui.usage

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiBalance
import com.warfarellen.netops.arena.data.ai.AiCall
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiErrorKind
import com.warfarellen.netops.arena.data.ai.AiException
import com.warfarellen.netops.arena.data.ai.AiPrice
import com.warfarellen.netops.arena.data.ai.AiPriceEdits
import com.warfarellen.netops.arena.data.ai.AiRun
import com.warfarellen.netops.arena.data.ai.LiveNetworkSimulatorClient
import com.warfarellen.netops.arena.data.ai.TokenUsage
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-xhdpi")
class AiUsageScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val deepSeek = "api.deepseek.com"
    private val start = 1_798_300_000_000L

    private fun call(
        id: Long, run: String, title: String, activity: AiActivity?, minutes: Int, input: Int, cached: Int, output: Int, thoughts: Int = 0,
        cost: Double? = null, host: String = deepSeek, model: String = "deepseek-flash", error: String = "", stopped: Boolean = false
    ) = AiCallEntity(
        id, run, title, activity?.name.orEmpty(), host, model, start + minutes * 60_000L, 14_300, input > 0, input, cached, output, thoughts,
        cost, false, stopped, error
    )

    private val calls = listOf(
        call(1, "course", "Курс «BGP для дата-центра»", AiActivity.CURRICULUM, 0, 3_200, 0, 5_400, 2_100, 0.00372),
        call(2, "course", "Курс «BGP для дата-центра»", AiActivity.CURRICULUM, 1, 8_900, 6_100, 14_800, 3_000, 0.00932),
        call(3, "course", "Курс «BGP для дата-центра»", AiActivity.CURRICULUM, 3, 0, 0, 0, error = "Сервис перегружен. Попробуйте позже."),
        call(4, "quiz", "Задачи: OSPF", AiActivity.QUIZ, 40, 4_100, 2_048, 3_900, 900, 0.00265),
        call(5, "chat", "", AiActivity.ASSISTANT, 60, 2_500, 0, 700, 0, null, "llm.example.com", "my-model"),
        call(6, "stop", "", AiActivity.LESSON, 70, 0, 0, 0, stopped = true)
    )
    private val balances = listOf(
        KeyBalance("DeepSeek", listOf("deepseek-flash", "deepseek-v4-pro"), KeyBalance.State.Known(AiBalance.Left(listOf(AiBalance.Amount(4.21, "USD"))))),
        KeyBalance("Google Gemini", listOf("gemini-3.5-flash-lite"), KeyBalance.State.NotOffered)
    )

    private var opened: String? = null

    private fun showPage(calls: List<AiCallEntity> = this.calls) = rule.setContent {
        NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
            Surface(Modifier.fillMaxSize()) {
                AiUsagePage(
                    AiUsageReport.of(calls, AiPriceEdits()), AiUsagePeriod.MONTH, balances, onPeriod = {}, onRefresh = {},
                    onPrice = { _, _, _ -> }, onClear = {}, onOpenRun = { opened = it }
                )
            }
        }
    }

    private fun scrollTo(tag: String) = rule.onNodeWithTag("ai_usage_page").performScrollToNode(hasTestTag(tag))

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `requests are added up by generation, activity and model`() {
        val report = AiUsageReport.of(calls, AiPriceEdits())
        assertEquals(listOf("stop", "chat", "quiz", "course"), report.runs.map { it.id })
        val course = report.runs.last()
        assertEquals(3, course.totals.requests)
        assertEquals(0.01304, course.totals.costUsd!!, 1e-9)
        assertEquals(1, course.totals.uncounted)
        assertEquals(AiActivity.CURRICULUM, report.byActivity.first().first)
        val own = report.byModel.single { it.model == "my-model" }
        assertNull(own.totals.costUsd)
        assertNull(own.price)
        assertEquals(1, report.totals.unpriced)
    }

    @Test
    fun `the page shows balance, spending and the log`() {
        showPage()
        rule.onNodeWithText("$4.21").assertExists()
        shot("usage-top")
        scrollTo("ai_usage_totals")
        rule.onNodeWithText("$0.0157").assertExists()
        scrollTo("ai_usage_model_my-model")
        shot("usage-middle")
        scrollTo("ai_usage_clear")
        shot("usage-log")
        scrollTo("ai_usage_run_course")
        rule.onNodeWithTag("ai_usage_run_course").performClick()
        assertEquals("course", opened)
    }

    @Test
    fun `a generation shows each of its requests`() {
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                Surface(Modifier.fillMaxSize()) { AiUsageRunPage(AiUsageReport.of(calls, AiPriceEdits()), "course") }
            }
        }
        shot("usage-run")
        rule.onNodeWithTag("ai_usage_run_page").performScrollToNode(hasText("Сервис перегружен. Попробуйте позже."))
    }

    @Test
    fun `an answer is written to the log with its cost, and a typed price fills the gaps`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        AppText.init(app)
        val db = Room.inMemoryDatabaseBuilder(app, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        val job = Job()
        try {
            val repository = NetOpsRepository(db.netOpsDao())
            val store = AiConfigStore(app)
            val llm = LiveNetworkSimulatorClient()
            val controller = AiUsageController(CoroutineScope(job + Dispatchers.Default), repository, store, llm) { AiConfig() }
            val log = llm.onCall!!
            // A Saturday, so there are no peak hours.
            val saturday = 1_798_243_200_000L
            log(AiCall(AiRun("a", "A"), AiActivity.QUIZ, deepSeek, "deepseek-flash", saturday, 10, TokenUsage(1_000_000, 0, 1_000_000)))
            log(AiCall(null, null, "own.example", "m", saturday, 10, TokenUsage(1_000_000, 500_000, 1_000_000)))
            log(AiCall(null, null, "openrouter.ai", "x", saturday, 10, TokenUsage(10, 0, 10, costUsd = 0.5)))
            log(AiCall(null, null, "own.example", "m", saturday, 10, null, error = AiException(AiErrorKind.NO_NETWORK, "x")))
            var saved = repository.aiCallsSince(0).first()
            assertEquals(listOf(0.75, null, 0.5, null), saved.map { it.costUsd })
            assertEquals("a", saved[0].runId)
            assertEquals(4, saved.map { it.runId }.distinct().size)
            assertTrue(saved[3].error.isNotBlank())

            controller.setPrice("own.example", "m", AiPrice(2.0, 1.0, 4.0))
            saved = repository.aiCallsSince(0).first { list -> list.any { it.costUsd == 5.5 } }
            assertEquals(listOf(0.75, 5.5, 0.5, null), saved.map { it.costUsd })
            log(AiCall(null, null, "own.example", "m", saturday, 10, TokenUsage(1_000_000, 0, 0)))
            assertEquals(2.0, repository.aiCallsSince(0).first().last().costUsd!!, 1e-9)
        } finally {
            job.cancel()
            db.close()
        }
    }
}
