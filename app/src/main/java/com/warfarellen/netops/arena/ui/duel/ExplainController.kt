package com.warfarellen.netops.arena.ui.duel

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.ExplainAi
import com.warfarellen.netops.arena.data.content.ExplainBank
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.ExplainCodec
import com.warfarellen.netops.arena.model.ExplainPlan
import com.warfarellen.netops.arena.model.ExplainResult
import com.warfarellen.netops.arena.model.ExplainRun
import com.warfarellen.netops.arena.model.Skill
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
    /** Cases written by a model. */
    val custom: List<ExplainPlan> = emptyList(),
    /** The best result of each case. */
    val best: Map<String, DuelBest> = emptyMap(),
    /** The player asked to choose ready explanations although a model is available. */
    val prefersChoices: Boolean = false,
    val isPreparing: Boolean = false,
    val plan: ExplainPlan? = null,
    /** The talk goes by ready explanations; null when the player writes. */
    val run: ExplainRun? = null,
    val talk: List<TalkLine> = emptyList(),
    /** Ideas the novice has got so far, by number of the problem. The exam decides, this only shows the way. */
    val understood: Set<Int> = emptySet(),
    val isReplying: Boolean = false,
    val isExam: Boolean = false,
    val result: ExplainResult? = null,
    val proof: Evidence? = null,
    /** What the result has changed in the company of the career game. */
    val company: LogEntry? = null,
    /** A line that was not delivered: it goes back to the input field. */
    val unsent: String? = null,
    val error: String? = null
) {
    val turns: Int get() = talk.count { it.isPlayer }
    val turnsLeft: Int get() = MAX_TURNS - turns
    val cases: List<ExplainPlan> get() = custom + ExplainBank.cases

    companion object {
        const val MAX_TURNS = 8
    }
}

/** "Explain it to me": a case, the talk and the exam. Built-in cases work without a model. */
class ExplainController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<ExplainUiState>,
    private val work: AiWork,
    store: AiConfigStore,
    private val ai: ExplainAi,
    private val config: () -> AiConfig,
    private val stillHere: () -> (AiWork.Handle) -> Boolean,
    private val onStarted: (id: String, retry: () -> Unit) -> Unit,
    private val award: suspend (topic: String, proof: Evidence?, score: Int, total: Int, seconds: Int) -> LogEntry?
) {
    val ui: StateFlow<ExplainUiState> = state
    private var request: Job? = null
    private var startedAt = 0L
    private fun aiConfig() = config().forActivity(AiActivity.EXPLAIN)

    private val shelf = DuelShelf(
        store, "explain", ExplainCodec::encodeAll, ExplainCodec::decodeAll, ExplainPlan::id,
        read = { state.value.custom to state.value.best }, write = { custom, best -> state.update { it.copy(custom = custom, best = best) } }
    )

    fun load() { scope.launch { shelf.load() } }

    /** Offers a topic from a lesson. A talk that is still going on is not thrown away. */
    fun offer(topic: String, lesson: String) {
        val s = state.value
        if (s.isPreparing || (s.plan != null && s.result == null && s.turns > 0)) return
        close()
        state.update { it.copy(topic = topic, lesson = lesson) }
    }

    /** With a blank topic the model invents the case. */
    fun generate(topic: String, level: EngineerLevel) {
        val name = topic.trim().take(200)
        val config = aiConfig()
        if (state.value.isPreparing) return
        if (!config.isConfigured) {
            state.update { it.copy(error = AppText.get(R.string.ai_mode_no_model)) }
            return
        }
        // A changed topic has nothing to do with the lesson the page was opened from.
        val lesson = state.value.lesson.takeIf { name == state.value.topic && name.isNotEmpty() }.orEmpty()
        val known = state.value.cases.map { "${it.title} (${it.topic})" }.take(30)
        state.update { it.copy(topic = name, lesson = lesson, isPreparing = true, error = null) }
        val here = stillHere()
        val id = work.start(
            AiTask.EXPLAIN, AppText.get(R.string.explain_work, name.take(60).ifBlank { AppText.get(R.string.lie_any_topic) }), AppText.get(R.string.explain_step_tasks),
            onStopped = { state.update { it.copy(isPreparing = false) } }
        ) {
            ai.prepare(config, name, level.titleRu, lesson, known) { s ->
                step(AppText.get(if (s == ExplainAi.Step.TASKS) R.string.explain_step_tasks else R.string.explain_step_check), s.ordinal, ExplainAi.Step.entries.size)
            }.onSuccess { written ->
                val plan = written.copy(id = "exp_ai_${System.currentTimeMillis()}", level = level.taskDifficulty)
                shelf.add(plan)
                state.update { it.copy(isPreparing = false) }
                if (here(this) && state.value.plan == null) open(plan.id) else ready(AppText.get(R.string.explain_ready, plan.title), "")
            }.onFailure { e ->
                val text = AiErrorText.of(e)
                state.update { it.copy(isPreparing = false, error = text) }
                failed(text)
            }
        }
        onStarted(id) { generate(name, level) }
    }

    fun setChoices(on: Boolean) = state.update { it.copy(prefersChoices = on) }

    fun open(id: String) {
        val plan = state.value.cases.firstOrNull { it.id == id } ?: return
        request?.cancel()
        startedAt = System.currentTimeMillis()
        val byChoice = plan.steps.isNotEmpty() && (state.value.prefersChoices || !aiConfig().isConfigured)
        if (!byChoice && !aiConfig().isConfigured) {
            state.update { it.copy(error = AppText.get(R.string.ai_mode_no_model)) }
            return
        }
        state.update {
            it.reset().copy(
                plan = plan, run = if (byChoice) ExplainRun() else null,
                talk = listOfNotNull(TalkLine(false, plan.opening), if (byChoice) TalkLine(false, plan.steps.first().question) else null)
            )
        }
    }

    fun delete(id: String) { scope.launch { shelf.remove(id) } }

    /** A ready explanation. */
    fun pick(index: Int) {
        val s = state.value
        val plan = s.plan ?: return
        val run = s.run?.takeIf { !it.isOver(plan) && s.result == null } ?: return
        val move = plan.steps[run.step].moves.getOrNull(index) ?: return
        val next = run.pick(plan, index)
        if (next == run) return
        val gaveUp = next.step > run.step && next.taught.last() == null
        val lines = listOfNotNull(
            TalkLine(true, move.text), TalkLine(false, if (gaveUp) move.reaction + " " + AppText.get(R.string.explain_gave_up) else move.reaction),
            plan.steps.getOrNull(next.step)?.takeIf { next.step > run.step }?.let { TalkLine(false, it.question) }
        )
        state.update { it.copy(run = next, talk = it.talk + lines) }
    }

    fun say(text: String) {
        val s = state.value
        val plan = s.plan ?: return
        if (text.isBlank() || s.run != null || s.isReplying || s.isExam || s.result != null || s.turnsLeft <= 0) return
        val talk = s.talk + TalkLine(true, text.trim().take(2000))
        state.update { it.copy(talk = talk, isReplying = true, unsent = null, error = null) }
        // After the last turn there is nothing to answer any more: the novice goes to the problems.
        if (s.turnsLeft == 1) {
            state.update { it.copy(isReplying = false) }
            exam()
            return
        }
        request = scope.launch {
            ai.reply(aiConfig(), plan, talk)
                .onSuccess { r -> state.update { it.copy(talk = talk + TalkLine(false, r.text), understood = r.understood, isReplying = false) } }
                .onFailure { e -> state.update { it.copy(talk = s.talk, isReplying = false, unsent = text, error = AiErrorText.of(e)) } }
        }
    }

    fun exam() {
        val s = state.value
        val plan = s.plan ?: return
        if (s.isReplying || s.isExam || s.result != null || s.turns == 0) return
        if (s.run != null) {
            if (s.run.isOver(plan)) scope.launch { finish(plan, s.run.result(plan), isOwnWords = false) }
            return
        }
        state.update { it.copy(isExam = true, error = null) }
        request = scope.launch {
            ai.exam(aiConfig(), plan, s.talk)
                .onSuccess { finish(plan, it, isOwnWords = true) }
                .onFailure { e -> state.update { it.copy(isExam = false, error = AiErrorText.of(e)) } }
        }
    }

    /** Two problems of three solved by the novice prove that the explanation works; own words prove more than choosing. */
    private suspend fun finish(plan: ExplainPlan, r: ExplainResult, isOwnWords: Boolean) {
        if (state.value.result != null) return
        val percent = r.score * 100 / r.solved.size
        val proof = if (percent < DuelBest.PASS) null else Evidence(
            "explain:${plan.id}", Evidence.Mode.EXPLAIN, skillsOf(plan), plan.title,
            AppText.get(if (isOwnWords) R.string.proof_explain else R.string.proof_explain_choice, plan.novice.ifBlank { AppText.get(R.string.explain_novice) }, r.score, r.solved.size),
            Evidence.points(plan.level, isOwnWords), System.currentTimeMillis()
        )
        state.update { it.copy(isExam = false, result = r, proof = proof) }
        val company = award(plan.title, proof, r.score, r.solved.size, ((System.currentTimeMillis() - startedAt) / 1000).toInt())
        state.update { if (it.result === r) it.copy(company = company) else it }
        shelf.score(plan.id, percent)
    }

    fun close() {
        request?.cancel()
        state.update { it.reset() }
    }

    private fun ExplainUiState.reset() = ExplainUiState(topic = topic, lesson = lesson, custom = custom, best = best, prefersChoices = prefersChoices, isPreparing = isPreparing)

    companion object {
        /** The id of a built-in lesson names its topic too. */
        internal fun skillsOf(plan: ExplainPlan): Set<Skill> = Skill.of("${plan.title} ${plan.topic} ${plan.lessonId.orEmpty()}".replace('_', ' ')) + Skill.EXPLAINING
    }
}
