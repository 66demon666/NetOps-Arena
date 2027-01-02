package com.warfarellen.netops.arena.engine.provider

/**
 * A scheme written down with names instead of numbers, the way a model and the tests describe it: blocks by name, wires
 * "ports.rx > mac.in". The names "clients", "clients2", "clients3" and "internet", "internet2" are what already stands in the
 * place. [sessions] are agreements with neighbours by the name of a BGP block and the name of the cable.
 */
data class Scheme(val blocks: Map<String, BlockType>, val wires: List<String>, val setups: Map<String, Setup> = emptyMap(), val sessions: Map<String, Map<String, Session>> = emptyMap()) {

    /** Builds the scheme in [device] or the first device of [place]. [ids] holds the numbers of blocks that already have names and gets those of the new ones. Everything that cannot be built is explained in [problems] in plain English, for a model. */
    fun build(world: World, place: Int, problems: MutableList<String> = mutableListOf(), ids: MutableMap<String, Int> = HashMap(), at: Int? = null): World {
        var w = world
        fun name(type: BlockType, name: String) = world.blocks.filter { it.place == place && it.type == type }.forEachIndexed { i, b -> ids[if (i == 0) name else "$name${i + 1}"] = b.id }
        name(BlockType.SUBSCRIBERS, "clients")
        name(BlockType.UPLINK, "internet")
        if (w.devices.none { it.place == place }) Provider.addDevice(w, place, Chassis.SMALL).let { t -> t.problem?.let { problems += "no device can be placed: $it" }; w = t.world }
        val device = at ?: w.devices.firstOrNull { it.place == place }?.id ?: return w
        blocks.entries.forEachIndexed { i, (name, type) ->
            val t = Provider.build(w, type, device, (i % 4) * 280f, (i / 4) * 260f)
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
        (setups.keys + sessions.keys).forEach { name ->
            val id = ids[name] ?: return@forEach
            val s = setups[name] ?: Setup()
            fun jack(ref: String) = ids[ref.substringBefore('.')]?.let { "$it:${ref.substringAfter('.')}" }
            w = Provider.set(w, id, s.copy(
                vlans = s.vlans.mapNotNull { (k, v) -> jack(k)?.let { it to v } }.toMap(), routes = emptyMap(),
                sessions = sessions[name].orEmpty().mapNotNull { (k, v) -> ids[k]?.let { it to v } }.toMap()
            )).world
        }
        return w
    }
}
