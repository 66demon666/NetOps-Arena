package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.engine.visualization.VisualizationCanvasFrame
import com.example.engine.visualization.VisualizationKind
import com.example.model.HopStatus
import com.example.model.TopologyEngine
import com.example.model.TopologyGraph
import com.example.model.TopologyLinkStatus
import com.example.model.TopologyNodeSpec
import com.example.model.TopologyNodeType
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt

private val BlockedDashEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 9f), 0f)
private val DownDashEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 10f), 0f)

enum class TopologyToolMode {
    MOVE_AND_TOGGLE,
    CONNECT_NODES,
    DELETE_ITEMS
}

@Composable
fun InteractiveTopologyCanvas(
    graph: TopologyGraph,
    modifier: Modifier = Modifier,
    canvasHeight: Dp = 360.dp,
    editable: Boolean = true,
    allowAddLink: Boolean = true,
    allowToggleLink: Boolean = true,
    allowDeleteLink: Boolean = true,
    allowDeleteNode: Boolean = false,
    allowToggleNodeStatus: Boolean = false,
    externalSelectedNodeId: String? = null,
    highlightedPathIds: List<String> = emptyList(),
    showLoopWarning: Boolean? = null,
    onMoveNode: (nodeId: String, nx: Float, ny: Float) -> Unit = { _, _, _ -> },
    onAddLink: (fromId: String, toId: String) -> Unit = { _, _ -> },
    onToggleLink: (linkId: String) -> Unit = {},
    onDeleteLink: (linkId: String) -> Unit = {},
    onDeleteNode: (nodeId: String) -> Unit = {},
    onToggleNodeStatus: (nodeId: String) -> Unit = {},
    onNodeSelected: ((TopologyNodeSpec) -> Unit)? = null,
    onResetGraph: (() -> Unit)? = null
) {
    var toolMode by remember(editable, allowAddLink, allowDeleteLink) {
        mutableStateOf(TopologyToolMode.MOVE_AND_TOGGLE)
    }
    var pendingConnectFromId by remember(graph.id) { mutableStateOf<String?>(null) }
    var localSelectedNodeId by remember(graph.id) { mutableStateOf<String?>(null) }

    val activeSelectedId = externalSelectedNodeId ?: localSelectedNodeId

    val highlightedEdges = remember(highlightedPathIds) {
        highlightedPathIds.zipWithNext().map { (a, b) ->
            if (a <= b) a to b else b to a
        }.toSet()
    }

    val effectiveLoopWarning = showLoopWarning ?: remember(graph.nodes, graph.links) {
        TopologyEngine.hasCycle(graph)
    }
    val hasActiveLinks = remember(graph.links) { graph.links.any { it.isActive } }

    val flowPhase = if (hasActiveLinks) {
        val infiniteTransition = rememberInfiniteTransition(label = "topoFlow")
        val animated by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 36f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400),
                repeatMode = RepeatMode.Restart
            ),
            label = "flowPhase"
        )
        animated
    } else {
        0f
    }

    val helpText = when {
        !editable -> "Схема в обзорном режиме • тапните по узлу для инспекции или раскройте во весь экран."
        toolMode == TopologyToolMode.CONNECT_NODES && pendingConnectFromId == null ->
            "Нажмите 1-й узел, затем 2-й узел для прокладки линка."
        toolMode == TopologyToolMode.CONNECT_NODES && pendingConnectFromId != null ->
            "Источник выбран — выберите целевой узел."
        toolMode == TopologyToolMode.DELETE_ITEMS ->
            "Тапните по бейджу линка${if (allowDeleteNode) " или узлу" else ""}, чтобы удалить."
        else ->
            "Перетаскивайте узлы • тап по бейджу линка (UP ↔ BLK) • тап по узлу открывает конфиг."
    }

    VisualizationCanvasFrame(
        title = graph.title.ifBlank { "2D Движок топологий" },
        subtitle = "Узлов: ${graph.nodes.size} • Линков: ${graph.links.count { it.isActive }}/${graph.links.size}",
        kind = VisualizationKind.TOPOLOGY_2D,
        modifier = modifier.testTag("interactive_topology_canvas"),
        inlineHeight = canvasHeight,
        virtualMinWidth = 420.dp,
        virtualMinHeight = canvasHeight,
        defaultFullscreenLandscape = true,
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
                            contentDescription = "L2 петля",
                            tint = CrimsonError,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "ПЕТЛЯ / ЦИКЛ",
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
                        label = { Text("Двигать / Линк") },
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
                                    if (pendingConnectFromId == null) "Соединить"
                                    else "Выберите 2-й узел"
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
                            label = { Text("Удалить") },
                            modifier = Modifier.testTag("topo_tool_delete")
                        )
                    }

                    if (onResetGraph != null) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                pendingConnectFromId = null
                                onResetGraph()
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Сброс") },
                            modifier = Modifier.testTag("topo_tool_reset")
                        )
                    }
                }
            }
        } else null,
        footerContent = {
            Text(
                text = helpText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        testTagPrefix = "topo"
    ) { viewportW, viewportH, _, _ ->
        val density = LocalDensity.current
        val widthPx = with(density) { viewportW.toPx() }.coerceAtLeast(1f)
        val heightPx = with(density) { viewportH.toPx() }.coerceAtLeast(1f)
        val gridStepPx = with(density) { 28.dp.toPx() }
        val nodeById = remember(graph.nodes) { graph.nodes.associateBy { it.id } }

        val dotGridPoints = remember(widthPx, heightPx, gridStepPx) {
            buildList {
                var gx = gridStepPx * 0.5f
                while (gx < widthPx) {
                    var gy = gridStepPx * 0.5f
                    while (gy < heightPx) {
                        add(Offset(gx, gy))
                        gy += gridStepPx
                    }
                    gx += gridStepPx
                }
            }
        }

        val linkRenderData = remember(graph.links, nodeById, highlightedEdges) {
            graph.links.mapNotNull { link ->
                val fromNode = nodeById[link.fromId] ?: return@mapNotNull null
                val toNode = nodeById[link.toId] ?: return@mapNotNull null
                val pairKey = if (link.fromId <= link.toId) {
                    link.fromId to link.toId
                } else {
                    link.toId to link.fromId
                }
                val isPathHighlighted = link.isActive &&
                    fromNode.status != HopStatus.FAIL &&
                    fromNode.config.adminUp &&
                    toNode.status != HopStatus.FAIL &&
                    toNode.config.adminUp &&
                    pairKey in highlightedEdges
                Triple(link, Offset(fromNode.x, fromNode.y) to Offset(toNode.x, toNode.y), isPathHighlighted)
            }
        }

        val currentNodesState by rememberUpdatedState(graph.nodes)
        val onMoveUpdated by rememberUpdatedState(onMoveNode)

        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(editable) {
                        detectTapGestures {
                            pendingConnectFromId = null
                            localSelectedNodeId = null
                        }
                    }
            ) {
                drawPoints(
                    points = dotGridPoints,
                    pointMode = PointMode.Points,
                    color = Color(0xFF1E293B),
                    strokeWidth = 3.2f,
                    cap = StrokeCap.Round
                )

                val pathDashEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f), -flowPhase)
                val activeUpDashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), -flowPhase * 0.5f)

                for ((link, coords, isPathHighlighted) in linkRenderData) {
                    val (normStart, normEnd) = coords
                    val start = Offset(normStart.x * size.width, normStart.y * size.height)
                    val end = Offset(normEnd.x * size.width, normEnd.y * size.height)

                    val lineColor = when {
                        isPathHighlighted -> EmeraldSecondary
                        link.status == TopologyLinkStatus.UP -> CyanPrimary.copy(alpha = 0.85f)
                        link.status == TopologyLinkStatus.DEGRADED -> AmberTertiary
                        link.status == TopologyLinkStatus.BLOCKED -> AmberTertiary.copy(alpha = 0.65f)
                        else -> CrimsonError.copy(alpha = 0.72f)
                    }

                    if (isPathHighlighted) {
                        drawLine(
                            color = EmeraldSecondary.copy(alpha = 0.25f),
                            start = start,
                            end = end,
                            strokeWidth = 14f,
                            cap = StrokeCap.Round
                        )
                    }

                    val effect = when {
                        isPathHighlighted -> pathDashEffect
                        link.status == TopologyLinkStatus.UP -> activeUpDashEffect
                        link.status == TopologyLinkStatus.BLOCKED -> BlockedDashEffect
                        link.status == TopologyLinkStatus.DOWN -> DownDashEffect
                        else -> null
                    }

                    drawLine(
                        color = lineColor,
                        start = start,
                        end = end,
                        strokeWidth = if (isPathHighlighted) 5.5f else 3.5f,
                        cap = StrokeCap.Round,
                        pathEffect = effect
                    )
                }
            }

            // Tappable Midpoint Badges for each Link
            val badgeHalfW = with(density) { 26.dp.toPx() }
            val badgeHalfH = with(density) { 13.dp.toPx() }
            graph.links.forEach { link ->
                val fromNode = nodeById[link.fromId] ?: return@forEach
                val toNode = nodeById[link.toId] ?: return@forEach
                val midX = ((fromNode.x + toNode.x) * 0.5f) * widthPx
                val midY = ((fromNode.y + toNode.y) * 0.5f) * heightPx

                val linkAccent = when (link.status) {
                    TopologyLinkStatus.UP -> CyanPrimary
                    TopologyLinkStatus.DEGRADED -> AmberTertiary
                    TopologyLinkStatus.BLOCKED -> AmberTertiary
                    TopologyLinkStatus.DOWN -> CrimsonError
                }
                val badgeText = when (link.status) {
                    TopologyLinkStatus.UP -> link.label.take(7)
                    TopologyLinkStatus.DEGRADED -> "LAG"
                    TopologyLinkStatus.BLOCKED -> "BLK"
                    TopologyLinkStatus.DOWN -> "DOWN"
                }

                Surface(
                    onClick = {
                        if (!editable) return@Surface
                        when (toolMode) {
                            TopologyToolMode.DELETE_ITEMS -> if (allowDeleteLink) onDeleteLink(link.id)
                            else -> if (allowToggleLink) onToggleLink(link.id)
                        }
                    },
                    enabled = editable && ((toolMode == TopologyToolMode.DELETE_ITEMS && allowDeleteLink) || allowToggleLink),
                    shape = RoundedCornerShape(8.dp),
                    color = Color(0xFF0E1726),
                    border = BorderStroke(1.dp, linkAccent.copy(alpha = 0.85f)),
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (midX - badgeHalfW).roundToInt(),
                                (midY - badgeHalfH).roundToInt()
                            )
                        }
                        .testTag("topo_link_${link.id}")
                ) {
                    Text(
                        text = badgeText,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = linkAccent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Draggable & Interactive Node Cards with Config Badges
            val nodeW = 94.dp
            val nodeH = 62.dp
            val nodeHalfWPx = with(density) { (nodeW / 2).toPx() }
            val nodeHalfHPx = with(density) { (nodeH / 2).toPx() }

            graph.nodes.forEach { node ->
                val isPendingSource = pendingConnectFromId == node.id
                val isSelected = activeSelectedId == node.id
                val isInPath = node.id in highlightedPathIds

                val statusColor = when {
                    isPendingSource -> CyanPrimary
                    !node.config.adminUp || node.status == HopStatus.FAIL -> CrimsonError
                    node.status == HopStatus.SUSPECT -> AmberTertiary
                    isInPath -> EmeraldSecondary
                    else -> Color(0xFF38BDF8)
                }

                val configBadge = node.config.firstSummaryBadge()

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isPendingSource || isSelected) statusColor.copy(alpha = 0.24f)
                    else Color(0xFF0F192A),
                    border = BorderStroke(
                        width = if (isPendingSource || isSelected || isInPath) 2.2.dp else 1.2.dp,
                        color = statusColor
                    ),
                    modifier = Modifier
                        .size(width = nodeW, height = nodeH)
                        .offset {
                            IntOffset(
                                (node.x * widthPx - nodeHalfWPx).roundToInt(),
                                (node.y * heightPx - nodeHalfHPx).roundToInt()
                            )
                        }
                        .pointerInput(node.id, editable, toolMode, widthPx, heightPx) {
                            detectDragGestures { change, dragAmount ->
                                if (!editable) return@detectDragGestures
                                change.consume()
                                val liveNode = currentNodesState.firstOrNull { it.id == node.id } ?: return@detectDragGestures
                                val nx = liveNode.x + (dragAmount.x / widthPx)
                                val ny = liveNode.y + (dragAmount.y / heightPx)
                                onMoveUpdated(node.id, nx, ny)
                            }
                        }
                        .pointerInput(node.id, editable, toolMode, pendingConnectFromId, allowDeleteNode, allowToggleNodeStatus) {
                            detectTapGestures {
                                localSelectedNodeId = node.id
                                onNodeSelected?.invoke(node)
                                if (!editable) return@detectTapGestures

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
                                    TopologyToolMode.DELETE_ITEMS -> {
                                        if (allowDeleteNode) {
                                            onDeleteNode(node.id)
                                        }
                                    }
                                    TopologyToolMode.MOVE_AND_TOGGLE -> {
                                        if (allowToggleNodeStatus) {
                                            onToggleNodeStatus(node.id)
                                        }
                                    }
                                }
                            }
                        }
                        .testTag("topo_node_${node.id}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 5.dp, vertical = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = nodeIcon(node.type),
                                contentDescription = node.type.titleRu,
                                tint = statusColor,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = node.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF1F5F9),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (node.role.isNotBlank()) {
                            Text(
                                text = node.role,
                                style = MaterialTheme.typography.labelSmall,
                                color = statusColor.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                        if (configBadge != null) {
                            Text(
                                text = configBadge,
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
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
