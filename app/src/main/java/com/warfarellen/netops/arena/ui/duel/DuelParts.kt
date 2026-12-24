package com.warfarellen.netops.arena.ui.duel

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.ui.career.ShownRow
import com.warfarellen.netops.arena.ui.components.BusyButtonIcon
import com.warfarellen.netops.arena.ui.components.FilterDropdown
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

/** The first case that is not passed yet, else any other one. */
internal fun nextCase(ids: List<String>, best: Map<String, DuelBest>, current: String? = null): String? =
    ids.firstOrNull { it != current && best[it]?.isPassed != true } ?: ids.firstOrNull { it != current }

@Composable
internal fun levelText(level: Int) = stringResource(when (level) { 1 -> R.string.lie_level_1; 2 -> R.string.lie_level_2; else -> R.string.lie_level_3 })

/** How many cases are passed and the way to the next one. */
@Composable
internal fun ShelfProgress(ids: List<String>, best: Map<String, DuelBest>, @StringRes title: Int, tag: String, onNext: (String) -> Unit, more: @Composable () -> Unit = {}) {
    val passed = ids.count { best[it]?.isPassed == true }
    PlainCard(Modifier.testTag("${tag}_total")) {
        Text(stringResource(title, passed, ids.size), style = MaterialTheme.typography.titleSmall)
        LinearProgressIndicator(progress = { passed.toFloat() / ids.size }, modifier = Modifier.fillMaxWidth(), color = successColor(), drawStopIndicator = {})
        more()
        ids.firstOrNull { best[it]?.isPassed != true }?.let { id ->
            Button(onClick = { onNext(id) }, modifier = Modifier.fillMaxWidth().testTag("${tag}_continue")) { Text(stringResource(if (passed == 0) R.string.lie_begin else R.string.lie_continue)) }
        }
    }
}

@Composable
internal fun NewCaseCard(
    @StringRes title: Int, @StringRes hint: Int, topic: String, onTopic: (String) -> Unit, level: EngineerLevel, onLevel: (EngineerLevel) -> Unit,
    isBusy: Boolean, error: String?, tag: String, extra: @Composable () -> Unit = {}, onCreate: () -> Unit
) = PlainCard {
    Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
    extra()
    OutlinedTextField(
        value = topic, onValueChange = onTopic, enabled = !isBusy, placeholder = { Text(stringResource(hint)) }, maxLines = 6,
        modifier = Modifier.fillMaxWidth().testTag("${tag}_topic")
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilterDropdown(
            label = stringResource(R.string.lie_level), options = EngineerLevel.entries.map { it.titleRu }, selectedIndex = level.ordinal,
            onSelect = { onLevel(EngineerLevel.entries[it]) }, modifier = Modifier.weight(1f), tag = "${tag}_level"
        )
        Button(onClick = onCreate, enabled = !isBusy, modifier = Modifier.testTag("${tag}_start")) {
            BusyButtonIcon(busy = isBusy)
            Text(stringResource(R.string.lie_generate))
        }
    }
    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
}

@Composable
internal fun CaseRow(id: String, title: String, subtitle: String, best: DuelBest?, icon: ImageVector, onOpen: () -> Unit) = ListRow(
    title, subtitle = if (best == null) subtitle else stringResource(R.string.duel_best, subtitle, best.percent),
    icon = if (best?.isPassed == true) Icons.Rounded.CheckCircle else icon,
    accent = if (best?.isPassed == true) successColor() else MaterialTheme.colorScheme.tertiary, tag = "open_$id", onClick = onOpen
)

/** Stays above the talk. */
@Composable
internal fun StepProgress(done: Int, total: Int, title: String, note: String?, more: @Composable () -> Unit = {}) = Column(Modifier.gutter().padding(vertical = 8.dp).testTag("step_progress"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth(), drawStopIndicator = {})
    more()
}

/** Ready lines instead of the input field. */
@Composable
internal fun ReadyAnswers(options: List<String>, used: Set<Int>, tag: String, maxHeight: Int = 420, onPick: (Int) -> Unit) = Column(Modifier.heightIn(max = maxHeight.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    options.forEachIndexed { i, text -> if (i !in used) PlainCard(Modifier.testTag("${tag}_$i"), onClick = { onPick(i) }) { Text(text, style = MaterialTheme.typography.bodyMedium) } }
}

/** What the result has proven, instead of points. */
@Composable
internal fun Proof(e: Evidence, company: LogEntry? = null) = Column(Modifier.testTag("duel_proof"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(stringResource(R.string.proof_title, e.skills.joinToString(", ") { it.title }), style = MaterialTheme.typography.titleSmall, color = successColor())
    Text(e.fact, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (company != null) Column(Modifier.padding(top = 10.dp).testTag("duel_company"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.career_gain_title), style = MaterialTheme.typography.titleSmall)
        company.shown.forEach { ShownRow(it) }
        if (e.mode == Evidence.Mode.INTERVIEW) Text(stringResource(R.string.career_gain_offer), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
