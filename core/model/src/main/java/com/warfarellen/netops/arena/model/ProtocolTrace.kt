package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

/** A question asked BEFORE a step is revealed: the learner types what [actor] will be in after it. */
@Immutable
data class TracePrediction(
    val actor: String,
    val prompt: String,
    /** Accepted spellings (compared after trim/lowercase/space-collapse, "-" and "_" count as spaces). */
    val answers: List<String>
)

/** One message on the wire and the state of every actor right after it was delivered and processed. */
@Immutable
data class TraceStep(
    val from: String,
    val to: String,
    val message: String,
    val detailRu: String,
    val statesAfter: Map<String, String>,
    /** True when the message never arrives: the arrow is drawn dashed; only the sender's state changes. */
    val lost: Boolean = false,
    val predict: TracePrediction? = null
)

/** A broken run of the same protocol: the learner reads the trace and names the symptom's key state. */
@Immutable
data class TraceFault(
    val id: String,
    val titleRu: String,
    val symptomRu: String,
    val steps: List<TraceStep>,
    val questionRu: String,
    val answers: List<String>,
    val explanationRu: String
)

@Immutable
data class ProtocolTrace(
    val id: String,
    val titleRu: String,
    val rfcRef: String,
    val summaryRu: String,
    val actors: List<String>,
    val initialStates: Map<String, String>,
    val steps: List<TraceStep>,
    val faults: List<TraceFault> = emptyList()
)

/** Pure step-through logic for a trace, kept out of the UI so it can be unit-tested. */
object ProtocolStepper {

    /** States of all actors after the first [count] steps of [steps] (0 = initial). */
    fun statesAt(initial: Map<String, String>, steps: List<TraceStep>, count: Int): Map<String, String> {
        var current = initial
        for (i in 0 until count.coerceIn(0, steps.size)) {
            val s = steps[i]
            // A lost message still changes its sender (it did send it), but never the receiver.
            current = if (s.lost) current + s.statesAfter.filterKeys { it == s.from } else current + s.statesAfter
        }
        return current
    }

    /** Actors whose state changed in step [index] compared with the step before it. */
    fun changedActors(initial: Map<String, String>, steps: List<TraceStep>, index: Int): Set<String> {
        if (index !in steps.indices) return emptySet()
        val before = statesAt(initial, steps, index)
        val after = statesAt(initial, steps, index + 1)
        return after.filter { (k, v) -> before[k] != v }.keys
    }

    private val whitespace = Regex("\\s+")

    fun normalize(raw: String): String =
        raw.trim().lowercase().replace('-', ' ').replace('_', ' ').replace(whitespace, " ")

    fun isCorrect(input: String, answers: List<String>): Boolean {
        val n = normalize(input)
        return n.isNotEmpty() && answers.any { normalize(it) == n }
    }
}
