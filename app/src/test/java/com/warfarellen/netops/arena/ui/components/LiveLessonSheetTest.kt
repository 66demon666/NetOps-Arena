package com.warfarellen.netops.arena.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.warfarellen.netops.arena.data.ai.LiveLesson
import com.warfarellen.netops.arena.data.ai.LiveSection
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import com.warfarellen.netops.arena.work.AiTask
import com.warfarellen.netops.arena.work.AiWorkItem
import com.warfarellen.netops.arena.work.AiWorkState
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
class LiveLessonSheetTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bitmap)) }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `the lesson grows on the screen and its result is opened by the player`() {
        val calls = ArrayList<String>()
        val actions = BackgroundWorkActions({ calls += "open $it" }, {}, { calls += "stop $it" }, {})
        var item by mutableStateOf(AiWorkItem("a", AiTask.COURSE, "Курс: BGP", message = "Составляю план урока"))
        var lessons by mutableStateOf(emptyList<LiveLesson>())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { LiveLessonContent(item, lessons, true, actions) } }
        }
        rule.onNodeWithText("Модель думает", substring = true).assertIsDisplayed()

        item = item.copy(message = "Урок 1 из 6: «Route Reflector»\nПишу раздел 2/3: Защита от петель", done = 40, total = 700)
        lessons = listOf(
            LiveLesson(
                "Route Reflector в iBGP", "Зачем нужен отражатель маршрутов и чем он заменяет полносвязную топологию.",
                listOf(
                    LiveSection("Проблема полносвязного iBGP", "Маршрут от одного iBGP-соседа **не передаётся** другому. Поэтому нужны сессии каждого с каждым.\n\n```sequence\nR1 -> RR: UPDATE\nRR -> R3: UPDATE\n```\n\n> [!KEY] Отражатель ослабляет правило split horizon.", true),
                    LiveSection("Защита от петель", "- **ORIGINATOR_ID**: Router ID источника маршрута\n- **CLUSTER_LIST**: пройденные кластеры\n\nЕсли RR видит в списке свой"),
                    LiveSection("Диагностика")
                )
            )
        )
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("Если RR видит в списке свой").assertIsDisplayed()
        rule.onNodeWithText("Этот раздел ещё не начат").assertIsDisplayed()
        shot("live-lesson")
        rule.onNodeWithTag("live_stop").performClick()

        item = item.copy(waitSeconds = 24)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithText("через 24 с", substring = true).assertIsDisplayed()

        item = item.copy(state = AiWorkState.READY, message = "Готово", payload = "{}", waitSeconds = 0)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("live_open").performClick()
        assertEquals(listOf("stop a", "open a"), calls)
    }

    @Test
    fun `a diagram appears when it is complete`() {
        val whole = "text\n```sequence\nA -> B: SYN\n```\nmore"
        assertEquals(whole, withoutUnfinishedDiagram(whole))
        assertEquals("text", withoutUnfinishedDiagram("text\n```sequence\nA -> B"))
        assertEquals("text", withoutUnfinishedDiagram("text\n```seq"))
        assertEquals("text\n```bash\nip route", withoutUnfinishedDiagram("text\n```bash\nip route"))
    }
}
