package com.warfarellen.netops.arena.ui.usage

import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiBalance
import com.warfarellen.netops.arena.data.ai.AiCall
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiPrice
import com.warfarellen.netops.arena.data.ai.AiPrices
import com.warfarellen.netops.arena.data.ai.LiveNetworkSimulatorClient
import com.warfarellen.netops.arena.data.ai.service
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.ui.components.AiRatings
import com.warfarellen.netops.arena.ui.text.AiErrorText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** One key of the player and the money behind it. */
data class KeyBalance(
    /** The name of the service, or its host. */
    val title: String,
    /** The saved models that use the key. */
    val models: List<String>,
    val state: State
) {
    sealed interface State {
        data object Loading : State
        data class Known(val balance: AiBalance) : State
        data class Failed(val message: String) : State

        /** The service does not tell the balance to an ordinary key. */
        data object NotOffered : State
    }
}

/** Writes every request to a model to the log and prepares the page with the spending. */
@OptIn(ExperimentalCoroutinesApi::class)
class AiUsageController(
    private val scope: CoroutineScope,
    private val repository: NetOpsRepository,
    private val store: AiConfigStore,
    private val llm: LiveNetworkSimulatorClient,
    private val config: () -> AiConfig
) {
    init {
        // Background generation outlives this object: the function must not hold more than the storage.
        llm.onCall = recorder(repository, store)
    }

    private val periodFlow = MutableStateFlow(AiUsagePeriod.MONTH)
    val period: StateFlow<AiUsagePeriod> = periodFlow

    /** Null while the log is being read. */
    val report: StateFlow<AiUsageReport?> = combine(
        periodFlow.flatMapLatest { repository.aiCallsSince(it.startMillis(System.currentTimeMillis())) }, store.pricesFlow, repository.aiRatings
    ) { calls, prices, ratings -> AiUsageReport.of(calls, prices, ratings.associate { it.runId to it.score }) }
        .conflate()
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** The ratings and what they are about, for the pages with the results. */
    val ratings: StateFlow<AiRatings> = combine(repository.aiRatings, repository.aiResults) { scores, results ->
        AiRatings(scores.associate { it.runId to it.score }, results.associate { it.itemId to it.runId }, ::rate)
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.WhileSubscribed(5_000), AiRatings(onRate = ::rate))

    fun rate(runId: String, score: Int) { scope.launch { repository.rateAiRun(runId, score) } }

    private val balancesFlow = MutableStateFlow<List<KeyBalance>>(emptyList())
    val balances: StateFlow<List<KeyBalance>> = balancesFlow
    private var balanceJob: Job? = null

    fun setPeriod(period: AiUsagePeriod) { periodFlow.value = period }

    fun refreshBalances() {
        val current = config()
        val keys = current.models.list.filter { it.isConfigured }.groupBy { it.endpoint to it.apiKey.trim() }.values.toList()
        balancesFlow.value = keys.map { models ->
            val first = models.first()
            KeyBalance(
                title = first.service?.titleRu ?: first.baseUrl.substringAfter("://").substringBefore('/'),
                models = models.map { it.modelName }.distinct(),
                state = if (AiBalance.path(first.service) == null) KeyBalance.State.NotOffered else KeyBalance.State.Loading
            )
        }
        balanceJob?.cancel()
        balanceJob = scope.launch {
            keys.forEachIndexed { i, models ->
                if (AiBalance.path(models.first().service) != null) launch { ask(i, current, models.first()) }
            }
        }
    }

    private suspend fun ask(index: Int, config: AiConfig, model: AiModel) {
        val state = llm.balance(config.with(model)).fold(
            onSuccess = { KeyBalance.State.Known(it) },
            onFailure = { KeyBalance.State.Failed(AiErrorText.of(it)) }
        )
        balancesFlow.update { list -> list.mapIndexed { i, b -> if (i == index) b.copy(state = state) else b } }
    }

    /** null returns the price the app knows. Requests that had no cost so far get it now. */
    fun setPrice(host: String, model: String, price: AiPrice?) {
        scope.launch {
            store.setPrice(host, model, price)
            if (price != null) repository.priceAiCalls(host, model, price)
        }
    }

    fun clearLog() { scope.launch { repository.clearAiCalls() } }

    companion object {
        fun recorder(repository: NetOpsRepository, store: AiConfigStore): suspend (AiCall) -> Unit = { call ->
            val usage = call.usage
            val price = store.pricesFlow.first()[call.host, call.model] ?: AiPrices.at(call.host, call.model, call.startedAtMillis)
            repository.logAiCall(
                AiCallEntity(
                    runId = call.run?.id ?: UUID.randomUUID().toString(),
                    title = call.run?.title.orEmpty(),
                    activity = call.activity?.name.orEmpty(),
                    host = call.host,
                    model = call.model,
                    startedAtMillis = call.startedAtMillis,
                    durationMs = call.durationMs,
                    isCounted = usage != null,
                    inputTokens = usage?.input ?: 0,
                    cachedTokens = usage?.cached ?: 0,
                    outputTokens = usage?.output ?: 0,
                    reasoningTokens = usage?.reasoning ?: 0,
                    costUsd = usage?.let { it.costUsd ?: price?.cost(it) },
                    isCostReported = usage?.costUsd != null,
                    isStopped = call.isStopped,
                    error = if (call.isStopped) "" else call.error?.let(AiErrorText::of).orEmpty(),
                    characters = usage?.characters ?: 0
                )
            )
        }
    }
}
