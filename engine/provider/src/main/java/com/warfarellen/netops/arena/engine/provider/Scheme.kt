package com.warfarellen.netops.arena.engine.provider

/**
 * A scheme written down with names instead of numbers, the way a model and the tests describe it: blocks by name, wires
 * "ports.rx > mac.in". The names "clients", "clients2", "clients3" and "internet" are what already stands in the place.
 */
data class Scheme(val blocks: Map<String, BlockType>, val wires: List<String>, val setups: Map<String, Setup> = emptyMap()) {

    /** Builds the scheme in [place]. Everything that cannot be built is explained in [problems] in plain English, for a model. */
    fun build(world: World, place: Int, problems: MutableList<String> = mutableListOf()): World {
        var w = world
        val ids = HashMap<String, Int>()
        world.blocks.filter { it.place == place && it.type == BlockType.SUBSCRIBERS }.forEachIndexed { i, b -> ids[if (i == 0) "clients" else "clients${i + 1}"] = b.id }
        world.blocks.firstOrNull { it.place == place && it.type == BlockType.INTERNET }?.let { ids["internet"] = it.id }
        blocks.entries.forEachIndexed { i, (name, type) ->
            val p = world.place(place) ?: return w
            val t = Provider.build(w, type, place, p.x + 260 + (i % 4) * 210, p.y + 70 + (i / 4) * 220)
            if (t.problem != null) problems += "block $name cannot be placed: ${t.problem}" else { ids[name] = w.nextId; w = t.world }
        }
        fun end(text: String): End? {
            val name = text.substringBefore('.').trim()
            val socket = text.substringAfter('.').trim()
            val id = ids[name] ?: run { problems += "no block named $name"; return null }
            val type = w.block(id)!!.type
            if (type.socket(socket) == null) { problems += "$name has no socket $socket, it has ${type.sockets.joinToString { it.id }}"; return null }
            return End(id, socket)
        }
        wires.forEach { line ->
            val a = end(line.substringBefore('>')) ?: return@forEach
            val b = end(line.substringAfter('>')) ?: return@forEach
            val t = Provider.join(w, a, b)
            if (t.problem != null) problems += "wire $line is impossible: ${t.problem}" else w = t.world
        }
        setups.forEach { (name, s) ->
            val id = ids[name] ?: return@forEach
            fun jack(ref: String) = ids[ref.substringBefore('.')]?.let { "$it:${ref.substringAfter('.')}" }
            w = Provider.set(w, id, s.copy(vlans = s.vlans.mapNotNull { (k, v) -> jack(k)?.let { it to v } }.toMap(), routes = emptyMap())).world
        }
        return w
    }
}
