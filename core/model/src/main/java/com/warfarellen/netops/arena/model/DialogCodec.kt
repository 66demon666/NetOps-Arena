package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/** Talks written by a model are kept in the player's list. Each role keeps its own format, which older versions wrote too. */
class DialogCodec(private val role: DialogRole) {
    fun encodeAll(plans: List<DialogPlan>): String = JSONArray(plans.map { p ->
        val o = JSONObject().put("id", p.id).put("level", p.level).put("opening", p.opening)
        when (role) {
            DialogRole.CLIENT -> o.put("title", p.title).put("topic", p.about).put("client", p.character).put("ticket", p.ticket?.let(::encode)).put("problems", JSONArray(p.topics.mapNotNull { t ->
                t.problem?.let { JSONObject().put("ask", t.question).put("q", it.question).put("options", JSONArray(it.options)).put("answer", it.answer).put("idea", t.points.joinToString(" ")).put("why", it.why) }
            }))
            DialogRole.INTERVIEWER -> o.put("track", p.track.name).put("interviewer", p.character).put("company", p.about).put("position", p.title)
                .put("topics", JSONArray(p.topics.map { JSONObject().put("title", it.title).put("question", it.question).put("expects", JSONArray(it.points)) }))
            DialogRole.COLLEAGUE -> error("A free talk is not kept")
        }
    }).toString()

    /** Written talks are held in own words, so the ready lines are not kept. */
    private fun encode(t: Ticket): JSONObject = JSONObject().put("kind", t.kind.name).put("cause", t.cause)
        .put("checks", JSONArray(t.checks.map { JSONObject().put("fact", it.fact).put("sees", it.sees).put("key", it.isKey) }))
        .put("steps", JSONArray(t.steps.map { JSONObject().put("act", it.act).put("result", it.result) }))
        .put("traps", JSONArray(t.traps.map { JSONObject().put("act", it.act).put("result", it.result).put("undo", it.undo.act).put("undo_result", it.undo.result) }))

    /** Entries that cannot be held are skipped. */
    fun decodeAll(raw: String): List<DialogPlan> {
        val all = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until all.length()).mapNotNull { i -> runCatching { decode(all.getJSONObject(i)) }.getOrNull()?.takeIf { it.id.isNotBlank() && DialogGuard.problems(it).isEmpty() } }
    }

    private fun decode(o: JSONObject): DialogPlan = when (role) {
        DialogRole.CLIENT -> DialogPlan(
            role, o.getString("client"), o.getString("title"), o.getString("topic"), o.getString("opening"),
            o.getJSONArray("problems").objects().map { p ->
                DialogTopic("", p.getString("ask"), listOf(p.getString("idea")), problem = ExamProblem(p.getString("q"), p.getJSONArray("options").strings(), p.getInt("answer"), p.getString("why")))
            },
            o.getString("id"), o.getInt("level"), ticket = ticket(o.getJSONObject("ticket"))
        )
        DialogRole.INTERVIEWER -> DialogPlan(
            role, o.getString("interviewer"), o.getString("position"), o.getString("company"), o.getString("opening"),
            o.getJSONArray("topics").objects().map { DialogTopic(it.getString("title"), it.getString("question"), it.getJSONArray("expects").strings()) },
            o.getString("id"), o.getInt("level"), track = InterviewTrack.valueOf(o.getString("track"))
        )
        DialogRole.COLLEAGUE -> error("A free talk is not kept")
    }

    companion object {
        /** The format of a saved ticket is the one the model answers in. */
        fun ticket(o: JSONObject, kind: ClientKind = ClientKind.valueOf(o.getString("kind"))): Ticket {
            fun list(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()
            fun JSONObject.text(key: String) = optString(key).trim()
            return Ticket(
                kind, o.text("cause"), list("checks").map { TicketCheck(it.text("fact"), "", it.text("sees"), it.optBoolean("key")) }, list("steps").map { TicketStep(it.text("act"), "", it.text("result")) },
                list("traps").map { TicketTrap(it.text("act"), "", it.text("result"), TicketStep(it.text("undo"), "", it.text("undo_result"))) }
            )
        }
    }

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONArray.strings() = (0 until length()).map { getString(it) }
}
