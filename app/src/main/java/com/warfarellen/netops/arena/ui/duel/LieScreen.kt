package com.warfarellen.netops.arena.ui.duel

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.CorrectionGrade
import com.warfarellen.netops.arena.data.content.LieBank
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.LieRun
import com.warfarellen.netops.arena.model.LieTask
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

/** "Catch the AI lying": a list of tasks, then one task with its statements and the verdict. */
@Composable
fun LieScreen(controller: LieController, level: EngineerLevel, aiConfigured: Boolean, onExit: () -> Unit, onOpenTopic: (String) -> Unit) {
    val state by controller.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { controller.load() }
    val task = state.task
    val back = { if (task != null) controller.close() else onExit() }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().testTag("lie_screen")) {
        ScreenTopBar(
            title = task?.title ?: stringResource(R.string.lie_title),
            onBack = back,
            applyStatusBarInsets = false,
            actions = { AiModeButton(AiActivity.LIE) }
        )
        val run = state.run
        if (task == null || run == null) LieList(state, level, controller)
        else key(task.id) {
            LieProgress(task, run, state)
            LieRound(
                task, run, state, aiConfigured, controller,
                onNext = state.tasks.let { all -> all.firstOrNull { it.id !in state.won && it.id != task.id } ?: all.first { it.id != task.id } }
                    .let { next -> { controller.open(next.id) } },
                onOpenTopic = onOpenTopic
            )
        }
    }
}

@Composable
private fun levelText(level: Int) = stringResource(
    when (level) { 1 -> R.string.lie_level_1; 2 -> R.string.lie_level_2; else -> R.string.lie_level_3 }
)

@Composable
private fun LieList(state: LieUiState, level: EngineerLevel, controller: LieController) {
    var topic by rememberSaveable { mutableStateOf("") }
    var picked by rememberSaveable { mutableStateOf(level) }
    LazyColumn(Modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.lie_intro), icon = Icons.Rounded.Gavel) }
        item {
            val all = state.tasks
            val won = all.count { it.id in state.won }
            PlainCard(Modifier.testTag("lie_total")) {
                Text(stringResource(R.string.lie_total, won, all.size), style = MaterialTheme.typography.titleSmall)
                LinearProgressIndicator(progress = { won.toFloat() / all.size }, modifier = Modifier.fillMaxWidth(), color = successColor(), drawStopIndicator = {})
                val next = all.firstOrNull { it.id !in state.won }
                if (next != null) Button(onClick = { controller.open(next.id) }, modifier = Modifier.fillMaxWidth().testTag("lie_continue")) {
                    Text(stringResource(if (won == 0) R.string.lie_begin else R.string.lie_continue))
                }
            }
        }
        item {
            PlainCard {
                Text(stringResource(R.string.lie_new_title), style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = topic,
                    onValueChange = { topic = it },
                    placeholder = { Text(stringResource(R.string.lie_topic)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("lie_topic")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilterDropdown(
                        label = stringResource(R.string.lie_level),
                        options = EngineerLevel.entries.map { it.titleRu },
                        selectedIndex = picked.ordinal,
                        onSelect = { picked = EngineerLevel.entries[it] },
                        modifier = Modifier.weight(1f),
                        tag = "lie_level"
                    )
                    Button(onClick = { controller.generate(topic, picked) }, enabled = !state.isGenerating, modifier = Modifier.testTag("lie_generate")) {
                        BusyButtonIcon(busy = state.isGenerating)
                        Text(stringResource(R.string.lie_generate))
                    }
                }
                state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
        if (state.custom.isNotEmpty()) {
            item { Text(stringResource(R.string.lie_custom), style = MaterialTheme.typography.titleSmall) }
            items(state.custom, key = { it.id }) { t ->
                PlainCard {
                    TaskRow(t, t.id in state.won) { controller.open(t.id) }
                    TextButton(onClick = { controller.delete(t.id) }) { Text(stringResource(R.string.lie_delete)) }
                }
            }
        }
        item { Text(stringResource(R.string.lie_builtin), style = MaterialTheme.typography.titleSmall) }
        item {
            ListGroup {
                LieBank.tasks.forEachIndexed { i, t ->
                    if (i > 0) ListDivider()
                    TaskRow(t, t.id in state.won) { controller.open(t.id) }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun TaskRow(task: LieTask, isWon: Boolean, onOpen: () -> Unit) {
    val level = levelText(task.level)
    ListRow(
        task.title,
        subtitle = if (isWon) stringResource(R.string.lie_won, level) else level,
        icon = if (isWon) Icons.Rounded.CheckCircle else Icons.Rounded.Gavel,
        accent = if (isWon) successColor() else MaterialTheme.colorScheme.tertiary,
        tag = "lie_open_${task.id}",
        onClick = onOpen
    )
}

/** Stays above the statements, so that the state of the attempt is always in sight. */
@Composable
private fun LieProgress(task: LieTask, run: LieRun, state: LieUiState) {
    val total = task.statements.size
    val left = if (run.isOver) 0 else run.suspects(task).size
    Column(Modifier.gutter().padding(vertical = 8.dp).testTag("lie_progress"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (run.isOver) stringResource(R.string.lie_total, state.tasks.count { it.id in state.won }, state.tasks.size) else stringResource(R.string.lie_suspects, left, total),
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).testTag("lie_suspects")
            )
            if (!run.isOver) {
                val tries = pluralStringResource(R.plurals.lie_tries, run.triesLeft, run.triesLeft)
                Row(Modifier.semantics(mergeDescendants = true) { contentDescription = tries }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    repeat(LieRun.MAX_MISSES) { i ->
                        val isLeft = i < run.triesLeft
                        Icon(
                            if (isLeft) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, contentDescription = null, modifier = Modifier.size(18.dp),
                            tint = if (isLeft) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline
                        )
                    }
                }
                if (task.id !in state.won) Text(
                    stringResource(R.string.lie_xp, run.copy(isCaught = true).xp(task.level, isExplained = false)),
                    style = MaterialTheme.typography.titleSmall, color = successColor()
                )
            }
        }
        val share = if (run.isOver) state.tasks.count { it.id in state.won }.toFloat() / state.tasks.size else (total - left).toFloat() / (total - 1)
        LinearProgressIndicator(progress = { share.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), drawStopIndicator = {})
    }
}

@Composable
private fun LieRound(
    task: LieTask, run: LieRun, state: LieUiState, aiConfigured: Boolean, controller: LieController,
    onNext: () -> Unit, onOpenTopic: (String) -> Unit
) {
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    var correction by rememberSaveable { mutableStateOf("") }
    val list = rememberLazyListState()
    LaunchedEffect(run.missed.size, run.isOver) {
        // A missed statement cannot be picked again, and a new attempt starts clean.
        if (run.isOver || picked in run.missed) picked = null
        if (!run.isOver && run.missed.isEmpty()) correction = ""
        if (run.isOver) list.animateScrollToItem(0)
    }
    LazyColumn(Modifier.fillMaxSize().imePadding().gutter().testTag("lie_round"), state = list, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item(key = "head") {
            if (run.isOver) Verdict(task, run, state, onNext, onRetry = { controller.open(task.id) }, onOpenTopic)
            else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(task.intro, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.lie_pick), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        itemsIndexed(task.statements, key = { i, _ -> i }) { i, text ->
            Statement(i, text, task, run, state, isPicked = picked == i, aiConfigured, onPick = { picked = if (picked == i) null else i }, onDispute = { controller.dispute(i) }, onClear = { controller.toggleCleared(i); if (picked == i) picked = null }) {
                OutlinedTextField(
                    value = correction,
                    onValueChange = { correction = it },
                    label = { Text(stringResource(R.string.lie_correction)) },
                    supportingText = if (aiConfigured) { { Text(stringResource(R.string.lie_correction_hint)) } } else null,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("lie_correction")
                )
                Button(onClick = { controller.accuse(i, correction) }, enabled = !state.isDisputing, modifier = Modifier.fillMaxWidth().testTag("lie_accuse")) {
                    Text(stringResource(R.string.lie_accuse))
                }
            }
        }
        if (!run.isOver) item(key = "give_up") {
            TextButton(onClick = controller::giveUp, modifier = Modifier.testTag("lie_give_up")) { Text(stringResource(R.string.lie_give_up)) }
        }
        state.runError?.let { item(key = "error") { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) } }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun Statement(
    index: Int, text: String, task: LieTask, run: LieRun, state: LieUiState, isPicked: Boolean, aiConfigured: Boolean,
    onPick: () -> Unit, onDispute: () -> Unit, onClear: () -> Unit, answer: @Composable () -> Unit
) {
    val dispute = state.dispute?.takeIf { it.first == index }?.second
    val isMissed = index in run.missed
    val isFalse = (run.isOver && index == task.lieIndex) || dispute?.isFalse == true
    val mark = when { isFalse -> MaterialTheme.colorScheme.error; isMissed -> successColor(); isPicked -> MaterialTheme.colorScheme.primary; else -> null }
    PlainCard(
        modifier = Modifier.testTag("lie_statement_$index").semantics { selected = isPicked },
        accent = mark,
        onClick = if (run.isOver || isMissed) null else onPick
    ) {
        val isCleared = index in run.cleared && !run.isOver
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                color = if (isCleared) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            if (!run.isOver && !isMissed) {
                val label = stringResource(if (isCleared) R.string.lie_unclear else R.string.lie_clear)
                IconToggleButton(
                    checked = isCleared, onCheckedChange = { onClear() }, enabled = !state.isDisputing && (isCleared || run.suspects(task).size > 1),
                    modifier = Modifier.testTag("lie_clear_$index")
                ) { Icon(if (isCleared) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, contentDescription = label) }
            }
        }
        if (isCleared) Text(stringResource(R.string.lie_cleared), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (isFalse || isMissed) {
            Text(
                stringResource(if (isFalse) R.string.lie_is_false else if (run.isOver) R.string.lie_is_true else R.string.lie_missed),
                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
                color = if (isFalse) MaterialTheme.colorScheme.error else successColor()
            )
        }
        if (dispute != null) {
            Text(stringResource(if (dispute.isFalse) R.string.lie_dispute_yes else R.string.lie_dispute_no, dispute.comment), style = MaterialTheme.typography.bodySmall)
        } else if (isMissed && aiConfigured && !run.isWon && !run.gaveUp) {
            TextButton(onClick = onDispute, enabled = !state.isDisputing, modifier = Modifier.testTag("lie_dispute_$index")) {
                BusyButtonIcon(busy = state.isDisputing)
                Text(stringResource(R.string.lie_dispute))
            }
        }
        if (isPicked && !run.isOver && !isMissed) answer()
    }
}

@Composable
private fun Verdict(task: LieTask, run: LieRun, state: LieUiState, onNext: () -> Unit, onRetry: () -> Unit, onOpenTopic: (String) -> Unit) {
    PlainCard(accent = if (run.isWon) successColor() else MaterialTheme.colorScheme.error, modifier = Modifier.testTag("lie_verdict")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(if (run.isCaught) R.string.lie_caught else if (run.disputeWon) R.string.lie_dispute_won else R.string.lie_lost),
                style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)
            )
            state.xp?.takeIf { it > 0 }?.let {
                Text(stringResource(R.string.lie_xp, it), style = MaterialTheme.typography.titleMedium, color = successColor(), modifier = Modifier.testTag("lie_xp"))
            }
        }
        Part(R.string.lie_truth, task.truth)
        if (run.isCaught && run.correction.isNotBlank()) Part(R.string.lie_yours, run.correction)
        if (state.isReviewing) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BusySpinner()
                Text(stringResource(R.string.lie_reviewing), style = MaterialTheme.typography.bodyMedium)
            }
        }
        state.review?.let { r ->
            val title = when (r.grade) {
                CorrectionGrade.RIGHT -> R.string.lie_grade_right
                CorrectionGrade.PARTIAL -> R.string.lie_grade_partial
                CorrectionGrade.WRONG -> R.string.lie_grade_wrong
            }
            Part(title, r.comment)
        }
        Part(R.string.lie_proof, task.proof)
        Part(R.string.lie_cost, task.cost)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { task.topicId?.let(onOpenTopic) ?: onRetry() }, modifier = Modifier.weight(1f).testTag("lie_after")
            ) { Text(stringResource(if (task.topicId != null) R.string.lie_open_topic else R.string.lie_again)) }
            Button(onClick = onNext, modifier = Modifier.weight(1f).testTag("lie_next")) {
                Text(stringResource(R.string.lie_next))
            }
        }
    }
}

@Composable
private fun Part(title: Int, text: String) {
    if (text.isBlank()) return
    Column {
        Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
