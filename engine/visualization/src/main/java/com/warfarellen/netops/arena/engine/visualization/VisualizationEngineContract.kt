package com.warfarellen.netops.arena.engine.visualization

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.model.TopologyHop

enum class VisualizationKind(val labelRu: String) {
    TOPOLOGY_2D("2D Топология"),
    PATH_TRACE("Трассировка пути"),
    DEVICE_ANATOMY("Архитектура узла"),
    COMPETENCY_RADAR("Карта компетенций"),
    PACKET_RFC_GRID("Структура пакета")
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

@Immutable
data class RadarAxisVertex(
    val index: Int,
    val ux: Float,
    val uy: Float,
    val label: String,
    val valueRatio: Float
)

/**
 * Contract for the unified visualization math and layout engine.
 * Handles zoom/pan bounds, 2D path-trace routing, and competency radar geometry.
 */
interface VisualizationEngineContract {
    fun clampScale(scale: Float, minScale: Float = 0.75f, maxScale: Float = 2.5f): Float
    fun zoomBy(current: ViewportTransform, factor: Float, minScale: Float = 0.75f, maxScale: Float = 2.5f): ViewportTransform
    fun stepZoom(current: ViewportTransform, stepDelta: Float): ViewportTransform
    fun resetViewport(): ViewportTransform
    fun computePathTraceLayout(hops: List<TopologyHop>): List<PathTraceNodeLayout>
    fun computeRadarVertices(labels: List<String>, ratios: List<Float>): List<RadarAxisVertex>
}
