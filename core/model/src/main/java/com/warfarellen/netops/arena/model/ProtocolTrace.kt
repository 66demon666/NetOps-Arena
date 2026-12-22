package com.warfarellen.netops.arena.model

import androidx.compose.runtime.Immutable

/** A header field worth reading in this message: its real value and why it is set so. */
@Immutable
data class TraceField(val name: String, val value: String, val noteRu: String = "")

/** One message on the wire and the state of every actor right after it was delivered and processed. */
@Immutable
data class TraceStep(
    val from: String,
    val to: String,
    val message: String,
    val detailRu: String,
    val statesAfter: Map<String, String>,
    /** True when the message never arrives or is dropped: the arrow is drawn dashed; only the sender's state changes. */
    val lost: Boolean = false,
    val fields: List<TraceField> = emptyList()
)

/** A broken run of the same protocol, explained: what the engineer sees, why it happens and what to check. */
@Immutable
data class TraceFault(
    val id: String,
    val titleRu: String,
    val symptomRu: String,
    val steps: List<TraceStep>,
    val explanationRu: String,
    /** What the failure looks like in a show command or a capture (monospace, as printed). */
    val evidence: String = "",
    /** Actors that start this run in another state than the normal run. */
    val initialStates: Map<String, String> = emptyMap()
)

/** A state of the protocol's state machine: what it means and what moves the actor out of it. */
@Immutable
data class TraceState(val name: String, val meaningRu: String, val exitRu: String = "")

@Immutable
data class TraceTimer(val name: String, val value: String, val effectRu: String)

/** A part of the specification to read next. */
@Immutable
data class TraceLink(val label: String, val url: String)

/** Reference part of a trace, read next to the exchange. Empty in traces made before it existed. */
@Immutable
data class TraceGuide(
    val states: List<TraceState> = emptyList(),
    val timers: List<TraceTimer> = emptyList(),
    val links: List<TraceLink> = emptyList(),
    /** The topic of the course about this protocol, if there is one. */
    val topicId: String? = null
) {
    val isEmpty: Boolean get() = states.isEmpty() && timers.isEmpty()
}

@Immutable
data class ProtocolTrace(
    val id: String,
    val titleRu: String,
    val rfcRef: String,
    val summaryRu: String,
    val actors: List<String>,
    val initialStates: Map<String, String>,
    val steps: List<TraceStep>,
    val faults: List<TraceFault> = emptyList(),
    val guide: TraceGuide = TraceGuide()
) {
    /** The states a run starts from: the normal ones with the overrides of [fault]. */
    fun initialFor(fault: TraceFault?): Map<String, String> = initialStates + fault?.initialStates.orEmpty()

    /** Every state name that appears in the trace, in order of appearance. */
    fun stateNames(): List<String> =
        (initialStates.values + steps.flatMap { it.statesAfter.values } +
            faults.flatMap { f -> f.initialStates.values + f.steps.flatMap { it.statesAfter.values } })
            .filter { it.isNotBlank() }.distinctBy(ProtocolStepper::normalize)
}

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

    /** What [state] means according to the trace's reference, matched without regard to case and dashes. */
    fun describe(guide: TraceGuide, state: String): TraceState? =
        normalize(state).takeIf { it.isNotEmpty() }?.let { n -> guide.states.firstOrNull { normalize(it.name) == n } }

    private val rfcNumber = Regex("RFC\\s*(\\d{3,5})", RegexOption.IGNORE_CASE)

    /** Links to read next: the trace's own, or the RFCs named in its reference line (the number is all the code trusts). */
    fun links(t: ProtocolTrace): List<TraceLink> = t.guide.links.ifEmpty {
        rfcNumber.findAll(t.rfcRef).map { it.groupValues[1] }.distinct()
            .map { TraceLink("RFC $it", "https://www.rfc-editor.org/rfc/rfc$it") }.toList()
    }
}
