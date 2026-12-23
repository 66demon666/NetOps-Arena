package com.warfarellen.netops.arena.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiReasoning
import com.warfarellen.netops.arena.data.ai.ReasoningChoice
import com.warfarellen.netops.arena.data.ai.ReasoningEffort
import com.warfarellen.netops.arena.data.ai.ReasoningSupport
import kotlin.math.roundToInt

@StringRes
internal fun reasoningTitleRes(effort: ReasoningEffort?): Int = when (effort) {
    null -> R.string.ai_reasoning_auto
    ReasoningEffort.LOW -> R.string.ai_reasoning_low
    ReasoningEffort.MEDIUM -> R.string.ai_reasoning_medium
    ReasoningEffort.HIGH -> R.string.ai_reasoning_high
    ReasoningEffort.XHIGH -> R.string.ai_reasoning_xhigh
    ReasoningEffort.MAX -> R.string.ai_reasoning_max
}

/** What the model really gets: "без размышлений", "низкий" and so on. */
@Composable
internal fun reasoningChoiceText(choice: ReasoningChoice, support: ReasoningSupport): String = when (choice) {
    ReasoningChoice.ModelDefault -> stringResource(R.string.ai_reasoning_auto)
    ReasoningChoice.Off -> stringResource(if (support.offIsMinimal) R.string.ai_reasoning_minimal else R.string.ai_reasoning_no_thinking)
    is ReasoningChoice.Level -> stringResource(reasoningTitleRes(choice.effort))
}.lowercase()

@StringRes
private fun hintRes(effort: ReasoningEffort?): Int = when (effort) {
    null -> R.string.ai_reasoning_auto_hint
    ReasoningEffort.LOW -> R.string.ai_reasoning_low_hint
    ReasoningEffort.MEDIUM -> R.string.ai_reasoning_medium_hint
    ReasoningEffort.HIGH -> R.string.ai_reasoning_high_hint
    ReasoningEffort.XHIGH, ReasoningEffort.MAX -> R.string.ai_reasoning_top_hint
}

/** Thinking on/off and the effort level; offers only what the chosen model accepts. */
@Composable
fun AiReasoningSettingsCard(
    modelName: String,
    support: ReasoningSupport,
    reasoning: AiReasoning,
    onChange: (AiReasoning) -> Unit,
    modifier: Modifier = Modifier
) {
    // The saved wish may come from another model, so the card shows what is really sent for this one.
    val choice = support.fit(reasoning)
    val isOn = choice != ReasoningChoice.Off
    val current = (choice as? ReasoningChoice.Level)?.effort
    val options: List<ReasoningEffort?> = listOf(null) + support.levels

    Surface(
        modifier = modifier.fillMaxWidth().testTag("ai_reasoning_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ai_reasoning_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Note(stringResource(R.string.ai_reasoning_subtitle))
            if (!support.thinks) {
                Text(stringResource(R.string.ai_reasoning_none, modelName), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }

            SwitchRow(R.string.ai_reasoning_by_depth, reasoning.byDepth, "ai_reasoning_by_depth") { onChange(reasoning.copy(byDepth = it)) }
            if (reasoning.byDepth) {
                Note(stringResource(R.string.ai_reasoning_by_depth_hint))
                AiDepth.entries.forEach { depth ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(depth.titleRes()), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            reasoningChoiceText(support.fit(reasoning.at(depth)), support),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("ai_reasoning_at_${depth.name}")
                        )
                    }
                }
                if (!support.isKnown) Note(stringResource(R.string.ai_reasoning_unknown, modelName))
                return@Column
            }

            SwitchRow(R.string.ai_reasoning_switch, isOn, "ai_reasoning_switch", support.canTurnOff) { onChange(reasoning.copy(enabled = it)) }
            when {
                !support.canTurnOff -> Note(stringResource(R.string.ai_reasoning_always_on, modelName))
                !isOn && support.offIsMinimal -> Note(stringResource(R.string.ai_reasoning_off_minimal, modelName))
                !isOn -> Note(stringResource(R.string.ai_reasoning_off))
            }

            if (isOn) {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ai_reasoning_effort), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(reasoningTitleRes(current)),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = options.indexOf(current).toFloat(),
                        onValueChange = { v ->
                            val next = options[v.roundToInt().coerceIn(options.indices)]
                            if (next != current) onChange(AiReasoning(enabled = true, effort = next))
                        },
                        valueRange = 0f..(options.size - 1).toFloat(),
                        steps = options.size - 2,
                        modifier = Modifier.testTag("ai_reasoning_slider")
                    )
                    Note(stringResource(hintRes(current)))
                }
            }
            if (!support.isKnown) Note(stringResource(R.string.ai_reasoning_unknown, modelName))
        }
    }
}

@Composable
private fun SwitchRow(@StringRes title: Int, checked: Boolean, tag: String, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).testTag(tag),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun Note(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = color)
}
