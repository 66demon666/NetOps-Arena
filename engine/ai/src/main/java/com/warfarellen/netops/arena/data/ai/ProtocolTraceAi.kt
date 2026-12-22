package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.ProtocolStepper
import com.warfarellen.netops.arena.model.ProtocolTrace
import com.warfarellen.netops.arena.model.ProtocolTraceCodec
import com.warfarellen.netops.arena.model.ProtocolTraceGuard
import com.warfarellen.netops.arena.model.TraceFault
import org.json.JSONObject

/** The learner's position in the protocol debugger. [results]: step index of a prediction -> answered correctly. */
data class StepperProgress(
    val fault: TraceFault?,
    val shown: Int,
    val results: Map<Int, Boolean>,
    val diagnosisDone: Boolean
)

/** What the AI may know about the debugger screen: the same things the learner sees, never an unrevealed answer. */
object StepperSnapshot {
    fun listText(traces: List<ProtocolTrace>): String =
        "Protocol debugger, trace list. Available (id: title, broken runs): " +
            traces.joinToString("; ") { "${it.id}: ${it.titleRu}, ${it.faults.size} faults" }

    fun text(t: ProtocolTrace, p: StepperProgress): String = buildString {
        val steps = p.fault?.steps ?: t.steps
        val shown = p.shown.coerceIn(0, steps.size)
        appendLine("Protocol debugger: ${t.titleRu} (${t.rfcRef}). Run: ${p.fault?.let { "broken - ${it.titleRu}" } ?: "normal"}. Step $shown of ${steps.size}.")
        p.fault?.let { appendLine("Symptom shown to the learner: ${it.symptomRu}") }
        val states = ProtocolStepper.statesAt(t.initialStates, steps, shown)
        appendLine("States now: " + t.actors.joinToString("; ") { "$it=${states[it].orEmpty().ifBlank { "-" }}" })
        if (shown > 0) {
            val last = steps[shown - 1]
            appendLine("Last message: ${last.from} -> ${last.to}: ${last.message}${if (last.lost) " (lost)" else ""}. ${last.detailRu}")
        }
        val next = steps.getOrNull(shown)
        val pending = next?.predict?.takeIf { p.fault == null && !p.results.containsKey(shown) }
        if (pending != null) appendLine("Waiting for the learner's prediction before step ${shown + 1} (${next.from} -> ${next.to}: ${next.message}): ${pending.prompt}")
        if (p.fault == null && p.results.isNotEmpty()) appendLine("Predictions so far: ${p.results.count { it.value }} correct of ${p.results.size}.")
        if (p.fault != null && shown == steps.size) {
            appendLine("Diagnosis question: ${p.fault.questionRu}")
            appendLine(if (p.diagnosisDone) "The learner has already answered it." else "Not answered yet.")
        }
    }.trim()

    /** Extra material for an explanation; the diagnosis explanation only after the learner answered. */
    fun reference(t: ProtocolTrace, p: StepperProgress): String = buildString {
        val steps = p.fault?.steps ?: t.steps
        steps.take(p.shown.coerceIn(0, steps.size)).forEachIndexed { i, s -> appendLine("${i + 1}. ${s.from} -> ${s.to}: ${s.message}. ${s.detailRu}") }
        if (p.fault != null && p.diagnosisDone) appendLine("Diagnosis: ${p.fault.answers.firstOrNull()}. ${p.fault.explanationRu}")
    }.trim()
}

/** AI side of the protocol debugger: new traces (checked and repaired by code) and a coach for the current position. */
class ProtocolTraceAi(private val client: LiveNetworkSimulatorClient) {

    suspend fun generateTrace(config: AiConfig, request: String, levelTitle: String): Result<ProtocolTrace> {
        var problems: List<String> = emptyList()
        var failure: Throwable? = null
        repeat(2) {
            val raw = client.completeJson(config, GENERATION_SYSTEM, listOf(SimTurnMessage("user", generationPrompt(request, levelTitle, problems))), temperature = 0.7)
            val trace = raw.mapCatching { parseTrace(it) }
            trace.onFailure { failure = it }
            val t = trace.getOrNull() ?: return@repeat
            problems = ProtocolTraceGuard.problems(t) + listOfNotNull(requestProblem(request, t))
            if (problems.isEmpty()) return Result.success(t)
            failure = InvalidGeneratedContentException("protocol trace", problems)
        }
        return Result.failure(failure ?: IllegalStateException("No answer"))
    }

    /** [hint] true: a nudge without the answer; false: an explanation of what has been revealed. */
    suspend fun coach(config: AiConfig, trace: ProtocolTrace, progress: StepperProgress, hint: Boolean): Result<String> =
        client.completeJson(config, COACH_SYSTEM, listOf(SimTurnMessage("user", coachPrompt(trace, progress, hint))), temperature = 0.4)
            .mapCatching { JSONObject(it).optString("text").trim().ifBlank { error("Empty answer") } }

    companion object {
        const val GENERATION_SYSTEM =
            "You are a protocol trainer. You design step-by-step protocol traces: messages between actors and the state of every actor after each message. Reply with JSON only."
        const val COACH_SYSTEM =
            "You are a patient network-protocol coach inside a step-through protocol debugger. Reply with JSON {\"text\": \"...\"} only."

        fun generationPrompt(request: String, levelTitle: String, problems: List<String>): String = buildString {
            appendLine("Design ONE protocol trace. Request: \"${request.ifBlank { "a protocol exchange that engineers often get wrong" }}\". Learner level: $levelTitle.")
            appendLine("Rules:")
            appendLine("- 2-4 actors (for example Client, Server, R1, R2); 'initial' gives each actor's starting state; 5-10 normal steps that follow the protocol from start to a finished state (set-up, exchange, refresh or teardown); only a protocol that is nothing but a request and a reply, such as RARP, may have 2-4; never pad with invented messages; every step has from, to, message (as on the wire), detail (what happens and why), states (new state of the actors that change; {} when nobody changes).")
            appendLine("- A step is always a message between two DIFFERENT actors. A local action (applying an address, a timer) is not a step: put the state it leads to into the step of the message that caused it.")
            appendLine("- 1-3 steps carry a 'predict' about a state that CHANGES in that step: {\"actor\",\"prompt\",\"answers\"}; the app replaces answers by the real state, so the states must be right.")
            appendLine("- 1-2 'faults': a broken run of the same protocol (same actors, own steps, 1-10; a lost message has \"lost\": true) with symptom, question ('which state ... ?') and answers: ONLY the right state (one exact state name from the end of the broken run), not a list of options to choose from; plus explanation.")
            appendLine("- State names are short protocol states as in the RFC (ESTABLISHED, Init, Full, ...).")
            if (problems.isNotEmpty()) appendLine("Your previous attempt was rejected: ${problems.joinToString("; ")}. Fix this.")
            appendLine("""Reply JSON: {"id":"trace_xxx","title":"...","rfc":"RFC ...","summary":"...","actors":["A","B"],"initial":{"A":"CLOSED","B":"LISTEN"},"steps":[{"from":"A","to":"B","message":"SYN","detail":"...","states":{"A":"SYN-SENT"},"lost":false,"predict":{"actor":"B","prompt":"...","answers":["SYN-RECEIVED"]}}],"faults":[{"id":"f1","title":"...","symptom":"...","steps":[],"question":"...","answers":["..."],"explanation":"..."}]}""")
            append(AiLanguage.directive())
        }

        fun requestProblem(request: String, t: ProtocolTrace): String? =
            RequestMatch.problem(request, listOf(t.titleRu, t.summaryRu) + t.steps.map { it.message })

        fun parseTrace(raw: String): ProtocolTrace {
            val json = runCatching { JSONObject(raw) }.getOrElse { error("The AI did not return JSON") }
            val decoded = ProtocolTraceCodec.decode(json) ?: error("The AI returned an empty trace")
            val id = "ai_" + decoded.id.lowercase().filter { it.isLetterOrDigit() || it == '_' }.take(24).ifBlank { "trace" } +
                "_" + java.util.UUID.randomUUID().toString().take(5)
            return ProtocolTraceGuard.repair(decoded.copy(id = id))
        }

        fun coachPrompt(t: ProtocolTrace, p: StepperProgress, hint: Boolean): String = buildString {
            appendLine(StepperSnapshot.text(t, p))
            if (hint) {
                appendLine("Give a HINT in 2-4 sentences about what to look at in the current states and messages, and ask one leading question.")
                appendLine("Never state the state the learner is asked to predict or diagnose, and do not describe messages that are not shown yet.")
            } else {
                appendLine("Explain what has happened so far in 4-8 sentences: why each state changed, using this reference. Do not reveal an unanswered prediction or diagnosis.")
                appendLine("Reference (already shown to the learner):")
                appendLine(StepperSnapshot.reference(t, p))
            }
            appendLine("""Reply JSON: {"text": "..."}""")
            append(AiLanguage.directive())
        }
    }
}

/** Graded hints: each request for a hint on the same task moves one rung up; the rung is chosen by code, the wording by the model. */
object HintLadder {
    const val MAX_LEVEL = 3

    fun instruction(level: Int): String = when (level.coerceIn(1, MAX_LEVEL)) {
        1 -> "Hint level 1 of 3: only name the concept or area to think about. No data from the task, no method."
        2 -> "Hint level 2 of 3: point to the exact part of the shown data (a line of the output, an option, a state) to look at, and ask a leading question. Do not say what it means."
        else -> "Hint level 3 of 3: describe the method step by step, still without stating the final answer or the exact value to enter. If the player is still stuck, offer to explain after the answer is revealed."
    }

    /** The next level for [key], updating [counters]. */
    fun next(counters: MutableMap<String, Int>, key: String): Int {
        val level = ((counters[key] ?: 0) + 1).coerceAtMost(MAX_LEVEL)
        counters[key] = level
        return level
    }
}
