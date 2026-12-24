package com.warfarellen.netops.arena.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.HeaderCell
import com.warfarellen.netops.arena.model.OrderCheck
import com.warfarellen.netops.arena.model.PacketBuilder
import com.warfarellen.netops.arena.model.PacketHeaders
import com.warfarellen.netops.arena.model.PacketScenario
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

/** What is being dragged: a protocol layer (from the tray or from the packet), or a value for the selected cell. */
data class DraggedBlock(val id: String, val label: String, val color: Color, val isLayer: Boolean)

/** Drag state of the packet builder. Positions are in root coordinates. */
@Stable
class PacketDragState {
    var block by mutableStateOf<DraggedBlock?>(null)
        private set
    var position by mutableStateOf(Offset.Zero)
        private set
    /** Where the dragged layer would land (0 = outermost); null when it is not over the packet. */
    var slot by mutableStateOf<Int?>(null)
        private set
    /** The pointer is over the tray: a layer taken from the packet is removed there. */
    var overTray by mutableStateOf(false)
        private set

    /** Centre line of every placed layer header, outermost first. */
    private val headerCentres = mutableMapOf<String, Float>()
    var trayBounds: Rect = Rect.Zero

    fun setHeader(id: String, c: LayoutCoordinates) { headerCentres[id] = c.positionInRoot().y + c.size.height / 2f }

    fun start(b: DraggedBlock, at: Offset, order: List<String>) { block = b; moveTo(at, order) }

    fun moveTo(at: Offset, order: List<String>) { position = at; refresh(order) }

    /** Recounts the target after the packet scrolled or changed its layout under a still finger. */
    fun refresh(order: List<String>) {
        overTray = trayBounds.contains(position)
        slot = if (block?.isLayer != true || overTray) null
        else order.count { id -> (headerCentres[id] ?: Float.MAX_VALUE) < position.y }
    }

    fun end() { block = null; slot = null; overTray = false }
}

/** Makes an element draggable. Positions given to the callbacks are in root coordinates. */
@Composable
fun Modifier.dragBlock(
    key: Any,
    afterLongPress: Boolean = false,
    onStart: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit
): Modifier {
    val start by rememberUpdatedState(onStart)
    val move by rememberUpdatedState(onMove)
    val drop by rememberUpdatedState(onDrop)
    val cancel by rememberUpdatedState(onCancel)
    val holder = remember { arrayOfNulls<LayoutCoordinates>(1) }
    fun root(o: Offset) = holder[0]?.takeIf { it.isAttached }?.localToRoot(o)
    return this
        .onGloballyPositioned { holder[0] = it }
        .pointerInput(key, afterLongPress) {
            if (afterLongPress) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { o -> root(o)?.let(start) }, onDragEnd = { drop() }, onDragCancel = { cancel() }
                ) { change, _ -> change.consume(); root(change.position)?.let(move) }
            } else {
                detectDragGestures(
                    onDragStart = { o -> root(o)?.let(start) }, onDragEnd = { drop() }, onDragCancel = { cancel() }
                ) { change, _ -> change.consume(); root(change.position)?.let(move) }
            }
        }
}

/** A colour for every layer of a task. It follows the shuffled tray order, so it says nothing about the right place. */
@Composable
fun packetLayerColors(s: PacketScenario): Map<String, Color> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return remember(s, dark) {
        PacketBuilder.pool(s).mapIndexed { i, l ->
            l.id to Color.hsl(LAYER_HUES[i % LAYER_HUES.size], 0.62f, if (dark) 0.68f else 0.38f)
        }.toMap()
    }
}

// No red: it marks mistakes.
private val LAYER_HUES = listOf(205f, 38f, 275f, 172f, 322f, 238f, 60f, 300f, 190f, 90f)

@Composable
private fun tint(color: Color, strength: Float = 0.16f): Color =
    color.copy(alpha = strength).compositeOver(MaterialTheme.colorScheme.surfaceContainerLow)

private fun Modifier.dashedBorder(color: Color, width: Dp = 1.5.dp, corner: Dp = 10.dp): Modifier = drawBehind {
    val w = width.toPx()
    drawRoundRect(
        color, topLeft = Offset(w / 2, w / 2), size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius(corner.toPx()),
        style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
    )
}

/** A block in the tray, and also the block that follows the finger. */
@Composable
fun PacketBlock(label: String, color: Color, modifier: Modifier = Modifier, selected: Boolean = false, onClick: (() -> Unit)? = null) {
    val bg = tint(color, if (selected) 0.4f else 0.18f)
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape).background(bg).border(if (selected) 2.5.dp else 1.5.dp, color, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick).semantics { this.selected = selected } else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label, style = MaterialTheme.typography.titleSmall, fontFamily = JetBrainsMonoFontFamily,
            color = readableOn(bg, MaterialTheme.colorScheme.onSurface), textAlign = TextAlign.Center
        )
    }
}

/** What the canvas needs to know about the cells the learner edits. */
@Stable
class PacketCells(
    val values: Map<String, String>,
    /** Cell key -> right or wrong, only for values that were checked and not changed since. */
    val verdicts: Map<String, Boolean>,
    val selected: String?,
    /** False once the packet is sent: the cells can still be opened to read about them. */
    val editable: Boolean,
    /** Height of the visible part of the packet: when it changes, the selected cell is brought back into view. */
    val viewHeight: Int,
    val onSelect: (String) -> Unit
)

/**
 * The packet itself: every protocol is drawn inside the previous one, the way encapsulation works.
 * While [cells] is null the learner is still nesting layers; after that the headers open up into their fields.
 */
@Composable
fun PacketCanvas(
    chosen: List<String>,
    byId: Map<String, BuilderLayer>,
    colors: Map<String, Color>,
    check: OrderCheck?,
    cells: PacketCells?,
    drag: PacketDragState,
    onDrop: () -> Unit,
    onMove: (id: String, slot: Int) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier.fillMaxWidth().testTag("builder_canvas")) {
        Nest(0, chosen, byId, colors, check, cells, drag, onDrop, onMove, onRemove)
    }
}

@Composable
private fun Nest(
    index: Int,
    chosen: List<String>,
    byId: Map<String, BuilderLayer>,
    colors: Map<String, Color>,
    check: OrderCheck?,
    cells: PacketCells?,
    drag: PacketDragState,
    onDrop: () -> Unit,
    onMove: (String, Int) -> Unit,
    onRemove: (String) -> Unit
) {
    val dragged = drag.block?.takeIf { it.isLayer }
    val target = dragged != null && drag.slot == index && PacketBuilder.changesPacket(chosen, dragged.id, index)
    val layer = chosen.getOrNull(index)?.let { byId[it] }
    if (layer == null) {
        if (cells == null) DropZone(empty = chosen.isEmpty(), active = target, color = dragged?.color)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (target) {
            Box(
                Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(10.dp)).background(tint(dragged.color, 0.3f))
                    .dashedBorder(dragged.color, 2.dp),
                contentAlignment = Alignment.Center
            ) { Text(stringResource(R.string.builder_drop_here), style = MaterialTheme.typography.labelMedium) }
        }
        val color = colors[layer.id] ?: MaterialTheme.colorScheme.primary
        val foreign = check != null && index in check.foreign
        val misplaced = check != null && index in check.misplaced
        val bad = foreign || misplaced
        val shape = RoundedCornerShape(14.dp)
        Column(
            Modifier.fillMaxWidth()
                .alpha(if (dragged?.id == layer.id) 0.45f else 1f)
                .clip(shape).background(tint(color, 0.12f))
                .border(if (bad) 2.5.dp else 1.5.dp, if (bad) MaterialTheme.colorScheme.error else color, shape)
                .padding(start = 6.dp, end = 6.dp, bottom = 6.dp)
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LayerHeader(index, layer, color, chosen, editable = cells == null, drag, onDrop, onMove, onRemove)
            if (bad) {
                Text(
                    if (foreign) stringResource(R.string.builder_foreign) + " " + layer.whyNotRu else stringResource(R.string.builder_misplaced),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            if (cells != null) HeaderGrid(layer, color, cells)
            Nest(index + 1, chosen, byId, colors, check, cells, drag, onDrop, onMove, onRemove)
            // Ethernet is the only header here that also closes the frame.
            if (cells != null && layer.id == "eth") {
                GridCell(stringResource(R.string.builder_fcs), color, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DropZone(empty: Boolean, active: Boolean, color: Color?) {
    val line = if (active && color != null) color else MaterialTheme.colorScheme.outline
    Box(
        Modifier.fillMaxWidth().heightIn(min = if (empty) 120.dp else 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active && color != null) tint(color, 0.3f) else Color.Transparent)
            .dashedBorder(line, if (active) 2.dp else 1.5.dp)
            .padding(8.dp)
            .testTag("builder_drop_zone"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            stringResource(if (empty) R.string.builder_drop_first else R.string.builder_drop_inside),
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LayerHeader(
    index: Int,
    layer: BuilderLayer,
    color: Color,
    chosen: List<String>,
    editable: Boolean,
    drag: PacketDragState,
    onDrop: () -> Unit,
    onMove: (String, Int) -> Unit,
    onRemove: (String) -> Unit
) {
    val order by rememberUpdatedState(chosen)
    val block = DraggedBlock(layer.id, layer.name, color, isLayer = true)
    @Composable
    fun dragModifier(longPress: Boolean) = Modifier.dragBlock(
        layer.id, longPress,
        onStart = { drag.start(block, it, order) }, onMove = { drag.moveTo(it, order) },
        onDrop = onDrop, onCancel = { drag.end() }
    )
    val moveOut = stringResource(R.string.builder_move_out)
    val moveIn = stringResource(R.string.builder_move_in)
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (editable) 44.dp else 32.dp).onGloballyPositioned { drag.setHeader(layer.id, it) }
            .testTag("builder_chosen_$index")
            .semantics {
                if (editable) customActions = listOfNotNull(
                    CustomAccessibilityAction(moveOut) { onMove(layer.id, index - 1); true }.takeIf { index > 0 },
                    CustomAccessibilityAction(moveIn) { onMove(layer.id, index + 2); true }.takeIf { index < chosen.lastIndex }
                )
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (editable) {
            Box(dragModifier(longPress = false).size(44.dp).testTag("builder_handle_${layer.id}"), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.DragIndicator, contentDescription = stringResource(R.string.builder_drag_layer, layer.name), tint = color)
            }
        }
        Text(
            layer.name, style = MaterialTheme.typography.titleSmall, fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).then(if (editable) dragModifier(longPress = true) else Modifier).padding(horizontal = 6.dp, vertical = if (editable) 10.dp else 4.dp)
        )
        if (editable) {
            IconButton(onClick = { onRemove(layer.id) }, modifier = Modifier.size(44.dp).testTag("builder_remove_${layer.id}")) {
                Icon(
                    Icons.Rounded.Close, contentDescription = stringResource(R.string.builder_remove_layer, layer.name),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/** The header drawn in rows of bits, like in RFCs. Every cell but the reserved ones can be tapped and edited. */
@Composable
private fun HeaderGrid(layer: BuilderLayer, color: Color, cells: PacketCells) {
    val rows = remember(layer) { PacketHeaders.rows(layer) }
    if (rows.isEmpty()) {
        if (layer.roleRu.isNotBlank()) GridCell(layer.roleRu, color, Modifier.fillMaxWidth(), maxLines = 4)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                row.forEach { cell ->
                    val m = Modifier.weight(cellWeight(cell)).fillMaxHeight()
                    if (!cell.editable) GridCell(cell.name, color, m)
                    else {
                        val key = PacketBuilder.fieldKey(layer.id, cell.id)
                        EditCell(
                            cell.name, cells.values[key], cell.default, needed = cell.field != null, cells.verdicts[key],
                            cells.selected == key, cells.editable, cells.viewHeight, color, m.testTag("builder_cell_${layer.id}_${cell.id}")
                        ) { cells.onSelect(key) }
                    }
                }
            }
        }
    }
}

/** Width follows the bits, but a cell never gets too narrow for its label and value. */
private fun cellWeight(c: HeaderCell): Float =
    (if (c.bits == 0) 32 else c.bits.coerceAtMost(32)).toFloat().coerceAtLeast(if (c.editable) 8f else 5f)

@Composable
private fun GridCell(name: String, color: Color, modifier: Modifier, maxLines: Int = 2) {
    Box(
        modifier.heightIn(min = 26.dp).clip(RoundedCornerShape(5.dp)).background(tint(color, 0.22f)).padding(horizontal = 3.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            name, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = maxLines, overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * An editable cell looks like an input box with a pencil, so it can't be taken for a fixed one ([GridCell], flat).
 * One that must get a value is dashed until it has one. A cell with a usual value ([default]) looks the same whether
 * the task changes it or not: finding out which ones to change is the learner's job.
 */
@Composable
private fun EditCell(
    name: String, value: String?, default: String, needed: Boolean, verdict: Boolean?, selected: Boolean,
    editable: Boolean, viewHeight: Int, color: Color, modifier: Modifier, onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val shown = value ?: default
    val missing = needed && shown.isEmpty()
    val changed = value != null
    val line = when {
        verdict == true -> successColor()
        verdict == false -> scheme.error
        selected -> scheme.onSurface
        missing || changed -> color
        else -> color.copy(alpha = 0.6f)
    }
    val lineWidth = if (selected || changed || verdict != null) 2.dp else 1.dp
    val bg = if (selected) tint(color, 0.45f) else scheme.surfaceContainerLowest
    val fg = readableOn(bg, scheme.onSurface)
    val state = listOfNotNull(
        shown.ifEmpty { stringResource(R.string.builder_cell_empty) },
        when (verdict) { true -> stringResource(R.string.builder_cell_right); false -> stringResource(R.string.builder_cell_wrong); null -> null }
    ).joinToString()
    val shape = RoundedCornerShape(6.dp)
    val intoView = remember { BringIntoViewRequester() }
    LaunchedEffect(selected, viewHeight) { if (selected) intoView.bringIntoView() }
    val pencil = rememberVectorPainter(Icons.Rounded.Edit)
    Column(
        modifier.bringIntoViewRequester(intoView)
            .heightIn(min = 44.dp).clip(shape).background(bg)
            .then(if (missing && !selected && verdict == null) Modifier.dashedBorder(line, 2.dp, 6.dp) else Modifier.border(lineWidth, line, shape))
            // Drawn, not laid out: in a narrow cell it must not take the room of the label.
            .drawBehind {
                if (!editable) return@drawBehind
                val side = 9.dp.toPx()
                translate(size.width - side - 3.dp.toPx(), size.height - side - 3.dp.toPx()) {
                    with(pencil) { draw(Size(side, side), alpha = 0.8f, colorFilter = ColorFilter.tint(if (selected) fg else color)) }
                }
            }
            .clickable(onClick = onClick)
            .semantics { this.selected = selected; stateDescription = state }
            .padding(horizontal = 3.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Text(name, style = MaterialTheme.typography.labelSmall, color = fg, textAlign = TextAlign.Center)
        if (missing || shown.isNotEmpty()) Text(
            when (verdict) { true -> "✓ "; false -> "✗ "; null -> "" } + shown.ifEmpty { "?" },
            style = MaterialTheme.typography.labelMedium, fontFamily = JetBrainsMonoFontFamily,
            fontWeight = if (missing || changed) FontWeight.Bold else FontWeight.Normal,
            color = if (verdict == null) fg else readableOn(bg, line), textAlign = TextAlign.Center
        )
    }
}

@Composable
fun successColor(): Color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color(0xFF3DDC97) else Color(0xFF00794F)

/** The frame on the cable: it grows as layers are added, outermost header first, and leaves for the receiver once it is right. */
@Composable
fun PacketWire(layers: List<Pair<String, Color>>, sent: Boolean, modifier: Modifier = Modifier) {
    val progress = remember { Animatable(if (sent) 1f else 0f) }
    LaunchedEffect(sent) { if (sent) progress.animateTo(1f, tween(1600, easing = FastOutSlowInEasing)) else progress.snapTo(0f) }
    val label = if (layers.isEmpty()) stringResource(R.string.builder_wire_empty)
    else stringResource(R.string.builder_wire, layers.joinToString { it.first })
    val line = MaterialTheme.colorScheme.outline
    val arrived = sent && progress.value == 1f
    Row(
        modifier.fillMaxWidth().height(44.dp).clearAndSetSemantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Computer, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
        BoxWithConstraints(Modifier.weight(1f).height(28.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
            Canvas(Modifier.fillMaxWidth().height(28.dp)) {
                drawLine(line, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2.dp.toPx())
            }
            val cell = 20.dp
            val room = maxWidth - cell * layers.size
            Row(Modifier.offset(x = (room * progress.value).coerceAtLeast(0.dp)).clip(RoundedCornerShape(5.dp))) {
                layers.forEach { (_, c) -> Box(Modifier.size(cell).background(c)) }
            }
        }
        Icon(
            if (arrived) Icons.Rounded.CheckCircle else Icons.Rounded.Dns, contentDescription = null,
            tint = if (arrived) successColor() else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp)
        )
    }
}

/** A small nested picture for the task list. It shows how many layers there are, not which ones. */
@Composable
fun NestGlyph(layers: Int, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier.size(width = 44.dp, height = 36.dp)) {
        val n = layers.coerceIn(1, 7)
        val step = size.minDimension / 2 / (n + 0.5f)
        repeat(n) { i ->
            val d = step * i + 1.dp.toPx()
            drawRoundRect(
                color.copy(alpha = 0.35f + 0.65f * (i + 1) / n), topLeft = Offset(d, d),
                size = Size(size.width - 2 * d, size.height - 2 * d), cornerRadius = CornerRadius(4.dp.toPx()), style = Stroke(1.3.dp.toPx())
            )
        }
    }
}

/** The block under the finger. [origin] is the root position of the parent this is drawn in. */
@Composable
fun DragGhost(drag: PacketDragState, origin: Offset) {
    val b = drag.block ?: return
    var size by remember { mutableStateOf(Size.Zero) }
    Box(
        Modifier
            .offset {
                val p = drag.position - origin
                // Slightly above the finger, so the block is not hidden by it.
                androidx.compose.ui.unit.IntOffset((p.x - size.width / 2).toInt(), (p.y - size.height * 0.9f).toInt())
            }
            .onGloballyPositioned { size = it.size.toSize() }
            .clearAndSetSemantics { }
    ) {
        Surface(shape = RoundedCornerShape(10.dp), shadowElevation = 8.dp, color = Color.Transparent, border = BorderStroke(0.dp, Color.Transparent)) {
            PacketBlock(b.label, b.color, Modifier.width(IntrinsicSize.Max))
        }
    }
}
