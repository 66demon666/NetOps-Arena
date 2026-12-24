package com.warfarellen.netops.arena.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpeningBarTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `a long wait is shown and a short one does not blink`() {
        var isOpening by mutableStateOf(true)
        rule.mainClock.autoAdvance = false
        rule.setContent { OpeningBar(isOpening) }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag(OPENING_BAR_TAG).assertDoesNotExist()
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithTag(OPENING_BAR_TAG).assertExists()
        rule.runOnUiThread { isOpening = false }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag(OPENING_BAR_TAG).assertDoesNotExist()
    }
}
