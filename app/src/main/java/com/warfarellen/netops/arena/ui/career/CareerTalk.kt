package com.warfarellen.netops.arena.ui.career

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.CareerAi
import com.warfarellen.netops.arena.data.ai.TalkFinding
import com.warfarellen.netops.arena.data.ai.TalkReview
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.Entity
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.TalkLine
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor
import com.warfarellen.netops.arena.ui.duel.TalkChat
import com.warfarellen.netops.arena.ui.text.AiErrorText
import com.warfarellen.netops.arena.ui.text.AppText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class CareerAiUiState(
    val isDirecting: Boolean = false,
    val directorError: String? = null,
    val who: String? = null,
    val lines: List<TalkLine> = emptyList(),
    val hasToldSecret: Boolean = false,
    val isReplying: Boolean = false,
    val unsent: String? = null,
    val isReviewing: Boolean = false,
    val review: TalkReview? = null,
    val disputing: Talk.Mark? = null,
    /** Answers to objections: whether the mark stands and why. Each mark can be disputed once. */
    val verdicts: Map<Talk.Mark, Pair<Boolean, String>> = emptyMap(),
    val error: String? = null
) {
    val said: Int get() = lines.count { it.isPlayer }
    val marks: List<TalkFinding> get() = review?.findings.orEmpty().filter { verdicts[it.mark]?.first != false }
}

/** Requests of the career game: the turns of the world and the talks. The game itself is changed only through [CareerGame]. */
class CareerAiController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<CareerAiUiState>,
    private val ai: CareerAi,
    private val config: () -> AiConfig,
    private val now: () -> Long = System::currentTimeMillis
) {
    val ui: StateFlow<CareerAiUiState> = state
    private var request: Job? = null
    private var failedAt = 0L
    private fun aiConfig() = config().forActivity(AiActivity.CAREER)

    fun direct(game: CareerGame, s: CareerState, isRetry: Boolean = false) {
        if (state.value.isDirecting || !game.engine.isDirectorDue(s) || !aiConfig().isConfigured) return
        // A broken key or an empty quota must not be hit every few seconds.
        if (!isRetry && now() - failedAt < RETRY_AFTER) return
        state.update { it.copy(isDirecting = true, directorError = null) }
        scope.launch {
            ai.turn(aiConfig(), s)
                .onSuccess { turn -> failedAt = 0; game.direct(turn, AppText.get(R.string.career_ai_turn)) }
                .onFailure { e -> failedAt = now(); state.update { it.copy(directorError = AiErrorText.of(e)) } }
            state.update { it.copy(isDirecting = false) }
        }
    }

    /** The person speaks first. */
    fun open(s: CareerState, who: Entity, about: String) {
        if (state.value.who == who.id && state.value.review == null && state.value.lines.isNotEmpty()) return
        request?.cancel()
        state.update { CareerAiUiState(isDirecting = it.isDirecting, directorError = it.directorError, who = who.id) }
        answer(s, who, about, emptyList(), null)
    }

    fun say(s: CareerState, who: Entity, about: String, text: String) {
        val u = state.value
        if (text.isBlank() || u.isReplying || u.said >= Talk.MAX_LINES) return
        answer(s, who, about, u.lines + TalkLine(isPlayer = true, text = text.trim().take(1500)), text)
    }

    private fun answer(s: CareerState, who: Entity, about: String, lines: List<TalkLine>, sent: String?) {
        val before = state.value.lines
        state.update { it.copy(lines = lines, isReplying = true, unsent = null, error = null) }
        request = scope.launch {
            ai.reply(aiConfig(), s, who, about, lines)
                .onSuccess { r -> state.update { it.copy(lines = lines + TalkLine(isPlayer = false, text = r.text), isReplying = false, hasToldSecret = it.hasToldSecret || r.hasToldSecret) } }
                .onFailure { e -> state.update { it.copy(lines = before, isReplying = false, unsent = sent, error = AiErrorText.of(e)) } }
        }
    }

    fun review(who: Entity) {
        val u = state.value
        if (u.isReviewing || u.isReplying || u.said == 0) return
        state.update { it.copy(isReviewing = true, error = null) }
        request = scope.launch {
            ai.review(aiConfig(), who, u.lines)
                .onSuccess { r -> state.update { it.copy(isReviewing = false, review = r) } }
                .onFailure { e -> state.update { it.copy(isReviewing = false, error = AiErrorText.of(e)) } }
        }
    }

    fun dispute(who: Entity, finding: TalkFinding, objection: String) {
        val u = state.value
        if (objection.isBlank() || u.disputing != null || finding.mark in u.verdicts) return
        state.update { it.copy(disputing = finding.mark, error = null) }
        request = scope.launch {
            ai.dispute(aiConfig(), who, u.lines, finding, objection.trim())
                .onSuccess { v -> state.update { it.copy(disputing = null, verdicts = it.verdicts + (finding.mark to v)) } }
                .onFailure { e -> state.update { it.copy(disputing = null, error = AiErrorText.of(e)) } }
        }
    }

    fun result(): Talk = state.value.let { Talk(it.marks.map { f -> f.mark }, it.review?.promise, it.hasToldSecret) }

    fun close() {
        request?.cancel()
        state.update { CareerAiUiState(isDirecting = it.isDirecting, directorError = it.directorError) }
    }

    private companion object { const val RETRY_AFTER = 10 * 60_000L }
}

@Composable
internal fun ColumnScope.TalkPage(state: CareerState, game: CareerGame, ai: CareerAiController, who: String, onDone: (LogEntry) -> Unit, onLeave: () -> Unit) {
    val u by ai.ui.collectAsStateWithLifecycle()
    val person = state[who]
    var isSending by remember { mutableStateOf(false) }
    if (person == null || (!isSending && !game.engine.canTalk(state, who))) {
        Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoNote(stringResource(R.string.career_talk_tomorrow))
            Button(onClick = onLeave) { Text(stringResource(R.string.career_continue)) }
        }
        return
    }
    // The event the person has come with is what the talk is about.
    val about = state.open.filter { game.engine.sender(state, it)?.id == who }.mapNotNull { o -> game.engine.event(state, o)?.let { game.engine.text(state, "${it.title}. ${it.text}", o.who) } }.joinToString("\n")
    LaunchedEffect(who) { ai.open(state, person, about) }
    val review = u.review
    if (review == null) {
        TalkChat(
            lines = u.lines, isWaiting = u.isReplying || u.isReviewing,
            waitingText = if (u.isReviewing) stringResource(R.string.career_talk_marking) else stringResource(R.string.career_talk_writing, person.name),
            error = u.error, placeholder = stringResource(R.string.career_talk_placeholder), canWrite = u.said < Talk.MAX_LINES && !u.isReviewing,
            onSend = { ai.say(state, person, about, it) }, draft = u.unsent, modifier = Modifier.weight(1f),
            header = { InfoNote(stringResource(R.string.career_talk_intro)) },
            footer = {
                if (u.said > 0) OutlinedButton(onClick = { ai.review(person) }, enabled = !u.isReplying && !u.isReviewing, modifier = Modifier.fillMaxWidth().testTag("career_talk_finish")) {
                    BusyButtonIcon(busy = u.isReviewing)
                    Text(stringResource(R.string.career_talk_finish))
                } else if (u.error != null && u.lines.isEmpty()) TextButton(onClick = { ai.open(state, person, about) }) { Text(stringResource(R.string.career_ai_retry)) }
            }
        )
        return
    }
    LazyColumn(Modifier.weight(1f).imePadding().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.career_talk_marks), style = MaterialTheme.typography.titleMedium) }
        if (review.findings.isEmpty()) item { InfoNote(stringResource(R.string.career_talk_no_marks)) }
        items(review.findings, key = { it.mark }) { f -> FindingCard(f, u, review) { ai.dispute(person, f, it) } }
        u.error?.let { e -> item { Text(e, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        val title = stringResource(R.string.career_talk_title, person.name)
        Button(
            onClick = {
                isSending = true
                game.launch {
                    val entry = finishTalk(who, ai.result(), title)
                    ai.close()
                    if (entry != null) onDone(entry) else onLeave()
                }
            },
            enabled = !isSending && u.disputing == null, modifier = Modifier.weight(1f).testTag("career_talk_accept")
        ) { Text(stringResource(R.string.career_talk_accept)) }
    }
}

@Composable
private fun FindingCard(f: TalkFinding, u: CareerAiUiState, review: TalkReview, onDispute: (String) -> Unit) = PlainCard(Modifier.testTag("career_mark_${f.mark.name}")) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var words by rememberSaveable { mutableStateOf("") }
    val verdict = u.verdicts[f.mark]
    Text(markName(f.mark), style = MaterialTheme.typography.titleSmall, color = if (f.mark.trust > 0) successColor() else MaterialTheme.colorScheme.error)
    Text("«${f.quote}»", style = MaterialTheme.typography.bodyMedium)
    if (f.mark == Talk.Mark.PROMISED) review.promise?.let { Text(stringResource(R.string.career_talk_promise, it.second), style = MaterialTheme.typography.bodyMedium) }
    when {
        verdict != null -> Text(stringResource(if (verdict.first) R.string.career_talk_stands else R.string.career_talk_removed, verdict.second), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        u.disputing == f.mark -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { BusySpinner(); Text(stringResource(R.string.career_talk_disputing), style = MaterialTheme.typography.bodyMedium) }
        isOpen -> {
            OutlinedTextField(words, { words = it }, placeholder = { Text(stringResource(R.string.career_talk_dispute_hint)) }, modifier = Modifier.fillMaxWidth().testTag("career_dispute_input"))
            TextButton(onClick = { onDispute(words) }, enabled = words.isNotBlank() && u.disputing == null, modifier = Modifier.testTag("career_dispute_send")) { Text(stringResource(R.string.career_talk_dispute_send)) }
        }
        else -> TextButton(onClick = { isOpen = true }, modifier = Modifier.testTag("career_dispute_${f.mark.name}")) { Text(stringResource(R.string.career_talk_dispute)) }
    }
}

@Composable
private fun markName(mark: Talk.Mark): String = stringResource(
    when (mark) {
        Talk.Mark.LISTENED -> R.string.career_mark_listened
        Talk.Mark.ASKED -> R.string.career_mark_asked
        Talk.Mark.FACT -> R.string.career_mark_fact
        Talk.Mark.CREDITED -> R.string.career_mark_credited
        Talk.Mark.DEADLINE -> R.string.career_mark_deadline
        Talk.Mark.PROMISED -> R.string.career_mark_promised
        Talk.Mark.ADMITTED -> R.string.career_mark_admitted
        Talk.Mark.BLAMED -> R.string.career_mark_blamed
        Talk.Mark.THREATENED -> R.string.career_mark_threatened
        Talk.Mark.DISMISSED -> R.string.career_mark_dismissed
    }
)
