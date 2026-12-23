package com.warfarellen.netops.arena.ui.duel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.model.SkillState
import com.warfarellen.netops.arena.ui.components.InfoNote
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.ui.components.successColor

private fun modeTitle(mode: Evidence.Mode): Int = when (mode) {
    Evidence.Mode.EXPLAIN -> R.string.explain_title
    Evidence.Mode.LIE -> R.string.lie_title
    Evidence.Mode.INTERVIEW -> R.string.interview_title
    Evidence.Mode.CAREER -> R.string.career_title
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

/** What the player has proven and by what. A tap opens the proofs of a skill and the modes that add new ones. */
@Composable
fun SkillsScreen(evidence: List<Evidence>, onExit: () -> Unit, onOpenMode: (Evidence.Mode) -> Unit) {
    val states = remember(evidence) { SkillState.all(evidence) }
    var opened by rememberSaveable { mutableStateOf<Skill?>(null) }
    Column(Modifier.fillMaxSize().testTag("skills_screen")) {
        ScreenTopBar(title = stringResource(R.string.skills_title), onBack = onExit, applyStatusBarInsets = false)
        LazyColumn(Modifier.fillMaxSize().gutter().testTag("skills_list"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { InfoNote(stringResource(R.string.skills_intro)) }
            listOf(R.string.skills_topics to false, R.string.skills_people to true).forEach { (title, isPersonal) ->
                item(key = title) { SectionTitle(stringResource(title)) }
                items(states.filter { it.skill.isPersonal == isPersonal }, key = { it.skill }) { s ->
                    SkillCard(s, isOpen = opened == s.skill, onOpenMode) { opened = if (opened == s.skill) null else s.skill }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SkillCard(s: SkillState, isOpen: Boolean, onOpenMode: (Evidence.Mode) -> Unit, onToggle: () -> Unit) = PlainCard(onClick = onToggle, modifier = Modifier.testTag("skill_${s.skill.name}")) {
    Text(s.skill.title, style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(SkillState.STEPS) { i -> Box(Modifier.weight(1f).height(6.dp).background(if (i < s.step) successColor() else MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) }
    }
    val step = stringResource(stepTitle(s.step))
    Text(if (s.proofs.isEmpty()) step else stringResource(R.string.skills_count, step, s.proofs.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (isOpen) {
        s.proofs.take(8).forEach { e ->
            Column(Modifier.testTag("skill_proof")) {
                Text("${stringResource(modeTitle(e.mode))}: ${e.title}", style = MaterialTheme.typography.bodyMedium)
                Text(e.fact, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (s.step < SkillState.STEPS) {
            Text(stringResource(R.string.skills_how), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                waysOf(s.skill).forEach { m -> OutlinedButton(onClick = { onOpenMode(m) }, modifier = Modifier.testTag("skill_mode_${m.name}")) { Text(stringResource(modeTitle(m))) } }
            }
        }
    }
}
