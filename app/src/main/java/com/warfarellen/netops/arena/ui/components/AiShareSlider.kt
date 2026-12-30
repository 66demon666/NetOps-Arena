package com.warfarellen.netops.arena.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import kotlin.math.roundToInt

private const val STEP = 10
private const val LAST = 100 / STEP + 1

private fun shareAt(position: Int): Int? = if (position == 0) null else (position - 1) * STEP

/**
 * How many tasks of a practice come from the saved AI ones. The first position is "Auto" ([saved] is null), then 0..100%.
 * Saved when the finger is lifted, as the other sliders are.
 */
@Composable
fun AiShareSlider(saved: Int?, savedAiTasks: Int, onSave: (Int?) -> Unit, modifier: Modifier = Modifier) {
    val savedAt = if (saved == null) 0 else (saved.toFloat() / STEP).roundToInt() + 1
    var position by remember(savedAt) { mutableIntStateOf(savedAt) }
    val share = shareAt(position)
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.ai_share_title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                share?.let { stringResource(R.string.ai_share_percent, it) } ?: stringResource(R.string.ai_reasoning_auto),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("ai_share_value")
            )
        }
        Slider(
            value = position.toFloat(),
            onValueChange = { position = it.roundToInt().coerceIn(0, LAST) },
            onValueChangeFinished = { if (position != savedAt) onSave(shareAt(position)) },
            valueRange = 0f..LAST.toFloat(),
            modifier = Modifier.testTag("ai_share_slider")
        )
        Text(
            when {
                savedAiTasks == 0 -> stringResource(R.string.ai_share_none_saved)
                share == null -> stringResource(R.string.ai_share_auto_hint, savedAiTasks)
                share == 0 -> stringResource(R.string.ai_share_base_hint)
                else -> stringResource(R.string.ai_share_hint, savedAiTasks)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
