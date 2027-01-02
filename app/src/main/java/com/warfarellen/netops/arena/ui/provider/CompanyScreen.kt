package com.warfarellen.netops.arena.ui.provider

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.provider.Decision
import com.warfarellen.netops.arena.engine.provider.DecisionKind
import com.warfarellen.netops.arena.engine.provider.Decisions
import com.warfarellen.netops.arena.engine.provider.Role
import com.warfarellen.netops.arena.engine.provider.Staff
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.Worker
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.provider.Live
import kotlin.math.roundToInt

/** Work that is going on, people who do it, and those who look for work. */
@Composable
internal fun CompanyPage(live: Live, act: PanelActions) {
    val w = live.world
    val company = w.company
    val c = MaterialTheme.colorScheme
    Text(stringResource(R.string.provider_jobs), style = MaterialTheme.typography.titleMedium)
    if (company.jobs.isEmpty()) Body(stringResource(R.string.provider_jobs_none))
    company.jobs.forEachIndexed { i, j ->
        Card(tag = "provider_job_$i", onClick = { act.panel(Panel.OfJob(j.id)) }) {
            val who = j.worker?.let { Staff.worker(w, it) }
            Text(jobTitle(w, j), style = MaterialTheme.typography.titleSmall)
            LinearProgressIndicator(progress = { (j.done / j.work).coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth(), gapSize = 0.dp, drawStopIndicator = {})
            Text(if (who != null) stringResource(R.string.provider_job_by, workerName(who.name), Staff.left(w, j) ?: 0) else stringResource(R.string.provider_job_needs, stringResource(roleTitle(j.kind.role))), style = MaterialTheme.typography.bodySmall, color = if (who != null) c.onSurfaceVariant else c.tertiary)
        }
    }
    Text(stringResource(R.string.provider_staff), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
    Pair2(stringResource(R.string.provider_wages), perSecond(Staff.wages(w)))
    company.staff.forEach { Person(live, it, act) }
    Text(stringResource(R.string.provider_applicants), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
    if (company.applicants.isEmpty()) Body(stringResource(R.string.provider_applicants_none))
    company.applicants.forEachIndexed { i, a ->
        Card {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(workerName(a.name) + ", " + stringResource(roleTitle(a.role)).lowercase(), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(roleAbout(a.role)) + ". " + stringResource(R.string.provider_skill, (a.skill * 100).roundToInt()) + ", " + perSecond(a.pay), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Button(onClick = { act.edit { Staff.hire(it, a.id) } }, enabled = w.money >= Staff.hirePrice(a), modifier = Modifier.heightIn(min = 48.dp).testTag("provider_hire_$i")) { Text(stringResource(R.string.provider_hire, credits(Staff.hirePrice(a)))) }
            }
        }
    }
    Body(stringResource(R.string.provider_applicants_about))
}

@Composable
private fun Person(live: Live, p: Worker, act: PanelActions) = Card(tag = "provider_worker_${p.id}") {
    val w = live.world
    val c = MaterialTheme.colorScheme
    var isFiring by remember(p.id) { mutableStateOf(false) }
    val job = w.company.jobs.firstOrNull { it.worker == p.id }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(workerName(p.name) + if (p.role == Role.FOUNDER) "" else ", " + stringResource(roleTitle(p.role)).lowercase(), style = MaterialTheme.typography.titleSmall)
            Text(when { !p.isHere(w) -> (p.awayUntil - w.time).let { if (it > 3600) stringResource(R.string.provider_worker_gone) else stringResource(R.string.provider_worker_away, it.toInt()) }; job != null -> jobTitle(w, job); p.role == Role.SALES -> stringResource(roleAbout(p.role)); else -> stringResource(R.string.provider_worker_free) }, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
        if (p.role != Role.FOUNDER) TextButton(onClick = { isFiring = true }, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.provider_fire)) }
    }
    Bar(stringResource(R.string.provider_bar_skill), p.skill, c.primary)
    if (p.role != Role.FOUNDER) {
        Bar(stringResource(R.string.provider_bar_energy), p.energy / 100, if (p.energy < 20) c.error else c.secondary)
        Bar(stringResource(R.string.provider_bar_mood), p.mood, if (p.mood < 0.3) c.error else c.secondary)
    }
    if (isFiring) Ask(stringResource(R.string.provider_fire_ask, workerName(p.name)), stringResource(R.string.provider_fire), { isFiring = false }) { act.edit { Staff.fire(it, p.id) } }
}

@Composable
private fun Bar(title: String, v: Double, color: Color) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(title, Modifier.weight(0.34f), style = MaterialTheme.typography.bodySmall)
    LinearProgressIndicator(progress = { v.coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.weight(0.5f), color = color, gapSize = 0.dp, drawStopIndicator = {})
    Text("${(v * 100).roundToInt()}%", Modifier.weight(0.16f), style = MaterialTheme.typography.bodySmall)
}

/** Who does a job: the player may send somebody else. */
@Composable
internal fun JobPanel(live: Live, id: Int, act: PanelActions) {
    val w = live.world
    val j = w.company.jobs.firstOrNull { it.id == id } ?: return
    Head(jobTitle(w, j), stringResource(R.string.provider_job_whose, stringResource(roleTitle(j.kind.role)).lowercase()), act.close)
    w.company.staff.filter { it.isHere(w) && it.role != Role.SALES }.sortedByDescending { Staff.speed(it, j.kind) }.forEach { p ->
        val seconds = Math.ceil((j.work - j.done) / Staff.speed(p, j.kind)).toInt()
        val other = w.company.jobs.firstOrNull { it.worker == p.id && it.id != id }
        Item(workerName(p.name), if (p.id == j.worker) stringResource(R.string.provider_job_now) else if (other != null) stringResource(R.string.provider_job_leaves, jobTitle(w, other)) else stringResource(R.string.provider_worker_free), stringResource(R.string.provider_seconds, seconds), "provider_send_${p.id}", isMarked = p.id == j.worker) { act.edit { Turn(Staff.assign(it, id, p.id)) } }
    }
    if (w.company.jobs.firstOrNull()?.id != id) OutlinedButton(onClick = { act.edit { Turn(Staff.first(it, id)) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("provider_job_first")) { Text(stringResource(R.string.provider_job_first)) }
}

/** Who or what a question is about. */
private fun about(w: World, d: Decision): String = when (d.kind) {
    DecisionKind.RAISE, DecisionKind.TIRED, DecisionKind.POACH, DecisionKind.COURSE, DecisionKind.CONFERENCE -> Staff.worker(w, d.target)?.let { workerName(it.name) }
    DecisionKind.HOT, DecisionKind.INSPECTOR, DecisionKind.SPARE -> w.place(d.target)?.let { nodeName(w, it) }
    else -> null
}.orEmpty()

/** A question of the company. The time stands still until it is answered. */
@Composable
internal fun DecisionDialog(live: Live, d: Decision, act: PanelActions) {
    val w = live.world
    val texts = decisionTexts(d.kind)
    val who = about(w, d)
    AlertDialog(
        onDismissRequest = {}, modifier = Modifier.testTag("provider_decision"), title = { Text(stringResource(texts[0], who)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(texts[1], who))
                if (d.sum > 0 && (d.kind == DecisionKind.GUARANTEE || d.kind == DecisionKind.SPARE)) Text(stringResource(R.string.provider_decision_sum, credits(d.sum)), style = MaterialTheme.typography.labelLarge)
                texts.drop(2).forEachIndexed { i, t ->
                    val price = Decisions.price(w, d, i)
                    OutlinedButton(onClick = { act.edit { Decisions.choose(it, i) } }, enabled = w.money >= price, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).testTag("provider_option_$i")) { Text(stringResource(t) + if (price > 0) ", " + credits(price) else "") }
                }
                Text(stringResource(R.string.provider_decision_wait), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, confirmButton = {}
    )
}
