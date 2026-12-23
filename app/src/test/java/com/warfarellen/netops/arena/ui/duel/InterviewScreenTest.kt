package com.warfarellen.netops.arena.ui.duel

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.InterviewAi
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.InterviewPlan
import com.warfarellen.netops.arena.model.InterviewRun
import com.warfarellen.netops.arena.model.InterviewTopic
import com.warfarellen.netops.arena.ui.text.AppText
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import com.warfarellen.netops.arena.work.AiWork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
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
@Config(sdk = [34], qualifiers = "w392dp-h850dp-hdpi")
class InterviewScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val plan = InterviewPlan(
        "Олег", "Провайдер «Север»", "Сетевой инженер", "Здравствуйте, меня зовут Олег.",
        listOf("VLAN", "OSPF", "DHCP", "Поиск сбоя", "Работа с людьми").map { InterviewTopic(it, "Расскажите, как вы работали с темой $it?", listOf("Первое", "Второе")) }
    )
    private val state = MutableStateFlow(InterviewUiState())
    private val awards = mutableListOf<Pair<Int, Int>>()
    private var reply: Result<String> = Result.success("")

    private fun show() {
        AppText.init(ApplicationProvider.getApplicationContext())
        val config = AiModel("m", apiKey = "k").let { AiConfig().with(it).copy(models = AiModels().save(it)) }
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        val controller = InterviewController(
            scope, state, AiWork(scope), InterviewAi { _, _, _, _ -> reply }, { config },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, xp, passed, _, _ -> awards += xp to passed }
        )
        state.value = InterviewUiState(run = InterviewRun.start(plan))
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { InterviewScreen(controller, EngineerLevel.JUNIOR, onExit = {}) } }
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
        assertEquals(listOf(15 to 1), awards)
        shot("interview_feedback")
        rule.onNodeWithTag("interview_feedback").performScrollToNode(hasTestTag("interview_mark_1"))
    }
}
