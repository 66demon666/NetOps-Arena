package com.warfarellen.netops.arena.engine.topology

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TopologyGridTest {
    private val engine = ModularTopologyEngine()

    private fun node(id: String, x: Float, y: Float) = TopologyNodeSpec(id, id, "", TopologyNodeType.ROUTER, x, y)

    @Test
    fun `a symmetric scheme stays symmetric`() {
        val at = TopologyGrid.place(listOf(node("l", 0.125f, 0.5f), node("c", 0.5f, 0.5f), node("r", 0.875f, 0.5f)))
        assertEquals(1f, at.getValue("l").x + at.getValue("r").x, 1e-4f)
        assertEquals(TopologyGrid.Point(0.5f, 0.5f), at["c"])
    }

    @Test
    fun `nodes never share a point and a node on its point keeps it`() {
        val at = TopologyGrid.place(listOf(node("late", 0.51f, 0.51f), node("own", 0.5f, 0.5f)))
        assertEquals(TopologyGrid.Point(0.5f, 0.5f), at["own"])
        assertNotEquals(at["own"], at["late"])
    }

    @Test
    fun `placing twice changes nothing`() {
        val nodes = List(20) { node("n$it", (it * 37 % 100) / 100f, (it * 61 % 100) / 100f) }
        val once = TopologyGrid.place(nodes)
        val again = TopologyGrid.place(nodes.map { n -> once.getValue(n.id).let { n.copy(x = it.x, y = it.y) } })
        assertEquals(once, again)
    }

    @Test
    fun `a dropped node does not land on another one`() {
        val other = TopologyGrid.Point(0.5f, 0.5f)
        assertNotEquals(other, TopologyGrid.snap(0.5f, 0.5f, listOf(other)))
    }

    @Test
    fun `added devices do not cover each other`() {
        var g = TopologyGraph(id = "g", title = "", description = "", nodes = emptyList(), links = emptyList())
        repeat(12) { g = engine.addNode(g, "", TopologyNodeType.SWITCH, "", 0.5f, 0.5f) }
        for (a in g.nodes) for (b in g.nodes) if (a.id < b.id) {
            assertTrue("${a.id} ${b.id}", abs(a.x - b.x) > 0.16f || abs(a.y - b.y) > 0.14f)
        }
        assertEquals("the layout must survive a check for overlaps", g, engine.autoLayout(g))
    }

    @Test
    fun `a saved scheme opens as it was even with devices close together`() {
        val g = TopologyGraph(id = "g", title = "t", description = "", nodes = listOf(node("a", 0.5f, 0.5f), node("b", 0.53f, 0.5f)), links = emptyList())
        val opened = engine.fromPlacedJson(engine.exportJson(g))!!
        opened.nodes.zip(g.nodes).forEach { (now, was) ->
            assertEquals(was.x, now.x, 1e-3f)
            assertEquals(was.y, now.y, 1e-3f)
        }
        assertNotEquals(g, engine.arrange(g))
        assertEquals(null, engine.fromPlacedJson("""{"nodes":[{"id":"a"}]}"""))
    }
}
