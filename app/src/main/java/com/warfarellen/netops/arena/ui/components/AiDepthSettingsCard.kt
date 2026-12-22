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
private fun AiDepth.titleRes(): Int = when (this) {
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

/** One 3-position slider (fast / standard / deep) per kind of AI activity. */
@Composable
fun AiDepthSettingsCard(
    depth: AiDepthPrefs,
    onChange: (AiDepthPrefs) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth().testTag("ai_depth_card"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.ai_depth_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.ai_depth_subtitle),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AiActivity.entries.forEach { activity ->
                val current = depth[activity]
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
                            if (next != current) onChange(depth.with(activity, next))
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
                }
            }
        }
    }
}
