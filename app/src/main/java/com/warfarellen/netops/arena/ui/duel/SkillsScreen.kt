package com.warfarellen.netops.arena.ui.duel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.quiz.SkillGap
import com.warfarellen.netops.arena.engine.quiz.SkillLine
import com.warfarellen.netops.arena.engine.quiz.SkillMap
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.model.SkillState
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

private fun modeTitle(mode: Evidence.Mode): Int = when (mode) {
    Evidence.Mode.EXPLAIN -> R.string.explain_title
    Evidence.Mode.LIE -> R.string.lie_title
    Evidence.Mode.INTERVIEW -> R.string.interview_title
    Evidence.Mode.CAREER -> R.string.career_title
    Evidence.Mode.PROVIDER -> R.string.provider_title
}

/** Modes that can prove a skill. */
private fun waysOf(skill: Skill): List<Evidence.Mode> = when (skill) {
    Skill.EXPLAINING -> listOf(Evidence.Mode.EXPLAIN)
    Skill.CRITICAL -> listOf(Evidence.Mode.LIE)
    Skill.ANSWERING -> listOf(Evidence.Mode.INTERVIEW)
    Skill.LEADING -> listOf(Evidence.Mode.CAREER)
    else -> Evidence.Mode.entries
}

private fun stepTitle(step: Int): Int = when (step) { 0 -> R.string.skills_step_0; 1 -> R.string.skills_step_1; 2 -> R.string.skills_step_2; else -> R.string.skills_step_3 }

private fun reasonTitle(reason: SkillGap.Reason): Int = when (reason) {
    SkillGap.Reason.MISTAKES -> R.string.skills_gap_mistakes
    SkillGap.Reason.LOW_RATING -> R.string.skills_gap_low
    SkillGap.Reason.REVIEW -> R.string.skills_gap_review
    SkillGap.Reason.UNTOUCHED -> R.string.skills_gap_new
}

/** What a tap on the map can start. */
class SkillActions(
    val onOpenMode: (Evidence.Mode) -> Unit = {},
    val onPractice: (topicId: String) -> Unit = {},
    val onDiagnose: () -> Unit = {}
)

@Composable
fun SkillsScreen(lines: List<SkillLine>, onExit: () -> Unit, actions: SkillActions) {
    Column(Modifier.fillMaxSize().testTag("skills_screen")) {
        ScreenTopBar(title = stringResource(R.string.skills_title), onBack = onExit, applyStatusBarInsets = false)
        LazyColumn(Modifier.fillMaxSize().gutter().testTag("skills_list")) {
            item { SkillMapSection(lines, actions, Modifier.padding(bottom = 24.dp)) }
        }
    }
}

/** The map itself, the same on its page and in the profile. A tap on a skill opens what holds it back and starts the tasks for it. */
@Composable
fun SkillMapSection(lines: List<SkillLine>, actions: SkillActions, modifier: Modifier = Modifier) {
    var opened by rememberSaveable { mutableStateOf<Skill?>(null) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(false to R.string.skills_topics, true to R.string.skills_people).forEach { (isPersonal, title) ->
            SectionTitle(stringResource(title))
            ListGroup {
                lines.filter { it.skill.isPersonal == isPersonal }.forEachIndexed { i, line ->
                    if (i > 0) ListDivider(inset = 16.dp)
                    SkillRow(line, isOpen = opened == line.skill, actions) { opened = if (opened == line.skill) null else line.skill }
                }
            }
        }
    }
}

@Composable
private fun SkillRow(line: SkillLine, isOpen: Boolean, actions: SkillActions, onToggle: () -> Unit) {
    val isPersonal = line.skill.isPersonal
    val proofs = line.state.proofs.size
    Column(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onToggle).testTag("skill_${line.skill.name}").padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(line.skill.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    when {
                        isPersonal -> stringResource(stepTitle(line.state.step))
                        line.isMeasured -> line.level.titleRu
                        else -> stringResource(R.string.skills_few_data)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isPersonal || !line.isMeasured) MaterialTheme.colorScheme.onSurfaceVariant else successColor(),
                    modifier = Modifier.testTag("skill_level_${line.skill.name}")
                )
            }
            Segments(if (isPersonal) List(SkillState.STEPS) { if (it < line.state.step) 1f else 0f } else line.segments)
            val facts = buildList {
                if (!isPersonal) {
                    if (!line.isMeasured) add(stringResource(R.string.skills_answers, line.answered, SkillMap.MIN_ANSWERS))
                    else if (line.topics > 0) add(stringResource(R.string.skills_topics_started, line.startedTopics, line.topics))
                    else add(stringResource(R.string.skills_tasks, line.answered))
                }
                if (proofs > 0) add(pluralStringResource(R.plurals.skills_proofs, proofs, proofs))
            }
            if (facts.isNotEmpty()) Text(facts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isOpen) SkillDetails(line, actions)
    }
}

@Composable
private fun Segments(parts: List<Float>) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    parts.forEach { part ->
        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            if (part > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(part).background(successColor(), CircleShape))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillDetails(line: SkillLine, actions: SkillActions) = Column(
    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    if (line.gaps.isNotEmpty()) {
        Text(stringResource(R.string.skills_gaps), style = MaterialTheme.typography.titleSmall)
        line.gaps.forEach { gap ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { actions.onPractice(gap.topicId) }.testTag("skill_gap_${gap.topicId}"),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(gap.title, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(reasonTitle(gap.reason)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.skills_solve), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
    if (line.skill == Skill.DIAGNOSTICS) Button(onClick = actions.onDiagnose, modifier = Modifier.testTag("skill_diagnose")) { Text(stringResource(R.string.skills_diagnose)) }
    if (line.state.proofs.isNotEmpty()) {
        Text(stringResource(R.string.skills_done), style = MaterialTheme.typography.titleSmall)
        line.state.proofs.take(8).forEach { e ->
            Column(Modifier.testTag("skill_proof")) {
                Text("${stringResource(modeTitle(e.mode))}: ${e.title}", style = MaterialTheme.typography.bodyMedium)
                Text(e.fact, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (line.state.step < SkillState.STEPS) {
        Text(stringResource(R.string.skills_how), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            waysOf(line.skill).forEach { m -> OutlinedButton(onClick = { actions.onOpenMode(m) }, modifier = Modifier.testTag("skill_mode_${m.name}")) { Text(stringResource(modeTitle(m))) } }
        }
    }
}
