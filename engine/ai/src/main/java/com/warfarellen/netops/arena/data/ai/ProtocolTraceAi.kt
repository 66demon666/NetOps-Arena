package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.ProtocolStepper
import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.ProtocolTraceCodec
import com.warfarellen.netops.arena.model.ProtocolTraceGuard
import com.warfarellen.netops.arena.model.TraceFault
import com.warfarellen.netops.arena.model.TraceGuide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What is open in the protocol debugger: the run ([fault] null = normal) and how many of its messages have been delivered. */
data class StepperProgress(val fault: TraceFault?, val shown: Int)

/** The debugger screen as text for the AI. It is reference material, so nothing in it is hidden from the reader or the model. */
object StepperSnapshot {
    fun listText(traces: List<ProtocolTrace>): String =
        "Protocol debugger, trace list. Available (id: title, broken runs): " +
            traces.joinToString("; ") { "${it.id}: ${it.titleRu}, ${it.faults.size} faults" }

    fun text(t: ProtocolTrace, p: StepperProgress): String = buildString {
        val steps = p.fault?.steps ?: t.steps
        val shown = p.shown.coerceIn(0, steps.size)
        appendLine("Protocol debugger (reference, no questions): ${t.titleRu} (${t.rfcRef}). Run: ${p.fault?.let { "broken - ${it.titleRu}" } ?: "normal"}. Step $shown of ${steps.size}.")
        p.fault?.let { appendLine("Symptom: ${it.symptomRu}\nCause and checks: ${it.explanationRu}") }
        val initial = t.initialFor(p.fault)
        val states = ProtocolStepper.statesAt(initial, steps, shown)
        appendLine("States now: " + t.actors.joinToString("; ") { "$it=${states[it].orEmpty().ifBlank { "-" }}" })
        steps.getOrNull(shown - 1)?.let { last ->
            val before = ProtocolStepper.statesAt(initial, steps, shown - 1)
            appendLine("Current message: ${last.from} -> ${last.to}: ${last.message}${if (last.lost) " (lost or dropped)" else ""}. ${last.detailRu}")
            val changed = ProtocolStepper.changedActors(initial, steps, shown - 1)
            if (changed.isNotEmpty()) appendLine("State changes: " + changed.joinToString("; ") { "$it: ${before[it]} -> ${states[it]}" })
            if (last.fields.isNotEmpty()) appendLine("Fields: " + last.fields.joinToString("; ") { "${it.name}=${it.value}" })
        }
    }.trim()

    /** The whole run, one line per message. */
    fun run(t: ProtocolTrace, fault: TraceFault?): String =
        (fault?.steps ?: t.steps).mapIndexed { i, s ->
            "${i + 1}. ${s.from} -> ${s.to}: ${s.message}${if (s.lost) " (lost or dropped)" else ""}. ${s.detailRu}" +
                if (s.statesAfter.isEmpty()) "" else " States: ${s.statesAfter.entries.joinToString { (k, v) -> "$k=$v" }}"
        }.joinToString("\n")
}

/** AI side of the protocol debugger: new traces (checked by code), their reference part, and answers about the open step. */
class ProtocolTraceAi(private val client: LiveNetworkSimulatorClient) {

    /** A new trace with its reference. A failed reference does not lose the trace: it can be requested again with [writeGuide]. */
    suspend fun generateTrace(config: AiConfig, request: String, levelTitle: String): Result<ProtocolTrace> =
        withContext(Dispatchers.Default) {
            generateExchange(config, request, levelTitle).map { t -> t.copy(guide = askGuide(config, t).getOrDefault(TraceGuide())) }
        }

    private suspend fun generateExchange(config: AiConfig, request: String, levelTitle: String): Result<ProtocolTrace> {
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        repeat(2) {
            val raw = client.completeJson(config, AiPrompt.TRACE_SYSTEM.text(), listOf(SimTurnMessage("user", generationPrompt(request, levelTitle, problems) + (if (problems.isEmpty()) AiErrors.retryNote(failure) else ""))), temperature = 0.7)
            val trace = raw.parsing { parseTrace(it) }
            trace.onFailure { if (!AiErrors.of(it).kind.canRetry) return Result.failure(it) else failure = it }
            val t = trace.getOrNull() ?: return@repeat
            problems = ProtocolTraceGuard.problems(t) + listOfNotNull(requestProblem(request, t))
            if (problems.isEmpty()) return Result.success(t)
            failure = InvalidGeneratedContentException("protocol trace", problems)
        }
        return Result.failure(failure ?: IllegalStateException("No answer"))
    }

    /** The state machine and timers for [trace]; an incomplete answer is asked for once more, then used as it is. */
    suspend fun writeGuide(config: AiConfig, trace: ProtocolTrace): Result<TraceGuide> = withContext(Dispatchers.Default) { askGuide(config, trace) }

    private suspend fun askGuide(config: AiConfig, trace: ProtocolTrace): Result<TraceGuide> {
        var best = TraceGuide()
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        repeat(2) {
            client.completeJson(config, AiPrompt.TRACE_GUIDE_SYSTEM.text(), listOf(SimTurnMessage("user", guidePrompt(trace, problems))), temperature = 0.3)
                .parsing { parseGuide(it) }
                .onFailure { if (!AiErrors.of(it).kind.canRetry && best.states.isEmpty()) return Result.failure(it) else failure = it }
                .onSuccess { g ->
                    if (g.states.size >= best.states.size) best = g
                    problems = ProtocolTraceGuard.guideProblems(trace, best)
                    if (problems.isEmpty()) return Result.success(best)
                }
        }
        return if (best.states.isNotEmpty()) Result.success(best) else Result.failure(failure ?: IllegalStateException("No answer"))
    }

    /** A deeper explanation of the open step, or the answer to the reader's own [question] about it. */
    suspend fun explain(config: AiConfig, trace: ProtocolTrace, progress: StepperProgress, question: String): Result<String> =
        AiStages.retrying(attempts = 2) {
            client.completeJson(config, AiPrompt.TRACE_EXPLAIN_SYSTEM.text(), listOf(SimTurnMessage("user", explainPrompt(trace, progress, question))), temperature = 0.4)
                .parsing { raw -> JSONObject(raw).optString("text").trim().ifBlank { throw AiErrors.empty() } }
        }

    companion object {
        fun generationPrompt(request: String, levelTitle: String, problems: List<String>): String =
            AiPrompt.TRACE.text("request" to request, "level" to levelTitle, "problems" to problems.joinToString("; "))

        fun guidePrompt(t: ProtocolTrace, problems: List<String>): String = AiPrompt.TRACE_GUIDE.text(
            "title" to t.titleRu, "rfc" to t.rfcRef, "exchange" to StepperSnapshot.run(t, null), "states" to t.stateNames().joinToString(", "),
            "problems" to problems.joinToString("; ")
        )

        fun requestProblem(request: String, t: ProtocolTrace): String? =
            RequestMatch.problem(request, listOf(t.titleRu, t.summaryRu) + t.steps.map { it.message })

        fun parseTrace(raw: String): ProtocolTrace {
            val json = runCatching { JSONObject(raw) }.getOrElse { error("The AI did not return JSON") }
            val decoded = ProtocolTraceCodec.decode(json) ?: error("The AI returned an empty trace")
            val id = "ai_" + decoded.id.lowercase().filter { it.isLetterOrDigit() || it == '_' }.take(24).ifBlank { "trace" } +
                "_" + java.util.UUID.randomUUID().toString().take(5)
            return ProtocolTraceGuard.repair(decoded.copy(id = id))
        }

        /** Links and the topic are the app's own data, so whatever the model puts there is ignored. */
        fun parseGuide(raw: String): TraceGuide {
            val json = runCatching { JSONObject(raw) }.getOrElse { error("The AI did not return JSON") }
            return ProtocolTraceCodec.decodeGuide(json).copy(links = emptyList(), topicId = null)
        }

        fun explainPrompt(t: ProtocolTrace, p: StepperProgress, question: String): String = AiPrompt.TRACE_EXPLAIN.text(
            "screen" to StepperSnapshot.text(t, p), "exchange" to StepperSnapshot.run(t, p.fault),
            "question" to question.trim().take(MAX_QUESTION), "started" to (p.shown > 0)
        )

        private const val MAX_QUESTION = 500
    }
}

/** Graded hints: each request for a hint on the same task moves one rung up; the rung is chosen by code, the wording by the model. */
object HintLadder {
    const val MAX_LEVEL = 3

    fun instruction(level: Int): String =
        level.coerceIn(1, MAX_LEVEL).let { AiPrompt.ASSISTANT_HINT.text("first" to (it == 1), "second" to (it == 2), "third" to (it == 3)) }

    /** The next level for [key], updating [counters]. */
    fun next(counters: MutableMap<String, Int>, key: String): Int {
        val level = ((counters[key] ?: 0) + 1).coerceAtMost(MAX_LEVEL)
        counters[key] = level
        return level
    }
}
