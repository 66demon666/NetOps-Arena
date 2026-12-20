package com.example.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.NetOpsRepository
import com.example.data.ai.AiCacheMode
import com.example.data.ai.AiCachePrefs
import com.example.data.ai.AiConfig
import com.example.data.ai.AiConfigStore
import com.example.data.ai.SimTurnMessage
import com.example.data.ai.UiAppearancePrefs
import com.example.data.local.CustomArticleEntity
import com.example.data.local.CustomCategoryEntity
import com.example.data.local.CustomLabItemEntity
import com.example.data.local.CustomQuestionEntity
import com.example.data.local.CustomTopicEntity
import com.example.data.local.EngineerNoteEntity
import com.example.data.local.EngineerProfileEntity
import com.example.data.local.QuestionProgressEntity
import com.example.data.local.SavedTopologyEntity
import com.example.data.local.SessionHistoryEntity
import com.example.engine.NetOpsEngines
import com.example.engine.anatomy.AnatomyJsonCodec
import com.example.engine.anatomy.DeviceArchitectureSpec
import com.example.engine.anatomy.DeviceArchitectureType
import com.example.engine.anatomy.PacketTraversalScenario
import com.example.model.CategoryInfo
import com.example.model.ChallengeQuestion
import com.example.model.ChallengeType
import com.example.model.CompetencyProfile
import com.example.model.DomainMastery
import com.example.model.EngineerRank
import com.example.model.GameMode
import com.example.model.HopStatus
import com.example.model.ManualArticle
import com.example.model.ManualSection
import com.example.model.NetworkDomain
import com.example.model.ProtocolBlueprint
import com.example.model.QuizDifficulty
import com.example.model.SubnetCalculation
import com.example.model.SubnetEngine
import com.example.model.TopicHealth
import com.example.model.TopicMasteryState
import com.example.model.TopologyDeviceConfig
import com.example.model.TopologyEvaluation
import com.example.model.TopologyGraph
import com.example.model.TopologyHop
import com.example.model.TopologyLinkSpec
import com.example.model.TopologyLinkStatus
import com.example.model.TopologyNodeSpec
import com.example.model.TopologyNodeType
import com.example.model.TopologyObjective
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

@Immutable
data class ActiveSessionState(
    val mode: GameMode,
    val difficulty: QuizDifficulty,
    val domainLabel: String,
    val focusDomain: NetworkDomain? = null,
    val focusCategoryId: String? = null,
    val focusTopicId: String? = null,
    val questions: List<ChallengeQuestion>,
    val currentIndex: Int = 0,
    val exactInputText: String = "",
    val orderedSelection: List<Int> = emptyList(),
    val matchPairsSelection: Map<Int, Int> = emptyMap(),
    val activeMatchLeftIndex: Int? = 0,
    val selectedFaultHopIndex: Int? = null,
    val activeTopologyGraph: TopologyGraph? = null,
    val selectedTopologyNodeId: String? = null,
    val topologyEvaluation: TopologyEvaluation? = null,
    val lastAnswerCorrect: Boolean = false,
    val isRevealed: Boolean = false,
    val correctCount: Int = 0,
    val currentCombo: Int = 0,
    val maxCombo: Int = 0,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val isFinished: Boolean = false,
    val earnedXp: Int = 0,
    val elapsedSec: Int = 0
) {
    val currentQuestion: ChallengeQuestion?
        get() = questions.getOrNull(currentIndex)
}

@Immutable
data class SimLogEntry(
    val id: Long,
    val command: String?,
    val output: String,
    val eventNote: String = ""
)

@Immutable
data class LiveSimSessionState(
    val difficulty: QuizDifficulty,
    val focusLabel: String,
    val incidentTitle: String = "Инициализация стенда...",
    val alertSummary: String = "",
    val topologyHops: List<TopologyHop> = emptyList(),
    val topologyGraph: TopologyGraph? = null,
    val suggestedCommands: List<String> = emptyList(),
    val logEntries: List<SimLogEntry> = emptyList(),
    val conversationHistory: List<SimTurnMessage> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    val incidentResolved: Boolean = false,
    val outcomeRecorded: Boolean = false,
    val postMortemVerdict: String = "",
    val awardedXp: Int = 0
)

@Immutable
data class NetOpsUiState(
    val profile: EngineerProfileEntity = EngineerProfileEntity(),
    val rank: EngineerRank = EngineerRank.fromXp(0),
    val categories: List<CategoryInfo> = emptyList(),
    val domainMastery: List<DomainMastery> = emptyList(),
    val topicMastery: List<TopicMasteryState> = emptyList(),
    val manualArticles: List<ManualArticle> = emptyList(),
    val customQuestionsCount: Int = 0,
    val aiCachedQuestionsCount: Int = 0,
    val persistedQuestionIds: Set<String> = emptySet(),
    val strongTopicsCount: Int = 0,
    val weakTopicsCount: Int = 0,
    val reviewDueCount: Int = 0,
    val bookmarkedQuestionIds: Set<String> = emptySet(),
    val dueReviewCount: Int = 0,
    val dailyCompletedToday: Boolean = false,
    val recentSessions: List<SessionHistoryEntity> = emptyList(),
    val notes: List<EngineerNoteEntity> = emptyList(),
    val selectedDifficulty: QuizDifficulty = QuizDifficulty.ADAPTIVE,
    val activeSession: ActiveSessionState? = null,
    val packetLabProtocolId: String? = null,
    val focusedManualTopicId: String? = null,
    val focusedManualSection: ManualSection? = null,
    val aiConfig: AiConfig = AiConfig(),
    val aiCachePrefs: AiCachePrefs = AiCachePrefs(),
    val aiTestStatus: String? = null,
    val isTestingAi: Boolean = false,
    val isGeneratingCurriculum: Boolean = false,
    val curriculumStatus: String? = null,
    val isGeneratingAiQuiz: Boolean = false,
    val aiQuizError: String? = null,
    val isGeneratingTopologyMission: Boolean = false,
    val topologyMissionError: String? = null,
    val liveSimSession: LiveSimSessionState? = null,
    val calcIpInput: String = "10.24.18.67",
    val calcPrefixInput: Int = 26,
    val calcResult: SubnetCalculation = SubnetEngine.calculate("10.24.18.67", 26),
    val isDarkTheme: Boolean = true,
    val useDynamicColor: Boolean = false,
    val isTopologyStudioOpen: Boolean = false,
    val studioTopology: TopologyGraph = defaultStudioTopology(),
    val studioSelectedNodeId: String? = null,
    val savedTopologies: List<SavedTopologyEntity> = emptyList(),
    val isGeneratingStudioTopology: Boolean = false,
    val studioStatusMessage: String? = null,
    val isProfileOpen: Boolean = false,
    val deviceAnatomyType: DeviceArchitectureType? = null,
    val competencyProfile: CompetencyProfile = CompetencyProfile(),
    val allEditableQuestions: List<ChallengeQuestion> = emptyList(),
    val hiddenBuiltInQuestionIds: Set<String> = emptySet(),
    val hiddenBuiltInArticleIds: Set<String> = emptySet(),
    val hiddenBuiltInTopicIds: Set<String> = emptySet(),
    val hiddenBuiltInCategoryIds: Set<String> = emptySet(),
    val protocols: List<ProtocolBlueprint> = emptyList(),
    val hiddenBuiltInProtocolIds: Set<String> = emptySet(),
    val anatomyArchitectures: List<DeviceArchitectureSpec> = emptyList(),
    val hiddenBuiltInAnatomyScenarioIds: Set<String> = emptySet(),
    val isGeneratingArticleAnatomyId: String? = null,
    val articleAnatomyError: String? = null,
    val isAiEditingArticle: Boolean = false,
    val articleEditorAiError: String? = null,
    val articleEditorAiDraft: ManualArticle? = null,
    val isQuizManagerOpen: Boolean = false,
    val isAiEditingQuestion: Boolean = false,
    val quizEditorAiError: String? = null,
    val quizEditorAiDraft: ChallengeQuestion? = null
)

private fun defaultStudioTopology(): TopologyGraph = TopologyGraph(
    id = "studio_default",
    title = "Схема ЦОД (Песочница)",
    description = "Интерактивная 2D-топология с настройкой узлов для экспериментов и AI-генерации",
    nodes = listOf(
        TopologyNodeSpec(
            "wan", "ISP-Edge", "AS65500", TopologyNodeType.CLOUD, 0.14f, 0.50f, HopStatus.OK,
            config = TopologyDeviceConfig(managementIp = "198.51.100.1/30", bgpAsn = 65500, mtu = 1500)
        ),
        TopologyNodeSpec(
            "fw1", "DMZ-NGFW", "Stateful", TopologyNodeType.FIREWALL, 0.42f, 0.50f, HopStatus.OK,
            config = TopologyDeviceConfig(managementIp = "10.0.1.1/24", firewallPolicy = "STRICT_DMZ", mtu = 1500)
        ),
        TopologyNodeSpec(
            "r1", "Core-R1", "BGP/OSPF", TopologyNodeType.ROUTER, 0.68f, 0.28f, HopStatus.OK,
            config = TopologyDeviceConfig(managementIp = "10.255.0.1/32", ospfArea = 0, bgpAsn = 65100, mtu = 9000)
        ),
        TopologyNodeSpec(
            "sw1", "Leaf-SW", "VLAN 100", TopologyNodeType.SWITCH, 0.68f, 0.72f, HopStatus.OK,
            config = TopologyDeviceConfig(managementIp = "10.90.0.2/24", vlanId = 100, stpPriority = 4096, mtu = 9000)
        ),
        TopologyNodeSpec(
            "srv1", "App-Cluster", "10.90.1.10", TopologyNodeType.SERVER, 0.88f, 0.50f, HopStatus.OK,
            config = TopologyDeviceConfig(managementIp = "10.90.1.10/24", vlanId = 100, mtu = 1500)
        )
    ),
    links = listOf(
        TopologyLinkSpec("sl1", "wan", "fw1", "10G", 10, TopologyLinkStatus.UP),
        TopologyLinkSpec("sl2", "fw1", "r1", "10G", 10, TopologyLinkStatus.UP),
        TopologyLinkSpec("sl3", "fw1", "sw1", "10G", 20, TopologyLinkStatus.UP),
        TopologyLinkSpec("sl4", "r1", "srv1", "25G", 10, TopologyLinkStatus.UP),
        TopologyLinkSpec("sl5", "sw1", "srv1", "25G", 10, TopologyLinkStatus.UP)
    )
)

class NetOpsViewModel(
    private val repository: NetOpsRepository,
    private val aiConfigStore: AiConfigStore,
    val engines: NetOpsEngines = NetOpsEngines()
) : ViewModel() {

    private val activeSessionFlow = MutableStateFlow<ActiveSessionState?>(null)
    private var sessionFinishing = false
    private val liveSimFlow = MutableStateFlow<LiveSimSessionState?>(null)
    private val packetLabFlow = MutableStateFlow<String?>(null)
    private val deviceAnatomyFlow = MutableStateFlow<DeviceArchitectureType?>(null)
    private val focusedManualTopicFlow = MutableStateFlow<String?>(null)
    private val focusedManualSectionFlow = MutableStateFlow<ManualSection?>(null)
    private val selectedDifficultyFlow = MutableStateFlow(QuizDifficulty.ADAPTIVE)
    private val aiTestStatusFlow = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val curriculumStatusFlow = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val aiQuizStatusFlow = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val topologyMissionStatusFlow = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    private val calcStateFlow = MutableStateFlow("10.24.18.67" to 26)
    private val studioStateFlow = MutableStateFlow(StudioBundle())
    private val isProfileOpenFlow = MutableStateFlow(false)
    private val articleAnatomyFlow = MutableStateFlow<Pair<String?, String?>>(null to null)
    private val articleEditorFlow = MutableStateFlow(ArticleEditorBundle())
    private val quizEditorFlow = MutableStateFlow(QuizEditorBundle())

    init {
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
        val mergedQuestions = repository.mergeQuestions(custom.questions, categories)

        val builtInIds = repository.builtInQuestionIds
        val hiddenBuiltIns = HashSet<String>()
        var activeCustomCount = 0
        var aiCachedCount = 0
        for (cq in custom.questions) {
            if (cq.isDeleted) {
                if (cq.id in builtInIds) hiddenBuiltIns.add(cq.id)
            } else {
                activeCustomCount++
                if (cq.sourceLabel.startsWith("AI Кеш") || cq.id.startsWith("ai_cache_")) aiCachedCount++
            }
        }

        MergedContent(
            categories = categories,
            topics = mergedTopics,
            questions = mergedQuestions,
            articles = repository.mergeManualArticles(custom.articles, categories),
            protocols = repository.mergeProtocols(custom.labItems),
            anatomyArchitectures = repository.mergeAnatomyArchitectures(custom.labItems),
            hiddenQuestionIds = hiddenBuiltIns,
            hiddenArticleIds = custom.articles
                .filter { it.isDeleted && it.id in repository.builtInArticleIds }
                .mapTo(HashSet()) { it.id },
            hiddenTopicIds = custom.topics
                .filter { it.isDeleted && it.id in repository.builtInTopicIds }
                .mapTo(HashSet()) { it.id },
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

    // 1b) SM-2 mastery + 4-axis competency. Recomputes when the profile or progress changes,
    //     reusing the already merged content.
    private val computedCurriculumFlow = combine(
        repository.profileFlow,
        repository.progressListFlow,
        mergedContentFlow
    ) { profile, progressList, content ->
        val progressRecords = repository.toProgressRecords(progressList)
        val now = System.currentTimeMillis()
        val today = repository.currentEpochDay()

        val masteryList = engines.quiz.computeDomainMastery(
            categories = content.categories,
            allQuestions = content.questions,
            progressById = progressRecords,
            nowMillis = now
        )

        val topicStates = engines.quiz.computeTopicMastery(
            topics = content.topics,
            allQuestions = content.questions,
            progressById = progressRecords,
            nowMillis = now
        )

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
            if (!p.lastResultCorrect || p.nextReviewAtMillis <= now) dueReviews++
            if (p.isBookmarked) bookmarks.add(p.questionId)
        }

        val competency = engines.quiz.computeCompetencyProfile(
            categories = content.categories,
            topics = content.topics,
            allQuestions = content.questions,
            progressById = progressRecords,
            profileXp = profile.xp,
            nowMillis = now,
            precomputedDomains = masteryList,
            precomputedTopics = topicStates
        )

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
            hiddenBuiltInTopicIds = content.hiddenTopicIds,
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
            dailyCompletedToday = profile.dailyCompletedEpochDay == today,
            competencyProfile = competency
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
            isProfileOpen = ctrl.flags.isProfileOpen,
            deviceAnatomyType = ctrl.flags.deviceAnatomyType,
            competencyProfile = curr.competencyProfile,
            allEditableQuestions = curr.allEditableQuestions,
            hiddenBuiltInQuestionIds = curr.hiddenBuiltInQuestionIds,
            hiddenBuiltInArticleIds = curr.hiddenBuiltInArticleIds,
            hiddenBuiltInTopicIds = curr.hiddenBuiltInTopicIds,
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
            quizEditorAiDraft = ctrl.aiStudio.quizEditor.aiDraft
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
        val focusHint = activeSessionFlow.value?.domainLabel.orEmpty()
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
            val currentSession = activeSessionFlow.value
            if (currentSession != null && currentSession.isRevealed && currentSession.currentQuestion?.id == saved.id) {
                repository.recordAnswer(saved, currentSession.lastAnswerCorrect)
            }
        }
    }

    // ==================== SESSION & AI CHALLENGE LAUNCHERS ====================

    fun startSession(
        mode: GameMode,
        focusDomain: NetworkDomain? = null,
        focusCategoryId: String? = null,
        focusTopicId: String? = null,
        difficultyOverride: QuizDifficulty? = null
    ) {
        val chosenDifficulty = difficultyOverride ?: selectedDifficultyFlow.value
        if (mode == GameMode.AI_QUIZ) {
            val label = uiState.value.topicMastery.firstOrNull { it.topic.id == focusTopicId }?.topic?.titleRu
                ?: uiState.value.categories.firstOrNull { it.id == focusCategoryId }?.titleRu
                ?: focusDomain?.titleRu
                ?: "Адаптивно по слабым темам"
            startAiQuiz(focusLabel = label, difficulty = chosenDifficulty)
            return
        }

        val stateSnap = uiState.value
        viewModelScope.launch {
            val count = when {
                focusTopicId != null -> 4
                mode == GameMode.SUBNET_BLITZ -> 6
                mode == GameMode.DAILY_INCIDENT -> 5
                mode == GameMode.HARDCORE_LAB -> 5
                mode == GameMode.PROTOCOL_BLITZ -> 6
                else -> 5
            }
            val questions = repository.buildQuestionSet(
                mode = mode,
                focusDomain = focusDomain,
                focusCategoryId = focusCategoryId,
                focusTopicId = focusTopicId,
                difficulty = chosenDifficulty,
                count = count
            )
            val label = stateSnap.topicMastery.firstOrNull { it.topic.id == focusTopicId }?.topic?.titleRu
                ?: stateSnap.categories.firstOrNull { it.id == focusCategoryId }?.titleRu
                ?: focusDomain?.titleRu
                ?: mode.titleRu

            val firstTopoGraph = questions.firstOrNull()?.topologyGraph?.let { engines.topology.autoLayout(it) }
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
                startedAtMillis = System.currentTimeMillis()
            )
        }
    }

    fun startAiQuiz(
        focusLabel: String = "Адаптивно по слабым темам",
        difficulty: QuizDifficulty = selectedDifficultyFlow.value
    ) {
        val stateSnap = uiState.value
        val config = stateSnap.aiConfig
        if (!config.isConfigured) {
            aiQuizStatusFlow.value = false to "Сначала настройте API-ключ и модель во вкладке «Сеть AI»."
            return
        }
        val cleanFocus = focusLabel.trim().ifBlank { "Адаптивно по слабым темам" }
        val playerContext = buildPlayerProgressSummary(stateSnap)
        val cachePrefs = stateSnap.aiCachePrefs
        aiQuizStatusFlow.value = true to null

        viewModelScope.launch {
            val result = engines.ai.generateAiQuizSession(
                config = config,
                difficulty = difficulty,
                focusLabel = cleanFocus,
                playerContextSummary = playerContext,
                count = 4
            )
            result.fold(
                onSuccess = { generated ->
                    val effectiveQuestions = if (
                        cachePrefs.cacheAiQuizzes && cachePrefs.cacheMode == AiCacheMode.ALL_GENERATED
                    ) {
                        repository.cacheAiQuestions(generated, cachePrefs, focusHint = cleanFocus)
                    } else {
                        generated
                    }
                    aiQuizStatusFlow.value = false to null
                    val firstTopo = effectiveQuestions.firstOrNull()?.topologyGraph?.let { engines.topology.autoLayout(it) }
                    activeSessionFlow.value = ActiveSessionState(
                        mode = GameMode.AI_QUIZ,
                        difficulty = difficulty,
                        domainLabel = "AI Квиз • $cleanFocus",
                        questions = effectiveQuestions,
                        activeTopologyGraph = firstTopo,
                        selectedTopologyNodeId = firstTopo?.nodes?.firstOrNull()?.id,
                        startedAtMillis = System.currentTimeMillis()
                    )
                },
                onFailure = { err ->
                    aiQuizStatusFlow.value = false to (err.message ?: "Ошибка генерации AI-квиза")
                }
            )
        }
    }

    fun clearAiQuizError() {
        aiQuizStatusFlow.update { it.first to null }
    }

    fun startAiTopologyChallenge(
        requirementsPrompt: String,
        difficulty: QuizDifficulty = selectedDifficultyFlow.value,
        buildFromScratch: Boolean = true
    ) {
        val stateSnap = uiState.value
        val config = stateSnap.aiConfig
        if (!config.isConfigured) {
            topologyMissionStatusFlow.value = false to "Сначала настройте API-ключ и модель во вкладке «Сеть AI»."
            return
        }
        val cleanPrompt = requirementsPrompt.trim().ifBlank {
            "Построить отказоустойчивую сеть филиал — ЦОД с фильтрацией на межсетевом экране"
        }
        val cachePrefs = stateSnap.aiCachePrefs
        topologyMissionStatusFlow.value = true to null

        viewModelScope.launch {
            val res = engines.ai.generateTopologyChallenge(
                config = config,
                requirementsPrompt = cleanPrompt,
                difficulty = difficulty,
                buildFromScratch = buildFromScratch
            )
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
                    studioStateFlow.update { it.copy(isOpen = false) }
                    val initialGraph = effectiveQuestion.topologyGraph?.let { engines.topology.autoLayout(it) }
                    activeSessionFlow.value = ActiveSessionState(
                        mode = GameMode.TOPOLOGY_LAB,
                        difficulty = difficulty,
                        domainLabel = "AI Топология • ${effectiveQuestion.title.take(28)}",
                        questions = listOf(effectiveQuestion),
                        activeTopologyGraph = initialGraph,
                        selectedTopologyNodeId = initialGraph?.nodes?.firstOrNull()?.id,
                        startedAtMillis = System.currentTimeMillis()
                    )
                },
                onFailure = { err ->
                    topologyMissionStatusFlow.value = false to (err.message ?: "Ошибка генерации задачи на топологию")
                }
            )
        }
    }

    fun clearTopologyMissionError() {
        topologyMissionStatusFlow.update { it.first to null }
    }

    fun createTopologyTaskFromStudio(
        title: String,
        scenario: String,
        objective: TopologyObjective,
        difficulty: Int = 2,
        launchImmediately: Boolean = true
    ) {
        val graphSnap = engines.topology.autoLayout(studioStateFlow.value.graph)
        if (graphSnap.nodes.size < 2) {
            studioStateFlow.update { it.copy(statusMessage = "Добавьте минимум 2 опорных узла для создания задачи") }
            return
        }
        val cleanTitle = title.trim().ifBlank { "Задача: ${graphSnap.title}" }
        val cleanScenario = scenario.trim().ifBlank {
            "Постройте и настройте топологию сети согласно спецификации требований."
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
            postMortem = "Пользовательская архитектурная задача из Конструктора топологий: все инварианты графа и параметров узлов проверены движком.",
            standardRef = "Custom Topology Spec",
            isCustom = true,
            sourceLabel = "Конструктор топологий"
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
                    it.copy(statusMessage = "Задача «$cleanTitle» добавлена в банк квизов и задач")
                }
            }
        }
    }

    // ==================== PACKET LAB, DEVICE ANATOMY & MANUAL FOCUS ====================

    fun openPacketLab(protocolId: String = "proto_ipv4") {
        packetLabFlow.value = protocolId
    }

    fun closePacketLab() {
        packetLabFlow.value = null
    }

    fun openDeviceAnatomy(type: DeviceArchitectureType = DeviceArchitectureType.SWITCH_L2) {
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
        viewModelScope.launch {
            repository.awardLabXp(
                modeTitle = "Анатомия устройств",
                topicLabel = scenarioTitle,
                xpEarned = if (isCorrect) xpEarned else 0,
                correctCount = if (isCorrect) 1 else 0,
                totalCount = 1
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
        viewModelScope.launch {
            repository.awardLabXp(
                modeTitle = "Анатомия пакетов",
                topicLabel = protocolName,
                xpEarned = xpEarned,
                correctCount = correctCount,
                totalCount = totalCount
            )
        }
    }

    // ==================== CUSTOM & AI TRACKS / CATEGORIES ====================

    fun clearCurriculumStatus() {
        curriculumStatusFlow.value = false to null
    }

    fun saveCategory(
        id: String,
        titleRu: String,
        shortCode: String,
        subtitleRu: String
    ) {
        val cleanTitle = titleRu.trim()
        if (cleanTitle.isEmpty()) return
        val resolvedId = id.trim().ifBlank {
            "CAT_${engines.ai.slugify(cleanTitle).uppercase()}"
        }
        viewModelScope.launch {
            repository.saveCustomCategory(
                CustomCategoryEntity(
                    id = resolvedId,
                    titleRu = cleanTitle,
                    shortCode = shortCode.trim().ifBlank { cleanTitle.take(8) },
                    subtitleRu = subtitleRu.trim().ifBlank { "Пользовательская категория" },
                    sourceLabel = "Manual"
                )
            )
            curriculumStatusFlow.value = false to "Категория «$cleanTitle» сохранена"
        }
    }

    fun deleteCustomCategory(categoryId: String) {
        viewModelScope.launch {
            repository.deleteCustomCategory(categoryId)
            curriculumStatusFlow.value = false to "Категория скрыта / удалена"
        }
    }

    fun restoreBuiltInCategory(categoryId: String) {
        viewModelScope.launch {
            repository.restoreBuiltInCategory(categoryId)
            curriculumStatusFlow.value = false to "Стандартная категория восстановлена"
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
        val cleanDesc = descriptionRu.trim().ifBlank { "Инженерная тема" }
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
            if (isBrandNew || sourcesList.isNotEmpty()) {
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
                        cliSnippet = "# Раздел справочника для «$cleanTitle»\n# Дополните примерами CLI и дампов при необходимости",
                        keyPointsJson = JSONArray(listOf(cleanDesc)).toString(),
                        sourcesJson = JSONArray(effectiveSources).toString(),
                        sourceLabel = "Manual"
                    )
                )
            }
            curriculumStatusFlow.value = false to "Тема «$cleanTitle» и раздел Справки сохранены"
        }
    }

    fun deleteCustomTopic(topicId: String) {
        viewModelScope.launch {
            repository.deleteCustomTopic(topicId)
            curriculumStatusFlow.value = false to "Тема удалена / скрыта"
        }
    }

    fun restoreBuiltInTopic(topicId: String) {
        viewModelScope.launch {
            repository.restoreBuiltInTopic(topicId)
            curriculumStatusFlow.value = false to "Стандартная тема восстановлена"
        }
    }

    fun restoreAllCurriculumBuiltIns() {
        viewModelScope.launch {
            repository.restoreAllCurriculumBuiltIns()
            curriculumStatusFlow.value = false to "Стандартные категории и темы восстановлены"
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
            curriculumStatusFlow.value = false to "Введите тему или протокол для генерации"
            return
        }
        val config = uiState.value.aiConfig
        curriculumStatusFlow.value = true to "Генерируем тему, раздел Справки с первоисточниками и 4 кейса..."

        viewModelScope.launch {
            val res = engines.ai.generateCurriculumPack(
                config = config,
                topicPrompt = cleanTopic,
                targetCategoryId = categoryId,
                targetCategoryTitle = categoryTitle,
                createNewCategory = createNewCategory,
                tier = tier
            )
            res.fold(
                onSuccess = { pack ->
                    repository.importCurriculumPack(pack)
                    curriculumStatusFlow.value = false to
                        "Добавлено: «${pack.topic.titleRu}» (+${pack.questions.size} кейсов + раздел в Справке)"
                },
                onFailure = { err ->
                    curriculumStatusFlow.value = false to
                        "Ошибка: ${err.message ?: "Не удалось сгенерировать тему"}"
                }
            )
        }
    }

    fun importCurriculumFromJson(
        rawJson: String,
        fallbackCategoryId: String
    ) {
        if (rawJson.isBlank()) {
            curriculumStatusFlow.value = false to "Вставьте JSON-ответ от нейросети"
            return
        }
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) {
                engines.ai.parseCurriculumPackJson(
                    rawText = rawJson,
                    fallbackCategoryId = fallbackCategoryId,
                    sourceLabel = "JSON Import"
                )
            }
            res.fold(
                onSuccess = { pack ->
                    repository.importCurriculumPack(pack)
                    curriculumStatusFlow.value = false to
                        "Импортировано: «${pack.topic.titleRu}» (+${pack.questions.size} кейсов + Справка)"
                },
                onFailure = { err ->
                    curriculumStatusFlow.value = false to (err.message ?: "Некорректный JSON")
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
        activeSessionFlow.value = current.copy(
            activeTopologyGraph = engines.topology.moveNode(graph, nodeId, nx, ny)
        )
    }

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
        val initial = current.currentQuestion?.topologyGraph ?: return
        if (current.isRevealed || current.isFinished) return
        val relaid = engines.topology.autoLayout(initial)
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
                repository.recordAnswer(cached, true)
            } else {
                repository.recordAnswer(question, isCorrect)
            }
        }
    }

    fun nextQuestion() {
        val current = activeSessionFlow.value ?: return
        if (!current.isRevealed) return

        val nextIdx = current.currentIndex + 1
        if (nextIdx < current.questions.size) {
            val nextTopo = current.questions[nextIdx].topologyGraph?.let { engines.topology.autoLayout(it) }
            activeSessionFlow.value = current.copy(
                currentIndex = nextIdx,
                exactInputText = "",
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
            viewModelScope.launch {
                val xp = repository.completeSession(
                    mode = current.mode,
                    domainLabel = current.domainLabel,
                    correctCount = current.correctCount,
                    totalCount = current.questions.size,
                    maxCombo = current.maxCombo,
                    durationSec = elapsed,
                    difficulty = current.difficulty
                )
                activeSessionFlow.update {
                    it?.copy(
                        isFinished = true,
                        earnedXp = xp,
                        elapsedSec = elapsed
                    )
                }
                sessionFinishing = false
            }
        }
    }

    fun closeSession() {
        sessionFinishing = false
        activeSessionFlow.value = null
    }

    // ==================== LIVE NETWORK AI ====================

    fun saveAiConfig(config: AiConfig) {
        viewModelScope.launch {
            aiConfigStore.saveConfig(config)
            aiTestStatusFlow.value = false to null
        }
    }

    fun testAiConnection(config: AiConfig) {
        viewModelScope.launch {
            aiConfigStore.saveConfig(config)
            aiTestStatusFlow.value = true to "Проверяем подключение..."
            val result = engines.ai.testConnection(config)
            aiTestStatusFlow.value = false to result.fold(
                onSuccess = { msg -> "OK: $msg" },
                onFailure = { err -> "Ошибка: ${err.message ?: "Не удалось подключиться"}" }
            )
        }
    }

    fun startLiveSimulation(
        difficulty: QuizDifficulty = selectedDifficultyFlow.value,
        focusLabel: String = "Адаптивно по слабым местам"
    ) {
        val state = uiState.value
        val config = state.aiConfig
        if (!config.isConfigured) {
            liveSimFlow.value = LiveSimSessionState(
                difficulty = difficulty,
                focusLabel = focusLabel,
                isLoading = false,
                errorMessage = "Настройте API-ключ и модель во вкладке «Сеть AI» перед запуском симулятора."
            )
            return
        }

        val playerContext = buildPlayerProgressSummary(state)
        liveSimFlow.value = LiveSimSessionState(
            difficulty = difficulty,
            focusLabel = focusLabel,
            isLoading = true
        )

        viewModelScope.launch {
            val res = engines.ai.startIncidentSimulation(
                config = config,
                difficulty = difficulty,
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
                        difficulty = difficulty,
                        focusLabel = focusLabel,
                        incidentTitle = payload.incidentTitle,
                        alertSummary = payload.alertSummary,
                        topologyHops = payload.topologyHops,
                        topologyGraph = payload.topologyGraph,
                        suggestedCommands = payload.suggestedCommands,
                        logEntries = listOf(entry),
                        conversationHistory = listOf(
                            SimTurnMessage("user", "Сгенерируй инцидент для фокуса: $focusLabel"),
                            SimTurnMessage("model", payload.rawModelText)
                        ),
                        isLoading = false,
                        incidentResolved = payload.incidentResolved,
                        postMortemVerdict = payload.postMortemVerdict
                    )
                },
                onFailure = { err ->
                    liveSimFlow.update {
                        it?.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Ошибка запроса к нейросети"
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

        val state = uiState.value
        val config = state.aiConfig
        val playerContext = buildPlayerProgressSummary(state)

        liveSimFlow.update { it?.copy(isLoading = true, errorMessage = null) }

        viewModelScope.launch {
            val actionText = if (requestFinalPostMortem) {
                "Завершить тикет и выдать финальный разбор"
            } else {
                cleanCmd
            }
            val res = engines.ai.stepSimulation(
                config = config,
                difficulty = currentSim.difficulty,
                focusLabel = currentSim.focusLabel,
                playerContextSummary = playerContext,
                history = currentSim.conversationHistory,
                commandOrAction = actionText,
                requestFinalPostMortem = requestFinalPostMortem
            )

            res.fold(
                onSuccess = { payload ->
                    val newEntry = SimLogEntry(
                        id = System.currentTimeMillis(),
                        command = actionText,
                        output = payload.terminalOutput,
                        eventNote = payload.networkEventNote
                    )
                    val newlySolved = payload.incidentResolved && !currentSim.outcomeRecorded
                    val surrenderedUnsolved = !payload.incidentResolved && requestFinalPostMortem && !currentSim.outcomeRecorded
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
                                solvedCleanly = true
                            )
                            base
                        }
                        surrenderedUnsolved -> {
                            repository.awardSimulatorXp(
                                topicLabel = currentSim.focusLabel,
                                xpEarned = 0,
                                solvedCleanly = false
                            )
                            0
                        }
                        else -> currentSim.awardedXp
                    }

                    liveSimFlow.update { sim ->
                        sim?.copy(
                            incidentTitle = payload.incidentTitle,
                            alertSummary = payload.alertSummary.ifBlank { sim.alertSummary },
                            topologyHops = payload.topologyHops.ifEmpty { sim.topologyHops },
                            topologyGraph = payload.topologyGraph ?: sim.topologyGraph,
                            suggestedCommands = payload.suggestedCommands.ifEmpty { sim.suggestedCommands },
                            logEntries = sim.logEntries + newEntry,
                            conversationHistory = sim.conversationHistory + listOf(
                                SimTurnMessage("user", actionText),
                                SimTurnMessage("model", payload.rawModelText)
                            ),
                            isLoading = false,
                            incidentResolved = payload.incidentResolved || sim.incidentResolved,
                            outcomeRecorded = sim.outcomeRecorded || newlySolved || surrenderedUnsolved,
                            postMortemVerdict = payload.postMortemVerdict.ifBlank { sim.postMortemVerdict },
                            awardedXp = xpAwarded
                        )
                    }
                },
                onFailure = { err ->
                    liveSimFlow.update {
                        it?.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Ошибка выполнения команды в Живой сети"
                        )
                    }
                }
            )
        }
    }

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
        liveSimFlow.value = null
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

    fun clearStudioStatus() {
        studioStateFlow.update { it.copy(statusMessage = null) }
    }

    fun generateStudioTopologyWithAi(prompt: String) {
        val clean = prompt.trim()
        if (clean.isEmpty()) return
        val config = uiState.value.aiConfig
        studioStateFlow.update { it.copy(isGenerating = true, statusMessage = "Модель строит 2D-топологию...") }
        viewModelScope.launch {
            val res = engines.ai.generateTopologyGraph(config, clean)
            res.fold(
                onSuccess = { graph ->
                    studioStateFlow.update {
                        it.copy(
                            graph = graph,
                            selectedNodeId = graph.nodes.firstOrNull()?.id,
                            isGenerating = false,
                            statusMessage = "Топология «${graph.title}» нарисована (${graph.nodes.size} узлов)"
                        )
                    }
                },
                onFailure = { err ->
                    studioStateFlow.update {
                        it.copy(
                            isGenerating = false,
                            statusMessage = "Ошибка: ${err.message ?: "Не удалось сгенерировать топологию"}"
                        )
                    }
                }
            )
        }
    }

    fun importStudioTopologyJson(rawJson: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) {
                engines.topology.fromJson(rawJson, fallbackTitle = "Импорт AI")
            }
            res.fold(
                onSuccess = { graph ->
                    studioStateFlow.update {
                        it.copy(
                            graph = graph,
                            selectedNodeId = graph.nodes.firstOrNull()?.id,
                            statusMessage = "Загружена схема «${graph.title}» (${graph.nodes.size} узлов, ${graph.links.size} линков)"
                        )
                    }
                },
                onFailure = { err ->
                    studioStateFlow.update {
                        it.copy(statusMessage = "Ошибка: ${err.message ?: "Неверный JSON"}")
                    }
                }
            )
        }
    }

    fun saveStudioTopology(graph: TopologyGraph) {
        viewModelScope.launch {
            val withId = if (graph.id == "studio_default") {
                graph.copy(id = "topo_${java.util.UUID.randomUUID().toString().take(8)}")
            } else {
                graph
            }
            repository.saveTopology(withId, sourceLabel = "Игрок / Студия")
            studioStateFlow.update {
                it.copy(
                    graph = withId,
                    statusMessage = "Топология «${withId.title}» сохранена в библиотеку"
                )
            }
        }
    }

    fun loadSavedTopology(entity: SavedTopologyEntity) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) {
                engines.topology.fromJson(entity.graphJson, fallbackTitle = entity.title)
            }
            res.fold(
                onSuccess = { graph ->
                    studioStateFlow.update {
                        it.copy(
                            graph = graph,
                            selectedNodeId = graph.nodes.firstOrNull()?.id,
                            statusMessage = "Открыта сохранённая схема «${graph.title}»"
                        )
                    }
                },
                onFailure = { err ->
                    studioStateFlow.update { it.copy(statusMessage = "Ошибка: ${err.message}") }
                }
            )
        }
    }

    fun deleteSavedTopology(id: String) {
        viewModelScope.launch {
            repository.deleteSavedTopology(id)
            studioStateFlow.update { it.copy(statusMessage = "Топология удалена") }
        }
    }

    private fun buildPlayerProgressSummary(state: NetOpsUiState): String {
        val strong = state.topicMastery.filter { it.health == TopicHealth.STRONG }.joinToString { it.topic.shortLabel }
        val weak = state.topicMastery.filter { it.health == TopicHealth.WEAK || it.health == TopicHealth.REVIEW_DUE }
            .joinToString { "${it.topic.shortLabel}(${it.accuracyPercent}%)" }
        val unexplored = state.topicMastery.filter { it.health == TopicHealth.UNEXPLORED }
            .take(4)
            .joinToString { it.topic.shortLabel }

        return "Ранг: ${state.rank.titleRu}, XP: ${state.profile.xp}; " +
            "Сильные темы: ${strong.ifBlank { "пока нет" }}; " +
            "Слабые/повтор: ${weak.ifBlank { "нет" }}; " +
            "Новые: ${unexplored.ifBlank { "нет" }}"
    }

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

    fun openProfile() {
        isProfileOpenFlow.value = true
    }

    fun closeProfile() {
        isProfileOpenFlow.value = false
    }

    // ==================== MANUAL HARDWARE ANATOMY EMBEDS (AI) ====================

    fun generateArticleAnatomyWithAi(
        article: ManualArticle,
        archType: DeviceArchitectureType,
        customInstruction: String = ""
    ) {
        val config = uiState.value.aiConfig
        if (!config.isConfigured) {
            articleAnatomyFlow.value = null to "Сначала настройте API-ключ и модель во вкладке «Сеть AI»."
            return
        }
        articleAnatomyFlow.value = article.id to null
        viewModelScope.launch {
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
                },
                onFailure = { err ->
                    articleAnatomyFlow.value = null to (err.message ?: "Не удалось сгенерировать схему ASIC/CPU")
                }
            )
        }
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
        viewModelScope.launch {
            repository.saveManualArticle(article)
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
        val config = uiState.value.aiConfig
        if (!config.isConfigured) {
            articleEditorFlow.update {
                it.copy(isAiGenerating = false, aiError = "Настройте API-ключ и модель во вкладке «Сеть AI».")
            }
            return
        }
        articleEditorFlow.update { it.copy(isAiGenerating = true, aiError = null) }
        viewModelScope.launch {
            val res = engines.ai.generateOrEditManualArticle(
                config = config,
                instructionPrompt = instructionPrompt,
                existingArticle = existingArticle,
                targetSection = targetSection,
                domain = domain,
                categoryId = categoryId,
                includeAnatomyEmbed = includeAnatomyEmbed
            )
            res.fold(
                onSuccess = { draft ->
                    articleEditorFlow.update {
                        it.copy(isAiGenerating = false, aiError = null, aiDraft = draft)
                    }
                },
                onFailure = { err ->
                    articleEditorFlow.update {
                        it.copy(isAiGenerating = false, aiError = err.message ?: "Ошибка AI-генератора статей")
                    }
                }
            )
        }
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
        quizEditorFlow.update { it.copy(isOpen = false, isAiGenerating = false, aiError = null, aiDraft = null) }
    }

    fun saveEditedQuestion(question: ChallengeQuestion) {
        viewModelScope.launch {
            repository.saveEditedQuestion(question)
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
        val config = uiState.value.aiConfig
        if (!config.isConfigured) {
            quizEditorFlow.update {
                it.copy(isAiGenerating = false, aiError = "Настройте API-ключ и модель во вкладке «Сеть AI».")
            }
            return
        }
        quizEditorFlow.update { it.copy(isAiGenerating = true, aiError = null) }
        viewModelScope.launch {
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
                    quizEditorFlow.update {
                        it.copy(isAiGenerating = false, aiError = null, aiDraft = draft)
                    }
                },
                onFailure = { err ->
                    quizEditorFlow.update {
                        it.copy(isAiGenerating = false, aiError = err.message ?: "Ошибка AI-редактора квиза")
                    }
                }
            )
        }
    }

    fun clearQuizEditorAiDraft() {
        quizEditorFlow.update { it.copy(aiDraft = null) }
    }

    fun clearQuizEditorAiError() {
        quizEditorFlow.update { it.copy(aiError = null) }
    }
}

private data class CustomCurriculumInputs(
    val categories: List<CustomCategoryEntity>,
    val topics: List<CustomTopicEntity>,
    val questions: List<CustomQuestionEntity>,
    val articles: List<CustomArticleEntity>,
    val labItems: List<CustomLabItemEntity>
)

private data class MergedContent(
    val categories: List<CategoryInfo>,
    val topics: List<com.example.model.TopicNode>,
    val questions: List<ChallengeQuestion>,
    val articles: List<ManualArticle>,
    val protocols: List<ProtocolBlueprint>,
    val anatomyArchitectures: List<DeviceArchitectureSpec>,
    val hiddenQuestionIds: Set<String>,
    val hiddenArticleIds: Set<String>,
    val hiddenTopicIds: Set<String>,
    val hiddenCategoryIds: Set<String>,
    val hiddenProtocolIds: Set<String>,
    val hiddenAnatomyScenarioIds: Set<String>,
    val persistedQuestionIds: Set<String>,
    val customQuestionsCount: Int,
    val aiCachedQuestionsCount: Int
)

private data class ComputedCurriculumBundle(
    val profile: EngineerProfileEntity,
    val rank: EngineerRank,
    val categories: List<CategoryInfo>,
    val domainMastery: List<DomainMastery>,
    val topicMastery: List<TopicMasteryState>,
    val manualArticles: List<ManualArticle>,
    val allEditableQuestions: List<ChallengeQuestion>,
    val hiddenBuiltInQuestionIds: Set<String>,
    val hiddenBuiltInArticleIds: Set<String>,
    val hiddenBuiltInTopicIds: Set<String>,
    val hiddenBuiltInCategoryIds: Set<String>,
    val protocols: List<ProtocolBlueprint>,
    val hiddenBuiltInProtocolIds: Set<String>,
    val anatomyArchitectures: List<DeviceArchitectureSpec>,
    val hiddenBuiltInAnatomyScenarioIds: Set<String>,
    val persistedQuestionIds: Set<String>,
    val customQuestionsCount: Int,
    val aiCachedQuestionsCount: Int,
    val strongTopicsCount: Int,
    val weakTopicsCount: Int,
    val reviewDueCount: Int,
    val bookmarkedQuestionIds: Set<String>,
    val dueReviewCount: Int,
    val dailyCompletedToday: Boolean,
    val competencyProfile: CompetencyProfile
)

private data class CalcBundle(
    val ip: String,
    val prefix: Int,
    val result: SubnetCalculation
)

private data class AuxStorageBundle(
    val sessions: List<SessionHistoryEntity>,
    val notes: List<EngineerNoteEntity>,
    val savedTopologies: List<SavedTopologyEntity>,
    val aiConfig: AiConfig,
    val appearance: UiAppearancePrefs,
    val aiCachePrefs: AiCachePrefs
)

private data class ArticleEditorBundle(
    val isAiGenerating: Boolean = false,
    val aiError: String? = null,
    val aiDraft: ManualArticle? = null
)

private data class QuizEditorBundle(
    val isOpen: Boolean = false,
    val isAiGenerating: Boolean = false,
    val aiError: String? = null,
    val aiDraft: ChallengeQuestion? = null
)

private data class StudioBundle(
    val isOpen: Boolean = false,
    val graph: TopologyGraph = defaultStudioTopology(),
    val selectedNodeId: String? = null,
    val isGenerating: Boolean = false,
    val statusMessage: String? = null
)

private data class StudioAndEditorsBundle(
    val studio: StudioBundle,
    val articleAnatomyStatus: Pair<String?, String?>,
    val quizEditor: QuizEditorBundle,
    val articleEditor: ArticleEditorBundle
)

private data class AiAndStudioBundle(
    val aiTest: Pair<Boolean, String?>,
    val curriculumStatus: Pair<Boolean, String?>,
    val aiQuizStatus: Pair<Boolean, String?>,
    val topologyMissionStatus: Pair<Boolean, String?>,
    val studio: StudioBundle,
    val articleAnatomyStatus: Pair<String?, String?>,
    val quizEditor: QuizEditorBundle,
    val articleEditor: ArticleEditorBundle
)

private data class OverlayFlagsBundle(
    val packetLabProtocolId: String?,
    val focusedManualTopicId: String?,
    val focusedManualSection: ManualSection?,
    val isProfileOpen: Boolean,
    val deviceAnatomyType: DeviceArchitectureType?
)

private data class ControlsBundle(
    val session: ActiveSessionState?,
    val liveSim: LiveSimSessionState?,
    val difficulty: QuizDifficulty,
    val aiStudio: AiAndStudioBundle,
    val flags: OverlayFlagsBundle
)

class NetOpsViewModelFactory(
    private val repository: NetOpsRepository,
    private val aiConfigStore: AiConfigStore,
    private val engines: NetOpsEngines = NetOpsEngines()
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(NetOpsViewModel::class.java)) {
            return NetOpsViewModel(repository, aiConfigStore, engines) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
