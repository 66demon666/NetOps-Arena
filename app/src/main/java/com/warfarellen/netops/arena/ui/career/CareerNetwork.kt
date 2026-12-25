package com.warfarellen.netops.arena.ui.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.FaultKind
import com.warfarellen.netops.arena.engine.career.Lab
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.NetChange
import com.warfarellen.netops.arena.engine.career.NetView
import com.warfarellen.netops.arena.engine.career.NodeKind
import com.warfarellen.netops.arena.engine.career.Tool
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

/** The network of the company in three views: the map with its troubles, the traffic, the equipment. */
@Composable
internal fun NetworkPage(state: CareerState, game: CareerGame, tab: Int, onTab: (Int) -> Unit, onRebuild: () -> Unit, onOpenEvent: (Int) -> Unit, onOpenEntry: (Int) -> Unit) {
    var isSending by remember { mutableStateOf(false) }
    fun run(step: suspend CareerGame.() -> LogEntry?) { if (!isSending) { isSending = true; game.launch { val entry = step(); isSending = false; entry?.let { onOpenEntry(it.id) } } } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.gutter(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.career_net_map, R.string.career_net_flows, R.string.career_net_devices).forEachIndexed { i, name ->
                FilterChip(selected = tab == i, onClick = { onTab(i) }, label = { Text(stringResource(name)) }, modifier = Modifier.testTag("career_net_tab_$i"))
            }
        }
        when (tab) {
            0 -> MapTab(state, game, !isSending, ::run, onRebuild, onOpenEvent)
            1 -> TrafficTab(state, game, !isSending) { change, title -> run { tune(change, title); null } }
            else -> DevicesTab(state, game, !isSending, ::run)
        }
    }
}

@Composable
private fun MapTab(state: CareerState, game: CareerGame, isEnabled: Boolean, run: (suspend CareerGame.() -> LogEntry?) -> Unit, onRebuild: () -> Unit, onOpenEvent: (Int) -> Unit) {
    val engine = game.engine
    val view = remember(state) { NetView.of(state, state.net) }
    val cureTitle = stringResource(R.string.career_cure_title)
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_net"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(state.faults.filter { f -> state.open.any { it.uid == f.ticket } }, key = { "fault_${it.ticket}" }) { f ->
            val open = state.open.first { it.uid == f.ticket }
            PlainCard(accent = MaterialTheme.colorScheme.error, onClick = { onOpenEvent(open.uid) }, modifier = Modifier.testTag("career_ticket_${open.uid}")) {
                Text(engine.text(state, engine.event(state, open)?.title.orEmpty(), open.who, open.uid), style = MaterialTheme.typography.titleSmall)
            }
        }
        item { NetMap(state, state.net) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val down = state.entities.filter { !it.isUp }
                if (down.isNotEmpty()) InfoNote(stringResource(R.string.career_net_down, down.joinToString(", ") { it.name }), accent = MaterialTheme.colorScheme.error)
                val cut = view.cutOff()
                if (cut.isNotEmpty()) InfoNote(stringResource(R.string.career_cut_off, cut.joinToString(", ") { view.name(it) }), accent = MaterialTheme.colorScheme.error)
                if (view.hasLoop()) InfoNote(stringResource(R.string.career_loop), accent = MaterialTheme.colorScheme.error)
                if (state.isRunning) Button(onClick = onRebuild, modifier = Modifier.fillMaxWidth().testTag("career_rebuild")) { Text(stringResource(R.string.career_rebuild)) }
            }
        }
        if (state.infected.isNotEmpty()) item {
            PlainCard(accent = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("career_infected")) {
                Text(stringResource(R.string.career_infected, state.infected.joinToString(", ") { view.name(it) }), style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.career_infected_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.isRunning) Button(onClick = { run { cure(cureTitle) } }, enabled = isEnabled && engine.canCure(state), modifier = Modifier.testTag("career_cure")) { Text(stringResource(R.string.career_cure, engine.cureHours(state))) }
                if (state.isRunning && !engine.canCure(state)) Text(stringResource(R.string.career_no_energy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        item { WeakSpots(state, game) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun WeakSpots(state: CareerState, game: CareerGame) {
    val weak = remember(state) { game.engine.weakSpots(state).take(4) }
    val exposed = remember(state) { game.engine.exposed(state) }
    PlainCard(Modifier.testTag("career_weak")) {
        Text(stringResource(R.string.career_weak), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (weak.isEmpty() && exposed.isEmpty()) Text(stringResource(R.string.career_weak_none), style = MaterialTheme.typography.bodyMedium, color = successColor())
        weak.forEach { w ->
            Column {
                Text(stringResource(R.string.career_weak_if, w.name), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.career_weak_cut, w.cut.joinToString(", ")), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (exposed.isNotEmpty()) Column {
            Text(stringResource(R.string.career_weak_virus), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.career_weak_reach, exposed.joinToString(", ")), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Load of every cable in the busy hour and the ways to make room. */
@Composable
private fun TrafficTab(state: CareerState, game: CareerGame, isEnabled: Boolean, onTune: (NetChange, String) -> Unit) {
    val engine = game.engine
    val lab = remember(state.entities, state.net, state.day, state.faults) { Lab(state) }
    val title = stringResource(R.string.career_tune_title)
    val internet = state.of(EntityKind.LINK).filter { "internet" in it.ends }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_traffic"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.career_flow_note)) }
        item { HoursNote(state, 1) }
        if (internet.size > 1) item {
            PlainCard { Toggle(stringResource(R.string.career_split), state.net.isSplit, "career_split") { if (isEnabled && engine.canTune(state, NetChange.Split(it))) onTune(NetChange.Split(it), title) } }
        }
        items(lab.flows.entries.sortedByDescending { it.value.percent }, key = { it.key }) { (id, flow) ->
            PlainCard(accent = if (flow.isFull) MaterialTheme.colorScheme.error else null, modifier = Modifier.testTag("career_flow_$id")) {
                Meter(lab.nameOf(id), flow.percent.coerceAtMost(999), isGoodWhenLow = true)
                Text(
                    stringResource(if (flow.isFull) R.string.career_flow_full else R.string.career_flow, flow.used, flow.capacity), style = MaterialTheme.typography.bodyMedium,
                    color = if (flow.isFull) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                val isWide = id in state.net.wide
                val isProvider = '-' !in id
                val change = NetChange.Wide(id, !isWide)
                // Only what is getting tight needs a decision; the rest stays a line of numbers.
                if (state.isRunning && (flow.percent >= 60 || isProvider)) when {
                    isWide && !isProvider -> Unit
                    isWide -> OutlinedButton(onClick = { onTune(change, title) }, enabled = isEnabled && engine.canTune(state, change)) { Text(stringResource(R.string.career_narrow_link)) }
                    !isProvider && state.net.with(change, state).within(state) == state.net -> Text(stringResource(R.string.career_wide_not), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> OutlinedButton(onClick = { onTune(change, title) }, enabled = isEnabled && engine.canTune(state, change), modifier = Modifier.testTag("career_wide_$id")) {
                        Text(stringResource(if (isProvider) R.string.career_wide_link else R.string.career_wide_cable, engine.priceOf(change)))
                    }
                }
            }
        }
        item {
            PlainCard {
                Text(stringResource(R.string.career_limits, Lab.LIMIT), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.career_limits_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val view = remember(state) { NetView.of(state, state.net) }
                view.nodes.filter { it.kind == NodeKind.PLACE }.forEach { n ->
                    Toggle(view.name(n.id), n.id in state.net.limited, "career_limit_${n.id}") { if (isEnabled && engine.canTune(state, NetChange.Limit(n.id, it))) onTune(NetChange.Limit(n.id, it), title) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun DevicesTab(state: CareerState, game: CareerGame, isEnabled: Boolean, run: (suspend CareerGame.() -> LogEntry?) -> Unit) {
    val engine = game.engine
    EntityList(state.of(EntityKind.DEVICE) + state.of(EntityKind.LINK), Modifier.testTag("career_devices")) { e ->
        val isDevice = e.kind == EntityKind.DEVICE
        val careTitle = stringResource(if (isDevice) R.string.career_care_device else R.string.career_care_link, e.name)
        val orderTitle = stringResource(R.string.career_order_title, e.name)
        val order = state.orders.firstOrNull { it.target == e.id }
        if (order != null) Text(stringResource(R.string.career_order_waits, dateTime(game.wallOf(state, order.at))), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary)
        if (state.isRunning) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (engine.canCare(state, e.id)) OutlinedButton(onClick = { run { care(e.id, careTitle) } }, enabled = isEnabled && engine.hasHours(state, engine.careHours(state, e)), modifier = Modifier.testTag("career_care_${e.id}")) {
                Text(stringResource(if (isDevice) R.string.career_care else R.string.career_press, engine.careHours(state, e)))
            }
            if (isDevice && order == null) OutlinedButton(onClick = { run { order(e.id, orderTitle) } }, enabled = isEnabled && engine.canOrder(state, e.id), modifier = Modifier.testTag("career_order_${e.id}")) {
                Text(stringResource(R.string.career_order, engine.orderPrice(state)))
            }
        }
        if (engine.canCare(state, e.id)) HoursNote(state, engine.careHours(state, e))
    }
}

private fun toolName(tool: Tool): Int = when (tool) {
    Tool.ADDRESS -> R.string.career_tool_address
    Tool.PING -> R.string.career_tool_ping
    Tool.PING_BIG -> R.string.career_tool_ping_big
    Tool.TRACE -> R.string.career_tool_trace
    Tool.NAMES -> R.string.career_tool_names
    Tool.ARP -> R.string.career_tool_arp
    Tool.PORTS -> R.string.career_tool_ports
    Tool.SERVICES -> R.string.career_tool_services
}

/** The search for a hidden breakdown: instruments, their readings and one repair the player has to be sure of. */
@Composable
internal fun ColumnScope.FaultPage(state: CareerState, game: CareerGame, wall: Long, uid: Int, choice: Int, onDone: (LogEntry) -> Unit) {
    val engine = game.engine
    val open = state.open.firstOrNull { it.uid == uid } ?: return
    val fault = engine.fault(state, uid) ?: return
    val event = engine.event(state, open) ?: return
    val lab = remember(state.entities, state.net, state.faults, state.day) { Lab(state) }
    var tool by rememberSaveable(uid) { mutableStateOf(Tool.PING) }
    var from by rememberSaveable(uid) { mutableStateOf(fault.who) }
    var to by rememberSaveable(uid) { mutableStateOf("internet") }
    var kind by rememberSaveable(uid) { mutableStateOf<FaultKind?>(null) }
    var at by rememberSaveable(uid) { mutableStateOf("") }
    var isSending by remember(uid) { mutableStateOf(false) }
    val sources = lab.sources(tool)
    val targets = lab.targets(tool)
    val source = from.takeIf { it in sources } ?: sources.firstOrNull()
    val target = to.takeIf { it in targets } ?: targets.firstOrNull()
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_fault"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard {
                Text(deadlineText(state, game, open, wall), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(engine.text(state, event.text, open.who, uid), style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (open.tries > 0) {
            item { InfoNote(stringResource(R.string.career_fault_wrong), accent = MaterialTheme.colorScheme.error) }
            engine.work(event.choices[choice])?.let { w -> item { InfoNote(stringResource(R.string.career_hint, w.hint), icon = Icons.Rounded.Lightbulb) } }
        }
        item(key = "map") { NetMap(state, state.net, source, onSelect = { from = it }) }
        item(key = "tools") {
            PlainCard {
                FilterDropdown(stringResource(R.string.career_fault_tool), Tool.entries.map { stringResource(toolName(it)) }, tool.ordinal, { tool = Tool.entries[it] }, tag = "career_tool", tags = Tool.entries.map { "career_tool_${it.name}" })
                FilterDropdown(stringResource(R.string.career_fault_from), sources.map(lab::nameOf), sources.indexOf(source), { from = sources[it] }, tag = "career_from", tags = sources.map { "career_from_$it" })
                if (targets.isNotEmpty()) FilterDropdown(stringResource(R.string.career_fault_to), targets.map(lab::nameOf), targets.indexOf(target), { to = targets[it] }, tag = "career_to", tags = targets.map { "career_to_$it" })
                Button(
                    onClick = { isSending = true; game.launch { look(uid, tool, source.orEmpty(), target); isSending = false } }, enabled = !isSending && source != null && engine.canLook(state),
                    modifier = Modifier.fillMaxWidth().testTag("career_look")
                ) { Text(stringResource(R.string.career_fault_look)) }
                if (!engine.canLook(state)) Text(stringResource(R.string.career_no_energy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.career_fault_cost, fault.checks), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (fault.readings.isNotEmpty()) item { SectionTitle(stringResource(R.string.career_fault_notes)) }
        items(fault.readings, key = { it.title }) { r ->
            PlainCard(Modifier.testTag("career_reading")) {
                Text(r.title, style = MaterialTheme.typography.titleSmall)
                Text(r.lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall, fontFamily = JetBrainsMonoFontFamily)
            }
        }
        item(key = "fix") {
            PlainCard(Modifier.testTag("career_fix")) {
                Text(stringResource(R.string.career_fault_fix), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val kinds = FaultKind.entries.filter { lab.points(it).isNotEmpty() }
                FilterDropdown(stringResource(R.string.career_fault_action), kinds.map { it.fix }, kinds.indexOf(kind), { kind = kinds[it]; at = lab.points(kinds[it]).singleOrNull().orEmpty() }, tag = "career_action", tags = kinds.map { "career_action_${it.name}" })
                val points = kind?.let(lab::points).orEmpty()
                if (points.size > 1) FilterDropdown(stringResource(R.string.career_fault_where), points.map(lab::nameOf), points.indexOf(at), { at = points[it] }, tag = "career_where", tags = points.map { "career_where_$it" })
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        val chosen = kind?.takeIf { at in lab.points(it) }
        Button(
            onClick = { chosen?.let { k -> isSending = true; game.launch { val entry = repair(uid, choice, k, at); isSending = false; if (entry != null) onDone(entry) else { kind = null; at = "" } } } },
            enabled = !isSending && chosen != null && engine.block(state, event.choices[choice]) == null, modifier = Modifier.weight(1f).testTag("career_repair")
        ) { Text(stringResource(R.string.career_fault_apply)) }
    }
}
