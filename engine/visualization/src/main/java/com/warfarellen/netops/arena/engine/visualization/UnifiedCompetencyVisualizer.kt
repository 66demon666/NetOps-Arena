package com.warfarellen.netops.arena.engine.visualization

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.model.CompetencyAxisScore
import com.warfarellen.netops.arena.model.CompetencyProfile
import com.warfarellen.netops.arena.model.DomainMastery

private enum class RadarViewMode(val labelRu: String) {
    DOMAINS("По доменам"),
    AXES("По осям навыков")
}

/**
 * Unified Competency & Domain Radar visualizer supporting both domain-level coverage
 * and the 4 deepened network engineering competency axes, with fullscreen & screen rotation.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UnifiedCompetencyVisualizer(
    masteryList: List<DomainMastery>,
    competencyProfile: CompetencyProfile? = null,
    modifier: Modifier = Modifier
) {
    val engine = remember { ModularVisualizationEngine() }
    val hasAxes = competencyProfile != null && competencyProfile.axes.size >= 3
    var viewMode by remember(hasAxes) {
        mutableStateOf(if (hasAxes) RadarViewMode.AXES else RadarViewMode.DOMAINS)
    }
    var selectedChipNote by remember { mutableStateOf<String?>(null) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val tertiaryColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    val labels: List<String>
    val ratios: List<Float>
    if (viewMode == RadarViewMode.AXES && hasAxes) {
        val axes: List<CompetencyAxisScore> = competencyProfile!!.axes
        labels = axes.map { it.axis.shortCode }
        ratios = axes.map { (it.scorePercent / 100f).coerceIn(0f, 1f) }
    } else {
        labels = masteryList.map { it.category.shortCode }
        ratios = masteryList.map { it.masteryRatio.coerceIn(0f, 1f) }
    }

    val vertices = remember(labels, ratios) { engine.computeRadarVertices(labels, ratios) }
    val reusablePath = remember { Path() }
    val ringStroke = remember { Stroke(width = 1.6f) }
    val targetBenchmarkStroke = remember {
        Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f))
    }
    val dataStroke = remember { Stroke(width = 4f, cap = StrokeCap.Round) }

    VisualizationCanvasFrame(
        title = "Радар сетевых компетенций",
        subtitle = competencyProfile?.let {
            "Индекс ${it.overallIndex}/100 • ${it.readinessTierRu}"
        } ?: "Матрица освоения доменов",
        kind = VisualizationKind.COMPETENCY_RADAR,
        modifier = modifier,
        inlineHeight = 250.dp,
        allowZoomControls = true,
        darkCanvasBackdrop = false,
        defaultFullscreenLandscape = false,
        toolbarContent = if (hasAxes) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RadarViewMode.entries.forEach { mode ->
                        FilterChip(
                            selected = viewMode == mode,
                            onClick = { viewMode = mode },
                            label = { Text(mode.labelRu) },
                            modifier = Modifier.testTag("radar_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        } else null,
        footerContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (viewMode == RadarViewMode.AXES && hasAxes) {
                        competencyProfile!!.axes.forEach { axis ->
                            val accent = if (axis.scorePercent >= 70) secondaryColor else primaryColor
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                modifier = Modifier.clickable { selectedChipNote = "${axis.axis.titleRu}: ${axis.detailRu}" }
                            ) {
                                Text(
                                    text = "${axis.axis.shortCode}: ${axis.scorePercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    } else {
                        masteryList.forEach { m ->
                            val pct = (m.masteryRatio * 100).toInt()
                            val accent = if (pct >= 65) secondaryColor else MaterialTheme.colorScheme.onSurfaceVariant
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.clickable {
                                    selectedChipNote = "${m.category.titleRu}: точность ${m.accuracyPercent}%, L3 решено: ${m.l3SolvedCount}, SM-2 удержание ${m.retentionPercent}%"
                                }
                            ) {
                                Text(
                                    text = "${m.category.shortCode}: $pct%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (!selectedChipNote.isNullOrBlank()) {
                    Text(
                        text = selectedChipNote!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (viewMode == RadarViewMode.AXES && hasAxes) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        competencyProfile!!.axes.forEach { axis ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = axis.axis.titleRu,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.weight(0.45f)
                                )
                                LinearProgressIndicator(
                                    progress = { (axis.scorePercent / 100f).coerceIn(0f, 1f) },
                                    modifier = Modifier
                                        .weight(0.42f)
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = if (axis.scorePercent >= 70) secondaryColor else primaryColor,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    strokeCap = StrokeCap.Round
                                )
                                Text(
                                    text = "${axis.scorePercent}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(0.13f)
                                )
                            }
                        }
                    }
                }
            }
        },
        testTagPrefix = "competency_radar"
    ) { _, _, _, _ ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (vertices.size < 3) return@Canvas
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = size.minDimension / 2f * 0.84f

                // Concentric grid rings
                for (scaleRing in listOf(0.25f, 0.50f, 0.75f, 1.0f)) {
                    reusablePath.reset()
                    vertices.forEachIndexed { i, v ->
                        val px = center.x + radius * scaleRing * v.ux
                        val py = center.y + radius * scaleRing * v.uy
                        if (i == 0) reusablePath.moveTo(px, py) else reusablePath.lineTo(px, py)
                    }
                    reusablePath.close()
                    drawPath(
                        path = reusablePath,
                        color = if (scaleRing == 0.75f) tertiaryColor.copy(alpha = 0.45f) else gridColor,
                        style = if (scaleRing == 0.75f) targetBenchmarkStroke else ringStroke
                    )
                }

                // Spokes
                vertices.forEach { v ->
                    drawLine(
                        color = gridColor,
                        start = center,
                        end = Offset(center.x + radius * v.ux, center.y + radius * v.uy),
                        strokeWidth = 1.4f
                    )
                }

                // Actual competency data polygon
                reusablePath.reset()
                val pts = vertices.mapIndexed { i, v ->
                    val r = v.valueRatio.coerceAtLeast(0.10f)
                    val pt = Offset(center.x + radius * r * v.ux, center.y + radius * r * v.uy)
                    if (i == 0) reusablePath.moveTo(pt.x, pt.y) else reusablePath.lineTo(pt.x, pt.y)
                    pt
                }
                reusablePath.close()

                drawPath(path = reusablePath, color = primaryColor.copy(alpha = 0.24f))
                drawPath(path = reusablePath, color = primaryColor, style = dataStroke)
                pts.forEach { pt ->
                    drawCircle(color = Color.White, radius = 8f, center = pt)
                    drawCircle(color = secondaryColor, radius = 5.5f, center = pt)
                }
            }
        }
    }
}
