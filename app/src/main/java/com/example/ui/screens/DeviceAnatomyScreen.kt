package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.engine.anatomy.AnatomyJsonCodec
import com.example.engine.anatomy.DeviceAnatomyContract
import com.example.engine.anatomy.DeviceArchitectureSpec
import com.example.engine.anatomy.DeviceArchitectureType
import com.example.engine.anatomy.HardwarePlane
import com.example.engine.anatomy.HardwareTableSnapshot
import com.example.engine.anatomy.ModularDeviceAnatomyEngine
import com.example.engine.anatomy.PacketFlowOutcome
import com.example.engine.anatomy.PacketStepState
import com.example.engine.anatomy.PacketTraversalScenario
import com.example.ui.components.BlueprintCollapsibleCard
import com.example.ui.components.BlueprintTag
import com.example.ui.components.DeviceAnatomyCanvas
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceAnatomyScreen(
    initialDeviceType: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2,
    anatomyEngine: DeviceAnatomyContract = remember { ModularDeviceAnatomyEngine() },
    architectures: List<DeviceArchitectureSpec> = remember(anatomyEngine) { anatomyEngine.getAllArchitectures() },
    hiddenBuiltInScenarioIds: Set<String> = emptySet(),
    onSaveScenario: (DeviceArchitectureType, PacketTraversalScenario) -> Unit = { _, _ -> },
    onDeleteOrHideScenario: (DeviceArchitectureType, String) -> Unit = { _, _ -> },
    onRestoreBuiltInScenario: (String) -> Unit = {},
    onRestoreAllScenarios: () -> Unit = {},
    onAwardCheckXp: (scenarioTitle: String, xpEarned: Int, isCorrect: Boolean) -> Unit,
    onExit: () -> Unit,
    onGenerateWithAi: (DeviceArchitectureType, String, PacketTraversalScenario?) -> Unit = { _, _, _ -> },
    onShowHistory: (PacketTraversalScenario) -> Unit = {}
) {
    BackHandler { onExit() }
    var aiMode by remember { mutableStateOf<Int?>(null) } // 0 = new, 1 = improve current

    var selectedType by remember(initialDeviceType) { mutableStateOf(initialDeviceType) }
    val architecture = remember(selectedType, architectures, anatomyEngine) {
        architectures.firstOrNull { it.type == selectedType } ?: anatomyEngine.getArchitecture(selectedType)
    }

    var selectedScenarioIdx by remember(selectedType) { mutableIntStateOf(0) }
    val safeScenarioIdx = if (architecture.scenarios.isEmpty()) 0
    else selectedScenarioIdx.coerceIn(0, architecture.scenarios.lastIndex)
    val scenario = architecture.scenarios.getOrNull(safeScenarioIdx)

    var showScenarioEditor by remember { mutableStateOf(false) }
    var editingExistingScenario by remember { mutableStateOf<PacketTraversalScenario?>(null) }

    var stepIndex by remember(scenario?.id) { mutableIntStateOf(0) }
    var isAutoPlaying by remember(scenario?.id) { mutableStateOf(false) }
    var pinnedComponentId by remember(selectedType) { mutableStateOf<String?>(null) }

    // Interactive schematic target-tap check (NO multiple choice!)
    var isTargetQuizArmed by remember(scenario?.id) { mutableStateOf(false) }
    var candidateComponentId by remember(scenario?.id) { mutableStateOf<String?>(null) }
    var isCheckRevealed by remember(scenario?.id) { mutableStateOf(false) }
    var rewardedScenarioIds by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(isAutoPlaying, scenario?.id, stepIndex) {
        val sc = scenario ?: return@LaunchedEffect
        if (!isAutoPlaying) return@LaunchedEffect
        delay(1300L)
        if (stepIndex < sc.steps.lastIndex) {
            stepIndex++
        } else {
            isAutoPlaying = false
        }
    }

    val summary = remember(architecture, scenario, stepIndex) {
        scenario?.let { anatomyEngine.summarizeStep(architecture, it, stepIndex) }
    }
    val inspectedComp = remember(architecture, pinnedComponentId, candidateComponentId, summary?.currentStep?.componentId) {
        val targetId = candidateComponentId ?: pinnedComponentId ?: summary?.currentStep?.componentId
        architecture.components.firstOrNull { it.id == targetId } ?: architecture.components.first()
    }

    val outcomeColor = when (summary?.currentStep?.pathKind ?: PacketFlowOutcome.FAST_PATH) {
        PacketFlowOutcome.FAST_PATH -> EmeraldSecondary
        PacketFlowOutcome.CPU_PUNT -> AmberTertiary
        PacketFlowOutcome.FLOOD -> Color(0xFF818CF8)
        PacketFlowOutcome.DROP -> CrimsonError
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Header
            item(key = "anatomy_header", contentType = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(
                            onClick = onExit,
                            modifier = Modifier.testTag("anatomy_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                        }
                        Column {
                            Text(
                                text = "Анатомия L2/L3",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = architecture.chipsetNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (summary != null) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = outcomeColor.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, outcomeColor.copy(alpha = 0.6f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Speed, contentDescription = null, tint = outcomeColor, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = anatomyEngine.formatLatency(summary.cumulativeLatencyNs),
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = outcomeColor
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                editingExistingScenario = null
                                showScenarioEditor = true
                            },
                            modifier = Modifier.testTag("anatomy_add_scenario_btn")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "Добавить сценарий")
                        }
                        var aiMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { aiMenu = true }, modifier = Modifier.testTag("anatomy_ai_menu")) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = "ИИ и история")
                            }
                            DropdownMenu(expanded = aiMenu, onDismissRequest = { aiMenu = false }) {
                                DropdownMenuItem(text = { Text("Новый сценарий с ИИ") }, onClick = { aiMenu = false; aiMode = 0 })
                                if (scenario != null) {
                                    DropdownMenuItem(text = { Text("Улучшить текущий с ИИ") }, onClick = { aiMenu = false; aiMode = 1 })
                                    DropdownMenuItem(text = { Text("История и откат") }, onClick = { aiMenu = false; onShowHistory(scenario) })
                                }
                            }
                        }
                    }
                }
            }

            // Device Segmented Selector
            item(key = "anatomy_device_selector", contentType = "selector") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    DeviceArchitectureType.entries.forEachIndexed { idx, deviceType ->
                        SegmentedButton(
                            selected = selectedType == deviceType,
                            onClick = {
                                selectedType = deviceType
                                selectedScenarioIdx = 0
                                pinnedComponentId = null
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, DeviceArchitectureType.entries.size),
                            label = {
                                Text(
                                    text = deviceType.shortBadge,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.testTag("anatomy_device_${deviceType.name}")
                        )
                    }
                }
            }

            // Restore hidden built-in scenarios banner
            if (hiddenBuiltInScenarioIds.isNotEmpty()) {
                item(key = "anatomy_restore_banner", contentType = "banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Скрыто эталонных сценариев: ${hiddenBuiltInScenarioIds.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRestoreAllScenarios,
                                modifier = Modifier.testTag("anatomy_restore_scenarios_btn")
                            ) {
                                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Вернуть все")
                            }
                        }
                    }
                }
            }

            // Scenario Picker Row
            if (architecture.scenarios.isNotEmpty()) {
                item(key = "anatomy_scenario_picker", contentType = "picker") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            architecture.scenarios.forEachIndexed { idx, scen ->
                                FilterChip(
                                    selected = idx == safeScenarioIdx,
                                    onClick = {
                                        selectedScenarioIdx = idx
                                        stepIndex = 0
                                        isAutoPlaying = false
                                        pinnedComponentId = null
                                    },
                                    label = { Text(scen.titleRu, maxLines = 1) },
                                    modifier = Modifier.testTag("anatomy_scenario_${scen.id}")
                                )
                            }
                        }

                        if (scenario != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    BlueprintTag(
                                        text = scenario.sourceLabel,
                                        accent = if (scenario.isCustom || scenario.isOverridden) AmberTertiary else CyanPrimary
                                    )
                                    Text(
                                        text = scenario.subtitleRu,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    IconButton(
                                        onClick = {
                                            editingExistingScenario = scenario
                                            showScenarioEditor = true
                                        },
                                        modifier = Modifier.testTag("anatomy_edit_scenario_btn")
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Редактировать сценарий", modifier = Modifier.size(19.dp))
                                    }
                                    if (scenario.isOverridden) {
                                        IconButton(
                                            onClick = { onRestoreBuiltInScenario(scenario.id) },
                                            modifier = Modifier.testTag("anatomy_reset_override_btn")
                                        ) {
                                            Icon(Icons.Rounded.Restore, contentDescription = "Сбросить правки", modifier = Modifier.size(19.dp))
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            onDeleteOrHideScenario(selectedType, scenario.id)
                                            selectedScenarioIdx = 0
                                        },
                                        modifier = Modifier.testTag("anatomy_delete_scenario_btn")
                                    ) {
                                        Icon(
                                            imageVector = if (scenario.isCustom) Icons.Rounded.DeleteOutline else Icons.Rounded.VisibilityOff,
                                            contentDescription = if (scenario.isCustom) "Удалить сценарий" else "Скрыть сценарий",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (scenario == null || summary == null) {
                item(key = "anatomy_empty_scenarios", contentType = "empty") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Сценарии для ${architecture.titleRu} скрыты или отсутствуют",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        editingExistingScenario = null
                                        showScenarioEditor = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Создать")
                                }
                                if (hiddenBuiltInScenarioIds.isNotEmpty()) {
                                    OutlinedButton(onClick = onRestoreAllScenarios) {
                                        Text("Вернуть эталонные")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Large Detailed Internal Architecture Canvas
                item(key = "anatomy_canvas", contentType = "canvas") {
                    DeviceAnatomyCanvas(
                        architecture = architecture,
                        summary = summary,
                        selectedComponentId = candidateComponentId ?: inspectedComp.id,
                        targetAnswerHighlightId = if (isCheckRevealed) scenario.checkTargetComponentId else null,
                        isQuizTargetMode = isTargetQuizArmed && !isCheckRevealed,
                        onSelectComponent = { comp ->
                            if (isTargetQuizArmed && !isCheckRevealed) {
                                candidateComponentId = comp.id
                            }
                            pinnedComponentId = comp.id
                        }
                    )
                }

                // Step Transport Bar
                item(key = "anatomy_transport", contentType = "transport") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                FilledTonalIconButton(
                                    onClick = {
                                        isAutoPlaying = false
                                        if (stepIndex > 0) stepIndex--
                                    },
                                    enabled = stepIndex > 0,
                                    modifier = Modifier.testTag("anatomy_prev_step")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Предыдущий шаг")
                                }

                                Button(
                                    onClick = {
                                        if (stepIndex >= scenario.steps.lastIndex && !isAutoPlaying) {
                                            stepIndex = 0
                                        }
                                        isAutoPlaying = !isAutoPlaying
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isAutoPlaying) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                        contentColor = if (isAutoPlaying) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("anatomy_play_toggle")
                                ) {
                                    Icon(
                                        imageVector = when {
                                            isAutoPlaying -> Icons.Rounded.Pause
                                            stepIndex >= scenario.steps.lastIndex -> Icons.Rounded.Replay
                                            else -> Icons.Rounded.PlayArrow
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = when {
                                            isAutoPlaying -> "Пауза"
                                            stepIndex >= scenario.steps.lastIndex -> "Повтор"
                                            else -> "Пуск"
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                FilledTonalIconButton(
                                    onClick = {
                                        isAutoPlaying = false
                                        if (stepIndex < scenario.steps.lastIndex) stepIndex++
                                    },
                                    enabled = stepIndex < scenario.steps.lastIndex,
                                    modifier = Modifier.testTag("anatomy_next_step")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Следующий шаг")
                                }
                            }

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Шаг ${stepIndex + 1}/${scenario.steps.size}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (summary.usesControlPlaneCpu) "Задействован CPU" else "Чистый ASIC",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (summary.usesControlPlaneCpu) AmberTertiary else EmeraldSecondary
                                )
                            }
                        }
                    }
                }

                // Current Step Packet & Header State
                item(key = "anatomy_step_card", contentType = "step_card") {
                    val cur = summary.currentStep
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = cur.actionTitleRu,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = outcomeColor.copy(alpha = 0.16f)
                                ) {
                                    Text(
                                        text = cur.pathKind.titleRu,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = outcomeColor,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }

                            Text(
                                text = cur.detailRu,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HeaderSnapshotBox(
                                    tag = "L2 КАДР",
                                    value = cur.l2HeaderSummary,
                                    accent = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                HeaderSnapshotBox(
                                    tag = "L3 / СОСТОЯНИЕ",
                                    value = cur.l3HeaderSummary,
                                    accent = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // Hardware Lookup Tables Panel (Collapsible)
                items(
                    count = scenario.hardwareTables.size,
                    key = { idx -> "${scenario.id}_tbl_$idx" },
                    contentType = { "hw_table" }
                ) { idx ->
                    val tbl = scenario.hardwareTables[idx]
                    BlueprintCollapsibleCard(
                        title = tbl.tableTitleRu,
                        subtitle = tbl.columns.joinToString(" • "),
                        badgeText = "${tbl.rows.size} зап.",
                        icon = Icons.Rounded.TableChart,
                        initiallyExpanded = false,
                        testTag = "anatomy_table_collapsible_$idx"
                    ) {
                        HardwareLookupTableContent(table = tbl)
                    }
                }

                // Inspected Hardware Component Card (Collapsible)
                item(key = "anatomy_inspector", contentType = "inspector") {
                    val planeColor = when (inspectedComp.plane) {
                        HardwarePlane.CONTROL_PLANE -> MaterialTheme.colorScheme.tertiary
                        HardwarePlane.DATA_PLANE -> MaterialTheme.colorScheme.primary
                        HardwarePlane.IO_FABRIC -> MaterialTheme.colorScheme.secondary
                    }
                    BlueprintCollapsibleCard(
                        title = inspectedComp.fullTitle,
                        subtitle = "${inspectedComp.plane.titleRu} • ${inspectedComp.memoryChipLabel}",
                        badgeText = inspectedComp.latencyNsLabel,
                        icon = Icons.Rounded.Memory,
                        accent = planeColor,
                        initiallyExpanded = true,
                        testTag = "anatomy_component_inspector"
                    ) {
                        Text(
                            text = inspectedComp.roleRu,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ) {
                            Text(
                                text = "Телеметрия: ${inspectedComp.telemetryMetricRu}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                // Interactive Schematic Tap Check (+35 XP only when solved, Collapsible)
                item(key = "anatomy_tap_check", contentType = "quiz_check") {
                    val selectedCandidate = candidateComponentId?.let { id ->
                        architecture.components.firstOrNull { it.id == id }
                    }
                    val isCorrectTarget = candidateComponentId == scenario.checkTargetComponentId

                    BlueprintCollapsibleCard(
                        title = "Проверка на схеме платы",
                        subtitle = scenario.checkQuestionRu,
                        badgeText = if (scenario.id in rewardedScenarioIds) "Решено" else "+35 XP",
                        icon = Icons.Rounded.TouchApp,
                        accent = if (scenario.id in rewardedScenarioIds) EmeraldSecondary else CyanPrimary,
                        initiallyExpanded = false,
                        testTag = "anatomy_tap_check_collapsible"
                    ) {
                        Text(
                            text = scenario.checkQuestionRu,
                            style = MaterialTheme.typography.bodyMedium
                        )

                        if (!isCheckRevealed) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = { isTargetQuizArmed = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("anatomy_arm_target_btn")
                                ) {
                                    Text(
                                        text = when {
                                            selectedCandidate != null -> "Выбран: ${selectedCandidate.shortTitle}"
                                            isTargetQuizArmed -> "Нажмите на блок выше..."
                                            else -> "Выбрать блок на схеме"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Button(
                                    onClick = {
                                        if (candidateComponentId != null) {
                                            isCheckRevealed = true
                                            isTargetQuizArmed = false
                                            val ok = candidateComponentId == scenario.checkTargetComponentId
                                            val xp = if (ok && scenario.id !in rewardedScenarioIds) 35 else 0
                                            if (ok) {
                                                rewardedScenarioIds = rewardedScenarioIds + scenario.id
                                            }
                                            onAwardCheckXp(scenario.titleRu, xp, ok)
                                        }
                                    },
                                    enabled = candidateComponentId != null,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.testTag("anatomy_verify_target_btn")
                                ) {
                                    Text("Проверить", fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        AnimatedVisibility(visible = isCheckRevealed) {
                            val targetTitle = architecture.components
                                .firstOrNull { it.id == scenario.checkTargetComponentId }
                                ?.fullTitle ?: scenario.checkTargetComponentId
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = (if (isCorrectTarget) EmeraldSecondary else CrimsonError).copy(alpha = 0.12f),
                                border = BorderStroke(
                                    1.dp,
                                    (if (isCorrectTarget) EmeraldSecondary else CrimsonError).copy(alpha = 0.5f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = null,
                                            tint = if (isCorrectTarget) EmeraldSecondary else CrimsonError,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = if (isCorrectTarget) "Верно! +35 XP начислено" else "Ошибка (0 XP). Целевой блок: $targetTitle",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCorrectTarget) EmeraldSecondary else CrimsonError
                                        )
                                    }
                                    Text(
                                        text = scenario.checkExplanationRu,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "anatomy_spacer", contentType = "spacer") { Spacer(Modifier.height(14.dp)) }
        }
    }

    aiMode?.let { mode ->
        com.example.ui.components.AiInstructionDialog(
            title = if (mode == 0) "Новый сценарий с ИИ" else "Улучшить «${scenario?.titleRu}» с ИИ",
            placeholder = "Напр.: пакет с TTL=1 уходит на CPU через CoPP",
            onDismiss = { aiMode = null },
            onSubmit = { text ->
                onGenerateWithAi(selectedType, text, if (mode == 1) scenario else null)
                aiMode = null
            }
        )
    }

    if (showScenarioEditor) {
        AnatomyScenarioEditorDialog(
            architecture = architecture,
            existingScenario = editingExistingScenario,
            anatomyEngine = anatomyEngine,
            onSave = { archType, saved ->
                onSaveScenario(archType, saved)
                showScenarioEditor = false
                if (archType == selectedType && editingExistingScenario == null) {
                    selectedScenarioIdx = architecture.scenarios.size
                }
            },
            onRestoreBuiltIn = { id ->
                onRestoreBuiltInScenario(id)
                showScenarioEditor = false
            },
            onDismiss = { showScenarioEditor = false }
        )
    }
}

@Composable
private fun HardwareLookupTableContent(
    table: HardwareTableSnapshot
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            table.columns.forEach { col ->
                Text(
                    text = col,
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(120.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        table.rows.forEachIndexed { rIdx, row ->
            val rowBg = when {
                row.isAlert -> CrimsonError.copy(alpha = 0.12f)
                row.isHighlighted -> EmeraldSecondary.copy(alpha = 0.12f)
                else -> Color.Transparent
            }
            Row(
                modifier = Modifier
                    .background(rowBg, RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                row.cells.forEach { cell ->
                    Text(
                        text = cell,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            row.isAlert -> MaterialTheme.colorScheme.error
                            row.isHighlighted -> MaterialTheme.colorScheme.secondary
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.width(120.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (rIdx < table.rows.lastIndex) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun HeaderSnapshotBox(
    tag: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(
                text = tag,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun AnatomyScenarioEditorDialog(
    architecture: DeviceArchitectureSpec,
    existingScenario: PacketTraversalScenario?,
    anatomyEngine: DeviceAnatomyContract,
    onSave: (DeviceArchitectureType, PacketTraversalScenario) -> Unit,
    onRestoreBuiltIn: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultTemplate = remember(architecture.type, existingScenario) {
        existingScenario ?: run {
            val firstComp = architecture.components.firstOrNull { it.plane == HardwarePlane.DATA_PLANE }
                ?: architecture.components.first()
            val lastComp = architecture.components.lastOrNull { it.plane != HardwarePlane.CONTROL_PLANE }
                ?: architecture.components.last()
            PacketTraversalScenario(
                id = "custom_scen_${java.util.UUID.randomUUID().toString().take(8)}",
                titleRu = "Новый сценарий ${architecture.type.shortBadge}",
                subtitleRu = "Пользовательская трасса обработки пакета в ASIC/CPU",
                outcome = PacketFlowOutcome.FAST_PATH,
                steps = listOf(
                    PacketStepState(
                        stepIndex = 0,
                        componentId = firstComp.id,
                        actionTitleRu = "1. Входной разбор кадра (${firstComp.shortTitle})",
                        detailRu = "Пакет поступил на порт и прошёл первичный парсинг заголовков L2/L3.",
                        packetBadge = "INGRESS",
                        l2HeaderSummary = "Src=00:11:22 -> Dst=AA:BB:CC",
                        l3HeaderSummary = "10.0.1.10 -> 10.0.2.20",
                        pathKind = PacketFlowOutcome.FAST_PATH,
                        stepLatencyNs = 120
                    ),
                    PacketStepState(
                        stepIndex = 1,
                        componentId = lastComp.id,
                        actionTitleRu = "2. Выходная передача (${lastComp.shortTitle})",
                        detailRu = "Кадр направлен в выходной порт без передачи на Control Plane CPU.",
                        packetBadge = "EGRESS",
                        l2HeaderSummary = "Rewrite Dst MAC • VLAN tag",
                        l3HeaderSummary = "TTL-1 • Checksum OK",
                        pathKind = PacketFlowOutcome.FAST_PATH,
                        stepLatencyNs = 140
                    )
                ),
                hardwareTables = emptyList(),
                checkQuestionRu = "Какой блок схемы завершает аппаратную обработку в этом сценарии?",
                checkTargetComponentId = lastComp.id,
                checkExplanationRu = "Узел ${lastComp.fullTitle} выполняет финальную передачу в Data Plane.",
                isCustom = true,
                sourceLabel = "Custom"
            )
        }
    }

    var titleRu by remember(defaultTemplate.id) { mutableStateOf(defaultTemplate.titleRu) }
    var subtitleRu by remember(defaultTemplate.id) { mutableStateOf(defaultTemplate.subtitleRu) }
    var jsonText by remember(defaultTemplate.id) {
        mutableStateOf(AnatomyJsonCodec.scenarioToJson(architecture.type, defaultTemplate))
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existingScenario == null) "Новый сценарий ${architecture.type.shortBadge}"
                else "Редактирование: ${existingScenario.titleRu}",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = titleRu,
                    onValueChange = { titleRu = it },
                    label = { Text("Название сценария") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("anatomy_editor_title_input")
                )
                OutlinedTextField(
                    value = subtitleRu,
                    onValueChange = { subtitleRu = it },
                    label = { Text("Краткое описание") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                BlueprintCollapsibleSectionTitle("JSON шагов и аппаратных таблиц", architecture.components.joinToString(", ") { it.id })
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {
                        jsonText = it
                        errorMsg = null
                    },
                    label = { Text("JSON сценария") },
                    minLines = 7,
                    maxLines = 12,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("anatomy_editor_json_input")
                )
                if (existingScenario?.isOverridden == true) {
                    OutlinedButton(
                        onClick = { onRestoreBuiltIn(existingScenario.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Сбросить изменения к эталону")
                    }
                }
                errorMsg?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val isBuiltInOverride = existingScenario != null && !existingScenario.isCustom
                    val parsed = AnatomyJsonCodec.parseScenarioJson(
                        raw = jsonText,
                        fallbackType = architecture.type,
                        engine = anatomyEngine,
                        isCustom = existingScenario?.isCustom ?: true,
                        isOverridden = isBuiltInOverride,
                        sourceLabel = if (isBuiltInOverride) "Edited" else "Custom"
                    )
                    parsed.onSuccess { (parsedArch, parsedScen) ->
                        val finalScenario = parsedScen.copy(
                            id = existingScenario?.id ?: parsedScen.id,
                            titleRu = titleRu.trim().ifBlank { parsedScen.titleRu },
                            subtitleRu = subtitleRu.trim().ifBlank { parsedScen.subtitleRu }
                        )
                        onSave(parsedArch, finalScenario)
                    }.onFailure { err ->
                        errorMsg = err.message ?: "Не удалось разобрать JSON сценария"
                    }
                },
                modifier = Modifier.testTag("anatomy_editor_save_btn")
            ) {
                Text("Сохранить")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        }
    )
}

@Composable
private fun BlueprintCollapsibleSectionTitle(label: String, componentIdsHint: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = "Доступные componentId: $componentIdsHint",
            fontFamily = JetBrainsMonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

