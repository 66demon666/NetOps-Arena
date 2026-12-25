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

class NetOpsViewModelFactory(
    private val repository: NetOpsRepository,
    private val aiConfigStore: AiConfigStore,
    private val engines: NetOpsEngines = NetOpsEngines(),
    private val background: AiBackground = AiBackground(),
    private val layouts: com.warfarellen.netops.arena.data.local.TopologyLayoutStore = com.warfarellen.netops.arena.data.local.TopologyLayoutStore(),
    private val voices: com.warfarellen.netops.arena.podcast.VoiceLibrary? = null
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(NetOpsViewModel::class.java)) {
            return NetOpsViewModel(repository, aiConfigStore, engines, background, layouts, voices) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
