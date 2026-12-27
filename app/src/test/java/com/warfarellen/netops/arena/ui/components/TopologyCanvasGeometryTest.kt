package com.warfarellen.netops.arena.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TopologyCanvasGeometryTest {

    private fun node(id: String, x: Float, y: Float) =
        TopologyNodeSpec(id, id, "", TopologyNodeType.ROUTER, x, y)

    private fun graph(links: List<TopologyLinkSpec>) = TopologyGraph(
        id = "g", title = "t", description = "",
        nodes = listOf(node("a", 0.2f, 0.5f), node("b", 0.8f, 0.5f)),
        links = links
    )

    private val positions = mapOf("a" to Offset(100f, 200f), "b" to Offset(500f, 200f))

    @Test
    fun `single link stays straight`() {
        val g = computeLinkGeometry(graph(listOf(TopologyLinkSpec("l1", "a", "b"))), positions, emptyList(), 20f)
        assertEquals(1, g.size)
        assertNull(g[0].control)
        assertEquals(Offset(300f, 200f), g[0].mid)
    }

    @Test
    fun `parallel links fan out symmetrically and do not overlap`() {
        val links = listOf(
            TopologyLinkSpec("l1", "a", "b"),
            TopologyLinkSpec("l2", "a", "b"),
            TopologyLinkSpec("l3", "b", "a")
        )
        val g = computeLinkGeometry(graph(links), positions, emptyList(), 20f)
        val mids = g.map { it.mid }
        assertEquals(3, mids.toSet().size)
        // Middle of three stays on the axis, outer ones are mirrored around it.
        assertEquals(200f, mids[1].y, 0.001f)
        assertEquals(mids[0].y - 200f, 200f - mids[2].y, 0.001f)
        assertNotEquals(mids[0].y, mids[2].y)
        // A reversed link must bend to the same side as its siblings (shared normal).
        assertTrue(mids[2].y > 200f != mids[0].y > 200f)
    }

    @Test
    fun `highlighted path direction follows path order`() {
        val links = listOf(TopologyLinkSpec("l1", "a", "b"))
        val fwd = computeLinkGeometry(graph(links), positions, listOf("a", "b"), 20f)[0]
        val back = computeLinkGeometry(graph(links), positions, listOf("b", "a"), 20f)[0]
        assertTrue(fwd.forward)
        assertFalse(back.forward)
    }

    @Test
    fun `hit test prefers topmost node then link chip then background`() {
        val boxes = listOf(
            NodeBox(node("a", 0.2f, 0.5f), Offset(100f, 200f), 40f, 30f),
            NodeBox(node("b", 0.8f, 0.5f), Offset(110f, 200f), 40f, 30f) // overlaps a, drawn later
        )
        val geoms = computeLinkGeometry(
            graph(listOf(TopologyLinkSpec("l1", "a", "b"))),
            mapOf("a" to Offset(100f, 200f), "b" to Offset(500f, 200f)), emptyList(), 20f
        )
        val chip = Size(56f, 40f)
        assertEquals(TopologyHit.Node("b"), hitTest(Offset(105f, 200f), boxes, geoms, chip))
        assertEquals(TopologyHit.Node("a"), hitTest(Offset(65f, 200f), boxes, geoms, chip))
        // caption area below the tile is part of the node
        assertEquals(TopologyHit.Node("a"), hitTest(Offset(65f, 265f), boxes, geoms, chip))
        assertEquals(TopologyHit.Link("l1"), hitTest(Offset(300f, 205f), boxes, geoms, chip))
        assertEquals(TopologyHit.Background, hitTest(Offset(300f, 400f), boxes, geoms, chip))
    }

    @Test
    fun `small tiles still get a minimum touch target`() {
        val b = NodeBox(node("a", 0.5f, 0.5f), Offset(100f, 100f), tileHalf = 10f, captionHeight = 0f, minTouchHalf = 24f)
        assertTrue(b.contains(Offset(100f + 23f, 100f)))
        assertFalse(b.contains(Offset(100f + 30f, 100f)))
    }

    @Test
    fun `clampNorm keeps nodes inside the canvas`() {
        assertEquals(NODE_MIN_NORM, clampNorm(-1f), 0f)
        assertEquals(NODE_MAX_NORM, clampNorm(3f), 0f)
        assertEquals(0.4f, clampNorm(0.4f), 0f)
    }

    @Test
    fun `in the delete mode a link is hit anywhere and even between touching tiles`() {
        val boxes = listOf(
            NodeBox(node("a", 0f, 0f), Offset(100f, 200f), 40f, 30f),
            NodeBox(node("b", 0f, 0f), Offset(170f, 200f), 40f, 30f),
            NodeBox(node("c", 0f, 0f), Offset(600f, 200f), 40f, 30f)
        )
        val geoms = computeLinkGeometry(
            graph(listOf(TopologyLinkSpec("short", "a", "b"), TopologyLinkSpec("long", "b", "c"), TopologyLinkSpec("long2", "b", "c"))),
            boxes.associate { it.id to it.center }, emptyList(), 40f
        )
        fun hit(x: Float, y: Float) = hitTestForDelete(Offset(x, y), boxes, geoms, 12f, 18f)
        assertEquals(TopologyHit.Link("short"), hit(135f, 200f))
        assertEquals(TopologyHit.Node("a"), hit(90f, 200f))
        val quarter = geoms.first { it.link.id == "long2" }.pointAt(0.25f)
        assertEquals(TopologyHit.Link("long2"), hit(quarter.x, quarter.y))
        assertEquals("the caption still belongs to the node", TopologyHit.Node("c"), hit(600f, 265f))
        assertEquals(TopologyHit.Background, hit(400f, 400f))
    }
}
