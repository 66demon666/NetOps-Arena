package com.example.ui.components

import com.example.R

import androidx.compose.ui.res.stringResource

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.anatomy.AnatomyEmbedSpec
import com.example.engine.anatomy.AnatomyJsonCodec
import com.example.engine.anatomy.DeviceArchitectureType
import com.example.engine.anatomy.ModularDeviceAnatomyEngine
import com.example.engine.anatomy.PacketFlowOutcome
import com.example.model.ManualArticle
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

@Composable
fun ManualAnatomyEmbedSection(
    article: ManualArticle,
    isAiConfigured: Boolean,
    isGeneratingThisArticle: Boolean,
    anatomyError: String?,
    onGenerateWithAi: (DeviceArchitectureType, String) -> Unit,
    onClearCustomAnatomy: () -> Unit,
    onOpenFullAnatomyLab: (DeviceArchitectureType) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engine = remember { ModularDeviceAnatomyEngine() }
    val resolvedEmbed = remember(article.id, article.anatomyScenarioId, article.anatomyEmbedJson) {
        val fromJson = if (article.anatomyEmbedJson.isNotBlank()) {
            AnatomyJsonCodec.parseAnatomyEmbedJson(article.anatomyEmbedJson, engine).getOrNull()
        } else null
        if (fromJson != null) {
            fromJson
        } else {
            val scenId = article.anatomyScenarioId
            if (!scenId.isNullOrBlank()) {
                engine.findScenarioById(scenId)?.let { (arch, scen) ->
                    AnatomyEmbedSpec(
                        architectureType = arch.type,
                        customTitleRu = scen.titleRu,
                        scenario = scen
                    )
                }
            } else null
        }
    }

    var showAiDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (isGeneratingThisArticle) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(R.string.manual_anatomy_embed_section_ai_stroit_poshagovuyu_shemu),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (!anatomyError.isNullOrBlank()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = anatomyError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearError) { Text(stringResource(R.string.manual_anatomy_embed_section_ok)) }
                }
            }
        }

        if (resolvedEmbed != null) {
            val archSpec = remember(resolvedEmbed.architectureType) {
                engine.getArchitecture(resolvedEmbed.architectureType)
            }
            val scenario = resolvedEmbed.scenario
            var stepIdx by remember(article.id, scenario.id, scenario.steps.size) { mutableIntStateOf(0) }
            var isAutoPlaying by remember(article.id, scenario.id) { mutableStateOf(false) }
            var selectedCompId by remember(article.id, scenario.id) {
                mutableStateOf<String?>(scenario.steps.firstOrNull()?.componentId)
            }
            var showTables by remember(article.id, scenario.id) { mutableStateOf(false) }

            LaunchedEffect(isAutoPlaying, scenario.id, scenario.steps.size) {
                while (isAutoPlaying && scenario.steps.isNotEmpty()) {
                    delay(1700L)
                    stepIdx = if (stepIdx < scenario.steps.lastIndex) stepIdx + 1 else 0
                    selectedCompId = scenario.steps.getOrNull(stepIdx)?.componentId
                }
            }

            val summary = remember(archSpec, scenario, stepIdx) {
                engine.summarizeStep(archSpec, scenario, stepIdx)
            }
            val selectedComp = remember(archSpec, selectedCompId) {
                archSpec.components.firstOrNull { it.id == selectedCompId }
            }

            DeviceAnatomyCanvas(
                architecture = archSpec,
                summary = summary,
                selectedComponentId = selectedCompId,
                onSelectComponent = { comp -> selectedCompId = comp.id },
                height = 300.dp,
                headerTitle = resolvedEmbed.customTitleRu.ifBlank { scenario.titleRu },
                toolbarControls = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = {
                                isAutoPlaying = false
                                stepIdx = (stepIdx - 1).coerceAtLeast(0)
                                selectedCompId = scenario.steps.getOrNull(stepIdx)?.componentId
                            },
                            enabled = stepIdx > 0,
                            label = { Icon(Icons.Rounded.SkipPrevious, contentDescription = stringResource(R.string.manual_anatomy_embed_section_predyduschiy_shag), modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("manual_anatomy_prev_${article.id}")
                        )
                        FilterChip(
                            selected = isAutoPlaying,
                            onClick = { isAutoPlaying = !isAutoPlaying },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(
                                        imageVector = if (isAutoPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text("${stepIdx + 1}/${scenario.steps.size}")
                                }
                            },
                            modifier = Modifier.testTag("manual_anatomy_auto_${article.id}")
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                isAutoPlaying = false
                                stepIdx = (stepIdx + 1).coerceAtMost(scenario.steps.lastIndex)
                                selectedCompId = scenario.steps.getOrNull(stepIdx)?.componentId
                            },
                            enabled = stepIdx < scenario.steps.lastIndex,
                            label = { Icon(Icons.Rounded.SkipNext, contentDescription = stringResource(R.string.manual_anatomy_embed_section_sleduyuschiy_shag), modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("manual_anatomy_next_${article.id}")
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Text(
                                text = "${engine.formatLatency(summary.cumulativeLatencyNs)} • ${summary.currentStep.pathKind.titleRu}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = when (summary.currentStep.pathKind) {
                                    PacketFlowOutcome.FAST_PATH -> MaterialTheme.colorScheme.secondary
                                    PacketFlowOutcome.CPU_PUNT -> MaterialTheme.colorScheme.tertiary
                                    PacketFlowOutcome.DROP -> MaterialTheme.colorScheme.error
                                    PacketFlowOutcome.FLOOD -> MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                },
                footerDetail = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.manual_anatomy_embed_section_shag, stepIdx + 1, summary.currentStep.actionTitleRu),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = summary.currentStep.detailRu,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "L2: ${summary.currentStep.l2HeaderSummary}  |  L3: ${summary.currentStep.l3HeaderSummary}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (selectedComp != null) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "${selectedComp.fullTitle} (${selectedComp.plane.titleRu})",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = selectedComp.roleRu,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = selectedComp.telemetryMetricRu,
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }

                        if (showTables && scenario.hardwareTables.isNotEmpty()) {
                            scenario.hardwareTables.take(2).forEach { tbl ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = tbl.tableTitleRu,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = tbl.columns.joinToString(" | "),
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        tbl.rows.forEach { row ->
                                            Text(
                                                text = row.cells.joinToString(" | "),
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when {
                                                    row.isAlert -> MaterialTheme.colorScheme.error
                                                    row.isHighlighted -> MaterialTheme.colorScheme.secondary
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (scenario.hardwareTables.isNotEmpty()) {
                                FilterChip(
                                    selected = showTables,
                                    onClick = { showTables = !showTables },
                                    leadingIcon = { Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(if (showTables) stringResource(R.string.manual_anatomy_embed_section_skryt_cam_fib) else stringResource(R.string.manual_anatomy_embed_section_tablicy_cam_fib)) }
                                )
                            }
                            FilterChip(
                                selected = false,
                                onClick = { showAiDialog = true },
                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text(stringResource(R.string.manual_anatomy_embed_section_pererisovat_ai)) },
                                modifier = Modifier.testTag("manual_anatomy_regen_ai_${article.id}")
                            )
                            FilterChip(
                                selected = false,
                                onClick = { onOpenFullAnatomyLab(archSpec.type) },
                                leadingIcon = { Icon(Icons.Rounded.DeveloperBoard, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = { Text("ASIC Lab") }
                            )
                            if (article.anatomyEmbedJson.isNotBlank()) {
                                FilterChip(
                                    selected = false,
                                    onClick = onClearCustomAnatomy,
                                    leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(stringResource(R.string.manual_anatomy_embed_section_sbrosit_ai)) }
                                )
                            }
                        }
                    }
                }
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.manual_anatomy_embed_section_anatomiya_asic_cpu),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.manual_anatomy_embed_section_sgeneriruyte_interaktivnuyu_shemu_prohozhdeniya),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { showAiDialog = true },
                        enabled = !isGeneratingThisArticle,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("manual_anatomy_create_ai_${article.id}")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.manual_anatomy_embed_section_shema_ai))
                    }
                }
            }
        }
    }

    if (showAiDialog) {
        GenerateAnatomyAiDialog(
            articleTitle = article.title,
            isAiConfigured = isAiConfigured,
            onDismiss = { showAiDialog = false },
            onConfirm = { archType, note ->
                showAiDialog = false
                onGenerateWithAi(archType, note)
            }
        )
    }
}

@Composable
private fun GenerateAnatomyAiDialog(
    articleTitle: String,
    isAiConfigured: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (DeviceArchitectureType, String) -> Unit
) {
    var selectedType by remember { mutableStateOf(DeviceArchitectureType.SWITCH_L2) }
    var customFocus by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manual_anatomy_embed_section_shema_processov_v_zheleze)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.manual_anatomy_embed_section_ai_sozdast_poshagovuyu_vizualizaciyu, articleTitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!isAiConfigured) {
                    Text(
                        text = stringResource(R.string.manual_anatomy_embed_section_vnimanie_snachala_ukazhite_api),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                Text(stringResource(R.string.manual_anatomy_embed_section_vyberite_arhitekturu_ustroystva), style = MaterialTheme.typography.labelMedium)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DeviceArchitectureType.entries.forEach { t ->
                        FilterChip(
                            selected = selectedType == t,
                            onClick = { selectedType = t },
                            label = { Text(t.shortBadge) }
                        )
                    }
                }
                OutlinedTextField(
                    value = customFocus,
                    onValueChange = { customFocus = it },
                    label = { Text(stringResource(R.string.manual_anatomy_embed_section_akcent_neobyazatelno)) },
                    placeholder = { Text(stringResource(R.string.manual_anatomy_embed_section_napr_copp_punt_tcam)) },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedType, customFocus) },
                enabled = isAiConfigured
            ) {
                Text(stringResource(R.string.manual_anatomy_embed_section_sgenerirovat))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.manual_anatomy_embed_section_otmena)) }
        }
    )
}
