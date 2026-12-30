package com.warfarellen.netops.arena.ui.screens


import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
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
import com.warfarellen.netops.arena.engine.quiz.ModularQuizEngine
import com.warfarellen.netops.arena.engine.quiz.QuizEngineContract
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyEngine
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.ui.ActiveSessionState
import com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleCard
import com.warfarellen.netops.arena.ui.components.BlueprintCollapsibleSection
import com.warfarellen.netops.arena.ui.components.CliTerminalBox
import com.warfarellen.netops.arena.ui.components.InteractiveTopologyCanvas
import com.warfarellen.netops.arena.ui.components.TopologyNodeConfigInspector
import com.warfarellen.netops.arena.ui.components.TopologyPathDiagram
import com.warfarellen.netops.arena.ui.theme.AmberTertiary
import com.warfarellen.netops.arena.ui.theme.CrimsonError
import com.warfarellen.netops.arena.ui.theme.CyanPrimary
import com.warfarellen.netops.arena.ui.theme.EmeraldSecondary
import com.warfarellen.netops.arena.ui.theme.JetBrainsMonoFontFamily
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.components.ChipStrip
import com.warfarellen.netops.arena.ui.components.MonoBadge
import com.warfarellen.netops.arena.ui.components.PageGutter
import com.warfarellen.netops.arena.ui.components.StickyActionBar
import com.warfarellen.netops.arena.ui.components.gutter

@Composable
fun ChallengeSessionScreen(
    session: ActiveSessionState,
    bookmarkedIds: Set<String>,
    /** Level policy for format hints (Junior: shown, Middle: on request, Senior+: none). */
    hintMode: com.warfarellen.netops.arena.model.HintMode = com.warfarellen.netops.arena.model.HintMode.SHOWN,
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
    onArrangeTopology: () -> Unit,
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
    onDeleteTopologyNode: (nodeId: String) -> Unit = {},
    /** Opens the AI mentor over the session with a prompt about the current case. */
    onAskAssistant: ((String) -> Unit)? = null,
    onOpenHint: () -> Unit = {},
    /** A new AI quiz is being generated from the summary; [replayError] explains why it failed. */
    isPreparingReplay: Boolean = false,
    replayError: String? = null,
    onSkipCheck: () -> Unit = {}
) {
    BackHandler { onExit() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            if (session.isFinished) {
                SessionSummaryContent(
                    session = session,
                    onReplay = onReplay,
                    isPreparingReplay = isPreparingReplay,
                    replayError = replayError,
                    onExit = onExit,
                    modifier = Modifier.weight(1f)
                )
                return@Column
            }

            val question = session.currentQuestion ?: return@Column
            val isPersistedInBank = question.id in persistedQuestionIds || !question.id.startsWith("gen_")
            val isAiOriginQuestion = !question.id.startsWith("gen_sub_") && (
                question.id.startsWith("gen_ai_") ||
                    question.id.startsWith("ai_cache_") ||
                    question.sourceLabel.startsWith("AI", ignoreCase = true)
                )

            SessionHud(
                session = session,
                question = question,
                isBookmarked = question.id in bookmarkedIds,
                showBookmark = isPersistedInBank,
                showCacheButton = isAiOriginQuestion,
                isCached = isPersistedInBank,
                onExit = onExit,
                onToggleBookmark = { onToggleBookmark(question) },
                onCache = { onCacheQuestionToBank(question) },
                // An exam and a level without hints are solved alone; the assistant is there once the answer is shown.
                showAskAi = session.isRevealed || (session.examLevel == null && hintMode != com.warfarellen.netops.arena.model.HintMode.NONE)
            )

            if (session.canSkipCheck) {
                androidx.compose.material3.TextButton(
                    onClick = onSkipCheck,
                    modifier = Modifier.align(Alignment.End).padding(end = 8.dp).testTag("session_skip_check")
                ) { Text(stringResource(R.string.session_skip_check)) }
            }
            session.sourceNote?.takeIf { session.currentIndex == 0 }?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = PageGutter, vertical = 4.dp).testTag("session_source_note")
                )
            }

            if (question.challengeType == ChallengeType.TOPOLOGY_BUILD) {
                TopologyBuildWorkspaceContent(
                    session = session,
                    question = question,
                    onSelectTopologyNode = onSelectTopologyNode,
                    onUpdateTopologyNodeConfig = onUpdateTopologyNodeConfig,
                    onMoveTopologyNode = onMoveTopologyNode,
                    onArrangeTopology = onArrangeTopology,
                    onAddTopologyNode = onAddTopologyNode,
                    onDeleteTopologyNode = onDeleteTopologyNode,
                    onAddTopologyLink = onAddTopologyLink,
                    onToggleTopologyLink = onToggleTopologyLink,
                    onDeleteTopologyLink = onDeleteTopologyLink,
                    onResetTopologyGraph = onResetTopologyGraph,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = PageGutter, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item(key = "question_prompt", contentType = "prompt") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuestionHeaderBadges(question = question)
                            Text(
                                text = question.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Text(
                                text = question.scenario,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f)
                            )
                        }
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
                                    hint = com.warfarellen.netops.arena.ui.HintSanitizer.safe(question.inputHint, question.expectedAnswers),
                                    hintMode = hintMode,
                                    hintOpened = session.hintUsed,
                                    onOpenHint = onOpenHint,
                                    expectedAnswers = question.expectedAnswers,
                                    isRevealed = session.isRevealed,
                                    isCorrect = session.lastAnswerCorrect,
                                    onValueChange = onUpdateExactInput,
                                    onSubmit = onSubmitExactInput
                                )
                            }
                        }

                        ChallengeType.ORDERED_SEQUENCE -> {
                            item(key = "sequence_hint", contentType = "hint") {
                                Text(
                                    text = if (session.isRevealed) stringResource(R.string.challenge_session_razbor_poryadka) else stringResource(R.string.challenge_session_nazhimayte_shagi_v_pravilnom),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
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
                                    onAssignRight = onAssignMatchRight
                                )
                            }
                        }

                        ChallengeType.TOPOLOGY_FAULT_TAP -> {
                            item(key = "fault_tap", contentType = "fault_tap") {
                                val selectedHop = session.selectedFaultHopIndex?.let {
                                    question.topologyHops.getOrNull(it)
                                }
                                com.warfarellen.netops.arena.ui.components.InfoNote(
                                    text = when {
                                        session.isRevealed -> {
                                            val realHop = question.topologyHops.getOrNull(question.faultHopIndex)?.label ?: ""
                                            stringResource(R.string.challenge_session_tochka_otkaza, realHop)
                                        }
                                        selectedHop != null -> stringResource(R.string.challenge_session_vybran_uzel, selectedHop.label, selectedHop.role)
                                        else -> stringResource(R.string.challenge_session_izuchite_telemetriyu_i_nazhmite)
                                    },
                                    icon = Icons.Rounded.TouchApp
                                )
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
                }
            }

            session.finishError?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .gutter()
                        .testTag("session_finish_error")
                )
            }

            SessionActionBar(
                session = session,
                question = question,
                onSubmitExactInput = onSubmitExactInput,
                onResetSequence = onResetSequence,
                onSubmitSequence = onSubmitSequence,
                onClearMatchPairs = onClearMatchPairs,
                onSubmitMatchPairs = onSubmitMatchPairs,
                onSubmitFaultHop = onSubmitFaultHop,
                onResetTopologyGraph = onResetTopologyGraph,
                onSubmitTopologySolution = onSubmitTopologySolution,
                onNextQuestion = onNextQuestion,
                onExplain = onAskAssistant?.let { ask ->
                    {
                        val answer = when (question.challengeType) {
                            ChallengeType.EXACT_INPUT -> AppText.get(R.string.challenge_session_moy_otvet, session.exactInputText)
                            else -> AppText.get(if (session.lastAnswerCorrect) R.string.answer_given_correct else R.string.answer_given_wrong)
                        }
                        ask(
                            AppText.get(R.string.challenge_session_razberi_keys_tema_uslovie, question.title, question.topicId, question.scenario.take(600)) +
                                AppText.get(R.string.challenge_session_etalonnyy_razbor_obyasni_v, answer, question.postMortem.take(600))
                        )
                    }
                }
            )
        }
    }
}

/** Compact header: close, mode + case counter, combo/cache/bookmark, segmented progress. */
@Composable
private fun SessionHud(
    session: ActiveSessionState,
    question: ChallengeQuestion,
    isBookmarked: Boolean,
    showBookmark: Boolean,
    showCacheButton: Boolean,
    isCached: Boolean,
    onExit: () -> Unit,
    onToggleBookmark: () -> Unit,
    onCache: () -> Unit,
    showAskAi: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 4.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onExit,
                modifier = Modifier.testTag("session_close_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.challenge_session_vyyti_iz_sessii))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.domainLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.challenge_session_keys_iz_verno, session.currentIndex + 1, session.questions.size, session.correctCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (session.currentCombo >= 2) {
                MonoBadge(text = "x${session.currentCombo}", accent = AmberTertiary)
                Spacer(Modifier.width(4.dp))
            }
            if (showAskAi) com.warfarellen.netops.arena.ui.components.AskAiButton()
            if (showCacheButton || showBookmark) {
                var menuOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("session_more_button")) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.session_more))
                    }
                    androidx.compose.material3.DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (showBookmark) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(stringResource(R.string.challenge_session_v_zakladki)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                        contentDescription = null,
                                        tint = if (isBookmarked) AmberTertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = { menuOpen = false; onToggleBookmark() },
                                modifier = Modifier.testTag("bookmark_question_button")
                            )
                        }
                        if (showCacheButton) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(if (isCached) stringResource(R.string.challenge_session_zadacha_v_baze) else stringResource(R.string.challenge_session_sohranit_zadachu_v_bazu)) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isCached) Icons.Rounded.CheckCircle else Icons.Rounded.Storage,
                                        contentDescription = null,
                                        tint = if (isCached) EmeraldSecondary else MaterialTheme.colorScheme.primary
                                    )
                                },
                                enabled = !isCached,
                                onClick = { menuOpen = false; onCache() },
                                modifier = Modifier.testTag("cache_question_button")
                            )
                        }
                    }
                }
            }
        }
        SegmentedProgress(
            total = session.questions.size,
            done = session.currentIndex + if (session.isRevealed) 1 else 0,
            current = session.currentIndex,
            modifier = Modifier.gutter()
        )
    }
}

@Composable
private fun SegmentedProgress(total: Int, done: Int, current: Int, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        repeat(total.coerceAtLeast(1)) { i ->
            val color = when {
                i < done -> primary
                i == current -> primary.copy(alpha = 0.45f)
                else -> track
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(99.dp))
                    .background(color)
            )
        }
    }
}

/** Primary action for the current step, pinned to the bottom (thumb zone) for every question type. */
@Composable
private fun SessionActionBar(
    session: ActiveSessionState,
    question: ChallengeQuestion,
    onSubmitExactInput: () -> Unit,
    onResetSequence: () -> Unit,
    onSubmitSequence: () -> Unit,
    onClearMatchPairs: () -> Unit,
    onSubmitMatchPairs: () -> Unit,
    onSubmitFaultHop: () -> Unit,
    onResetTopologyGraph: () -> Unit,
    onSubmitTopologySolution: () -> Unit,
    onNextQuestion: () -> Unit,
    onExplain: (() -> Unit)? = null
) {
    StickyActionBar(applyNavigationBarInsets = false) {
        if (session.isRevealed) {
            if (onExplain != null) {
                OutlinedButton(
                    onClick = onExplain,
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("session_explain_ai"),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.challenge_session_razbor_ii))
                }
            }
            val isLast = session.currentIndex == session.questions.lastIndex
            PrimaryActionButton(
                text = if (isLast) stringResource(R.string.challenge_session_zavershit_smenu) else stringResource(R.string.challenge_session_sleduyuschiy_keys),
                tag = "next_question_button",
                trailingIcon = true,
                onClick = onNextQuestion
            )
            return@StickyActionBar
        }
        when (question.challengeType) {
            ChallengeType.EXACT_INPUT -> PrimaryActionButton(
                text = stringResource(R.string.challenge_session_proverit_vvod),
                tag = "submit_exact_button",
                enabled = session.exactInputText.isNotBlank(),
                onClick = onSubmitExactInput
            )
            ChallengeType.ORDERED_SEQUENCE -> {
                IconButton(
                    onClick = onResetSequence,
                    enabled = session.orderedSelection.isNotEmpty(),
                    modifier = Modifier.testTag("reset_sequence_button")
                ) { Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.challenge_session_sbrosit_poryadok)) }
                PrimaryActionButton(
                    text = stringResource(R.string.challenge_session_proverit_poryadok, session.orderedSelection.size, question.options.size),
                    tag = "submit_sequence_button",
                    enabled = session.orderedSelection.size == question.options.size,
                    onClick = onSubmitSequence
                )
            }
            ChallengeType.MATCH_PAIRS -> {
                IconButton(
                    onClick = onClearMatchPairs,
                    enabled = session.matchPairsSelection.isNotEmpty(),
                    modifier = Modifier.testTag("reset_match_pairs_button")
                ) { Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.challenge_session_sbrosit_pary)) }
                PrimaryActionButton(
                    text = stringResource(R.string.challenge_session_proverit_pary, session.matchPairsSelection.size, question.matchPairs.size),
                    tag = "submit_match_pairs_button",
                    enabled = session.matchPairsSelection.size == question.matchPairs.size && question.matchPairs.isNotEmpty(),
                    onClick = onSubmitMatchPairs
                )
            }
            ChallengeType.TOPOLOGY_FAULT_TAP -> PrimaryActionButton(
                text = stringResource(R.string.challenge_session_podtverdit_sboynyy_uzel),
                tag = "submit_fault_hop_button",
                enabled = session.selectedFaultHopIndex != null,
                onClick = onSubmitFaultHop
            )
            ChallengeType.TOPOLOGY_BUILD -> {
                IconButton(
                    onClick = onResetTopologyGraph,
                    modifier = Modifier.testTag("session_topo_reset_button")
                ) { Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.challenge_session_sbrosit_shemu)) }
                PrimaryActionButton(
                    text = stringResource(R.string.challenge_session_proverit_reshenie),
                    tag = "submit_topology_button",
                    enabled = session.activeTopologyGraph != null,
                    onClick = onSubmitTopologySolution
                )
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.PrimaryActionButton(
    text: String,
    tag: String,
    enabled: Boolean = true,
    trailingIcon: Boolean = false,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .weight(1f)
            .height(52.dp)
            .testTag(tag),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Text(text = text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        if (trailingIcon) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
/**
 * Topology build task in portrait: tabs split the brief, the canvas (which then gets almost the whole
 * screen height) and the node config inspector, instead of one very long scroll.
 */
@Composable
private fun TopologyBuildWorkspaceContent(
    session: ActiveSessionState,
    question: ChallengeQuestion,
    onSelectTopologyNode: (String?) -> Unit,
    onUpdateTopologyNodeConfig: (String, TopologyDeviceConfig) -> Unit,
    onMoveTopologyNode: (String, Float, Float) -> Unit,
    onArrangeTopology: () -> Unit,
    onAddTopologyNode: (String, TopologyNodeType) -> Unit,
    onDeleteTopologyNode: (String) -> Unit,
    onAddTopologyLink: (String, String) -> Unit,
    onToggleTopologyLink: (String) -> Unit,
    onDeleteTopologyLink: (String) -> Unit,
    onResetTopologyGraph: () -> Unit,
    modifier: Modifier = Modifier
) {
    val workGraph = session.activeTopologyGraph
    val objective = question.topologyObjective
    var showHint by remember(question.id) { mutableStateOf(false) }
    var paletteType by remember(question.id) { mutableStateOf(TopologyNodeType.ROUTER) }
    var paletteLabel by remember(question.id) { mutableStateOf("") }
    var tab by rememberSaveable(question.id) { mutableIntStateOf(0) }

    val requirementLines = remember(workGraph?.nodes, objective) {
        val labelMap = workGraph?.nodes?.associate { it.id to it.label }.orEmpty()
        objective?.describeRequirementsRu(labelMap).orEmpty()
    }
    val hasInspector = workGraph != null && objective != null && workGraph.nodes.isNotEmpty() &&
        (objective.allowEditNodeConfig || objective.requiredNodeConfigs.isNotEmpty())

    LaunchedEffect(session.isRevealed) {
        if (session.isRevealed) tab = 0
    }

    Column(modifier = modifier) {
        PrimaryTabRow(
            selectedTabIndex = tab.coerceAtMost(if (hasInspector) 2 else 1),
            containerColor = MaterialTheme.colorScheme.background
        ) {
            Tab(
                selected = tab == 0,
                onClick = { tab = 0 },
                text = { Text(if (session.isRevealed) stringResource(R.string.challenge_session_itog) else stringResource(R.string.challenge_session_zadanie)) },
                modifier = Modifier.testTag("session_topo_tab_brief")
            )
            Tab(
                selected = tab == 1,
                onClick = { tab = 1 },
                text = { Text(stringResource(R.string.challenge_session_shema)) },
                modifier = Modifier.testTag("session_topo_tab_canvas")
            )
            if (hasInspector) {
                Tab(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    text = { Text(stringResource(R.string.challenge_session_uzly)) },
                    modifier = Modifier.testTag("session_topo_tab_nodes")
                )
            }
        }

        when (tab) {
            0 -> LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = PageGutter, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                session.topologyEvaluation?.let { eval ->
                    item(key = "topo_eval", contentType = "topo_eval") { TopologyEvaluationCard(eval) }
                }
                if (session.isRevealed) {
                    item(key = "topo_post_mortem", contentType = "post_mortem") {
                        PostMortemRevealCard(
                            visible = true,
                            wasRight = session.lastAnswerCorrect,
                            postMortem = question.postMortem
                        )
                    }
                }
                item(key = "topo_brief", contentType = "brief") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuestionHeaderBadges(question = question)
                        Text(
                            text = question.title,
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = question.scenario,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (requirementLines.isNotEmpty()) {
                    item(key = "topo_requirements", contentType = "requirements") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("session_topo_requirements_collapsible"),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Checklist, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        stringResource(R.string.challenge_session_trebovaniya_tz),
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    MonoBadge(text = "${requirementLines.size}")
                                }
                                requirementLines.forEachIndexed { i, req ->
                                    Row {
                                        Text(
                                            text = "${i + 1}.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.width(24.dp)
                                        )
                                        Text(
                                            text = req,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (!objective?.hintRu.isNullOrBlank()) {
                    item(key = "topo_hint", contentType = "hint") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { showHint = !showHint }) {
                                Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp), tint = AmberTertiary)
                                Spacer(Modifier.width(6.dp))
                                Text(if (showHint) stringResource(R.string.challenge_session_skryt_podskazku) else stringResource(R.string.challenge_session_pokazat_podskazku))
                            }
                            AnimatedVisibility(visible = showHint) {
                                Text(
                                    text = objective?.hintRu.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AmberTertiary
                                )
                            }
                        }
                    }
                }
                if (!session.isRevealed && workGraph != null) {
                    item(key = "topo_go_canvas", contentType = "action") {
                        OutlinedButton(
                            onClick = { tab = 1 },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.challenge_session_otkryt_shemu_uzlov, workGraph.nodes.size))
                        }
                    }
                }
            }

            1 -> BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val canvasHeight = (maxHeight - if (objective?.allowAddNode == true && !session.isRevealed) 250.dp else 180.dp)
                    .coerceAtLeast(300.dp)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (workGraph == null || objective == null) {
                        Text(
                            stringResource(R.string.challenge_session_shema_nedostupna_dlya_etogo),
                            modifier = Modifier.gutter(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        return@Column
                    }
                    if (objective.allowAddNode && !session.isRevealed) {
                        ChipStrip(modifier = Modifier.testTag("session_topo_palette_collapsible")) {
                            items(TopologyNodeType.entries.size) { i ->
                                val nodeType = TopologyNodeType.entries[i]
                                FilterChip(
                                    selected = paletteType == nodeType,
                                    onClick = { paletteType = nodeType },
                                    label = { Text(nodeType.titleRu) },
                                    modifier = Modifier.testTag("session_node_type_${nodeType.name}")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .gutter()
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = paletteLabel,
                                onValueChange = { paletteLabel = it },
                                placeholder = { Text(stringResource(R.string.challenge_session_imya_uzla_napr_fw)) },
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
                                    .height(54.dp)
                                    .testTag("session_add_topo_node"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.challenge_session_uzel))
                            }
                        }
                    }
                    val highlightedPath = remember(workGraph, objective) {
                        val src = objective.sourceNodeId
                        val dst = objective.targetNodeId
                        if (src != null && dst != null) TopologyEngine.shortestPath(workGraph, src, dst) else emptyList()
                    }
                    InteractiveTopologyCanvas(
                        graph = workGraph,
                        canvasHeight = canvasHeight,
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
                        onArrange = onArrangeTopology,
                        modifier = Modifier.gutter()
                    )
                }
            }

            else -> Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PageGutter, vertical = 12.dp)
            ) {
                if (workGraph != null && objective != null) {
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
        }
    }
}

@Composable
private fun TopologyEvaluationCard(eval: com.warfarellen.netops.arena.model.TopologyEvaluation) {
    val accent = if (eval.passed) EmeraldSecondary else CrimsonError
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = accent.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (eval.passed) stringResource(R.string.challenge_session_proverka_grafa_i_nastroek) else stringResource(R.string.challenge_session_narusheny_trebovaniya_topologii),
                style = MaterialTheme.typography.titleSmall,
                color = accent
            )
            eval.passedChecks.forEach { okLine ->
                Text("✓ $okLine", style = MaterialTheme.typography.bodyMedium, color = EmeraldSecondary)
            }
            eval.failedChecks.forEach { failLine ->
                Text("✕ $failLine", style = MaterialTheme.typography.bodyMedium, color = CrimsonError)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionHeaderBadges(question: ChallengeQuestion) {
    val formatLabel = when (question.challengeType) {
        ChallengeType.EXACT_INPUT -> stringResource(R.string.challenge_session_ruchnoy_vvod)
        ChallengeType.ORDERED_SEQUENCE -> stringResource(R.string.challenge_session_poryadok_shagov)
        ChallengeType.MATCH_PAIRS -> stringResource(R.string.challenge_session_pary_1_k_1)
        ChallengeType.TOPOLOGY_FAULT_TAP -> stringResource(R.string.challenge_session_naydite_sboy_na_sheme)
        ChallengeType.TOPOLOGY_BUILD -> if (question.topologyObjective?.allowAddNode == true) stringResource(R.string.challenge_session_postroenie_seti_po_tz) else stringResource(R.string.challenge_session_nastroyka_topologii)
    }
    val diffLabel = when (question.difficulty) {
        1 -> "L1"
        2 -> "L2"
        else -> "L3"
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        MonoBadge(text = question.domain.shortCode)
        MonoBadge(text = diffLabel, accent = EmeraldSecondary)
        MonoBadge(text = formatLabel, accent = AmberTertiary)
        if (question.standardRef.isNotBlank()) {
            MonoBadge(text = question.standardRef, accent = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Pairs in portrait: tap a term, the candidate values unfold right below it, so the user never
 * scrolls between two long columns. Assigned values show inline; reveal marks each pair.
 */
@Composable
private fun MatchPairsBoard(
    question: ChallengeQuestion,
    quizEngine: QuizEngineContract,
    selection: Map<Int, Int>,
    activeLeftIndex: Int?,
    isRevealed: Boolean,
    onSelectLeft: (Int) -> Unit,
    onAssignRight: (Int) -> Unit
) {
    val pairs = question.matchPairs
    val shuffledRightIndices = remember(question.id, pairs.size, quizEngine) {
        quizEngine.shuffledRightIndices(question.id, pairs.size)
    }
    val reverseAssignment = remember(selection) {
        selection.entries.associate { (l, r) -> r to l }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!isRevealed) {
            Text(
                text = stringResource(R.string.challenge_session_vyberite_termin_nizhe_poyavyatsya),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        pairs.forEachIndexed { leftIdx, (leftText, expectedRight) ->
            val assignedRightIdx = selection[leftIdx]
            val isActive = activeLeftIndex == leftIdx && !isRevealed
            val isMatchedCorrect = isRevealed && assignedRightIdx == leftIdx
            val borderColor = when {
                isRevealed && isMatchedCorrect -> EmeraldSecondary
                isRevealed -> CrimsonError
                isActive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.outlineVariant
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
                else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(if (isActive || isRevealed) 1.5.dp else 1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Surface(
                        onClick = { onSelectLeft(leftIdx) },
                        enabled = !isRevealed,
                        color = Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("match_left_$leftIdx")
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NumberDot(
                                    text = "${leftIdx + 1}",
                                    filled = isActive || assignedRightIdx != null,
                                    color = when {
                                        isRevealed && isMatchedCorrect -> EmeraldSecondary
                                        isRevealed -> CrimsonError
                                        else -> MaterialTheme.colorScheme.primary
                                    }
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = leftText,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (assignedRightIdx != null) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 40.dp)) {
                                    Icon(
                                        Icons.Rounded.Link,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = if (isRevealed && !isMatchedCorrect) CrimsonError else EmeraldSecondary
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = pairs.getOrNull(assignedRightIdx)?.second.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isRevealed && !isMatchedCorrect) CrimsonError else EmeraldSecondary
                                    )
                                }
                            } else if (!isRevealed && !isActive) {
                                Text(
                                    text = stringResource(R.string.challenge_session_nazhmite_chtoby_vybrat_znachenie),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 40.dp)
                                )
                            }
                            if (isRevealed && !isMatchedCorrect) {
                                Text(
                                    text = stringResource(R.string.challenge_session_verno, expectedRight),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AmberTertiary,
                                    modifier = Modifier.padding(start = 40.dp)
                                )
                            }
                        }
                    }
                    AnimatedVisibility(visible = isActive) {
                        Column(
                            modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            shuffledRightIndices.forEach { originalRightIdx ->
                                val linkedLeftIdx = reverseAssignment[originalRightIdx]
                                val takenByOther = linkedLeftIdx != null && linkedLeftIdx != leftIdx
                                val chosenHere = linkedLeftIdx == leftIdx
                                Surface(
                                    onClick = { onAssignRight(originalRightIdx) },
                                    shape = MaterialTheme.shapes.medium,
                                    color = when {
                                        chosenHere -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = if (chosenHere) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("match_right_$originalRightIdx")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = pairs[originalRightIdx].second,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (takenByOther) MaterialTheme.colorScheme.onSurfaceVariant
                                            else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (takenByOther) {
                                            Spacer(Modifier.width(8.dp))
                                            MonoBadge(text = "#${linkedLeftIdx!! + 1}", accent = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NumberDot(text: String, filled: Boolean, color: Color) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(if (filled) color else MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (filled) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ExactInputAnswerSection(
    value: String,
    hint: String,
    hintMode: com.warfarellen.netops.arena.model.HintMode,
    hintOpened: Boolean,
    onOpenHint: () -> Unit,
    expectedAnswers: List<String>,
    isRevealed: Boolean,
    isCorrect: Boolean,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val visibleHint = when (hintMode) {
        com.warfarellen.netops.arena.model.HintMode.SHOWN -> hint
        com.warfarellen.netops.arena.model.HintMode.ON_REQUEST -> if (hintOpened) hint else ""
        com.warfarellen.netops.arena.model.HintMode.NONE -> ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = !isRevealed,
            singleLine = true,
            label = { Text(stringResource(R.string.challenge_session_vash_otvet)) },
            placeholder = {
                Text(
                    text = visibleHint.ifBlank { stringResource(R.string.challenge_session_cli_ip_cidr_chislo) },
                    fontFamily = JetBrainsMonoFontFamily
                )
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMonoFontFamily),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (!isRevealed && value.isNotBlank()) onSubmit() }),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("exact_answer_input")
        )

        if (!isRevealed && hint.isNotBlank()) {
            when (hintMode) {
                com.warfarellen.netops.arena.model.HintMode.ON_REQUEST -> if (!hintOpened) {
                    TextButton(onClick = onOpenHint, modifier = Modifier.testTag("exact_hint_button")) {
                        Text(stringResource(R.string.challenge_session_hint_request))
                    }
                } else {
                    Text(stringResource(R.string.challenge_session_hint_shown, hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                com.warfarellen.netops.arena.model.HintMode.NONE -> Text(
                    stringResource(R.string.challenge_session_hint_none),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                com.warfarellen.netops.arena.model.HintMode.SHOWN -> Unit
            }
        }

        if (isRevealed) {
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
                        text = if (isCorrect) stringResource(R.string.challenge_session_verno_2) else stringResource(R.string.challenge_session_ozhidalos, expected),
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = JetBrainsMonoFontFamily,
                        color = accent
                    )
                    if (!isCorrect && value.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.challenge_session_vash_vvod, value.trim()),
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
                        text = if (wasRight) stringResource(R.string.challenge_session_vernaya_diagnostika_post_mortem) else stringResource(R.string.challenge_session_razbor_incidenta_post_mortem),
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
                        text = stringResource(R.string.challenge_session_vernyy_shag, expectedOrder),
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
    isPreparingReplay: Boolean,
    replayError: String?,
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
                    contentDescription = stringResource(R.string.challenge_session_itog_raunda),
                    tint = accent,
                    modifier = Modifier.size(48.dp)
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = when {
                session.correctCount == 0 -> stringResource(R.string.challenge_session_zadacha_ne_reshena)
                percent == 100 -> "Zero Packet Loss!"
                percent >= 75 -> stringResource(R.string.challenge_session_otlichnaya_smena)
                percent >= 50 -> stringResource(R.string.challenge_session_incident_lokalizovan)
                else -> stringResource(R.string.challenge_session_chastichnoe_reshenie)
            },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (session.correctCount == 0) {
                stringResource(R.string.challenge_session_0_iz_verno_bally, session.mode.titleRu, total)
            } else {
                stringResource(R.string.challenge_session_iz_verno, session.mode.titleRu, session.correctCount, total, percent)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = if (session.correctCount == 0) CrimsonError else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        session.coursePassed?.let { passed ->
            Spacer(Modifier.height(16.dp))
            com.warfarellen.netops.arena.ui.components.InfoNote(
                text = when {
                    passed && session.courseStepKey?.endsWith("#final") == true -> stringResource(R.string.challenge_session_itogovyy_kontrol_sdan_tema)
                    passed -> stringResource(R.string.challenge_session_shag_proyden_sleduyuschiy_shag)
                    session.courseStepKey?.endsWith("#final") == true -> stringResource(R.string.challenge_session_nuzhno_75_povtorite_shagi)
                    else -> stringResource(R.string.challenge_session_nuzhno_2_3_vernyh)
                } + if (session.isSkipXpDeducted) "\n" + stringResource(R.string.session_skip_deducted) else "",
                icon = Icons.Rounded.EmojiEvents,
                accent = if (passed) EmeraldSecondary else AmberTertiary,
                modifier = Modifier.testTag("course_result")
            )
        }
        session.examPassed?.let { passed ->
            Spacer(Modifier.height(16.dp))
            com.warfarellen.netops.arena.ui.components.InfoNote(
                text = if (passed) AppText.get(R.string.challenge_session_ekzamen_sdan_uroven_podtverzhden, session.examLevel?.titleRu)
                else stringResource(R.string.challenge_session_ekzamen_ne_sdan_nuzhno),
                icon = Icons.Rounded.EmojiEvents,
                accent = if (passed) EmeraldSecondary else AmberTertiary,
                modifier = Modifier.testTag("exam_result")
            )
        }

        Spacer(Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SummaryMetricCard(
                label = stringResource(R.string.challenge_session_polucheno_xp),
                value = if (session.earnedXp > 0) "+${session.earnedXp}" else "0",
                accent = if (session.earnedXp > 0) CyanPrimary else CrimsonError,
                modifier = Modifier.weight(1f)
            )
            SummaryMetricCard(
                label = stringResource(R.string.challenge_session_maks_kombo),
                value = "x${session.maxCombo}",
                accent = AmberTertiary,
                modifier = Modifier.weight(1f)
            )
            SummaryMetricCard(
                label = stringResource(R.string.challenge_session_vremya),
                value = stringResource(R.string.challenge_session_s, session.elapsedSec),
                accent = EmeraldSecondary,
                modifier = Modifier.weight(1f)
            )
        }

        // Built-in tasks have no generation; tasks of several generations cannot be rated together.
        val runs = com.warfarellen.netops.arena.ui.components.LocalAiRatings.current.runs
        session.questions.mapNotNull { runs[it.id] }.distinct().singleOrNull()?.let {
            Spacer(Modifier.height(12.dp))
            com.warfarellen.netops.arena.ui.components.RateGeneration(it)
        }
        Spacer(Modifier.height(28.dp))

        Button(
            onClick = onReplay,
            enabled = !isPreparingReplay,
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
            com.warfarellen.netops.arena.ui.components.BusyButtonIcon(isPreparingReplay, Icons.Rounded.Refresh, size = 24.dp)
            Text(
                text = if (isPreparingReplay) stringResource(R.string.progress_quiz) else when (session.mode) {
                    GameMode.SUBNET_BLITZ -> stringResource(R.string.challenge_session_novaya_generaciya_zadach)
                    GameMode.AI_QUIZ -> stringResource(R.string.challenge_session_novyy_ai_kviz)
                    else -> stringResource(R.string.challenge_session_sygrat_esche_raund)
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }

        replayError?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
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
            Text(stringResource(R.string.challenge_session_vernutsya_v_noc), style = MaterialTheme.typography.labelLarge)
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
