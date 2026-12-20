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
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.FilledTonalIconButton
import com.example.ui.components.ChipStrip
import com.example.ui.components.InfoNote
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.MonoBadge
import com.example.ui.components.SectionTitle
import com.example.ui.components.TabRootHeader
import com.example.ui.components.gutter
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
    modifier: Modifier = Modifier,
    /** v3: topic taps open the full topic page instead of the quick sheet. */
    onOpenTopic: ((String) -> Unit)? = null,
    showHeader: Boolean = true,
    specialization: com.example.model.Specialization = com.example.model.Specialization.GENERALIST,
    trackCategoryIds: Set<String> = emptySet()
) {
    var onlyTrack by remember(specialization) { mutableStateOf(specialization != com.example.model.Specialization.GENERALIST) }
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Topics Map, 1 = Categories
    var filterHealth by remember { mutableStateOf<TopicHealth?>(null) }
    var selectedTopic by remember { mutableStateOf<TopicMasteryState?>(null) }

    var showStudio by remember { mutableStateOf(false) }
    var studioEditingTopic by remember { mutableStateOf<TopicNode?>(null) }
    var studioEditingCategory by remember { mutableStateOf<CategoryInfo?>(null) }
    var studioInitialTab by remember { mutableIntStateOf(0) }

    val filteredTopics = remember(uiState.topicMastery, filterHealth, onlyTrack, trackCategoryIds) {
        uiState.topicMastery
            .filter { filterHealth == null || it.health == filterHealth }
            .filter { !onlyTrack || it.topic.categoryId in trackCategoryIds }
    }
    val tier1 = remember(filteredTopics) { filteredTopics.filter { it.topic.tier == 1 } }
    val tier2 = remember(filteredTopics) { filteredTopics.filter { it.topic.tier == 2 } }
    val tier3 = remember(filteredTopics) { filteredTopics.filter { it.topic.tier == 3 } }

    val hiddenCurricCount = uiState.hiddenBuiltInTopicIds.size + uiState.hiddenBuiltInCategoryIds.size

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showHeader) item(key = "tracks_header", contentType = "header") {
            TabRootHeader(
                eyebrow = "Учебный план • SM-2",
                title = "Карта компетенций",
                actions = {
                    IconButton(
                        onClick = onOpenQuizManager,
                        modifier = Modifier.testTag("tracks_open_quiz_manager")
                    ) {
                        Icon(Icons.Rounded.Quiz, contentDescription = "Банк задач")
                    }
                    FilledTonalIconButton(
                        onClick = {
                            studioEditingTopic = null
                            studioEditingCategory = null
                            studioInitialTab = 0
                            showStudio = true
                        },
                        modifier = Modifier.testTag("open_track_studio_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Новая тема")
                    }
                }
            )
        }

        item(key = "tracks_switch", contentType = "switch") {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.gutter().fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedSection == 0,
                    onClick = { selectedSection = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    icon = {},
                    label = { Text("Темы · ${uiState.topicMastery.size}") }
                )
                SegmentedButton(
                    selected = selectedSection == 1,
                    onClick = { selectedSection = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = {},
                    label = { Text("Категории · ${uiState.domainMastery.size}") }
                )
            }
        }

        if (hiddenCurricCount > 0) {
            item(key = "tracks_hidden", contentType = "note") {
                InfoNote(
                    text = "Скрыто стандартных элементов: $hiddenCurricCount",
                    icon = Icons.Rounded.Restore,
                    accent = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.gutter(),
                    trailing = {
                        TextButton(
                            onClick = onRestoreAllCurriculumBuiltIns,
                            modifier = Modifier.testTag("restore_curriculum_builtins_btn")
                        ) { Text("Вернуть") }
                    }
                )
            }
        }

        if (selectedSection == 0) {
            item(key = "tracks_drill", contentType = "drill") {
                val comp = uiState.competencyProfile
                InfoNote(
                    text = "Прокачать слабые и новые темы • ${uiState.selectedDifficulty.badge}" +
                        if (comp.overallIndex > 0) "\nИндекс ${comp.overallIndex}/100 • SM-2 ${comp.retentionScorePercent}% • охват ${comp.topicCoveragePercent}%" else "",
                    icon = Icons.Rounded.AutoGraph,
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = onStartSmartDrill,
                    trailing = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    modifier = Modifier
                        .gutter()
                        .testTag("smart_drill_button")
                )
            }
            item(key = "tracks_filters", contentType = "filters") {
                ChipStrip {
                    if (specialization != com.example.model.Specialization.GENERALIST) {
                        item {
                            FilterChip(
                                selected = onlyTrack,
                                onClick = { onlyTrack = !onlyTrack },
                                label = { Text("Мой трек: ${specialization.titleRu}") },
                                modifier = Modifier.testTag("tracks_only_my_track")
                            )
                        }
                    }
                    item {
                        FilterChip(
                            selected = filterHealth == null,
                            onClick = { filterHealth = null },
                            label = { Text("Все") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = filterHealth == TopicHealth.WEAK,
                            onClick = { filterHealth = if (filterHealth == TopicHealth.WEAK) null else TopicHealth.WEAK },
                            label = { Text("Слабые · ${uiState.weakTopicsCount}") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = filterHealth == TopicHealth.REVIEW_DUE,
                            onClick = { filterHealth = if (filterHealth == TopicHealth.REVIEW_DUE) null else TopicHealth.REVIEW_DUE },
                            label = { Text("Повтор · ${uiState.reviewDueCount}") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = filterHealth == TopicHealth.STRONG,
                            onClick = { filterHealth = if (filterHealth == TopicHealth.STRONG) null else TopicHealth.STRONG },
                            label = { Text("Сильные · ${uiState.strongTopicsCount}") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = filterHealth == TopicHealth.UNEXPLORED,
                            onClick = { filterHealth = if (filterHealth == TopicHealth.UNEXPLORED) null else TopicHealth.UNEXPLORED },
                            label = { Text("Новые") }
                        )
                    }
                }
            }
            listOf(
                Triple(1, "Уровень 1 • Фундамент", tier1),
                Triple(2, "Уровень 2 • NetOps и продакшн", tier2),
                Triple(3, "Уровень 3 • Современный стек", tier3)
            ).forEach { (tier, title, topics) ->
                if (topics.isNotEmpty()) {
                    item(key = "t${tier}_group", contentType = "tier_group") {
                        Column(modifier = Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle(title = title, caption = "Тем: ${topics.size}")
                            ListGroup {
                                topics.forEachIndexed { i, state ->
                                    if (i > 0) ListDivider(inset = 16.dp)
                                    TopicListRow(
                                        state = state,
                                        onClick = { if (onOpenTopic != null) onOpenTopic(state.topic.id) else selectedTopic = state }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (filteredTopics.isEmpty()) {
                item(key = "tracks_empty", contentType = "empty") {
                    Text(
                        text = "Нет тем с таким статусом",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.gutter()
                    )
                }
            }
        } else {
            item(key = "cats_add", contentType = "action") {
                SectionTitle(
                    title = "Категории",
                    caption = "Нажмите, чтобы начать тренировку по категории",
                    actionLabel = "+ Новая",
                    onAction = {
                        studioEditingTopic = null
                        studioEditingCategory = null
                        studioInitialTab = 1
                        showStudio = true
                    },
                    modifier = Modifier.gutter()
                )
            }
            items(
                items = uiState.domainMastery,
                key = { it.category.id },
                contentType = { "domain_row" }
            ) { mastery ->
                Box(Modifier.gutter()) {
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
private fun TopicListRow(
    state: TopicMasteryState,
    onClick: () -> Unit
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
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("topic_node_${state.topic.id}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoBadge(
                        text = if (state.topic.isCustom) "${state.topic.categoryShortCode} • AI" else state.topic.categoryShortCode,
                        accent = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = state.health.labelRu,
                        style = MaterialTheme.typography.bodySmall,
                        color = statusColor
                    )
                }
                Text(
                    text = state.topic.titleRu,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (state.attempts > 0) {
                    LinearProgressIndicator(
                        progress = { (state.masteredQuestions.toFloat() / state.totalQuestions.coerceAtLeast(1)).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(99.dp)),
                        color = statusColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (state.attempts > 0) "${state.accuracyPercent}%" else "${state.totalQuestions}",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (state.attempts > 0) statusColor else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (state.attempts > 0) "${state.masteredQuestions}/${state.totalQuestions}" else "кейсов",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
