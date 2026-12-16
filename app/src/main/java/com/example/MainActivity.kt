package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.NetOpsRepository
import com.example.data.ai.AiConfigStore
import com.example.data.local.NetOpsDatabase
import com.example.engine.NetOpsEngines
import com.example.engine.anatomy.DeviceArchitectureType
import com.example.model.GameMode
import com.example.model.ManualSection
import com.example.ui.NetOpsUiState
import com.example.ui.NetOpsViewModel
import com.example.ui.NetOpsViewModelFactory
import com.example.ui.screens.ArenaHomeScreen
import com.example.ui.screens.ChallengeSessionScreen
import com.example.ui.screens.DeviceAnatomyScreen
import com.example.ui.screens.LiveNetworkSessionOverlay
import com.example.ui.screens.LiveSimLobbyScreen
import com.example.ui.screens.ManualScreen
import com.example.ui.screens.PacketLabScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.QuizManagerScreen
import com.example.ui.screens.TopologyStudioScreen
import com.example.ui.screens.TracksScreen
import com.example.ui.theme.NetOpsArenaTheme

enum class TopDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    ARENA("arena", "Арена", Icons.Rounded.Terminal, Icons.Outlined.Terminal),
    TRACKS("tracks", "Карта", Icons.Rounded.Route, Icons.Outlined.Route),
    LIVE_SIM("live_sim", "Сеть AI", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
    MANUAL("manual", "Справка", Icons.Rounded.Book, Icons.Outlined.Book)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val viewModel: NetOpsViewModel = viewModel(
                factory = remember(context) {
                    val engines = NetOpsEngines()
                    val db = NetOpsDatabase.getInstance(context)
                    NetOpsViewModelFactory(
                        repository = NetOpsRepository(db.netOpsDao(), engines),
                        aiConfigStore = AiConfigStore(context),
                        engines = engines
                    )
                }
            )
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            NetOpsArenaTheme(
                darkTheme = uiState.isDarkTheme,
                dynamicColor = uiState.useDynamicColor
            ) {
                val activeSession = uiState.activeSession
                val activeLiveSim = uiState.liveSimSession
                val activePacketLab = uiState.packetLabProtocolId
                val activeAnatomyType = uiState.deviceAnatomyType

                when {
                    uiState.isProfileOpen -> {
                        ProfileScreen(
                            uiState = uiState,
                            onUpdateCallsign = viewModel::updateCallsign,
                            onToggleTheme = viewModel::toggleTheme,
                            onToggleDynamicColor = viewModel::toggleDynamicColor,
                            onResetProgress = viewModel::resetProgress,
                            onOpenRecommendedTopic = { topicId ->
                                viewModel.closeProfile()
                                viewModel.startSession(GameMode.TRACK_DRILL, focusTopicId = topicId)
                            },
                            onSaveAiCachePrefs = viewModel::saveAiCachePrefs,
                            onClearAiCache = viewModel::clearAiCachedQuestions,
                            onClose = viewModel::closeProfile
                        )
                    }
                    uiState.isQuizManagerOpen -> {
                        QuizManagerScreen(
                            uiState = uiState,
                            topologyEngine = viewModel.engines.topology,
                            onSaveQuestion = viewModel::saveEditedQuestion,
                            onDeleteOrHideQuestion = viewModel::deleteOrHideQuestion,
                            onRestoreBuiltInQuestion = viewModel::restoreBuiltInQuestion,
                            onRestoreAllBuiltInQuestions = viewModel::restoreAllBuiltInQuestions,
                            onGenerateOrEditWithAi = viewModel::generateOrEditQuestionWithAi,
                            onClearAiDraft = viewModel::clearQuizEditorAiDraft,
                            onClearAiError = viewModel::clearQuizEditorAiError,
                            onSaveAiCachePrefs = viewModel::saveAiCachePrefs,
                            onClearAiCache = viewModel::clearAiCachedQuestions,
                            onClose = viewModel::closeQuizManager
                        )
                    }
                    uiState.isTopologyStudioOpen -> {
                        TopologyStudioScreen(
                            uiState = uiState,
                            onUpdateGraph = viewModel::updateStudioTopology,
                            onSelectNode = viewModel::selectStudioNode,
                            onUpdateNodeConfig = viewModel::updateStudioNodeConfig,
                            onGenerateWithAi = viewModel::generateStudioTopologyWithAi,
                            onImportJson = viewModel::importStudioTopologyJson,
                            onSaveTopology = viewModel::saveStudioTopology,
                            onLoadSavedTopology = viewModel::loadSavedTopology,
                            onDeleteSavedTopology = viewModel::deleteSavedTopology,
                            onClearStatus = viewModel::clearStudioStatus,
                            onExit = viewModel::closeTopologyStudio,
                            onSelectDifficulty = viewModel::setDifficulty,
                            onStartAiTopologyChallenge = viewModel::startAiTopologyChallenge,
                            onClearTopologyMissionError = viewModel::clearTopologyMissionError,
                            onCreateTaskFromStudio = viewModel::createTopologyTaskFromStudio,
                            onOpenApiSettings = viewModel::closeTopologyStudio
                        )
                    }
                    activePacketLab != null -> {
                        PacketLabScreen(
                            initialProtocolId = activePacketLab,
                            packetEngine = viewModel.engines.packet,
                            protocols = uiState.protocols,
                            hiddenBuiltInProtocolIds = uiState.hiddenBuiltInProtocolIds,
                            onSaveProtocol = viewModel::saveProtocolBlueprint,
                            onDeleteOrHideProtocol = viewModel::deleteOrHideProtocol,
                            onRestoreBuiltInProtocol = viewModel::restoreBuiltInProtocol,
                            onRestoreAllProtocols = viewModel::restoreAllBuiltInProtocols,
                            onCompleteLabRound = { protoName, correctCount, totalCount, xpEarned ->
                                viewModel.completePacketLabRound(
                                    protocolName = protoName,
                                    correctCount = correctCount,
                                    totalCount = totalCount,
                                    xpEarned = xpEarned
                                )
                            },
                            onExit = viewModel::closePacketLab
                        )
                    }
                    activeAnatomyType != null -> {
                        DeviceAnatomyScreen(
                            initialDeviceType = activeAnatomyType,
                            anatomyEngine = viewModel.engines.anatomy,
                            architectures = uiState.anatomyArchitectures,
                            hiddenBuiltInScenarioIds = uiState.hiddenBuiltInAnatomyScenarioIds,
                            onSaveScenario = viewModel::saveAnatomyScenario,
                            onDeleteOrHideScenario = viewModel::deleteOrHideAnatomyScenario,
                            onRestoreBuiltInScenario = viewModel::restoreBuiltInAnatomyScenario,
                            onRestoreAllScenarios = viewModel::restoreAllBuiltInAnatomyScenarios,
                            onAwardCheckXp = viewModel::completeDeviceAnatomyCheck,
                            onExit = viewModel::closeDeviceAnatomy
                        )
                    }
                    activeLiveSim != null -> {
                        LiveNetworkSessionOverlay(
                            sim = activeLiveSim,
                            onSendCommand = { cmd -> viewModel.sendLiveSimCommand(cmd) },
                            onRequestPostMortem = {
                                viewModel.sendLiveSimCommand("", requestFinalPostMortem = true)
                            },
                            onUpdateTopology = viewModel::updateLiveSimTopology,
                            onUpdateNodeConfig = viewModel::updateLiveSimNodeConfig,
                            onRestart = {
                                viewModel.startLiveSimulation(
                                    difficulty = activeLiveSim.difficulty,
                                    focusLabel = activeLiveSim.focusLabel
                                )
                            },
                            onExit = viewModel::closeLiveSim
                        )
                    }
                    activeSession != null -> {
                        ChallengeSessionScreen(
                            session = activeSession,
                            bookmarkedIds = uiState.bookmarkedQuestionIds,
                            quizEngine = viewModel.engines.quiz,
                            onUpdateExactInput = viewModel::updateExactInput,
                            onSubmitExactInput = viewModel::submitExactInput,
                            onToggleSequenceOption = viewModel::toggleSequenceOption,
                            onResetSequence = viewModel::resetSequence,
                            onSubmitSequence = viewModel::submitSequence,
                            onSelectMatchLeft = viewModel::selectMatchLeft,
                            onAssignMatchRight = viewModel::assignMatchRight,
                            onClearMatchPairs = viewModel::clearMatchPairs,
                            onSubmitMatchPairs = viewModel::submitMatchPairs,
                            onSelectFaultHop = viewModel::selectFaultHop,
                            onSubmitFaultHop = viewModel::submitFaultHop,
                            onSelectTopologyNode = viewModel::selectQuestionTopologyNode,
                            onUpdateTopologyNodeConfig = viewModel::updateQuestionNodeConfig,
                            onMoveTopologyNode = viewModel::moveQuestionTopologyNode,
                            onAddTopologyLink = viewModel::addQuestionTopologyLink,
                            onToggleTopologyLink = viewModel::toggleQuestionTopologyLink,
                            onDeleteTopologyLink = viewModel::deleteQuestionTopologyLink,
                            onResetTopologyGraph = viewModel::resetQuestionTopologyGraph,
                            onSubmitTopologySolution = viewModel::submitTopologySolution,
                            onNextQuestion = viewModel::nextQuestion,
                            onToggleBookmark = viewModel::toggleBookmark,
                            onReplay = {
                                if (activeSession.mode == GameMode.AI_QUIZ) {
                                    viewModel.startAiQuiz(
                                        focusLabel = activeSession.domainLabel.removePrefix("AI Квиз • ").trim(),
                                        difficulty = activeSession.difficulty
                                    )
                                } else {
                                    viewModel.startSession(
                                        mode = activeSession.mode,
                                        focusDomain = activeSession.focusDomain,
                                        focusCategoryId = activeSession.focusCategoryId,
                                        focusTopicId = activeSession.focusTopicId,
                                        difficultyOverride = activeSession.difficulty
                                    )
                                }
                            },
                            onExit = viewModel::closeSession,
                            persistedQuestionIds = uiState.persistedQuestionIds,
                            onCacheQuestionToBank = viewModel::cacheQuestionToBank,
                            onAddTopologyNode = viewModel::addQuestionTopologyNode,
                            onDeleteTopologyNode = viewModel::deleteQuestionTopologyNode
                        )
                    }
                    else -> {
                        NetOpsMainShell(
                            uiState = uiState,
                            viewModel = viewModel
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NetOpsMainShell(
    uiState: NetOpsUiState,
    viewModel: NetOpsViewModel
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: TopDestination.ARENA.route

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 680.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            tonalElevation = 0.dp
                        ) {
                            TopDestination.entries.forEach { dest ->
                                val selected = currentRoute == dest.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateToTab(dest.route) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = dest.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = dest.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag("nav_${dest.route}")
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        TopDestination.entries.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateToTab(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = { Text(dest.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = TopDestination.ARENA.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 760.dp)
                    ) {
                        composable(TopDestination.ARENA.route) {
                            ArenaHomeScreen(
                                uiState = uiState,
                                onStartMode = { mode -> viewModel.startSession(mode) },
                                onStartAiQuiz = { focus, diff ->
                                    viewModel.startAiQuiz(focusLabel = focus, difficulty = diff)
                                },
                                onClearAiQuizError = viewModel::clearAiQuizError,
                                onSelectDifficulty = viewModel::setDifficulty,
                                onOpenLiveSimTab = { navigateToTab(TopDestination.LIVE_SIM.route) },
                                onOpenPacketLab = { protoId -> viewModel.openPacketLab(protoId) },
                                onOpenDeviceAnatomy = { viewModel.openDeviceAnatomy(DeviceArchitectureType.SWITCH_L2) },
                                onOpenTheory = {
                                    viewModel.openManualSection(ManualSection.THEORY_NETWORK)
                                    navigateToTab(TopDestination.MANUAL.route)
                                },
                                onOpenTopologyStudio = viewModel::openTopologyStudio,
                                onOpenQuizManager = viewModel::openQuizManager,
                                onOpenProfile = viewModel::openProfile,
                                onToggleTheme = viewModel::toggleTheme,
                                onStartAiTopologyChallenge = viewModel::startAiTopologyChallenge,
                                onClearTopologyMissionError = viewModel::clearTopologyMissionError,
                                onSaveAiCachePrefs = viewModel::saveAiCachePrefs,
                                onClearAiCache = viewModel::clearAiCachedQuestions
                            )
                        }
                        composable(TopDestination.TRACKS.route) {
                            TracksScreen(
                                uiState = uiState,
                                onStartCategoryDrill = { catId ->
                                    viewModel.startSession(GameMode.TRACK_DRILL, focusCategoryId = catId)
                                },
                                onStartTopicQuiz = { topicId ->
                                    viewModel.startSession(GameMode.TRACK_DRILL, focusTopicId = topicId)
                                },
                                onStartAiQuizForTopic = { topicTitle ->
                                    if (uiState.aiConfig.isConfigured) {
                                        viewModel.startAiQuiz(
                                            focusLabel = topicTitle,
                                            difficulty = uiState.selectedDifficulty
                                        )
                                    } else {
                                        navigateToTab(TopDestination.LIVE_SIM.route)
                                    }
                                },
                                onStartSmartDrill = {
                                    viewModel.startSession(GameMode.TRACK_DRILL)
                                },
                                onLaunchLiveSimForTopic = { topicTitle ->
                                    if (uiState.aiConfig.isConfigured) {
                                        viewModel.startLiveSimulation(
                                            difficulty = uiState.selectedDifficulty,
                                            focusLabel = topicTitle
                                        )
                                    } else {
                                        navigateToTab(TopDestination.LIVE_SIM.route)
                                    }
                                },
                                onOpenPacketLab = { protoId -> viewModel.openPacketLab(protoId) },
                                onOpenTopicInManual = { topicId ->
                                    viewModel.openManualForTopic(topicId)
                                    navigateToTab(TopDestination.MANUAL.route)
                                },
                                onGenerateWithAi = viewModel::generateCurriculumWithAi,
                                onImportJson = viewModel::importCurriculumFromJson,
                                onSaveTopic = viewModel::saveTopic,
                                onDeleteTopic = viewModel::deleteCustomTopic,
                                onSaveCategory = viewModel::saveCategory,
                                onDeleteCategory = viewModel::deleteCustomCategory,
                                onClearStudioStatus = viewModel::clearCurriculumStatus,
                                onRestoreAllCurriculumBuiltIns = viewModel::restoreAllCurriculumBuiltIns,
                                onOpenQuizManager = viewModel::openQuizManager
                            )
                        }
                        composable(TopDestination.LIVE_SIM.route) {
                            LiveSimLobbyScreen(
                                uiState = uiState,
                                onSelectDifficulty = viewModel::setDifficulty,
                                onSaveAiConfig = viewModel::saveAiConfig,
                                onTestAiConnection = viewModel::testAiConnection,
                                onStartSimulation = { difficulty, focus ->
                                    viewModel.startLiveSimulation(difficulty, focus)
                                },
                                onStartAiQuiz = { difficulty, focus ->
                                    viewModel.startAiQuiz(focusLabel = focus, difficulty = difficulty)
                                },
                                onStartAiTopologyChallenge = viewModel::startAiTopologyChallenge,
                                onSaveAiCachePrefs = viewModel::saveAiCachePrefs,
                                onClearAiCache = viewModel::clearAiCachedQuestions
                            )
                        }
                        composable(TopDestination.MANUAL.route) {
                            ManualScreen(
                                uiState = uiState,
                                onIpChange = viewModel::updateCalcIp,
                                onPrefixChange = viewModel::updateCalcPrefix,
                                onAddNote = viewModel::addNote,
                                onUpdateNote = viewModel::updateNote,
                                onDeleteNote = viewModel::deleteNote,
                                onOpenPacketLab = { protoId -> viewModel.openPacketLab(protoId) },
                                onOpenDeviceAnatomy = { archType -> viewModel.openDeviceAnatomy(archType) },
                                onGenerateArticleAnatomy = viewModel::generateArticleAnatomyWithAi,
                                onClearArticleAnatomy = viewModel::clearArticleAnatomy,
                                onClearArticleAnatomyError = viewModel::clearArticleAnatomyError,
                                onSaveArticle = viewModel::saveManualArticle,
                                onDeleteOrHideArticle = viewModel::deleteOrHideManualArticle,
                                onRestoreBuiltInArticle = viewModel::restoreBuiltInManualArticle,
                                onRestoreAllArticles = viewModel::restoreAllBuiltInArticles,
                                onGenerateOrEditArticleWithAi = viewModel::generateOrEditArticleWithAi,
                                onClearArticleEditorAiDraft = viewModel::clearArticleEditorAiDraft,
                                onClearArticleEditorAiError = viewModel::clearArticleEditorAiError,
                                onConsumeFocusedTopic = viewModel::clearFocusedManualTopic
                            )
                        }
                    }
                }
            }
        }
    }
}
