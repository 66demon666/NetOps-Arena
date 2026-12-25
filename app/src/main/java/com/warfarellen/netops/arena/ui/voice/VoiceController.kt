package com.warfarellen.netops.arena.ui.voice

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.voice.DriveAccess
import com.warfarellen.netops.arena.data.ai.voice.DriveCode
import com.warfarellen.netops.arena.data.ai.voice.DriveErrorKind
import com.warfarellen.netops.arena.data.ai.voice.DriveException
import com.warfarellen.netops.arena.data.ai.voice.DriveSpace
import com.warfarellen.netops.arena.data.ai.voice.VoiceCatalog
import com.warfarellen.netops.arena.data.ai.voice.VoiceModel
import com.warfarellen.netops.arena.data.ai.voice.VoiceSettings
import com.warfarellen.netops.arena.data.ai.voice.VoiceStorage
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.podcast.MediaPartPlayer
import com.warfarellen.netops.arena.podcast.PartPlayer
import com.warfarellen.netops.arena.podcast.PodcastController
import com.warfarellen.netops.arena.podcast.PodcastEpisode
import com.warfarellen.netops.arena.podcast.QueueProgress
import com.warfarellen.netops.arena.podcast.VoiceLibrary
import com.warfarellen.netops.arena.ui.text.AiErrorText
import com.warfarellen.netops.arena.ui.text.AppText
import com.warfarellen.netops.arena.ui.usage.AiUsageController
import com.warfarellen.netops.arena.ui.usage.AiUsagePeriod
import com.warfarellen.netops.arena.ui.usage.AiUsageTotals
import com.warfarellen.netops.arena.ui.usage.KeyBalance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What a service offers for the voice being edited. [forVoice]: whom the answer is about. */
data class CatalogUi(val forVoice: VoiceModel? = null, val isLoading: Boolean = false, val catalog: VoiceCatalog = VoiceCatalog(), val error: String? = null) {
    /** Another key, address or model may offer other voices. */
    fun fits(voice: VoiceModel) = forVoice != null && forVoice.endpoint == voice.endpoint && forVoice.apiKey == voice.apiKey &&
        (forVoice.modelName == voice.modelName || catalog.voices.isEmpty())
}

/** Listening to a sample. [voice]: whose one. */
data class PreviewUi(val voice: VoiceModel? = null, val isLoading: Boolean = false, val isPlaying: Boolean = false, val error: String? = null)

/** What reading aloud has taken, from the app's own log. */
data class VoiceCounters(val today: AiUsageTotals, val month: AiUsageTotals, /** By [VoiceLibrary.limitKey]. */ val requestsToday: Map<String, Int>) {
    companion object {
        fun of(calls: List<AiCallEntity>, todayFrom: Long): VoiceCounters {
            val own = calls.filter { it.activity == AiActivity.VOICE.name }
            val today = own.filter { it.startedAtMillis >= todayFrom }
            return VoiceCounters(AiUsageTotals.of(today), AiUsageTotals.of(own), today.groupingBy { "${it.host}|${it.model}" }.eachCount())
        }
    }
}

data class DriveSignInUi(val isBusy: Boolean = false, val code: DriveCode? = null, val error: DriveErrorKind? = null, val space: DriveSpace? = null)

/** The section "Озвучивание": voices, recordings and what they cost. */
class VoiceController(
    private val scope: CoroutineScope,
    val library: VoiceLibrary,
    private val store: AiConfigStore,
    private val repository: NetOpsRepository,
    private val player: PartPlayer = MediaPartPlayer(PodcastController::speechAttributes)
) {
    init {
        library.client.onCall = AiUsageController.recorder(repository, store)
        PodcastController.library = library
    }

    val settings: StateFlow<VoiceSettings?> = library.settings.stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** For the player: what of its queue is recorded already. */
    val queueProgress: StateFlow<QueueProgress> =
        library.progressOf(PodcastController.state.map { it.queue }).stateIn(scope, SharingStarted.WhileSubscribed(5_000), QueueProgress())

    val counters: Flow<VoiceCounters> = flow {
        val now = System.currentTimeMillis()
        val today = AiUsagePeriod.TODAY.startMillis(now)
        emitAll(repository.aiCallsSince(AiUsagePeriod.MONTH.startMillis(now)).map { VoiceCounters.of(it, today) })
    }.flowOn(Dispatchers.Default)

    private val catalogFlow = MutableStateFlow(CatalogUi())
    val catalog: StateFlow<CatalogUi> = catalogFlow
    private var catalogJob: Job? = null

    private val previewFlow = MutableStateFlow(PreviewUi())
    val preview: StateFlow<PreviewUi> = previewFlow
    private var previewJob: Job? = null

    private val balancesFlow = MutableStateFlow<List<KeyBalance>>(emptyList())
    val balances: StateFlow<List<KeyBalance>> = balancesFlow
    private var balanceJob: Job? = null

    private val signInFlow = MutableStateFlow(DriveSignInUi())
    val signIn: StateFlow<DriveSignInUi> = signInFlow
    private var signInJob: Job? = null

    private fun edit(change: (VoiceSettings) -> VoiceSettings) { scope.launch { store.editVoice(change) } }

    fun save(voice: VoiceModel) = edit { it.save(voice.copy(apiKey = voice.apiKey.trim(), modelName = voice.modelName.trim(), voice = voice.voice.trim(), baseUrl = voice.baseUrl.trim())) }
    fun remove(id: String) = edit { it.remove(id) }
    fun choose(id: String?) = edit { it.choose(id) }
    fun usePhoneOnFailure(isOn: Boolean) = edit { it.copy(usePhoneOnFailure = isOn) }
    fun setLimit(mb: Int) { scope.launch { library.setLimit(mb) } }
    fun delete(keys: Set<String>) { scope.launch { library.delete(keys) } }

    fun loadCatalog(voice: VoiceModel) {
        catalogJob?.cancel()
        catalogFlow.value = CatalogUi(voice, isLoading = true)
        catalogJob = scope.launch {
            catalogFlow.value = library.client.catalog(voice).fold({ CatalogUi(voice, catalog = it) }, { CatalogUi(voice, error = AiErrorText.withDetails(it)) })
        }
    }

    /** Reads a sample with [voice]; it is also the check of the key. A second tap stops it. */
    fun listen(voice: VoiceModel) {
        val wasOn = previewFlow.value.let { it.voice == voice && (it.isPlaying || it.isLoading) }
        stopPreview()
        if (wasOn) return
        if (voice.baseUrl.trim().startsWith("http://", ignoreCase = true)) {
            previewFlow.value = PreviewUi(voice, error = AppText.get(R.string.ai_http_not_allowed))
            return
        }
        PodcastController.pause()
        previewFlow.value = PreviewUi(voice, isLoading = true)
        previewJob = scope.launch {
            val title = AppText.get(R.string.voice_sample_title)
            val sample = PodcastEpisode("sample", "", title, title, listOf(AppText.get(R.string.voice_sample)), isCourseStep = false)
            library.file(sample, 0, voice).fold(
                onSuccess = { file ->
                    previewFlow.value = PreviewUi(voice, isPlaying = true)
                    player.play(file, 1f, onStart = {}) { isPlayed ->
                        previewFlow.value = PreviewUi(voice, error = if (isPlayed) null else AppText.get(R.string.voice_not_playable))
                    }
                },
                onFailure = { previewFlow.value = PreviewUi(voice, error = AiErrorText.withDetails(it)) }
            )
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        player.stop()
        previewFlow.value = PreviewUi()
    }

    /** Services that do not tell the balance are listed too, so that its absence is explained. */
    fun refreshBalances(voices: List<VoiceModel>) {
        val keys = voices.filter { it.isConfigured && it.apiKey.isNotBlank() }.groupBy { it.endpoint to it.apiKey }.values.toList()
        balancesFlow.value = keys.map { same ->
            val first = same.first()
            KeyBalance(first.service?.titleRu ?: first.host, same.map { it.modelName }.distinct(), KeyBalance.State.Loading)
        }
        balanceJob?.cancel()
        balanceJob = scope.launch {
            keys.forEachIndexed { i, same ->
                launch {
                    val state = library.client.balance(same.first())
                        ?.fold({ KeyBalance.State.Known(it) }, { KeyBalance.State.Failed(AiErrorText.of(it)) }) ?: KeyBalance.State.NotOffered
                    balancesFlow.update { list -> list.mapIndexed { at, b -> if (at == i) b.copy(state = state) else b } }
                }
            }
        }
    }

    // ---------------- Google Drive ----------------

    fun openRecordings(settings: VoiceSettings) {
        scope.launch { library.check() }
        if (settings.drive?.isSignedIn == true) refreshDrive()
    }

    fun refreshDrive() {
        scope.launch { library.sync(isFull = true) }
        scope.launch {
            val access = settings.value?.drive?.takeIf { it.isSignedIn } ?: return@launch
            try {
                val space = library.drive.space(access)
                signInFlow.update { it.copy(space = space) }
            } catch (_: DriveException) {
                // The sync above has the same trouble and shows it.
            }
        }
    }

    fun setStorage(storage: VoiceStorage) {
        scope.launch {
            store.editVoice { it.copy(storage = storage) }
            if (storage == VoiceStorage.DRIVE) library.sync(isFull = false)
        }
    }

    /** Shows a code to enter on the page of Google and waits until the player has done it. */
    fun signIn(clientId: String, clientSecret: String) {
        signInJob?.cancel()
        signInFlow.value = DriveSignInUi(isBusy = true)
        signInJob = scope.launch {
            try {
                // The client is remembered, so that a failed sign-in does not mean typing it again.
                store.saveDrive(DriveAccess(clientId.trim(), clientSecret.trim()))
                val code = library.drive.startSignIn(clientId)
                signInFlow.value = DriveSignInUi(isBusy = true, code = code)
                val until = System.currentTimeMillis() + code.expiresInSec * 1000L
                while (System.currentTimeMillis() < until) {
                    delay(code.intervalSec.coerceAtLeast(1) * 1000L + 500)
                    val access = try {
                        library.drive.checkSignIn(clientId, clientSecret, code)
                    } catch (e: DriveException) {
                        // The browser is in front, and the phone may switch networks meanwhile.
                        if (e.kind == DriveErrorKind.NO_NETWORK) null else throw e
                    } ?: continue
                    store.saveDrive(access)
                    store.editVoice { it.copy(storage = VoiceStorage.DRIVE) }
                    signInFlow.value = DriveSignInUi()
                    library.sync(isFull = true)
                    signInFlow.update { it.copy(space = library.drive.space(access)) }
                    return@launch
                }
                signInFlow.value = DriveSignInUi(error = DriveErrorKind.EXPIRED)
            } catch (e: DriveException) {
                signInFlow.value = DriveSignInUi(error = e.kind)
            }
        }
    }

    fun cancelSignIn() {
        signInJob?.cancel()
        signInFlow.value = DriveSignInUi()
    }

    fun signOut() {
        cancelSignIn()
        scope.launch { library.signOut() }
    }
}
