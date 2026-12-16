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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Blueprint NOC Header + Profile Pill + Theme Toggle
        item(key = "arena_header", contentType = "header") {
            BlueprintScreenHeader(
                eyebrow = "NOC CONSOLE • L${rank.level} ${rank.titleRu}",
                title = "NetOps Arena",
                trailingActions = {
                    Surface(
                        onClick = onOpenProfile,
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.testTag("open_profile_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = "Профиль инженера",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${uiState.profile.xp} XP • ${uiState.profile.streakDays}д",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("toggle_theme_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Переключить тему"
                        )
                    }
                }
            )
        }

        // Hero Daily Duty & Readiness Telemetry Card
        item(key = "arena_daily_hero", contentType = "hero") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("daily_incident_card"),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        painter = painterResource(id = R.drawable.img_noc_hero),
                        contentDescription = "Дежурный инцидент",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(178.dp)
                    )
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0x54070C14), Color(0xF2080E18))
                                )
                            )
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val badgeAccent = if (uiState.dailyCompletedToday) EmeraldSecondary else CyanPrimary
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = Color(0xCC0D1624),
                                border = BorderStroke(1.dp, badgeAccent.copy(alpha = 0.72f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (uiState.dailyCompletedToday) Icons.Rounded.CheckCircle else Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = badgeAccent,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = if (uiState.dailyCompletedToday) "СМЕНА ЗАКРЫТА" else "ДЕЖУРСТВО • x2 XP",
                                        fontFamily = JetBrainsMonoFontFamily,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xB30D1624),
                                border = BorderStroke(1.dp, Color(0x4094A3B8))
                            ) {
                                Text(
                                    text = "ИНДЕКС ${uiState.competencyProfile.overallIndex}/100",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE2E8F0),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Дежурный инцидент дня",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Сильных тем: ${uiState.strongTopicsCount} • К проработке: ${uiState.weakTopicsCount}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCBD5E1)
                            )
                        }

                        Button(
                            onClick = { onStartMode(GameMode.DAILY_INCIDENT) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("start_daily_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (uiState.dailyCompletedToday) "Повторить дежурство" else "Принять смену",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // AI Synthesis & Local Cache Deck
        item(key = "arena_ai_deck", contentType = "ai_deck") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BlueprintSectionHeader(
                    indexTag = "AI-01",
                    title = "Нейросетевые задачи и локальный кеш",
                    trailingBadge = if (uiState.aiConfig.isConfigured) uiState.aiConfig.displayModelLabel else "API не задан"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BlueprintModuleTile(
                        title = "Квиз с ИИ",
                        subtitle = "CLI, пары 1-к-1, порядок",
                        badge = "x1.5 XP",
                        icon = Icons.Rounded.Quiz,
                        accent = MaterialTheme.colorScheme.secondary,
                        tag = "open_ai_quiz_banner",
                        onClick = {
                            onClearAiQuizError()
                            showAiQuizDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                    BlueprintModuleTile(
                        title = "Топология по ТЗ",
                        subtitle = "Построение сети с ИИ",
                        badge = "2D SPEC",
                        icon = Icons.Rounded.Hub,
                        accent = MaterialTheme.colorScheme.primary,
                        tag = "open_ai_topology_banner",
                        onClick = {
                            onClearTopologyMissionError()
                            showAiTopologyDialog = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Cache Status & Question Bank Quick Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val cacheModeShort = when (uiState.aiCachePrefs.cacheMode) {
                        AiCacheMode.ALL_GENERATED -> "Автокеш"
                        AiCacheMode.ONLY_SOLVED -> "Решённые"
                        AiCacheMode.MANUAL_ONLY -> "Вручную"
                    }
                    Surface(
                        onClick = { showAiCacheDialog = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("ai_cache_quick_button"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Storage,
                                contentDescription = "Настройки AI-кеша",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "AI-кеш: $cacheModeShort",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "В базе: ${uiState.aiCachedQuestionsCount}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = onOpenQuizManager,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("arena_open_quiz_manager"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EditNote,
                                contentDescription = "Редактор банка задач",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Банк задач",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                Text(
                                    text = "Кейсов: ${uiState.allEditableQuestions.size}",
                                    fontFamily = JetBrainsMonoFontFamily,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Difficulty Control + Smart Review Prompt
        item(key = "arena_difficulty", contentType = "difficulty") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    QuizDifficulty.entries.forEachIndexed { idx, diff ->
                        SegmentedButton(
                            selected = uiState.selectedDifficulty == diff,
                            onClick = { onSelectDifficulty(diff) },
                            shape = SegmentedButtonDefaults.itemShape(idx, QuizDifficulty.entries.size),
                            label = {
                                Text(
                                    text = diff.badge,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            },
                            modifier = Modifier.testTag("arena_diff_${diff.name}")
                        )
                    }
                }

                if (uiState.dueReviewCount > 0) {
                    Surface(
                        onClick = { onStartMode(GameMode.TRACK_DRILL) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("smart_review_banner"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "Интервальный повтор SM-2: ${uiState.dueReviewCount} кейсов ждут проверки",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Categorized Blueprint Practice & Engineering Labs Grid
        item(key = "arena_modes_grid", contentType = "grid") {
            val primaryTone = MaterialTheme.colorScheme.primary
            val secondaryTone = MaterialTheme.colorScheme.secondary
            val tertiaryTone = MaterialTheme.colorScheme.tertiary

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BlueprintSectionHeader(
                    indexTag = "LAB-02",
                    title = "Практика и сетевые задачи",
                    trailingBadge = "БЕЗ ВАРИАНТОВ ОТВЕТА"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BlueprintModuleTile(
                        title = "Топологии 2D",
                        subtitle = "Построение и конфиги",
                        badge = "x1.65",
                        icon = Icons.Rounded.Hub,
                        accent = primaryTone,
                        tag = "start_topology_lab",
                        onClick = { onStartMode(GameMode.TOPOLOGY_LAB) },
                        modifier = Modifier.weight(1f)
                    )
                    BlueprintModuleTile(
                        title = "Hardcore Lab",
                        subtitle = "CLI, пары, порядок",
                        badge = "x1.8",
                        icon = Icons.Rounded.Bolt,
                        accent = tertiaryTone,
                        tag = "start_hardcore_lab",
                        onClick = { onStartMode(GameMode.HARDCORE_LAB) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BlueprintModuleTile(
                        title = "Инциденты",
                        subtitle = "CLI-ввод и дампы",
                        badge = "x1.4",
                        icon = Icons.Rounded.Terminal,
                        accent = primaryTone,
                        tag = "start_incident_lab",
                        onClick = { onStartMode(GameMode.INCIDENT_LAB) },
                        modifier = Modifier.weight(1f)
                    )
                    BlueprintModuleTile(
                        title = "Трассировка",
                        subtitle = "Локализация сбоя",
                        badge = "x1.35",
                        icon = Icons.Rounded.AltRoute,
                        accent = secondaryTone,
                        tag = "start_packet_path",
                        onClick = { onStartMode(GameMode.PACKET_PATH) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BlueprintModuleTile(
                        title = "CIDR Блиц",
                        subtitle = "VLSM и пары масок",
                        badge = "x1.3",
                        icon = Icons.Rounded.Calculate,
                        accent = tertiaryTone,
                        tag = "start_subnet_blitz",
                        onClick = { onStartMode(GameMode.SUBNET_BLITZ) },
                        modifier = Modifier.weight(1f)
                    )
                    BlueprintModuleTile(
                        title = "RFC Стек",
                        subtitle = "Пары и протоколы",
                        badge = "x1.15",
                        icon = Icons.Rounded.AutoAwesome,
                        accent = primaryTone,
                        tag = "start_protocol_blitz",
                        onClick = { onStartMode(GameMode.PROTOCOL_BLITZ) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(4.dp))

                BlueprintSectionHeader(
                    indexTag = "SYS-03",
                    title = "Инженерные стенды и визуализация",
                    trailingBadge = "2D / ASIC / HEX"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BlueprintModuleTile(
                        title = "Студия 2D",
                        subtitle = "Конструктор сетей и ТЗ",
                        badge = "GRAPH",
                        icon = Icons.Rounded.Schema,
                        accent = primaryTone,
                        tag = "open_topology_studio",
                        onClick = onOpenTopologyStudio,
                        modifier = Modifier.weight(1f)
                    )
                    BlueprintModuleTile(
                        title = "Анатомия L2/L3",
                        subtitle = "ASIC, CAM, FIB, CPU",
                        badge = "FLOW",
                        icon = Icons.Rounded.DeveloperBoard,
                        accent = secondaryTone,
                        tag = "open_device_anatomy",
                        onClick = onOpenDeviceAnatomy,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BlueprintModuleTile(
                        title = "Wire Lab",
                        subtitle = "Байты и HEX заголовки",
                        badge = "RFC",
                        icon = Icons.Rounded.Memory,
                        accent = secondaryTone,
                        tag = "open_packet_lab",
                        onClick = { onOpenPacketLab("proto_ipv4") },
                        modifier = Modifier.weight(1f)
                    )
                    BlueprintModuleTile(
                        title = "Живая сеть AI",
                        subtitle = if (uiState.aiConfig.isConfigured) uiState.aiConfig.displayModelLabel else "Облачный стенд",
                        badge = "CLI+AI",
                        icon = Icons.Rounded.AutoAwesome,
                        accent = tertiaryTone,
                        tag = "open_live_sim_banner",
                        onClick = onOpenLiveSimTab,
                        modifier = Modifier.weight(1f)
                    )
                }

                BlueprintModuleTile(
                    title = "Теория сетей и устройств",
                    subtitle = "L1–L7 протоколы, ASIC, CPU, NGFW + ИИ-генератор",
                    badge = "THEORY",
                    icon = Icons.Rounded.MenuBook,
                    accent = secondaryTone,
                    tag = "open_theory_tile",
                    onClick = onOpenTheory,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item(key = "arena_bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(10.dp)) }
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

    AlertDialog(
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
