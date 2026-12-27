package com.warfarellen.netops.arena.ui.usage

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.warfarellen.netops.arena.data.ai.AiPrice
import com.warfarellen.netops.arena.data.ai.AiPriceEdits
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class AiPriceFormTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the price of an unknown model is typed in`() {
        val prices = mutableListOf<AiPrice?>()
        val call = AiCallEntity(1, "r", "", "", "llm.example.com", "my-model", 1L, 1L, true, 10, 0, 5, 0, null, false, false, "")
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                PriceForm(AiUsageReport.of(listOf(call), AiPriceEdits()).byModel.single()) { prices += it }
            }
        }
        rule.onNodeWithTag("ai_usage_price_save").assertIsNotEnabled()
        rule.onNodeWithTag("ai_usage_price_input").performTextReplacement("0,5")
        rule.onNodeWithTag("ai_usage_price_output").performTextReplacement("1.5")
        rule.onNodeWithTag("ai_usage_price_save").assertIsEnabled().performClick()
        assertEquals(listOf(AiPrice(0.5, 0.5, 1.5)), prices)
    }
}
