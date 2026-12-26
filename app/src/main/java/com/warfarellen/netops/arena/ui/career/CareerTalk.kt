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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.warfarellen.netops.arena.data.ai.CareerAi
import com.warfarellen.netops.arena.data.ai.TalkFinding
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor
import com.warfarellen.netops.arena.ui.duel.DialogController
import com.warfarellen.netops.arena.ui.duel.DialogTalk

/** A talk with a person of the company. The talk itself is held by the common [DialogController], what it changes is decided by the game. */
@Composable
internal fun ColumnScope.TalkPage(state: CareerState, game: CareerGame, talk: DialogController, who: String, onDone: (LogEntry) -> Unit, onLeave: () -> Unit) {
    val u by talk.ui.collectAsStateWithLifecycle()
    val person = state[who]
    var isSending by remember { mutableStateOf(false) }
    if (person == null || (!isSending && !game.engine.canFinishTalk(state, who))) {
        Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoNote(stringResource(R.string.career_talk_tomorrow))
            Button(onClick = onLeave) { Text(stringResource(R.string.career_continue)) }
        }
        return
    }
    // The event the person has come with is what the talk is about.
    val about = state.open.filter { game.engine.sender(state, it)?.id == who }.mapNotNull { o -> game.engine.event(state, o)?.let { game.engine.text(state, "${it.title}. ${it.text}", o.who, o.uid) } }.joinToString("\n")
    val plan = CareerAi.talk(state, person, about)
    LaunchedEffect(who) { talk.join(plan) }
    // Until the talk is opened the controller may still hold one with somebody else.
    val run = u.run?.takeIf { it.plan.id == plan.id }
    val review = u.review
    if (run == null) {
        u.error?.let { Text(it, Modifier.gutter(), color = MaterialTheme.colorScheme.error) }
        return
    }
    if (review == null) {
        DialogTalk(run, u, talk, Modifier.weight(1f)) { InfoNote(stringResource(R.string.career_talk_intro)) }
        return
    }
    LazyColumn(Modifier.weight(1f).imePadding().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.career_talk_marks), style = MaterialTheme.typography.titleMedium) }
        if (review.findings.isEmpty()) item { InfoNote(stringResource(R.string.career_talk_no_marks)) }
        items(review.findings, key = { it.mark }) { f -> FindingCard(f, u.disputing, review.promise?.second) { talk.dispute(f, it) } }
        u.error?.let { e -> item { Text(e, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        val title = stringResource(R.string.career_talk_title, person.name)
        Button(
            onClick = {
                isSending = true
                game.launch {
                    val entry = finishTalk(who, review.toTalk(run), title)
                    talk.close()
                    if (entry != null) onDone(entry) else onLeave()
                }
            },
            enabled = !isSending && u.disputing == null, modifier = Modifier.weight(1f).testTag("career_talk_accept")
        ) { Text(stringResource(R.string.career_talk_accept)) }
    }
}

@Composable
private fun FindingCard(f: TalkFinding, disputing: Talk.Mark?, promise: String?, onDispute: (String) -> Unit) = PlainCard(Modifier.testTag("career_mark_${f.mark.name}")) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    var words by rememberSaveable { mutableStateOf("") }
    val verdict = f.verdict
    Text(markName(f.mark), style = MaterialTheme.typography.titleSmall, color = if (f.mark.trust > 0) successColor() else MaterialTheme.colorScheme.error)
    Text(stringResource(R.string.quoted, f.quote), style = MaterialTheme.typography.bodyMedium)
    if (f.mark == Talk.Mark.PROMISED) promise?.let { Text(stringResource(R.string.career_talk_promise, it), style = MaterialTheme.typography.bodyMedium) }
    when {
        verdict != null -> Text(stringResource(if (verdict.stands) R.string.career_talk_stands else R.string.career_talk_removed, verdict.comment), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        disputing == f.mark -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { BusySpinner(); Text(stringResource(R.string.career_talk_disputing), style = MaterialTheme.typography.bodyMedium) }
        isOpen -> {
            OutlinedTextField(words, { words = it }, placeholder = { Text(stringResource(R.string.career_talk_dispute_hint)) }, modifier = Modifier.fillMaxWidth().testTag("career_dispute_input"))
            TextButton(onClick = { onDispute(words) }, enabled = words.isNotBlank() && disputing == null, modifier = Modifier.testTag("career_dispute_send")) { Text(stringResource(R.string.career_talk_dispute_send)) }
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
