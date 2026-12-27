package com.warfarellen.netops.arena.engine.visualization

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.TopologyHop

enum class VisualizationKind(val labelRu: String) {
    TOPOLOGY_2D(AppText.get(R.string.visualization_2d_topology)),
    PATH_TRACE(AppText.get(R.string.visualization_path_trace)),
    DEVICE_ANATOMY(AppText.get(R.string.visualization_node_architecture)),
    PACKET_RFC_GRID(AppText.get(R.string.visualization_packet_structure))
}

@Immutable
data class ViewportTransform(
    val scale: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f
)

@Immutable
data class PathTraceNodeLayout(
    val index: Int,
    val nx: Float,
    val ny: Float,
    val row: Int,
    val hop: TopologyHop
)

/**
 * Contract for the unified visualization math and layout engine.
 * Handles zoom/pan bounds, and 2D path-trace routing.
 */
interface VisualizationEngineContract {
    fun clampScale(scale: Float, minScale: Float = 0.75f, maxScale: Float = 2.5f): Float
    fun zoomBy(current: ViewportTransform, factor: Float, minScale: Float = 0.75f, maxScale: Float = 2.5f): ViewportTransform
    fun stepZoom(current: ViewportTransform, stepDelta: Float): ViewportTransform
    fun resetViewport(): ViewportTransform
    fun computePathTraceLayout(hops: List<TopologyHop>): List<PathTraceNodeLayout>
}
