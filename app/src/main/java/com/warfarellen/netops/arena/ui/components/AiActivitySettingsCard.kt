package com.warfarellen.netops.arena.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiDepthPrefs
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.ReasoningSupport

@StringRes
private fun AiActivity.titleRes(): Int = when (this) {
    AiActivity.LESSON -> R.string.ai_activity_lesson
    AiActivity.QUIZ -> R.string.ai_activity_quiz
    AiActivity.TOPOLOGY -> R.string.ai_activity_topology
    AiActivity.INCIDENT -> R.string.ai_activity_incident
    AiActivity.ASSISTANT -> R.string.ai_activity_assistant
    AiActivity.DESIGN_REVIEW -> R.string.ai_activity_design_review
    AiActivity.CURRICULUM -> R.string.ai_activity_curriculum
}

@StringRes
internal fun AiDepth.titleRes(): Int = when (this) {
    AiDepth.FAST -> R.string.ai_depth_fast
    AiDepth.STANDARD -> R.string.ai_depth_standard
    AiDepth.DEEP -> R.string.ai_depth_deep
}

@StringRes
private fun AiDepth.hintRes(): Int = when (this) {
    AiDepth.FAST -> R.string.ai_depth_fast_hint
    AiDepth.STANDARD -> R.string.ai_depth_standard_hint
    AiDepth.DEEP -> R.string.ai_depth_deep_hint
}

/**
 * Per kind of AI activity: one 3-position slider (fast / standard / deep) and, once there is a choice,
 * the model that does this work.
 */
@Composable
fun AiActivitySettingsCard(
    depth: AiDepthPrefs,
    models: AiModels,
    onDepth: (AiActivity, AiDepth) -> Unit,
    onModel: (AiActivity, modelId: String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val labels = aiModelLabels(models.list)
    Surface(
        modifier = modifier.fillMaxWidth().testTag("ai_activity_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ai_activity_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(if (models.list.size > 1) R.string.ai_activity_subtitle_models else R.string.ai_activity_subtitle),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AiActivity.entries.forEach { activity ->
                val current = depth[activity]
                // Only a model whose thinking follows the depth is worth a word here: the slider changes it.
                val linked = models.forActivity(activity)?.takeIf { it.reasoning.byDepth }
                val support = linked?.let { ReasoningSupport.of(it.modelName) }?.takeIf { it.thinks }
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(activity.titleRes()), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(current.titleRes()),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = current.ordinal.toFloat(),
                        onValueChange = { v ->
                            val next = AiDepth.entries[v.toInt().coerceIn(0, AiDepth.entries.size - 1)]
                            if (next != current) onDepth(activity, next)
                        },
                        valueRange = 0f..(AiDepth.entries.size - 1).toFloat(),
                        steps = AiDepth.entries.size - 2,
                        modifier = Modifier.testTag("ai_depth_slider_${activity.name}")
                    )
                    Text(
                        stringResource(current.hintRes()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (linked != null && support != null) {
                        Text(
                            stringResource(R.string.ai_activity_thinking, reasoningChoiceText(support.fit(linked.reasoning.at(current)), support)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("ai_thinking_${activity.name}")
                        )
                    }
                    if (models.list.size > 1) {
                        val chosen = models.byActivity[activity]
                        FilterDropdown(
                            label = stringResource(R.string.ai_activity_model),
                            options = listOf(stringResource(R.string.ai_activity_model_default)) +
                                models.list.map { labels.getValue(it.id) },
                            selectedIndex = models.list.indexOfFirst { it.id == chosen } + 1,
                            onSelect = { i -> onModel(activity, models.list.getOrNull(i - 1)?.id) },
                            tags = listOf("ai_model_${activity.name}_default") + models.list.map { "ai_model_${activity.name}_${it.id}" },
                            tag = "ai_model_for_${activity.name}"
                        )
                        if (models.find(chosen)?.isConfigured == false) {
                            Text(
                                stringResource(R.string.ai_activity_model_no_key),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}
