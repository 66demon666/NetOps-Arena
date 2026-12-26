package com.warfarellen.netops.arena.ui.components

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.ai.AiSampling
import com.warfarellen.netops.arena.data.ai.ReasoningChoice
import com.warfarellen.netops.arena.data.ai.ReasoningEffort
import com.warfarellen.netops.arena.data.ai.SamplingParam
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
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
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-xhdpi")
class AiSamplingCardTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var model by mutableStateOf("deepseek-v4-pro")
    private var choice by mutableStateOf<ReasoningChoice>(ReasoningChoice.Off)
    private var sampling by mutableStateOf(AiSampling())

    private fun show() = rule.setContent {
        NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.padding(16.dp)) { AiSamplingCard(model, choice, sampling) { sampling = it } }
            }
        }
    }

    private fun slide(param: SamplingParam, position: Int) = rule.onNodeWithTag("ai_sampling_slider_${param.name}")
        .performSemanticsAction(SemanticsActions.SetProgress) { it(position.toFloat()) }

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `a value is set, shown and returned to auto`() {
        show()
        rule.onNodeWithTag("ai_sampling_value_TEMPERATURE").assertTextEquals("Авто")
        slide(SamplingParam.TEMPERATURE, 4)
        rule.runOnIdle { assertEquals(AiSampling(mapOf(SamplingParam.TEMPERATURE to 0.3)), sampling) }
        rule.onNodeWithTag("ai_sampling_value_TEMPERATURE").assertTextEquals("0,30")
        slide(SamplingParam.TOP_P, 18)
        shot("sampling-sliders")
        slide(SamplingParam.TEMPERATURE, 0)
        rule.runOnIdle { assertEquals(setOf(SamplingParam.TOP_P), sampling.values.keys) }
        rule.onNodeWithTag("ai_sampling_reset").performClick()
        rule.runOnIdle { assertEquals(AiSampling(), sampling) }
        rule.onNodeWithTag("ai_sampling_reset").assertDoesNotExist()
    }

    @Test
    fun `sliders without effect are not shown`() {
        sampling = AiSampling(mapOf(SamplingParam.TEMPERATURE to 0.3))
        choice = ReasoningChoice.Level(ReasoningEffort.LOW)
        show()
        rule.onNodeWithTag("ai_sampling_slider_TEMPERATURE").assertDoesNotExist()
        shot("sampling-thinking")
        model = "claude-sonnet-5-6"
        rule.onNodeWithTag("ai_sampling_slider_TOP_P").assertDoesNotExist()
        model = "my-model"
        SamplingParam.entries.forEach { rule.onNodeWithTag("ai_sampling_slider_${it.name}").assertExists() }
        shot("sampling-unknown")
    }
}
