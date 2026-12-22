package com.warfarellen.netops.arena.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Schema
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.components.AiCacheSettingsCard
import com.warfarellen.netops.arena.ui.components.ListDivider
import com.warfarellen.netops.arena.ui.components.ListGroup
import com.warfarellen.netops.arena.ui.components.ListRow
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.components.SectionTitle
import com.warfarellen.netops.arena.ui.components.gutter

/**
 * Workshop: a standalone section for managing learning materials. Everything that creates or edits
 * content (tasks, lessons and reference, topologies, AI cache and connection) is reachable from here.
 */
@Composable
fun WorkshopScreen(
    uiState: NetOpsUiState,
    onClose: () -> Unit,
    onOpenQuestionBank: () -> Unit,
    onOpenCurriculum: () -> Unit,
    onOpenStudio: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onSaveAiCachePrefs: (com.warfarellen.netops.arena.data.ai.AiCachePrefs) -> Unit,
    onClearAiCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onClose() }
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    Surface(modifier.testTag("workshop_screen"), color = MaterialTheme.colorScheme.background) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
            ScreenTopBar(
                title = stringResource(R.string.workshop_title),
                subtitle = stringResource(R.string.workshop_page_subtitle),
                onBack = onClose,
                backTag = "workshop_back"
            )
            LazyColumn(
                contentPadding = PaddingValues(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "materials") {
                    androidx.compose.foundation.layout.Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(stringResource(R.string.workshop_materials_title), caption = stringResource(R.string.workshop_materials_caption))
                        ListGroup {
                            ListRow(
                                stringResource(R.string.workshop_tasks_title),
                                subtitle = stringResource(R.string.workshop_tasks_sub, uiState.allEditableQuestions.size),
                                icon = Icons.Rounded.EditNote, accent = primary,
                                tag = "workshop_tasks", onClick = onOpenQuestionBank
                            )
                            ListDivider()
                            ListRow(
                                stringResource(R.string.workshop_lessons_title),
                                subtitle = stringResource(R.string.workshop_lessons_sub, uiState.manualArticles.size),
                                icon = Icons.Rounded.MenuBook, accent = primary,
                                tag = "workshop_lessons", onClick = onOpenCurriculum
                            )
                            ListDivider()
                            ListRow(
                                stringResource(R.string.workshop_topologies_title),
                                subtitle = stringResource(R.string.workshop_topologies_sub),
                                icon = Icons.Rounded.Schema, accent = primary,
                                tag = "workshop_topologies", onClick = onOpenStudio
                            )
                        }
                    }
                }
                item(key = "ai") {
                    androidx.compose.foundation.layout.Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(stringResource(R.string.workshop_ai_title))
                        ListGroup {
                            ListRow(
                                stringResource(R.string.workshop_ai_open),
                                subtitle = if (uiState.aiConfig.isConfigured) uiState.aiConfig.displayModelLabel else stringResource(R.string.workshop_ai_not_set),
                                icon = Icons.Rounded.AutoAwesome, accent = secondary,
                                tag = "workshop_ai", onClick = onOpenAiSettings
                            )
                        }
                    }
                }
                item(key = "cache") {
                    androidx.compose.foundation.layout.Column(Modifier.gutter(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionTitle(stringResource(R.string.net_ops_design_system_keshirovanie_zadach_ii_v), caption = stringResource(R.string.net_ops_design_system_v_baze, uiState.aiCachedQuestionsCount))
                        AiCacheSettingsCard(
                            prefs = uiState.aiCachePrefs,
                            cachedCount = uiState.aiCachedQuestionsCount,
                            onUpdatePrefs = onSaveAiCachePrefs,
                            onClearCache = onClearAiCache
                        )
                    }
                }
            }
        }
    }
}
