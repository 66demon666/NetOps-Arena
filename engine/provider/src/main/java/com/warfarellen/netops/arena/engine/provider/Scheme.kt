package com.warfarellen.netops.arena.engine.provider

/**
 * A device written down with names instead of numbers, the way a solution and the tests describe it: blocks by name and
 * cables "ports.u1 > internet.line". The names "clients", "clients2" and "internet", "internet2" are what already stands in
 * the place, "mmu" and "copy" are what the device has from the beginning. [sessions] are agreements with neighbours by the
 * name of a BGP block and the name of the cable; a neighbour that is not mentioned gets the usual one, null is no session.
 */
data class Scheme(val blocks: Map<String, BlockType>, val cables: List<String>, val setups: Map<String, Setup> = emptyMap(), val sessions: Map<String, Map<String, Session?>> = emptyMap()) {

    /** Builds the scheme in [device] or the first device of [place]. [ids] holds the numbers of blocks that already have names and gets those of the new ones. Everything that cannot be built is explained in [problems]. */
    fun build(world: World, place: Int, problems: MutableList<String> = mutableListOf(), ids: MutableMap<String, Int> = HashMap(), at: Int? = null): World {
        var w = world
        fun name(type: BlockType, name: String) = world.blocks.filter { it.place == place && it.type == type }.forEachIndexed { i, b -> ids[if (i == 0) name else "$name${i + 1}"] = b.id }
        name(BlockType.SUBSCRIBERS, "clients")
        name(BlockType.UPLINK, "internet")
        if (w.devices.none { it.place == place }) Provider.addDevice(w, place, Chassis.SMALL, isEmpty = true).let { t -> t.problem?.let { problems += "no device can be placed: $it" }; w = t.world }
        val device = at ?: w.devices.firstOrNull { it.place == place }?.id ?: return w
        w.inside(device).firstOrNull { it.type == BlockType.MMU }?.let { ids.putIfAbsent("mmu", it.id) }
        w.inside(device).firstOrNull { it.type == BlockType.COPY }?.let { ids.putIfAbsent("copy", it.id) }
        // A block that others need comes first.
        blocks.entries.sortedBy { (_, t) -> generateSequence(t) { Pipeline.needs(it) }.count() }.forEach { (name, type) ->
            w.inside(device).firstOrNull { it.type == type && !type.isBoard }?.let { ids[name] = it.id; return@forEach }
            val t = Provider.build(w, type, device)
            if (t.problem != null) problems += "block $name cannot be placed: ${t.problem}" else { ids[name] = t.world.inside(device).last { it.type == type }.id; w = t.world }
        }
        // Only what the scheme names: a block that would come along is left out on purpose. Everything inside is joined in the usual way.
        val extra = w.inside(device).filter { b -> world.block(b.id) == null && b.type !in Pipeline.builtIn && b.id !in ids.values }.toSet()
        w = Pipeline.wire(w.copy(blocks = w.blocks - extra, wires = w.wires.filter { x -> extra.none { it.id == x.a.block || it.id == x.b.block } }), device)
        fun end(text: String): End? {
            val name = text.substringBefore('.').trim()
            val id = ids[name] ?: run { problems += "no block named $name"; return null }
            return End(id, text.substringAfter('.').trim())
        }
        cables.forEach { line ->
            val a = end(line.substringBefore('>')) ?: return@forEach
            val b = end(line.substringAfter('>')) ?: return@forEach
            val t = Provider.join(w, a, b)
            if (t.problem != null) problems += "cable $line is impossible: ${t.problem}" else w = t.world
        }
        val talkers = blocks.filter { it.value == BlockType.BGP }.keys
        (setups.keys + sessions.keys + talkers).forEach { name ->
            val id = ids[name] ?: run { problems += "no block named $name"; return@forEach }
            val s = setups[name] ?: Setup()
            fun jack(ref: String) = ids[ref.substringBefore('.')]?.let { "$it:${ref.substringAfter('.')}" }
            val usual = if (w.block(id)!!.type == BlockType.BGP) ids.filter { it.key.startsWith("internet") }.mapValues { Session.of(w.block(it.value)?.peer) } else emptyMap()
            val agreed = usual + sessions[name].orEmpty()
            w = Provider.set(w, id, s.copy(
                vlans = s.vlans.mapNotNull { (k, v) -> jack(k)?.let { it to v } }.toMap(), routes = emptyMap(),
                sessions = agreed.mapNotNull { (k, v) -> ids[k]?.let { i -> v?.let { i to it } } }.toMap()
            )).world
        }
        return w
    }
}
