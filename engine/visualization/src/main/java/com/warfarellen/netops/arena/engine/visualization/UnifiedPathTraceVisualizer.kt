package com.warfarellen.netops.arena.engine.visualization

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.TopologyHop
import kotlin.math.roundToInt

private val PathPrimaryCyan = Color(0xFF38BDF8)
private val PathEmerald = Color(0xFF34D399)
private val PathAmber = Color(0xFFFBBF24)
private val PathCrimson = Color(0xFFFB7185)

/**
 * Engine-driven 2D vector Path-Trace visualizer replacing static horizontal boxes.
 * Supports multi-row S-curve layout, animated packet orbs, tap-to-inspect/select fault hops,
 * zoom/pan, and fullscreen modal with screen rotation.
 */
@Composable
fun UnifiedPathTraceVisualizer(
    hops: List<TopologyHop>,
    selectable: Boolean = false,
    selectedHopIndex: Int? = null,
    revealedFaultIndex: Int? = null,
    onHopClick: ((Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    title: String = if (selectable) AppText.get(R.string.visualization_packet_trace_tap_the_point_of_failure) else AppText.get(R.string.visualization_map_of_the_packets_path)
) {
    if (hops.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    // Portrait phones: hops are stacked top → bottom in a gentle zig-zag, so the whole path
    // is visible without sideways scrolling. Wide layouts keep the horizontal S-curve.
    val portrait = maxWidth < 600.dp
    val engine = remember { ModularVisualizationEngine() }
    val layoutNodes = remember(hops, portrait) {
        val base = engine.computePathTraceLayout(hops)
        if (!portrait || hops.size < 2) base else base.mapIndexed { idx, node ->
            node.copy(
                nx = if (idx % 2 == 0) 0.30f else 0.70f,
                ny = (idx + 0.5f) / hops.size,
                row = 0
            )
        }
    }
    val minHeight: Dp = if (portrait) (hops.size * 76 + 24).dp.coerceAtLeast(160.dp)
    else if (hops.size > 4) 270.dp else 210.dp
    val minWidth: Dp = if (portrait) 0.dp else if (hops.size >= 4) 480.dp else 360.dp

    val infiniteTransition = rememberInfiniteTransition(label = "pathTracePulse")
    val flowPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 32f,
        animationSpec = infiniteRepeatable(
            animation = tween(1350),
            repeatMode = RepeatMode.Restart
        ),
        label = "pathTraceDash"
    )
    val packetTravel by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200),
            repeatMode = RepeatMode.Restart
        ),
        label = "packetTravel"
    )

    VisualizationCanvasFrame(
        title = title,
        subtitle = AppText.get(R.string.visualization_nodes_on_the_path, hops.size),
        kind = VisualizationKind.PATH_TRACE,
        modifier = Modifier,
        inlineHeight = minHeight,
        virtualMinWidth = minWidth,
        virtualMinHeight = minHeight,
        defaultFullscreenLandscape = false,
        allowZoomControls = !portrait,
        testTagPrefix = "path_trace"
    ) { viewportW, viewportH, _, _ ->
        val density = LocalDensity.current
        val wPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val hPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)
        val gridStepPx = with(density) { 26.dp.toPx() }
        val gridPoints = remember(wPx, hPx, gridStepPx) {
            buildList {
                var gx = gridStepPx * 0.5f
                while (gx < wPx) {
                    var gy = gridStepPx * 0.5f
                    while (gy < hPx) {
                        add(Offset(gx, gy))
                        gy += gridStepPx
                    }
                    gx += gridStepPx
                }
            }
        }
        val reusableCurvePath = remember { Path() }

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawPoints(
                    points = gridPoints,
                    pointMode = PointMode.Points,
                    color = Color(0xFF1E293B),
                    strokeWidth = 3f,
                    cap = StrokeCap.Round
                )

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 9f), -flowPhase)

                for (i in 0 until layoutNodes.lastIndex) {
                    val a = layoutNodes[i]
                    val b = layoutNodes[i + 1]
                    val start = Offset(a.nx * size.width, a.ny * size.height)
                    val end = Offset(b.nx * size.width, b.ny * size.height)

                    val isFaultSegment = a.hop.status == HopStatus.FAIL ||
                        b.hop.status == HopStatus.FAIL ||
                        (revealedFaultIndex != null && (i == revealedFaultIndex || i + 1 == revealedFaultIndex))
                    val isSuspectSegment = a.hop.status == HopStatus.SUSPECT || b.hop.status == HopStatus.SUSPECT

                    val segColor = when {
                        isFaultSegment -> PathCrimson
                        isSuspectSegment -> PathAmber
                        else -> PathPrimaryCyan
                    }

                    reusableCurvePath.reset()
                    reusableCurvePath.moveTo(start.x, start.y)
                    if (a.row == b.row) {
                        val midX = (start.x + end.x) * 0.5f
                        val ctrlY = (start.y + end.y) * 0.5f + if (i % 2 == 0) -22f else 22f
                        reusableCurvePath.quadraticTo(midX, ctrlY, end.x, end.y)
                    } else {
                        val ctrlX = maxOf(start.x, end.x) + 46f
                        val ctrlY = (start.y + end.y) * 0.5f
                        reusableCurvePath.quadraticTo(ctrlX, ctrlY, end.x, end.y)
                    }

                    drawPath(
                        path = reusableCurvePath,
                        color = segColor.copy(alpha = 0.22f),
                        style = Stroke(width = 11f, cap = StrokeCap.Round)
                    )
                    drawPath(
                        path = reusableCurvePath,
                        color = segColor,
                        style = Stroke(width = 3.8f, cap = StrokeCap.Round, pathEffect = dashEffect)
                    )

                    if (!isFaultSegment) {
                        val px = start.x + (end.x - start.x) * packetTravel
                        val py = start.y + (end.y - start.y) * packetTravel
                        drawCircle(color = segColor.copy(alpha = 0.35f), radius = 10f, center = Offset(px, py))
                        drawCircle(color = Color.White, radius = 4f, center = Offset(px, py))
                    }
                }
            }

            // Interactive Hop Nodes
            val cardW = 104.dp
            val cardH = 56.dp
            val halfW = with(density) { (cardW / 2).toPx() }
            val halfH = with(density) { (cardH / 2).toPx() }

            layoutNodes.forEach { node ->
                val index = node.index
                val hop = node.hop
                val statusColor = when {
                    revealedFaultIndex != null && index == revealedFaultIndex -> PathCrimson
                    revealedFaultIndex != null && selectedHopIndex == index && index != revealedFaultIndex -> PathAmber
                    selectedHopIndex == index -> PathPrimaryCyan
                    hop.status == HopStatus.OK -> PathEmerald
                    hop.status == HopStatus.SUSPECT -> PathAmber
                    else -> PathCrimson
                }
                val isEmphasized = selectedHopIndex == index || revealedFaultIndex == index || hop.status != HopStatus.OK
                val offsetX = (node.nx * wPx - halfW).roundToInt().coerceIn(8, (wPx - halfW * 2f - 8f).roundToInt().coerceAtLeast(8))
                val offsetY = (node.ny * hPx - halfH).roundToInt().coerceIn(8, (hPx - halfH * 2f - 8f).roundToInt().coerceAtLeast(8))

                Surface(
                    onClick = { if (selectable && onHopClick != null) onHopClick(index) },
                    enabled = selectable && onHopClick != null,
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedHopIndex == index || revealedFaultIndex == index) {
                        statusColor.copy(alpha = 0.22f)
                    } else {
                        Color(0xFF0E1829)
                    },
                    border = BorderStroke(if (isEmphasized) 2.dp else 1.2.dp, statusColor),
                    modifier = Modifier
                        .size(width = cardW, height = cardH)
                        .offset { IntOffset(offsetX, offsetY) }
                        .testTag("path_hop_$index")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = hop.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF8FAFC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = hop.role,
                            fontSize = 9.sp,
                            color = statusColor.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
    }
}
