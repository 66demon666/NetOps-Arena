package com.warfarellen.netops.arena.ui.duel

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.CorrectionGrade
import com.warfarellen.netops.arena.data.ai.CorrectionReview
import com.warfarellen.netops.arena.data.ai.DisputeReview
import com.warfarellen.netops.arena.data.ai.LieAi
import com.warfarellen.netops.arena.data.content.LieBank
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.LieRun
import com.warfarellen.netops.arena.model.LieTask
import com.warfarellen.netops.arena.model.LieTaskCodec
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.ui.text.AiErrorText
import com.warfarellen.netops.arena.ui.text.AppText
import com.warfarellen.netops.arena.work.AiTask
import com.warfarellen.netops.arena.work.AiWork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Immutable
data class LieUiState(
    val custom: List<LieTask> = emptyList(),
    /** Tasks won at least once. */
    val won: Set<String> = emptySet(),
    val isGenerating: Boolean = false,
    val error: String? = null,
    val run: LieRun? = null,
    val isReviewing: Boolean = false,
    val review: CorrectionReview? = null,
    /** The last dispute: the statement and what the model said about it. */
    val dispute: Pair<Int, DisputeReview>? = null,
    val isDisputing: Boolean = false,
    val runError: String? = null,
    val proof: Evidence? = null,
    /** What the result has changed in the company of the career game. */
    val company: LogEntry? = null
) {
    val tasks: List<LieTask> get() = custom + LieBank.tasks
    val task: LieTask? get() = run?.let { r -> tasks.firstOrNull { it.id == r.taskId } }
}

/** "Catch the AI lying": the list, the attempt and the requests. The verdict about the place comes from [LieRun]. */
class LieController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<LieUiState>,
    private val work: AiWork,
    private val store: AiConfigStore,
    private val ai: LieAi,
    private val config: () -> AiConfig,
    /** The player is still on the page the request was made from. */
    private val stillHere: () -> (AiWork.Handle) -> Boolean,
    private val onStarted: (id: String, retry: () -> Unit) -> Unit,
    private val award: suspend (task: LieTask, proof: Evidence?, won: Boolean, seconds: Int) -> LogEntry?,
    /** Called inside the generation that has made the task with this id. */
    private val onWritten: suspend (id: String) -> Unit = {}
) {
    val ui: StateFlow<LieUiState> = state
    private var isLoaded = false
    private val saving = Mutex()
    private var request: Job? = null
    private var startedAt = 0L

    fun load() {
        if (isLoaded) return
        isLoaded = true
        scope.launch { readSaved() }
    }

    private suspend fun readSaved() {
        val saved = withContext(Dispatchers.Default) { LieTaskCodec.decodeAll(store.readCache(TASKS)) }
        val won = store.readCache(WON).split(',').filter { it.isNotBlank() }.toSet()
        state.update { s -> s.copy(custom = (s.custom + saved).distinctBy { it.id }, won = s.won + won) }
    }

    private suspend fun save(change: (LieUiState) -> LieUiState) = saving.withLock {
        // The list on disk must not be replaced by one that was never read.
        if (!isLoaded) { isLoaded = true; readSaved() }
        state.update(change)
        store.writeCache(TASKS, withContext(Dispatchers.Default) { LieTaskCodec.encodeAll(state.value.custom) })
        store.writeCache(WON, state.value.won.joinToString(","))
    }

    fun generate(topic: String, level: EngineerLevel) {
        val config = config().forActivity(AiActivity.LIE)
        if (!config.isConfigured) {
            state.update { it.copy(error = AppText.get(R.string.ai_mode_no_model)) }
            return
        }
        if (state.value.isGenerating) return
        state.update { it.copy(isGenerating = true, error = null) }
        val here = stillHere()
        val id = work.start(
            AiTask.LIE, AppText.get(R.string.lie_work, topic.trim().take(60).ifBlank { AppText.get(R.string.lie_any_topic) }), AppText.get(R.string.lie_step_truth),
            onStopped = { state.update { it.copy(isGenerating = false) } }
        ) {
            ai.generate(config, topic.trim(), level.titleRu, level.taskDifficulty) { s ->
                step(AppText.get(STEP_TEXT.getValue(s)), s.ordinal, LieAi.Step.entries.size)
            }.onSuccess { task ->
                onWritten(task.id)
                save { s -> s.copy(custom = (listOf(task) + s.custom).take(MAX_CUSTOM), isGenerating = false) }
                if (here(this) && state.value.run == null) open(task.id) else ready(task.title, task.id)
            }.onFailure { e ->
                val text = AiErrorText.of(e)
                state.update { it.copy(isGenerating = false, error = text) }
                failed(text)
            }
        }
        onStarted(id) { generate(topic, level) }
    }

    fun delete(id: String) {
        scope.launch { save { s -> s.copy(custom = s.custom.filter { it.id != id }) } }
    }

    fun open(id: String) {
        request?.cancel()
        startedAt = System.currentTimeMillis()
        state.update { it.copy(run = LieRun(id), isReviewing = false, review = null, dispute = null, isDisputing = false, runError = null, proof = null, company = null, error = null) }
    }

    fun close() {
        request?.cancel()
        state.update { it.copy(run = null, isReviewing = false, isDisputing = false) }
    }

    fun accuse(index: Int, correction: String) {
        val s = state.value
        val task = s.task ?: return
        val run = s.run?.takeIf { !it.isOver && !s.isDisputing } ?: return
        val next = run.accuse(task, index, correction.trim())
        state.update { it.copy(run = next, runError = null, dispute = null) }
        when {
            !next.isOver -> Unit
            next.isCaught && next.correction.isNotBlank() && config().forActivity(AiActivity.LIE).isConfigured -> review(task, next)
            else -> finish(task, next, isExplained = false)
        }
    }

    fun toggleCleared(index: Int) = state.update { s ->
        val task = s.task
        val run = s.run
        if (task == null || run == null || s.isDisputing) s else s.copy(run = run.toggleCleared(task, index))
    }

    fun giveUp() {
        val task = state.value.task ?: return
        val run = state.value.run?.takeIf { !it.isOver } ?: return
        request?.cancel()
        val next = run.copy(gaveUp = true)
        state.update { it.copy(run = next, isDisputing = false) }
        finish(task, next, isExplained = false)
    }

    private fun review(task: LieTask, run: LieRun) {
        state.update { it.copy(isReviewing = true) }
        // The win is already certain, so closing the page or a failed request must not cost it.
        request = scope.launch {
            var isExplained = false
            try {
                ai.reviewCorrection(config().forActivity(AiActivity.LIE), task, run.correction)
                    .onSuccess { r ->
                        isExplained = r.grade == CorrectionGrade.RIGHT
                        state.update { if (it.run == run) it.copy(review = r) else it }
                    }
                    .onFailure { e -> state.update { it.copy(runError = AiErrorText.of(e)) } }
            } finally {
                state.update { if (it.run == run) it.copy(isReviewing = false) else it }
                finish(task, run, isExplained)
            }
        }
    }

    /** The player insists that an accused statement is false: maybe the model made a second mistake. */
    fun dispute(index: Int) {
        val s = state.value
        val task = s.task ?: return
        val run = s.run?.takeIf { index in it.missed && !it.isWon && !it.gaveUp } ?: return
        val config = config().forActivity(AiActivity.LIE)
        if (s.isDisputing || !config.isConfigured) return
        val alreadyFinished = run.isOver
        state.update { it.copy(isDisputing = true, runError = null) }
        request = scope.launch {
            ai.reviewDispute(config, task.statements[index], task.title, run.correction)
                .onSuccess { d ->
                    val next = if (d.isFalse) run.copy(disputeWon = true) else run
                    state.update { it.copy(run = next, dispute = index to d, isDisputing = false) }
                    if (next.isWon) finish(task, next, isExplained = false, countAttempt = !alreadyFinished)
                }
                .onFailure { e -> state.update { it.copy(isDisputing = false, runError = AiErrorText.of(e)) } }
        }
    }

    private fun finish(task: LieTask, run: LieRun, isExplained: Boolean, countAttempt: Boolean = true) {
        val isFirstWin = run.isWon && task.id !in state.value.won
        val proof = if (!run.isWon) null else Evidence(
            "lie:${task.id}", Evidence.Mode.LIE, skillsOf(task), task.title,
            AppText.get(if (isExplained) R.string.proof_lie_explained else if (run.isClean) R.string.proof_lie_clean else R.string.proof_lie), if (run.isClean) Evidence.points(task.level, isExplained) else 1,
            System.currentTimeMillis()
        )
        state.update { if (it.run == run) it.copy(proof = proof) else it }
        val seconds = ((System.currentTimeMillis() - startedAt) / 1000).toInt()
        scope.launch {
            if (countAttempt || proof != null) {
                val company = award(task, proof, run.isWon, seconds)
                state.update { if (it.run == run) it.copy(company = company) else it }
            }
            if (isFirstWin) save { it.copy(won = it.won + task.id) }
        }
    }

    companion object {
        internal fun skillsOf(task: LieTask): Set<Skill> = Skill.of("${task.title} ${task.truth} ${task.topicId.orEmpty()}".replace('_', ' ')) + Skill.CRITICAL

        private const val TASKS = "lie_tasks"
        private const val WON = "lie_won"
        private const val MAX_CUSTOM = 60
        private val STEP_TEXT = mapOf(
            LieAi.Step.TRUTH to R.string.lie_step_truth, LieAi.Step.LIE to R.string.lie_step_lie, LieAi.Step.CHECK to R.string.lie_step_check
        )
    }
}
