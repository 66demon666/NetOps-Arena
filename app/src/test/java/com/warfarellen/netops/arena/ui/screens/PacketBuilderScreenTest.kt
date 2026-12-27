package com.warfarellen.netops.arena.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.content.PacketBuilderBank
import com.warfarellen.netops.arena.ui.coach.PacketAiUiState
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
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

    private fun type(value: String) {
        rule.onNodeWithTag("builder_input").performScrollTo().performTextReplacement(value)
        rule.waitForIdle()
    }

    /** Selects a cell, which may be scrolled away. */
    private fun cell(tag: String) {
        rule.onNodeWithTag("builder_cell_$tag").performScrollTo()
        click("builder_cell_$tag")
    }

    private fun tray(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo()
        click(tag)
    }

    private fun assemblePing() {
        openPing()
        listOf("eth", "ip4", "icmp").forEach { click("builder_pool_$it") }
        click("builder_check_order")
    }

    @Test
    fun pingIsFilledAccordingToTheBrief() {
        rule.setContent(content)
        assemblePing()
        // Each ready value moves the selection on to the next empty cell.
        tray("builder_opt_eth_dst_9C:93:4E:00:00:20")
        tray("builder_opt_eth_src_3C:52:82:4A:10:0A")
        tray("builder_opt_eth_ethertype_0x0800")
        tray("builder_opt_ip4_protocol_6")
        tray("builder_opt_ip4_src_192.168.1.10")
        tray("builder_opt_ip4_dst_192.168.1.20")
        tray("builder_opt_icmp_type_8")
        tray("builder_opt_icmp_code_0")
        type("4097")
        rule.onNodeWithTag("builder_check_fields").assertIsNotEnabled()
        rule.onNodeWithTag("builder_input").performImeAction()
        type("3")
        tray("builder_check_fields")
        // The first wrong cell opens by itself: TTL still holds its usual 64.
        rule.onNodeWithTag("builder_why").assertTextContains("TTL равен 5", substring = true)
        rule.onNodeWithTag("builder_done").assertDoesNotExist()
        type("5")
        cell("ip4_protocol")
        tray("builder_opt_ip4_protocol_1")
        tray("builder_check_fields")
        rule.onNodeWithTag("builder_done").assertExists()
        tray("builder_next")
        rule.onNodeWithTag("builder_pool_dns").assertExists()
    }

    @Test
    fun anyCellCanBeEditedAndGivenBackItsUsualValue() {
        rule.setContent(content)
        assemblePing()
        cell("ip4_dscp")
        type("99")
        // Six bits hold 63 at most.
        rule.onNodeWithTag("builder_input").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        type("46")
        rule.onNode(hasTestTag("builder_cell_ip4_dscp") and hasText("46")).assertExists()
        type("")
        rule.onNode(hasTestTag("builder_cell_ip4_dscp") and hasText("0")).assertExists()
        cell("ip4_flags")
        tray("builder_flag_ip4_flags_DF")
        rule.onNode(hasTestTag("builder_cell_ip4_flags") and hasText("DF")).assertExists()
    }

    @Test
    fun theSelectedCellStaysInViewWhenTheKeyboardOpens() {
        var height by mutableStateOf(800.dp)
        rule.setContent { Box(Modifier.height(height)) { content() } }
        assemblePing()
        cell("ip4_dst")
        // The keyboard takes its room after the cell was selected.
        height = 560.dp
        rule.waitForIdle()
        val node = rule.onNodeWithTag("builder_cell_ip4_dst").fetchSemanticsNode()
        assertTrue(node.positionInRoot.y + node.size.height <= bounds("builder_tray").top + 1f)
    }

    @Test
    fun theBriefCanBeOpenedNextToTheValues() {
        rule.setContent(content)
        assemblePing()
        rule.onNodeWithTag("builder_spec_tray").assertDoesNotExist()
        tray("builder_spec_toggle")
        rule.onNodeWithTag("builder_spec_tray").assertExists()
    }

    @Test
    fun aGeneratedTaskIsDeletedOnlyAfterAQuestion() {
        val own = PacketBuilderBank.byId("build_ping")!!.copy(id = "ai_1", titleRu = "Своя задача")
        var deleted: String? = null
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                PacketBuilderScreen(onExit = {}, ai = PacketAiUiState(custom = listOf(own)), onDeleteCustom = { deleted = it })
            }
        }
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("builder_delete_ai_1"))
        click("builder_delete_ai_1")
        assertNull(deleted)
        click("builder_delete_confirm")
        assertEquals("ai_1", deleted)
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
        assemblePing()
        drag("builder_opt_eth_dst_9C:93:4E:00:00:20", bounds("builder_cell_eth_dst").center)
        rule.onNode(hasTestTag("builder_cell_eth_dst") and hasText("9C:93:4E:00:00:20")).assertExists()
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
    @Config(sdk = [34], qualifiers = "ru-w800dp-h360dp-land")
    fun theTrayStandsBesideThePacketInLandscape() {
        rule.setContent(content)
        openPing()
        click("builder_pool_eth")
        assertTrue(bounds("builder_tray").left >= bounds("builder_canvas").right)
    }
}
