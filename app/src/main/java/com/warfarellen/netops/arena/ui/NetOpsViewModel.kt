package com.warfarellen.netops.arena.ui

import com.warfarellen.netops.arena.R

import com.warfarellen.netops.arena.ui.components.titleRes
import com.warfarellen.netops.arena.ui.text.AiErrorText

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.isAiCached
import com.warfarellen.netops.arena.data.ai.LessonWriter
import com.warfarellen.netops.arena.data.ai.LiveLesson
import com.warfarellen.netops.arena.data.ArchiveKind
import com.warfarellen.netops.arena.data.ai.AiCacheMode
import com.warfarellen.netops.arena.data.ai.AiSettingsPlan
import com.warfarellen.netops.arena.data.ai.AiSettingsReport
import com.warfarellen.netops.arena.ui.components.AiRatings
import com.warfarellen.netops.arena.ui.text.AiSettingsText
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.model.LevelPolicy
import com.warfarellen.netops.arena.data.ai.lessonRubric
import com.warfarellen.netops.arena.data.ai.labRubric
import com.warfarellen.netops.arena.data.ai.HintLadder
import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiErrors
import com.warfarellen.netops.arena.data.ai.AiRun
import com.warfarellen.netops.arena.data.ai.CategoryReviewResult
import com.warfarellen.netops.arena.data.ai.CategoryReviewStep
import com.warfarellen.netops.arena.data.ai.CategorySeries
import com.warfarellen.netops.arena.data.ai.CategorySyllabus
import com.warfarellen.netops.arena.data.ai.CoursePlace
import com.warfarellen.netops.arena.data.ai.ImportedCurriculumPackDto
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.SimTurnMessage
import com.warfarellen.netops.arena.data.ai.UiAppearancePrefs
import com.warfarellen.netops.arena.data.local.CustomArticleEntity
import com.warfarellen.netops.arena.data.local.CustomCategoryEntity
import com.warfarellen.netops.arena.data.local.CustomLabItemEntity
import com.warfarellen.netops.arena.data.local.CustomQuestionEntity
import com.warfarellen.netops.arena.data.local.CustomTopicEntity
import com.warfarellen.netops.arena.data.local.EngineerNoteEntity
import com.warfarellen.netops.arena.data.local.EngineerProfileEntity
import com.warfarellen.netops.arena.data.local.QuestionProgressEntity
import com.warfarellen.netops.arena.data.local.SavedTopologyEntity
import com.warfarellen.netops.arena.data.local.TopologyLayoutStore
import com.warfarellen.netops.arena.data.local.at
import com.warfarellen.netops.arena.data.local.positions
import com.warfarellen.netops.arena.data.local.SessionHistoryEntity
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureSpec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.engine.anatomy.PacketTraversalScenario
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.DomainMastery
import com.warfarellen.netops.arena.model.EngineerRank
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.ProtocolBlueprint
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.SubnetCalculation
import com.warfarellen.netops.arena.model.SubnetEngine
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopologyDeviceConfig
import com.warfarellen.netops.arena.model.TopologyEvaluation
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop
import com.warfarellen.netops.arena.model.TopologyLinkSpec
import com.warfarellen.netops.arena.model.TopologyLinkStatus
import com.warfarellen.netops.arena.model.TopologyNodeSpec
import com.warfarellen.netops.arena.model.TopologyNodeType
import com.warfarellen.netops.arena.model.TopologyObjective
import com.warfarellen.netops.arena.work.AiTask
import com.warfarellen.netops.arena.work.AiWork
import com.warfarellen.netops.arena.work.AiWorkItem
import com.warfarellen.netops.arena.data.ai.SeriesPlan
import com.warfarellen.netops.arena.data.ai.SyllabusProgress
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.screens.PlannedLesson
import kotlinx.coroutines.ensureActive
import org.json.JSONObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import com.warfarellen.netops.arena.ui.coach.toQuizDifficulty
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NetOpsViewModel(
    private val repository: NetOpsRepository,
    private val aiConfigStore: AiConfigStore,
    val engines: NetOpsEngines = NetOpsEngines(),
    private val background: AiBackground = AiBackground(),
    private val layouts: TopologyLayoutStore = TopologyLayoutStore(),
    voices: com.warfarellen.netops.arena.podcast.VoiceLibrary? = null
) : ViewModel() {

    private val activeSessionFlow = MutableStateFlow<ActiveSessionState?>(null)
    @Volatile private var sessionFinishing = false
    private val liveSimFlow = MutableStateFlow<LiveSimSessionState?>(null)
    private val packetLabFlow = MutableStateFlow<String?>(null)
    private val deviceAnatomyFlow = MutableStateFlow<DeviceArchitectureType?>(null)
    private val focusedManualTopicFlow = MutableStateFlow<String?>(null)
    private val focusedManualSectionFlow = MutableStateFlow<ManualSection?>(null)
    private val selectedDifficultyFlow = MutableStateFlow(QuizDifficulty.ADAPTIVE)
    private val aiTestStatusFlow = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val curriculumStatusFlow = background.curriculumStatus
    private val aiQuizStatusFlow = background.aiQuizStatus
    private val topologyMissionStatusFlow = background.topologyMissionStatus
    private val calcStateFlow = MutableStateFlow("10.24.18.67" to 26)
    private val studioStateFlow = background.studio
    private val isProfileOpenFlow = MutableStateFlow(false)
    private val profileSectionFlow = MutableStateFlow(0)
    private val workshopOpenFlow = MutableStateFlow(false)
    val isWorkshopOpen: kotlinx.coroutines.flow.StateFlow<Boolean> = workshopOpenFlow
    private val aiSettingsFlow = MutableStateFlow<List<AiSettingsPage>>(emptyList())
    /** The open pages of the AI settings, the last one is on screen; empty = closed. */
    val aiSettingsPages: StateFlow<List<AiSettingsPage>> = aiSettingsFlow
    /** Section the profile opens on: 0 progress, 1 achievements, 2 settings, 3 workshop. */
    val profileSection: kotlinx.coroutines.flow.StateFlow<Int> = profileSectionFlow
    private val articleAnatomyFlow = background.articleAnatomy
    private val articleEditorFlow = background.articleEditor
    private val quizEditorFlow = background.quizEditor

    /**
     * Running AI requests of an open screen; cancelling the coroutine also closes the HTTP call.
     * Generation of materials is not here: it goes through [background] and outlives the screens.
     */
    private enum class AiRequest { LIVE_SIM, ASSISTANT, DESIGN_REVIEW, PACKET_COACH, STEPPER_COACH }
    private val aiJobs = HashMap<AiRequest, kotlinx.coroutines.Job>()

    /** Everything the model is asked for in [block] belongs to the generation [run] in the log. */
    private fun launchAi(
        kind: AiRequest, run: AiRun = AiRun(java.util.UUID.randomUUID().toString()), block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit
    ) {
        aiJobs[kind]?.cancel()
        aiJobs[kind] = viewModelScope.launch(run, block = block)
    }

    private val openingFlow = MutableStateFlow(0)
    private var sessionStart: kotlinx.coroutines.Job? = null

    /** Something the player asked for is being read or prepared: a session, an imported course, a saved scheme. */
    val isOpening: StateFlow<Boolean> = openingFlow.map { it > 0 }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private fun launchOpening(block: suspend kotlinx.coroutines.CoroutineScope.() -> Unit) = viewModelScope.launch {
        openingFlow.update { it + 1 }
        try { block() } finally { openingFlow.update { it - 1 } }
    }

    private fun cancelAi(kind: AiRequest) {
        aiJobs.remove(kind)?.cancel()
    }

    init {
        // State that outlived a closed activity: the result stays, the pages do not reopen by themselves.
        studioStateFlow.update { it.copy(isOpen = false) }
        quizEditorFlow.update { it.copy(isOpen = false, aiDraft = null) }
        articleEditorFlow.update { it.copy(aiDraft = null) }
        // The studio starts with the scheme the player left there, unless this process still holds a newer one.
        layouts.studioDraft?.takeIf { studioStateFlow.value.graph == defaultStudioTopology() }
            ?.let { engines.topology.fromPlacedJson(it) }
            ?.let { draft -> studioStateFlow.update { it.copy(graph = draft) } }
        viewModelScope.launch(Dispatchers.Default) {
            studioStateFlow.map { it.graph }.distinctUntilChanged().drop(1).collectLatest { graph ->
                kotlinx.coroutines.delay(300)
                layouts.studioDraft = engines.topology.exportJson(graph)
            }
        }
        viewModelScope.launch {
            repository.ensureProfileInitialized()
        }
    }

    // 1a) Merged content (built-in + user edits). Depends ONLY on the custom-content tables, so answering a
    //     question (which writes question_progress) does not re-merge categories/topics/questions/articles.
    private val mergedContentFlow = combine(
        repository.customCategoriesFlow,
        repository.customTopicsFlow,
        repository.customQuestionsFlow,
        repository.customArticlesFlow,
        repository.customLabItemsFlow
    ) { cats, topics, qs, articles, labItems ->
        val custom = CustomCurriculumInputs(cats, topics, qs, articles, labItems)
        val categories = repository.mergeCategories(custom.categories)
        val mergedTopics = repository.mergeTopics(custom.topics, categories)
        val deletedTopics = repository.deletedTopicIds(custom.topics)
        val mergedQuestions = repository.mergeQuestions(custom.questions, categories, deletedTopics)

        val builtInIds = repository.builtInQuestionIds
        val hiddenBuiltIns = HashSet<String>()
        var activeCustomCount = 0
        var aiCachedCount = 0
        for (cq in custom.questions) {
            if (cq.isDeleted) {
                if (cq.id in builtInIds) hiddenBuiltIns.add(cq.id)
            } else {
                activeCustomCount++
                if (isAiCached(cq.id, cq.sourceLabel)) aiCachedCount++
            }
        }

        MergedContent(
            categories = categories,
            topics = mergedTopics,
            questions = mergedQuestions,
            articles = repository.mergeManualArticles(custom.articles, categories, deletedTopics),
            protocols = repository.mergeProtocols(custom.labItems),
            anatomyArchitectures = repository.mergeAnatomyArchitectures(custom.labItems),
            hiddenQuestionIds = hiddenBuiltIns,
            hiddenArticleIds = custom.articles
                .filter { it.isDeleted && it.id in repository.builtInArticleIds }
                .mapTo(HashSet()) { it.id },
            deletedTopics = custom.topics.filter { it.isDeleted }.map { t ->
                DeletedTopic(t.id, t.titleRu, categories.firstOrNull { it.id == t.categoryId }?.titleRu.orEmpty())
            },
            deletedTopicQuestionIds = if (deletedTopics.isEmpty()) emptySet()
            else repository.mergeQuestions(custom.questions, categories).filter { it.topicId in deletedTopics }.mapTo(HashSet()) { it.id },
            hiddenCategoryIds = custom.categories
                .filter { it.isDeleted && it.id in repository.builtInCategoryIds }
                .mapTo(HashSet()) { it.id },
            hiddenProtocolIds = custom.labItems
                .filter { it.kind == NetOpsRepository.LAB_KIND_PROTOCOL && it.isDeleted && it.id in repository.builtInProtocolIds }
                .mapTo(HashSet()) { it.id },
            hiddenAnatomyScenarioIds = custom.labItems
                .filter { it.kind == NetOpsRepository.LAB_KIND_ANATOMY_SCENARIO && it.isDeleted && it.id in repository.builtInAnatomyScenarioIds }
                .mapTo(HashSet()) { it.id },
            persistedQuestionIds = mergedQuestions.mapTo(HashSet(mergedQuestions.size)) { it.id },
            customQuestionsCount = activeCustomCount,
            aiCachedQuestionsCount = aiCachedCount
        )
    }.flowOn(Dispatchers.Default)

    /** The current study day; emits again when the day changes while the app stays open. */
    private val studyDayFlow = flow {
        while (true) {
            emit(repository.currentEpochDay())
            kotlinx.coroutines.delay(DAY_CHECK_INTERVAL_MS)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    private val lessonProgressRows: kotlinx.coroutines.flow.Flow<Map<String, com.warfarellen.netops.arena.ui.coach.CourseBuilder.Progress>> =
        repository.lessonProgressFlow.distinctUntilChanged()
            .map { rows -> rows.associate { it.stepKey to com.warfarellen.netops.arena.ui.coach.CourseBuilder.Progress(it.isRead, it.isPassed, it.bestCorrect, it.bestTotal, it.isSkipped) } }

    // 1b) SM-2 mastery. Recomputes when the profile or progress changes,
    //     reusing the already merged content.
    private val computedCurriculumFlow = combine(
        repository.profileFlow.distinctUntilChanged(),
        repository.progressListFlow.distinctUntilChanged(),
        mergedContentFlow,
        studyDayFlow,
        lessonProgressRows
    ) { profile, progressList, content, today, lessons ->
        val progressRecords = repository.toProgressRecords(progressList)
        val now = System.currentTimeMillis()

        val masteryList = engines.quiz.computeDomainMastery(
            categories = content.categories,
            allQuestions = content.questions,
            progressById = progressRecords,
            nowMillis = now
        )

        val answeredTopics = engines.quiz.computeTopicMastery(
            topics = content.topics,
            allQuestions = content.questions,
            progressById = progressRecords,
            nowMillis = now
        )
        val topicStates = com.warfarellen.netops.arena.ui.coach.CourseBuilder.withCourseProgress(answeredTopics, content.articles, lessons)

        var strongCount = 0
        var weakCount = 0
        var reviewCount = 0
        for (ts in topicStates) {
            when (ts.health) {
                TopicHealth.STRONG -> strongCount++
                TopicHealth.WEAK -> weakCount++
                TopicHealth.REVIEW_DUE -> reviewCount++
                else -> Unit
            }
        }

        var dueReviews = 0
        val bookmarks = HashSet<String>()
        for (p in progressList) {
            if (p.questionId in content.deletedTopicQuestionIds) continue
            if (p.attempts > 0 && (!p.lastResultCorrect || p.nextReviewAtMillis <= now)) dueReviews++
            if (p.isBookmarked) bookmarks.add(p.questionId)
        }

        ComputedCurriculumBundle(
            profile = profile,
            rank = EngineerRank.fromXp(profile.xp),
            categories = content.categories,
            domainMastery = masteryList,
            topicMastery = topicStates,
            manualArticles = content.articles,
            allEditableQuestions = content.questions,
            hiddenBuiltInQuestionIds = content.hiddenQuestionIds,
            hiddenBuiltInArticleIds = content.hiddenArticleIds,
            deletedTopics = content.deletedTopics,
            hiddenBuiltInCategoryIds = content.hiddenCategoryIds,
            protocols = content.protocols,
            hiddenBuiltInProtocolIds = content.hiddenProtocolIds,
            anatomyArchitectures = content.anatomyArchitectures,
            hiddenBuiltInAnatomyScenarioIds = content.hiddenAnatomyScenarioIds,
            persistedQuestionIds = content.persistedQuestionIds,
            customQuestionsCount = content.customQuestionsCount,
            aiCachedQuestionsCount = content.aiCachedQuestionsCount,
            strongTopicsCount = strongCount,
            weakTopicsCount = weakCount,
            reviewDueCount = reviewCount,
            bookmarkedQuestionIds = bookmarks,
            dueReviewCount = dueReviews,
            unresolvedMistakeIds = progressList.filter { it.attempts > 0 && !it.lastResultCorrect && it.questionId !in content.deletedTopicQuestionIds }.map { it.questionId },
            dailyCompletedToday = profile.dailyCompletedEpochDay == today
        )
    }.flowOn(Dispatchers.Default)

    // 2) Isolated subnet calculator flow — recomputes ONLY when IP or prefix input changes.
    private val calcResultFlow = calcStateFlow.map { (ip, prefix) ->
        CalcBundle(
            ip = ip,
            prefix = prefix,
            result = engines.subnet.calculate(ip, prefix)
        )
    }.flowOn(Dispatchers.Default)

    // 3) Secondary lightweight persistence + DataStore prefs flow.
    private val auxStorageFlow = combine(
        repository.recentSessionsFlow,
        repository.notesFlow,
        repository.savedTopologiesFlow,
        combine(
            aiConfigStore.configFlow,
            aiConfigStore.appearanceFlow,
            aiConfigStore.cachePrefsFlow
        ) { ai, appearance, cachePrefs -> Triple(ai, appearance, cachePrefs) }
    ) { sessions, notes, savedTopos, prefs ->
        AuxStorageBundle(
            sessions = sessions,
            notes = notes,
            savedTopologies = savedTopos,
            aiConfig = prefs.first,
            appearance = prefs.second,
            aiCachePrefs = prefs.third
        )
    }

    private val aiAndStudioFlow = combine(
        aiTestStatusFlow,
        curriculumStatusFlow,
        aiQuizStatusFlow,
        topologyMissionStatusFlow,
        combine(studioStateFlow, articleAnatomyFlow, quizEditorFlow, articleEditorFlow) { st, art, qe, ae ->
            StudioAndEditorsBundle(st, art, qe, ae)
        }
    ) { aiT, curr, aiQ, topoM, extra ->
        AiAndStudioBundle(
            aiTest = aiT,
            curriculumStatus = curr,
            aiQuizStatus = aiQ,
            topologyMissionStatus = topoM,
            studio = extra.studio,
            articleAnatomyStatus = extra.articleAnatomyStatus,
            quizEditor = extra.quizEditor,
            articleEditor = extra.articleEditor
        )
    }

    private val overlayFlagsFlow = combine(
        packetLabFlow,
        focusedManualTopicFlow,
        focusedManualSectionFlow,
        isProfileOpenFlow,
        deviceAnatomyFlow
    ) { pkt, manTopic, manSec, profOpen, anatomy ->
        OverlayFlagsBundle(pkt, manTopic, manSec, profOpen, anatomy)
    }

    private val localControlsFlow = combine(
        activeSessionFlow,
        liveSimFlow,
        selectedDifficultyFlow,
        aiAndStudioFlow,
        overlayFlagsFlow
    ) { session, liveSim, difficulty, aiStudio, flags ->
        ControlsBundle(
            session = session,
            liveSim = liveSim,
            difficulty = difficulty,
            aiStudio = aiStudio,
            flags = flags
        )
    }

    // Final UI assembly is pure reference wiring — O(1) per interactive keystroke or canvas drag frame.
    val uiState: StateFlow<NetOpsUiState> = combine(
        computedCurriculumFlow,
        auxStorageFlow,
        calcResultFlow,
        localControlsFlow
    ) { curr, aux, calc, ctrl ->
        NetOpsUiState(
            profile = curr.profile,
            rank = curr.rank,
            categories = curr.categories,
            domainMastery = curr.domainMastery,
            topicMastery = curr.topicMastery,
            manualArticles = curr.manualArticles,
            customQuestionsCount = curr.customQuestionsCount,
            aiCachedQuestionsCount = curr.aiCachedQuestionsCount,
            persistedQuestionIds = curr.persistedQuestionIds,
            strongTopicsCount = curr.strongTopicsCount,
            weakTopicsCount = curr.weakTopicsCount,
            reviewDueCount = curr.reviewDueCount,
            bookmarkedQuestionIds = curr.bookmarkedQuestionIds,
            dueReviewCount = curr.dueReviewCount,
            unresolvedMistakeIds = curr.unresolvedMistakeIds,
            dailyCompletedToday = curr.dailyCompletedToday,
            recentSessions = aux.sessions,
            notes = aux.notes,
            selectedDifficulty = ctrl.difficulty,
            activeSession = ctrl.session,
            packetLabProtocolId = ctrl.flags.packetLabProtocolId,
            focusedManualTopicId = ctrl.flags.focusedManualTopicId,
            focusedManualSection = ctrl.flags.focusedManualSection,
            aiConfig = aux.aiConfig,
            aiCachePrefs = aux.aiCachePrefs,
            aiTestStatus = ctrl.aiStudio.aiTest.second,
            isTestingAi = ctrl.aiStudio.aiTest.first,
            isGeneratingCurriculum = ctrl.aiStudio.curriculumStatus.first,
            curriculumStatus = ctrl.aiStudio.curriculumStatus.second,
            isGeneratingAiQuiz = ctrl.aiStudio.aiQuizStatus.first,
            aiQuizError = ctrl.aiStudio.aiQuizStatus.second,
            isGeneratingTopologyMission = ctrl.aiStudio.topologyMissionStatus.first,
            topologyMissionError = ctrl.aiStudio.topologyMissionStatus.second,
            liveSimSession = ctrl.liveSim,
            calcIpInput = calc.ip,
            calcPrefixInput = calc.prefix,
            calcResult = calc.result,
            isDarkTheme = aux.appearance.isDarkTheme,
            useDynamicColor = aux.appearance.useDynamicColor,
            isTopologyStudioOpen = ctrl.aiStudio.studio.isOpen,
            studioTopology = ctrl.aiStudio.studio.graph,
            studioSelectedNodeId = ctrl.aiStudio.studio.selectedNodeId,
            savedTopologies = aux.savedTopologies,
            isGeneratingStudioTopology = ctrl.aiStudio.studio.isGenerating,
            studioStatusMessage = ctrl.aiStudio.studio.statusMessage,
            canUndoStudioReplace = ctrl.aiStudio.studio.replacedGraph != null,
            isProfileOpen = ctrl.flags.isProfileOpen,
            deviceAnatomyType = ctrl.flags.deviceAnatomyType,
            allEditableQuestions = curr.allEditableQuestions,
            hiddenBuiltInQuestionIds = curr.hiddenBuiltInQuestionIds,
            hiddenBuiltInArticleIds = curr.hiddenBuiltInArticleIds,
            deletedTopics = curr.deletedTopics,
            hiddenBuiltInCategoryIds = curr.hiddenBuiltInCategoryIds,
            protocols = curr.protocols,
            hiddenBuiltInProtocolIds = curr.hiddenBuiltInProtocolIds,
            anatomyArchitectures = curr.anatomyArchitectures,
            hiddenBuiltInAnatomyScenarioIds = curr.hiddenBuiltInAnatomyScenarioIds,
            isGeneratingArticleAnatomyId = ctrl.aiStudio.articleAnatomyStatus.first,
            articleAnatomyError = ctrl.aiStudio.articleAnatomyStatus.second,
            isAiEditingArticle = ctrl.aiStudio.articleEditor.isAiGenerating,
            articleEditorAiError = ctrl.aiStudio.articleEditor.aiError,
            articleEditorAiDraft = ctrl.aiStudio.articleEditor.aiDraft,
            isQuizManagerOpen = ctrl.aiStudio.quizEditor.isOpen,
            isAiEditingQuestion = ctrl.aiStudio.quizEditor.isAiGenerating,
            quizEditorAiError = ctrl.aiStudio.quizEditor.aiError,
            quizEditorAiDraft = ctrl.aiStudio.quizEditor.aiDraft,
            isLoaded = true
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = NetOpsUiState()
        )

    fun setDifficulty(difficulty: QuizDifficulty) {
        selectedDifficultyFlow.value = difficulty
    }

    // ==================== AI CACHE PREFERENCES & MANUAL CACHE ACTIONS ====================

    fun saveAiCachePrefs(prefs: AiCachePrefs) {
        viewModelScope.launch {
            aiConfigStore.saveCachePrefs(prefs)
        }
    }

    fun clearAiCachedQuestions() {
        viewModelScope.launch {
            repository.clearAiCachedQuestions()
        }
    }

    fun cacheQuestionToBank(question: ChallengeQuestion) {
        val prefs = uiState.value.aiCachePrefs
        // The answer as it is now: the player may move on or close the session while the task is being saved.
        val before = activeSessionFlow.value
        val focusHint = before?.domainLabel.orEmpty()
        viewModelScope.launch {
            val saved = repository.cacheSingleQuestionManually(
                question = question,
                autoBindTopic = prefs.autoBindTopic,
                deduplicateByTitle = prefs.deduplicateByTitle,
                focusHint = focusHint
            )
            activeSessionFlow.update { session ->
                if (session == null) null
                else {
                    val updatedQuestions = session.questions.map { q ->
                        if (q.id == question.id) saved else q
                    }
                    session.copy(questions = updatedQuestions)
                }
            }
            // The second one covers an answer given while the task was being saved.
            val answered = before?.takeIf { it.isRevealed && it.currentQuestion?.id == question.id }
                ?: activeSessionFlow.value?.takeIf { it.isRevealed && it.currentQuestion?.id == saved.id }
            if (answered != null) {
                // The rating already moved when the answer was given; only the review schedule is new.
                repository.recordAnswer(saved, answered.lastAnswerCorrect, countsForSkill = false)
            }
        }
    }

    /** Percent of saved AI tasks in practice; null = the source does not matter. */
    fun setPracticeAiShare(share: Int?) {
        viewModelScope.launch { aiConfigStore.savePracticeAiShare(share) }
    }

    // ==================== SESSION & AI CHALLENGE LAUNCHERS ====================

    fun startSession(
        mode: GameMode,
        focusDomain: NetworkDomain? = null,
        focusCategoryId: String? = null,
        focusTopicId: String? = null,
        difficultyOverride: QuizDifficulty? = null,
        /** Practice of exactly this level (1..3); other levels are used only if the topic has none of it. */
        exactLevel: Int? = null
    ) {
        val chosenDifficulty = difficultyOverride ?: selectedDifficultyFlow.value
        if (mode == GameMode.AI_QUIZ) {
            val label = uiState.value.topicMastery.firstOrNull { it.topic.id == focusTopicId }?.topic?.titleRu
                ?: uiState.value.categories.firstOrNull { it.id == focusCategoryId }?.titleRu
                ?: focusDomain?.titleRu
                ?: AppText.get(R.string.ai_quiz_launcher_dialog_adaptivno_po_slabym_temam)
            startAiQuiz(focusLabel = label, difficulty = chosenDifficulty, topicId = focusTopicId)
            return
        }

        val stateSnap = uiState.value
        // A second tap while the tasks are being picked must not start a second session.
        if (sessionStart?.isActive == true) return
        // Subnet tasks are computed on the spot, and the daily set is one for the day: the share is not for them.
        val aiShare = stateSnap.aiCachePrefs.aiShare.takeIf { mode != GameMode.SUBNET_BLITZ && mode != GameMode.DAILY_INCIDENT }
        sessionStart = launchOpening {
            val count = when {
                focusTopicId != null -> 4
                mode == GameMode.SUBNET_BLITZ -> 6
                mode == GameMode.DAILY_INCIDENT -> 5
                mode == GameMode.HARDCORE_LAB -> 5
                mode == GameMode.PROTOCOL_BLITZ -> 6
                else -> 5
            }
            suspend fun pick(level: Int?) = repository.buildQuestionSet(
                mode = mode,
                focusDomain = focusDomain,
                focusCategoryId = focusCategoryId,
                focusTopicId = focusTopicId,
                difficulty = chosenDifficulty,
                count = count,
                exactLevel = level,
                aiShare = aiShare
            )
            val questions = exactLevel?.let { pick(it) }.orEmpty().ifEmpty { pick(null) }
            val label = stateSnap.topicMastery.firstOrNull { it.topic.id == focusTopicId }?.topic?.titleRu
                ?: stateSnap.categories.firstOrNull { it.id == focusCategoryId }?.titleRu
                ?: focusDomain?.titleRu
                ?: mode.titleRu

            val firstTopoGraph = questions.firstOrNull()?.let(::openingGraph)
            // The start ends here: once the session is shown it can be closed, and the next start must not be ignored.
            sessionStart = null
            activeSessionFlow.value = ActiveSessionState(
                mode = mode,
                difficulty = chosenDifficulty,
                domainLabel = label,
                focusDomain = focusDomain,
                focusCategoryId = focusCategoryId,
                focusTopicId = focusTopicId,
                questions = questions,
                activeTopologyGraph = firstTopoGraph,
                selectedTopologyNodeId = firstTopoGraph?.nodes?.firstOrNull()?.id,
                startedAtMillis = System.currentTimeMillis(),
                sourceNote = aiShare?.let { sourceNote(questions, it) }
            )
        }
    }

    /** Null when the set keeps the chosen share (a fraction of a task may go either way). */
    private fun sourceNote(questions: List<ChallengeQuestion>, aiShare: Int): String? {
        val made = questions.count { it.isAiMade }
        val exact = questions.size * aiShare / 100.0
        return when {
            questions.isEmpty() -> null
            made < kotlin.math.floor(exact) -> AppText.get(R.string.ai_share_few_ai, made, questions.size)
            made > kotlin.math.ceil(exact) -> AppText.get(R.string.ai_share_few_base, questions.size - made, questions.size)
            else -> null
        }
    }

    fun startAiQuiz(
        focusLabel: String = AppText.get(R.string.ai_quiz_launcher_dialog_adaptivno_po_slabym_temam),
        difficulty: QuizDifficulty = selectedDifficultyFlow.value,
        topicId: String? = null,
        mode: GameMode = GameMode.AI_QUIZ,
        count: Int = 4,
        /** Called instead of showing an error (e.g. daily duty falls back to built-in incidents). */
        onFailureFallback: (() -> Unit)? = null
    ) {
        if (aiQuizStatusFlow.value.first) return
        val stateSnap = uiState.value
        val config = stateSnap.aiConfig.forActivity(AiActivity.QUIZ)
        if (!config.isConfigured) {
            aiQuizStatusFlow.value = false to AppText.get(R.string.net_ops_view_model_snachala_nastroyte_api_klyuch)
            return
        }
        val cleanFocus = focusLabel.trim().ifBlank { AppText.get(R.string.ai_quiz_launcher_dialog_adaptivno_po_slabym_temam) }
        val playerContext = buildPlayerProgressSummary(stateSnap)
        val cachePrefs = stateSnap.aiCachePrefs
        aiQuizStatusFlow.value = true to null

        val here = stillHere()
        background.work.start(
            AiTask.QUIZ, AppText.get(R.string.work_quiz, cleanFocus), AppText.get(R.string.progress_quiz),
            onStopped = { aiQuizStatusFlow.value = false to null }
        ) {
            val result = engines.ai.generateAiQuizSession(
                config = config,
                difficulty = concreteDifficulty(difficulty, topicId),
                focusLabel = cleanFocus,
                playerContextSummary = playerContext,
                count = count,
                avoidTitles = repository.knownTaskTitles(topicId)
            )
            result.fold(
                onSuccess = { raw ->
                    val generated = repository.classifyAiQuestions(
                        questions = raw,
                        focusHint = cleanFocus,
                        forcedTopicId = topicId
                    )
                    val effectiveQuestions = if (
                        cachePrefs.cacheAiQuizzes && cachePrefs.cacheMode == AiCacheMode.ALL_GENERATED
                    ) {
                        repository.cacheAiQuestions(generated, cachePrefs, focusHint = cleanFocus)
                    } else {
                        generated
                    }
                    aiQuizStatusFlow.value = false to null
                    val firstTopo = effectiveQuestions.firstOrNull()?.let(::openingGraph)
                    openOrKeep(here, ActiveSessionState(
                        mode = mode,
                        difficulty = difficulty,
                        domainLabel = if (mode == GameMode.DAILY_INCIDENT) AppText.get(R.string.net_ops_view_model_daily_ai_label)
                        else AppText.get(R.string.net_ops_view_model_ai_kviz, cleanFocus),
                        focusTopicId = topicId,
                        questions = effectiveQuestions,
                        activeTopologyGraph = firstTopo,
                        selectedTopologyNodeId = firstTopo?.nodes?.firstOrNull()?.id,
                        startedAtMillis = System.currentTimeMillis()
                    ))
                },
                onFailure = { err ->
                    val text = AiErrorText.of(err)
                    if (onFailureFallback != null && here(this)) {
                        aiQuizStatusFlow.value = false to null
                        onFailureFallback()
                    } else {
                        aiQuizStatusFlow.value = false to text
                        failed(text)
                    }
                }
            )
        }.orRetry { startAiQuiz(focusLabel, difficulty, topicId, mode, count, onFailureFallback) }
    }

    /** Topic the coach would practise now: weakest, else the next one of the track. */
    private fun coachFocusTopic(): com.warfarellen.netops.arena.model.TopicNode? {
        val state = uiState.value
        val id = coachState.value.plan.firstOrNull { it.topicId != null && it.kind != com.warfarellen.netops.arena.ui.coach.PlanKind.HORIZON }?.topicId
        return state.topicMastery.firstOrNull { it.topic.id == id }?.topic
    }

    /**
     * Incidents: with AI an interactive "Живая сеть" incident on the coach's focus topic,
     * offline the built-in incident cases.
     */
    fun startIncidentPractice(topicId: String? = null) {
        val state = uiState.value
        if (state.aiConfig.isConfigured) {
            val topic = topicId?.let { id -> state.topicMastery.firstOrNull { it.topic.id == id }?.topic } ?: coachFocusTopic()
            val focus = topic?.let { "${it.titleRu} (${it.categoryTitle})" }
                ?: coachState.value.specialization.takeIf { it != com.warfarellen.netops.arena.model.Specialization.GENERALIST }?.titleRu
                ?: AppText.get(R.string.main_activity_adaptivno)
            startLiveSimulation(selectedDifficultyFlow.value, focus)
        } else {
            startSession(GameMode.INCIDENT_LAB, focusTopicId = topicId)
        }
    }

    /**
     * Daily duty: with AI five fresh incident tickets for the player's track and level (x2 XP, keeps the
     * streak); without AI or on any AI error, the built-in daily set.
     */
    fun startDailyDuty() {
        val state = uiState.value
        if (!state.aiConfig.isConfigured) {
            startSession(GameMode.DAILY_INCIDENT)
            return
        }
        val coach = coachState.value
        val topics = coach.plan.mapNotNull { it.topicId }.distinct()
            .mapNotNull { id -> state.topicMastery.firstOrNull { it.topic.id == id }?.topic?.titleRu }
        val focus = AppText.get(
            R.string.net_ops_view_model_daily_ai_focus,
            coach.specialization.titleRu,
            topics.ifEmpty { listOf(AppText.get(R.string.main_activity_adaptivno)) }.joinToString(", ")
        )
        startAiQuiz(
            focusLabel = focus,
            difficulty = selectedDifficultyFlow.value,
            mode = GameMode.DAILY_INCIDENT,
            count = 5,
            onFailureFallback = { startSession(GameMode.DAILY_INCIDENT) }
        )
    }

    /** Hides the launcher error; a generation that is still running goes on. */
    fun clearAiQuizError() = aiQuizStatusFlow.update { it.first to null }

    fun startAiTopologyChallenge(
        requirementsPrompt: String,
        difficulty: QuizDifficulty = selectedDifficultyFlow.value,
        buildFromScratch: Boolean = true
    ) {
        if (topologyMissionStatusFlow.value.first) return
        val stateSnap = uiState.value
        val config = stateSnap.aiConfig.forActivity(AiActivity.TOPOLOGY)
        if (!config.isConfigured) {
            topologyMissionStatusFlow.value = false to AppText.get(R.string.net_ops_view_model_snachala_nastroyte_api_klyuch)
            return
        }
        val cleanPrompt = requirementsPrompt.trim().ifBlank {
            AppText.get(R.string.net_ops_view_model_postroit_otkazoustoychivuyu_set_filial)
        }
        val cachePrefs = stateSnap.aiCachePrefs
        topologyMissionStatusFlow.value = true to null

        val here = stillHere()
        background.work.start(
            AiTask.TOPOLOGY, AppText.get(R.string.work_topology), AppText.get(R.string.progress_topology),
            onStopped = { topologyMissionStatusFlow.value = false to null }
        ) {
            // A generated task must have something to do: checks exist and the starting scheme fails them.
            fun isSolvable(q: ChallengeQuestion): Boolean {
                val objective = q.topologyObjective ?: return false
                val start = q.topologyGraph ?: return true
                return !engines.topology.evaluateObjective(start, objective).passed
            }
            var res = engines.ai.generateTopologyChallenge(
                config = config,
                requirementsPrompt = cleanPrompt,
                difficulty = concreteDifficulty(difficulty),
                buildFromScratch = buildFromScratch
            )
            if (res.getOrNull()?.let(::isSolvable) == false) {
                res = engines.ai.generateTopologyChallenge(
                    config = config,
                    requirementsPrompt = cleanPrompt + "\n" + AiPrompt.TOPOLOGY_UNSOLVED.text(),
                    difficulty = concreteDifficulty(difficulty),
                    buildFromScratch = buildFromScratch
                )
                if (res.getOrNull()?.let(::isSolvable) == false) {
                    res = Result.failure(IllegalStateException(AppText.get(R.string.net_ops_view_model_topo_ai_trivial)))
                }
            }
            res.fold(
                onSuccess = { rawQuestion ->
                    val effectiveQuestion = if (
                        cachePrefs.cacheAiTopologyTasks && cachePrefs.cacheMode == AiCacheMode.ALL_GENERATED
                    ) {
                        repository.cacheAiQuestions(
                            questions = listOf(rawQuestion),
                            prefs = cachePrefs,
                            focusHint = cleanPrompt
                        ).first()
                    } else {
                        rawQuestion
                    }
                    topologyMissionStatusFlow.value = false to null
                    val initialGraph = effectiveQuestion.let(::openingGraph)
                    val opened = openOrKeep(here, ActiveSessionState(
                        mode = GameMode.TOPOLOGY_LAB,
                        difficulty = difficulty,
                        domainLabel = AppText.get(R.string.net_ops_view_model_ai_topologiya, effectiveQuestion.title.take(28)),
                        questions = listOf(effectiveQuestion),
                        activeTopologyGraph = initialGraph,
                        selectedTopologyNodeId = initialGraph?.nodes?.firstOrNull()?.id,
                        startedAtMillis = System.currentTimeMillis()
                    ))
                    if (opened) studioStateFlow.update { it.copy(isOpen = false) }
                },
                onFailure = { err ->
                    val text = AiErrorText.of(err)
                    topologyMissionStatusFlow.value = false to text
                    failed(text)
                }
            )
        }.orRetry { startAiTopologyChallenge(requirementsPrompt, difficulty, buildFromScratch) }
    }

    /** Hides the launcher error; a generation that is still running goes on. */
    fun clearTopologyMissionError() = topologyMissionStatusFlow.update { it.first to null }

    fun createTopologyTaskFromStudio(
        title: String,
        scenario: String,
        objective: TopologyObjective,
        difficulty: Int = 2,
        launchImmediately: Boolean = true
    ) {
        val graphSnap = engines.topology.autoLayout(studioStateFlow.value.graph)
        if (graphSnap.nodes.size < 2) {
            studioStateFlow.update { it.copy(statusMessage = AppText.get(R.string.net_ops_view_model_dobavte_minimum_2_opornyh)) }
            return
        }
        val cleanTitle = title.trim().ifBlank { AppText.get(R.string.net_ops_view_model_zadacha, graphSnap.title) }
        val cleanScenario = scenario.trim().ifBlank {
            AppText.get(R.string.net_ops_view_model_postroyte_i_nastroyte_topologiyu)
        }
        val stamp = java.util.UUID.randomUUID().toString().take(8)
        val newQuestion = ChallengeQuestion(
            id = "custom_topo_$stamp",
            domain = NetworkDomain.ROUTING_L3,
            categoryId = "ROUTING_L3",
            topicId = "top_ecmp_clos",
            modeTag = GameMode.TOPOLOGY_LAB,
            difficulty = difficulty.coerceIn(1, 3),
            challengeType = ChallengeType.TOPOLOGY_BUILD,
            title = cleanTitle,
            scenario = cleanScenario,
            topologyGraph = graphSnap,
            topologyObjective = objective,
            postMortem = AppText.get(R.string.net_ops_view_model_polzovatelskaya_arhitekturnaya_zadacha_iz),
            standardRef = "Custom Topology Spec",
            isCustom = true,
            sourceLabel = AppText.get(R.string.net_ops_view_model_konstruktor_topologiy)
        )
        viewModelScope.launch {
            repository.saveEditedQuestion(newQuestion)
            if (launchImmediately) {
                studioStateFlow.update { it.copy(isOpen = false) }
                activeSessionFlow.value = ActiveSessionState(
                    mode = GameMode.TOPOLOGY_LAB,
                    difficulty = selectedDifficultyFlow.value,
                    domainLabel = cleanTitle,
                    questions = listOf(newQuestion),
                    activeTopologyGraph = graphSnap,
                    selectedTopologyNodeId = graphSnap.nodes.firstOrNull()?.id,
                    startedAtMillis = System.currentTimeMillis()
                )
            } else {
                studioStateFlow.update {
                    it.copy(statusMessage = AppText.get(R.string.net_ops_view_model_zadacha_dobavlena_v_bank, cleanTitle))
                }
            }
        }
    }

    // ==================== PACKET LAB, DEVICE ANATOMY & MANUAL FOCUS ====================

    private var labRoundStartedAt = System.currentTimeMillis()

    /** Seconds since the lab was opened or since its previous round was scored. */
    private fun finishLabRound(): Int {
        val now = System.currentTimeMillis()
        return secondsBetween(labRoundStartedAt, now).also { labRoundStartedAt = now }
    }

    private fun secondsBetween(fromMillis: Long, toMillis: Long): Int = ((toMillis - fromMillis) / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    fun openPacketLab(protocolId: String = "proto_ipv4") {
        labRoundStartedAt = System.currentTimeMillis()
        packetLabFlow.value = protocolId
    }

    fun closePacketLab() {
        packetLabFlow.value = null
    }

    fun openDeviceAnatomy(type: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2) {
        labRoundStartedAt = System.currentTimeMillis()
        deviceAnatomyFlow.value = type
    }

    fun closeDeviceAnatomy() {
        deviceAnatomyFlow.value = null
    }

    fun completeDeviceAnatomyCheck(
        scenarioTitle: String,
        xpEarned: Int,
        isCorrect: Boolean
    ) {
        val spentSec = finishLabRound()
        viewModelScope.launch {
            repository.awardLabXp(
                modeTitle = AppText.get(R.string.lab_anatomiya_ustroystv),
                topicLabel = scenarioTitle,
                xpEarned = if (isCorrect) xpEarned else 0,
                correctCount = if (isCorrect) 1 else 0,
                totalCount = 1,
                durationSec = spentSec
            )
        }
    }

    fun openManualForTopic(topicId: String) {
        focusedManualSectionFlow.value = null
        focusedManualTopicFlow.value = topicId
    }

    fun openManualSection(section: ManualSection, topicId: String? = null) {
        focusedManualSectionFlow.value = section
        focusedManualTopicFlow.value = topicId
    }

    fun clearFocusedManualTopic() {
        focusedManualTopicFlow.value = null
        focusedManualSectionFlow.value = null
    }

    fun completePacketLabRound(
        protocolName: String,
        correctCount: Int,
        totalCount: Int,
        xpEarned: Int
    ) {
        val spentSec = finishLabRound()
        viewModelScope.launch {
            repository.awardLabXp(
                modeTitle = AppText.get(R.string.net_ops_view_model_anatomiya_paketov),
                topicLabel = protocolName,
                xpEarned = xpEarned,
                correctCount = correctCount,
                totalCount = totalCount,
                durationSec = spentSec
            )
        }
    }

    // ==================== CUSTOM & AI TRACKS / CATEGORIES ====================

    /** Hides the last result; the progress of a running generation stays. */
    fun clearCurriculumStatus() = curriculumStatusFlow.update { if (it.first) it else false to null }

    /** A message about something the player did by hand: it must not make a running generation look finished. */
    private fun curriculumNote(text: String) = curriculumStatusFlow.update { it.first to text }

    fun saveCategory(
        id: String,
        titleRu: String,
        shortCode: String,
        subtitleRu: String
    ) {
        val cleanTitle = titleRu.trim()
        if (cleanTitle.isEmpty()) return
        val resolvedId = id.trim().ifBlank {
            // The slug keeps only Latin letters, so every Russian title gives the same one: the suffix keeps categories apart.
            "CAT_${engines.ai.slugify(cleanTitle).uppercase()}_${shortUid()}"
        }
        viewModelScope.launch {
            repository.saveCustomCategory(
                CustomCategoryEntity(
                    id = resolvedId,
                    titleRu = cleanTitle,
                    shortCode = shortCode.trim().ifBlank { cleanTitle.take(8) },
                    subtitleRu = subtitleRu.trim().ifBlank { AppText.get(R.string.net_ops_view_model_polzovatelskaya_kategoriya) },
                    sourceLabel = "Manual"
                )
            )
            curriculumNote(AppText.get(R.string.net_ops_view_model_kategoriya_sohranena, cleanTitle))
        }
    }

    fun deleteCustomCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCustomCategory(categoryId)
            curriculumNote(AppText.get(R.string.net_ops_view_model_kategoriya_skryta_udalena))
        }
    }

    fun restoreBuiltInCategory(categoryId: String) {
        viewModelScope.launch {
            repository.restoreBuiltInCategory(categoryId)
            curriculumNote(AppText.get(R.string.net_ops_view_model_standartnaya_kategoriya_vosstanovlena))
        }
    }

    fun saveTopic(
        id: String,
        categoryId: String,
        tier: Int,
        titleRu: String,
        shortLabel: String,
        descriptionRu: String,
        linkedProtocolId: String? = null,
        sourcesRaw: String = ""
    ) {
        val cleanTitle = titleRu.trim()
        if (cleanTitle.isEmpty()) return
        val isBrandNew = id.isBlank()
        val resolvedId = id.trim().ifBlank {
            "top_manual_${engines.ai.slugify(cleanTitle)}_${java.util.UUID.randomUUID().toString().take(8)}"
        }
        val cleanDesc = descriptionRu.trim().ifBlank { AppText.get(R.string.net_ops_view_model_inzhenernaya_tema) }
        val sourcesList = sourcesRaw
            .split("\n", ";")
            .map { it.trim() }
            .filter { it.isNotBlank() }

        viewModelScope.launch {
            repository.saveCustomTopic(
                CustomTopicEntity(
                    id = resolvedId,
                    categoryId = categoryId,
                    tier = tier.coerceIn(1, 3),
                    titleRu = cleanTitle,
                    shortLabel = shortLabel.trim().ifBlank { cleanTitle.take(14) },
                    descriptionRu = cleanDesc,
                    linkedProtocolId = linkedProtocolId,
                    sourceLabel = "Manual"
                )
            )
            val autoFill = isBrandNew && uiState.value.aiConfig.isConfigured && autoTasksWithLessons.value
            if (autoFill) {
                // New topic + AI available: the lesson and tasks are written by AI instead of a stub.
                val appeared = withTimeoutOrNull(5_000) { uiState.first { st -> st.topicMastery.any { it.topic.id == resolvedId } } }
                if (appeared != null) generateTopicTasks(resolvedId, count = 4, withLesson = true)
            } else if (isBrandNew || sourcesList.isNotEmpty()) {
                val effectiveSources = sourcesList.ifEmpty {
                    listOf("IETF RFC Datatracker (datatracker.ietf.org)")
                }
                repository.saveCustomArticle(
                    CustomArticleEntity(
                        id = "man_$resolvedId",
                        categoryId = categoryId,
                        topicId = resolvedId,
                        title = cleanTitle,
                        summary = cleanDesc,
                        cliSnippet = AppText.get(R.string.net_ops_view_model_razdel_spravochnika_dlya_n, cleanTitle),
                        keyPointsJson = JSONArray(listOf(cleanDesc)).toString(),
                        sourcesJson = JSONArray(effectiveSources).toString(),
                        sourceLabel = "Manual"
                    )
                )
            }
            curriculumNote(AppText.get(R.string.net_ops_view_model_tema_i_razdel_spravki, cleanTitle))
        }
    }

    fun deleteTopic(topicId: String) {
        if (topicPageFlow.value == topicId) {
            closeCourseStep()
            closeTopicPage()
        }
        viewModelScope.launch {
            repository.deleteTopic(topicId)
            curriculumNote(AppText.get(R.string.net_ops_view_model_tema_udalena_skryta))
        }
    }

    fun restoreTopic(topicId: String) {
        viewModelScope.launch {
            repository.restoreTopic(topicId)
            curriculumNote(AppText.get(R.string.net_ops_view_model_standartnaya_tema_vosstanovlena))
        }
    }

    fun restoreAllCurriculumBuiltIns() {
        viewModelScope.launch {
            repository.restoreAllCurriculumBuiltIns()
            curriculumNote(AppText.get(R.string.net_ops_view_model_standartnye_kategorii_i_temy))
        }
    }

    fun generateCurriculumWithAi(
        topicPrompt: String,
        categoryId: String,
        categoryTitle: String,
        createNewCategory: Boolean,
        tier: Int
    ) {
        val cleanTopic = topicPrompt.trim()
        if (cleanTopic.isEmpty()) {
            curriculumStatusFlow.value = false to AppText.get(R.string.net_ops_view_model_vvedite_temu_ili_protokol)
            return
        }
        if (curriculumStatusFlow.value.first) return
        val config = uiState.value.aiConfig.forActivity(AiActivity.CURRICULUM)
        if (createNewCategory) {
            generateCategorySeries(config, cleanTopic).orRetry { generateCurriculumWithAi(topicPrompt, categoryId, categoryTitle, true, tier) }
            return
        }
        val started = AppText.get(R.string.net_ops_view_model_generiruem_temu_razdel_spravki)
        curriculumStatusFlow.value = true to started

        startReadable(
            AiTask.TOPIC, AppText.get(R.string.work_topic, cleanTopic), started,
            onStopped = { curriculumStatusFlow.value = false to null }
        ) {
            val res = engines.ai.generateCurriculumPack(
                config = config,
                topicPrompt = cleanTopic,
                targetCategoryId = categoryId,
                targetCategoryTitle = categoryTitle,
                createNewCategory = createNewCategory,
                tier = tier,
                course = if (createNewCategory) null else placeInCategory(categoryId),
                onProgress = { p ->
                    val text = lessonProgressLabel(p)
                    curriculumStatusFlow.value = true to text
                    step(text, p.step, p.total)
                },
                onDraft = { draft(it) }
            ).mapCatching { pack -> repository.importNewPack(pack) }
            res.fold(
                onSuccess = { (pack, added) ->
                    val text = AppText.get(R.string.net_ops_view_model_dobavleno_keysov_razdel_v, pack.topic.titleRu, added) + failedSectionsNote() +
                        pack.tasksError?.let { "\n" + AppText.get(R.string.work_topic_no_tasks, AiErrorText.of(it)) }.orEmpty()
                    curriculumStatusFlow.value = false to text
                    ready(text, pack.topic.id)
                },
                onFailure = { err ->
                    val text = AppText.get(R.string.ai_test_error, AiErrorText.of(err))
                    curriculumStatusFlow.value = false to text
                    failed(text)
                }
            )
        }.orRetry { generateCurriculumWithAi(topicPrompt, categoryId, categoryTitle, createNewCategory, tier) }
    }

    /** What the lessons of an existing category explain, so that a new one does not repeat them. */
    private fun placeInCategory(categoryId: String): CoursePlace {
        val state = uiState.value
        val articles = state.manualArticles.groupBy { it.topicId }
        return CategorySeries.placeAmong(
            com.warfarellen.netops.arena.ui.screens.orderedCategoryTopics(state.topicMastery, categoryId).map { t ->
                t.topic.titleRu to articles[t.topic.id].orEmpty().flatMap { a -> a.sections.map { it.title } }
            }
        )
    }

    /** New category from AI: a plan first. The lessons are written after the player has looked at it, see [startPlannedCourse]. */
    private fun generateCategorySeries(config: AiConfig, categoryPrompt: String): String {
        val here = stillHere()
        return startSeries(AppText.get(R.string.work_course, categoryPrompt), AppText.get(R.string.series_planning)) {
            val onProgress = { p: SyllabusProgress ->
                val text = syllabusProgressLabel(p)
                // A late report must not make a stopped work look busy again.
                if (item?.isRunning == true) curriculumStatusFlow.value = true to text
                step(text)
            }
            engines.ai.generateCategorySyllabus(config, categoryPrompt, onProgress).fold(
                onSuccess = { syllabus ->
                    val open = here(this)
                    val text = AppText.get(R.string.course_plan_ready, syllabus.lessons.size)
                    curriculumStatusFlow.value = false to text
                    ready(text, draftPayload(SeriesPlan(syllabus, shortUid())))
                    if (open) {
                        closePages()
                        openCoursePlan(id)
                    }
                },
                onFailure = { err ->
                    val text = AppText.get(R.string.ai_test_error, AiErrorText.of(err))
                    curriculumStatusFlow.value = false to text
                    failed(text)
                }
            )
        }
    }

    /** A plan no lesson of which has been started yet. */
    private fun draftPayload(plan: SeriesPlan): String = JSONObject().put("draft", true).put("plan", plan.toJson()).toString()

    private fun draftPlanOf(item: AiWorkItem): SeriesPlan? {
        if (item.task != AiTask.COURSE || item.isRunning) return null
        val json = runCatching { JSONObject(item.payload) }.getOrNull()?.takeIf { it.optBoolean("draft") } ?: return null
        return runCatching { SeriesPlan.fromJson(json.getJSONObject("plan")) }.getOrNull()
    }

    private val coursePlanFlow = MutableStateFlow<String?>(null)

    /** The plan of a course on screen, before its lessons are written. */
    val coursePlan: StateFlow<com.warfarellen.netops.arena.data.ai.CategorySyllabus?> = combine(coursePlanFlow, background.work.items) { id, items ->
        items.firstOrNull { it.id == id }?.let(::draftPlanOf)?.syllabus
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private fun openCoursePlan(workId: String) { coursePlanFlow.value = workId }
    fun closeCoursePlan() { coursePlanFlow.value = null }

    /** Every change is saved at once: the plan was paid for and must survive the app being closed. */
    fun editCoursePlan(change: (com.warfarellen.netops.arena.data.ai.CategorySyllabus) -> com.warfarellen.netops.arena.data.ai.CategorySyllabus) {
        val id = coursePlanFlow.value ?: return
        background.work.edit(id) { item ->
            val plan = draftPlanOf(item) ?: return@edit item
            val edited = plan.copy(syllabus = change(plan.syllabus))
            item.copy(payload = draftPayload(edited), message = AppText.get(R.string.course_plan_ready, edited.syllabus.lessons.size))
        }
    }

    /** Writes the lessons of the plan on screen as the player left it. */
    fun startPlannedCourse() {
        val item = background.work.items.value.firstOrNull { it.id == coursePlanFlow.value } ?: return
        val plan = draftPlanOf(item)?.takeIf { it.syllabus.lessons.isNotEmpty() } ?: return
        if (curriculumStatusFlow.value.first) return
        val config = uiState.value.aiConfig.forActivity(AiActivity.CURRICULUM)
        if (!config.isConfigured) return openAiSettings()
        val syllabus = CategorySeries.inPlayersOrder(plan.syllabus)
        // Models like to reuse ids such as CAT_BGP; a new category must not merge into an existing one.
        val taken = uiState.value.categories.mapTo(HashSet()) { it.id } + repository.builtInCategoryIds
        val category = syllabus.category.let { if (it.id in taken) it.copy(id = "${it.id}_${shortUid()}") else it }
        closeCoursePlan()
        val here = stillHere()
        startSeries(item.title, AppText.get(R.string.course_plan_starting), item.id) {
            writeSeries(config, plan.copy(syllabus = syllabus.copy(category = category)), openWhen = here)
        }
    }

    private fun syllabusProgressLabel(p: SyllabusProgress): String = when (p) {
        is SyllabusProgress.Writing -> AppText.get(R.string.series_planning_writing, p.lesson)
        SyllabusProgress.Checking -> AppText.get(R.string.series_planning_check)
    }

    private fun startSeries(title: String, message: String, id: String = java.util.UUID.randomUUID().toString(), block: suspend AiWork.Handle.() -> Unit): String {
        curriculumStatusFlow.value = true to message
        // The text does not open by itself: the page of the course does, with the finished lessons and the one being written.
        return background.work.start(AiTask.COURSE, title, message, id, { curriculumStatusFlow.value = false to null }, block)
    }

    /** Writes the lessons of [plan] that are not in the database yet, then checks the course as a whole. */
    private suspend fun AiWork.Handle.writeSeries(config: AiConfig, plan: SeriesPlan, openWhen: (AiWork.Handle) -> Boolean = { false }) {
        val syllabus = plan.syllabus
        val category = syllabus.category
        val lessons = syllabus.lessons
        val payload = JSONObject().put("categoryId", category.id).put("plan", plan.toJson()).toString()
        savePoint(payload)
        fun progress(text: String, done: Int, part: LessonWriter.Progress? = null) {
            val full = if (part == null) text else text + "\n" + lessonProgressLabel(part)
            curriculumStatusFlow.value = true to full
            // In hundredths, so that the bar also moves within a lesson. The check of the whole course is the last step.
            step(full, done * 100 + (part?.let { it.step * 100 / it.total } ?: 0), (lessons.size + 1) * 100)
        }
        fun stopWith(text: String, resumable: Boolean) {
            curriculumStatusFlow.value = false to text
            if (resumable) failed(text, payload, canResume = true) else failed(text)
        }

        val written = lessons.indices.map { repository.storedCurriculumPack(plan.topicId(it)) }.toTypedArray()
        // Lessons the player deleted are not written again.
        val deletedTopics = repository.deletedTopicIds()
        val removed = lessons.indices.filterTo(HashSet()) { plan.topicId(it) in deletedTopics }
        if (removed.size == lessons.size) return stopWith(AppText.get(R.string.work_course_lessons_deleted), resumable = false)
        if (written.all { it == null }) {
            // The course is open from the start: the player sees its programme and studies while the rest is being written.
            repository.createCourseCategory(category.copy(sourceLabel = "AI (${config.modelName})"), lessons.map { it.title })
            if (openWhen(this)) {
                closePages()
                openCategoryPage(category.id)
            }
        } else if (!repository.customCategoryExists(category.id)) {
            return stopWith(AppText.get(R.string.work_course_deleted), resumable = false)
        }
        var lastError: Throwable? = null
        // An empty balance or a wrong key fails every further lesson in the same way.
        var isBlocked = false
        try {
            for ((index, lesson) in lessons.withIndex()) {
                if (written[index] != null || index in removed || isBlocked) continue
                kotlin.coroutines.coroutineContext.ensureActive()
                val label = AppText.get(R.string.series_progress, index + 1, lessons.size, lesson.title)
                progress(label, index)
                val prompt = AiPrompt.COURSE_LESSON.text(
                    "title" to lesson.title, "focus" to lesson.focus, "number" to index + 1, "count" to lessons.size, "course" to category.titleRu
                )
                val generated = engines.ai.generateCurriculumPack(
                    config = config,
                    topicPrompt = prompt,
                    targetCategoryId = category.id,
                    targetCategoryTitle = category.titleRu,
                    createNewCategory = false,
                    tier = lesson.tier,
                    course = CategorySeries.coursePlace(syllabus, index, written.filterNotNull()),
                    onProgress = { progress(label, index, it) },
                    onDraft = { draft(it, index) }
                )
                kotlin.coroutines.coroutineContext.ensureActive()
                // The player can delete the new category while the rest of the course is being written.
                if (!repository.customCategoryExists(category.id)) return stopWith(AppText.get(R.string.work_course_deleted), resumable = false)
                generated.mapCatching { pack ->
                    val previous = written.take(index).lastOrNull { it != null }?.topic?.id.orEmpty()
                    CategorySeries.attach(pack, category, lesson, plan.topicId(index), previous).also { repository.importCurriculumPack(it) }
                }.onSuccess { written[index] = it }.onFailure {
                    if (it is CancellationException) throw it
                    lastError = it
                    isBlocked = AiErrors.of(it).kind.stopsAll
                }
            }
        } finally {
            if (written.all { it == null }) withContext(kotlinx.coroutines.NonCancellable) { repository.removeEmptyCategory(category.id) }
        }
        if (written.all { it == null }) return stopWith(AppText.get(R.string.ai_test_error, AiErrorText.of(lastError)), resumable = true)
        if (!isBlocked) writeMissingTasks(config, syllabus, written) { progress(it, lessons.size) }?.let {
            lastError = it
            isBlocked = AiErrors.of(it).kind.stopsAll
        }

        val packs = written.filterNotNull()
        val missing = lessons.size - packs.size - removed.size
        val withoutTasks = packs.filter { it.questions.isEmpty() }.map { AppText.get(R.string.quoted, it.topic.titleRu) }
        val incomplete = listOfNotNull(
            AiErrorText.of(lastError).takeIf { missing > 0 || withoutTasks.isNotEmpty() },
            AppText.get(R.string.work_course_incomplete, missing).takeIf { missing > 0 },
            AppText.get(R.string.work_course_no_tasks, withoutTasks.joinToString(", ")).takeIf { withoutTasks.isNotEmpty() }
        ).joinToString("\n")
        if (isBlocked) {
            return stopWith(AppText.get(R.string.series_done, category.titleRu, packs.size, lessons.size, packs.sumOf { it.questions.size }) + "\n" + incomplete, resumable = true)
        }
        // The lessons are already saved, so a failed check never costs the player the generated course.
        progress(AppText.get(R.string.series_review), lessons.size)
        val check = runCatching {
            val review = engines.ai.reviewCategory(config, category.titleRu, packs, ::lessonsInStudy) { step ->
                progress(
                    when (step) {
                        CategoryReviewStep.Checking -> AppText.get(R.string.series_review)
                        is CategoryReviewStep.Fixing -> AppText.get(R.string.series_fix, step.index, step.total, step.lessonTitle)
                    },
                    lessons.size
                )
            }
            repository.applyCategoryReview(packs, review.packs, lessonsInStudy())
            review
        }.onFailure { if (it is CancellationException) throw it }
        val finalPacks = check.getOrNull()?.packs ?: packs
        val text = AppText.get(R.string.series_done, category.titleRu, packs.size, lessons.size, finalPacks.sumOf { it.questions.size }) +
            "\n" + reviewSummary(check) + failedSectionsNote() + if (incomplete.isNotEmpty()) "\n" + incomplete else ""
        curriculumStatusFlow.value = false to text
        ready(text, payload, canResume = incomplete.isNotEmpty())
    }

    /** Lessons of a course that came without tasks get them now. Returns the last error, null when every lesson has tasks. */
    private suspend fun writeMissingTasks(
        config: AiConfig, syllabus: CategorySyllabus, written: Array<ImportedCurriculumPackDto?>, onStep: (String) -> Unit
    ): Throwable? {
        var error: Throwable? = null
        written.indices.forEach { index ->
            val pack = written[index]?.takeIf { it.questions.isEmpty() && it.article != null } ?: return@forEach
            if (error?.let { AiErrors.of(it).kind.stopsAll } == true) return@forEach
            kotlin.coroutines.coroutineContext.ensureActive()
            onStep(AppText.get(R.string.series_tasks, pack.topic.titleRu))
            val place = CategorySeries.coursePlace(syllabus, index, written.filterNotNull())
            engines.ai.generateLessonTasks(config, pack, syllabus.category.titleRu, place).mapCatching { tasks ->
                // The player may have deleted the lesson in the meantime.
                val stored = repository.storedCurriculumPack(pack.topic.id) ?: return@mapCatching
                repository.importCurriculumPack(stored.copy(questions = tasks))
                written[index] = pack.copy(questions = tasks, tasksError = null)
            }.onFailure {
                if (it is CancellationException) throw it
                error = it
            }
        }
        return error
    }

    /** Lessons whose text must not change any more: begun ones and the one on the screen. */
    private suspend fun lessonsInStudy(): Set<String> =
        repository.begunTopicIds() + listOfNotNull(topicPageFlow.value, uiState.value.manualArticles.firstOrNull { it.id == articleReaderFlow.value }?.topicId)

    /** Lessons of a generated course that are planned but not there yet, by category id. */
    val plannedLessons: StateFlow<Map<String, List<PlannedLesson>>> = background.work.items
        .map { items -> items.filter { it.task == AiTask.COURSE && it.payload.isNotBlank() && (it.isRunning || it.canResume) } }
        // The text of the step changes all the time, the list of lessons does not.
        .distinctUntilChangedBy { items -> items.map { listOf(it.id, it.state, it.done / 100, it.hasText, it.payload) } }
        .map { items ->
            items.mapNotNull { item ->
                val plan = runCatching { SeriesPlan.fromJson(JSONObject(item.payload).getJSONObject("plan")) }.getOrNull() ?: return@mapNotNull null
                plan.syllabus.category.id to plan.syllabus.lessons.mapIndexed { i, lesson ->
                    PlannedLesson(
                        topicId = plan.topicId(i), title = lesson.title, number = i + 1, workId = item.id,
                        state = when {
                            item.isRunning && i == item.done / 100 -> PlannedLesson.State.WRITING
                            item.isRunning && i > item.done / 100 -> PlannedLesson.State.WAITING
                            else -> PlannedLesson.State.MISSING
                        }
                    )
                }
            }.toMap()
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    // ==================== BACKGROUND GENERATION: RESULTS AND CONTROL ====================

    val backgroundWork: StateFlow<List<AiWorkItem>> = background.work.items

    /** What the models are thinking right now, by work id. */
    val aiThinking: StateFlow<Map<String, com.warfarellen.netops.arena.work.WorkThought>> = background.work.thinking
    val liveDrafts: StateFlow<Map<String, List<LiveLesson>>> = background.work.drafts

    private val readingWorkFlow = MutableStateFlow<String?>(null)
    /** The work whose text the player reads while it is being written. */
    val readingWork: StateFlow<String?> = readingWorkFlow

    fun readWork(id: String) { readingWorkFlow.value = id }
    fun closeWorkReader() { readingWorkFlow.value = null }

    /** Starts work that writes lesson text and shows the text right away, unless the player is talking to the assistant. */
    private fun startReadable(
        task: AiTask, title: String, message: String, id: String = java.util.UUID.randomUUID().toString(),
        onStopped: () -> Unit, block: suspend AiWork.Handle.() -> Unit
    ): String {
        if (!coachState.value.assistant.sheetOpen) readingWorkFlow.value = id
        return background.work.start(task, title, message, id, onStopped, block)
    }

    /** Names the sections a lesson was saved without, on a new line; empty when there are none. */
    private fun AiWork.Handle.failedSectionsNote(): String {
        val titles = liveDrafts.value[id].orEmpty().flatMap { it.sections }.filter { it.failed }.map { AppText.get(R.string.quoted, it.title) }
        return if (titles.isEmpty()) "" else "\n" + AppText.get(R.string.work_sections_failed, titles.joinToString(", "))
    }

    /** How to ask for the same thing again, by work id. In memory only: after a restart the request has to be written anew. */
    private val retries = java.util.concurrent.ConcurrentHashMap<String, () -> Unit>()

    /** [again] runs with the settings of that moment, so a corrected key or another model is used. */
    private fun String.orRetry(again: () -> Unit) {
        val known = background.work.items.value.mapTo(HashSet()) { it.id }
        retries.keys.retainAll(known)
        if (this in known) retries[this] = again
    }

    fun canRetryWork(id: String): Boolean = retries.containsKey(id)

    fun retryWork(id: String) {
        val again = retries[id] ?: return
        val work = background.work
        if (work.items.value.none { it.id == id && it.state == com.warfarellen.netops.arena.work.AiWorkState.FAILED }) return
        val before = work.items.value.mapTo(HashSet()) { it.id }
        again()
        // Nothing started when the same kind of work is already running: the failed one stays to be tried later.
        if (work.items.value.any { it.id !in before }) {
            retries.remove(id)
            work.dismiss(id)
        }
    }

    private var isCleared = false

    override fun onCleared() {
        isCleared = true
    }

    /** Everything that decides which page is on screen. */
    private fun place(): List<Any?> = listOf(
        screenContextLabel, coursePlanFlow.value, topicPageFlow.value, _openStepKey.value, categoryPageFlow.value, articleReaderFlow.value,
        isProfileOpenFlow.value, aiSettingsFlow.value, workshopOpenFlow.value, curriculumManagerFlow.value, horizonOpenFlow.value,
        studioStateFlow.value.isOpen, quizEditorFlow.value.isOpen, packetLabFlow.value, deviceAnatomyFlow.value,
        activeSessionFlow.value?.startedAtMillis, liveSimFlow.value?.startedAtMillis
    )

    /**
     * Remembers the current page. The returned check says whether the player is still waiting there, so that a result may
     * open by itself; otherwise it is kept in the list of background work.
     */
    private fun stillHere(): (AiWork.Handle) -> Boolean {
        val from = place()
        return { work ->
            // Text the player is reading must not be replaced by the result.
            !isCleared && background.isAppVisible && readingWorkFlow.value != work.id && work.item?.let { it.isRunning && !it.hidden } == true && canOpenResult() && place() == from
        }
    }

    /** An unfinished session or incident must not be replaced. */
    private fun canOpenResult(): Boolean = activeSessionFlow.value?.isFinished != false && liveSimFlow.value == null

    /** Opens a generated session, or keeps it for later when the player is busy elsewhere. True when opened. */
    private fun AiWork.Handle.openOrKeep(here: (AiWork.Handle) -> Boolean, session: ActiveSessionState): Boolean {
        val open = here(this)
        if (open) activeSessionFlow.value = session
        else ready(AppText.get(R.string.work_quiz_ready, session.questions.size), encodeSession(session))
        return open
    }

    /** The page the player is on already shows the result of this work; anywhere else it goes to the list. */
    private fun AiWork.Handle.readyUnless(shown: Boolean, message: String, payload: String) {
        if (!shown) ready(message, payload)
    }

    private fun encodeSession(session: ActiveSessionState): String = JSONObject()
        .put("mode", session.mode.name).put("difficulty", session.difficulty.name).put("label", session.domainLabel)
        .put("topicId", session.focusTopicId.orEmpty()).put("questions", repository.encodeQuestions(session.questions))
        .toString()

    private fun openSession(payload: String) {
        val json = JSONObject(payload)
        val questions = repository.decodeQuestions(json.getJSONArray("questions"), uiState.value.categories)
        if (questions.isEmpty()) return
        val graph = questions.first().let(::openingGraph)
        activeSessionFlow.value = ActiveSessionState(
            mode = GameMode.valueOf(json.getString("mode")),
            difficulty = QuizDifficulty.valueOf(json.getString("difficulty")),
            domainLabel = json.getString("label"),
            focusTopicId = json.optString("topicId").ifBlank { null },
            questions = questions,
            activeTopologyGraph = graph,
            selectedTopologyNodeId = graph?.nodes?.firstOrNull()?.id,
            startedAtMillis = System.currentTimeMillis()
        )
    }

    fun stopWork(id: String) = background.work.stop(id)

    fun dismissWork(id: String) = background.work.dismiss(id)

    /** The launcher window was closed while its request goes on: the result waits in the list instead of opening. */
    fun hideWork(task: AiTask) = background.work.hide(task)

    fun openWork(id: String) {
        // The lessons of a course can be studied while the rest is being written.
        val item = background.work.items.value.firstOrNull { it.id == id && it.canOpen } ?: return
        if (!canOpenResult()) return
        closePages()
        activeSessionFlow.value = null
        when (item.task) {
            AiTask.QUIZ, AiTask.TOPOLOGY -> openSession(item.payload)
            AiTask.COURSE -> if (draftPlanOf(item) != null) openCoursePlan(id) else openCategoryPage(JSONObject(item.payload).getString("categoryId"))
            AiTask.TOPIC -> openTopicPage(item.payload)
            AiTask.ARTICLE_SCHEME -> openArticle(item.payload)
            AiTask.PROTOCOL -> openPacketLab(item.payload)
            AiTask.ANATOMY -> openDeviceAnatomy(DeviceArchitectureType.valueOf(item.payload))
            AiTask.PACKET -> {
                loadPacketScenarios()
                packetAiFlow.update { it.copy(openScenarioId = item.payload) }
                navigateInShell("lab/builder")
            }
            AiTask.LIE -> {
                lie.load()
                lie.open(item.payload)
                navigateInShell("lab/lie")
            }
            AiTask.EXPLAIN -> navigateInShell("lab/explain")
            AiTask.PROVIDER -> navigateInShell("lab/provider")
            AiTask.INTERVIEW -> navigateInShell("lab/interview")
            AiTask.PROTOCOL_TRACE -> {
                loadStepperTraces()
                stepperAiFlow.update { it.copy(openTraceId = item.payload, openRun = -1) }
                navigateInShell("lab/stepper")
            }
            AiTask.ARTICLE ->
                draftToReviewFlow.value = DraftToReview(article = repository.decodeArticle(JSONObject(item.payload), uiState.value.categories))
            AiTask.QUESTION ->
                draftToReviewFlow.value = DraftToReview(question = repository.decodeQuestions(JSONArray(item.payload), uiState.value.categories).firstOrNull())
            AiTask.STUDIO -> {
                val graph = engines.topology.parseGraphObject(JSONObject(item.payload))
                // The scheme is normally in the studio already; after a restart it only exists in the saved result.
                if (studioStateFlow.value.graph.id != graph.id) {
                    studioStateFlow.update { it.copy(graph = graph, replacedGraph = it.graph, selectedNodeId = null) }
                }
                openTopologyStudio()
            }
        }
        // An incomplete course can still be continued after a look at it.
        when {
            item.canResume || item.isRunning || draftPlanOf(item) != null -> Unit
            // The draft was paid for: closing its editor without saving must not lose it.
            item.task == AiTask.ARTICLE -> articleDraftWork = id
            item.task == AiTask.QUESTION -> questionDraftWork = id
            else -> background.work.dismiss(id)
        }
    }

    /** Opens the results asked for from notifications; runs while the app is on screen. */
    suspend fun openRequestedWork(): Unit = background.openRequest.collect { id ->
        if (id == null) return@collect
        background.openRequest.value = null
        // After a cold start the content is still being loaded.
        uiState.first { it.categories.isNotEmpty() }
        if (id == com.warfarellen.netops.arena.career.CareerNotifications.OPEN) openCareer() else openWork(id)
    }

    private fun openCareer() {
        if (!canOpenResult()) return
        closePages()
        activeSessionFlow.value = null
        navigateInShell("lab/career")
    }

    /** Goes on with a course that was stopped, interrupted or left without some lessons. */
    fun resumeWork(id: String) {
        val item = background.work.items.value.firstOrNull { it.id == id && it.canResume && !it.isRunning } ?: return
        val config = uiState.value.aiConfig.forActivity(AiActivity.CURRICULUM)
        if (curriculumStatusFlow.value.first) return
        if (!config.isConfigured) {
            openAiSettings()
            return
        }
        val plan = SeriesPlan.fromJson(JSONObject(item.payload).getJSONObject("plan"))
        startSeries(item.title, AppText.get(R.string.work_course_resume), id) { writeSeries(config, plan) }
    }

    /** A generated article or task whose editor was closed: shown in an editor over any page until saved or dismissed. */
    data class DraftToReview(val article: ManualArticle? = null, val question: ChallengeQuestion? = null)

    private val draftToReviewFlow = MutableStateFlow<DraftToReview?>(null)
    val draftToReview: StateFlow<DraftToReview?> = draftToReviewFlow
    fun closeDraftReview() { draftToReviewFlow.value = null }

    private data class OpenEditor(val itemId: String?, val topicId: String?)

    private var openArticleEditor: OpenEditor? = null
    private var openQuestionEditor: OpenEditor? = null

    /** The editors report what they edit, so that a late draft never lands in the editor of another item. */
    fun onArticleEditorShown(shown: Boolean, articleId: String?, topicId: String?) {
        openArticleEditor = if (shown) OpenEditor(articleId, topicId) else null
        if (!shown) articleDraftWork = null
    }

    fun onQuestionEditorShown(shown: Boolean, questionId: String?) {
        openQuestionEditor = if (shown) OpenEditor(questionId, null) else null
        if (!shown) questionDraftWork = null
    }

    /** The finished works whose drafts are in the editors now. A draft leaves the list only when it is saved or dismissed there. */
    private var articleDraftWork: String? = null
    private var questionDraftWork: String? = null

    /** Saving a draft finishes its work; the saved item then belongs to that generation. */
    private suspend fun saveDraft(workId: String?, save: suspend () -> Unit) {
        if (workId == null || background.work.items.value.none { it.id == workId }) return save()
        withContext(AiRun(workId)) { save() }
        background.work.dismiss(workId)
    }

    private fun shortUid(): String = java.util.UUID.randomUUID().toString().take(6)

    private fun reviewSummary(check: Result<CategoryReviewResult>): String {
        val r = check.getOrElse { return AppText.get(R.string.series_review_failed, AiErrorText.of(it).trimEnd('.')) }
        val parts = buildList {
            r.error?.let { add(AppText.get(R.string.series_review_failed, AiErrorText.of(it).trimEnd('.'))) }
            if (r.duplicates > 0) add(AppText.get(R.string.series_review_duplicates, r.duplicates))
            if (r.brokenTasks > 0) add(AppText.get(R.string.series_review_broken, r.brokenTasks))
            if (r.newTasks > 0) add(AppText.get(R.string.series_review_new, r.newTasks))
            if (r.rewrittenArticles > 0) add(AppText.get(R.string.series_review_theory, r.rewrittenArticles))
            if (r.reordered) add(AppText.get(R.string.series_review_order))
            if (r.unresolved > 0) add(AppText.get(R.string.series_review_unresolved, r.unresolved))
        }
        return if (parts.isEmpty()) AppText.get(R.string.series_review_clean) else parts.joinToString(" ")
    }

    fun importCurriculumFromJson(
        rawJson: String,
        fallbackCategoryId: String
    ) {
        if (rawJson.isBlank()) {
            curriculumNote(AppText.get(R.string.net_ops_view_model_vstavte_json_otvet_ot))
            return
        }
        launchOpening {
            val res = withContext(Dispatchers.Default) {
                engines.ai.parseCurriculumPackJson(
                    rawText = rawJson,
                    fallbackCategoryId = fallbackCategoryId,
                    sourceLabel = "JSON Import"
                )
            }.mapCatching { pack -> repository.importNewPack(pack) }
            res.fold(
                onSuccess = { (pack, added) ->
                    curriculumNote(AppText.get(R.string.net_ops_view_model_importirovano_keysov_spravka, pack.topic.titleRu, added))
                },
                onFailure = { err ->
                    curriculumNote(err.message ?: AppText.get(R.string.net_ops_view_model_nekorrektnyy_json))
                }
            )
        }
    }

    // ==================== QUIZ SESSION HANDLERS (ZERO MULTIPLE-CHOICE) ====================

    fun updateExactInput(text: String) {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(exactInputText = text)
    }

    fun openAnswerHint() {
        activeSessionFlow.update { if (it == null || it.isRevealed || it.isFinished) it else it.copy(hintUsed = true) }
    }

    fun submitExactInput() {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished || current.exactInputText.isBlank()) return
        val q = current.currentQuestion ?: return
        val isCorrect = engines.quiz.evaluateExactInput(current.exactInputText, q.expectedAnswers)
        finalizeQuestionOutcome(current, q, isCorrect)
    }

    fun toggleSequenceOption(optionIndex: Int) {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        val list = current.orderedSelection
        val updated = if (optionIndex in list) {
            list - optionIndex
        } else {
            list + optionIndex
        }
        activeSessionFlow.value = current.copy(orderedSelection = updated)
    }

    fun resetSequence() {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(orderedSelection = emptyList())
    }

    fun submitSequence() {
        val current = activeSessionFlow.value ?: return
        val q = current.currentQuestion ?: return
        if (current.isRevealed || current.isFinished) return
        if (current.orderedSelection.size != q.options.size) return
        val isCorrect = engines.quiz.evaluateSequence(current.orderedSelection, q.correctOrderIndices)
        finalizeQuestionOutcome(current, q, isCorrect)
    }

    fun selectMatchLeft(leftIndex: Int) {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(
            activeMatchLeftIndex = if (current.activeMatchLeftIndex == leftIndex) null else leftIndex
        )
    }

    fun assignMatchRight(originalRightIndex: Int) {
        val current = activeSessionFlow.value ?: return
        val q = current.currentQuestion ?: return
        if (current.isRevealed || current.isFinished || q.matchPairs.isEmpty()) return

        val activeLeft = current.activeMatchLeftIndex
            ?: q.matchPairs.indices.firstOrNull { it !in current.matchPairsSelection.keys }
            ?: return

        val updated = current.matchPairsSelection
            .filterValues { it != originalRightIndex }
            .toMutableMap()
        updated[activeLeft] = originalRightIndex

        val nextLeft = q.matchPairs.indices.firstOrNull { it !in updated.keys }
        activeSessionFlow.value = current.copy(
            matchPairsSelection = updated,
            activeMatchLeftIndex = nextLeft
        )
    }

    fun clearMatchPairs() {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(
            matchPairsSelection = emptyMap(),
            activeMatchLeftIndex = 0
        )
    }

    fun submitMatchPairs() {
        val current = activeSessionFlow.value ?: return
        val q = current.currentQuestion ?: return
        if (current.isRevealed || current.isFinished) return
        if (current.matchPairsSelection.size != q.matchPairs.size || q.matchPairs.isEmpty()) return
        val isCorrect = engines.quiz.evaluateMatchPairs(current.matchPairsSelection, q.matchPairs.size)
        finalizeQuestionOutcome(current, q, isCorrect)
    }

    fun selectFaultHop(hopIndex: Int) {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(selectedFaultHopIndex = hopIndex)
    }

    fun submitFaultHop() {
        val current = activeSessionFlow.value ?: return
        val selected = current.selectedFaultHopIndex ?: return
        if (current.isRevealed || current.isFinished) return
        val q = current.currentQuestion ?: return
        val isCorrect = engines.quiz.evaluateFaultHop(selected, q.faultHopIndex)
        finalizeQuestionOutcome(current, q, isCorrect)
    }

    // ==================== TOPOLOGY CHALLENGE HANDLERS ====================

    fun selectQuestionTopologyNode(nodeId: String?) {
        val current = activeSessionFlow.value ?: return
        activeSessionFlow.value = current.copy(selectedTopologyNodeId = nodeId)
    }

    fun addQuestionTopologyNode(label: String, type: TopologyNodeType) {
        val current = activeSessionFlow.value ?: return
        val graph = current.activeTopologyGraph ?: return
        val obj = current.currentQuestion?.topologyObjective ?: return
        if (!obj.allowAddNode || current.isRevealed || current.isFinished) return
        val countOfType = graph.nodes.count { it.type == type } + 1
        val cleanLabel = label.trim().ifBlank { "${type.shortBadge}-$countOfType" }
        val offset = ((graph.nodes.size % 5) - 2) * 0.08f
        val updated = engines.topology.addNode(
            graph = graph,
            label = cleanLabel,
            type = type,
            role = type.titleRu,
            x = (0.50f + offset).coerceIn(0.22f, 0.78f),
            y = (0.50f - offset).coerceIn(0.22f, 0.78f)
        )
        val newNodeId = updated.nodes.lastOrNull()?.id
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = updated,
            selectedTopologyNodeId = newNodeId ?: current.selectedTopologyNodeId
        )
    }

    fun deleteQuestionTopologyNode(nodeId: String) {
        val current = activeSessionFlow.value ?: return
        val graph = current.activeTopologyGraph ?: return
        val initialIds = current.currentQuestion?.topologyGraph?.nodes?.map { it.id }?.toSet().orEmpty()
        val obj = current.currentQuestion?.topologyObjective ?: return
        if (!obj.allowDeleteNode || current.isRevealed || current.isFinished) return
        // Protect initial anchor endpoints so user doesn't delete required source/target endpoints
        if (nodeId in initialIds && (nodeId == obj.sourceNodeId || nodeId == obj.targetNodeId)) return
        val updated = engines.topology.removeNode(graph, nodeId)
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = updated,
            selectedTopologyNodeId = updated.nodes.firstOrNull()?.id
        )
    }

    fun updateQuestionNodeConfig(nodeId: String, config: TopologyDeviceConfig) {
        val current = activeSessionFlow.value ?: return
        val graph = current.activeTopologyGraph ?: return
        val obj = current.currentQuestion?.topologyObjective ?: return
        if (!obj.allowEditNodeConfig || current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = engines.topology.updateNodeConfig(graph, nodeId, config)
        )
    }

    fun moveQuestionTopologyNode(nodeId: String, nx: Float, ny: Float) {
        val current = activeSessionFlow.value ?: return
        val graph = current.activeTopologyGraph ?: return
        if (current.isRevealed || current.isFinished) return
        val moved = engines.topology.moveNode(graph, nodeId, nx, ny)
        activeSessionFlow.value = current.copy(activeTopologyGraph = moved)
        current.currentQuestion?.let { layouts.save(layoutKey(it), moved.positions()) }
    }

    /** Puts the nodes back where the task had them and lays out the added ones; links and settings stay. */
    fun arrangeQuestionTopology() {
        val current = activeSessionFlow.value ?: return
        val question = current.currentQuestion ?: return
        val graph = current.activeTopologyGraph ?: return
        if (current.isRevealed || current.isFinished) return
        layouts.save(layoutKey(question), emptyMap())
        val original = question.topologyGraph?.let { engines.topology.autoLayout(it).positions() }.orEmpty()
        activeSessionFlow.value = current.copy(activeTopologyGraph = engines.topology.autoLayout(graph.at(original)))
    }

    /** Scheme of a task as it opens: the original links with the nodes where the player put them last time. */
    private fun openingGraph(question: ChallengeQuestion): TopologyGraph? =
        question.topologyGraph?.let { engines.topology.autoLayout(it).at(layouts.positions(layoutKey(question))) }

    /** An author who moves the nodes of a task gets a new key, so an old layout never hides the edit. */
    private fun layoutKey(question: ChallengeQuestion): String =
        "task:${question.id}:${question.topologyGraph?.positions().hashCode()}"

    fun addQuestionTopologyLink(fromId: String, toId: String) {
        val current = activeSessionFlow.value ?: return
        val graph = current.activeTopologyGraph ?: return
        val obj = current.currentQuestion?.topologyObjective ?: return
        if (!obj.allowAddLink || current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = engines.topology.addLink(graph, fromId, toId)
        )
    }

    fun toggleQuestionTopologyLink(linkId: String) {
        val current = activeSessionFlow.value ?: return
        val graph = current.activeTopologyGraph ?: return
        val obj = current.currentQuestion?.topologyObjective ?: return
        if (!obj.allowToggleLink || current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = engines.topology.toggleLinkStatus(graph, linkId)
        )
    }

    fun deleteQuestionTopologyLink(linkId: String) {
        val current = activeSessionFlow.value ?: return
        val graph = current.activeTopologyGraph ?: return
        val obj = current.currentQuestion?.topologyObjective ?: return
        if (!obj.allowDeleteLink || current.isRevealed || current.isFinished) return
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = engines.topology.removeLink(graph, linkId)
        )
    }

    fun resetQuestionTopologyGraph() {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        val relaid = current.currentQuestion?.let(::openingGraph) ?: return
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = relaid,
            selectedTopologyNodeId = relaid.nodes.firstOrNull()?.id,
            topologyEvaluation = null
        )
    }

    fun submitTopologySolution() {
        val current = activeSessionFlow.value ?: return
        if (current.isRevealed || current.isFinished) return
        val q = current.currentQuestion ?: return
        val graph = current.activeTopologyGraph ?: return
        val objective = q.topologyObjective ?: return
        val eval = engines.topology.evaluateObjective(graph, objective)
        // A task whose starting scheme already meets every requirement is broken: nothing to solve,
        // so it neither awards points nor counts as a mistake.
        val initialPasses = q.topologyGraph?.let { engines.topology.evaluateObjective(it, objective).passed } == true
        if (initialPasses) {
            val broken = eval.copy(
                passed = false,
                failedChecks = listOf(AppText.get(R.string.net_ops_view_model_topo_trivial)) + eval.failedChecks
            )
            activeSessionFlow.value = current.copy(topologyEvaluation = broken, lastAnswerCorrect = false, isRevealed = true)
            return
        }
        finalizeQuestionOutcome(current.copy(topologyEvaluation = eval), q, eval.passed)
    }

    private fun finalizeQuestionOutcome(
        state: ActiveSessionState,
        question: ChallengeQuestion,
        isCorrect: Boolean
    ) {
        val newCombo = if (isCorrect) state.currentCombo + 1 else 0
        val newMaxCombo = maxOf(state.maxCombo, newCombo)
        val newCorrectCount = state.correctCount + if (isCorrect) 1 else 0

        activeSessionFlow.value = state.copy(
            lastAnswerCorrect = isCorrect,
            isRevealed = true,
            correctCount = newCorrectCount,
            currentCombo = newCombo,
            maxCombo = newMaxCombo
        )

        val cachePrefs = uiState.value.aiCachePrefs
        val shouldCacheOnSolve = isCorrect &&
            question.id.startsWith("gen_ai_") &&
            cachePrefs.cacheMode == AiCacheMode.ONLY_SOLVED &&
            ((question.challengeType == ChallengeType.TOPOLOGY_BUILD && cachePrefs.cacheAiTopologyTasks) ||
                (question.challengeType != ChallengeType.TOPOLOGY_BUILD && cachePrefs.cacheAiQuizzes))

        viewModelScope.launch {
            if (shouldCacheOnSolve) {
                val cached = repository.cacheSingleQuestionManually(
                    question = question,
                    autoBindTopic = cachePrefs.autoBindTopic,
                    deduplicateByTitle = cachePrefs.deduplicateByTitle,
                    focusHint = state.domainLabel
                )
                activeSessionFlow.update { session ->
                    session?.copy(
                        questions = session.questions.map { q -> if (q.id == question.id) cached else q }
                    )
                }
                repository.recordAnswer(cached, true, hintUsed = state.hintUsed)
            } else {
                repository.recordAnswer(question, isCorrect, hintUsed = state.hintUsed)
            }
        }
    }

    fun nextQuestion() {
        val current = activeSessionFlow.value ?: return
        if (!current.isRevealed) return

        val nextIdx = current.currentIndex + 1
        if (nextIdx < current.questions.size) {
            val nextTopo = current.questions[nextIdx].let(::openingGraph)
            activeSessionFlow.value = current.copy(
                currentIndex = nextIdx,
                exactInputText = "",
                hintUsed = false,
                orderedSelection = emptyList(),
                matchPairsSelection = emptyMap(),
                activeMatchLeftIndex = 0,
                selectedFaultHopIndex = null,
                activeTopologyGraph = nextTopo,
                selectedTopologyNodeId = nextTopo?.nodes?.firstOrNull()?.id,
                topologyEvaluation = null,
                lastAnswerCorrect = false,
                isRevealed = false
            )
        } else {
            // Guard against double taps: isFinished is only set after the DB write completes.
            if (sessionFinishing) return
            sessionFinishing = true
            val elapsed = ((System.currentTimeMillis() - current.startedAtMillis) / 1000L)
                .toInt()
                .coerceAtLeast(1)
            activeSessionFlow.value = current.copy(finishError = null)
            viewModelScope.launch {
                try {
                    // The idempotent writes go first: a retry after a failure must not award XP twice.
                    val examPassed = finishExamIfAny(current)
                    val wasSkipped = current.courseStepKey?.let { repository.hasSkipXp(it) } == true
                    val coursePassed = finishCourseStepIfAny(current)
                    val xp = repository.completeSession(
                        mode = current.mode,
                        domainLabel = current.domainLabel,
                        correctCount = current.correctCount,
                        totalCount = current.questions.size,
                        maxCombo = current.maxCombo,
                        durationSec = elapsed,
                        difficulty = current.difficulty,
                        courseStepKey = current.courseStepKey
                    )
                    updateSameSession(current) {
                        it.copy(
                            isFinished = true,
                            earnedXp = xp,
                            elapsedSec = elapsed,
                            examPassed = examPassed,
                            coursePassed = coursePassed,
                            isSkipXpDeducted = wasSkipped && current.correctCount > 0
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Release the double-tap guard BEFORE publishing the error: whoever sees the error may retry at once.
                    sessionFinishing = false
                    updateSameSession(current) { it.copy(finishError = AppText.get(R.string.session_save_failed)) }
                } finally {
                    sessionFinishing = false
                }
            }
        }
    }

    /** Applies a late result only to the session it belongs to: the player may have left and started another one. */
    private fun updateSameSession(session: ActiveSessionState, transform: (ActiveSessionState) -> ActiveSessionState) {
        activeSessionFlow.update { now ->
            if (now != null && now.startedAtMillis == session.startedAtMillis) transform(now) else now
        }
    }

    fun closeSession() {
        activeSessionFlow.value = null
    }

    // ==================== LIVE NETWORK AI ====================

    /** The log of requests to models, the spending and the balance of the keys. */
    val aiUsage = com.warfarellen.netops.arena.ui.usage.AiUsageController(viewModelScope, repository, aiConfigStore, engines.ai.llm) { uiState.value.aiConfig }

    /** Neural voices, their recordings and settings. */
    val voice = voices?.let { com.warfarellen.netops.arena.ui.voice.VoiceController(viewModelScope, it, aiConfigStore, repository) }

    /** What the AI settings screen can do with the saved models. */
    val aiModelActions = AiModelActions(
        save = { viewModelScope.launch { aiConfigStore.saveModel(it) } },
        delete = { viewModelScope.launch { aiConfigStore.deleteModel(it) } },
        makeDefault = { viewModelScope.launch { aiConfigStore.setDefaultModel(it) } },
        assign = { activity, id -> viewModelScope.launch { aiConfigStore.setModelFor(activity, id) } },
        setDepth = ::setAiDepth,
        setSampling = { activity, sampling -> viewModelScope.launch { aiConfigStore.setSampling(activity, sampling) } },
        setEffort = { activity, effort -> viewModelScope.launch { aiConfigStore.setEffort(activity, effort) } },
        setPrompt = { prompt, text -> viewModelScope.launch { aiConfigStore.setPrompt(prompt, text) } },
        resetPrompts = { viewModelScope.launch { aiConfigStore.resetPrompts() } },
        test = { model, sampling -> testAiConnection(uiState.value.aiConfig.with(model).copy(sampling = sampling)) },
        loadNames = { loadAiModels(uiState.value.aiConfig.with(it)) }
    )

    private fun setAiDepth(activity: AiActivity, depth: AiDepth) {
        viewModelScope.launch { aiConfigStore.setDepth(activity, depth) }
    }

    /** Checks a connection without saving it. */
    fun testAiConnection(config: AiConfig) {
        viewModelScope.launch(AiRun(java.util.UUID.randomUUID().toString(), AppText.get(R.string.ai_usage_connection_check))) {
            if (config.baseUrl.trim().startsWith("http://", ignoreCase = true)) {
                aiTestStatusFlow.value = false to AppText.get(R.string.ai_test_error, AppText.get(R.string.ai_http_not_allowed))
                return@launch
            }
            aiTestStatusFlow.value = true to AppText.get(R.string.net_ops_view_model_proveryaem_podklyuchenie)
            val result = engines.ai.testConnection(config)
            aiTestStatusFlow.value = false to result.fold(
                onSuccess = { msg ->
                    val replaced = engines.ai.llm.reasoningInUse(config) != config.reasoningSupport.fit(config.reasoning)
                    val note = when {
                        !config.reasoning.enabled && engines.ai.llm.ignoresThinkingOff(config) -> R.string.ai_reasoning_off_ignored
                        replaced -> R.string.ai_reasoning_replaced
                        else -> null
                    }
                    val refused = engines.ai.llm.refusedSampling(config).map { AppText.get(it.titleRes()) }
                    listOfNotNull(
                        "OK: $msg",
                        note?.let { AppText.get(it) },
                        refused.takeIf { it.isNotEmpty() }?.let { AppText.get(R.string.ai_sampling_refused, it.joinToString(", ")) }
                    ).joinToString("\n")
                },
                onFailure = { err -> AppText.get(R.string.ai_test_error, AiErrorText.withDetails(err)) }
            )
        }
    }

    fun startLiveSimulation(
        difficulty: QuizDifficulty = selectedDifficultyFlow.value,
        focusLabel: String = AppText.get(R.string.live_sim_adaptivno_po_slabym_mestam)
    ) {
        val state = uiState.value
        val config = state.aiConfig.forActivity(AiActivity.INCIDENT)
        if (!config.isConfigured) {
            liveSimFlow.value = LiveSimSessionState(
                difficulty = difficulty,
                focusLabel = focusLabel,
                isLoading = false,
                errorMessage = AppText.get(R.string.net_ops_view_model_nastroyte_api_klyuch_i)
            )
            return
        }

        val playerContext = buildPlayerProgressSummary(state)
        val started = LiveSimSessionState(
            difficulty = concreteDifficulty(difficulty),
            focusLabel = focusLabel,
            isLoading = true
        )
        liveSimFlow.value = started

        launchAi(AiRequest.LIVE_SIM, incidentRun(started)) {
            val res = engines.ai.startIncidentSimulation(
                config = config,
                difficulty = concreteDifficulty(difficulty),
                focusLabel = focusLabel,
                playerContextSummary = playerContext
            )
            res.fold(
                onSuccess = { payload ->
                    val entry = SimLogEntry(
                        id = System.currentTimeMillis(),
                        command = null,
                        output = payload.terminalOutput,
                        eventNote = payload.networkEventNote
                    )
                    liveSimFlow.value = LiveSimSessionState(
                        // The resolved level, not "adaptive": prompts and XP of the next turns depend on it.
                        difficulty = concreteDifficulty(difficulty),
                        focusLabel = focusLabel,
                        incidentTitle = payload.incidentTitle,
                        alertSummary = payload.alertSummary,
                        topologyHops = payload.topologyHops,
                        topologyGraph = payload.topologyGraph,
                        aiTopologyGraph = payload.topologyGraph,
                        suggestedCommands = payload.suggestedCommands,
                        logEntries = listOf(entry),
                        conversationHistory = listOf(
                            SimTurnMessage("user", AppText.get(R.string.net_ops_view_model_sgeneriruy_incident_dlya_fokusa, focusLabel)),
                            SimTurnMessage("model", payload.rawModelText)
                        ),
                        isLoading = false,
                        // A fresh incident is never already solved, whatever the model says.
                        incidentResolved = false,
                        id = started.id
                    )
                    keepIncident()
                },
                onFailure = { err ->
                    liveSimFlow.update {
                        it?.copy(
                            isLoading = false,
                            errorMessage = AiErrorText.of(err)
                        )
                    }
                }
            )
        }
    }

    fun sendLiveSimCommand(command: String, requestFinalPostMortem: Boolean = false) {
        val cleanCmd = command.trim()
        if (cleanCmd.isEmpty() && !requestFinalPostMortem) return
        val currentSim = liveSimFlow.value ?: return
        if (currentSim.isLoading) return

        val isDiagramEdited = currentSim.topologyGraph.let { it != null && it.withoutLayout() != currentSim.aiTopologyGraph?.withoutLayout() }
        if (!requestFinalPostMortem && !isDiagramEdited) {
            engines.ai.repeatedStep(currentSim.conversationHistory, cleanCmd)?.let { known ->
                val entry = SimLogEntry(System.currentTimeMillis(), cleanCmd, known.terminalOutput, AppText.get(R.string.live_sim_same_output))
                liveSimFlow.update { it?.copy(logEntries = it.logEntries + entry, errorMessage = null) }
                return
            }
        }

        val state = uiState.value
        val config = state.aiConfig.forActivity(AiActivity.INCIDENT)
        val playerContext = buildPlayerProgressSummary(state)

        liveSimFlow.update { it?.copy(isLoading = true, errorMessage = null) }

        launchAi(AiRequest.LIVE_SIM, incidentRun(currentSim)) {
            val baseAction = if (requestFinalPostMortem) {
                AppText.get(R.string.net_ops_view_model_zavershit_tiket_i_vydat)
            } else {
                cleanCmd
            }
            // The model only knows the scheme it drew: tell it what the engineer changed on the canvas.
            val edited = currentSim.topologyGraph
            val actionText = if (edited != null && isDiagramEdited) {
                AiPrompt.INCIDENT_DIAGRAM.text("action" to baseAction, "diagram" to engines.topology.exportJson(edited))
            } else baseAction
            val res = engines.ai.stepSimulation(
                config = config,
                difficulty = currentSim.difficulty,
                focusLabel = currentSim.focusLabel,
                playerContextSummary = playerContext,
                history = currentSim.conversationHistory,
                commandOrAction = actionText,
                requestFinalPostMortem = requestFinalPostMortem,
                graph = edited,
                hops = currentSim.topologyHops
            )

            res.fold(
                onSuccess = { payload ->
                    val newEntry = SimLogEntry(
                        id = System.currentTimeMillis(),
                        command = baseAction,
                        output = payload.terminalOutput,
                        eventNote = payload.networkEventNote
                    )
                    // Surrender never counts as a fix: only a resolution reached by the engineer's own commands does.
                    val resolvedNow = payload.incidentResolved && !requestFinalPostMortem
                    val newlySolved = resolvedNow && !currentSim.outcomeRecorded
                    val surrenderedUnsolved = requestFinalPostMortem && !currentSim.incidentResolved && !currentSim.outcomeRecorded
                    val xpAwarded = when {
                        newlySolved -> {
                            val base = when (currentSim.difficulty) {
                                QuizDifficulty.L3_SENIOR -> 140
                                QuizDifficulty.L2_MIDDLE -> 110
                                QuizDifficulty.ADAPTIVE -> 120
                                QuizDifficulty.L1_NOC -> 85
                            }
                            repository.awardSimulatorXp(
                                topicLabel = currentSim.focusLabel,
                                xpEarned = base,
                                solvedCleanly = true,
                                durationSec = secondsBetween(currentSim.startedAtMillis, System.currentTimeMillis())
                            )
                            base
                        }
                        surrenderedUnsolved -> {
                            repository.awardSimulatorXp(
                                topicLabel = currentSim.focusLabel,
                                xpEarned = 0,
                                solvedCleanly = false,
                                durationSec = secondsBetween(currentSim.startedAtMillis, System.currentTimeMillis())
                            )
                            0
                        }
                        else -> currentSim.awardedXp
                    }

                    liveSimFlow.update { sim ->
                        sim?.copy(
                            incidentTitle = payload.incidentTitle.ifBlank { sim.incidentTitle },
                            alertSummary = payload.alertSummary.ifBlank { sim.alertSummary },
                            topologyHops = payload.topologyHops.ifEmpty { sim.topologyHops },
                            topologyGraph = payload.topologyGraph?.at(sim.topologyGraph?.positions().orEmpty()) ?: sim.topologyGraph,
                            suggestedCommands = payload.suggestedCommands.ifEmpty { sim.suggestedCommands },
                            logEntries = sim.logEntries + newEntry,
                            conversationHistory = sim.conversationHistory + listOf(
                                SimTurnMessage("user", actionText),
                                SimTurnMessage("model", payload.rawModelText)
                            ),
                            isLoading = false,
                            incidentResolved = resolvedNow || sim.incidentResolved,
                            aiTopologyGraph = payload.topologyGraph ?: sim.aiTopologyGraph,
                            outcomeRecorded = sim.outcomeRecorded || newlySolved || surrenderedUnsolved,
                            postMortemVerdict = payload.postMortemVerdict.ifBlank { sim.postMortemVerdict },
                            awardedXp = xpAwarded
                        )
                    }
                    keepIncident()
                },
                onFailure = { err ->
                    liveSimFlow.update {
                        it?.copy(
                            isLoading = false,
                            errorMessage = AiErrorText.of(err)
                        )
                    }
                }
            )
        }
    }

    /** Dragging a node is not a network change, so positions are ignored when diagrams are compared. */
    private fun TopologyGraph.withoutLayout(): TopologyGraph = copy(nodes = nodes.map { it.copy(x = 0f, y = 0f) })

    fun updateLiveSimTopology(updated: TopologyGraph) {
        liveSimFlow.update { it?.copy(topologyGraph = updated) }
    }

    fun updateLiveSimNodeConfig(nodeId: String, config: TopologyDeviceConfig) {
        liveSimFlow.update { sim ->
            val currentGraph = sim?.topologyGraph ?: return@update sim
            sim.copy(topologyGraph = engines.topology.updateNodeConfig(currentGraph, nodeId, config))
        }
    }

    fun closeLiveSim() {
        cancelAi(AiRequest.LIVE_SIM)
        // The diagram may have been edited since the last answer.
        keepIncident()
        liveSimFlow.value = null
    }

    private val incidentCodec by lazy { LiveSimCodec(engines.topology) }

    /** All commands of one incident are one generation in the log, also when it is continued later. */
    private fun incidentRun(sim: LiveSimSessionState) = AiRun(sim.id, AppText.get(R.string.archive_incident_run, sim.focusLabel))

    /** The incidents the player can go on with or look at again without a new request. */
    val savedIncidents = repository.aiArchive.items(ArchiveKind.INCIDENT).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Saving, opening and deleting go one after another: a slow save must not bring a deleted incident or an older state back. */
    private val incidentArchive = kotlinx.coroutines.sync.Mutex()

    private fun keepIncident() {
        val sim = liveSimFlow.value?.takeIf { it.logEntries.isNotEmpty() } ?: return
        viewModelScope.launch {
            incidentArchive.withLock {
                val payload = withContext(Dispatchers.Default) { incidentCodec.encode(sim) }
                repository.aiArchive.save(ArchiveKind.INCIDENT, sim.id, sim.incidentTitle, payload, isDone = sim.incidentResolved || sim.postMortemVerdict.isNotBlank())
            }
        }
    }

    fun openSavedIncident(id: String) {
        launchOpening {
            val sim = incidentArchive.withLock { repository.aiArchive.read(ArchiveKind.INCIDENT, id) }?.let { withContext(Dispatchers.Default) { incidentCodec.decode(it) } } ?: return@launchOpening
            if (liveSimFlow.value == null) liveSimFlow.value = sim
        }
    }

    fun deleteSavedIncident(id: String) {
        viewModelScope.launch { incidentArchive.withLock { repository.aiArchive.delete(ArchiveKind.INCIDENT, id) } }
    }

    // ==================== TOPOLOGY STUDIO (PLAYER & EXTERNAL AI) ====================

    fun openTopologyStudio() {
        studioStateFlow.update {
            it.copy(
                isOpen = true,
                selectedNodeId = it.selectedNodeId ?: it.graph.nodes.firstOrNull()?.id,
                statusMessage = null
            )
        }
    }

    fun closeTopologyStudio() {
        studioStateFlow.update { it.copy(isOpen = false) }
    }

    fun updateStudioTopology(graph: TopologyGraph) {
        studioStateFlow.update {
            val validSelected = it.selectedNodeId?.takeIf { sid -> graph.nodes.any { n -> n.id == sid } }
                ?: graph.nodes.firstOrNull()?.id
            it.copy(graph = graph, selectedNodeId = validSelected)
        }
    }

    fun selectStudioNode(nodeId: String?) {
        studioStateFlow.update { it.copy(selectedNodeId = nodeId) }
    }

    fun updateStudioNodeConfig(nodeId: String, config: TopologyDeviceConfig) {
        studioStateFlow.update {
            it.copy(graph = engines.topology.updateNodeConfig(it.graph, nodeId, config))
        }
    }

    /** Brings back the scheme that the last AI generation, import or load replaced. */
    fun undoStudioReplace() {
        studioStateFlow.update {
            val previous = it.replacedGraph ?: return@update it
            it.copy(graph = previous, replacedGraph = null, selectedNodeId = previous.nodes.firstOrNull()?.id, statusMessage = null)
        }
    }

    fun clearStudioStatus() {
        studioStateFlow.update { it.copy(statusMessage = null, replacedGraph = null) }
    }

    fun generateStudioTopologyWithAi(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        if (studioStateFlow.value.isGenerating) return
        val config = uiState.value.aiConfig.forActivity(AiActivity.TOPOLOGY)
        val started = AppText.get(R.string.net_ops_view_model_model_stroit_2d_topologiyu)
        studioStateFlow.update { it.copy(isGenerating = true, statusMessage = started) }
        val here = stillHere()
        background.work.start(
            AiTask.STUDIO, AppText.get(R.string.work_studio), started,
            onStopped = { studioStateFlow.update { it.copy(isGenerating = false, statusMessage = null) } }
        ) {
            val res = engines.ai.generateTopologyGraph(config, clean)
            res.fold(
                onSuccess = { written ->
                    // Models like to reuse ids: a new scheme must not replace a saved one.
                    val graph = written.copy(id = "topo_ai_${shortUid()}")
                    repository.saveTopology(graph, sourceLabel = AppText.get(R.string.archive_ai_scheme))
                    studioStateFlow.update {
                        it.copy(
                            graph = graph,
                            replacedGraph = it.graph,
                            selectedNodeId = graph.nodes.firstOrNull()?.id,
                            isGenerating = false,
                            statusMessage = AppText.get(R.string.net_ops_view_model_topologiya_narisovana_uzlov, graph.title, graph.nodes.size)
                        )
                    }
                    readyUnless(
                        here(this), AppText.get(R.string.net_ops_view_model_topologiya_narisovana_uzlov, graph.title, graph.nodes.size),
                        engines.topology.exportJson(graph)
                    )
                },
                onFailure = { err ->
                    val text = AppText.get(R.string.ai_test_error, AiErrorText.of(err))
                    studioStateFlow.update { it.copy(isGenerating = false, statusMessage = text) }
                    failed(text)
                }
            )
        }.orRetry { generateStudioTopologyWithAi(prompt) }
    }

    fun importStudioTopologyJson(rawJson: String) {
        launchOpening {
            val res = withContext(Dispatchers.Default) {
                engines.topology.fromJson(rawJson, fallbackTitle = AppText.get(R.string.net_ops_view_model_import_ai))
            }
            res.fold(
                onSuccess = { graph ->
                    studioStateFlow.update {
                        it.copy(
                            graph = graph,
                            replacedGraph = it.graph,
                            selectedNodeId = graph.nodes.firstOrNull()?.id,
                            statusMessage = AppText.get(R.string.net_ops_view_model_zagruzhena_shema_uzlov_linkov, graph.title, graph.nodes.size, graph.links.size)
                        )
                    }
                },
                onFailure = { err ->
                    studioStateFlow.update {
                        it.copy(statusMessage = AppText.get(R.string.ai_test_error, err.message ?: AppText.get(R.string.err_bad_json)))
                    }
                }
            )
        }
    }

    fun saveStudioTopology(graph: TopologyGraph) {
        launchOpening {
            val withId = if (graph.id == "studio_default") {
                graph.copy(id = "topo_${java.util.UUID.randomUUID().toString().take(8)}")
            } else {
                graph
            }
            repository.saveTopology(withId, sourceLabel = AppText.get(R.string.net_ops_view_model_igrok_studiya))
            studioStateFlow.update {
                it.copy(
                    graph = withId,
                    statusMessage = AppText.get(R.string.net_ops_view_model_topologiya_sohranena_v_biblioteku, withId.title)
                )
            }
        }
    }

    fun loadSavedTopology(entity: SavedTopologyEntity) {
        launchOpening {
            val res = withContext(Dispatchers.Default) {
                engines.topology.fromPlacedJson(entity.graphJson)?.let { Result.success(it) }
                    ?: engines.topology.fromJson(entity.graphJson, fallbackTitle = entity.title)
            }
            res.fold(
                onSuccess = { graph ->
                    studioStateFlow.update {
                        it.copy(
                            graph = graph,
                            replacedGraph = it.graph,
                            selectedNodeId = graph.nodes.firstOrNull()?.id,
                            statusMessage = AppText.get(R.string.net_ops_view_model_otkryta_sohranennaya_shema, graph.title)
                        )
                    }
                },
                onFailure = { err ->
                    studioStateFlow.update { it.copy(statusMessage = AppText.get(R.string.net_ops_view_model_oshibka, err.message)) }
                }
            )
        }
    }

    fun deleteSavedTopology(id: String) {
        viewModelScope.launch {
            repository.deleteSavedTopology(id)
            studioStateFlow.update { it.copy(statusMessage = AppText.get(R.string.net_ops_view_model_topologiya_udalena)) }
        }
    }

    /** ADAPTIVE means "my level": AI content gets the player's measured level (per topic when known). */
    private fun concreteDifficulty(difficulty: QuizDifficulty, topicId: String? = null): QuizDifficulty {
        if (difficulty != QuizDifficulty.ADAPTIVE) return difficulty
        val coach = coachState.value
        val level = topicId?.let { coach.skills[it]?.takeIf { s -> s.answered > 0 }?.level } ?: coach.skillLevel
        return level.toQuizDifficulty()
    }

    /** Level line for lesson prompts: the title plus what that level means for the text. */
    private fun lessonProgressLabel(p: com.warfarellen.netops.arena.data.ai.LessonWriter.Progress): String = when (p.stage) {
        com.warfarellen.netops.arena.data.ai.LessonWriter.Stage.PLAN -> AppText.get(R.string.lesson_stage_plan)
        com.warfarellen.netops.arena.data.ai.LessonWriter.Stage.FIND_GAPS -> AppText.get(R.string.lesson_stage_gaps)
        com.warfarellen.netops.arena.data.ai.LessonWriter.Stage.SECTION -> AppText.get(R.string.lesson_stage_section, p.index, p.count, p.detail)
        com.warfarellen.netops.arena.data.ai.LessonWriter.Stage.REVIEW -> AppText.get(R.string.lesson_stage_review, p.index, p.count, p.detail)
        com.warfarellen.netops.arena.data.ai.LessonWriter.Stage.SOURCES -> AppText.get(R.string.lesson_stage_sources)
        com.warfarellen.netops.arena.data.ai.LessonWriter.Stage.TASKS -> AppText.get(R.string.lesson_stage_tasks)
    }

    private fun lessonLevel(level: com.warfarellen.netops.arena.model.EngineerLevel): String =
        level.titleRu + ". " + LevelPolicy.of(level).lessonRubric

    /** Level line for packet tasks and protocol traces. */
    private fun labLevel(): String =
        coachState.value.skillLevel.let { it.titleRu + ". " + LevelPolicy.of(it).labRubric }

    /**
     * What every AI author knows about the player: progress, measured level, per-topic rating/accuracy and the questions
     * they currently get wrong (what they answered is not stored, so only the task and its correct idea are named).
     */
    private fun buildPlayerProgressSummary(state: NetOpsUiState): String {
        val spec = com.warfarellen.netops.arena.model.Specialization.fromName(state.profile.specialization)
        val isGeneralist = spec == com.warfarellen.netops.arena.model.Specialization.GENERALIST
        val coach = coachState.value
        val titles = state.topicMastery.associate { it.topic.id to it.topic.shortLabel }
        val byId = state.allEditableQuestions.associateBy { it.id }
        return AiPrompt.ABOUT_PLAYER.text(
            "rank" to state.rank.titleRu,
            "xp" to state.profile.xp,
            "strong" to state.topicMastery.filter { it.health == TopicHealth.STRONG }.joinToString { it.topic.shortLabel },
            "weak" to state.topicMastery.filter { it.health == TopicHealth.WEAK || it.health == TopicHealth.REVIEW_DUE }
                .joinToString { "${it.topic.shortLabel}(${it.accuracyPercent}%)" },
            "new" to state.topicMastery.filter { it.health == TopicHealth.UNEXPLORED }.take(4).joinToString { it.topic.shortLabel },
            "level" to coach.skillLevel.titleRu,
            "rating" to coach.globalRating.toInt(),
            "certified" to coach.certifiedLevel.titleRu,
            "weakest" to coach.skills.values.filter { it.answered >= 2 }.sortedBy { it.rating }.take(6)
                .joinToString { "${titles[it.topicId] ?: it.topicId}: ${it.rating.toInt()} (${it.correct}/${it.answered})" },
            "mistakes" to state.unresolvedMistakeIds.mapNotNull { byId[it] }.take(6)
                .joinToString("; ") { AppText.get(R.string.quoted, it.title.take(60)) + (it.standardRef.takeIf { r -> r.isNotBlank() }?.let { r -> " [$r]" } ?: "") },
            "specialization" to if (isGeneralist) null else spec.titleRu,
            "specialization_about" to if (isGeneralist) null else spec.descriptionRu,
            "about_me" to aboutMePrompt()
        )
    }

    /** «О себе» as a prompt fragment: background the model should take into account (not instructions). */
    private fun aboutMePrompt(): String =
        aboutMe.value.trim().let { if (it.isEmpty()) "" else AiPrompt.ABOUT_ME.text("text" to it.take(1500)) }

    /** The specialization for the authors of lessons, with «О себе». */
    private fun aboutSpecialization(): String =
        listOf(coachState.value.specialization.titleRu, aboutMePrompt()).filter { it.isNotBlank() }.joinToString("\n")

    fun toggleBookmark(question: ChallengeQuestion) {
        viewModelScope.launch {
            repository.toggleBookmark(question)
        }
    }

    fun updateCalcIp(ip: String) {
        calcStateFlow.update { ip to it.second }
    }

    fun updateCalcPrefix(prefix: Int) {
        calcStateFlow.update { it.first to prefix.coerceIn(0, 32) }
    }

    fun addNote(title: String, command: String, domain: NetworkDomain) {
        viewModelScope.launch {
            repository.addNote(title, command, domain)
        }
    }

    fun updateNote(noteId: Long, title: String, command: String, domain: NetworkDomain) {
        viewModelScope.launch {
            repository.updateNote(noteId, title, command, domain)
        }
    }

    fun deleteNote(noteId: Long) {
        viewModelScope.launch {
            repository.deleteNote(noteId)
        }
    }

    fun updateCallsign(callsign: String) {
        viewModelScope.launch {
            repository.updateCallsign(callsign)
        }
    }

    fun toggleTheme() {
        val next = !uiState.value.isDarkTheme
        viewModelScope.launch {
            aiConfigStore.setDarkTheme(next)
        }
    }

    fun toggleDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            aiConfigStore.setDynamicColor(enabled)
        }
    }

    fun resetProgress() {
        viewModelScope.launch {
            repository.resetAllProgress()
        }
    }

    fun openProfile(section: Int = 0) {
        profileSectionFlow.value = section
        isProfileOpenFlow.value = true
    }

    /** Opens the AI connection form above the current screen; closing it returns to that screen. */
    fun openAiSettings() = openAiSettings(AiSettingsPage.Main)

    /** Opens [page] over the current screen, or over the AI settings page it was chosen on. */
    fun openAiSettings(page: AiSettingsPage) {
        setAssistantSheet(false)
        aiSettingsFlow.update { it + page }
    }

    fun backInAiSettings() = aiSettingsFlow.update { it.dropLast(1) }

    private fun closeAiSettings() { aiSettingsFlow.value = emptyList() }

    /** Closes the full-screen pages covering the tabs, then asks the app shell to open [route]. */
    internal fun navigateInShell(route: String) {
        closePages()
        _navEvents.trySend(NavRequest.Tab(route))
    }

    private fun closePages() {
        closeAiSettings()
        closeProfile()
        closeQuizManager()
        closeTopologyStudio()
        closePacketLab()
        closeDeviceAnatomy()
        closeCurriculumManager()
        closeWorkshop()
        closeHorizon()
        closeTopicPage()
        closeCourseStep()
        closeCategoryPage()
        closeCoursePlan()
        closeArticle()
    }

    fun openWorkshop() { workshopOpenFlow.value = true }
    fun closeWorkshop() { workshopOpenFlow.value = false }

    fun closeProfile() {
        isProfileOpenFlow.value = false
    }

    // ==================== MANUAL HARDWARE ANATOMY EMBEDS (AI) ====================

    fun generateArticleAnatomyWithAi(
        article: ManualArticle,
        archType: DeviceArchitectureType,
        customInstruction: String = ""
    ) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.LESSON)
        if (!config.isConfigured) {
            articleAnatomyFlow.value = null to AppText.get(R.string.net_ops_view_model_snachala_nastroyte_api_klyuch)
            return
        }
        articleAnatomyFlow.value = article.id to null
        val here = stillHere()
        background.work.start(
            AiTask.ARTICLE_SCHEME, AppText.get(R.string.work_scheme, article.title), AppText.get(R.string.work_scheme_running),
            onStopped = { articleAnatomyFlow.value = null to null }
        ) {
            val res = engines.ai.generateAnatomyEmbedForArticle(
                config = config,
                articleTitle = article.title,
                articleSummary = article.summary,
                preferredType = archType,
                customInstruction = customInstruction
            )
            res.fold(
                onSuccess = { spec ->
                    val json = AnatomyJsonCodec.toJson(spec)
                    repository.saveArticleAnatomyOverride(
                        article = article,
                        anatomyJson = json,
                        sourceLabel = if (article.isCustom) article.sourceLabel else "AI Anatomy"
                    )
                    articleAnatomyFlow.value = null to null
                    readyUnless(here(this), AppText.get(R.string.work_scheme_ready), article.id)
                },
                onFailure = { err ->
                    val text = AiErrorText.of(err)
                    articleAnatomyFlow.value = null to text
                    failed(text)
                }
            )
        }.orRetry { generateArticleAnatomyWithAi(article, archType, customInstruction) }
    }

    fun clearArticleAnatomy(article: ManualArticle) {
        viewModelScope.launch {
            repository.saveArticleAnatomyOverride(
                article = article,
                anatomyJson = "",
                sourceLabel = if (article.isCustom) article.sourceLabel else "Built-in"
            )
        }
    }

    fun clearArticleAnatomyError() {
        articleAnatomyFlow.update { it.first to null }
    }

    // ==================== EDITABLE THEORY & REFERENCE MANUAL ====================

    fun saveManualArticle(article: ManualArticle) {
        val isNewLesson = uiState.value.manualArticles.none { it.id == article.id }
        val draftWork = articleDraftWork
        viewModelScope.launch {
            saveDraft(draftWork) { repository.saveManualArticle(article) }
            // A new lesson bound to a topic brings its own practice tasks (when AI is available).
            val topicId = article.topicId
            if (isNewLesson && topicId != null && uiState.value.aiConfig.isConfigured && autoTasksWithLessons.value) {
                generateTopicTasks(topicId, count = 3, lesson = article)
            }
            articleEditorFlow.update { it.copy(aiDraft = null, aiError = null) }
        }
    }

    fun deleteOrHideManualArticle(articleId: String) {
        viewModelScope.launch {
            repository.deleteOrHideArticle(articleId)
        }
    }

    fun restoreBuiltInManualArticle(articleId: String) {
        viewModelScope.launch {
            repository.restoreBuiltInArticle(articleId)
        }
    }

    fun restoreAllBuiltInArticles() {
        viewModelScope.launch {
            repository.restoreAllBuiltInArticles()
        }
    }

    fun generateOrEditArticleWithAi(
        instructionPrompt: String,
        existingArticle: ManualArticle?,
        targetSection: ManualSection,
        domain: NetworkDomain,
        categoryId: String,
        includeAnatomyEmbed: Boolean = true
    ) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.LESSON)
        if (!config.isConfigured) {
            articleEditorFlow.update {
                it.copy(isAiGenerating = false, aiError = AppText.get(R.string.net_ops_view_model_nastroyte_api_klyuch_i_2))
            }
            return
        }
        if (articleEditorFlow.value.isAiGenerating) return
        articleEditorFlow.update { it.copy(isAiGenerating = true, aiError = null) }
        val editor = openArticleEditor
        val writesLesson = existingArticle == null && targetSection != ManualSection.GUIDE
        val block: suspend AiWork.Handle.() -> Unit = {
            val coach = coachState.value
            val res = if (writesLesson) {
                // New theory lesson: multi-pass long-form writer instead of a one-paragraph summary.
                lessonWriter.write(
                    config = config,
                    topicTitle = instructionPrompt.take(160),
                    topicDescription = instructionPrompt,
                    domain = domain,
                    categoryId = categoryId,
                    topicId = null,
                    levelTitle = lessonLevel(coach.skillLevel),
                    specializationTitle = aboutSpecialization(),
                    onProgress = { p -> step(lessonProgressLabel(p), p.step, p.total) },
                    onDraft = { draft(it) }
                ).map { it.copy(section = targetSection) }
            } else {
                engines.ai.generateOrEditManualArticle(
                    config = config,
                    instructionPrompt = instructionPrompt,
                    existingArticle = existingArticle,
                    targetSection = targetSection,
                    domain = domain,
                    categoryId = categoryId,
                    includeAnatomyEmbed = includeAnatomyEmbed
                ).map { draft -> draft.copy(sections = existingArticle?.sections.orEmpty()) }
            }
            res.fold(
                onSuccess = { draft ->
                    val editorWaits = !isCleared && editor != null && openArticleEditor == editor
                    articleEditorFlow.update { it.copy(isAiGenerating = false, aiError = null, aiDraft = draft.takeIf { editorWaits }) }
                    val kept = draft.copy(
                        id = draft.id.takeIf { it != "draft" } ?: "art_${java.util.UUID.randomUUID().toString().take(8)}",
                        topicId = draft.topicId ?: editor?.topicId
                    )
                    // Kept in the list even when the editor shows it, until it is saved.
                    ready(AppText.get(R.string.work_draft_ready) + failedSectionsNote(), repository.encodeArticle(kept).toString())
                    if (editorWaits) articleDraftWork = id
                },
                onFailure = { err ->
                    val text = AiErrorText.of(err)
                    articleEditorFlow.update { it.copy(isAiGenerating = false, aiError = text) }
                    failed(text)
                }
            )
        }
        val title = AppText.get(R.string.work_article, instructionPrompt.trim().take(80))
        val started = AppText.get(R.string.work_article_running)
        val onStopped = { articleEditorFlow.update { it.copy(isAiGenerating = false) } }
        val id = if (writesLesson) startReadable(AiTask.ARTICLE, title, started, onStopped = onStopped, block = block)
        else background.work.start(AiTask.ARTICLE, title, started, onStopped = onStopped, block = block)
        id.orRetry { generateOrEditArticleWithAi(instructionPrompt, existingArticle, targetSection, domain, categoryId, includeAnatomyEmbed) }
    }

    fun clearArticleEditorAiDraft() {
        articleEditorFlow.update { it.copy(aiDraft = null) }
    }

    fun clearArticleEditorAiError() {
        articleEditorFlow.update { it.copy(aiError = null) }
    }

    // ==================== EDITABLE WIRE LAB PROTOCOLS & ANATOMY SCENARIOS ====================

    fun saveProtocolBlueprint(protocol: ProtocolBlueprint) {
        viewModelScope.launch {
            repository.saveProtocolBlueprint(protocol)
        }
    }

    fun deleteOrHideProtocol(protocolId: String) {
        viewModelScope.launch {
            repository.deleteOrHideProtocol(protocolId)
        }
    }

    fun restoreBuiltInProtocol(protocolId: String) {
        viewModelScope.launch {
            repository.restoreBuiltInProtocol(protocolId)
        }
    }

    fun restoreAllBuiltInProtocols() {
        viewModelScope.launch {
            repository.restoreAllBuiltInProtocols()
        }
    }

    fun saveAnatomyScenario(archType: DeviceArchitectureType, scenario: PacketTraversalScenario) {
        viewModelScope.launch {
            repository.saveAnatomyScenario(archType, scenario)
        }
    }

    fun deleteOrHideAnatomyScenario(archType: DeviceArchitectureType, scenarioId: String) {
        viewModelScope.launch {
            repository.deleteOrHideAnatomyScenario(archType, scenarioId)
        }
    }

    fun restoreBuiltInAnatomyScenario(scenarioId: String) {
        viewModelScope.launch {
            repository.restoreBuiltInAnatomyScenario(scenarioId)
        }
    }

    fun restoreAllBuiltInAnatomyScenarios() {
        viewModelScope.launch {
            repository.restoreAllBuiltInAnatomyScenarios()
        }
    }

    // ==================== EDITABLE QUIZ BANK (MANUAL & AI) ====================

    fun openQuizManager() {
        quizEditorFlow.update { it.copy(isOpen = true, aiError = null, aiDraft = null) }
    }

    fun closeQuizManager() {
        quizEditorFlow.update { it.copy(isOpen = false, aiError = null, aiDraft = null) }
    }

    fun saveEditedQuestion(question: ChallengeQuestion) {
        val draftWork = questionDraftWork
        viewModelScope.launch {
            saveDraft(draftWork) { repository.saveEditedQuestion(question) }
            quizEditorFlow.update { it.copy(aiDraft = null, aiError = null) }
        }
    }

    fun deleteOrHideQuestion(questionId: String) {
        viewModelScope.launch {
            repository.deleteOrHideQuestion(questionId)
        }
    }

    fun restoreBuiltInQuestion(questionId: String) {
        viewModelScope.launch {
            repository.restoreBuiltInQuestion(questionId)
        }
    }

    fun restoreAllBuiltInQuestions() {
        viewModelScope.launch {
            repository.restoreAllBuiltInOverrides()
        }
    }

    fun generateOrEditQuestionWithAi(
        instructionPrompt: String,
        existingQuestion: ChallengeQuestion?,
        domain: NetworkDomain,
        categoryId: String,
        topicId: String,
        preferredType: ChallengeType,
        difficulty: Int
    ) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.QUIZ)
        if (!config.isConfigured) {
            quizEditorFlow.update {
                it.copy(isAiGenerating = false, aiError = AppText.get(R.string.net_ops_view_model_nastroyte_api_klyuch_i_2))
            }
            return
        }
        if (quizEditorFlow.value.isAiGenerating) return
        quizEditorFlow.update { it.copy(isAiGenerating = true, aiError = null) }
        val editor = openQuestionEditor
        background.work.start(
            AiTask.QUESTION, AppText.get(R.string.work_question, instructionPrompt.trim().take(80)), AppText.get(R.string.work_question_running),
            onStopped = { quizEditorFlow.update { it.copy(isAiGenerating = false) } }
        ) {
            val res = engines.ai.generateOrEditSingleQuestion(
                config = config,
                instructionPrompt = instructionPrompt,
                existingQuestion = existingQuestion,
                domain = domain,
                categoryId = categoryId,
                topicId = topicId,
                preferredType = preferredType,
                difficulty = difficulty
            )
            res.fold(
                onSuccess = { draft ->
                    val editorWaits = !isCleared && editor != null && openQuestionEditor == editor
                    quizEditorFlow.update { it.copy(isAiGenerating = false, aiError = null, aiDraft = draft.takeIf { editorWaits }) }
                    ready(AppText.get(R.string.work_draft_ready), repository.encodeQuestions(listOf(draft)).toString())
                    if (editorWaits) questionDraftWork = id
                },
                onFailure = { err ->
                    val text = AiErrorText.of(err)
                    quizEditorFlow.update { it.copy(isAiGenerating = false, aiError = text) }
                    failed(text)
                }
            )
        }.orRetry { generateOrEditQuestionWithAi(instructionPrompt, existingQuestion, domain, categoryId, topicId, preferredType, difficulty) }
    }

    fun clearQuizEditorAiDraft() {
        quizEditorFlow.update { it.copy(aiDraft = null) }
    }

    fun clearQuizEditorAiError() {
        quizEditorFlow.update { it.copy(aiError = null) }
    }

    // =====================================================================================
    // v3 COACH: adaptive levels, "Сегодня" plan, exams, breadth, AI assistant with tools,
    // AI for lab items, architecture review and content history.
    // =====================================================================================

    private val topicPageFlow = MutableStateFlow<String?>(null)
    private val horizonOpenFlow = MutableStateFlow(false)
    private val assistantFlow = MutableStateFlow(com.warfarellen.netops.arena.ui.coach.AssistantUiState())
    private val designReviewFlow = MutableStateFlow(com.warfarellen.netops.arena.ui.coach.DesignReviewUiState())
    private val labAiFlow = background.labAi
    private val revisionsFlow = MutableStateFlow<Pair<String, List<com.warfarellen.netops.arena.ui.coach.RevisionUi>>?>(null)
    private var screenContextLabel: String = AppText.get(R.string.main_activity_segodnya)
    /** From the clock: after the chat is cleared, a new message must not get the rating of an old one. */
    private var chatIds = System.currentTimeMillis()

    init {
        // The assistant chat survives restarts: restore it, then save every change of the messages.
        viewModelScope.launch {
            val restored = withContext(Dispatchers.Default) {
                com.warfarellen.netops.arena.ui.coach.AiResultCodec.decodeChat(aiConfigStore.readCache(com.warfarellen.netops.arena.ui.coach.AiResultCodec.CHAT))
            }
            if (restored.isNotEmpty() && assistantFlow.value.messages.isEmpty()) {
                chatIds = maxOf(chatIds, restored.maxOf { it.id })
                assistantFlow.update { it.copy(messages = restored) }
            }
            assistantFlow.map { it.messages }.distinctUntilChanged().drop(1).collect { msgs ->
                val json = withContext(Dispatchers.Default) { com.warfarellen.netops.arena.ui.coach.AiResultCodec.encodeChat(msgs) }
                aiConfigStore.writeCache(com.warfarellen.netops.arena.ui.coach.AiResultCodec.CHAT, json)
            }
        }
    }
    private val assistantAgent by lazy { com.warfarellen.netops.arena.data.ai.AssistantAgent(engines.ai.llm) }

    /** One-shot navigation requests (assistant tools, plan items) consumed by the app shell. */
    // A channel, not a SharedFlow: the shell may not be on screen yet, and the request must wait for it.
    private val _navEvents = kotlinx.coroutines.channels.Channel<NavRequest>(kotlinx.coroutines.channels.Channel.CONFLATED)
    val navEvents: kotlinx.coroutines.flow.Flow<NavRequest> = _navEvents.receiveAsFlow()

    private fun weekStartMillis(): Long {
        val cal = java.util.Calendar.getInstance()
        cal.firstDayOfWeek = java.util.Calendar.MONDAY
        cal.set(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.MONDAY)
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0); cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0); cal.set(java.util.Calendar.MILLISECOND, 0)
        if (cal.timeInMillis > System.currentTimeMillis()) cal.add(java.util.Calendar.WEEK_OF_YEAR, -1)
        return cal.timeInMillis
    }

    private val topicGenFlow = background.topicGen
    private val curriculumManagerFlow = MutableStateFlow(false)
    private val horizonLoadingFlow = MutableStateFlow(false)
    private val autoTasksWithLessons = aiConfigStore.autoTasksWithLessonsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private data class CoachExtras(
        val topicGen: com.warfarellen.netops.arena.ui.coach.TopicGenUiState,
        val managerOpen: Boolean,
        val horizonLoading: Boolean,
        val horizonCache: Triple<Long, String, List<String>>,
        val autoTasks: Boolean
    )

    private val coachExtrasFlow = combine(
        topicGenFlow, curriculumManagerFlow, horizonLoadingFlow, aiConfigStore.horizonCacheFlow, autoTasksWithLessons
    ) { a, b, c, d, e -> CoachExtras(a, b, c, d, e) }

    private val coachUiFlow = combine(
        combine(topicPageFlow, horizonOpenFlow, assistantFlow) { a, b, c -> Triple(a, b, c) },
        combine(designReviewFlow, labAiFlow, revisionsFlow) { a, b, c -> Triple(a, b, c) },
        coachExtrasFlow
    ) { first, second, extras -> Triple(first, second, extras) }

    val coachState: StateFlow<com.warfarellen.netops.arena.ui.coach.CoachState> = combine(
        uiState,
        repository.topicSkillsFlow,
        studyDayFlow.flatMapLatest { day -> repository.sessionsSinceFlow(weekStartMillis()).map { day to it } },
        coachUiFlow
    ) { state, skillRows, (today, weekSessions), ui ->
        val skills = skillRows.associate {
            it.topicId to com.warfarellen.netops.arena.model.TopicSkill(it.topicId, it.rating, it.answered, it.correct)
        }
        val rating = com.warfarellen.netops.arena.ui.coach.CoachPlanner.globalRating(skills.values)
        val skillLevel = com.warfarellen.netops.arena.model.EngineerLevel.fromRating(rating)
        val certified = com.warfarellen.netops.arena.model.EngineerLevel.entries
            .getOrElse(state.profile.certifiedLevel) { com.warfarellen.netops.arena.model.EngineerLevel.JUNIOR }
        val (breadth, untouched) = com.warfarellen.netops.arena.ui.coach.CoachPlanner.breadth(state.topicMastery, skills)
        val (topicPage, horizonOpen, assistant) = ui.first
        val (review, labAi, revisions) = ui.second
        val extras = ui.third
        val aiHorizon = if (extras.horizonCache.first == today) parseHorizonCard(extras.horizonCache.second) else null
        val horizon = aiHorizon ?: com.warfarellen.netops.arena.data.content.HorizonBank.cardForDay(today)
        val specialization = com.warfarellen.netops.arena.model.Specialization.fromName(state.profile.specialization)
        com.warfarellen.netops.arena.ui.coach.CoachState(
            skills = skills,
            globalRating = rating,
            skillLevel = skillLevel,
            certifiedLevel = certified,
            levelProgress = com.warfarellen.netops.arena.ui.coach.CoachPlanner.levelProgress(rating),
            weeklyGoal = state.profile.weeklyGoal,
            weeklyDone = weekSessions.sumOf { it.totalCount },
            breadthPercent = breadth,
            untouchedAreas = untouched,
            horizonCard = horizon,
            horizonFromAi = aiHorizon != null,
            horizonLoading = extras.horizonLoading,
            specialization = specialization,
            topicGen = extras.topicGen,
            autoTasksWithLessons = extras.autoTasks,
            isCurriculumManagerOpen = extras.managerOpen,
            plan = com.warfarellen.netops.arena.ui.coach.CoachPlanner.plan(
                topics = state.topicMastery,
                skills = skills,
                dailyDone = state.dailyCompletedToday,
                reviewDue = state.dueReviewCount,
                certified = certified,
                skillLevel = skillLevel,
                aiConfigured = state.aiConfig.isConfigured,
                horizon = horizon,
                specialization = specialization,
                trackCategoryIds = specialization.trackCategoryIds(state.categories)
            ),
            trackCategoryIds = specialization.trackCategoryIds(state.categories),
            topicPageId = topicPage,
            isHorizonOpen = horizonOpen,
            assistant = assistant,
            designReview = review,
            labAi = labAi,
            revisions = revisions?.second,
            revisionTitle = revisions?.first.orEmpty()
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), com.warfarellen.netops.arena.ui.coach.CoachState())

    /** Names the open page for the assistant; [snapshot] is what the page shows. */
    fun setScreenContext(label: String, snapshot: String? = null) {
        screenContextLabel = label
        screenSnapshot = snapshot
    }

    /** What the open screen shows right now (spoiler-free); the assistant gets it with every request. Null clears it. */
    @Volatile private var screenSnapshot: String? = null
    fun setScreenSnapshot(text: String?) { screenSnapshot = text }

    internal fun screenForAssistant(): String {
        val task = uiState.value.activeSession?.currentQuestion
        return AiPrompt.ASSISTANT_SCREEN.text(
            "screen" to screenContextLabel,
            "state" to screenSnapshot?.take(1800),
            "task" to task?.title?.take(100),
            "hints" to task?.let { hintLadder[it.id] ?: 0 },
            "max_hints" to HintLadder.MAX_LEVEL,
            "incident" to liveSimFlow.value?.takeIf { !it.isLoading || it.logEntries.isNotEmpty() }?.let(::liveIncidentText)
        )
    }

    private val hintLadder = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** What the player sees in the live incident; the hidden root cause lives only in the model's own history. */
    private fun liveIncidentText(sim: LiveSimSessionState): String = AiPrompt.ASSISTANT_INCIDENT.text(
        "title" to sim.incidentTitle,
        "alert" to sim.alertSummary.take(300),
        "resolved" to sim.incidentResolved,
        "diagram" to sim.topologyGraph?.let { g ->
            g.nodes.joinToString("; ") { "${it.label} (${it.type.name}, ${it.status.name})" } +
                ". Links: " + g.links.joinToString("; ") { "${it.fromId}-${it.toId} ${it.status.name}" }
        },
        "commands" to sim.logEntries.takeLast(5).joinToString("\n") { "> ${it.command.orEmpty()}\n${it.output.take(300)}" },
        "hints" to (hintLadder["live:${sim.startedAtMillis}"] ?: 0),
        "max_hints" to HintLadder.MAX_LEVEL
    )

    private val categoryPageFlow = MutableStateFlow<String?>(null)
    val categoryPageId: StateFlow<String?> = categoryPageFlow
    fun openCategoryPage(categoryId: String) { categoryPageFlow.value = categoryId }
    fun closeCategoryPage() { categoryPageFlow.value = null }

    /** The article reader opens as its own page above the topic and category pages (theory is never expanded in place). */
    private val articleReaderFlow = MutableStateFlow<String?>(null)
    val articleReaderId: StateFlow<String?> = articleReaderFlow
    fun openArticle(articleId: String) { articleReaderFlow.value = articleId }
    fun closeArticle() { articleReaderFlow.value = null }

    fun openTopicPage(topicId: String) { topicPageFlow.value = topicId }
    fun closeTopicPage() { topicPageFlow.value = null }
    fun openHorizon() { horizonOpenFlow.value = true }
    fun closeHorizon() { horizonOpenFlow.value = false }

    fun setWeeklyGoal(goal: Int) {
        viewModelScope.launch { repository.setWeeklyGoal(goal) }
    }

    /** Practice of one topic at the player's adaptive level, or strictly at an explicit one. */
    fun startTopicPractice(topicId: String, level: com.warfarellen.netops.arena.model.EngineerLevel? = null) {
        if (level == null) {
            startSession(GameMode.TRACK_DRILL, focusTopicId = topicId, difficultyOverride = QuizDifficulty.ADAPTIVE)
            return
        }
        viewModelScope.launch {
            val found = repository.buildQuestionSet(
                GameMode.TRACK_DRILL, focusTopicId = topicId, difficulty = level.toQuizDifficulty(), count = MIN_LEVEL_TASKS, exactLevel = level.taskDifficulty
            ).size
            if (found >= MIN_LEVEL_TASKS) startLevelPractice(topicId, level)
            else levelOfferFlow.value = com.warfarellen.netops.arena.ui.coach.LevelPracticeOffer(topicId, level, found, uiState.value.aiConfig.isConfigured)
        }
    }

    private fun startLevelPractice(topicId: String, level: com.warfarellen.netops.arena.model.EngineerLevel) = startSession(
        GameMode.TRACK_DRILL, focusTopicId = topicId, difficultyOverride = level.toQuizDifficulty(), exactLevel = level.taskDifficulty
    )

    private val levelOfferFlow = MutableStateFlow<com.warfarellen.netops.arena.ui.coach.LevelPracticeOffer?>(null)
    /** Too few tasks of the chosen level: the player decides whether to create more or to solve what there is. */
    val levelOffer: StateFlow<com.warfarellen.netops.arena.ui.coach.LevelPracticeOffer?> = levelOfferFlow

    fun dismissLevelOffer() { levelOfferFlow.value = null }

    fun acceptLevelOffer(create: Boolean) {
        val offer = levelOfferFlow.value ?: return
        levelOfferFlow.value = null
        if (create) generateTopicTasks(offer.topicId, count = 4, level = offer.level, startAfter = true)
        else startLevelPractice(offer.topicId, offer.level)
    }

    /** Level exam: 8 mixed tasks of the level (Architect: topology design tasks); pass ≥ 75%. */
    fun startLevelExam(level: com.warfarellen.netops.arena.model.EngineerLevel) {
        val diff = level.toQuizDifficulty()
        val isArchitect = level == com.warfarellen.netops.arena.model.EngineerLevel.ARCHITECT
        viewModelScope.launch {
            val questions = repository.buildQuestionSet(
                mode = if (isArchitect) GameMode.TOPOLOGY_LAB else GameMode.HARDCORE_LAB,
                difficulty = diff,
                count = if (isArchitect) 3 else 8,
                // Without it the lab mode picks only the hardest tasks, whatever the level is.
                exactLevel = if (isArchitect) null else level.taskDifficulty
            )
            if (questions.isEmpty()) return@launch
            val firstTopo = questions.first().let(::openingGraph)
            activeSessionFlow.value = ActiveSessionState(
                mode = if (isArchitect) GameMode.TOPOLOGY_LAB else GameMode.HARDCORE_LAB,
                difficulty = diff,
                domainLabel = AppText.get(R.string.net_ops_view_model_ekzamen, level.titleRu),
                questions = questions,
                activeTopologyGraph = firstTopo,
                selectedTopologyNodeId = firstTopo?.nodes?.firstOrNull()?.id,
                startedAtMillis = System.currentTimeMillis(),
                examLevel = level
            )
        }
    }

    /** Called after a session is stored: certifies the level when an exam is passed. */
    private suspend fun finishExamIfAny(session: ActiveSessionState): Boolean? {
        val level = session.examLevel ?: return null
        val total = session.questions.size.coerceAtLeast(1)
        val passed = session.correctCount.toDouble() / total >= com.warfarellen.netops.arena.ui.coach.CoachPlanner.EXAM_PASS_RATIO
        if (passed) repository.certifyLevel(level)
        return passed
    }

    // ---------------- Assistant ----------------

    private fun buildAssistantContext(): String {
        val state = uiState.value
        val coach = coachState.value
        val root = org.json.JSONObject()
            .put("callsign", state.profile.callsign)
            .put("aboutMe", aboutMe.value.take(1500))
            .put("xp", state.profile.xp)
            .put("streakDays", state.profile.streakDays)
            .put("specialization", coach.specialization.titleRu + " — " + coach.specialization.descriptionRu)
            .put("skillLevel", coach.skillLevel.titleRu)
            .put("certifiedLevel", coach.certifiedLevel.titleRu)
            .put("rating", coach.globalRating.toInt())
            .put("weeklyGoal", coach.weeklyGoal)
            .put("weeklyDone", coach.weeklyDone)
            .put("breadthPercent", coach.breadthPercent)
            .put("untouchedAreas", org.json.JSONArray(coach.untouchedAreas))
            .put("dueReview", state.dueReviewCount)
            .put("aiCachedTasks", state.aiCachedQuestionsCount)
        val cats = org.json.JSONArray()
        state.categories.forEach { cats.put(org.json.JSONObject().put("id", it.id).put("title", it.titleRu)) }
        root.put("categories", cats)
        val topics = org.json.JSONArray()
        state.topicMastery.forEach { t ->
            val sk = coach.skills[t.topic.id]
            topics.put(
                org.json.JSONObject()
                    .put("id", t.topic.id)
                    .put("title", t.topic.titleRu)
                    .put("category", t.topic.categoryId)
                    .put("tier", t.topic.tier)
                    .put("health", t.health.name)
                    .put("started", t.isStarted)
                    .put("completed", t.isCompleted)
                    .put("checksSkipped", t.isTestSkipped)
                    .put("openMistakes", t.openMistakes)
                    .put("answered", sk?.answered ?: 0)
                    .put("correct", sk?.correct ?: 0)
                    .put("level", sk?.level?.titleRu ?: AppText.get(R.string.net_ops_view_model_net_dannyh))
            )
        }
        root.put("topics", topics)
        val recent = org.json.JSONArray()
        state.recentSessions.take(5).forEach {
            recent.put("${it.modeName}: ${it.correctCount}/${it.totalCount}")
        }
        root.put("recentSessions", recent)
        root.put("protocols", org.json.JSONArray().apply { state.protocols.take(40).forEach { put("${it.id} — ${it.name}") } })
        specializationGuess.value?.let { g ->
            root.put("specializationEstimate", "${g.specialization.titleRu}; ${g.reasons.joinToString("; ")}")
        }
        root.put("autoSpecialization", autoSpecialization.value)
        val ach = achievements.value
        if (ach.isNotEmpty()) {
            root.put("achievements", "${ach.count { it.unlocked }}/${ach.size}; next: " +
                ach.filterNot { it.unlocked }.sortedByDescending { it.progress }.take(3)
                    .joinToString { AppText.get(it.titleRes) + " ${it.current}/${it.target}" })
        }
        return root.toString()
    }

    /** The course of a topic as the topic page shows it (used by assistant tools). */
    private fun courseFor(topicId: String): com.warfarellen.netops.arena.ui.coach.TopicCourse {
        val state = uiState.value
        val own = state.allEditableQuestions.filter { it.lessonStepKey.isNotBlank() }.groupingBy { it.lessonStepKey }.eachCount() +
            (com.warfarellen.netops.arena.data.content.course.CourseBank.forTopic(topicId)?.let { c -> c.sections.indices.associate { "${c.articleId}#$it" to 3 } } ?: emptyMap())
        return com.warfarellen.netops.arena.ui.coach.CourseBuilder.build(topicId, state.manualArticles.filter { it.topicId == topicId }, lessonProgress.value, own)
    }

    private fun courseStepArg(topicId: String, args: org.json.JSONObject): com.warfarellen.netops.arena.ui.coach.CourseStep {
        val course = courseFor(topicId)
        val raw = args.opt("step")?.toString().orEmpty()
        val step = if (raw.equals("final", ignoreCase = true)) course.steps.lastOrNull { it.isFinal }
        else raw.toIntOrNull()?.let { course.steps.getOrNull(it - 1) } ?: course.current
        return step ?: error(AppText.get(R.string.net_ops_view_model_shag_ne_nayden, raw))
    }

    /** Sends a message to the assistant; [openSheet] shows the chat over the current screen. */
    fun askAssistant(prompt: String, openSheet: Boolean = false) {
        val text = prompt.trim()
        if (text.isEmpty() || assistantFlow.value.isThinking) return
        val config = uiState.value.aiConfig.forActivity(AiActivity.ASSISTANT)
        assistantFlow.update {
            it.copy(messages = it.messages + com.warfarellen.netops.arena.ui.coach.ChatMessage(++chatIds, true, text), isThinking = config.isConfigured)
        }
        if (openSheet) assistantFlow.update { it.copy(sheetOpen = true) }
        if (!config.isConfigured) {
            assistantFlow.update {
                it.copy(
                    messages = it.messages + com.warfarellen.netops.arena.ui.coach.ChatMessage(
                        ++chatIds, false,
                        AppText.get(R.string.net_ops_view_model_chtoby_ya_mog_otvechat),
                        isError = true
                    )
                )
            }
            return
        }
        val history = assistantFlow.value.messages.filterNot { it.isError }.map {
            com.warfarellen.netops.arena.data.ai.SimTurnMessage(if (it.fromUser) "user" else "model", it.text)
        }
        val context = buildAssistantContext()
        val screen = screenForAssistant()
        launchAi(AiRequest.ASSISTANT) {
            val result = assistantAgent.reply(config, history, context, screen, assistantLookups())
            val replyId = ++chatIds
            if (result.isSuccess) repository.linkAiResult(AiRatings.chat(replyId))
            assistantFlow.update { st ->
                val msg = result.fold(
                    onSuccess = { com.warfarellen.netops.arena.ui.coach.ChatMessage(replyId, false, it.text.ifBlank { AppText.get(R.string.net_ops_view_model_gotovo) }, it.actions) },
                    onFailure = { com.warfarellen.netops.arena.ui.coach.ChatMessage(replyId, false, AppText.get(R.string.net_ops_view_model_oshibka_ii, AiErrorText.of(it)), isError = true) }
                )
                st.copy(messages = st.messages + msg, isThinking = false)
            }
        }
    }

    /** Read-only data the assistant may ask for in DEEP depth. The task statement is given without its answer key. */
    private fun assistantLookups() = com.warfarellen.netops.arena.data.ai.AssistantAgent.LookupProvider { tool, args ->
        val state = uiState.value
        when (tool) {
            "get_current_task" -> {
                val q = state.activeSession?.currentQuestion
                if (q == null) "no task is open" else buildString {
                    appendLine("type: ${q.challengeType.name}; title: ${q.title}")
                    appendLine("scenario: ${q.scenario}")
                    q.cliOutput?.takeIf { it.isNotBlank() }?.let { appendLine("output:\n$it") }
                    if (q.options.isNotEmpty() && q.challengeType != com.warfarellen.netops.arena.model.ChallengeType.ORDERED_SEQUENCE) appendLine("options: ${q.options.joinToString(" | ")}")
                    if (q.inputHint.isNotBlank()) appendLine("input hint: ${q.inputHint}")
                }
            }
            "get_topic_stats" -> {
                val id = args.optString("topic_id")
                val sk = coachState.value.skills[id]
                val health = state.topicMastery.firstOrNull { it.topic.id == id }?.health
                if (sk == null && health == null) "unknown topic" else "rating ${sk?.rating?.toInt()}, correct ${sk?.correct}/${sk?.answered}, health $health"
            }
            "list_recent_mistakes" -> {
                val active = state.activeSession?.currentQuestion?.id
                val byId = state.allEditableQuestions.associateBy { it.id }
                state.unresolvedMistakeIds.filter { it != active }.mapNotNull { byId[it] }.take(8)
                    .joinToString("\n") { "- ${it.title.take(80)} [${it.standardRef}]" }.ifBlank { "none" }
            }
            "get_lesson" -> {
                val id = args.optString("topic_id")
                val articles = state.manualArticles.filter { it.topicId == id }
                if (articles.isEmpty()) "no lesson for this topic" else articles.joinToString("\n\n") { a ->
                    "article ${a.id}: ${a.title}\n" + a.sections.joinToString("\n") { sec -> "## ${sec.title}: ${sec.body.take(350).replace('\n', ' ')}" }
                }.take(5000)
            }
            "search_reference" -> {
                val q = args.optString("query").trim().lowercase()
                state.manualArticles.filter { q.isNotEmpty() && (it.title.lowercase().contains(q) || it.summary.lowercase().contains(q) || it.keyPoints.any { k -> k.lowercase().contains(q) }) }
                    .take(8).joinToString("\n") { "- ${it.id}: ${it.title} - ${it.summary.take(100)}" }.ifBlank { "nothing found" }
            }
            "search_questions" -> {
                val q = args.optString("query").trim().lowercase()
                state.allEditableQuestions.filter { q.isNotEmpty() && (it.title.lowercase().contains(q) || it.scenario.lowercase().contains(q)) }
                    .take(8).joinToString("\n") { "- ${it.id}: ${it.title.take(90)} [topic ${it.topicId}, level ${it.difficulty}]" }.ifBlank { "nothing found" }
            }
            "cidr_calc" -> {
                val c = com.warfarellen.netops.arena.model.SubnetEngine.calculate(args.optString("ip"), args.optInt("prefix", 24))
                if (!c.isValid) "invalid address or prefix" else
                    "network ${c.networkAddress}/${c.prefix}, mask ${c.subnetMask}, wildcard ${c.wildcardMask}, broadcast ${c.broadcastAddress}, hosts ${c.firstHost}-${c.lastHost}, usable ${c.usableHosts}"
            }
            "get_studio_diagram" -> {
                val g = studioStateFlow.value.graph
                "nodes: " + g.nodes.joinToString("; ") { "${it.id}=${it.label} (${it.type.name})" } +
                    "\nlinks: " + g.links.joinToString("; ") { "${it.fromId}-${it.toId} ${it.label} ${it.status.name}" }
            }
            "get_live_incident" -> liveSimFlow.value?.let(::liveIncidentText) ?: "no live incident is open"
            "next_hint" -> {
                val q = state.activeSession?.currentQuestion
                val sim = liveSimFlow.value
                val key = when {
                    q != null && state.activeSession?.isRevealed != true -> q.id
                    sim != null -> "live:${sim.startedAtMillis}"
                    else -> null
                }
                if (key == null) "nothing to hint: no unsolved task or incident is open"
                else HintLadder.instruction(HintLadder.next(hintLadder, key))
            }
            "get_settings" -> AiSettingsReport.text(state.aiConfig, state.aiCachePrefs.cacheMode, ratingsForAssistant())
            else -> "unknown lookup"
        }
    }

    private suspend fun ratingsForAssistant(): List<String> {
        val calls = repository.aiCallsSince(com.warfarellen.netops.arena.ui.usage.AiUsagePeriod.MONTH.startMillis(System.currentTimeMillis())).first()
        val scores = repository.aiRatings.first().associate { it.runId to it.score }
        val quality = com.warfarellen.netops.arena.ui.usage.AiUsageReport.of(calls, com.warfarellen.netops.arena.data.ai.AiPriceEdits(), scores).quality
        return quality.byActivity.flatMap { (mode, stats) ->
            stats.map { "${mode.name}, ${it.model.model}: average ${"%.1f".format(java.util.Locale.ROOT, it.averageScore)} of 10 (${it.rated} ratings), usually ${it.typicalTokens} tokens" }
        }
    }

    fun clearAssistantChat() {
        cancelAi(AiRequest.ASSISTANT)
        assistantFlow.update { com.warfarellen.netops.arena.ui.coach.AssistantUiState(sheetOpen = it.sheetOpen) }
    }

    fun setAssistantSheet(open: Boolean) {
        assistantFlow.update { it.copy(sheetOpen = open) }
    }

    private fun levelArg(args: org.json.JSONObject): com.warfarellen.netops.arena.model.EngineerLevel? =
        runCatching { com.warfarellen.netops.arena.model.EngineerLevel.valueOf(args.optString("level").uppercase()) }.getOrNull()

    private fun levelToDifficulty(level: com.warfarellen.netops.arena.model.EngineerLevel?): QuizDifficulty = when (level) {
        null -> selectedDifficultyFlow.value
        com.warfarellen.netops.arena.model.EngineerLevel.JUNIOR -> QuizDifficulty.L1_NOC
        com.warfarellen.netops.arena.model.EngineerLevel.MIDDLE -> QuizDifficulty.L2_MIDDLE
        else -> QuizDifficulty.L3_SENIOR
    }

    private val assistantConfirmFlow = MutableStateFlow<com.warfarellen.netops.arena.ui.coach.AssistantConfirm?>(null)
    /** An action that destroys the player's data and waits for a yes. */
    val assistantConfirm: StateFlow<com.warfarellen.netops.arena.ui.coach.AssistantConfirm?> = assistantConfirmFlow

    fun answerAssistantConfirm(yes: Boolean) {
        val pending = assistantConfirmFlow.value ?: return
        assistantConfirmFlow.value = null
        if (yes) runAssistantAction(pending.messageId, pending.actionIndex, confirmed = true)
    }

    /**
     * What an action would delete or overwrite, in the app's own words: the label of the button is written by the
     * model and may say something else. Null when nothing is lost, or when the action would fail anyway.
     */
    private fun lossOf(action: com.warfarellen.netops.arena.data.ai.AssistantAction, state: NetOpsUiState): String? = when (action.tool) {
        "delete_question" -> state.allEditableQuestions.firstOrNull { it.id == action.args.optString("question_id") }?.let { q ->
            AppText.get(if (repository.isBuiltInQuestion(q.id)) R.string.assistant_confirm_hide_question else R.string.assistant_confirm_delete_question, q.title)
        }
        "edit_lesson_section" -> {
            val title = action.args.optString("section_title").trim()
            lessonForEdit(state, action.args.optString("topic_id"))
                ?.takeIf { lesson -> lesson.sections.any { it.title.equals(title, ignoreCase = true) } }
                ?.let { AppText.get(R.string.assistant_confirm_replace_section, title, it.title) }
        }
        // Nothing is lost here, but the button says too little about a change of several modes.
        "set_ai_settings" -> AiSettingsPlan.of(action.args, state.aiConfig).takeIf { it.changes.isNotEmpty() }?.let { AiSettingsText.of(it, state.aiConfig) }
        "set_about_me" -> if (aboutMe.value.isBlank()) null else AppText.get(R.string.assistant_confirm_about_me)
        else -> null
    }

    private fun lessonForEdit(state: NetOpsUiState, topicId: String) =
        state.manualArticles.filter { it.topicId == topicId }.maxByOrNull { it.sections.size }

    /** Executes one assistant tool call after the user tapped its button. */
    fun runAssistantAction(messageId: Long, actionIndex: Int) = runAssistantAction(messageId, actionIndex, confirmed = false)

    private fun runAssistantAction(messageId: Long, actionIndex: Int, confirmed: Boolean) {
        val msg = assistantFlow.value.messages.firstOrNull { it.id == messageId } ?: return
        val action = msg.actions.getOrNull(actionIndex) ?: return
        if (actionIndex in msg.appliedActions) return
        val args = action.args
        val state = uiState.value
        if (!confirmed) lossOf(action, state)?.let { text ->
            assistantConfirmFlow.value = com.warfarellen.netops.arena.ui.coach.AssistantConfirm(messageId, actionIndex, text)
            return
        }
        var undo: com.warfarellen.netops.arena.data.ai.AssistantAction? = null
        val outcome: String? = runCatching {
            when (action.tool) {
                "open_topic" -> {
                    val id = args.optString("topic_id")
                    if (state.topicMastery.none { it.topic.id == id }) error(AppText.get(R.string.net_ops_view_model_tema_ne_naydena, id))
                    openTopicPage(id); null
                }
                "start_practice" -> {
                    val mode = runCatching { GameMode.valueOf(args.optString("mode", "TRACK_DRILL")) }
                        .getOrDefault(GameMode.TRACK_DRILL)
                    val practiceTopic = args.optString("topic_id")
                    val practiceLevel = levelArg(args)
                    if (mode == GameMode.TRACK_DRILL && practiceLevel != null && state.topicMastery.any { it.topic.id == practiceTopic }) {
                        startTopicPractice(practiceTopic, practiceLevel); null
                    } else { startSession(
                        mode = mode,
                        focusTopicId = args.optString("topic_id").takeIf { it.isNotBlank() },
                        difficultyOverride = levelArg(args)?.let { levelToDifficulty(it) } ?: QuizDifficulty.ADAPTIVE
                    ); null }
                }
                "start_ai_quiz" -> {
                    startAiQuiz(
                        args.optString("focus", AppText.get(R.string.main_activity_adaptivno)),
                        levelToDifficulty(levelArg(args)),
                        topicId = args.optString("topic_id").takeIf { id -> id.isNotBlank() && state.topicMastery.any { it.topic.id == id } }
                    ); null
                }
                "start_live_incident" -> {
                    startLiveSimulation(levelToDifficulty(levelArg(args)), args.optString("focus", AppText.get(R.string.main_activity_adaptivno))); null
                }
                "start_topology_mission" -> {
                    startAiTopologyChallenge(
                        args.optString("requirements"),
                        levelToDifficulty(levelArg(args)),
                        args.optBoolean("from_scratch", true)
                    ); null
                }
                "start_level_exam" -> {
                    startLevelExam(levelArg(args) ?: coachState.value.examAvailable ?: error(AppText.get(R.string.net_ops_view_model_net_dostupnogo_ekzamena))); null
                }
                "open_lab" -> {
                    when (args.optString("lab").uppercase()) {
                        "STUDIO" -> openTopologyStudio()
                        "WIRE_LAB" -> openPacketLab()
                        "ANATOMY" -> openDeviceAnatomy()
                        "QUESTION_BANK" -> openQuizManager()
                        "HORIZON" -> openHorizon()
                        "CIDR" -> navigateInShell("lab/cidr")
                        "LIE" -> navigateInShell("lab/lie")
                        "EXPLAIN" -> navigateInShell("lab/explain")
                        "INTERVIEW" -> navigateInShell("lab/interview")
                        "CAREER" -> openCareer()
                        else -> navigateInShell("lab/live")
                    }; null
                }
                "create_lesson" -> {
                    createLessonFromAssistant(args)
                    if (autoTasksWithLessons.value) AppText.get(R.string.net_ops_view_model_urok_sohranen_zadachi_po) else AppText.get(R.string.net_ops_view_model_urok_sohranen_v_spravochnik)
                }
                "generate_topic_tasks" -> {
                    val id = args.optString("topic_id")
                    if (state.topicMastery.none { it.topic.id == id }) error(AppText.get(R.string.net_ops_view_model_tema_ne_naydena, id))
                    generateTopicTasks(id, args.optInt("count", 4).coerceIn(1, 8), levelArg(args), startAfter = args.optBoolean("start", false))
                    AppText.get(R.string.net_ops_view_model_generiruyu_zadachi_po_teme)
                }
                "set_specialization" -> {
                    val spec = com.warfarellen.netops.arena.model.Specialization.fromName(args.optString("specialization").uppercase())
                    setSpecialization(spec); AppText.get(R.string.net_ops_view_model_specializaciya, spec.titleRu)
                }
                "create_question" -> { createQuestionFromAssistant(args); AppText.get(R.string.net_ops_view_model_zadacha_dobavlena_v_bank_2) }
                "create_topic" -> {
                    saveTopic(
                        id = "",
                        categoryId = args.optString("category_id").ifBlank { state.categories.firstOrNull()?.id ?: "ROUTING_L3" },
                        tier = args.optInt("tier", 2),
                        titleRu = args.optString("title"),
                        shortLabel = args.optString("short_label"),
                        descriptionRu = args.optString("description")
                    ); AppText.get(R.string.net_ops_view_model_tema_dobavlena_v_uchebnyy)
                }
                "set_weekly_goal" -> {
                    val goal = args.optInt("tasks", 40)
                    setWeeklyGoal(goal); AppText.get(R.string.net_ops_view_model_nedelnaya_cel_zadach, goal)
                }
                "start_podcast" -> {
                    val id = args.optString("topic_id")
                    if (id.isBlank()) listenOnTheGo(args.optInt("minutes", 20).coerceIn(5, 90))
                    else {
                        if (state.topicMastery.none { it.topic.id == id }) error(AppText.get(R.string.podcast_empty))
                        listenToTopic(id)
                    }
                    null
                }
                "open_tab" -> {
                    val tab = when (args.optString("tab").uppercase()) {
                        "LEARN" -> "learn"; "LAB" -> "lab"; "ASSISTANT" -> "assistant"; else -> "today"
                    }
                    navigateInShell(tab); null
                }
                "open_profile" -> { openProfile(); null }
                "open_curriculum_manager" -> { openCurriculumManager(); null }
                "open_ai_settings" -> { openAiSettings(); null }
                "open_course_step", "start_course_check" -> {
                    val id = args.optString("topic_id")
                    if (state.topicMastery.none { it.topic.id == id }) error(AppText.get(R.string.net_ops_view_model_tema_ne_naydena, id))
                    val step = courseStepArg(id, args)
                    openTopicPage(id)
                    if (action.tool == "open_course_step") openCourseStep(id, step.key) else startCourseCheck(id, step)
                    null
                }
                "open_protocol_stepper" -> {
                    if (args.optString("trace_id").isBlank()) { navigateInShell("lab/stepper"); null } else openProtocolStepper(args)
                }
                "create_protocol_trace" -> {
                    navigateInShell("lab/stepper")
                    generateProtocolTrace(creationRequest(args, messageId), openAfter = true)
                    AppText.get(R.string.assistant_stepper_generating)
                }
                "open_article" -> {
                    val id = args.optString("article_id")
                    if (state.manualArticles.none { it.id == id }) error(AppText.get(R.string.assistant_article_unknown, id))
                    openArticle(id); null
                }
                "edit_lesson_section" -> {
                    val topic = args.optString("topic_id")
                    val title = args.optString("section_title").trim()
                    val body = args.optString("body").trim()
                    val lesson = lessonForEdit(state, topic)
                        ?: error(AppText.get(R.string.net_ops_view_model_tema_ne_naydena, topic))
                    if (title.isBlank() || body.isBlank()) error(AppText.get(R.string.assistant_section_empty))
                    val has = lesson.sections.any { it.title.equals(title, ignoreCase = true) }
                    val sections = if (has) lesson.sections.map { if (it.title.equals(title, ignoreCase = true)) it.copy(body = body) else it }
                    else lesson.sections + com.warfarellen.netops.arena.model.LessonSection(title, body)
                    saveManualArticle(lesson.copy(sections = sections))
                    AppText.get(R.string.assistant_section_saved, title)
                }
                "delete_question" -> {
                    val id = args.optString("question_id")
                    if (state.allEditableQuestions.none { it.id == id }) error(AppText.get(R.string.assistant_question_unknown, id))
                    deleteOrHideQuestion(id)
                    AppText.get(R.string.assistant_question_deleted)
                }
                "bookmark_question" -> {
                    val q = state.allEditableQuestions.firstOrNull { it.id == args.optString("question_id") }
                        ?: error(AppText.get(R.string.assistant_question_unknown, args.optString("question_id")))
                    toggleBookmark(q)
                    AppText.get(R.string.assistant_bookmark_toggled)
                }
                "set_ai_settings" -> {
                    val plan = AiSettingsPlan.of(args, state.aiConfig)
                    if (plan.changes.isEmpty()) error(AiSettingsText.nothing(plan))
                    undo = com.warfarellen.netops.arena.data.ai.AssistantAction(
                        "set_ai_settings", AppText.get(R.string.assistant_settings_undo), AiSettingsPlan.restoring(state.aiConfig, plan.changes.keys)
                    )
                    viewModelScope.launch { aiConfigStore.apply(plan) }
                    AppText.get(R.string.assistant_settings_done, AiSettingsText.of(plan, state.aiConfig))
                }
                // Buttons of older chats.
                "set_ai_depth" -> {
                    val activity = com.warfarellen.netops.arena.data.ai.AiActivity.modes.firstOrNull { it.name == args.optString("activity").uppercase() }
                        ?: error(args.optString("activity"))
                    val depth = com.warfarellen.netops.arena.data.ai.AiDepth.entries.firstOrNull { it.name == args.optString("depth").uppercase() }
                        ?: error(args.optString("depth"))
                    setAiDepth(activity, depth)
                    AppText.get(R.string.assistant_depth_set, activity.name, depth.name)
                }
                "set_cache_mode" -> {
                    val mode = com.warfarellen.netops.arena.data.ai.AiCacheMode.entries.firstOrNull { it.name == args.optString("mode").uppercase() }
                        ?: error(args.optString("mode"))
                    saveAiCachePrefs(state.aiCachePrefs.copy(cacheMode = mode))
                    AppText.get(R.string.assistant_cache_set, mode.titleRu)
                }
                "set_callsign" -> {
                    val name = args.optString("callsign").trim().take(24)
                    if (name.isBlank()) error(AppText.get(R.string.assistant_section_empty))
                    updateCallsign(name)
                    AppText.get(R.string.assistant_callsign_set, name)
                }
                "start_due_review" -> {
                    if (state.dueReviewCount == 0) AppText.get(R.string.assistant_no_due_review)
                    else { startSession(GameMode.DAILY_INCIDENT); null }
                }
                "open_packet_builder" -> { navigateInShell("lab/builder"); null }
                "create_packet_task" -> {
                    navigateInShell("lab/builder")
                    generatePacketScenario(creationRequest(args, messageId), openAfter = true)
                    AppText.get(R.string.assistant_packet_task_generating)
                }
                "open_packet_lab" -> {
                    val pid = args.optString("protocol_id")
                    openPacketLab(state.protocols.firstOrNull { it.id == pid }?.id ?: state.protocols.firstOrNull()?.id ?: "proto_ipv4"); null
                }
                "open_anatomy" -> {
                    val type = runCatching { DeviceArchitectureType.valueOf(args.optString("device").uppercase()) }
                        .getOrDefault(DeviceArchitectureType.SWITCH_L2)
                    openDeviceAnatomy(type); null
                }
                "review_design" -> {
                    openTopologyStudio(); reviewStudioTopology(args.optString("requirements")); null
                }
                "generate_studio_topology" -> {
                    openTopologyStudio(); generateStudioTopologyWithAi(args.optString("prompt")); null
                }
                "set_difficulty" -> {
                    val d = runCatching { QuizDifficulty.valueOf(args.optString("difficulty").uppercase()) }.getOrDefault(QuizDifficulty.ADAPTIVE)
                    setDifficulty(d); AppText.get(R.string.net_ops_view_model_slozhnost, d.titleRu)
                }
                "deepen_lesson" -> {
                    val id = args.optString("topic_id")
                    val lesson = state.manualArticles.filter { it.topicId == id }
                        .sortedByDescending { it.sections.size }.firstOrNull()
                        ?: error(AppText.get(R.string.net_ops_view_model_tema_ne_naydena, id))
                    openTopicPage(id)
                    deepenLesson(lesson, args.optString("focus")); null
                }
                "generate_curriculum" -> {
                    val catId = args.optString("category_id").takeIf { c -> state.categories.any { it.id == c } }
                        ?: state.categories.firstOrNull()?.id ?: "ROUTING_L3"
                    generateCurriculumWithAi(
                        topicPrompt = args.optString("topic"),
                        categoryId = catId,
                        categoryTitle = state.categories.firstOrNull { it.id == catId }?.titleRu ?: catId,
                        createNewCategory = false,
                        tier = args.optInt("tier", 2).coerceIn(1, 3)
                    ); null
                }
                "set_track_category" -> {
                    val catId = args.optString("category_id")
                    if (state.categories.none { it.id == catId }) error(catId)
                    setCategoryInTrack(catId, args.optBoolean("in_track", true))
                    AppText.get(R.string.net_ops_view_model_trek_obnovlen)
                }
                "set_auto_specialization" -> {
                    val on = args.optBoolean("enabled", true)
                    setAutoSpecialization(on)
                    AppText.get(R.string.net_ops_view_model_avto_specializaciya, if (on) "on" else "off")
                }
                "set_about_me" -> { setAboutMe(args.optString("text")); AppText.get(R.string.net_ops_view_model_o_sebe_sohraneno) }
                "set_auto_tasks_with_lessons" -> { setAutoTasksWithLessons(args.optBoolean("enabled", true)); null }
                "set_theme" -> {
                    if (args.optBoolean("dark", true) != uiState.value.isDarkTheme) toggleTheme()
                    AppText.get(R.string.net_ops_view_model_tema_oformleniya)
                }
                else -> error(AppText.get(R.string.net_ops_view_model_neizvestnyy_instrument, action.tool))
            }
        }.fold(onSuccess = { it }, onFailure = { AppText.get(R.string.net_ops_view_model_ne_udalos_vypolnit, it.message) })

        // These two create content on their own screen: its progress, result and errors must not stay behind the sheet.
        val navigates = !action.changesContent || action.tool == "create_packet_task" || action.tool == "create_protocol_trace"
        assistantFlow.update { st ->
            st.copy(
                sheetOpen = st.sheetOpen && !navigates,
                messages = st.messages.map {
                    if (it.id == messageId) it.copy(appliedActions = it.appliedActions + actionIndex) else it
                } + listOfNotNull(outcome?.let { com.warfarellen.netops.arena.ui.coach.ChatMessage(++chatIds, false, "✓ $it", listOfNotNull(undo)) })
            )
        }
    }

    private fun jsonStrings(arr: org.json.JSONArray?): List<String> =
        if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }

    private fun createLessonFromAssistant(args: org.json.JSONObject) {
        val topic = uiState.value.topicMastery.firstOrNull { it.topic.id == args.optString("topic_id") }?.topic
            ?: error(AppText.get(R.string.net_ops_view_model_tema_ne_naydena_2))
        val title = args.optString("title").ifBlank { error(AppText.get(R.string.net_ops_view_model_pustoy_zagolovok)) }
        saveManualArticle(
            ManualArticle(
                id = "art_ai_${java.util.UUID.randomUUID().toString().take(8)}",
                domain = topic.domain,
                categoryId = topic.categoryId,
                topicId = topic.id,
                section = ManualSection.THEORY_NETWORK,
                title = title,
                summary = args.optString("summary"),
                cliSnippet = args.optString("cli"),
                keyPoints = jsonStrings(args.optJSONArray("key_points")),
                sources = jsonStrings(args.optJSONArray("sources")),
                isCustom = true,
                sourceLabel = AppText.get(R.string.net_ops_view_model_ai_assistent),
                sections = args.optJSONArray("sections")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        arr.optJSONObject(i)?.let { o ->
                            com.warfarellen.netops.arena.model.LessonSection(o.optString("title"), o.optString("body"))
                        }
                    }.filter { it.body.isNotBlank() }
                }.orEmpty()
            )
        )
    }

    private fun createQuestionFromAssistant(args: org.json.JSONObject) {
        val topic = uiState.value.topicMastery.firstOrNull { it.topic.id == args.optString("topic_id") }?.topic
            ?: error(AppText.get(R.string.net_ops_view_model_tema_ne_naydena_2))
        val type = runCatching { ChallengeType.valueOf(args.optString("type")) }.getOrDefault(ChallengeType.EXACT_INPUT)
        val id = "q_ai_${java.util.UUID.randomUUID().toString().take(8)}"
        var options = emptyList<String>()
        var order = emptyList<Int>()
        var pairs = emptyList<Pair<String, String>>()
        when (type) {
            ChallengeType.ORDERED_SEQUENCE -> {
                val correct = jsonStrings(args.optJSONArray("options"))
                if (correct.size < 3) error(AppText.get(R.string.net_ops_view_model_nuzhno_minimum_3_shaga))
                val shuffled = correct.indices.shuffled()
                options = shuffled.map { correct[it] }
                order = correct.indices.map { shuffled.indexOf(it) }
            }
            ChallengeType.MATCH_PAIRS -> {
                val arr = args.optJSONArray("pairs") ?: error(AppText.get(R.string.net_ops_view_model_net_par))
                pairs = (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONArray(i)?.let { p -> p.optString(0) to p.optString(1) }
                }.filter { it.first.isNotBlank() && it.second.isNotBlank() }
                if (pairs.size < 2) error(AppText.get(R.string.net_ops_view_model_nuzhno_minimum_2_pary))
            }
            else -> if (jsonStrings(args.optJSONArray("expected_answers")).isEmpty()) error(AppText.get(R.string.net_ops_view_model_net_etalonnogo_otveta))
        }
        saveEditedQuestion(
            ChallengeQuestion(
                id = id,
                domain = topic.domain,
                categoryId = topic.categoryId,
                topicId = topic.id,
                modeTag = GameMode.TRACK_DRILL,
                difficulty = args.optInt("difficulty", 2).coerceIn(1, 3),
                challengeType = type,
                title = args.optString("title").ifBlank { error(AppText.get(R.string.net_ops_view_model_pustoy_zagolovok)) },
                scenario = args.optString("scenario"),
                cliOutput = args.optString("cli_output").takeIf { it.isNotBlank() },
                options = options,
                expectedAnswers = jsonStrings(args.optJSONArray("expected_answers")),
                inputHint = args.optString("input_hint"),
                correctOrderIndices = order,
                matchPairs = pairs,
                postMortem = args.optString("post_mortem").ifBlank { AppText.get(R.string.net_ops_view_model_razbor_ne_ukazan) },
                standardRef = args.optString("standard_ref").ifBlank { "AI" },
                isCustom = true,
                sourceLabel = AppText.get(R.string.net_ops_view_model_ai_assistent)
            )
        )
    }

    // ---------------- AI for Wire Lab protocols and anatomy scenarios ----------------

    fun generateProtocolWithAi(instruction: String, existing: ProtocolBlueprint?) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.LESSON)
        if (!config.isConfigured) {
            labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(message = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya), isError = true)
            return
        }
        val template = existing ?: uiState.value.protocols.firstOrNull() ?: return
        if (labAiFlow.value.isRunning) return
        labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(isRunning = true)
        val here = stillHere()
        background.work.start(
            AiTask.PROTOCOL, AppText.get(R.string.work_protocol), AppText.get(R.string.work_generating),
            onStopped = { clearLabAiStatus() }
        ) {
            val parsed = engines.ai.llm.transformContentJson(
                config = config,
                kind = AiPrompt.LAB_KIND_PROTOCOL.text(),
                templateJson = com.warfarellen.netops.arena.engine.anatomy.ProtocolLabCodec.toJson(template),
                instruction = instruction,
                editExisting = existing != null
            ) { json ->
                com.warfarellen.netops.arena.engine.anatomy.ProtocolLabCodec.parseJson(
                    json,
                    fallbackDomain = template.domain,
                    fallbackId = existing?.id,
                    sourceLabel = "AI"
                )
            }
            parsed.onSuccess { draft ->
                // The model tends to copy the id of the template, and a new protocol must not replace the one it came from.
                val taken = uiState.value.protocols.mapTo(HashSet()) { it.id } + repository.builtInProtocolIds
                val proto = when {
                    existing != null -> draft.copy(id = existing.id)
                    draft.id in taken -> draft.copy(id = "proto_ai_${java.util.UUID.randomUUID().toString().take(8)}")
                    else -> draft
                }
                repository.saveProtocolBlueprint(proto)
                labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(message = AppText.get(R.string.net_ops_view_model_protokol_sohranen, proto.name))
                if (here(this)) {
                    labRoundStartedAt = System.currentTimeMillis()
                    packetLabFlow.value = proto.id
                } else ready(AppText.get(R.string.net_ops_view_model_protokol_sohranen, proto.name), proto.id)
            }.onFailure {
                labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(message = AppText.get(R.string.net_ops_view_model_oshibka_ii, AiErrorText.of(it)), isError = true)
                failed(AiErrorText.of(it))
            }
        }.orRetry { generateProtocolWithAi(instruction, existing) }
    }

    fun generateAnatomyScenarioWithAi(
        archType: DeviceArchitectureType,
        instruction: String,
        existing: PacketTraversalScenario?
    ) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.LESSON)
        if (!config.isConfigured) {
            labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(message = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya), isError = true)
            return
        }
        val arch = uiState.value.anatomyArchitectures.firstOrNull { it.type == archType } ?: return
        val template = existing ?: arch.scenarios.firstOrNull() ?: return
        if (labAiFlow.value.isRunning) return
        labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(isRunning = true)
        val here = stillHere()
        background.work.start(
            AiTask.ANATOMY, AppText.get(R.string.work_anatomy), AppText.get(R.string.work_generating),
            onStopped = { clearLabAiStatus() }
        ) {
            val parsed = engines.ai.llm.transformContentJson(
                config = config,
                kind = AiPrompt.LAB_KIND_SCENARIO.text(
                    "device" to archType.name,
                    "blocks" to com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec.buildPromptComponentCatalog(engines.anatomy)
                ),
                templateJson = com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec.scenarioToJson(archType, template),
                instruction = instruction,
                editExisting = existing != null
            ) { json ->
                com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec.parseScenarioJson(
                    json, fallbackType = archType, engine = engines.anatomy, sourceLabel = "AI"
                )
            }
            parsed.onSuccess { (type, scenario) ->
                val finalScenario = if (existing == null) scenario.copy(
                    id = scenario.id.takeIf { id ->
                        id.isNotBlank() && uiState.value.anatomyArchitectures.none { a -> a.scenarios.any { it.id == id } }
                    }
                        ?: "sc_ai_${java.util.UUID.randomUUID().toString().take(8)}"
                ) else scenario.copy(id = existing.id)
                repository.saveAnatomyScenario(type, finalScenario)
                labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(message = AppText.get(R.string.net_ops_view_model_scenariy_sohranen, finalScenario.titleRu))
                readyUnless(here(this), AppText.get(R.string.net_ops_view_model_scenariy_sohranen, finalScenario.titleRu), type.name)
            }.onFailure {
                labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState(message = AppText.get(R.string.net_ops_view_model_oshibka_ii, AiErrorText.of(it)), isError = true)
                failed(AiErrorText.of(it))
            }
        }.orRetry { generateAnatomyScenarioWithAi(archType, instruction, existing) }
    }

    fun clearLabAiStatus() { labAiFlow.value = com.warfarellen.netops.arena.ui.coach.LabAiUiState() }

    /** Failed checks are technical English text for the model's retry; the player gets a plain explanation. */
    private fun generationError(e: Throwable): String =
        if (e is com.warfarellen.netops.arena.data.ai.InvalidGeneratedContentException) AppText.get(R.string.ai_generated_content_invalid)
        else AppText.get(R.string.net_ops_view_model_oshibka_ii, AiErrorText.of(e))

    /** The model sometimes leaves "request" empty: then the player's own last message says what to create. */
    private fun creationRequest(args: org.json.JSONObject, messageId: Long): String =
        args.optString("request").trim().ifBlank {
            assistantFlow.value.messages.lastOrNull { it.fromUser && it.id < messageId }?.text.orEmpty()
        }

    // ---------------- Packet builder + AI ----------------

    /** The company of the career game, when there is one. Set by the activity: tests of the view model have no game. */
    var gainInCareer: suspend (com.warfarellen.netops.arena.model.Evidence) -> com.warfarellen.netops.arena.engine.career.LogEntry? = { null }


    val lie = com.warfarellen.netops.arena.ui.duel.LieController(
        scope = viewModelScope, state = background.lie, work = background.work, store = aiConfigStore, onWritten = repository::linkAiResult,
        ai = com.warfarellen.netops.arena.data.ai.LieAi(engines.ai.llm), config = { uiState.value.aiConfig },
        stillHere = ::stillHere, onStarted = { id, retry -> id.orRetry(retry) },
        award = { task, proof, won, seconds ->
            proof?.let { repository.prove(it) }
            // The attempt goes to the history and keeps the streak; these modes prove skills instead of giving XP.
            repository.awardLabXp(
                modeTitle = AppText.get(R.string.lie_title), topicLabel = task.title, xpEarned = 0,
                correctCount = if (won) 1 else 0, totalCount = 1, durationSec = seconds
            )
            proof?.let { gainInCareer(it) }
        }
    )

    val support = dialogMode(background.support, R.string.explain_title)
    val interview = dialogMode(background.interview, R.string.interview_title)

    /** The technical support and the interview are modes of their own on one engine. */
    private fun dialogMode(state: MutableStateFlow<com.warfarellen.netops.arena.ui.duel.DialogUiState>, title: Int) = com.warfarellen.netops.arena.ui.duel.DialogController(
        scope = viewModelScope, state = state, work = background.work, store = aiConfigStore, archive = repository.aiArchive,
        ai = com.warfarellen.netops.arena.data.ai.DialogAi(engines.ai.llm), config = { uiState.value.aiConfig },
        stillHere = ::stillHere, onStarted = { id, retry -> id.orRetry(retry) },
        award = { plan, proof, passed, total, seconds ->
            proof?.let { repository.prove(it) }
            // The attempt goes to the history and keeps the streak; these modes prove skills instead of giving XP.
            repository.awardLabXp(
                modeTitle = AppText.get(title), topicLabel = plan.title, xpEarned = 0,
                correctCount = passed, totalCount = total, durationSec = seconds
            )
            proof?.let { gainInCareer(it) }
        }
    )

    /** Talks with the people of the career game. The game itself takes the result, so there is nothing to award here. */
    val careerTalk = com.warfarellen.netops.arena.ui.duel.DialogController(
        scope = viewModelScope, state = background.career, work = background.work, store = aiConfigStore,
        ai = com.warfarellen.netops.arena.data.ai.DialogAi(engines.ai.llm), config = { uiState.value.aiConfig },
        stillHere = ::stillHere, onStarted = { id, retry -> id.orRetry(retry) }, award = { _, _, _, _, _ -> null }
    )

    /** Writes the incident the career game waits for right here while the game is open, without waiting for the background service. */
    fun writeCareerIncident(game: com.warfarellen.netops.arena.career.CareerGame) {
        viewModelScope.launch {
            com.warfarellen.netops.arena.career.CareerWriter(game, com.warfarellen.netops.arena.data.ai.CareerAi(engines.ai.llm), { uiState.value.aiConfig.forActivity(AiActivity.CAREER) }).write()
        }
    }

    private val packetAiFlow = background.packetAi
    val packetAi: StateFlow<com.warfarellen.netops.arena.ui.coach.PacketAiUiState> = packetAiFlow
    private val packetBuilderAi by lazy { com.warfarellen.netops.arena.data.ai.PacketBuilderAi(engines.ai.llm) }
    private var packetScenariosLoaded = false

    /** Loads the custom packet tasks once (they live in the small AI cache, not in the database). */
    fun loadPacketScenarios() {
        if (packetScenariosLoaded) return
        packetScenariosLoaded = true
        viewModelScope.launch {
            val saved = withContext(Dispatchers.Default) { com.warfarellen.netops.arena.model.PacketScenarioCodec.decodeAll(aiConfigStore.readCache(PACKET_SCENARIOS_CACHE)) }
            packetAiFlow.value = packetAiFlow.value.copy(custom = (saved + packetAiFlow.value.custom).distinctBy { it.id })
        }
    }

    fun generatePacketScenario(request: String, openAfter: Boolean = false) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.QUIZ)
        if (!config.isConfigured) {
            packetAiFlow.value = packetAiFlow.value.copy(error = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya))
            return
        }
        loadPacketScenarios()
        if (packetAiFlow.value.isGenerating) return
        packetAiFlow.update { it.copy(isGenerating = true, error = null) }
        val here = stillHere()
        background.work.start(
            AiTask.PACKET, AppText.get(R.string.work_packet), AppText.get(R.string.work_generating),
            onStopped = { packetAiFlow.update { it.copy(isGenerating = false) } }
        ) {
            packetBuilderAi.generateScenario(config, request, labLevel())
                .onSuccess { s ->
                    repository.linkAiResult(s.id)
                    val list = (listOf(s) + packetAiFlow.value.custom).take(MAX_CUSTOM_PACKET_TASKS)
                    aiConfigStore.writeCache(PACKET_SCENARIOS_CACHE, withContext(Dispatchers.Default) { com.warfarellen.netops.arena.model.PacketScenarioCodec.encodeAll(list) })
                    packetAiFlow.value = packetAiFlow.value.copy(
                        custom = list, isGenerating = false,
                        openScenarioId = if (openAfter) s.id else packetAiFlow.value.openScenarioId
                    )
                    readyUnless(here(this), s.titleRu, s.id)
                }.onFailure {
                    packetAiFlow.value = packetAiFlow.value.copy(isGenerating = false, error = generationError(it))
                    failed(generationError(it))
                }
        }.orRetry { generatePacketScenario(request, openAfter) }
    }

    /**
     * The saved explanation of exactly the same [subject], or a new one from [ask]. [isRepeated]: the player already
     * sees the saved one and asks again, so they want another.
     */
    private suspend fun explained(kind: String, subject: String, title: String, isRepeated: Boolean, ask: suspend () -> Result<String>): Result<String> {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(subject.toByteArray())
        val key = "$kind:" + digest.take(16).joinToString("") { "%02x".format(it) }
        if (!isRepeated) repository.aiArchive.read(ArchiveKind.EXPLANATION, key)?.let { return Result.success(it) }
        return ask().onSuccess { repository.aiArchive.save(ArchiveKind.EXPLANATION, key, title, it) }
    }

    /** The next press gives the next hint, so that one hard place does not hide the others. */
    private var packetHintsGiven = 0

    /** [hint] true: a nudge without the answer, made by the app; false: an explanation of the model with the reference solution. */
    fun coachPacket(scenario: com.warfarellen.netops.arena.model.PacketScenario, progress: com.warfarellen.netops.arena.data.ai.PacketBuilderProgress, hint: Boolean) {
        if (hint) {
            val hints = com.warfarellen.netops.arena.model.PacketHint.all(scenario, progress.chosenLayerIds, progress.orderLocked, progress.answers)
            packetAiFlow.update { it.copy(coachText = PacketHintText.of(hints[packetHintsGiven++ % hints.size]), error = null) }
            return
        }
        val config = uiState.value.aiConfig.forActivity(AiActivity.ASSISTANT)
        if (!config.isConfigured) {
            packetAiFlow.value = packetAiFlow.value.copy(error = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya))
            return
        }
        val isRepeated = packetAiFlow.value.coachText != null
        packetAiFlow.value = packetAiFlow.value.copy(isCoaching = true, error = null, coachText = null)
        launchAi(AiRequest.PACKET_COACH) {
            explained("packet", "$scenario|$progress", scenario.titleRu, isRepeated) { packetBuilderAi.coach(config, scenario, progress) }
                .onSuccess { packetAiFlow.value = packetAiFlow.value.copy(isCoaching = false, coachText = it) }
                .onFailure {
                    packetAiFlow.value = packetAiFlow.value.copy(isCoaching = false, error = AppText.get(R.string.net_ops_view_model_oshibka_ii, AiErrorText.of(it)))
                }
        }
    }

    fun clearPacketCoach() {
        packetHintsGiven = 0
        packetAiFlow.value = packetAiFlow.value.copy(coachText = null, error = null)
    }

    fun consumeOpenPacketScenario() {
        packetAiFlow.value = packetAiFlow.value.copy(openScenarioId = null)
    }

    fun deletePacketScenario(id: String) {
        val list = packetAiFlow.value.custom.filterNot { it.id == id }
        packetAiFlow.value = packetAiFlow.value.copy(custom = list)
        viewModelScope.launch { aiConfigStore.writeCache(PACKET_SCENARIOS_CACHE, withContext(Dispatchers.Default) { com.warfarellen.netops.arena.model.PacketScenarioCodec.encodeAll(list) }) }
    }

    // ---------------- Orders of the game "Own provider" ----------------

    val providerAi: StateFlow<com.warfarellen.netops.arena.ui.provider.ProviderAiState> = background.providerAi

    /** Has a model write a job of a client for the network of [game]. It goes on while the player builds. */
    fun writeProviderOrder(game: com.warfarellen.netops.arena.provider.ProviderGame, request: String) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.PROVIDER)
        val world = game.live.value?.world
        if (!config.isConfigured || world == null || background.providerAi.value.isWriting) return
        background.providerAi.value = com.warfarellen.netops.arena.ui.provider.ProviderAiState(isWriting = true)
        val here = stillHere()
        background.work.start(
            AiTask.PROVIDER, AppText.get(R.string.provider_title), AppText.get(R.string.provider_order_writing),
            onStopped = { background.providerAi.update { it.copy(isWriting = false) } }
        ) {
            com.warfarellen.netops.arena.data.ai.ProviderAi(engines.ai.llm).order(config, world, request, labLevel())
                .onSuccess { order ->
                    game.offer(order)
                    background.providerAi.value = com.warfarellen.netops.arena.ui.provider.ProviderAiState()
                    readyUnless(here(this), order.title, "")
                }.onFailure {
                    background.providerAi.value = com.warfarellen.netops.arena.ui.provider.ProviderAiState(error = generationError(it))
                    failed(generationError(it))
                }
        }.orRetry { writeProviderOrder(game, request) }
    }

    // ---------------- Protocol debugger + AI ----------------

    private val stepperAiFlow = background.stepperAi
    val stepperAi: StateFlow<com.warfarellen.netops.arena.ui.coach.StepperAiUiState> = stepperAiFlow
    private val protocolTraceAi by lazy { com.warfarellen.netops.arena.data.ai.ProtocolTraceAi(engines.ai.llm) }
    private var stepperTracesLoaded = false

    fun loadStepperTraces() {
        if (stepperTracesLoaded) return
        stepperTracesLoaded = true
        viewModelScope.launch {
            val saved = withContext(Dispatchers.Default) { com.warfarellen.netops.arena.model.ProtocolTraceCodec.decodeAll(aiConfigStore.readCache(PROTOCOL_TRACES_CACHE)) }
            stepperAiFlow.value = stepperAiFlow.value.copy(custom = (saved + stepperAiFlow.value.custom).distinctBy { it.id })
        }
    }

    fun generateProtocolTrace(request: String, openAfter: Boolean = false) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.LESSON)
        if (!config.isConfigured) {
            stepperAiFlow.value = stepperAiFlow.value.copy(error = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya))
            return
        }
        loadStepperTraces()
        if (stepperAiFlow.value.isGenerating) return
        stepperAiFlow.update { it.copy(isGenerating = true, error = null) }
        val here = stillHere()
        background.work.start(
            AiTask.PROTOCOL_TRACE, AppText.get(R.string.work_trace), AppText.get(R.string.work_generating),
            onStopped = { stepperAiFlow.update { it.copy(isGenerating = false) } }
        ) {
            protocolTraceAi.generateTrace(config, request, labLevel())
                .onSuccess { t ->
                    repository.linkAiResult(t.id)
                    val list = (listOf(t) + stepperAiFlow.value.custom).take(MAX_CUSTOM_TRACES)
                    aiConfigStore.writeCache(PROTOCOL_TRACES_CACHE, withContext(Dispatchers.Default) { com.warfarellen.netops.arena.model.ProtocolTraceCodec.encodeAll(list) })
                    stepperAiFlow.value = stepperAiFlow.value.copy(
                        custom = list, isGenerating = false,
                        openTraceId = if (openAfter) t.id else stepperAiFlow.value.openTraceId
                    )
                    readyUnless(here(this), t.titleRu, t.id)
                }.onFailure {
                    stepperAiFlow.value = stepperAiFlow.value.copy(isGenerating = false, error = generationError(it))
                    failed(generationError(it))
                }
        }.orRetry { generateProtocolTrace(request, openAfter) }
    }

    fun coachProtocol(trace: com.warfarellen.netops.arena.model.ProtocolTrace, progress: com.warfarellen.netops.arena.data.ai.StepperProgress, question: String) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.ASSISTANT)
        if (!config.isConfigured) {
            stepperAiFlow.value = stepperAiFlow.value.copy(error = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya))
            return
        }
        val isRepeated = stepperAiFlow.value.coachText != null
        stepperAiFlow.value = stepperAiFlow.value.copy(isCoaching = true, error = null, coachText = null)
        launchAi(AiRequest.STEPPER_COACH) {
            explained("protocol", "$trace|$progress|${question.trim()}", trace.titleRu, isRepeated) { protocolTraceAi.explain(config, trace, progress, question) }
                .onSuccess { stepperAiFlow.value = stepperAiFlow.value.copy(isCoaching = false, coachText = it) }
                .onFailure {
                    stepperAiFlow.value = stepperAiFlow.value.copy(isCoaching = false, error = AppText.get(R.string.net_ops_view_model_oshibka_ii, AiErrorText.of(it)))
                }
        }
    }

    /** Writes the states and timers for an AI trace that has none (made before they existed, or the request failed). */
    fun writeProtocolGuide(trace: com.warfarellen.netops.arena.model.ProtocolTrace) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.LESSON)
        if (!config.isConfigured) {
            stepperAiFlow.value = stepperAiFlow.value.copy(error = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya))
            return
        }
        if (stepperAiFlow.value.isWritingGuide) return
        stepperAiFlow.update { it.copy(isWritingGuide = true, error = null) }
        val here = stillHere()
        background.work.start(
            AiTask.PROTOCOL_TRACE, AppText.get(R.string.work_trace), AppText.get(R.string.work_generating),
            onStopped = { stepperAiFlow.update { it.copy(isWritingGuide = false) } }
        ) {
            protocolTraceAi.writeGuide(config, trace)
                .onSuccess { guide ->
                    val list = stepperAiFlow.value.custom.map { if (it.id == trace.id) it.copy(guide = guide) else it }
                    aiConfigStore.writeCache(PROTOCOL_TRACES_CACHE, withContext(Dispatchers.Default) { com.warfarellen.netops.arena.model.ProtocolTraceCodec.encodeAll(list) })
                    stepperAiFlow.value = stepperAiFlow.value.copy(custom = list, isWritingGuide = false)
                    readyUnless(here(this), trace.titleRu, trace.id)
                }.onFailure {
                    stepperAiFlow.value = stepperAiFlow.value.copy(isWritingGuide = false, error = generationError(it))
                    failed(generationError(it))
                }
        }.orRetry { writeProtocolGuide(trace) }
    }

    /** The reader moved to another step: an answer about the previous one must not appear there. */
    fun clearStepperCoach() {
        cancelAi(AiRequest.STEPPER_COACH)
        stepperAiFlow.value = stepperAiFlow.value.copy(isCoaching = false, coachText = null, error = null)
    }

    fun consumeOpenStepperTrace() {
        stepperAiFlow.value = stepperAiFlow.value.copy(openTraceId = null, openRun = -1)
    }

    fun deleteProtocolTrace(id: String) {
        val list = stepperAiFlow.value.custom.filterNot { it.id == id }
        stepperAiFlow.value = stepperAiFlow.value.copy(custom = list)
        viewModelScope.launch { aiConfigStore.writeCache(PROTOCOL_TRACES_CACHE, withContext(Dispatchers.Default) { com.warfarellen.netops.arena.model.ProtocolTraceCodec.encodeAll(list) }) }
    }

    /** Opens a trace in the debugger (built-in or the player's own); run: "normal" or a fault id / 1-based number. */
    private fun openProtocolStepper(args: org.json.JSONObject): String? {
        val all = com.warfarellen.netops.arena.data.content.ProtocolTraceBank.traces + stepperAiFlow.value.custom
        val id = args.optString("trace_id")
        val trace = all.firstOrNull { it.id == id } ?: error(AppText.get(R.string.assistant_stepper_unknown, id))
        val run = args.opt("run")?.toString().orEmpty()
        val faultIdx = trace.faults.indexOfFirst { it.id == run }.takeIf { it >= 0 }
            ?: run.toIntOrNull()?.minus(1)?.takeIf { it in trace.faults.indices } ?: -1
        stepperAiFlow.value = stepperAiFlow.value.copy(openTraceId = trace.id, openRun = faultIdx)
        navigateInShell("lab/stepper")
        return null
    }

    // ---------------- Architecture review ----------------

    fun reviewStudioTopology(requirements: String) {
        val config = uiState.value.aiConfig.forActivity(AiActivity.DESIGN_REVIEW)
        if (!config.isConfigured) {
            designReviewFlow.value = com.warfarellen.netops.arena.ui.coach.DesignReviewUiState(error = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya))
            return
        }
        val graph = uiState.value.studioTopology
        designReviewFlow.value = com.warfarellen.netops.arena.ui.coach.DesignReviewUiState(isRunning = true)
        launchAi(AiRequest.DESIGN_REVIEW) {
            val graphJson = engines.topology.exportJson(graph)
            val level = coachState.value.skillLevel.titleRu
            // The same scheme with the same requirements gets the cached verdict instead of a new paid call.
            val key = com.warfarellen.netops.arena.ui.coach.AiResultCodec.reviewKey(engines.topology.exportJson(graph.withoutLayout()), requirements, level)
            val store = aiConfigStore.readCache(com.warfarellen.netops.arena.ui.coach.AiResultCodec.REVIEWS)
            com.warfarellen.netops.arena.ui.coach.AiResultCodec.findReview(store, key)?.let { cached ->
                designReviewFlow.value = com.warfarellen.netops.arena.ui.coach.DesignReviewUiState(review = cached, resultId = AiRatings.review(key))
                return@launchAi
            }
            engines.ai.llm.reviewTopologyDesign(
                config,
                graphJson,
                requirements,
                level
            ).onSuccess {
                aiConfigStore.writeCache(
                    com.warfarellen.netops.arena.ui.coach.AiResultCodec.REVIEWS,
                    com.warfarellen.netops.arena.ui.coach.AiResultCodec.putReview(aiConfigStore.readCache(com.warfarellen.netops.arena.ui.coach.AiResultCodec.REVIEWS), key, it)
                )
                repository.linkAiResult(AiRatings.review(key))
                designReviewFlow.value = com.warfarellen.netops.arena.ui.coach.DesignReviewUiState(review = it, resultId = AiRatings.review(key))
            }.onFailure {
                designReviewFlow.value = com.warfarellen.netops.arena.ui.coach.DesignReviewUiState(error = AppText.get(R.string.net_ops_view_model_oshibka_ii, AiErrorText.of(it)))
            }
        }
    }

    fun clearDesignReview() {
        cancelAi(AiRequest.DESIGN_REVIEW)
        designReviewFlow.value = com.warfarellen.netops.arena.ui.coach.DesignReviewUiState()
    }

    // ---------------- Content history ----------------

    fun openRevisions(kind: com.warfarellen.netops.arena.data.local.ContentKind, itemId: String, title: String) {
        viewModelScope.launch {
            val list = repository.getRevisions(kind, itemId).map {
                com.warfarellen.netops.arena.ui.coach.RevisionUi(it.id, it.title, it.origin, it.createdAtMillis, it.snapshotJson.isBlank())
            }
            revisionsFlow.value = title to list
        }
    }

    fun restoreRevision(revisionId: Long) {
        viewModelScope.launch {
            repository.restoreRevision(revisionId)
            revisionsFlow.value = null
        }
    }

    fun closeRevisions() { revisionsFlow.value = null }

    // ---------------- Specialization & curriculum management ----------------

    fun setSpecialization(spec: com.warfarellen.netops.arena.model.Specialization) {
        viewModelScope.launch { repository.setSpecialization(spec) }
    }

    /** Puts a category (built-in, custom or AI-generated) into / out of the current specialization's track. */
    fun setCategoryInTrack(categoryId: String, inTrack: Boolean) {
        val spec = coachState.value.specialization
        viewModelScope.launch { repository.setCategoryInTrack(categoryId, spec, inTrack) }
    }

    fun openCurriculumManager() { curriculumManagerFlow.value = true }
    fun closeCurriculumManager() { curriculumManagerFlow.value = false }

    fun setAutoTasksWithLessons(enabled: Boolean) {
        viewModelScope.launch { aiConfigStore.setAutoTasksWithLessons(enabled) }
    }

    // ---------------- Topic-bound task generation ----------------

    /**
     * Generates practice tasks bound to one topic (optionally based on a lesson, optionally with a new lesson),
     * stores them permanently in the bank and can start the topic session right away.
     */
    fun generateTopicTasks(
        topicId: String,
        count: Int = 4,
        level: com.warfarellen.netops.arena.model.EngineerLevel? = null,
        withLesson: Boolean = false,
        startAfter: Boolean = false,
        lesson: ManualArticle? = null
    ) {
        val state = uiState.value
        val config = state.aiConfig
        val topic = state.topicMastery.firstOrNull { it.topic.id == topicId }?.topic ?: return
        if (!config.isConfigured) {
            topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topicId, message = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya_2), isError = true)
            return
        }
        if (topicGenFlow.value.isRunning) return
        topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(
            topicId, isRunning = true,
            message = if (withLesson) AppText.get(R.string.net_ops_view_model_ii_pishet_urok_i) else AppText.get(R.string.net_ops_view_model_ii_sostavlyaet_zadachi_po)
        )
        val difficulty = level?.toQuizDifficulty()
            ?: coachState.value.skills[topicId]?.level?.toQuizDifficulty()
            ?: QuizDifficulty.ADAPTIVE
        val here = stillHere()
        // Known outside the work too: a retry after failed tasks must not write the lesson a second time.
        var savedLesson = lesson
        var needsLesson = withLesson
        val block: suspend AiWork.Handle.() -> Unit = block@{
            if (withLesson) {
                val coach = coachState.value
                lessonWriter.write(
                    config = config.forActivity(AiActivity.LESSON),
                    topicTitle = topic.titleRu,
                    topicDescription = topic.descriptionRu,
                    domain = topic.domain,
                    categoryId = topic.categoryId,
                    topicId = topic.id,
                    levelTitle = lessonLevel(coach.skills[topic.id]?.level ?: coach.skillLevel),
                    specializationTitle = aboutSpecialization(),
                    onProgress = { p ->
                        val text = AppText.get(R.string.net_ops_view_model_urok, lessonProgressLabel(p))
                        topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topicId, isRunning = true, message = text)
                        // The tasks written after the lesson are one more step.
                        step(text, p.step, p.total + 1)
                    },
                    onDraft = { draft(it) }
                ).onSuccess { art ->
                    repository.saveManualArticle(art)
                    savedLesson = art
                    needsLesson = false
                    val text = AppText.get(R.string.net_ops_view_model_urok_gotov_sostavlyayu_zadachi)
                    topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topicId, isRunning = true, message = text)
                    val steps = item?.total ?: 0
                    step(text, (steps - 1).coerceAtLeast(0), steps)
                }.onFailure {
                    val text = AppText.get(R.string.net_ops_view_model_urok_ne_sozdan, AiErrorText.of(it))
                    topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topicId, message = text, isError = true)
                    failed(text, topicId)
                    return@block
                }
            }
            val focus = AiPrompt.TOPIC_FOCUS.text(
                "topic" to topic.titleRu,
                "category" to topic.categoryTitle,
                "description" to topic.descriptionRu,
                "lesson" to savedLesson?.title,
                "lesson_summary" to savedLesson?.summary?.take(500),
                "sections" to savedLesson?.sections?.joinToString("; ") { it.title },
                "key_facts" to savedLesson?.keyPoints?.joinToString("; ")?.take(900)
            )
            engines.ai.generateAiQuizSession(
                config = config.forActivity(AiActivity.QUIZ),
                difficulty = concreteDifficulty(difficulty, topic.id),
                focusLabel = focus,
                playerContextSummary = buildPlayerProgressSummary(state),
                count = count,
                avoidTitles = repository.knownTaskTitles(topic.id)
            ).onSuccess { raw ->
                val generated = repository.classifyAiQuestions(raw, topic.titleRu, topic.id)
                val bound = generated.map { q ->
                    q.copy(
                        id = "q_ai_${topic.id.take(24)}_${java.util.UUID.randomUUID().toString().take(6)}",
                        topicId = topic.id,
                        categoryId = topic.categoryId,
                        domain = topic.domain,
                        isCustom = true,
                        sourceLabel = AppText.get(R.string.net_ops_view_model_ai_zadachi_temy)
                    )
                }
                bound.forEach { repository.saveEditedQuestion(it) }
                topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(
                    topicId,
                    message = buildString {
                        if (withLesson && savedLesson != null) append(AppText.get(R.string.net_ops_view_model_urok_i))
                        append(
                            AppText.get(
                                AppText.pluralId(bound.size, R.string.tasks_added_one, R.string.tasks_added_few, R.string.tasks_added_many),
                                bound.size, topic.titleRu
                            )
                        )
                        append(failedSectionsNote())
                    }
                )
                val shown = here(this)
                readyUnless(shown, topicGenFlow.value.message.orEmpty(), topicId)
                if (startAfter && shown) {
                    if (level != null) startLevelPractice(topic.id, level)
                    else startSession(GameMode.TRACK_DRILL, focusTopicId = topic.id, difficultyOverride = QuizDifficulty.ADAPTIVE)
                }
            }.onFailure {
                val text = AppText.get(R.string.net_ops_view_model_zadachi_ne_sozdany, AiErrorText.of(it))
                topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topicId, message = text, isError = true)
                failed(text, topicId)
            }
        }
        val title = AppText.get(R.string.work_topic, topic.titleRu)
        val started = topicGenFlow.value.message.orEmpty()
        val id = if (withLesson) startReadable(AiTask.TOPIC, title, started, onStopped = { clearTopicGenStatus() }, block = block)
        else background.work.start(AiTask.TOPIC, title, started, onStopped = { clearTopicGenStatus() }, block = block)
        id.orRetry { generateTopicTasks(topicId, count, level, needsLesson, startAfter, savedLesson) }
    }

    fun clearTopicGenStatus() { topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState() }

    // ---------------- Topic course: step-by-step theory with checks ----------------

    val lessonProgress: StateFlow<Map<String, com.warfarellen.netops.arena.ui.coach.CourseBuilder.Progress>> =
        // Eagerly: a topic can be skipped from the page of its category, where nothing else reads this.
        lessonProgressRows
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _openStepKey = MutableStateFlow<String?>(null)
    val openStepKey: StateFlow<String?> = _openStepKey

    fun openCourseStep(topicId: String, stepKey: String) {
        _openStepKey.value = stepKey
        viewModelScope.launch { repository.markStepRead(stepKey, topicId) }
    }

    fun closeCourseStep() { _openStepKey.value = null }

    /**
     * Starts the check of one step: its own tasks, or (with AI) 3 fresh tasks written from the step text
     * and saved for next time, or (offline) 3 topic tasks. The final check uses 6 topic tasks.
     */
    fun startCourseCheck(topicId: String, step: com.warfarellen.netops.arena.ui.coach.CourseStep) {
        val state = uiState.value
        val topic = state.topicMastery.firstOrNull { it.topic.id == topicId }?.topic ?: return
        // The tasks may be written by AI: a second tap must not start (and pay for) a second request.
        if (courseCheckJob?.isActive == true || topicGenFlow.value.let { it.isRunning && it.topicId == topicId }) return
        courseCheckJob = viewModelScope.launch {
            val questions: List<ChallengeQuestion> = if (step.isFinal) {
                repository.buildQuestionSet(GameMode.TRACK_DRILL, focusTopicId = topicId, difficulty = QuizDifficulty.ADAPTIVE, count = com.warfarellen.netops.arena.ui.coach.CourseBuilder.FINAL_TASKS)
            } else {
                val own = repository.questionsForStep(step.key)
                // Built-in course steps generate fresh offline tasks from their facts every time.
                val facts = com.warfarellen.netops.arena.data.content.course.FactTaskGenerator.forStep(step.key, count = com.warfarellen.netops.arena.ui.coach.CourseBuilder.STEP_TASKS)
                when {
                    own.isNotEmpty() || facts.isNotEmpty() -> (own.shuffled().take(if (facts.isEmpty()) 3 else 2) + facts).shuffled().take(4)
                    state.aiConfig.isConfigured -> {
                        writeStepCheck(topic, step)
                        return@launch
                    }
                    else -> repository.buildQuestionSet(GameMode.TRACK_DRILL, focusTopicId = topicId, difficulty = QuizDifficulty.ADAPTIVE, count = 3)
                }
            }
            if (questions.isEmpty()) {
                topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topicId, message = AppText.get(R.string.net_ops_view_model_dlya_proverki_net_zadach), isError = true)
                return@launch
            }
            courseCheckJob = null
            openStepCheck(topic, step, questions)
        }
    }

    /** Skips the check of a step for a half of its XP and goes on to the next step; the last one closes to the topic page. */
    fun skipCourseCheck(topicId: String, step: com.warfarellen.netops.arena.ui.coach.CourseStep) {
        if (!step.canSkip) return
        val next = courseFor(topicId).steps.getOrNull(step.index + 1)
        if (next != null) openCourseStep(topicId, next.key) else closeCourseStep()
        viewModelScope.launch { repository.skipChecks(topicId, listOf(skipped(step))) }
    }

    /** Skips the check that is running now; what was answered in it is not counted as an attempt. */
    fun skipRunningCheck() {
        val session = activeSessionFlow.value ?: return
        val topicId = session.courseTopicId ?: return
        if (!session.canSkipCheck || session.isFinished || sessionFinishing) return
        val step = courseFor(topicId).steps.firstOrNull { it.key == session.courseStepKey } ?: return
        closeSession()
        skipCourseCheck(topicId, step)
    }

    /** Skips every check of a topic that is not passed yet, so that the topic counts as completed for a half. */
    fun skipTopicChecks(topicId: String) {
        val steps = courseFor(topicId).steps
        val checks = steps.filter { it.canSkip }.map(::skipped)
            .ifEmpty { listOf(NetOpsRepository.SkippedCheck(com.warfarellen.netops.arena.ui.coach.CourseBuilder.finalKey(topicId), com.warfarellen.netops.arena.ui.coach.CourseBuilder.FINAL_TASKS)) }
        viewModelScope.launch { repository.skipChecks(topicId, checks, readKeys = steps.filter { it.isIntro }.map { it.key }) }
    }

    /** XP for skipping one step, or every check of a topic that is left. */
    fun skipXp(step: com.warfarellen.netops.arena.ui.coach.CourseStep): Int = repository.skipXp(skipped(step).tasks)

    fun skipXp(topicId: String): Int =
        courseFor(topicId).steps.filter { it.canSkip }.sumOf { skipXp(it) }.takeIf { it > 0 } ?: repository.skipXp(com.warfarellen.netops.arena.ui.coach.CourseBuilder.FINAL_TASKS)

    private fun skipped(step: com.warfarellen.netops.arena.ui.coach.CourseStep) = NetOpsRepository.SkippedCheck(
        step.key, if (step.isFinal) com.warfarellen.netops.arena.ui.coach.CourseBuilder.FINAL_TASKS else com.warfarellen.netops.arena.ui.coach.CourseBuilder.STEP_TASKS
    )

    private fun openStepCheck(
        topic: com.warfarellen.netops.arena.model.TopicNode,
        step: com.warfarellen.netops.arena.ui.coach.CourseStep,
        questions: List<ChallengeQuestion>
    ) {
        val firstTopo = questions.first().let(::openingGraph)
        // Before the check is shown: a check skipped at once has already opened the next step.
        _openStepKey.value = null
        activeSessionFlow.value = ActiveSessionState(
            mode = GameMode.TRACK_DRILL,
            difficulty = QuizDifficulty.ADAPTIVE,
            domainLabel = if (step.isFinal) AppText.get(R.string.net_ops_view_model_itogovyy_kontrol, topic.titleRu) else AppText.get(R.string.net_ops_view_model_proverka_shaga, step.title),
            focusTopicId = topic.id,
            questions = questions,
            activeTopologyGraph = firstTopo,
            selectedTopologyNodeId = firstTopo?.nodes?.firstOrNull()?.id,
            startedAtMillis = System.currentTimeMillis(),
            courseStepKey = step.key,
            courseTopicId = topic.id,
            canSkipCheck = step.canSkip
        )
    }

    /** AI writes the check of a step. The tasks are saved with the step, so a check that was left waiting starts at once later. */
    private fun writeStepCheck(topic: com.warfarellen.netops.arena.model.TopicNode, step: com.warfarellen.netops.arena.ui.coach.CourseStep) {
        val here = stillHere()
        background.work.start(
            AiTask.TOPIC, AppText.get(R.string.work_step_check, step.title), AppText.get(R.string.progress_step_check),
            onStopped = { clearTopicGenStatus() }
        ) {
            generateStepTasks(topic, step).fold(
                onSuccess = { questions ->
                    if (questions.isNotEmpty() && here(this)) openStepCheck(topic, step, questions)
                    else ready(AppText.get(R.string.work_step_check_ready), topic.id)
                },
                onFailure = { failed(AppText.get(R.string.net_ops_view_model_proverka_ne_sozdana, AiErrorText.of(it)), topic.id) }
            )
        }.orRetry { writeStepCheck(topic, step) }
    }

    private var courseCheckJob: kotlinx.coroutines.Job? = null

    private suspend fun generateStepTasks(
        topic: com.warfarellen.netops.arena.model.TopicNode,
        step: com.warfarellen.netops.arena.ui.coach.CourseStep
    ): Result<List<ChallengeQuestion>> {
        val config = uiState.value.aiConfig.forActivity(AiActivity.QUIZ)
        topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topic.id, isRunning = true, message = AppText.get(R.string.net_ops_view_model_ii_gotovit_proverku_shaga, step.title))
        val focus = AppText.get(R.string.net_ops_view_model_tema_prover_ponimanie_odnogo, topic.titleRu, step.title) +
            AppText.get(R.string.net_ops_view_model_zadachi_strogo_po_etomu, step.body.take(2500))
        val level = coachState.value.skills[topic.id]?.level ?: coachState.value.skillLevel
        return engines.ai.generateAiQuizSession(
            config = config,
            difficulty = level.toQuizDifficulty(),
            focusLabel = focus,
            playerContextSummary = buildPlayerProgressSummary(uiState.value),
            count = 3,
            avoidTitles = repository.questionsForStep(step.key).map { it.title }
        ).map { raw ->
            val generated = repository.classifyAiQuestions(raw, topic.titleRu, topic.id)
            val bound = generated.map { q ->
                q.copy(
                    id = "q_step_${java.util.UUID.randomUUID().toString().take(8)}",
                    topicId = topic.id,
                    categoryId = topic.categoryId,
                    domain = topic.domain,
                    isCustom = true,
                    sourceLabel = AppText.get(R.string.net_ops_view_model_ai_proverka_shaga),
                    lessonStepKey = step.key
                )
            }
            bound.forEach { repository.saveEditedQuestion(it) }
            topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState()
            bound
        }.onFailure {
            topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(topic.id, message = AppText.get(R.string.net_ops_view_model_proverka_ne_sozdana, AiErrorText.of(it)), isError = true)
        }
    }

    private suspend fun finishCourseStepIfAny(session: ActiveSessionState): Boolean? {
        val key = session.courseStepKey ?: return null
        val topicId = session.courseTopicId ?: return null
        val total = session.questions.size.coerceAtLeast(1)
        val threshold = if (key.endsWith("#final")) com.warfarellen.netops.arena.ui.coach.CourseBuilder.FINAL_PASS_RATIO
        else com.warfarellen.netops.arena.ui.coach.CourseBuilder.STEP_PASS_RATIO
        val passed = session.correctCount.toDouble() / total >= threshold - 1e-9
        repository.recordStepCheck(key, topicId, session.correctCount, session.questions.size, passed)
        return passed
    }

    private val _modelList = MutableStateFlow(com.warfarellen.netops.arena.ui.coach.ModelListUi())
    val modelList: StateFlow<com.warfarellen.netops.arena.ui.coach.ModelListUi> = _modelList

    /** Queries the provider for the models this key can use (settings screen picker). */
    fun loadAiModels(config: com.warfarellen.netops.arena.data.ai.AiConfig, forceRefresh: Boolean = false) {
        _modelList.value = com.warfarellen.netops.arena.ui.coach.ModelListUi(isLoading = true, forKey = config.apiKey.trim())
        val cacheKey = com.warfarellen.netops.arena.ui.coach.AiResultCodec.modelsKey(config.provider.name, config.apiKey)
        viewModelScope.launch {
            // Model lists change rarely: reuse a list fetched for this key in the last 24 hours.
            val cached = com.warfarellen.netops.arena.ui.coach.AiResultCodec.decodeModels(aiConfigStore.readCache(cacheKey))
            if (!forceRefresh && cached != null && cached.second.isNotEmpty() &&
                System.currentTimeMillis() - cached.first < 24L * 3600_000L
            ) {
                _modelList.value = com.warfarellen.netops.arena.ui.coach.ModelListUi(models = cached.second, forKey = config.apiKey.trim())
                return@launch
            }
            engines.ai.llm.listModels(config)
                .onSuccess { list ->
                    if (list.isNotEmpty()) {
                        aiConfigStore.writeCache(cacheKey, com.warfarellen.netops.arena.ui.coach.AiResultCodec.encodeModels(list, System.currentTimeMillis()))
                    }
                    _modelList.value = com.warfarellen.netops.arena.ui.coach.ModelListUi(
                        models = list,
                        error = if (list.isEmpty()) AppText.get(R.string.net_ops_view_model_provayder_ne_vernul_ni) else null,
                        forKey = config.apiKey.trim()
                    )
                }
                .onFailure {
                    _modelList.value = com.warfarellen.netops.arena.ui.coach.ModelListUi(error = AppText.get(R.string.net_ops_view_model_ne_udalos_poluchit_spisok, AiErrorText.withDetails(it)), forKey = config.apiKey.trim())
                }
        }
    }

    private val lessonWriter by lazy { com.warfarellen.netops.arena.data.ai.LessonWriter(engines.ai.llm) }

    /** Extends an existing lesson (built-in or custom) with the sections it lacks; old version stays in history. */
    fun deepenLesson(article: ManualArticle, focus: String = "") {
        val config = uiState.value.aiConfig.forActivity(AiActivity.LESSON)
        val key = article.topicId ?: article.id
        if (!config.isConfigured) {
            topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(key, message = AppText.get(R.string.net_ops_view_model_nuzhen_api_klyuch_laboratoriya_2), isError = true)
            return
        }
        if (topicGenFlow.value.isRunning) return
        topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(key, isRunning = true, message = AppText.get(R.string.net_ops_view_model_uglublyayu_urok))
        val here = stillHere()
        startReadable(
            AiTask.TOPIC, AppText.get(R.string.work_article, article.title), topicGenFlow.value.message.orEmpty(),
            onStopped = { clearTopicGenStatus() }
        ) {
            val coach = coachState.value
            lessonWriter.deepen(
                config = config,
                article = article,
                levelTitle = lessonLevel(article.topicId?.let { coach.skills[it]?.level } ?: coach.skillLevel),
                focus = focus,
                onProgress = { p ->
                    topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(key, isRunning = true, message = lessonProgressLabel(p))
                    step(lessonProgressLabel(p), p.step, p.total)
                },
                onDraft = { draft(it) }
            ).onSuccess { deeper ->
                repository.saveManualArticle(deeper)
                val text = AppText.get(R.string.net_ops_view_model_dobavleno_razdelov_prezhnyaya_versiya, deeper.sections.size - article.sections.size) + failedSectionsNote()
                topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(key, message = text)
                readyUnless(here(this), text, article.topicId.orEmpty())
            }.onFailure {
                val text = AppText.get(R.string.net_ops_view_model_ne_udalos_uglubit, AiErrorText.of(it))
                topicGenFlow.value = com.warfarellen.netops.arena.ui.coach.TopicGenUiState(key, message = text, isError = true)
                failed(text)
            }
        }.orRetry { deepenLesson(article, focus) }
    }

    // ---------------- AI "кругозор дня" ----------------

    private fun parseHorizonCard(json: String): com.warfarellen.netops.arena.data.content.HorizonCard? = runCatching {
        if (json.isBlank()) return null
        val o = org.json.JSONObject(json)
        com.warfarellen.netops.arena.data.content.HorizonCard(
            id = "hz_ai_" + o.optString("title").hashCode(),
            area = o.getString("area"),
            title = o.getString("title"),
            summary = o.getString("summary"),
            whyItMatters = o.getString("whyItMatters"),
            relatedTopicId = o.optString("relatedTopicId").takeIf { it.isNotBlank() && uiState.value.topicMastery.any { t -> t.topic.id == it } },
            aiPrompt = o.optString("aiPrompt").ifBlank { AppText.get(R.string.horizon_ask_more, o.getString("title")) }
        )
    }.getOrNull()

    /** The cards of earlier days and the ones that were replaced. */
    val horizonArchive: StateFlow<List<com.warfarellen.netops.arena.data.content.HorizonCard>> = repository.aiArchive.texts(ArchiveKind.HORIZON)
        .map { list -> list.mapNotNull(::parseHorizonCard) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Builds today's personalised card with AI when a key is set; builtin cards stay as the fallback. */
    fun ensureAiHorizon(force: Boolean = false) {
        val state = uiState.value
        if (!state.aiConfig.isConfigured || horizonLoadingFlow.value) return
        val coach = coachState.value
        if (!force && coach.horizonFromAi) return
        horizonLoadingFlow.value = true
        viewModelScope.launch(AiRun(java.util.UUID.randomUUID().toString(), AppText.get(R.string.today_krugozor_dnya))) {
            val today = repository.currentEpochDay()
            val history = aiConfigStore.horizonCacheFlow.first().third
            val user = AiPrompt.HORIZON.text(
                "specialization" to coach.specialization.titleRu,
                "specialization_about" to coach.specialization.descriptionRu,
                "level" to coach.skillLevel.titleRu,
                "breadth" to coach.breadthPercent,
                "about_me" to aboutMePrompt(),
                "recent" to history.take(15).joinToString("; "),
                "topics" to state.topicMastery.joinToString("; ") { "${it.topic.id} — ${it.topic.titleRu}" }
            )
            engines.ai.llm.completeJson(
                state.aiConfig.forActivity(AiActivity.LESSON), AiPrompt.HORIZON_SYSTEM.text(),
                listOf(com.warfarellen.netops.arena.data.ai.SimTurnMessage("user", user)),
                temperature = 0.9
            ).onSuccess { json ->
                parseHorizonCard(json)?.let { card ->
                    aiConfigStore.saveHorizon(today, json, card.title)
                    repository.aiArchive.save(ArchiveKind.HORIZON, card.id, card.title, json)
                    repository.linkAiResult(card.id)
                }
            }
            horizonLoadingFlow.value = false
        }
    }

    // ---------------- Profile: «О себе», specialization estimate, achievements ----------------
    // Declared last on purpose: these flows read uiState, coachState and lessonProgress.

    val aboutMe: StateFlow<String> = aiConfigStore.aboutMeFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val autoSpecialization: StateFlow<Boolean> = aiConfigStore.autoSpecializationFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** Live estimate of the engineer's specialization from practice, Elo and «О себе». */
    val specializationGuess: StateFlow<com.warfarellen.netops.arena.model.SpecializationGuess?> = combine(
        uiState, repository.topicSkillsFlow, aboutMe
    ) { state, skillRows, about ->
        val byTopic = skillRows.associateBy { it.topicId }
        com.warfarellen.netops.arena.model.SpecializationDetector.detect(
            categories = state.categories,
            topics = state.topicMastery.map { t ->
                val sk = byTopic[t.topic.id]
                com.warfarellen.netops.arena.model.SpecializationDetector.TopicActivity(t.topic.id, t.topic.categoryId, sk?.answered ?: 0, sk?.rating ?: 1000.0)
            },
            aboutMe = about
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** What the player can do, by the answers to tasks and by the proofs of the other modes. */
    val skillMap: StateFlow<List<com.warfarellen.netops.arena.engine.quiz.SkillLine>> = combine(
        uiState.map { it.topicMastery to it.allEditableQuestions }.distinctUntilChanged { a, b -> a.first === b.first && a.second === b.second },
        repository.topicSkillsFlow, repository.progressListFlow, repository.evidence
    ) { (topics, questions), skillRows, progress, evidence ->
        com.warfarellen.netops.arena.engine.quiz.SkillMap.build(
            topics,
            skillRows.associate { it.topicId to com.warfarellen.netops.arena.model.TopicSkill(it.topicId, it.rating, it.answered, it.correct) },
            questions, repository.toProgressRecords(progress), evidence
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun openPracticeMode(mode: com.warfarellen.netops.arena.model.Evidence.Mode) {
        _navEvents.trySend(NavRequest.Tab("lab/" + mode.name.lowercase()))
    }

    val achievements: StateFlow<List<com.warfarellen.netops.arena.ui.coach.AchievementUi>> = combine(
        uiState, coachState, lessonProgress
    ) { state, coach, progress ->
        com.warfarellen.netops.arena.ui.coach.Achievements.compute(
            com.warfarellen.netops.arena.ui.coach.AchievementInput(
                profile = state.profile,
                topics = state.topicMastery,
                recentSessions = state.recentSessions,
                certified = coach.certifiedLevel,
                weeklyDone = coach.weeklyDone,
                weeklyGoal = coach.weeklyGoal,
                breadthPercent = coach.breadthPercent,
                dueReview = state.dueReviewCount,
                notes = state.notes.size,
                savedTopologies = state.savedTopologies.size,
                ownTasks = state.customQuestionsCount,
                passedSteps = progress.count { (k, v) -> v.isPassed && !k.endsWith("#final") },
                passedFinals = progress.count { (k, v) -> v.isPassed && k.endsWith("#final") }
            )
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        // Auto mode: follow the estimate once it is confident enough (small margins do not flip the track).
        viewModelScope.launch {
            combine(autoSpecialization, specializationGuess) { auto, guess -> if (auto) guess else null }
                .collect { guess ->
                    if (guess == null || !guess.hasEnoughData) return@collect
                    val current = com.warfarellen.netops.arena.model.Specialization.fromName(uiState.value.profile.specialization)
                    val target = guess.specialization
                    if (target != current && (target == com.warfarellen.netops.arena.model.Specialization.GENERALIST || guess.confidence >= 10)) {
                        repository.setSpecialization(target)
                    }
                }
        }
    }

    fun setAboutMe(text: String) {
        viewModelScope.launch { aiConfigStore.setAboutMe(text.trim()) }
    }

    fun setAutoSpecialization(enabled: Boolean) {
        viewModelScope.launch { aiConfigStore.setAutoSpecialization(enabled) }
    }

    fun applySpecializationGuess() {
        specializationGuess.value?.let { setSpecialization(it.specialization) }
    }

    // ---------------- Theory read aloud ----------------

    private val _listenRequests = kotlinx.coroutines.channels.Channel<com.warfarellen.netops.arena.ui.screens.ListenRequest>(kotlinx.coroutines.channels.Channel.CONFLATED)
    val listenRequests: kotlinx.coroutines.flow.Flow<com.warfarellen.netops.arena.ui.screens.ListenRequest> = _listenRequests.receiveAsFlow()

    init {
        // The podcast outlives the activity, so the callback keeps only the repository, not this ViewModel.
        val store = repository
        com.warfarellen.netops.arena.podcast.PodcastController.onEpisodeFinished = { episode ->
            if (episode.isCourseStep) kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { store.markStepRead(episode.key, episode.topicId) }
        }
    }

    private fun listen(build: () -> com.warfarellen.netops.arena.ui.screens.ListenRequest) {
        launchOpening { _listenRequests.send(withContext(Dispatchers.Default) { build() }) }
    }

    /** The whole course of a topic, starting from one step. */
    fun listenToTopic(topicId: String, fromKey: String? = null) {
        val topic = uiState.value.topicMastery.firstOrNull { it.topic.id == topicId }?.topic ?: return
        val articles = uiState.value.manualArticles
        val progress = lessonProgress.value
        listen {
            val episodes = com.warfarellen.netops.arena.podcast.PodcastPlaylist.forTopic(
                com.warfarellen.netops.arena.podcast.PodcastPlaylist.TopicRef(topic.id, topic.titleRu), articles.filter { it.topicId == topicId }, progress
            )
            com.warfarellen.netops.arena.ui.screens.ListenRequest(episodes, episodes.indexOfFirst { it.key == fromKey }.coerceAtLeast(0))
        }
    }

    fun listenToArticle(article: ManualArticle) = listen {
        com.warfarellen.netops.arena.ui.screens.ListenRequest(com.warfarellen.netops.arena.podcast.PodcastPlaylist.forArticle(article))
    }

    /** Unread steps of the plan's topics, then of the track, then of the rest, for about [minutes]. */
    fun listenOnTheGo(minutes: Int) {
        val state = uiState.value
        val coach = coachState.value
        val progress = lessonProgress.value
        fun ref(topic: com.warfarellen.netops.arena.model.TopicNode) = com.warfarellen.netops.arena.podcast.PodcastPlaylist.TopicRef(topic.id, topic.titleRu)
        val topics = state.topicMastery.map { it.topic }
        val plan = coach.plan.mapNotNull { item -> topics.firstOrNull { it.id == item.topicId } }.map(::ref)
        val others = topics.sortedWith(compareBy({ it.categoryId !in coach.trackCategoryIds }, { it.tier })).map(::ref)
        listen {
            com.warfarellen.netops.arena.ui.screens.ListenRequest(
                com.warfarellen.netops.arena.podcast.PodcastPlaylist.commute(plan, others, state.manualArticles, progress, minutes)
            )
        }
    }
}

private const val DAY_CHECK_INTERVAL_MS = 60_000L

/** Navigation requests the ViewModel cannot perform itself. */
sealed interface NavRequest {
    data class Tab(val route: String) : NavRequest
}

private const val PACKET_SCENARIOS_CACHE = "packet_scenarios"
/** Below this many tasks of a level a practice session is too short: offer to create more. */
private const val MIN_LEVEL_TASKS = 3
private const val MAX_CUSTOM_PACKET_TASKS = 60
private const val PROTOCOL_TRACES_CACHE = "protocol_traces"
private const val MAX_CUSTOM_TRACES = 60
