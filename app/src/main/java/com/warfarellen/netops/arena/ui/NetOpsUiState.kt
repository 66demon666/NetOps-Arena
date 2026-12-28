package com.warfarellen.netops.arena.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiCacheMode
import com.warfarellen.netops.arena.data.ai.AiCachePrefs
import com.warfarellen.netops.arena.data.ai.AiConfig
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
import com.warfarellen.netops.arena.data.local.SessionHistoryEntity
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.anatomy.AnatomyJsonCodec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureSpec
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.engine.anatomy.PacketTraversalScenario
import com.warfarellen.netops.arena.model.AppText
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
    val examLevel: com.warfarellen.netops.arena.model.EngineerLevel? = null,
    val examPassed: Boolean? = null,
    /** Set when the session checks a course step ("articleId#i" or "topicId#final"). */
    val courseStepKey: String? = null,
    val courseTopicId: String? = null,
    /** The check is neither passed nor skipped yet, so it can be skipped while it is running. */
    val canSkipCheck: Boolean = false,
    val coursePassed: Boolean? = null,
    /** A half of the XP was given earlier, when the check was skipped. */
    val isSkipXpDeducted: Boolean = false,
    /** Shown above the last step when saving the result failed; "Finish" can be pressed again. */
    val finishError: String? = null,
    /** Shown above the first task when the chosen share of AI tasks could not be kept. */
    val sourceNote: String? = null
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
    val incidentTitle: String = AppText.get(R.string.code_starting_the_lab),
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
    val startedAtMillis: Long = System.currentTimeMillis(),
    /** Names the incident in the archive and all its requests in the log of generations. */
    val id: String = java.util.UUID.randomUUID().toString()
)

@Immutable
data class NetOpsUiState(
    /** False until the content and the saved progress are read; the values below are placeholders till then. */
    val isLoaded: Boolean = false,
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
    val allEditableQuestions: List<ChallengeQuestion> = emptyList(),
    val hiddenBuiltInQuestionIds: Set<String> = emptySet(),
    val hiddenBuiltInArticleIds: Set<String> = emptySet(),
    val deletedTopics: List<DeletedTopic> = emptyList(),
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
    title = AppText.get(R.string.code_data_center_diagram_sandbox),
    description = AppText.get(R.string.code_an_interactive_2d_topology_with),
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

/** A topic that the player deleted and can bring back in the study plan. */
@Immutable
data class DeletedTopic(val id: String, val title: String, val categoryTitle: String)
