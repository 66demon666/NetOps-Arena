package com.warfarellen.netops.arena.engine.visualization

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ScreenRotation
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
import com.warfarellen.netops.arena.model.AppText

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
 * switch/router anatomy, packet grid).
 *
 * v2 layout (portrait first): a slim header (title, badge, fullscreen button), optional tool strip,
 * then the canvas with a floating zoom pill in its corner so the controls cost no vertical space.
 * Fullscreen opens in the current orientation; rotation is only changed when the user asks.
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
    defaultFullscreenLandscape: Boolean = false,
    headerBadge: (@Composable () -> Unit)? = null,
    toolbarContent: (@Composable () -> Unit)? = null,
    footerContent: (@Composable () -> Unit)? = null,
    testTagPrefix: String = kind.name.lowercase(),
    canvasContent: @Composable (viewportW: Dp, viewportH: Dp, zoomScale: Float, isFullscreen: Boolean) -> Unit
) {
    val engine = remember { ModularVisualizationEngine() }
    var viewport by remember(title, kind) { mutableStateOf(engine.resetViewport()) }
    var showFullscreen by rememberSaveable(title, kind) { mutableStateOf(false) }

    val containerBg = if (darkCanvasBackdrop) VisualizationBackdrop else MaterialTheme.colorScheme.surfaceContainer

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (headerBadge != null) {
                Spacer(Modifier.width(6.dp))
                headerBadge()
            }
            IconButton(
                onClick = { showFullscreen = true },
                modifier = Modifier.testTag("${testTagPrefix}_fullscreen_open")
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = AppText.get(R.string.visualization_open_full_screen),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (toolbarContent != null) {
            Spacer(Modifier.height(6.dp))
            toolbarContent()
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(inlineHeight)
        ) {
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
            if (allowZoomControls) {
                ZoomToolbarRow(
                    scale = viewport.scale,
                    onZoomOut = { viewport = engine.stepZoom(viewport, -0.25f) },
                    onZoomIn = { viewport = engine.stepZoom(viewport, +0.25f) },
                    onReset = { viewport = engine.resetViewport() },
                    testTagPrefix = testTagPrefix,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                )
            }
        }

        if (footerContent != null) {
            Spacer(Modifier.height(8.dp))
            footerContent()
        }
    }

    if (showFullscreen) {
        FullscreenVisualizationModal(
            title = title,
            subtitle = subtitle ?: kind.labelRu,
            initialLandscape = defaultFullscreenLandscape,
            virtualMinWidth = virtualMinWidth,
            toolbarContent = toolbarContent,
            footerContent = footerContent,
            testTagPrefix = testTagPrefix,
            onDismiss = { showFullscreen = false }
        ) { fsScale, vw, vh ->
            canvasContent(vw, vh, fsScale, true)
        }
    }
}

/** Dark diagram backdrop shared by all visualizations (readable in both app themes). */
val VisualizationBackdrop = Color(0xFF080B10)

/** Floating zoom pill: −, percentage (tap = fit), +. Sized for thumbs, compact enough to overlay a canvas. */
@Composable
fun ZoomToolbarRow(
    scale: Float,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onReset: () -> Unit,
    testTagPrefix: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = Color(0xE6151A22),
        contentColor = Color(0xFFE9EDF3),
        border = BorderStroke(1.dp, Color(0x332E3847))
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onZoomOut,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("${testTagPrefix}_zoom_out")
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = AppText.get(R.string.visualization_zoom_out), modifier = Modifier.size(18.dp))
            }
            Text(
                text = "${(scale * 100).toInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onReset)
                    .padding(horizontal = 4.dp, vertical = 6.dp)
                    .testTag("${testTagPrefix}_zoom_fit")
            )
            IconButton(
                onClick = onZoomIn,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("${testTagPrefix}_zoom_in")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = AppText.get(R.string.visualization_zoom_in), modifier = Modifier.size(18.dp))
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
            .clip(RoundedCornerShape(16.dp))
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
 * Fullscreen visualization: keeps the current orientation by default (portrait friendly);
 * the rotate button explicitly switches landscape/portrait and the original setting is restored on exit.
 */
@Composable
fun FullscreenVisualizationModal(
    title: String,
    subtitle: String? = null,
    initialLandscape: Boolean = false,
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
    // null = leave the system orientation alone; true/false = user explicitly rotated.
    var forcedLandscape by rememberSaveable { mutableStateOf<Boolean?>(if (initialLandscape) true else null) }

    val engine = remember { ModularVisualizationEngine() }
    var viewport by remember { mutableStateOf(engine.resetViewport()) }

    LaunchedEffect(forcedLandscape, activity) {
        val forced = forcedLandscape ?: return@LaunchedEffect
        activity?.requestedOrientation = if (forced) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        }
    }

    DisposableEffect(activity) {
        val original = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose {
            activity?.requestedOrientation = original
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
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("${testTagPrefix}_fullscreen_close")
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = AppText.get(R.string.visualization_close_full_screen))
                    }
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
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            val isLandscapeNow = context.resources.configuration.orientation ==
                                android.content.res.Configuration.ORIENTATION_LANDSCAPE
                            forcedLandscape = !(forcedLandscape ?: isLandscapeNow)
                        },
                        modifier = Modifier.testTag("${testTagPrefix}_fullscreen_rotate")
                    ) {
                        Icon(Icons.Rounded.ScreenRotation, contentDescription = AppText.get(R.string.visualization_rotate_the_screen))
                    }
                }

                if (toolbarContent != null) {
                    Box(Modifier.padding(horizontal = 12.dp)) { toolbarContent() }
                }

                val backdrop = if (darkCanvasBackdrop) VisualizationBackdrop else MaterialTheme.colorScheme.surfaceContainer

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                ) {
                    ZoomableCanvasViewport(
                        scale = viewport.scale,
                        height = null,
                        virtualMinWidth = virtualMinWidth,
                        virtualMinHeight = virtualMinHeight,
                        backgroundColor = backdrop,
                        onPinchZoom = { factor -> viewport = engine.zoomBy(viewport, factor) },
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("${testTagPrefix}_fullscreen_canvas")
                    ) { vw, vh ->
                        canvasContent(viewport.scale, vw, vh)
                    }
                    ZoomToolbarRow(
                        scale = viewport.scale,
                        onZoomOut = { viewport = engine.stepZoom(viewport, -0.25f) },
                        onZoomIn = { viewport = engine.stepZoom(viewport, +0.25f) },
                        onReset = { viewport = engine.resetViewport() },
                        testTagPrefix = "${testTagPrefix}_fs",
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(10.dp)
                    )
                }

                if (footerContent != null) {
                    Box(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) { footerContent() }
                }
            }
        }
    }
}
