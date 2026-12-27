package com.warfarellen.netops.arena.podcast

import com.warfarellen.netops.arena.AppLocale
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.warfarellen.netops.arena.MainActivity
import com.warfarellen.netops.arena.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

/**
 * Keeps the podcast alive with the screen off: a media-playback foreground service with a media
 * session, so the notification, the lock screen, headset buttons and car audio control playback.
 */
class PodcastService : Service() {

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    private lateinit var session: MediaSession
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var inForeground = false
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "netops:podcast").apply { setReferenceCounted(false) }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        session = MediaSession(this, "NetOpsPodcast").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = PodcastController.resume()
                override fun onPause() = PodcastController.pause()
                override fun onSkipToNext() = PodcastController.next()
                override fun onSkipToPrevious() = PodcastController.previous()
                override fun onRewind() = PodcastController.replayPart()
                override fun onStop() = PodcastController.stop()
            })
            isActive = true
        }
        goForeground(PodcastController.state.value)
        scope.launch {
            PodcastController.state
                .distinctUntilChangedBy { listOf(it.current?.key, it.index, it.isPlaying, it.queue.size, it.speed) }
                .collect { st ->
                    if (!st.isActive) { stopSelfCleanly(); return@collect }
                    updateSession(st)
                    goForeground(st)
                }
        }
        scope.launch {
            PodcastController.state
                .distinctUntilChangedBy { Triple(it.index, it.part, it.isPlaying) }
                .collect { if (it.isPlaying) wakeLock.acquire(WAKE_LOCK_MS) else releaseWakeLock() }
        }
    }

    /** With the app swiped away a paused podcast ends; a playing one goes on, like in any player. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!PodcastController.state.value.isPlaying) PodcastController.stop()
    }

    private fun releaseWakeLock() {
        if (wakeLock.isHeld) wakeLock.release()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground(PodcastController.state.value)
        when (intent?.action) {
            ACTION_TOGGLE -> PodcastController.toggle()
            ACTION_NEXT -> PodcastController.next()
            ACTION_PREV -> PodcastController.previous()
            ACTION_REWIND -> PodcastController.replayPart()
            ACTION_STOP -> PodcastController.stop()
        }
        // Stopped before the service came up: the foreground call above was still due.
        if (!PodcastController.state.value.isActive) stopSelfCleanly()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        releaseWakeLock()
        session.isActive = false
        session.release()
        super.onDestroy()
    }

    private fun stopSelfCleanly() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        inForeground = false
        stopSelf()
    }

    private fun updateSession(st: PodcastController.State) {
        val ep = st.current
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, ep?.title.orEmpty())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, ep?.topicTitle.orEmpty())
                .putString(MediaMetadata.METADATA_KEY_ALBUM, getString(R.string.podcast_title))
                .putLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER, (st.index + 1).toLong())
                .putLong(MediaMetadata.METADATA_KEY_NUM_TRACKS, st.queue.size.toLong())
                .build()
        )
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_REWIND or PlaybackState.ACTION_STOP
                )
                .setState(if (st.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, st.speed)
                .build()
        )
    }

    private fun goForeground(st: PodcastController.State) {
        val notification = buildNotification(st)
        if (!inForeground) {
            runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) }
            inForeground = true
        } else {
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun action(icon: Int, title: String, act: String): Notification.Action {
        val pi = PendingIntent.getService(
            this, act.hashCode(), Intent(this, PodcastService::class.java).setAction(act),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        @Suppress("DEPRECATION")
        return Notification.Action.Builder(icon, title, pi).build()
    }

    private fun buildNotification(st: PodcastController.State): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        val ep = st.current
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(ep?.title ?: getString(R.string.podcast_title))
            .setContentText(ep?.let { getString(R.string.podcast_notification_text, it.topicTitle, st.index + 1, st.queue.size) }.orEmpty())
            .setContentIntent(open)
            .setOngoing(st.isPlaying)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setDeleteIntent(
                PendingIntent.getService(
                    this, 99, Intent(this, PodcastService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .addAction(action(android.R.drawable.ic_media_previous, getString(R.string.podcast_prev), ACTION_PREV))
            .addAction(
                if (st.isPlaying) action(android.R.drawable.ic_media_pause, getString(R.string.podcast_pause), ACTION_TOGGLE)
                else action(android.R.drawable.ic_media_play, getString(R.string.podcast_play), ACTION_TOGGLE)
            )
            .addAction(action(android.R.drawable.ic_media_next, getString(R.string.podcast_next), ACTION_NEXT))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.podcast_channel), NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
            }
        )
    }

    companion object {
        private const val CHANNEL_ID = "podcast"
        private const val NOTIFICATION_ID = 4711
        /** Renewed on every phrase, so a stuck engine cannot hold the CPU for hours. */
        private const val WAKE_LOCK_MS = 10 * 60_000L
        const val ACTION_TOGGLE = "com.warfarellen.netops.arena.podcast.TOGGLE"
        const val ACTION_NEXT = "com.warfarellen.netops.arena.podcast.NEXT"
        const val ACTION_PREV = "com.warfarellen.netops.arena.podcast.PREV"
        const val ACTION_REWIND = "com.warfarellen.netops.arena.podcast.REWIND"
        const val ACTION_STOP = "com.warfarellen.netops.arena.podcast.STOP"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PodcastService::class.java)) }
        }
    }
}
