package com.warfarellen.netops.arena.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import com.warfarellen.netops.arena.data.ai.AiReasoning
import com.warfarellen.netops.arena.data.ai.ReasoningEffort
import com.warfarellen.netops.arena.data.ai.ReasoningSupport
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AiReasoningSettingsCardTest {

    @get:Rule
    val rule = createComposeRule()

    private var model by mutableStateOf("claude-sonnet-5")
    private var reasoning by mutableStateOf(AiReasoning())

    private fun show() = rule.setContent {
        NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
            AiReasoningSettingsCard(model, ReasoningSupport.of(model), reasoning, { reasoning = it })
        }
    }

    private fun slideTo(position: Int) = rule.onNodeWithTag("ai_reasoning_slider")
        .performSemanticsAction(SemanticsActions.SetProgress) { it(position.toFloat()) }

    @Test
    fun `level is picked, and survives switching thinking off and on`() {
        show()
        slideTo(4)
        rule.runOnIdle { assertEquals(AiReasoning(true, ReasoningEffort.XHIGH), reasoning) }
        rule.onNodeWithTag("ai_reasoning_switch").assertIsOn().performClick()
        rule.onNodeWithTag("ai_reasoning_switch").assertIsOff()
        rule.onNodeWithTag("ai_reasoning_slider").assertDoesNotExist()
        rule.onNodeWithTag("ai_reasoning_switch").performClick()
        rule.runOnIdle { assertEquals(AiReasoning(true, ReasoningEffort.XHIGH), reasoning) }
        slideTo(0)
        rule.runOnIdle { assertEquals(AiReasoning(), reasoning) }
    }

    @Test
    fun `linked to depth it shows what each depth gets, and the own level comes back`() {
        model = "deepseek-v4-pro"
        reasoning = AiReasoning(effort = ReasoningEffort.MAX)
        show()
        rule.onNodeWithTag("ai_reasoning_by_depth").assertIsOff().performClick()
        rule.onNodeWithTag("ai_reasoning_slider").assertDoesNotExist()
        rule.onNodeWithTag("ai_reasoning_at_FAST").assertTextEquals("без размышлений")
        rule.onNodeWithTag("ai_reasoning_at_STANDARD").assertTextEquals("низкий")
        rule.onNodeWithTag("ai_reasoning_at_DEEP").assertTextEquals("высокий")
        rule.onNodeWithTag("ai_reasoning_by_depth").performClick()
        rule.runOnIdle { assertEquals(AiReasoning(effort = ReasoningEffort.MAX), reasoning) }
    }

    @Test
    fun `the card follows what the model can do`() {
        reasoning = AiReasoning(enabled = false)
        model = "claude-sonnet-5-6"
        show()
        rule.onNodeWithTag("ai_reasoning_switch").assertIsOn().assertIsNotEnabled()
        slideTo(3)
        rule.runOnIdle { assertEquals(AiReasoning(true, ReasoningEffort.HIGH), reasoning) }
        model = "gemini-3.5-flash-lite"
        rule.onNodeWithTag("ai_reasoning_switch").assertIsEnabled()
        model = "gpt-4o-mini"
        rule.onNodeWithTag("ai_reasoning_switch").assertDoesNotExist()
        rule.onNodeWithTag("ai_reasoning_slider").assertDoesNotExist()
    }
}
