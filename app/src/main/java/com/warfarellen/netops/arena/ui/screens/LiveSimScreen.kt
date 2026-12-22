package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.ChipFlow
import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyEngine
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.ui.LiveSimSessionState
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.components.AiCacheSettingsCard
import com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleCard
import com.warfarellen.netops.arena.ui.components.BlueprintScreenHeader
import com.warfarellen.netops.arena.ui.components.CliTerminalBox
import com.warfarellen.netops.arena.ui.components.InteractiveTopologyCanvas
import com.warfarellen.netops.arena.ui.components.TopologyNodeConfigInspector
import com.warfarellen.netops.arena.ui.components.TopologyPathDiagram
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LiveSimLobbyScreen(
    uiState: NetOpsUiState,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onSaveAiConfig: (AiConfig) -> Unit,
    onTestAiConnection: (AiConfig) -> Unit,
    onStartSimulation: (QuizDifficulty, String) -> Unit,
    onStartAiQuiz: (QuizDifficulty, String) -> Unit,
    onStartAiTopologyChallenge: (requirementsPrompt: String, difficulty: QuizDifficulty, buildFromScratch: Boolean) -> Unit = { _, _, _ -> },
    onSaveAiCachePrefs: (AiCachePrefs) -> Unit = {},
    onClearAiCache: () -> Unit = {},
    modifier: Modifier = Modifier,
    modelList: com.warfarellen.netops.arena.ui.coach.ModelListUi = com.warfarellen.netops.arena.ui.coach.ModelListUi(),
    onLoadModels: (AiConfig) -> Unit = {},
    connectionOnly: Boolean = false
) {
    val savedConfig = uiState.aiConfig
    var provider by remember(savedConfig.provider) { mutableStateOf(savedConfig.provider) }
    var apiKey by remember(savedConfig.apiKey) { mutableStateOf(savedConfig.apiKey) }
    var modelName by remember(savedConfig.modelName) { mutableStateOf(savedConfig.modelName) }
    var baseUrl by remember(savedConfig.baseUrl) { mutableStateOf(savedConfig.baseUrl) }
    var showKey by remember { mutableStateOf(false) }
    var showConfigPanel by remember(savedConfig.isConfigured) { mutableStateOf(connectionOnly || !savedConfig.isConfigured) }

    val draftConfig = savedConfig.copy(
        provider = provider,
        apiKey = apiKey,
        modelName = modelName,
        baseUrl = baseUrl
    )

    val focusPresets = remember {
        listOf(
            AppText.get(R.string.live_sim_adaptivno_po_slabym_mestam),
            "BGP / OSPF Core Routing",
            "L2 Campus: VLAN / STP / LACP",
            "VXLAN / BGP EVPN / K8s eBPF",
            "WireGuard / IPsec / RPKI",
            "HTTP/3 QUIC / DNSSEC / Linux"
        )
    }
    var selectedFocus by remember { mutableStateOf(focusPresets.first()) }
    var customScenario by remember { mutableStateOf("") }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!connectionOnly) item(key = "sim_header", contentType = "header") {
            BlueprintScreenHeader(
                eyebrow = stringResource(R.string.live_sim_neyroset_kvizy_topologii),
                title = stringResource(R.string.live_sim_set_ai),
                subtitle = stringResource(R.string.live_sim_podklyuchite_oblachnyy_api_gemini)
            )
        }

        // Cloud API Setup Card
        item(key = "sim_api_card", contentType = "card") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                tint = if (savedConfig.isConfigured) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (savedConfig.isConfigured) stringResource(R.string.live_sim_podklyuchenie_k_api_nastroeno)
                                    else stringResource(R.string.live_sim_ukazhite_api_klyuch_neyroseti),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (savedConfig.isConfigured) "${savedConfig.provider.titleRu} • ${savedConfig.displayModelLabel}"
                                    else stringResource(R.string.live_sim_klyuch_sohranyaetsya_lokalno_v),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(
                            onClick = { showConfigPanel = !showConfigPanel },
                            modifier = Modifier.testTag("toggle_ai_config_button")
                        ) {
                            Icon(
                                imageVector = if (showConfigPanel) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = stringResource(R.string.live_sim_nastroyki_neyroseti)
                            )
                        }
                    }

                    AnimatedVisibility(visible = showConfigPanel) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ChipFlow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AiProvider.entries.forEach { p ->
                                    FilterChip(
                                        selected = provider == p,
                                        onClick = {
                                            provider = p
                                            if (modelName.isBlank() || AiProvider.entries.any { it.defaultModel == modelName }) {
                                                modelName = p.defaultModel
                                            }
                                            baseUrl = p.defaultBaseUrl
                                        },
                                        label = { Text(p.titleRu) },
                                        modifier = Modifier.testTag("ai_provider_${p.name}")
                                    )
                                }
                            }

                            OutlinedTextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                label = { Text(stringResource(R.string.live_sim_api_klyuch)) },
                                placeholder = {
                                    Text(
                                        when (provider) {
                                            AiProvider.GEMINI -> "AIzaSy..."
                                            AiProvider.OPENAI_COMPATIBLE -> "sk-..."
                                        }
                                    )
                                },
                                singleLine = true,
                                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showKey = !showKey }) {
                                        Icon(
                                            imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = stringResource(R.string.live_sim_pokazat_klyuch)
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_api_key_input")
                            )

                            var modelMenu by remember { mutableStateOf(false) }
                            Box {
                                OutlinedTextField(
                                    value = modelName,
                                    onValueChange = { modelName = it; if (modelList.models.isNotEmpty()) modelMenu = true },
                                    label = { Text(stringResource(R.string.live_sim_model)) },
                                    singleLine = true,
                                    trailingIcon = {
                                        if (modelList.isLoading) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                        } else {
                                            IconButton(
                                                onClick = {
                                                    if (modelList.models.isNotEmpty() && modelList.forKey == apiKey.trim()) modelMenu = true
                                                    else onLoadModels(draftConfig)
                                                },
                                                enabled = apiKey.isNotBlank(),
                                                modifier = Modifier.testTag("ai_load_models")
                                            ) {
                                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = stringResource(R.string.live_sim_zagruzit_spisok_modeley))
                                            }
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ai_model_input")
                                )
                                DropdownMenu(
                                    expanded = modelMenu && modelList.models.isNotEmpty(),
                                    onDismissRequest = { modelMenu = false },
                                    modifier = Modifier.heightIn(max = 360.dp)
                                ) {
                                    val filtered = modelList.models.filter {
                                        modelName.isBlank() || it.contains(modelName.trim(), ignoreCase = true) ||
                                            modelList.models.contains(modelName.trim())
                                    }
                                    filtered.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m, maxLines = 1) },
                                            onClick = { modelName = m; modelMenu = false }
                                        )
                                    }
                                }
                            }
                            LaunchedEffect(modelList.models, modelList.forKey) {
                                if (modelList.models.isNotEmpty() && modelList.forKey == apiKey.trim()) modelMenu = true
                            }
                            when {
                                modelList.error != null -> Text(
                                    modelList.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                                modelList.models.isNotEmpty() -> Text(
                                    stringResource(R.string.live_sim_dostupno_modeley_nazhmite_chtoby, modelList.models.size),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> Text(
                                    stringResource(R.string.live_sim_vvedite_klyuch_i_nazhmite),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            OutlinedTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it },
                                label = { Text("Base URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onTestAiConnection(draftConfig) },
                                    enabled = !uiState.isTestingAi && draftConfig.isConfigured,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("test_ai_connection_button")
                                ) {
                                    if (uiState.isTestingAi) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Text(stringResource(R.string.device_anatomy_proverit))
                                    }
                                }
                                Button(
                                    onClick = {
                                        onSaveAiConfig(draftConfig)
                                        showConfigPanel = false
                                    },
                                    enabled = draftConfig.isConfigured,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("save_ai_config_button")
                                ) {
                                    Text(stringResource(R.string.device_anatomy_sohranit))
                                }
                            }

                            uiState.aiTestStatus?.let { status ->
                                val isOk = status.startsWith("OK:")
                                Text(
                                    text = status,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isOk) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "sim_ai_reasoning", contentType = "ai_reasoning") {
            com.warfarellen.netops.arena.ui.components.AiReasoningSettingsCard(
                modelName = savedConfig.displayModelLabel,
                support = savedConfig.reasoningSupport,
                reasoning = savedConfig.reasoning,
                onChange = { onSaveAiConfig(savedConfig.copy(reasoning = it)) }
            )
        }

        item(key = "sim_ai_depth", contentType = "ai_depth") {
            com.warfarellen.netops.arena.ui.components.AiDepthSettingsCard(
                depth = savedConfig.depth,
                onChange = { onSaveAiConfig(savedConfig.copy(depth = it)) }
            )
        }

        if (connectionOnly) return@LazyColumn

        // Configurable AI Cache Card
        item(key = "sim_ai_cache", contentType = "cache_prefs") {
            BlueprintCollapsibleCard(
                title = stringResource(R.string.net_ops_design_system_keshirovanie_zadach_ii_v),
                subtitle = uiState.aiCachePrefs.cacheMode.titleRu,
                badgeText = stringResource(R.string.net_ops_design_system_v_baze, uiState.aiCachedQuestionsCount),
                icon = Icons.Rounded.Storage,
                accent = MaterialTheme.colorScheme.secondary,
                initiallyExpanded = false,
                testTag = "sim_ai_cache_collapsible"
            ) {
                AiCacheSettingsCard(
                    prefs = uiState.aiCachePrefs,
                    cachedCount = uiState.aiCachedQuestionsCount,
                    onUpdatePrefs = onSaveAiCachePrefs,
                    onClearCache = onClearAiCache
                )
            }
        }

        // Difficulty Segmented Row
        item(key = "sim_difficulty", contentType = "difficulty") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.live_sim_slozhnost_stenda_kviza),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    QuizDifficulty.entries.forEachIndexed { idx, diff ->
                        SegmentedButton(
                            selected = uiState.selectedDifficulty == diff,
                            onClick = { onSelectDifficulty(diff) },
                            shape = SegmentedButtonDefaults.itemShape(idx, QuizDifficulty.entries.size),
                            label = { Text(diff.badge, maxLines = 1) },
                            modifier = Modifier.testTag("sim_diff_${diff.name}")
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.live_sim_silnyh_slabyh, uiState.selectedDifficulty.titleRu, uiState.strongTopicsCount, uiState.weakTopicsCount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Scenario / Quiz Focus
        item(key = "sim_focus", contentType = "focus") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.live_sim_fokus_temy_ili_sboya),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    focusPresets.forEach { preset ->
                        val selected = selectedFocus == preset && customScenario.isBlank()
                        FilterChip(
                            selected = selected,
                            onClick = {
                                selectedFocus = preset
                                customScenario = ""
                            },
                            label = { Text(preset) }
                        )
                    }
                }
                OutlinedTextField(
                    value = customScenario,
                    onValueChange = { customScenario = it },
                    label = { Text(stringResource(R.string.live_sim_ili_svoy_zapros_protokol)) },
                    placeholder = { Text(stringResource(R.string.live_sim_napr_bgp_evpn_type)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        val combinedAiError = uiState.aiQuizError ?: uiState.topologyMissionError
        if (combinedAiError != null) {
            item(key = "sim_error", contentType = "error") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                ) {
                    Text(
                        text = combinedAiError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // Launch Actions: Live Network + AI Quiz + AI Topology Build Mission
        item(key = "sim_actions", contentType = "actions") {
            val effectiveFocus = customScenario.trim().ifBlank { selectedFocus }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { onStartSimulation(uiState.selectedDifficulty, effectiveFocus) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("launch_live_sim_button"),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.live_sim_zapustit_zhivuyu_set),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = { onStartAiQuiz(uiState.selectedDifficulty, effectiveFocus) },
                    enabled = !uiState.isGeneratingAiQuiz,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("launch_ai_quiz_from_sim"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    if (uiState.isGeneratingAiQuiz) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.live_sim_generiruem_ai_kviz), color = MaterialTheme.colorScheme.secondary)
                    } else {
                        Icon(Icons.Rounded.Quiz, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.live_sim_kviz_s_neyrosetyu_x1),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                OutlinedButton(
                    onClick = { onStartAiTopologyChallenge(effectiveFocus, uiState.selectedDifficulty, true) },
                    enabled = !uiState.isGeneratingTopologyMission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("launch_ai_topo_from_sim"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    if (uiState.isGeneratingTopologyMission) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.live_sim_sinteziruem_tz_topologii), color = MaterialTheme.colorScheme.primary)
                    } else {
                        Icon(Icons.Rounded.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.live_sim_zadacha_na_topologiyu_po),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        item(key = "sim_bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(10.dp)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveNetworkSessionOverlay(
    sim: LiveSimSessionState,
    onSendCommand: (String) -> Unit,
    onRequestPostMortem: () -> Unit,
    onUpdateTopology: (TopologyGraph) -> Unit,
    onUpdateNodeConfig: (String, TopologyDeviceConfig) -> Unit,
    onRestart: () -> Unit,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

    var commandInput by remember { mutableStateOf("") }
    // The post-mortem was requested: its button shows the progress instead of the send button.
    var finishing by remember { mutableStateOf(false) }
    LaunchedEffect(sim.isLoading) { if (!sim.isLoading) finishing = false }
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Terminal, 1 = Dedicated Full-Screen Topology
    var selectedTopoNodeId by remember(sim.topologyGraph?.id) {
        mutableStateOf(sim.topologyGraph?.nodes?.firstOrNull()?.id)
    }
    val hasTopologyPanel = sim.topologyGraph != null || sim.topologyHops.isNotEmpty()
    val listState = rememberLazyListState()

    LaunchedEffect(sim.logEntries.size, sim.postMortemVerdict) {
        if (sim.logEntries.isNotEmpty() && activeTab == 0) {
            listState.animateScrollToItem(sim.logEntries.size)
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top Bar
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onExit,
                            modifier = Modifier.testTag("live_sim_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.live_sim_vyyti_iz_simulyatora))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sim.incidentTitle,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1
                            )
                            Text(
                                text = "${sim.difficulty.titleRu} • ${sim.focusLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        if (!sim.incidentResolved) {
                            OutlinedButton(
                                onClick = { finishing = true; onRequestPostMortem() },
                                enabled = !sim.isLoading && sim.logEntries.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("live_sim_finish_button")
                            ) {
                                if (finishing && sim.isLoading) BusySpinner(size = 16.dp)
                                else Icon(
                                    Icons.Rounded.FactCheck,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.live_sim_sdat), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    // Dedicated Segmented Switch so Topology NEVER cramps the Terminal on small screens
                    if (hasTopologyPanel) {
                        PrimaryTabRow(
                            selectedTabIndex = activeTab,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Tab(
                                selected = activeTab == 0,
                                onClick = { activeTab = 0 },
                                icon = { Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = { Text(stringResource(R.string.live_sim_terminal, sim.logEntries.size)) },
                                modifier = Modifier.testTag("live_sim_tab_terminal")
                            )
                            Tab(
                                selected = activeTab == 1,
                                onClick = { activeTab = 1 },
                                icon = { Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = { Text(stringResource(R.string.challenge_session_shema)) },
                                modifier = Modifier.testTag("live_sim_tab_topology")
                            )
                        }
                    }
                }
            }

            if (activeTab == 1 && hasTopologyPanel) {
                // Dedicated Full-Screen Scrollable Topology Screen for Live Sim
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val liveGraph = sim.topologyGraph
                    if (liveGraph != null) {
                        item(key = "live_topo_canvas", contentType = "canvas") {
                            InteractiveTopologyCanvas(
                                graph = liveGraph,
                                canvasHeight = 460.dp,
                                editable = true,
                                allowAddLink = true,
                                allowToggleLink = true,
                                allowDeleteLink = false,
                                allowDeleteNode = false,
                                allowToggleNodeStatus = false,
                                externalSelectedNodeId = selectedTopoNodeId,
                                onMoveNode = { id, nx, ny -> onUpdateTopology(TopologyEngine.moveNode(liveGraph, id, nx, ny)) },
                                onAddLink = { f, t -> onUpdateTopology(TopologyEngine.addLink(liveGraph, f, t)) },
                                onToggleLink = { id -> onUpdateTopology(TopologyEngine.toggleLinkStatus(liveGraph, id)) },
                                onNodeSelected = { n -> selectedTopoNodeId = n.id }
                            )
                        }
                        if (liveGraph.nodes.isNotEmpty()) {
                            item(key = "live_topo_inspector", contentType = "inspector") {
                                TopologyNodeConfigInspector(
                                    nodes = liveGraph.nodes,
                                    selectedNodeId = selectedTopoNodeId,
                                    editable = true,
                                    onSelectNode = { id -> selectedTopoNodeId = id },
                                    onSaveConfig = onUpdateNodeConfig
                                )
                            }
                        }
                    }
                    if (sim.topologyHops.isNotEmpty()) {
                        item(key = "live_topo_hops", contentType = "diagram") {
                            TopologyPathDiagram(hops = sim.topologyHops)
                        }
                    }
                    item(key = "live_topo_spacer", contentType = "spacer") { Spacer(Modifier.height(10.dp)) }
                }
            } else {
                // Dedicated Scrollable Terminal View
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (sim.alertSummary.isNotBlank()) {
                        item(key = "live_alert_summary", contentType = "summary") {
                            val summaryAccent = if (sim.incidentResolved) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, summaryAccent.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Icon(
                                        imageVector = if (sim.incidentResolved) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                        contentDescription = null,
                                        tint = summaryAccent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = if (sim.incidentResolved) stringResource(R.string.live_sim_incident_ustranen_xp, sim.awardedXp) else stringResource(R.string.live_sim_svodka_monitoringa),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = summaryAccent
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = sim.alertSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(sim.logEntries, key = { it.id }, contentType = { "log_entry" }) { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (!entry.command.isNullOrBlank()) {
                                Text(
                                    text = "noc@jumpbox:~$ ${entry.command}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            CliTerminalBox(
                                code = entry.output,
                                headerLabel = entry.eventNote.ifBlank { "live-network-cli" }
                            )
                        }
                    }

                    if (sim.postMortemVerdict.isNotBlank()) {
                        item(key = "live_post_mortem", contentType = "verdict") {
                            val verdictAccent = if (sim.awardedXp > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, verdictAccent.copy(alpha = 0.55f))
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = if (sim.awardedXp > 0) {
                                            stringResource(R.string.live_sim_itogovyy_razbor_neyroseti_xp, sim.awardedXp)
                                        } else {
                                            stringResource(R.string.live_sim_razbor_neyroseti_0_xp)
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = verdictAccent
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = sim.postMortemVerdict,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = onRestart,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null)
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.live_sim_smodelirovat_novyy_incident))
                                    }
                                }
                            }
                        }
                    }

                    if (sim.errorMessage != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = sim.errorMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick = onExit) {
                                        Text(stringResource(R.string.live_sim_vernutsya_k_nastroykam))
                                    }
                                }
                            }
                        }
                    }

                    if (sim.isLoading) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.live_sim_set_obrabatyvaet_pakety_i),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Quick commands + CLI Input Bar
            if (sim.errorMessage == null && activeTab == 0) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        if (sim.suggestedCommands.isNotEmpty() && !sim.isLoading) {
                            ChipFlow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                sim.suggestedCommands.forEach { cmd ->
                                    SuggestionChip(
                                        onClick = { onSendCommand(cmd) },
                                        label = {
                                            Text(
                                                text = cmd,
                                                fontFamily = JetBrainsMonoFontFamily,
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = commandInput,
                                onValueChange = { commandInput = it },
                                placeholder = { Text(stringResource(R.string.live_sim_cli_komanda_ili_deystvie)) },
                                singleLine = true,
                                enabled = !sim.isLoading,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (commandInput.isNotBlank()) {
                                            val cmd = commandInput
                                            commandInput = ""
                                            onSendCommand(cmd)
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("live_sim_command_input")
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                onClick = {
                                    if (commandInput.isNotBlank() && !sim.isLoading) {
                                        val cmd = commandInput
                                        commandInput = ""
                                        onSendCommand(cmd)
                                    }
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("live_sim_send_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (sim.isLoading && !finishing) BusySpinner(size = 22.dp, color = MaterialTheme.colorScheme.onPrimary)
                                    else Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = stringResource(R.string.live_sim_otpravit_komandu),
                                        tint = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
