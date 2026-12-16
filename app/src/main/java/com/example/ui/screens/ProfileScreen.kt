package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Topic
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ai.AiCachePrefs
import com.example.ui.NetOpsUiState
import com.example.ui.components.AiCacheSettingsCard
import com.example.ui.components.BlueprintCollapsibleCard
import com.example.ui.components.BlueprintScreenHeader
import com.example.ui.components.SkillRadarChart

@Composable
fun ProfileScreen(
    uiState: NetOpsUiState,
    onUpdateCallsign: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onResetProgress: () -> Unit,
    onOpenRecommendedTopic: (String) -> Unit = {},
    onSaveAiCachePrefs: (AiCachePrefs) -> Unit = {},
    onClearAiCache: () -> Unit = {},
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    if (onClose != null) {
        BackHandler { onClose() }
    }

    var showEditCallsign by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    val profile = uiState.profile
    val rank = uiState.rank
    val levelSpan = (rank.nextLevelXp - rank.minXp).coerceAtLeast(1)
    val levelProgress = ((profile.xp - rank.minXp).toFloat() / levelSpan).coerceIn(0f, 1f)
    val accuracy = if (profile.totalSolved > 0) (profile.totalCorrect * 100) / profile.totalSolved else 0

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .then(if (onClose != null) Modifier.windowInsetsPadding(WindowInsets.safeDrawing) else Modifier),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (onClose != null) {
                BlueprintScreenHeader(
                    eyebrow = "ENGINEER TELEMETRY • COMPETENCY MATRIX",
                    title = "Профиль инженера",
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    leadingAction = {
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("profile_back_button")
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад")
                        }
                    }
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "profile_hero", contentType = "hero") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(54.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shield,
                                            contentDescription = "Аватар инженера",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = profile.callsign,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        IconButton(
                                            onClick = { showEditCallsign = true },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = "Изменить позывной",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Ур. ${rank.level} • ${rank.titleRu} • ${profile.xp} XP",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            LinearProgressIndicator(
                                progress = { levelProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "До следующего ранга: ${(rank.nextLevelXp - profile.xp).coerceAtLeast(0)} XP",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // KPI Trio
                item(key = "profile_kpis", contentType = "kpis") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ProfileStatBox("Точность", "$accuracy%", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        ProfileStatBox("Комбо", "x${profile.bestCombo}", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                        ProfileStatBox("Серия", "${profile.streakDays} дн.", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    }
                }

                // Deepened Engineering Competency Assessment
                item(key = "profile_competency_assessment", contentType = "competency") {
                    val comp = uiState.competencyProfile
                    val indexAccent = when {
                        comp.overallIndex >= 65 -> MaterialTheme.colorScheme.secondary
                        comp.overallIndex >= 35 -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("profile_competency_card"),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Индекс инженерных компетенций",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = comp.readinessTierRu,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = indexAccent
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, indexAccent.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "${comp.overallIndex}/100",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = indexAccent,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ProfileStatBox("Взвеш. точн.", "${comp.weightedAccuracyPercent}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                                ProfileStatBox("SM-2 память", "${comp.retentionScorePercent}%", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                                ProfileStatBox("L3 Senior", "${comp.seniorChallengeSuccessPercent}%", MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                                ProfileStatBox("Охват тем", "${comp.topicCoveragePercent}%", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            }

                            Text(
                                text = comp.diagnosticSummaryRu,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            val recId = comp.recommendedTopicId
                            val recTitle = comp.recommendedTopicTitle
                            if (!recId.isNullOrBlank() && !recTitle.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { onOpenRecommendedTopic(recId) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(46.dp)
                                        .testTag("profile_recommended_topic_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Закрыть пробел: $recTitle")
                                }
                            }
                        }
                    }
                }

                // Dual-Mode Radar Chart (4 Engineering Axes / Domain Mastery)
                item(key = "profile_radar", contentType = "radar") {
                    BlueprintCollapsibleCard(
                        title = "Радар компетенций и доменов",
                        subtitle = "4 инженерных оси и баланс знаний",
                        badgeText = "${uiState.competencyProfile.overallIndex}/100",
                        icon = Icons.Rounded.Radar,
                        initiallyExpanded = false,
                        testTag = "profile_radar_collapsible"
                    ) {
                        SkillRadarChart(
                            masteryList = uiState.domainMastery,
                            competencyProfile = uiState.competencyProfile
                        )
                    }
                }

                // Strong & Weak Topics Summary
                item(key = "profile_topics_analysis", contentType = "analysis") {
                    val strong = uiState.topicMastery.filter { it.health == com.example.model.TopicHealth.STRONG }
                    val weak = uiState.topicMastery.filter {
                        it.health == com.example.model.TopicHealth.WEAK || it.health == com.example.model.TopicHealth.REVIEW_DUE
                    }
                    BlueprintCollapsibleCard(
                        title = "Анализ тем",
                        subtitle = "Сильные зоны и темы к повторению",
                        badgeText = "✓${strong.size} • !${weak.size}",
                        icon = Icons.Rounded.Topic,
                        initiallyExpanded = false,
                        testTag = "profile_topics_collapsible"
                    ) {
                        Text(
                            text = "Сильные (${strong.size}): " +
                                if (strong.isEmpty()) "пока не зафиксированы"
                                else strong.joinToString { "${it.topic.shortLabel} (${it.accuracyPercent}%)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text(
                            text = "Повторить (${weak.size}): " +
                                if (weak.isEmpty()) "критичных пробелов нет"
                                else weak.joinToString { "${it.topic.shortLabel} (${it.accuracyPercent}%)" },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (weak.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                // Achievements
                item(key = "profile_achievements", contentType = "achievements") {
                    val unlockedCount = listOf(
                        profile.totalSolved >= 5,
                        profile.bestCombo >= 5,
                        profile.xp >= 500,
                        profile.streakDays >= 3
                    ).count { it }
                    BlueprintCollapsibleCard(
                        title = "Достижения",
                        subtitle = "Инженерные вехи смены",
                        badgeText = "$unlockedCount/4",
                        icon = Icons.Rounded.EmojiEvents,
                        initiallyExpanded = false,
                        testTag = "profile_achievements_collapsible"
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AchievementRow(
                                title = "Первый пакет в продакшне",
                                subtitle = "Решите первые 5 сетевых кейсов",
                                unlocked = profile.totalSolved >= 5,
                                icon = Icons.Rounded.Verified
                            )
                            AchievementRow(
                                title = "Zero Packet Loss",
                                subtitle = "Комбо x5 верных ответов подряд",
                                unlocked = profile.bestCombo >= 5,
                                icon = Icons.Rounded.Bolt
                            )
                            AchievementRow(
                                title = "Дежурный без даунтайма",
                                subtitle = "Наберите 500 XP в NetOps Arena",
                                unlocked = profile.xp >= 500,
                                icon = Icons.Rounded.EmojiEvents
                            )
                            AchievementRow(
                                title = "7-Day Uptime",
                                subtitle = "Занимайтесь 3+ дня подряд",
                                unlocked = profile.streakDays >= 3,
                                icon = Icons.Rounded.LocalFireDepartment
                            )
                        }
                    }
                }

                // Recent Sessions
                if (uiState.recentSessions.isNotEmpty()) {
                    item(key = "profile_recent_sessions", contentType = "recent_session") {
                        BlueprintCollapsibleCard(
                            title = "Последние смены",
                            subtitle = "История завершённых тренировок",
                            badgeText = "${uiState.recentSessions.size}",
                            icon = Icons.Rounded.History,
                            initiallyExpanded = false,
                            testTag = "profile_recent_collapsible"
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                uiState.recentSessions.take(6).forEach { s ->
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(s.domainLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Text(
                                                    text = "${s.modeName} • ${s.correctCount}/${s.totalCount} • ${s.durationSec}с",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                                            ) {
                                                Text(
                                                    text = "+${s.xpEarned} XP",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (s.xpEarned > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Configurable AI Cache Settings
                item(key = "profile_ai_cache", contentType = "ai_cache") {
                    BlueprintCollapsibleCard(
                        title = "Кеширование задач ИИ в базу",
                        subtitle = uiState.aiCachePrefs.cacheMode.titleRu,
                        badgeText = "В базе: ${uiState.aiCachedQuestionsCount}",
                        icon = Icons.Rounded.Storage,
                        accent = MaterialTheme.colorScheme.secondary,
                        initiallyExpanded = false,
                        testTag = "profile_ai_cache_collapsible"
                    ) {
                        AiCacheSettingsCard(
                            prefs = uiState.aiCachePrefs,
                            cachedCount = uiState.aiCachedQuestionsCount,
                            onUpdatePrefs = onSaveAiCachePrefs,
                            onClearCache = onClearAiCache
                        )
                    }
                }

                // Appearance & Material You 3
                item(key = "profile_appearance", contentType = "appearance") {
                    BlueprintCollapsibleCard(
                        title = "Оформление Material You 3",
                        subtitle = "Тема интерфейса и палитра обоев",
                        badgeText = if (uiState.isDarkTheme) "Тёмная" else "Светлая",
                        icon = Icons.Rounded.Palette,
                        initiallyExpanded = false,
                        testTag = "profile_appearance_collapsible"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Тёмная тема NOC", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = uiState.isDarkTheme,
                                onCheckedChange = { onToggleTheme() },
                                modifier = Modifier.testTag("profile_dark_theme_switch")
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Динамические цвета обоев", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = uiState.useDynamicColor,
                                onCheckedChange = onToggleDynamicColor,
                                modifier = Modifier.testTag("profile_dynamic_color_switch")
                            )
                        }
                    }
                }

                item(key = "profile_reset", contentType = "reset") {
                    OutlinedButton(
                        onClick = { showResetDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("reset_progress_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Сбросить локальный прогресс")
                    }
                }

                item(key = "profile_spacer", contentType = "spacer") { Spacer(Modifier.height(10.dp)) }
            }
        }
    }

    if (showEditCallsign) {
        var callsignInput by remember { mutableStateOf(profile.callsign) }
        AlertDialog(
            onDismissRequest = { showEditCallsign = false },
            title = { Text("Позывной инженера") },
            text = {
                OutlinedTextField(
                    value = callsignInput,
                    onValueChange = { callsignInput = it },
                    singleLine = true,
                    label = { Text("Callsign / Ник") }
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateCallsign(callsignInput)
                    showEditCallsign = false
                }) {
                    Text("Сохранить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditCallsign = false }) { Text("Отмена") }
            }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Сбросить статистику?") },
            text = { Text("Будут очищены XP, история смен и прогресс по темам. Личные заметки сохранятся.") },
            confirmButton = {
                Button(
                    onClick = {
                        onResetProgress()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Сбросить")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("Отмена") }
            }
        )
    }
}

@Composable
private fun ProfileStatBox(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AchievementRow(
    title: String,
    subtitle: String,
    unlocked: Boolean,
    icon: ImageVector
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = if (unlocked) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (unlocked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = if (unlocked) "OK" else "LOCK",
                style = MaterialTheme.typography.labelSmall,
                color = if (unlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
