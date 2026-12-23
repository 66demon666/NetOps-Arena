package com.warfarellen.netops.arena.ui.screens

import com.warfarellen.netops.arena.ui.components.ChipFlow
import com.warfarellen.netops.arena.ui.text.AppText

import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.data.content.ChallengeBank
import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.components.AiCacheSettingsDialog
import com.warfarellen.netops.arena.ui.components.BlueprintScreenHeader
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily

@Composable
fun QuizManagerScreen(
    uiState: NetOpsUiState,
    topologyEngine: TopologyEngineContract,
    onSaveQuestion: (ChallengeQuestion) -> Unit,
    onDeleteOrHideQuestion: (String) -> Unit,
    onRestoreBuiltInQuestion: (String) -> Unit,
    onRestoreAllBuiltInQuestions: () -> Unit,
    onGenerateOrEditWithAi: (
        instruction: String,
        existing: ChallengeQuestion?,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String,
        preferredType: ChallengeType,
        difficulty: Int
    ) -> Unit,
    onClearAiDraft: () -> Unit,
    onEditorShown: (shown: Boolean, questionId: String?) -> Unit = { _, _ -> },
    onClearAiError: () -> Unit,
    onClose: () -> Unit,
    onSaveAiCachePrefs: (AiCachePrefs) -> Unit = {},
    onClearAiCache: () -> Unit = {},
    modifier: Modifier = Modifier,
    onShowHistory: (ChallengeQuestion) -> Unit = {}
) {
    BackHandler { onClose() }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<String?>(null) }
    var selectedType by remember { mutableStateOf<ChallengeType?>(null) }
    var showHiddenOnly by remember { mutableStateOf(false) }
    var showAiCacheOnly by remember { mutableStateOf(false) }
    var showAiCacheSettings by remember { mutableStateOf(false) }

    var showEditor by remember { mutableStateOf(false) }
    var editingQuestion by remember { mutableStateOf<ChallengeQuestion?>(null) }

    val hiddenBuiltInQuestions = remember(uiState.hiddenBuiltInQuestionIds) {
        ChallengeBank.allQuestions.filter { it.id in uiState.hiddenBuiltInQuestionIds }
    }

    val filteredQuestions by remember(
        uiState.allEditableQuestions,
        hiddenBuiltInQuestions,
        searchQuery,
        selectedCategoryId,
        selectedType,
        showHiddenOnly,
        showAiCacheOnly
    ) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            val pool = if (showHiddenOnly) hiddenBuiltInQuestions else uiState.allEditableQuestions
            pool.filter { item ->
                val matchesAiCache = !showAiCacheOnly ||
                    item.id.startsWith("ai_cache_") ||
                    item.sourceLabel.startsWith(AppText.get(R.string.quiz_manager_ai_kesh), ignoreCase = true)
                val matchesCat = selectedCategoryId == null || item.categoryId == selectedCategoryId
                val matchesType = selectedType == null || item.challengeType == selectedType
                val matchesQuery = q.isEmpty() ||
                    item.title.lowercase().contains(q) ||
                    item.scenario.lowercase().contains(q) ||
                    item.standardRef.lowercase().contains(q) ||
                    item.topicId.lowercase().contains(q)
                matchesAiCache && matchesCat && matchesType && matchesQuery
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            BlueprintScreenHeader(
                eyebrow = stringResource(R.string.quiz_manager_ai_kesh_2, uiState.aiCachedQuestionsCount),
                title = stringResource(R.string.lab_bank_zadach),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                leadingAction = {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("quiz_manager_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.net_ops_kit_nazad))
                    }
                },
                trailingActions = {
                    com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.QUIZ)
                    IconButton(
                        onClick = { showAiCacheSettings = true },
                        modifier = Modifier.testTag("quiz_manager_cache_settings_btn")
                    ) {
                        Icon(
                            Icons.Rounded.Storage,
                            contentDescription = stringResource(R.string.quiz_manager_nastroyki_ai_kesha),
                            tint = MaterialTheme.colorScheme.secondary
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            onClearAiDraft()
                            onClearAiError()
                            editingQuestion = null
                            showEditor = true
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("quiz_manager_create_btn")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.device_anatomy_sozdat))
                    }
                }
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.quiz_manager_poisk_po_nazvaniyu_rfc)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quiz_manager_search")
                )

                ChipFlow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = !showHiddenOnly && !showAiCacheOnly && selectedCategoryId == null,
                        onClick = {
                            showHiddenOnly = false
                            showAiCacheOnly = false
                            selectedCategoryId = null
                        },
                        label = { Text(stringResource(R.string.manual_vse, uiState.allEditableQuestions.size)) }
                    )
                    FilterChip(
                        selected = showAiCacheOnly,
                        onClick = {
                            showHiddenOnly = false
                            showAiCacheOnly = !showAiCacheOnly
                        },
                        label = { Text(stringResource(R.string.quiz_manager_ai_kesh_3, uiState.aiCachedQuestionsCount)) },
                        modifier = Modifier.testTag("quiz_manager_filter_ai_cache")
                    )
                    if (hiddenBuiltInQuestions.isNotEmpty()) {
                        FilterChip(
                            selected = showHiddenOnly,
                            onClick = {
                                showAiCacheOnly = false
                                showHiddenOnly = !showHiddenOnly
                            },
                            label = { Text(stringResource(R.string.quiz_manager_skrytye, hiddenBuiltInQuestions.size)) }
                        )
                    }
                    uiState.categories.forEach { cat ->
                        FilterChip(
                            selected = !showHiddenOnly && selectedCategoryId == cat.id,
                            onClick = {
                                showHiddenOnly = false
                                selectedCategoryId = if (selectedCategoryId == cat.id) null else cat.id
                            },
                            label = { Text(cat.shortCode) }
                        )
                    }
                }

                ChipFlow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedType == null,
                        onClick = { selectedType = null },
                        label = { Text(stringResource(R.string.quiz_manager_vse_tipy)) }
                    )
                    ChallengeType.entries.forEach { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = if (selectedType == type) null else type },
                            label = { Text(challengeTypeShortLabel(type)) }
                        )
                    }
                }

                if (hiddenBuiltInQuestions.isNotEmpty() && showHiddenOnly) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.quiz_manager_skrytyh_standartnyh_zadach, hiddenBuiltInQuestions.size),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = {
                                onRestoreAllBuiltInQuestions()
                                showHiddenOnly = false
                            }) {
                                Text(stringResource(R.string.quiz_manager_vosstanovit_vse))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    items = filteredQuestions,
                    key = { it.id },
                    contentType = { "quiz_question_item" }
                ) { question ->
                    val catShort = uiState.categories.firstOrNull { it.id == question.categoryId }?.shortCode
                        ?: question.domain.shortCode
                    QuizQuestionManagerRow(
                        question = question,
                        categoryShortCode = catShort,
                        isHiddenBuiltIn = showHiddenOnly,
                        onEdit = {
                            onClearAiDraft()
                            onClearAiError()
                            editingQuestion = question
                            showEditor = true
                        },
                        onDeleteOrHide = { onDeleteOrHideQuestion(question.id) },
                        onRestore = { onRestoreBuiltInQuestion(question.id) },
                        onHistory = { onShowHistory(question) }
                    )
                }
                item(key = "qm_bottom_spacer") { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    if (showEditor) {
        QuizQuestionEditorSheet(
            uiState = uiState,
            initialQuestion = editingQuestion,
            topologyEngine = topologyEngine,
            onDismiss = {
                onClearAiDraft()
                onClearAiError()
                showEditor = false
            },
            onSave = { updated ->
                onSaveQuestion(updated)
                showEditor = false
            },
            onGenerateOrEditWithAi = onGenerateOrEditWithAi,
            onConsumeAiDraft = onClearAiDraft,
            onShown = onEditorShown
        )
    }

    if (showAiCacheSettings) {
        AiCacheSettingsDialog(
            prefs = uiState.aiCachePrefs,
            cachedCount = uiState.aiCachedQuestionsCount,
            onUpdatePrefs = onSaveAiCachePrefs,
            onClearCache = onClearAiCache,
            onDismiss = { showAiCacheSettings = false }
        )
    }
}

@Composable
private fun QuizQuestionManagerRow(
    question: ChallengeQuestion,
    categoryShortCode: String,
    isHiddenBuiltIn: Boolean,
    onEdit: () -> Unit,
    onDeleteOrHide: () -> Unit,
    onRestore: () -> Unit,
    onHistory: () -> Unit = {}
) {
    Surface(
        onClick = if (isHiddenBuiltIn) onRestore else onEdit,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("quiz_manager_row_${question.id}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "L${question.difficulty}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = challengeTypeShortLabel(question.challengeType),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = categoryShortCode,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (question.isCustom || question.isOverridden) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = if (question.isOverridden) stringResource(R.string.quiz_manager_izmenen) else question.sourceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isHiddenBuiltIn) {
                        OutlinedButton(
                            onClick = onRestore,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.curriculum_manager_vernut))
                        }
                    } else {
                        if (question.isOverridden) {
                            IconButton(
                                onClick = onRestore,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Restore,
                                    contentDescription = stringResource(R.string.quiz_manager_sbrosit_k_standartu),
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = onHistory,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("quiz_manager_history_${question.id}")
                        ) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = stringResource(R.string.device_anatomy_istoriya_i_otkat),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = stringResource(R.string.quiz_manager_redaktirovat_zadachu),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        IconButton(
                            onClick = onDeleteOrHide,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = if (question.isCustom) stringResource(R.string.interactive_topology_canvas_udalit) else stringResource(R.string.manual_article_editor_skryt),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = question.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = question.scenario,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal fun challengeTypeShortLabel(type: ChallengeType): String = when (type) {
    ChallengeType.EXACT_INPUT -> AppText.get(R.string.quiz_manager_cli_vvod)
    ChallengeType.MATCH_PAIRS -> AppText.get(R.string.challenge_session_pary_1_k_1)
    ChallengeType.ORDERED_SEQUENCE -> AppText.get(R.string.quiz_manager_poryadok)
    ChallengeType.TOPOLOGY_FAULT_TAP -> AppText.get(R.string.quiz_manager_sboy_hopa)
    ChallengeType.TOPOLOGY_BUILD -> AppText.get(R.string.quiz_manager_topologiya_2d)
}
