package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Control
import com.warfarellen.netops.arena.engine.provider.Dest
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.FlowResult
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Pipeline
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Report
import com.warfarellen.netops.arena.engine.provider.Setup
import com.warfarellen.netops.arena.engine.provider.Stage
import com.warfarellen.netops.arena.engine.provider.Step as PacketStep
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.roundToInt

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

private fun stageEmpty(s: Stage): Int = when (s) {
    Stage.INTAKE -> R.string.provider_empty_intake
    Stage.PARSE -> R.string.provider_empty_parse
    Stage.SEARCH -> R.string.provider_empty_search
    Stage.RULES -> R.string.provider_empty_rules
    Stage.ORDER -> R.string.provider_empty_order
    Stage.CPU -> R.string.provider_empty_cpu
    else -> R.string.provider_empty_send
}

/** The inside of a device from above: a packet goes from the top to the bottom, and every step has its card even when nothing stands there. */
@Composable
internal fun DevicePage(live: Live, d: Device, walk: Walk?, hint: Stage?, act: PanelActions, bottom: Dp, modifier: Modifier = Modifier) {
    val w = live.world
    val stop = walk?.find(live)?.let { f -> stops(live, d.id, f).let { it.getOrNull(walk.at.coerceIn(0, maxOf(0, it.lastIndex))) } }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).testTag("provider_pipeline")) {
        Stage.entries.forEach { s ->
            val isHere = stop?.stage == s
            val view = remember(s) { BringIntoViewRequester() }
            LaunchedEffect(isHere, walk?.at) { if (isHere) view.bringIntoView() }
            if (s == Stage.CPU) Box(Modifier.height(14.dp)) else if (s != Stage.INTAKE) Way(isHere)
            Box(Modifier.bringIntoViewRequester(view)) { StageCard(live, d, s, if (isHere) stop else null, isHint = hint == s, act) }
        }
        Box(Modifier.height(bottom + 16.dp))
    }
}

/** The way from one step to the next, with the packet on it. */
@Composable
private fun ColumnScope.Way(isHere: Boolean) = Box(Modifier.align(Alignment.CenterHorizontally).height(14.dp).width(14.dp), contentAlignment = Alignment.Center) {
    Box(Modifier.width(3.dp).height(14.dp).background(MaterialTheme.colorScheme.primary))
    if (isHere) Box(Modifier.size(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface))
}

@Composable
private fun StageCard(live: Live, d: Device, s: Stage, stop: Stop?, isHint: Boolean, act: PanelActions) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val inside = w.inside(d.id)
    val own = inside.filter { it.type in s.types }.sortedBy { s.types.indexOf(it.type) }
    val shown = own.filter { it.type != BlockType.MMU }
    val isEmpty = own.isEmpty() && s != Stage.SEND
    val isLost = stop?.step?.reason != null
    val isMemory = s == Stage.MEMORY
    val mmu = own.firstOrNull { it.type == BlockType.MMU }
    val offers = Pipeline.offers(w, d.id, s).filter { act.only == null || it in act.only }
    val edge = when { isLost -> c.error; stop != null || isMemory -> c.primary; isHint -> c.tertiary; else -> c.outline }
    Surface(shape = RoundedCornerShape(14.dp), color = when { isMemory -> c.primaryContainer.copy(alpha = 0.55f); isEmpty -> Color.Transparent; else -> c.surfaceContainerLow },
        border = if (isEmpty) null else BorderStroke(if (stop != null || isMemory || isHint) 2.dp else 1.dp, edge),
        modifier = Modifier.fillMaxWidth().testTag("provider_stage_${s.name}").then(if (!isEmpty) Modifier else Modifier.drawBehind {
            drawRoundRect(edge, style = Stroke(if (stop != null || isHint) 5f else 2.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))), cornerRadius = CornerRadius(14.dp.toPx()))
        })) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).then(if (isMemory && mmu != null) Modifier.clickable { act.panel(Panel.OfBlock(mmu.id)) } else Modifier), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(stageTitle(s)), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = if (isEmpty) c.onSurfaceVariant else c.onSurface)
                val (right, color) = figure(live, d, s, own)
                Text(right, style = MaterialTheme.typography.labelLarge, color = color, modifier = Modifier.padding(end = if (offers.isEmpty()) 10.dp else 0.dp))
                if (offers.isNotEmpty()) IconButton(onClick = { act.panel(Panel.Offers(d.id, s)) }, modifier = Modifier.testTag("provider_add_${s.name}")) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.provider_offers_for) + ": " + stringResource(stageTitle(s)), tint = c.primary)
                }
            }
            if (isEmpty || s == Stage.SEND && shown.isEmpty()) Text(stringResource(stageEmpty(s)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, modifier = Modifier.padding(end = 10.dp, bottom = 4.dp))
            if (isMemory && mmu != null) Queues(live, d, mmu, act)
            shown.forEach { b -> BlockRow(live, b, isHere = stop?.step?.block == b.id, act) }
        }
    }
}

/** The figure on the right of a step: the one a player looks for there. */
@Composable
private fun figure(live: Live, d: Device, s: Stage, own: List<Block>): Pair<String, Color> {
    val w = live.world
    val c = MaterialTheme.colorScheme
    return when (s) {
        Stage.INTAKE -> own.filter { it.type.isBoard }.let { b -> if (b.isEmpty()) "" to c.onSurface else stringResource(R.string.provider_ports_used, b.sumOf { taken(w, it) }, b.sumOf { it.type.access }) to c.secondary }
        Stage.MEMORY -> own.firstOrNull { it.type == BlockType.MMU }?.let { m -> stringResource(R.string.provider_memory_kb, short(live.report.queues[m.id].orEmpty().values.sumOf { it.used }), m.type.memoryAt(m.level).roundToInt().toString()) to c.onSurface } ?: ("" to c.onSurface)
        Stage.SEND -> busiest(live, d.id)?.let { (ref, q) -> stringResource(R.string.provider_send_to, portName(w, ref), (q.use * 100).roundToInt().coerceAtMost(100)) to loadColor(q.use, c) } ?: ("" to c.onSurface)
        Stage.CPU -> own.firstOrNull { it.type == BlockType.CPU }?.let { "${(live.report.use(it) * 100).roundToInt()}%" to loadColor(live.report.use(it), c) } ?: ("" to c.onSurface)
        else -> "" to c.onSurface
    }
}

internal fun taken(w: World, b: Block) = w.wires.filter { it.a.block == b.id || it.b.block == b.id }.sumOf { it.ports.size }

private fun busiest(live: Live, device: Int): Pair<String, Report.PortQueue>? = live.world.inside(device).firstOrNull { it.type == BlockType.MMU }?.let { m -> live.report.queues[m.id].orEmpty().filterKeys { it != Report.SHAPE }.maxByOrNull { it.value.use }?.toPair() }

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

/** A block in its step: what it is called, what it is doing now and how hard it is. */
@Composable
private fun BlockRow(live: Live, b: Block, isHere: Boolean, act: PanelActions) {
    val c = MaterialTheme.colorScheme
    val use = live.report.use(b)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (isHere) c.primary.copy(alpha = 0.16f) else Color.Transparent).clickable(role = Role.Button) { act.panel(Panel.OfBlock(b.id)) }.heightIn(min = 48.dp).padding(end = 10.dp).testTag("provider_block_${b.type.name}"), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(blockTitle(b.type)) + (if (b.type.isBoard) boardNumber(w = live.world, b = b)?.let { " $it" }.orEmpty() else "") + if (b.level > 1) ", " + stringResource(R.string.provider_level, b.level) else "", style = MaterialTheme.typography.bodyMedium)
            if (b.type.isBoard) Ports(live, b) else Text(summary(live, b), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        if (b.id in live.faults) Text("!", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleMedium, color = c.error)
        if (b.speed > 0 && b.type != BlockType.CPU) Text("${(use * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = loadColor(use, c))
    }
}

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

/** The queues of the ports: how much of its limit every one has taken. */
@Composable
private fun Queues(live: Live, d: Device, mmu: Block, act: PanelActions) {
    val c = MaterialTheme.colorScheme
    val all = live.report.queues[mmu.id].orEmpty().entries.sortedWith(compareByDescending<Map.Entry<String, Report.PortQueue>> { (it.value.missing * 100).roundToInt() }.thenByDescending { it.value.use })
    var isAll by remember(d.id) { mutableStateOf(false) }
    if (all.isEmpty()) return Text(stringResource(R.string.provider_no_traffic), Modifier.padding(bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
    val isSorted = all.any { it.value.isSorted }
    (if (isAll) all else all.take(MOST)).forEach { (ref, q) ->
        val label = queueLabel(live, ref, q)
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { act.open(View.Queue(d.id, ref)) }.heightIn(min = 48.dp).padding(end = 10.dp).semantics(mergeDescendants = true) { contentDescription = label }.testTag("provider_queue_$ref"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(portName(live.world, ref), Modifier.width(104.dp), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (q.isSorted) Mark.entries.forEachIndexed { i, m -> QueueBar(q.queues[i], markColor(m), 7.dp) } else QueueBar(q.queues[Mark.NORMAL.ordinal], c.primary, 14.dp)
            }
            Text(queueFigure(q), Modifier.width(52.dp), style = MaterialTheme.typography.labelLarge, color = if (q.missing > 0.005) c.error else c.secondary)
        }
    }
    if (all.size > MOST) TextButton(onClick = { isAll = !isAll }) { Text(if (isAll) stringResource(R.string.provider_fewer_ports) else stringResource(R.string.provider_more_ports, all.size - MOST)) }
    if (isSorted) Row(Modifier.padding(top = 2.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Mark.entries.forEach { m -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(markColor(m)))
            Text(stringResource(markName(m)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        } }
    } else Text(stringResource(R.string.provider_memory_one), Modifier.padding(end = 10.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
}

private const val MOST = 4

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

/** What fits into a step of the device. Blocks that cannot be built yet say what they wait for. */
@Composable
internal fun OffersPanel(live: Live, device: Int, s: Stage, act: PanelActions) {
    val w = live.world
    val d = w.device(device) ?: return
    val isSite = w.isSite(d.place)
    val room = Provider.room(w, d).coerceAtLeast(0)
    Head(stringResource(stageTitle(s)), stringResource(R.string.provider_offers_for) + ". " + stringResource(R.string.provider_free_slots, room, d.size.slots), act.close)
    if (room == 0 && act.only == null) GrowButton(live, d, act)
    val types = Pipeline.offers(w, device, s).filter { act.only == null || it in act.only }
    if (types.isEmpty()) Body(stringResource(R.string.provider_offers_none))
    types.sortedBy { if (isSite || w.has(it.research)) 0 else 1 }.forEach { t -> Offer(live, device, t, act) }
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
