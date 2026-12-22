package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Button
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.warfarellen.netops.arena.data.ai.StepperProgress
import com.warfarellen.netops.arena.data.ai.StepperSnapshot
import com.warfarellen.netops.arena.ui.coach.StepperAiUiState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.content.ProtocolTraceBank
import com.warfarellen.netops.arena.model.ProtocolStepper
import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceStep
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.gutter

/**
 * Step-through protocol debugger: the learner advances one message at a time, sees every side's state,
 * predicts the next state before it is shown, and diagnoses broken runs.
 */
@Composable
fun ProtocolStepperScreen(
    onExit: () -> Unit,
    traces: List<ProtocolTrace> = ProtocolTraceBank.traces,
    ai: StepperAiUiState = StepperAiUiState(),
    onGenerate: (String) -> Unit = {},
    onCoach: (ProtocolTrace, StepperProgress, Boolean) -> Unit = { _, _, _ -> },
    onClearCoach: () -> Unit = {},
    onDeleteCustom: (String) -> Unit = {},
    onConsumeOpen: () -> Unit = {},
    onLoadCustom: () -> Unit = {},
    /** Spoiler-free text about what is on screen, for the AI assistant; null when the screen is left. */
    onSnapshot: (String?) -> Unit = {}
) {
    var traceId by rememberSaveable { mutableStateOf<String?>(null) }
    // -1 = normal run, otherwise the index of the fault being debugged.
    var faultIndex by rememberSaveable { mutableIntStateOf(-1) }
    val allTraces = traces + ai.custom
    val trace = allTraces.firstOrNull { it.id == traceId }

    LaunchedEffect(Unit) { onLoadCustom() }
    // The assistant (or a fresh AI trace) asked to open a trace, possibly straight into a broken run.
    LaunchedEffect(ai.openTraceId, allTraces.size) {
        val id = ai.openTraceId ?: return@LaunchedEffect
        val target = allTraces.firstOrNull { it.id == id } ?: return@LaunchedEffect
        traceId = id
        faultIndex = ai.openRun.coerceIn(-1, target.faults.size - 1)
        onConsumeOpen()
    }
    DisposableEffect(Unit) { onDispose { onSnapshot(null) } }
    if (trace == null) LaunchedEffect(allTraces.size) { onSnapshot(StepperSnapshot.listText(allTraces)) }

    BackHandler {
        if (trace != null) { traceId = null; faultIndex = -1 } else onExit()
    }

    Column(Modifier.fillMaxSize().testTag("protocol_stepper")) {
        ScreenTopBar(
            title = trace?.titleRu ?: stringResource(R.string.stepper_title),
            subtitle = trace?.rfcRef ?: stringResource(R.string.stepper_subtitle),
            onBack = { if (trace != null) { traceId = null; faultIndex = -1 } else onExit() },
            applyStatusBarInsets = false
        )
        if (trace == null) {
            TraceList(ai.custom + traces, ai, onGenerate, onDeleteCustom) { traceId = it.id; faultIndex = -1 }
        } else {
            val fault = trace.faults.getOrNull(faultIndex)
            // The key resets all per-run state when the run changes.
            androidx.compose.runtime.key(trace.id, faultIndex) {
                TraceRun(trace, fault, ai, onCoach, onClearCoach, onSnapshot, onSelectRun = { faultIndex = it })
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
    fault: TraceFault?,
    ai: StepperAiUiState,
    onCoach: (ProtocolTrace, StepperProgress, Boolean) -> Unit,
    onClearCoach: () -> Unit,
    onSnapshot: (String?) -> Unit,
    onSelectRun: (Int) -> Unit
) {
    val steps = fault?.steps ?: trace.steps
    var shown by rememberSaveable { mutableIntStateOf(0) }
    // Predictions: step index -> answered correctly (absent = not answered yet; value kept after reveal).
    var results by rememberSaveable { mutableStateOf<Map<Int, Boolean>>(emptyMap()) }
    var input by rememberSaveable { mutableStateOf("") }
    var diagnosisInput by rememberSaveable { mutableStateOf("") }
    var diagnosisResult by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // Which of the two AI buttons is waiting for the answer.
    var hintAsked by rememberSaveable { mutableStateOf(true) }

    val states = ProtocolStepper.statesAt(trace.initialStates, steps, shown)
    val changed = if (shown > 0) ProtocolStepper.changedActors(trace.initialStates, steps, shown - 1) else emptySet()
    val next = steps.getOrNull(shown)
    // A pending prediction blocks the reveal of the next step until it is checked or skipped.
    val pending = next?.predict?.takeIf { fault == null && !results.containsKey(shown) }

    val progress = StepperProgress(fault, shown, results, diagnosisResult != null)
    // What the assistant may see: the learner's own position, never an unrevealed answer.
    LaunchedEffect(trace.id, fault?.id, shown, results, diagnosisResult) {
        onSnapshot(StepperSnapshot.text(trace, progress))
        onClearCoach()
    }

    Column(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.weight(1f).gutter(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = fault == null, onClick = { onSelectRun(-1) },
                    label = { Text(stringResource(R.string.stepper_normal_run)) },
                    modifier = Modifier.testTag("stepper_run_normal")
                )
            }
            if (trace.faults.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    trace.faults.forEachIndexed { i, f ->
                        FilterChip(
                            selected = fault?.id == f.id, onClick = { onSelectRun(i) },
                            label = { Text(f.titleRu) },
                            modifier = Modifier.testTag("stepper_run_fault_$i")
                        )
                    }
                }
            }
        }
        if (fault != null) {
            item { InfoNote(fault.symptomRu, icon = Icons.Rounded.BugReport, accent = MaterialTheme.colorScheme.error) }
        }
        item { StatesRow(trace, states, changed) }
        item { Ladder(trace, steps.take(shown)) }

        if (shown > 0) {
            val last = steps[shown - 1]
            item {
                PlainCard {
                    Text("${last.from} → ${last.to}: ${last.message}", style = MaterialTheme.typography.titleSmall, fontFamily = FontFamily.Monospace)
                    Text(last.detailRu, style = MaterialTheme.typography.bodyMedium)
                    if (last.lost) Text(stringResource(R.string.stepper_lost), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (pending != null) {
            item {
                PlainCard(accent = MaterialTheme.colorScheme.primary) {
                    Text(stringResource(R.string.stepper_predict_title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "${next.from} → ${next.to}: ${next.message}",
                        style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace
                    )
                    Text(pending.prompt, style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = input, onValueChange = { input = it },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("stepper_predict_input"),
                        label = { Text(stringResource(R.string.stepper_predict_hint)) }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                results = results + (shown to ProtocolStepper.isCorrect(input, pending.answers))
                                input = ""
                                shown += 1
                            },
                            modifier = Modifier.testTag("stepper_predict_check")
                        ) { Text(stringResource(R.string.stepper_check)) }
                        TextButton(
                            onClick = { results = results + (shown to false); input = ""; shown += 1 },
                            modifier = Modifier.testTag("stepper_predict_skip")
                        ) { Text(stringResource(R.string.stepper_show)) }
                    }
                }
            }
        } else if (shown > 0 && results.containsKey(shown - 1) && steps[shown - 1].predict != null && fault == null) {
            val ok = results[shown - 1] == true
            val p = steps[shown - 1].predict!!
            item {
                InfoNote(
                    if (ok) stringResource(R.string.stepper_correct, p.actor, states[p.actor].orEmpty())
                    else stringResource(R.string.stepper_wrong, p.actor, states[p.actor].orEmpty()),
                    accent = if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error
                )
            }
        }

        if (fault == null && results.isNotEmpty() && shown == steps.size) {
            val correct = results.count { it.value }
            item {
                InfoNote(stringResource(R.string.stepper_score, correct, results.size), accent = MaterialTheme.colorScheme.tertiary)
            }
        }

        if (fault != null && shown == steps.size) {
            item {
                PlainCard(accent = MaterialTheme.colorScheme.error) {
                    Text(stringResource(R.string.stepper_diagnose), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                    Text(fault.questionRu, style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = diagnosisInput, onValueChange = { diagnosisInput = it },
                        singleLine = true, modifier = Modifier.fillMaxWidth().testTag("stepper_diagnose_input"),
                        label = { Text(stringResource(R.string.stepper_predict_hint)) }
                    )
                    Button(
                        onClick = { diagnosisResult = ProtocolStepper.isCorrect(diagnosisInput, fault.answers) },
                        modifier = Modifier.testTag("stepper_diagnose_check")
                    ) { Text(stringResource(R.string.stepper_check)) }
                    diagnosisResult?.let { ok ->
                        Text(
                            (if (ok) stringResource(R.string.stepper_diagnose_ok) else stringResource(R.string.stepper_diagnose_bad, fault.answers.first())) +
                                "\n" + fault.explanationRu,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        item {
            PlainCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { hintAsked = true; onCoach(trace, progress, true) },
                        enabled = !ai.isCoaching, modifier = Modifier.testTag("stepper_ai_hint")
                    ) {
                        BusyButtonIcon(busy = ai.isCoaching && hintAsked)
                        Text(stringResource(R.string.stepper_ai_hint))
                    }
                    OutlinedButton(
                        onClick = { hintAsked = false; onCoach(trace, progress, false) },
                        enabled = !ai.isCoaching && shown > 0, modifier = Modifier.testTag("stepper_ai_explain")
                    ) {
                        BusyButtonIcon(busy = ai.isCoaching && !hintAsked)
                        Text(stringResource(R.string.stepper_ai_explain))
                    }
                }
                if (ai.isCoaching) Text(stringResource(R.string.stepper_ai_thinking), style = MaterialTheme.typography.bodySmall)
                ai.coachText?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("stepper_ai_text")) }
                ai.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
    Surface(color = MaterialTheme.colorScheme.background) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { if (shown > 0) shown -= 1 },
                    enabled = shown > 0, modifier = Modifier.testTag("stepper_back")
                ) { Text(stringResource(R.string.stepper_back)) }
                Button(
                    onClick = { shown += 1 },
                    enabled = next != null && pending == null, modifier = Modifier.testTag("stepper_next")
                ) { Text(stringResource(R.string.stepper_next)) }
                TextButton(onClick = { shown = 0; results = emptyMap(); input = ""; diagnosisResult = null; diagnosisInput = "" }) {
                    Text(stringResource(R.string.stepper_restart))
                }
                Spacer(Modifier.weight(1f))
                Text("$shown/${steps.size}", style = MaterialTheme.typography.labelLarge)
            }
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
                        style = MaterialTheme.typography.titleMedium, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.testTag("stepper_state_${trace.actors.indexOf(actor)}")
                    )
                }
            }
        }
    }
}

/** Sequence diagram of the messages revealed so far (two-actor traces; the first actor is the left lane). */
@Composable
private fun Ladder(trace: ProtocolTrace, steps: List<TraceStep>) {
    if (steps.isEmpty()) return
    val ok = MaterialTheme.colorScheme.primary
    val bad = MaterialTheme.colorScheme.error
    val lane = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        steps.forEach { step ->
            val leftToRight = trace.actors.indexOf(step.from) <= trace.actors.indexOf(step.to)
            Box(Modifier.fillMaxWidth().height(46.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val xl = size.width * 0.12f
                    val xr = size.width * 0.88f
                    drawLine(lane, Offset(xl, 0f), Offset(xl, size.height), strokeWidth = 2f)
                    drawLine(lane, Offset(xr, 0f), Offset(xr, size.height), strokeWidth = 2f)
                    val y = size.height * 0.72f
                    val color = if (step.lost) bad else ok
                    val xs = if (leftToRight) xl else xr
                    val xe = if (leftToRight) xr else xl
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
                        val d = if (leftToRight) -1f else 1f
                        val a = 14f
                        drawLine(color, Offset(xe, y), Offset(xe + d * a, y - a * 0.6f), strokeWidth = 4f, cap = StrokeCap.Round)
                        drawLine(color, Offset(xe, y), Offset(xe + d * a, y + a * 0.6f), strokeWidth = 4f, cap = StrokeCap.Round)
                    }
                }
                Text(
                    step.message,
                    modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 36.dp),
                    style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center, maxLines = 2,
                    color = if (step.lost) bad else Color.Unspecified
                )
            }
        }
    }
}
