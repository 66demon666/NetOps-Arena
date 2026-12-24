package com.warfarellen.netops.arena.data.local

import android.content.Context
import android.content.SharedPreferences
import com.warfarellen.netops.arena.model.TopologyGraph
import org.json.JSONArray
import org.json.JSONObject

/**
 * Where the player put the nodes of each scheme, and the unsaved scheme of the studio. Only the picture is kept here:
 * links and settings belong to the owner of the scheme. Without [prefs] it lives in memory.
 */
class TopologyLayoutStore(private val prefs: SharedPreferences? = null) {
    private val layouts = LinkedHashMap<String, Map<String, Pair<Float, Float>>>()

    init {
        // A damaged record only costs the positions, it must not stop the app.
        runCatching { layouts.putAll(parse(prefs?.getString(LAYOUTS, null) ?: "[]")) }
    }

    private fun parse(json: String): Map<String, Map<String, Pair<Float, Float>>> {
        val saved = JSONArray(json)
        return (0 until saved.length()).map { saved.getJSONObject(it) }.associate { item ->
            val nodes = item.getJSONObject("nodes")
            item.getString("key") to nodes.keys().asSequence().associateWith { id ->
                nodes.getJSONArray(id).let { it.getDouble(0).toFloat() to it.getDouble(1).toFloat() }
            }
        }
    }

    /** Everything kept here as JSON, for the backup file. */
    @Synchronized
    fun export(): String = JSONObject().put(LAYOUTS, layoutsJson()).putOpt(STUDIO, studioDraft).toString()

    /** Reads what [export] wrote and fails if it is damaged. Nothing changes until the returned action is run. */
    fun prepareImport(json: String): () -> Unit {
        val root = JSONObject(json)
        val imported = parse(root.getJSONArray(LAYOUTS).toString())
        val draft = if (root.has(STUDIO)) root.getString(STUDIO) else null
        return {
            synchronized(this) {
                layouts.clear()
                layouts.putAll(imported)
                // The process is restarted right after an import, so the write is not left for later.
                prefs?.edit()?.putString(LAYOUTS, layoutsJson().toString())?.putString(STUDIO, draft)?.commit()
            }
        }
    }

    /** Scheme of the studio as the player left it, as JSON. */
    var studioDraft: String?
        get() = prefs?.getString(STUDIO, null)
        set(value) { prefs?.edit()?.putString(STUDIO, value)?.apply() }

    @Synchronized
    fun positions(key: String): Map<String, Pair<Float, Float>> = layouts[key].orEmpty()

    /** Replaces the layout of [key]; an empty one forgets it. */
    @Synchronized
    fun save(key: String, positions: Map<String, Pair<Float, Float>>) {
        layouts.remove(key)
        if (positions.isNotEmpty()) layouts[key] = positions
        while (layouts.size > MAX_LAYOUTS) layouts.remove(layouts.keys.first())
        prefs?.edit()?.putString(LAYOUTS, layoutsJson().toString())?.apply()
    }

    private fun layoutsJson(): JSONArray = JSONArray().also { json ->
        layouts.forEach { (k, nodes) ->
            val obj = JSONObject()
            nodes.forEach { (id, p) -> obj.put(id, JSONArray().put(p.first.toDouble()).put(p.second.toDouble())) }
            json.put(JSONObject().put("key", k).put("nodes", obj))
        }
    }

    companion object {
        private const val LAYOUTS = "layouts"
        private const val STUDIO = "studio"
        private const val MAX_LAYOUTS = 200

        @Volatile private var instance: TopologyLayoutStore? = null

        fun shared(context: Context): TopologyLayoutStore = instance ?: synchronized(this) {
            instance ?: TopologyLayoutStore(
                context.applicationContext.getSharedPreferences("netops_topology", Context.MODE_PRIVATE)
            ).also { instance = it }
        }
    }
}

fun TopologyGraph.positions(): Map<String, Pair<Float, Float>> = nodes.associate { it.id to (it.x to it.y) }

/** The same scheme with its nodes at [positions]; nodes that are not there stay where they are. */
fun TopologyGraph.at(positions: Map<String, Pair<Float, Float>>): TopologyGraph =
    if (positions.isEmpty()) this
    else copy(nodes = nodes.map { n -> positions[n.id]?.let { (x, y) -> n.copy(x = x, y = y) } ?: n })
