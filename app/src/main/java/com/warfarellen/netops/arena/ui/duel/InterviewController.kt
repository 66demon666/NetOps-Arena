package com.warfarellen.netops.arena.ui.duel

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.InterviewAi
import com.warfarellen.netops.arena.data.content.InterviewBank
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.InterviewChoices
import com.warfarellen.netops.arena.model.InterviewCodec
import com.warfarellen.netops.arena.model.InterviewFeedback
import com.warfarellen.netops.arena.model.InterviewPlan
import com.warfarellen.netops.arena.model.InterviewRun
import com.warfarellen.netops.arena.model.InterviewTopic
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.Skill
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
    /** Interviews written by a model. */
    val custom: List<InterviewPlan> = emptyList(),
    val best: Map<String, DuelBest> = emptyMap(),
    /** The player asked to choose ready answers although a model is available. */
    val prefersChoices: Boolean = false,
    /** Answers chosen so far; null when the player writes. */
    val choices: InterviewChoices? = null,
    val isPreparing: Boolean = false,
    val run: InterviewRun? = null,
    val isReplying: Boolean = false,
    val isAssessing: Boolean = false,
    val feedback: InterviewFeedback? = null,
    val proof: Evidence? = null,
    /** What the result has changed in the company of the career game. */
    val company: LogEntry? = null,
    val unsent: String? = null,
    val error: String? = null
) {
    val plans: List<InterviewPlan> get() = custom + InterviewBank.plans
}

/** The interview: preparing the plan, the talk and the final feedback. */
class InterviewController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<InterviewUiState>,
    private val work: AiWork,
    store: AiConfigStore,
    private val ai: InterviewAi,
    private val config: () -> AiConfig,
    private val stillHere: () -> (AiWork.Handle) -> Boolean,
    private val onStarted: (id: String, retry: () -> Unit) -> Unit,
    private val award: suspend (position: String, proof: Evidence?, passed: Int, total: Int, seconds: Int) -> LogEntry?
) {
    val ui: StateFlow<InterviewUiState> = state
    private var request: Job? = null
    private var startedAt = 0L
    private fun aiConfig() = config().forActivity(AiActivity.INTERVIEW)

    private val shelf = DuelShelf(
        store, "interview", InterviewCodec::encodeAll, InterviewCodec::decodeAll, InterviewPlan::id,
        read = { state.value.custom to state.value.best }, write = { custom, best -> state.update { it.copy(custom = custom, best = best) } }
    )

    fun load() { scope.launch { shelf.load() } }
    fun setChoices(on: Boolean) = state.update { it.copy(prefersChoices = on) }
    fun delete(id: String) { scope.launch { shelf.remove(id) } }

    fun open(id: String) {
        val plan = state.value.plans.firstOrNull { it.id == id } ?: return
        val byChoice = plan.hasAnswers && (state.value.prefersChoices || !aiConfig().isConfigured)
        if (!byChoice && !aiConfig().isConfigured) {
            state.update { it.copy(error = AppText.get(R.string.ai_mode_no_model)) }
            return
        }
        request?.cancel()
        startedAt = System.currentTimeMillis()
        state.update { it.reset().copy(run = InterviewRun.start(plan), choices = if (byChoice) InterviewChoices() else null) }
    }

    /** The model writes an interview; the vacancy is optional. */
    fun generate(track: InterviewTrack, level: EngineerLevel, vacancy: String) {
        val config = aiConfig()
        if (state.value.isPreparing) return
        if (!config.isConfigured) {
            state.update { it.copy(error = AppText.get(R.string.ai_mode_no_model)) }
            return
        }
        val known = state.value.plans.filter { it.track == track }.flatMap { p -> p.topics.map { it.question } }.take(20)
        state.update { it.copy(isPreparing = true, error = null) }
        val here = stillHere()
        val id = work.start(
            AiTask.INTERVIEW, AppText.get(R.string.interview_work, level.titleRu), AppText.get(R.string.interview_step_plan),
            onStopped = { state.update { it.copy(isPreparing = false) } }
        ) {
            ai.prepare(config, track, level.titleRu, vacancy.trim(), known)
                .onSuccess { written ->
                    val plan = written.copy(id = "int_ai_${System.currentTimeMillis()}", track = track, level = level.taskDifficulty)
                    shelf.add(plan)
                    state.update { it.copy(isPreparing = false) }
                    if (here(this) && state.value.run == null) open(plan.id) else ready(AppText.get(R.string.interview_ready), "")
                }
                .onFailure { e ->
                    val text = AiErrorText.of(e)
                    state.update { it.copy(isPreparing = false, error = text) }
                    failed(text)
                }
        }
        onStarted(id) { generate(track, level, vacancy) }
    }

    /** A ready answer. */
    fun pick(index: Int) {
        val s = state.value
        val run = s.run?.takeIf { !it.isOver } ?: return
        val choices = s.choices ?: return
        val (after, next) = choices.pick(run, choices.options(run).getOrNull(index) ?: return)
        state.update { it.copy(run = next, choices = after) }
        if (next.isOver) assess()
    }

    fun say(text: String) {
        val s = state.value
        if (s.choices != null) return
        val before = s.run?.takeIf { !it.isOver } ?: return
        if (text.isBlank() || s.isReplying) return
        val run = before.say(text.trim().take(2500))
        state.update { it.copy(run = run, isReplying = true, unsent = null, error = null) }
        request = scope.launch {
            ai.reply(aiConfig(), run, levelTitle(run))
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
        s.choices?.let { c ->
            val marks = c.marks(run.plan)
            val f = InterviewFeedback(marks, "", marks.filter { it.score < 3 }.map { run.plan.topics[it.topic].title })
            scope.launch { finish(run, f, isOwnWords = false) }
            return
        }
        state.update { it.copy(isAssessing = true, error = null) }
        request = scope.launch {
            ai.assess(aiConfig(), run, levelTitle(run))
                .onSuccess { finish(run, it, isOwnWords = true) }
                .onFailure { e -> state.update { it.copy(isAssessing = false, error = AiErrorText.of(e)) } }
        }
    }

    /** A passed interview proves the topics answered well; own words prove more than choosing. */
    private suspend fun finish(run: InterviewRun, f: InterviewFeedback, isOwnWords: Boolean) {
        if (state.value.feedback != null) return
        val plan = run.plan
        val percent = f.percent(plan.topics.size)
        val good = f.marks.filter { it.score >= 3 }.mapNotNull { plan.topics.getOrNull(it.topic) }
        val proof = if (percent < DuelBest.PASS) null else Evidence(
            "interview:${plan.id}", Evidence.Mode.INTERVIEW, good.flatMap { skillsOf(it) }.toSet() + Skill.ANSWERING, plan.position,
            AppText.get(if (isOwnWords) R.string.proof_interview else R.string.proof_interview_choice, percent, good.joinToString { it.title }), Evidence.points(plan.level, isOwnWords), System.currentTimeMillis()
        )
        state.update { it.copy(isAssessing = false, feedback = f, proof = proof) }
        val company = award(plan.position, proof, good.size, plan.topics.size, ((System.currentTimeMillis() - startedAt) / 1000).toInt())
        state.update { if (it.feedback === f) it.copy(company = company) else it }
        shelf.score(plan.id, percent)
    }

    private fun levelTitle(run: InterviewRun) = (EngineerLevel.entries.firstOrNull { it.taskDifficulty == run.plan.level } ?: EngineerLevel.JUNIOR).titleRu

    fun close() {
        request?.cancel()
        state.update { it.reset() }
    }

    private fun InterviewUiState.reset() = InterviewUiState(custom = custom, best = best, prefersChoices = prefersChoices, isPreparing = isPreparing)

    companion object {
        internal fun skillsOf(topic: InterviewTopic): Set<Skill> = Skill.of("${topic.title} ${topic.question} ${topic.expects.joinToString(" ")}")
    }
}
