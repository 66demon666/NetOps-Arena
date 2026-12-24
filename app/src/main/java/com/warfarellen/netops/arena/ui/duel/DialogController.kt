package com.warfarellen.netops.arena.ui.duel

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.AiArchive
import com.warfarellen.netops.arena.data.ArchiveKind
import com.warfarellen.netops.arena.data.ArchivedItem
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiRun
import com.warfarellen.netops.arena.data.ai.DialogAi
import com.warfarellen.netops.arena.data.ai.DialogRequest
import com.warfarellen.netops.arena.data.ai.TalkFinding
import com.warfarellen.netops.arena.data.ai.TalkReview
import com.warfarellen.netops.arena.data.ai.activity
import com.warfarellen.netops.arena.data.content.DialogBank
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Talk
import com.warfarellen.netops.arena.model.ClientKind
import com.warfarellen.netops.arena.model.DialogCodec
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogResult
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.DialogRunCodec
import com.warfarellen.netops.arena.model.DialogTopic
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.model.TicketOption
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.UUID

/** Talks of the mode: those written by a model and the best results of all. */
@Immutable
data class DialogShelf(val custom: List<DialogPlan> = emptyList(), val best: Map<String, DuelBest> = emptyMap())

@Immutable
data class DialogUiState(
    /** Who the player talks to in this mode; it never changes. */
    val role: DialogRole,
    val shelf: DialogShelf = DialogShelf(),
    /** Subject of the last ticket that was asked for. */
    val topic: String = "",
    /** The player asked to choose ready lines although a model is available. */
    val prefersChoices: Boolean = false,
    /** A model is writing a talk. */
    val isPreparing: Boolean = false,
    val run: DialogRun? = null,
    val isReplying: Boolean = false,
    /** The talk is over: the client lives on for a week, the assessor reads the answers. */
    val isFinishing: Boolean = false,
    val result: DialogResult? = null,
    val proof: Evidence? = null,
    /** What the result has changed in the company of the career game. */
    val company: LogEntry? = null,
    /** How a free talk went, instead of [result]. */
    val review: TalkReview? = null,
    val disputing: Talk.Mark? = null,
    /** A line that was not delivered: it goes back to the input field. */
    val unsent: String? = null,
    val error: String? = null,
    /** Names the talk in the archive and its requests in the log of generations. */
    val talkId: String = "",
    /** Talks in own words, finished or not. */
    val talks: List<ArchivedItem> = emptyList()
) {
    val plans: List<DialogPlan> get() = shelf.custom + DialogBank.of(role)
}

/**
 * The talks of one mode: preparing one, the talk itself and its result. Built-in ones work without a model.
 * The technical support, the interview and the talks of the career game have a controller each, so a talk of one mode
 * stays open while another mode is used.
 */
class DialogController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<DialogUiState>,
    private val work: AiWork,
    store: AiConfigStore,
    private val ai: DialogAi,
    private val config: () -> AiConfig,
    private val stillHere: () -> (AiWork.Handle) -> Boolean,
    private val onStarted: (id: String, retry: () -> Unit) -> Unit,
    private val award: suspend (plan: DialogPlan, proof: Evidence?, passed: Int, total: Int, seconds: Int) -> LogEntry?,
    private val archive: AiArchive = AiArchive.None
) {
    val ui: StateFlow<DialogUiState> = state
    private var request: Job? = null
    private var startedAt = 0L
    private val role = state.value.role
    private val isClient = role == DialogRole.CLIENT
    private fun aiConfig() = config().forActivity(role.activity)

    /** Free talks are not kept: the game remembers what came out of them. */
    private val codec = if (role.isFree) null else DialogCodec(role)
    private val kind = if (isClient) ArchiveKind.SUPPORT else ArchiveKind.INTERVIEW
    private val shelf = codec?.let { codec ->
        DuelShelf(
            store, if (isClient) "support" else "interview", codec::encodeAll, codec::decodeAll, DialogPlan::id,
            read = { state.value.shelf.let { it.custom to it.best } },
            write = { custom, best -> state.update { it.copy(shelf = DialogShelf(custom, best)) } }
        )
    }

    private var watching: Job? = null

    fun load() {
        scope.launch { shelf?.load() }
        if (codec != null && watching == null) watching = scope.launch { archive.items(kind).collect { items -> state.update { it.copy(talks = items) } } }
    }

    /** All requests of one talk are one generation in the log. */
    private fun ask(plan: DialogPlan, block: suspend CoroutineScope.() -> Unit): Job =
        scope.launch(AiRun(state.value.talkId.ifBlank { UUID.randomUUID().toString() }, AppText.get(R.string.archive_talk_run, plan.title.ifBlank { plan.character })), block = block)

    /** Saving, opening and deleting go one after another: a slow save must not bring a deleted talk or an older state back. */
    private val archiveOrder = Mutex()

    /** After every answer of the model. Closing the talk cancels its request, but not the saving of what was paid for. */
    private fun keep(run: DialogRun, result: DialogResult? = null) {
        val id = state.value.talkId
        if (codec == null || run.isByChoice || !run.hasAnswers || id.isBlank()) return
        val payload = JSONObject().put("planId", run.plan.id).put("plan", codec.encodeAll(listOf(run.plan))).put("run", DialogRunCodec.encode(run, result))
        scope.launch {
            archiveOrder.withLock { archive.save(kind, id, run.plan.title.ifBlank { run.plan.character }, payload.toString(), isDone = result != null) }
        }
    }

    /** Goes on with a saved talk or shows its result again. */
    fun resume(id: String) {
        val codec = codec ?: return
        request?.cancel()
        request = scope.launch {
            val saved = archiveOrder.withLock { archive.read(kind, id) }?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return@launch
            // The plan may have been deleted from the list since then.
            val plan = state.value.plans.firstOrNull { it.id == saved.optString("planId") } ?: codec.decodeAll(saved.optString("plan")).firstOrNull() ?: return@launch
            val (run, result) = DialogRunCodec.decode(plan, saved.optString("run")) ?: return@launch
            startedAt = System.currentTimeMillis()
            state.update { it.reset().copy(run = run, result = result, talkId = id) }
        }
    }

    fun forget(id: String) { scope.launch { archiveOrder.withLock { archive.delete(kind, id) } } }

    fun setChoices(on: Boolean) = state.update { it.copy(prefersChoices = on) }
    fun delete(plan: DialogPlan) { scope.launch { shelf?.remove(plan.id) } }

    /** [subject] is a topic or the text of a vacancy; when it is blank the model decides. */
    fun generate(subject: String, level: EngineerLevel, track: InterviewTrack = InterviewTrack.GENERAL, client: ClientKind? = null) {
        val s = state.value
        val config = aiConfig()
        if (s.isPreparing) return
        if (!config.isConfigured) return fail(R.string.ai_mode_no_model)
        val name = subject.trim().take(if (isClient) 200 else 4000)
        val known = if (isClient) s.plans.map { "${it.title} (${it.about})" }.take(30) else s.plans.filter { it.track == track }.flatMap { p -> p.topics.map { it.question } }.take(20)
        state.update { it.copy(isPreparing = true, error = null).let { n -> if (isClient) n.copy(topic = name) else n } }
        val here = stillHere()
        val firstStep = AppText.get(if (isClient) R.string.support_step_plan else R.string.interview_step_plan)
        val id = work.start(
            if (isClient) AiTask.EXPLAIN else AiTask.INTERVIEW,
            if (isClient) AppText.get(R.string.support_work, name.take(60).ifBlank { AppText.get(R.string.lie_any_topic) }) else AppText.get(R.string.interview_work, level.titleRu),
            firstStep, onStopped = { state.update { it.copy(isPreparing = false) } }
        ) {
            ai.prepare(config, DialogRequest(role, level.titleRu, name, track = track, known = known, client = client)) { step ->
                step(if (step == DialogAi.Step.PLAN) firstStep else AppText.get(R.string.support_step_check), step.ordinal, if (isClient) DialogAi.Step.entries.size else 1)
            }.onSuccess { written ->
                val plan = written.copy(id = "${if (isClient) "sup" else "int"}_ai_${System.currentTimeMillis()}", level = level.taskDifficulty)
                shelf?.add(plan)
                state.update { it.copy(isPreparing = false) }
                if (here(this) && state.value.run == null) open(plan) else ready(if (isClient) AppText.get(R.string.support_ready, plan.title) else AppText.get(R.string.interview_ready), "")
            }.onFailure { e ->
                val text = AiErrorText.of(e)
                state.update { it.copy(isPreparing = false, error = text) }
                failed(text)
            }
        }
        onStarted(id) { generate(name, level, track, client) }
    }

    fun open(plan: DialogPlan) {
        val hasModel = aiConfig().isConfigured
        val isByChoice = plan.hasAnswers && (state.value.prefersChoices || !hasModel)
        if (!isByChoice && !hasModel) return fail(R.string.ai_mode_no_model)
        request?.cancel()
        startedAt = System.currentTimeMillis()
        state.update { it.reset().copy(run = DialogRun.start(plan, isByChoice), talkId = UUID.randomUUID().toString()) }
        // In a free talk the character speaks first.
        state.value.run?.takeIf { plan.role.isFree }?.let { answer(it, it, null) }
    }

    /** Opens a free talk or returns to it. */
    fun join(plan: DialogPlan) {
        val s = state.value
        if (s.run?.plan?.id != plan.id || (s.run.lines.isEmpty() && !s.isReplying)) open(plan)
    }

    fun openNext() {
        val s = state.value
        val current = s.run?.plan?.id
        nextCase(s.plans.map { it.id }, s.shelf.best, current)?.let { id -> s.plans.first { it.id == id } }?.let(::open) ?: close()
    }

    /** A ready line about the ticket. */
    fun pick(option: TicketOption) {
        val run = state.value.run ?: return
        state.update { it.copy(run = run.pick(option, AppText.get(R.string.support_too_early))) }
    }

    /** A ready line. */
    fun pick(index: Int) {
        val run = state.value.run ?: return
        val answer = run.options.getOrNull(index) ?: return
        state.update { it.copy(run = run.pick(answer, AppText.get(R.string.explain_gave_up))) }
    }

    fun say(text: String) {
        val s = state.value
        val before = s.run?.takeIf { it.canSay } ?: return
        if (text.isBlank() || s.isReplying || s.isFinishing) return
        answer(before.say(text.trim().take(2500)), before, text)
    }

    /** The character's turn. After an error the talk goes back to [before] and [text] to the input field. */
    private fun answer(run: DialogRun, before: DialogRun, text: String?) {
        state.update { it.copy(run = run, isReplying = true, unsent = null, error = null) }
        request = ask(run.plan) {
            ai.reply(aiConfig(), run, levelTitle(run.plan))
                .onSuccess { next ->
                    state.update { it.copy(run = next, isReplying = false) }
                    keep(next)
                    // The last words of a character who ends the talk are there to be read; the player goes on by the button.
                    if (next.isOver && next.ended == null) finish()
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
        if (next.isOver) finish()
    }

    /** Ends the talk, also before its last topic; repeats the last step after an error. */
    fun finish() {
        val s = state.value
        val run = s.run?.copy(isOver = true) ?: return
        if (s.isReplying || s.isFinishing || s.result != null || s.review != null) return
        if (run.plan.role.isFree) return observe(run)
        state.update { it.copy(run = run, error = null) }
        if (run.isByChoice || !run.hasAnswers) {
            val result = when {
                run.isByChoice -> run.choiceResult()
                run.plan.role == DialogRole.CLIENT -> DialogResult.ofExam(run, emptyList())
                else -> DialogResult(emptyList(), AppText.get(R.string.interview_silent))
            }
            scope.launch { show(run, result) }
            return
        }
        state.update { it.copy(isFinishing = true) }
        request = ask(run.plan) {
            ai.finish(aiConfig(), run, levelTitle(run.plan))
                .onSuccess { show(run, it) }
                .onFailure { e -> state.update { it.copy(isFinishing = false, error = AiErrorText.of(e)) } }
        }
    }

    private fun observe(run: DialogRun) {
        if (!run.hasAnswers) return
        state.update { it.copy(run = run, isFinishing = true, error = null) }
        request = ask(run.plan) {
            ai.observe(aiConfig(), run)
                .onSuccess { r -> state.update { it.copy(isFinishing = false, review = r) } }
                .onFailure { e -> state.update { it.copy(isFinishing = false, error = AiErrorText.of(e)) } }
        }
    }

    /** The player objects to a mark of a free talk; each can be disputed once. */
    fun dispute(finding: TalkFinding, objection: String) {
        val s = state.value
        val run = s.run ?: return
        if (objection.isBlank() || s.disputing != null || finding.verdict != null) return
        state.update { it.copy(disputing = finding.mark, error = null) }
        request = ask(run.plan) {
            ai.dispute(aiConfig(), run, finding, objection.trim())
                .onSuccess { v -> state.update { u -> u.copy(disputing = null, review = u.review?.let { r -> r.copy(findings = r.findings.map { if (it.mark == finding.mark) it.copy(verdict = v) else it }) }) } }
                .onFailure { e -> state.update { it.copy(disputing = null, error = AiErrorText.of(e)) } }
        }
    }

    /** A passed talk proves what went well in it; own words prove more than choosing. */
    private suspend fun show(run: DialogRun, finished: DialogResult) {
        if (state.value.result != null) return
        val r = finished.copy(unasked = run.unasked)
        val plan = run.plan
        val percent = r.percent(plan)
        val ticket = plan.ticket
        val isFixed = ticket != null && r.ticket?.isFixed(ticket) == true
        // Fixing the problem is one more thing to pass besides the topics.
        val total = r.counted(plan) + if (ticket == null) 0 else 1
        val passed = r.good.size + if (isFixed) 1 else 0
        val proof = if (percent < DuelBest.PASS) null else {
            val isOwnWords = !run.isByChoice
            val now = System.currentTimeMillis()
            when (plan.role) {
                DialogRole.CLIENT -> Evidence(
                    "support:${plan.id}", Evidence.Mode.EXPLAIN, skillsOf(plan) + listOfNotNull(Skill.EXPLAINING.takeIf { r.good.isNotEmpty() }), plan.title,
                    AppText.get(if (isOwnWords) R.string.proof_support else R.string.proof_support_choice, plan.character, r.good.size, r.counted(plan)), Evidence.points(plan.level, isOwnWords), now
                )
                DialogRole.INTERVIEWER -> r.good.map { plan.topics[it] }.let { good ->
                    Evidence(
                        "interview:${plan.id}", Evidence.Mode.INTERVIEW, good.flatMap { skillsOf(it) }.toSet() + Skill.ANSWERING, plan.title,
                        AppText.get(if (isOwnWords) R.string.proof_interview else R.string.proof_interview_choice, percent, good.joinToString { it.title }), Evidence.points(plan.level, isOwnWords), now
                    )
                }
                DialogRole.COLLEAGUE -> null
            }
        }
        state.update { it.copy(isFinishing = false, result = r, proof = proof) }
        keep(run, r)
        val company = award(plan, proof, passed, total, ((System.currentTimeMillis() - startedAt) / 1000).toInt())
        state.update { if (it.result === r) it.copy(company = company) else it }
        shelf?.score(plan.id, percent)
    }

    private fun levelTitle(plan: DialogPlan) = (EngineerLevel.entries.firstOrNull { it.taskDifficulty == plan.level } ?: EngineerLevel.JUNIOR).titleRu
    private fun fail(text: Int) = state.update { it.copy(error = AppText.get(text)) }

    fun close() {
        request?.cancel()
        state.update { it.reset() }
    }

    private fun DialogUiState.reset() = DialogUiState(role, shelf, topic, prefersChoices, isPreparing, talks = talks)

    companion object {
        /** The id of a built-in lesson names its topic too. A ticket is passed only when its problem is found and fixed. */
        internal fun skillsOf(plan: DialogPlan): Set<Skill> = Skill.of("${plan.title} ${plan.about} ${plan.lessonId.orEmpty()}".replace('_', ' ')) + listOfNotNull(Skill.DIAGNOSTICS.takeIf { plan.ticket != null })
        internal fun skillsOf(topic: DialogTopic): Set<Skill> = Skill.of("${topic.title} ${topic.question} ${topic.points.joinToString(" ")}")
    }
}
