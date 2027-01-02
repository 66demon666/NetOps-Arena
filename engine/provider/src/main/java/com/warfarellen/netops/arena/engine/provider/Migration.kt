package com.warfarellen.netops.arena.engine.provider

/** Turns a game of version 1.0, where blocks stood right in a point, into one where they stand inside devices. Nothing is charged for it. */
internal object Migration {
    fun toDevices(old: World): World {
        var id = old.nextId
        val types = old.blocks.associate { it.id to it.type }
        val (far, local) = old.wires.partition { it.link != Link.LOCAL }
        val sites = old.places.filter { it.kind == PlaceKind.CLIENT }.map { it.id }.toSet()

        // Points were big sheets, now they are cards of a map.
        var w = old.copy(places = emptyList(), devices = emptyList())
        old.places.forEach { w = w.copy(places = w.places + Provider.freeSpot(w, it.copy(x = it.x / 4, y = it.y / 4))) }

        val blocks = mutableListOf<Block>()
        val devices = mutableListOf<Device>()
        old.places.forEach { p ->
            val (panel, inner) = old.blocks.filter { it.place == p.id }.partition { it.type.isOnPanel }
            panel.filter { it.type == BlockType.SUBSCRIBERS }.forEachIndexed { i, b -> blocks += b.copy(x = 0f, y = i * Provider.ROOM, device = null) }
            panel.filter { it.type == BlockType.UPLINK }.forEachIndexed { i, b -> blocks += b.copy(x = Provider.CROSS, y = i * Provider.ROOM, device = null, peer = if (p.id in sites) null else Peer.METRO) }
            var y = 20f
            parts(inner, local).forEach { part ->
                val name = old.devices.firstOrNull { d -> part.any { it.device == d.id } }?.name.orEmpty()
                val d = Device(id++, name, p.id, 300f, y, if (p.id in sites) Chassis.LARGE else Chassis.entries.firstOrNull { it.slots >= part.size } ?: Chassis.LARGE)
                devices += d
                y += Shape.deviceHeight(part.count { it.type == BlockType.PORTS }) + 40
                blocks += apart(part).map { it.copy(device = d.id) }
            }
            if (inner.isEmpty() && p.id in sites) devices += Device(id++, "", p.id, 300f, 20f, Chassis.LARGE)
        }

        // A cable between two jacks of one device has no sense any more, a cable between two points becomes a channel.
        val home = blocks.associate { it.id to it.device }
        val wires = local.filter { !(types[it.a.block] == BlockType.PORTS && types[it.b.block] == BlockType.PORTS && it.a.socket in BlockType.JACKS && home[it.a.block] == home[it.b.block]) }.toMutableList()
        val cross = old.places.associate { p -> p.id to blocks.count { it.place == p.id && it.type == BlockType.UPLINK } }.toMutableMap()
        far.forEach { x ->
            val ends = listOf(x.a, x.b).map { jack ->
                val place = old.block(jack.block)?.place ?: return@forEach
                val n = cross.getValue(place).also { cross[place] = it + 1 }
                Block(id++, BlockType.TRUNK, place, Provider.CROSS, n * Provider.ROOM) to jack
            }
            ends.forEach { (trunk, jack) -> blocks += trunk; wires += Wire(id++, jack, End(trunk.id, "line")) }
            wires += x.copy(a = End(ends[0].first.id, "far"), b = End(ends[1].first.id, "far"))
        }

        return w.copy(
            blocks = blocks, devices = devices, wires = wires, nextId = id,
            events = old.events.mapNotNull { e ->
                if (e.kind != EventKind.ATTACK_DEVICE) e else blocks.firstOrNull { it.place == e.target && it.type == BlockType.ROUTES }?.device?.let { e.copy(target = it) }
            }
        )
    }

    /** Blocks that are joined by wires make one device, those without any go along with the first device. */
    private fun parts(blocks: List<Block>, wires: List<Wire>): List<List<Block>> {
        val group = blocks.associate { it.id to it.id }.toMutableMap()
        fun root(x: Int): Int { var r = x; while (group.getValue(r) != r) r = group.getValue(r); return r }
        fun unite(a: Int, b: Int) { if (a in group && b in group) group[root(a)] = root(b) }
        wires.forEach { if (it.a.socket !in BlockType.JACKS && it.b.socket !in BlockType.JACKS) unite(it.a.block, it.b.block) }
        blocks.filter { it.device != null }.groupBy { it.device }.values.forEach { d -> d.forEach { unite(it.id, d.first().id) } }
        val (joined, lone) = blocks.groupBy { root(it.id) }.values.partition { it.size > 1 }
        val rest = lone.flatten()
        return when {
            rest.isEmpty() -> joined
            joined.isEmpty() || joined.first().size + rest.size > Chassis.LARGE.slots -> joined + listOf(rest)
            else -> listOf(joined.first() + rest) + joined.drop(1)
        }
    }

    /** Coordinates from the corner of the device; blocks that hid under each other come out. */
    private fun apart(part: List<Block>): List<Block> {
        val x = part.minOf { it.x }
        val y = part.minOf { it.y }
        val done = mutableListOf<Block>()
        part.forEach { b -> Provider.spot(World(blocks = done.map { it.copy(device = 0) }), 0, b.type, b.x - x, b.y - y).let { done += b.copy(x = it.first, y = it.second) } }
        return done
    }
}
