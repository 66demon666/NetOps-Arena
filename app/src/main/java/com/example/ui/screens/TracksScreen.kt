package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CategoryInfo
import com.example.model.DomainMastery
import com.example.model.TopicHealth
import com.example.model.TopicMasteryState
import com.example.model.TopicNode
import com.example.ui.NetOpsUiState
import com.example.ui.components.BlueprintScreenHeader
import com.example.ui.components.BlueprintSectionHeader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TracksScreen(
    uiState: NetOpsUiState,
    onStartCategoryDrill: (String) -> Unit,
    onStartTopicQuiz: (String) -> Unit,
    onStartAiQuizForTopic: (String) -> Unit,
    onStartSmartDrill: () -> Unit,
    onLaunchLiveSimForTopic: (String) -> Unit,
    onOpenPacketLab: (String) -> Unit,
    onOpenTopicInManual: (String) -> Unit,
    onGenerateWithAi: (topicPrompt: String, categoryId: String, categoryTitle: String, createNewCategory: Boolean, tier: Int) -> Unit,
    onImportJson: (rawJson: String, fallbackCategoryId: String) -> Unit,
    onSaveTopic: (id: String, categoryId: String, tier: Int, titleRu: String, shortLabel: String, descriptionRu: String, linkedProtocolId: String?, sourcesRaw: String) -> Unit,
    onDeleteTopic: (topicId: String) -> Unit,
    onSaveCategory: (id: String, titleRu: String, shortCode: String, subtitleRu: String) -> Unit,
    onDeleteCategory: (categoryId: String) -> Unit,
    onClearStudioStatus: () -> Unit,
    onRestoreAllCurriculumBuiltIns: () -> Unit = {},
    onOpenQuizManager: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Topics Map, 1 = Categories
    var filterHealth by remember { mutableStateOf<TopicHealth?>(null) }
    var selectedTopic by remember { mutableStateOf<TopicMasteryState?>(null) }

    var showStudio by remember { mutableStateOf(false) }
    var studioEditingTopic by remember { mutableStateOf<TopicNode?>(null) }
    var studioEditingCategory by remember { mutableStateOf<CategoryInfo?>(null) }
    var studioInitialTab by remember { mutableIntStateOf(0) }

    val filteredTopics = remember(uiState.topicMastery, filterHealth) {
        if (filterHealth == null) uiState.topicMastery
        else uiState.topicMastery.filter { it.health == filterHealth }
    }
    val tier1 = remember(filteredTopics) { filteredTopics.filter { it.topic.tier == 1 } }
    val tier2 = remember(filteredTopics) { filteredTopics.filter { it.topic.tier == 2 } }
    val tier3 = remember(filteredTopics) { filteredTopics.filter { it.topic.tier == 3 } }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        BlueprintScreenHeader(
            eyebrow = "CURRICULUM • SM-2 RETENTION",
            title = "Карта компетенций",
            trailingActions = {
                OutlinedButton(
                    onClick = onOpenQuizManager,
                    modifier = Modifier.testTag("tracks_open_quiz_manager"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Quiz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Банк")
                }
                FilledTonalButton(
                    onClick = {
                        studioEditingTopic = null
                        studioEditingCategory = null
                        studioInitialTab = 0
                        showStudio = true
                    },
                    modifier = Modifier.testTag("open_track_studio_button"),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Тема")
                }
            }
        )

        // Clean Segmented Switcher
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedSection == 0,
                onClick = { selectedSection = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                label = { Text("Темы (${uiState.topicMastery.size})") }
            )
            SegmentedButton(
                selected = selectedSection == 1,
                onClick = { selectedSection = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                label = { Text("Категории (${uiState.domainMastery.size})") }
            )
        }

        val hiddenCurricCount = uiState.hiddenBuiltInTopicIds.size + uiState.hiddenBuiltInCategoryIds.size
        if (hiddenCurricCount > 0) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Скрыто стандартных элементов: $hiddenCurricCount",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onRestoreAllCurriculumBuiltIns,
                        modifier = Modifier.testTag("restore_curriculum_builtins_btn")
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Вернуть")
                    }
                }
            }
        }

        if (selectedSection == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = filterHealth == null,
                    onClick = { filterHealth = null },
                    label = { Text("Все") }
                )
                FilterChip(
                    selected = filterHealth == TopicHealth.WEAK,
                    onClick = { filterHealth = if (filterHealth == TopicHealth.WEAK) null else TopicHealth.WEAK },
                    label = { Text("Слабые (${uiState.weakTopicsCount})") }
                )
                FilterChip(
                    selected = filterHealth == TopicHealth.REVIEW_DUE,
                    onClick = { filterHealth = if (filterHealth == TopicHealth.REVIEW_DUE) null else TopicHealth.REVIEW_DUE },
                    label = { Text("Повтор (${uiState.reviewDueCount})") }
                )
                FilterChip(
                    selected = filterHealth == TopicHealth.STRONG,
                    onClick = { filterHealth = if (filterHealth == TopicHealth.STRONG) null else TopicHealth.STRONG },
                    label = { Text("Сильные (${uiState.strongTopicsCount})") }
                )
                FilterChip(
                    selected = filterHealth == TopicHealth.UNEXPLORED,
                    onClick = { filterHealth = if (filterHealth == TopicHealth.UNEXPLORED) null else TopicHealth.UNEXPLORED },
                    label = { Text("Новые") }
                )
            }

            Surface(
                onClick = onStartSmartDrill,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("smart_drill_button"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.AutoGraph,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Прокачать слабые и новые темы (${uiState.selectedDifficulty.badge})",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val comp = uiState.competencyProfile
                        if (comp.overallIndex > 0) {
                            Text(
                                text = "Индекс ${comp.overallIndex}/100 • SM-2 ${comp.retentionScorePercent}% • Охват ${comp.topicCoveragePercent}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (tier1.isNotEmpty()) {
                    item(key = "t1_hdr", contentType = "tier_hdr") { TierSectionHeader("УРОВЕНЬ 1 • ФУНДАМЕНТ") }
                    item(key = "t1_grid", contentType = "tier_grid") { TopicMapRow(topics = tier1, onSelect = { selectedTopic = it }) }
                }
                if (tier2.isNotEmpty()) {
                    item(key = "t2_hdr", contentType = "tier_hdr") { TierSectionHeader("УРОВЕНЬ 2 • NETOPS И ПРОДАКШН") }
                    item(key = "t2_grid", contentType = "tier_grid") { TopicMapRow(topics = tier2, onSelect = { selectedTopic = it }) }
                }
                if (tier3.isNotEmpty()) {
                    item(key = "t3_hdr", contentType = "tier_hdr") { TierSectionHeader("УРОВЕНЬ 3 • СОВРЕМЕННЫЙ СТЕК") }
                    item(key = "t3_grid", contentType = "tier_grid") { TopicMapRow(topics = tier3, onSelect = { selectedTopic = it }) }
                }
                item(key = "tracks_spacer", contentType = "spacer") { Spacer(Modifier.height(10.dp)) }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        studioEditingTopic = null
                        studioEditingCategory = null
                        studioInitialTab = 1
                        showStudio = true
                    }
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Новая категория")
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = uiState.domainMastery,
                    key = { it.category.id },
                    contentType = { "domain_row" }
                ) { mastery ->
                    DomainSummaryRow(
                        mastery = mastery,
                        onClick = { onStartCategoryDrill(mastery.category.id) },
                        onEditClick = {
                            studioEditingTopic = null
                            studioEditingCategory = mastery.category
                            studioInitialTab = 1
                            showStudio = true
                        }
                    )
                }
                item(key = "cats_spacer", contentType = "spacer") { Spacer(Modifier.height(10.dp)) }
            }
        }
    }

    selectedTopic?.let { topicState ->
        val hasManualArticle = remember(uiState.manualArticles, topicState.topic.id) {
            uiState.manualArticles.any { it.topicId == topicState.topic.id }
        }
        ModalBottomSheet(
            onDismissRequest = { selectedTopic = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            TopicDetailSheetContent(
                state = topicState,
                hasManualArticle = hasManualArticle,
                onStartQuiz = {
                    selectedTopic = null
                    onStartTopicQuiz(topicState.topic.id)
                },
                onStartAiQuiz = {
                    selectedTopic = null
                    onStartAiQuizForTopic(topicState.topic.titleRu)
                },
                onOpenManual = {
                    selectedTopic = null
                    onOpenTopicInManual(topicState.topic.id)
                },
                onLaunchPacketLab = { protoId ->
                    selectedTopic = null
                    onOpenPacketLab(protoId)
                },
                onLaunchLiveSim = {
                    selectedTopic = null
                    onLaunchLiveSimForTopic(topicState.topic.titleRu)
                },
                onEditTopic = {
                    selectedTopic = null
                    studioEditingTopic = topicState.topic
                    studioEditingCategory = null
                    studioInitialTab = 1
                    showStudio = true
                }
            )
        }
    }

    if (showStudio) {
        TrackStudioSheet(
            uiState = uiState,
            editingTopic = studioEditingTopic,
            editingCategory = studioEditingCategory,
            initialTab = studioInitialTab,
            onDismiss = { showStudio = false },
            onGenerateWithAi = onGenerateWithAi,
            onImportJson = onImportJson,
            onSaveTopic = onSaveTopic,
            onDeleteTopic = onDeleteTopic,
            onSaveCategory = onSaveCategory,
            onDeleteCategory = onDeleteCategory,
            onClearStatus = onClearStudioStatus
        )
    }
}

@Composable
private fun TierSectionHeader(title: String) {
    val code = when {
        title.contains("1") -> "T-01"
        title.contains("2") -> "T-02"
        else -> "T-03"
    }
    BlueprintSectionHeader(
        indexTag = code,
        title = title,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun TopicMapRow(
    topics: List<TopicMasteryState>,
    onSelect: (TopicMasteryState) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        topics.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                pair.forEach { state ->
                    TopicMapNodeCard(
                        state = state,
                        onClick = { onSelect(state) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TopicMapNodeCard(
    state: TopicMasteryState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusColor = when (state.health) {
        TopicHealth.STRONG -> MaterialTheme.colorScheme.secondary
        TopicHealth.WEAK -> MaterialTheme.colorScheme.error
        TopicHealth.REVIEW_DUE -> MaterialTheme.colorScheme.tertiary
        TopicHealth.UNEXPLORED -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusIcon = when (state.health) {
        TopicHealth.STRONG -> Icons.Rounded.CheckCircle
        TopicHealth.WEAK -> Icons.Rounded.ErrorOutline
        TopicHealth.REVIEW_DUE -> Icons.Rounded.Refresh
        TopicHealth.UNEXPLORED -> Icons.Rounded.Explore
    }

    Surface(
        onClick = onClick,
        modifier = modifier.testTag("topic_node_${state.topic.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (state.topic.isCustom) "${state.topic.categoryShortCode} • AI" else state.topic.categoryShortCode,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Icon(
                    imageVector = statusIcon,
                    contentDescription = state.health.labelRu,
                    tint = statusColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.topic.titleRu,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (state.attempts > 0) "${state.accuracyPercent}% • ${state.masteredQuestions}/${state.totalQuestions}"
                else "Кейсов: ${state.totalQuestions}",
                style = MaterialTheme.typography.labelSmall,
                color = if (state.attempts > 0) statusColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun TopicDetailSheetContent(
    state: TopicMasteryState,
    hasManualArticle: Boolean,
    onStartQuiz: () -> Unit,
    onStartAiQuiz: () -> Unit,
    onOpenManual: () -> Unit,
    onLaunchPacketLab: (String) -> Unit,
    onLaunchLiveSim: () -> Unit,
    onEditTopic: () -> Unit
) {
    val statusColor = when (state.health) {
        TopicHealth.STRONG -> MaterialTheme.colorScheme.secondary
        TopicHealth.WEAK -> MaterialTheme.colorScheme.error
        TopicHealth.REVIEW_DUE -> MaterialTheme.colorScheme.tertiary
        TopicHealth.UNEXPLORED -> MaterialTheme.colorScheme.primary
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${state.health.labelRu} • ${state.topic.categoryTitle}",
                style = MaterialTheme.typography.labelMedium,
                color = statusColor
            )
            IconButton(
                onClick = onEditTopic,
                modifier = Modifier.testTag("sheet_edit_topic_button")
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = "Редактировать тему")
            }
        }

        Text(text = state.topic.titleRu, style = MaterialTheme.typography.headlineSmall)
        Text(text = state.topic.descriptionRu, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Button(
            onClick = onStartQuiz,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("sheet_start_topic_quiz"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Пройти практику (${state.totalQuestions})", fontWeight = FontWeight.Bold)
        }

        OutlinedButton(
            onClick = onStartAiQuiz,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .testTag("sheet_start_ai_quiz"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Quiz, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(8.dp))
            Text("AI Квиз по теме (x1.5 XP)")
        }

        if (hasManualArticle) {
            OutlinedButton(
                onClick = onOpenManual,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .testTag("sheet_open_manual"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("Справка и первоисточники")
            }
        }

        state.topic.linkedProtocolId?.let { protoId ->
            OutlinedButton(
                onClick = { onLaunchPacketLab(protoId) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .testTag("sheet_open_packet_lab"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                Spacer(Modifier.width(8.dp))
                Text("Wire Lab: биты пакета")
            }
        }

        OutlinedButton(
            onClick = onLaunchLiveSim,
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .testTag("sheet_launch_live_sim"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Сбой в Живой сети")
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DomainSummaryRow(
    mastery: DomainMastery,
    onClick: () -> Unit,
    onEditClick: () -> Unit
) {
    val percent = (mastery.masteryRatio * 100).toInt()
    val accent = if (mastery.needsReviewCount > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("track_card_${mastery.category.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(mastery.category.titleRu, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (mastery.totalAttempts > 0) {
                            "${mastery.masteredCount}/${mastery.totalQuestions} кейсов • Точность ${mastery.accuracyPercent}% • SM-2 ${mastery.retentionPercent}% • L3: ${mastery.l3SolvedCount}"
                        } else {
                            "${mastery.masteredCount}/${mastery.totalQuestions} кейсов • Пока не изучено"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("$percent%", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent)
                    IconButton(onClick = onEditClick, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Изменить", modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { mastery.masteryRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = accent,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                strokeCap = StrokeCap.Round
            )
        }
    }
}
