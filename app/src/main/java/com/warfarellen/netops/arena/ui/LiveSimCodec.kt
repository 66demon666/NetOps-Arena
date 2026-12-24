package com.warfarellen.netops.arena.ui

import com.warfarellen.netops.arena.data.ai.SimTurnMessage
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop
import org.json.JSONArray
import org.json.JSONObject

/** A live incident between launches: everything needed to go on with the next command. */
class LiveSimCodec(private val topology: TopologyEngineContract) {
    fun encode(sim: LiveSimSessionState, now: Long = System.currentTimeMillis()): String = JSONObject()
        .put("id", sim.id).put("difficulty", sim.difficulty.name).put("focus", sim.focusLabel)
        .put("title", sim.incidentTitle).put("alert", sim.alertSummary)
        .put("hops", JSONArray(sim.topologyHops.map { JSONObject().put("label", it.label).put("role", it.role).put("status", it.status.name) }))
        .put("graph", sim.topologyGraph?.let(topology::exportJson)).put("aiGraph", sim.aiTopologyGraph?.let(topology::exportJson))
        .put("commands", JSONArray(sim.suggestedCommands))
        .put("log", JSONArray(sim.logEntries.map { JSONObject().put("id", it.id).put("command", it.command).put("output", it.output).put("note", it.eventNote) }))
        .put("history", JSONArray(sim.conversationHistory.map { JSONObject().put("role", it.role).put("text", it.rawText) }))
        .put("resolved", sim.incidentResolved).put("recorded", sim.outcomeRecorded).put("verdict", sim.postMortemVerdict).put("xp", sim.awardedXp)
        .put("elapsed", now - sim.startedAtMillis)
        .toString()

    /** Null when the saved text cannot be read. The clock goes on from where it stopped. */
    fun decode(json: String, now: Long = System.currentTimeMillis()): LiveSimSessionState? = runCatching {
        val o = JSONObject(json)
        LiveSimSessionState(
            id = o.getString("id"), difficulty = QuizDifficulty.valueOf(o.getString("difficulty")), focusLabel = o.getString("focus"),
            incidentTitle = o.getString("title"), alertSummary = o.getString("alert"),
            topologyHops = o.getJSONArray("hops").objects().map { TopologyHop(it.getString("label"), it.getString("role"), HopStatus.valueOf(it.getString("status"))) },
            topologyGraph = o.graph("graph"), aiTopologyGraph = o.graph("aiGraph"),
            suggestedCommands = o.getJSONArray("commands").let { a -> (0 until a.length()).map { a.getString(it) } },
            logEntries = o.getJSONArray("log").objects().map { SimLogEntry(it.getLong("id"), if (it.has("command")) it.getString("command") else null, it.getString("output"), it.getString("note")) },
            conversationHistory = o.getJSONArray("history").objects().map { SimTurnMessage(it.getString("role"), it.getString("text")) },
            isLoading = false, incidentResolved = o.getBoolean("resolved"), outcomeRecorded = o.getBoolean("recorded"),
            postMortemVerdict = o.getString("verdict"), awardedXp = o.getInt("xp"), startedAtMillis = now - o.getLong("elapsed")
        )
    }.getOrNull()

    private fun JSONObject.graph(key: String): TopologyGraph? = if (has(key)) topology.fromPlacedJson(getString(key)) else null
    private fun JSONArray.objects() = (0 until length()).map { getJSONObject(it) }
}
