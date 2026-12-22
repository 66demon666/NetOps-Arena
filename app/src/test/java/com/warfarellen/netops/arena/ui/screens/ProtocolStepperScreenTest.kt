package com.warfarellen.netops.arena.ui.screens

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProtocolStepperScreenTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tcpHandshakeCanBeSteppedWithPredictions() {
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { ProtocolStepperScreen(onExit = {}) } }
        rule.onNodeWithTag("stepper_open_trace_tcp").performClick()
        // Step 1 asks for the server state first; the reveal happens only after the answer.
        rule.onNodeWithTag("stepper_predict_input").performTextInput("syn-received")
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("stepper_predict_check"))
        rule.onNodeWithTag("stepper_predict_check").performClick()
        rule.onNodeWithTag("stepper_state_1").assertTextEquals("SYN-RECEIVED")
        rule.onNodeWithTag("stepper_state_0").assertTextEquals("SYN-SENT")
    }

    @Test
    fun faultRunLetsYouNameTheStuckState() {
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { ProtocolStepperScreen(onExit = {}) } }
        rule.onNodeWithTag("stepper_open_trace_tcp").performClick()
        rule.onNodeWithTag("stepper_run_fault_0").performClick()
        repeat(3) { rule.onNodeWithTag("stepper_next").performClick() }
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("stepper_diagnose_input"))
        rule.onNodeWithTag("stepper_diagnose_input").performTextInput("SYN-SENT")
        rule.onNodeWithTag("stepper_diagnose_check").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("stepper_state_0"))
        rule.onNodeWithTag("stepper_state_0").assertTextEquals("SYN-SENT")
    }

    @Test
    fun aiButtonsGetTheLearnersPositionAndTheSnapshotHidesTheAnswer() {
        var snapshot: String? = null
        var hinted: com.warfarellen.netops.arena.data.ai.StepperProgress? = null
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                ProtocolStepperScreen(
                    onExit = {},
                    onCoach = { _, p, hint -> if (hint) hinted = p },
                    onSnapshot = { snapshot = it }
                )
            }
        }
        rule.onNodeWithTag("stepper_open_trace_tcp").performClick()
        rule.waitForIdle()
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("stepper_ai_hint"))
        rule.onNodeWithTag("stepper_ai_hint").performClick()
        org.junit.Assert.assertEquals(0, hinted!!.shown)
        org.junit.Assert.assertTrue(snapshot!!.contains("Protocol debugger"))
        org.junit.Assert.assertFalse(snapshot!!.contains("SYN-RECEIVED"))
    }

    @Test
    fun aiTraceIsListedAndOpens() {
        val custom = com.warfarellen.netops.arena.data.content.ProtocolTraceBank.traces.first().copy(id = "ai_quic", titleRu = "QUIC")
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                ProtocolStepperScreen(onExit = {}, ai = com.warfarellen.netops.arena.ui.coach.StepperAiUiState(custom = listOf(custom)))
            }
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("stepper_open_ai_quic"))
        rule.onNodeWithTag("stepper_open_ai_quic").performClick()
        rule.onNodeWithTag("stepper_run_normal").assertExists()
    }
}
