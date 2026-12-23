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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.PacketBuilderProgress
import com.warfarellen.netops.arena.data.content.PacketBuilderBank
import com.warfarellen.netops.arena.model.OrderCheck
import com.warfarellen.netops.arena.model.PacketBuilder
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

/**
 * Packet builder: the learner nests protocol blocks into each other on a drawing of the frame (extra blocks are
 * mixed in), then fills the marked cells of the drawn headers. Both steps are checked. Every drag has a tap instead.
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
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
            items(ai.custom, key = { it.id }) { s ->
                PlainCard {
                    ListRow(
                        s.titleRu,
                        // Not the layer names: they are the answer.
                        subtitle = stringResource(R.string.builder_list_size, s.layers.size, PacketBuilder.totalFields(s)),
                        trailing = { NestGlyph(s.layers.size) },
                        icon = Icons.Rounded.Construction,
                        tag = "builder_open_${s.id}",
                        onClick = { onOpen(s) }
                    )
                    TextButton(onClick = { onDeleteCustom(s.id) }) { Text(stringResource(R.string.builder_ai_delete)) }
                }
            }
        }
        item {
            ListGroup {
                scenarios.forEachIndexed { i, s ->
                    if (i > 0) ListDivider()
                    ListRow(
                        s.titleRu,
                        // Not the layer names: they are the answer.
                        subtitle = stringResource(R.string.builder_list_size, s.layers.size, PacketBuilder.totalFields(s)),
                        trailing = { NestGlyph(s.layers.size) },
                        icon = Icons.Rounded.Construction,
                        tag = "builder_open_${s.id}",
                        onClick = { onOpen(s) }
                    )
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Position of the cable in the list: right after the task text. */
private const val WIRE_ITEM = 1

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
    // key = "layerId.fieldId"
    var answers by rememberSaveable { mutableStateOf<Map<String, String>>(emptyMap()) }
    // The answers as they were at the last check: a value changed since then has no verdict.
    var checkedAnswers by rememberSaveable { mutableStateOf<Map<String, String>>(emptyMap()) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    // Which of the two AI buttons is waiting for the answer.
    var hintAsked by rememberSaveable { mutableStateOf(true) }

    val byId = remember(scenario) { (scenario.layers + scenario.distractors).associateBy { it.id } }
    val colors = packetLayerColors(scenario)
    val orderCheck = if (orderChecked) PacketBuilder.checkOrder(scenario, chosen) else null
    val total = PacketBuilder.totalFields(scenario)
    val done = orderLocked && PacketBuilder.correctFields(scenario, checkedAnswers) == total && answers == checkedAnswers
    val verdicts = scenario.layers.flatMap { l -> l.fields.map { PacketBuilder.fieldKey(l.id, it.id) to it.correct } }
        .filter { (k, _) -> k in checkedAnswers && checkedAnswers[k] == answers[k] }
        .associate { (k, right) -> k to (answers[k] == right) }

    val drag = remember { PacketDragState() }
    val haptic = LocalHapticFeedback.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val listState = rememberLazyListState()

    fun edit(next: List<String>) { chosen = next; orderChecked = false }
    fun setValue(value: String) {
        val key = selected ?: return
        answers = answers + (key to value)
        PacketBuilder.nextEmptyField(scenario, answers, key)?.let { selected = it }
    }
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
    LaunchedEffect(done) { if (done) listState.animateScrollToItem(WIRE_ITEM) }

    val packet: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(
            modifier.gutter().testTag("builder_run")
                .onGloballyPositioned { viewport = Rect(it.positionInRoot(), it.size.toSize()) },
            state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { InfoNote(scenario.taskRu, icon = Icons.Rounded.Construction) }
            item { PacketWire(chosen.map { byId.getValue(it).name to (colors[it] ?: Color.Gray) }, sent = done) }
            item {
                PacketCanvas(
                    chosen, byId, colors, orderCheck,
                    cells = if (orderLocked) PacketCells(answers, verdicts, selected) { selected = it } else null,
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
                                answers = emptyMap(); checkedAnswers = emptyMap(); selected = null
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
                                selected = PacketBuilder.fieldKeys(scenario).firstOrNull()
                            }
                        }
                    )
                } else {
                    ValueTray(
                        scenario, selected, colors, answers, verdicts, done, drag, ::drop,
                        onPick = ::setValue,
                        onCheck = {
                            checkedAnswers = answers
                            PacketBuilder.fieldKeys(scenario).firstOrNull { k ->
                                scenario.layers.any { l -> l.fields.any { PacketBuilder.fieldKey(l.id, it.id) == k && it.correct != answers[k] } }
                            }?.let { selected = it }
                        },
                        onNext = onNext
                    )
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() }) {
        if (maxHeight < SIDE_TRAY_MAX_HEIGHT && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                packet(Modifier.weight(1.3f).fillMaxHeight())
                tray(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            val trayMax = maxHeight * 0.5f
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

/** Step 2: values for the selected cell of the packet. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ValueTray(
    scenario: PacketScenario,
    selected: String?,
    colors: Map<String, Color>,
    answers: Map<String, String>,
    verdicts: Map<String, Boolean>,
    done: Boolean,
    drag: PacketDragState,
    onDrop: () -> Unit,
    onPick: (String) -> Unit,
    onCheck: () -> Unit,
    onNext: (() -> Unit)?
) {
    val layer = scenario.layers.firstOrNull { l -> l.fields.any { PacketBuilder.fieldKey(l.id, it.id) == selected } }
    val field = layer?.fields?.firstOrNull { PacketBuilder.fieldKey(layer.id, it.id) == selected }
    val scheme = MaterialTheme.colorScheme
    if (done) Text(stringResource(R.string.builder_fields_done), style = MaterialTheme.typography.titleSmall, color = successColor(), modifier = Modifier.testTag("builder_done"))
    else if (answers.isEmpty()) Text(stringResource(R.string.builder_order_ok), style = MaterialTheme.typography.bodySmall, color = successColor())
    if (layer == null || field == null) {
        if (!done) Text(stringResource(R.string.builder_pick_cell), style = MaterialTheme.typography.bodySmall)
    } else {
        val color = colors[layer.id] ?: scheme.primary
        Text("${layer.name} · ${field.nameRu}", style = MaterialTheme.typography.titleSmall)
        if (!done) {
            Text(stringResource(R.string.builder_pick_value), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PacketBuilder.options(scenario, layer, field).forEach { opt ->
                    key(selected, opt) {
                        PacketBlock(
                            opt, color,
                            Modifier
                                .dragBlock(
                                    opt,
                                    onStart = { drag.start(DraggedBlock(opt, opt, color, isLayer = false), it, emptyList()) },
                                    onMove = { drag.moveTo(it, emptyList()) }, onDrop = onDrop, onCancel = { drag.end() }
                                )
                                .testTag("builder_opt_${layer.id}_${field.id}_$opt"),
                            selected = answers[selected] == opt,
                            onClick = { onPick(opt) }
                        )
                    }
                }
            }
        }
        verdicts[selected]?.let { right ->
            Text(
                (if (right) "✓ " else "✗ ") + field.whyRu, style = MaterialTheme.typography.bodyMedium,
                color = if (right) scheme.onSurface else scheme.error, modifier = Modifier.testTag("builder_why")
            )
        }
    }
    val total = PacketBuilder.totalFields(scenario)
    if (!done && verdicts.isNotEmpty()) {
        Text(stringResource(R.string.builder_fields_score, verdicts.count { it.value }, total), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
    if (done) {
        if (onNext != null) Button(onClick = onNext, modifier = Modifier.fillMaxWidth().testTag("builder_next")) { Text(stringResource(R.string.builder_next)) }
    } else {
        Button(onClick = onCheck, enabled = answers.size == total, modifier = Modifier.fillMaxWidth().testTag("builder_check_fields")) {
            Text(stringResource(R.string.builder_check_fields))
        }
    }
}
