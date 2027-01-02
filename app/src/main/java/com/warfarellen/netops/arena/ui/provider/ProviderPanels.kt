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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Block
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Blueprint
import com.warfarellen.netops.arena.engine.provider.Branch
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.City
import com.warfarellen.netops.arena.engine.provider.Control
import com.warfarellen.netops.arena.engine.provider.Stage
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
import com.warfarellen.netops.arena.engine.provider.Streets
import com.warfarellen.netops.arena.engine.provider.Traffic
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.Way
import com.warfarellen.netops.arena.engine.provider.Stand
import com.warfarellen.netops.arena.engine.provider.Pipeline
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
    /** Puts a ready device into the rack of a point. */
    val addDevice: (Int, Chassis, Int) -> Unit,
    /** Builds a device of the catalogue in the open point, by its number. */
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
    val save: (Int, String) -> Unit,
    val trace: (FlowResult) -> Unit,
    val close: () -> Unit,
    /** Opens the rack and asks where to lead a cable from here. */
    val lead: (End) -> Unit,
    /** Joins two sockets that are known already. */
    val join: (End, End) -> Unit,
    /** Shows a port in the rack. */
    val showPort: (End) -> Unit,
    /** Shows on the drawing of the object who is on a line of a patch panel. */
    val showLine: (Int, Int) -> Unit,
    /** Opens a task of the stand. */
    val lesson: (Int) -> Unit,
    /** The open task allows only some blocks. Null in the own network. */
    val only: List<BlockType>? = null,
    /** The own network is open and not a task. */
    val isOwn: Boolean = true,
    /** How many cords go in one pull, 0 is as many as needed. */
    val count: Int = 0,
    val setCount: (Int) -> Unit = {},
    /** Opens the page of the company. */
    val people: () -> Unit = {}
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
    Text(right, if (right.length > 24) Modifier.weight(1.6f) else Modifier, style = MaterialTheme.typography.bodyMedium, color = color, textAlign = TextAlign.End)
}

// -------------------------------------------------------------------- build

/** One block to buy: what it costs, what comes with it and what it is for. */
@Composable
internal fun Offer(live: Live, device: Int, t: BlockType, act: PanelActions) {
    val w = live.world
    val isOpen = w.has(t.research) || w.device(device)?.let { w.isSite(it.place) } == true
    val price = Provider.priceOf(w, t, device)
    val together = Pipeline.companions(w, t, device)
    Surface(
        onClick = { if (isOpen && t.isBoard) { act.close(); act.edit { Provider.build(it, t, device) } } else if (isOpen) act.panel(Panel.Place(device, t)) else act.panel(Panel.ResearchTree) }, shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_build_${t.name}")
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(blockTitle(t)), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = if (isOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                Text(
                    if (!isOpen) stringResource(R.string.provider_needs_research, stringResource(researchTitle(t.research!!))) else if (price == 0.0) stringResource(R.string.provider_free) else credits(price),
                    style = MaterialTheme.typography.labelLarge, color = if (isOpen && w.money < price) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // The first sentence says what the block is for, the rest is on its own panel.
            Text(stringResource(blockAbout(t)).substringBefore(". ").removeSuffix("."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (together.isNotEmpty()) Text(stringResource(R.string.provider_offers_with, together.joinToString { AppText.get(blockTitle(it)) }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** What is not finished in a device. */
@Composable
private fun Gaps(live: Live, device: Int) {
    val gaps = Pipeline.gaps(live.world, device).take(4)
    if (gaps.isEmpty()) return
    Label(stringResource(R.string.provider_gaps))
    gaps.forEach { g ->
        Body("• " + when (g) {
            Pipeline.Gap.NoBoard -> stringResource(R.string.provider_gap_no_board)
            Pipeline.Gap.NoCables -> stringResource(R.string.provider_gap_no_cables)
            Pipeline.Gap.NoSearch -> stringResource(R.string.provider_gap_no_search)
            is Pipeline.Gap.Missing -> stringResource(R.string.provider_gap_missing, stringResource(blockTitle(g.type)))
            is Pipeline.Gap.Idle -> stringResource(R.string.provider_gap_idle, stringResource(blockTitle(g.type)))
            is Pipeline.Gap.Loose -> stringResource(R.string.provider_gap_loose, stringResource(blockTitle(g.type)), socketTitle(g.type, g.socket))
        }, MaterialTheme.colorScheme.error)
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
    val amount = if (b.type == BlockType.MMU) stringResource(R.string.provider_memory_size, short(b.type.memoryAt(b.level))) else speed(b.speed)
    Head(blockName(w, b), if (b.type.isUpgradable) stringResource(R.string.provider_level, b.level) + ", " + amount else null, act.close)
    if (b.speed > 0) {
        val use = live.report.use(b)
        Pair2(stringResource(R.string.provider_load), stringResource(R.string.provider_load_value, short(live.report.load[b.id] ?: 0.0), speed(b.speed)), loadColor(use, MaterialTheme.colorScheme))
        LinearProgressIndicator(progress = { use.coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth(), color = loadColor(use, MaterialTheme.colorScheme), gapSize = 0.dp, drawStopIndicator = {})
    }
    if (b.type.isBoard) BoardPorts(live, b, act)
    if (b.type == BlockType.SUBSCRIBERS) People(live, b, act)
    if (b.type == BlockType.UPLINK) Contract(live, b, act)
    if (b.type == BlockType.TRUNK) w.wireAt(b.id, "far")?.let { x ->
        Body(stringResource(R.string.provider_traffic_both, speed(live.report.wires[x.id]?.get(0) ?: 0.0), speed(live.report.wires[x.id]?.get(1) ?: 0.0)))
        OutlinedButton(onClick = { act.panel(Panel.OfWire(x.id)) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.provider_channel_open)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (b.type.isUpgradable && !isFixed) {
            val price = Provider.upgradePrice(w, b)
            Button(onClick = { act.edit { Provider.upgrade(it, b.id) } }, enabled = w.money >= price, modifier = Modifier.fillMaxWidth().testTag("provider_upgrade")) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.provider_upgrade) + if (price > 0) ": " + credits(price) else "")
                    Text(stringResource(R.string.provider_upgrade_to, if (b.type == BlockType.MMU) stringResource(R.string.provider_memory_size, short(b.type.memoryAt(b.level + 1))) else speed(b.speedAt(b.level + 1))), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (!isFixed && b.type !in Pipeline.builtIn) OutlinedButton(onClick = { act.close(); act.edit { Provider.remove(it, setOf(b.id)) } }, modifier = Modifier.fillMaxWidth().testTag("provider_delete")) {
            val back = Provider.refund(w, b)
            Text(stringResource(if (b.peer != null) R.string.provider_end_contract else if (b.type == BlockType.TRUNK) R.string.provider_end_channel else R.string.provider_delete) + if (back > 0) ", " + stringResource(R.string.provider_back_money, credits(back)) else "")
        }
    }
    Settings(live, b, act)
    Losses(live, b, act)
    Example(live, b)
    Label(stringResource(R.string.provider_about))
    Body(stringResource(blockAbout(b.type)))
    if (act.isOwn) Stand.about(b.type)?.let { n -> LessonButton(n, act) }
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
internal fun Losses(live: Live, b: Block, act: PanelActions) {
    val lost = live.report.notes[b.id].orEmpty().filter { it.key.startsWith("reason:") && it.value > 0.05 }.entries.sortedByDescending { it.value }.take(3)
    lost.forEach { (key, rate) ->
        val reason = Reason.valueOf(key.substringAfter(':'))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.errorContainer).padding(12.dp)) {
            Text("${stringResource(reasonTitle(reason))}: ${speed(rate)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(stringResource(reasonFix(reason)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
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
    if (act.isOwn) Stand.about(reason)?.let { n -> OutlinedButton(onClick = { act.lesson(n) }, modifier = Modifier.testTag("provider_cure_lesson")) { Text(stringResource(R.string.provider_take_apart)) } }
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
private fun BoardPorts(live: Live, b: Block, act: PanelActions) {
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
    LinearProgressIndicator(progress = { use.coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth(), color = loadColor(use, MaterialTheme.colorScheme), gapSize = 0.dp, drawStopIndicator = {})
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
        PlaceKind.CLIENT -> Plan(w, p).rooms.firstOrNull { it.zone == zone }?.title.orEmpty()
        PlaceKind.PLANT, PlaceKind.CLOSET -> p.name
    }
    Head(if (home != null && b != null) homeTitle(p, z, home, b.segment) else title, if (home != null) title else null, act.close)
    val plan = Plan(w, p)
    val states = plan.states(w)
    if (home != null && b != null) plan.homes.firstOrNull { it.zone == zone && it.block.id == b.id && home in it.homes }?.let { h ->
        val s = states(h)
        Text(stringResource(stateTitle(s)), style = MaterialTheme.typography.titleSmall, color = stateColor(s, MaterialTheme.colorScheme))
        if (p.kind == PlaceKind.CABINET) Body(stringResource(residentTitle(Area.resident(p.id, zone, home))))
        val line = plan.line(b, zone, home)
        val place = line?.let { n -> portOf(w, b, n) }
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
internal fun Lessons(passed: Set<Int>, act: PanelActions) {
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.provider_tasks_lessons), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.provider_lesson_of, passed.size, Stand.lessons.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Body(stringResource(R.string.provider_stand_about))
    val next = Stand.lessons.indices.firstOrNull { it !in passed }
    Stand.lessons.forEachIndexed { i, l ->
        val isDone = i in passed
        if (Stand.lessons.getOrNull(i - 1)?.level != l.level) Label(stringResource(levelTitle(l.level)))
        Surface(onClick = { act.lesson(i) }, shape = RoundedCornerShape(12.dp), color = if (i == next) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("provider_lesson_$i")) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("${i + 1}. " + stringResource(lessonTitle(i)), style = MaterialTheme.typography.titleSmall)
                    if (l.level == com.warfarellen.netops.arena.engine.provider.Level.DEVICE) Text(stringResource(blockTitle(l.subject)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(if (isDone) "✓" else stringResource(R.string.provider_points_n, "+${l.points}"), style = MaterialTheme.typography.labelLarge, color = if (isDone) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant)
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
        BlockType.COPP -> {
            Label(stringResource(R.string.provider_settings))
            Control.entries.forEach { k ->
                Amount(s.limitOf(k).toFloat(), 1f, 40f, { AppText.get(controlTitle(k)) + ": " + AppText.get(R.string.provider_copp_limit, speed(it.toDouble())) }, "provider_guard_${k.name}", hasLabel = false) { set(s.copy(guard = s.guard + (k to it.roundToInt()))) }
                Text(stringResource(R.string.provider_copp_now, speed(live.report.note(b.id, "control:${k.name}")), speed(live.report.note(b.id, "cut:${k.name}"))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        BlockType.MMU -> {
            Label(stringResource(R.string.provider_queue_limit))
            Body(stringResource(R.string.provider_queue_alpha_about))
            Alphas(b, act)
            Amount(s.reserve.toFloat(), 1f, 64f, { AppText.get(R.string.provider_reserve, it.roundToInt()) }, hasLabel = false) { set(s.copy(reserve = it.roundToInt())) }
        }
        BlockType.SCHEDULER -> {
            val top = (w.inside(b.device ?: 0).filter { it.type.isBoard }.maxOfOrNull { it.type.fastSpeed } ?: 1000.0).toFloat().coerceAtMost(2000f)
            Amount((if (s.shape > 0) s.shape.toFloat() else top).coerceAtMost(top), 10f, top, { if (it >= top * 0.995f) AppText.get(R.string.provider_shape_off) else AppText.get(R.string.provider_shape_set, speed(it.toDouble())) }) { set(s.copy(shape = if (it >= top * 0.995f) 0 else it.roundToInt())) }
            Body(stringResource(R.string.provider_shape_about))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(stringResource(R.string.provider_weights)); Text(stringResource(R.string.provider_weights_about), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Switch(checked = s.isWeighted, onCheckedChange = { set(s.copy(isWeighted = it)) }, modifier = Modifier.testTag("provider_weights"))
            }
        }
        else -> Unit
    }
}

private fun controlTitle(k: Control): Int = when (k) { Control.ROUTING -> R.string.provider_copp_kind_routing; Control.ARP -> R.string.provider_copp_kind_arp; Control.OTHER -> R.string.provider_copp_kind_other }

@Composable
internal fun Amount(value: Float, from: Float, to: Float, text: @Composable (Float) -> String, tag: String = "provider_amount", hasLabel: Boolean = true, onSet: (Float) -> Unit) {
    var now by remember(value) { mutableFloatStateOf(value) }
    if (hasLabel) Label(stringResource(R.string.provider_settings))
    Text(text(now), style = MaterialTheme.typography.bodyMedium)
    Slider(value = now.coerceIn(from, to), onValueChange = { now = it }, onValueChangeFinished = { onSet(now) }, valueRange = from..to, modifier = Modifier.testTag(tag))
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
internal fun changes(before: PacketStep?, now: PacketStep): List<String> {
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
    if (x.path.size > 1) Body(if (Streets.isCity(w, x)) metres((x.path.size - 1) * Streets.METRES) + ", " + stringResource(if (x.isPole) R.string.provider_by_poles else R.string.provider_by_ducts) else metres(com.warfarellen.netops.arena.engine.provider.Floor.metres(x.path)))
    if (x.isFlawed) Body(stringResource(R.string.provider_wire_flawed), MaterialTheme.colorScheme.error)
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
    OutlinedButton(onClick = { act.open(View.Point(p.id)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_open_rack)) }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (p.kind != PlaceKind.CLIENT) {
            if (p.parent == null) w.onMap.filter { it.id != p.id && it.kind != PlaceKind.CLIENT }.forEach { o -> OutlinedButton(onClick = { act.channel(p.id, o.id) }, modifier = Modifier.heightIn(min = 48.dp).testTag("provider_channel_${o.id}")) { Text(stringResource(R.string.provider_channel_to, o.name)) } }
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
    Head(deviceName(w, d), stringResource(chassisTitle(d.size)) + ", " + stringResource(R.string.provider_slots, d.size.slots - Provider.room(w, d).coerceAtLeast(0), d.size.slots), act.close)
    Body(stringResource(kindAbout(kind)))
    if (missing.isNotEmpty()) Body(stringResource(R.string.provider_kind_missing, missing.joinToString { AppText.get(blockTitle(it)) }), MaterialTheme.colorScheme.error)
    Gaps(live, id)
    inside.filter { it.speed > 0 }.sortedByDescending { live.report.use(it) }.take(4).forEach { b ->
        Row(Modifier.fillMaxWidth().clickable { act.showBlock(b.id) }.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(blockTitle(b.type)), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("${(live.report.use(b) * 100).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, color = loadColor(live.report.use(b), MaterialTheme.colorScheme))
        }
    }
    GrowButton(live, d, act)
    if (d.supplies < Device.SUPPLIES) OutlinedButton(onClick = { act.edit { Provider.addSupply(it, id) } }, modifier = Modifier.fillMaxWidth().testTag("provider_supply")) { Text(stringResource(R.string.provider_supply, if (w.isSite(d.place)) stringResource(R.string.provider_free) else credits(Device.SUPPLY_PRICE))) }
    Button(onClick = { act.open(View.Inside(id)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_open_inside")) { Text(stringResource(R.string.provider_open_inside)) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (inside.isNotEmpty()) {
            val name = deviceName(w, d)
            OutlinedButton(onClick = { act.save(id, name) }, modifier = Modifier.testTag("provider_to_catalogue")) { Text(stringResource(R.string.provider_save_scheme)) }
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

// -------------------------------------------------------------------- research, orders, money, city

@Composable
internal fun Growth(live: Live, act: PanelActions) {
    val w = live.world
    Text(stringResource(R.string.provider_growth_points, short(w.points)), style = MaterialTheme.typography.titleMedium)
    Branch.entries.forEach { branch ->
        Label(stringResource(branchTitle(branch)))
        Research.entries.filter { it.branch == branch }.forEach { r ->
            val isKnown = r in w.research
            val isOpen = r.before?.let { it in w.research } != false
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(researchTitle(r)), style = MaterialTheme.typography.bodyLarge, color = if (isKnown || isOpen) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline)
                    Text(if (isOpen) stringResource(researchAbout(r)) else stringResource(R.string.provider_needs_before, stringResource(researchTitle(r.before!!))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Which step of a device will change.
                    BlockType.entries.filter { it.research == r }.mapNotNull { Stage.of(it) }.distinct().takeIf { it.isNotEmpty() }?.let { l -> Text(stringResource(R.string.provider_growth_where, l.joinToString { AppText.get(stageTitle(it)) }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                }
                val lesson = Stand.about(r)
                if (isKnown) Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.provider_studied), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                    if (lesson != null && act.isOwn && lesson !in w.lessons) TextButton(onClick = { act.lesson(lesson) }, modifier = Modifier.testTag("provider_study_lesson_${r.name}")) { Text(stringResource(R.string.provider_try)) }
                }
                else if (isOpen) Button(onClick = { act.edit { Provider.study(it, r) } }, enabled = w.points >= r.cost, modifier = Modifier.testTag("provider_study_${r.name}")) { Text(stringResource(R.string.provider_points_n, r.cost.toString())) }
            }
        }
    }
}

/** What the screen knows about an order a model is writing. */
data class ProviderAiState(val isWriting: Boolean = false, val error: String? = null)

@Composable
internal fun OrderList(live: Live, act: PanelActions, onTake: (Order) -> Unit) {
    val w = live.world
    val isBusy = w.orders.any { it.place != null && it.site != null }
    Text(stringResource(R.string.provider_tasks_orders), style = MaterialTheme.typography.titleMedium)
    if (w.orders.isEmpty()) Body(stringResource(R.string.provider_orders_empty))
    w.orders.sortedByDescending { it.place != null }.forEach { o ->
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(12.dp).testTag("provider_order_${o.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(orderTitle(o) + if (o.isAi) " · " + stringResource(R.string.provider_order_ai) else "", Modifier.weight(1f).padding(end = 10.dp), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.provider_order_reward, credits(o.money), stringResource(R.string.provider_points_n, short(o.points))), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
            }
            Body(orderText(o))
            OrderGoals(live, o)
            if (o.site != null || o.hall != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (o.place == null) Button(onClick = { onTake(o) }, enabled = o.hall != null || !isBusy, modifier = Modifier.testTag("provider_take_${o.id}")) { Text(stringResource(R.string.provider_order_take)) }
                else Button(onClick = { act.showPlace(o.place!!) }, modifier = Modifier.testTag("provider_go_${o.id}")) { Text(stringResource(R.string.provider_order_go)) }
                TextButton(onClick = { act.edit { Provider.drop(it, o.id) } }) { Text(stringResource(R.string.provider_order_drop)) }
            }
            if (o.site != null && o.place == null && isBusy) Body(stringResource(R.string.provider_order_busy))
        }
    }
}

/** Asks a model to write one more order. */
@Composable
internal fun AskOrder(ai: ProviderAiState, onAsk: (String) -> Unit) {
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
    val hall = o.hall
    if (hall != null) {
        val w = live.world
        val open = o.place?.let { p -> com.warfarellen.netops.arena.engine.provider.Floor.unserved(w, p).sumOf { hall.outlets[it].seats } } ?: hall.total
        LinearProgressIndicator(progress = { (hall.total - open).toFloat() / hall.total }, modifier = Modifier.fillMaxWidth())
        Body(stringResource(R.string.provider_hall_goal, hall.total - open, hall.total) + if (o.place != null && o.deadline > 0) ", " + stringResource(R.string.provider_hall_time, ((o.deadline - w.time) / 60).toInt().coerceAtLeast(0)) else "")
        return
    }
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
    listOf(R.string.provider_money_places to m.places, R.string.provider_money_links to m.links, R.string.provider_money_exits to m.exits, R.string.provider_money_addresses to m.addresses, R.string.provider_wages to m.wages).forEach { (t, v) -> if (v > 0) Pair2(stringResource(t), "−" + credits(v)) }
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

/** How to join two points: through ducts, over poles or by a leased channel, each with its price. [path] is the way led by a finger. */
@Composable
internal fun LayPanel(live: Live, p: Panel.Lay, act: PanelActions) {
    val w = live.world
    val a = w.place(p.a) ?: return
    val b = w.place(p.b) ?: return
    val used = w.wires.filter { it.path.isNotEmpty() && Streets.isCity(w, it) }.flatMap { Streets.streets(it.path) }.toSet()
    fun way(isPole: Boolean) = p.path.takeIf { it.size > 1 } ?: Streets.way(w, Streets.of(a), Streets.of(b), isPole)
    Head(stringResource(R.string.provider_link_choose), "${a.name} → ${b.name}", act.close)
    listOf(false, true).forEach { isPole ->
        val path = way(isPole)
        val isKnown = isPole || Research.FIBRE in w.research
        val why = if (path == null) com.warfarellen.netops.arena.engine.provider.Problem.NO_DUCT else Streets.problem(w, path, isPole)
        val price = path?.let { Streets.price(w, it, isPole) } ?: 0.0
        val about = if (!isKnown) stringResource(R.string.provider_needs_research, stringResource(researchTitle(Research.FIBRE))) else if (why != null) stringResource(problemText(why)) else
            metres((path!!.size - 1) * Streets.METRES) + ", " + perSecond(Streets.rent(w, path, isPole)) + ". " + stringResource(if (isPole) R.string.provider_lay_poles_about else R.string.provider_lay_duct_about) + if (Streets.streets(path).any { it in used }) " " + stringResource(R.string.provider_lay_shared) else ""
        Item(stringResource(if (isPole) R.string.provider_lay_poles else R.string.provider_lay_duct), about, credits(price), "provider_link_${if (isPole) "POLES" else "FIBRE"}", isBad = why != null || !isKnown || w.money < price) {
            if (!isKnown) act.panel(Panel.ResearchTree) else if (path != null && why == null) { act.close(); act.edit { Provider.fibre(it, a.id, b.id, path, isPole) } }
        }
    }
    val price = Money.linkPrice(w, a.id, b.id, Link.LEASED)
    Item(stringResource(R.string.provider_leased), stringResource(R.string.provider_leased_about, credits(price), perSecond(Money.rentOf(w, a.id, b.id, Link.LEASED)), speed(Wire(0, End(0, ""), End(0, ""), Link.LEASED).speed)), credits(price), "provider_link_LEASED", isBad = w.money < price) { act.close(); act.edit { Provider.channel(it, a.id, b.id, Link.LEASED) } }
    // The player may look for another way without drawing it.
    Streets.way(w, Streets.of(a), Streets.of(b), false, used)?.takeIf { it != way(false) }?.let { o -> OutlinedButton(onClick = { act.panel(p.copy(path = o)) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_lay_other")) { Text(stringResource(R.string.provider_lay_other)) } }
    Body(stringResource(R.string.provider_lay_how))
}

/** One street: what lies under it. */
@Composable
internal fun StreetPanel(live: Live, street: Int, act: PanelActions) {
    val w = live.world
    val own = w.wires.filter { Streets.isCity(w, it) && it.path.size > 1 && street in Streets.streets(it.path) }
    Head(stringResource(R.string.provider_street), null, act.close)
    Body(stringResource(if (street in w.ducts) R.string.provider_street_own else if (Streets.hasDuct(w, street)) R.string.provider_street_public else R.string.provider_street_none))
    Pair2(stringResource(R.string.provider_street_cables), own.size.toString(), if (own.size > 1) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
    if (own.size > 1) Body(stringResource(R.string.provider_ill_shared_about))
    own.forEach { x -> Item(listOf(x.a, x.b).mapNotNull { e -> w.block(e.block)?.let { w.place(it.place)?.name } }.joinToString(" → "), stringResource(if (x.isPole) R.string.provider_by_poles else R.string.provider_by_ducts), speed(live.report.wires[x.id]?.sum() ?: 0.0), "provider_street_wire_${x.id}") { act.panel(Panel.OfWire(x.id)) } }
    if (street !in w.ducts) {
        val price = Streets.DUCT * w.city.link
        Button(onClick = { act.edit { Provider.dig(it, street) } }, enabled = w.money >= price, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_dig")) { Text(stringResource(R.string.provider_dig, credits(price))) }
        Body(stringResource(R.string.provider_dig_about))
    }
}
