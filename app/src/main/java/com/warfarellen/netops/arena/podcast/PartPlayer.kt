package com.warfarellen.netops.arena.podcast

import android.media.AudioAttributes
import android.media.MediaPlayer
import java.io.File

/** Plays one recording at a time. Call it on the main thread. */
interface PartPlayer {
    /** A recording is loaded; it may be paused. */
    val isLoaded: Boolean
    /** 0..1 of the current recording. */
    val progress: Float

    /** [onEnd] gets false when the file could not be played. It is not called after [stop]. */
    fun play(file: File, speed: Float, onStart: () -> Unit, onEnd: (isPlayed: Boolean) -> Unit)
    fun pause()
    fun resume()
    fun setSpeed(speed: Float)
    fun back(millis: Int)
    fun stop()
}

internal class MediaPartPlayer(private val attributes: () -> AudioAttributes) : PartPlayer {
    private var player: MediaPlayer? = null
    private var isPrepared = false
    private var isPaused = false
    private var speed = 1f

    override val isLoaded: Boolean get() = player != null
    override val progress: Float
        get() = player?.takeIf { isPrepared }?.let { if (it.duration > 0) it.currentPosition.toFloat() / it.duration else 0f } ?: 0f

    override fun play(file: File, speed: Float, onStart: () -> Unit, onEnd: (Boolean) -> Unit) {
        stop()
        this.speed = speed
        isPaused = false
        val created = MediaPlayer()
        player = created
        fun finish(isPlayed: Boolean) {
            if (player !== created) return
            stop()
            onEnd(isPlayed)
        }
        created.setAudioAttributes(attributes())
        created.setOnCompletionListener { finish(true) }
        created.setOnErrorListener { _, _, _ -> finish(false); true }
        created.setOnPreparedListener {
            if (player !== created) return@setOnPreparedListener
            isPrepared = true
            if (!isPaused) start()
            onStart()
        }
        runCatching { created.setDataSource(file.path); created.prepareAsync() }.onFailure { finish(false) }
    }

    private fun start() {
        val player = player ?: return
        player.start()
        // Setting the speed of a paused player would start it, so it is set only here and while it plays.
        runCatching { player.playbackParams = player.playbackParams.setSpeed(speed) }
    }

    override fun pause() {
        isPaused = true
        if (isPrepared) runCatching { player?.pause() }
    }

    override fun resume() {
        isPaused = false
        if (isPrepared) start()
    }

    override fun setSpeed(speed: Float) {
        this.speed = speed
        if (isPrepared && !isPaused) start()
    }

    override fun back(millis: Int) {
        val player = player?.takeIf { isPrepared } ?: return
        player.seekTo((player.currentPosition - millis).coerceAtLeast(0))
    }

    override fun stop() {
        val old = player ?: return
        player = null
        isPrepared = false
        old.release()
    }
}
