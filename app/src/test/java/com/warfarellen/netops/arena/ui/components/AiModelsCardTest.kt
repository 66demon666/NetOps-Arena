package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiEffortPrefs
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.data.ai.AiReasoning
import com.warfarellen.netops.arena.data.ai.AiService
import com.warfarellen.netops.arena.data.ai.ReasoningChoice
import com.warfarellen.netops.arena.data.ai.at
import com.warfarellen.netops.arena.data.ai.service
import com.warfarellen.netops.arena.ui.AiModelActions
import com.warfarellen.netops.arena.ui.coach.ModelListUi
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-hdpi")
class AiModelsCardTest {

    @get:Rule
    val rule = createComposeRule()

    private var models by mutableStateOf(AiModels())
    private val actions = AiModelActions(
        save = { models = models.save(it) },
        delete = { models = models.remove(it) },
        makeDefault = { models = models.withDefault(it) },
        assign = { activity, id -> models = models.assign(activity, id) },
        setEffort = { activity, effort -> efforts = efforts.with(activity, effort) }
    )
    private var efforts by mutableStateOf(AiEffortPrefs())
    private var connectionsOpened = 0

    private fun config() = AiConfig(models = models, efforts = efforts)

    private fun show() = rule.setContent {
        NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AiModelsCard(models, actions, ModelListUi(), isTesting = false, testStatus = null)
                AiModeSettingsContent(listOf(AiActivity.LESSON), AiModeSettings(config(), actions, onOpenConnections = { connectionsOpened++ }))
            }
        }
    }

    private fun click(tag: String, scroll: Boolean = true) {
        rule.onNodeWithTag(tag).run { if (scroll) performScrollTo() else this }.performClick()
        rule.waitForIdle()
    }

    private fun type(tag: String, text: String) {
        rule.onNodeWithTag(tag).performScrollTo().performTextClearance()
        rule.onNodeWithTag(tag).performTextInput(text)
    }

    @Test
    fun `first model, second model with the same key, choice for lessons, removal`() {
        show()
        rule.onNodeWithTag("save_ai_config_button").performScrollTo().assertIsNotEnabled()
        type("ai_api_key_input", "k1")
        click("save_ai_config_button")
        rule.onNodeWithTag("ai_model_for_LESSON").assertDoesNotExist()

        click("ai_model_add")
        rule.onNodeWithTag("save_ai_config_button").assertIsNotEnabled()
        type("ai_model_input", "gemini-3.5-flash")
        rule.onNodeWithTag("save_ai_config_button").performScrollTo().assertIsEnabled()
        click("save_ai_config_button")
        rule.runOnIdle {
            assertEquals(listOf("gemini-3.5-flash-lite", "gemini-3.5-flash"), models.list.map { it.modelName })
            assertEquals(listOf("k1", "k1"), models.list.map { it.apiKey })
        }

        val second = models.list[1].id
        click("ai_model_for_LESSON")
        click("ai_model_LESSON_$second", scroll = false)
        rule.runOnIdle { assertEquals(mapOf(AiActivity.LESSON to second), models.byActivity) }

        click("ai_model_$second")
        click("ai_model_delete")
        click("ai_model_delete_confirm", scroll = false)
        rule.runOnIdle {
            assertEquals(1, models.list.size)
            assertEquals(emptyMap<AiActivity, String>(), models.byActivity)
        }
    }

    @Test
    fun `a mode shows and changes only its own model, thinking and depth`() {
        val a = AiModel("a", apiKey = "k", modelName = "gemini-3.5-flash")
        models = AiModels().save(a).save(a.copy(id = "b", reasoning = AiReasoning(byDepth = true))).assign(AiActivity.LESSON, "b")
        show()
        rule.onNodeWithTag("ai_mode_kind").assertDoesNotExist()
        rule.onNodeWithTag("ai_model_for_QUIZ").assertDoesNotExist()
        // Until something is chosen here, the setting saved with the model counts.
        rule.onNodeWithTag("ai_reasoning_at_DEEP").performScrollTo().assertTextEquals("высокий")
        click("ai_reasoning_by_depth")
        click("ai_reasoning_switch")
        rule.runOnIdle {
            assertEquals(ReasoningChoice.Off, config().forActivity(AiActivity.LESSON).let { it.reasoningSupport.fit(it.reasoning) })
            assertEquals(null, config().efforts[AiActivity.QUIZ])
            assertEquals(AiReasoning(byDepth = true), models.find("b")!!.reasoning)
        }
    }

    @Test
    fun `a mode without a model leads to the connections`() {
        show()
        click("ai_mode_add_model")
        rule.runOnIdle { assertEquals(1, connectionsOpened) }
    }

    @Test
    fun `a filled in key does not go to another address`() {
        models = AiModels().save(AiModel("a", AiProvider.OPENAI_COMPATIBLE, "k1", "gpt-x", "https://api.openai.com/v1"))
        show()
        click("ai_model_add")
        type("ai_model_input", "other")
        rule.onNodeWithTag("save_ai_config_button").performScrollTo().assertIsEnabled()
        type("ai_base_url_input", "https://openrouter.ai/api/v1")
        rule.onNodeWithTag("save_ai_config_button").performScrollTo().assertIsNotEnabled()
        type("ai_base_url_input", "https://api.openai.com/v1")
        rule.onNodeWithTag("save_ai_config_button").performScrollTo().assertIsEnabled()
    }

    @Test
    fun `a service fills in everything except the key`() {
        show()
        click("ai_service")
        click("ai_service_KIMI", scroll = false)
        rule.onNodeWithTag("ai_get_key").assertExists()
        type("ai_api_key_input", "k1")
        rule.onNodeWithTag("ai_get_key").assertDoesNotExist()
        click("ai_load_models")
        click("ai_preset_kimi-k3.1-pro-highspeed", scroll = false)
        click("save_ai_config_button")
        rule.runOnIdle {
            val saved = models.list.single()
            assertEquals(AiService.KIMI, saved.service)
            assertEquals(listOf("https://api.moonshot.ai/v1", "kimi-k3.1-pro-highspeed", "k1"), listOf(saved.baseUrl, saved.modelName, saved.apiKey))
        }
    }

    @Test
    fun `a server can still be set up by hand`() {
        show()
        click("ai_service")
        click("ai_service_manual_OPENAI_COMPATIBLE", scroll = false)
        type("ai_api_key_input", "k1")
        type("ai_model_input", "my-model")
        rule.onNodeWithTag("save_ai_config_button").performScrollTo().assertIsNotEnabled()
        type("ai_base_url_input", "https://llm.example.com/v1")
        click("save_ai_config_button")
        rule.runOnIdle {
            val saved = models.list.single()
            assertEquals(null, saved.service)
            assertEquals(listOf("https://llm.example.com/v1", "my-model"), listOf(saved.baseUrl, saved.modelName))
        }
    }

    @Test
    fun `the key of one service does not go to another one`() {
        models = AiModels().save(AiModel("a", apiKey = "k1").at(AiService.DEEPSEEK))
        show()
        click("ai_model_add")
        click("ai_service", scroll = false)
        click("ai_service_GROK", scroll = false)
        rule.onNodeWithTag("save_ai_config_button").assertIsNotEnabled()
        click("ai_service", scroll = false)
        click("ai_service_DEEPSEEK", scroll = false)
        rule.onNodeWithTag("save_ai_config_button").assertIsEnabled()
    }
}
