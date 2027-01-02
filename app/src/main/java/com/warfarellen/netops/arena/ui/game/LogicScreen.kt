package com.warfarellen.netops.arena.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.Firm
import com.warfarellen.netops.arena.game.Live
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.conductor.Turn
import com.warfarellen.netops.arena.game.conductor.Why
import com.warfarellen.netops.arena.game.core.Block
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.core.Pin
import com.warfarellen.netops.arena.game.core.Queue
import com.warfarellen.netops.arena.game.core.Setup
import com.warfarellen.netops.arena.game.core.Static
import com.warfarellen.netops.arena.game.core.Tech
import com.warfarellen.netops.arena.game.core.Threat
import com.warfarellen.netops.arena.game.core.Use
import com.warfarellen.netops.arena.game.scheme.Device
import com.warfarellen.netops.arena.game.scheme.Drawing

/** The tab "Logic": the canvas and, over its lower part, what is chosen or what is wrong. */
@Composable
internal fun LogicTab(firm: Firm, live: Live, desk: Desk, camera: Camera, modifier: Modifier = Modifier) {
    val g = live.game
    val trouble = live.look.troubles.firstOrNull().takeIf { live.practice == null }
    val actions = remember(firm, desk) {
        object : LogicActions {
            override fun pick(p: Pick?) { desk.pick = p }
            override fun join(a: Pin, b: Pin) { firm.launch { Play.join(it, a, b) } }
            override fun cable(a: Int, b: Int) {
                // A cord in one rack is joined at once, a cable along the streets is agreed first.
                val now = firm.live.value?.game ?: return
                val r = Play.route(now, a, b)
                if (r.streets.isEmpty() && !Play.hasChoice(now, a, b)) firm.launch { Play.connect(it, a, b) } else desk.sheet = Sheet.Cable(a, b)
            }
            override fun move(block: Int, x: Float, y: Float) { firm.launch { Play.move(it, block, x, y) } }
            override fun moveDevice(device: Int, x: Float, y: Float) { firm.launch { Play.moveDevice(it, device, x, y) } }
        }
    }
    Box(modifier.fillMaxSize()) {
        LogicCanvas(live, camera, desk.pick, desk.toShow, { desk.toShow = null }, if (desk.sheet == Sheet.Solve) trouble?.at ?: trouble?.home else null, actions)
        Row(Modifier.align(Alignment.TopEnd).padding(8.dp), Arrangement.spacedBy(6.dp)) {
            if (live.canUndo) Pill("↶", false, Modifier.testTag("game_undo"), size = 24) { firm.async { undo() } }
            if (live.canRedo) Pill("↷", false, Modifier.testTag("game_redo"), size = 24) { firm.async { redo() } }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().heightIn(max = 330.dp).padding(8.dp)) {
            val p = desk.pick
            val block = if (p?.kind == Pick.Kind.BLOCK) g.scheme.block(p.id) else null
            val device = if (p?.kind == Pick.Kind.DEVICE) g.scheme.device(p.id) else null
            when {
                block != null -> BlockCard(firm, live, desk, block)
                device != null -> DeviceCard(firm, live, desk, device)
                p?.kind == Pick.Kind.CABLE -> CableCard(firm, live, desk, p.id)
                p?.kind == Pick.Kind.LINE -> LineCard(firm, live, p.id)
                live.practice != null -> Unit
                trouble != null -> Panel(tone = Tone.BAD, modifier = Modifier.testTag("game_trouble")) {
                    val (head, why) = BlockWords.of(live, trouble)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) { Text(head, style = skin.text(14, FontWeight.Bold, skin.bad)); Small(why, tone = Tone.PLAIN) }
                        Push(stringResource(R.string.game_solve), Modifier.testTag("game_solve"), PushKind.BAD) { desk.sheet = Sheet.Solve }
                    }
                }
            }
        }
    }
}

/** A card of a chosen thing: what it is, how it does, what can be done. Long ones scroll. */
@Composable
internal fun PickCard(title: String, value: String? = null, tone: Tone = Tone.SUB, tag: String = "game_card", content: @Composable () -> Unit) = Panel(Modifier.testTag(tag)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Title(title, Modifier.weight(1f)); if (value != null) Text(value, style = skin.text(14, FontWeight.Bold, skin.of(tone))) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun Flow(content: @Composable () -> Unit) = FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { content() }

@Composable
internal fun Toggle(text: String, isOn: Boolean, isEnabled: Boolean = true, tag: String = "game_toggle", onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Body(text, Modifier.weight(1f)); Switch(isOn, onChange, Modifier.testTag(tag), enabled = isEnabled)
}

@Composable
private fun BlockCard(firm: Firm, live: Live, desk: Desk, b: Block) {
    val g = live.game; val s = g.scheme
    val state = BlockWords.state(live, b)
    fun set(f: (Setup) -> Setup) = firm.launch { x -> x.scheme.block(b.id)?.let { Play.set(x, b.id, f(it.setup)) } ?: Turn(x, Why.GONE) }
    PickCard(Words.of(g, b), state.text, state.tone) {
        if (b.part != Part.HOME) Small(if (b.part == Part.NEIGHBOUR) g.peering.deal(b.id)?.let { Words.about(it.partner) }.orEmpty() else Words.about(b.part))
        b.device?.let { d -> Drawing.lacks(s, d).filter { it.block == b.id } }.orEmpty().forEach { l ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Body("⚠ " + BlockWords.of(live, l), Modifier.weight(1f), Tone.WARN)
                l.part?.let { p -> Push(stringResource(R.string.game_place_it, Words.price(p.price.toDouble())), Modifier.testTag("game_place_${p.name}")) { firm.launch { Play.addBlock(it, p, b.device!!, isInserted = true) } } }
            }
        }
        when (b.part) {
            Part.HOME -> HomePart(live, desk, b)
            Part.NEIGHBOUR -> NeighbourPart(firm, live, b)
            Part.PORTS -> { BlockWords.details(live, b).forEach { Small(it.first, tone = Tone.PLAIN) }; Toggle(stringResource(R.string.game_join_ports), b.setup.isJoined, Tech.BUNDLE in g.people.techs, "game_bundle") { on -> set { it.copy(isJoined = on) } }; if (Tech.BUNDLE !in g.people.techs) Small(stringResource(R.string.game_join_ports_later)) }
            Part.VLAN -> Flow { (listOf(1) + s.blocks.filter { it.part == Part.HOME }.map { it.vlan } + b.setup.vlans).distinct().sorted().forEach { v -> Pill(stringResource(R.string.game_network, v), v in b.setup.vlans, Modifier.testTag("game_vlan_$v")) { set { it.copy(vlans = if (v in it.vlans) it.vlans - v else it.vlans + v) } } } }
            Part.ROUTES -> RoutesPart(firm, live, b)
            Part.ACL -> Flow { Threat.entries.forEach { t -> Pill(Words.of(t), t in b.setup.denies, Modifier.testTag("game_deny_${t.name}")) { set { it.copy(denies = if (t in it.denies) it.denies - t else it.denies + t) } } } }
            Part.LIMITER -> { Small(stringResource(R.string.game_limit_text)); Flow { listOf(25, 50, 100, 200).forEach { v -> Pill(Words.speed(v.toDouble()), b.setup.limit == v, Modifier.testTag("game_limit_$v")) { set { it.copy(limit = v) } } } } }
            Part.SCHEDULER -> { QueueBars(live, b); Flow { Pill(stringResource(R.string.game_strict), b.setup.isStrict) { set { it.copy(isStrict = true) } }; Pill(stringResource(R.string.game_weights), !b.setup.isStrict) { set { it.copy(isStrict = false) } } } }
            Part.MMU -> QueueBars(live, b)
            Part.BGP -> BlockWords.session(live, b).forEach { (t, ok) -> Body((if (ok) "✓ " else "✗ ") + t, tone = if (ok) Tone.GOOD else Tone.WARN) }
            else -> BlockWords.details(live, b).forEach { Small(it.first, tone = Tone.PLAIN) }
        }
        if (b.device != null) Buttons {
            if (Play.canRaise(b)) Push(stringResource(R.string.game_raise, Words.price(Play.raisePrice(b).toDouble())), Modifier.weight(1f).testTag("game_raise"), PushKind.QUIET) { firm.launch { Play.raise(it, b.id) } }
            if (b.part != Part.PORTS) Push(stringResource(R.string.game_remove), Modifier.weight(1f).testTag("game_remove"), PushKind.QUIET) { firm.launch { Play.removeBlock(it, b.id) } }
        }
        if (b.part.hasJacks) Push(stringResource(R.string.game_plug), Modifier.fillMaxWidth().testTag("game_plug")) { desk.sheet = Sheet.Plug(b.id) }
    }
}

@Composable
private fun HomePart(live: Live, desk: Desk, b: Block) {
    val r = live.look.report.homes[b.id]
    val client = live.game.economy.client(b.ref ?: 0)
    if (client != null) Fact(stringResource(if (client.isBusiness) R.string.game_pays_day else R.string.game_subscribers), if (client.isBusiness) Words.money(client.fee) else stringResource(R.string.game_of, client.people, live.game.city.building(b.ref)?.seats ?: 0))
    Use.entries.forEach { u -> r?.uses?.get(u)?.let { got -> val q = got.quality(u); Fact(Words.of(u), if (q >= 0.97) "✓" else Words.percent(q) + (got.stop?.let { ", " + Words.of(it) } ?: ""), if (q >= 0.97) Tone.GOOD else if (q > 0.7) Tone.WARN else Tone.BAD) } }
    if (live.practice == null && b.ref != null) Push(stringResource(R.string.game_open_building), Modifier.fillMaxWidth(), PushKind.QUIET) { desk.building = b.ref; desk.room = null; desk.tab = Tab.PHYSICS }
}

@Composable
private fun NeighbourPart(firm: Firm, live: Live, b: Block) {
    val g = live.game
    val d = g.peering.deal(b.id) ?: return
    Fact(stringResource(R.string.game_knows), BlockWords.uses(d.partner.knows))
    if (live.practice == null) {
        Fact(stringResource(R.string.game_bill), Words.price(d.bill), modifier = Modifier.testTag("game_bill"))
        Small(stringResource(R.string.game_bill_text, Words.price(d.partner.daily.toDouble()), "%.2f".format(d.partner.perMbps), Words.speed(d.peak)))
        Flow { d.partner.sizes.forEach { v -> Pill(Words.speed(v.toDouble()), v == d.mbps, Modifier.testTag("game_mbps_$v")) { firm.launch { Play.resize(it, d.id, v) } } } }
    }
    Buttons {
        Push(stringResource(R.string.game_probe), Modifier.weight(1f).testTag("game_probe"), PushKind.QUIET, d.isUp(g.time)) { firm.probe(d.id) }
        if (live.practice == null) Push(stringResource(R.string.game_end_deal), Modifier.weight(1f), PushKind.QUIET) { firm.launch { Play.end(it, d.id) } }
    }
    Small(stringResource(R.string.game_probe_text))
}

/** The table of routes: what the player has written, and what has been learned from others. */
@Composable
private fun RoutesPart(firm: Firm, live: Live, b: Block) {
    val g = live.game; val s = g.scheme
    var isAdding by rememberSaveable(b.id) { mutableStateOf(false) }
    var use by rememberSaveable(b.id) { mutableStateOf<Use?>(null) }
    fun set(f: (Setup) -> Setup) = firm.launch { x -> x.scheme.block(b.id)?.let { Play.set(x, b.id, f(it.setup)) } ?: Turn(x, Why.GONE) }
    val rows = live.look.routes[b.device].orEmpty().sortedBy { it.rank }
    if (rows.isEmpty()) Body(stringResource(R.string.game_routes_empty), tone = Tone.WARN)
    rows.filter { it.from != com.warfarellen.netops.arena.game.peering.Route.Source.STATIC }.forEach { r -> Fact("${BlockWords.uses(r.uses)} → ${BlockWords.via(live, r.via)}", BlockWords.source(r), Tone.GOOD) }
    b.setup.statics.forEachIndexed { i, x ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Body("${x.use?.let { Words.of(it).lowercase() } ?: stringResource(R.string.game_route_all)} → ${BlockWords.via(live, x.via)}", Modifier.weight(1f)); Small(stringResource(R.string.game_source_static))
            if (i > 0) Pill("↑", false) { set { o -> o.copy(statics = o.statics.toMutableList().also { l -> if (i < l.size) { val t = l[i]; l[i] = l[i - 1]; l[i - 1] = t } }) } }
            Pill("✕", false, Modifier.testTag("game_route_del_$i")) { set { o -> o.copy(statics = o.statics - x) } }
        }
    }
    val near = s.blocks.filter { it.part == Part.NEIGHBOUR || it.part == Part.ROUTES && it.id != b.id }
    if (!isAdding) Push(stringResource(R.string.game_route_add), Modifier.fillMaxWidth().testTag("game_route_add"), PushKind.QUIET, near.isNotEmpty()) { isAdding = true }
    else {
        Small(stringResource(R.string.game_route_what)); Flow { Pill(stringResource(R.string.game_route_all), use == null) { use = null }; Use.entries.forEach { u -> Pill(Words.of(u), use == u) { use = u } } }
        Small(stringResource(R.string.game_route_where)); Flow { near.forEach { n -> Pill(BlockWords.via(live, n.id), false, Modifier.testTag("game_route_${n.id}")) { set { o -> Static(n.id, use).let { r -> if (r in o.statics) o else o.copy(statics = o.statics + r) } }; isAdding = false } } }
    }
    if (live.look.sessions.count { x -> s.block(x.block)?.device == b.device } > 1) { Small(stringResource(R.string.game_prefer)); Flow { live.look.sessions.filter { x -> s.block(x.block)?.device == b.device }.mapNotNull { it.peer }.forEach { p -> Pill(BlockWords.via(live, p), b.setup.prefers.firstOrNull() == p) { set { o -> o.copy(prefers = listOf(p) + (o.prefers - p)) } } } } }
    Toggle(stringResource(R.string.game_balance), b.setup.isJoined, Tech.BALANCE in g.people.techs, "game_balance") { on -> set { it.copy(isJoined = on) } }
}

/** Three queues of every port with what waits in them and what did not get through. */
@Composable
internal fun QueueBars(live: Live, b: Block) {
    val s = live.game.scheme
    val mmu = s.part(b.device ?: return, Part.MMU)?.id
    val ports = live.look.report.ports.filterKeys { it.first == mmu }.entries.sortedByDescending { it.value.load }.take(4)
    if (ports.isEmpty()) Body(stringResource(R.string.game_queues_empty), tone = Tone.SUB)
    ports.forEach { (key, p) ->
        val to = s.cables.firstOrNull { it.id == key.second }?.let { c -> BlockWords.via(live, if (s.block(c.a)?.device == b.device) c.b else c.a) }.orEmpty()
        Fact(stringResource(R.string.game_port_to, to), stringResource(R.string.game_mbps_of, Words.number(p.wants.sum()), Words.number(p.capacity)), toneOf(p.load))
        Queue.entries.forEach { q ->
            val want = p.wants[q.ordinal]
            val lost = if (want <= 0) 0.0 else 1 - p.passes[q.ordinal] / want
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Small(Words.queues[q.ordinal], Modifier.weight(0.32f)); Gauge(want / p.capacity.coerceAtLeast(1.0), Modifier.weight(0.38f), if (lost > 0.03) Tone.BAD else Tone.GOOD)
                Small(if (lost > 0.03) stringResource(R.string.game_lost, Words.percent(lost)) else stringResource(R.string.game_delay, p.delay[q.ordinal].toInt()), Modifier.weight(0.3f), if (lost > 0.03) Tone.BAD else Tone.SUB)
            }
        }
    }
}

@Composable
private fun DeviceCard(firm: Firm, live: Live, desk: Desk, d: Device) {
    val g = live.game; val s = g.scheme
    val item = g.plant.ofDevice(d.id)
    val lacks = Drawing.lacks(s, d.id)
    var isNaming by remember(d.id) { mutableStateOf(false) }
    PickCard(Words.of(d), stringResource(R.string.game_ports_used, s.totalPorts(d.id) - s.freePorts(d.id), s.totalPorts(d.id))) {
        if (item != null) Fact(stringResource(R.string.game_condition), if (item.isBroken) stringResource(R.string.game_broken) else "${item.condition.toInt()}%", if (item.isBroken || item.condition < 30) Tone.BAD else if (item.condition < 60) Tone.WARN else Tone.GOOD)
        lacks.take(4).forEach { l -> Body("⚠ " + Words.of(s.block(l.block)!!.part) + ": " + BlockWords.of(live, l), tone = Tone.WARN) }
        if (isNaming) {
            var name by remember { mutableStateOf(d.name) }
            OutlinedTextField(name, { name = it.take(30) }, Modifier.fillMaxWidth().testTag("game_name"), singleLine = true, label = { Text(stringResource(R.string.game_name)) })
            Buttons { Push(stringResource(R.string.game_rename), Modifier.weight(1f)) { firm.launch { Play.rename(it, d.id, name) }; isNaming = false }; if (lacks.isEmpty() && name.isNotBlank()) Push(stringResource(R.string.game_save_scheme), Modifier.weight(1f), PushKind.QUIET) { firm.launch { Play.save(it, d.id, name) }; isNaming = false } }
        }
        Buttons {
            Push(stringResource(R.string.game_inside), Modifier.weight(1f).testTag("game_inside")) { desk.toShow = Pick(Pick.Kind.DEVICE, d.id) }
            Push(stringResource(R.string.game_add_block), Modifier.weight(1f).testTag("game_device_blocks"), PushKind.QUIET) { desk.sheet = Sheet.Blocks(d.id) }
        }
        Buttons {
            s.part(d.id, Part.PORTS)?.let { p -> Push(stringResource(R.string.game_plug), Modifier.weight(1f).testTag("game_plug"), PushKind.QUIET) { desk.sheet = Sheet.Plug(p.id) } }
            if (item?.room != null) Push(stringResource(R.string.game_in_rack), Modifier.weight(1f).testTag("game_in_rack"), PushKind.QUIET) { desk.turnTo(Tab.PHYSICS, g) }
            if (!isNaming) Push(stringResource(R.string.game_name), Modifier.weight(1f), PushKind.QUIET) { isNaming = true }
        }
    }
}

@Composable
internal fun CableCard(firm: Firm, live: Live, desk: Desk, id: Int) {
    val g = live.game; val s = g.scheme
    val c = s.cables.firstOrNull { it.id == id } ?: return
    val lay = g.plant.lay(id)
    val speed = live.look.report.cables[id]?.let { maxOf(it.first, it.second) } ?: 0.0
    val title = "${BlockWords.via(live, c.a)} — ${BlockWords.via(live, c.b)}"
    val state = when { lay?.isReady == false -> stringResource(R.string.game_cable_waits) to Tone.WARN; lay?.isTorn == true -> stringResource(R.string.game_cable_torn) to Tone.BAD; lay?.isFound == true && lay.loss > 0 -> stringResource(R.string.game_cable_bad) to Tone.BAD; else -> Words.speed(speed) to Tone.GOOD }
    PickCard(title, state.first, state.second) {
        Fact(stringResource(R.string.game_cable_ports), stringResource(R.string.game_cable_lanes, c.ports, Words.speed(c.speed.toDouble())))
        if (lay != null) {
            Fact(stringResource(R.string.game_cable_kind), stringResource(R.string.game_cable_length, Words.reels[lay.reel.ordinal], lay.meters))
            if (lay.streets.isNotEmpty()) { Fact(stringResource(R.string.game_cable_way), stringResource(if (lay.isDuct) R.string.game_duct else R.string.game_poles)); Small(lay.streets.map { Words.street(g.city.map.street(it).name) }.distinct().joinToString(", ")) }
            else if (live.practice == null) Fact(stringResource(R.string.game_cable_hangs), stringResource(if (lay.isTidy) R.string.game_tidy_yes else R.string.game_tidy_no), if (lay.isTidy) Tone.GOOD else Tone.WARN)
            WorkLine(live, lay.cable)
        }
        Buttons {
            if (lay != null && live.practice == null && lay.isReady) {
                if (lay.isTorn || lay.isFound && lay.loss > 0) Push(stringResource(R.string.game_repair, Words.price(Play.repairPrice(g, id).toDouble())), Modifier.weight(1f).testTag("game_repair")) { firm.launch { Play.repair(it, id) } }
                else Push(stringResource(R.string.game_inspect), Modifier.weight(1f).testTag("game_inspect"), PushKind.QUIET) { firm.launch { Play.inspect(it, id) } }
            }
            if (listOf(c.a, c.b).any { s.block(it)?.part == Part.HOME } && Play.route(g, c.a, c.b).lanes > 0) Push(stringResource(R.string.game_widen), Modifier.weight(1f).testTag("game_widen"), PushKind.QUIET) { firm.launch { Play.widen(it, id) } }
            Push(stringResource(R.string.game_disconnect), Modifier.weight(1f).testTag("game_disconnect"), PushKind.QUIET) { firm.launch { Play.disconnect(it, id) }; desk.pick = null }
        }
    }
}

/** Who does the work on a thing and how long it takes, or that nobody has time for it. */
@Composable
internal fun WorkLine(live: Live, target: Int) {
    val g = live.game
    val w = g.people.works.firstOrNull { it.target == target || it.target == -target } ?: return
    Body(Words.of(w.kind) + ": " + when (w.worker) { null -> stringResource(R.string.game_work_waits); else -> stringResource(R.string.game_work_goes, g.people.worker(w.worker)?.let { Words.face(it.face) } ?: stringResource(R.string.game_you), Words.left(w.doneAt - g.time)) }, tone = Tone.ACCENT)
}

@Composable
private fun LineCard(firm: Firm, live: Live, id: Int) {
    val s = live.game.scheme
    val l = s.lines.firstOrNull { it.id == id } ?: return
    val (a, b) = (s.block(l.from.block) ?: return) to (s.block(l.to.block) ?: return)
    PickCard("${Words.of(live.game, a)} → ${Words.of(live.game, b)}") {
        Small("${Words.socket(l.from.socket)} → ${Words.socket(l.to.socket)}: ${a.part.socket(l.from.socket)?.signal?.let(Words::of).orEmpty()}")
        Push(stringResource(R.string.game_cut), Modifier.fillMaxWidth().testTag("game_cut"), PushKind.QUIET) { firm.launch { Play.cut(it, id) } }
    }
}
