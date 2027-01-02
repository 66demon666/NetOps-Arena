package com.warfarellen.netops.arena.ui.provider

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Control
import com.warfarellen.netops.arena.engine.provider.Dest
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.FlowResult
import com.warfarellen.netops.arena.engine.provider.Flowchart
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Pipeline
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Report
import com.warfarellen.netops.arena.engine.provider.Setup
import com.warfarellen.netops.arena.engine.provider.Stage
import com.warfarellen.netops.arena.engine.provider.Step as PacketStep
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One packet that is led through a device by the player. The flow is looked up again every second, [at] is the number of the stop. */
internal data class Walk(val traffic: Traffic, val dest: Dest, val from: Int?, val to: Int?, val at: Int = 0) {
    constructor(f: FlowResult) : this(f.flow.traffic, f.flow.dest, f.flow.from, f.flow.to)
    fun find(live: Live): FlowResult? = live.report.flows.firstOrNull { it.flow.traffic == traffic && it.flow.dest == dest && it.flow.from == from && it.flow.to == to && !it.flow.isDevice && it.flow.via == null }

    companion object {
        /** Traffic that goes through the device, what loses the most first, one of every kind. */
        fun all(live: Live, device: Int): List<FlowResult> {
            val own = live.world.inside(device).map { it.id }.toSet()
            return live.report.flows.filter { f -> !f.flow.isDevice && f.flow.via == null && f.flow.traffic != Traffic.NOISE && f.trace?.path()?.any { it.block in own } == true }
                .sortedWith(compareByDescending<FlowResult> { it.rate * (1 - it.share) > 0.5 }.thenByDescending { it.rate }).distinctBy { it.flow.traffic }
        }
    }
}

/** A place where the packet stops inside a device. */
internal class Stop(val stage: Stage, val step: PacketStep, val before: PacketStep?)

internal fun stops(live: Live, device: Int, f: FlowResult): List<Stop> {
    val path = f.trace?.path().orEmpty()
    return path.mapIndexedNotNull { i, s ->
        val b = live.world.block(s.block)?.takeIf { it.device == device } ?: return@mapIndexedNotNull null
        // A board is crossed twice: on the way in it leads on by "rx", on the way out by a jack.
        val stage = if (b.type.isBoard) (if (s.socket == "rx" || s.socket == null && path.getOrNull(i - 1)?.let { live.world.block(it.block)?.device } != device) Stage.INTAKE else Stage.SEND) else Stage.of(b.type) ?: return@mapIndexedNotNull null
        Stop(stage, s, path.getOrNull(i - 1))
    }
}

internal val VOICE_COLOR = Color(0xFFB58CFF)

@Composable
internal fun markColor(m: Mark): Color = when (m) { Mark.URGENT -> VOICE_COLOR; Mark.IMPORTANT -> MaterialTheme.colorScheme.secondary; Mark.NORMAL -> MaterialTheme.colorScheme.primary }

internal fun stageTitle(s: Stage): Int = when (s) {
    Stage.INTAKE -> R.string.provider_stage_intake
    Stage.PARSE -> R.string.provider_stage_parse
    Stage.SEARCH -> R.string.provider_stage_search
    Stage.RULES -> R.string.provider_stage_rules
    Stage.MEMORY -> R.string.provider_stage_memory
    Stage.ORDER -> R.string.provider_stage_order
    Stage.SEND -> R.string.provider_stage_send
    Stage.CPU -> R.string.provider_stage_cpu
}

/** What a player holds on the drawing of a device. */
private sealed interface Held {
    /** A line that is led from this socket. */
    data class Line(val from: End) : Held
    /** A block with the place of the finger on it, in cells. */
    data class Moving(val block: Block, val dx: Float, val dy: Float) : Held
}

/** A socket on the edge of a block, in cells. */
internal class Sock(val end: End, val x: Float, val y: Float, val isOut: Boolean, val isSide: Boolean)

/** Where everything stands on the drawing of a device. All figures are cells. */
internal class Chart(val w: World, val device: Int) {
    val inside: List<Block> = w.inside(device)
    val lines: List<Wire> = Flowchart.inner(w, device)
    val boxes: List<Pair<Block, Flowchart.Box>> = Flowchart.boxes(inside).map { it to Flowchart.box(it) }
    val boards: List<Block> = inside.filter { it.type.isBoard }
    val bottom: Int = Flowchart.bottom(inside)
    val height: Int = bottom + Flowchart.STRIP
    val open: Map<End, Boolean> = Flowchart.open(w, device).associate { End(it.block, it.socket) to it.isMain }

    val socks: List<Sock> = inside.flatMap { b ->
        b.type.sockets.filter { it.way != Way.LINE && (it.id != "mirror" || inside.any { o -> o.type == BlockType.ANALYZER }) && (it.id != "tx" || b.id == boards.first().id) }.mapNotNull { s ->
            val e = End(b.id, s.id)
            Flowchart.cell(inside, e)?.let { (c, r) -> Sock(e, c + 0.5f, if (s.way == Way.OUT) r.toFloat() else r + 1f, s.way == Way.OUT, s.isSide) }
        }
    }
    val at: Map<End, Sock> = socks.associateBy { it.end }

    val tracks: Map<Int, List<Offset>> = Flowchart.tracks(inside, lines).mapNotNull { (id, corners) ->
        val x = lines.first { it.id == id }
        val a = at[x.a] ?: return@mapNotNull null
        val b = at[x.b] ?: at[End(boards.first().id, x.b.socket)] ?: return@mapNotNull null
        id to listOf(Offset(a.x, a.y)) + corners.map { (c, r) -> Offset(c + 0.5f, r + 0.5f) } + Offset(b.x, b.y)
    }.toMap()

    fun sock(x: Float, y: Float): Sock? = socks.minByOrNull { hypot(it.x - x, it.y - y) }?.takeIf { hypot(it.x - x, it.y - y) < 0.95f }
    fun block(x: Float, y: Float): Block? = boxes.firstOrNull { (_, b) -> x >= b.col && x < b.col + b.width && y >= b.row && y < b.bottom }?.first
    fun line(x: Float, y: Float): Wire? = tracks.minByOrNull { far(it.value, x, y) }?.takeIf { far(it.value, x, y) < 0.7f }?.let { (id, _) -> lines.first { it.id == id } }

    /** The end a led line would snap to: the nearest that fits, or the inlet of the block under the finger. */
    fun target(from: End, x: Float, y: Float): Sock? {
        val fit = socks.filter { it.end.block != from.block && Provider.fits(w, from, it.end) == null }
        return fit.minByOrNull { hypot(it.x - x, it.y - y) }?.takeIf { hypot(it.x - x, it.y - y) < 1.7f }
            ?: block(x, y)?.let { b -> fit.filter { it.end.block == b.id }.minByOrNull { hypot(it.x - x, it.y - y) } }
            ?: if (y > bottom) fit.firstOrNull { it.end.socket == "tx" } else if (y < Flowchart.STRIP) fit.firstOrNull { it.end.socket == "rx" } else null
    }
}

/** The inside of a device as a block diagram: ports on top, tables of the chip, the memory with a queue for every port, ports below. Lines are led by a finger. */
@Composable
internal fun DevicePage(live: Live, d: Device, walk: Walk?, panel: Panel?, act: PanelActions, modifier: Modifier = Modifier) = BoxWithConstraints(modifier) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val cell = (minOf(maxWidth, 460.dp) - 16.dp) / Flowchart.COLUMNS
    val unit = cell.value
    val chart = remember(w.blocks, w.wires, w.devices) { Chart(w, d.id) }
    val now by rememberUpdatedState(chart)
    val hand = remember(d.id) { Hand<Held>() }
    val scroll = rememberScrollState()
    val density = LocalDensity.current.density
    val stop = walk?.find(live)?.let { f -> stops(live, d.id, f).let { it.getOrNull(walk.at.coerceIn(0, maxOf(0, it.lastIndex))) } }
    val picked = (panel as? Panel.OfOutlet)?.end
    val placing = (panel as? Panel.Place)?.type
    val marked = (panel as? Panel.OfInner)?.wire
    val from = (hand.held as? Held.Line)?.from ?: picked
    val fits = remember(chart, from) { if (from == null) emptySet() else chart.socks.filter { it.end.block != from.block && Provider.fits(w, from, it.end) == null }.map { it.end }.toSet() }
    // The line a new block usually stands in is shown, but the choice is the player's.
    val usual = remember(chart, placing) { placing?.let { Pipeline.usualLine(w, d.id, it)?.id } }
    val phase = rememberInfiniteTransition(label = "packets").animateFloat(0f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    LaunchedEffect(d.id, stop?.step?.block, stop?.stage, picked, marked) {
        val row = when {
            stop != null -> if (stop.stage == Stage.INTAKE) 0 else if (stop.stage == Stage.SEND && w.block(stop.step.block)?.type?.isBoard == true) chart.bottom else chart.boxes.firstOrNull { it.first.id == stop.step.block }?.second?.row
            picked != null -> chart.at[picked]?.y?.toInt()
            marked != null -> chart.tracks[marked]?.firstOrNull()?.y?.toInt()
            else -> null
        } ?: return@LaunchedEffect
        val y = row * unit * density
        if (y < scroll.value + 60 * density || y > scroll.value + scroll.viewportSize - 150 * density) scroll.animateScrollTo((y - 120 * density).toInt().coerceAtLeast(0))
    }
    val measurer = rememberMeasurer()
    val painter = remember(live, c, measurer) { Painter(live, null, c, measurer) }

    fun join(a: End, b: End) { act.close(); act.edit { Provider.join(it, a, b) } }
    fun put(type: BlockType, at: Pair<Int, Int>?, wire: Int?) { act.close(); act.edit { Provider.build(it, type, d.id, isLoose = wire == null, at = at, wire = wire) } }
    val grips = Grips<Held>(
        pull = { x, y -> if (walk != null || placing != null) null else now.sock(x, y)?.let { Held.Line(it.end) } },
        lift = { x, y -> if (walk != null) null else now.block(x, y)?.let { b -> Flowchart.box(b).let { Held.Moving(b, x - it.col, y - it.row) } } },
        onDrop = { g, x, y ->
            when (g) {
                is Held.Line -> now.target(g.from, x, y)?.let { join(g.from, it.end) } ?: act.panel(Panel.OfOutlet(g.from))
                is Held.Moving -> act.edit { Provider.moveBlock(it, g.block.id, (x - g.dx).roundToInt(), (y - g.dy).roundToInt()) }
            }
        },
        onTap = { x, y ->
            val ch = now
            val sock = ch.sock(x, y)
            val near = ch.line(x, y)
            val b = ch.block(x, y)
            val queue = b?.takeIf { it.type == BlockType.MMU }?.let { m -> queueAt(live, m, x, y - m.row) }
            when {
                placing != null -> if (near != null) put(placing, null, near.id) else if (b == null && y > Flowchart.STRIP && y < ch.bottom) put(placing, (x - Flowchart.WIDTH / 2).roundToInt() to (y - 1).roundToInt(), null) else Unit
                picked != null && sock != null && Provider.fits(w, picked, sock.end) == null -> join(picked, sock.end)
                picked != null && b != null && ch.target(picked, x, y) != null -> join(picked, ch.target(picked, x, y)!!.end)
                sock != null -> if (sock.end == picked) act.close() else act.panel(Panel.OfOutlet(sock.end))
                queue != null -> act.open(View.Queue(d.id, queue))
                b != null -> act.panel(Panel.OfBlock(b.id))
                near != null -> act.panel(Panel.OfInner(near.id))
                y < Flowchart.STRIP -> ch.boards.getOrNull((x / Flowchart.COLUMNS * ch.boards.size).toInt())?.let { act.panel(Panel.OfBlock(it.id)) } ?: act.panel(Panel.Offers(d.id, BlockType.PORTS))
                else -> act.close()
            }
        }
    )
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 84.dp).testTag("provider_chart"), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(cell * Flowchart.COLUMNS, cell * chart.height).grips(hand, unit, scroll, grips)) {
            Canvas(Modifier.fillMaxSize()) { grid(c, unit); chip(chart, c, unit) }
            Canvas(Modifier.fillMaxSize().testTag("provider_chart_lines")) { lines(live, chart, c, unit, phase.value, stop, marked, usual, placing != null, hand) }
            Strip(live, chart, d, isIntake = true, Modifier.size(cell * Flowchart.COLUMNS, cell * Flowchart.STRIP), stop)
            Strip(live, chart, d, isIntake = false, Modifier.offset(y = cell * chart.bottom).size(cell * Flowchart.COLUMNS, cell * Flowchart.STRIP), stop)
            chart.boxes.forEach { (b, x) ->
                val moving = (hand.held as? Held.Moving)?.takeIf { it.block.id == b.id }
                val at = if (moving == null) Modifier.offset(cell * x.col, cell * x.row) else Modifier.offset { IntOffset(if (b.type == BlockType.MMU) 0 else ((hand.x - moving.dx) * unit * density).roundToInt(), ((hand.y - moving.dy) * unit * density).roundToInt()) }.zIndex(1f)
                val size = Modifier.size(cell * x.width, cell * x.height)
                if (b.type == BlockType.MMU) Memory(live, b, isHere = stop?.step?.block == b.id, at.then(size), act) else BlockBox(live, b, isHere = stop?.step?.block == b.id, isMarked = (panel as? Panel.OfBlock)?.id == b.id || moving != null, at.then(size), act)
            }
            Canvas(Modifier.fillMaxSize()) { sockets(chart, c, unit, from, fits, hand, phase.value, painter, live) }
        }
        if (chart.boards.isEmpty()) Text(stringResource(R.string.provider_gap_no_board), Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium, color = c.error)
    }
    if (panel == null && walk == null) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        FilledTonalButton(onClick = { act.edit { Provider.align(it, d.id) } }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_align")) { Text(stringResource(R.string.provider_align)) }
        Button(onClick = { act.panel(Panel.Offers(d.id)) }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_add_block")) { Icon(Icons.Rounded.Add, null); Text(stringResource(R.string.provider_block_word), Modifier.padding(start = 4.dp)) }
    }
}

private fun DrawScope.grid(c: ColorScheme, unit: Float) {
    val k = unit * density
    val rows = (size.height / k).toInt()
    for (r in 0..rows) for (x in 0..Flowchart.COLUMNS) drawCircle(c.outlineVariant.copy(alpha = 0.6f), 1.2f * density, Offset(x * k, r * k))
}

/** The case of the chip. The processor stands beside it: only packets for the device itself go there. */
private fun DrawScope.chip(chart: Chart, c: ColorScheme, unit: Float) {
    val k = unit * density
    val top = (Flowchart.TOP - 0.55f) * k
    val end = (chart.bottom - 0.45f) * k
    val own = chart.boxes.filter { Stage.of(it.first.type) == Stage.CPU && it.second.col + it.second.width >= Flowchart.COLUMNS - 1 }.map { it.second }
    val r = CornerRadius(14 * density)
    drawRoundRect(c.primary.copy(alpha = 0.09f), Offset(0f, top), Size(size.width, end - top), r)
    drawRoundRect(c.primary, Offset(0f, top), Size(size.width, end - top), r, style = Stroke(2 * density))
    if (own.isEmpty()) return
    val x = (own.minOf { it.col } - 0.5f) * k
    val y0 = (own.minOf { it.row } - 1.2f) * k
    val y1 = (own.maxOf { it.bottom } + 0.9f) * k
    // Nothing of the chip may stand in the way of the cut.
    if (chart.boxes.any { (b, o) -> Stage.of(b.type) != Stage.CPU && (o.col + o.width) * k > x && o.row * k < y1 && o.bottom * k > y0 }) return
    drawRect(c.surfaceContainerLowest, Offset(x, y0), Size(size.width - x + 2 * density, y1 - y0))
    val edge = Path().apply { moveTo(size.width, y0); lineTo(x, y0); lineTo(x, y1); lineTo(size.width, y1) }
    drawPath(edge, c.primary, style = Stroke(2 * density))
}

private val ASIDE = Color(0xFF8E6BD8)

private fun DrawScope.lines(live: Live, chart: Chart, c: ColorScheme, unit: Float, phase: Float, stop: Stop?, marked: Int?, usual: Int?, isPlacing: Boolean, hand: Hand<Held>) {
    val k = unit * density
    fun rate(x: Wire) = live.report.wires[x.id]?.sum() ?: 0.0
    val most = chart.lines.maxOfOrNull { rate(it) }?.coerceAtLeast(0.1) ?: 1.0
    val moving = (hand.held as? Held.Moving)?.block?.id
    chart.lines.sortedBy { rate(it) }.forEach { x ->
        val track = chart.tracks[x.id] ?: return@forEach
        val rate = rate(x)
        val target = chart.w.block(x.b.block) ?: return@forEach
        val isHere = stop != null && stop.before?.block == x.a.block && stop.before.socket == x.a.socket && (stop.step.block == x.b.block || target.type.isBoard && chart.w.block(stop.step.block)?.type?.isBoard == true)
        val isSide = chart.at[x.a]?.isSide == true
        val isLosing = (live.report.loss[target.id] ?: 0.0) > 0.01 || target.type.isBoard && live.report.queues.values.any { q -> q.values.any { it.missing > 0.005 } }
        val color = when {
            isHere || x.id == marked -> c.onSurface
            isLosing && rate > 0.05 -> c.error
            Stage.of(target.type) == Stage.CPU -> ASIDE
            rate <= 0.05 -> c.outline
            isSide -> c.tertiary
            else -> c.primary
        }.copy(alpha = if (x.a.block == moving || x.b.block == moving) 0.3f else if (stop != null && !isHere) 0.35f else 1f)
        val thick = ((if (rate <= 0.05) 1.6f else 2f + 5f * sqrt(rate / most).toFloat()) + if (isHere || x.id == marked) 1.5f else 0f) * density
        val path = bent(track.map { Offset(it.x * k, it.y * k) }, 8 * density)
        if (x.id == usual || isPlacing) drawPath(path, c.tertiary.copy(alpha = if (x.id == usual) 0.55f else 0.22f), style = Stroke(thick + 12 * density))
        stream(path, color, thick, if (rate > 0.05 && stop == null) phase else null)
        track.last().let { arrow(Offset(it.x * k, it.y * k), maxOf(4.5f * density, thick * 0.9f), color) }
    }
}

private fun DrawScope.sockets(chart: Chart, c: ColorScheme, unit: Float, from: End?, fits: Set<End>, hand: Hand<Held>, phase: Float, painter: Painter, live: Live) {
    val k = unit * density
    val moving = (hand.held as? Held.Moving)?.block?.id
    val beat = abs(phase - 0.5f) * 2
    val dp = density
    chart.socks.forEach { s ->
        if (s.end.block == moving) return@forEach
        val at = Offset(s.x * k, s.y * k)
        val isOpen = chart.open[s.end] == true
        val isFree = s.end in chart.open
        when {
            s.end == from -> { drawCircle(c.tertiary.copy(alpha = 0.35f), 15 * density, at); drawCircle(c.tertiary, 9 * density, at) }
            from != null && s.end in fits -> { drawCircle(c.tertiaryContainer, (8 + 3 * beat) * density, at); drawCircle(c.tertiary, (8 + 3 * beat) * density, at, style = Stroke(2.5f * density)) }
            isOpen -> {
                // An outlet that leads nowhere calls for a line.
                drawCircle(c.error.copy(alpha = 0.25f + 0.35f * beat), (9 + 5 * beat) * density, at)
                drawCircle(c.error, 6.5f * density, at)
            }
            else -> {
                val a = if (from != null) 0.35f else if (isFree) 0.55f else 1f
                drawCircle(c.surfaceContainerLowest, 5.5f * density, at)
                drawCircle((if (s.isSide) c.tertiary else c.primary).copy(alpha = a), 5.5f * density, at, style = Stroke(2 * density))
            }
        }
        if (isOpen && from == null) live.world.block(s.end.block)?.let { b ->
            val lost = live.report.note(b.id, "reason:NO_WIRE")
            if (lost > 0.05) with(painter) { withTransform({ scale(dp, dp, Offset.Zero) }) { text("−" + speed(lost), at.x / dp, at.y / dp + 9, 12f, c.error, 130f, isBold = true, isCentred = true) } }
        }
    }
    val g = hand.held as? Held.Line ?: return
    val a = chart.at[g.from] ?: return
    val t = chart.target(g.from, hand.x, hand.y)
    val to = if (t != null) Offset(t.x * k, t.y * k) else Offset(hand.x * k, hand.y * k)
    val start = Offset(a.x * k, a.y * k)
    val mid = (start.y + to.y) / 2
    drawPath(bent(listOf(start, Offset(start.x, mid), Offset(to.x, mid), to), 8 * density), c.tertiary, style = Stroke(3.5f * density, pathEffect = if (t == null) PathEffect.dashPathEffect(floatArrayOf(9 * density, 6 * density)) else null))
    drawCircle(c.tertiary, if (t != null) 10 * density else 6 * density, to)
}

/** Ports that receive, or the same ports when they send. */
@Composable
private fun Strip(live: Live, chart: Chart, d: Device, isIntake: Boolean, modifier: Modifier, stop: Stop?) {
    val c = MaterialTheme.colorScheme
    val w = live.world
    val isHere = stop != null && stop.stage == (if (isIntake) Stage.INTAKE else Stage.SEND) && w.block(stop.step.block)?.type?.isBoard == true
    val busy = if (isIntake) null else live.report.queues.filterKeys { id -> chart.inside.any { it.id == id } }.values.firstOrNull()?.filterKeys { it != Report.SHAPE }?.maxByOrNull { it.value.use }
    Surface(modifier.testTag(if (isIntake) "provider_strip_in" else "provider_strip_out"), shape = RoundedCornerShape(12.dp), color = c.surfaceContainerHigh, border = BorderStroke(if (isHere) 2.5.dp else 1.dp, if (isHere) c.onSurface else c.outline)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (isIntake) R.string.provider_strip_in else R.string.provider_strip_out), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (isIntake) Text(stringResource(R.string.provider_ports_used, chart.boards.sumOf { taken(w, it) }, chart.boards.sumOf { it.type.access }), style = MaterialTheme.typography.labelMedium, color = c.secondary)
                else if (busy != null) Text(stringResource(R.string.provider_send_to, portShort(w, busy.key), (busy.value.use * 100).roundToInt().coerceAtMost(100)), style = MaterialTheme.typography.labelMedium, color = loadColor(busy.value.use, c), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chart.boards.forEach { b -> Box(Modifier.weight(1f).semantics { contentDescription = blockName(w, b) }) { Ports(live, b) } } }
        }
    }
}

/** A table or another block of the chip: what it is and the figure that matters. Touches are taken by the whole drawing. */
@Composable
private fun BlockBox(live: Live, b: Block, isHere: Boolean, isMarked: Boolean, modifier: Modifier, act: PanelActions) {
    val c = MaterialTheme.colorScheme
    val use = live.report.use(b)
    val isAside = Stage.of(b.type) == Stage.CPU
    val isBad = b.id in live.faults || use > 0.97
    val title = stringResource(blockTitle(b.type))
    val about = summary(live, b)
    Surface(modifier.testTag("provider_block_${b.type.name}").semantics(mergeDescendants = true) { contentDescription = "$title. $about"; role = Role.Button; onClick { act.panel(Panel.OfBlock(b.id)); true } }, shape = RoundedCornerShape(10.dp),
        color = if (isAside) ASIDE.copy(alpha = 0.16f).compositeOver(c.surfaceContainerLowest) else c.surfaceContainerLowest, shadowElevation = if (isMarked) 6.dp else 0.dp,
        border = BorderStroke(if (isHere || isMarked) 2.5.dp else 1.5.dp, when { isHere -> c.onSurface; isMarked -> c.primary; isBad -> c.error; isAside -> ASIDE; else -> c.outline })) {
        Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.labelMedium.copy(lineHeight = 15.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            val (figure, color) = figure(live, b)
            if (figure.isNotEmpty()) Text(figure, style = MaterialTheme.typography.labelMedium.copy(lineHeight = 15.sp), color = color ?: if (isBad) c.error else loadColor(use, c), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The one figure that fits into a box. */
@Composable
private fun figure(live: Live, b: Block): Pair<String, Color?> {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val records = live.report.note(b.id, "records").roundToInt()
    return when {
        b.type.recordsAt(1) > 0 -> stringResource(R.string.provider_ports_used, records, b.type.recordsAt(b.level)) to if (records >= b.type.recordsAt(b.level)) MaterialTheme.colorScheme.error else null
        b.type == BlockType.VLAN -> b.setup.vlans.values.distinct().sorted().joinToString().ifEmpty { "—" } to grey
        b.type == BlockType.LIMITER -> speed(b.setup.limit.toDouble()) to grey
        b.type == BlockType.BGP -> Net(live.world).exits.filter { it.device == b.device }.let { e -> "${e.count { it.session != null && it.fault == null }} / ${e.size}" } to null
        b.speed > 0 -> "${(live.report.use(b) * 100).roundToInt()}%" to null
        else -> "" to null
    }
}

private const val MOST = 5

/** Queues worth a column: the most loaded, in the order of their ports. */
private fun columns(live: Live, mmu: Block): List<Pair<String, Report.PortQueue>> = live.report.queues[mmu.id].orEmpty().toList().let { all ->
    all.sortedWith(compareByDescending<Pair<String, Report.PortQueue>> { (it.second.missing * 100).roundToInt() }.thenByDescending { it.second.use }).take(MOST).sortedBy { all.indexOf(it) }
}

/** The queue under a finger, [y] is counted from the top of the memory. */
private fun queueAt(live: Live, mmu: Block, x: Float, y: Float): String? = columns(live, mmu).let { l -> if (l.isEmpty() || y < 2.2f) null else l[(x / Flowchart.COLUMNS * l.size).toInt().coerceIn(l.indices)].first }

/** The shared memory and a queue for every port: the height is what the queue has taken of its limit, the dashed line is the limit. */
@Composable
private fun Memory(live: Live, b: Block, isHere: Boolean, modifier: Modifier, act: PanelActions) {
    val c = MaterialTheme.colorScheme
    val w = live.world
    val list = columns(live, b)
    val all = live.report.queues[b.id].orEmpty()
    val used = all.values.sumOf { it.used }
    val size = b.type.memoryAt(b.level)
    val lost = all.values.maxOfOrNull { it.missing } ?: 0.0
    Surface(modifier.testTag("provider_memory"), shape = RoundedCornerShape(12.dp), color = c.primaryContainer.copy(alpha = 0.65f).compositeOver(c.surfaceContainerLowest), border = BorderStroke(if (isHere) 3.dp else 2.dp, if (isHere) c.onSurface else c.primary)) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(Modifier.fillMaxWidth().semantics { onClick { act.panel(Panel.OfBlock(b.id)); true } }.testTag("provider_block_MMU"), verticalAlignment = Alignment.CenterVertically) {
                Text("MMU", style = MaterialTheme.typography.titleSmall, color = c.onSurface)
                Text(stringResource(R.string.provider_memory_shared), Modifier.weight(1f).padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.provider_memory_kb, short(used), size.roundToInt().toString()), style = MaterialTheme.typography.labelMedium)
            }
            Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                val r = CornerRadius(this.size.height / 2)
                drawRoundRect(c.surfaceContainerLowest, cornerRadius = r)
                if (used > 0) drawRoundRect(if (used / size > 0.9) c.error else c.primary, size = Size((this.size.width * (used / size).coerceIn(0.0, 1.0)).toFloat().coerceAtLeast(this.size.height), this.size.height), cornerRadius = r)
            }
            if (list.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.provider_no_traffic), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant) }
            else {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    list.forEach { (ref, q) ->
                        val label = queueLabel(live, ref, q)
                        Column(Modifier.weight(1f).fillMaxHeight().semantics(mergeDescendants = true) { contentDescription = label; role = Role.Button; onClick { act.open(View.Queue(b.device!!, ref)); true } }.testTag("provider_queue_$ref"), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(portShort(w, ref), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Column0(q, c, Modifier.fillMaxWidth().weight(1f))
                            Text(queueFigure(q), style = MaterialTheme.typography.labelMedium, color = if (q.missing > 0.005) c.error else c.onSurface, maxLines = 1)
                        }
                    }
                }
                Row {
                    Text(stringResource(if (all.size > list.size) R.string.provider_queues_some else R.string.provider_queues_all, all.size), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1)
                    if (lost > 0.005) Text(stringResource(R.string.provider_queue_lost, percent(lost)), style = MaterialTheme.typography.labelMedium, color = c.error)
                }
            }
        }
    }
}

/** One queue, or three when the scheduler sorts packets. */
@Composable
private fun Column0(q: Report.PortQueue, c: ColorScheme, modifier: Modifier) {
    val marks = Mark.entries.map { markColor(it) }
    Canvas(modifier) {
        val r = CornerRadius(5 * density)
        drawRoundRect(c.surfaceContainerLowest, cornerRadius = r)
        val limit = 7 * density
        val parts = if (q.isSorted) q.queues else listOf(q.queues[Mark.NORMAL.ordinal])
        val each = size.width / parts.size
        parts.forEachIndexed { i, one ->
            val h = ((size.height - limit) * fill(one)).toFloat()
            if (h > 0) drawRoundRect(if (one.missing > 0.005) c.error else if (q.isSorted) marks[i] else c.primary, Offset(i * each + 2 * density, size.height - maxOf(h, 3 * density)), Size(each - 4 * density, maxOf(h, 3 * density)), CornerRadius(3 * density))
        }
        drawRoundRect(c.outline, cornerRadius = r, style = Stroke(density))
        drawLine(c.error, Offset(-3 * density, limit), Offset(size.width + 3 * density, limit), 1.5f * density, pathEffect = PathEffect.dashPathEffect(floatArrayOf(5 * density, 4 * density)))
    }
}

/** The shortest name of a port: "1–16" for flats, a word for the rest. */
internal fun portShort(w: World, ref: String): String {
    val b = ref.substringBefore(':').toIntOrNull()?.let { w.block(it) } ?: return portName(w, ref)
    val jack = ref.substringAfter(':')
    val x = (if (jack[0] == 'a') w.wireIn(b.id, jack.drop(1).toInt()) else null) ?: return portName(w, ref)
    return if (x.ports.size > 1) boardNumber(w, b)?.let { "$it/" }.orEmpty() + portsOf(x, if (x.a.block == b.id) x.a else x.b) else portName(w, ref)
}

internal fun taken(w: World, b: Block) = w.wires.filter { it.a.block == b.id || it.b.block == b.id }.sumOf { it.ports.size }

/** Where a port leads: "Flats, ports 1-16" or the name of the neighbour. */
internal fun portName(w: World, ref: String): String {
    if (ref == Report.SHAPE) return AppText.get(R.string.provider_port_shape)
    val b = ref.substringBefore(':').toIntOrNull()?.let { w.block(it) } ?: return ref
    val jack = ref.substringAfter(':')
    val x = (if (jack[0] == 'a') w.wireIn(b.id, jack.drop(1).toInt()) else null) ?: w.wireAt(b.id, jack) ?: return portTitle(jack)
    val far = (if (x.a.block == b.id) x.b else x.a).let { w.block(it.block) } ?: return portTitle(jack)
    val name = far.device?.let { id -> w.device(id)?.let { deviceName(w, it) } } ?: blockName(w, far)
    return if (x.ports.size > 1) AppText.get(R.string.provider_bundle_name, name, boardNumber(w, b)?.let { "$it/" }.orEmpty() + portsOf(x, if (x.a.block == b.id) x.a else x.b)) else name
}

/** Number of a board in its device, null when it is the only one. */
internal fun boardNumber(w: World, b: Block): Int? = w.inside(b.device ?: 0).filter { it.type.isBoard }.takeIf { it.size > 1 }?.indexOfFirst { it.id == b.id }?.plus(1)

/** Ports of a board in two rows, like on its front. */
@Composable
internal fun Ports(live: Live, b: Block, marked: End? = null, isFit: (End) -> Boolean = { false }, hint: End? = null, onTap: ((End) -> Unit)? = null) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val label = stringResource(R.string.provider_ports_taken) + " " + stringResource(R.string.provider_ports_used, taken(w, b), b.type.access)
    val columns = (b.type.access + 1) / 2 + if (b.type.fast > 0) (b.type.fast + 1) / 2 + 1 else 0
    val now by rememberUpdatedState(onTap)
    // A finger needs more room than an eye.
    val touch = if (onTap == null) Modifier.padding(end = 10.dp) else Modifier.testTag("provider_ports_${b.id}").pointerInput(b.id) {
        detectTapGestures { o ->
            val column = (o.x / size.width * columns).toInt().coerceIn(0, columns - 1)
            val line = if (o.y < size.height / 2) 0 else 1
            val own = (b.type.access + 1) / 2
            val i = (if (column < own) column else maxOf(0, column - own - 1)) * 2 + line
            now?.invoke(if (column < own) End(b.id, "a${i + 1}") else End(b.id, "u${(i + 1).coerceAtMost(b.type.fast)}"))
        }
    }
    val fits = if (onTap == null) emptySet() else ((1..b.type.access).map { "a$it" } + (1..b.type.fast).map { "u$it" }).filter { isFit(End(b.id, it)) }.toSet()
    Canvas(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(if (onTap == null) 30.dp else 56.dp).then(touch).semantics { contentDescription = label }) {
        val step = size.width / columns
        val row = size.height / 2
        fun cell(column: Int, line: Int, jack: String, color: Color) {
            val at = Offset(column * step + 1, line * row + 1)
            val box = Size(step - 4, row - 5)
            drawRoundRect(color, at, box, CornerRadius(5f))
            val edge = if (marked?.socket == jack) c.onSurface else if (hint?.socket == jack) c.tertiary else if (jack in fits) c.primary else null
            if (edge != null) drawRoundRect(edge, at, box, CornerRadius(5f), style = Stroke(5f))
        }
        for (i in 0 until b.type.access) {
            val x = w.wireIn(b.id, i + 1)
            cell(i / 2, i % 2, "a${i + 1}", when { i + 1 in b.dead -> c.error; x == null -> c.surfaceContainerHighest; (live.report.wires[x.id]?.sum() ?: 0.0) > 0.05 -> loadColor(live.report.useOf(x.id), c).copy(alpha = 0.75f); else -> c.outline })
        }
        for (i in 0 until b.type.fast) {
            val x = w.wireAt(b.id, "u${i + 1}")
            cell((b.type.access + 1) / 2 + 1 + i / 2, i % 2, "u${i + 1}", if (x == null) c.surfaceContainerHighest else loadColor(live.report.useOf(x.id), c))
        }
    }
}

internal fun markName(m: Mark): Int = when (m) { Mark.URGENT -> R.string.provider_class_urgent; Mark.IMPORTANT -> R.string.provider_class_important; Mark.NORMAL -> R.string.provider_class_normal }

private fun queueLabel(live: Live, ref: String, q: Report.PortQueue): String = AppText.get(R.string.provider_queue_chart_label, portName(live.world, ref), short(q.used), short(q.queues.first().limit),
    if (q.missing > 0.005) AppText.get(R.string.provider_queue_loses, percent(q.missing)) else AppText.get(R.string.provider_queue_ok))

/** "4" or "0.6": small losses must not look like none. */
internal fun percent(share: Double): String = (share * 100).let { if (it >= 1) it.roundToInt().toString() else String.format(java.util.Locale.getDefault(), "%.1f", it) }

/** What is lost, or how full the fullest queue of the port is when nothing is. */
internal fun queueFigure(q: Report.PortQueue): String = if (q.missing > 0.005) "−${percent(q.missing)}%" else "${(fill(q.queues.maxBy(::fill)) * 100).roundToInt()}%"

internal fun fill(q: Report.Queue): Double = if (q.rate > 0) (q.used / q.limit.coerceAtLeast(1.0)).coerceIn(0.0, 1.0) else 0.0

@Composable
internal fun QueueBar(q: Report.Queue, color: Color, height: Dp) {
    val c = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(c.surfaceContainerHighest, cornerRadius = r)
        if (q.rate > 0) drawRoundRect(if (q.missing > 0.005) c.error else color, size = Size((size.width * fill(q)).toFloat().coerceAtLeast(size.height), size.height), cornerRadius = r)
    }
}

/** What a block is busy with now, in one line. */
internal fun summary(live: Live, b: Block): String {
    val w = live.world
    val r = live.report
    fun note(name: String) = r.note(b.id, name)
    fun cut(v: Double) = if (v > 0.05) AppText.get(R.string.provider_sum_over, speed(v)) else ""
    fun records(v: Double) = AppText.get(R.string.provider_sum_records, v.roundToInt(), b.type.recordsAt(b.level))
    return when (b.type) {
        BlockType.VLAN -> b.setup.vlans.values.distinct().sorted().let { if (it.isEmpty()) AppText.get(R.string.provider_sum_vlan_none) else AppText.get(R.string.provider_sum_vlan, it.joinToString()) }
        BlockType.CLASSIFIER -> AppText.get(R.string.provider_sum_classes)
        BlockType.MAC -> AppText.get(R.string.provider_sum_mac, note("records").roundToInt(), b.type.recordsAt(b.level), (r.load[b.id] ?: 0.0).let { if (it > 0) (note("miss") / it * 100).roundToInt() else 0 })
        BlockType.COPY -> AppText.get(if (w.inside(b.device ?: 0).any { it.type == BlockType.MAC || it.type == BlockType.ROUTES }) R.string.provider_sum_copy_unknown else R.string.provider_sum_copy_all)
        BlockType.ROUTES -> AppText.get(R.string.provider_sum_routes, r.notes[b.id].orEmpty().keys.count { it.startsWith("route:") && it != "route:self" }) + if (b.setup.isAuto) ", " + AppText.get(R.string.provider_auto) else ""
        BlockType.ARP -> records(note("records"))
        BlockType.REWRITE -> AppText.get(R.string.provider_sum_rewrite)
        BlockType.NAT -> AppText.get(R.string.provider_sum_nat, Net.natIp(b.id)) + ". " + records(note("records"))
        BlockType.CACHE -> AppText.get(R.string.provider_sum_cache, if (note("asked") > 0) (note("hit") / note("asked") * 100).roundToInt() else 0)
        BlockType.ACL -> AppText.get(R.string.provider_sum_rules, b.setup.rules.size, speed(b.setup.rules.indices.filter { !b.setup.rules[it].isPermit }.sumOf { note("rule:$it") }))
        BlockType.LIMITER -> AppText.get(R.string.provider_sum_limit, speed(b.setup.limit.toDouble())) + cut(note("over"))
        BlockType.CRYPTO -> AppText.get(R.string.provider_sum_crypto, speed(note("secret")))
        BlockType.WRED -> AppText.get(R.string.provider_sum_wred, speed(note("early")))
        BlockType.SCHEDULER -> AppText.get(if (b.setup.isWeighted) R.string.provider_sum_weighted else R.string.provider_sum_strict)
        BlockType.LACP -> AppText.get(R.string.provider_sum_lacp, Net(w).trunks.values.count { t -> t.any { x -> w.block(x.a.block)?.device == b.device || w.block(x.b.block)?.device == b.device } })
        BlockType.BALANCER -> AppText.get(R.string.provider_sum_ecmp)
        BlockType.CPU -> AppText.get(R.string.provider_sum_cpu)
        BlockType.COPP -> AppText.get(R.string.provider_sum_copp, speed(b.setup.limitOf(Control.OTHER).toDouble())) + cut(Control.entries.sumOf { note("cut:${it.name}") })
        BlockType.BGP -> Net(w).exits.filter { it.device == b.device }.let { e -> AppText.get(R.string.provider_sum_bgp, e.count { it.session != null && it.fault == null }, e.size) }
        BlockType.ANALYZER -> AppText.get(R.string.provider_sum_analyzer, speed(r.load[b.id] ?: 0.0))
        else -> AppText.get(R.string.provider_load_value, short(r.load[b.id] ?: 0.0), speed(b.speed))
    }
}

/** Everything that can be put into the device, in the order a packet meets it. */
@Composable
internal fun OffersPanel(live: Live, p: Panel.Offers, act: PanelActions) {
    val w = live.world
    val d = w.device(p.device) ?: return
    val room = Provider.room(w, d).coerceAtLeast(0)
    Head(stringResource(R.string.provider_offers_title), stringResource(R.string.provider_free_slots, room, d.size.slots), act.close)
    if (room == 0 && act.only == null) GrowButton(live, d, act)
    val types = Stage.entries.flatMap { s -> Pipeline.offers(w, d.id, s) }.filter { act.only == null || it in act.only }.filter { p.type == null || it.isBoard }
    if (types.isEmpty()) Body(stringResource(R.string.provider_offers_none))
    types.sortedBy { if (w.isSite(d.place) || w.has(it.research)) 0 else 1 }.forEach { t -> Offer(live, d.id, t, act) }
}

/** Where a bought block goes: into a line, to a free place, or where such blocks usually stand. */
@Composable
internal fun PlacePanelOf(live: Live, p: Panel.Place, act: PanelActions) {
    val price = Provider.priceOf(live.world, p.type, p.device)
    Head(stringResource(blockTitle(p.type)), if (price == 0.0) stringResource(R.string.provider_free) else credits(price), act.close)
    Body(stringResource(R.string.provider_place_how))
    Button(onClick = { act.close(); act.edit { Provider.build(it, p.type, p.device) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_place_usual")) { Text(stringResource(R.string.provider_place_usual)) }
}

/** A socket that has been touched: where its line goes and where it may go. */
@Composable
internal fun OutletPanel(live: Live, end: End, act: PanelActions) {
    val w = live.world
    val b = w.block(end.block) ?: return
    val device = b.device ?: return
    val isOut = b.type.socket(end.socket)?.way == Way.OUT
    val now = w.wires.filter { if (isOut) it.a == end else it.b == end }
    val lost = live.report.note(b.id, "reason:NO_WIRE")
    Head(stringResource(if (isOut) R.string.provider_outlet else R.string.provider_inlet, blockTitleOf(b), socketTitle(b.type, end.socket)), if (isOut && now.isEmpty() && lost > 0.05) stringResource(R.string.provider_outlet_loses, speed(lost)) else null, act.close)
    now.forEach { x ->
        val far = w.block((if (isOut) x.b else x.a).block) ?: return@forEach
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (isOut) "→ " else "← ") + blockTitleOf(far), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { act.edit { Provider.cut(it, x.id) } }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_cut")) { Text(stringResource(R.string.provider_cut_wire)) }
        }
    }
    val usual = if (isOut) Pipeline.usual(w, end) else null
    val fit = w.inside(device).filter { it.id != b.id }.flatMap { o -> o.type.sockets.filter { it.way != Way.LINE }.map { End(o.id, it.id) } }.filter { e -> Provider.fits(w, end, e) == null && now.none { it.a == e || it.b == e } }.sortedBy { if (it == usual) 0 else 1 }
        .distinctBy { if (w.block(it.block)?.type?.isBoard == true) it.socket else "${it.block}.${it.socket}" }
    Body(stringResource(if (fit.isEmpty()) R.string.provider_outlet_none else R.string.provider_outlet_choose))
    fit.forEach { e ->
        val o = w.block(e.block)!!
        Item(if (o.type.isBoard) stringResource(R.string.provider_strip_out).takeIf { e.socket == "tx" } ?: stringResource(R.string.provider_strip_in) else stringResource(blockTitle(o.type)), if (o.type.isBoard) "" else socketTitle(o.type, e.socket), if (e == usual) stringResource(R.string.provider_usually) else "", "provider_into_${o.type.name}_${e.socket}", isMarked = e == usual) { act.close(); act.edit { Provider.join(it, end, e) } }
    }
    if (isOut) OutlinedButton(onClick = { act.panel(Panel.Offers(device)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_outlet_new)) }
}

@Composable
private fun blockTitleOf(b: Block) = stringResource(blockTitle(b.type))

/** A line inside the device. */
@Composable
internal fun InnerPanel(live: Live, x: Wire, act: PanelActions) {
    val w = live.world
    val a = w.block(x.a.block) ?: return
    val b = w.block(x.b.block) ?: return
    Head("${stringResource(blockTitle(a.type))} → ${stringResource(blockTitle(b.type))}", socketTitle(a.type, x.a.socket) + ", " + speed(live.report.wires[x.id]?.sum() ?: 0.0), act.close)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { act.panel(Panel.Offers(a.device!!)) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_insert")) { Text(stringResource(R.string.provider_insert)) }
        OutlinedButton(onClick = { act.close(); act.edit { Provider.cut(it, x.id) } }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_cut")) { Text(stringResource(R.string.provider_cut_wire)) }
    }
}

/** A packet inside the device, one stop after another. */
@Composable
internal fun WalkPanel(live: Live, device: Int, walk: Walk?, onWalk: (Walk?) -> Unit) {
    val all = Walk.all(live, device)
    val f = walk?.find(live)
    val stops = f?.let { stops(live, device, it) }.orEmpty()
    val at = (walk?.at ?: 0).coerceIn(0, maxOf(0, stops.lastIndex))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            all.take(5).forEach { o -> FilterChip(selected = f != null && o.flow.traffic == f.flow.traffic, onClick = { onWalk(Walk(o)) }, label = { Text(stringResource(trafficTitle(o.flow.traffic))) }, modifier = Modifier.testTag("provider_walk_${o.flow.traffic.name}")) }
        }
        IconButton(onClick = { onWalk(null) }, modifier = Modifier.testTag("provider_walk_close")) { Icon(Icons.Rounded.Close, stringResource(R.string.provider_close)) }
    }
    val stop = stops.getOrNull(at) ?: return Body(stringResource(R.string.provider_walk_none))
    val b = live.world.block(stop.step.block) ?: return
    val c = MaterialTheme.colorScheme
    Text(stringResource(R.string.provider_walk_step, at + 1, stops.size, stringResource(stageTitle(stop.stage))) + ", " + stringResource(if (stop.step.packet.isReply) R.string.provider_walk_reply else R.string.provider_walk_request), style = MaterialTheme.typography.titleSmall)
    val reason = stop.step.reason
    if (reason != null) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(stringResource(R.string.provider_walk_lost, stringResource(reasonTitle(reason))), style = MaterialTheme.typography.bodyMedium, color = c.error)
        Text(stringResource(reasonFix(reason)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    } else {
        val exit = stop.step.socket?.let { if (b.type == BlockType.MMU) null else if (it == "rx") stop.before?.let { s -> live.world.block(s.block)?.let { o -> blockName(live.world, o) } } else if (b.type.isBoard) portName(live.world, "${b.id}:$it") else socketTitle(b.type, it) }
        Text(listOfNotNull(stringResource(blockTitle(b.type)), exit).joinToString(": "), style = MaterialTheme.typography.bodyMedium)
        val waited = stop.step.delay - (stop.before?.delay ?: 0.0)
        if (b.type == BlockType.MMU) Text(stringResource(R.string.provider_walk_wait, short(waited.coerceAtLeast(0.0))), style = MaterialTheme.typography.bodySmall, color = if (waited > 20) c.error else c.onSurfaceVariant)
        val changed = if (stop.before == null) emptyList() else changes(stop.before, stop.step)
        if (b.type != BlockType.MMU) Text(if (changed.isEmpty()) stringResource(R.string.provider_walk_same) else changed.joinToString("\n"), style = MaterialTheme.typography.bodySmall, fontFamily = if (changed.isEmpty()) null else FontFamily.Monospace, color = if (changed.isEmpty()) c.onSurfaceVariant else c.primary)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick = { onWalk(walk!!.copy(at = at - 1)) }, enabled = at > 0, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_walk_back)) }
        Button(onClick = { onWalk(if (at < stops.lastIndex) walk!!.copy(at = at + 1) else null) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("provider_walk_next")) { Text(stringResource(if (at < stops.lastIndex) R.string.provider_walk_next else R.string.provider_walk_end)) }
    }
}
