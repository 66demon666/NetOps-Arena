package com.warfarellen.netops.arena.ui.duel

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.InterviewAi
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.InterviewFeedback
import com.warfarellen.netops.arena.model.InterviewRun
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.ui.text.AiErrorText
import com.warfarellen.netops.arena.ui.text.AppText
import com.warfarellen.netops.arena.work.AiTask
import com.warfarellen.netops.arena.work.AiWork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class InterviewUiState(
    val level: EngineerLevel = EngineerLevel.JUNIOR,
    val isPreparing: Boolean = false,
    val run: InterviewRun? = null,
    val isReplying: Boolean = false,
    val isAssessing: Boolean = false,
    val feedback: InterviewFeedback? = null,
    val xp: Int = 0,
    val unsent: String? = null,
    val error: String? = null
)

/** The interview: preparing the plan, the talk and the final feedback. */
class InterviewController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<InterviewUiState>,
    private val work: AiWork,
    private val ai: InterviewAi,
    private val config: () -> AiConfig,
    private val stillHere: () -> (AiWork.Handle) -> Boolean,
    private val onStarted: (id: String, retry: () -> Unit) -> Unit,
    private val award: suspend (position: String, xp: Int, passed: Int, total: Int, seconds: Int) -> Unit
) {
    val ui: StateFlow<InterviewUiState> = state
    private var request: Job? = null
    private var startedAt = 0L
    private fun aiConfig() = config().forActivity(AiActivity.INTERVIEW)

    fun start(track: InterviewTrack, level: EngineerLevel, vacancy: String) {
        val config = aiConfig()
        if (state.value.isPreparing) return
        if (!config.isConfigured) {
            state.update { it.copy(error = AppText.get(R.string.ai_mode_no_model)) }
            return
        }
        state.value = InterviewUiState(level = level, isPreparing = true)
        val here = stillHere()
        val id = work.start(
            AiTask.INTERVIEW, AppText.get(R.string.interview_work, level.titleRu), AppText.get(R.string.interview_step_plan),
            onStopped = { state.update { it.copy(isPreparing = false) } }
        ) {
            ai.prepare(config, track, level.titleRu, vacancy.trim())
                .onSuccess { plan ->
                    startedAt = System.currentTimeMillis()
                    state.update { it.copy(isPreparing = false, run = InterviewRun.start(plan), error = null) }
                    if (!here(this)) ready(AppText.get(R.string.interview_ready), "")
                }
                .onFailure { e ->
                    val text = AiErrorText.of(e)
                    state.update { it.copy(isPreparing = false, error = text) }
                    failed(text)
                }
        }
        onStarted(id) { start(track, level, vacancy) }
    }

    fun say(text: String) {
        val s = state.value
        val before = s.run?.takeIf { !it.isOver } ?: return
        if (text.isBlank() || s.isReplying) return
        val run = before.say(text.trim().take(2500))
        state.update { it.copy(run = run, isReplying = true, unsent = null, error = null) }
        request = scope.launch {
            ai.reply(aiConfig(), run, s.level.titleRu)
                .onSuccess { r ->
                    val next = run.reply(r.text, r.isFollowUp)
                    state.update { it.copy(run = next, isReplying = false) }
                    if (next.isOver) assess()
                }
                .onFailure { e -> state.update { it.copy(run = before, isReplying = false, unsent = text, error = AiErrorText.of(e)) } }
        }
    }

    /** "I don't know, go on": needs no request. */
    fun skip() {
        val s = state.value
        val run = s.run?.takeIf { !it.isOver && !s.isReplying } ?: return
        val next = run.next()
        state.update { it.copy(run = next, error = null) }
        if (next.isOver) assess()
    }

    fun finish() {
        val s = state.value
        val run = s.run?.takeIf { !it.isOver && !s.isReplying } ?: return
        state.update { it.copy(run = run.copy(isOver = true)) }
        assess()
    }

    /** Also the retry after an error. */
    fun assess() {
        val s = state.value
        val run = s.run?.takeIf { it.isOver } ?: return
        if (s.isAssessing || s.feedback != null) return
        if (run.answered.isEmpty()) {
            state.update { it.copy(feedback = InterviewFeedback(emptyList(), AppText.get(R.string.interview_silent), emptyList())) }
            return
        }
        state.update { it.copy(isAssessing = true, error = null) }
        request = scope.launch {
            ai.assess(aiConfig(), run, s.level.titleRu)
                .onSuccess { f ->
                    val xp = f.xp(s.level.taskDifficulty)
                    state.update { it.copy(isAssessing = false, feedback = f, xp = xp) }
                    award(run.plan.position, xp, f.marks.count { it.score >= 3 }, run.plan.topics.size, ((System.currentTimeMillis() - startedAt) / 1000).toInt())
                }
                .onFailure { e -> state.update { it.copy(isAssessing = false, error = AiErrorText.of(e)) } }
        }
    }

    fun close() {
        request?.cancel()
        state.value = InterviewUiState(level = state.value.level)
    }
}
