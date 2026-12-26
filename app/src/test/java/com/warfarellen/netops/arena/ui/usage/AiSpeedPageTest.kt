package com.warfarellen.netops.arena.ui.usage

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiPriceEdits
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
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
class AiSpeedPageTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var nextId = 1L

    private fun call(activity: AiActivity?, model: String, ms: Long, output: Int, error: String = "", stopped: Boolean = false) = AiCallEntity(
        nextId, "r$nextId", "", activity?.name.orEmpty(), "api.example.com", model, 1_798_300_000_000L + nextId++ * 60_000L, ms, output > 0,
        1_000, 0, output, output / 4, null, false, stopped, error
    )

    private val log = listOf(
        call(AiActivity.LESSON, "deepseek-v4-pro", 40_000, 2_000), call(AiActivity.LESSON, "deepseek-v4-pro", 60_000, 3_000),
        call(AiActivity.LESSON, "deepseek-v4-pro", 125_000, 4_000), call(AiActivity.QUIZ, "deepseek-v4-pro", 30_000, 1_500),
        call(AiActivity.LESSON, "gemini-3.5-flash-lite", 9_000, 2_400), call(AiActivity.QUIZ, "gemini-3.5-flash-lite", 6_000, 1_400),
        call(AiActivity.QUIZ, "deepseek-flash", 11_000, 1_700), call(AiActivity.QUIZ, "deepseek-flash", 14_000, 1_900),
        call(AiActivity.ASSISTANT, "my-model", 3_400, 180),
        call(AiActivity.QUIZ, "deepseek-flash", 90_000, 10, error = "x"), call(AiActivity.QUIZ, "deepseek-flash", 90_000, 10, stopped = true),
        call(AiActivity.QUIZ, "deepseek-flash", 90_000, 0), call(null, "deepseek-flash", 1_000, 3)
    )

    private val scores = mapOf("r1" to 9, "r2" to 8, "r4" to 7, "r5" to 6, "r6" to 5, "r7" to 8, "r9" to 9)
    private val quality = AiUsageReport.of(log, AiPriceEdits(), scores).quality

    private fun show(log: List<AiCallEntity>, dark: Boolean = true) = rule.setContent {
        NetOpsArenaTheme(darkTheme = dark, dynamicColor = false) {
            Surface(Modifier.fillMaxSize()) { AiSpeedPage(AiSpeedReport.of(log), AiUsagePeriod.MONTH, onPeriod = {}, quality = quality) }
        }
    }

    private fun scrollTo(tag: String) = rule.onNodeWithTag("ai_speed_page").performScrollToNode(hasTestTag(tag))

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
    fun `speed is counted from finished answers only`() {
        val report = AiSpeedReport.of(log)
        assertEquals(9, report.calls.size)
        assertEquals(listOf("gemini-3.5-flash-lite", "deepseek-flash", "my-model", "deepseek-v4-pro"), report.byModel.map { it.model.model })
        assertEquals(setOf(AiActivity.LESSON, AiActivity.QUIZ, AiActivity.ASSISTANT), report.byActivity.map { it.first }.toSet())
        val pro = report.byActivity.single { it.first == AiActivity.LESSON }.second.last()
        assertEquals("the median, not the average", 60_000L to 3_000, pro.typicalMs to pro.typicalOutput)
        assertEquals(40.0, pro.tokensPerSecond, 1e-9)
        val quiz = report.only(AiActivity.QUIZ)
        assertEquals(12_500L, quiz.byModel.single { it.model.model == "deepseek-flash" }.typicalMs)
        assertEquals("colours do not move", report.models, quiz.models)
    }

    @Test
    fun `an axis has round marks up to the largest value`() {
        assertEquals(listOf(0.0, 50.0, 100.0, 150.0), axisTicks(125.0))
        assertEquals(listOf(0.0, 1000.0, 2000.0, 3000.0, 4000.0), axisTicks(4000.0))
        assertEquals(1, axisTicks(0.7).count { it >= 0.7 })
    }

    @Test
    fun `the page shows charts, a tapped answer and one mode`() {
        show(log)
        shot("speed-top")
        scrollTo("ai_speed_canvas")
        // The longest answer stands near the upper right corner.
        rule.onNodeWithTag("ai_speed_canvas").performTouchInput { click(Offset(right * 0.95f, height * 0.25f)) }
        rule.onNodeWithTag("ai_speed_selected").assertExists()
        shot("speed-dots")
        scrollTo("ai_speed_modes")
        shot("speed-modes")
        scrollTo("ai_speed_mode")
        rule.onNodeWithTag("ai_speed_mode").performClick()
        rule.onNodeWithTag("ai_speed_mode_QUIZ").performClick()
        shot("speed-quiz")
        rule.onNodeWithTag("ai_speed_models").assertExists()
    }

    @Test
    fun `one answer and an empty log are fine`() {
        show(log.take(1), dark = false)
        scrollTo("ai_speed_canvas")
        shot("speed-one-light")
    }

    @Test
    fun `without answers the page says so`() {
        show(log.takeLast(1))
        rule.onNodeWithTag("ai_speed_models").assertDoesNotExist()
    }

    @Test
    fun `ratings are compared with the tokens they took`() {
        val lesson = quality.byActivity.single { it.first == AiActivity.LESSON }.second
        assertEquals("more points for a token come first", listOf("deepseek-v4-pro", "gemini-3.5-flash-lite"), lesson.map { it.model.model })
        assertEquals("(9 + 8) points for 3000 + 4000 tokens", 17_000.0 / 7_000, lesson.first().pointsPerThousand!!, 1e-9)
        assertEquals(2 to 8.5, lesson.first().rated to lesson.first().averageScore)
        assertEquals("only rated generations count", 7, quality.byModel.sumOf { it.rated })
        show(log)
        scrollTo("ai_quality_models")
        shot("quality-models")
        scrollTo("ai_quality_modes")
        shot("quality-modes")
    }
}
