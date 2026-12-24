package com.warfarellen.netops.arena.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * A talk held in the player's own words, and its result once it is over. The plan is kept with the talks themselves, so
 * only what has happened is written. A talk by choice is not kept: it costs nothing to repeat.
 */
object DialogRunCodec {
    fun encode(run: DialogRun, result: DialogResult?): String = JSONObject()
        .put("lines", JSONArray(run.lines.map { l ->
            JSONObject().put("player", l.isPlayer).put("text", l.text).put("topic", l.topic).put("question", l.question)
                .put("notes", JSONArray(l.notes.map { JSONObject().put("kind", it.kind.name).put("text", it.text) }))
        }))
        .put("topic", run.topic).put("followUps", run.followUps)
        .put("noted", JSONArray(run.noted.map { JSONObject().put("topic", it.topic).put("point", it.point).put("quote", it.quote) }))
        .put("over", run.isOver).put("secret", run.isSecretTold).put("ticket", run.ticket?.let(::encode)).put("ended", run.ended?.name)
        .put("result", result?.let(::encode))
        .toString()

    /** Null when the text cannot be read or does not fit [plan]. */
    fun decode(plan: DialogPlan, json: String): Pair<DialogRun, DialogResult?>? = runCatching {
        val o = JSONObject(json)
        val run = DialogRun(
            plan,
            o.getJSONArray("lines").objects().map { l ->
                DialogLine(l.getBoolean("player"), l.getString("text"), l.getInt("topic"), l.getString("question"), l.getJSONArray("notes").objects().map { TicketNote(TicketNote.Kind.valueOf(it.getString("kind")), it.getString("text")) })
            },
            o.getInt("topic"), o.getInt("followUps"), o.getJSONArray("noted").objects().map { NotedPoint(it.getInt("topic"), it.getInt("point"), it.getString("quote")) },
            isOver = o.getBoolean("over"), isSecretTold = o.getBoolean("secret"), ticket = o.optJSONObject("ticket")?.let(::ticket),
            ended = if (o.has("ended")) DialogRun.End.valueOf(o.getString("ended")) else null
        )
        val result = o.optJSONObject("result")?.let(::result)
        require(run.lines.all { it.topic in DialogLine.TICKET until plan.topics.size } && run.topic in DialogLine.TICKET until plan.topics.size)
        require(result == null || result.marks.all { it.topic in plan.topics.indices })
        run to result
    }.getOrNull()

    private fun encode(t: TicketState) = JSONObject().put("patience", t.patience).put("seen", JSONArray(t.seen)).put("done", t.done)
        .put("broken", JSONArray(t.broken)).put("undone", JSONArray(t.undone)).put("harmless", t.harmless)

    private fun ticket(o: JSONObject) =
        TicketState(o.getInt("patience"), o.ints("seen").toSet(), o.getInt("done"), o.ints("broken").toSet(), o.ints("undone").toSet(), harmless = o.getInt("harmless"))

    private fun encode(r: DialogResult): JSONObject = JSONObject().put("summary", r.summary).put("advice", JSONArray(r.advice))
        .put("ticket", r.ticket?.let(::encode)).put("unasked", JSONArray(r.unasked))
        .put("marks", JSONArray(r.marks.map { m ->
            JSONObject().put("topic", m.topic).put("score", m.score).put("good", m.good).put("missing", m.missing).put("better", m.better)
                .put("points", JSONArray(m.points.map { JSONObject().put("state", it.state.name).put("quote", it.quote) }))
                .put("exam", m.exam?.let { JSONObject().put("choice", it.choice).put("thinking", it.thinking) })
        }))

    private fun result(o: JSONObject) = DialogResult(
        o.getJSONArray("marks").objects().map { m ->
            DialogMark(
                m.getInt("topic"), m.getInt("score"), m.getJSONArray("points").objects().map { PointMark(PointMark.State.valueOf(it.getString("state")), it.getString("quote")) },
                m.getString("good"), m.getString("missing"), m.getString("better"),
                m.optJSONObject("exam")?.let { ExamAnswer(if (it.has("choice")) it.getInt("choice") else null, it.getString("thinking")) }
            )
        },
        o.getString("summary"), o.getJSONArray("advice").let { a -> (0 until a.length()).map { a.getString(it) } }, o.optJSONObject("ticket")?.let(::ticket), o.ints("unasked").toSet()
    )

    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
    private fun JSONObject.ints(key: String) = getJSONArray(key).let { a -> (0 until a.length()).map { a.getInt(it) } }
}
