package com.warfarellen.netops.arena.work

import com.warfarellen.netops.arena.AppLocale
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.warfarellen.netops.arena.ui.AiBackground
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps the process, its network access and the CPU awake while AI generation runs with the app minimised.
 * The work itself is done by [AiWork]; the service only shows it and stops itself when nothing runs.
 */
class AiWorkService : Service() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val work by lazy { AiBackground.shared(this).work }
    private val notifications by lazy { AiWorkNotifications(this) }
    private var watcher: Job? = null
    private var lastStartId = 0
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        if (intent?.action == ACTION_STOP) work.stopAll()
        notifications.createChannels()
        // Always, even with nothing left to do: Android requires it after every startForegroundService().
        val inForeground = runCatching {
            ServiceCompat.startForeground(
                this, AiWorkNotifications.PROGRESS_ID, notifications.progress(running()), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        }.isSuccess
        if (!inForeground || running().isEmpty()) {
            finish()
            return START_NOT_STICKY
        }
        if (watcher == null) watcher = scope.launch {
            work.items.collect {
                val running = running()
                if (running.isEmpty()) finish()
                else {
                    keepAwake()
                    notifications.updateProgress(running)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun running() = work.items.value.filter { it.isRunning }

    /** Renewed on every step, so a stuck request cannot hold the CPU for hours. */
    private fun keepAwake() {
        val lock = wakeLock ?: getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "netops:ai_work")
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }
        lock.acquire(WAKE_LOCK_MS)
    }

    private fun finish() {
        watcher?.cancel()
        watcher = null
        wakeLock?.takeIf { it.isHeld }?.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // With the last id: a start that arrives in between keeps the service alive.
        stopSelf(lastStartId)
    }

    /** Android 15+ allows six hours a day of such work in the background. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        work.stopAll(AiWorkState.INTERRUPTED)
        finish()
    }

    override fun onDestroy() {
        wakeLock?.takeIf { it.isHeld }?.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.warfarellen.netops.arena.STOP_AI_WORK"
        private const val WAKE_LOCK_MS = 15 * 60_000L

        /** Call only while the app is on screen: Android 12+ refuses to start it from the background. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, AiWorkService::class.java)) }
        }
    }
}
