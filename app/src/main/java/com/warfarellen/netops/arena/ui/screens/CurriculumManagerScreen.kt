package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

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
import androidx.compose.material.icons.rounded.DeleteOutline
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
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.Specialization
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.coach.CoachState
import com.warfarellen.netops.arena.ui.components.BusySpinner
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.MonoBadge
import com.warfarellen.netops.arena.ui.components.PlainCard
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.TopicDeleteDialog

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
    val hiddenTopics = uiState.deletedTopics
    var deleting by remember { mutableStateOf<TopicNode?>(null) }
    deleting?.let { t -> TopicDeleteDialog(t.titleRu, onDismiss = { deleting = null }, onDelete = { onHideTopic(t) }) }
    val taskCountByTopic = remember(uiState.allEditableQuestions) { uiState.allEditableQuestions.groupingBy { it.topicId }.eachCount() }
    val lessonTopics = remember(uiState.manualArticles) { uiState.manualArticles.mapNotNull { it.topicId }.toSet() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            ScreenTopBar(
                title = stringResource(R.string.curriculum_manager_uchebnyy_plan),
                subtitle = stringResource(R.string.curriculum_manager_specializaciya_temy_uroki_i),
                onBack = onBack,
                backTag = "curriculum_back",
                actions = { com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.CURRICULUM) }
            )
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.testTag("curriculum_manager")
            ) {
                item(key = "spec") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(
                            title = stringResource(R.string.curriculum_manager_specializaciya),
                            caption = stringResource(R.string.curriculum_manager_zadaet_osnovnoy_trek_plan)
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
                        SectionTitle(title = stringResource(R.string.curriculum_manager_popolnit_plan))
                        ListGroup {
                            ListRow(stringResource(R.string.curriculum_manager_kurs_po_teme_s), subtitle = stringResource(R.string.curriculum_manager_tema_urok_so_istochnikami), icon = Icons.Rounded.AutoAwesome, tag = "curriculum_ai_course", trailing = if (uiState.isGeneratingCurriculum) ({ BusySpinner() }) else null, onClick = onGenerateCourse)
                            ListDivider()
                            ListRow(stringResource(R.string.curriculum_manager_novaya_tema_vruchnuyu), subtitle = if (coach.autoTasksWithLessons && uiState.aiConfig.isConfigured) stringResource(R.string.curriculum_manager_ii_sam_dopishet_urok) else stringResource(R.string.curriculum_manager_urok_i_zadachi_dobavite), icon = Icons.Rounded.Add, tag = "curriculum_add_topic", onClick = { onAddTopic(null) })
                            ListDivider()
                            ListRow(stringResource(R.string.curriculum_manager_novaya_kategoriya), subtitle = stringResource(R.string.curriculum_manager_svoya_oblast_naprimer_wi), icon = Icons.Rounded.Add, tag = "curriculum_add_category", onClick = onAddCategory)
                            ListDivider()
                            ListRow(stringResource(R.string.curriculum_manager_import_json), subtitle = stringResource(R.string.curriculum_manager_paket_temy_ot_kolleg), icon = Icons.Rounded.DataObject, onClick = onImportJson)
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(stringResource(R.string.curriculum_manager_avtonapolnenie_s_ii), style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        stringResource(R.string.curriculum_manager_novaya_tema_poluchaet_urok),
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
                        title = stringResource(R.string.curriculum_manager_kategorii_i_temy),
                        caption = if (coach.specialization != Specialization.GENERALIST)
                            stringResource(R.string.curriculum_manager_pereklyuchatel_u_kategorii_vklyuchaet, coach.specialization.titleRu)
                        else stringResource(R.string.curriculum_manager_temy_bez_uroka_ili)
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
                            onHideTopic = { deleting = it },
                            onTopicHistory = onTopicHistory,
                            onOpenTopic = onOpenTopic,
                            onFillTopicWithAi = onFillTopicWithAi,
                            topicGen = coach.topicGen
                        )
                    }
                }

                if (hiddenTopics.isNotEmpty() || uiState.hiddenBuiltInCategoryIds.isNotEmpty()) {
                    item(key = "hidden") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionTitle(
                                title = stringResource(R.string.curriculum_manager_skrytye),
                                caption = stringResource(R.string.curriculum_manager_standartnye_temy_i_kategorii),
                                actionLabel = stringResource(R.string.curriculum_manager_vernut_vse),
                                actionTag = "curriculum_restore_all",
                                onAction = onRestoreAll
                            )
                            ListGroup {
                                hiddenTopics.forEachIndexed { i, tp ->
                                    if (i > 0) ListDivider(inset = 16.dp)
                                    ListRow(
                                        title = tp.title,
                                        subtitle = tp.categoryTitle,
                                        showChevron = false,
                                        trailing = {
                                            TextButton(onClick = { onRestoreTopic(tp.id) }, modifier = Modifier.testTag("restore_topic_${tp.id}")) {
                                                Icon(Icons.Rounded.Restore, null, Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(stringResource(R.string.curriculum_manager_vernut))
                                            }
                                        }
                                    )
                                }
                                if (uiState.hiddenBuiltInCategoryIds.isNotEmpty()) {
                                    ListRow(
                                        title = stringResource(R.string.curriculum_manager_skryto_kategoriy, uiState.hiddenBuiltInCategoryIds.size),
                                        subtitle = stringResource(R.string.curriculum_manager_vernutsya_po_vernut_vse),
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
    onFillTopicWithAi: (String) -> Unit,
    topicGen: com.warfarellen.netops.arena.ui.coach.TopicGenUiState
) {
    var expanded by remember { mutableStateOf(inSpec) }
    PlainCard(accent = if (inSpec) MaterialTheme.colorScheme.primary else null, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(category.titleRu, style = MaterialTheme.typography.titleSmall)
                    if (inSpec) {
                        Spacer(Modifier.width(6.dp))
                        MonoBadge(text = stringResource(R.string.curriculum_manager_moy_trek))
                    }
                }
                Text(
                    stringResource(R.string.curriculum_manager_tem, category.shortCode, topics.size) + if (category.isCustom) stringResource(R.string.curriculum_manager_svoya) else "",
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
            IconButton(onClick = onEditCategory) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.curriculum_manager_izmenit_kategoriyu)) }
            IconButton(onClick = onHideCategory, modifier = Modifier.testTag("hide_category_${category.id}")) {
                Icon(Icons.Rounded.VisibilityOff, contentDescription = if (category.isCustom) stringResource(R.string.curriculum_manager_udalit_kategoriyu) else stringResource(R.string.curriculum_manager_skryt_kategoriyu))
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
                                    (if (hasLesson) stringResource(R.string.curriculum_manager_urok_est) else stringResource(R.string.curriculum_manager_net_uroka)) + stringResource(R.string.curriculum_manager_zadach, tasks),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (hasLesson && tasks >= 3) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                    textDecoration = TextDecoration.None
                                )
                            }
                            topicGen.message?.takeIf { topicGen.topicId == tp.id }?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (topicGen.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        val filling = topicGen.isRunning && topicGen.topicId == tp.id
                        if (filling) {
                            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { BusySpinner(size = 22.dp) }
                        } else if (aiConfigured && (!hasLesson || tasks < 3)) {
                            IconButton(onClick = { onFillTopicWithAi(tp.id) }, enabled = !topicGen.isRunning, modifier = Modifier.testTag("fill_topic_${tp.id}")) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = stringResource(R.string.curriculum_manager_napolnit_s_ii), tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                        IconButton(onClick = { onEditTopic(tp) }) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.curriculum_manager_izmenit_temu)) }
                        IconButton(onClick = { onTopicHistory(tp) }) { Icon(Icons.Rounded.History, contentDescription = stringResource(R.string.curriculum_manager_istoriya)) }
                        IconButton(onClick = { onHideTopic(tp) }, modifier = Modifier.testTag("hide_topic_${tp.id}")) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.curriculum_manager_udalit_temu))
                        }
                    }
                }
            }
            TextButton(onClick = onAddTopic) {
                Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.curriculum_manager_tema_v, category.titleRu))
            }
        }
    }
}
