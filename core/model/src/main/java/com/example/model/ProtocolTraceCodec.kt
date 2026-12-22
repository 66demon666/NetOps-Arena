package com.example.model

import org.json.JSONArray
import org.json.JSONObject

/** JSON form of [ProtocolTrace]: what the AI returns and what is stored for custom traces. */
object ProtocolTraceCodec {

    fun encode(t: ProtocolTrace): JSONObject = JSONObject()
        .put("id", t.id).put("title", t.titleRu).put("rfc", t.rfcRef).put("summary", t.summaryRu)
        .put("actors", JSONArray(t.actors))
        .put("initial", JSONObject(t.initialStates))
        .put("steps", JSONArray(t.steps.map(::encodeStep)))
        .put("faults", JSONArray(t.faults.map { f ->
            JSONObject().put("id", f.id).put("title", f.titleRu).put("symptom", f.symptomRu)
                .put("steps", JSONArray(f.steps.map(::encodeStep)))
                .put("question", f.questionRu).put("answers", JSONArray(f.answers)).put("explanation", f.explanationRu)
        }))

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
                f.optString("question").trim(), f.optJSONArray("answers").strings(), f.optString("explanation").trim()
            )
        }
        return ProtocolTrace(
            id, o.optString("title").trim(), o.optString("rfc").trim(), o.optString("summary").trim(),
            actors, o.optJSONObject("initial").stringMap(), steps, faults
        )
    }

    private fun encodeStep(s: TraceStep): JSONObject = JSONObject()
        .put("from", s.from).put("to", s.to).put("message", s.message).put("detail", s.detailRu)
        .put("states", JSONObject(s.statesAfter)).put("lost", s.lost)
        .apply { s.predict?.let { p -> put("predict", JSONObject().put("actor", p.actor).put("prompt", p.prompt).put("answers", JSONArray(p.answers))) } }

    private fun decodeStep(o: JSONObject): TraceStep? {
        val from = o.optString("from").trim()
        val to = o.optString("to").trim()
        if (from.isEmpty() || to.isEmpty()) return null
        val predict = o.optJSONObject("predict")?.let { p ->
            val actor = p.optString("actor").trim()
            if (actor.isEmpty()) null else TracePrediction(actor, p.optString("prompt").trim(), p.optJSONArray("answers").strings())
        }
        return TraceStep(from, to, o.optString("message").trim(), o.optString("detail").trim(), o.optJSONObject("states").stringMap(), o.optBoolean("lost", false), predict)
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
 * Code-side truth for AI-written traces. The model writes the story (actors, messages, states, wording); everything
 * the app grades is derived from the states by code: prediction answers are the real state after the step,
 * and a fault is kept only if its diagnosis answer is a state that really occurs in the broken run.
 */
object ProtocolTraceGuard {

    /** Repairs what code can derive and drops what it cannot trust. Run before [problems]. */
    fun repair(t: ProtocolTrace): ProtocolTrace {
        val steps = repairSteps(t.actors, t.initialStates, t.steps)
        val faults = t.faults.mapNotNull { f ->
            val fs = repairSteps(t.actors, t.initialStates, f.steps)
            val finalStates = ProtocolStepper.statesAt(t.initialStates, fs, fs.size).values
            val answers = f.answers.filter { a -> finalStates.any { ProtocolStepper.normalize(it) == ProtocolStepper.normalize(a) } }
            if (fs.size < 3 || answers.isEmpty() || f.questionRu.isBlank()) null else f.copy(steps = fs, answers = answers)
        }
        return t.copy(steps = steps, faults = faults)
    }

    private fun repairSteps(actors: List<String>, initial: Map<String, String>, steps: List<TraceStep>): List<TraceStep> {
        val cleaned = steps.map { s -> s.copy(statesAfter = s.statesAfter.filterKeys { it in actors }.filterValues { it.isNotBlank() }) }
        var predictions = 0
        return cleaned.mapIndexed { i, s ->
            val p = s.predict
            if (p == null) s
            else {
                val before = ProtocolStepper.statesAt(initial, cleaned, i)[p.actor]
                val after = ProtocolStepper.statesAt(initial, cleaned, i + 1)[p.actor]
                // Only a state that really changes can be predicted, and the answer is the state itself (code, not the model).
                if (p.actor !in actors || after.isNullOrBlank() || after == before || predictions >= MAX_PREDICTIONS || p.prompt.isBlank()) s.copy(predict = null)
                else { predictions++; s.copy(predict = p.copy(answers = listOf(after))) }
            }
        }
    }

    fun problems(t: ProtocolTrace): List<String> = buildList {
        if (t.id.isBlank() || t.titleRu.isBlank() || t.summaryRu.isBlank()) add("id, title and summary must be filled")
        if (t.actors.size !in 2..4 || t.actors.toSet().size != t.actors.size) add("2-4 distinct actors are required")
        if (t.initialStates.keys != t.actors.toSet() || t.initialStates.values.any { it.isBlank() }) add("initial must give a state for every actor")
        if (t.steps.size !in 4..14) add("the normal run needs 4-14 steps, got ${t.steps.size}")
        stepProblems("normal run", t.actors, t.steps).forEach(::add)
        if (t.steps.none { it.predict != null }) add("at least one step must have a prediction about a changing state")
        t.faults.forEach { f -> stepProblems("fault ${f.id}", t.actors, f.steps).forEach(::add) }
    }

    private fun stepProblems(where: String, actors: List<String>, steps: List<TraceStep>): List<String> = buildList {
        steps.forEachIndexed { i, s ->
            if (s.from !in actors || s.to !in actors || s.from == s.to) add("$where, step ${i + 1}: from/to must be two different actors from the list")
            if (s.message.isBlank() || s.detailRu.isBlank()) add("$where, step ${i + 1}: message and detail must be filled")
            if (s.statesAfter.isEmpty()) add("$where, step ${i + 1}: states must be given")
        }
    }

    private const val MAX_PREDICTIONS = 4
}
