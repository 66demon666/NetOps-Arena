package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.engine.quiz.ModularQuizEngine
import com.example.engine.quiz.QuizEngineContract
import com.example.engine.subnet.ModularSubnetEngine
import com.example.model.ChallengeQuestion
import com.example.model.ChallengeType
import com.example.model.GameMode
import com.example.model.TopologyDeviceConfig
import com.example.model.TopologyEngine
import com.example.model.TopologyNodeType
import com.example.ui.ActiveSessionState
import com.example.ui.components.BlueprintCollapsibleCard
import com.example.ui.components.BlueprintCollapsibleSection
import com.example.ui.components.CliTerminalBox
import com.example.ui.components.InteractiveTopologyCanvas
import com.example.ui.components.TopologyNodeConfigInspector
import com.example.ui.components.TopologyPathDiagram
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldSecondary
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ChallengeSessionScreen(
    session: ActiveSessionState,
    bookmarkedIds: Set<String>,
    quizEngine: QuizEngineContract = remember { ModularQuizEngine(ModularSubnetEngine()) },
    onUpdateExactInput: (String) -> Unit,
    onSubmitExactInput: () -> Unit,
    onToggleSequenceOption: (Int) -> Unit,
    onResetSequence: () -> Unit,
    onSubmitSequence: () -> Unit,
    onSelectMatchLeft: (Int) -> Unit,
    onAssignMatchRight: (Int) -> Unit,
    onClearMatchPairs: () -> Unit,
    onSubmitMatchPairs: () -> Unit,
    onSelectFaultHop: (Int) -> Unit,
    onSubmitFaultHop: () -> Unit,
    onSelectTopologyNode: (String?) -> Unit,
    onUpdateTopologyNodeConfig: (String, TopologyDeviceConfig) -> Unit,
    onMoveTopologyNode: (String, Float, Float) -> Unit,
    onAddTopologyLink: (String, String) -> Unit,
    onToggleTopologyLink: (String) -> Unit,
    onDeleteTopologyLink: (String) -> Unit,
    onResetTopologyGraph: () -> Unit,
    onSubmitTopologySolution: () -> Unit,
    onNextQuestion: () -> Unit,
    onToggleBookmark: (ChallengeQuestion) -> Unit,
    onReplay: () -> Unit,
    onExit: () -> Unit,
    persistedQuestionIds: Set<String> = emptySet(),
    onCacheQuestionToBank: (ChallengeQuestion) -> Unit = {},
    onAddTopologyNode: (label: String, type: TopologyNodeType) -> Unit = { _, _ -> },
    onDeleteTopologyNode: (nodeId: String) -> Unit = {}
) {
    BackHandler { onExit() }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (session.isFinished) {
            SessionSummaryContent(
                session = session,
                onReplay = onReplay,
                onExit = onExit,
                modifier = Modifier.padding(innerPadding)
            )
            return@Scaffold
        }

        val question = session.currentQuestion ?: return@Scaffold
        val isPersistedInBank = question.id in persistedQuestionIds || !question.id.startsWith("gen_")
        val isAiOriginQuestion = !question.id.startsWith("gen_sub_") && (
            question.id.startsWith("gen_ai_") ||
                question.id.startsWith("ai_cache_") ||
                question.sourceLabel.startsWith("AI", ignoreCase = true)
            )
        val isBookmarked = question.id in bookmarkedIds
        val progress = (session.currentIndex + 1).toFloat() / session.questions.size.coerceAtLeast(1)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top HUD
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onExit,
                        modifier = Modifier.testTag("session_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Выйти из сессии"
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = session.domainLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Кейс ${session.currentIndex + 1} из ${session.questions.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (session.currentCombo >= 2) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = AmberTertiary.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, AmberTertiary)
                            ) {
                                Text(
                                    text = "x${session.currentCombo}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberTertiary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(Modifier.width(6.dp))
                        }
                        if (isAiOriginQuestion) {
                            val saved = isPersistedInBank
                            Surface(
                                onClick = { if (!saved) onCacheQuestionToBank(question) },
                                enabled = !saved,
                                shape = RoundedCornerShape(10.dp),
                                color = if (saved) EmeraldSecondary.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(
                                    1.dp,
                                    if (saved) EmeraldSecondary.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier.testTag("cache_question_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (saved) Icons.Rounded.CheckCircle else Icons.Rounded.Storage,
                                        contentDescription = null,
                                        tint = if (saved) EmeraldSecondary else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (saved) "В базе" else "+ В базу",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (saved) EmeraldSecondary else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                        }
                        if (isPersistedInBank) {
                            IconButton(
                                onClick = { onToggleBookmark(question) },
                                modifier = Modifier.testTag("bookmark_question_button")
                            ) {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = "В закладки",
                                    tint = if (isBookmarked) AmberTertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (!isAiOriginQuestion) {
                            Spacer(Modifier.width(48.dp))
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            }

            // Dedicated Full-Screen Scrollable Workspace for TOPOLOGY_BUILD vs Standard Quiz Scroll
            if (question.challengeType == ChallengeType.TOPOLOGY_BUILD) {
                TopologyBuildWorkspaceContent(
                    session = session,
                    question = question,
                    onSelectTopologyNode = onSelectTopologyNode,
                    onUpdateTopologyNodeConfig = onUpdateTopologyNodeConfig,
                    onMoveTopologyNode = onMoveTopologyNode,
                    onAddTopologyNode = onAddTopologyNode,
                    onDeleteTopologyNode = onDeleteTopologyNode,
                    onAddTopologyLink = onAddTopologyLink,
                    onToggleTopologyLink = onToggleTopologyLink,
                    onDeleteTopologyLink = onDeleteTopologyLink,
                    onResetTopologyGraph = onResetTopologyGraph,
                    onSubmitTopologySolution = onSubmitTopologySolution,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    item(key = "header_badges", contentType = "badges") {
                        QuestionHeaderBadges(question = question)
                    }

                    item(key = "question_prompt", contentType = "prompt") {
                        val formatLabel = when (question.challengeType) {
                            ChallengeType.EXACT_INPUT -> "РУЧНОЙ ВВОД • Без подсказок с вариантами"
                            ChallengeType.ORDERED_SEQUENCE -> "ПОРЯДОК ЭТАПОВ • Выстройте цепочку"
                            ChallengeType.MATCH_PAIRS -> "СОПОСТАВЛЕНИЕ 1-К-1 • Соедините пары"
                            ChallengeType.TOPOLOGY_FAULT_TAP -> "ИНТЕРАКТИВНАЯ СХЕМА • Укажите сбойный узел"
                            ChallengeType.TOPOLOGY_BUILD -> "ТОПОЛОГИЧЕСКАЯ ЗАДАЧА"
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.padding(bottom = 10.dp)
                        ) {
                            Text(
                                text = formatLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = AmberTertiary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        Text(
                            text = question.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = question.scenario,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f)
                        )
                    }

                    if (question.topologyHops.isNotEmpty()) {
                        item(key = "topology_diagram", contentType = "topology") {
                            val isInteractiveTap = question.challengeType == ChallengeType.TOPOLOGY_FAULT_TAP
                            TopologyPathDiagram(
                                hops = question.topologyHops,
                                selectable = isInteractiveTap && !session.isRevealed,
                                selectedHopIndex = if (isInteractiveTap) session.selectedFaultHopIndex else null,
                                revealedFaultIndex = if (isInteractiveTap && session.isRevealed) question.faultHopIndex else null,
                                onHopClick = if (isInteractiveTap) onSelectFaultHop else null
                            )
                        }
                    }

                    val cliSnippet = question.cliOutput
                    if (!cliSnippet.isNullOrBlank()) {
                        item(key = "cli_box", contentType = "cli") {
                            CliTerminalBox(code = cliSnippet)
                        }
                    }

                    when (question.challengeType) {
                        ChallengeType.EXACT_INPUT -> {
                            item(key = "exact_input", contentType = "exact_input") {
                                ExactInputAnswerSection(
                                    value = session.exactInputText,
                                    hint = question.inputHint,
                                    expectedAnswers = question.expectedAnswers,
                                    isRevealed = session.isRevealed,
                                    isCorrect = session.lastAnswerCorrect,
                                    onValueChange = onUpdateExactInput,
                                    onSubmit = onSubmitExactInput
                                )
                            }
                        }

                        ChallengeType.ORDERED_SEQUENCE -> {
                            items(
                                count = question.options.size,
                                key = { index -> "${question.id}_seq_$index" },
                                contentType = { "sequence_step" }
                            ) { index ->
                                val position = session.orderedSelection.indexOf(index)
                                val expectedPos = question.correctOrderIndices.indexOf(index)
                                SequenceStepCard(
                                    index = index,
                                    optionText = question.options[index],
                                    chosenOrder = if (position >= 0) position + 1 else null,
                                    expectedOrder = if (expectedPos >= 0) expectedPos + 1 else null,
                                    isRevealed = session.isRevealed,
                                    onClick = { onToggleSequenceOption(index) }
                                )
                            }
                            if (!session.isRevealed) {
                                item(key = "sequence_actions", contentType = "actions") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        TextButton(
                                            onClick = onResetSequence,
                                            enabled = session.orderedSelection.isNotEmpty(),
                                            modifier = Modifier.testTag("reset_sequence_button")
                                        ) {
                                            Text("Сбросить")
                                        }
                                        Button(
                                            onClick = onSubmitSequence,
                                            enabled = session.orderedSelection.size == question.options.size,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(50.dp)
                                                .testTag("submit_sequence_button"),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary
                                            )
                                        ) {
                                            Text(
                                                text = "Проверить порядок (${session.orderedSelection.size}/${question.options.size})",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        ChallengeType.MATCH_PAIRS -> {
                            item(key = "match_pairs", contentType = "match_pairs") {
                                MatchPairsBoard(
                                    question = question,
                                    quizEngine = quizEngine,
                                    selection = session.matchPairsSelection,
                                    activeLeftIndex = session.activeMatchLeftIndex,
                                    isRevealed = session.isRevealed,
                                    onSelectLeft = onSelectMatchLeft,
                                    onAssignRight = onAssignMatchRight,
                                    onClear = onClearMatchPairs,
                                    onSubmit = onSubmitMatchPairs
                                )
                            }
                        }

                        ChallengeType.TOPOLOGY_FAULT_TAP -> {
                            item(key = "fault_tap", contentType = "fault_tap") {
                                val selectedHop = session.selectedFaultHopIndex?.let {
                                    question.topologyHops.getOrNull(it)
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.TouchApp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            text = when {
                                                session.isRevealed -> {
                                                    val realHop = question.topologyHops.getOrNull(question.faultHopIndex)?.label ?: ""
                                                    "Точка отказа на схеме: $realHop"
                                                }
                                                selectedHop != null -> "Выбран узел: ${selectedHop.label} (${selectedHop.role})"
                                                else -> "Изучите телеметрию выше и нажмите на сбойный узел прямо на схеме"
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                if (!session.isRevealed) {
                                    Spacer(Modifier.height(12.dp))
                                    Button(
                                        onClick = onSubmitFaultHop,
                                        enabled = session.selectedFaultHopIndex != null,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(50.dp)
                                            .testTag("submit_fault_hop_button"),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary
                                        )
                                    ) {
                                        Text(
                                            text = "Подтвердить сбойный узел",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        ChallengeType.TOPOLOGY_BUILD -> Unit
                    }

                    item(key = "post_mortem", contentType = "post_mortem") {
                        PostMortemRevealCard(
                            visible = session.isRevealed,
                            wasRight = session.lastAnswerCorrect,
                            postMortem = question.postMortem
                        )
                    }

                    item(key = "bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(12.dp)) }
                }
            }

            // Bottom Action Bar
            if (session.isRevealed) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Button(
                        onClick = onNextQuestion,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .height(50.dp)
                            .testTag("next_question_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        val isLast = session.currentIndex == session.questions.lastIndex
                        Text(
                            text = if (isLast) "Завершить смену" else "Следующий кейс",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopologyBuildWorkspaceContent(
    session: ActiveSessionState,
    question: ChallengeQuestion,
    onSelectTopologyNode: (String?) -> Unit,
    onUpdateTopologyNodeConfig: (String, TopologyDeviceConfig) -> Unit,
    onMoveTopologyNode: (String, Float, Float) -> Unit,
    onAddTopologyNode: (String, TopologyNodeType) -> Unit,
    onDeleteTopologyNode: (String) -> Unit,
    onAddTopologyLink: (String, String) -> Unit,
    onToggleTopologyLink: (String) -> Unit,
    onDeleteTopologyLink: (String) -> Unit,
    onResetTopologyGraph: () -> Unit,
    onSubmitTopologySolution: () -> Unit,
    modifier: Modifier = Modifier
) {
    val workGraph = session.activeTopologyGraph
    val objective = question.topologyObjective
    var showHint by remember(question.id) { mutableStateOf(false) }
    var paletteType by remember(question.id) { mutableStateOf(TopologyNodeType.ROUTER) }
    var paletteLabel by remember(question.id) { mutableStateOf("") }

    val requirementLines = remember(workGraph?.nodes, objective) {
        val labelMap = workGraph?.nodes?.associate { it.id to it.label }.orEmpty()
        objective?.describeRequirementsRu(labelMap).orEmpty()
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "topo_badges", contentType = "badges") {
            QuestionHeaderBadges(question = question)
        }

        item(key = "topo_brief", contentType = "brief") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = if (objective?.allowAddNode == true) {
                            "ПОСТРОЕНИЕ СЕТИ ПО ТЗ • ДОБАВЛЕНИЕ УЗЛОВ И СВЯЗЕЙ"
                        } else {
                            "ЛАБОРАТОРИЯ ТОПОЛОГИИ • НАСТРОЙКА И МАРШРУТЫ"
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = question.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = question.scenario,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (requirementLines.isNotEmpty()) {
                        BlueprintCollapsibleSection(
                            title = "Проверяемые требования ТЗ",
                            badgeText = "${requirementLines.size} треб.",
                            icon = Icons.Rounded.Checklist,
                            initiallyExpanded = true,
                            testTag = "session_topo_requirements_collapsible"
                        ) {
                            requirementLines.forEach { req ->
                                Text(
                                    text = "• $req",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    if (!objective?.hintRu.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = { showHint = !showHint },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp), tint = AmberTertiary)
                            Spacer(Modifier.width(6.dp))
                            Text(if (showHint) "Скрыть подсказку" else "Показать подсказку")
                        }
                        AnimatedVisibility(visible = showHint) {
                            Text(
                                text = objective?.hintRu.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = AmberTertiary
                            )
                        }
                    }
                }
            }
        }

        if (workGraph != null && objective != null) {
            if (objective.allowAddNode && !session.isRevealed) {
                item(key = "topo_node_palette", contentType = "palette") {
                    BlueprintCollapsibleCard(
                        title = "Палитра устройств",
                        subtitle = "Добавьте узлы на холст по требованиям ТЗ",
                        badgeText = "Узлов: ${workGraph.nodes.size}",
                        icon = Icons.Rounded.Hub,
                        accent = MaterialTheme.colorScheme.primary,
                        initiallyExpanded = false,
                        testTag = "session_topo_palette_collapsible"
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TopologyNodeType.entries.forEach { nodeType ->
                                FilterChip(
                                    selected = paletteType == nodeType,
                                    onClick = { paletteType = nodeType },
                                    label = { Text("${nodeType.shortBadge} • ${nodeType.titleRu}") },
                                    modifier = Modifier.testTag("session_node_type_${nodeType.name}")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = paletteLabel,
                                onValueChange = { paletteLabel = it },
                                label = { Text("Имя узла (необязательно)") },
                                placeholder = { Text("Напр. FW-DMZ-1") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("session_topo_node_label_input")
                            )
                            Button(
                                onClick = {
                                    onAddTopologyNode(paletteLabel, paletteType)
                                    paletteLabel = ""
                                },
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("session_add_topo_node"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Узел")
                            }
                        }
                    }
                }
            }

            item(key = "topo_canvas", contentType = "topo_canvas") {
                val highlightedPath = remember(workGraph, objective) {
                    val src = objective.sourceNodeId
                    val dst = objective.targetNodeId
                    if (src != null && dst != null) {
                        TopologyEngine.shortestPath(workGraph, src, dst)
                    } else {
                        emptyList()
                    }
                }
                InteractiveTopologyCanvas(
                    graph = workGraph,
                    canvasHeight = 390.dp,
                    editable = !session.isRevealed,
                    allowAddLink = objective.allowAddLink,
                    allowToggleLink = objective.allowToggleLink,
                    allowDeleteLink = objective.allowDeleteLink,
                    allowDeleteNode = objective.allowDeleteNode,
                    allowToggleNodeStatus = objective.allowToggleNodeStatus,
                    externalSelectedNodeId = session.selectedTopologyNodeId,
                    highlightedPathIds = highlightedPath,
                    onMoveNode = onMoveTopologyNode,
                    onAddLink = onAddTopologyLink,
                    onToggleLink = onToggleTopologyLink,
                    onDeleteLink = onDeleteTopologyLink,
                    onDeleteNode = onDeleteTopologyNode,
                    onNodeSelected = { node -> onSelectTopologyNode(node.id) },
                    onResetGraph = if (!session.isRevealed) onResetTopologyGraph else null
                )
            }

            if (workGraph.nodes.isNotEmpty() && (objective.allowEditNodeConfig || objective.requiredNodeConfigs.isNotEmpty())) {
                item(key = "topo_inspector", contentType = "topo_inspector") {
                    TopologyNodeConfigInspector(
                        nodes = workGraph.nodes,
                        selectedNodeId = session.selectedTopologyNodeId,
                        editable = objective.allowEditNodeConfig && !session.isRevealed,
                        requiredConfigs = objective.requiredNodeConfigs,
                        onSelectNode = onSelectTopologyNode,
                        onSaveConfig = onUpdateTopologyNodeConfig
                    )
                }
            }

            session.topologyEvaluation?.let { eval ->
                item(key = "topo_eval", contentType = "topo_eval") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = if (eval.passed) EmeraldSecondary.copy(alpha = 0.08f)
                        else CrimsonError.copy(alpha = 0.08f),
                        border = BorderStroke(
                            1.dp,
                            if (eval.passed) EmeraldSecondary.copy(alpha = 0.45f)
                            else CrimsonError.copy(alpha = 0.45f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (eval.passed) "Проверка графа и настроек пройдена" else "Нарушены требования топологии:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (eval.passed) EmeraldSecondary else CrimsonError
                            )
                            eval.passedChecks.forEach { okLine ->
                                Text("✓ $okLine", style = MaterialTheme.typography.bodySmall, color = EmeraldSecondary)
                            }
                            eval.failedChecks.forEach { failLine ->
                                Text("✕ $failLine", style = MaterialTheme.typography.bodySmall, color = CrimsonError)
                            }
                        }
                    }
                }
            }

            if (!session.isRevealed) {
                item(key = "topo_submit", contentType = "actions") {
                    Button(
                        onClick = onSubmitTopologySolution,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("submit_topology_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = "Проверить топологию и настройки",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item(key = "topo_post_mortem", contentType = "post_mortem") {
            PostMortemRevealCard(
                visible = session.isRevealed,
                wasRight = session.lastAnswerCorrect,
                postMortem = question.postMortem
            )
        }

        item(key = "topo_spacer", contentType = "spacer") { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun QuestionHeaderBadges(question: ChallengeQuestion) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.primaryContainer
        ) {
            Text(
                text = question.domain.shortCode,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Text(
                text = question.standardRef,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        val diffLabel = when (question.difficulty) {
            1 -> "L1 NOC"
            2 -> "L2 Mid"
            else -> "L3 Senior"
        }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
        ) {
            Text(
                text = diffLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun MatchPairsBoard(
    question: ChallengeQuestion,
    quizEngine: QuizEngineContract,
    selection: Map<Int, Int>,
    activeLeftIndex: Int?,
    isRevealed: Boolean,
    onSelectLeft: (Int) -> Unit,
    onAssignRight: (Int) -> Unit,
    onClear: () -> Unit,
    onSubmit: () -> Unit
) {
    val pairs = question.matchPairs
    val shuffledRightIndices = remember(question.id, pairs.size, quizEngine) {
        quizEngine.shuffledRightIndices(question.id, pairs.size)
    }
    val reverseAssignment = remember(selection) {
        selection.entries.associate { (l, r) -> r to l }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "1) Выберите термин слева → 2) нажмите соответствующее значение справа",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Левая колонка (сущности)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            pairs.forEachIndexed { leftIdx, (leftText, expectedRight) ->
                val assignedRightIdx = selection[leftIdx]
                val isActive = activeLeftIndex == leftIdx && !isRevealed
                val isMatchedCorrect = isRevealed && assignedRightIdx == leftIdx
                val borderColor = when {
                    isRevealed && isMatchedCorrect -> EmeraldSecondary
                    isRevealed -> CrimsonError
                    isActive -> MaterialTheme.colorScheme.primary
                    assignedRightIdx != null -> EmeraldSecondary.copy(alpha = 0.55f)
                    else -> MaterialTheme.colorScheme.outlineVariant
                }

                Surface(
                    onClick = { onSelectLeft(leftIdx) },
                    enabled = !isRevealed,
                    shape = RoundedCornerShape(14.dp),
                    color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(if (isActive || isRevealed) 1.5.dp else 1.dp, borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("match_left_$leftIdx")
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${leftIdx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text(
                                text = leftText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            if (assignedRightIdx != null) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isRevealed && !isMatchedCorrect) CrimsonError.copy(alpha = 0.14f)
                                    else EmeraldSecondary.copy(alpha = 0.14f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.Link,
                                            contentDescription = null,
                                            modifier = Modifier.size(12.dp),
                                            tint = if (isRevealed && !isMatchedCorrect) CrimsonError else EmeraldSecondary
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            text = pairs.getOrNull(assignedRightIdx)?.second?.take(18).orEmpty(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isRevealed && !isMatchedCorrect) CrimsonError else EmeraldSecondary
                                        )
                                    }
                                }
                            }
                        }
                        if (isRevealed && !isMatchedCorrect) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Верно: $expectedRight",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberTertiary
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Правая колонка (значения)",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold
            )
            shuffledRightIndices.forEach { originalRightIdx ->
                val rightText = pairs[originalRightIdx].second
                val linkedLeftIdx = reverseAssignment[originalRightIdx]
                val isCorrectLink = isRevealed && linkedLeftIdx == originalRightIdx
                val borderColor = when {
                    isRevealed && isCorrectLink -> EmeraldSecondary
                    isRevealed -> CrimsonError.copy(alpha = 0.65f)
                    linkedLeftIdx != null -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.outlineVariant
                }

                Surface(
                    onClick = { onAssignRight(originalRightIdx) },
                    enabled = !isRevealed,
                    shape = RoundedCornerShape(14.dp),
                    color = if (linkedLeftIdx != null) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("match_right_$originalRightIdx")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (linkedLeftIdx != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = if (linkedLeftIdx != null) "${linkedLeftIdx + 1}" else "?",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (linkedLeftIdx != null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = rightText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (!isRevealed) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onClear,
                    enabled = selection.isNotEmpty(),
                    modifier = Modifier.testTag("reset_match_pairs_button")
                ) {
                    Text("Сбросить")
                }
                Button(
                    onClick = onSubmit,
                    enabled = selection.size == pairs.size && pairs.isNotEmpty(),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("submit_match_pairs_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(
                        text = "Проверить пары (${selection.size}/${pairs.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PostMortemRevealCard(
    visible: Boolean,
    wasRight: Boolean,
    postMortem: String
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically()
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            shape = RoundedCornerShape(16.dp),
            color = if (wasRight) EmeraldSecondary.copy(alpha = 0.12f)
            else AmberTertiary.copy(alpha = 0.12f),
            border = BorderStroke(
                1.dp,
                if (wasRight) EmeraldSecondary.copy(alpha = 0.6f) else AmberTertiary.copy(alpha = 0.6f)
            )
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (wasRight) Icons.Rounded.CheckCircle else Icons.Rounded.Lightbulb,
                        contentDescription = null,
                        tint = if (wasRight) EmeraldSecondary else AmberTertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (wasRight) "Верная диагностика! Post-Mortem:" else "Разбор инцидента (Post-Mortem):",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (wasRight) EmeraldSecondary else AmberTertiary
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = postMortem,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun ExactInputAnswerSection(
    value: String,
    hint: String,
    expectedAnswers: List<String>,
    isRevealed: Boolean,
    isCorrect: Boolean,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = !isRevealed,
            singleLine = true,
            label = { Text("Точный ответ (CLI / IP / CIDR / число)") },
            placeholder = {
                Text(
                    text = hint.ifBlank { "Введите точное значение" },
                    fontFamily = JetBrainsMonoFontFamily
                )
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (!isRevealed && value.isNotBlank()) onSubmit() }),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exact_answer_input")
        )

        if (!isRevealed) {
            Button(
                onClick = onSubmit,
                enabled = value.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("submit_exact_button"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text(
                    text = "Проверить ввод",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        } else {
            val expected = expectedAnswers.firstOrNull().orEmpty()
            val accent = if (isCorrect) EmeraldSecondary else CrimsonError
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = if (isCorrect) "Эталонное совпадение" else "Ожидаемый ответ: $expected",
                        style = MaterialTheme.typography.labelLarge,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    if (!isCorrect && value.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Ваш ввод: ${value.trim()}",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = JetBrainsMonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SequenceStepCard(
    index: Int,
    optionText: String,
    chosenOrder: Int?,
    expectedOrder: Int?,
    isRevealed: Boolean,
    onClick: () -> Unit
) {
    val isRightPosition = isRevealed && chosenOrder != null && chosenOrder == expectedOrder
    val borderColor = when {
        isRevealed && isRightPosition -> EmeraldSecondary
        isRevealed && !isRightPosition -> CrimsonError
        chosenOrder != null -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    val containerColor = when {
        isRevealed && isRightPosition -> EmeraldSecondary.copy(alpha = 0.10f)
        isRevealed && !isRightPosition -> CrimsonError.copy(alpha = 0.10f)
        chosenOrder != null -> MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        onClick = onClick,
        enabled = !isRevealed,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("sequence_option_$index"),
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(if (chosenOrder != null || isRevealed) 1.5.dp else 1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when {
                    isRevealed && isRightPosition -> EmeraldSecondary
                    isRevealed -> CrimsonError
                    chosenOrder != null -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = chosenOrder?.toString() ?: "—",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            isRevealed && isRightPosition -> MaterialTheme.colorScheme.onSecondary
                            isRevealed -> MaterialTheme.colorScheme.onError
                            chosenOrder != null -> MaterialTheme.colorScheme.onPrimary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = optionText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isRevealed && expectedOrder != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Верный шаг: #$expectedOrder",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isRightPosition) EmeraldSecondary else AmberTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionSummaryContent(
    session: ActiveSessionState,
    onReplay: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val total = session.questions.size.coerceAtLeast(1)
    val percent = (session.correctCount * 100) / total
    val accent = when {
        percent >= 80 -> EmeraldSecondary
        percent >= 50 -> CyanPrimary
        else -> AmberTertiary
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = accent.copy(alpha = 0.16f),
            border = BorderStroke(2.dp, accent),
            modifier = Modifier.size(96.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = "Итог раунда",
                    tint = accent,
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = when {
                session.correctCount == 0 -> "Задача не решена"
                percent == 100 -> "Zero Packet Loss!"
                percent >= 75 -> "Отличная смена!"
                percent >= 50 -> "Инцидент локализован"
                else -> "Частичное решение"
            },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (session.correctCount == 0) {
                "${session.mode.titleRu} • 0 из $total верно (баллы не начислены)"
            } else {
                "${session.mode.titleRu} • ${session.correctCount} из $total верно ($percent%)"
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (session.correctCount == 0) CrimsonError else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SummaryMetricCard(
                label = "Получено XP",
                value = if (session.earnedXp > 0) "+${session.earnedXp}" else "0",
                accent = if (session.earnedXp > 0) CyanPrimary else CrimsonError,
                modifier = Modifier.weight(1f)
            )
            SummaryMetricCard(
                label = "Макс. комбо",
                value = "x${session.maxCombo}",
                accent = AmberTertiary,
                modifier = Modifier.weight(1f)
            )
            SummaryMetricCard(
                label = "Время",
                value = "${session.elapsedSec}с",
                accent = EmeraldSecondary,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(28.dp))

        Button(
            onClick = onReplay,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("summary_replay_button"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(
                text = when (session.mode) {
                    GameMode.SUBNET_BLITZ -> "Новая генерация задач"
                    GameMode.AI_QUIZ -> "Новый AI-квиз"
                    else -> "Сыграть ещё раунд"
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.height(10.dp))

        OutlinedButton(
            onClick = onExit,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("summary_exit_button"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text("Вернуться в NOC", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun SummaryMetricCard(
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
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = accent
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
