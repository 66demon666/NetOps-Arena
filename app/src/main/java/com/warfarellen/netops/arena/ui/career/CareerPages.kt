package com.warfarellen.netops.arena.ui.career

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.engine.career.CareerEngine
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.CareerStatus
import com.warfarellen.netops.arena.engine.career.Choice
import com.warfarellen.netops.arena.engine.career.Entity
import com.warfarellen.netops.arena.engine.career.EntityKind
import com.warfarellen.netops.arena.engine.career.EventBank
import com.warfarellen.netops.arena.engine.career.Incident
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Shown
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

@Composable
internal fun ColumnScope.EventPage(
    state: CareerState, game: CareerGame, wall: Long, uid: Int,
    onDecided: (LogEntry, isNewChapter: Boolean) -> Unit, onOpenEntry: (Int) -> Unit, onGone: () -> Unit, onWork: (String) -> Unit, onTalk: ((String) -> Unit)? = null
) {
    val open = state.open.firstOrNull { it.uid == uid }
    val event = open?.let { game.engine.event(state, it) }
    var picked by rememberSaveable(uid) { mutableStateOf<Int?>(null) }
    var isSending by remember(uid) { mutableStateOf(false) }
    if (open == null || event == null) {
        // While the decision is being saved the event is gone already, but its outcome is about to open.
        if (!isSending) Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            InfoNote(stringResource(R.string.career_gone))
            Button(onClick = onGone) { Text(stringResource(R.string.career_continue)) }
        }
        return
    }
    fun text(raw: String) = game.engine.text(state, raw, open.who, open.uid)
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_event"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard(accent = if (event.isUrgent) MaterialTheme.colorScheme.error else null) {
                Text(
                    senderName(state, game, open) + " · " + deadlineText(state, game, open, wall), style = MaterialTheme.typography.bodySmall,
                    color = if (event.isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(text(event.title), style = MaterialTheme.typography.titleLarge)
                Text(text(event.text), style = MaterialTheme.typography.bodyLarge)
                state.incidents.firstOrNull { it.uid == uid }?.let { Text(authorText(it), Modifier.testTag("career_author"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        state.entry(open.cause)?.let { c -> item { Cause(c, onOpenEntry) } }
        val person = game.engine.sender(state, open)
        if (person != null && onTalk != null && game.engine.canFinishTalk(state, person.id)) item {
            OutlinedButton(onClick = { onTalk(person.id) }, enabled = game.engine.canTalk(state, person.id), modifier = Modifier.testTag("career_talk")) { Text(stringResource(R.string.career_talk_with, person.name)) }
            HoursNote(state, 1)
        }
        item { SectionTitle(stringResource(R.string.career_choices)) }
        items(event.choices.size) { i -> ChoiceCard(state, game, event.choices[i], text(event.choices[i].text), picked == i, "career_choice_$i") { picked = i } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        Button(
            onClick = {
                val choice = picked ?: return@Button
                if (event.choices[choice].work != null) { onWork("$uid.$choice"); return@Button }
                isSending = true
                val chapter = state.chapter
                val wasPlaying = state.status == CareerStatus.PLAYING
                game.launch {
                    val entry = decide(uid, choice)
                    isSending = false
                    if (entry != null) onDecided(entry, wasPlaying && entry.shown.any { it.note == Shown.Note.CONTRACT } || wasPlaying && event.id == "promo_$chapter" && chapter < CareerState.LAST_CHAPTER)
                }
            },
            enabled = !isSending && picked?.let { event.choices.getOrNull(it) }?.let { game.engine.block(state, it) == null } == true,
            modifier = Modifier.weight(1f).testTag("career_decide")
        ) { Text(stringResource(if (picked?.let { event.choices.getOrNull(it)?.work } != null) R.string.career_to_map else R.string.career_decide)) }
    }
}

/** Why a button is off when there is money and everything else, but the working day is over. */
@Composable
internal fun HoursNote(state: CareerState, hours: Int, modifier: Modifier = Modifier) {
    val left = state["me"]?.get(Stat.HOURS) ?: 0
    if (state.isRunning && left < hours) Text(stringResource(R.string.career_no_hours, hours, left), modifier.testTag("career_no_hours"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
}

/** One of several, chosen by a touch. */
@Composable
internal fun PickCard(isPicked: Boolean, tag: String, onPick: () -> Unit, isEnabled: Boolean = true, content: @Composable ColumnScope.() -> Unit) = Surface(
    onClick = onPick, enabled = isEnabled, modifier = Modifier.fillMaxWidth().testTag(tag).semantics { selected = isPicked; role = Role.RadioButton }, shape = MaterialTheme.shapes.large,
    color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    border = BorderStroke(1.dp, if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
) {
    Row(Modifier.padding(end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = isPicked, onClick = null, enabled = isEnabled, modifier = Modifier.padding(horizontal = 14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}

@Composable
private fun ChoiceCard(state: CareerState, game: CareerGame, choice: Choice, text: String, isPicked: Boolean, tag: String, isEnabled: Boolean = true, note: String? = null, onPick: () -> Unit) {
    val block = game.engine.block(state, choice)
    val overtime = game.engine.overtime(state, choice)
    val costs = listOfNotNull(
        choice.hours.takeIf { it > 0 }?.let { stringResource(R.string.career_cost_hours, it) },
        choice.money.takeIf { it > 0 }?.let { stringResource(R.string.career_cost_money, it) },
        overtime.takeIf { it > 0 }?.let { stringResource(R.string.career_cost_overtime, it * CareerEngine.OVERTIME_ENERGY) }
    ).ifEmpty { listOfNotNull(stringResource(R.string.career_cost_free).takeIf { note == null }) } + listOfNotNull(choice.chance?.let { stringResource(R.string.career_risky) }, choice.work?.let { stringResource(R.string.career_by_hand) }, note)
    Surface(
        onClick = onPick, enabled = block == null && isEnabled,
        modifier = Modifier.fillMaxWidth().testTag(tag).semantics { selected = isPicked; role = Role.RadioButton },
        shape = MaterialTheme.shapes.large,
        color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = isPicked, onClick = null, enabled = block == null && isEnabled, modifier = Modifier.padding(horizontal = 14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val main = if (isPicked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                Text(text, style = MaterialTheme.typography.bodyLarge, color = if (block == null && isEnabled) main else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    costs.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = if (isPicked) main else MaterialTheme.colorScheme.onSurfaceVariant
                )
                val reason = when (block) {
                    CareerEngine.Block.MONEY -> stringResource(R.string.career_no_money)
                    CareerEngine.Block.SKILL -> choice.needs?.let { (stat, min) -> stringResource(R.string.career_no_skill, statName(stat), min, state["me"]?.get(stat) ?: 0) }
                    CareerEngine.Block.ENERGY -> stringResource(R.string.career_no_energy)
                    null -> null
                }
                if (reason != null) Text(reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun Cause(cause: LogEntry, onOpenEntry: (Int) -> Unit) = PlainCard(onClick = { onOpenEntry(cause.id) }, modifier = Modifier.testTag("career_cause")) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
        Column {
            Text(stringResource(R.string.career_why), style = MaterialTheme.typography.titleSmall)
            Text(
                if (cause.kind == LogEntry.Kind.INFO) stringResource(R.string.career_why_info, cause.result.ifBlank { cause.title }) else stringResource(R.string.career_why_text, cause.choice.ifBlank { cause.title }, cause.day),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun ColumnScope.EntryPage(state: CareerState, entry: LogEntry, headline: String?, onOpenEntry: (Int) -> Unit, onDone: () -> Unit) {
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_entry"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (headline != null) item { InfoNote(headline, icon = Icons.Rounded.TrendingUp, accent = successColor()) }
        item {
            PlainCard {
                Text(stringResource(R.string.career_day, entry.day), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(entryTitle(entry), style = MaterialTheme.typography.titleLarge)
                if (entry.kind == LogEntry.Kind.DAY) Text(stringResource(R.string.career_day_stats, entry.choice, entry.result), style = MaterialTheme.typography.bodyLarge)
                else {
                    if (entry.kind == LogEntry.Kind.HANDLED) Text(
                        stringResource(R.string.career_handled, entry.choice), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    ) else if (entry.kind == LogEntry.Kind.JOB) Text(
                        if (entry.choice.isBlank()) stringResource(R.string.career_job_lost) else entry.choice,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    ) else if (entry.kind != LogEntry.Kind.INFO) Text(
                        if (entry.choice.isBlank()) stringResource(R.string.career_ignored) else stringResource(R.string.career_chosen) + ": " + entry.choice,
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (entry.result.isNotBlank()) Text(entry.result, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        item {
            PlainCard {
                Text(stringResource(R.string.career_changes), style = MaterialTheme.typography.titleSmall)
                if (entry.shown.isEmpty()) Text(stringResource(R.string.career_no_changes), style = MaterialTheme.typography.bodyMedium)
                merged(entry.shown).forEach { ShownRow(it) }
            }
        }
        state.entry(entry.cause)?.let { c -> item { Cause(c, onOpenEntry) } }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        Button(onClick = onDone, modifier = Modifier.weight(1f).testTag("career_continue")) { Text(stringResource(R.string.career_continue)) }
    }
}

/** The price and the outcome may touch the same number: the player needs their sum. */
private fun merged(shown: List<Shown>): List<Shown> =
    shown.groupBy { Triple(it.name, it.stat, it.note) }.map { (_, same) -> same.first().copy(delta = same.sumOf { it.delta }) }.filter { it.stat == null || it.delta != 0 || it.note == Shown.Note.PRACTICE }

@Composable
private fun entryTitle(e: LogEntry): String = if (e.kind == LogEntry.Kind.DAY) stringResource(R.string.career_day_title, e.day) else e.title

private val goodWhenLow = setOf(Stat.STRESS, Stat.SATURATION, Stat.LOAD, Stat.PRICE, Stat.SALARY)

@Composable
internal fun statName(stat: Stat): String = stringResource(
    when (stat) {
        Stat.MONEY -> R.string.career_stat_money
        Stat.INCOME -> R.string.career_stat_income
        Stat.ENERGY -> R.string.career_stat_energy
        Stat.HOURS -> R.string.career_stat_hours
        Stat.TECH -> R.string.career_stat_tech
        Stat.SOFT -> R.string.career_stat_soft
        Stat.TRUST -> R.string.career_stat_trust
        Stat.STRESS -> R.string.career_stat_stress
        Stat.SATURATION -> R.string.career_stat_saturation
        Stat.SKILL -> R.string.career_stat_skill
        Stat.PRICE -> R.string.career_stat_price
        Stat.SALARY -> R.string.career_stat_salary
        Stat.CONDITION -> R.string.career_stat_condition
        Stat.QUALITY -> R.string.career_stat_quality
        Stat.LOAD -> R.string.career_stat_load
    }
)

@Composable
internal fun ShownRow(s: Shown) {
    val stat = s.stat
    val isGood = when {
        s.note == Shown.Note.PRACTICE -> true
        stat != null -> (s.delta > 0) != (stat in goodWhenLow)
        else -> s.note !in setOf(Shown.Note.IDLE, Shown.Note.LEFT, Shown.Note.DOWN, Shown.Note.DEBT, Shown.Note.INFECTED, Shown.Note.LATE, Shown.Note.TROUBLE, Shown.Note.SCOLDED, Shown.Note.EXAM_FAILED)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (stat != null) "${s.name}, ${statName(stat)}" else s.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(
            if (stat != null && s.note != Shown.Note.PRACTICE) (if (s.delta > 0) "+${s.delta}" else "−${-s.delta}") else stringResource(
                when (s.note) {
                    Shown.Note.IDLE -> R.string.career_note_idle
                    Shown.Note.JOINED -> R.string.career_note_joined
                    Shown.Note.LEFT -> R.string.career_note_left
                    Shown.Note.UP -> R.string.career_note_up
                    Shown.Note.DOWN -> R.string.career_note_down
                    Shown.Note.DEBT -> R.string.career_note_debt
                    Shown.Note.DEBT_PAID -> R.string.career_note_debt_paid
                    Shown.Note.WIRED -> R.string.career_note_wired
                    Shown.Note.UNWIRED -> R.string.career_note_unwired
                    Shown.Note.SETUP -> R.string.career_note_setup
                    Shown.Note.INFECTED -> R.string.career_note_infected
                    Shown.Note.CLEANED -> R.string.career_note_cleaned
                    Shown.Note.ORDERED -> R.string.career_note_ordered
                    Shown.Note.DELIVERED -> R.string.career_note_delivered
                    Shown.Note.LATE -> R.string.career_note_late
                    Shown.Note.SOONER -> R.string.career_note_sooner
                    Shown.Note.TROUBLE -> R.string.career_note_trouble
                    Shown.Note.MENDED -> R.string.career_note_mended
                    Shown.Note.OFFER -> R.string.career_note_offer
                    Shown.Note.BOUGHT -> R.string.career_note_bought
                    Shown.Note.CANDIDATE -> R.string.career_note_candidate
                    Shown.Note.INSTALL -> R.string.career_dept_install
                    Shown.Note.SUPPORT -> R.string.career_dept_support
                    Shown.Note.SALES -> R.string.career_dept_sales
                    Shown.Note.NO_DEPT -> R.string.career_dept_none
                    Shown.Note.HEAD -> R.string.career_head
                    Shown.Note.PRACTICE -> R.string.career_note_practice
                    Shown.Note.PRAISED -> R.string.career_note_praised
                    Shown.Note.SCOLDED -> R.string.career_note_scolded
                    Shown.Note.GRADE -> R.string.career_note_grade
                    Shown.Note.EXAM_FAILED -> R.string.career_note_exam_failed
                    Shown.Note.SWITCHING -> R.string.career_note_rank_switching
                    Shown.Note.ROUTING -> R.string.career_note_rank_routing
                    Shown.Note.SERVICES -> R.string.career_note_rank_services
                    Shown.Note.SECURITY -> R.string.career_note_rank_security
                    Shown.Note.CONTRACT -> R.string.career_note_contract
                    Shown.Note.SECRET, null -> R.string.career_note_secret
                }
            ),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
            color = if (isGood) successColor() else MaterialTheme.colorScheme.error
        )
    }
}

@Composable
internal fun EntryCard(e: LogEntry, onOpen: () -> Unit) = PlainCard(onClick = onOpen) {
    Text(stringResource(R.string.career_day, e.day), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(entryTitle(e), style = MaterialTheme.typography.titleSmall)
    Text(
        when {
            e.kind == LogEntry.Kind.DAY -> stringResource(R.string.career_day_stats, e.choice, e.result)
            e.kind == LogEntry.Kind.INFO -> stringResource(R.string.career_changes_count, e.shown.size)
            e.kind == LogEntry.Kind.JOB -> e.choice.ifBlank { stringResource(R.string.career_job_lost) }
            e.choice.isBlank() -> stringResource(R.string.career_ignored)
            else -> e.choice
        },
        style = MaterialTheme.typography.bodyMedium,
        color = if (e.kind == LogEntry.Kind.IGNORED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
internal fun JournalPage(state: CareerState, onOpenEntry: (Int) -> Unit) =
    LazyColumn(Modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.log.isEmpty()) item { InfoNote(stringResource(R.string.career_journal_empty)) }
        items(state.log.asReversed(), key = { it.id }) { e -> EntryCard(e) { onOpenEntry(e.id) } }
    }

internal fun dateTime(wall: Long): String = java.text.SimpleDateFormat("d MMMM, HH:mm", AppLanguage.current.locale).format(wall)

@Composable
internal fun authorText(i: Incident): String = when (i.source) {
    Incident.Source.AI -> stringResource(R.string.career_author_ai, i.model)
    Incident.Source.CHAIN -> stringResource(R.string.career_author_chain)
    Incident.Source.BASE -> stringResource(if (i.isInstead) R.string.career_author_instead else R.string.career_author_base)
}

/** Everything that has come so far: when, who invented it, from what, and what became of it. */
@Composable
internal fun IncidentsPage(state: CareerState, game: CareerGame, hasModel: Boolean, onOpenEntry: (Int) -> Unit, onOpenEvent: (Int) -> Unit) {
    var onlyAi by rememberSaveable { mutableStateOf(false) }
    val shown = state.incidents.asReversed().filter { !onlyAi || it.source == Incident.Source.AI || it.isInstead }
    LazyColumn(Modifier.fillMaxSize().gutter().testTag("career_incident_list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.isRunning) item(key = "source") { PlainCard { SourceSlider(state.aiShare, hasModel) { share -> game.launch { setAiShare(share) } } } }
        item(key = "counts") {
            val by = state.incidents.groupingBy { it.source }.eachCount()
            PlainCard {
                Text(
                    stringResource(R.string.career_incident_counts, by[Incident.Source.AI] ?: 0, by[Incident.Source.BASE] ?: 0, by[Incident.Source.CHAIN] ?: 0, state.incidents.count { it.isInstead }),
                    style = MaterialTheme.typography.bodyMedium
                )
                FilterChip(selected = onlyAi, onClick = { onlyAi = !onlyAi }, label = { Text(stringResource(R.string.career_incident_only_ai)) }, modifier = Modifier.testTag("career_only_ai"))
            }
        }
        if (shown.isEmpty()) item(key = "empty") { InfoNote(stringResource(R.string.career_incidents_empty)) }
        items(shown, key = { it.uid }) { i ->
            val open = state.open.firstOrNull { it.uid == i.uid }
            val end = state.log.firstOrNull { it.event == i.uid }
            IncidentCard(state, i, open != null, end, when { open != null -> { { onOpenEvent(i.uid) } }; end != null -> { { onOpenEntry(end.id) } }; else -> null })
        }
        item(key = "end") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun IncidentCard(state: CareerState, i: Incident, isOpen: Boolean, end: LogEntry?, onOpen: (() -> Unit)?) = PlainCard(onClick = onOpen, modifier = Modifier.testTag("career_incident_${i.uid}")) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(dateTime(i.wall), style = MaterialTheme.typography.bodySmall, color = muted)
    Text(i.title, style = MaterialTheme.typography.titleSmall)
    Text(
        authorText(i) + if (i.source == Incident.Source.AI) ", " + stringResource(R.string.career_incident_seconds, i.seconds) else "",
        style = MaterialTheme.typography.bodyMedium, color = if (i.source == Incident.Source.AI) MaterialTheme.colorScheme.primary else muted
    )
    if (i.error.isNotBlank()) Text(stringResource(R.string.career_incident_error, i.error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    // An entry about what the model did meanwhile is not a decision of the player.
    val cause = end?.cause ?: state.open.firstOrNull { it.uid == i.uid }?.cause
    state.entry(cause)?.takeIf { it.kind != LogEntry.Kind.INFO }?.let { Text(stringResource(R.string.career_why_text, it.choice.ifBlank { it.title }, it.day), style = MaterialTheme.typography.bodyMedium) }
    if (i.acts.isNotEmpty()) {
        Text(stringResource(R.string.career_incident_acts), style = MaterialTheme.typography.bodySmall, color = muted)
        merged(i.acts).forEach { ShownRow(it) }
    }
    if (i.refused > 0) Text(stringResource(R.string.career_incident_refused, i.refused), style = MaterialTheme.typography.bodySmall, color = muted)
    Text(
        when {
            isOpen -> stringResource(R.string.career_incident_open)
            end == null -> stringResource(R.string.career_incident_closed)
            end.kind == LogEntry.Kind.IGNORED -> stringResource(R.string.career_ignored)
            else -> stringResource(R.string.career_chosen) + ": " + end.choice
        },
        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
        color = if (end?.kind == LogEntry.Kind.IGNORED) MaterialTheme.colorScheme.error else if (isOpen) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
    )
}

@Composable
internal fun DebtsPage(state: CareerState, onOpenEntry: (Int) -> Unit) =
    LazyColumn(Modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { InfoNote(stringResource(if (state.debts.isEmpty()) R.string.career_debts_none else R.string.career_debts_note)) }
        items(state.debts, key = { it.id }) { d ->
            val cause = state.entry(d.cause)
            PlainCard(onClick = cause?.let { { onOpenEntry(it.id) } }) {
                Text(EventBank.builtIn.debts[d.id].orEmpty(), style = MaterialTheme.typography.titleSmall)
                Text(
                    listOfNotNull(stringResource(R.string.career_debt_since, (d.since / CareerState.DAY).toInt() + 1), cause?.let { it.choice.ifBlank { it.title } }).joinToString(". "),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

@Composable
internal fun PeoplePage(state: CareerState, game: CareerGame, hasModel: Boolean, onAsk: (String) -> Unit, onMode: (Evidence.Mode, String) -> Unit, onTalk: (String) -> Unit) = EntityList(
    listOf(EntityKind.STAFF, EntityKind.BOSS, EntityKind.USERS, EntityKind.CLIENT, EntityKind.SUPPLIER, EntityKind.CITY).flatMap { state.of(it) },
    header = if (hasModel) null else { { InfoNote(stringResource(R.string.career_talk_needs_ai)) } }
) { e ->
    val engine = game.engine
    val gives = when (e.kind) {
        EntityKind.BOSS -> stringResource(R.string.career_gives_boss, engine.bossBudget(state))
        EntityKind.SUPPLIER -> stringResource(R.string.career_gives_supplier, engine.orderPrice(state), engine.orderDays(state))
        EntityKind.STAFF -> stringResource(R.string.career_gives_staff)
        EntityKind.CLIENT -> stringResource(R.string.career_gives_client, e[Stat.INCOME])
        EntityKind.CITY -> stringResource(R.string.career_reputation_note)
        else -> stringResource(R.string.career_gives_users)
    }
    Text(gives, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    state.promises.filter { it.who == e.id }.forEach { Text(stringResource(R.string.career_promise, it.text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.tertiary) }
    if (state.isRunning && engine.asks(state, e.id) != null && !engine.hasAsked(state, e.id)) Button(onClick = { onAsk(e.id) }, enabled = engine.canAsk(state, e.id), modifier = Modifier.testTag("career_ask_${e.id}")) { Text(stringResource(R.string.career_ask)) }
    else if (state.isRunning && engine.asks(state, e.id) != null) Text(stringResource(R.string.career_ask_tomorrow), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    // Results of the other modes change the company, each kind once a day.
    when (e.kind) {
        EntityKind.STAFF -> Triple(CareerEngine.Gain.TAUGHT, Evidence.Mode.EXPLAIN, R.string.career_teach)
        EntityKind.SUPPLIER -> Triple(CareerEngine.Gain.CAUGHT, Evidence.Mode.LIE, R.string.career_check_supplier)
        EntityKind.BOSS -> Triple(CareerEngine.Gain.HIRED, Evidence.Mode.INTERVIEW, R.string.career_go_interview)
        EntityKind.CITY -> if (state.hasContract) null else Triple(CareerEngine.Gain.TAUGHT, Evidence.Mode.EXPLAIN, R.string.career_help_town)
        else -> null
    }?.let { (gain, mode, label) ->
        if (engine.canGain(state, gain)) Column {
            OutlinedButton(onClick = { onMode(mode, e.id) }, modifier = Modifier.testTag("career_mode_${e.id}")) { Text(stringResource(label)) }
            Text(stringResource(when (gain) { CareerEngine.Gain.TAUGHT -> if (e.kind == EntityKind.CITY) R.string.career_help_town_note else R.string.career_teach_note; CareerEngine.Gain.CAUGHT -> R.string.career_check_note; else -> R.string.career_interview_note }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (engine.asks(state, e.id) != null && !engine.hasAsked(state, e.id) || hasModel && engine.canFinishTalk(state, e.id)) HoursNote(state, 1)
    if (hasModel && e.kind in Talk.KINDS) {
        if (engine.canFinishTalk(state, e.id)) OutlinedButton(onClick = { onTalk(e.id) }, enabled = engine.canTalk(state, e.id), modifier = Modifier.testTag("career_talk_${e.id}")) { Text(stringResource(R.string.career_talk)) }
        else if (state.isRunning) Text(stringResource(R.string.career_talk_tomorrow), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What to ask a person for. Trust decides, and the player sees how much of it there is. */
@Composable
internal fun ColumnScope.AskPage(state: CareerState, game: CareerGame, who: String, onDone: (LogEntry) -> Unit) {
    val event = game.engine.asks(state, who) ?: return
    var picked by rememberSaveable(who) { mutableStateOf<Int?>(null) }
    var isSending by remember(who) { mutableStateOf(false) }
    LazyColumn(Modifier.weight(1f).gutter().testTag("career_ask"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            PlainCard {
                Text(event.text, style = MaterialTheme.typography.bodyLarge)
                Meter(stringResource(R.string.career_stat_trust).replaceFirstChar { it.uppercase() }, state[who]?.get(Stat.TRUST) ?: 0)
            }
        }
        items(event.choices.size) { i ->
            val choice = event.choices[i]
            val isAskable = game.engine.isAskable(state, choice)
            val hours = game.engine.askHours(choice)
            ChoiceCard(
                state, game, choice.copy(chance = null, hours = hours), choice.text, picked == i, "career_ask_choice_$i", isEnabled = isAskable && !isSending && game.engine.hasHours(state, hours),
                note = if (isAskable) stringResource(R.string.career_ask_chance, game.engine.askChance(state, who, choice)) else stringResource(R.string.career_ask_nothing)
            ) { picked = i }
            HoursNote(state, hours)
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
    StickyActionBar(applyNavigationBarInsets = false) {
        Button(
            onClick = {
                val choice = picked ?: return@Button
                isSending = true
                game.launch { val entry = ask(who, choice); isSending = false; if (entry != null) onDone(entry) }
            },
            enabled = !isSending && picked?.let { game.engine.block(state, event.choices[it]) == null && game.engine.isAskable(state, event.choices[it]) && game.engine.hasHours(state, game.engine.askHours(event.choices[it])) } == true && game.engine.canAsk(state, who),
            modifier = Modifier.weight(1f).testTag("career_ask_send")
        ) { Text(stringResource(R.string.career_ask)) }
    }
}

@Composable
internal fun EntityList(list: List<Entity>, modifier: Modifier = Modifier, header: (@Composable ColumnScope.() -> Unit)? = null, more: @Composable ColumnScope.(Entity) -> Unit = {}) = LazyColumn(modifier.fillMaxSize().gutter(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (header != null) item(key = "header") { Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = header) }
    items(list, key = { it.id }) { e ->
        PlainCard(accent = if (e.isUp) null else MaterialTheme.colorScheme.error) {
            Text(e.name, style = MaterialTheme.typography.titleSmall)
            Text(
                if (e.isUp) e.role else e.role + ", " + stringResource(R.string.career_down), style = MaterialTheme.typography.bodySmall,
                color = if (e.isUp) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
            )
            e.stats.forEach { (stat, value) ->
                if (stat == Stat.INCOME || stat == Stat.PRICE || stat == Stat.SALARY) Text("${statName(stat)}: $value", style = MaterialTheme.typography.bodyMedium)
                else Meter(statName(stat).replaceFirstChar { it.uppercase() }, value, stat in goodWhenLow)
            }
            if (e.isSecretKnown) Text(stringResource(R.string.career_secret) + ": " + e.secret, style = MaterialTheme.typography.bodyMedium)
            more(e)
        }
    }
    item { Spacer(Modifier.height(24.dp)) }
}
