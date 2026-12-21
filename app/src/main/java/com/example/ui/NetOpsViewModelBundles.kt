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
