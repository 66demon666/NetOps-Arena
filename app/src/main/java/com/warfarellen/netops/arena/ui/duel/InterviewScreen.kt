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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.InterviewFeedback
import com.warfarellen.netops.arena.model.InterviewPlan
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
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
fun InterviewScreen(controller: InterviewController, level: EngineerLevel, onExit: () -> Unit) {
    val state by controller.ui.collectAsStateWithLifecycle()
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
            run == null -> Start(state, level, controller)
            feedback != null -> Feedback(run.plan, feedback, state.xp, controller::close)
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
private fun Start(state: InterviewUiState, level: EngineerLevel, controller: InterviewController) {
    var track by rememberSaveable { mutableStateOf(InterviewTrack.GENERAL) }
    var picked by rememberSaveable { mutableStateOf(level) }
    var vacancy by rememberSaveable { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize().imePadding().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(R.string.interview_intro), icon = Icons.Rounded.Badge) }
        item {
            PlainCard {
                FilterDropdown(
                    label = stringResource(R.string.interview_track), options = InterviewTrack.entries.map { stringResource(it.titleRes()) },
                    selectedIndex = track.ordinal, onSelect = { track = InterviewTrack.entries[it] }, modifier = Modifier.fillMaxWidth(), tag = "interview_track"
                )
                FilterDropdown(
                    label = stringResource(R.string.lie_level), options = EngineerLevel.entries.map { it.titleRu },
                    selectedIndex = picked.ordinal, onSelect = { picked = EngineerLevel.entries[it] }, modifier = Modifier.fillMaxWidth(), tag = "interview_level"
                )
                OutlinedTextField(
                    value = vacancy, onValueChange = { vacancy = it.take(4000) }, label = { Text(stringResource(R.string.interview_vacancy)) },
                    supportingText = { Text(stringResource(R.string.interview_vacancy_hint)) },
                    minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth().testTag("interview_vacancy")
                )
                Button(onClick = { controller.start(track, picked, vacancy) }, enabled = !state.isPreparing, modifier = Modifier.fillMaxWidth().testTag("interview_start")) {
                    BusyButtonIcon(busy = state.isPreparing)
                    Text(stringResource(if (state.isPreparing) R.string.interview_preparing else R.string.interview_start))
                }
                state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Composable
private fun Feedback(plan: InterviewPlan, feedback: InterviewFeedback, xp: Int, onClose: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("interview_feedback"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard {
                Text(stringResource(R.string.interview_result, feedback.percent(plan.topics.size)), style = MaterialTheme.typography.titleLarge)
                if (xp > 0) Text(stringResource(R.string.lie_xp, xp), style = MaterialTheme.typography.titleMedium, color = successColor())
                Text(feedback.summary, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(R.string.interview_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        item { Button(onClick = onClose, modifier = Modifier.fillMaxWidth().testTag("interview_close")) { Text(stringResource(R.string.interview_new)) } }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
