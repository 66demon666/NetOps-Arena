package com.example.engine.visualization

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

tailrec fun Context.findVisualizationActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findVisualizationActivity()
    else -> null
}

/**
 * Multi-touch pinch listener that strictly yields single-finger taps and node drags
 * so interactive topology/anatomy canvases remain accurate inside zoomable viewports.
 */
fun Modifier.multiTouchPinchZoom(onZoomFactor: (Float) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        while (true) {
            val event = awaitPointerEvent()
            val pressedCount = event.changes.count { it.pressed }
            if (pressedCount >= 2) {
                val zoom = event.calculateZoom()
                if (zoom != 1f) {
                    onZoomFactor(zoom)
                    event.changes.forEach { it.consume() }
                }
            }
            if (event.changes.none { it.pressed }) break
        }
    }
}

/**
 * Unified visualization frame used across all NetOps visual inserts (topology, path trace,
 * switch/router anatomy, competency radar, packet grid). Provides consistent zoom/fit toolbar,
 * pinch-to-zoom viewport, and one-tap Fullscreen modal with landscape/portrait screen rotation.
 */
@Composable
fun VisualizationCanvasFrame(
    title: String,
    subtitle: String? = null,
    kind: VisualizationKind,
    modifier: Modifier = Modifier,
    inlineHeight: Dp = 320.dp,
    virtualMinWidth: Dp = 0.dp,
    virtualMinHeight: Dp = 0.dp,
    allowZoomControls: Boolean = true,
    darkCanvasBackdrop: Boolean = true,
    defaultFullscreenLandscape: Boolean = kind != VisualizationKind.COMPETENCY_RADAR,
    headerBadge: (@Composable () -> Unit)? = null,
    toolbarContent: (@Composable () -> Unit)? = null,
    footerContent: (@Composable () -> Unit)? = null,
    testTagPrefix: String = kind.name.lowercase(),
    canvasContent: @Composable (viewportW: Dp, viewportH: Dp, zoomScale: Float, isFullscreen: Boolean) -> Unit
) {
    val engine = remember { ModularVisualizationEngine() }
    var viewport by remember(title, kind) { mutableStateOf(engine.resetViewport()) }
    var showFullscreen by rememberSaveable(title, kind) { mutableStateOf(false) }

    val containerBg = if (darkCanvasBackdrop) Color(0xFF070C15) else MaterialTheme.colorScheme.surfaceContainer

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (headerBadge != null) {
                        headerBadge()
                    }
                    FilledTonalIconButton(
                        onClick = { showFullscreen = true },
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("${testTagPrefix}_fullscreen_open")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = "Открыть во весь экран",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (toolbarContent != null) {
                Spacer(Modifier.height(6.dp))
                toolbarContent()
            }

            if (allowZoomControls) {
                Spacer(Modifier.height(6.dp))
                ZoomToolbarRow(
                    scale = viewport.scale,
                    onZoomOut = { viewport = engine.stepZoom(viewport, -0.25f) },
                    onZoomIn = { viewport = engine.stepZoom(viewport, +0.25f) },
                    onReset = { viewport = engine.resetViewport() },
                    testTagPrefix = testTagPrefix
                )
            }

            Spacer(Modifier.height(8.dp))

            ZoomableCanvasViewport(
                scale = viewport.scale,
                height = inlineHeight,
                virtualMinWidth = virtualMinWidth,
                virtualMinHeight = virtualMinHeight,
                backgroundColor = containerBg,
                onPinchZoom = { factor -> viewport = engine.zoomBy(viewport, factor) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(inlineHeight)
                    .testTag("${testTagPrefix}_viewport")
            ) { vw, vh ->
                canvasContent(vw, vh, viewport.scale, false)
            }

            if (footerContent != null) {
                Spacer(Modifier.height(8.dp))
                footerContent()
            }
        }
    }

    if (showFullscreen) {
        FullscreenVisualizationModal(
            title = title,
            subtitle = subtitle ?: kind.labelRu,
            initialLandscape = defaultFullscreenLandscape,
            toolbarContent = toolbarContent,
            footerContent = footerContent,
            testTagPrefix = testTagPrefix,
            onDismiss = { showFullscreen = false }
        ) { fsScale, vw, vh ->
            canvasContent(vw, vh, fsScale, true)
        }
    }
}

@Composable
fun ZoomToolbarRow(
    scale: Float,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onReset: () -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onZoomOut,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("${testTagPrefix}_zoom_out")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = "Уменьшить масштаб",
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = "${(scale * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
                IconButton(
                    onClick = onZoomIn,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("${testTagPrefix}_zoom_in")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Увеличить масштаб",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onReset,
                    modifier = Modifier
                        .size(40.dp)
                        .testTag("${testTagPrefix}_zoom_fit")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FitScreen,
                        contentDescription = "Сбросить масштаб",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ZoomableCanvasViewport(
    scale: Float,
    height: Dp?,
    virtualMinWidth: Dp,
    virtualMinHeight: Dp,
    backgroundColor: Color,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (virtualWidth: Dp, virtualHeight: Dp) -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(backgroundColor)
            .multiTouchPinchZoom(onPinchZoom)
    ) {
        val baseW = maxWidth
        val baseH = height ?: maxHeight
        val targetW = maxOf(baseW * scale, virtualMinWidth * scale)
        val targetH = maxOf(baseH * scale, virtualMinHeight * scale)
        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(hScroll)
                .verticalScroll(vScroll)
        ) {
            Box(
                modifier = Modifier
                    .width(targetW)
                    .height(targetH)
            ) {
                content(targetW, targetH)
            }
        }
    }
}

/**
 * Fullscreen visualization modal with explicit screen orientation rotation toggle
 * (Landscape <-> Portrait) that safely restores system orientation on exit.
 */
@Composable
fun FullscreenVisualizationModal(
    title: String,
    subtitle: String? = null,
    initialLandscape: Boolean = true,
    virtualMinWidth: Dp = 0.dp,
    virtualMinHeight: Dp = 0.dp,
    darkCanvasBackdrop: Boolean = true,
    toolbarContent: (@Composable () -> Unit)? = null,
    footerContent: (@Composable () -> Unit)? = null,
    testTagPrefix: String = "viz",
    onDismiss: () -> Unit,
    canvasContent: @Composable (zoomScale: Float, virtualW: Dp, virtualH: Dp) -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findVisualizationActivity() }
    var isLandscape by rememberSaveable { mutableStateOf(initialLandscape) }

    val engine = remember { ModularVisualizationEngine() }
    var viewport by remember { mutableStateOf(engine.resetViewport()) }

    LaunchedEffect(isLandscape, activity) {
        activity?.requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler { onDismiss() }

        Surface(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Fullscreen Header with Rotate Screen & Close buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    ZoomToolbarRow(
                        scale = viewport.scale,
                        onZoomOut = { viewport = engine.stepZoom(viewport, -0.25f) },
                        onZoomIn = { viewport = engine.stepZoom(viewport, +0.25f) },
                        onReset = { viewport = engine.resetViewport() },
                        testTagPrefix = "${testTagPrefix}_fs",
                        modifier = Modifier.width(176.dp)
                    )

                    FilledTonalIconButton(
                        onClick = { isLandscape = !isLandscape },
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("${testTagPrefix}_fullscreen_rotate")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ScreenRotation,
                            contentDescription = if (isLandscape) "Повернуть в портрет" else "Повернуть в альбом"
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("${testTagPrefix}_fullscreen_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Закрыть полноэкранный режим"
                        )
                    }
                }

                if (toolbarContent != null) {
                    toolbarContent()
                }

                val backdrop = if (darkCanvasBackdrop) Color(0xFF070C15) else MaterialTheme.colorScheme.surfaceContainer

                ZoomableCanvasViewport(
                    scale = viewport.scale,
                    height = null,
                    virtualMinWidth = virtualMinWidth,
                    virtualMinHeight = virtualMinHeight,
                    backgroundColor = backdrop,
                    onPinchZoom = { factor -> viewport = engine.zoomBy(viewport, factor) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("${testTagPrefix}_fullscreen_canvas")
                ) { vw, vh ->
                    canvasContent(viewport.scale, vw, vh)
                }

                if (footerContent != null) {
                    footerContent()
                }
            }
        }
    }
}
