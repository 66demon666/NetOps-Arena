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
import com.warfarellen.netops.arena.engine.provider.Rack
import com.warfarellen.netops.arena.engine.provider.Reason
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.Rule
import com.warfarellen.netops.arena.engine.provider.Segment
import com.warfarellen.netops.arena.engine.provider.Setup
import com.warfarellen.netops.arena.engine.provider.Step as PacketStep
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.Stand
import com.warfarellen.netops.arena.engine.provider.Flowchart
import com.warfarellen.netops.arena.engine.provider.Cable
import com.warfarellen.netops.arena.engine.provider.Area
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
    /** Puts an empty case into the rack, into the unit when it is not 0. */
    val addCase: (Chassis, Int) -> Unit,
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
    val close: () -> Unit,
    /** Begins to lead a cable from a socket; the other end is chosen on the scheme. */
    val lead: (End) -> Unit,
    /** Joins two sockets that are known already. */
    val join: (End, End) -> Unit,
    /** Builds a block behind an outlet. */
    val after: (BlockType, End) -> Unit,
    /** Shows a port in the rack. */
    val showPort: (End) -> Unit,
    /** Shows on the drawing of the object who is on a line of a patch panel. */
    val showLine: (Int, Int) -> Unit,
    /** Opens a task of the stand. */
    val lesson: (Int) -> Unit,
    /** The open task allows only some blocks. Null in the own network. */
    val only: List<BlockType>? = null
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
    if (Provider.room(w, d) <= 2 && act.only == null) GrowButton(live, d, act)
    if (hint == null) Gaps(live, d.id, act)
    val types = BlockType.entries.filter { !it.isOnPanel && (act.only == null || it in act.only) }
    val (ready, closed) = types.partition { w.has(it.research) || isSite }
    (ready + closed).forEach { t -> Offer(live, t, isSite, t == hint, "provider_build_${t.name}", act) { act.build(t) } }
    if (act.only == null) Catalogue(live, act) { if (isSite) 0.0 else it.price }
}

/** One block to buy: what it costs and what it is for. */
@Composable
private fun Offer(live: Live, t: BlockType, isSite: Boolean, isMarked: Boolean, tag: String, act: PanelActions, onBuild: () -> Unit) {
    val w = live.world
    val isOpen = w.has(t.research) || isSite
    val price = if (isSite) 0.0 else t.priceAt(0)
        Surface(
            onClick = { if (isOpen) onBuild() else act.panel(Panel.ResearchTree) }, shape = RoundedCornerShape(12.dp),
            color = if (isMarked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag)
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

/** What goes behind an outlet: blocks that already stand there, then new ones, the usual first. */
@Composable
internal fun AfterPanel(live: Live, from: End, act: PanelActions) {
    val w = live.world
    val b = w.block(from.block) ?: return
    var isAll by remember(from) { mutableStateOf(false) }
    val now = w.wireAt(from.block, from.socket)
    Head(stringResource(R.string.provider_after), blockName(w, b) + ", " + socketTitle(b.type, from.socket), act.close)
    now?.let { x ->
        Body(stringResource(R.string.provider_after_now, w.block(x.b.block)?.let { blockName(w, it) }.orEmpty()))
        OutlinedButton(onClick = { act.close(); act.edit { Provider.cut(it, x.id) } }, modifier = Modifier.testTag("provider_cut")) { Text(stringResource(R.string.provider_cut_wire)) }
    }
    val standing = Flowchart.standing(w, from)
    if (standing.isNotEmpty()) Label(stringResource(R.string.provider_after_standing))
    standing.forEach { e ->
        val o = w.block(e.block) ?: return@forEach
        OutlinedButton(onClick = { act.join(from, e) }, modifier = Modifier.fillMaxWidth().testTag("provider_join_${o.type.name}")) { Text(stringResource(R.string.provider_join_to, blockName(w, o) + if (e.socket == "tx") ": " + AppText.get(R.string.provider_half_send) else ", " + socketTitle(o.type, e.socket))) }
    }
    val isSite = w.isSite(b.place)
    val usual = Flowchart.after(b.type, from.socket).filter { act.only == null || it in act.only }
    val types = if (isAll) BlockType.entries.filter { !it.isOnPanel && !it.isBoard && (act.only == null || it in act.only) } else usual
    if (types.isNotEmpty()) Label(stringResource(R.string.provider_after_new))
    types.sortedBy { if (isSite || w.has(it.research)) 0 else 1 }.forEach { t -> Offer(live, t, isSite, false, "provider_after_${t.name}", act) { act.after(t, from) } }
    if (!isAll && act.only == null) TextButton(onClick = { isAll = true }) { Text(stringResource(R.string.provider_after_all)) }
    Body(stringResource(R.string.provider_after_tap))
}

/** What is not joined yet in a device. */
@Composable
private fun Gaps(live: Live, device: Int, act: PanelActions) {
    val w = live.world
    val gaps = Flowchart.gaps(w, device).take(4)
    if (w.inside(device).isEmpty() || gaps.isEmpty()) return
    Label(stringResource(R.string.provider_gaps))
    gaps.forEach { g ->
        fun name(id: Int) = w.block(id)?.let { blockName(w, it) }.orEmpty()
        val (text, block) = when (g) {
            Flowchart.Gap.NoBoard -> stringResource(R.string.provider_gap_no_board) to null
            Flowchart.Gap.NoCables -> stringResource(R.string.provider_gap_no_cables) to null
            is Flowchart.Gap.Missing -> stringResource(R.string.provider_gap_missing, stringResource(blockTitle(g.type))) to null
            is Flowchart.Gap.Idle -> stringResource(R.string.provider_gap_idle, name(g.block)) to g.block
            is Flowchart.Gap.Open -> stringResource(R.string.provider_gap_open, name(g.block), socketTitle(w.block(g.block)!!.type, g.socket)) to g.block
        }
        Text("• $text", Modifier.fillMaxWidth().clickable(enabled = block != null) { block?.let(act.look) }.padding(vertical = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }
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
    if (b.type.isBoard) Ports(live, b, act)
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
    Losses(live, b, act)
    Example(live, b)
    Label(stringResource(R.string.provider_about))
    Body(stringResource(blockAbout(b.type)))
    val before = BlockType.entries.filter { t -> !t.isOnPanel && t.sockets.any { it.way == Way.OUT && !it.isSide && b.type in Flowchart.after(t, it.id) } }.take(4)
    if (before.isNotEmpty()) Pair2(stringResource(R.string.provider_usually_before), before.joinToString { AppText.get(blockTitle(it)) })
    val after = b.type.sockets.filter { it.way == Way.OUT && !it.isSide && it.id != "mirror" }.flatMap { Flowchart.after(b.type, it.id) }.distinct().take(4)
    if (after.isNotEmpty()) Pair2(stringResource(R.string.provider_usually_after), after.joinToString { AppText.get(blockTitle(it)) })
    if (act.only == null) Stand.about(b.type)?.let { n -> LessonButton(n, act) }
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
private fun Losses(live: Live, b: Block, act: PanelActions) {
    val lost = live.report.notes[b.id].orEmpty().filter { it.key.startsWith("reason:") && it.value > 0.05 }.entries.sortedByDescending { it.value }.take(3)
    lost.forEach { (key, rate) ->
        val reason = Reason.valueOf(key.substringAfter(':'))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)) {
            Text("${stringResource(reasonTitle(reason))}: ${speed(rate)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
            if (b.type != BlockType.DROP) Text(stringResource(reasonFix(reason)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
            Cure(live, b.device, reason, act)
        }
    }
}

/** Which block usually heals a loss, whether it is there, and the task about it. */
@Composable
private fun Cure(live: Live, device: Int?, reason: Reason, act: PanelActions) {
    val w = live.world
    val cure = Stand.cure(reason)
    if (cure.isNotEmpty()) Text(stringResource(R.string.provider_cure, cure.joinToString { t -> AppText.get(blockTitle(t)) + if (device != null && w.inside(device).any { it.type == t }) " ✓" else "" }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
    if (act.only == null) Stand.about(reason)?.let { n -> OutlinedButton(onClick = { act.lesson(n) }, modifier = Modifier.testTag("provider_cure_lesson")) { Text(stringResource(R.string.provider_take_apart)) } }
}

@Composable
internal fun LessonButton(n: Int, act: PanelActions) = OutlinedButton(onClick = { act.lesson(n) }, modifier = Modifier.fillMaxWidth().testTag("provider_lesson_about")) { Text(stringResource(R.string.provider_lesson_about, stringResource(lessonTitle(n)))) }

/** What the block has just done with one packet: what came in, what has changed, where it went. */
@Composable
private fun Example(live: Live, b: Block) {
    if (b.type == BlockType.SUBSCRIBERS) return
    val path = live.report.flows.sortedByDescending { it.rate }.firstNotNullOfOrNull { f -> f.trace?.path()?.takeIf { p -> p.any { it.block == b.id } } } ?: return
    val i = path.indexOfFirst { it.block == b.id }
    val step = path[i]
    val before = path.getOrNull(i - 1)
    Label(stringResource(R.string.provider_example))
    val p = before?.packet ?: step.packet
    Text(stringResource(R.string.provider_example_in, before?.let { live.world.block(it.block) }?.let { blockName(live.world, it) } ?: "—") + "\n${p.srcIp} → ${p.dstIp}" + (p.vlan?.let { ", " + stringResource(R.string.provider_vlan_n, it) } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val changes = if (before == null) emptyList() else changes(before, step)
    Text(if (changes.isEmpty()) stringResource(R.string.provider_example_same) else stringResource(R.string.provider_example_changed, changes.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    Text(step.reason?.let { stringResource(R.string.provider_trace_lost, stringResource(reasonTitle(it))) } ?: step.socket?.let { stringResource(R.string.provider_example_out, socketTitle(b.type, it)) } ?: stringResource(R.string.provider_trace_received), style = MaterialTheme.typography.bodySmall, color = if (step.reason != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Ports of a board: who is in them, what an empty one costs and how many speeds share the uplink. */
@Composable
private fun Ports(live: Live, b: Block, act: PanelActions) {
    val w = live.world
    val cables = w.wires.filter { x -> listOf(x.a, x.b).any { it.block == b.id && b.type.socket(it.socket)?.way == Way.LINE } }
    val busy = cables.sumOf { it.ports.size }
    Pair2(stringResource(R.string.provider_ports_taken), "$busy / ${b.type.access}", if (busy >= b.type.access) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
    Pair2(stringResource(R.string.provider_port_price), credits(b.type.price / b.type.access))
    val income = cables.sumOf { x -> listOf(x.a, x.b).firstOrNull { it.socket == "line" }?.let { e -> live.services[e.block]?.let { s -> (live.report.hosts[x.id] ?: 0.0) * s.income / (s.lines?.served ?: 1.0).coerceAtLeast(1.0) } } ?: 0.0 }
    if (busy > 0 && income > 0) Pair2(stringResource(R.string.provider_port_income), perSecond(income / busy))
    Pair2(stringResource(R.string.provider_oversubscribed), oversubscription(w, b) ?: stringResource(R.string.provider_no_uplink))
    if (b.dead.isNotEmpty()) {
        Body(stringResource(R.string.provider_ports_burnt, b.dead.sorted().joinToString()), MaterialTheme.colorScheme.error)
        val price = Provider.repairPrice(w, b)
        Button(onClick = { act.edit { Provider.repair(it, b.id) } }, enabled = w.money >= price, modifier = Modifier.fillMaxWidth().testTag("provider_repair")) { Text(stringResource(R.string.provider_repair) + if (price > 0) ": " + credits(price) else "") }
    }
    cables.forEach { x ->
        val own = if (x.a.block == b.id) x.a else x.b
        Row(Modifier.fillMaxWidth().clickable { act.showPort(own) }.heightIn(min = 40.dp).testTag("provider_cable_${x.id}"), verticalAlignment = Alignment.CenterVertically) {
            Text(cableName(w, b, x), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("${(live.report.useOf(x.id) * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, color = loadColor(live.report.useOf(x.id), MaterialTheme.colorScheme))
        }
    }
    OutlinedButton(onClick = { act.showPort(End(b.id, "a1")) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.provider_show_rack)) }
}

/** A port in the rack: who is there, and what can be done with it. */
@Composable
internal fun PortPanel(live: Live, port: End, act: PanelActions) {
    val w = live.world
    val b = w.block(port.block) ?: return
    val n = port.socket.drop(1).toInt()
    val isAccess = port.socket[0] == 'a'
    val x = if (isAccess) w.wireIn(b.id, n) else w.wireAt(b.id, port.socket)
    val isDead = isAccess && n in b.dead
    Head(portTitle(port.socket) + ", " + blockName(w, b), b.device?.let { w.device(it) }?.let { deviceName(w, it) } + " · " + speed(if (isAccess) b.type.accessSpeed else b.type.fastSpeed), act.close)
    if (isDead) Body(stringResource(R.string.provider_port_dead), MaterialTheme.colorScheme.error)
    if (x == null) {
        Body(stringResource(R.string.provider_port_free))
        Button(onClick = { act.lead(port) }, modifier = Modifier.fillMaxWidth().testTag("provider_lead")) { Text(stringResource(R.string.provider_lead)) }
    } else {
        Bundle(live, b, x, act)
        if (isAccess) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.provider_port_on, n), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = n !in b.setup.off, onCheckedChange = { act.edit { Provider.switchPort(it, b.id, n) } }, modifier = Modifier.testTag("provider_port_switch"))
        }
    }
    OutlinedButton(onClick = { act.showBlock(b.id) }, modifier = Modifier.fillMaxWidth().testTag("provider_about_people")) { Text(stringResource(R.string.provider_about_board)) }
}

/** A cable of a board: both ends, the load, and for a bundle how many ports it has. */
@Composable
internal fun Bundle(live: Live, b: Block, x: Wire, act: PanelActions) {
    val w = live.world
    val load = live.report.wires[x.id]
    val use = live.report.useOf(x.id)
    val people = listOf(x.a, x.b).firstOrNull { it.socket == "line" }?.let { w.block(it.block) }?.takeIf { it.isNative }
    Text(cableName(w, b, x), style = MaterialTheme.typography.titleSmall)
    Pair2(stringResource(R.string.provider_load), stringResource(R.string.provider_load_value, short(load?.max() ?: 0.0), speed(live.report.speeds[x.id] ?: 0.0)), loadColor(use, MaterialTheme.colorScheme))
    LinearProgressIndicator(progress = { use.coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth(), color = loadColor(use, MaterialTheme.colorScheme))
    if (people != null) {
        val free = Provider.free(w, b.id).size
        val most = x.ports.size + minOf(free, Provider.lack(w, people.id, b.id))
        Pair2(stringResource(R.string.provider_bundle_hosts), (live.report.hosts[x.id] ?: 0.0).roundToInt().toString())
        if (most > 1) {
            var n by remember(x.ports.size) { mutableFloatStateOf(x.ports.size.toFloat()) }
            Text(stringResource(R.string.provider_bundle_ports, n.roundToInt(), most), style = MaterialTheme.typography.bodyMedium)
            Slider(value = n, onValueChange = { n = it }, onValueChangeFinished = { act.edit { Provider.setPorts(it, x.id, n.roundToInt()) } }, valueRange = 1f..most.toFloat(), modifier = Modifier.testTag("provider_bundle"))
        }
        if (x.ports.any { !b.isAlive(it) } && free > 0) Button(onClick = { act.edit { Provider.movePorts(it, x.id) } }, modifier = Modifier.fillMaxWidth().testTag("provider_move_ports")) { Text(stringResource(R.string.provider_move_ports)) }
        OutlinedButton(onClick = { act.showLine(people.id, x.ports.first().let { p -> w.bundles(people.id).takeWhile { it.id != x.id }.sumOf { it.ports.size } + x.ports.indexOf(p) }) }, modifier = Modifier.fillMaxWidth().testTag("provider_show_object")) { Text(stringResource(R.string.provider_show_object)) }
    }
    OutlinedButton(onClick = { act.close(); act.edit { Provider.cut(it, x.id) } }, modifier = Modifier.fillMaxWidth().testTag("provider_cut")) { Text(stringResource(R.string.provider_unplug)) }
}

/** A floor, a street, a row or a room, and one home there. */
@Composable
internal fun ZonePanel(live: Live, p: Place, zone: Int, block: Int?, home: Int?, act: PanelActions) {
    val w = live.world
    val z = Area.zones(p).getOrNull(zone)
    val b = block?.let { w.block(it) }
    val isSite = p.kind == PlaceKind.CLIENT
    val title = when (p.kind) {
        PlaceKind.CABINET -> stringResource(R.string.provider_floor_n, (z?.column ?: 0) + 1, (z?.row ?: 0) + 1)
        PlaceKind.DISTRICT -> stringResource(R.string.provider_street_n, zone + 1)
        PlaceKind.DATACENTER -> stringResource(R.string.provider_row_n, zone + 1)
        PlaceKind.CLIENT -> Plan(w, p).rooms.getOrNull(zone)?.title.orEmpty()
    }
    Head(if (home != null && b != null) homeTitle(p, z, home, b.segment) else title, if (home != null) title else null, act.close)
    val plan = Plan(w, p)
    val states = plan.states(w)
    if (home != null && b != null) plan.homes.firstOrNull { it.zone == zone && it.block.id == b.id && home in it.homes }?.let { h ->
        val s = states(h)
        Text(stringResource(stateTitle(s)), style = MaterialTheme.typography.titleSmall, color = stateColor(s, MaterialTheme.colorScheme))
        if (p.kind == PlaceKind.CABINET) Body(stringResource(residentTitle(Area.resident(p.id, zone, home))))
        val line = plan.line(b, zone, home)
        val place = line?.let { n -> Board(w, View.Point(p.id)).port(b.id, n) }
        when {
            s == Area.State.DUG -> Body(stringResource(R.string.provider_fix_dug))
            place != null -> {
                val (x, port) = place
                val board = listOf(x.a, x.b).first { it.block != b.id }
                Body(stringResource(R.string.provider_home_way, line + 1, port, w.block(board.block)?.let { blockName(w, it) }.orEmpty(), w.block(board.block)?.device?.let { w.device(it) }?.let { deviceName(w, it) }.orEmpty()))
                OutlinedButton(onClick = { act.showPort(End(board.block, "a$port")) }, modifier = Modifier.fillMaxWidth().testTag("provider_show_rack")) { Text(stringResource(R.string.provider_show_rack)) }
            }
            s == Area.State.WAITS -> {
                Body(stringResource(R.string.provider_home_waits))
                Button(onClick = { act.lead(End(b.id, "line")) }, modifier = Modifier.fillMaxWidth().testTag("provider_lead")) { Text(stringResource(R.string.provider_give_port)) }
            }
            line != null && s == Area.State.STRANGER -> Body(stringResource(R.string.provider_home_ready, line + 1))
            s == Area.State.ONLINE -> Body(stringResource(R.string.provider_home_shared))
            s == Area.State.NO_CABLE -> Body(stringResource(R.string.provider_home_no_cable))
        }
    }
    val own = plan.homes.filter { it.zone == zone }
    own.groupingBy { states(it) }.eachCount().toSortedMap().forEach { (s, n) -> Pair2(stringResource(stateTitle(s)), n.toString(), stateColor(s, MaterialTheme.colorScheme)) }
    b?.let { live.services[it.id] }?.let { s ->
        if (s.quality < 0.8) Body(stringResource(R.string.provider_home_bad, (s.quality * 100).roundToInt(), s.worst?.let { AppText.get(reasonTitle(it.reason)) }.orEmpty()), MaterialTheme.colorScheme.error)
        OutlinedButton(onClick = { act.showBlock(b!!.id) }, modifier = Modifier.fillMaxWidth().testTag("provider_about_people")) { Text(stringResource(R.string.provider_about_people)) }
    }
    if (isSite || z == null) return
    val laid = p.laid[zone]
    Label(stringResource(R.string.provider_cable))
    if (laid != null) Body(stringResource(if (laid == Cable.DIRECT) R.string.provider_cable_direct else R.string.provider_cable_shared) + if (p.kind == PlaceKind.CABINET && laid == Cable.DIRECT) ". " + stringResource(R.string.provider_cable_metres, Area.metres(p, z), Area.REACH) else "")
    Cable.entries.filter { it != laid }.forEach { cable ->
        val why = Area.refuses(w, p, z, cable)
        val price = Area.price(p, z, cable)
        Button(onClick = { act.edit { Provider.lay(it, p.id, zone, cable) } }, enabled = why == null, modifier = Modifier.fillMaxWidth().testTag("provider_lay_${cable.name}")) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(if (laid != null) R.string.provider_relay else R.string.provider_lay) + ": " + stringResource(if (cable == Cable.DIRECT) (if (p.kind == PlaceKind.CABINET) R.string.provider_lay_pairs else R.string.provider_lay_fibres) else if (p.kind == PlaceKind.DATACENTER) R.string.provider_lay_row_switch else R.string.provider_lay_splitter) + ", " + credits(price))
                if (why != null) Text(if (why == com.warfarellen.netops.arena.engine.provider.Problem.NOT_STUDIED) stringResource(R.string.provider_needs_research, stringResource(researchTitle(Area.needs(p, cable)!!))) else stringResource(problemText(why)), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Body(stringResource(when (p.kind) { PlaceKind.CABINET -> R.string.provider_cable_about_house; PlaceKind.DISTRICT -> R.string.provider_cable_about_street; else -> R.string.provider_cable_about_hall }))
    if (p.kind == PlaceKind.DISTRICT && !p.isRing && w.has(Research.FIBRE)) OutlinedButton(onClick = { act.edit { Provider.ring(it, p.id) } }, enabled = w.money >= Area.RING, modifier = Modifier.fillMaxWidth().testTag("provider_ring")) { Text(stringResource(R.string.provider_ring, credits(Area.RING))) }
}

/** All tasks of the stand. */
@Composable
internal fun StandPanel(live: Live, passed: Set<Int>, act: PanelActions) {
    Head(stringResource(R.string.provider_stand), stringResource(R.string.provider_stand_done, passed.size, Stand.lessons.size), act.close)
    Body(stringResource(R.string.provider_stand_about))
    val next = Stand.lessons.indices.firstOrNull { it !in passed }
    Stand.lessons.forEachIndexed { i, l ->
        Surface(onClick = { act.lesson(i) }, shape = RoundedCornerShape(12.dp), color = if (i == next) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_lesson_$i")) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("${i + 1}. " + stringResource(lessonTitle(i)), style = MaterialTheme.typography.labelLarge)
                    Text((l.blocks.ifEmpty { listOfNotNull(l.subject) }).joinToString { AppText.get(blockTitle(it)) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(if (i in passed) "✓" else stringResource(R.string.provider_points_n, "+${l.points}"), style = MaterialTheme.typography.labelLarge, color = if (i in passed) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun People(live: Live, b: Block, act: PanelActions) {
    val w = live.world
    val s = live.services[b.id] ?: return
    val g = w.group(b.id) ?: return
    Pair2(stringResource(R.string.provider_mood, (g.mood * 100).roundToInt()), stringResource(R.string.provider_pays, perSecond(s.income)))
    w.place(b.place)?.takeIf { it.kind != PlaceKind.CLIENT }?.let { Pair2(stringResource(R.string.provider_market, Provider.marketOf(it, b.segment).roundToInt(), Provider.reachOf(it, b.segment).roundToInt()), g.count.roundToInt().toString()) }
    val bad = MaterialTheme.colorScheme.error
    s.lines?.takeIf { b.peer == null }?.let { l ->
        Pair2(stringResource(R.string.provider_state_online), l.served.roundToInt().toString(), MaterialTheme.colorScheme.secondary)
        if (l.waiting >= 0.5) {
            Body(stringResource(R.string.provider_waiting, l.waiting.roundToInt(), perSecond(s.missed)), MaterialTheme.colorScheme.tertiary)
            Body(stringResource(if (l.shared.wanted - l.shared.served >= 0.5) R.string.provider_waiting_fix_shared else R.string.provider_waiting_fix))
            Button(onClick = { act.lead(End(b.id, "line")) }, modifier = Modifier.fillMaxWidth().testTag("provider_lead")) { Text(stringResource(R.string.provider_give_port)) }
        }
        if (l.twice > 0) Body(stringResource(R.string.provider_twice, l.twice.roundToInt()))
        w.bundles(b.id).forEach { x -> com.warfarellen.netops.arena.engine.provider.Lines.board(w, x)?.let { o -> val own = if (x.a.block == o.id) x.a else x.b; Text(blockName(w, o) + ", " + portsOf(x, own) + ": " + stringResource(R.string.provider_ports_n, x.ports.size), Modifier.fillMaxWidth().clickable { act.showPort(End(o.id, "a${x.ports.firstOrNull() ?: 1}")) }.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) } }
    }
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
    val jacks = w.inside(b.device ?: 0).filter { it.type.isBoard }.let { boards ->
        boards.flatMapIndexed { i, p -> w.wires.mapNotNull { x -> listOf(x.a, x.b).firstOrNull { it.block == p.id && p.type.socket(it.socket)?.way == Way.LINE }?.let { e -> "${p.id}:${e.socket}" to (if (boards.size > 1) "${i + 1}." else "") + cableName(w, p, x) } } }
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
        BlockType.COPP -> Amount(s.limit.toFloat(), 1f, 40f, { stringResource(R.string.provider_copp_limit, speed(it.toDouble())) }) { set(s.copy(limit = it.roundToInt())) }
        BlockType.MMU -> {
            val queues = live.report.queues[b.id].orEmpty()
            Label(stringResource(R.string.provider_queues))
            if (queues.isEmpty()) Body(stringResource(R.string.provider_no_packets))
            queues.entries.sortedByDescending { it.value.need }.take(8).forEach { (ref, q) ->
                Column(Modifier.fillMaxWidth()) {
                    Pair2(jacks.firstOrNull { it.first == ref }?.second ?: portTitle(ref.substringAfter(':')), stringResource(R.string.provider_memory_of, short(q.used), short(q.limit)), if (q.share < 0.97) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    if (q.share < 0.97) Text(stringResource(R.string.provider_queue_full, portTitle(ref.substringAfter(':'))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    else if (q.delay >= 1) Text(stringResource(R.string.provider_delay, q.delay.roundToInt()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Amount(s.reserve.toFloat(), 1f, 64f, { stringResource(R.string.provider_reserve, it.roundToInt()) }) { set(s.copy(reserve = it.roundToInt())) }
            Text(stringResource(R.string.provider_alpha), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.125 to "1/8", 0.25 to "1/4", 0.5 to "1/2", 1.0 to "1", 2.0 to "2", 4.0 to "4").forEach { (v, name) -> FilterChip(selected = s.alpha == v, onClick = { set(s.copy(alpha = v)) }, label = { Text(name) }, modifier = Modifier.testTag("provider_alpha_$name")) }
            }
            Body(stringResource(R.string.provider_alpha_about))
        }
        BlockType.QUEUE, BlockType.SCHEDULER -> Amount(
            (if (s.shape > 0) s.shape.toFloat() else b.speed.toFloat()).coerceAtMost(b.speed.toFloat()), 10f, b.speed.toFloat(),
            { if (it >= b.speed * 0.995) stringResource(R.string.provider_speed_full, speed(b.speed)) else stringResource(R.string.provider_speed_set, speed(it.toDouble())) }
        ) { set(s.copy(shape = if (it >= b.speed * 0.995) 0 else it.roundToInt())) }.also {
            if (b.type == BlockType.SCHEDULER) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(stringResource(R.string.provider_weights)); Text(stringResource(R.string.provider_weights_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Switch(checked = s.isWeighted, onCheckedChange = { set(s.copy(isWeighted = it)) }, modifier = Modifier.testTag("provider_weights"))
            }
        }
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
            Cure(live, live.world.block(last.block)?.device, r, act)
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

@OptIn(ExperimentalLayoutApi::class)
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
    val from = w.block(x.a.block)
    if (x.link == Link.LOCAL && from?.device != null && from.type.socket(x.a.socket)?.way == Way.OUT) {
        // A block that is put here stands between the two, and the rest makes room.
        Label(stringResource(R.string.provider_insert))
        Flowchart.after(from.type, x.a.socket).filter { Flowchart.through(it, x.a.socket) != null && (act.only?.contains(it) ?: (w.isSite(from.place) || w.has(it.research))) }.take(8).let { types ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                types.forEach { t -> FilterChip(selected = false, onClick = { act.close(); act.edit { Provider.insertInto(it, x.id, t) } }, label = { Text(stringResource(blockTitle(t)) + if (w.isSite(from.place)) "" else ", " + credits(t.price)) }, modifier = Modifier.testTag("provider_insert_${t.name}")) }
            }
        }
    }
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { act.open(View.Around(p.id)) }, modifier = Modifier.weight(1f).testTag("provider_dive")) { Text(stringResource(R.string.provider_tab_object)) }
        Button(onClick = { act.open(View.Point(p.id)) }, modifier = Modifier.weight(1f).testTag("provider_dive_rack")) { Text(stringResource(R.string.provider_tab_rack)) }
    }
    val people = w.blocks.filter { it.place == p.id && it.type == BlockType.SUBSCRIBERS }
    if (p.kind == PlaceKind.CLIENT) Body(stringResource(R.string.provider_place_about_client)) else {
        Pair2(stringResource(R.string.provider_money_income), perSecond(people.sumOf { live.services[it.id]?.income ?: 0.0 }))
        Pair2(stringResource(R.string.provider_money_places), perSecond(p.rent * w.city.rent))
        if (p.level < Place.MAX_LEVEL) {
            val next = p.copy(level = p.level + 1)
            OutlinedButton(onClick = { act.edit { Provider.upgradePlace(it, p.id) } }, enabled = w.money >= p.priceOfNext, modifier = Modifier.fillMaxWidth().testTag("provider_enlarge")) { Text(stringResource(R.string.provider_enlarge) + ": " + credits(p.priceOfNext)) }
            Body(stringResource(R.string.provider_enlarge_about, next.units, p.kind.segments.sumOf { Provider.marketOf(next, it) }.roundToInt(), perSecond(next.rent * w.city.rent)))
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
    Gaps(live, id, act)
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
        // The same as dragging the device along the rack.
        val free = Rack.free(w, d.place, d.size.units, id)
        free.firstOrNull { it > d.unit }?.let { u -> OutlinedButton(onClick = { act.edit { Provider.moveDevice(it, id, u) } }, modifier = Modifier.testTag("provider_unit_up")) { Text(stringResource(R.string.provider_unit_up)) } }
        free.lastOrNull { it < d.unit }?.let { u -> OutlinedButton(onClick = { act.edit { Provider.moveDevice(it, id, u) } }, modifier = Modifier.testTag("provider_unit_down")) { Text(stringResource(R.string.provider_unit_down)) } }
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
                val lesson = Stand.about(r)
                if (isKnown) Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.provider_studied), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    if (lesson != null && act.only == null && lesson !in w.lessons) TextButton(onClick = { act.lesson(lesson) }, modifier = Modifier.testTag("provider_study_lesson_${r.name}")) { Text(stringResource(R.string.provider_try)) }
                }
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
