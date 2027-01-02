package com.warfarellen.netops.arena.game

import com.warfarellen.netops.arena.AppLocale
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.GameAi
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.model.AppText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Has a model write the event the game is waiting for. Works the same with the game on screen and with the app closed. */
class FirmWriter(private val firm: Firm, private val ai: GameAi, private val config: suspend () -> AiConfig, private val now: () -> Long = System::currentTimeMillis) {
    suspend fun write() {
        // Two calls at once would pay for two events.
        if (!firm.writing.tryLock()) return
        try {
            val g = firm.refresh()?.takeIf { !it.isOver && it.events.aiWantedAt != null } ?: return
            val config = config()
            if (!config.isConfigured) return firm.aiFailed()
            ai.story(config, g, firm.bank, "ai${now()}").onSuccess { (s, worker) -> firm.arrive(s, worker) }.onFailure { firm.aiFailed() }
        } finally {
            firm.writing.unlock()
        }
    }

    companion object {
        @Volatile private var instance: FirmWriter? = null

        fun shared(context: Context): FirmWriter = instance ?: synchronized(this) {
            val app = context.applicationContext
            instance ?: FirmWriter(Firm.shared(app), GameAi(NetOpsEngines().ai.llm), { config(app) }).also { instance = it }
        }

        suspend fun config(app: Context): AiConfig = AiConfigStore(app).configFlow.first().forActivity(AiActivity.CAREER)
    }
}

/**
 * The background service of the events. The system gives it the network and several minutes even when the app is
 * closed; if it comes too late, the alarm of the game takes an event from the bank.
 */
class FirmJobService : JobService() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        AppText.init(this)
        work = CoroutineScope(Dispatchers.Default).launch {
            try {
                FirmWriter.shared(this@FirmJobService).write()
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    companion object {
        private const val ID = 7301

        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java) ?: return
            if (jobs.getPendingJob(ID) != null) return
            fun job() = JobInfo.Builder(ID, ComponentName(context, FirmJobService::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            // The system may be out of urgent places; then it runs as an ordinary job.
            val isUrgent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && jobs.schedule(job().setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
            if (!isUrgent) jobs.schedule(job().setOverrideDeadline(60_000).build())
        }
    }
}
