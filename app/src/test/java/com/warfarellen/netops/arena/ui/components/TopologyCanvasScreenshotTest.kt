package com.warfarellen.netops.arena.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import java.io.File
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the canvas to a PNG when NETOPS_SCREENSHOT_DIR is set; otherwise a no-op smoke test. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w411dp-h900dp-xxhdpi")
class TopologyCanvasScreenshotTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val graph = TopologyGraph(
        id = "shot", title = "Схема ЦОД", description = "",
        nodes = listOf(
            TopologyNodeSpec("wan", "ISP-Edge", "AS65500", TopologyNodeType.CLOUD, 0.12f, 0.5f,
                config = TopologyDeviceConfig(managementIp = "198.51.100.1/30", bgpAsn = 65500)),
            TopologyNodeSpec("fw1", "DMZ-NGFW", "Stateful", TopologyNodeType.FIREWALL, 0.38f, 0.5f),
            TopologyNodeSpec("r1", "Core-R1", "BGP/OSPF", TopologyNodeType.ROUTER, 0.66f, 0.2f,
                config = TopologyDeviceConfig(managementIp = "10.255.0.1/32", ospfArea = 0)),
            TopologyNodeSpec("sw1", "Leaf-SW", "VLAN 100", TopologyNodeType.SWITCH, 0.66f, 0.8f, HopStatus.SUSPECT,
                config = TopologyDeviceConfig(vlanId = 100)),
            TopologyNodeSpec("srv1", "App", "", TopologyNodeType.SERVER, 0.9f, 0.5f),
            TopologyNodeSpec("h1", "Host-1", "", TopologyNodeType.CLIENT, 0.38f, 0.88f, HopStatus.FAIL)
        ),
        links = listOf(
            TopologyLinkSpec("1", "wan", "fw1", "10G", 10, TopologyLinkStatus.UP),
            TopologyLinkSpec("2", "fw1", "r1", "10G", 10, TopologyLinkStatus.UP),
            TopologyLinkSpec("3", "fw1", "r1", "10G", 10, TopologyLinkStatus.DEGRADED),
            TopologyLinkSpec("4", "fw1", "sw1", "10G", 20, TopologyLinkStatus.BLOCKED),
            TopologyLinkSpec("5", "r1", "srv1", "25G", 10, TopologyLinkStatus.UP),
            TopologyLinkSpec("6", "sw1", "srv1", "25G", 10, TopologyLinkStatus.UP),
            TopologyLinkSpec("7", "fw1", "h1", "1G", 10, TopologyLinkStatus.DOWN)
        )
    )

    @Test
    fun renderTopology() {
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                Box(Modifier.fillMaxSize().padding(8.dp)) {
                    InteractiveTopologyCanvas(
                        graph = graph,
                        canvasHeight = 420.dp,
                        animated = false,
                        externalSelectedNodeId = "r1",
                        highlightedPathIds = listOf("wan", "fw1", "r1", "srv1")
                    )
                }
            }
        }
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "topology.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        rule.onNodeWithTag("topo_tool_delete").performClick()
        rule.waitForIdle()
        view.draw(android.graphics.Canvas(bmp))
        File(dir, "topology_delete.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
