package com.warfarellen.netops.arena.ui.duel

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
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
import com.warfarellen.netops.arena.data.ai.InterviewAi
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.data.content.InterviewBank
import com.warfarellen.netops.arena.model.InterviewCodec
import com.warfarellen.netops.arena.model.InterviewGuard
import com.warfarellen.netops.arena.model.InterviewPlan
import com.warfarellen.netops.arena.model.InterviewRun
import com.warfarellen.netops.arena.model.InterviewTopic
import com.warfarellen.netops.arena.model.InterviewTrack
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
class InterviewScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val plan = InterviewPlan(
        "Олег", "Провайдер «Север»", "Сетевой инженер", "Здравствуйте, меня зовут Олег.",
        listOf("VLAN", "OSPF", "DHCP", "Поиск сбоя", "Работа с людьми").map { InterviewTopic(it, "Расскажите, как вы работали с темой $it?", listOf("Первое", "Второе")) }
    )
    private val state = MutableStateFlow(InterviewUiState())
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

    private lateinit var controller: InterviewController

    private fun show(withAi: Boolean = true) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppText.init(ctx)
        val store = AiConfigStore(ctx)
        // Results of other tests stay in the same store.
        runBlocking { store.writeCache("interview_best", ""); store.writeCache("interview_cases", "") }
        val config = if (withAi) AiModel("m", apiKey = "k").let { AiConfig().with(it).copy(models = AiModels().save(it)) } else AiConfig()
        val scope = CoroutineScope(jobs + Dispatchers.Main.immediate)
        controller = InterviewController(
            scope, state, AiWork(scope), store, InterviewAi { _, _, _, _ -> reply }, { config },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, proof, passed, _, _ -> awards += (proof?.points ?: 0) to passed ; company }
        )
        if (withAi) state.value = InterviewUiState(run = InterviewRun.start(plan))
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { InterviewScreen(controller, EngineerLevel.JUNIOR, withAi, onExit = {}) } }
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
    fun `without AI the chosen answers are scored by the base`() {
        show(withAi = false)
        shot("interview_plans")
        rule.onNodeWithTag("interview_continue").performClick()
        rule.waitForIdle()
        shot("interview_choices")
        fun pick(score: Int) {
            val s = state.value
            rule.onNodeWithTag("interview_answer_${s.choices!!.options(s.run!!).indexOfFirst { it.score == score }}").performScrollTo().performClick()
            rule.waitForIdle()
        }
        pick(2)
        assertEquals("a weak answer brings one more question", 0, state.value.run!!.topic)
        shot("interview_follow_up")
        listOf(3, 4, 4, 1, 4).forEach(::pick)
        rule.waitUntil(5000) { state.value.best.isNotEmpty() }
        assertEquals(listOf(3, 4, 4, 1, 4), state.value.feedback!!.marks.map { it.score })
        assertEquals(DuelBest(80), state.value.best.values.single())
        assertEquals(listOf(1 to 4), awards)
        rule.onNodeWithTag("interview_feedback").performScrollToNode(hasTestTag("duel_company"))
        shot("interview_choice_feedback")
    }

    @Test
    fun `every built-in interview is complete`() {
        assertEquals(InterviewTrack.entries.toSet(), InterviewBank.plans.map { it.track }.toSet())
        InterviewBank.plans.forEach { p ->
            assertEquals(p.id, emptyList<String>(), InterviewGuard.problems(p))
            p.topics.forEach { t ->
                assertEquals("${p.id} ${t.title}", listOf(4, 2, 1), t.answers.map { it.score }.sortedDescending())
                t.answers.forEach { a ->
                    assertEquals("${p.id} ${t.title}", a.score == 2, a.followUp.isNotBlank() && a.next.map { it.score }.toSet() == setOf(3, 1))
                    assertTrue((a.next + a).all { it.comment.isNotBlank() && it.text.isNotBlank() })
                }
            }
            val bare = p.copy(topics = p.topics.map { it.copy(answers = emptyList()) })
            assertEquals(bare, InterviewCodec.decodeAll(InterviewCodec.encodeAll(listOf(p))).single())
        }
    }

    @Test
    fun `talk, skipping and feedback`() {
        show()
        reply = Result.success("""{"move":"FOLLOW_UP","reply":"А что будет с нетегированным кадром на таком порту?"}""")
        rule.onNodeWithTag("talk_input").performTextInput("Делил сеть на отделы, между коммутаторами настраивал транк.")
        rule.onNodeWithTag("talk_send").performClick()
        rule.waitUntil(5000) { state.value.run!!.followUps == 1 }
        rule.waitForIdle()
        shot("interview_talk")
        reply = Result.success("""{"topics":[{"number":1,"score":3,"quote":"между коммутаторами настраивал транк","good":"Есть опыт с транками.","missing":"Не сказано про native VLAN.","better":"Назвал бы разрешённые VLAN и native VLAN."}],"summary":"Основы есть, ответам не хватает деталей.","advice":["Повторить native VLAN"]}""")
        repeat(plan.topics.size) { rule.onNodeWithTag("interview_skip").performClick(); rule.waitForIdle() }
        rule.waitUntil(5000) { awards.isNotEmpty() }
        rule.waitForIdle()
        assertEquals(listOf(0 to 1), awards)
        shot("interview_feedback")
        rule.onNodeWithTag("interview_feedback").performScrollToNode(hasTestTag("interview_mark_1"))
    }
}
