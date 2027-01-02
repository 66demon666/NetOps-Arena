package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Mark
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Report
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import com.warfarellen.netops.arena.provider.Sample

internal val ALPHAS = listOf(0.125 to "1/8", 0.25 to "1/4", 0.5 to "1/2", 1.0 to "1", 2.0 to "2", 4.0 to "4")
internal fun alphaName(v: Double): String = ALPHAS.firstOrNull { it.first == v }?.second ?: v.toString().trimEnd('0').trimEnd('.')

/** One queue: how full it was for the last minute, why it loses and what can be done about it. */
@Composable
internal fun QueuePage(live: Live, device: Int, ref: String, act: PanelActions, bottom: Dp, modifier: Modifier = Modifier) {
    val w = live.world
    val c = MaterialTheme.colorScheme
    val mmu = w.inside(device).firstOrNull { it.type == BlockType.MMU } ?: return
    val port = live.report.queues[mmu.id]?.get(ref)
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).testTag("provider_queue_page"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (port == null) { Card { Body(stringResource(R.string.provider_no_traffic)) }; return@Column }
        // The queue that loses is the one to look at.
        var picked by remember(ref) { mutableStateOf<Mark?>(null) }
        val worst = Mark.entries.maxBy { m -> port.queues[m.ordinal].let { it.wanted * it.missing * 1000 + it.rate } }
        val mark = if (port.isSorted) picked ?: worst else Mark.NORMAL
        val q = port.queues[mark.ordinal]
        if (port.isSorted) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Mark.entries.forEach { m -> FilterChip(selected = m == mark, onClick = { picked = m }, label = { Text(stringResource(markName(m))) }, modifier = Modifier.testTag("provider_queue_mark_${m.name}")) }
        }
        val isBad = q.missing > 0.005
        Card(isMain = true) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (port.isSorted) stringResource(R.string.provider_queue_of, stringResource(markName(mark))) else stringResource(R.string.provider_queue_title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(if (isBad) stringResource(R.string.provider_queue_loses, percent(q.missing)) else stringResource(R.string.provider_queue_ok), style = MaterialTheme.typography.labelLarge, color = if (isBad) c.error else c.secondary)
            }
            Minute(live.past["${mmu.id}/$ref"].orEmpty(), mark.ordinal, if (port.isSorted) markColor(mark) else c.primary, portName(w, ref))
            Text(stringResource(R.string.provider_queue_chart, short(q.limit)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        Card {
            Text(stringResource(if (isBad) R.string.provider_queue_why else R.string.provider_queue_how), style = MaterialTheme.typography.titleSmall)
            Body(when {
                isBad && q.isShort && q.service < port.speed * 0.9 -> stringResource(R.string.provider_queue_why_last, speed(q.service), speed(q.wanted))
                isBad && q.isShort -> stringResource(R.string.provider_queue_why_short, speed(maxOf(q.wanted, q.rate)), speed(q.rate * (1 - q.loss)), short(q.limit))
                isBad -> stringResource(R.string.provider_queue_why_burst, speed(q.rate), speed(q.service), short(q.limit))
                else -> stringResource(R.string.provider_queue_fine, speed(q.rate), speed(port.speed), short(q.delay))
            })
        }
        Card {
            Row {
                Text(stringResource(R.string.provider_queue_limit), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.provider_queue_alpha, alphaName(mmu.setup.alpha)), style = MaterialTheme.typography.labelLarge)
            }
            Body(stringResource(R.string.provider_queue_alpha_about))
            Alphas(mmu, act)
        }
        val fixes = queueFixes(live, device, ref, act)
        if (fixes.isNotEmpty() && (isBad || q.delay > 10)) {
            Text(stringResource(R.string.provider_queue_do), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
            fixes.forEach { FixCard(live, it, act) }
        }
        Box(Modifier.height(bottom + 16.dp))
    }
}

@Composable
internal fun Alphas(mmu: Block, act: PanelActions) = Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    (ALPHAS + if (ALPHAS.none { it.first == mmu.setup.alpha }) listOf(mmu.setup.alpha to alphaName(mmu.setup.alpha)) else emptyList()).sortedBy { it.first }.forEach { (v, name) ->
        FilterChip(selected = mmu.setup.alpha == v, onClick = { act.edit { Provider.set(it, mmu.id, mmu.setup.copy(alpha = v)) } }, label = { Text(name) }, modifier = Modifier.testTag("provider_alpha_$name"))
    }
}

@Composable
internal fun Card(isMain: Boolean = false, tag: String = "", onClick: (() -> Unit)? = null, isEnabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val c = MaterialTheme.colorScheme
    val color = if (isMain) c.primaryContainer.copy(alpha = 0.55f) else c.surfaceContainerLow
    val border = BorderStroke(if (isMain) 2.dp else 1.dp, if (isMain) c.primary else c.outline)
    val body: @Composable () -> Unit = { Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content) }
    val m = Modifier.fillMaxWidth().testTag(tag)
    if (onClick == null) Surface(m, RoundedCornerShape(14.dp), color, border = border, content = body) else Surface(onClick, m.heightIn(min = 56.dp), isEnabled, RoundedCornerShape(14.dp), color, border = border, content = body)
}

/** Twelve columns of five seconds: the fullest moment of each. Red ones have lost packets. */
@Composable
private fun Minute(past: List<Sample>, mark: Int, color: Color, name: String) {
    val c = MaterialTheme.colorScheme
    val last = past.lastOrNull() ?: return
    val label = stringResource(R.string.provider_queue_chart_label, name, short(last.used[mark]), short(last.limit), if (last.loss[mark] > 0.005) stringResource(R.string.provider_queue_loses, percent(last.loss[mark])) else stringResource(R.string.provider_queue_ok))
    // The newest five seconds are always on the right.
    val columns = past.asReversed().chunked(5).take(12).asReversed()
    Canvas(Modifier.fillMaxWidth().height(132.dp).semantics { contentDescription = label }.testTag("provider_queue_chart")) {
        val step = size.width / 12
        val top = 8.dp.toPx()
        val high = size.height - top
        columns.forEachIndexed { i, l ->
            val s = l.maxBy { it.used[mark] / it.limit.coerceAtLeast(1.0) }
            val h = (high * (s.used[mark] / s.limit.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)).toFloat().coerceAtLeast(3f)
            drawRoundRect(if (l.any { it.loss[mark] > 0.005 }) c.error else color, Offset((12 - columns.size + i) * step + 2, size.height - h), Size(step - 5, h), CornerRadius(5f))
        }
        drawLine(c.error, Offset(0f, top), Offset(size.width, top), 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
    }
}

// -------------------------------------------------------------------- ways out

/** One way out of a trouble: what it costs, what it gives and what it does not. [price] is null when it only leads to another screen. */
internal class Fix(val tag: String, val title: String, val about: String, val price: Double?, /** Must be studied first. */ val needs: com.warfarellen.netops.arena.engine.provider.Research? = null, val onDo: () -> Unit)

@Composable
internal fun FixCard(live: Live, f: Fix, act: PanelActions) {
    val c = MaterialTheme.colorScheme
    val isPoor = (f.price ?: 0.0) > live.world.money
    Card(tag = "provider_fix_${f.tag}", onClick = { if (f.needs != null) act.panel(Panel.ResearchTree) else f.onDo() }) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(f.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            if (f.price != null && f.needs == null) Text(if (f.price == 0.0) stringResource(R.string.provider_free) else credits(f.price), style = MaterialTheme.typography.labelLarge, color = if (isPoor) c.error else if (f.price == 0.0) c.secondary else c.onSurface)
        }
        Body(f.about)
        if (f.needs != null) Text(stringResource(R.string.provider_needs_research, stringResource(researchTitle(f.needs))), style = MaterialTheme.typography.bodySmall, color = c.primary)
    }
}

/** A way out that puts a block into the device. Null when it is there already or the open task does not allow it. */
private fun put(live: Live, device: Int, type: BlockType, title: String, about: String, act: PanelActions): Fix? {
    val w = live.world
    val d = w.device(device) ?: return null
    if (w.inside(device).any { it.type == type } || act.only != null && type !in act.only) return null
    val needs = type.research?.takeIf { !w.has(it) && !w.isSite(d.place) }
    return Fix(type.name, title, about, Provider.priceOf(w, type, device), needs) { act.edit { Provider.build(it, type, device) } }
}

/** What helps the queue of a port: speed when it is always short of it, memory when only bursts do not fit. */
internal fun queueFixes(live: Live, device: Int, ref: String, act: PanelActions): List<Fix> {
    val w = live.world
    val mmu = w.inside(device).firstOrNull { it.type == BlockType.MMU } ?: return emptyList()
    val q = live.report.queues[mmu.id]?.get(ref) ?: return emptyList()
    val isShort = q.isShort
    return buildList {
        if (isShort && ref != Report.SHAPE) addAll(speedFixes(live, device, ref, act))
        if (!isShort && mmu.setup.alpha < 4) ALPHAS.first { it.first > mmu.setup.alpha }.let { (v, _) ->
            val next = if (v < 0.5) 1.0 to "1" else v to alphaName(v)
            add(Fix("ALPHA", AppText.get(R.string.provider_fix_do_alpha, next.second), AppText.get(R.string.provider_fix_do_alpha_about), 0.0) { act.edit { Provider.set(it, mmu.id, mmu.setup.copy(alpha = next.first)) } })
        }
        val hasVoice = live.report.flows.any { f -> f.flow.traffic == Traffic.VOICE && f.trace?.path()?.any { it.block == mmu.id } == true }
        if (hasVoice) put(live, device, BlockType.SCHEDULER, AppText.get(R.string.provider_fix_do_order), AppText.get(R.string.provider_fix_do_order_about), act)?.let(::add)
        put(live, device, BlockType.WRED, AppText.get(R.string.provider_fix_do_wred), AppText.get(R.string.provider_fix_do_wred_about), act)?.let(::add)
        if (isShort && w.inside(device).none { it.type == BlockType.MAC || it.type == BlockType.ROUTES }) put(live, device, BlockType.MAC, AppText.get(R.string.provider_fix_do_mac), AppText.get(R.string.provider_fix_do_mac_about), act)?.let { add(0, it) }
        // A queue that is always full fills any memory.
        if (!isShort) add(Fix("MEMORY", AppText.get(R.string.provider_fix_do_memory, short(mmu.type.memoryAt(mmu.level + 1))), AppText.get(R.string.provider_fix_do_memory_about), Provider.upgradePrice(w, mmu)) { act.edit { Provider.upgrade(it, mmu.id) } })
    }
}

/** A wider way behind a port. */
private fun speedFixes(live: Live, device: Int, ref: String, act: PanelActions): List<Fix> = buildList {
    val w = live.world
    val b = w.block(ref.substringBefore(':').toInt()) ?: return@buildList
    val jack = ref.substringAfter(':')
    val x = (if (jack[0] == 'a') w.wireIn(b.id, jack.drop(1).toInt()) else null) ?: w.wireAt(b.id, jack) ?: return@buildList
    val end = if (x.a.block == b.id) x.b else x.a
    val far = w.block(end.block) ?: return@buildList
    val own = if (jack[0] == 'a') b.type.accessSpeed else b.type.fastSpeed
    val theirs = when { far.type == BlockType.UPLINK -> far.speed; far.type.isBoard -> if (end.socket[0] == 'a') far.type.accessSpeed else far.type.fastSpeed; else -> own }
    if (far.type == BlockType.UPLINK && !w.isSite(far.place) && far.speed <= own) {
        val price = Provider.upgradePrice(w, far)
        add(Fix("SPEED", AppText.get(R.string.provider_fix_do_speed, speed(far.speedAt(far.level + 1))), AppText.get(R.string.provider_fix_do_speed_about), price) { act.edit { Provider.upgrade(it, far.id) } })
    }
    val free = (1..b.type.fast).map { "u$it" }.firstOrNull { w.wireAt(b.id, it) == null }
    if (jack[0] == 'a' && far.type != BlockType.SUBSCRIBERS && free != null && theirs > own) add(Fix("FAST", AppText.get(R.string.provider_fix_do_fast), AppText.get(R.string.provider_fix_do_fast_about, speed(minOf(b.type.fastSpeed, theirs)), speed(own)), 0.0) {
        act.edit { now -> Provider.cut(now, x.id).let { t -> if (t.problem != null) t else Provider.join(t.world, End(b.id, free), end) } }
        // The queue of the old port is gone together with its cable.
        act.open(View.Inside(device))
    })
    if (far.type.isBoard) put(live, device, BlockType.LACP, AppText.get(R.string.provider_fix_do_lacp), AppText.get(R.string.provider_fix_do_lacp_about), act)?.let(::add)
}

/** Ways out of any loss, the cheapest sense first. [block] is where packets die and [port] the queue there. */
internal fun fixesFor(live: Live, reason: Reason, block: Int, port: String?, act: PanelActions): List<Fix> {
    val w: World = live.world
    val b = w.block(block) ?: return emptyList()
    val device = b.device
    if (device != null && b.type == BlockType.MMU && port != null) return queueFixes(live, device, port, act)
    return buildList {
        if (device != null) com.warfarellen.netops.arena.engine.provider.Stand.cure(reason).filter { !it.isRetired && it !in com.warfarellen.netops.arena.engine.provider.Pipeline.builtIn && (it.isBoard || w.inside(device).none { o -> o.type == it }) }.forEach { t ->
            put(live, device, t, AppText.get(R.string.provider_fix_do_build, AppText.get(blockTitle(t))), AppText.get(blockAbout(t)).substringBefore(". ").removeSuffix(".") + ".", act)?.let(::add)
        }
        if ((reason == Reason.OVERLOAD || reason == Reason.LINE_BUSY || reason == Reason.TABLE_FULL || reason == Reason.NO_ARP) && b.type.isUpgradable && !b.isNative) add(Fix("LEVEL", AppText.get(R.string.provider_fix_do_level, AppText.get(blockTitle(b.type))), AppText.get(R.string.provider_fix_do_level_about), Provider.upgradePrice(w, b)) { act.edit { Provider.upgrade(it, b.id) } })
    }.take(4)
}
