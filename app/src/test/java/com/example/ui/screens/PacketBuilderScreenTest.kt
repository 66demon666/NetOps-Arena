package com.example.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.ui.theme.NetOpsArenaTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PacketBuilderScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private fun scrollTo(tag: String) {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag(tag))
    }

    private fun click(tag: String) {
        scrollTo(tag)
        rule.onNodeWithTag(tag).performClick()
    }

    @Test
    fun pingCanBeAssembledAndChecked() {
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { PacketBuilderScreen(onExit = {}) } }
        rule.onNodeWithTag("builder_open_build_ping").performClick()
        listOf("eth", "ip4", "icmp").forEach { click("builder_pool_$it") }
        click("builder_check_order")
        // Fields appear only once the order is right.
        scrollTo("builder_opt_icmp_type_8")
        click("builder_opt_icmp_type_8")
        click("builder_check_fields")
        scrollTo("builder_reset")
        rule.onNodeWithTag("builder_reset").assertIsDisplayed()
    }

    @Test
    fun wrongOrderKeepsFieldsHidden() {
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { PacketBuilderScreen(onExit = {}) } }
        rule.onNodeWithTag("builder_open_build_ping").performClick()
        listOf("ip4", "eth", "icmp").forEach { click("builder_pool_$it") }
        click("builder_check_order")
        // The order is wrong: the layers stay editable and the field step never appears.
        rule.onNodeWithTag("builder_check_order").assertExists()
        rule.onNodeWithTag("builder_opt_icmp_type_8").assertDoesNotExist()
    }
}
