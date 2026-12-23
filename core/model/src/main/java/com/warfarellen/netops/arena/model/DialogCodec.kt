package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/** Talks written by a model are kept in the player's list. Each role keeps its own format, which older versions wrote too. */
class DialogCodec(private val role: DialogRole) {
    fun encodeAll(plans: List<DialogPlan>): String = JSONArray(plans.map { p ->
        val o = JSONObject().put("id", p.id).put("level", p.level).put("opening", p.opening)
        when (role) {
            DialogRole.NOVICE -> o.put("title", p.title).put("topic", p.about).put("novice", p.character).put("problems", JSONArray(p.topics.mapNotNull { t ->
                t.problem?.let { JSONObject().put("ask", t.question).put("q", it.question).put("options", JSONArray(it.options)).put("answer", it.answer).put("idea", t.points.joinToString(" ")).put("why", it.why) }
            }))
            DialogRole.INTERVIEWER -> o.put("track", p.track.name).put("interviewer", p.character).put("company", p.about).put("position", p.title)
                .put("topics", JSONArray(p.topics.map { JSONObject().put("title", it.title).put("question", it.question).put("expects", JSONArray(it.points)) }))
            DialogRole.COLLEAGUE -> error("A free talk is not kept")
        }
    }).toString()

    /** Entries that cannot be held are skipped. */
    fun decodeAll(raw: String): List<DialogPlan> {
        val all = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until all.length()).mapNotNull { i -> runCatching { decode(all.getJSONObject(i)) }.getOrNull()?.takeIf { it.id.isNotBlank() && DialogGuard.problems(it).isEmpty() } }
    }

    private fun decode(o: JSONObject): DialogPlan = when (role) {
        DialogRole.NOVICE -> DialogPlan(
            role, o.getString("novice"), o.getString("title"), o.getString("topic"), o.getString("opening"),
            o.getJSONArray("problems").objects().map { p ->
                // Cases of older versions have no prepared questions.
                DialogTopic("", p.optString("ask").ifBlank { p.getString("q") }, listOf(p.getString("idea")), problem = ExamProblem(p.getString("q"), p.getJSONArray("options").strings(), p.getInt("answer"), p.getString("why")))
            },
            o.getString("id"), o.getInt("level")
        )
        DialogRole.INTERVIEWER -> DialogPlan(
            role, o.getString("interviewer"), o.getString("position"), o.getString("company"), o.getString("opening"),
            o.getJSONArray("topics").objects().map { DialogTopic(it.getString("title"), it.getString("question"), it.getJSONArray("expects").strings()) },
            o.getString("id"), o.getInt("level"), track = InterviewTrack.valueOf(o.getString("track"))
        )
        DialogRole.COLLEAGUE -> error("A free talk is not kept")
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
}
