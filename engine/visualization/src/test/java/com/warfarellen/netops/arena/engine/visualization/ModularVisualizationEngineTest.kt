package com.warfarellen.netops.arena.engine.visualization

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.TopologyHop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ModularVisualizationEngineTest {

    private val engine: VisualizationEngineContract = ModularVisualizationEngine()

    @Test
    fun `zoom bounds and reset viewport clamp cleanly`() {
        val initial = engine.resetViewport()
        assertEquals(1.0f, initial.scale, 0.001f)

        val zoomedIn = engine.zoomBy(initial, 5.0f)
        assertEquals(2.5f, zoomedIn.scale, 0.001f)

        val zoomedOut = engine.stepZoom(initial, -1.0f)
        assertEquals(0.75f, zoomedOut.scale, 0.001f)
    }

    @Test
    fun `path trace computes staggered 1-row for small traces and serpentine 2-row for 5+ hops`() {
        val small = listOf(
            TopologyHop("Client", "Host"),
            TopologyHop("Edge", "Gateway"),
            TopologyHop("Core", "BGP")
        )
        val smallLayout = engine.computePathTraceLayout(small)
        assertEquals(3, smallLayout.size)
        assertTrue(smallLayout.all { it.row == 0 })
        assertTrue(smallLayout[0].nx < smallLayout[1].nx && smallLayout[1].nx < smallLayout[2].nx)

        val large = (1..6).map { TopologyHop("H$it", "Hop $it", HopStatus.OK) }
        val largeLayout = engine.computePathTraceLayout(large)
        assertEquals(6, largeLayout.size)
        assertTrue(largeLayout.take(3).all { it.row == 0 })
        assertTrue(largeLayout.drop(3).all { it.row == 1 })
        // Row 1 runs right-to-left serpentine to prevent crossing links
        assertTrue(largeLayout[3].nx > largeLayout[4].nx && largeLayout[4].nx > largeLayout[5].nx)
    }
}
