package com.warfarellen.netops.arena.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-hdpi")
class PacketBuilderScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val content: @Composable () -> Unit = {
        NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { PacketBuilderScreen(onExit = {}) }
    }

    private fun openPing() {
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("builder_open_build_ping"))
        click("builder_open_build_ping")
    }

    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    private fun bounds(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** Drags [tag] so that the finger ends at [target] (root coordinates). */
    private fun drag(tag: String, target: Offset) {
        val from = bounds(tag)
        rule.onNodeWithTag(tag).performTouchInput {
            down(center)
            moveBy(Offset(0f, if (target.y < from.top) -40f else 40f))
            moveTo(target - from.topLeft)
            moveBy(Offset(1f, 0f))
            up()
        }
        rule.waitForIdle()
    }

    private fun assertLayers(vararg names: String) = names.forEachIndexed { i, name ->
        rule.onNode(hasTestTag("builder_chosen_$i") and hasAnyDescendant(hasText(name)), useUnmergedTree = true).assertExists()
    }

    @Test
    fun pingCanBeAssembledAndChecked() {
        rule.setContent(content)
        openPing()
        listOf("eth", "ip4", "icmp").forEach { click("builder_pool_$it") }
        click("builder_check_order")
        // Each value moves the selection on to the next empty cell.
        click("builder_opt_eth_ethertype_0x0800")
        click("builder_opt_ip4_protocol_6")
        rule.onNodeWithTag("builder_check_fields").assertIsNotEnabled()
        click("builder_opt_icmp_type_8")
        click("builder_check_fields")
        // The first wrong cell opens by itself with its explanation.
        rule.onNodeWithTag("builder_why").assertExists()
        rule.onNodeWithTag("builder_done").assertDoesNotExist()
        click("builder_opt_ip4_protocol_1")
        click("builder_check_fields")
        rule.onNodeWithTag("builder_done").assertExists()
        click("builder_next")
        rule.onNodeWithTag("builder_pool_arp").assertExists()
    }

    @Test
    fun wrongOrderKeepsFieldsHidden() {
        rule.setContent(content)
        openPing()
        listOf("ip4", "eth", "icmp").forEach { click("builder_pool_$it") }
        click("builder_check_order")
        // The order is wrong: the layers stay editable and the field step never appears.
        rule.onNodeWithTag("builder_order_result").assertExists()
        rule.onNodeWithTag("builder_check_order").assertExists()
        rule.onNodeWithTag("builder_cell_icmp_type").assertDoesNotExist()
    }

    @Test
    fun layersAreInsertedMovedAndRemovedByDragging() {
        rule.setContent(content)
        openPing()
        drag("builder_pool_icmp", bounds("builder_drop_zone").center)
        assertLayers("ICMP")
        // Above the first header means outside of it.
        drag("builder_pool_eth", bounds("builder_chosen_0").topCenter + Offset(0f, 2f))
        assertLayers("Ethernet II", "ICMP")
        drag("builder_pool_ip4", bounds("builder_drop_zone").center)
        assertLayers("Ethernet II", "ICMP", "IPv4")
        drag("builder_handle_ip4", bounds("builder_chosen_1").topCenter + Offset(0f, 2f))
        assertLayers("Ethernet II", "IPv4", "ICMP")
        drag("builder_handle_icmp", bounds("builder_tray").topCenter + Offset(0f, 10f))
        assertLayers("Ethernet II", "IPv4")
        rule.onNodeWithTag("builder_chosen_2").assertDoesNotExist()
        rule.onNodeWithTag("builder_pool_icmp").assertExists()
    }

    @Test
    fun aValueCanBeDraggedIntoThePacket() {
        rule.setContent(content)
        openPing()
        listOf("eth", "ip4", "icmp").forEach { click("builder_pool_$it") }
        click("builder_check_order")
        drag("builder_opt_eth_ethertype_0x0800", bounds("builder_cell_eth_ethertype").center)
        rule.onNode(hasTestTag("builder_cell_eth_ethertype") and hasText("0x0800")).assertExists()
    }

    @Test
    fun checkedPacketSurvivesTheAppBeingClosed() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent(content)
        openPing()
        listOf("ip4", "eth").forEach { click("builder_pool_$it") }
        click("builder_check_order")
        restoration.emulateSavedInstanceStateRestore()
        assertLayers("IPv4", "Ethernet II")
        rule.onNodeWithTag("builder_order_result").assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h360dp-land")
    fun theTrayStandsBesideThePacketInLandscape() {
        rule.setContent(content)
        openPing()
        click("builder_pool_eth")
        assertTrue(bounds("builder_tray").left >= bounds("builder_canvas").right)
    }
}
