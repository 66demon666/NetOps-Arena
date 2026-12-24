package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.topology.TopologyEngineContract
import com.warfarellen.netops.arena.model.HopStatus
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.model.TopologyHop
import org.json.JSONArray
import org.json.JSONObject

/** What the app remembers about a live incident, so that the model neither repeats it nor is asked for it twice. */
internal object IncidentMemory {
    private const val FIRST_ANSWER = 3

    /** The reply to the same read command, if nothing but reading has happened since. */
    fun repeatedReply(history: List<SimTurnMessage>, command: String): String? {
        if (!EngineerCommandClassifier.isReadOnly(command)) return null
        val asked = normalize(command)
        for (i in history.lastIndex downTo FIRST_ANSWER step 2) {
            val (user, model) = history[i - 1] to history[i]
            if (user.role != "user" || model.role != "model" || !EngineerCommandClassifier.isReadOnly(user.rawText)) return null
            if (normalize(user.rawText) == asked) return model.rawText
        }
        return null
    }

    private fun normalize(command: String) = command.trim().replace(Regex("\\s+"), " ")

    /** Messages of the engineer that changed the network, one per line. */
    fun changes(messages: List<SimTurnMessage>): String =
        messages.filter { it.role == "user" && EngineerCommandClassifier.isChange(it.rawText) }
            .joinToString("\n") { "- ${it.rawText.substringBefore("\n\n[").take(300)}" }

    /** [graph] after the "changes" of a reply. Unknown ids are new nodes and links if they are complete, otherwise they are skipped. */
    fun apply(engine: TopologyEngineContract, graph: TopologyGraph, changes: JSONObject?): TopologyGraph {
        val nodes = changes?.optJSONArray("nodes").objects()
        val links = changes?.optJSONArray("links").objects()
        if (nodes.isEmpty() && links.isEmpty()) return graph
        val root = JSONObject(engine.exportJson(graph))
        merge(root.getJSONArray("nodes"), nodes) { it.has("type") }
        merge(root.getJSONArray("links"), links) { it.has("from") && it.has("to") }
        val merged = engine.parseGraphObject(root, graph.title)
        return if (merged.nodes.all { it.x >= 0f && it.y >= 0f }) merged else engine.autoLayout(merged)
    }

    private fun merge(all: JSONArray, changed: List<JSONObject>, isComplete: (JSONObject) -> Boolean) {
        val byId = (0 until all.length()).map { all.getJSONObject(it) }.associateBy { it.optString("id") }
        changed.forEach { change ->
            val old = byId[change.optString("id")]
            when {
                old != null -> put(old, change)
                change.optString("id").isNotBlank() && isComplete(change) -> all.put(change)
            }
        }
    }

    private fun put(old: JSONObject, change: JSONObject) {
        change.keys().asSequence().toList().forEach { key ->
            val value = change.get(key)
            val inner = old.optJSONObject(key)
            if (value is JSONObject && inner != null) put(inner, value) else old.put(key, value)
        }
    }

    /** The path above the terminal shows the same devices as the diagram. */
    fun follow(hops: List<TopologyHop>, before: TopologyGraph, after: TopologyGraph): List<TopologyHop> {
        val old = before.nodes.associateBy { it.id }
        val changed = after.nodes.filter { old[it.id]?.status != it.status }.associateBy { it.label.lowercase() }
        return hops.map { h -> changed[h.label.lowercase()]?.let { h.copy(status = it.status) } ?: h }
    }

    fun healthy(graph: TopologyGraph): TopologyGraph = graph.copy(nodes = graph.nodes.map { it.copy(status = HopStatus.OK) })

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
