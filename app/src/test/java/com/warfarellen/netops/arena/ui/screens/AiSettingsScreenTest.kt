package com.warfarellen.netops.arena.ui.screens

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiDepthPrefs
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.data.ai.AiPromptEdits
import com.warfarellen.netops.arena.ui.AiModelActions
import com.warfarellen.netops.arena.ui.AiSettingsPage
import com.warfarellen.netops.arena.ui.coach.ModelListUi
import com.warfarellen.netops.arena.ui.components.AiModeSettings
import com.warfarellen.netops.arena.ui.components.LocalAiModeSettings
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class AiSettingsScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private var pages by mutableStateOf(listOf<AiSettingsPage>(AiSettingsPage.Main))
    private var config by mutableStateOf(
        AiConfig(
            models = AiModels().save(AiModel(id = "m", apiKey = "k", modelName = "gemini-3.5-flash")),
            depth = AiDepthPrefs().with(AiActivity.QUIZ, AiDepth.DEEP)
        )
    )
    private val actions = AiModelActions(
        setDepth = { a, d -> config = config.copy(depth = config.depth.with(a, d)) },
        setPrompt = { p, text -> config = config.copy(prompts = config.prompts.with(p, text)) },
        resetPrompts = { config = config.copy(prompts = AiPromptEdits()) }
    )

    private fun show() = rule.setContent {
        NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
            CompositionLocalProvider(LocalAiModeSettings provides AiModeSettings(config, actions, onOpenAll = {})) {
                AiSettingsScreen(pages, ModelListUi(), onOpen = { pages = pages + it }, onBack = { pages = pages.dropLast(1) })
            }
        }
    }

    private fun click(tag: String, scroll: Boolean = false) {
        rule.onNodeWithTag(tag).run { if (scroll) performScrollTo() else this }.performClick()
        rule.waitForIdle()
    }

    /** The list of prompts is read and searched in the background. */
    private fun waitFor(tag: String) = rule.waitUntil(5_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun openPrompt(prompt: AiPrompt) {
        waitFor("ai_prompts_list")
        rule.onNodeWithTag("ai_prompts_list").performScrollToNode(hasTestTag("ai_prompt_${prompt.name}"))
        click("ai_prompt_${prompt.name}")
    }

    @Test
    fun `every mode is listed with its settings and opens them and its prompts`() {
        show()
        AiActivity.modes.forEach { rule.onNodeWithTag("ai_settings_${it.name}", useUnmergedTree = false).assertExists() }
        rule.onNodeWithTag("ai_settings_QUIZ").assertTextContains("gemini-3.5-flash", substring = true).assertTextContains("глубоко", substring = true)
        click("ai_settings_QUIZ", scroll = true)
        rule.onNodeWithTag("ai_depth_slider_QUIZ").assertExists()
        click("ai_settings_mode_prompts", scroll = true)
        waitFor("ai_prompt_QUIZ_SYSTEM")
        rule.onNodeWithTag("ai_prompt_LESSON_SYSTEM").assertDoesNotExist()
        click("ai_connection_back"); click("ai_connection_back")
        rule.onNodeWithTag("ai_models_card").assertExists()
    }

    /**
     * A page that got the reused layout of the previous one took taps but was never drawn on a phone, so the app looked
     * frozen. Drawing off screen does not show it, therefore the reuse itself is checked.
     */
    @Test
    fun `a page never reuses the layout of the page before it`() {
        show()
        fun layout() = rule.onNodeWithTag("ai_connection_screen").fetchSemanticsNode().layoutInfo
        var last = layout()
        fun open(tag: String, scroll: Boolean = false) {
            click(tag, scroll)
            assertNotSame(tag, last, layout())
            last = layout()
        }
        open("ai_settings_QUIZ", scroll = true)
        open("ai_settings_mode_prompts", scroll = true)
        open("ai_connection_back")
        open("ai_connection_back")
        open("ai_settings_prompts", scroll = true)
    }

    @Test
    fun `a prompt is changed, checked, shown as the model gets it and returned to standard`() {
        val p = AiPrompt.LIE_DISPUTE
        pages = listOf(AiSettingsPage.Prompts(null))
        show()
        waitFor("ai_prompts_search")
        rule.onNodeWithTag("ai_prompts_search").performTextInput(p.title)
        // The search leaves only what was found.
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("ai_prompt_LESSON_SYSTEM").fetchSemanticsNodes().isEmpty() }
        openPrompt(p)
        rule.onNodeWithTag("ai_prompt_save").assertIsNotEnabled()

        rule.onNodeWithTag("ai_prompt_text").performTextReplacement("Judge {{topik}}")
        rule.onNodeWithTag("ai_prompt_save").assertIsNotEnabled()
        rule.onNodeWithTag("ai_prompt_text").performTextReplacement("Judge ")
        click("ai_prompt_value"); click("ai_prompt_value_topic")
        rule.onNodeWithTag("ai_prompt_text").assertTextContains("Judge {{topic}}")
        click("ai_prompt_tab_PREVIEW")
        val about = p.placeholders.first { it.name == "topic" }.about
        if (!p.hasBeenSent) rule.onNodeWithTag("ai_prompt_preview").assertTextContains("Judge ‹$about›")
        rule.onNodeWithTag("ai_prompt_save").assertIsEnabled()
        click("ai_prompt_save")
        rule.runOnIdle { assertEquals("Judge {{topic}}", config.prompts[p]?.text) }

        openPrompt(p)
        click("ai_prompt_reset"); click("ai_prompt_reset_confirm")
        rule.runOnIdle { assertTrue(config.prompts.changed.isEmpty()) }
        rule.onNodeWithTag("ai_prompt_text").assertTextContains(p.defaultText)
    }

    @Test
    fun `leaving asks about unsaved text, and a discarded one does not come back`() {
        val p = AiPrompt.LIE_DISPUTE
        pages = listOf(AiSettingsPage.Prompts(AiActivity.LIE))
        show()
        openPrompt(p)
        rule.onNodeWithTag("ai_prompt_text").performTextReplacement("Draft")
        click("ai_prompt_back")
        rule.onNodeWithTag("ai_prompt_editor").assertExists()
        click("ai_prompt_leave_discard")
        openPrompt(p)
        rule.onNodeWithTag("ai_prompt_text").assertTextContains(p.defaultText)
        rule.runOnIdle { assertTrue(config.prompts.changed.isEmpty()) }
    }
}
