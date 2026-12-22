package com.warfarellen.netops.arena.engine.visualization

import com.warfarellen.netops.arena.model.TopologyHop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class ModularVisualizationEngine : VisualizationEngineContract {

    override fun clampScale(scale: Float, minScale: Float, maxScale: Float): Float {
        return scale.coerceIn(minScale, maxScale)
    }

    override fun zoomBy(
        current: ViewportTransform,
        factor: Float,
        minScale: Float,
        maxScale: Float
    ): ViewportTransform {
        val nextScale = clampScale(current.scale * factor, minScale, maxScale)
        return current.copy(scale = nextScale)
    }

    override fun stepZoom(current: ViewportTransform, stepDelta: Float): ViewportTransform {
        val nextScale = clampScale(current.scale + stepDelta)
        return current.copy(scale = nextScale)
    }

    override fun resetViewport(): ViewportTransform = ViewportTransform(scale = 1f, panX = 0f, panY = 0f)

    override fun computePathTraceLayout(hops: List<TopologyHop>): List<PathTraceNodeLayout> {
        if (hops.isEmpty()) return emptyList()
        if (hops.size == 1) {
            return listOf(PathTraceNodeLayout(index = 0, nx = 0.5f, ny = 0.5f, row = 0, hop = hops.first()))
        }

        // For 2..4 hops: clean 1-row staggered flow so packets show clear vector curve
        if (hops.size <= 4) {
            val count = hops.size
            val leftMargin = 0.14f
            val span = 0.72f
            return hops.mapIndexed { idx, hop ->
                val t = idx.toFloat() / (count - 1).coerceAtLeast(1)
                val nx = leftMargin + span * t
                val ny = when {
                    count == 2 -> 0.5f
                    idx % 2 == 0 -> 0.40f
                    else -> 0.62f
                }
                PathTraceNodeLayout(index = idx, nx = nx, ny = ny, row = 0, hop = hop)
            }
        }

        // For 5+ hops: serpentine S-curve across 2 rows so wide mobile traces stay readable
        val splitIndex = (hops.size + 1) / 2
        return hops.mapIndexed { idx, hop ->
            val row = if (idx < splitIndex) 0 else 1
            val colCount = if (row == 0) splitIndex else (hops.size - splitIndex).coerceAtLeast(1)
            val rawCol = if (row == 0) idx else (idx - splitIndex)
            // Serpentine right-to-left on row 1 so links never cross diagonally
            val col = if (row == 0) rawCol else (colCount - 1 - rawCol)
            val nx = if (colCount == 1) {
                0.5f
            } else {
                0.15f + 0.70f * (col.toFloat() / (colCount - 1))
            }
            val ny = if (row == 0) 0.28f else 0.74f
            PathTraceNodeLayout(index = idx, nx = nx, ny = ny, row = row, hop = hop)
        }
    }

    override fun computeRadarVertices(labels: List<String>, ratios: List<Float>): List<RadarAxisVertex> {
        if (labels.isEmpty()) return emptyList()
        val count = labels.size
        return labels.mapIndexed { i, label ->
            val angle = (-PI / 2.0) + (2.0 * PI * i / count)
            val ratio = (ratios.getOrNull(i) ?: 0f).coerceIn(0f, 1f)
            RadarAxisVertex(
                index = i,
                ux = cos(angle).toFloat(),
                uy = sin(angle).toFloat(),
                label = label,
                valueRatio = ratio
            )
        }
    }
}
