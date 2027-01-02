package com.warfarellen.netops.arena.ui

import android.content.Context
import com.warfarellen.netops.arena.ui.coach.LabAiUiState
import com.warfarellen.netops.arena.ui.coach.PacketAiUiState
import com.warfarellen.netops.arena.ui.coach.StepperAiUiState
import com.warfarellen.netops.arena.ui.coach.TopicGenUiState
import com.warfarellen.netops.arena.ui.text.AiErrorText
import com.warfarellen.netops.arena.work.AiWork
import com.warfarellen.netops.arena.work.AiWorkNotifications
import com.warfarellen.netops.arena.work.AiWorkService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * AI generation and the state the screens show for it. In the app it is one for the whole process ([shared]), so
 * the work and its progress outlive the activity and its ViewModel.
 */
class AiBackground(val work: AiWork = AiWork(processScope())) {
    @Volatile var isAppVisible: Boolean = true

    /** Result the player asked to open from a notification. */
    val openRequest = MutableStateFlow<String?>(null)

    internal val curriculumStatus = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    internal val aiQuizStatus = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    internal val topologyMissionStatus = MutableStateFlow<Pair<Boolean, String?>>(false to null)
    internal val articleAnatomy = MutableStateFlow<Pair<String?, String?>>(null to null)
    internal val studio = MutableStateFlow(StudioBundle())
    internal val articleEditor = MutableStateFlow(ArticleEditorBundle())
    internal val quizEditor = MutableStateFlow(QuizEditorBundle())
    internal val topicGen = MutableStateFlow(TopicGenUiState())
    internal val labAi = MutableStateFlow(LabAiUiState())
    internal val packetAi = MutableStateFlow(PacketAiUiState())
    internal val providerAi = MutableStateFlow(com.warfarellen.netops.arena.ui.provider.ProviderAiState())
    internal val lie = MutableStateFlow(com.warfarellen.netops.arena.ui.duel.LieUiState())
    internal val support = MutableStateFlow(com.warfarellen.netops.arena.ui.duel.DialogUiState(com.warfarellen.netops.arena.model.DialogRole.CLIENT))
    internal val interview = MutableStateFlow(com.warfarellen.netops.arena.ui.duel.DialogUiState(com.warfarellen.netops.arena.model.DialogRole.INTERVIEWER))
    internal val career = MutableStateFlow(com.warfarellen.netops.arena.ui.duel.DialogUiState(com.warfarellen.netops.arena.model.DialogRole.COLLEAGUE))
    internal val stepperAi = MutableStateFlow(StepperAiUiState())

    companion object {
        private fun processScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        @Volatile private var instance: AiBackground? = null

        fun shared(context: Context): AiBackground = instance ?: synchronized(this) {
            instance ?: create(context.applicationContext).also { instance = it }
        }

        private fun create(app: Context): AiBackground {
            val prefs = app.getSharedPreferences("netops_ai_work", Context.MODE_PRIVATE)
            val journal = object : AiWork.Journal {
                override fun read() = prefs.getString("items", "").orEmpty()
                override fun write(json: String) = prefs.edit().putString("items", json).apply()
            }
            val notifications = AiWorkNotifications(app).apply { createChannels() }
            lateinit var background: AiBackground
            background = AiBackground(
                AiWork(
                    scope = processScope(),
                    journal = journal,
                    onStarted = { if (background.isAppVisible) AiWorkService.start(app) },
                    onFinished = { if (!background.isAppVisible) notifications.showDone(it) },
                    describe = AiErrorText::of
                )
            )
            return background
        }
    }
}
