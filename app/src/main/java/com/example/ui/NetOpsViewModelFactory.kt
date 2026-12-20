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
