package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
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
import com.example.data.ai.AiCachePrefs
import com.example.data.ai.AiConfig
import com.example.data.ai.AiProvider
import com.example.model.QuizDifficulty
import com.example.model.TopologyDeviceConfig
import com.example.model.TopologyEngine
import com.example.model.TopologyGraph
import com.example.ui.LiveSimSessionState
import com.example.ui.NetOpsUiState
import com.example.ui.components.AiCacheSettingsCard
import com.example.ui.components.BlueprintCollapsibleCard
import com.example.ui.components.BlueprintScreenHeader
import com.example.ui.components.CliTerminalBox
import com.example.ui.components.InteractiveTopologyCanvas
import com.example.ui.components.TopologyNodeConfigInspector
import com.example.ui.components.TopologyPathDiagram
import com.example.ui.theme.JetBrainsMonoFontFamily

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
    modelList: com.example.ui.coach.ModelListUi = com.example.ui.coach.ModelListUi(),
    onLoadModels: (AiConfig) -> Unit = {}
) {
    val savedConfig = uiState.aiConfig
    var provider by remember(savedConfig.provider) { mutableStateOf(savedConfig.provider) }
    var apiKey by remember(savedConfig.apiKey) { mutableStateOf(savedConfig.apiKey) }
    var modelName by remember(savedConfig.modelName) { mutableStateOf(savedConfig.modelName) }
    var baseUrl by remember(savedConfig.baseUrl) { mutableStateOf(savedConfig.baseUrl) }
    var showKey by remember { mutableStateOf(false) }
    var showConfigPanel by remember(savedConfig.isConfigured) { mutableStateOf(!savedConfig.isConfigured) }

    val draftConfig = AiConfig(
        provider = provider,
        apiKey = apiKey,
        modelName = modelName,
        baseUrl = baseUrl
    )

    val focusPresets = remember {
        listOf(
            "Адаптивно по слабым местам",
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
        item(key = "sim_header", contentType = "header") {
            BlueprintScreenHeader(
                eyebrow = "Нейросеть • квизы • топологии",
                title = "Сеть AI",
                subtitle = "Подключите облачный API (Gemini или OpenAI-совместимый) для инцидентов «Живая сеть», динамических квизов и задач на построение топологий по ТЗ."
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
                                    text = if (savedConfig.isConfigured) "Подключение к API настроено"
                                    else "Укажите API-ключ нейросети",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = if (savedConfig.isConfigured) "${savedConfig.provider.titleRu} • ${savedConfig.displayModelLabel}"
                                    else "Ключ сохраняется локально в зашифрованном хранилище устройства",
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
                                contentDescription = "Настройки нейросети"
                            )
                        }
                    }

                    AnimatedVisibility(visible = showConfigPanel) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                                label = { Text("API-ключ") },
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
                                            contentDescription = "Показать ключ"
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
                                    label = { Text("Модель") },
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
                                                Icon(Icons.Rounded.ArrowDropDown, contentDescription = "Загрузить список моделей")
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
                                    "Доступно моделей: ${modelList.models.size}. Нажмите ▾, чтобы выбрать.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                else -> Text(
                                    "Введите ключ и нажмите ▾ — приложение запросит список доступных моделей.",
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
                                        Text("Проверить")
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
                                    Text("Сохранить")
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

        // Configurable AI Cache Card
        item(key = "sim_ai_cache", contentType = "cache_prefs") {
            BlueprintCollapsibleCard(
                title = "Кеширование задач ИИ в базу",
                subtitle = uiState.aiCachePrefs.cacheMode.titleRu,
                badgeText = "В базе: ${uiState.aiCachedQuestionsCount}",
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
                    text = "Сложность стенда / квиза",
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
                    text = "${uiState.selectedDifficulty.titleRu} • Сильных ${uiState.strongTopicsCount} • Слабых ${uiState.weakTopicsCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        // Scenario / Quiz Focus
        item(key = "sim_focus", contentType = "focus") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Фокус темы или сбоя",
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
                    label = { Text("Или свой запрос / протокол") },
                    placeholder = { Text("Напр.: BGP EVPN Type-5 и MTU mismatch") },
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
                        text = "Запустить «Живую сеть»",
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
                        Text("Генерируем AI-квиз...", color = MaterialTheme.colorScheme.secondary)
                    } else {
                        Icon(Icons.Rounded.Quiz, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Квиз с нейросетью (x1.5 XP)",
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
                        Text("Синтезируем ТЗ топологии...", color = MaterialTheme.colorScheme.primary)
                    } else {
                        Icon(Icons.Rounded.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Задача на топологию по ТЗ (ИИ)",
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
                            Icon(Icons.Rounded.Close, contentDescription = "Выйти из симулятора")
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
                                onClick = onRequestPostMortem,
                                enabled = !sim.isLoading && sim.logEntries.isNotEmpty(),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.testTag("live_sim_finish_button")
                            ) {
                                Icon(
                                    Icons.Rounded.FactCheck,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Сдать", style = MaterialTheme.typography.labelSmall)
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
                                text = { Text("Терминал · ${sim.logEntries.size}") },
                                modifier = Modifier.testTag("live_sim_tab_terminal")
                            )
                            Tab(
                                selected = activeTab == 1,
                                onClick = { activeTab = 1 },
                                icon = { Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                text = { Text("Схема") },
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
                                            text = if (sim.incidentResolved) "Инцидент устранен! (+${sim.awardedXp} XP)" else "Сводка мониторинга:",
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
                                            "Итоговый разбор нейросети (+${sim.awardedXp} XP)"
                                        } else {
                                            "Разбор нейросети (+0 XP — инцидент не решён)"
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
                                        Text("Смоделировать новый инцидент")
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
                                        Text("Вернуться к настройкам")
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
                                    text = "Сеть обрабатывает пакеты и отвечает...",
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                placeholder = { Text("CLI команда или действие (напр. show ip bgp)...") },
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
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = "Отправить команду",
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
