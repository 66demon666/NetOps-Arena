package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Blueprint
import com.warfarellen.netops.arena.engine.provider.Branch
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.City
import com.warfarellen.netops.arena.engine.provider.Demand
import com.warfarellen.netops.arena.engine.provider.Device
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.FlowResult
import com.warfarellen.netops.arena.engine.provider.Kind
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Money
import com.warfarellen.netops.arena.engine.provider.Net
import com.warfarellen.netops.arena.engine.provider.Order
import com.warfarellen.netops.arena.engine.provider.Orders
import com.warfarellen.netops.arena.engine.provider.Packet
import com.warfarellen.netops.arena.engine.provider.Place
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.Rule
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Setup
import com.warfarellen.netops.arena.engine.provider.Step as PacketStep
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.Wire
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.Live
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import kotlin.math.roundToInt

/** What the panels can do. */
internal class PanelActions(
    val edit: ((World) -> Turn) -> Unit,
    val build: (BlockType) -> Unit,
    val addCase: (Chassis) -> Unit,
    /** Builds a device of the catalogue on the open scheme, by its number. */
    val stamp: (Int) -> Unit,
    /** Opens another scheme. */
    val open: (View) -> Unit,
    val panel: (Panel?) -> Unit,
    /** Goes to the scheme of a block and opens its panel. */
    val showBlock: (Int) -> Unit,
    /** Goes to the scheme of a block and keeps the open panel. */
    val look: (Int) -> Unit,
    val showPlace: (Int) -> Unit,
    /** Asks how to join two points. */
    val channel: (Int, Int) -> Unit,
    val save: (Set<Int>, String) -> Unit,
    val trace: (FlowResult) -> Unit,
    val close: () -> Unit
)

@Composable
internal fun Head(title: String, caption: String? = null, onClose: () -> Unit, actions: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (caption != null) Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    actions()
    IconButton(onClick = onClose, modifier = Modifier.testTag("provider_panel_close")) { Icon(Icons.Rounded.Close, stringResource(R.string.provider_close)) }
}

@Composable
internal fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))

@Composable
internal fun Body(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) = Text(text, style = MaterialTheme.typography.bodyMedium, color = color)

@Composable
internal fun Pair2(left: String, right: String, color: Color = MaterialTheme.colorScheme.onSurface) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(left, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(right, style = MaterialTheme.typography.bodyMedium, color = color)
}

// -------------------------------------------------------------------- build

@Composable
internal fun BuildPanel(live: Live, d: Device, hint: BlockType?, act: PanelActions) {
    val w = live.world
    val isSite = w.isSite(d.place)
    val inside = w.inside(d.id).size
    Head(stringResource(R.string.provider_build), deviceName(w, d) + ": " + stringResource(R.string.provider_slots, inside, inside + Provider.room(w, d).coerceAtLeast(0)), act.close)
    if (Provider.room(w, d) <= 2) GrowButton(live, d, act)
    val types = BlockType.entries.filter { !it.isOnPanel }
    val (ready, closed) = types.partition { w.has(it.research) || isSite }
    (ready + closed).forEach { t ->
        val isOpen = t in ready
        val price = if (isSite) 0.0 else t.priceAt(0)
        Surface(
            onClick = { if (isOpen) act.build(t) else act.panel(Panel.ResearchTree) }, shape = RoundedCornerShape(12.dp),
            color = if (t == hint) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_build_${t.name}")
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(blockTitle(t)), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (isOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                    Text(
                        if (!isOpen) stringResource(R.string.provider_needs_research, stringResource(researchTitle(t.research!!))) else if (price == 0.0) stringResource(R.string.provider_free) else credits(price),
                        style = MaterialTheme.typography.labelLarge, color = if (isOpen && w.money < price) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // The first sentence says what the block is for, the rest is on its own panel.
                Text(stringResource(blockAbout(t)).substringBefore(". ").removeSuffix("."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Catalogue(live, act) { if (isSite) 0.0 else it.price }
}

/** Devices the player has built and saved. */
@Composable
internal fun Catalogue(live: Live, act: PanelActions, price: (Blueprint) -> Double) {
    val w = live.world
    Label(stringResource(R.string.provider_schemes))
    if (w.blueprints.isEmpty()) Body(stringResource(R.string.provider_schemes_empty))
    w.blueprints.forEachIndexed { i, b ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(b.name, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.provider_scheme_info, b.blocks.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = { act.stamp(i) }, enabled = w.money >= price(b), modifier = Modifier.testTag("provider_stamp_$i")) { Text(price(b).let { if (it == 0.0) stringResource(R.string.provider_free) else credits(it) }) }
            IconButton(onClick = { act.edit { Provider.forget(it, b.name) } }) { Icon(Icons.Rounded.Close, stringResource(R.string.provider_delete)) }
        }
    }
}

/** Moves the device into the next case. */
@Composable
internal fun GrowButton(live: Live, d: Device, act: PanelActions) {
    val next = Chassis.entries.getOrNull(d.size.ordinal + 1) ?: return
    val price = Provider.growPrice(live.world, d)
    OutlinedButton(onClick = { act.edit { Provider.growDevice(it, d.id) } }, enabled = live.world.money >= price, modifier = Modifier.fillMaxWidth().testTag("provider_grow")) {
        Text(stringResource(R.string.provider_grow, next.slots, next.units) + if (price > 0) ": " + credits(price) else "")
    }
}

// -------------------------------------------------------------------- block

@Composable
internal fun BlockPanel(live: Live, b: Block, act: PanelActions) {
    val w = live.world
    val isSite = w.place(b.place)?.kind == PlaceKind.CLIENT
    val isFixed = b.isNative || isSite && b.type == BlockType.UPLINK
    Head(blockName(w, b), if (b.speed > 0) stringResource(R.string.provider_level, b.level) + ", " + speed(b.speed) else null, act.close)
    if (b.speed > 0) {
        val use = live.report.use(b)
        Pair2(stringResource(R.string.provider_load), stringResource(R.string.provider_load_value, short(live.report.load[b.id] ?: 0.0), speed(b.capacity)), loadColor(use, MaterialTheme.colorScheme))
        LinearProgressIndicator(progress = { use.coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth(), color = loadColor(use, MaterialTheme.colorScheme))
    }
    if (b.type == BlockType.SUBSCRIBERS) People(live, b, act)
    if (b.type == BlockType.UPLINK) Contract(live, b, act)
    if (b.type == BlockType.TRUNK) w.wireAt(b.id, "far")?.let { x ->
        Body(stringResource(R.string.provider_traffic_both, speed(live.report.wires[x.id]?.get(0) ?: 0.0), speed(live.report.wires[x.id]?.get(1) ?: 0.0)))
        OutlinedButton(onClick = { act.panel(Panel.OfWire(x.id)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.provider_channel_open)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (b.speed > 0 && !isFixed) {
            val price = Provider.upgradePrice(w, b)
            Button(onClick = { act.edit { Provider.upgrade(it, b.id) } }, enabled = w.money >= price, modifier = Modifier.fillMaxWidth().testTag("provider_upgrade")) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.provider_upgrade) + if (price > 0) ": " + credits(price) else "")
                    Text(stringResource(R.string.provider_upgrade_to, speed(b.speedAt(b.level + 1))), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!isFixed) OutlinedButton(onClick = { act.close(); act.edit { Provider.remove(it, setOf(b.id)) } }, modifier = Modifier.fillMaxWidth().testTag("provider_delete")) {
            val back = Provider.refund(w, b)
            Text(stringResource(if (b.peer != null) R.string.provider_end_contract else if (b.type == BlockType.TRUNK) R.string.provider_end_channel else R.string.provider_delete) + if (back > 0) ", " + stringResource(R.string.provider_back_money, credits(back)) else "")
        }
    }
    Settings(live, b, act)
    Losses(live, b)
    Label(stringResource(R.string.provider_about))
    Body(stringResource(blockAbout(b.type)))
    val packets = live.report.samples[b.id].orEmpty()
    if (b.type != BlockType.SUBSCRIBERS) {
        Label(stringResource(R.string.provider_last_packets))
        if (packets.isEmpty()) Body(stringResource(R.string.provider_no_packets))
        packets.takeLast(5).forEach { p ->
            Text(
                stringResource(R.string.provider_packet_line, p.srcIp, p.dstIp, p.port, p.ttl) + (p.vlan?.let { ", " + stringResource(R.string.provider_vlan_n, it) } ?: "") + "\n" + stringResource(R.string.provider_mac_line, p.srcMac, p.dstMac),
                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Why packets end in this block and what to do about it. */
@Composable
private fun Losses(live: Live, b: Block) {
    val lost = live.report.notes[b.id].orEmpty().filter { it.key.startsWith("reason:") && it.value > 0.05 }.entries.sortedByDescending { it.value }.take(3)
    lost.forEach { (key, rate) ->
        val reason = Reason.valueOf(key.substringAfter(':'))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)) {
            Text("${stringResource(reasonTitle(reason))}: ${speed(rate)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
            if (b.type != BlockType.DROP) Text(stringResource(reasonFix(reason)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
private fun People(live: Live, b: Block, act: PanelActions) {
    val w = live.world
    val s = live.services[b.id] ?: return
    val g = w.group(b.id) ?: return
    Pair2(stringResource(R.string.provider_mood, (g.mood * 100).roundToInt()), stringResource(R.string.provider_pays, perSecond(s.income)))
    w.place(b.place)?.takeIf { it.kind != PlaceKind.CLIENT }?.let { Pair2(stringResource(R.string.provider_market, Provider.marketOf(it, b.segment).roundToInt()), g.count.roundToInt().toString()) }
    val bad = MaterialTheme.colorScheme.error
    if (s.isLeaking) Body(stringResource(R.string.provider_warn_leak), bad)
    if (s.isInfected && b.segment == Segment.OFFICE) Body(stringResource(R.string.provider_warn_virus), bad)
    if (s.isExposed) Body(stringResource(R.string.provider_warn_open), bad)
    Label(stringResource(R.string.provider_services))
    live.report.of(b.id).filter { it.flow.traffic != Traffic.NOISE && !it.flow.isDevice }.forEach { f ->
        val pays = Demand.pay(b.segment ?: Segment.FLATS, f.flow) > 0
        val color = if (!pays) MaterialTheme.colorScheme.onSurfaceVariant else if (f.share > 0.95) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { act.trace(f) }.heightIn(min = 48.dp).padding(vertical = 4.dp).testTag("provider_flow_${f.flow.traffic.name}_${f.flow.dest.name}"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(flowTitle(f.flow), style = MaterialTheme.typography.bodyMedium)
                f.losses.firstOrNull()?.takeIf { f.share < 0.97 }?.let { Text(stringResource(reasonTitle(it.reason)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(R.string.provider_arrives, (f.share * 100).roundToInt()), style = MaterialTheme.typography.bodyMedium, color = color)
                Text(stringResource(R.string.provider_trace), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Settings(live: Live, b: Block, act: PanelActions) {
    val w = live.world
    fun set(s: Setup) = act.edit { world -> Provider.set(world, b.id, s) }
    val s = b.setup
    // The jacks of this device that have a cable, with the name of what stands at the other end.
    val jacks = w.inside(b.device ?: 0).filter { it.type == BlockType.PORTS }.let { boards ->
        boards.flatMapIndexed { i, p -> BlockType.JACKS.filter { w.wireAt(p.id, it) != null }.map { j -> "${p.id}:$j" to (if (boards.size > 1) "${i + 1}." else "") + jackTitle(w, End(p.id, j)) } }
    }
    when (b.type) {
        BlockType.VLAN -> {
            Label(stringResource(R.string.provider_settings))
            jacks.forEach { (ref, name) ->
                Text(stringResource(R.string.provider_socket_jack, name), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (listOf<Int?>(null) + (1..6).map { it * 10 }).forEach { v ->
                        FilterChip(selected = s.vlans[ref] == v, onClick = { set(s.copy(vlans = if (v == null) s.vlans - ref else s.vlans + (ref to v))) }, label = { Text(v?.toString() ?: stringResource(R.string.provider_trunk)) }, modifier = Modifier.testTag("provider_vlan_${ref}_${v ?: 0}"))
                    }
                }
            }
        }
        BlockType.ACL -> {
            Label(stringResource(R.string.provider_settings))
            s.rules.forEachIndexed { i, r ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}.", Modifier.width(24.dp), style = MaterialTheme.typography.bodyMedium)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(ruleTitle(r.match)), style = MaterialTheme.typography.bodyMedium)
                        Text(speed(live.report.note(b.id, "rule:$i")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    FilterChip(selected = r.isPermit, onClick = { set(s.copy(rules = s.rules.mapIndexed { k, x -> if (k == i) x.copy(isPermit = !x.isPermit) else x })) }, label = { Text(stringResource(if (r.isPermit) R.string.provider_rule_permit else R.string.provider_rule_deny)) }, modifier = Modifier.testTag("provider_rule_$i"))
                    IconButton(onClick = { set(s.copy(rules = s.rules.toMutableList().apply { add(i - 1, removeAt(i)) })) }, enabled = i > 0) { Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.provider_rule_up)) }
                    IconButton(onClick = { set(s.copy(rules = s.rules.filterIndexed { k, _ -> k != i })) }) { Icon(Icons.Rounded.Close, stringResource(R.string.provider_rule_remove)) }
                }
            }
            if (s.rules.isNotEmpty()) Body(stringResource(R.string.provider_rule_rest))
            Text(stringResource(R.string.provider_rule_add), style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Rule.Match.entries.filter { m -> s.rules.none { it.match == m } }.forEach { m ->
                    // A new prohibition goes to the top, where it still works before "any traffic".
                    FilterChip(selected = false, onClick = { set(s.copy(rules = if (m == Rule.Match.ANY) s.rules + Rule(m, true) else listOf(Rule(m, m == Rule.Match.VOICE)) + s.rules)) }, label = { Text(stringResource(ruleTitle(m))) }, modifier = Modifier.testTag("provider_add_${m.name}"))
                }
            }
        }
        BlockType.ROUTES -> {
            Label(stringResource(R.string.provider_settings))
            if (Research.DYNAMIC in w.research) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(stringResource(R.string.provider_auto)); Text(stringResource(R.string.provider_auto_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Switch(checked = s.isAuto, onCheckedChange = { set(s.copy(isAuto = it)) }, modifier = Modifier.testTag("provider_auto"))
            }
            val net = Net(w)
            val isSite = w.place(b.place)?.kind == PlaceKind.CLIENT
            val near = w.blocks.filter { it.type == BlockType.SUBSCRIBERS && (it.place == b.place || !isSite && w.place(it.place)?.kind != PlaceKind.CLIENT) }.map { Net.groupKey(it.id) }
            val far = w.blocks.filter { it.type == BlockType.NAT && it.device != b.device && w.isSite(it.place) == isSite }.map { "n${it.id}" }
            (listOf(Net.INTERNET) + near + far).forEach { key ->
                Text(if (key == Net.INTERNET) networkName(live, net, key) else stringResource(R.string.provider_route_to, networkName(live, net, key)), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = key !in s.routes, onClick = { set(s.copy(routes = s.routes - key)) }, label = { Text(stringResource(R.string.provider_route_auto)) })
                    jacks.forEach { (ref, name) -> FilterChip(selected = s.routes[key] == ref, onClick = { set(s.copy(routes = s.routes + (key to ref))) }, label = { Text(name) }) }
                }
            }
        }
        BlockType.BGP -> Sessions(live, b, act)
        BlockType.LIMITER -> Amount(s.limit.toFloat(), 5f, 1000f, { stringResource(R.string.provider_limit_set, speed(it.toDouble())) }) { set(s.copy(limit = it.roundToInt())) }
        BlockType.QUEUE, BlockType.SCHEDULER -> Amount(
            (if (s.shape > 0) s.shape.toFloat() else b.speed.toFloat()).coerceAtMost(b.speed.toFloat()), 10f, b.speed.toFloat(),
            { if (it >= b.speed * 0.995) stringResource(R.string.provider_speed_full, speed(b.speed)) else stringResource(R.string.provider_speed_set, speed(it.toDouble())) }
        ) { set(s.copy(shape = if (it >= b.speed * 0.995) 0 else it.roundToInt())) }
        else -> Unit
    }
}

@Composable
internal fun Amount(value: Float, from: Float, to: Float, text: @Composable (Float) -> String, onSet: (Float) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value) }
    Label(stringResource(R.string.provider_settings))
    Text(text(now), style = MaterialTheme.typography.bodyMedium)
    Slider(value = now.coerceIn(from, to), onValueChange = { now = it }, onValueChangeFinished = { onSet(now) }, valueRange = from..to, modifier = Modifier.testTag("provider_amount"))
}

// -------------------------------------------------------------------- way of a packet

@Composable
internal fun TracePanel(live: Live, f: FlowResult, act: PanelActions) {
    val last = f.trace
    Head(stringResource(R.string.provider_trace) + ": " + flowTitle(f.flow), if (last?.reason != null) null else stringResource(R.string.provider_trace_ok) + ", " + stringResource(R.string.provider_delay, f.delay.roundToInt()), act.close)
    last?.reason?.let { r ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)) {
            Text(stringResource(R.string.provider_trace_lost, stringResource(reasonTitle(r))), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(stringResource(reasonFix(r)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
    val steps = last?.path().orEmpty().take(60)
    steps.forEachIndexed { i, s ->
        val b = live.world.block(s.block) ?: return@forEachIndexed
        // The list is cut where the packet goes into another device or point.
        val before = steps.getOrNull(i - 1)?.let { live.world.block(it.block) }
        if (before == null || View.of(before) != View.of(b)) Text(
            listOfNotNull(live.world.place(b.place)?.name, b.device?.let { live.world.device(it) }?.let { deviceName(live.world, it) }).joinToString(" › "),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp)
        )
        val exit = s.reason?.let { stringResource(reasonTitle(it)) } ?: s.socket?.let { socketTitle(b.type, it) } ?: stringResource(if (i == steps.lastIndex) R.string.provider_trace_received else R.string.provider_trace_answers)
        Column(Modifier.fillMaxWidth().clickable { act.look(b.id) }.padding(start = 12.dp, top = 4.dp, bottom = 4.dp).testTag("provider_step_$i")) {
            Text(stringResource(R.string.provider_trace_step, i + 1, blockName(live.world, b), exit),
                style = MaterialTheme.typography.bodyMedium, color = if (s.reason != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            val changes = changes(steps.getOrNull(i - 1), s)
            if (changes.isNotEmpty()) Text(changes.joinToString(", "), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** What the block has changed in the packet. */
@Composable
private fun changes(before: PacketStep?, now: PacketStep): List<String> {
    val p: Packet = now.packet
    val o = before?.packet
    if (o == null || o.isReply != p.isReply) return listOf("${p.srcIp} → ${p.dstIp}", stringResource(R.string.provider_change_mac, p.dstMac))
    return buildList {
        if (o.srcIp != p.srcIp) add(stringResource(R.string.provider_change_src_ip, p.srcIp))
        if (o.dstIp != p.dstIp) add(stringResource(R.string.provider_change_dst_ip, p.dstIp))
        if (o.dstMac != p.dstMac) add(stringResource(R.string.provider_change_mac, p.dstMac))
        if (o.ttl != p.ttl) add(stringResource(R.string.provider_change_ttl, p.ttl))
        if (o.vlan != p.vlan) add(p.vlan?.let { stringResource(R.string.provider_change_vlan, it) } ?: stringResource(R.string.provider_change_vlan_off))
        if (o.mark != p.mark) p.mark?.let { add(stringResource(R.string.provider_change_mark, stringResource(markTitle(it)))) }
        if (o.isEncrypted != p.isEncrypted) add(stringResource(if (p.isEncrypted) R.string.provider_change_encrypted else R.string.provider_change_decrypted))
    }
}

// -------------------------------------------------------------------- wires, places, devices

@Composable
internal fun WirePanel(live: Live, x: Wire, act: PanelActions) {
    val w = live.world
    val load = live.report.wires[x.id]
    Head(stringResource(when (x.link) { Link.LOCAL -> R.string.provider_wire_title; Link.LEASED -> R.string.provider_link_leased; Link.FIBRE -> R.string.provider_link_fibre }),
        if (x.link == Link.LOCAL) null else stringResource(R.string.provider_level, x.level) + ", " + speed(x.speed), act.close)
    if (x.brokenUntil > w.time) Body(stringResource(R.string.provider_link_broken), MaterialTheme.colorScheme.error)
    Body(listOf(x.a, x.b).joinToString(" → ") { e -> w.block(e.block)?.let { b -> if (x.link != Link.LOCAL) w.place(b.place)?.name else blockName(w, b) + ", " + socketTitle(b.type, e.socket) }.orEmpty() })
    Body(stringResource(R.string.provider_traffic_both, speed(load?.get(0) ?: 0.0), speed(load?.get(1) ?: 0.0)))
    if (x.link != Link.LOCAL) Body(stringResource(R.string.provider_rent, perSecond(Money.rentOf(w, x))))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (x.link != Link.LOCAL) {
            val price = Provider.upgradeWirePrice(w, x)
            Button(onClick = { act.edit { Provider.upgradeWire(it, x.id) } }, enabled = w.money >= price) { Text(stringResource(R.string.provider_upgrade) + ": " + credits(price)) }
        }
        OutlinedButton(onClick = { act.close(); act.edit { Provider.cut(it, x.id) } }, modifier = Modifier.testTag("provider_cut")) { Text(stringResource(if (x.link == Link.LOCAL) R.string.provider_cut_wire else R.string.provider_end_channel)) }
    }
}

@Composable
internal fun PlacePanel(live: Live, p: Place, act: PanelActions) {
    val w = live.world
    var isClosing by remember(p.id) { mutableStateOf(false) }
    var isNaming by remember(p.id) { mutableStateOf(false) }
    Head(p.name, stringResource(placeTitle(p.kind)) + ", " + stringResource(R.string.provider_rack, w.used(p.id), p.units), act.close)
    Button(onClick = { act.open(View.Point(p.id)) }, modifier = Modifier.fillMaxWidth().testTag("provider_dive")) { Text(stringResource(R.string.provider_dive)) }
    val people = w.blocks.filter { it.place == p.id && it.type == BlockType.SUBSCRIBERS }
    if (p.kind == PlaceKind.CLIENT) Body(stringResource(R.string.provider_place_about_client)) else {
        Pair2(stringResource(R.string.provider_money_income), perSecond(people.sumOf { live.services[it.id]?.income ?: 0.0 }))
        Pair2(stringResource(R.string.provider_money_places), perSecond(p.rent * w.city.rent))
        if (p.level < Place.MAX_LEVEL) {
            val next = p.copy(level = p.level + 1)
            OutlinedButton(onClick = { act.edit { Provider.upgradePlace(it, p.id) } }, enabled = w.money >= p.priceOfNext, modifier = Modifier.fillMaxWidth().testTag("provider_enlarge")) { Text(stringResource(R.string.provider_enlarge) + ": " + credits(p.priceOfNext)) }
            Body(stringResource(R.string.provider_enlarge_about, next.units, next.market, perSecond(next.rent * w.city.rent)))
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (p.kind != PlaceKind.CLIENT) {
            w.places.filter { it.id != p.id && it.kind != PlaceKind.CLIENT }.forEach { o -> OutlinedButton(onClick = { act.channel(p.id, o.id) }) { Text(stringResource(R.string.provider_channel_to, o.name)) } }
            OutlinedButton(onClick = { isNaming = true }) { Text(stringResource(R.string.provider_rename)) }
            OutlinedButton(onClick = { isClosing = true }) { Text(stringResource(R.string.provider_close_place)) }
        }
    }
    if (isNaming) NameDialog(stringResource(R.string.provider_rename), p.name, { isNaming = false }) { n -> act.edit { Provider.renamePlace(it, p.id, n) } }
    if (isClosing) {
        val back = w.blocks.filter { it.place == p.id && it.device == null }.sumOf { Provider.refund(w, it) } + w.devices.filter { it.place == p.id }.sumOf { Provider.refund(w, it) }
        Ask(stringResource(R.string.provider_close_place_ask, p.name, credits(back)), stringResource(R.string.provider_close_place), { isClosing = false }) { act.close(); act.edit { Provider.closePlace(it, p.id) } }
    }
}

@Composable
internal fun Ask(text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, text = { Text(text) },
    confirmButton = { Button(onClick = { onDismiss(); onYes() }, modifier = Modifier.testTag("provider_yes")) { Text(yes) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.provider_cancel)) } }
)

@Composable
internal fun NameDialog(title: String, start: String, onDismiss: () -> Unit, onName: (String) -> Unit) {
    var name by remember { mutableStateOf(start) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.provider_name)) }, modifier = Modifier.testTag("provider_name")) },
        confirmButton = { Button(onClick = { onDismiss(); onName(name) }, enabled = name.isNotBlank(), modifier = Modifier.testTag("provider_yes")) { Text(stringResource(R.string.provider_done)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.provider_cancel)) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DevicePanel(live: Live, id: Int, act: PanelActions) {
    val w = live.world
    val d = w.device(id) ?: return
    val inside = w.inside(id)
    val (kind, missing) = Kind.of(w, id)
    var isNaming by remember(id) { mutableStateOf(false) }
    Head(deviceName(w, d), stringResource(chassisTitle(d.size)) + ", " + stringResource(R.string.provider_slots, inside.size, d.size.slots), act.close)
    Button(onClick = { act.open(View.Inside(id)) }, modifier = Modifier.fillMaxWidth().testTag("provider_dive")) { Text(stringResource(R.string.provider_dive)) }
    Body(stringResource(kindAbout(kind)))
    if (missing.isNotEmpty()) Body(stringResource(R.string.provider_kind_missing, missing.joinToString { AppText.get(blockTitle(it)) }), MaterialTheme.colorScheme.error)
    inside.filter { it.speed > 0 }.sortedByDescending { live.report.use(it) }.take(4).forEach { b ->
        Row(Modifier.fillMaxWidth().clickable { act.showBlock(b.id) }.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(blockTitle(b.type)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("${(live.report.use(b) * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, color = loadColor(live.report.use(b), MaterialTheme.colorScheme))
        }
    }
    GrowButton(live, d, act)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (inside.isNotEmpty()) {
            val name = deviceName(w, d)
            OutlinedButton(onClick = { act.save(inside.map { it.id }.toSet(), name) }, modifier = Modifier.testTag("provider_to_catalogue")) { Text(stringResource(R.string.provider_save_scheme)) }
            OutlinedButton(onClick = { act.edit { Provider.copyDevice(it, id) } }) { Text(stringResource(R.string.provider_copy_blocks)) }
        }
        OutlinedButton(onClick = { isNaming = true }) { Text(stringResource(R.string.provider_rename)) }
        OutlinedButton(onClick = { act.close(); act.edit { Provider.removeDevice(it, id) } }, modifier = Modifier.testTag("provider_delete")) {
            val back = Provider.refund(w, d)
            Text(stringResource(R.string.provider_delete) + if (back > 0) ", " + stringResource(R.string.provider_back_money, credits(back)) else "")
        }
    }
    if (isNaming) NameDialog(stringResource(R.string.provider_rename), deviceName(w, d), { isNaming = false }) { n -> act.edit { Provider.renameDevice(it, id, n) } }
}

@Composable
internal fun PlacesPanel(live: Live, act: PanelActions) {
    val w = live.world
    Head(stringResource(R.string.provider_places), null, act.close)
    w.places.forEach { p ->
        val own = w.blocks.filter { it.place == p.id }
        val income = own.sumOf { live.services[it.id]?.income ?: 0.0 } - if (p.kind == PlaceKind.CLIENT) 0.0 else p.rent * w.city.rent
        Row(Modifier.fillMaxWidth().clickable { act.showPlace(p.id) }.heightIn(min = 48.dp).testTag("provider_go_${p.id}"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.bodyLarge)
                val fault = own.firstOrNull { it.id in live.faults }
                Text(if (fault != null) stringResource(R.string.provider_has_fault) else stringResource(placeTitle(p.kind)) + ", " + stringResource(R.string.provider_devices_n, w.devices.count { it.place == p.id }),
                    style = MaterialTheme.typography.bodySmall, color = if (fault != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(perSecond(income), style = MaterialTheme.typography.bodyMedium, color = if (income >= 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
        }
    }
    OutlinedButton(onClick = { act.open(View.City); act.panel(Panel.Build) }, modifier = Modifier.fillMaxWidth().testTag("provider_more_places")) { Text(stringResource(R.string.provider_open_new)) }
}

// -------------------------------------------------------------------- research, orders, money, city

@Composable
internal fun ResearchPanel(live: Live, act: PanelActions) {
    val w = live.world
    Head(stringResource(R.string.provider_research), stringResource(R.string.provider_points_n, short(w.points)), act.close)
    Branch.entries.forEach { branch ->
        Label(stringResource(branchTitle(branch)))
        Research.entries.filter { it.branch == branch }.forEach { r ->
            val isKnown = r in w.research
            val isOpen = r.before?.let { it in w.research } != false
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(researchTitle(r)), style = MaterialTheme.typography.bodyLarge, color = if (isKnown || isOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                    Text(if (isOpen) stringResource(researchAbout(r)) else stringResource(R.string.provider_needs_before, stringResource(researchTitle(r.before!!))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (isKnown) Text(stringResource(R.string.provider_studied), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                else if (isOpen) Button(onClick = { act.edit { Provider.study(it, r) } }, enabled = w.points >= r.cost, modifier = Modifier.testTag("provider_study_${r.name}")) { Text(stringResource(R.string.provider_points_n, r.cost.toString())) }
            }
        }
    }
}

/** What the screen knows about an order a model is writing. */
data class ProviderAiState(val isWriting: Boolean = false, val error: String? = null)

@Composable
internal fun OrdersPanel(live: Live, ai: ProviderAiState, hasAi: Boolean, act: PanelActions, onTake: (Order) -> Unit, onGo: (Int) -> Unit, onAsk: (String) -> Unit) {
    val w = live.world
    val isBusy = w.orders.any { it.place != null }
    Head(stringResource(R.string.provider_orders), null, act.close)
    if (w.orders.isEmpty()) Body(stringResource(R.string.provider_orders_empty))
    w.orders.sortedByDescending { it.place != null }.forEach { o ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp).testTag("provider_order_${o.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(orderTitle(o) + if (o.isAi) " · " + stringResource(R.string.provider_order_ai) else "", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.provider_order_reward, credits(o.money), stringResource(R.string.provider_points_n, short(o.points))), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
            Body(orderText(o))
            OrderGoals(live, o)
            if (o.site != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (o.place == null) Button(onClick = { onTake(o) }, enabled = !isBusy, modifier = Modifier.testTag("provider_take_${o.id}")) { Text(stringResource(R.string.provider_order_take)) }
                else Button(onClick = { onGo(o.place!!) }) { Text(stringResource(R.string.provider_order_go)) }
                TextButton(onClick = { act.edit { Provider.drop(it, o.id) } }) { Text(stringResource(R.string.provider_order_drop)) }
            }
            if (o.site != null && o.place == null && isBusy) Body(stringResource(R.string.provider_order_busy))
        }
    }
    if (!hasAi) return
    var wish by remember { mutableStateOf("") }
    Label(stringResource(R.string.provider_order_ask))
    Body(stringResource(R.string.provider_order_ask_about))
    OutlinedTextField(wish, { wish = it.take(200) }, Modifier.fillMaxWidth().testTag("provider_wish"), placeholder = { Text(stringResource(R.string.provider_order_ask_hint)) }, enabled = !ai.isWriting)
    Button(onClick = { onAsk(wish) }, enabled = !ai.isWriting, modifier = Modifier.fillMaxWidth().testTag("provider_ask_ai")) {
        BusyButtonIcon(ai.isWriting)
        Text(stringResource(if (ai.isWriting) R.string.provider_order_writing else R.string.provider_order_ask))
    }
    ai.error?.let { Body(it, MaterialTheme.colorScheme.error) }
}

/** Goals with a mark for each one that is reached now. */
@Composable
internal fun OrderGoals(live: Live, o: Order) {
    val site = o.site
    if (site == null) {
        val done = Orders.progress(live.world, live.report, o.goal ?: return, o.need)
        LinearProgressIndicator(progress = { done.toFloat() }, modifier = Modifier.fillMaxWidth())
        return
    }
    val state = o.place?.let { Orders.check(live.world, live.report, it, site) }
    site.goals.forEach { (goal, need) ->
        val isDone = state?.get(goal) == true
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (isDone) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline))
            Text(siteGoal(goal, need), style = MaterialTheme.typography.bodySmall, color = if (isDone) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun MoneyPanel(live: Live, act: PanelActions, onMove: (City) -> Unit) {
    val w = live.world
    val m = live.money
    Head(stringResource(R.string.provider_money_title), null, act.close)
    Pair2(stringResource(R.string.provider_money_income), "+" + credits(m.income), MaterialTheme.colorScheme.secondary)
    listOf(R.string.provider_money_places to m.places, R.string.provider_money_links to m.links, R.string.provider_money_exits to m.exits, R.string.provider_money_addresses to m.addresses).forEach { (t, v) -> if (v > 0) Pair2(stringResource(t), "−" + credits(v)) }
    if (m.help > 0) Pair2(stringResource(R.string.provider_money_help), "+" + credits(m.help))
    Pair2(stringResource(R.string.provider_money_total), credits(m.net), if (m.net >= 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error)
    Label(stringResource(R.string.provider_city_title))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Star, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
        Text(stringResource(R.string.provider_city_stars, w.stars, Provider.starsFor(w)), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodyMedium)
    }
    Body(stringResource(R.string.provider_city_about))
    val isOpen = w.earned >= Provider.NEW_CITY
    if (!isOpen) Body(stringResource(R.string.provider_city_need, credits(Provider.NEW_CITY), credits(w.earned)))
    var ask by remember { mutableStateOf<City?>(null) }
    if (isOpen) City.entries.forEach { city ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(stringResource(cityTitle(city))); Text(stringResource(cityAbout(city)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            OutlinedButton(onClick = { ask = city }) { Text(stringResource(R.string.provider_city_go)) }
        }
    }
    ask?.let { city -> Ask(stringResource(R.string.provider_city_ask, stringResource(cityTitle(city))), stringResource(R.string.provider_city_go), { ask = null }) { onMove(city) } }
}

/** How to join two points: the prices of both ways side by side. */
@Composable
internal fun LinkDialog(live: Live, a: Int, b: Int, onDismiss: () -> Unit, onPick: (Link) -> Unit) {
    val w = live.world
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(stringResource(R.string.provider_link_choose)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(Link.LEASED to R.string.provider_leased, Link.FIBRE to R.string.provider_fibre).forEach { (link, title) ->
                    val price = Money.linkPrice(w, a, b, link)
                    val isKnown = link != Link.FIBRE || Research.FIBRE in w.research
                    Surface(onClick = { onDismiss(); onPick(link) }, enabled = isKnown && w.money >= price, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().testTag("provider_link_${link.name}")) {
                        Column(Modifier.padding(12.dp)) {
                            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.provider_leased_about, credits(price), perSecond(Money.rentOf(w, a, b, link)), speed(Wire(0, End(0, ""), End(0, ""), link).speed)), style = MaterialTheme.typography.bodySmall)
                            if (!isKnown) Text(stringResource(R.string.provider_needs_research, stringResource(researchTitle(Research.FIBRE))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.provider_cancel)) } }
    )
}
