package com.warfarellen.netops.arena.career

import com.warfarellen.netops.arena.AppLocale
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.CareerAi
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.text.AiErrorText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Has a model write the incident the game is waiting for. Works the same with the game on screen and with the app closed. */
class CareerWriter(
    private val game: CareerGame, private val ai: CareerAi, private val config: suspend () -> AiConfig, private val now: () -> Long = System::currentTimeMillis
) {
    suspend fun write() {
        // Two calls at once would pay for two incidents.
        if (!game.writing.tryLock()) return
        try {
            val state = game.refresh()?.takeIf { it.isRunning && it.aiWantedAt != null } ?: return
            val config = config()
            if (!config.isConfigured) {
                game.aiFailed(AppText.get(R.string.ai_mode_no_model), "")
                return
            }
            val started = now()
            ai.turn(config, state)
                .onSuccess { w -> game.arrive(w.turn, AppText.get(R.string.career_ai_turn), config.modelName, ((now() - started) / 1000).toInt(), w.refused) }
                .onFailure { e -> game.aiFailed(AiErrorText.of(e), config.modelName) }
        } finally {
            game.writing.unlock()
        }
    }

    companion object {
        @Volatile private var instance: CareerWriter? = null

        fun shared(context: Context): CareerWriter = instance ?: synchronized(this) {
            val app = context.applicationContext
            instance ?: CareerWriter(CareerGame.shared(app), CareerAi(NetOpsEngines().ai.llm), { config(app) }).also { instance = it }
        }

        suspend fun config(app: Context): AiConfig = AiConfigStore(app).configFlow.first().forActivity(AiActivity.CAREER)
    }
}

/**
 * The background service of the incidents. The system gives it the network and several minutes even when the app is
 * closed; if it comes too late, the alarm of the game takes an incident from the base.
 */
class CareerJobService : JobService() {
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        AppText.init(this)
        work = CoroutineScope(Dispatchers.Default).launch {
            try {
                CareerWriter.shared(this@CareerJobService).write()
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
            fun job() = JobInfo.Builder(ID, ComponentName(context, CareerJobService::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            // The system may be out of urgent places; then it runs as an ordinary job.
            val isUrgent = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && jobs.schedule(job().setExpedited(true).build()) == JobScheduler.RESULT_SUCCESS
            if (!isUrgent) jobs.schedule(job().setOverrideDeadline(60_000).build())
        }
    }
}
