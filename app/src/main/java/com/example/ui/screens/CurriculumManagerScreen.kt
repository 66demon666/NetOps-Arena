package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.data.content.TopicMapBank
import com.example.model.CategoryInfo
import com.example.model.Specialization
import com.example.model.TopicNode
import com.example.ui.NetOpsUiState
import com.example.ui.coach.CoachState
import com.example.ui.components.ListDivider
import com.example.ui.components.ListGroup
import com.example.ui.components.ListRow
import com.example.ui.components.MonoBadge
import com.example.ui.components.PlainCard
import com.example.ui.components.ScreenTopBar
import com.example.ui.components.SectionTitle

/**
 * Curriculum management: specialisation (main track), automatic AI filling of new topics, and full
 * control over categories and topics (add / edit / hide / restore / history / AI generation / JSON import).
 */
@Composable
fun CurriculumManagerScreen(
    uiState: NetOpsUiState,
    coach: CoachState,
    onBack: () -> Unit,
    onSetSpecialization: (Specialization) -> Unit,
    onSetAutoFill: (Boolean) -> Unit,
    onAddTopic: (CategoryInfo?) -> Unit,
    onAddCategory: () -> Unit,
    onGenerateCourse: () -> Unit,
    onImportJson: () -> Unit,
    onEditTopic: (TopicNode) -> Unit,
    onEditCategory: (CategoryInfo) -> Unit,
    onHideTopic: (TopicNode) -> Unit,
    onHideCategory: (CategoryInfo) -> Unit,
    onSetCategoryInTrack: (categoryId: String, inTrack: Boolean) -> Unit = { _, _ -> },
    onRestoreTopic: (String) -> Unit,
    onRestoreAll: () -> Unit,
    onTopicHistory: (TopicNode) -> Unit,
    onOpenTopic: (String) -> Unit,
    onFillTopicWithAi: (String) -> Unit
) {
    BackHandler { onBack() }
    val topicsByCategory = remember(uiState.topicMastery) { uiState.topicMastery.groupBy { it.topic.categoryId } }
    val hiddenTopics = remember(uiState.hiddenBuiltInTopicIds) {
        uiState.hiddenBuiltInTopicIds.mapNotNull { TopicMapBank.findTopic(it) }
    }
    val taskCountByTopic = remember(uiState.allEditableQuestions) { uiState.allEditableQuestions.groupingBy { it.topicId }.eachCount() }
    val lessonTopics = remember(uiState.manualArticles) { uiState.manualArticles.mapNotNull { it.topicId }.toSet() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            ScreenTopBar(
                title = "Учебный план",
                subtitle = "Специализация, темы, уроки и задачи",
                onBack = onBack,
                backTag = "curriculum_back"
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.testTag("curriculum_manager")
            ) {
                item(key = "spec") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(
                            title = "Специализация",
                            caption = "Задаёт основной трек: план дня, подбор задач и ассистент тянутся к этим областям. Кругозор специально предлагает остальное."
                        )
                        ListGroup {
                            Specialization.entries.forEachIndexed { i, spec ->
                                if (i > 0) ListDivider(inset = 56.dp)
                                Surface(
                                    onClick = { onSetSpecialization(spec) },
                                    color = androidx.compose.ui.graphics.Color.Transparent,
                                    modifier = Modifier.testTag("spec_${spec.name}")
                                ) {
                                    Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(selected = coach.specialization == spec, onClick = { onSetSpecialization(spec) })
                                        Column(Modifier.weight(1f)) {
                                            Text(spec.titleRu, style = MaterialTheme.typography.titleSmall)
                                            Text(spec.descriptionRu, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(title = "Пополнить план")
                        ListGroup {
                            ListRow("Курс по теме с ИИ", subtitle = "Тема + урок со источниками + задачи одним пакетом", icon = Icons.Rounded.AutoAwesome, tag = "curriculum_ai_course", onClick = onGenerateCourse)
                            ListDivider()
                            ListRow("Новая тема вручную", subtitle = if (coach.autoTasksWithLessons && uiState.aiConfig.isConfigured) "ИИ сам допишет урок и задачи" else "Урок и задачи добавите позже", icon = Icons.Rounded.Add, tag = "curriculum_add_topic", onClick = { onAddTopic(null) })
                            ListDivider()
                            ListRow("Новая категория", subtitle = "Своя область: например, Wi-Fi или автоматизация", icon = Icons.Rounded.Add, tag = "curriculum_add_category", onClick = onAddCategory)
                            ListDivider()
                            ListRow("Импорт JSON", subtitle = "Пакет темы от коллег или из другого ИИ", icon = Icons.Rounded.DataObject, onClick = onImportJson)
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("Автонаполнение с ИИ", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "Новая тема получает урок и задачи, новый урок — задачи по нему",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = coach.autoTasksWithLessons,
                                    onCheckedChange = onSetAutoFill,
                                    modifier = Modifier.testTag("curriculum_autofill")
                                )
                            }
                        }
                    }
                }

                item(key = "cats_title") {
                    SectionTitle(
                        title = "Категории и темы",
                        caption = if (coach.specialization != Specialization.GENERALIST)
                            "Переключатель у категории включает её в трек «${coach.specialization.titleRu}». Новые категории от ИИ попадают в трек автоматически."
                        else "Темы без урока или задач помечены — их можно наполнить с ИИ"
                    )
                }
                uiState.categories.forEach { cat ->
                    item(key = "cat_${cat.id}") {
                        CategoryBlock(
                            category = cat,
                            inSpec = coach.specialization != Specialization.GENERALIST && cat.id in coach.trackCategoryIds,
                            showTrackToggle = coach.specialization != Specialization.GENERALIST,
                            onToggleTrack = { inTrack -> onSetCategoryInTrack(cat.id, inTrack) },
                            topics = topicsByCategory[cat.id].orEmpty().map { it.topic },
                            taskCount = taskCountByTopic,
                            lessonTopics = lessonTopics,
                            aiConfigured = uiState.aiConfig.isConfigured,
                            onAddTopic = { onAddTopic(cat) },
                            onEditCategory = { onEditCategory(cat) },
                            onHideCategory = { onHideCategory(cat) },
                            onEditTopic = onEditTopic,
                            onHideTopic = onHideTopic,
                            onTopicHistory = onTopicHistory,
                            onOpenTopic = onOpenTopic,
                            onFillTopicWithAi = onFillTopicWithAi
                        )
                    }
                }

                if (hiddenTopics.isNotEmpty() || uiState.hiddenBuiltInCategoryIds.isNotEmpty()) {
                    item(key = "hidden") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle(
                                title = "Скрытые",
                                caption = "Стандартные темы и категории, убранные из плана",
                                actionLabel = "Вернуть всё",
                                actionTag = "curriculum_restore_all",
                                onAction = onRestoreAll
                            )
                            ListGroup {
                                hiddenTopics.forEachIndexed { i, tp ->
                                    if (i > 0) ListDivider(inset = 16.dp)
                                    ListRow(
                                        title = tp.titleRu,
                                        subtitle = tp.categoryTitle,
                                        showChevron = false,
                                        trailing = {
                                            TextButton(onClick = { onRestoreTopic(tp.id) }) {
                                                Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Вернуть")
                                            }
                                        }
                                    )
                                }
                                if (uiState.hiddenBuiltInCategoryIds.isNotEmpty()) {
                                    ListRow(
                                        title = "Скрыто категорий: ${uiState.hiddenBuiltInCategoryIds.size}",
                                        subtitle = "Вернутся по «Вернуть всё»",
                                        showChevron = false
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "end") { Spacer(Modifier.size(24.dp)) }
            }
        }
    }
}

@Composable
private fun CategoryBlock(
    category: CategoryInfo,
    inSpec: Boolean,
    showTrackToggle: Boolean,
    onToggleTrack: (Boolean) -> Unit,
    topics: List<TopicNode>,
    taskCount: Map<String, Int>,
    lessonTopics: Set<String>,
    aiConfigured: Boolean,
    onAddTopic: () -> Unit,
    onEditCategory: () -> Unit,
    onHideCategory: () -> Unit,
    onEditTopic: (TopicNode) -> Unit,
    onHideTopic: (TopicNode) -> Unit,
    onTopicHistory: (TopicNode) -> Unit,
    onOpenTopic: (String) -> Unit,
    onFillTopicWithAi: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(inSpec) }
    PlainCard(accent = if (inSpec) MaterialTheme.colorScheme.primary else null, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(category.titleRu, style = MaterialTheme.typography.titleSmall)
                    if (inSpec) {
                        Spacer(Modifier.width(6.dp))
                        MonoBadge(text = "мой трек")
                    }
                }
                Text(
                    "${category.shortCode} • тем: ${topics.size}" + if (category.isCustom) " • своя" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (showTrackToggle) {
                Switch(
                    checked = inSpec,
                    onCheckedChange = onToggleTrack,
                    modifier = Modifier.testTag("track_toggle_${category.id}")
                )
            }
            IconButton(onClick = onEditCategory) { Icon(Icons.Rounded.Edit, contentDescription = "Изменить категорию") }
            IconButton(onClick = onHideCategory, modifier = Modifier.testTag("hide_category_${category.id}")) {
                Icon(Icons.Rounded.VisibilityOff, contentDescription = if (category.isCustom) "Удалить категорию" else "Скрыть категорию")
            }
            IconButton(onClick = { expanded = !expanded }) {
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null)
            }
        }
        if (expanded) {
            topics.sortedWith(compareBy({ it.tier }, { it.titleRu })).forEach { tp ->
                val tasks = taskCount[tp.id] ?: 0
                val hasLesson = tp.id in lessonTopics
                Column(Modifier.fillMaxWidth().testTag("curriculum_topic_${tp.id}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier
                                .weight(1f)
                                .padding(vertical = 6.dp)
                        ) {
                            TextButton(onClick = { onOpenTopic(tp.id) }, contentPadding = PaddingValues(0.dp)) {
                                Text("${tp.tier}. ${tp.titleRu}", style = MaterialTheme.typography.bodyLarge)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (hasLesson) Icons.Rounded.CheckCircle else Icons.Rounded.VisibilityOff,
                                    null, Modifier.size(14.dp),
                                    tint = if (hasLesson) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    (if (hasLesson) "урок есть" else "нет урока") + " • задач: $tasks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasLesson && tasks >= 3) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                    textDecoration = TextDecoration.None
                                )
                            }
                        }
                        if (aiConfigured && (!hasLesson || tasks < 3)) {
                            IconButton(onClick = { onFillTopicWithAi(tp.id) }, modifier = Modifier.testTag("fill_topic_${tp.id}")) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = "Наполнить с ИИ", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = { onEditTopic(tp) }) { Icon(Icons.Rounded.Edit, contentDescription = "Изменить тему") }
                        IconButton(onClick = { onTopicHistory(tp) }) { Icon(Icons.Rounded.History, contentDescription = "История") }
                        IconButton(onClick = { onHideTopic(tp) }, modifier = Modifier.testTag("hide_topic_${tp.id}")) {
                            Icon(Icons.Rounded.VisibilityOff, contentDescription = if (tp.isCustom) "Удалить тему" else "Скрыть тему")
                        }
                    }
                }
            }
            TextButton(onClick = onAddTopic) {
                Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Тема в «${category.titleRu}»")
            }
        }
    }
}
