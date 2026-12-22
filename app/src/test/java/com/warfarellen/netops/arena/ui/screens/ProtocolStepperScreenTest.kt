package com.warfarellen.netops.arena.ui.screens

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) =
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { content() } }

    private fun scrollTo(tag: String) = rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))

    @Test
    fun tcpHandshakeIsSteppedWithoutQuestions() {
        show { ProtocolStepperScreen(onExit = {}) }
        rule.onNodeWithTag("stepper_open_trace_tcp").performClick()
        rule.onNodeWithTag("stepper_next").performClick()
        rule.onNodeWithTag("stepper_state_0").assertTextEquals("SYN-SENT")
        rule.onNodeWithTag("stepper_state_1").assertTextEquals("SYN-RECEIVED")
        rule.onNodeWithText("Server: LISTEN → SYN-RECEIVED").assertExists()
        scrollTo("stepper_fields")
        rule.onNodeWithText("Window scale").assertExists()
    }

    @Test
    fun aTapOnAMessageOpensItsStep() {
        show { ProtocolStepperScreen(onExit = {}) }
        rule.onNodeWithTag("stepper_open_trace_tcp").performClick()
        scrollTo("stepper_message_2")
        rule.onNodeWithTag("stepper_message_2").performScrollTo().performClick()
        rule.waitForIdle()
        scrollTo("stepper_state_1")
        rule.onNodeWithTag("stepper_state_1").assertTextEquals("ESTABLISHED")
    }

    @Test
    fun aFailureIsOpenedFromTheGuideAndExplained() {
        show { ProtocolStepperScreen(onExit = {}) }
        rule.onNodeWithTag("stepper_open_trace_tcp").performClick()
        rule.onNodeWithTag("stepper_tab_guide").performClick()
        rule.onNodeWithText("CLOSE-WAIT").assertExists()
        scrollTo("stepper_guide_fault_1")
        rule.onNodeWithTag("stepper_guide_fault_1").performClick()
        rule.onNodeWithTag("stepper_state_1").assertTextEquals("CLOSED")
        scrollTo("stepper_fault")
        rule.onNodeWithTag("stepper_fault").assertExists()
    }

    @Test
    fun theGuideLinksToAnExistingTopicOnly() {
        var opened: String? = null
        show { ProtocolStepperScreen(onExit = {}, topicTitle = { if (it == "top_dhcp") "DHCP" else null }, onOpenTopic = { opened = it }) }
        rule.onNodeWithTag("stepper_open_trace_dhcp").performClick()
        rule.onNodeWithTag("stepper_tab_guide").performClick()
        scrollTo("stepper_guide_topic")
        rule.onNodeWithTag("stepper_guide_topic").performClick()
        org.junit.Assert.assertEquals("top_dhcp", opened)
    }

    @Test
    fun aQuestionGoesToTheAiWithTheOpenStep() {
        var snapshot: String? = null
        var asked: Pair<com.warfarellen.netops.arena.data.ai.StepperProgress, String>? = null
        show { ProtocolStepperScreen(onExit = {}, onExplain = { _, p, q -> asked = p to q }, onSnapshot = { snapshot = it }) }
        rule.onNodeWithTag("stepper_open_trace_tcp").performClick()
        rule.onNodeWithTag("stepper_next").performClick()
        scrollTo("stepper_ask_input")
        rule.onNodeWithTag("stepper_ask_input").performTextInput("Зачем ISN?")
        scrollTo("stepper_ai_explain")
        rule.onNodeWithTag("stepper_ai_explain").performScrollTo().performClick()
        org.junit.Assert.assertEquals(1, asked!!.first.shown)
        org.junit.Assert.assertEquals("Зачем ISN?", asked!!.second)
        org.junit.Assert.assertTrue(snapshot!!.contains("LISTEN -> SYN-RECEIVED"))
    }

    @Test
    fun anOldAiTraceOpensAndCanGetItsGuide() {
        // The form saved before the debugger became a reference: a prediction, a diagnosis question, no fields and no guide.
        val saved = """[{"id":"ai_quic","title":"QUIC","rfc":"RFC 9000","summary":"s","actors":["Client","Server"],"initial":{"Client":"Idle","Server":"Idle"},
            "steps":[{"from":"Client","to":"Server","message":"Initial","detail":"d","states":{"Client":"Handshake"},"lost":false,"predict":{"actor":"Client","prompt":"?","answers":["Handshake"]}}],
            "faults":[{"id":"f1","title":"UDP 443 blocked","symptom":"s","steps":[{"from":"Client","to":"Server","message":"Initial","detail":"d","states":{},"lost":true}],"question":"q","answers":["Idle"],"explanation":"e"}]}]"""
        val custom = com.warfarellen.netops.arena.model.ProtocolTraceCodec.decodeAll(saved)
        var requested: String? = null
        show {
            ProtocolStepperScreen(
                onExit = {}, ai = com.warfarellen.netops.arena.ui.coach.StepperAiUiState(custom = custom), onWriteGuide = { requested = it.id }
            )
        }
        scrollTo("stepper_open_ai_quic")
        rule.onNodeWithTag("stepper_open_ai_quic").performClick()
        rule.onNodeWithTag("stepper_run").assertExists()
        rule.onNodeWithTag("stepper_next").performClick()
        rule.onNodeWithTag("stepper_state_0").assertTextEquals("Handshake")
        rule.onNodeWithTag("stepper_tab_guide").performClick()
        rule.onNodeWithTag("stepper_write_guide").performClick()
        org.junit.Assert.assertEquals("ai_quic", requested)
        rule.onNodeWithText("RFC 9000").assertExists()
    }

    @Test
    fun builtInTracesSurviveTheCodec() {
        val bank = com.warfarellen.netops.arena.data.content.ProtocolTraceBank.traces
        val codec = com.warfarellen.netops.arena.model.ProtocolTraceCodec
        org.junit.Assert.assertEquals(bank, codec.decodeAll(codec.encodeAll(bank)))
    }
}
