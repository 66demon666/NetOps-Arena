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
        runCatching {
            val saved = JSONArray(prefs?.getString(LAYOUTS, null) ?: "[]")
            for (i in 0 until saved.length()) {
                val item = saved.getJSONObject(i)
                val nodes = item.getJSONObject("nodes")
                layouts[item.getString("key")] = nodes.keys().asSequence().associateWith { id ->
                    nodes.getJSONArray(id).let { it.getDouble(0).toFloat() to it.getDouble(1).toFloat() }
                }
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
        val json = JSONArray()
        layouts.forEach { (k, nodes) ->
            val obj = JSONObject()
            nodes.forEach { (id, p) -> obj.put(id, JSONArray().put(p.first.toDouble()).put(p.second.toDouble())) }
            json.put(JSONObject().put("key", k).put("nodes", obj))
        }
        prefs?.edit()?.putString(LAYOUTS, json.toString())?.apply()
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
