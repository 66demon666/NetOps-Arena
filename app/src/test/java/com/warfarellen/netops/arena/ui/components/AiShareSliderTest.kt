package com.warfarellen.netops.arena.ui.components

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.data.content.ChallengeBank
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.screens.LabScreen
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
class AiShareSliderTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var share by mutableStateOf<Int?>(null)

    private fun slide(position: Int) = rule.onNodeWithTag("ai_share_slider")
        .performSemanticsAction(SemanticsActions.SetProgress) { it(position.toFloat()) }

    @Test
    fun `the share is set on the practice tab and returned to auto`() {
        val questions = ChallengeBank.allQuestions.mapIndexed { i, q ->
            if (i < 24) q.copy(isCustom = true, sourceLabel = "AI Кеш • m") else q
        }
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                Surface {
                    LabScreen(
                        uiState = NetOpsUiState(isLoaded = true, allEditableQuestions = questions, aiCachePrefs = AiCachePrefs(aiShare = share)),
                        onSetAiShare = { share = it },
                        onOpenLive = {}, onOpenStudio = {}, onOpenWireLab = {}, onOpenAnatomy = {}, onOpenCidr = {}, onOpenQuestionBank = {}, onOpenAiCache = {}
                    )
                }
            }
        }
        rule.onNodeWithTag("ai_share_value").assertTextEquals("Авто")
        slide(1)
        rule.runOnIdle { assertEquals(0, share) }
        slide(4)
        rule.runOnIdle { assertEquals(30, share) }
        rule.onNodeWithTag("ai_share_value").assertTextEquals("30%")
        shot("ai-share")
        slide(0)
        rule.runOnIdle { assertEquals(null, share) }
    }

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
