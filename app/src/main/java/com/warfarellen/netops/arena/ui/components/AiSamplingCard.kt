package com.warfarellen.netops.arena.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiSampling
import com.warfarellen.netops.arena.data.ai.ReasoningChoice
import com.warfarellen.netops.arena.data.ai.ReasoningSupport
import com.warfarellen.netops.arena.data.ai.SamplingParam
import com.warfarellen.netops.arena.data.ai.SamplingSupport
import kotlin.math.abs
import kotlin.math.roundToInt

@StringRes
internal fun SamplingParam.titleRes(): Int = when (this) {
    SamplingParam.TEMPERATURE -> R.string.ai_sampling_temperature
    SamplingParam.TOP_P -> R.string.ai_sampling_top_p
    SamplingParam.PRESENCE_PENALTY -> R.string.ai_sampling_presence
    SamplingParam.FREQUENCY_PENALTY -> R.string.ai_sampling_frequency
}

@StringRes
private fun hintRes(param: SamplingParam, value: Double?): Int = when (param) {
    SamplingParam.TEMPERATURE -> when {
        value == null -> R.string.ai_sampling_temperature_auto
        value <= 0.35 -> R.string.ai_sampling_temperature_low
        value <= 1.0 -> R.string.ai_sampling_temperature_middle
        else -> R.string.ai_sampling_temperature_high
    }
    SamplingParam.TOP_P -> R.string.ai_sampling_top_p_hint
    SamplingParam.PRESENCE_PENALTY -> R.string.ai_sampling_presence_hint
    SamplingParam.FREQUENCY_PENALTY -> R.string.ai_sampling_frequency_hint
}

/** Temperature and its neighbours. Only what changes something for this model with this thinking gets a slider. */
@Composable
internal fun AiSamplingCard(modelName: String, choice: ReasoningChoice, sampling: AiSampling, onChange: (AiSampling) -> Unit) {
    val support = ReasoningSupport.of(modelName)
    val offered = SamplingSupport.of(modelName, choice)
    val withoutThinking = if (support.canTurnOff) SamplingSupport.of(modelName, ReasoningChoice.Off) else offered
    val waiting = withoutThinking.keys - offered.keys
    PlainCard(Modifier.testTag("ai_sampling_card")) {
        Text(stringResource(R.string.ai_sampling_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (offered.isEmpty() && waiting.isEmpty()) {
            Note(stringResource(R.string.ai_sampling_none, modelName))
            return@PlainCard
        }
        if (offered.isNotEmpty()) Note(stringResource(R.string.ai_sampling_subtitle))
        offered.forEach { (param, range) ->
            SamplingSlider(param, SamplingSupport.steps(param, range), sampling[param]?.coerceIn(range)) { onChange(sampling.with(param, it)) }
        }
        if (waiting.isNotEmpty()) {
            val names = waiting.map { stringResource(it.titleRes()) }.joinToString(", ")
            Note(stringResource(R.string.ai_sampling_needs_no_thinking, modelName, names), MaterialTheme.colorScheme.tertiary)
        }
        if (offered.isNotEmpty() && !support.isKnown) Note(stringResource(R.string.ai_sampling_unknown, modelName))
        if (offered.keys.any { sampling[it] != null }) {
            TextButton(onClick = { onChange(AiSampling()) }, modifier = Modifier.testTag("ai_sampling_reset")) {
                Text(stringResource(R.string.ai_sampling_reset))
            }
        }
    }
}

/** The first position is "Авто". The value is saved when the finger is lifted: saving each step would make the thumb jump. */
@Composable
private fun SamplingSlider(param: SamplingParam, steps: List<Double>, saved: Double?, onSave: (Double?) -> Unit) {
    val savedAt = if (saved == null) 0 else steps.indices.minBy { abs(steps[it] - saved) } + 1
    var position by remember(param, steps, savedAt) { mutableStateOf(savedAt) }
    val value = steps.getOrNull(position - 1)
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(param.titleRes()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                value?.let { "%.2f".format(AppLanguage.current.locale, it) } ?: stringResource(R.string.ai_reasoning_auto),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("ai_sampling_value_${param.name}")
            )
        }
        Slider(
            value = position.toFloat(),
            onValueChange = { position = it.roundToInt().coerceIn(0, steps.size) },
            onValueChangeFinished = { if (position != savedAt) onSave(steps.getOrNull(position - 1)) },
            valueRange = 0f..steps.size.toFloat(),
            modifier = Modifier.testTag("ai_sampling_slider_${param.name}")
        )
        Note(stringResource(hintRes(param, value)))
    }
}
