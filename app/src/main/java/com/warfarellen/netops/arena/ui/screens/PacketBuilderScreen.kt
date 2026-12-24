package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.PacketBuilderProgress
import com.warfarellen.netops.arena.data.content.PacketBuilderBank
import com.warfarellen.netops.arena.model.FieldFormat
import com.warfarellen.netops.arena.model.FieldKind
import com.warfarellen.netops.arena.model.HeaderCell
import com.warfarellen.netops.arena.model.OrderCheck
import com.warfarellen.netops.arena.model.PacketBuilder
import com.warfarellen.netops.arena.model.PacketCell
import com.warfarellen.netops.arena.model.PacketScenario
import com.warfarellen.netops.arena.ui.coach.PacketAiUiState
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.DragGhost
import com.warfarellen.netops.arena.ui.components.DraggedBlock
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.NestGlyph
import com.warfarellen.netops.arena.ui.components.PacketBlock
import com.warfarellen.netops.arena.ui.components.PacketCanvas
import com.warfarellen.netops.arena.ui.components.PacketCells
import com.warfarellen.netops.arena.ui.components.PacketDragState
import com.warfarellen.netops.arena.ui.components.PacketWire
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.dragBlock
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.packetLayerColors
import com.warfarellen.netops.arena.ui.components.successColor
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

/**
 * Packet builder: the learner nests protocol blocks into each other on a drawing of the frame (extra blocks are
 * mixed in), then sets the cells of the drawn headers according to the brief. Any cell can be edited, also the ones the
 * brief doesn't touch. Both steps are checked. Every drag has a tap instead.
 */
@Composable
fun PacketBuilderScreen(
    onExit: () -> Unit,
    builtIn: List<PacketScenario> = PacketBuilderBank.scenarios,
    ai: PacketAiUiState = PacketAiUiState(),
    onGenerate: (String) -> Unit = {},
    onCoach: (PacketScenario, PacketBuilderProgress, Boolean) -> Unit = { _, _, _ -> },
    onClearCoach: () -> Unit = {},
    onDeleteCustom: (String) -> Unit = {},
    onConsumeOpen: () -> Unit = {},
    onLoadCustom: () -> Unit = {}
) {
    var scenarioId by rememberSaveable { mutableStateOf<String?>(null) }
    val scenarios = builtIn + ai.custom
    val scenario = scenarios.firstOrNull { it.id == scenarioId }
    LaunchedEffect(Unit) { onLoadCustom() }
    LaunchedEffect(ai.openScenarioId) {
        ai.openScenarioId?.let { scenarioId = it; onConsumeOpen() }
    }

    BackHandler { if (scenario != null) scenarioId = null else onExit() }

    Column(Modifier.fillMaxSize().testTag("packet_builder")) {
        ScreenTopBar(
            title = scenario?.titleRu ?: stringResource(R.string.builder_title),
            subtitle = stringResource(R.string.builder_subtitle),
            onBack = { if (scenario != null) scenarioId = null else onExit() },
            applyStatusBarInsets = false,
            actions = { com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.QUIZ, com.warfarellen.netops.arena.data.ai.AiActivity.ASSISTANT) }
        )
        if (scenario == null) {
            ScenarioList(builtIn, ai, onGenerate, onDeleteCustom) { scenarioId = it.id }
        } else {
            key(scenario.id) {
                val next = scenarios.getOrNull(scenarios.indexOf(scenario) + 1)
                BuilderRun(scenario, ai, onCoach, onClearCoach, onNext = next?.let { { scenarioId = it.id } })
            }
        }
    }
}

@Composable
private fun ScenarioList(
    scenarios: List<PacketScenario>,
    ai: PacketAiUiState,
    onGenerate: (String) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onOpen: (PacketScenario) -> Unit
) {
    var request by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf<PacketScenario?>(null) }
    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.builder_delete_title)) },
            text = { Text(s.titleRu) },
            confirmButton = {
                TextButton(onClick = { deleting = null; onDeleteCustom(s.id) }, modifier = Modifier.testTag("builder_delete_confirm")) {
                    Text(stringResource(R.string.builder_ai_delete))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.builder_delete_cancel)) } }
        )
    }
    LazyColumn(Modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.builder_intro), icon = Icons.Rounded.Construction) }
        item {
            PlainCard {
                Text(stringResource(R.string.builder_ai_title), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = request,
                    onValueChange = { request = it },
                    placeholder = { Text(stringResource(R.string.builder_ai_request_hint)) },
                    modifier = Modifier.fillMaxWidth().testTag("builder_ai_request")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = { onGenerate(request) },
                        enabled = !ai.isGenerating,
                        modifier = Modifier.testTag("builder_ai_generate")
                    ) {
                        BusyButtonIcon(busy = ai.isGenerating)
                        Text(stringResource(R.string.builder_ai_generate))
                    }
                    if (ai.isGenerating) {
                        Text(stringResource(R.string.builder_ai_generating), style = MaterialTheme.typography.bodySmall)
                    }
                }
                ai.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
        if (ai.custom.isNotEmpty()) {
            item {
                Text(stringResource(R.string.builder_ai_custom_group), style = MaterialTheme.typography.titleSmall)
            }
            item {
                ListGroup {
                    ai.custom.forEachIndexed { i, s ->
                        if (i > 0) ListDivider()
                        ScenarioRow(s, onOpen, onDelete = { deleting = s })
                    }
                }
            }
            item {
                Text(stringResource(R.string.builder_builtin_group), style = MaterialTheme.typography.titleSmall)
            }
        }
        item {
            ListGroup {
                scenarios.forEachIndexed { i, s ->
                    if (i > 0) ListDivider()
                    ScenarioRow(s, onOpen)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ScenarioRow(s: PacketScenario, onOpen: (PacketScenario) -> Unit, onDelete: (() -> Unit)? = null) {
    ListRow(
        s.titleRu,
        // Not the layer names: they are the answer.
        subtitle = stringResource(R.string.builder_list_size, s.layers.size, PacketBuilder.totalFields(s)),
        icon = Icons.Rounded.Construction,
        tag = "builder_open_${s.id}",
        showChevron = onDelete == null,
        trailing = {
            NestGlyph(s.layers.size)
            if (onDelete != null) {
                IconButton(onClick = onDelete, modifier = Modifier.testTag("builder_delete_${s.id}")) {
                    Icon(
                        Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.builder_delete_task, s.titleRu),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        onClick = { onOpen(s) }
    )
}

/** The brief: what the header fields must hold. */
@Composable
private fun SpecLines(lines: List<String>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        Text(stringResource(R.string.builder_spec_rest), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Below this height the tray goes beside the packet instead of under it (a phone on its side). */
private val SIDE_TRAY_MAX_HEIGHT = 480.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuilderRun(
    scenario: PacketScenario,
    ai: PacketAiUiState,
    onCoach: (PacketScenario, PacketBuilderProgress, Boolean) -> Unit,
    onClearCoach: () -> Unit,
    onNext: (() -> Unit)?
) {
    LaunchedEffect(scenario.id) { onClearCoach() }
    var chosen by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var orderChecked by rememberSaveable { mutableStateOf(false) }
    var orderLocked by rememberSaveable { mutableStateOf(false) }
    // Only the cells the learner has set. key = "layerId.cellId"
    var answers by rememberSaveable { mutableStateOf<Map<String, String>>(emptyMap()) }
    // The answers as they were at the last check: a value changed since then has no verdict.
    var checkedAnswers by rememberSaveable { mutableStateOf<Map<String, String>>(emptyMap()) }
    var fieldsChecked by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    // Which of the two AI buttons is waiting for the answer.
    var hintAsked by rememberSaveable { mutableStateOf(true) }

    val byId = remember(scenario) { (scenario.layers + scenario.distractors).associateBy { it.id } }
    val colors = packetLayerColors(scenario)
    val orderCheck = if (orderChecked) PacketBuilder.checkOrder(scenario, chosen) else null
    val showSpec = orderLocked && scenario.spec.isNotEmpty()
    val cells = remember(scenario) { PacketBuilder.cells(scenario) }
    val done = orderLocked && fieldsChecked && answers == checkedAnswers && PacketBuilder.solved(scenario, answers)
    val verdicts = if (!fieldsChecked) emptyMap() else cells
        .filter { checkedAnswers[it.key] == answers[it.key] }
        .mapNotNull { c -> PacketBuilder.verdict(c, answers)?.let { c.key to it } }.toMap()

    val drag = remember { PacketDragState() }
    val haptic = LocalHapticFeedback.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val listState = rememberLazyListState()

    fun edit(next: List<String>) { chosen = next; orderChecked = false }
    /** An empty value gives the cell back its usual one. */
    fun write(value: String) {
        val key = selected ?: return
        answers = if (value.isBlank()) answers - key else answers + (key to value)
    }
    fun next() { PacketBuilder.nextEmptyField(scenario, answers, selected)?.let { selected = it } }
    fun setValue(value: String) { write(value); next() }
    fun drop() {
        val block = drag.block
        val slot = drag.slot
        val overTray = drag.overTray
        drag.end()
        when {
            block == null -> Unit
            !block.isLayer -> if (!overTray) setValue(block.id)
            slot != null -> if (PacketBuilder.changesPacket(chosen, block.id, slot)) edit(PacketBuilder.place(chosen, block.id, slot))
            overTray -> if (block.id in chosen) edit(chosen - block.id)
        }
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    // A tall packet scrolls by itself while a block is held near its top or bottom edge.
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val edge = with(LocalDensity.current) { 56.dp.toPx() }
    val scrollStep by remember(edge) {
        derivedStateOf {
            val y = drag.position.y
            when {
                drag.block?.isLayer != true || drag.overTray -> 0f
                y < viewport.top + edge -> -edge / 6
                y > viewport.bottom - edge -> edge / 6
                else -> 0f
            }
        }
    }
    LaunchedEffect(scrollStep) {
        while (scrollStep != 0f) {
            withFrameNanos { }
            if (listState.scrollBy(scrollStep) == 0f) break
            drag.refresh(chosen)
        }
    }

    // Bring the cable into view, so the finished frame is seen leaving.
    LaunchedEffect(done) { if (done) listState.animateScrollToItem(if (showSpec) 2 else 1) }

    val packet: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(
            modifier.gutter().testTag("builder_run")
                .onGloballyPositioned { viewport = Rect(it.positionInRoot(), it.size.toSize()) },
            state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { InfoNote(scenario.taskRu, icon = Icons.Rounded.Construction) }
            // While the layers are being nested, the brief would only push the packet off the screen.
            if (showSpec) item {
                PlainCard(modifier = Modifier.testTag("builder_spec")) {
                    Text(stringResource(R.string.builder_spec_title), style = MaterialTheme.typography.titleSmall)
                    SpecLines(scenario.spec)
                }
            }
            item { PacketWire(chosen.map { byId.getValue(it).name to (colors[it] ?: Color.Gray) }, sent = done) }
            item {
                PacketCanvas(
                    chosen, byId, colors, orderCheck,
                    cells = if (orderLocked) PacketCells(answers, verdicts, selected, editable = !done, viewport.height.toInt()) { selected = it } else null,
                    drag = drag, onDrop = ::drop,
                    onMove = { id, slot -> edit(PacketBuilder.place(chosen, id, slot)) },
                    onRemove = { edit(chosen - it) }
                )
            }
            item {
                val progress = PacketBuilderProgress(chosen, orderLocked, answers)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { hintAsked = true; onCoach(scenario, progress, true) },
                            enabled = !ai.isCoaching && chosen.isNotEmpty(),
                            modifier = Modifier.testTag("builder_ai_hint")
                        ) {
                            BusyButtonIcon(busy = ai.isCoaching && hintAsked)
                            Text(stringResource(R.string.builder_ai_hint))
                        }
                        OutlinedButton(
                            onClick = { hintAsked = false; onCoach(scenario, progress, false) },
                            enabled = !ai.isCoaching && (orderLocked || orderChecked),
                            modifier = Modifier.testTag("builder_ai_explain")
                        ) {
                            BusyButtonIcon(busy = ai.isCoaching && !hintAsked)
                            Text(stringResource(R.string.builder_ai_explain))
                        }
                        TextButton(
                            onClick = {
                                chosen = emptyList(); orderChecked = false; orderLocked = false
                                answers = emptyMap(); checkedAnswers = emptyMap(); fieldsChecked = false; selected = null
                            },
                            modifier = Modifier.testTag("builder_reset")
                        ) { Text(stringResource(R.string.builder_reset)) }
                    }
                    if (ai.isCoaching) Text(stringResource(R.string.builder_ai_thinking), style = MaterialTheme.typography.bodySmall)
                    ai.coachText?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("builder_ai_text")) }
                    ai.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }

    val tray: @Composable (Modifier) -> Unit = { modifier ->
        Surface(
            modifier.onGloballyPositioned { drag.trayBounds = Rect(it.positionInRoot(), it.size.toSize()) }.testTag("builder_tray"),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!orderLocked) {
                    LayerTray(
                        scenario, chosen, colors, orderCheck, drag, ::drop,
                        onAdd = { edit(chosen + it) },
                        onCheck = {
                            orderChecked = true
                            if (PacketBuilder.checkOrder(scenario, chosen).complete) {
                                orderLocked = true
                                selected = PacketBuilder.nextEmptyField(scenario, answers, null) ?: cells.firstOrNull()?.key
                            }
                        }
                    )
                } else {
                    ValueTray(
                        scenario, cells.firstOrNull { it.key == selected }, colors, answers, verdicts, done, drag, ::drop,
                        onPick = ::setValue,
                        onWrite = ::write,
                        onDone = ::next,
                        onCheck = {
                            checkedAnswers = answers
                            fieldsChecked = true
                            cells.firstOrNull { PacketBuilder.verdict(it, answers) == false }?.let { selected = it.key }
                        },
                        onNext = onNext
                    )
                }
            }
        }
    }

    // Not from the constraints: the keyboard makes them low too, and the field being typed in must not move away.
    val window = LocalConfiguration.current
    val sideTray = window.screenHeightDp.dp < SIDE_TRAY_MAX_HEIGHT && window.screenWidthDp > window.screenHeightDp
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BoxWithConstraints(Modifier.fillMaxSize().imePadding().onGloballyPositioned { origin = it.positionInRoot() }) {
        if (sideTray) {
            Row(Modifier.fillMaxSize()) {
                packet(Modifier.weight(1.3f).fillMaxHeight())
                tray(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            val trayMax = maxHeight * (if (typing) 0.65f else 0.5f)
            Column(Modifier.fillMaxSize()) {
                packet(Modifier.weight(1f).fillMaxWidth())
                tray(Modifier.fillMaxWidth().heightIn(max = trayMax))
            }
        }
        DragGhost(drag, origin)
    }
}

/** Step 1: layers that are not in the packet yet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayerTray(
    scenario: PacketScenario,
    chosen: List<String>,
    colors: Map<String, Color>,
    check: OrderCheck?,
    drag: PacketDragState,
    onDrop: () -> Unit,
    onAdd: (String) -> Unit,
    onCheck: () -> Unit
) {
    val order by rememberUpdatedState(chosen)
    val removing = drag.overTray && drag.block?.let { it.isLayer && it.id in chosen } == true
    val left = PacketBuilder.pool(scenario).filter { it.id !in chosen }
    Text(
        stringResource(
            when {
                removing -> R.string.builder_drop_remove
                left.isEmpty() -> R.string.builder_tray_empty
                else -> R.string.builder_tray_layers
            }
        ),
        style = MaterialTheme.typography.bodySmall,
        color = if (removing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        left.forEach { layer ->
            key(layer.id) {
                val color = colors[layer.id] ?: MaterialTheme.colorScheme.primary
                PacketBlock(
                    layer.name, color,
                    Modifier
                        .dragBlock(
                            layer.id,
                            onStart = { drag.start(DraggedBlock(layer.id, layer.name, color, isLayer = true), it, order) },
                            onMove = { drag.moveTo(it, order) }, onDrop = onDrop, onCancel = { drag.end() }
                        )
                        .alpha(if (drag.block?.id == layer.id) 0.35f else 1f)
                        .testTag("builder_pool_${layer.id}"),
                    onClick = { onAdd(layer.id) }
                )
            }
        }
    }
    if (check != null && !check.complete) {
        Text(
            // Nothing is marked in the packet when layers are only missing.
            listOfNotNull(
                stringResource(R.string.builder_order_bad).takeIf { check.misplaced.isNotEmpty() || check.foreign.isNotEmpty() },
                if (check.missingCount > 0) stringResource(R.string.builder_order_missing, check.missingCount) else null
            ).joinToString(" "),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("builder_order_result")
        )
    }
    Button(onClick = onCheck, enabled = chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth().testTag("builder_check_order")) {
        Text(stringResource(R.string.builder_check_order))
    }
}

/** Step 2: the value of the selected cell. Ready values can be dragged or tapped, any other one is typed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValueTray(
    scenario: PacketScenario,
    selected: PacketCell?,
    colors: Map<String, Color>,
    answers: Map<String, String>,
    verdicts: Map<String, Boolean>,
    done: Boolean,
    drag: PacketDragState,
    onDrop: () -> Unit,
    onPick: (String) -> Unit,
    onWrite: (String) -> Unit,
    onDone: () -> Unit,
    onCheck: () -> Unit,
    onNext: (() -> Unit)?
) {
    val scheme = MaterialTheme.colorScheme
    var specOpen by rememberSaveable { mutableStateOf(false) }
    if (done) Text(stringResource(R.string.builder_fields_done), style = MaterialTheme.typography.titleSmall, color = successColor(), modifier = Modifier.testTag("builder_done"))
    else if (answers.isEmpty() && verdicts.isEmpty()) Text(stringResource(R.string.builder_order_ok), style = MaterialTheme.typography.bodySmall, color = successColor())
    if (selected == null) {
        if (!done) Text(stringResource(R.string.builder_pick_cell), style = MaterialTheme.typography.bodySmall)
    } else {
        val color = colors[selected.layer.id] ?: scheme.primary
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${selected.layer.name} · ${selected.cell.name}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (!done && scenario.spec.isNotEmpty()) {
                TextButton(onClick = { specOpen = !specOpen }, modifier = Modifier.testTag("builder_spec_toggle")) {
                    Text(stringResource(if (specOpen) R.string.builder_spec_hide else R.string.builder_spec_show))
                }
            }
        }
        if (!done) {
            if (specOpen) SpecLines(scenario.spec, Modifier.testTag("builder_spec_tray"))
            CellEditor(scenario, selected, color, answers[selected.key], drag, onDrop, onPick, onWrite, onDone)
        }
        verdicts[selected.key]?.let { right ->
            Text(
                (if (right) "✓ " else "✗ ") + (selected.cell.field?.whyRu ?: stringResource(R.string.builder_not_in_spec, selected.cell.default)),
                style = MaterialTheme.typography.bodyMedium,
                color = if (right) scheme.onSurface else scheme.error, modifier = Modifier.testTag("builder_why")
            )
        }
    }
    if (!done && verdicts.isNotEmpty()) {
        Text(
            stringResource(R.string.builder_fields_score, verdicts.count { it.value }, PacketBuilder.totalFields(scenario)),
            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant
        )
    }
    if (done) {
        com.warfarellen.netops.arena.ui.components.RateResult(scenario.id)
        if (onNext != null) Button(onClick = onNext, modifier = Modifier.fillMaxWidth().testTag("builder_next")) { Text(stringResource(R.string.builder_next)) }
    } else {
        val left = PacketBuilder.emptyCells(scenario, answers).size
        Button(onClick = onCheck, enabled = left == 0, modifier = Modifier.fillMaxWidth().testTag("builder_check_fields")) {
            Text(if (left == 0) stringResource(R.string.builder_check_fields) else stringResource(R.string.builder_fields_left, left))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CellEditor(
    scenario: PacketScenario,
    selected: PacketCell,
    color: Color,
    value: String?,
    drag: PacketDragState,
    onDrop: () -> Unit,
    onPick: (String) -> Unit,
    onWrite: (String) -> Unit,
    onDone: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val cell = selected.cell
    val tag = "${selected.layer.id}_${cell.id}"
    val options = cell.field?.options.orEmpty()
    if (options.isEmpty() && cell.kind == FieldKind.FLAGS) {
        val on = FieldFormat.flags(value ?: cell.default, cell.flags).orEmpty()
        Text(stringResource(R.string.builder_pick_flags), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            cell.flags.forEach { flag ->
                PacketBlock(
                    flag, color, Modifier.testTag("builder_flag_${tag}_$flag"), selected = flag in on,
                    onClick = { onWrite(FieldFormat.toggle(value ?: cell.default, flag, cell.flags)) }
                )
            }
        }
        return
    }
    val ready = remember(scenario, selected) { PacketBuilder.suggestions(scenario, selected) }
    if (ready.isNotEmpty()) {
        Text(stringResource(R.string.builder_pick_value), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ready.forEach { opt ->
                key(selected.key, opt) {
                    PacketBlock(
                        opt, color,
                        Modifier
                            .dragBlock(
                                opt,
                                onStart = { drag.start(DraggedBlock(opt, opt, color, isLayer = false), it, emptyList()) },
                                onMove = { drag.moveTo(it, emptyList()) }, onDrop = onDrop, onCancel = { drag.end() }
                            )
                            .testTag("builder_opt_${tag}_$opt"),
                        selected = value == opt,
                        onClick = { onPick(opt) }
                    )
                }
            }
        }
    }
    if (options.isNotEmpty()) return
    val bad = value != null && !FieldFormat.fits(cell, value)
    OutlinedTextField(
        value = value.orEmpty(),
        onValueChange = onWrite,
        label = { Text(stringResource(R.string.builder_type_value)) },
        placeholder = { Text(cell.default.ifEmpty { example(cell.kind) }) },
        supportingText = if (bad) ({ Text(formatHint(cell)) }) else null,
        isError = bad,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = if (cell.kind == FieldKind.NUMBER) KeyboardType.Number else KeyboardType.Ascii,
            imeAction = ImeAction.Next
        ),
        keyboardActions = KeyboardActions(onNext = { onDone() }),
        modifier = Modifier.fillMaxWidth().testTag("builder_input")
    )
}

private fun example(kind: FieldKind): String = when (kind) {
    FieldKind.MAC -> "00:11:22:33:44:55"
    FieldKind.IP4 -> "0.0.0.0"
    FieldKind.IP6 -> "2001:db8::1"
    FieldKind.HEX -> "0x0000"
    else -> ""
}

@Composable
private fun formatHint(cell: HeaderCell): String = when (cell.kind) {
    FieldKind.NUMBER, FieldKind.HEX ->
        if (cell.bits in 1..62) stringResource(R.string.builder_format_number, cell.bits, (1L shl cell.bits) - 1)
        else stringResource(R.string.builder_format_any_number)
    else -> stringResource(R.string.builder_format_like, example(cell.kind))
}
