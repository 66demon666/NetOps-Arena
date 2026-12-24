package com.warfarellen.netops.arena.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.ui.NetOpsUiState
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.AssistantAction
import com.warfarellen.netops.arena.ui.coach.AssistantUiState
import com.warfarellen.netops.arena.ui.coach.ChatMessage
import com.warfarellen.netops.arena.ui.coach.CoachState
import com.warfarellen.netops.arena.ui.coach.CourseStep
import com.warfarellen.netops.arena.ui.coach.PacketAiUiState
import com.warfarellen.netops.arena.ui.coach.PlanItem
import com.warfarellen.netops.arena.ui.coach.PlanKind
import com.warfarellen.netops.arena.ui.coach.StepperAiUiState
import com.warfarellen.netops.arena.ui.coach.TopicCourse
import com.warfarellen.netops.arena.ui.coach.TopicGenUiState
import com.warfarellen.netops.arena.ui.components.BUSY_SPINNER_TAG
import com.warfarellen.netops.arena.ui.text.AppText
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Buttons that start a long request show a spinner and cannot be pressed twice while it runs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ButtonProgressTest {

    @get:Rule
    val rule = createComposeRule()

    /** Default strings of the chat are read outside composition. */
    @Before
    fun initText() = AppText.init(ApplicationProvider.getApplicationContext())

    private fun show(content: @Composable () -> Unit) =
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { content() } }

    private fun scrollTo(tag: String) {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))
    }

    private fun assertBusy(tag: String, busy: Boolean) {
        rule.onAllNodes(hasTestTag(BUSY_SPINNER_TAG) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
            .assertCountEquals(if (busy) 1 else 0)
        if (busy) rule.onNodeWithTag(tag).assertIsNotEnabled()
    }

    @Test
    fun packetBuilderGenerateAndHint() {
        var ai by mutableStateOf(PacketAiUiState())
        show { PacketBuilderScreen(onExit = {}, ai = ai, onCoach = { _, _, _ -> ai = ai.copy(isCoaching = true) }) }
        assertBusy("builder_ai_generate", false)
        ai = ai.copy(isGenerating = true)
        rule.waitForIdle()
        assertBusy("builder_ai_generate", true)
        ai = ai.copy(isGenerating = false)
        scrollTo("builder_open_build_ping")
        rule.onNodeWithTag("builder_open_build_ping").performClick()
        rule.onNodeWithTag("builder_pool_eth").performClick()
        rule.onNodeWithTag("builder_run").performScrollToNode(hasTestTag("builder_ai_hint"))
        rule.onNodeWithTag("builder_ai_hint").performClick()
        assertBusy("builder_ai_hint", true)
        assertBusy("builder_ai_explain", false)
    }

    @Test
    fun protocolStepperGenerate() {
        show { ProtocolStepperScreen(onExit = {}, ai = StepperAiUiState(isGenerating = true)) }
        assertBusy("stepper_ai_generate", true)
    }

    @Test
    fun protocolStepperGuide() {
        val custom = com.warfarellen.netops.arena.data.content.ProtocolTraceBank.traces.first()
            .copy(id = "ai_x", guide = com.warfarellen.netops.arena.model.TraceGuide())
        show { ProtocolStepperScreen(onExit = {}, traces = emptyList(), ai = StepperAiUiState(custom = listOf(custom), isWritingGuide = true, openTraceId = "ai_x")) }
        rule.onNodeWithTag("stepper_tab_guide").performClick()
        assertBusy("stepper_write_guide", true)
    }

    @Test
    fun dailyDutyShowsProgressOnToday() {
        var state by mutableStateOf(NetOpsUiState())
        val daily = PlanItem(id = "daily", kind = PlanKind.DAILY, title = "Дежурство", subtitle = "", reason = "")
        show {
            TodayScreen(
                uiState = state, coach = CoachState(plan = listOf(daily)), onRunPlanItem = {}, onStartExam = {},
                onSelectDifficulty = {}, onSetWeeklyGoal = {}, onOpenHorizon = {}, onAskAssistant = {},
                onOpenProfile = {}, onToggleTheme = {}, subnetEngine = ModularSubnetEngine(), onOpenTopic = {}
            )
        }
        scrollTo("today_continue")
        assertBusy("plan_daily", false)
        rule.onNodeWithTag("plan_daily").assertIsEnabled()
        state = state.copy(isGeneratingAiQuiz = true)
        rule.waitForIdle()
        assertBusy("plan_daily", true)
    }

    @Test
    fun horizonFactIsOpenOnToday() {
        val coach = CoachState()
        show {
            TodayScreen(
                uiState = NetOpsUiState(), coach = coach, onRunPlanItem = {}, onStartExam = {},
                onSelectDifficulty = {}, onSetWeeklyGoal = {}, onOpenHorizon = {}, onAskAssistant = {},
                onOpenProfile = {}, onToggleTheme = {}, subnetEngine = ModularSubnetEngine(), onOpenTopic = {}
            )
        }
        scrollTo("horizon_card")
        rule.onNodeWithText(coach.horizonCard.summary).assertExists()
    }

    @Test
    fun stepCheckWaitsAndShowsError() {
        var gen by mutableStateOf<TopicGenUiState?>(null)
        val step = CourseStep(key = "a#0", index = 0, title = "Шаг", body = "Текст", articleId = null, isUnlocked = true)
        show {
            CourseStepScreen(
                topicTitle = "OSPF", course = TopicCourse("t", listOf(step)), step = step, aiConfigured = true,
                onBack = {}, onOpenStep = {}, onAsk = {}, gen = gen,
                onCheck = { gen = TopicGenUiState("t", isRunning = true, message = "…") }
            )
        }
        assertBusy("step_check", false)
        rule.onNodeWithTag("step_check").performClick()
        assertBusy("step_check", true)
        gen = TopicGenUiState("t", message = "Нет сети", isError = true)
        rule.waitForIdle()
        assertBusy("step_check", false)
        rule.onNodeWithTag("step_check_error").assertExists()
    }

    @Test
    fun onlyTheLatestAssistantActionSpins() {
        val action = AssistantAction("generate_topic_tasks", "Создать задачи", org.json.JSONObject())
        val state = AssistantUiState(
            messages = listOf(1L, 2L).map { ChatMessage(it, false, "Готово", listOf(action), appliedActions = setOf(0)) }
        )
        show {
            AssistantChat(
                state = state, aiConfigured = true, onSend = {}, onRunAction = { _, _ -> }, onOpenAiSettings = {},
                busyTools = setOf("generate_topic_tasks")
            )
        }
        assertBusy("assistant_action_1_0", false)
        assertBusy("assistant_action_2_0", true)
    }

    @Test
    fun aDeletionByTheAssistantIsNamedByTheAppNotByTheModel() {
        val deletion = AssistantAction("delete_question", "Показать подсказку", org.json.JSONObject())
        show {
            AssistantChat(
                state = AssistantUiState(messages = listOf(ChatMessage(1, false, "x", listOf(deletion)))),
                aiConfigured = true, onSend = {}, onRunAction = { _, _ -> }, onOpenAiSettings = {}
            )
        }
        rule.onNodeWithText("Удалить задачу").assertExists()
        rule.onNodeWithText("подсказку", substring = true).assertDoesNotExist()
    }
}
