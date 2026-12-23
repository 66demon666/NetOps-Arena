package com.warfarellen.netops.arena.ui.duel

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.ExplainAi
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.ExplainPlan
import com.warfarellen.netops.arena.model.ExplainResult
import com.warfarellen.netops.arena.model.TalkLine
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
data class ExplainUiState(
    /** Topic to start with, set when the page is opened from a lesson; [lesson] is the text of that lesson. */
    val topic: String = "",
    val lesson: String = "",
    val isPreparing: Boolean = false,
    val plan: ExplainPlan? = null,
    val level: EngineerLevel = EngineerLevel.JUNIOR,
    val talk: List<TalkLine> = emptyList(),
    val isReplying: Boolean = false,
    val isExam: Boolean = false,
    val result: ExplainResult? = null,
    val xp: Int = 0,
    /** A line that was not delivered: it goes back to the input field. */
    val unsent: String? = null,
    val error: String? = null
) {
    val turns: Int get() = talk.count { it.isPlayer }
    val turnsLeft: Int get() = MAX_TURNS - turns

    companion object {
        const val MAX_TURNS = 8
    }
}

/** "Explain it to me": prepares the hidden problems, leads the talk and holds the exam. */
class ExplainController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<ExplainUiState>,
    private val work: AiWork,
    private val ai: ExplainAi,
    private val config: () -> AiConfig,
    private val stillHere: () -> (AiWork.Handle) -> Boolean,
    private val onStarted: (id: String, retry: () -> Unit) -> Unit,
    private val award: suspend (topic: String, xp: Int, score: Int, total: Int, seconds: Int) -> Unit
) {
    val ui: StateFlow<ExplainUiState> = state
    private var request: Job? = null
    private var startedAt = 0L

    /** Offers a topic from a lesson. A talk that is still going on is not thrown away. */
    fun offer(topic: String, lesson: String) {
        val s = state.value
        if (s.isPreparing || (s.plan != null && s.result == null && s.turns > 0)) return
        request?.cancel()
        state.value = ExplainUiState(topic = topic, lesson = lesson)
    }

    fun start(topic: String, level: EngineerLevel) {
        val name = topic.trim().take(200)
        val config = config().forActivity(AiActivity.EXPLAIN)
        if (name.isEmpty() || state.value.isPreparing) return
        if (!config.isConfigured) {
            state.update { it.copy(error = AppText.get(R.string.ai_mode_no_model)) }
            return
        }
        // A changed topic has nothing to do with the lesson the page was opened from.
        val lesson = state.value.lesson.takeIf { name == state.value.topic }.orEmpty()
        state.value = ExplainUiState(topic = name, lesson = lesson, level = level, isPreparing = true)
        val here = stillHere()
        val id = work.start(
            AiTask.EXPLAIN, AppText.get(R.string.explain_work, name.take(60)), AppText.get(R.string.explain_step_tasks),
            onStopped = { state.update { it.copy(isPreparing = false) } }
        ) {
            ai.prepare(config, name, level.titleRu, lesson) { s ->
                step(AppText.get(if (s == ExplainAi.Step.TASKS) R.string.explain_step_tasks else R.string.explain_step_check), s.ordinal, ExplainAi.Step.entries.size)
            }.onSuccess { plan ->
                startedAt = System.currentTimeMillis()
                state.update { it.copy(isPreparing = false, plan = plan, talk = listOf(TalkLine(false, plan.opening)), error = null) }
                if (!here(this)) ready(AppText.get(R.string.explain_ready, name.take(60)), "")
            }.onFailure { e ->
                val text = AiErrorText.of(e)
                state.update { it.copy(isPreparing = false, error = text) }
                failed(text)
            }
        }
        onStarted(id) { start(name, level) }
    }

    fun say(text: String) {
        val s = state.value
        val plan = s.plan ?: return
        if (text.isBlank() || s.isReplying || s.isExam || s.result != null || s.turnsLeft <= 0) return
        val talk = s.talk + TalkLine(true, text.trim().take(2000))
        state.update { it.copy(talk = talk, isReplying = true, unsent = null, error = null) }
        // After the last turn there is nothing to answer any more: the novice goes to the problems.
        if (s.turnsLeft == 1) {
            state.update { it.copy(isReplying = false) }
            exam()
            return
        }
        request = scope.launch {
            ai.reply(config().forActivity(AiActivity.EXPLAIN), plan, talk)
                .onSuccess { r -> state.update { it.copy(talk = talk + TalkLine(false, r), isReplying = false) } }
                .onFailure { e -> state.update { it.copy(talk = s.talk, isReplying = false, unsent = text, error = AiErrorText.of(e)) } }
        }
    }

    fun exam() {
        val s = state.value
        val plan = s.plan ?: return
        if (s.isReplying || s.isExam || s.result != null || s.turns == 0) return
        state.update { it.copy(isExam = true, error = null) }
        request = scope.launch {
            ai.exam(config().forActivity(AiActivity.EXPLAIN), plan, s.talk)
                .onSuccess { r ->
                    val xp = r.xp(s.level.taskDifficulty)
                    state.update { it.copy(isExam = false, result = r, xp = xp) }
                    award(plan.topic, xp, r.score, r.solved.size, ((System.currentTimeMillis() - startedAt) / 1000).toInt())
                }
                .onFailure { e -> state.update { it.copy(isExam = false, error = AiErrorText.of(e)) } }
        }
    }

    /** Back to the start page with the same topic: the next talk gets new problems. */
    fun close() {
        request?.cancel()
        state.update { ExplainUiState(topic = it.topic, lesson = it.lesson, level = it.level) }
    }
}
