package com.warfarellen.netops.arena.ui.duel

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.ClientKind
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.Ticket
import com.warfarellen.netops.arena.model.TicketNote
import com.warfarellen.netops.arena.model.TicketOption
import com.warfarellen.netops.arena.model.TicketState
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

@StringRes
internal fun ClientKind.titleRes() = when (this) {
    ClientKind.GRANNY -> R.string.support_granny
    ClientKind.ORDINARY -> R.string.support_ordinary
    ClientKind.ADVANCED -> R.string.support_advanced
}

@StringRes
private fun ClientKind.hintRes() = when (this) {
    ClientKind.GRANNY -> R.string.support_granny_hint
    ClientKind.ORDINARY -> R.string.support_ordinary_hint
    ClientKind.ADVANCED -> R.string.support_advanced_hint
}

/** The ticket above the talk: how much patience is left, what is known and what has been done. */
@Composable
internal fun TicketCard(run: DialogRun) {
    val ticket = run.plan.ticket ?: return
    val s = run.ticket ?: return
    var isOpen by rememberSaveable(run.plan.id) { mutableStateOf(false) }
    val share = s.patience.toFloat() / ticket.kind.patience
    val color = when { share > 0.6f -> successColor(); share > 0.3f -> MaterialTheme.colorScheme.tertiary; else -> MaterialTheme.colorScheme.error }
    Column(Modifier.gutter().fillMaxWidth().clickable { isOpen = !isOpen }.padding(vertical = 8.dp).testTag("ticket_card"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    s.isFixed(ticket) -> stringResource(R.string.support_explained, run.covered.size, run.plan.topics.size)
                    s.patience == 0 -> stringResource(R.string.support_note_left)
                    else -> stringResource(R.string.support_progress, s.seen.size, s.done + s.undone.size)
                },
                Modifier.weight(1f), style = MaterialTheme.typography.titleSmall
            )
            Text(stringResource(R.string.support_patience, s.patience, ticket.kind.patience), style = MaterialTheme.typography.bodySmall, color = color)
            Icon(if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = stringResource(R.string.support_card))
        }
        LinearProgressIndicator(progress = { share }, color = color, modifier = Modifier.fillMaxWidth(), drawStopIndicator = {})
        if (isOpen) Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(ticket.kind.hintRes()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            s.seen.forEach { Text("• " + ticket.checks[it].fact, style = MaterialTheme.typography.bodyMedium) }
            ticket.steps.take(s.done).forEach { Text("✓ " + it.act, style = MaterialTheme.typography.bodyMedium, color = successColor()) }
            s.toUndo().forEach { Text("✗ " + ticket.traps[it].act, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@StringRes
private fun TicketNote.Kind.textRes() = when (this) {
    TicketNote.Kind.FOUND -> R.string.support_note_found
    TicketNote.Kind.DONE -> R.string.support_note_done
    TicketNote.Kind.UNDERSTOOD -> R.string.support_note_understood
    TicketNote.Kind.FIXED -> R.string.support_note_fixed
    TicketNote.Kind.BROKE -> R.string.support_note_broke
    TicketNote.Kind.EARLY -> R.string.support_note_early
    TicketNote.Kind.UNCLEAR -> R.string.support_note_unclear
    TicketNote.Kind.TOO_MUCH -> R.string.support_note_too_much
    TicketNote.Kind.OBVIOUS -> R.string.support_note_obvious
    TicketNote.Kind.NOTHING -> R.string.support_note_nothing
    TicketNote.Kind.RUDE -> R.string.support_note_rude
    TicketNote.Kind.LEFT -> R.string.support_note_left
}

/** A ready line is not repeated after itself. */
@Composable
private fun TicketNote.shown() = if (kind == TicketNote.Kind.UNCLEAR && text.length > 60) stringResource(R.string.support_note_wrong_words) else stringResource(kind.textRes(), text)

/** What the last message of the player has changed. */
@Composable
internal fun TicketNotes(notes: List<TicketNote>) = Column(Modifier.padding(horizontal = 6.dp).testTag("ticket_notes"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    notes.forEach { n ->
        val color: Color = when {
            n.kind.cost > 0 || n.kind == TicketNote.Kind.LEFT -> MaterialTheme.colorScheme.error
            n.kind == TicketNote.Kind.FOUND -> MaterialTheme.colorScheme.primary
            else -> successColor()
        }
        Text(n.shown(), style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** Ready lines while the problem is there: to ask or to have something done. */
@Composable
internal fun TicketOptions(run: DialogRun, onPick: (TicketOption) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var isAsking by rememberSaveable(run.plan.id) { mutableStateOf(true) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        listOf(true to R.string.support_ask, false to R.string.support_do).forEachIndexed { i, (asks, title) ->
            SegmentedButton(selected = isAsking == asks, onClick = { isAsking = asks }, shape = SegmentedButtonDefaults.itemShape(i, 2), modifier = Modifier.testTag(if (asks) "ticket_ask" else "ticket_do")) { Text(stringResource(title)) }
        }
    }
    val options = run.ticketOptions(isAsking)
    if (options.isEmpty()) Text(stringResource(R.string.support_all_asked), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    else ReadyAnswers(options.map { it.say }, emptySet(), "ticket_option", 300) { onPick(options[it]) }
}

@Composable
internal fun ticketOutcome(ticket: Ticket, s: TicketState): String = stringResource(
    when { s.isFixed(ticket) -> R.string.support_fixed; s.patience == 0 -> R.string.support_left; else -> R.string.support_not_fixed }
)

/** What was broken, how it should have been found and fixed, where patience went, and the whole talk. */
@Composable
internal fun TicketResult(run: DialogRun, ticket: Ticket, s: TicketState) = PlainCard(Modifier.testTag("ticket_result")) {
    var isTalkOpen by rememberSaveable(run.plan.id) { mutableStateOf(false) }
    Labelled(stringResource(R.string.support_cause), ticket.cause)
    Signs(R.string.support_signs, ticket.checks.indices.filter { ticket.checks[it].isKey }.map { ticket.checks[it].fact to (it in s.seen) })
    Signs(R.string.support_steps, ticket.steps.mapIndexed { i, step -> step.act to (i < s.done) })
    val lost = run.lines.flatMapIndexed { i, line -> line.notes.filter { it.kind.cost > 0 }.map { it to run.lines.take(i).lastOrNull { l -> l.isPlayer }?.text.orEmpty() } }
    if (lost.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.support_lost), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        lost.forEach { (note, words) ->
            Text(stringResource(R.string.quoted, words), style = MaterialTheme.typography.bodyMedium)
            Text(note.shown(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
    TextButton(onClick = { isTalkOpen = !isTalkOpen }, modifier = Modifier.testTag("ticket_talk")) { Text(stringResource(if (isTalkOpen) R.string.support_talk_hide else R.string.support_talk_show)) }
    if (isTalkOpen) run.lines.forEach { Text((if (it.isPlayer) stringResource(R.string.support_you) else run.plan.character) + ": " + it.text, style = MaterialTheme.typography.bodyMedium, color = if (it.isPlayer) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun Signs(@StringRes title: Int, signs: List<Pair<String, Boolean>>) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(stringResource(title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    signs.forEach { (text, isDone) -> Text((if (isDone) "✓ " else "✗ ") + text, style = MaterialTheme.typography.bodyMedium, color = if (isDone) successColor() else MaterialTheme.colorScheme.error) }
}
