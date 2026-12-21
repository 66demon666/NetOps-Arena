package com.example.podcast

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
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

/**
 * Plays lesson episodes with the device's built-in text-to-speech. One instance per process:
 * the screen, the media notification and the headset buttons all drive the same queue.
 */
object PodcastController {

    enum class Voice { INITIALISING, READY, NO_RUSSIAN_VOICE, NO_ENGINE }

    /** A text-to-speech engine installed on the device. */
    data class Engine(val packageName: String, val label: String)

    data class State(
        val queue: List<PodcastEpisode> = emptyList(),
        val index: Int = 0,
        val part: Int = 0,
        val isPlaying: Boolean = false,
        val speed: Float = 1.0f,
        val voice: Voice = Voice.INITIALISING,
        /** Engines found on the device and the one in use (for the "no Russian voice" help). */
        val engines: List<Engine> = emptyList(),
        val engine: String = "",
        /** The engine knows Russian voices but their data is not downloaded yet. */
        val voiceNeedsDownload: Boolean = false
    ) {
        val current: PodcastEpisode? get() = queue.getOrNull(index)
        val isActive: Boolean get() = queue.isNotEmpty()
        /** 0..1 progress inside the current episode. */
        val episodeProgress: Float get() = current?.parts?.size?.takeIf { it > 0 }?.let { part.toFloat() / it } ?: 0f
        val remainingMinutes: Int get() = queue.drop(index).sumOf { it.minutes }
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    /** Called on the main thread when an episode was listened to the end (marks the step read). */
    @Volatile var onEpisodeFinished: ((PodcastEpisode) -> Unit)? = null

    private var app: Context? = null
    private var tts: TextToSpeech? = null
    private var playWhenReady = false
    private var pausedByFocusLoss = false
    private val main = Handler(Looper.getMainLooper())
    private var focusRequest: AudioFocusRequest? = null
    private var noisyRegistered = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> pause()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                if (_state.value.isPlaying) { pausedByFocusLoss = true; pause(abandonFocus = false) }
            AudioManager.AUDIOFOCUS_GAIN -> if (pausedByFocusLoss) { pausedByFocusLoss = false; resume() }
        }
    }

    /** Headphones unplugged / Bluetooth gone: stop talking out loud. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) pause()
        }
    }

    fun init(context: Context) {
        if (app != null) return
        app = context.applicationContext
        startEngine(preferredEngine())
    }

    private fun prefs() = app?.getSharedPreferences("podcast", Context.MODE_PRIVATE)
    private fun preferredEngine(): String? = prefs()?.getString("engine", null)?.takeIf { it.isNotBlank() }

    /** Binds a TTS engine (null = system default) and checks whether it can speak Russian. */
    private fun startEngine(enginePackage: String?) {
        val ctx = app ?: return
        _state.update { it.copy(voice = Voice.INITIALISING) }
        tts?.shutdown()
        tts = null
        lateinit var created: TextToSpeech
        val onInit = TextToSpeech.OnInitListener { status ->
            main.post {
                if (tts !== created) return@post
                val engine = created
                if (status != TextToSpeech.SUCCESS) {
                    _state.update { it.copy(voice = Voice.NO_ENGINE, isPlaying = false, engines = listEngines(engine), engine = enginePackage.orEmpty()) }
                    return@post
                }
                val ru = pickRussian(engine)
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setSpeechRate(_state.value.speed)
                engine.setOnUtteranceProgressListener(progressListener)
                _state.update {
                    it.copy(
                        voice = if (ru.usable) Voice.READY else Voice.NO_RUSSIAN_VOICE,
                        engines = listEngines(engine),
                        engine = engine.defaultEngine.orEmpty(),
                        voiceNeedsDownload = ru.needsDownload
                    )
                }
                if (ru.usable && playWhenReady) { playWhenReady = false; resume() }
            }
        }
        created = if (enginePackage == null) TextToSpeech(ctx, onInit) else TextToSpeech(ctx, onInit, enginePackage)
        tts = created
    }

    private class RussianCheck(val usable: Boolean, val needsDownload: Boolean)

    /** Selects a Russian voice if the engine has installed data for one. */
    private fun pickRussian(engine: TextToSpeech): RussianCheck {
        for (locale in listOf(Locale("ru", "RU"), Locale("ru"))) {
            val r = engine.setLanguage(locale)
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) return RussianCheck(true, false)
        }
        // Not usable: tell "voice listed but not downloaded" apart from "engine has no Russian at all".
        val listed = runCatching { engine.voices.orEmpty().filter { it.locale.language == "ru" } }.getOrDefault(emptyList())
        val needsDownload = listed.any { "notInstalled" in it.features.orEmpty() } ||
            runCatching { engine.isLanguageAvailable(Locale("ru", "RU")) == TextToSpeech.LANG_MISSING_DATA }.getOrDefault(false)
        return RussianCheck(false, needsDownload)
    }

    private fun listEngines(engine: TextToSpeech): List<Engine> =
        runCatching { engine.engines.map { Engine(it.name, it.label) } }.getOrDefault(emptyList())

    /** Switches to another engine (remembered) and re-checks Russian. */
    fun useEngine(enginePackage: String) {
        prefs()?.edit()?.putString("engine", enginePackage)?.apply()
        startEngine(enginePackage)
    }

    /** Re-checks the voice, e.g. after the user installed Russian in the system settings. */
    fun recheck() = startEngine(preferredEngine())

    /** Opens the engine's own voice-data screen; falls back to the generic install action. */
    fun voiceDataIntents(): List<Intent> = listOf(
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).apply {
            _state.value.engine.takeIf { it.isNotBlank() }?.let { setPackage(it) }
        },
        Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(android.provider.Settings.ACTION_SETTINGS)
    ).map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    /** Opens the system text-to-speech settings (engine, language, voice data). */
    fun ttsSettingsIntents(): List<Intent> = listOf(
        Intent("com.android.settings.TTS_SETTINGS"),
        Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS),
        Intent(android.provider.Settings.ACTION_SETTINGS)
    ).map { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) { main.post { onPartDone(utteranceId) } }
        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) { main.post { onPartDone(utteranceId) } }
    }

    /** Replaces the queue and starts playing from [startIndex]. */
    fun play(context: Context, episodes: List<PodcastEpisode>, startIndex: Int = 0) {
        if (episodes.isEmpty()) return
        init(context)
        _state.update { it.copy(queue = episodes, index = startIndex.coerceIn(0, episodes.lastIndex), part = 0) }
        PodcastService.start(context)
        resume()
    }

    fun toggle() = if (_state.value.isPlaying) pause() else resume()

    fun resume() {
        val st = _state.value
        if (!st.isActive) return
        if (st.voice == Voice.INITIALISING) { playWhenReady = true; _state.update { it.copy(isPlaying = true) }; return }
        if (st.voice != Voice.READY) { _state.update { it.copy(isPlaying = false) }; return }
        if (!requestFocus()) return
        registerNoisy()
        _state.update { it.copy(isPlaying = true) }
        speakCurrent()
    }

    fun pause(abandonFocus: Boolean = true) {
        playWhenReady = false
        tts?.stop()
        _state.update { it.copy(isPlaying = false) }
        unregisterNoisy()
        if (abandonFocus) abandonFocus()
    }

    fun next() = jumpTo(_state.value.index + 1)
    fun previous() {
        // Like a player: back restarts the episode, a second press goes to the previous one.
        val st = _state.value
        if (st.part > 0) jumpTo(st.index) else jumpTo(st.index - 1)
    }

    /** Re-reads the previous phrase (≈ "back 15 seconds"). */
    fun replayPart() {
        _state.update { it.copy(part = (it.part - 1).coerceAtLeast(0)) }
        if (_state.value.isPlaying) speakCurrent()
    }

    fun jumpTo(index: Int) {
        val st = _state.value
        if (index !in st.queue.indices) return
        _state.update { it.copy(index = index, part = 0) }
        if (st.isPlaying) speakCurrent()
    }

    fun setSpeed(speed: Float) {
        val s = speed.coerceIn(0.6f, 2.0f)
        tts?.setSpeechRate(s)
        _state.update { it.copy(speed = s) }
        if (_state.value.isPlaying) speakCurrent()
    }

    fun stop() {
        pause()
        _state.update { State(speed = it.speed, voice = it.voice) }
    }

    private fun speakCurrent() {
        val st = _state.value
        val ep = st.current ?: return
        val text = ep.parts.getOrNull(st.part) ?: return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "${ep.key}|${st.index}|${st.part}")
    }

    private fun onPartDone(utteranceId: String?) {
        val st = _state.value
        val ep = st.current ?: return
        // Ignore callbacks of phrases interrupted by pause / skip.
        if (utteranceId != "${ep.key}|${st.index}|${st.part}" || !st.isPlaying) return
        if (st.part + 1 < ep.parts.size) {
            _state.update { it.copy(part = it.part + 1) }
            speakCurrent()
            return
        }
        onEpisodeFinished?.invoke(ep)
        if (st.index + 1 < st.queue.size) {
            _state.update { it.copy(index = it.index + 1, part = 0) }
            speakCurrent()
        } else {
            pause()
            _state.update { it.copy(index = 0, part = 0, queue = emptyList()) }
        }
    }

    private fun audioManager(): AudioManager? = app?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private fun requestFocus(): Boolean {
        val am = audioManager() ?: return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                )
                .setOnAudioFocusChangeListener(focusListener, main)
                .build().also { focusRequest = it }
            am.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val am = audioManager() ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) focusRequest?.let { am.abandonAudioFocusRequest(it) }
        else @Suppress("DEPRECATION") am.abandonAudioFocus(focusListener)
    }

    private fun registerNoisy() {
        val ctx = app ?: return
        if (noisyRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ctx.registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else ctx.registerReceiver(noisyReceiver, filter)
        noisyRegistered = true
    }

    private fun unregisterNoisy() {
        if (!noisyRegistered) return
        runCatching { app?.unregisterReceiver(noisyReceiver) }
        noisyRegistered = false
    }

}
