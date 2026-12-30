package com.warfarellen.netops.arena.ui.screens

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.ai.CategorySyllabus
import com.warfarellen.netops.arena.data.ai.CurriculumCategoryDto
import com.warfarellen.netops.arena.data.ai.SyllabusLesson
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-xhdpi")
class CoursePlanScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var plan by mutableStateOf(
        CategorySyllabus(
            CurriculumCategoryDto("C", "MPLS и Segment Routing", "MPLS", ""),
            listOf(
                SyllabusLesson("Метки и коммутация", 1, "Как маршрутизатор пересылает пакет по метке", listOf("Формат метки" to "20 бит", "Таблица LFIB" to "", "Снятие метки (PHP)" to "")),
                SyllabusLesson("Протокол LDP", 2, "Как соседи раздают метки", listOf("Сессия" to "", "Привязки" to "", "Сбои" to "")),
                SyllabusLesson("Segment Routing", 3, "Метки без LDP", emptyList())
            )
        )
    )
    private var isBusy by mutableStateOf(false)
    private var starts = 0

    private fun show() = rule.setContent {
        NetOpsArenaTheme { CoursePlanScreen(plan, isBusy, onEdit = { plan = it(plan) }, onStart = { starts++ }, onBack = {}) }
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag("course_plan").performScrollToNode(hasTestTag(tag))
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun titles() = plan.lessons.map { it.title }

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun lessonsAreMovedRemovedAndBroughtBack() {
        show()
        shot("course_plan")
        rule.onNodeWithTag("course_plan_up_1").assertIsNotEnabled()
        tap("course_plan_down_1")
        assertEquals(listOf("Протокол LDP", "Метки и коммутация", "Segment Routing"), titles())
        tap("course_plan_remove_2")
        assertEquals(listOf("Протокол LDP", "Segment Routing"), titles())
        tap("course_plan_restore")
        assertEquals(listOf("Протокол LDP", "Метки и коммутация", "Segment Routing"), titles())
        rule.onNodeWithTag("course_plan_start").performClick()
        assertEquals(1, starts)
        rule.runOnIdle { isBusy = true }
        rule.onNodeWithTag("course_plan_start").assertIsNotEnabled()
        rule.runOnIdle { isBusy = false; plan = plan.copy(lessons = emptyList()) }
        rule.onNodeWithTag("course_plan_start").assertIsNotEnabled()
    }

    @Test
    fun aLessonIsChangedAndAdded() {
        show()
        tap("course_plan_edit_1")
        shot("course_plan_editor")
        rule.onNodeWithTag("course_lesson_title").performTextReplacement("протокол ldp")
        rule.onNodeWithTag("course_lesson_save").assertIsNotEnabled()
        rule.onNodeWithTag("course_lesson_title").performTextReplacement("Метки")
        rule.onNodeWithTag("course_lesson_sections").performScrollTo().performTextReplacement("Формат метки\nСтек меток")
        rule.onNodeWithTag("course_lesson_save").assertIsNotEnabled()
        rule.onNodeWithTag("course_lesson_sections").performTextReplacement("Формат метки\n\nСтек меток\nTTL")
        rule.onNodeWithTag("course_lesson_save").assertIsEnabled().performClick()
        assertEquals(SyllabusLesson("Метки", 1, "Как маршрутизатор пересылает пакет по метке", listOf("Формат метки" to "20 бит", "Стек меток" to "", "TTL" to "")), plan.lessons[0])

        tap("course_plan_add")
        rule.onNodeWithTag("course_lesson_title").performTextReplacement("TI-LFA")
        rule.onNodeWithTag("course_lesson_save").performClick()
        assertEquals("TI-LFA", titles().last())
        assertEquals("it stays at the end of the course", 3, plan.lessons.last().tier)
        assertTrue(plan.lessons.last().sections.isEmpty())
    }
}
