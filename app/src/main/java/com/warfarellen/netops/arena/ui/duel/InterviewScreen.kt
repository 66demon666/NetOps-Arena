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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.content.InterviewBank
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.InterviewFeedback
import com.warfarellen.netops.arena.model.InterviewPlan
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

private fun InterviewTrack.titleRes() = when (this) {
    InterviewTrack.GENERAL -> R.string.interview_track_general
    InterviewTrack.ENTERPRISE -> R.string.interview_track_enterprise
    InterviewTrack.PROVIDER -> R.string.interview_track_provider
    InterviewTrack.DATACENTER -> R.string.interview_track_datacenter
    InterviewTrack.SECURITY -> R.string.interview_track_security
    InterviewTrack.CLOUD -> R.string.interview_track_cloud
}

@Composable
fun InterviewScreen(controller: InterviewController, level: EngineerLevel, aiConfigured: Boolean, onExit: () -> Unit) {
    val state by controller.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { controller.load() }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val run = state.run
    val feedback = state.feedback
    val back: () -> Unit = {
        when {
            run == null -> onExit()
            feedback == null && run.answered.isNotEmpty() -> leaving = true
            else -> controller.close()
        }
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().testTag("interview_screen")) {
        ScreenTopBar(
            title = run?.plan?.position?.ifBlank { null } ?: stringResource(R.string.interview_title),
            subtitle = run?.let {
                if (feedback != null || it.isOver) it.plan.company.ifBlank { null }
                else stringResource(R.string.interview_progress, it.topic + 1, it.plan.topics.size)
            },
            onBack = back,
            applyStatusBarInsets = false,
            actions = { AiModeButton(AiActivity.INTERVIEW) }
        )
        when {
            run == null -> Plans(state, level, aiConfigured, controller)
            feedback != null -> Feedback(
                run.plan, feedback, state.proof, state.company, isByModel = state.choices == null, onAgain = { controller.open(run.plan.id) },
                onNext = { nextCase(state.plans.map { it.id }, state.best, run.plan.id)?.let(controller::open) ?: controller.close() }
            )
            state.choices != null -> {
                StepProgress(run.topic, run.plan.topics.size, stringResource(R.string.interview_progress, run.topic + 1, run.plan.topics.size), run.plan.topics[run.topic].title)
                TalkChat(lines = run.talk, isWaiting = false, waitingText = "", error = null, placeholder = "", canWrite = false, onSend = {}, modifier = Modifier.weight(1f)) {
                    if (!run.isOver) ReadyAnswers(state.choices!!.options(run).map { it.text }, emptySet(), "interview_answer", controller::pick)
                }
            }
            else -> TalkChat(
                lines = run.talk,
                isWaiting = state.isReplying || state.isAssessing,
                waitingText = if (state.isAssessing) stringResource(R.string.interview_assessing)
                else stringResource(R.string.explain_thinking, run.plan.interviewer.ifBlank { stringResource(R.string.interview_interviewer) }),
                error = state.error,
                placeholder = stringResource(R.string.interview_placeholder),
                canWrite = !run.isOver,
                onSend = controller::say,
                modifier = Modifier.weight(1f),
                draft = state.unsent
            ) {
                if (run.isOver) {
                    if (!state.isAssessing) Button(onClick = controller::assess, modifier = Modifier.fillMaxWidth().testTag("interview_assess")) { Text(stringResource(R.string.interview_assess)) }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = controller::skip, enabled = !state.isReplying, modifier = Modifier.weight(1f).testTag("interview_skip")) { Text(stringResource(R.string.interview_skip)) }
                        OutlinedButton(onClick = controller::finish, enabled = !state.isReplying && run.answered.isNotEmpty(), modifier = Modifier.weight(1f).testTag("interview_finish")) { Text(stringResource(R.string.interview_finish)) }
                    }
                }
            }
        }
    }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.interview_leave_title)) },
            text = { Text(stringResource(R.string.interview_leave_text)) },
            confirmButton = { TextButton(onClick = { leaving = false; controller.close() }) { Text(stringResource(R.string.interview_leave_yes)) } },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.explain_leave_no)) } }
        )
    }
}

@Composable
private fun Plans(state: InterviewUiState, level: EngineerLevel, aiConfigured: Boolean, controller: InterviewController) {
    var track by rememberSaveable { mutableStateOf(InterviewTrack.GENERAL) }
    var picked by rememberSaveable { mutableStateOf(level) }
    var vacancy by rememberSaveable { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().imePadding().gutter().testTag("interview_plans"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.interview_intro), icon = Icons.Rounded.Badge) }
        item {
            ShelfProgress(state.plans.map { it.id }, state.best, R.string.interview_total, "interview", onNext = controller::open) {
                if (aiConfigured) FilterDropdown(
                    label = stringResource(R.string.interview_way), options = listOf(stringResource(R.string.explain_way_words), stringResource(R.string.explain_way_choices)),
                    selectedIndex = if (state.prefersChoices) 1 else 0, onSelect = { controller.setChoices(it == 1) }, modifier = Modifier.fillMaxWidth(), tag = "interview_way"
                ) else Text(stringResource(R.string.interview_no_ai), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            NewCaseCard(R.string.interview_new_title, R.string.interview_vacancy, vacancy, { vacancy = it.take(4000) }, picked, { picked = it }, state.isPreparing, state.error, "interview", extra = {
                FilterDropdown(
                    label = stringResource(R.string.interview_track), options = InterviewTrack.entries.map { stringResource(it.titleRes()) },
                    selectedIndex = track.ordinal, onSelect = { track = InterviewTrack.entries[it] }, modifier = Modifier.fillMaxWidth(), tag = "interview_track"
                )
            }) { controller.generate(track, picked, vacancy) }
        }
        if (state.custom.isNotEmpty()) {
            item { Text(stringResource(R.string.interview_custom), style = MaterialTheme.typography.titleSmall) }
            items(state.custom, key = { it.id }) { p ->
                PlainCard {
                    PlanRow(p, state, controller)
                    TextButton(onClick = { controller.delete(p.id) }) { Text(stringResource(R.string.lie_delete)) }
                }
            }
        }
        item { Text(stringResource(R.string.interview_builtin), style = MaterialTheme.typography.titleSmall) }
        item {
            ListGroup {
                InterviewBank.plans.forEachIndexed { i, p ->
                    if (i > 0) ListDivider()
                    PlanRow(p, state, controller)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun PlanRow(p: InterviewPlan, state: InterviewUiState, controller: InterviewController) =
    CaseRow(p.id, p.position.ifBlank { stringResource(p.track.titleRes()) }, p.company + " · " + levelText(p.level), state.best[p.id], Icons.Rounded.Badge) { controller.open(p.id) }

@Composable
private fun Feedback(plan: InterviewPlan, feedback: InterviewFeedback, proof: Evidence?, company: LogEntry?, isByModel: Boolean, onAgain: () -> Unit, onNext: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("interview_feedback"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard {
                val percent = feedback.percent(plan.topics.size)
                Text(stringResource(R.string.interview_result, percent), style = MaterialTheme.typography.titleLarge)
                Text(
                    stringResource(if (percent >= 80) R.string.interview_hired else if (percent >= DuelBest.PASS) R.string.interview_maybe else R.string.interview_refused, plan.interviewer.ifBlank { stringResource(R.string.interview_interviewer) }),
                    style = MaterialTheme.typography.titleMedium, color = if (percent >= DuelBest.PASS) successColor() else MaterialTheme.colorScheme.error
                )
                proof?.let { Proof(it, company) }
                if (feedback.summary.isNotBlank()) Text(feedback.summary, style = MaterialTheme.typography.bodyLarge)
                if (isByModel) Text(stringResource(R.string.interview_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (feedback.advice.isNotEmpty()) item {
            PlainCard {
                Text(stringResource(R.string.interview_advice), style = MaterialTheme.typography.titleMedium)
                feedback.advice.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        items(plan.topics.indices.toList()) { i ->
            val topic = plan.topics[i]
            val mark = feedback.marks.firstOrNull { it.topic == i }
            val color = when (mark?.score) {
                null, 0, 1 -> MaterialTheme.colorScheme.error
                2 -> MaterialTheme.colorScheme.tertiary
                else -> successColor()
            }
            PlainCard(accent = color, modifier = Modifier.testTag("interview_mark_$i")) {
                Text(topic.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (mark == null) stringResource(R.string.interview_skipped) else stringResource(R.string.interview_score, mark.score, InterviewFeedback.MAX_SCORE),
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color
                )
                Text(topic.question, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (mark == null) Labelled(stringResource(R.string.interview_expected), topic.expects.joinToString("\n") { "• $it" })
                else {
                    if (mark.quote.isNotBlank()) Labelled(stringResource(R.string.interview_quote), "«${mark.quote}»")
                    if (mark.good.isNotBlank()) Labelled(stringResource(R.string.interview_good), mark.good)
                    if (mark.missing.isNotBlank()) Labelled(stringResource(R.string.interview_missing), mark.missing)
                    if (mark.better.isNotBlank()) Labelled(stringResource(R.string.interview_better), mark.better)
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAgain, modifier = Modifier.weight(1f).testTag("interview_again")) { Text(stringResource(R.string.lie_again)) }
                Button(onClick = onNext, modifier = Modifier.weight(1f).testTag("interview_next")) { Text(stringResource(R.string.lie_next)) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
