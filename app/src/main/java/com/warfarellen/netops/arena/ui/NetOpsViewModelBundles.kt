package com.warfarellen.netops.arena.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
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
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.CompetencyProfile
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

// Intermediate flow-combine bundles used by NetOpsViewModel to build NetOpsUiState.

internal data class CustomCurriculumInputs(
    val categories: List<CustomCategoryEntity>,
    val topics: List<CustomTopicEntity>,
    val questions: List<CustomQuestionEntity>,
    val articles: List<CustomArticleEntity>,
    val labItems: List<CustomLabItemEntity>
)

internal data class MergedContent(
    val categories: List<CategoryInfo>,
    val topics: List<com.warfarellen.netops.arena.model.TopicNode>,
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

internal data class ComputedCurriculumBundle(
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
    val unresolvedMistakeIds: List<String> = emptyList(),
    val dailyCompletedToday: Boolean,
    val competencyProfile: CompetencyProfile
)

internal data class CalcBundle(
    val ip: String,
    val prefix: Int,
    val result: SubnetCalculation
)

internal data class AuxStorageBundle(
    val sessions: List<SessionHistoryEntity>,
    val notes: List<EngineerNoteEntity>,
    val savedTopologies: List<SavedTopologyEntity>,
    val aiConfig: AiConfig,
    val appearance: UiAppearancePrefs,
    val aiCachePrefs: AiCachePrefs
)

internal data class ArticleEditorBundle(
    val isAiGenerating: Boolean = false,
    val aiError: String? = null,
    val aiDraft: ManualArticle? = null
)

internal data class QuizEditorBundle(
    val isOpen: Boolean = false,
    val isAiGenerating: Boolean = false,
    val aiError: String? = null,
    val aiDraft: ChallengeQuestion? = null
)

internal data class StudioBundle(
    val isOpen: Boolean = false,
    val graph: TopologyGraph = defaultStudioTopology(),
    val selectedNodeId: String? = null,
    val isGenerating: Boolean = false,
    val statusMessage: String? = null,
    /** Scheme replaced by the last AI generation, import or load, kept for "undo". */
    val replacedGraph: TopologyGraph? = null
)

internal data class StudioAndEditorsBundle(
    val studio: StudioBundle,
    val articleAnatomyStatus: Pair<String?, String?>,
    val quizEditor: QuizEditorBundle,
    val articleEditor: ArticleEditorBundle
)

internal data class AiAndStudioBundle(
    val aiTest: Pair<Boolean, String?>,
    val curriculumStatus: Pair<Boolean, String?>,
    val aiQuizStatus: Pair<Boolean, String?>,
    val topologyMissionStatus: Pair<Boolean, String?>,
    val studio: StudioBundle,
    val articleAnatomyStatus: Pair<String?, String?>,
    val quizEditor: QuizEditorBundle,
    val articleEditor: ArticleEditorBundle
)

internal data class OverlayFlagsBundle(
    val packetLabProtocolId: String?,
    val focusedManualTopicId: String?,
    val focusedManualSection: ManualSection?,
    val isProfileOpen: Boolean,
    val deviceAnatomyType: DeviceArchitectureType?
)

internal data class ControlsBundle(
    val session: ActiveSessionState?,
    val liveSim: LiveSimSessionState?,
    val difficulty: QuizDifficulty,
    val aiStudio: AiAndStudioBundle,
    val flags: OverlayFlagsBundle
)
