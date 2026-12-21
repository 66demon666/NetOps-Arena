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

// UI state models exposed by NetOpsViewModel (split out of NetOpsViewModel.kt).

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
    /** The player opened the answer-format hint of the current task: a correct answer raises the rating less. */
    val hintUsed: Boolean = false,
    val lastAnswerCorrect: Boolean = false,
    val isRevealed: Boolean = false,
    val correctCount: Int = 0,
    val currentCombo: Int = 0,
    val maxCombo: Int = 0,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val isFinished: Boolean = false,
    val earnedXp: Int = 0,
    val elapsedSec: Int = 0,
    /** Set when the session is a level exam; result decides certification. */
    val examLevel: com.example.model.EngineerLevel? = null,
    val examPassed: Boolean? = null,
    /** Set when the session checks a course step ("articleId#i" or "topicId#final"). */
    val courseStepKey: String? = null,
    val courseTopicId: String? = null,
    val coursePassed: Boolean? = null,
    /** Shown above the last step when saving the result failed; "Finish" can be pressed again. */
    val finishError: String? = null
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
    val awardedXp: Int = 0,
    /** Graph as the model last described it: player edits since then are sent with the next command. */
    val aiTopologyGraph: TopologyGraph? = null,
    val startedAtMillis: Long = System.currentTimeMillis()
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
    /** Questions whose last answer was wrong (most recently stored first is not tracked; order is arbitrary). */
    val unresolvedMistakeIds: List<String> = emptyList(),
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
    val canUndoStudioReplace: Boolean = false,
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

internal fun defaultStudioTopology(): TopologyGraph = TopologyGraph(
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
