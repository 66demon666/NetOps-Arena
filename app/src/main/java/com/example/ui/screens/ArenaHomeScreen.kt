package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeveloperBoard
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schema
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.StrokeCap
import com.example.ui.components.DifficultySelector
import com.example.ui.components.InfoNote
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.LauncherSheet
import com.example.ui.components.MetricCell
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionTitle
import com.example.ui.components.TabRootHeader
import com.example.ui.components.gutter
import com.example.R
import com.example.data.ai.AiCacheMode
import com.example.data.ai.AiCachePrefs
import com.example.model.GameMode
import com.example.model.QuizDifficulty
import com.example.ui.NetOpsUiState
import com.example.ui.components.AiCacheSettingsDialog
import com.example.ui.components.BlueprintModuleTile
import com.example.ui.components.BlueprintScreenHeader
import com.example.ui.components.BlueprintSectionHeader
import com.example.ui.components.TopologyMissionLauncherDialog
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArenaHomeScreen(
    uiState: NetOpsUiState,
    onStartMode: (GameMode) -> Unit,
    onStartAiQuiz: (focusLabel: String, difficulty: QuizDifficulty) -> Unit,
    onClearAiQuizError: () -> Unit,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onOpenLiveSimTab: () -> Unit,
    onOpenPacketLab: (String) -> Unit,
    onOpenDeviceAnatomy: () -> Unit,
    onOpenTheory: () -> Unit = {},
    onOpenTopologyStudio: () -> Unit,
    onOpenQuizManager: () -> Unit = {},
    onOpenProfile: () -> Unit,
    onToggleTheme: () -> Unit,
    onStartAiTopologyChallenge: (requirementsPrompt: String, difficulty: QuizDifficulty, buildFromScratch: Boolean) -> Unit = { _, _, _ -> },
    onClearTopologyMissionError: () -> Unit = {},
    onSaveAiCachePrefs: (AiCachePrefs) -> Unit = {},
    onClearAiCache: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val rank = uiState.rank
    var showAiQuizDialog by remember { mutableStateOf(false) }
    var showAiTopologyDialog by remember { mutableStateOf(false) }
    var showAiCacheDialog by remember { mutableStateOf(false) }

    val primaryTone = MaterialTheme.colorScheme.primary
    val secondaryTone = MaterialTheme.colorScheme.secondary
    val tertiaryTone = MaterialTheme.colorScheme.tertiary

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "arena_header", contentType = "header") {
            TabRootHeader(
                eyebrow = "Уровень ${rank.level} • ${rank.titleRu}",
                title = "NetOps Arena",
                actions = {
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("toggle_theme_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Переключить тему"
                        )
                    }
                    IconButton(onClick = onOpenProfile) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(primaryTone.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Person,
                                contentDescription = "Профиль инженера",
                                tint = primaryTone,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            )
        }

        // Progress strip: rank progress + key counters, tap opens the profile.
        item(key = "arena_progress", contentType = "progress") {
            val xp = uiState.profile.xp
            val span = (rank.nextLevelXp - rank.minXp).coerceAtLeast(1)
            val progress = ((xp - rank.minXp).toFloat() / span).coerceIn(0f, 1f)
            Surface(
                onClick = onOpenProfile,
                modifier = Modifier
                    .gutter()
                    .fillMaxWidth()
                    .testTag("open_profile_pill"),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        MetricCell(value = "$xp", label = "XP", accent = primaryTone, modifier = Modifier.weight(1f))
                        MetricCell(
                            value = "${uiState.profile.streakDays}",
                            label = "дней подряд",
                            accent = tertiaryTone,
                            modifier = Modifier.weight(1f)
                        )
                        MetricCell(
                            value = "${uiState.competencyProfile.overallIndex}",
                            label = "индекс /100",
                            accent = secondaryTone,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = primaryTone,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "До следующего ранга: ${(rank.nextLevelXp - xp).coerceAtLeast(0)} XP",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Hero: daily incident.
        item(key = "arena_daily_hero", contentType = "hero") {
            Surface(
                modifier = Modifier
                    .gutter()
                    .fillMaxWidth()
                    .testTag("daily_incident_card"),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Box {
                    Image(
                        painter = painterResource(id = R.drawable.img_noc_hero),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .matchParentSize()
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x66070A0F), Color(0xF2070A0F))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val badgeAccent = if (uiState.dailyCompletedToday) EmeraldSecondary else CyanPrimary
                        MonoBadge(
                            text = if (uiState.dailyCompletedToday) "СМЕНА ЗАКРЫТА" else "ДЕЖУРСТВО • x2 XP",
                            accent = badgeAccent
                        )
                        Spacer(Modifier.height(36.dp))
                        Text(
                            text = "Дежурный инцидент дня",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White
                        )
                        Text(
                            text = "5 актуальных кейсов • сильных тем: ${uiState.strongTopicsCount}, к проработке: ${uiState.weakTopicsCount}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFCBD5E1)
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { onStartMode(GameMode.DAILY_INCIDENT) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("start_daily_button"),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CyanPrimary,
                                contentColor = Color(0xFF00121C)
                            )
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (uiState.dailyCompletedToday) "Повторить дежурство" else "Принять смену",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
            }
        }

        if (uiState.dueReviewCount > 0) {
            item(key = "arena_review", contentType = "note") {
                InfoNote(
                    text = "Повтор SM-2: ${uiState.dueReviewCount} кейсов ждут проверки",
                    icon = Icons.Rounded.Refresh,
                    accent = tertiaryTone,
                    onClick = { onStartMode(GameMode.TRACK_DRILL) },
                    trailing = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = tertiaryTone) },
                    modifier = Modifier
                        .gutter()
                        .testTag("smart_review_banner")
                )
            }
        }

        item(key = "arena_difficulty", contentType = "difficulty") {
            Column(modifier = Modifier.gutter()) {
                SectionTitle(title = "Сложность", caption = "Применяется ко всем режимам и генерации ИИ")
                Spacer(Modifier.height(8.dp))
                DifficultySelector(
                    selected = uiState.selectedDifficulty,
                    onSelect = onSelectDifficulty,
                    tagPrefix = "arena_diff"
                )
            }
        }

        item(key = "arena_practice", contentType = "group") {
            Column(modifier = Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(title = "Практика", caption = "Без вариантов ответа: ввод, пары, порядок, схемы")
                ListGroup {
                    ListRow(
                        title = "Топологии 2D", subtitle = "Построение схемы и конфиги узлов",
                        icon = Icons.Rounded.Hub, accent = primaryTone, badge = "x1.65",
                        tag = "start_topology_lab", onClick = { onStartMode(GameMode.TOPOLOGY_LAB) }
                    )
                    ListDivider()
                    ListRow(
                        title = "Инциденты", subtitle = "CLI-ввод, дампы и логи",
                        icon = Icons.Rounded.Terminal, accent = primaryTone, badge = "x1.4",
                        tag = "start_incident_lab", onClick = { onStartMode(GameMode.INCIDENT_LAB) }
                    )
                    ListDivider()
                    ListRow(
                        title = "Трассировка", subtitle = "Найти хоп, где ломается путь",
                        icon = Icons.Rounded.AltRoute, accent = secondaryTone, badge = "x1.35",
                        tag = "start_packet_path", onClick = { onStartMode(GameMode.PACKET_PATH) }
                    )
                    ListDivider()
                    ListRow(
                        title = "CIDR блиц", subtitle = "VLSM, маски и пары",
                        icon = Icons.Rounded.Calculate, accent = tertiaryTone, badge = "x1.3",
                        tag = "start_subnet_blitz", onClick = { onStartMode(GameMode.SUBNET_BLITZ) }
                    )
                    ListDivider()
                    ListRow(
                        title = "RFC стек", subtitle = "Протоколы, порты, заголовки",
                        icon = Icons.Rounded.AutoAwesome, accent = primaryTone, badge = "x1.15",
                        tag = "start_protocol_blitz", onClick = { onStartMode(GameMode.PROTOCOL_BLITZ) }
                    )
                    ListDivider()
                    ListRow(
                        title = "Hardcore Lab", subtitle = "Senior-кейсы: CLI, пары, порядок",
                        icon = Icons.Rounded.Bolt, accent = tertiaryTone, badge = "x1.8",
                        tag = "start_hardcore_lab", onClick = { onStartMode(GameMode.HARDCORE_LAB) }
                    )
                }
            }
        }

        item(key = "arena_ai", contentType = "group") {
            Column(modifier = Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(
                    title = "С нейросетью",
                    caption = if (uiState.aiConfig.isConfigured) "Модель: ${uiState.aiConfig.displayModelLabel}"
                    else "API не задан — настройте во вкладке «Сеть AI»"
                )
                ListGroup {
                    ListRow(
                        title = "Квиз с ИИ", subtitle = "Уникальные CLI-задачи, пары, порядок",
                        icon = Icons.Rounded.Quiz, accent = secondaryTone, badge = "x1.5",
                        tag = "open_ai_quiz_banner",
                        onClick = {
                            onClearAiQuizError()
                            showAiQuizDialog = true
                        }
                    )
                    ListDivider()
                    ListRow(
                        title = "Топология по ТЗ", subtitle = "ИИ ставит задачу, движок графов проверяет",
                        icon = Icons.Rounded.Hub, accent = primaryTone,
                        tag = "open_ai_topology_banner",
                        onClick = {
                            onClearTopologyMissionError()
                            showAiTopologyDialog = true
                        }
                    )
                    ListDivider()
                    ListRow(
                        title = "Живая сеть", subtitle = "Инцидент в реальном времени с CLI",
                        icon = Icons.Rounded.AutoAwesome, accent = tertiaryTone,
                        tag = "open_live_sim_banner", onClick = onOpenLiveSimTab
                    )
                    ListDivider()
                    val cacheModeShort = when (uiState.aiCachePrefs.cacheMode) {
                        AiCacheMode.ALL_GENERATED -> "автокеш"
                        AiCacheMode.ONLY_SOLVED -> "только решённые"
                        AiCacheMode.MANUAL_ONLY -> "вручную"
                    }
                    ListRow(
                        title = "AI-кеш", subtitle = "Режим: $cacheModeShort • в базе ${uiState.aiCachedQuestionsCount}",
                        icon = Icons.Rounded.Storage, accent = secondaryTone,
                        tag = "ai_cache_quick_button", onClick = { showAiCacheDialog = true }
                    )
                    ListDivider()
                    ListRow(
                        title = "Банк задач", subtitle = "Кейсов: ${uiState.allEditableQuestions.size} • редактор и ИИ-правки",
                        icon = Icons.Rounded.EditNote, accent = primaryTone,
                        tag = "arena_open_quiz_manager", onClick = onOpenQuizManager
                    )
                }
            }
        }

        item(key = "arena_labs", contentType = "group") {
            Column(modifier = Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle(title = "Стенды и визуализация")
                ListGroup {
                    ListRow(
                        title = "Студия топологий", subtitle = "Конструктор сетей и задач по ТЗ",
                        icon = Icons.Rounded.Schema, accent = primaryTone,
                        tag = "open_topology_studio", onClick = onOpenTopologyStudio
                    )
                    ListDivider()
                    ListRow(
                        title = "Анатомия L2/L3", subtitle = "Путь пакета через ASIC, CAM, FIB, CPU",
                        icon = Icons.Rounded.DeveloperBoard, accent = secondaryTone,
                        tag = "open_device_anatomy", onClick = onOpenDeviceAnatomy
                    )
                    ListDivider()
                    ListRow(
                        title = "Wire Lab", subtitle = "Байты, поля и HEX заголовков",
                        icon = Icons.Rounded.Memory, accent = secondaryTone,
                        tag = "open_packet_lab", onClick = { onOpenPacketLab("proto_ipv4") }
                    )
                    ListDivider()
                    ListRow(
                        title = "Теория сетей и устройств", subtitle = "L1–L7, ASIC, CPU, NGFW",
                        icon = Icons.Rounded.MenuBook, accent = tertiaryTone,
                        tag = "open_theory_tile", onClick = onOpenTheory
                    )
                }
            }
        }
    }

    if (showAiQuizDialog) {
        AiQuizLauncherDialog(
            uiState = uiState,
            onDismiss = { showAiQuizDialog = false },
            onSelectDifficulty = onSelectDifficulty,
            onStart = { focus, diff ->
                onStartAiQuiz(focus, diff)
            },
            onOpenApiSettings = {
                showAiQuizDialog = false
                onOpenLiveSimTab()
            }
        )
    }

    if (showAiTopologyDialog) {
        TopologyMissionLauncherDialog(
            uiState = uiState,
            onDismiss = { showAiTopologyDialog = false },
            onSelectDifficulty = onSelectDifficulty,
            onStartAiMission = { spec, diff, fromScratch ->
                onStartAiTopologyChallenge(spec, diff, fromScratch)
            },
            onStartBuiltInLab = {
                onStartMode(GameMode.TOPOLOGY_LAB)
            },
            onOpenApiSettings = {
                showAiTopologyDialog = false
                onOpenLiveSimTab()
            }
        )
    }

    if (showAiCacheDialog) {
        AiCacheSettingsDialog(
            prefs = uiState.aiCachePrefs,
            cachedCount = uiState.aiCachedQuestionsCount,
            onUpdatePrefs = onSaveAiCachePrefs,
            onClearCache = onClearAiCache,
            onDismiss = { showAiCacheDialog = false }
        )
    }
}

@Composable
private fun AiQuizLauncherDialog(
    uiState: NetOpsUiState,
    onDismiss: () -> Unit,
    onSelectDifficulty: (QuizDifficulty) -> Unit,
    onStart: (focus: String, difficulty: QuizDifficulty) -> Unit,
    onOpenApiSettings: () -> Unit
) {
    val presets = remember {
        listOf(
            "Адаптивно по слабым темам",
            "BGP & OSPF Troubleshooting",
            "VXLAN EVPN & MTU",
            "TCP / QUIC / HTTP/3",
            "Linux Netfilter & WireGuard"
        )
    }
    var selectedPreset by remember { mutableStateOf(presets.first()) }
    var customFocus by remember { mutableStateOf("") }

    LauncherSheet(
        onDismissRequest = { if (!uiState.isGeneratingAiQuiz) onDismiss() },
        title = { Text("Квиз с нейросетью") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Модель сгенерирует 4 уникальных кейса без вариантов выбора (ручной ввод CLI, пары 1-к-1 и порядок этапов).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (!uiState.aiConfig.isConfigured) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "API-ключ ещё не указан. Настройте модель во вкладке «Сеть AI».",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            OutlinedButton(onClick = onOpenApiSettings, modifier = Modifier.fillMaxWidth()) {
                                Text("Перейти к настройкам API")
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QuizDifficulty.entries.forEach { diff ->
                            FilterChip(
                                selected = uiState.selectedDifficulty == diff,
                                onClick = { onSelectDifficulty(diff) },
                                label = { Text(diff.badge) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { p ->
                            FilterChip(
                                selected = customFocus.isBlank() && selectedPreset == p,
                                onClick = {
                                    selectedPreset = p
                                    customFocus = ""
                                },
                                label = { Text(p) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = customFocus,
                        onValueChange = { customFocus = it },
                        singleLine = true,
                        label = { Text("Своя тема / протокол") },
                        placeholder = { Text("Напр.: MPLS L3VPN или BGP Flowspec") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_quiz_focus_input")
                    )
                }

                uiState.aiQuizError?.let { err ->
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
                    val focus = customFocus.trim().ifBlank { selectedPreset }
                    onStart(focus, uiState.selectedDifficulty)
                },
                enabled = uiState.aiConfig.isConfigured && !uiState.isGeneratingAiQuiz,
                modifier = Modifier.testTag("ai_quiz_confirm_start")
            ) {
                if (uiState.isGeneratingAiQuiz) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Генерация...")
                } else {
                    Text("Начать квиз")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !uiState.isGeneratingAiQuiz
            ) {
                Text("Отмена")
            }
        }
    )
}
