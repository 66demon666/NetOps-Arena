package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.up
import com.warfarellen.netops.arena.engine.topology.TopologyGrid
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InteractiveTopologyCanvasGestureTest {

    @get:Rule
    val rule = createComposeRule()

    private val graph = TopologyGraph(
        id = "t", title = "T", description = "",
        nodes = listOf(
            TopologyNodeSpec("a", "A", "", TopologyNodeType.ROUTER, 0.25f, 0.4f),
            TopologyNodeSpec("b", "B", "", TopologyNodeType.SWITCH, 0.75f, 0.4f)
        ),
        links = listOf(TopologyLinkSpec("l1", "a", "b"))
    )

    private fun setUp(
        selected: MutableList<String>,
        moves: MutableList<Triple<String, Float, Float>>,
        toggled: MutableList<String>
    ) {
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                InteractiveTopologyCanvas(
                    graph = graph,
                    modifier = Modifier.fillMaxWidth(),
                    onNodeSelected = { selected += it.id },
                    onMoveNode = { id, x, y -> moves += Triple(id, x, y) },
                    onToggleLink = { toggled += it }
                )
            }
        }
    }

    @Test
    fun `tap on node selects it`() {
        val selected = mutableListOf<String>()
        setUp(selected, mutableListOf(), mutableListOf())
        val surface = rule.onNodeWithTag("topo_surface")
        val size = surface.fetchSemanticsNode().size
        surface.performTouchInput { click(Offset(size.width * 0.25f, size.height * 0.4f)) }
        rule.waitForIdle()
        assertEquals(listOf("a"), selected)
    }

    @Test
    fun `tap on link chip toggles link`() {
        val toggled = mutableListOf<String>()
        setUp(mutableListOf(), mutableListOf(), toggled)
        val surface = rule.onNodeWithTag("topo_surface")
        val size = surface.fetchSemanticsNode().size
        surface.performTouchInput { click(Offset(size.width * 0.5f, size.height * 0.4f)) }
        rule.waitForIdle()
        assertEquals(listOf("l1"), toggled)
    }

    @Test
    fun `dragging a node reports clamped normalised positions`() {
        val moves = mutableListOf<Triple<String, Float, Float>>()
        setUp(mutableListOf(), moves, mutableListOf())
        val surface = rule.onNodeWithTag("topo_surface")
        val size = surface.fetchSemanticsNode().size
        val start = Offset(size.width * 0.25f, size.height * 0.4f)
        surface.performTouchInput {
            down(start)
            moveBy(Offset(60f, 40f))
            moveBy(Offset(40f, 40f))
            up()
        }
        rule.waitForIdle()
        assertEquals("one move per drag", 1, moves.size)
        val last = moves.last()
        assertEquals("a", last.first)
        assertTrue(last.second > 0.25f)
        assertTrue(last.third > 0.4f)
        assertTrue(last.second in NODE_MIN_NORM..NODE_MAX_NORM)
    }

    @Test
    fun `a dragged node lands on the grid until the grid is switched off`() {
        val moves = mutableListOf<Triple<String, Float, Float>>()
        setUp(mutableListOf(), moves, mutableListOf())
        val surface = rule.onNodeWithTag("topo_surface")
        val size = surface.fetchSemanticsNode().size
        fun drag() {
            surface.performTouchInput {
                down(Offset(size.width * 0.25f, size.height * 0.4f))
                moveBy(Offset(50f, 50f))
                moveBy(Offset(7f, 9f))
                up()
            }
            rule.waitForIdle()
        }
        drag()
        val points = TopologyGrid.points.map { it.x to it.y }
        assertTrue(moves.last().let { it.second to it.third } in points)
        rule.mainClock.advanceTimeBy(500)
        rule.onNodeWithTag("topo_tool_grid").performClick()
        drag()
        assertTrue(moves.last().let { it.second to it.third } !in points)
    }

    @Test
    fun `the delete tool removes a link by its line and leaves a protected one`() {
        val deleted = mutableListOf<String>()
        var isDeletable by mutableStateOf(true)
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) {
                InteractiveTopologyCanvas(graph = graph, isLinkDeletable = { isDeletable }, onDeleteLink = { deleted += it })
            }
        }
        rule.onNodeWithTag("topo_tool_delete").performClick()
        val surface = rule.onNodeWithTag("topo_surface")
        val at = TopologyGrid.place(graph.nodes).values.toList()
        fun tapLine() {
            surface.performTouchInput { click(Offset(width * 0.4f, height * (at[0].y + at[1].y) / 2)) }
            rule.waitForIdle()
        }
        tapLine()
        assertEquals(listOf("l1"), deleted)
        isDeletable = false
        rule.waitForIdle()
        tapLine()
        assertEquals(1, deleted.size)
    }
}
