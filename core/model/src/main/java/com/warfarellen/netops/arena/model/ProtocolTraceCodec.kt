package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * JSON form of [ProtocolTrace]: what the AI returns and what is stored for custom traces.
 * Traces saved by older versions also carry "predict", "question" and "answers"; those keys are ignored.
 */
object ProtocolTraceCodec {

    fun encode(t: ProtocolTrace): JSONObject = JSONObject()
        .put("id", t.id).put("title", t.titleRu).put("rfc", t.rfcRef).put("summary", t.summaryRu)
        .put("actors", JSONArray(t.actors))
        .put("initial", JSONObject(t.initialStates))
        .put("steps", JSONArray(t.steps.map(::encodeStep)))
        .put("faults", JSONArray(t.faults.map { f ->
            JSONObject().put("id", f.id).put("title", f.titleRu).put("symptom", f.symptomRu)
                .put("steps", JSONArray(f.steps.map(::encodeStep)))
                .put("explanation", f.explanationRu).put("evidence", f.evidence).put("initial", JSONObject(f.initialStates))
        }))
        .put("guide", encodeGuide(t.guide))

    private fun encodeGuide(g: TraceGuide): JSONObject = JSONObject()
        .put("states", JSONArray(g.states.map { JSONObject().put("name", it.name).put("meaning", it.meaningRu).put("exit", it.exitRu) }))
        .put("timers", JSONArray(g.timers.map { JSONObject().put("name", it.name).put("value", it.value).put("effect", it.effectRu) }))
        .put("links", JSONArray(g.links.map { JSONObject().put("label", it.label).put("url", it.url) }))
        .apply { g.topicId?.let { put("topic", it) } }

    /** The states and timers of an AI answer or a saved trace; entries without a name or a meaning are dropped. */
    fun decodeGuide(o: JSONObject?): TraceGuide {
        if (o == null) return TraceGuide()
        return TraceGuide(
            states = o.optJSONArray("states").objects()
                .map { TraceState(it.optString("name").trim(), it.optString("meaning").trim(), it.optString("exit").trim()) }
                .filter { it.name.isNotEmpty() && it.meaningRu.isNotEmpty() }.distinctBy { ProtocolStepper.normalize(it.name) },
            timers = o.optJSONArray("timers").objects()
                .map { TraceTimer(it.optString("name").trim(), it.optString("value").trim(), it.optString("effect").trim()) }
                .filter { it.name.isNotEmpty() && it.effectRu.isNotEmpty() },
            links = o.optJSONArray("links").objects()
                .map { TraceLink(it.optString("label").trim(), it.optString("url").trim()) }
                .filter { it.label.isNotEmpty() && it.url.startsWith("https://") },
            topicId = o.optString("topic").trim().ifEmpty { null }
        )
    }

    fun encodeAll(list: List<ProtocolTrace>): String = JSONArray(list.map(::encode)).toString()

    fun decodeAll(raw: String): List<ProtocolTrace> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::decode) }
    }

    fun decode(o: JSONObject): ProtocolTrace? {
        val id = o.optString("id").trim()
        val actors = o.optJSONArray("actors").strings()
        val steps = o.optJSONArray("steps").objects().mapNotNull(::decodeStep)
        if (id.isEmpty() || actors.isEmpty() || steps.isEmpty()) return null
        val faults = o.optJSONArray("faults").objects().mapNotNull { f ->
            val fid = f.optString("id").trim()
            val fsteps = f.optJSONArray("steps").objects().mapNotNull(::decodeStep)
            if (fid.isEmpty() || fsteps.isEmpty()) null
            else TraceFault(
                fid, f.optString("title").trim(), f.optString("symptom").trim(), fsteps,
                f.optString("explanation").trim(), f.optString("evidence").trim(), f.optJSONObject("initial").stringMap()
            )
        }
        return ProtocolTrace(
            id, o.optString("title").trim(), o.optString("rfc").trim(), o.optString("summary").trim(),
            actors, o.optJSONObject("initial").stringMap(), steps, faults, decodeGuide(o.optJSONObject("guide"))
        )
    }

    private fun encodeStep(s: TraceStep): JSONObject = JSONObject()
        .put("from", s.from).put("to", s.to).put("message", s.message).put("detail", s.detailRu)
        .put("states", JSONObject(s.statesAfter)).put("lost", s.lost)
        .put("fields", JSONArray(s.fields.map { JSONObject().put("name", it.name).put("value", it.value).put("note", it.noteRu) }))

    private fun decodeStep(o: JSONObject): TraceStep? {
        val from = o.optString("from").trim()
        val to = o.optString("to").trim()
        if (from.isEmpty() || to.isEmpty()) return null
        val fields = o.optJSONArray("fields").objects()
            .map { TraceField(it.optString("name").trim(), it.optString("value").trim(), it.optString("note").trim()) }
            .filter { it.name.isNotEmpty() && it.value.isNotEmpty() }
        return TraceStep(from, to, o.optString("message").trim(), o.optString("detail").trim(), o.optJSONObject("states").stringMap(), o.optBoolean("lost", false), fields)
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONArray?.strings(): List<String> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optString(it).trim().takeIf { s -> s.isNotEmpty() } }

    private fun JSONObject?.stringMap(): Map<String, String> {
        if (this == null) return emptyMap()
        return keys().asSequence().associateWith { optString(it).trim() }
    }
}

/**
 * Code-side checks for AI-written traces. The model writes the story (actors, messages, states, wording);
 * the code removes what cannot be shown truthfully and reports what is missing.
 */
object ProtocolTraceGuard {

    /** Repairs what code can derive and drops what it cannot use. Run before [problems]. */
    fun repair(t: ProtocolTrace): ProtocolTrace {
        val faults = t.faults.map { f ->
            f.copy(steps = repairSteps(t.actors, f.steps), initialStates = f.initialStates.filter { (k, v) -> k in t.actors && v.isNotBlank() })
        }.filter { f -> f.steps.isNotEmpty() && f.titleRu.isNotBlank() && f.explanationRu.isNotBlank() && stepProblems(f.id, t.actors, f.steps).isEmpty() }
        return t.copy(steps = repairSteps(t.actors, t.steps), faults = faults)
    }

    private fun repairSteps(actors: List<String>, steps: List<TraceStep>): List<TraceStep> =
        mergeLocalSteps(steps).map { s ->
            s.copy(
                statesAfter = s.statesAfter.filterKeys { it in actors && !(s.lost && it != s.from) }.filterValues { it.isNotBlank() },
                fields = s.fields.take(MAX_FIELDS)
            )
        }

    /** A "step" from an actor to itself is a local action: its result belongs to the message that caused it. */
    private fun mergeLocalSteps(steps: List<TraceStep>): List<TraceStep> {
        val out = mutableListOf<TraceStep>()
        steps.forEach { s ->
            val prev = out.lastOrNull()
            // Nothing arrived with a lost message, so there is no message to attach the receiver's action to.
            if (s.from != s.to || prev == null || prev.lost) out += s
            else out[out.lastIndex] = prev.copy(
                detailRu = listOf(prev.detailRu, s.detailRu).filter { it.isNotBlank() }.joinToString(" "),
                statesAfter = prev.statesAfter + s.statesAfter
            )
        }
        return out
    }

    fun problems(t: ProtocolTrace): List<String> = buildList {
        if (t.id.isBlank() || t.titleRu.isBlank() || t.summaryRu.isBlank()) add("id, title and summary must be filled")
        if (t.actors.size !in 2..4 || t.actors.toSet().size != t.actors.size) add("2-4 distinct actors are required")
        if (t.initialStates.keys != t.actors.toSet() || t.initialStates.values.any { it.isBlank() }) add("initial must give a state for every actor")
        if (t.steps.size !in 2..14) add("the normal run needs 2-14 steps, got ${t.steps.size}")
        stepProblems("normal run", t.actors, t.steps).forEach(::add)
        if (t.steps.indices.none { ProtocolStepper.changedActors(t.initialStates, t.steps, it).isNotEmpty() }) add("at least one step must change the state of an actor")
        t.faults.forEach { f -> stepProblems("fault ${f.id}", t.actors, f.steps).forEach(::add) }
    }

    /** What a reference written for [t] still lacks. */
    fun guideProblems(t: ProtocolTrace, guide: TraceGuide): List<String> {
        val missing = t.stateNames().filter { ProtocolStepper.describe(guide, it) == null }
        return if (missing.isEmpty()) emptyList() else listOf("states without an explanation: ${missing.joinToString(", ")}")
    }

    private fun stepProblems(where: String, actors: List<String>, steps: List<TraceStep>): List<String> = buildList {
        steps.forEachIndexed { i, s ->
            if (s.from !in actors || s.to !in actors || s.from == s.to) add("$where, step ${i + 1}: from/to must be two different actors from the list")
            if (s.message.isBlank() || s.detailRu.isBlank()) add("$where, step ${i + 1}: message and detail must be filled")
        }
    }

    private const val MAX_FIELDS = 6
}
