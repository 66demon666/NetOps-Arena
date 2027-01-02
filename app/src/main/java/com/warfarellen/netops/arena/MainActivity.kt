package com.warfarellen.netops.arena


import com.warfarellen.netops.arena.R

import androidx.compose.ui.res.stringResource

import android.os.Bundle
import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.ui.platform.LocalDensity
import com.warfarellen.netops.arena.ui.AiBackground
import com.warfarellen.netops.arena.ui.components.BackgroundWorkActions
import com.warfarellen.netops.arena.ui.components.BackgroundWorkBar
import com.warfarellen.netops.arena.ui.components.BackgroundWorkSheet
import com.warfarellen.netops.arena.ui.components.LiveLessonSheet
import com.warfarellen.netops.arena.work.AiWorkNotifications
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Today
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
import kotlinx.coroutines.flow.first
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.warfarellen.netops.arena.career.CareerGame
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.ui.components.gutter
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.NetOpsViewModel
import com.warfarellen.netops.arena.ui.NetOpsViewModelFactory
import com.warfarellen.netops.arena.ui.screens.ChallengeSessionScreen
import com.warfarellen.netops.arena.ui.screens.DeviceAnatomyScreen
import com.warfarellen.netops.arena.ui.screens.LiveNetworkSessionOverlay
import com.warfarellen.netops.arena.ui.screens.WorkshopScreen
import com.warfarellen.netops.arena.ui.screens.LiveSimLobbyScreen
import com.warfarellen.netops.arena.ui.screens.ManualScreen
import com.warfarellen.netops.arena.ui.screens.PROFILE_SETTINGS_SECTION
import com.warfarellen.netops.arena.ui.screens.PacketLabScreen
import com.warfarellen.netops.arena.ui.screens.ProfileScreen
import com.warfarellen.netops.arena.ui.screens.QuizManagerScreen
import com.warfarellen.netops.arena.ui.screens.TopologyStudioScreen
import com.warfarellen.netops.arena.ui.screens.TracksScreen
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import com.warfarellen.netops.arena.data.local.ContentKind
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.ui.NavRequest
import com.warfarellen.netops.arena.ui.components.AiCacheSettingsDialog
import com.warfarellen.netops.arena.ui.components.ScreenTopBar
import com.warfarellen.netops.arena.ui.screens.AssistantScreen
import com.warfarellen.netops.arena.ui.screens.AssistantSheet
import com.warfarellen.netops.arena.ui.screens.HorizonScreen
import com.warfarellen.netops.arena.ui.screens.LabScreen
import com.warfarellen.netops.arena.ui.screens.LearnScreen
import com.warfarellen.netops.arena.ui.screens.ManualArticleEditorSheet
import com.warfarellen.netops.arena.ui.screens.RevisionsSheet
import com.warfarellen.netops.arena.ui.screens.TodayScreen
import com.warfarellen.netops.arena.ui.screens.TopicScreen
import com.warfarellen.netops.arena.ui.screens.CourseStepScreen
import com.warfarellen.netops.arena.ui.screens.CurriculumManagerScreen
import com.warfarellen.netops.arena.ui.screens.TrackStudioSheet

enum class TopDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val inNav: Boolean = true
) {
    TODAY("today", AppText.get(R.string.main_activity_segodnya), Icons.Rounded.Today, Icons.Outlined.Today),
    LEARN("learn", AppText.get(R.string.main_activity_obuchenie), Icons.Rounded.School, Icons.Outlined.School),
    LAB("lab", AppText.get(R.string.main_activity_laboratoriya), Icons.Rounded.Science, Icons.Outlined.Science),
    ASSISTANT("assistant", AppText.get(R.string.main_activity_assistent), Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, inNav = false)
}

class MainActivity : ComponentActivity() {
    private val background by lazy { AiBackground.shared(this) }

    override fun onStart() {
        super.onStart()
        background.isAppVisible = true
        AiWorkNotifications(this).clearDone(background.work.items.value)
    }

    override fun onStop() {
        background.isAppVisible = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openWorkFrom(intent)
    }

    private fun openWorkFrom(intent: Intent?) {
        intent?.getIntExtra(EXTRA_CAREER_EVENT, 0)?.takeIf { it > 0 }?.let { CareerGame.shared(this).eventToOpen.value = it }
        intent?.getStringExtra(EXTRA_WORK_ID)?.let { background.openRequest.value = it }
    }

    companion object {
        /** Id of the background work whose result a notification opens. */
        const val EXTRA_WORK_ID = "work_id"

        /** Event of the career game a notification opens. */
        const val EXTRA_CAREER_EVENT = "career_event"
    }

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppLocale.isOutdated(this)) return restartApp(this)
        com.warfarellen.netops.arena.data.content.ContentWarmUp.start()
        com.warfarellen.netops.arena.model.AppText.init(this)
        if (savedInstanceState == null) openWorkFrom(intent)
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
                        engines = engines,
                        background = background,
                        layouts = com.warfarellen.netops.arena.data.local.TopologyLayoutStore.shared(context),
                        voices = com.warfarellen.netops.arena.podcast.VoiceLibrary.shared(context)
                    )
                }
            )
            remember(viewModel) { viewModel.gainInCareer = { CareerGame.shared(context).gain(it) }; viewModel }
            AskForNotifications(viewModel)
            NetOpsApp(viewModel)
        }
    }
}

/** Asked once, when the first generation starts: that is when a notification with its progress makes sense. */
@Composable
private fun AskForNotifications(viewModel: NetOpsViewModel) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val work by viewModel.backgroundWork.collectAsStateWithLifecycle()
    val isRunning = work.any { it.isRunning }
    LaunchedEffect(isRunning) {
        val prefs = context.getSharedPreferences("netops_ui", android.content.Context.MODE_PRIVATE)
        if (!isRunning || AiWorkNotifications(context).canPost || prefs.getBoolean("notifications_asked", false)) return@LaunchedEffect
        prefs.edit().putBoolean("notifications_asked", true).apply()
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
fun NetOpsApp(viewModel: NetOpsViewModel) {
    com.warfarellen.netops.arena.model.AppText.init(LocalContext.current)
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val coach by viewModel.coachState.collectAsStateWithLifecycle()
    val categoryPageId by viewModel.categoryPageId.collectAsStateWithLifecycle()
    val coursePlan by viewModel.coursePlan.collectAsStateWithLifecycle()
    val openAssistant = remember(viewModel) { { viewModel.setAssistantSheet(true) } }

    NetOpsArenaTheme(
        darkTheme = uiState.isDarkTheme,
        dynamicColor = uiState.useDynamicColor
    ) {
      androidx.compose.runtime.CompositionLocalProvider(
          com.warfarellen.netops.arena.ui.components.LocalAiModeSettings provides com.warfarellen.netops.arena.ui.components.AiModeSettings(
              config = uiState.aiConfig,
              actions = viewModel.aiModelActions,
              onOpenAll = viewModel::openAiSettings,
              onOpenPrompts = { viewModel.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.Prompts(it)) },
              isTesting = uiState.isTestingAi,
              testStatus = uiState.aiTestStatus
          ),
          com.warfarellen.netops.arena.ui.components.LocalAskAi provides openAssistant,
          com.warfarellen.netops.arena.ui.components.LocalAiThinking provides viewModel.aiThinking,
          com.warfarellen.netops.arena.ui.components.LocalAiRatings provides viewModel.aiUsage.ratings.collectAsStateWithLifecycle().value
      ) {
      Box(Modifier.fillMaxSize()) {
        val activeSession = uiState.activeSession
        val activeLiveSim = uiState.liveSimSession
        val activePacketLab = uiState.packetLabProtocolId
        val activeAnatomyType = uiState.deviceAnatomyType

        val aiSettingsPages by viewModel.aiSettingsPages.collectAsStateWithLifecycle()
        // Keeps the current tab, its back stack and scroll while a full-screen page covers the shell.
        val shellState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

        val work by viewModel.backgroundWork.collectAsStateWithLifecycle()
        val canOpenWork = activeSession?.isFinished != false && activeLiveSim == null
        val workActions = remember(viewModel) {
            BackgroundWorkActions(viewModel::openWork, viewModel::resumeWork, viewModel::stopWork, viewModel::dismissWork, viewModel::readWork, viewModel::retryWork, viewModel::canRetryWork)
        }
        var showWork by remember { mutableStateOf(false) }
        // While the player types, the strip would only take space from the keyboard's neighbour.
        val isTyping = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val showWorkBar = work.isNotEmpty() && !isTyping
        val podcast by com.warfarellen.netops.arena.podcast.PodcastController.state.collectAsStateWithLifecycle()
        val showPlayer = podcast.isActive && !isTyping
        com.warfarellen.netops.arena.ui.screens.PodcastHost(viewModel.listenRequests)
        val bottomInset = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)
        Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).then(if (showWorkBar || showPlayer) Modifier.consumeWindowInsets(bottomInset) else Modifier)) {
        when {
            !uiState.isLoaded -> com.warfarellen.netops.arena.ui.components.LoadingPage()
            aiSettingsPages.isNotEmpty() -> {
                PageContext(viewModel, stringResource(R.string.page_ai_settings))
                com.warfarellen.netops.arena.ui.screens.AiSettingsScreen(
                    pages = aiSettingsPages,
                    names = viewModel.modelList.collectAsStateWithLifecycle().value,
                    onOpen = viewModel::openAiSettings,
                    onBack = viewModel::backInAiSettings,
                    usage = { page ->
                        if (page is com.warfarellen.netops.arena.ui.AiSettingsPage.UsageRun) {
                            com.warfarellen.netops.arena.ui.usage.AiUsageRunRoute(viewModel.aiUsage, page.runId)
                        } else if (page == com.warfarellen.netops.arena.ui.AiSettingsPage.Speed) {
                            com.warfarellen.netops.arena.ui.usage.AiSpeedRoute(viewModel.aiUsage)
                        } else if (page == com.warfarellen.netops.arena.ui.AiSettingsPage.Voice) {
                            viewModel.voice?.let { voice ->
                                com.warfarellen.netops.arena.ui.voice.VoiceRoute(
                                    voice, uiState.aiConfig.models.list,
                                    onOpenRecordings = { viewModel.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.Recordings) },
                                    onOpenUsage = { viewModel.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.Usage) }
                                )
                            }
                        } else if (page == com.warfarellen.netops.arena.ui.AiSettingsPage.Recordings) {
                            viewModel.voice?.let { com.warfarellen.netops.arena.ui.voice.RecordingsRoute(it) }
                        } else com.warfarellen.netops.arena.ui.usage.AiUsageRoute(
                            viewModel.aiUsage,
                            onOpenSpeed = { viewModel.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.Speed) }
                        ) {
                            viewModel.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.UsageRun(it))
                        }
                    },
                    voice = viewModel.voice?.let { com.warfarellen.netops.arena.ui.voice.voiceSummary(it.settings.collectAsStateWithLifecycle().value) }
                )
            }
            uiState.isProfileOpen -> {
                PageContext(viewModel, stringResource(R.string.profile_profil))
                val achievements by viewModel.achievements.collectAsStateWithLifecycle()
                val aboutMe by viewModel.aboutMe.collectAsStateWithLifecycle()
                val specGuess by viewModel.specializationGuess.collectAsStateWithLifecycle()
                val autoSpec by viewModel.autoSpecialization.collectAsStateWithLifecycle()
                ProfileScreen(
                    uiState = uiState,
                    onUpdateCallsign = viewModel::updateCallsign,
                    onToggleTheme = viewModel::toggleTheme,
                    onToggleDynamicColor = viewModel::toggleDynamicColor,
                    onResetProgress = viewModel::resetProgress,
                    onSaveAiCachePrefs = viewModel::saveAiCachePrefs,
                    onClearAiCache = viewModel::clearAiCachedQuestions,
                    onOpenQuestionBank = { viewModel.closeProfile(); viewModel.openQuizManager() },
                    onOpenAiSettings = {
                        // The model page replaces the profile on screen; coming back must land on the same tab.
                        viewModel.openProfile(PROFILE_SETTINGS_SECTION)
                        viewModel.openAiSettings()
                    },
                    onOpenAiUsage = {
                        viewModel.openProfile(PROFILE_SETTINGS_SECTION)
                        viewModel.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.Usage)
                    },
                    achievements = achievements,
                    aboutMe = aboutMe,
                    onSaveAboutMe = viewModel::setAboutMe,
                    specializationGuess = specGuess,
                    autoSpecialization = autoSpec,
                    onSetAutoSpecialization = viewModel::setAutoSpecialization,
                    onApplySpecializationGuess = viewModel::applySpecializationGuess,
                    careerCard = {
                        val context = LocalContext.current
                        com.warfarellen.netops.arena.ui.career.CareerProfileCard(remember { CareerGame.shared(context) })
                    },
                    skillMap = {
                        com.warfarellen.netops.arena.ui.duel.SkillMapSection(
                            viewModel.skillMap.collectAsStateWithLifecycle().value,
                            remember(viewModel) {
                                com.warfarellen.netops.arena.ui.duel.SkillActions(
                                    onOpenMode = { viewModel.closeProfile(); viewModel.openPracticeMode(it) },
                                    onPractice = { viewModel.closeProfile(); viewModel.startTopicPractice(it) },
                                    onDiagnose = { viewModel.closeProfile(); viewModel.startSession(GameMode.INCIDENT_LAB) }
                                )
                            }
                        )
                    },
                    backupCard = { com.warfarellen.netops.arena.ui.components.BackupCard() },
                    onClose = viewModel::closeProfile,
                    initialSection = viewModel.profileSection.collectAsStateWithLifecycle().value
                )
            }
            uiState.isQuizManagerOpen -> {
                PageContext(viewModel, stringResource(R.string.page_question_bank))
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
                    onClose = viewModel::closeQuizManager,
                    onEditorShown = viewModel::onQuestionEditorShown,
                    onShowHistory = { q -> viewModel.openRevisions(ContentKind.QUESTION, q.id, q.title) }
                )
            }
            uiState.isTopologyStudioOpen -> {
                PageContext(viewModel, stringResource(R.string.page_studio))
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
                    onUndoReplace = viewModel::undoStudioReplace,
                    onSelectDifficulty = viewModel::setDifficulty,
                    onStartAiTopologyChallenge = viewModel::startAiTopologyChallenge,
                    onClearTopologyMissionError = viewModel::clearTopologyMissionError,
                    onHideWork = viewModel::hideWork,
                    onCreateTaskFromStudio = viewModel::createTopologyTaskFromStudio,
                    onOpenApiSettings = viewModel::openAiSettings,
                    designReview = coach.designReview,
                    onRunDesignReview = viewModel::reviewStudioTopology,
                    onClearDesignReview = viewModel::clearDesignReview
                )
            }
            activePacketLab != null -> {
                PageContext(viewModel, stringResource(R.string.page_packet_lab))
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
                    onExit = viewModel::closePacketLab,
                    onGenerateWithAi = viewModel::generateProtocolWithAi,
                    onShowHistory = { p -> viewModel.openRevisions(ContentKind.LAB_ITEM, p.id, p.name) }
                )
            }
            activeAnatomyType != null -> {
                PageContext(viewModel, stringResource(R.string.page_anatomy, activeAnatomyType.titleRu))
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
                    onExit = viewModel::closeDeviceAnatomy,
                    onGenerateWithAi = viewModel::generateAnatomyScenarioWithAi,
                    onShowHistory = { sc -> viewModel.openRevisions(ContentKind.LAB_ITEM, sc.id, sc.titleRu) }
                )
            }
            activeLiveSim != null -> {
                PageContext(viewModel, stringResource(R.string.page_live))
                // Senior and above investigate without ready-made next commands.
                val showCommands = com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(activeLiveSim.difficulty, coach.skillLevel).suggestedCommands
                LiveNetworkSessionOverlay(
                    sim = if (showCommands) activeLiveSim else activeLiveSim.copy(suggestedCommands = emptyList()),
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
                SessionContext(activeSession, viewModel)
                ChallengeSessionScreen(
                    session = activeSession,
                    bookmarkedIds = uiState.bookmarkedQuestionIds,
                    hintMode = com.warfarellen.netops.arena.model.LevelPolicy.forDifficulty(activeSession.difficulty, coach.skillLevel).hints,
                    quizEngine = viewModel.engines.quiz,
                    onUpdateExactInput = viewModel::updateExactInput,
                    onSubmitExactInput = viewModel::submitExactInput,
                    onOpenHint = viewModel::openAnswerHint,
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
                    onArrangeTopology = viewModel::arrangeQuestionTopology,
                    onAddTopologyLink = viewModel::addQuestionTopologyLink,
                    onToggleTopologyLink = viewModel::toggleQuestionTopologyLink,
                    onDeleteTopologyLink = viewModel::deleteQuestionTopologyLink,
                    onResetTopologyGraph = viewModel::resetQuestionTopologyGraph,
                    onSubmitTopologySolution = viewModel::submitTopologySolution,
                    onNextQuestion = viewModel::nextQuestion,
                    onSkipCheck = viewModel::skipRunningCheck,
                    onToggleBookmark = viewModel::toggleBookmark,
                    onReplay = {
                        if (activeSession.mode == GameMode.AI_QUIZ) {
                            viewModel.startAiQuiz(
                                focusLabel = activeSession.domainLabel.removePrefix(AppText.get(R.string.main_activity_ai_kviz)).trim(),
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
                    onDeleteTopologyNode = viewModel::deleteQuestionTopologyNode,
                    onAskAssistant = { viewModel.askAssistant(it, openSheet = true) },
                    isPreparingReplay = uiState.isGeneratingAiQuiz,
                    replayError = uiState.aiQuizError?.takeIf { activeSession.mode == GameMode.AI_QUIZ }
                )
            }
            coach.isCurriculumManagerOpen -> {
                CurriculumManagerHost(uiState = uiState, coach = coach, viewModel = viewModel)
            }
            viewModel.isWorkshopOpen.collectAsStateWithLifecycle().value -> {
                PageContext(viewModel, stringResource(R.string.workshop_title))
                WorkshopScreen(
                    uiState = uiState,
                    onClose = viewModel::closeWorkshop,
                    onOpenQuestionBank = viewModel::openQuizManager,
                    onOpenCurriculum = viewModel::openCurriculumManager,
                    onOpenStudio = viewModel::openTopologyStudio,
                    onSaveAiCachePrefs = viewModel::saveAiCachePrefs,
                    onClearAiCache = viewModel::clearAiCachedQuestions
                )
            }
            coach.isHorizonOpen -> {
                PageContext(viewModel, stringResource(R.string.today_krugozor))
                HorizonScreen(
                    coach = coach,
                    onAsk = { viewModel.askAssistant(it, openSheet = true) },
                    onOpenTopic = { id -> viewModel.closeHorizon(); viewModel.openTopicPage(id) },
                    onClose = viewModel::closeHorizon,
                    written = viewModel.horizonArchive.collectAsStateWithLifecycle().value
                )
            }
            viewModel.articleReaderId.collectAsStateWithLifecycle().value?.takeIf { id -> uiState.manualArticles.any { it.id == id } } != null -> {
                val readerId = viewModel.articleReaderId.collectAsStateWithLifecycle().value!!
                uiState.manualArticles.first { it.id == readerId }.let { article ->
                    PageContext(
                        viewModel, stringResource(R.string.page_article, article.title, article.id),
                        (listOf(article.summary) + article.sections.map { "${it.title}\n${it.body}" } + article.keyPoints).joinToString("\n")
                    )
                }
                androidx.compose.runtime.key(readerId) {
                    ManualTab(uiState, viewModel, initialTab = 0, initialReaderId = readerId, onReaderExit = viewModel::closeArticle)
                }
            }
            coursePlan != null -> coursePlan?.let { plan ->
                PageContext(viewModel, stringResource(R.string.course_plan_context, plan.category.titleRu), plan.lessons.joinToString("; ") { it.title })
                com.warfarellen.netops.arena.ui.screens.CoursePlanScreen(
                    plan = plan, isBusy = uiState.isGeneratingCurriculum, onEdit = viewModel::editCoursePlan,
                    onStart = viewModel::startPlannedCourse, onBack = viewModel::closeCoursePlan
                )
            }
            coach.topicPageId != null && uiState.topicMastery.any { it.topic.id == coach.topicPageId } -> {
                TopicPageHost(uiState = uiState, coach = coach, viewModel = viewModel)
            }
            categoryPageId != null && uiState.domainMastery.any { it.category.id == categoryPageId } -> {
                val cat = uiState.domainMastery.first { it.category.id == categoryPageId }
                PageContext(
                    viewModel, stringResource(R.string.page_category, cat.category.titleRu, cat.category.id),
                    "Topics: " + uiState.topicMastery.filter { it.topic.categoryId == cat.category.id }.joinToString("; ") { "${it.topic.titleRu} (${it.topic.id})" }
                )
                com.warfarellen.netops.arena.ui.screens.CategoryScreen(
                    category = cat,
                    topics = com.warfarellen.netops.arena.ui.screens.orderedCategoryTopics(uiState.topicMastery, cat.category.id),
                    articles = uiState.manualArticles,
                    onBack = viewModel::closeCategoryPage,
                    onOpenTopic = viewModel::openTopicPage,
                    onDrill = { viewModel.startSession(GameMode.TRACK_DRILL, focusCategoryId = cat.category.id) },
                    aiConfigured = uiState.aiConfig.isConfigured,
                    isGenerating = uiState.isGeneratingCurriculum,
                    generationStatus = uiState.curriculumStatus,
                    planned = viewModel.plannedLessons.collectAsStateWithLifecycle().value[cat.category.id].orEmpty()
                        .filterNot { lesson -> uiState.deletedTopics.any { it.id == lesson.topicId } },
                    skipXp = viewModel::skipXp,
                    onSkipChecks = viewModel::skipTopicChecks,
                    onDeleteTopic = viewModel::deleteTopic,
                    taskCounts = remember(uiState.allEditableQuestions) { uiState.allEditableQuestions.groupingBy { it.topicId }.eachCount() },
                    onReadDraft = viewModel::readWork,
                    onExtendWithAi = { prompt, tier ->
                        viewModel.generateCurriculumWithAi(prompt, cat.category.id, cat.category.titleRu, false, tier)
                    }
                )
            }
            else -> {
                shellState.SaveableStateProvider("main_shell") {
                    NetOpsMainShell(
                        uiState = uiState,
                        coach = coach,
                        viewModel = viewModel
                    )
                }
            }
        }

        }
        if (showPlayer) {
            com.warfarellen.netops.arena.ui.screens.PodcastMiniPlayer(
                podcast,
                progress = viewModel.voice?.queueProgress?.collectAsStateWithLifecycle()?.value ?: com.warfarellen.netops.arena.podcast.QueueProgress(),
                quotaWait = viewModel.voice?.library?.quotaWait?.collectAsStateWithLifecycle()?.value ?: 0,
                onOpenVoice = viewModel.voice?.let {
                    { if (aiSettingsPages.lastOrNull() != com.warfarellen.netops.arena.ui.AiSettingsPage.Voice) viewModel.openAiSettings(com.warfarellen.netops.arena.ui.AiSettingsPage.Voice) }
                },
                insets = if (showWorkBar) Modifier else Modifier.windowInsetsPadding(bottomInset)
            )
        }
        if (showWorkBar) {
            BackgroundWorkBar(
                items = work, canOpen = canOpenWork, actions = workActions, onShowAll = { showWork = true },
                insets = Modifier.windowInsetsPadding(bottomInset)
            )
        }
        }

        // Global layers available over any screen.
        val isOpening by viewModel.isOpening.collectAsStateWithLifecycle()
        com.warfarellen.netops.arena.ui.components.OpeningBar(isOpening)
        if (showWork && work.isNotEmpty()) {
            BackgroundWorkSheet(
                items = work, canOpen = canOpenWork,
                actions = remember(viewModel) {
                    BackgroundWorkActions(
                        onOpen = { showWork = false; viewModel.openWork(it) },
                        onResume = viewModel::resumeWork, onStop = viewModel::stopWork, onDismiss = viewModel::dismissWork,
                        onRead = { showWork = false; viewModel.readWork(it) },
                        onRetry = viewModel::retryWork, canRetry = viewModel::canRetryWork
                    )
                },
                onDismiss = { showWork = false }
            )
        }
        val readingWork by viewModel.readingWork.collectAsStateWithLifecycle()
        val reading = work.firstOrNull { it.id == readingWork }
        if (reading != null) {
            LiveLessonSheet(
                item = reading, drafts = viewModel.liveDrafts, canOpen = canOpenWork,
                actions = remember(viewModel) {
                    BackgroundWorkActions(
                        onOpen = { viewModel.closeWorkReader(); viewModel.openWork(it) },
                        onResume = viewModel::resumeWork, onStop = viewModel::stopWork, onDismiss = viewModel::dismissWork,
                        onRetry = viewModel::retryWork, canRetry = viewModel::canRetryWork
                    )
                },
                onDismiss = viewModel::closeWorkReader
            )
        }
        // When the last item is gone, the sheet must not come back with the next one.
        LaunchedEffect(work.isEmpty()) { if (work.isEmpty()) showWork = false }
        LaunchedEffect(viewModel) { viewModel.openRequestedWork() }
        viewModel.draftToReview.collectAsStateWithLifecycle().value?.let { DraftReviewHost(it, uiState, viewModel) }
        if (coach.assistant.sheetOpen) {
            AssistantSheet(
                state = coach.assistant,
                aiConfigured = uiState.aiConfig.isConfigured,
                onSend = { viewModel.askAssistant(it) },
                onRunAction = viewModel::runAssistantAction,
                onOpenAiSettings = viewModel::openAiSettings,
                onDismiss = { viewModel.setAssistantSheet(false) },
                busyTools = busyAssistantTools(uiState, coach)
            )
        }
        viewModel.levelOffer.collectAsStateWithLifecycle().value?.let { offer ->
            com.warfarellen.netops.arena.ui.components.LevelOfferDialog(offer, onAccept = viewModel::acceptLevelOffer, onDismiss = viewModel::dismissLevelOffer)
        }
        viewModel.assistantConfirm.collectAsStateWithLifecycle().value?.let { confirm ->
            com.warfarellen.netops.arena.ui.components.AssistantConfirmDialog(confirm.text, onAnswer = viewModel::answerAssistantConfirm)
        }
        coach.revisions?.let { list ->
            RevisionsSheet(
                title = coach.revisionTitle,
                revisions = list,
                onRestore = viewModel::restoreRevision,
                onDismiss = viewModel::closeRevisions
            )
        }
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(coach.labAi.message) {
            val msg = coach.labAi.message ?: return@LaunchedEffect
            snackbar.showSnackbar(msg)
            viewModel.clearLabAiStatus()
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
        )
      }
      }
    }
}

/** Assistant tools whose request is running now: their button in the chat shows the progress. */
private fun busyAssistantTools(uiState: NetOpsUiState, coach: com.warfarellen.netops.arena.ui.coach.CoachState): Set<String> = buildSet {
    if (uiState.isGeneratingAiQuiz) add("start_ai_quiz")
    if (uiState.isGeneratingTopologyMission) add("start_topology_mission")
    if (uiState.isGeneratingCurriculum) add("generate_curriculum")
    if (coach.topicGen.isRunning) addAll(listOf("generate_topic_tasks", "deepen_lesson", "start_course_check"))
}

/** Editor for a generated article or task that was ready after its own editor had been closed. */
@Composable
private fun DraftReviewHost(draft: NetOpsViewModel.DraftToReview, uiState: NetOpsUiState, viewModel: NetOpsViewModel) {
    draft.article?.let { article ->
        ManualArticleEditorSheet(
            uiState = uiState,
            editingArticle = article,
            defaultSection = article.section,
            onSaveArticle = viewModel::saveManualArticle,
            onDeleteOrHideArticle = viewModel::deleteOrHideManualArticle,
            onRestoreBuiltInArticle = viewModel::restoreBuiltInManualArticle,
            onGenerateOrEditWithAi = viewModel::generateOrEditArticleWithAi,
            onClearAiDraft = viewModel::clearArticleEditorAiDraft,
            onClearAiError = viewModel::clearArticleEditorAiError,
            onDismiss = viewModel::closeDraftReview,
            onShown = viewModel::onArticleEditorShown
        )
    }
    draft.question?.let { question ->
        com.warfarellen.netops.arena.ui.screens.QuizQuestionEditorSheet(
            uiState = uiState,
            initialQuestion = question,
            topologyEngine = viewModel.engines.topology,
            onDismiss = {
                viewModel.clearQuizEditorAiDraft()
                viewModel.clearQuizEditorAiError()
                viewModel.closeDraftReview()
            },
            onSave = { viewModel.saveEditedQuestion(it); viewModel.closeDraftReview() },
            onGenerateOrEditWithAi = viewModel::generateOrEditQuestionWithAi,
            onConsumeAiDraft = viewModel::clearQuizEditorAiDraft,
            onShown = viewModel::onQuestionEditorShown
        )
    }
}

@Composable
private fun CurriculumManagerHost(uiState: NetOpsUiState, coach: com.warfarellen.netops.arena.ui.coach.CoachState, viewModel: NetOpsViewModel) {
    // Studio sheet state: tab 0 = AI course, 1 = manual, 2 = JSON import.
    var studioTab by remember { mutableStateOf<Int?>(null) }
    var editingTopic by remember { mutableStateOf<com.warfarellen.netops.arena.model.TopicNode?>(null) }
    var editingCategory by remember { mutableStateOf<com.warfarellen.netops.arena.model.CategoryInfo?>(null) }
    PageContext(viewModel, stringResource(R.string.main_activity_upravlenie_uchebnym_planom))

    CurriculumManagerScreen(
        uiState = uiState,
        coach = coach,
        onBack = viewModel::closeCurriculumManager,
        onSetSpecialization = viewModel::setSpecialization,
        onSetAutoFill = viewModel::setAutoTasksWithLessons,
        onAddTopic = { editingTopic = null; editingCategory = null; studioTab = 1 },
        onAddCategory = { editingTopic = null; editingCategory = null; studioTab = 1 },
        onGenerateCourse = { editingTopic = null; editingCategory = null; studioTab = 0 },
        onImportJson = { editingTopic = null; editingCategory = null; studioTab = 2 },
        onEditTopic = { editingTopic = it; editingCategory = null; studioTab = 1 },
        onEditCategory = { editingCategory = it; editingTopic = null; studioTab = 1 },
        onHideTopic = { viewModel.deleteTopic(it.id) },
        onHideCategory = { viewModel.deleteCustomCategory(it.id) },
        onSetCategoryInTrack = viewModel::setCategoryInTrack,
        onRestoreTopic = viewModel::restoreTopic,
        onRestoreAll = viewModel::restoreAllCurriculumBuiltIns,
        onTopicHistory = { viewModel.openRevisions(ContentKind.TOPIC, it.id, it.titleRu) },
        onOpenTopic = { id -> viewModel.closeCurriculumManager(); viewModel.openTopicPage(id) },
        onFillTopicWithAi = { id ->
            val hasLesson = uiState.manualArticles.any { it.topicId == id }
            viewModel.generateTopicTasks(id, count = 4, withLesson = !hasLesson)
        }
    )
    studioTab?.let { tab ->
        TrackStudioSheet(
            uiState = uiState,
            editingTopic = editingTopic,
            editingCategory = editingCategory,
            initialTab = tab,
            onDismiss = { studioTab = null },
            onGenerateWithAi = viewModel::generateCurriculumWithAi,
            onImportJson = viewModel::importCurriculumFromJson,
            onSaveTopic = viewModel::saveTopic,
            onDeleteTopic = viewModel::deleteTopic,
            onSaveCategory = viewModel::saveCategory,
            onDeleteCategory = viewModel::deleteCustomCategory,
            onClearStatus = viewModel::clearCurriculumStatus
        )
    }
}

/** Tells the assistant which page is open and what it shows. A page that comes back on screen tells it again. */
@Composable
private fun PageContext(viewModel: NetOpsViewModel, label: String, snapshot: String? = null) {
    LaunchedEffect(label, snapshot) { viewModel.setScreenContext(label, snapshot) }
}

/** The task as the player sees it: the reference answer joins only when it is on screen too. */
@Composable
private fun SessionContext(session: com.warfarellen.netops.arena.ui.ActiveSessionState, viewModel: NetOpsViewModel) {
    val question = session.currentQuestion
    if (session.isFinished || question == null) {
        PageContext(viewModel, stringResource(R.string.page_session_result, session.domainLabel), "Correct: ${session.correctCount} of ${session.questions.size}")
        return
    }
    PageContext(
        viewModel, stringResource(R.string.page_session, session.domainLabel, session.currentIndex + 1, session.questions.size),
        buildString {
            append("Task text: ").append(question.scenario.take(900))
            if (session.isRevealed) {
                append("\nThe task is answered ").append(if (session.lastAnswerCorrect) "correctly" else "wrongly")
                append(", the explanation is on screen: ").append(question.postMortem.take(700))
            }
        }
    )
}

@Composable
private fun TopicPageHost(uiState: NetOpsUiState, coach: com.warfarellen.netops.arena.ui.coach.CoachState, viewModel: NetOpsViewModel) {
    val topicId = coach.topicPageId ?: return
    val topic = uiState.topicMastery.first { it.topic.id == topicId }
    val articles = remember(uiState.manualArticles, topicId) { uiState.manualArticles.filter { it.topicId == topicId } }
    var editingArticle by remember { mutableStateOf<ManualArticle?>(null) }
    var showArticleEditor by remember { mutableStateOf(false) }
    var showTopicEditor by remember { mutableStateOf(false) }
    val progress by viewModel.lessonProgress.collectAsStateWithLifecycle()
    val openStepKey by viewModel.openStepKey.collectAsStateWithLifecycle()
    val course = remember(articles, progress, uiState.allEditableQuestions, topicId) {
        com.warfarellen.netops.arena.ui.coach.CourseBuilder.build(
            topicId = topicId,
            articles = articles,
            progress = progress,
            ownTaskCounts = uiState.allEditableQuestions.filter { it.lessonStepKey.isNotBlank() }.groupingBy { it.lessonStepKey }.eachCount() +
                (com.warfarellen.netops.arena.data.content.course.CourseBank.forTopic(topicId)?.let { c ->
                    c.sections.indices.associate { "${c.articleId}#$it" to 3 }
                } ?: emptyMap())
        )
    }
    val openStep = course.steps.firstOrNull { it.key == openStepKey }
    val topicLabel = stringResource(R.string.main_activity_tema_topic_id, topic.topic.titleRu, topicId)
    if (openStep != null && !openStep.isFinal) {
        PageContext(viewModel, stringResource(R.string.page_lesson, openStep.title, openStep.index + 1, course.steps.size, topicLabel), openStep.body)
    } else {
        // The last step closes the topic, so the question there is about all of it.
        PageContext(viewModel, topicLabel, topic.topic.descriptionRu + "\nLessons: " + course.learningSteps.joinToString("; ") { it.title })
    }
    if (openStep != null) {
        CourseStepScreen(
            topicTitle = topic.topic.titleRu,
            course = course,
            step = openStep,
            aiConfigured = uiState.aiConfig.isConfigured,
            onBack = viewModel::closeCourseStep,
            onOpenStep = { viewModel.openCourseStep(topicId, it.key) },
            onCheck = { viewModel.startCourseCheck(topicId, openStep) },
            gen = coach.topicGen.takeIf { it.topicId == topicId },
            skipXp = viewModel.skipXp(openStep),
            onSkip = { viewModel.skipCourseCheck(topicId, openStep) },
            onListen = { viewModel.listenToTopic(topicId, fromKey = openStep.key) }
        )
        return
    }

    var choosingTaskLevel by remember { mutableStateOf(false) }
    TopicScreen(
        topic = topic,
        articles = articles,
        coach = coach,
        aiConfigured = uiState.aiConfig.isConfigured,
        onBack = viewModel::closeTopicPage,
        onOpenArticle = viewModel::openArticle,
        onPractice = { level -> viewModel.startTopicPractice(topicId, level) },
        onAiQuiz = { viewModel.startAiQuiz(topic.topic.titleRu, uiState.selectedDifficulty, topicId = topicId) },
        onLiveIncident = { viewModel.startLiveSimulation(uiState.selectedDifficulty, topic.topic.titleRu) },
        onOpenPacketLab = { viewModel.openPacketLab(it) },
        onAsk = { viewModel.askAssistant(it, openSheet = true) },
        onEditArticle = { art -> editingArticle = art; showArticleEditor = true },
        onArticleHistory = { art -> viewModel.openRevisions(ContentKind.ARTICLE, art.id, art.title) },
        onEditTopic = { showTopicEditor = true },
        onTopicHistory = { viewModel.openRevisions(ContentKind.TOPIC, topicId, topic.topic.titleRu) },
        topicTaskCount = uiState.allEditableQuestions.count { it.topicId == topicId },
        hasOfflineTasks = com.warfarellen.netops.arena.data.content.course.CourseBank.forTopic(topicId) != null,
        onGenerateTasks = { withLesson, start ->
            // "More tasks" asks for the level; creating the first tasks or a lesson follows the player's own level.
            if (withLesson || start) viewModel.generateTopicTasks(topicId, count = 4, withLesson = withLesson, startAfter = start)
            else choosingTaskLevel = true
        },
        onDeepenLesson = { art -> viewModel.deepenLesson(art) },
        course = course,
        onOpenStep = { step -> viewModel.openCourseStep(topicId, step.key) },
        onListen = { viewModel.listenToTopic(topicId, fromKey = course.current?.key) },
        isGeneratingQuiz = uiState.isGeneratingAiQuiz,
        quizError = uiState.aiQuizError,
        skipXp = { viewModel.skipXp(topicId) },
        onSkipChecks = { viewModel.skipTopicChecks(topicId) },
        onDeleteTopic = { viewModel.deleteTopic(topicId) }
    )
    if (choosingTaskLevel) {
        com.warfarellen.netops.arena.ui.components.TaskLevelDialog(
            myLevel = coach.skills[topicId]?.level ?: coach.skillLevel,
            onPick = { level -> choosingTaskLevel = false; viewModel.generateTopicTasks(topicId, count = 4, level = level) },
            onDismiss = { choosingTaskLevel = false }
        )
    }
    if (showArticleEditor) {
        ManualArticleEditorSheet(
            uiState = uiState,
            editingArticle = editingArticle,
            defaultSection = ManualSection.THEORY_NETWORK,
            onSaveArticle = viewModel::saveManualArticle,
            onDeleteOrHideArticle = viewModel::deleteOrHideManualArticle,
            onRestoreBuiltInArticle = viewModel::restoreBuiltInManualArticle,
            onGenerateOrEditWithAi = viewModel::generateOrEditArticleWithAi,
            onClearAiDraft = viewModel::clearArticleEditorAiDraft,
            onClearAiError = viewModel::clearArticleEditorAiError,
            onDismiss = { showArticleEditor = false },
            onShown = viewModel::onArticleEditorShown,
            presetTopicId = topicId,
            presetDomain = topic.topic.domain,
            presetCategoryId = topic.topic.categoryId
        )
    }
    if (showTopicEditor) {
        TrackStudioSheet(
            uiState = uiState,
            editingTopic = topic.topic,
            initialTab = 1,
            onDismiss = { showTopicEditor = false },
            onGenerateWithAi = viewModel::generateCurriculumWithAi,
            onImportJson = viewModel::importCurriculumFromJson,
            onSaveTopic = viewModel::saveTopic,
            onDeleteTopic = { id -> viewModel.deleteTopic(id) },
            onSaveCategory = viewModel::saveCategory,
            onDeleteCategory = viewModel::deleteCustomCategory,
            onClearStatus = viewModel::clearCurriculumStatus
        )
    }
}

/** Saved models with their keys, opened above any screen. What a mode does with them is set inside that mode. */
@Composable
private fun NetOpsMainShell(
    uiState: NetOpsUiState,
    coach: com.warfarellen.netops.arena.ui.coach.CoachState,
    viewModel: NetOpsViewModel
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: TopDestination.TODAY.route
    val currentTab = TopDestination.entries.firstOrNull { currentRoute == it.route || currentRoute.startsWith(it.route + "/") }
        ?: TopDestination.TODAY

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(Unit) {
        // The graph is set on the first layout pass; navigating before that would crash.
        navController.currentBackStackEntryFlow.first()
        viewModel.navEvents.collect { req ->
            when (req) {
                is NavRequest.Tab -> {
                    if (req.route.contains('/')) navController.navigate(req.route) { launchSingleTop = true }
                    else navigateToTab(req.route)
                }
            }
        }
    }
    LaunchedEffect(currentRoute) {
        viewModel.setScreenContext(
            when {
                currentRoute == "lab/live" -> AppText.get(R.string.main_activity_laboratoriya_zhivaya_set_nastroyki)
                currentRoute == "lab/stepper" -> AppText.get(R.string.stepper_title)
                currentRoute == "lab/builder" -> AppText.get(R.string.assistant_screen_builder)
                currentRoute == "lab/lie" -> AppText.get(R.string.lie_title)
                currentRoute == "lab/explain" -> AppText.get(R.string.explain_title)
                currentRoute == "lab/interview" -> AppText.get(R.string.interview_title)
                currentRoute == "lab/skills" -> AppText.get(R.string.skills_title)
                currentRoute == "lab/provider" -> AppText.get(R.string.provider_title)
                currentRoute == "lab/career" -> AppText.get(R.string.career_title)
                currentRoute == "lab/cidr" -> AppText.get(R.string.main_activity_laboratoriya_cidr_kalkulyator)
                else -> currentTab.label
            }
        )
    }

    val openAiSettings: () -> Unit = viewModel::openAiSettings

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // The network of the game takes the whole screen.
        val isWhole = currentRoute == "lab/provider"
        val useRail = maxWidth >= 680.dp && !isWhole

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                Column {
                if (!useRail && !isWhole) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 0.dp
                        ) {
                            TopDestination.entries.filter { it.inNav }.forEach { dest ->
                                val selected = currentTab == dest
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
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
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
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    // The keyboard covers the bottom menu, so a screen must not add both heights.
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        modifier = Modifier.fillMaxHeight(),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        TopDestination.entries.filter { it.inNav }.forEach { dest ->
                            val selected = currentTab == dest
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
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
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
                        startDestination = TopDestination.TODAY.route,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 840.dp)
                    ) {
                        composable(TopDestination.TODAY.route) {
                            TodayScreen(
                                uiState = uiState,
                                coach = coach,
                                onRunPlanItem = { item -> runPlanItem(item, uiState, coach, viewModel, openAiSettings) },
                                onStartExam = viewModel::startLevelExam,
                                onSelectDifficulty = viewModel::setDifficulty,
                                onSetWeeklyGoal = viewModel::setWeeklyGoal,
                                onOpenHorizon = viewModel::openHorizon,
                                onAskAssistant = { viewModel.askAssistant(it, openSheet = true) },
                                onOpenProfile = viewModel::openProfile,
                                onToggleTheme = viewModel::toggleTheme,
                                subnetEngine = viewModel.engines.subnet,
                                onOpenTopic = viewModel::openTopicPage,
                                onEnsureAiHorizon = { viewModel.ensureAiHorizon() },
                                onRefreshHorizon = { viewModel.ensureAiHorizon(force = true) },
                                onManagePlan = viewModel::openCurriculumManager,
                                onListen = viewModel::listenOnTheGo
                            )
                        }
                        composable(TopDestination.LEARN.route) {
                            LearnScreen(
                                tracks = { TracksTab(uiState, viewModel, openAiSettings, coach.specialization, coach.trackCategoryIds) },
                                manual = { ManualTab(uiState, viewModel, initialTab = 0) },
                                specializationTitle = coach.specialization.titleRu,
                                onManagePlan = viewModel::openCurriculumManager
                            )
                        }
                        composable(TopDestination.LAB.route) {
                            var showAiCache by remember { mutableStateOf(false) }
                            LabScreen(
                                uiState = uiState,
                                onStartMode = { mode -> viewModel.startSession(mode) },
                                onStartIncidents = { viewModel.startIncidentPractice() },
                                onSelectDifficulty = viewModel::setDifficulty,
                                onSetAiShare = viewModel::setPracticeAiShare,
                                onStartAiQuiz = { focus, diff -> viewModel.startAiQuiz(focusLabel = focus, difficulty = diff) },
                                onClearAiQuizError = viewModel::clearAiQuizError,
                                onStartAiTopologyChallenge = viewModel::startAiTopologyChallenge,
                                onClearTopologyMissionError = viewModel::clearTopologyMissionError,
                                onHideWork = viewModel::hideWork,
                                onOpenAiSettings = openAiSettings,
                                onOpenLive = { navController.navigate("lab/live") },
                                onOpenStudio = viewModel::openTopologyStudio,
                                onOpenWireLab = { viewModel.openPacketLab() },
                                onOpenProtocolStepper = { navController.navigate("lab/stepper") },
                                onOpenPacketBuilder = { navController.navigate("lab/builder") },
                                onOpenProvider = { navController.navigate("lab/provider") },
                                onOpenAnatomy = { viewModel.openDeviceAnatomy(DeviceArchitectureType.SWITCH_L2) },
                                onOpenLie = { navController.navigate("lab/lie") },
                                onOpenSupport = { navController.navigate("lab/explain") },
                                onOpenInterview = { navController.navigate("lab/interview") },
                                onOpenSkills = { navController.navigate("lab/skills") },
                                careerCard = {
                                    val context = LocalContext.current
                                    com.warfarellen.netops.arena.ui.career.CareerCard(remember { CareerGame.shared(context) }, Modifier.gutter()) { navController.navigate("lab/career") }
                                },
                                onOpenCidr = { navController.navigate("lab/cidr") },
                                onOpenQuestionBank = viewModel::openQuizManager,
                                onOpenAiCache = { showAiCache = true },
                                onOpenWorkshop = viewModel::openWorkshop
                            )
                            if (showAiCache) {
                                AiCacheSettingsDialog(
                                    prefs = uiState.aiCachePrefs,
                                    cachedCount = uiState.aiCachedQuestionsCount,
                                    onUpdatePrefs = viewModel::saveAiCachePrefs,
                                    onClearCache = viewModel::clearAiCachedQuestions,
                                    onDismiss = { showAiCache = false }
                                )
                            }
                        }
                        composable("lab/live") {
                            Column(Modifier.fillMaxSize()) {
                                ScreenTopBar(
                                    title = stringResource(R.string.main_activity_zhivaya_set_i_ii),
                                    onBack = { navController.popBackStack() },
                                    applyStatusBarInsets = false,
                                    actions = { com.warfarellen.netops.arena.ui.components.AiModeButton(com.warfarellen.netops.arena.data.ai.AiActivity.INCIDENT) }
                                )
                                LiveSimLobbyScreen(
                                    uiState = uiState,
                                    onSelectDifficulty = viewModel::setDifficulty,
                                    onOpenAiSettings = openAiSettings,
                                    onStartSimulation = { difficulty, focus -> viewModel.startLiveSimulation(difficulty, focus) },
                                    onStartAiQuiz = { difficulty, focus -> viewModel.startAiQuiz(focusLabel = focus, difficulty = difficulty) },
                                    onStartAiTopologyChallenge = viewModel::startAiTopologyChallenge,
                                    onSaveAiCachePrefs = viewModel::saveAiCachePrefs,
                                    onClearAiCache = viewModel::clearAiCachedQuestions,
                                    modifier = Modifier.weight(1f),
                                    incidents = viewModel.savedIncidents.collectAsStateWithLifecycle().value,
                                    onOpenIncident = viewModel::openSavedIncident,
                                    onDeleteIncident = viewModel::deleteSavedIncident
                                )
                            }
                        }
                        composable("lab/stepper") {
                            com.warfarellen.netops.arena.ui.screens.ProtocolStepperScreen(
                                onExit = { navController.popBackStack() },
                                ai = viewModel.stepperAi.collectAsStateWithLifecycle().value,
                                onGenerate = { viewModel.generateProtocolTrace(it) },
                                onExplain = viewModel::coachProtocol,
                                onWriteGuide = viewModel::writeProtocolGuide,
                                topicTitle = { id -> uiState.topicMastery.firstOrNull { it.topic.id == id }?.topic?.titleRu },
                                onOpenTopic = viewModel::openTopicPage,
                                onClearCoach = viewModel::clearStepperCoach,
                                onDeleteCustom = viewModel::deleteProtocolTrace,
                                onConsumeOpen = viewModel::consumeOpenStepperTrace,
                                onLoadCustom = viewModel::loadStepperTraces,
                                onSnapshot = viewModel::setScreenSnapshot
                            )
                        }
                        composable("lab/builder") {
                            com.warfarellen.netops.arena.ui.screens.PacketBuilderScreen(
                                onExit = { navController.popBackStack() },
                                ai = viewModel.packetAi.collectAsStateWithLifecycle().value,
                                onGenerate = { viewModel.generatePacketScenario(it) },
                                onCoach = viewModel::coachPacket,
                                onClearCoach = viewModel::clearPacketCoach,
                                onDeleteCustom = viewModel::deletePacketScenario,
                                onConsumeOpen = viewModel::consumeOpenPacketScenario,
                                onLoadCustom = viewModel::loadPacketScenarios
                            )
                        }
                        composable("lab/provider") {
                            val context = LocalContext.current
                            val game = remember { com.warfarellen.netops.arena.provider.ProviderGame.shared(context) }
                            com.warfarellen.netops.arena.ui.provider.ProviderScreen(
                                game = game,
                                ai = viewModel.providerAi.collectAsStateWithLifecycle().value,
                                hasAi = uiState.aiConfig.forActivity(com.warfarellen.netops.arena.data.ai.AiActivity.PROVIDER).isConfigured,
                                onAsk = { viewModel.writeProviderOrder(game, it) },
                                onExit = { navController.popBackStack() }
                            )
                        }
                        composable("lab/career") {
                            val context = LocalContext.current
                            com.warfarellen.netops.arena.ui.career.CareerScreen(
                                game = remember { CareerGame.shared(context) },
                                talk = viewModel.careerTalk,
                                onWrite = viewModel::writeCareerIncident,
                                hasModel = uiState.aiConfig.forActivity(com.warfarellen.netops.arena.data.ai.AiActivity.CAREER).isConfigured,
                                onOpenMode = { mode -> navController.navigate("lab/" + mode.name.lowercase()) },
                                onExit = { navController.popBackStack() }
                            )
                        }
                        composable("lab/lie") {
                            com.warfarellen.netops.arena.ui.duel.LieScreen(
                                controller = viewModel.lie,
                                level = coach.skillLevel,
                                aiConfigured = uiState.aiConfig.isConfigured,
                                onExit = { navController.popBackStack() },
                                onOpenTopic = viewModel::openTopicPage
                            )
                        }
                        listOf("lab/explain" to viewModel.support, "lab/interview" to viewModel.interview).forEach { (route, controller) ->
                            composable(route) {
                                com.warfarellen.netops.arena.ui.duel.DialogScreen(controller, coach.skillLevel, uiState.aiConfig.isConfigured, onExit = { navController.popBackStack() }, onOpenTopic = viewModel::openTopicPage)
                            }
                        }
                        composable("lab/skills") {
                            com.warfarellen.netops.arena.ui.duel.SkillsScreen(
                                viewModel.skillMap.collectAsStateWithLifecycle().value,
                                onExit = { navController.popBackStack() },
                                remember(viewModel) {
                                    com.warfarellen.netops.arena.ui.duel.SkillActions(
                                        onOpenMode = viewModel::openPracticeMode,
                                        onPractice = { viewModel.startTopicPractice(it) },
                                        onDiagnose = { viewModel.startSession(GameMode.INCIDENT_LAB) }
                                    )
                                }
                            )
                        }
                        composable("lab/cidr") {
                            Column(Modifier.fillMaxSize()) {
                                ScreenTopBar(title = stringResource(R.string.main_activity_cidr_kalkulyator), onBack = { navController.popBackStack() }, applyStatusBarInsets = false)
                                Box(Modifier.weight(1f)) { ManualTab(uiState, viewModel, initialTab = 2) }
                            }
                        }
                        composable(TopDestination.ASSISTANT.route) {
                            AssistantScreen(
                                state = coach.assistant,
                                aiConfigured = uiState.aiConfig.isConfigured,
                                onSend = { viewModel.askAssistant(it) },
                                onRunAction = viewModel::runAssistantAction,
                                onClear = viewModel::clearAssistantChat,
                                onOpenAiSettings = openAiSettings,
                                busyTools = busyAssistantTools(uiState, coach)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun runPlanItem(
    item: com.warfarellen.netops.arena.ui.coach.PlanItem,
    uiState: NetOpsUiState,
    coach: com.warfarellen.netops.arena.ui.coach.CoachState,
    viewModel: NetOpsViewModel,
    openAiSettings: () -> Unit
) {
    when (item.kind) {
        com.warfarellen.netops.arena.ui.coach.PlanKind.DAILY -> viewModel.startDailyDuty()
        com.warfarellen.netops.arena.ui.coach.PlanKind.WEAK_TOPIC, com.warfarellen.netops.arena.ui.coach.PlanKind.NEW_AREA ->
            item.topicId?.let { viewModel.openTopicPage(it) }
        com.warfarellen.netops.arena.ui.coach.PlanKind.REVIEW -> viewModel.startSession(GameMode.TRACK_DRILL)
        com.warfarellen.netops.arena.ui.coach.PlanKind.EXAM -> item.level?.let { viewModel.startLevelExam(it) }
        com.warfarellen.netops.arena.ui.coach.PlanKind.LIVE -> viewModel.startIncidentPractice(item.topicId)
        com.warfarellen.netops.arena.ui.coach.PlanKind.HORIZON -> viewModel.askAssistant(coach.horizonCard.aiPrompt, openSheet = true)
    }
}

@Composable
private fun TracksTab(
    uiState: NetOpsUiState,
    viewModel: NetOpsViewModel,
    openAiSettings: () -> Unit,
    specialization: com.warfarellen.netops.arena.model.Specialization,
    trackCategoryIds: Set<String>
) {
    TracksScreen(
        uiState = uiState,
        onStartCategoryDrill = { catId -> viewModel.startSession(GameMode.TRACK_DRILL, focusCategoryId = catId) },
        onStartTopicQuiz = { topicId -> viewModel.startSession(GameMode.TRACK_DRILL, focusTopicId = topicId) },
        onStartAiQuizForTopic = { title ->
            if (uiState.aiConfig.isConfigured) viewModel.startAiQuiz(focusLabel = title, difficulty = uiState.selectedDifficulty)
            else openAiSettings()
        },
        onStartSmartDrill = { viewModel.startSession(GameMode.TRACK_DRILL) },
        onLaunchLiveSimForTopic = { title ->
            if (uiState.aiConfig.isConfigured) viewModel.startLiveSimulation(uiState.selectedDifficulty, title)
            else openAiSettings()
        },
        onOpenPacketLab = { protoId -> viewModel.openPacketLab(protoId) },
        onOpenTopicInManual = { topicId -> viewModel.openTopicPage(topicId) },
        onGenerateWithAi = viewModel::generateCurriculumWithAi,
        onImportJson = viewModel::importCurriculumFromJson,
        onSaveTopic = viewModel::saveTopic,
        onDeleteTopic = viewModel::deleteTopic,
        onSaveCategory = viewModel::saveCategory,
        onDeleteCategory = viewModel::deleteCustomCategory,
        onClearStudioStatus = viewModel::clearCurriculumStatus,
        onRestoreAllCurriculumBuiltIns = viewModel::restoreAllCurriculumBuiltIns,
        onOpenQuizManager = viewModel::openQuizManager,
        onOpenTopic = viewModel::openTopicPage,
        onOpenCategory = viewModel::openCategoryPage,
        showHeader = false,
        specialization = specialization,
        trackCategoryIds = trackCategoryIds
    )
}

@Composable
private fun ManualTab(
    uiState: NetOpsUiState,
    viewModel: NetOpsViewModel,
    initialTab: Int,
    initialReaderId: String? = null,
    onReaderExit: (() -> Unit)? = null
) {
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
        onArticleEditorShown = viewModel::onArticleEditorShown,
        onConsumeFocusedTopic = viewModel::clearFocusedManualTopic,
        showHeader = false,
        initialTab = initialTab,
        initialReaderId = initialReaderId,
        onReaderExit = onReaderExit,
        onOpenArticle = viewModel::openArticle,
        onListenToArticle = viewModel::listenToArticle
    )
}
