package com.warfarellen.netops.arena.podcast

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.content.ContextCompat
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.data.ai.AiErrorKind
import com.warfarellen.netops.arena.data.ai.AiException
import com.warfarellen.netops.arena.data.ai.voice.VoiceModel
import com.warfarellen.netops.arena.ui.text.AiErrorText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/**
 * Reads theory aloud: with the speech engine chosen in the phone's settings, or with a neural voice from the settings of
 * the app, whose recordings come from [library]. One instance per process: the screen, the media notification and the headset buttons drive the same queue.
 * Call it on the main thread.
 */
object PodcastController {

    enum class Voice {
        INITIALISING,
        READY,
        /** The engine reports no Russian. It is still used: some engines do not report their languages properly. */
        NO_VOICE_FOR_LANGUAGE,
        NO_ENGINE,
        /** The engine started but could not voice the text. */
        FAILED
    }

    enum class Source { PHONE, NEURAL }

    data class State(
        val queue: List<PodcastEpisode> = emptyList(),
        val index: Int = 0,
        val part: Int = 0,
        val isPlaying: Boolean = false,
        /** Playing was asked for, but the engine has not made a sound yet. */
        val isPreparing: Boolean = false,
        /** Relative to the speech rate set in the phone's settings. */
        val speed: Float = 1f,
        val voice: Voice = Voice.INITIALISING,
        /** Name of the engine from the phone's settings. */
        val engineLabel: String = "",
        val source: Source = Source.PHONE,
        /** The neural voice in use. */
        val neuralLabel: String = "",
        /** Why the neural voice does not read, in words for the player. */
        val neuralProblem: String? = null,
        /** 0..1 of the current part; known only for recordings. */
        val partProgress: Float = 0f,
        /** Where the recording that sounds came from; null for the phone's voice and while there is no sound yet. */
        val origin: SoundOrigin? = null
    ) {
        val current: PodcastEpisode? get() = queue.getOrNull(index)
        val isActive: Boolean get() = queue.isNotEmpty()
        /** 0..1 progress inside the current episode. */
        val episodeProgress: Float get() = partCount.takeIf { it > 0 }?.let { (part + partProgress) / it } ?: 0f
        internal val partCount: Int get() = current?.partsFor(source)?.size ?: 0
        val remainingMinutes: Int get() = queue.drop(index).sumOf { it.minutes }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** Called on the main thread when an episode was listened to the end (marks the step read). */
    var onEpisodeFinished: ((PodcastEpisode) -> Unit)? = null

    /** Recordings of neural voices; without it only the phone's voice reads. */
    var library: VoiceLibrary? = null
        set(value) {
            if (field === value) return
            field = value
            watcher?.cancel()
            // A voice chosen while the player is open takes over at once.
            watcher = value?.let { lib ->
                scope.launch { lib.settings.map { it.active?.fingerprint }.distinctUntilChanged().drop(1).collect { onVoiceChanged() } }
            }
        }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null
    /** Plays recordings one after another. While it is paused in the middle of one, the job stays and waits. */
    private var reading: Job? = null
    /** The neural voice has failed, so the phone's one reads until the player asks again. */
    private var phoneOnly = false
    internal var recordingPlayer: PartPlayer = MediaPartPlayer(::speechAttributes)

    private var app: Context? = null
    private var tts: TextToSpeech? = null
    /** Package of the engine [tts] was bound to: the choice in the settings may change while the app runs. */
    private var boundEngine: String? = null
    private var playWhenReady = false
    private var pausedByFocusLoss = false
    private val main = Handler(Looper.getMainLooper())
    private var focusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false

    /** Number of the last request; callbacks of phrases cut by pause, skip or a new speed carry an older one. */
    private var run = 0
    private var failedInARow = 0
    private var reconnected = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                if (_state.value.isPlaying) { pause(abandonFocus = false); pausedByFocusLoss = true }
            AudioManager.AUDIOFOCUS_GAIN -> if (pausedByFocusLoss) resume()
        }
    }

    /** Headphones unplugged / Bluetooth gone: stop talking out loud. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause()
        }
    }

    private fun prefs() = app?.getSharedPreferences("podcast", Context.MODE_PRIVATE)

    /** Binds the engine from the phone's settings. */
    private fun startEngine() {
        val context = app ?: return
        run++
        tts?.shutdown()
        _state.update { it.copy(voice = Voice.INITIALISING) }
        lateinit var created: TextToSpeech
        created = TextToSpeech(context) { status ->
            main.post {
                if (tts !== created) return@post
                if (status == TextToSpeech.SUCCESS) onEngineReady(created)
                else {
                    playWhenReady = false
                    haltWith(Voice.NO_ENGINE)
                }
            }
        }
        tts = created
        boundEngine = created.defaultEngine
    }

    private fun onEngineReady(engine: TextToSpeech) {
        engine.setAudioAttributes(speechAttributes())
        engine.setOnUtteranceProgressListener(progressListener)
        applySettings(engine)
        if (playWhenReady) { playWhenReady = false; resumeOnPhone() }
    }

    /** Voice and rate as in the phone's settings. They may have changed since the last phrase. */
    private fun applySettings(engine: TextToSpeech) {
        val speaksLanguage = runCatching {
            // A voice of the app's language picked in the settings stays; otherwise the engine chooses its own one.
            val language = AppLanguage.current
            engine.voice?.locale?.language.orEmpty().startsWith(language.tag) || engine.setLanguage(language.locale) >= TextToSpeech.LANG_AVAILABLE
        }.getOrDefault(false)
        val systemRate = app?.let { Settings.Secure.getInt(it.contentResolver, Settings.Secure.TTS_DEFAULT_RATE, 100) } ?: 100
        engine.setSpeechRate(systemRate / 100f * _state.value.speed)
        val label = runCatching { engine.engines.firstOrNull { it.name == boundEngine }?.label }.getOrNull()
        _state.update { it.copy(voice = if (speaksLanguage) Voice.READY else Voice.NO_VOICE_FOR_LANGUAGE, engineLabel = label ?: boundEngine.orEmpty()) }
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) { onMain(utteranceId, ::onPartStarted) }
        override fun onDone(utteranceId: String?) { onMain(utteranceId) { failedInARow = 0; onPartEnded(it) } }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) { onMain(utteranceId, ::onPartFailed) }
        override fun onError(utteranceId: String?, errorCode: Int) { onMain(utteranceId, ::onPartFailed) }
    }

    /** Passes the part number of a phrase that belongs to the current request. */
    private fun onMain(utteranceId: String?, action: (Int) -> Unit) {
        main.post {
            val (request, part) = utteranceId?.split('|')?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 2 } ?: return@post
            if (request == run && _state.value.isPlaying) action(part)
        }
    }

    /** Replaces the queue and starts playing from [startIndex]. */
    fun play(context: Context, episodes: List<PodcastEpisode>, startIndex: Int = 0) {
        if (episodes.isEmpty()) return
        if (app == null) {
            app = context.applicationContext
            _state.update { it.copy(speed = prefs()?.getFloat(SPEED, 1f) ?: 1f) }
        }
        dropRecording()
        phoneOnly = false
        _state.update { it.copy(queue = episodes, index = startIndex.coerceIn(0, episodes.lastIndex), part = 0, neuralProblem = null) }
        resume()
        PodcastService.start(context)
    }

    fun toggle() = if (_state.value.isPlaying) pause() else resume()

    fun resume() {
        if (!_state.value.isActive) return
        pausedByFocusLoss = false
        val lib = library
        when {
            lib == null || phoneOnly -> resumeOnPhone()
            reading?.isActive == true && recordingPlayer.isLoaded -> if (focusOrStop()) {
                _state.update { it.copy(isPlaying = true) }
                recordingPlayer.resume()
            }
            else -> startReading(lib)
        }
    }

    /** Asks the neural voice again after a failure. */
    fun retryNeural() {
        phoneOnly = false
        _state.update { it.copy(neuralProblem = null) }
        restart()
    }

    private fun onVoiceChanged() {
        phoneOnly = false
        _state.update { it.copy(neuralProblem = null) }
        if (_state.value.isPlaying) restart() else dropRecording()
    }

    /** Begins the current part anew with whatever voice is chosen now. */
    private fun restart() {
        dropRecording()
        run++
        runCatching { tts?.stop() }
        resume()
    }

    private fun startReading(lib: VoiceLibrary) {
        dropRecording()
        _state.update { it.copy(isPlaying = true, isPreparing = true) }
        reading = scope.launch {
            val settings = lib.settings.first()
            val voice = settings.active
            useSource(if (voice == null) Source.PHONE else Source.NEURAL, voice?.title.orEmpty())
            if (voice == null) resumeOnPhone() else if (focusOrStop()) readQueue(lib, voice, settings.usePhoneOnFailure)
        }
    }

    private suspend fun readQueue(lib: VoiceLibrary, voice: VoiceModel, usePhoneOnFailure: Boolean) {
        var failures = 0
        while (true) {
            val st = _state.value
            val episode = st.current ?: return
            // A recording from the phone is there at once and needs no sign of waiting.
            val waiting = scope.launch { delay(WAIT_SHOWN_MS); _state.update { it.copy(isPreparing = true, origin = null) } }
            val result = try { lib.file(episode, st.part, voice) } finally { waiting.cancel() }
            val file = result.getOrElse { onNeuralFailed(it, usePhoneOnFailure); return }
            _state.update { it.copy(origin = lib.originOf(episode, st.part, voice)) }
            // What comes next is made while this piece sounds.
            lib.prepare(st.queue.drop(st.index).flatMap { e -> e.voiceParts.indices.map { Piece(e, it) } }.drop(st.part + 1), voice)
            if (!playRecording(file)) {
                // The phone's player also fails for reasons of its own, so an undamaged recording gets a second chance before it is paid for again.
                failures++
                if (failures > 1) lib.discard(file)
                if (failures > 2) {
                    onNeuralFailed(AiException(AiErrorKind.BAD_ANSWER, "The recording cannot be played"), usePhoneOnFailure)
                    return
                }
                continue
            }
            failures = 0
            if (st.part < episode.voiceParts.lastIndex) _state.update { it.copy(part = st.part + 1, partProgress = 0f) }
            else if (!openNextEpisode()) return
        }
    }

    private suspend fun playRecording(file: File): Boolean = coroutineScope {
        val ticker = launch {
            while (true) {
                delay(PROGRESS_MS)
                if (_state.value.isPlaying) _state.update { it.copy(partProgress = recordingPlayer.progress) }
            }
        }
        val isPlayed = suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { recordingPlayer.stop() }
            recordingPlayer.play(
                file, _state.value.speed, onStart = { _state.update { it.copy(isPreparing = false) } }, onEnd = { if (cont.isActive) cont.resume(it) }
            )
        }
        ticker.cancel()
        isPlayed
    }

    private fun onNeuralFailed(error: Throwable, usePhoneOnFailure: Boolean) {
        val text = AiErrorText.of(error)
        reading = null
        if (!usePhoneOnFailure) {
            pause()
            _state.update { it.copy(neuralProblem = text) }
            return
        }
        phoneOnly = true
        useSource(Source.PHONE)
        _state.update { it.copy(neuralProblem = text) }
        resumeOnPhone()
    }

    /** The voices read pieces of different length, so the place is carried over by its share of the episode. */
    private fun useSource(source: Source, label: String = _state.value.neuralLabel) = _state.update { st ->
        if (st.source == source) return@update st.copy(neuralLabel = label)
        val next = st.copy(source = source, neuralLabel = label, partProgress = 0f)
        next.copy(part = (st.episodeProgress * next.partCount).toInt().coerceIn(0, (next.partCount - 1).coerceAtLeast(0)))
    }

    private fun dropRecording() {
        reading?.cancel()
        reading = null
        recordingPlayer.stop()
        _state.update { it.copy(partProgress = 0f, origin = null) }
    }

    private fun focusOrStop(): Boolean {
        val isGranted = requestFocus()
        if (isGranted) registerNoisy() else _state.update { it.copy(isPlaying = false, isPreparing = false) }
        return isGranted
    }

    private fun resumeOnPhone() {
        val engine = tts
        // Also after a failure: the player may have installed a voice or picked another engine meanwhile.
        if (engine == null || engine.defaultEngine != boundEngine || _state.value.voice in setOf(Voice.NO_ENGINE, Voice.FAILED)) startEngine()
        if (_state.value.voice == Voice.INITIALISING) {
            playWhenReady = true
            _state.update { it.copy(isPlaying = true, isPreparing = true) }
            return
        }
        if (engine != null) applySettings(engine)
        if (focusOrStop()) speakFromCurrentPart()
    }

    fun pause(abandonFocus: Boolean = true) {
        playWhenReady = false
        pausedByFocusLoss = false
        run++
        runCatching { tts?.stop() }
        // The place inside a recording is kept; a piece that is still being made will be on the phone by the next time.
        if (recordingPlayer.isLoaded) recordingPlayer.pause() else dropRecording()
        _state.update { it.copy(isPlaying = false, isPreparing = false) }
        unregisterNoisy()
        if (abandonFocus) abandonFocus()
    }

    fun next() = jumpTo(_state.value.index + 1)

    /** Like in a music player: restarts the episode, a second press goes to the previous one. */
    fun previous() {
        val st = _state.value
        if (st.part > 0) jumpTo(st.index) else jumpTo((st.index - 1).coerceAtLeast(0))
    }

    /** Reads the previous phrase again, or goes a little back in a recording. */
    fun replayPart() {
        if (_state.value.source == Source.NEURAL) {
            recordingPlayer.back(BACK_MS)
            return
        }
        _state.update { it.copy(part = (it.part - 1).coerceAtLeast(0)) }
        if (_state.value.isPlaying) resume()
    }

    fun jumpTo(index: Int) {
        if (index !in _state.value.queue.indices) return
        dropRecording()
        _state.update { it.copy(index = index, part = 0) }
        if (_state.value.isPlaying) resume()
    }

    fun setSpeed(speed: Float) {
        _state.update { it.copy(speed = speed) }
        prefs()?.edit()?.putFloat(SPEED, speed)?.apply()
        if (_state.value.source == Source.NEURAL) recordingPlayer.setSpeed(speed)
        else if (_state.value.isPlaying) resume()
    }

    /** Ends playing and lets the engine go: a neural one may hold a lot of memory. */
    fun stop() {
        dropRecording()
        phoneOnly = false
        pause()
        runCatching { tts?.shutdown() }
        tts = null
        _state.update { State(speed = it.speed) }
    }

    /** Queues the rest of the episode, so the engine prepares the next phrase while the current one sounds. */
    private fun speakFromCurrentPart() {
        val st = _state.value
        val episode = st.current ?: return
        val request = ++run
        failedInARow = 0
        _state.update { it.copy(isPlaying = true, isPreparing = true) }
        for (part in st.part..episode.parts.lastIndex) {
            val mode = if (part == st.part) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val result = tts?.speak(episode.parts[part], mode, Bundle(), "$request|$part")
            if (result != TextToSpeech.SUCCESS) { onEngineLost(); return }
        }
    }

    /** The system may unload an idle engine: bind it once more before giving up. */
    private fun onEngineLost() {
        if (reconnected) { haltWith(Voice.FAILED); return }
        reconnected = true
        startEngine()
        playWhenReady = true
    }

    private fun onPartStarted(part: Int) {
        reconnected = false
        _state.update { it.copy(part = part, isPreparing = false) }
    }

    /** One unreadable phrase is skipped; more in a row mean that the engine does not work. */
    private fun onPartFailed(part: Int) {
        failedInARow++
        if (failedInARow >= MAX_FAILED_IN_A_ROW || part == 0 && _state.value.current?.parts?.size == 1) haltWith(Voice.FAILED)
        else onPartEnded(part)
    }

    private fun onPartEnded(part: Int) {
        val st = _state.value
        val episode = st.current ?: return
        if (part < episode.parts.lastIndex) return
        if (!openNextEpisode()) return
        val lib = library
        if (lib == null || !phoneOnly) speakFromCurrentPart()
        else reading = scope.launch {
            // The neural voice is out of reach, but this lesson may have been recorded before.
            val next = _state.value.current ?: return@launch
            val voice = lib.settings.first().active
            if (voice != null && lib.has(next, 0, voice)) {
                phoneOnly = false
                startReading(lib)
            } else speakFromCurrentPart()
        }
    }

    /** False when the queue is over; then the player is closed. */
    private fun openNextEpisode(): Boolean {
        val st = _state.value
        st.current?.let { onEpisodeFinished?.invoke(it) }
        if (st.index >= st.queue.lastIndex) {
            stop()
            return false
        }
        _state.update { it.copy(index = it.index + 1, part = 0, partProgress = 0f) }
        return true
    }

    private fun haltWith(voice: Voice) {
        pause()
        _state.update { it.copy(voice = voice) }
    }

    /** Screens with the phone's speech settings, best first. */
    fun ttsSettingsIntents(): List<Intent> =
        listOf("com.android.settings.TTS_SETTINGS", Settings.ACTION_ACCESSIBILITY_SETTINGS, Settings.ACTION_SETTINGS)
            .map { Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    internal fun speechAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun audioManager(): AudioManager? = app?.getSystemService(AudioManager::class.java)

    private fun requestFocus(): Boolean {
        val manager = audioManager() ?: return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(speechAttributes())
                .setOnAudioFocusChangeListener(focusListener, main)
                .build().also { focusRequest = it }
            manager.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val manager = audioManager() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focusRequest?.let { manager.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") manager.abandonAudioFocus(focusListener)
    }

    private fun registerNoisy() {
        val context = app ?: return
        if (noisyRegistered) return
        ContextCompat.registerReceiver(
            context, noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        noisyRegistered = true
    }

    private fun unregisterNoisy() {
        if (!noisyRegistered) return
        runCatching { app?.unregisterReceiver(noisyReceiver) }
        noisyRegistered = false
    }

    private const val SPEED = "speed"
    private const val MAX_FAILED_IN_A_ROW = 2
    private const val BACK_MS = 15_000
    private const val WAIT_SHOWN_MS = 250L
    private const val PROGRESS_MS = 500L
}
