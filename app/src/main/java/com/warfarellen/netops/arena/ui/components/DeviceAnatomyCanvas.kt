package com.warfarellen.netops.arena.ui.components

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureSpec
import com.warfarellen.netops.arena.engine.anatomy.HardwareComponentSpec
import com.warfarellen.netops.arena.engine.anatomy.HardwarePlane
import com.warfarellen.netops.arena.engine.anatomy.PacketFlowOutcome
import com.warfarellen.netops.arena.engine.anatomy.TraversalSummary
import com.warfarellen.netops.arena.engine.visualization.VisualizationCanvasFrame
import com.warfarellen.netops.arena.engine.visualization.VisualizationKind
import com.warfarellen.netops.arena.ui.theme.AmberTertiary
import com.warfarellen.netops.arena.ui.theme.CrimsonError
import com.warfarellen.netops.arena.ui.theme.CyanPrimary
import com.warfarellen.netops.arena.ui.theme.EmeraldSecondary
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt

private val ControlPlaneDashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
private val IdleBusDashEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f)

@Composable
fun DeviceAnatomyCanvas(
    architecture: DeviceArchitectureSpec,
    summary: TraversalSummary,
    selectedComponentId: String?,
    targetAnswerHighlightId: String? = null,
    isQuizTargetMode: Boolean = false,
    onSelectComponent: (HardwareComponentSpec) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 430.dp,
    headerTitle: String? = null,
    toolbarControls: (@Composable () -> Unit)? = null,
    footerDetail: (@Composable () -> Unit)? = null
) {
    val activeComponentId = summary.currentStep.componentId
    val activeNode = architecture.components.firstOrNull { it.id == activeComponentId }
        ?: architecture.components.first()

    val packetColor = when (summary.currentStep.pathKind) {
        PacketFlowOutcome.FAST_PATH -> EmeraldSecondary
        PacketFlowOutcome.CPU_PUNT -> AmberTertiary
        PacketFlowOutcome.FLOOD -> Color(0xFF818CF8)
        PacketFlowOutcome.DROP -> CrimsonError
    }

    val animatedPacketX by animateFloatAsState(
        targetValue = activeNode.x,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "packet_x"
    )
    val animatedPacketY by animateFloatAsState(
        targetValue = activeNode.y,
        animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
        label = "packet_y"
    )

    val pulseTransition = rememberInfiniteTransition(label = "chip_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val byId = remember(architecture) { architecture.components.associateBy { it.id } }

    // Portrait phones get a transposed diagram: the ASIC pipeline flows top → bottom and the
    // control plane becomes the left column, so nothing has to be scrolled sideways.
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
    val portrait = maxWidth < 600.dp
    val frameHeight = if (portrait) maxOf(height, 640.dp) else height
    VisualizationCanvasFrame(
        title = headerTitle ?: architecture.titleRu,
        subtitle = if (isQuizTargetMode) {
            stringResource(R.string.device_anatomy_canvas_rezhim_proverki_tapnite_na)
        } else {
            stringResource(R.string.device_anatomy_canvas_tapnite_na_blok_dlya, architecture.throughputSpecRu)
        },
        kind = VisualizationKind.DEVICE_ANATOMY,
        modifier = Modifier.testTag("device_anatomy_canvas"),
        inlineHeight = frameHeight,
        virtualMinWidth = if (portrait) 0.dp else 720.dp,
        virtualMinHeight = frameHeight,
        defaultFullscreenLandscape = false,
        toolbarContent = toolbarControls,
        footerContent = footerDetail,
        testTagPrefix = "anatomy"
    ) { viewportW, viewportH, _, _ ->
        val density = LocalDensity.current
        val widthPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)
        val transposed = viewportH > viewportW
        // Maps normalized architecture coordinates to the (possibly transposed) canvas.
        fun nx(x: Float, y: Float) = if (transposed) y else x
        fun ny(x: Float, y: Float) = if (transposed) x else y
        val gridStepPx = with(density) { 32.dp.toPx() }
        val gridLines = remember(widthPx, heightPx, gridStepPx) {
            buildList {
                var gx = gridStepPx
                while (gx < widthPx) {
                    add(Offset(gx, 0f) to Offset(gx, heightPx))
                    gx += gridStepPx
                }
                var gy = gridStepPx
                while (gy < heightPx) {
                    add(Offset(0f, gy) to Offset(widthPx, gy))
                    gy += gridStepPx
                }
            }
        }
        val pad12Px = with(density) { 12.dp.toPx() }
        val pad24Px = with(density) { 24.dp.toPx() }
        val pad18Px = with(density) { 18.dp.toPx() }
        val pad6Px = with(density) { 6.dp.toPx() }
        val cornerRadius14 = CornerRadius(with(density) { 14.dp.toPx() }, with(density) { 14.dp.toPx() })
        val planeStrokeWidth = with(density) { 1.dp.toPx() }
        val busGlowStroke = with(density) { 9.dp.toPx() }
        val busCoreStroke = with(density) { 3.dp.toPx() }
        val busIdleStroke = with(density) { 1.8.dp.toPx() }
        val pktHaloRadius = with(density) { 30.dp.toPx() }
        val pktCoreRadius = with(density) { 10.dp.toPx() }
        val pktInnerRadius = with(density) { 4.dp.toPx() }

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                for ((start, end) in gridLines) {
                    drawLine(
                        color = Color(0x1438BDF8),
                        start = start,
                        end = end,
                        strokeWidth = 1f
                    )
                }

                // Control Plane (first 42%) vs Data/IO Plane (remaining 58%); split is vertical when transposed.
                val controlTopLeft: Offset
                val controlSize: Size
                val dataTopLeft: Offset
                val dataSize: Size
                if (transposed) {
                    val splitX = w * 0.42f
                    controlTopLeft = Offset(pad12Px, pad12Px)
                    controlSize = Size(splitX - pad18Px, h - pad24Px)
                    dataTopLeft = Offset(splitX + pad6Px, pad12Px)
                    dataSize = Size(w - splitX - pad18Px, h - pad24Px)
                } else {
                    val splitY = h * 0.42f
                    controlTopLeft = Offset(pad12Px, pad12Px)
                    controlSize = Size(w - pad24Px, splitY - pad18Px)
                    dataTopLeft = Offset(pad12Px, splitY + pad6Px)
                    dataSize = Size(w - pad24Px, h - splitY - pad18Px)
                }
                drawRoundRect(
                    color = AmberTertiary.copy(alpha = 0.08f),
                    topLeft = controlTopLeft,
                    size = controlSize,
                    cornerRadius = cornerRadius14
                )
                drawRoundRect(
                    color = AmberTertiary.copy(alpha = 0.30f),
                    topLeft = controlTopLeft,
                    size = controlSize,
                    cornerRadius = cornerRadius14,
                    style = Stroke(
                        width = planeStrokeWidth,
                        pathEffect = ControlPlaneDashEffect
                    )
                )

                drawRoundRect(
                    color = CyanPrimary.copy(alpha = 0.07f),
                    topLeft = dataTopLeft,
                    size = dataSize,
                    cornerRadius = cornerRadius14
                )
                drawRoundRect(
                    color = CyanPrimary.copy(alpha = 0.25f),
                    topLeft = dataTopLeft,
                    size = dataSize,
                    cornerRadius = cornerRadius14,
                    style = Stroke(width = planeStrokeWidth)
                )

                architecture.buses.forEach { bus ->
                    val a = byId[bus.fromId] ?: return@forEach
                    val b = byId[bus.toId] ?: return@forEach
                    val start = Offset(nx(a.x, a.y) * w, ny(a.x, a.y) * h)
                    val end = Offset(nx(b.x, b.y) * w, ny(b.x, b.y) * h)
                    val isTraversed = (bus.fromId to bus.toId) in summary.traversedBusKeys

                    if (isTraversed) {
                        drawLine(
                            color = packetColor.copy(alpha = 0.32f),
                            start = start,
                            end = end,
                            strokeWidth = busGlowStroke
                        )
                        drawLine(
                            color = packetColor,
                            start = start,
                            end = end,
                            strokeWidth = busCoreStroke
                        )
                    } else {
                        drawLine(
                            color = Color(0x4D94A3B8),
                            start = start,
                            end = end,
                            strokeWidth = busIdleStroke,
                            pathEffect = IdleBusDashEffect
                        )
                    }
                }

                val pktCenter = Offset(
                    nx(animatedPacketX, animatedPacketY) * w,
                    ny(animatedPacketX, animatedPacketY) * h
                )
                drawCircle(
                    color = packetColor.copy(alpha = 0.28f * pulseAlpha + 0.1f),
                    radius = pktHaloRadius,
                    center = pktCenter
                )
                drawCircle(
                    color = packetColor,
                    radius = pktCoreRadius,
                    center = pktCenter
                )
                drawCircle(
                    color = Color.White,
                    radius = pktInnerRadius,
                    center = pktCenter
                )
            }

            // Bus Labels at Midpoints
            architecture.buses.forEach { bus ->
                if (bus.busLabel.isBlank()) return@forEach
                val a = byId[bus.fromId] ?: return@forEach
                val b = byId[bus.toId] ?: return@forEach
                val isTraversed = (bus.fromId to bus.toId) in summary.traversedBusKeys
                val midX = ((nx(a.x, a.y) + nx(b.x, b.y)) / 2f * widthPx).roundToInt() - 22
                val midY = ((ny(a.x, a.y) + ny(b.x, b.y)) / 2f * heightPx).roundToInt() - 10
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xDD0B1526),
                    border = BorderStroke(
                        0.8.dp,
                        if (isTraversed) packetColor.copy(alpha = 0.7f) else Color(0xFF334155)
                    ),
                    modifier = Modifier.offset { IntOffset(midX, midY) }
                ) {
                    Text(
                        text = bus.busLabel,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 8.sp,
                        color = if (isTraversed) packetColor else Color(0xFF94A3B8),
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }

            // Zone Headers
            Text(
                text = if (transposed) "CONTROL PLANE" else stringResource(R.string.device_anatomy_canvas_control_plane_cpu_amp),
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = AmberTertiary.copy(alpha = 0.92f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 22.dp, top = 16.dp)
            )
            Text(
                text = if (transposed) "DATA PLANE • ASIC" else "DATA PLANE & I/O FABRIC • ASIC LINE-RATE PIPELINE",
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = CyanPrimary.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = if (transposed) viewportW * 0.42f + 16.dp else 22.dp,
                        top = if (transposed) 16.dp else viewportH * 0.42f + 12.dp
                    )
            )

            // Hardware Blocks
            val chipWidth = if (transposed) 104.dp else 114.dp
            val chipHeight = 76.dp
            val chipWidthPx = with(density) { chipWidth.toPx() }
            val chipHeightPx = with(density) { chipHeight.toPx() }

            architecture.components.forEach { comp ->
                val isCurrent = comp.id == activeComponentId
                val isSelected = comp.id == selectedComponentId
                val isAnswerTarget = comp.id == targetAnswerHighlightId
                val isVisited = comp.id in summary.visitedComponentIds
                val planeAccent = when (comp.plane) {
                    HardwarePlane.CONTROL_PLANE -> AmberTertiary
                    HardwarePlane.DATA_PLANE -> CyanPrimary
                    HardwarePlane.IO_FABRIC -> EmeraldSecondary
                }
                val borderColor = when {
                    isAnswerTarget -> EmeraldSecondary
                    isCurrent -> packetColor.copy(alpha = pulseAlpha)
                    isSelected -> Color.White
                    isVisited -> packetColor.copy(alpha = 0.65f)
                    else -> planeAccent.copy(alpha = 0.45f)
                }
                val bgColor = when {
                    isAnswerTarget -> Color(0xFF0E2F26)
                    isCurrent -> Color(0xFF10243E)
                    isSelected -> Color(0xFF172C49)
                    else -> Color(0xFF0D192B)
                }

                val offsetX = (nx(comp.x, comp.y) * widthPx - chipWidthPx / 2f)
                    .roundToInt()
                    .coerceIn(8, (widthPx - chipWidthPx - 8).roundToInt().coerceAtLeast(8))
                val offsetY = (ny(comp.x, comp.y) * heightPx - chipHeightPx / 2f)
                    .roundToInt()
                    .coerceIn(8, (heightPx - chipHeightPx - 8).roundToInt().coerceAtLeast(8))

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = bgColor,
                    border = BorderStroke(
                        if (isCurrent || isSelected || isAnswerTarget) 2.dp else 1.1.dp,
                        borderColor
                    ),
                    modifier = Modifier
                        .offset { IntOffset(offsetX, offsetY) }
                        .width(chipWidth)
                        .height(chipHeight)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectComponent(comp) }
                        .testTag("anatomy_chip_${comp.id}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 7.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (isAnswerTarget) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = EmeraldSecondary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(Modifier.width(3.dp))
                            }
                            Text(
                                text = comp.shortTitle,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isCurrent) packetColor else Color(0xFFF8FAFC),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = planeAccent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = comp.memoryChipLabel,
                                fontSize = 9.sp,
                                color = planeAccent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                        Text(
                            text = comp.latencyNsLabel,
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 8.5.sp,
                            color = Color(0xFF94A3B8),
                            maxLines = 1
                        )
                    }
                }
            }

            // Active Packet Pill
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = packetColor.copy(alpha = 0.24f),
                border = BorderStroke(1.dp, packetColor),
                modifier = Modifier
                    .align(if (transposed) Alignment.BottomStart else Alignment.TopEnd)
                    .padding(16.dp)
            ) {
                Text(
                    text = summary.currentStep.packetBadge,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
    }
}
