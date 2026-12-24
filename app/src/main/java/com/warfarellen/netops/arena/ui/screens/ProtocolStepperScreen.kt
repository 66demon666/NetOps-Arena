package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.StepperProgress
import com.warfarellen.netops.arena.data.ai.StepperSnapshot
import com.warfarellen.netops.arena.data.content.ProtocolTraceBank
import com.warfarellen.netops.arena.model.ProtocolStepper
import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceField
import com.warfarellen.netops.arena.model.TraceState
import com.warfarellen.netops.arena.model.TraceStep
import com.warfarellen.netops.arena.ui.coach.StepperAiUiState
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.CliTerminalBox
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MarkdownLiteText
import com.warfarellen.netops.arena.ui.components.MonoBadge
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.gutter

/**
 * Step-through protocol debugger, a reference: one message at a time with its fields and every side's state,
 * explained failures, and a second tab with the state machine, timers and further reading.
 */
@Composable
fun ProtocolStepperScreen(
    onExit: () -> Unit,
    traces: List<ProtocolTrace> = ProtocolTraceBank.traces,
    ai: StepperAiUiState = StepperAiUiState(),
    onGenerate: (String) -> Unit = {},
    /** More about the open step; the text is the reader's own question, or blank for a general explanation. */
    onExplain: (ProtocolTrace, StepperProgress, String) -> Unit = { _, _, _ -> },
    onWriteGuide: (ProtocolTrace) -> Unit = {},
    onClearCoach: () -> Unit = {},
    onDeleteCustom: (String) -> Unit = {},
    onConsumeOpen: () -> Unit = {},
    onLoadCustom: () -> Unit = {},
    /** Title of a course topic, or null when the course has no such topic. */
    topicTitle: (String) -> String? = { null },
    onOpenTopic: (String) -> Unit = {},
    /** Text about what is on screen, for the AI assistant; null when the screen is left. */
    onSnapshot: (String?) -> Unit = {}
) {
    var traceId by rememberSaveable { mutableStateOf<String?>(null) }
    // -1 = normal run, otherwise the index of the opened failure.
    var faultIndex by rememberSaveable { mutableIntStateOf(-1) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    var shown by rememberSaveable { mutableIntStateOf(0) }
    val allTraces = traces + ai.custom
    val trace = allTraces.firstOrNull { it.id == traceId }

    fun openRun(id: String?, fault: Int) {
        traceId = id
        faultIndex = fault
        shown = 0
        showGuide = false
        onClearCoach()
    }

    LaunchedEffect(Unit) { onLoadCustom() }
    // The assistant (or a fresh AI trace) asked to open a trace, possibly straight into a broken run.
    LaunchedEffect(ai.openTraceId, allTraces.size) {
        val id = ai.openTraceId ?: return@LaunchedEffect
        val target = allTraces.firstOrNull { it.id == id } ?: return@LaunchedEffect
        openRun(id, ai.openRun.coerceIn(-1, target.faults.size - 1))
        onConsumeOpen()
    }
    DisposableEffect(Unit) { onDispose { onSnapshot(null) } }
    if (trace == null) LaunchedEffect(allTraces.size) { onSnapshot(StepperSnapshot.listText(allTraces)) }

    val back = { if (trace != null) openRun(null, -1) else onExit() }
    BackHandler { back() }

    Column(Modifier.fillMaxSize().testTag("protocol_stepper")) {
        ScreenTopBar(
            title = trace?.titleRu ?: stringResource(R.string.stepper_title),
            subtitle = trace?.rfcRef ?: stringResource(R.string.stepper_subtitle),
            onBack = back,
            applyStatusBarInsets = false,
            actions = { com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.LESSON, com.warfarellen.netops.arena.data.ai.AiActivity.ASSISTANT) }
        )
        if (trace == null) {
            TraceList(ai.custom + traces, ai, onGenerate, onDeleteCustom) { openRun(it.id, -1) }
        } else {
            val progress = StepperProgress(trace.faults.getOrNull(faultIndex), shown)
            LaunchedEffect(trace, progress) { onSnapshot(StepperSnapshot.text(trace, progress)) }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().gutter().padding(bottom = 8.dp)) {
                listOf(R.string.stepper_tab_exchange, R.string.stepper_tab_guide).forEachIndexed { i, label ->
                    SegmentedButton(
                        selected = showGuide == (i == 1), onClick = { showGuide = i == 1 },
                        shape = SegmentedButtonDefaults.itemShape(i, 2),
                        modifier = Modifier.testTag(if (i == 1) "stepper_tab_guide" else "stepper_tab_exchange")
                    ) { Text(stringResource(label)) }
                }
            }
            if (showGuide) {
                TraceGuidePage(
                    trace, progress, ai, isCustom = ai.custom.any { it.id == trace.id },
                    onWriteGuide = { onWriteGuide(trace) },
                    onOpenFault = { openRun(trace.id, it) },
                    topicTitle = topicTitle, onOpenTopic = onOpenTopic
                )
            } else {
                // The key resets the scroll position and the typed question when the run changes.
                key(trace.id, faultIndex) {
                    TraceRun(
                        trace, progress, ai,
                        onExplain = { onExplain(trace, progress, it) },
                        onStep = { shown = it; onClearCoach() },
                        onSelectRun = { openRun(trace.id, it) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TraceList(
    traces: List<ProtocolTrace>,
    ai: StepperAiUiState,
    onGenerate: (String) -> Unit,
    onDeleteCustom: (String) -> Unit,
    onOpen: (ProtocolTrace) -> Unit
) {
    var request by rememberSaveable { mutableStateOf("") }
    val customIds = ai.custom.map { it.id }.toSet()
    LazyColumn(
        Modifier.fillMaxSize().gutter(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { InfoNote(stringResource(R.string.stepper_intro), icon = Icons.Rounded.Route) }
        item {
            PlainCard {
                Text(stringResource(R.string.stepper_ai_title), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = request, onValueChange = { request = it },
                    placeholder = { Text(stringResource(R.string.stepper_ai_request_hint)) },
                    modifier = Modifier.fillMaxWidth().testTag("stepper_ai_request")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { onGenerate(request) }, enabled = !ai.isGenerating, modifier = Modifier.testTag("stepper_ai_generate")) {
                        BusyButtonIcon(busy = ai.isGenerating)
                        Text(stringResource(R.string.stepper_ai_generate))
                    }
                    if (ai.isGenerating) {
                        Text(stringResource(R.string.stepper_ai_generating), style = MaterialTheme.typography.bodySmall)
                    }
                }
                ai.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            ListGroup {
                traces.forEachIndexed { i, t ->
                    if (i > 0) ListDivider()
                    ListRow(
                        t.titleRu,
                        subtitle = t.summaryRu,
                        badge = if (t.id in customIds) stringResource(R.string.stepper_ai_badge) else t.rfcRef,
                        icon = Icons.Rounded.Route,
                        tag = "stepper_open_${t.id}",
                        onClick = { onOpen(t) }
                    )
                    if (t.id in customIds) {
                        TextButton(onClick = { onDeleteCustom(t.id) }) { Text(stringResource(R.string.stepper_ai_delete)) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TraceRun(
    trace: ProtocolTrace,
    progress: StepperProgress,
    ai: StepperAiUiState,
    onExplain: (String) -> Unit,
    onStep: (Int) -> Unit,
    onSelectRun: (Int) -> Unit
) {
    val fault = progress.fault
    val shown = progress.shown
    val steps = fault?.steps ?: trace.steps
    val initial = trace.initialFor(fault)
    val states = ProtocolStepper.statesAt(initial, steps, shown)
    val changed = ProtocolStepper.changedActors(initial, steps, shown - 1)
    val listState = rememberLazyListState()
    // The open message is described at the top, so a tap in the diagram below brings the reader back to it.
    var lastShown by rememberSaveable { mutableIntStateOf(shown) }
    LaunchedEffect(shown) { if (shown != lastShown) { lastShown = shown; listState.animateScrollToItem(0) } }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).gutter(), state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (trace.faults.isNotEmpty()) {
                item {
                    FilterDropdown(
                        label = stringResource(R.string.stepper_run_label),
                        options = listOf(stringResource(R.string.stepper_normal_run)) + trace.faults.map { it.titleRu },
                        selectedIndex = trace.faults.indexOf(fault) + 1,
                        onSelect = { onSelectRun(it - 1) },
                        tags = listOf("stepper_run_normal") + trace.faults.indices.map { "stepper_run_fault_$it" },
                        tag = "stepper_run"
                    )
                }
            }
            if (fault != null && fault.symptomRu.isNotBlank()) {
                item { InfoNote(fault.symptomRu, icon = Icons.Rounded.BugReport, accent = MaterialTheme.colorScheme.error) }
            }
            item { StatesRow(trace, states, changed) }
            val current = steps.getOrNull(shown - 1)
            if (current == null) {
                item {
                    PlainCard {
                        if (fault == null) Text(trace.summaryRu, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.stepper_start_hint),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                item { StepCard(trace, current, ProtocolStepper.statesAt(initial, steps, shown - 1), states, changed) }
                if (current.fields.isNotEmpty()) item { FieldsCard(current.fields) }
            }
            item {
                PlainCard {
                    Text(stringResource(R.string.stepper_whole_exchange), style = MaterialTheme.typography.titleSmall)
                    Ladder(trace, steps, shown, onStep)
                }
            }
            if (fault != null) item { FaultCard(fault) }
            item { AskCard(ai, onExplain) }
            item { com.warfarellen.netops.arena.ui.components.RateResult(trace.id) }
            item { Spacer(Modifier.height(8.dp)) }
        }
        Surface(color = MaterialTheme.colorScheme.background) {
            Row(
                Modifier.fillMaxWidth().gutter().padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onStep(shown - 1) },
                    enabled = shown > 0, modifier = Modifier.testTag("stepper_back")
                ) { Text(stringResource(R.string.stepper_back)) }
                Button(
                    onClick = { onStep(shown + 1) },
                    enabled = shown < steps.size, modifier = Modifier.testTag("stepper_next")
                ) { Text(stringResource(R.string.stepper_next)) }
                TextButton(onClick = { onStep(0) }, enabled = shown > 0) { Text(stringResource(R.string.stepper_restart)) }
                Spacer(Modifier.weight(1f))
                Text("$shown/${steps.size}", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The open message: what happens and, for every side that changed, from which state to which and what that state means. */
@Composable
private fun StepCard(trace: ProtocolTrace, step: TraceStep, before: Map<String, String>, after: Map<String, String>, changed: Set<String>) {
    PlainCard(modifier = Modifier.testTag("stepper_step")) {
        Text("${step.from} → ${step.to}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(step.message, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
        Text(step.detailRu, style = MaterialTheme.typography.bodyMedium)
        if (step.lost) Text(stringResource(R.string.stepper_lost), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
        trace.actors.filter { it in changed }.forEach { actor ->
            Column {
                Text(
                    "$actor: ${before[actor].orEmpty().ifBlank { "—" }} → ${after[actor]}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary
                )
                ProtocolStepper.describe(trace.guide, after[actor].orEmpty())?.let {
                    Text(it.meaningRu, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun FieldsCard(fields: List<TraceField>) {
    PlainCard(modifier = Modifier.testTag("stepper_fields")) {
        Text(stringResource(R.string.stepper_fields), style = MaterialTheme.typography.titleSmall)
        fields.forEachIndexed { i, f ->
            if (i > 0) ListDivider(inset = 0.dp)
            NamedValue(f.name, f.value, f.noteRu)
        }
    }
}

/** A name with a monospace value on one line and an explanation below. */
@Composable
private fun NamedValue(name: String, value: String, note: String) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(name, Modifier.weight(0.4f), style = MaterialTheme.typography.labelLarge)
            Text(value, Modifier.weight(0.6f), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
        }
        if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FaultCard(fault: TraceFault) {
    PlainCard(modifier = Modifier.testTag("stepper_fault")) {
        Text(stringResource(R.string.stepper_fault_cause), style = MaterialTheme.typography.titleSmall)
        Text(fault.explanationRu, style = MaterialTheme.typography.bodyMedium)
        if (fault.evidence.isNotBlank()) CliTerminalBox(code = fault.evidence, headerLabel = stringResource(R.string.stepper_fault_evidence))
    }
}

@Composable
private fun AskCard(ai: StepperAiUiState, onExplain: (String) -> Unit) {
    var question by rememberSaveable { mutableStateOf("") }
    PlainCard {
        Text(stringResource(R.string.stepper_ask_title), style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = question, onValueChange = { question = it },
            placeholder = { Text(stringResource(R.string.stepper_ask_hint)) },
            modifier = Modifier.fillMaxWidth().testTag("stepper_ask_input")
        )
        OutlinedButton(
            onClick = { onExplain(question.trim()) },
            enabled = !ai.isCoaching, modifier = Modifier.testTag("stepper_ai_explain")
        ) {
            BusyButtonIcon(busy = ai.isCoaching)
            Text(stringResource(if (question.isBlank()) R.string.stepper_ask_more else R.string.stepper_ask_send))
        }
        ai.coachText?.let { MarkdownLiteText(it, Modifier.testTag("stepper_ai_text")) }
        ai.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }
}

/** The reference tab: state machine, timers, typical failures, further reading. */
@Composable
private fun TraceGuidePage(
    trace: ProtocolTrace,
    progress: StepperProgress,
    ai: StepperAiUiState,
    isCustom: Boolean,
    onWriteGuide: () -> Unit,
    onOpenFault: (Int) -> Unit,
    topicTitle: (String) -> String?,
    onOpenTopic: (String) -> Unit
) {
    val uriHandler = LocalUriHandler.current
    val guide = trace.guide
    val now = ProtocolStepper.statesAt(trace.initialFor(progress.fault), progress.fault?.steps ?: trace.steps, progress.shown)
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("stepper_guide"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (guide.isEmpty && isCustom) {
            item {
                PlainCard {
                    Text(stringResource(R.string.stepper_guide_empty), style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = onWriteGuide, enabled = !ai.isWritingGuide, modifier = Modifier.testTag("stepper_write_guide")) {
                        BusyButtonIcon(busy = ai.isWritingGuide)
                        Text(stringResource(R.string.stepper_guide_write))
                    }
                    ai.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        if (guide.states.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.stepper_guide_states)) }
            item {
                PlainCard {
                    guide.states.forEachIndexed { i, s ->
                        if (i > 0) ListDivider(inset = 0.dp)
                        StateEntry(s, here = trace.actors.filter { ProtocolStepper.normalize(now[it].orEmpty()) == ProtocolStepper.normalize(s.name) })
                    }
                }
            }
        }
        if (guide.timers.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.stepper_guide_timers)) }
            item {
                PlainCard {
                    guide.timers.forEachIndexed { i, t ->
                        if (i > 0) ListDivider(inset = 0.dp)
                        NamedValue(t.name, t.value, t.effectRu)
                    }
                }
            }
        }
        if (trace.faults.isNotEmpty()) {
            item { SectionTitle(stringResource(R.string.stepper_guide_faults)) }
            item {
                ListGroup {
                    trace.faults.forEachIndexed { i, f ->
                        if (i > 0) ListDivider()
                        ListRow(
                            f.titleRu, subtitle = f.symptomRu, icon = Icons.Rounded.BugReport,
                            accent = MaterialTheme.colorScheme.error, tag = "stepper_guide_fault_$i", onClick = { onOpenFault(i) }
                        )
                    }
                }
            }
        }
        val links = ProtocolStepper.links(trace)
        val topic = guide.topicId?.let { id -> topicTitle(id)?.let { id to it } }
        if (links.isNotEmpty() || topic != null) {
            item { SectionTitle(stringResource(R.string.stepper_guide_more)) }
            item {
                ListGroup {
                    if (topic != null) {
                        ListRow(
                            topic.second, subtitle = stringResource(R.string.stepper_guide_topic), icon = Icons.Rounded.School,
                            tag = "stepper_guide_topic", onClick = { onOpenTopic(topic.first) }
                        )
                    }
                    links.forEachIndexed { i, l ->
                        if (i > 0 || topic != null) ListDivider()
                        // openUri throws when the device has no browser; there is nothing to open then.
                        ListRow(l.label, icon = Icons.Rounded.Description, onClick = { runCatching { uriHandler.openUri(l.url) } })
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** [here]: the sides that are in this state at the step open in the exchange. */
@Composable
private fun StateEntry(state: TraceState, here: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(state.name, style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
            here.forEach { MonoBadge(it) }
        }
        Text(state.meaningRu, style = MaterialTheme.typography.bodyMedium)
        if (state.exitRu.isNotBlank()) {
            Text(
                stringResource(R.string.stepper_guide_exit, state.exitRu),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun StatesRow(trace: ProtocolTrace, states: Map<String, String>, changed: Set<String>) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        trace.actors.forEach { actor ->
            val highlight = actor in changed
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp),
                color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(actor, style = MaterialTheme.typography.labelLarge)
                    Text(
                        states[actor].orEmpty().ifBlank { "—" },
                        style = if (trace.actors.size > 2) MaterialTheme.typography.labelMedium else MaterialTheme.typography.titleSmall,
                        fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("stepper_state_${trace.actors.indexOf(actor)}")
                    )
                }
            }
        }
    }
}

/** Sequence diagram of the whole run, one lane per actor: the open message is highlighted, later ones are dimmed, a tap opens a message. */
@Composable
private fun Ladder(trace: ProtocolTrace, steps: List<TraceStep>, shown: Int, onStep: (Int) -> Unit) {
    val ok = MaterialTheme.colorScheme.primary
    val bad = MaterialTheme.colorScheme.error
    val lane = MaterialTheme.colorScheme.outlineVariant
    val n = trace.actors.size
    // Two lanes stand at the edges; more are centred under equal columns, like their names.
    fun laneX(i: Int): Float = if (n <= 2) (if (i == 0) 0.06f else 0.94f) else (i + 0.5f) / n
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth()) {
            trace.actors.forEachIndexed { i, a ->
                Text(
                    a, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = if (n > 2) TextAlign.Center else if (i == 0) TextAlign.Start else TextAlign.End
                )
            }
        }
        steps.forEachIndexed { index, step ->
            val open = index == shown - 1
            Box(
                Modifier.fillMaxWidth().height(50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (open) ok.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable { onStep(index + 1) }
                    .testTag("stepper_message_$index")
                    .alpha(if (index < shown) 1f else 0.55f)
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    trace.actors.indices.forEach { i ->
                        val x = size.width * laneX(i)
                        drawLine(lane, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2f)
                    }
                    val y = size.height * 0.8f
                    val color = if (step.lost) bad else ok
                    val xs = size.width * laneX(trace.actors.indexOf(step.from).coerceAtLeast(0))
                    val xe = size.width * laneX(trace.actors.indexOf(step.to).coerceAtLeast(0))
                    val endX = if (step.lost) (xs + xe) / 2f else xe
                    drawLine(
                        color, Offset(xs, y), Offset(endX, y), strokeWidth = 4f, cap = StrokeCap.Round,
                        pathEffect = if (step.lost) PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) else null
                    )
                    if (step.lost) {
                        val r = 10f
                        drawLine(color, Offset(endX - r, y - r), Offset(endX + r, y + r), strokeWidth = 4f)
                        drawLine(color, Offset(endX - r, y + r), Offset(endX + r, y - r), strokeWidth = 4f)
                    } else {
                        val d = if (xs <= xe) -1f else 1f
                        val a = 14f
                        drawLine(color, Offset(xe, y), Offset(xe + d * a, y - a * 0.6f), strokeWidth = 4f, cap = StrokeCap.Round)
                        drawLine(color, Offset(xe, y), Offset(xe + d * a, y + a * 0.6f), strokeWidth = 4f, cap = StrokeCap.Round)
                    }
                }
                Text(
                    step.message,
                    modifier = Modifier.align(Alignment.TopCenter).padding(start = 28.dp, end = 28.dp, top = 4.dp),
                    style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (step.lost) bad else Color.Unspecified
                )
            }
        }
    }
}
