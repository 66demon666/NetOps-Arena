package com.warfarellen.netops.arena.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiSampling
import com.warfarellen.netops.arena.data.ai.ReasoningSupport
import com.warfarellen.netops.arena.ui.AiModelActions
import kotlin.math.roundToInt

/** What [AiModeButton] shows and changes. It is provided once, so a new mode only has to name its activity. */
@Immutable
data class AiModeSettings(
    val config: AiConfig,
    val actions: AiModelActions,
    /** The section with the settings of all modes, models and keys. */
    val onOpenAll: () -> Unit,
    val onOpenPrompts: (AiActivity) -> Unit = {},
    val isTesting: Boolean = false,
    val testStatus: String? = null
)

/** Null outside the app shell (previews, tests of single screens): the button is not shown there. */
val LocalAiModeSettings = compositionLocalOf<AiModeSettings?> { null }

@StringRes
internal fun AiActivity.titleRes(): Int = when (this) {
    AiActivity.LESSON -> R.string.ai_activity_lesson
    AiActivity.QUIZ -> R.string.ai_activity_quiz
    AiActivity.TOPOLOGY -> R.string.ai_activity_topology
    AiActivity.INCIDENT -> R.string.ai_activity_incident
    AiActivity.ASSISTANT -> R.string.ai_activity_assistant
    AiActivity.DESIGN_REVIEW -> R.string.ai_activity_design_review
    AiActivity.CURRICULUM -> R.string.ai_activity_curriculum
    AiActivity.LIE -> R.string.lie_title
    AiActivity.EXPLAIN -> R.string.explain_title
    AiActivity.INTERVIEW -> R.string.interview_title
    AiActivity.CAREER -> R.string.career_title
    AiActivity.PROVIDER -> R.string.provider_title
    AiActivity.VOICE -> R.string.voice_title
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

/** Opens the AI settings of the mode it stands in: the model, thinking and depth of [activities] and nothing else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiModeButton(vararg activities: AiActivity, modifier: Modifier = Modifier) {
    val settings = LocalAiModeSettings.current ?: return
    var open by remember { mutableStateOf(false) }
    IconButton(onClick = { open = true }, modifier = modifier.testTag("ai_mode_button")) {
        Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.ai_mode_button))
    }
    if (!open) return
    ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            AiModeSettingsContent(activities.toList(), settings.copy(
                onOpenAll = { open = false; settings.onOpenAll() },
                onOpenPrompts = { open = false; settings.onOpenPrompts(it) }
            ))
        }
    }
}

@Composable
internal fun AiModeSettingsContent(activities: List<AiActivity>, settings: AiModeSettings) {
    var selected by remember { mutableStateOf(activities.first()) }
    Column(Modifier.testTag("ai_mode_settings"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.ai_mode_title), style = MaterialTheme.typography.titleLarge)
        if (activities.size == 1) {
            Text(stringResource(selected.titleRes()), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            FilterDropdown(
                label = stringResource(R.string.ai_mode_kind),
                options = activities.map { stringResource(it.titleRes()) },
                selectedIndex = activities.indexOf(selected),
                onSelect = { selected = activities[it] },
                tags = activities.map { "ai_mode_kind_${it.name}" },
                tag = "ai_mode_kind"
            )
        }
        AiActivityControls(selected, settings)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = settings.onOpenAll, modifier = Modifier.testTag("ai_mode_connections")) {
                Text(stringResource(R.string.ai_mode_all))
            }
            TextButton(onClick = { settings.onOpenPrompts(selected) }, modifier = Modifier.testTag("ai_mode_prompts")) {
                Text(stringResource(R.string.ai_prompts_title))
            }
        }
    }
}

/** The model, thinking, sampling parameters and depth of one activity: the same controls in the sheet of a mode and in the AI settings. */
@Composable
internal fun AiActivityControls(selected: AiActivity, settings: AiModeSettings) {
    val models = settings.config.models
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val model = models.forActivity(selected)?.takeIf { it.isConfigured }
        if (model == null) {
            Text(stringResource(R.string.ai_mode_no_model), style = MaterialTheme.typography.bodyMedium)
            Button(onClick = settings.onOpenAll, modifier = Modifier.fillMaxWidth().testTag("ai_mode_add_model")) {
                Text(stringResource(R.string.ai_mode_add_model))
            }
            return@Column
        }
        if (models.list.size > 1) ModelChoice(selected, settings)
        else Text(model.modelName, style = MaterialTheme.typography.titleMedium)
        AiReasoningSettingsCard(
            modelName = model.modelName,
            support = ReasoningSupport.of(model.modelName),
            reasoning = settings.config.effortFor(selected),
            onChange = { settings.actions.setEffort(selected, it) }
        )
        if (selected == AiActivity.CURRICULUM && ReasoningSupport.of(model.modelName).isKnown) {
            Text(
                stringResource(R.string.ai_reasoning_course_note), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        val effort = settings.config.effortFor(selected).at(settings.config.depthFor(selected))
        AiSamplingCard(model.modelName, ReasoningSupport.of(model.modelName).fit(effort), settings.config.samplings[selected]) {
            settings.actions.setSampling(selected, it)
        }
        DepthCard(selected, settings.config.depthFor(selected)) { settings.actions.setDepth(selected, it) }
        ConnectionCheck(selected, model, settings)
    }
}

@Composable
private fun ModelChoice(activity: AiActivity, settings: AiModeSettings) {
    val models = settings.config.models
    val labels = aiModelLabels(models.list)
    val chosen = models.byActivity[activity]
    val byDefault = models.default?.let { labels[it.id] }.orEmpty()
    FilterDropdown(
        label = stringResource(R.string.ai_activity_model),
        options = listOf(stringResource(R.string.ai_mode_model_default, byDefault)) + models.list.map { labels.getValue(it.id) },
        selectedIndex = models.list.indexOfFirst { it.id == chosen } + 1,
        onSelect = { i -> settings.actions.assign(activity, models.list.getOrNull(i - 1)?.id) },
        tags = listOf("ai_model_${activity.name}_default") + models.list.map { "ai_model_${activity.name}_${it.id}" },
        tag = "ai_model_for_${activity.name}"
    )
    if (models.find(chosen)?.isConfigured == false) {
        Note(stringResource(R.string.ai_activity_model_no_key), MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun DepthCard(activity: AiActivity, current: AiDepth, onDepth: (AiDepth) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ai_mode_depth), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(current.titleRes()),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("ai_depth_value")
                )
            }
            Note(stringResource(R.string.ai_mode_depth_hint))
            Slider(
                value = current.ordinal.toFloat(),
                onValueChange = { v ->
                    val next = AiDepth.entries[v.roundToInt().coerceIn(AiDepth.entries.indices)]
                    if (next != current) onDepth(next)
                },
                valueRange = 0f..(AiDepth.entries.size - 1).toFloat(),
                steps = AiDepth.entries.size - 2,
                modifier = Modifier.testTag("ai_depth_slider_${activity.name}")
            )
            Note(stringResource(current.hintRes()))
        }
    }
}

/** Checks the model with the very settings of this mode, so it also shows whether the server obeys them. */
@Composable
private fun ConnectionCheck(activity: AiActivity, model: AiModel, settings: AiModeSettings) {
    val config = settings.config
    val asUsed = model.copy(reasoning = config.effortFor(activity).at(config.depthFor(activity))) to config.samplings[activity]
    var tested by remember { mutableStateOf<Pair<AiModel, AiSampling>?>(null) }
    OutlinedButton(
        onClick = { tested = asUsed; settings.actions.test(asUsed.first, asUsed.second) },
        enabled = !settings.isTesting,
        modifier = Modifier.fillMaxWidth().testTag("ai_mode_test")
    ) {
        if (settings.isTesting) BusySpinner(size = 16.dp) else Text(stringResource(R.string.ai_mode_check))
    }
    // The status belongs to the last check, which may have been about other settings.
    if (tested == asUsed && settings.testStatus != null) {
        Text(
            settings.testStatus,
            style = MaterialTheme.typography.bodySmall,
            color = if (settings.testStatus.startsWith("OK:")) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
        )
    }
}
