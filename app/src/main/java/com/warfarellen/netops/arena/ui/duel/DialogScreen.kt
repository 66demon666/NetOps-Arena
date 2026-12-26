package com.warfarellen.netops.arena.ui.duel

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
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
import androidx.compose.material.icons.rounded.SupportAgent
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.activity
import com.warfarellen.netops.arena.data.content.DialogBank
import com.warfarellen.netops.arena.model.ClientKind
import com.warfarellen.netops.arena.model.DialogMark
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.PointMark
import com.warfarellen.netops.arena.ui.components.AiModeButton
import com.warfarellen.netops.arena.ui.components.ArchiveList
import com.warfarellen.netops.arena.ui.components.RateGeneration
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

/** What the list of talks says differently for a role; everything else is the same for all characters. */
private class RoleLook(
    @StringRes val title: Int, val icon: ImageVector, @StringRes val intro: Int, @StringRes val total: Int, @StringRes val way: Int, @StringRes val noAi: Int,
    @StringRes val newTitle: Int, @StringRes val subject: Int, @StringRes val custom: Int, @StringRes val builtIn: Int, @StringRes val character: Int, @StringRes val leaveText: Int
)

/** The words of the talk itself. */
private class TalkLook(
    @StringRes val placeholder: Int, @StringRes val thinking: Int, @StringRes val finishing: Int, @StringRes val stop: Int, @StringRes val finish: Int
)

private val DialogRole.talkLook: TalkLook get() = when (this) {
    DialogRole.CLIENT -> TalkLook(R.string.support_placeholder, R.string.support_writing, R.string.support_week, R.string.support_close, R.string.support_result)
    DialogRole.INTERVIEWER -> TalkLook(R.string.interview_placeholder, R.string.explain_thinking, R.string.interview_assessing, R.string.interview_finish, R.string.interview_assess)
    DialogRole.COLLEAGUE -> TalkLook(R.string.career_talk_placeholder, R.string.career_talk_writing, R.string.career_talk_marking, R.string.career_talk_finish, R.string.career_ai_retry)
}

private val DialogRole.look: RoleLook get() = when (this) {
    DialogRole.CLIENT -> RoleLook(
        R.string.explain_title, Icons.Rounded.SupportAgent, R.string.support_intro, R.string.support_total, R.string.support_way, R.string.support_no_ai,
        R.string.support_new_title, R.string.support_topic, R.string.support_custom, R.string.support_builtin, R.string.support_client, R.string.support_leave_text
    )
    DialogRole.INTERVIEWER -> RoleLook(
        R.string.interview_title, Icons.Rounded.Badge, R.string.interview_intro, R.string.interview_total, R.string.interview_way, R.string.interview_no_ai,
        R.string.interview_new_title, R.string.interview_vacancy, R.string.interview_custom, R.string.interview_builtin, R.string.interview_interviewer, R.string.interview_leave_text
    )
    DialogRole.COLLEAGUE -> error("Belongs to the career game and is not listed here")
}

private fun InterviewTrack.titleRes() = when (this) {
    InterviewTrack.GENERAL -> R.string.interview_track_general
    InterviewTrack.ENTERPRISE -> R.string.interview_track_enterprise
    InterviewTrack.PROVIDER -> R.string.interview_track_provider
    InterviewTrack.DATACENTER -> R.string.interview_track_datacenter
    InterviewTrack.SECURITY -> R.string.interview_track_security
    InterviewTrack.CLOUD -> R.string.interview_track_cloud
}

@Composable
private fun DialogPlan.name() = character.ifBlank { stringResource(role.look.character) }

@Composable
private fun DialogPlan.shownTitle() = title.ifBlank { stringResource(track.titleRes()) }

/** A mode of talks with a character, the technical support or the interview: choose a talk, hold it, see the result. */
@Composable
fun DialogScreen(controller: DialogController, level: EngineerLevel, aiConfigured: Boolean, onExit: () -> Unit, onOpenTopic: (String) -> Unit) {
    val state by controller.ui.collectAsStateWithLifecycle()
    LaunchedEffect(controller) { controller.load() }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val run = state.run
    val back: () -> Unit = {
        when {
            run == null -> onExit()
            state.result == null && run.hasAnswers -> leaving = true
            else -> controller.close()
        }
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().testTag("dialog_screen")) {
        ScreenTopBar(
            title = run?.plan?.shownTitle() ?: stringResource(state.role.look.title),
            subtitle = run?.plan?.let { if (it.role == DialogRole.CLIENT) it.name() else it.about.ifBlank { null } },
            onBack = back,
            applyStatusBarInsets = false,
            actions = { AiModeButton(state.role.activity) }
        )
        when {
            run == null -> Plans(state, level, aiConfigured, controller)
            state.result != null -> Result(run, state, controller, onOpenTopic)
            else -> {
                Progress(run)
                DialogTalk(run, state, controller, Modifier.weight(1f))
            }
        }
    }
    if (leaving) {
        // Ready lines are not kept: such a talk costs nothing to repeat.
        val isKept = run?.isByChoice == false
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(if (isKept) R.string.archive_leave_title else R.string.explain_leave_title)) },
            text = { Text(stringResource(if (isKept) R.string.archive_leave_text else state.role.look.leaveText)) },
            confirmButton = { TextButton(onClick = { leaving = false; controller.close() }) { Text(stringResource(if (isKept) R.string.archive_leave_yes else R.string.explain_leave_yes)) } },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.explain_leave_no)) } }
        )
    }
}

@Composable
private fun Plans(state: DialogUiState, level: EngineerLevel, aiConfigured: Boolean, controller: DialogController) {
    val role = state.role
    val look = role.look
    var track by rememberSaveable { mutableStateOf(InterviewTrack.GENERAL) }
    var client by rememberSaveable { mutableStateOf<ClientKind?>(null) }
    var picked by rememberSaveable { mutableStateOf(level) }
    var subject by rememberSaveable(state.topic) { mutableStateOf(if (role == DialogRole.CLIENT) state.topic else "") }
    LazyColumn(Modifier.fillMaxSize().imePadding().gutter().testTag("dialog_plans"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(look.intro), icon = look.icon) }
        // A ticket that was asked for keeps its form on top, otherwise the next talk comes first.
        val hasTopic = role == DialogRole.CLIENT && state.topic.isNotBlank()
        val new: @Composable () -> Unit = {
            NewCaseCard(look.newTitle, look.subject, subject, { subject = it.take(4000) }, picked, { picked = it }, state.isPreparing, state.error, "dialog", extra = {
                if (role == DialogRole.INTERVIEWER) FilterDropdown(
                    label = stringResource(R.string.interview_track), options = InterviewTrack.entries.map { stringResource(it.titleRes()) },
                    selectedIndex = track.ordinal, onSelect = { track = InterviewTrack.entries[it] }, modifier = Modifier.fillMaxWidth(), tag = "dialog_track"
                )
                if (role == DialogRole.CLIENT) FilterDropdown(
                    label = stringResource(R.string.support_who), options = listOf(stringResource(R.string.support_anyone)) + ClientKind.entries.map { stringResource(it.titleRes()) },
                    selectedIndex = client?.let { it.ordinal + 1 } ?: 0, onSelect = { client = ClientKind.entries.getOrNull(it - 1) }, modifier = Modifier.fillMaxWidth(), tag = "dialog_client"
                )
            }) { controller.generate(subject, picked, track, client) }
        }
        if (hasTopic) item { new() }
        item {
            ShelfProgress(state.plans.map { it.id }, state.shelf.best, look.total, "dialog", onNext = { controller.openNext() }) {
                if (aiConfigured) FilterDropdown(
                    label = stringResource(look.way), options = listOf(stringResource(R.string.explain_way_words), stringResource(R.string.explain_way_choices)),
                    selectedIndex = if (state.prefersChoices) 1 else 0, onSelect = { controller.setChoices(it == 1) }, modifier = Modifier.fillMaxWidth(), tag = "dialog_way"
                ) else Text(stringResource(look.noAi), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!hasTopic) item { new() }
        if (state.talks.isNotEmpty()) {
            item { Text(stringResource(R.string.archive_talks), style = MaterialTheme.typography.titleSmall) }
            item { ArchiveList(state.talks, controller::resume, controller::forget) }
        }
        if (state.shelf.custom.isNotEmpty()) {
            item { Text(stringResource(look.custom), style = MaterialTheme.typography.titleSmall) }
            items(state.shelf.custom, key = { it.id }) { p ->
                PlainCard {
                    PlanRow(p, state, controller)
                    TextButton(onClick = { controller.delete(p) }) { Text(stringResource(R.string.lie_delete)) }
                }
            }
        }
        item { Text(stringResource(look.builtIn), style = MaterialTheme.typography.titleSmall) }
        item {
            ListGroup {
                DialogBank.of(role).forEachIndexed { i, p ->
                    if (i > 0) ListDivider()
                    PlanRow(p, state, controller)
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun PlanRow(p: DialogPlan, state: DialogUiState, controller: DialogController) = CaseRow(
    p.id, p.shownTitle(), p.ticket?.let { p.character + ", " + stringResource(it.kind.titleRes()).lowercase() + " · " + levelText(p.level) } ?: p.about + " · " + levelText(p.level), state.shelf.best[p.id], p.role.look.icon
) { controller.open(p) }

/** Stays above the talk. A client's ticket has its own card. */
@Composable
private fun Progress(run: DialogRun) {
    val plan = run.plan
    if (plan.ticket != null) return TicketCard(run)
    StepProgress(
        if (run.isOver) plan.topics.size else run.topic, plan.topics.size,
        if (run.isOver) stringResource(R.string.dialog_over) else stringResource(R.string.dialog_progress, run.topic + 1, plan.topics.size),
        if (run.isOver) null else plan.topics[run.topic].title
    )
}

/** The talk itself, the same for every character and also for the people of the career game. */
@Composable
internal fun DialogTalk(run: DialogRun, state: DialogUiState, controller: DialogController, modifier: Modifier, header: @Composable () -> Unit = {}) {
    val look = run.plan.role.talkLook
    TalkChat(
        lines = run.talk,
        isWaiting = state.isReplying || state.isFinishing,
        waitingText = stringResource(if (state.isFinishing) look.finishing else look.thinking, run.plan.character.ifBlank { stringResource(run.plan.role.look.character) }),
        error = state.error,
        placeholder = stringResource(if (run.plan.ticket != null && !run.isFixing) R.string.support_explain else look.placeholder),
        canWrite = run.canSay && !state.isFinishing,
        onSend = controller::say,
        modifier = modifier,
        draft = state.unsent,
        header = header
    ) {
        when {
            run.isOver -> if (!state.isFinishing) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (run.ended != null) Text(stringResource(R.string.dialog_ended, run.plan.name()), Modifier.testTag("dialog_ended"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val isFirst = run.plan.role.isFree && state.error == null
                Button(onClick = controller::finish, modifier = Modifier.fillMaxWidth().testTag("dialog_result_button")) { Text(stringResource(if (isFirst) R.string.career_talk_result else look.finish)) }
            }
            run.isByChoice && run.isFixing -> TicketOptions(run) { controller.pick(it) }
            run.isByChoice -> ReadyAnswers(run.options.map { it.text }, emptySet(), "dialog_answer") { controller.pick(it) }
            run.plan.role.isFree -> when {
                run.hasAnswers -> OutlinedButton(onClick = controller::finish, enabled = !state.isReplying, modifier = Modifier.fillMaxWidth().testTag("dialog_finish")) { Text(stringResource(look.stop)) }
                run.lines.isEmpty() && state.error != null -> TextButton(onClick = { controller.open(run.plan) }) { Text(stringResource(R.string.career_ai_retry)) }
            }
            run.isFixing -> OutlinedButton(onClick = controller::finish, enabled = !state.isReplying && run.hasAnswers, modifier = Modifier.fillMaxWidth().testTag("dialog_finish")) { Text(stringResource(look.stop)) }
            else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = controller::skip, enabled = !state.isReplying, modifier = Modifier.weight(1f).testTag("dialog_skip")) { Text(stringResource(R.string.interview_skip)) }
                OutlinedButton(onClick = controller::finish, enabled = !state.isReplying && run.hasAnswers, modifier = Modifier.weight(1f).testTag("dialog_finish")) { Text(stringResource(look.stop)) }
            }
        }
    }
}

@Composable
private fun Result(run: DialogRun, state: DialogUiState, controller: DialogController, onOpenTopic: (String) -> Unit) {
    val plan = run.plan
    val result = state.result ?: return
    val ticket = plan.ticket
    val ended = result.ticket
    val percent = result.percent(plan)
    val isPassed = percent >= DuelBest.PASS
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("dialog_result"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard(accent = if (isPassed) successColor() else null) {
                Text(if (ticket != null && ended != null) ticketOutcome(ticket, ended) else stringResource(R.string.interview_result, percent), style = MaterialTheme.typography.titleLarge)
                Text(
                    if (ticket != null) stringResource(R.string.support_score, percent)
                    else stringResource(if (percent >= 80) R.string.interview_hired else if (isPassed) R.string.interview_maybe else R.string.interview_refused, plan.name()),
                    style = MaterialTheme.typography.titleMedium, color = if (isPassed) successColor() else MaterialTheme.colorScheme.error
                )
                state.proof?.let { Proof(it, state.company) }
                if (result.summary.isNotBlank()) Text(result.summary, style = MaterialTheme.typography.bodyLarge)
                if (!run.isByChoice && state.talkId.isNotBlank()) RateGeneration(state.talkId)
                if (!run.isByChoice) Text(stringResource(R.string.interview_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (result.advice.isNotEmpty()) item {
            PlainCard {
                Text(stringResource(R.string.interview_advice), style = MaterialTheme.typography.titleMedium)
                result.advice.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            }
        }
        if (ticket != null && ended != null) item { TicketResult(run, ticket, ended) }
        // Who is still without the net has met nothing new in a week.
        if (ticket == null || ended?.isFixed(ticket) == true) items(plan.topics.indices.toList()) { i -> TopicResult(run, i, result.marks.firstOrNull { it.topic == i && i !in result.unasked }, i in result.unasked) }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { controller.open(plan) }, modifier = Modifier.weight(1f).testTag("dialog_again")) { Text(stringResource(R.string.lie_again)) }
                Button(onClick = controller::openNext, modifier = Modifier.weight(1f).testTag("dialog_next")) { Text(stringResource(R.string.explain_next)) }
            }
            plan.lessonId?.let { id -> TextButton(onClick = { onOpenTopic(id) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.lie_open_topic)) } }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

/** One topic: the verdict, everything the player said about it, and what was expected. */
@Composable
private fun TopicResult(run: DialogRun, index: Int, mark: DialogMark?, isUnasked: Boolean) {
    val topic = run.plan.topics[index]
    val problem = topic.problem
    val color = when {
        isUnasked -> MaterialTheme.colorScheme.onSurfaceVariant
        mark == null || mark.score < 2 -> MaterialTheme.colorScheme.error
        mark.score == 2 -> MaterialTheme.colorScheme.tertiary
        else -> successColor()
    }
    PlainCard(accent = color, modifier = Modifier.testTag("dialog_mark_$index")) {
        if (problem != null) Text(stringResource(R.string.support_later), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(problem?.question ?: topic.title, style = MaterialTheme.typography.titleMedium)
        Text(
            when {
                isUnasked -> stringResource(R.string.dialog_unasked)
                mark == null -> stringResource(R.string.interview_skipped)
                problem == null -> stringResource(R.string.interview_score, mark.score, DialogMark.MAX)
                mark.score == DialogMark.MAX -> stringResource(R.string.explain_solved)
                mark.exam?.choice == null -> stringResource(R.string.explain_not_told)
                else -> stringResource(R.string.explain_wrong)
            },
            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color
        )
        if (problem != null) {
            val name = run.plan.name()
            mark?.exam?.choice?.let { Labelled(stringResource(R.string.explain_choice, name), problem.options[it]) }
            mark?.exam?.thinking?.takeIf { it.isNotBlank() }?.let { Labelled(stringResource(R.string.explain_thought, name), it) }
            if (mark?.score != DialogMark.MAX) Labelled(stringResource(R.string.explain_right), problem.options[problem.answer])
            Labelled(stringResource(R.string.explain_why), problem.why)
        }
        val exchanges = run.exchanges(index)
        if (exchanges.isEmpty()) { if (problem == null) Text(topic.question, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        else Column(Modifier.testTag("dialog_words_$index"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.dialog_words), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            exchanges.forEachIndexed { i, e ->
                if (e.question.isNotBlank() && e.question != exchanges.getOrNull(i - 1)?.question) Text(e.question, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.quoted, e.answer), style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (topic.points.isNotEmpty()) Points(topic.points, mark?.points.orEmpty(), exchanges.map { it.answer }, if (problem == null) R.string.interview_expected else R.string.explain_idea)
        if (mark != null) {
            if (mark.good.isNotBlank()) Labelled(stringResource(R.string.interview_good), mark.good)
            if (mark.missing.isNotBlank()) Labelled(stringResource(R.string.interview_missing), mark.missing)
            if (mark.better.isNotBlank()) Labelled(stringResource(if (problem == null) R.string.interview_better else R.string.support_better), mark.better)
        }
    }
}

/** What was expected and which of it was heard. Words from another part of the talk are quoted, since they are not in [shown]. */
@Composable
private fun Points(points: List<String>, marks: List<PointMark>, shown: List<String>, @StringRes title: Int) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    points.forEachIndexed { i, p ->
        val mark = marks.getOrNull(i)
        val (sign, color) = when (mark?.state) {
            PointMark.State.SAID -> "✓" to successColor()
            PointMark.State.PARTLY -> "±" to MaterialTheme.colorScheme.tertiary
            PointMark.State.NOT -> "✗" to MaterialTheme.colorScheme.error
            null -> "•" to MaterialTheme.colorScheme.onSurface
        }
        Text("$sign $p", style = MaterialTheme.typography.bodyMedium, color = color)
        if (mark != null && mark.quote.isNotBlank() && shown.none { mark.quote in it }) Text(stringResource(R.string.dialog_said_elsewhere, mark.quote), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Labelled(title: String, text: String) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
