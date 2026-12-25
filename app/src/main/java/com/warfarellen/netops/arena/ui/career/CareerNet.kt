package com.warfarellen.netops.arena.ui.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.Flow
import com.warfarellen.netops.arena.engine.career.Goal
import com.warfarellen.netops.arena.engine.career.Lab
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Net
import com.warfarellen.netops.arena.engine.career.NetChange
import com.warfarellen.netops.arena.engine.career.NetView
import com.warfarellen.netops.arena.engine.career.NodeKind
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.InteractiveTopologyCanvas
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.rememberTopologyLayout
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor
import org.json.JSONObject

/** Less loaded cables stay without a number, so that the map is readable. */
private const val SHOWN_LOAD = 40

/** The rules of the map live in [NetView]; this is only its picture for the shared canvas. */
private fun NetView.graph(title: String, positions: Map<String, Pair<Float, Float>>, flows: Map<String, Flow>): TopologyGraph = TopologyGraph(
    id = "career", title = title, nodes = nodes.map { n ->
        val (x, y) = positions[n.id] ?: (n.x to n.y)
        TopologyNodeSpec(
            n.id, n.name, x = x, y = y, status = if (isUp(n.id)) HopStatus.OK else HopStatus.FAIL,
            type = when (n.kind) {
                NodeKind.CLOUD -> TopologyNodeType.CLOUD; NodeKind.ROUTER -> TopologyNodeType.ROUTER; NodeKind.SWITCH -> TopologyNodeType.SWITCH
                NodeKind.SERVER -> TopologyNodeType.SERVER; NodeKind.PLACE -> TopologyNodeType.CLIENT
            },
            config = TopologyDeviceConfig(
                vlanId = net.vlan(n.id).takeIf { n.hasVlan }, adminUp = isUp(n.id), customSettings = if (n.id in net.stp) mapOf("STP" to "on") else emptyMap()
            )
        )
    },
    links = links.map { TopologyLinkSpec(it.id, it.a, it.b, label = flows[it.id]?.percent?.takeIf { p -> p >= SHOWN_LOAD }?.let { p -> "$p%" }.orEmpty(), status = if (it.isUp && isUp(it.a) && isUp(it.b)) TopologyLinkStatus.UP else TopologyLinkStatus.DOWN) }
)

@Composable
internal fun NetMap(state: CareerState, net: Net, selected: String? = null, onSelect: ((String) -> Unit)? = null, onChange: ((NetChange) -> Unit)? = null) {
    val view = remember(state.entities, net) { NetView.of(state, net) }
    // Dragging is for reading the picture: it changes no network, but the picture stays as it was left.
    val layout = rememberTopologyLayout("career:" + when (val site = state.site) {
        null -> "client"
        else -> if (site.nodes.any { it.id == "my_internet" }) "own" else site.nodes.joinToString { "${it.name}${it.x}${it.y}" }.hashCode().toString()
    })
    val positions = layout.positions
    val title = stringResource(R.string.career_map_title)
    val flows = remember(state.entities, state.day, net) { Lab(state.copy(net = net)).flows }
    val graph = remember(view, positions, flows) { view.graph(title, positions, flows) }
    InteractiveTopologyCanvas(
        graph = graph, canvasHeight = if (graph.nodes.size > 11) 580.dp else 460.dp, editable = onChange != null, modifier = Modifier.testTag("career_map"),
        allowToggleLink = false, externalSelectedNodeId = selected, showLoopWarning = view.hasLoop(), animated = false, showPorts = false,
        onMoveNode = layout::move, onArrange = layout::reset,
        onAddLink = { a, b -> onChange?.invoke(NetChange.Wire(a, b, true)) },
        isLinkDeletable = { id -> view.links.none { it.id == id && it.isProvider } },
        onDeleteLink = { id -> view.links.firstOrNull { it.id == id && !it.isProvider }?.let { onChange?.invoke(NetChange.Wire(it.a, it.b, false)) } },
        onNodeSelected = { onSelect?.invoke(it.id) }
    )
}

internal val netSaver = Saver<Net, String>(save = { it.toJson().toString() }, restore = { Net.fromJson(JSONObject(it)) })

/** The map and the settings of the chosen node. */
@Composable
internal fun NetEditor(state: CareerState, net: Net, onChange: (Net) -> Unit) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val change: (NetChange) -> Unit = { onChange(net.with(it, state).within(state)) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.career_map_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        NetMap(state, net, selected, { selected = it }, change)
        val view = remember(state.entities, net) { NetView.of(state, net) }
        view.nodes.firstOrNull { it.id == selected }?.let { node ->
            PlainCard(Modifier.testTag("career_node")) {
                Text(view.name(node.id), style = MaterialTheme.typography.titleSmall)
                when {
                    !view.isUp(node.id) -> Text(stringResource(R.string.career_node_down), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    node.hasVlan -> FilterDropdown(
                        stringResource(R.string.career_vlan), Net.VLANS.map { "$it" }, Net.VLANS.indexOf(net.vlan(node.id)), { change(NetChange.Vlan(node.id, Net.VLANS[it])) },
                        tag = "career_vlan", tags = Net.VLANS.map { "career_vlan_$it" }
                    )
                    node.kind == NodeKind.SWITCH && !Net.isManaged(state, node.id) -> Text(stringResource(R.string.career_unmanaged), style = MaterialTheme.typography.bodyMedium)
                    node.kind == NodeKind.SWITCH -> Toggle(stringResource(R.string.career_stp), node.id in net.stp, "career_stp") { change(NetChange.Stp(node.id, it)) }
                    node.id == Net.gateway(state) -> Passes(view, change)
                    else -> Text(stringResource(R.string.career_no_settings), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun Passes(view: NetView, onChange: (NetChange) -> Unit) {
    val vlans = view.nodes.filter { it.hasVlan }.map { view.net.vlan(it.id) }.distinct().sorted()
    Text(stringResource(R.string.career_passes), style = MaterialTheme.typography.bodyMedium)
    if (vlans.size < 2) Text(stringResource(R.string.career_one_vlan), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    (listOf(0) + vlans).let { all -> all.indices.flatMap { i -> (i + 1 until all.size).map { all[i] to all[it] } } }.forEach { (a, b) ->
        val label = if (a == 0) stringResource(R.string.career_pass_internet, b) else stringResource(R.string.career_pass, a, b)
        Toggle(label, (a to b) !in view.net.closed, "career_pass_${a}_$b") { onChange(NetChange.Pass(a, b, it)) }
    }
}

@Composable
internal fun Toggle(label: String, isOn: Boolean, tag: String, onChange: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    Switch(checked = isOn, onCheckedChange = onChange, modifier = Modifier.testTag(tag).semantics { contentDescription = label })
}

/** What the map has to do. Whether it does is told only after an attempt. */
@Composable
internal fun GoalsCard(goals: List<Pair<Goal, Boolean>>, isTried: Boolean) = PlainCard {
    Text(stringResource(R.string.career_goals), style = MaterialTheme.typography.titleSmall)
    GoalLines(goals, isTried)
}

@Composable
internal fun GoalLines(goals: List<Pair<Goal, Boolean>>, isTried: Boolean) {
    goals.forEach { (goal, isMet) ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val icon = if (!isTried) Icons.Rounded.RadioButtonUnchecked else if (isMet) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel
            val tint = if (!isTried) MaterialTheme.colorScheme.outline else if (isMet) successColor() else MaterialTheme.colorScheme.error
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Text(goal.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun ColumnScope.WorkPage(
    state: CareerState, game: CareerGame, wall: Long, uid: Int, choice: Int, onDone: (LogEntry) -> Unit, onGone: () -> Unit
) {
    val open = state.open.firstOrNull { it.uid == uid }
    val work = open?.let { o -> game.engine.event(state, o)?.choices?.getOrNull(choice)?.let { game.engine.work(it) } }
    var net by rememberSaveable(uid, stateSaver = netSaver) { mutableStateOf(state.net) }
    // The answer of the last attempt; it goes out of date with the next change.
    var tried by remember(uid) { mutableStateOf<List<Pair<Goal, Boolean>>?>(null) }
    var isSending by remember(uid) { mutableStateOf(false) }
    if (open == null || work == null) {
        if (!isSending) Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoNote(stringResource(R.string.career_gone))
            Button(onClick = onGone) { Text(stringResource(R.string.career_continue)) }
        }
        return
    }
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_work"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard {
                Text(deadlineText(state, game, open, wall), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(work.title, style = MaterialTheme.typography.titleLarge)
                Text(work.brief, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (tried != null) item { InfoNote(stringResource(R.string.career_work_failed), accent = MaterialTheme.colorScheme.error) }
        item { GoalsCard(tried ?: remember(state.entities) { game.engine.check(state, work, net) }, isTried = tried != null) }
        if (open.tries > 0) item { InfoNote(stringResource(R.string.career_hint, work.hint), icon = Icons.Rounded.Lightbulb) }
        item(key = "editor") { NetEditor(state, net) { net = it; tried = null } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        OutlinedButton(onClick = { net = state.net; tried = null }, enabled = net != state.net) { Text(stringResource(R.string.career_reset)) }
        Button(
            onClick = {
                isSending = true
                val result = game.engine.check(state, work, net)
                game.launch {
                    val entry = attempt(uid, choice, net)
                    if (entry != null) onDone(entry) else tried = result
                    isSending = false
                }
            },
            enabled = !isSending && game.engine.event(state, open)?.choices?.getOrNull(choice)?.let { game.engine.block(state, it) == null } == true, modifier = Modifier.weight(1f).testTag("career_apply")
        ) { Text(stringResource(R.string.career_apply_work)) }
    }
}

@Composable
internal fun ColumnScope.RebuildPage(state: CareerState, game: CareerGame, onDone: () -> Unit) {
    var net by rememberSaveable(stateSaver = netSaver) { mutableStateOf(state.net) }
    var isSending by remember { mutableStateOf(false) }
    val title = stringResource(R.string.career_rebuild_title)
    val hours = game.engine.hoursFor(state, net)
    LazyColumn(Modifier.weight(1f).gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.career_rebuild_note)) }
        item(key = "editor") { NetEditor(state, net) { net = it } }
        item { HoursNote(state, hours) }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        OutlinedButton(onClick = { net = state.net }, enabled = hours > 0) { Text(stringResource(R.string.career_reset)) }
        Button(
            onClick = { isSending = true; game.launch { rebuild(net, title); onDone() } },
            enabled = hours > 0 && !isSending && state.isRunning && game.engine.hasHours(state, hours), modifier = Modifier.weight(1f).testTag("career_apply")
        ) { Text(if (hours == 0) stringResource(R.string.career_no_edits) else stringResource(R.string.career_rebuild_apply, hours)) }
    }
}
