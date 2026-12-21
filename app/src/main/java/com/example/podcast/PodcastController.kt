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

    data class State(
        val queue: List<PodcastEpisode> = emptyList(),
        val index: Int = 0,
        val part: Int = 0,
        val isPlaying: Boolean = false,
        val speed: Float = 1.0f,
        val voice: Voice = Voice.INITIALISING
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
        tts = TextToSpeech(app) { status ->
            main.post {
                val engine = tts
                if (status != TextToSpeech.SUCCESS || engine == null) {
                    _state.update { it.copy(voice = Voice.NO_ENGINE, isPlaying = false) }
                    return@post
                }
                val lang = engine.setLanguage(Locale("ru", "RU"))
                val ok = lang != TextToSpeech.LANG_MISSING_DATA && lang != TextToSpeech.LANG_NOT_SUPPORTED
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setSpeechRate(_state.value.speed)
                engine.setOnUtteranceProgressListener(progressListener)
                _state.update { it.copy(voice = if (ok) Voice.READY else Voice.NO_RUSSIAN_VOICE) }
                if (ok && playWhenReady) { playWhenReady = false; resume() }
            }
        }
    }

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

    /** Opens the system screen to install a Russian voice. */
    fun installVoiceIntent(): Intent = Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
