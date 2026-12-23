package com.warfarellen.netops.arena.ui.duel

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.content.ExplainBank
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.ExplainPlan
import com.warfarellen.netops.arena.model.ExplainResult
import com.warfarellen.netops.arena.model.ExplainRun
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

/** "Explain it to me": choose a topic, talk to the novice, see how the novice solves problems with your explanation. */
@Composable
fun ExplainScreen(controller: ExplainController, level: EngineerLevel, aiConfigured: Boolean, onExit: () -> Unit, onOpenTopic: (String) -> Unit) {
    val state by controller.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { controller.load() }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val plan = state.plan
    val result = state.result
    val back: () -> Unit = {
        when {
            plan == null -> onExit()
            result == null && state.turns > 0 -> leaving = true
            else -> controller.close()
        }
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().testTag("explain_screen")) {
        ScreenTopBar(
            title = stringResource(R.string.explain_title),
            subtitle = plan?.title,
            onBack = back,
            applyStatusBarInsets = false,
            actions = { AiModeButton(AiActivity.EXPLAIN) }
        )
        when {
            plan == null -> Cases(state, level, aiConfigured, controller)
            result != null -> Result(
                plan, result, state.proof, state.company, onAgain = { controller.open(plan.id) }, onOpenTopic = plan.lessonId?.let { id -> { onOpenTopic(id) } },
                onNext = { nextCase(state.cases.map { it.id }, state.best, plan.id)?.let(controller::open) ?: controller.close() }
            )
            state.run != null -> ChoiceTalk(plan, state.run!!, state, controller)
            else -> {
                Understood(plan, state.understood)
                TalkChat(
                    lines = state.talk,
                    isWaiting = state.isReplying || state.isExam,
                    waitingText = stringResource(if (state.isExam) R.string.explain_solving else R.string.explain_thinking, plan.novice.ifBlank { stringResource(R.string.explain_novice) }),
                    error = state.error,
                    placeholder = stringResource(R.string.explain_placeholder),
                    canWrite = !state.isExam && state.turnsLeft > 0,
                    onSend = controller::say,
                    modifier = Modifier.weight(1f),
                    draft = state.unsent
                ) {
                    if (!state.isExam) {
                        Text(
                            pluralStringResource(R.plurals.explain_left, state.turnsLeft, state.turnsLeft),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = controller::exam, enabled = state.turns > 0 && !state.isReplying,
                            modifier = Modifier.fillMaxWidth().testTag("explain_exam")
                        ) { Text(stringResource(R.string.explain_exam)) }
                }
            }
            }
        }
    }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.explain_leave_title)) },
            text = { Text(stringResource(R.string.explain_leave_text)) },
            confirmButton = { TextButton(onClick = { leaving = false; controller.close() }) { Text(stringResource(R.string.explain_leave_yes)) } },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.explain_leave_no)) } }
        )
    }
}

@Composable
private fun Cases(state: ExplainUiState, level: EngineerLevel, aiConfigured: Boolean, controller: ExplainController) {
    var topic by rememberSaveable(state.topic) { mutableStateOf(state.topic) }
    var picked by rememberSaveable { mutableStateOf(level) }
    LazyColumn(Modifier.fillMaxSize().imePadding().gutter().testTag("explain_cases"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.explain_intro), icon = Icons.Rounded.RecordVoiceOver) }
        // From a lesson the player has come for its topic, otherwise for the next case.
        val newCase: @Composable () -> Unit = {
            NewCaseCard(R.string.explain_new_title, R.string.explain_topic, topic, { topic = it }, picked, { picked = it }, state.isPreparing, state.error, "explain") { controller.generate(topic, picked) }
        }
        if (state.topic.isNotBlank()) item { newCase() }
        item {
            ShelfProgress(state.cases.map { it.id }, state.best, R.string.explain_total, "explain", onNext = controller::open) {
                if (aiConfigured) FilterDropdown(
                    label = stringResource(R.string.explain_way), options = listOf(stringResource(R.string.explain_way_words), stringResource(R.string.explain_way_choices)),
                    selectedIndex = if (state.prefersChoices) 1 else 0, onSelect = { controller.setChoices(it == 1) }, modifier = Modifier.fillMaxWidth(), tag = "explain_way"
                ) else Text(stringResource(R.string.explain_no_ai), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (state.topic.isBlank()) item { newCase() }
        if (state.custom.isNotEmpty()) {
            item { Text(stringResource(R.string.explain_custom), style = MaterialTheme.typography.titleSmall) }
            items(state.custom, key = { it.id }) { c ->
                PlainCard {
                    CaseRow(c.id, c.title, levelText(c.level), state.best[c.id], Icons.Rounded.RecordVoiceOver) { controller.open(c.id) }
                    TextButton(onClick = { controller.delete(c.id) }) { Text(stringResource(R.string.lie_delete)) }
                }
            }
        }
        item { Text(stringResource(R.string.explain_builtin), style = MaterialTheme.typography.titleSmall) }
        item {
            ListGroup {
                ExplainBank.cases.forEachIndexed { i, c ->
                    if (i > 0) ListDivider()
                    CaseRow(c.id, c.title, levelText(c.level), state.best[c.id], Icons.Rounded.RecordVoiceOver) { controller.open(c.id) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** Stays above the talk: how much of the subject has reached the novice. An idea is named only when it has. */
@Composable
private fun Understood(plan: ExplainPlan, understood: Set<Int>) = PlainCard(Modifier.gutter().padding(vertical = 8.dp).testTag("explain_understood")) {
    val name = plan.novice.ifBlank { stringResource(R.string.explain_novice) }
    val all = plan.problems.size
    Text(stringResource(if (understood.size == all) R.string.explain_understood_all else R.string.explain_understood, name, understood.size, all), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(all) { i -> LinearProgressIndicator(progress = { if (i < understood.size) 1f else 0f }, modifier = Modifier.weight(1f), color = successColor(), gapSize = 0.dp, drawStopIndicator = {}) }
    }
    understood.sorted().forEach { i -> Text("✓ " + plan.problems[i].idea, style = MaterialTheme.typography.bodySmall, color = successColor(), maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

@Composable
private fun ColumnScope.ChoiceTalk(plan: ExplainPlan, run: ExplainRun, state: ExplainUiState, controller: ExplainController) {
    val name = plan.novice.ifBlank { stringResource(R.string.explain_novice) }
    val isOver = run.isOver(plan)
    StepProgress(
        run.step, plan.steps.size,
        if (isOver) stringResource(R.string.explain_ready_for_exam, name) else stringResource(R.string.explain_step, run.step + 1, plan.steps.size),
        if (isOver) null else stringResource(if (run.patience > 0) R.string.explain_patience else R.string.explain_no_patience, name)
    )
    TalkChat(
        lines = state.talk, isWaiting = false, waitingText = "", error = state.error, placeholder = "", canWrite = false, onSend = {}, modifier = Modifier.weight(1f)
    ) {
        if (isOver) Button(onClick = controller::exam, modifier = Modifier.fillMaxWidth().testTag("explain_exam")) { Text(stringResource(R.string.explain_go_exam)) }
        else ReadyAnswers(plan.steps[run.step].moves.map { it.text }, run.tried, "explain_move", controller::pick)
    }
}

@Composable
private fun Result(plan: ExplainPlan, result: ExplainResult, proof: Evidence?, company: LogEntry?, onAgain: () -> Unit, onNext: () -> Unit, onOpenTopic: (() -> Unit)?) {
    val name = plan.novice.ifBlank { stringResource(R.string.explain_novice) }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("explain_result"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard(accent = if (result.score == result.solved.size) successColor() else null) {
                Text(stringResource(R.string.explain_score, name, result.score, result.solved.size), style = MaterialTheme.typography.titleLarge)
                proof?.let { Proof(it, company) }
                Text(
                    stringResource(if (result.score == result.solved.size) R.string.explain_all else R.string.explain_not_all),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        itemsIndexed(plan.problems) { i, p ->
            val answer = result.answers[i]
            val isSolved = result.solved[i]
            val color = if (isSolved) successColor() else MaterialTheme.colorScheme.error
            PlainCard(accent = color, modifier = Modifier.testTag("explain_problem_$i")) {
                Text(p.question, style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        isSolved -> stringResource(R.string.explain_solved)
                        answer.choice == null -> stringResource(R.string.explain_not_told)
                        else -> stringResource(R.string.explain_wrong)
                    },
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color
                )
                answer.choice?.let { Labelled(stringResource(R.string.explain_choice, name), p.options[it]) }
                if (answer.thinking.isNotBlank()) Labelled(stringResource(R.string.explain_thought, name), answer.thinking)
                if (!isSolved) {
                    Labelled(stringResource(R.string.explain_right), p.options[p.answer])
                    Labelled(stringResource(R.string.explain_idea), p.idea)
                }
                Labelled(stringResource(R.string.explain_why), p.why)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAgain, modifier = Modifier.weight(1f).testTag("explain_again")) { Text(stringResource(R.string.lie_again)) }
                Button(onClick = onNext, modifier = Modifier.weight(1f).testTag("explain_next")) { Text(stringResource(R.string.explain_next)) }
            }
            if (onOpenTopic != null) TextButton(onClick = onOpenTopic, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.lie_open_topic)) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
internal fun Labelled(title: String, text: String) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
