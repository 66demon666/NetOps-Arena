package com.warfarellen.netops.arena.ui.components

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.warfarellen.netops.arena.engine.topology.TopologyGrid
import com.warfarellen.netops.arena.engine.visualization.VisualizationCanvasFrame
import com.warfarellen.netops.arena.engine.visualization.VisualizationKind
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.TopologyEngine
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.withAutoPorts
import com.warfarellen.netops.arena.ui.theme.AmberTertiary
import com.warfarellen.netops.arena.ui.theme.CrimsonError
import com.warfarellen.netops.arena.ui.theme.CyanPrimary
import com.warfarellen.netops.arena.ui.theme.EmeraldSecondary
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

// The frame always paints a dark backdrop, so the canvas keeps one fixed "NOC console" palette.
private val GridDotColor = Color(0xFF18263A)
private val TileTop = Color(0xFF16263F)
private val TileBottom = Color(0xFF0B1424)
private val ChipBg = Color(0xFF0A1220)
private val CaptionColor = Color(0xFFE8EEF7)
private val CaptionSubColor = Color(0xFF8FA3BD)
private val NodeBaseAccent = Color(0xFF38BDF8)

enum class TopologyToolMode {
    MOVE_AND_TOGGLE,
    CONNECT_NODES,
    DELETE_ITEMS
}

/** Everything the gesture loop needs; re-created on every composition and read via rememberUpdatedState. */
private class TopologyGestureInputs(
    val boxes: List<NodeBox>,
    val hitAt: (Offset) -> TopologyHit,
    val editable: Boolean,
    val onTap: (TopologyHit) -> Unit,
    val onDragStart: (String) -> Unit,
    val onDragMove: (String, Offset) -> Unit,
    val onDragEnd: () -> Unit
)

@Composable
fun InteractiveTopologyCanvas(
    graph: TopologyGraph,
    modifier: Modifier = Modifier,
    canvasHeight: Dp = 360.dp,
    editable: Boolean = true,
    allowAddLink: Boolean = true,
    allowToggleLink: Boolean = true,
    allowDeleteLink: Boolean = true,
    /** Links the player may not remove show no cross in the delete mode. */
    isLinkDeletable: (linkId: String) -> Boolean = { true },
    allowDeleteNode: Boolean = false,
    allowToggleNodeStatus: Boolean = false,
    externalSelectedNodeId: String? = null,
    highlightedPathIds: List<String> = emptyList(),
    showLoopWarning: Boolean? = null,
    animated: Boolean = true,
    /** Interface names at the ends of links; they are noise on a map that has no interfaces. */
    showPorts: Boolean = true,
    /** Called once, when the finger lets the node go. */
    onMoveNode: (nodeId: String, nx: Float, ny: Float) -> Unit = { _, _, _ -> },
    onAddLink: (fromId: String, toId: String) -> Unit = { _, _ -> },
    onToggleLink: (linkId: String) -> Unit = {},
    onDeleteLink: (linkId: String) -> Unit = {},
    onDeleteNode: (nodeId: String) -> Unit = {},
    onToggleNodeStatus: (nodeId: String) -> Unit = {},
    onNodeSelected: ((TopologyNodeSpec) -> Unit)? = null,
    /** Lays the nodes out anew; null hides the button. */
    onArrange: (() -> Unit)? = null
) {
    var toolMode by remember(editable, allowAddLink, allowDeleteLink) {
        mutableStateOf(TopologyToolMode.MOVE_AND_TOGGLE)
    }
    var pendingConnectFromId by remember(graph.id) { mutableStateOf<String?>(null) }
    var localSelectedNodeId by remember(graph.id) { mutableStateOf<String?>(null) }
    // Live position (normalised) of the node under the finger; keeps the drag smooth even if the
    // owner of `graph` applies the move asynchronously.
    var dragOverride by remember(graph.id) { mutableStateOf<Pair<String, Offset>?>(null) }
    var isDragging by remember(graph.id) { mutableStateOf(false) }

    LaunchedEffect(dragOverride, isDragging) {
        if (!isDragging && dragOverride != null) {
            kotlinx.coroutines.delay(250)
            dragOverride = null
        }
    }

    val (gridOn, setGridOn) = rememberTopologyGridOn()
    // With the grid on every node is shown on its grid point; the owner's own positions change only when a node is moved.
    val shown = remember(graph.nodes, gridOn) {
        if (gridOn) TopologyGrid.place(graph.nodes) else graph.nodes.associate { it.id to TopologyGrid.Point(it.x, it.y) }
    }

    val activeSelectedId = externalSelectedNodeId ?: localSelectedNodeId

    val effectiveLoopWarning = showLoopWarning ?: remember(graph.nodes, graph.links) {
        TopologyEngine.hasCycle(graph)
    }
    val hasActiveLinks = remember(graph.links) { graph.links.any { it.isActive } }

    // The animation is only *read* inside draw lambdas below, so a running pulse redraws the
    // overlay layer and never recomposes the screen.
    val staticPhase = rememberUpdatedState(0.35f)
    val pulsePhase = if (hasActiveLinks && !animated) staticPhase
    else if (hasActiveLinks) {
        rememberInfiniteTransition(label = "topoPulse").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulsePhase"
        )
    } else null

    val helpText = when {
        !editable -> stringResource(R.string.interactive_topology_canvas_shema_v_obzornom_rezhime)
        toolMode == TopologyToolMode.CONNECT_NODES && pendingConnectFromId == null ->
            stringResource(R.string.interactive_topology_canvas_nazhmite_1_y_uzel)
        toolMode == TopologyToolMode.CONNECT_NODES && pendingConnectFromId != null ->
            stringResource(R.string.interactive_topology_canvas_istochnik_vybran_vyberite_celevoy)
        toolMode == TopologyToolMode.DELETE_ITEMS ->
            stringResource(if (allowDeleteNode) R.string.topo_delete_hint_node else R.string.topo_delete_hint_link)
        else ->
            stringResource(R.string.interactive_topology_canvas_peretaskivayte_uzly_tap_po)
    }

    val nodeIconPainters = TopologyNodeType.entries.associateWith { rememberVectorPainter(nodeIcon(it)) }
    val textMeasurer = rememberTextMeasurer()

    VisualizationCanvasFrame(
        title = graph.title.ifBlank { stringResource(R.string.interactive_topology_canvas_2d_dvizhok_topologiy) },
        subtitle = stringResource(R.string.interactive_topology_canvas_uzlov_linkov, graph.nodes.size, graph.links.count { it.isActive }, graph.links.size),
        kind = VisualizationKind.TOPOLOGY_2D,
        modifier = modifier.testTag("interactive_topology_canvas"),
        inlineHeight = canvasHeight,
        virtualMinWidth = 340.dp,
        virtualMinHeight = canvasHeight,
        defaultFullscreenLandscape = false,
        headerBadge = if (effectiveLoopWarning) {
            {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = CrimsonError.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, CrimsonError.copy(alpha = 0.7f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = stringResource(R.string.interactive_topology_canvas_l2_petlya),
                            tint = CrimsonError,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.interactive_topology_canvas_petlya_cikl),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = CrimsonError
                        )
                    }
                }
            }
        } else null,
        toolbarContent = if (editable) {
            {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = toolMode == TopologyToolMode.MOVE_AND_TOGGLE,
                        onClick = {
                            toolMode = TopologyToolMode.MOVE_AND_TOGGLE
                            pendingConnectFromId = null
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.OpenWith, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(stringResource(R.string.interactive_topology_canvas_dvigat_link)) },
                        modifier = Modifier.testTag("topo_tool_move")
                    )

                    if (allowAddLink) {
                        FilterChip(
                            selected = toolMode == TopologyToolMode.CONNECT_NODES,
                            onClick = {
                                toolMode = TopologyToolMode.CONNECT_NODES
                                pendingConnectFromId = null
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = {
                                Text(
                                    if (pendingConnectFromId == null) stringResource(R.string.interactive_topology_canvas_soedinit)
                                    else stringResource(R.string.interactive_topology_canvas_vyberite_2_y_uzel)
                                )
                            },
                            modifier = Modifier.testTag("topo_tool_connect")
                        )
                    }

                    if (allowDeleteLink || allowDeleteNode) {
                        FilterChip(
                            selected = toolMode == TopologyToolMode.DELETE_ITEMS,
                            onClick = {
                                toolMode = TopologyToolMode.DELETE_ITEMS
                                pendingConnectFromId = null
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(stringResource(R.string.interactive_topology_canvas_udalit)) },
                            modifier = Modifier.testTag("topo_tool_delete")
                        )
                    }

                    FilterChip(
                        selected = gridOn,
                        onClick = { setGridOn(!gridOn) },
                        leadingIcon = {
                            Icon(Icons.Rounded.GridOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(stringResource(R.string.interactive_topology_canvas_grid)) },
                        modifier = Modifier.testTag("topo_tool_grid")
                    )

                    if (onArrange != null) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                pendingConnectFromId = null
                                onArrange()
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text(stringResource(R.string.interactive_topology_canvas_arrange)) },
                            modifier = Modifier.testTag("topo_tool_arrange")
                        )
                    }
                }
            }
        } else null,
        footerContent = {
            androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TopologyLegend()
                Text(
                    text = helpText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        testTagPrefix = "topo"
    ) { viewportW, viewportH, zoomScale, _ ->
        val density = LocalDensity.current
        val widthPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)

        // Device tiles grow gently with zoom instead of staying a fixed size.
        val nodeScale = zoomScale.coerceIn(0.8f, 2.4f).pow(0.55f)
        val tileHalfPx = with(density) { (27.dp * nodeScale).toPx() }
        val captionPx = with(density) { (30.dp * nodeScale).toPx() }
        val minTouchHalfPx = with(density) { 24.dp.toPx() }
        val fanSpreadPx = with(density) { 34.dp.toPx() }
        val chipTouch = with(density) { Size(56.dp.toPx(), 40.dp.toPx()) }

        val nodeById = remember(graph.nodes) { graph.nodes.associateBy { it.id } }

        val override = dragOverride
        val boxes = remember(shown, graph.nodes, override, widthPx, heightPx, tileHalfPx, captionPx, minTouchHalfPx) {
            graph.nodes.map { n ->
                val at = shown.getValue(n.id)
                val nx = if (override != null && override.first == n.id) override.second.x else at.x
                val ny = if (override != null && override.first == n.id) override.second.y else at.y
                NodeBox(
                    node = n,
                    center = Offset(nx * widthPx, ny * heightPx),
                    tileHalf = tileHalfPx,
                    captionHeight = captionPx,
                    minTouchHalf = minTouchHalfPx
                )
            }
        }

        val portGraph = remember(graph.nodes, graph.links, showPorts) { if (showPorts) graph.withAutoPorts() else graph }
        val boxById = remember(boxes) { boxes.associateBy { it.id } }
        val showPorts = true

        val geoms = remember(portGraph, boxes, highlightedPathIds, fanSpreadPx) {
            val positions = boxes.associate { it.id to it.center }
            val highlightedEdges = highlightedPathIds.zipWithNext()
                .map { (a, b) -> normalizedPair(a, b) }
                .toSet()
            // Only one link per node pair carries the path highlight (the first usable one).
            val litPairs = HashSet<Pair<String, String>>()
            computeLinkGeometry(portGraph, positions, highlightedPathIds, fanSpreadPx).map { g ->
                val from = nodeById[g.link.fromId]
                val to = nodeById[g.link.toId]
                val lit = from != null && to != null &&
                    g.link.isActive &&
                    from.status != HopStatus.FAIL && from.config.adminUp &&
                    to.status != HopStatus.FAIL && to.config.adminUp &&
                    normalizedPair(g.link.fromId, g.link.toId) in highlightedEdges &&
                    litPairs.add(normalizedPair(g.link.fromId, g.link.toId))
                g.copy(highlighted = lit)
            }
        }

        val gridPoints = remember(widthPx, heightPx, gridOn) {
            if (gridOn) TopologyGrid.points.map { Offset(it.x * widthPx, it.y * heightPx) } else emptyList()
        }

        val isDeleting = editable && toolMode == TopologyToolMode.DELETE_ITEMS
        val deletable = if (isDeleting && allowDeleteLink) geoms.filter { isLinkDeletable(it.link.id) } else emptyList()
        val crossRadius = with(density) { 12.dp.toPx() }
        val lineReach = with(density) { 18.dp.toPx() }

        val gestureInputs = rememberUpdatedState(
            TopologyGestureInputs(
                boxes = boxes,
                hitAt = { p ->
                    if (isDeleting) hitTestForDelete(p, boxes, deletable, crossRadius * 1.5f, lineReach)
                    else hitTest(p, boxes, geoms, chipTouch)
                },
                editable = editable,
                onTap = { hit ->
                    when (hit) {
                        TopologyHit.Background -> {
                            pendingConnectFromId = null
                            localSelectedNodeId = null
                        }
                        is TopologyHit.Node -> {
                            val node = nodeById[hit.id] ?: return@TopologyGestureInputs
                            localSelectedNodeId = node.id
                            onNodeSelected?.invoke(node)
                            if (!editable) return@TopologyGestureInputs
                            when (toolMode) {
                                TopologyToolMode.CONNECT_NODES -> {
                                    val fromId = pendingConnectFromId
                                    if (fromId == null) {
                                        pendingConnectFromId = node.id
                                    } else if (fromId == node.id) {
                                        pendingConnectFromId = null
                                    } else {
                                        onAddLink(fromId, node.id)
                                        pendingConnectFromId = null
                                    }
                                }
                                TopologyToolMode.DELETE_ITEMS -> if (allowDeleteNode) onDeleteNode(node.id)
                                TopologyToolMode.MOVE_AND_TOGGLE -> if (allowToggleNodeStatus) onToggleNodeStatus(node.id)
                            }
                        }
                        is TopologyHit.Link -> {
                            if (!editable) return@TopologyGestureInputs
                            when (toolMode) {
                                TopologyToolMode.DELETE_ITEMS -> if (allowDeleteLink) onDeleteLink(hit.id)
                                else -> if (allowToggleLink) onToggleLink(hit.id)
                            }
                        }
                    }
                },
                onDragStart = { id ->
                    isDragging = true
                    localSelectedNodeId = id
                    nodeById[id]?.let { onNodeSelected?.invoke(it) }
                },
                onDragMove = { id, posPx ->
                    val nx = clampNorm(posPx.x / widthPx)
                    val ny = clampNorm(posPx.y / heightPx)
                    val target = if (gridOn) TopologyGrid.snap(nx, ny, (shown - id).values) else TopologyGrid.Point(nx, ny)
                    dragOverride = id to Offset(target.x, target.y)
                },
                onDragEnd = {
                    isDragging = false
                    dragOverride?.let { (id, at) -> onMoveNode(id, at.x, at.y) }
                }
            )
        )

        val summary = stringResource(R.string.interactive_topology_canvas_topologiya_uzlov_linkov, graph.nodes.size, graph.links.size)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics { contentDescription = summary }
        ) {
            // Layer 1 — grid + links (static; redraws only when geometry changes).
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawPoints(
                    points = gridPoints,
                    pointMode = PointMode.Points,
                    color = GridDotColor,
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
                for (g in geoms) drawLinkStroke(g)
            }

            // Layer 2 — animated packets. Reads the animation state in the draw phase only.
            if (pulsePhase != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val phase = pulsePhase.value
                    for (g in geoms) drawLinkPulses(g, phase, nodeById)
                }
            }

            // Layer 3 — link chips + device tiles + all gestures.
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("topo_surface")
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val inputs = gestureInputs.value
                            val hit = inputs.hitAt(down.position)
                            val nodeHit = hit as? TopologyHit.Node

                            if (nodeHit != null && inputs.editable) {
                                val startBox = inputs.boxes.first { it.id == nodeHit.id }
                                var pos = startBox.center
                                val dragStart = awaitTouchSlopOrCancellation(down.id) { change, overSlop ->
                                    change.consume()
                                    pos += overSlop
                                }
                                if (dragStart != null) {
                                    inputs.onDragStart(nodeHit.id)
                                    gestureInputs.value.onDragMove(nodeHit.id, pos)
                                    drag(dragStart.id) { change ->
                                        pos += change.positionChange()
                                        change.consume()
                                        gestureInputs.value.onDragMove(nodeHit.id, pos)
                                    }
                                    gestureInputs.value.onDragEnd()
                                } else {
                                    val last = currentEvent.changes.firstOrNull { it.id == down.id }
                                    if (last != null && !last.pressed && !last.isConsumed) {
                                        gestureInputs.value.onTap(hit)
                                    }
                                }
                            } else {
                                // Do not consume: lets the viewport scroll / pinch when we are not dragging a node.
                                val up = waitForUpOrCancellation()
                                if (up != null) gestureInputs.value.onTap(hit)
                            }
                        }
                    }
            ) {
                // Chips first so tiles always sit on top of them.
                for (g in geoms) drawLinkChip(g, textMeasurer, nodeScale)
                for (box in boxes) {
                    val node = box.node
                    val isPending = pendingConnectFromId == node.id
                    val isSelected = activeSelectedId == node.id
                    val isInPath = node.id in highlightedPathIds
                    val accent = when {
                        isPending -> CyanPrimary
                        !node.config.adminUp || node.status == HopStatus.FAIL -> CrimsonError
                        node.status == HopStatus.SUSPECT -> AmberTertiary
                        isInPath -> EmeraldSecondary
                        else -> NodeBaseAccent
                    }
                    drawDeviceTile(
                        box = box,
                        accent = accent,
                        emphasised = isPending || isSelected || isInPath,
                        isPending = isPending,
                        painter = nodeIconPainters.getValue(node.type),
                        textMeasurer = textMeasurer,
                        nodeScale = nodeScale
                    )
                }
                // Interface names sit next to each device, on top of the tiles and links.
                if (showPorts) {
                    for (g in geoms) drawLinkPorts(g, boxById, textMeasurer, nodeScale)
                }
                for (g in deletable) drawDeleteCross(g.mid, crossRadius)
            }
        }
    }
}

// ───────────────────────────── drawing ─────────────────────────────

private fun linkAccent(status: TopologyLinkStatus): Color = when (status) {
    TopologyLinkStatus.UP -> CyanPrimary
    TopologyLinkStatus.DEGRADED, TopologyLinkStatus.BLOCKED -> AmberTertiary
    TopologyLinkStatus.DOWN -> CrimsonError
}

private fun linkPath(g: LinkGeom): Path = Path().apply {
    moveTo(g.start.x, g.start.y)
    val c = g.control
    if (c == null) lineTo(g.end.x, g.end.y) else quadraticTo(c.x, c.y, g.end.x, g.end.y)
}

private fun DrawScope.drawLinkStroke(g: LinkGeom) {
    val path = linkPath(g)
    val accent = linkAccent(g.link.status)
    val w = 1.dp.toPx()
    if (g.highlighted) {
        drawPath(path, EmeraldSecondary.copy(alpha = 0.22f), style = Stroke(10 * w, cap = StrokeCap.Round))
        drawPath(path, EmeraldSecondary, style = Stroke(3.2f * w, cap = StrokeCap.Round))
        // Direction chevrons along the lit path.
        for (t in floatArrayOf(0.3f, 0.7f)) {
            val p = g.pointAt(t)
            val a = g.pointAt((t - 0.015f).coerceAtLeast(0f))
            val b = g.pointAt((t + 0.015f).coerceAtMost(1f))
            val dir = if (g.forward) 1f else -1f
            val angle = atan2((b.y - a.y) * dir, (b.x - a.x) * dir)
            drawChevron(p, angle, EmeraldSecondary, 5.5f * w)
        }
        return
    }
    when (g.link.status) {
        TopologyLinkStatus.UP ->
            drawPath(path, accent.copy(alpha = 0.6f), style = Stroke(2.4f * w, cap = StrokeCap.Round))
        TopologyLinkStatus.DEGRADED ->
            drawPath(
                path, accent.copy(alpha = 0.9f),
                style = Stroke(2.8f * w, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f * w, 7f * w)))
            )
        TopologyLinkStatus.BLOCKED ->
            drawPath(
                path, accent.copy(alpha = 0.7f),
                style = Stroke(2.2f * w, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * w, 8f * w)))
            )
        TopologyLinkStatus.DOWN ->
            drawPath(
                path, accent.copy(alpha = 0.55f),
                style = Stroke(1.8f * w, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2f * w, 9f * w)))
            )
    }
}

private fun DrawScope.drawChevron(at: Offset, angle: Float, color: Color, size: Float) {
    val spread = 0.55f
    val p1 = Offset(at.x - size * cos(angle - spread), at.y - size * sin(angle - spread))
    val p2 = Offset(at.x - size * cos(angle + spread), at.y - size * sin(angle + spread))
    val path = Path().apply {
        moveTo(p1.x, p1.y)
        lineTo(at.x, at.y)
        lineTo(p2.x, p2.y)
    }
    drawPath(path, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** Marks a link that a tap removes; drawn above everything, so a short link is not lost under the devices. */
private fun DrawScope.drawDeleteCross(at: Offset, radius: Float) {
    drawCircle(ChipBg, radius = radius + 2.dp.toPx(), center = at)
    drawCircle(CrimsonError, radius = radius, center = at)
    val d = radius * 0.4f
    val stroke = 2.4.dp.toPx()
    drawLine(ChipBg, Offset(at.x - d, at.y - d), Offset(at.x + d, at.y + d), stroke, StrokeCap.Round)
    drawLine(ChipBg, Offset(at.x - d, at.y + d), Offset(at.x + d, at.y - d), stroke, StrokeCap.Round)
}

private fun DrawScope.drawLinkPulses(g: LinkGeom, phase: Float, nodeById: Map<String, TopologyNodeSpec>) {
    if (!g.link.isActive) return
    val from = nodeById[g.link.fromId]
    val to = nodeById[g.link.toId]
    if (from == null || to == null) return
    if (!from.config.adminUp || !to.config.adminUp || from.status == HopStatus.FAIL || to.status == HopStatus.FAIL) return

    val color = when {
        g.highlighted -> EmeraldSecondary
        g.link.status == TopologyLinkStatus.DEGRADED -> AmberTertiary
        else -> CyanPrimary
    }
    val count = if (g.highlighted) 3 else 1
    // Stagger links so they do not all pulse in lock-step.
    val seed = (g.link.id.hashCode() and 0xFF) / 255f
    for (i in 0 until count) {
        var t = (phase + seed + i.toFloat() / count) % 1f
        if (!g.forward) t = 1f - t
        val p = g.pointAt(t)
        val fade = sin(PI.toFloat() * t.coerceIn(0f, 1f)).coerceIn(0f, 1f)
        val r = (if (g.highlighted) 3.4f else 2.6f).dp.toPx()
        drawCircle(color.copy(alpha = 0.22f * fade), radius = r * 2.4f, center = p)
        drawCircle(color.copy(alpha = 0.95f * fade), radius = r, center = p)
    }
}

private fun chipText(g: LinkGeom): String = when (g.link.status) {
    TopologyLinkStatus.UP -> g.link.label.take(7)
    TopologyLinkStatus.DEGRADED -> "LAG"
    TopologyLinkStatus.BLOCKED -> "BLK"
    TopologyLinkStatus.DOWN -> "DOWN"
}

/** Draws the interface names of both link ends just outside the device tiles. */
private fun DrawScope.drawLinkPorts(
    g: LinkGeom,
    boxById: Map<String, NodeBox>,
    measurer: TextMeasurer,
    nodeScale: Float
) {
    val accent = linkAccent(g.link.status)
    val style = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = (8.5f * nodeScale.coerceAtMost(1.3f)).sp,
        fontWeight = FontWeight.Medium
    )
    fun end(port: String, nodeId: String, at: Offset, toward: Offset) {
        if (port.isBlank()) return
        val box = boxById[nodeId] ?: return
        val dx = toward.x - at.x
        val dy = toward.y - at.y
        val len = hypot(dx, dy).coerceAtLeast(1f)
        val dist = box.tileHalf * 1.45f + 10.dp.toPx()
        val layout = measurer.measure(port, style = style, maxLines = 1, overflow = TextOverflow.Clip)
        // Stay clear of the middle chip on short links.
        val p = Offset(at.x + dx / len * dist, at.y + dy / len * dist)
        val padX = 3.dp.toPx()
        val padY = 1.dp.toPx()
        val w = layout.size.width + padX * 2
        val h = layout.size.height + padY * 2
        val tl = Offset(p.x - w / 2f, p.y - h / 2f)
        drawRoundRect(ChipBg.copy(alpha = 0.88f), tl, Size(w, h), CornerRadius(3.dp.toPx()))
        drawText(layout, color = accent.copy(alpha = 0.9f), topLeft = Offset(tl.x + padX, tl.y + padY))
    }
    // Aim along the curve's tangent so fanned-out parallel links keep their labels apart.
    val c = g.control
    end(g.link.fromPort, g.link.fromId, g.start, c ?: g.end)
    end(g.link.toPort, g.link.toId, g.end, c ?: g.start)
}

private fun DrawScope.drawLinkChip(g: LinkGeom, measurer: TextMeasurer, nodeScale: Float) {
    if (chipText(g).isBlank()) return
    val accent = linkAccent(g.link.status)
    val style = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontSize = (10f * nodeScale.coerceAtMost(1.3f)).sp,
        fontWeight = FontWeight.Medium
    )
    val layout = measurer.measure(chipText(g), style = style, maxLines = 1, overflow = TextOverflow.Clip)
    val padX = 6.dp.toPx()
    val padY = 3.dp.toPx()
    val w = layout.size.width + padX * 2
    val h = layout.size.height + padY * 2
    val mid = g.mid
    val tl = Offset(mid.x - w / 2f, mid.y - h / 2f)
    drawRoundRect(ChipBg, tl, Size(w, h), CornerRadius(h / 2f))
    drawRoundRect(
        color = accent.copy(alpha = if (g.highlighted) 1f else 0.8f),
        topLeft = tl,
        size = Size(w, h),
        cornerRadius = CornerRadius(h / 2f),
        style = Stroke(1.dp.toPx())
    )
    drawText(layout, color = accent, topLeft = Offset(tl.x + padX, tl.y + padY))
}

private fun DrawScope.drawDeviceTile(
    box: NodeBox,
    accent: Color,
    emphasised: Boolean,
    isPending: Boolean,
    painter: Painter,
    textMeasurer: TextMeasurer,
    nodeScale: Float
) {
    val node = box.node
    val half = box.tileHalf
    val c = box.center
    val tl = Offset(c.x - half, c.y - half)
    val tileSize = Size(half * 2, half * 2)
    val radius = CornerRadius(14.dp.toPx() * nodeScale)
    val dim = if (!node.config.adminUp) 0.55f else 1f

    if (emphasised) {
        val pad = 6.dp.toPx()
        drawRoundRect(
            color = accent.copy(alpha = 0.16f),
            topLeft = Offset(tl.x - pad, tl.y - pad),
            size = Size(tileSize.width + pad * 2, tileSize.height + pad * 2),
            cornerRadius = CornerRadius(radius.x + pad)
        )
    }

    drawRoundRect(
        brush = Brush.verticalGradient(
            colors = listOf(TileTop.copy(alpha = dim), TileBottom.copy(alpha = dim)),
            startY = tl.y,
            endY = tl.y + tileSize.height
        ),
        topLeft = tl,
        size = tileSize,
        cornerRadius = radius
    )
    drawRoundRect(
        color = accent,
        topLeft = tl,
        size = tileSize,
        cornerRadius = radius,
        style = Stroke(
            width = (if (emphasised) 2.4f else 1.4f).dp.toPx(),
            pathEffect = if (isPending) PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 5.dp.toPx())) else null
        )
    )

    // Device glyph.
    val iconSide = half * 0.95f
    translate(left = c.x - iconSide / 2f, top = c.y - iconSide * 0.78f) {
        with(painter) {
            draw(Size(iconSide, iconSide), colorFilter = ColorFilter.tint(accent.copy(alpha = dim)))
        }
    }

    // Type badge (or OFF marker) at the bottom of the tile.
    val badge = if (!node.config.adminUp) "OFF" else node.type.shortBadge
    val badgeLayout = textMeasurer.measure(
        badge,
        style = TextStyle(
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = (8.5f * nodeScale.coerceAtMost(1.3f)).sp,
            fontWeight = FontWeight.Bold
        ),
        maxLines = 1
    )
    drawText(
        badgeLayout,
        color = accent.copy(alpha = 0.85f * dim),
        topLeft = Offset(c.x - badgeLayout.size.width / 2f, c.y + half - badgeLayout.size.height - 4.dp.toPx())
    )

    // Health dot.
    val dotColor = when {
        !node.config.adminUp || node.status == HopStatus.FAIL -> CrimsonError
        node.status == HopStatus.SUSPECT -> AmberTertiary
        else -> EmeraldSecondary
    }
    val dotCenter = Offset(tl.x + tileSize.width - 7.dp.toPx(), tl.y + 7.dp.toPx())
    drawCircle(ChipBg, radius = 6.dp.toPx(), center = dotCenter)
    drawCircle(dotColor, radius = 4.dp.toPx(), center = dotCenter)

    // Caption: name + role / config summary.
    val maxCaptionW = (half * 2 + 44.dp.toPx() * nodeScale).toInt().coerceAtLeast(1)
    val nameLayout = textMeasurer.measure(
        node.label,
        style = TextStyle(fontSize = (11f * nodeScale.coerceAtMost(1.3f)).sp, fontWeight = FontWeight.Bold),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        constraints = Constraints(maxWidth = maxCaptionW)
    )
    val nameTop = c.y + half + 3.dp.toPx()
    val sub = node.config.firstSummaryBadge()?.takeIf { it.isNotBlank() } ?: node.role

    // Semi-opaque plate so links crossing the caption never hurt legibility.
    val subW = if (sub.isNotBlank()) {
        textMeasurer.measure(
            sub,
            style = TextStyle(fontFamily = JetBrainsMonoFontFamily, fontSize = (9f * nodeScale.coerceAtMost(1.3f)).sp),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = Constraints(maxWidth = maxCaptionW)
        ).size.width
    } else 0
    val plateW = maxOf(nameLayout.size.width, subW) + 10.dp.toPx()
    val plateH = nameLayout.size.height + (if (sub.isNotBlank()) nameLayout.size.height * 0.85f else 0f) + 2.dp.toPx()
    drawRoundRect(
        color = TileBottom.copy(alpha = 0.78f),
        topLeft = Offset(c.x - plateW / 2f, nameTop - 1.dp.toPx()),
        size = Size(plateW, plateH),
        cornerRadius = CornerRadius(6.dp.toPx())
    )
    drawText(nameLayout, color = CaptionColor, topLeft = Offset(c.x - nameLayout.size.width / 2f, nameTop))

    if (sub.isNotBlank()) {
        val subLayout: TextLayoutResult = textMeasurer.measure(
            sub,
            style = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = (9f * nodeScale.coerceAtMost(1.3f)).sp
            ),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = Constraints(maxWidth = maxCaptionW)
        )
        drawText(
            subLayout,
            color = CaptionSubColor,
            topLeft = Offset(c.x - subLayout.size.width / 2f, nameTop + nameLayout.size.height)
        )
    }
}

// ───────────────────────────── legend ─────────────────────────────

@Composable
private fun TopologyLegend() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendItem(CyanPrimary, "UP")
        LegendItem(AmberTertiary, "LAG / BLK")
        LegendItem(CrimsonError, "DOWN / FAIL")
        LegendItem(EmeraldSecondary, stringResource(R.string.interactive_topology_canvas_put_paketa))
    }
}

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun nodeIcon(type: TopologyNodeType): ImageVector = when (type) {
    TopologyNodeType.ROUTER -> Icons.Rounded.Router
    TopologyNodeType.SWITCH -> Icons.Rounded.Hub
    TopologyNodeType.FIREWALL -> Icons.Rounded.Security
    TopologyNodeType.SERVER -> Icons.Rounded.Storage
    TopologyNodeType.CLIENT -> Icons.Rounded.Computer
    TopologyNodeType.CLOUD -> Icons.Rounded.Cloud
}
