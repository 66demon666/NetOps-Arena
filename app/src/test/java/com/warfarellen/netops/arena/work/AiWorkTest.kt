package com.warfarellen.netops.arena.work

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.AiThought
import com.warfarellen.netops.arena.data.ai.ThinkingProgress
import com.warfarellen.netops.arena.ui.AiBackground
import com.warfarellen.netops.arena.ui.components.BackgroundWorkActions
import com.warfarellen.netops.arena.ui.components.BackgroundWorkBar
import com.warfarellen.netops.arena.ui.components.BackgroundWorkList
import com.warfarellen.netops.arena.ui.components.LocalAiThinking
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiWorkTest {

    @get:Rule
    val rule = createComposeRule()

    private class MemoryJournal(var text: String = "") : AiWork.Journal {
        override fun read() = text
        override fun write(json: String) { text = json }
    }

    private fun work(journal: AiWork.Journal = AiWork.Journal.None, onFinished: (AiWorkItem) -> Unit = {}) =
        AiWork(CoroutineScope(Dispatchers.Unconfined), journal, onFinished = onFinished)

    @Test
    fun `work cut off by the system is found after a restart`() {
        val journal = MemoryJournal()
        val before = work(journal)
        before.start(AiTask.COURSE, "Course", "…", id = "course") { savePoint("plan"); awaitCancellation() }
        before.start(AiTask.QUIZ, "Quiz", "…", id = "quiz") { ready("4 tasks", "questions") }

        val after = work(MemoryJournal(journal.text)).items.value.associateBy { it.id }
        assertEquals(AiWorkState.INTERRUPTED, after.getValue("course").state)
        assertTrue(after.getValue("course").canResume)
        assertEquals("plan", after.getValue("course").payload)
        assertEquals(AiWorkState.READY, after.getValue("quiz").state)
        assertEquals("questions", after.getValue("quiz").payload)
        assertTrue(work(MemoryJournal("not json")).items.value.isEmpty())
    }

    @Test
    fun `stop resets the screen last and leaves only what can be continued`() {
        val work = work()
        val log = ArrayList<String>()
        work.start(AiTask.TOPIC, "Lesson", "…", id = "a", onStopped = { log += "idle" }) {
            // Some AI calls turn the cancellation into an ordinary failure.
            runCatching { awaitCancellation() }.onFailure { log += "error"; failed("cancelled") }
        }
        work.start(AiTask.COURSE, "Course", "…", id = "b") { savePoint("plan"); awaitCancellation() }
        work.stopAll()
        assertEquals(listOf("error", "idle"), log)
        assertEquals(listOf("b" to AiWorkState.STOPPED), work.items.value.map { it.id to it.state })
    }

    @Test
    fun `an unexpected error is shown and does not crash the app`() {
        val finished = ArrayList<AiWorkItem>()
        var idle = false
        val work = work { finished += it }
        work.start(AiTask.PACKET, "Task", "…", onStopped = { idle = true }) { error("broken") }
        assertEquals("broken", work.items.value.single().message)
        assertEquals(AiWorkState.FAILED, finished.single().state)
        assertTrue(idle)
        work.start(AiTask.QUIZ, "Quiz", "…") { }
        assertEquals("work that ended on its own page is not listed", 1, work.items.value.size)
    }

    @Test
    fun `the service shows the progress, can be stopped from it and ends with the work`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val work = AiBackground.shared(context).work
        work.items.value.forEach { work.dismiss(it.id) }
        val gate = CompletableDeferred<Unit>()
        work.start(AiTask.COURSE, "Курс", "Урок 1", id = "c") { gate.await(); step("Урок 2 из 6", 1, 7); savePoint("{}"); awaitCancellation() }
        val requested = shadowOf(context).nextStartedService
        assertEquals(AiWorkService::class.java.name, requested.component!!.className)

        val controller = Robolectric.buildService(AiWorkService::class.java, requested).create().startCommand(0, 1)
        val service = shadowOf(controller.get())
        assertNotNull(service.lastForegroundNotification)
        gate.complete(Unit)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java)).getNotification(AiWorkNotifications.PROGRESS_ID)
        assertEquals("Урок 2 из 6", shown.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(7, shown.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
        assertFalse(service.isStoppedBySelf)

        controller.withIntent(Intent(context, AiWorkService::class.java).setAction(AiWorkService.ACTION_STOP)).startCommand(0, 2)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(AiWorkState.STOPPED, work.items.value.single().state)
        assertTrue(service.isStoppedBySelf)
        work.dismiss("c")
    }

    @Test
    fun `results made in the background get a notification`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val background = AiBackground.shared(context)
        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        background.isAppVisible = false
        background.work.start(AiTask.QUIZ, "Квиз", "…", id = "q") { ready("Задачи готовы: 4", "{}") }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, manager.size())
        AiWorkNotifications(context).clearDone(background.work.items.value)
        assertEquals(0, manager.size())
        background.isAppVisible = true
        background.work.dismiss("q")
    }

    @Test
    fun `the strip offers the right action`() {
        val calls = ArrayList<String>()
        val actions = BackgroundWorkActions({ calls += "open $it" }, { calls += "resume $it" }, { calls += "stop $it" }, { calls += "dismiss $it" })
        var items by mutableStateOf(listOf(AiWorkItem("a", AiTask.COURSE, "Курс", message = "Урок 2", done = 1, total = 7)))
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { BackgroundWorkBar(items, true, actions, { calls += "all" }) } }
        rule.onNodeWithTag("work_bar_details").performClick()
        items = items + AiWorkItem("b", AiTask.QUIZ, "Квиз", AiWorkState.READY, "Готово", payload = "{}")
        rule.onNodeWithTag("work_bar_open").performClick()
        items = listOf(AiWorkItem("c", AiTask.COURSE, "Курс", AiWorkState.INTERRUPTED, payload = "{}", canResume = true))
        rule.onNodeWithTag("work_bar_resume").performClick()
        rule.onNodeWithTag("work_bar_dismiss").performClick()
        assertEquals(listOf("all", "open b", "resume c", "dismiss c"), calls)
    }

    @Test
    fun `a failed work offers a retry only while it can be repeated`() {
        val calls = ArrayList<String>()
        val actions = BackgroundWorkActions({ calls += "open $it" }, {}, {}, {}, onRetry = { calls += "retry $it" }, canRetry = { it == "a" })
        var items by mutableStateOf(listOf(AiWorkItem("a", AiTask.TOPIC, "Тема", AiWorkState.FAILED, "Нет связи", payload = "topic")))
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { BackgroundWorkBar(items, true, actions, {}) } }
        rule.onNodeWithTag("work_bar_retry").performClick()
        items = listOf(items.single().copy(id = "b"))
        rule.onNodeWithTag("work_bar_retry").assertDoesNotExist()
        rule.onNodeWithTag("work_bar_open").performClick()
        assertEquals(listOf("retry a", "open b"), calls)
    }

    @Test
    fun `the list stops running work and does not open results during a session`() {
        val calls = ArrayList<String>()
        val actions = BackgroundWorkActions({}, {}, { calls += it }, {})
        val items = listOf(
            AiWorkItem("a", AiTask.COURSE, "Курс", message = "Урок 2", done = 1, total = 7),
            AiWorkItem("b", AiTask.QUIZ, "Квиз", AiWorkState.READY, "Готово", payload = "{}")
        )
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { BackgroundWorkList(items, false, actions) } }
        rule.onNodeWithTag("work_stop_a").performClick()
        rule.onNodeWithTag("work_open_b").assertIsNotEnabled()
        assertEquals(listOf("a"), calls)
    }

    @Test
    fun `the thoughts of the first request are shown until it answers`() {
        val work = work()
        lateinit var progress: ThinkingProgress
        work.start(AiTask.COURSE, "Course", "…", id = "a") { progress = kotlin.coroutines.coroutineContext[ThinkingProgress]!!; awaitCancellation() }
        fun shown() = work.thinking.value["a"]?.thought?.text
        progress.onThought("one", AiThought(1, "first"))
        progress.onThought("two", AiThought(1, "second"))
        assertEquals("first", shown())
        progress.onThought("one", null)
        assertEquals("second", shown())

        rule.setContent {
            CompositionLocalProvider(LocalAiThinking provides work.thinking) {
                NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                    BackgroundWorkList(work.items.value, true, BackgroundWorkActions({}, {}, {}, {}))
                }
            }
        }
        rule.onNodeWithTag("ai_thinking").assertExists()
        rule.onNodeWithText("second").assertExists()

        work.stop("a")
        progress.onThought("two", AiThought(2, "late"))
        assertEquals(null, shown())
        rule.onNodeWithTag("ai_thinking").assertDoesNotExist()
    }

    @Test
    fun `work continued as soon as the screen is idle is not dropped by the stopped run`() {
        val work = work()
        val goOn = { work.start(AiTask.COURSE, "Course", "again", id = "a") { awaitCancellation() } }
        work.start(AiTask.COURSE, "Course", "…", id = "a", onStopped = { goOn() }) { savePoint("plan"); awaitCancellation() }
        work.stop("a")
        assertEquals(listOf("again" to AiWorkState.RUNNING), work.items.value.map { it.message to it.state })
    }

    @Test
    fun `work continued right after its failure is shown is not dropped by the failed run`() {
        val work = work()
        work.start(AiTask.COURSE, "Course", "…", id = "a") {
            failed("no money", "plan", canResume = true)
            work.start(AiTask.COURSE, "Course", "again", id = "a") { awaitCancellation() }
        }
        assertEquals(listOf("again" to AiWorkState.RUNNING), work.items.value.map { it.message to it.state })
        work.stop("a")
        assertTrue(work.items.value.isEmpty())
    }
}
