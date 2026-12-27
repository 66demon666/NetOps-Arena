package com.warfarellen.netops.arena.ui.components

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
@Config(sdk = [34], qualifiers = "ru-w392dp-h400dp-xhdpi")
class AiRatingTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `only a result of one generation is rated, and the rating can be changed`() {
        var ratings by mutableStateOf(AiRatings(runs = mapOf("q1" to "run", "q2" to "run", "q3" to "other")))
        ratings = ratings.copy(onRate = { id, score -> ratings = ratings.copy(scores = ratings.scores + (id to score)) })
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                CompositionLocalProvider(LocalAiRatings provides ratings) {
                    Surface(Modifier.fillMaxSize()) {
                        Column {
                            RateResult("built_in")
                            RateResult("q1", "q3")
                            RateResult("q1", "q2")
                        }
                    }
                }
            }
        }
        rule.onNodeWithTag("rate_run").performClick()
        shot("rating-open")
        rule.onNodeWithTag("rate_run_8").performClick()
        assertEquals(mapOf("run" to 8), ratings.scores)
        rule.onNodeWithTag("rate_run_8").assertDoesNotExist()
        rule.onNodeWithTag("rate_run").performClick()
        rule.onNodeWithTag("rate_run_10").performClick()
        assertEquals(mapOf("run" to 10), ratings.scores)
        shot("rating-given")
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
