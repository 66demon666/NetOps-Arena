package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*

/** Steps a packet takes inside a device, always in this order. [CPU] stands aside: only packets for the device itself go there. */
enum class Stage(val types: List<BlockType>) {
    INTAKE(listOf(PORTS, PORTS48, AGGREGATION, PON, ANALYZER)),
    PARSE(listOf(VLAN, CLASSIFIER)),
    SEARCH(listOf(CACHE, NAT, ROUTES, BALANCER, ARP, REWRITE, MAC, COPY)),
    RULES(listOf(ACL, LIMITER, CRYPTO)),
    MEMORY(listOf(WRED, MMU)),
    ORDER(listOf(SCHEDULER)),
    SEND(listOf(LACP)),
    CPU(listOf(COPP, BlockType.CPU, BGP));

    companion object {
        fun of(type: BlockType): Stage? = entries.firstOrNull { type in it.types }
    }
}

/**
 * The usual scheme of a device: how the blocks are joined in a new one, in a solution and when the game itself puts a block in.
 * The player may join them in another way. The memory with the queues of the ports is part of every device.
 */
object Pipeline {
    /** Order of the usual scheme. */
    fun orderOf(type: BlockType): Int = Stage.entries.flatMap { it.types }.indexOf(type)

    /** What comes with every device and does not take a slot. */
    val builtIn = listOf(MMU, COPY)

    /** Blocks without which another one does nothing. */
    fun needs(type: BlockType): BlockType? = when (type) {
        ARP, REWRITE, NAT, BALANCER, BlockType.CPU -> ROUTES
        COPP, BGP -> BlockType.CPU
        else -> null
    }

    /** What is bought together with a block, because alone it would only break the device. */
    fun companions(w: World, type: BlockType, device: Int): List<BlockType> {
        val inside = w.inside(device).map { it.type }
        return when (type) {
            ROUTES -> listOf(ARP, REWRITE)
            BGP, COPP -> listOf(BlockType.CPU)
            else -> emptyList()
        }.filter { it !in inside }
    }

    /** What can be put into a step of this device now, studied or not. */
    fun offers(w: World, device: Int, stage: Stage): List<BlockType> {
        val inside = w.inside(device).map { it.type }.toSet()
        return stage.types.filter { t -> t.isBoard || t !in inside && (needs(t).let { it == null || it in inside || it in companions(w, t, device) && needs(it).let { n -> n == null || n in inside } }) }
    }

    /** The usual way through these blocks: pairs of an outlet and an inlet. */
    private fun ways(inside: List<Block>): List<Pair<End, End>> {
        val by = inside.filter { !it.type.isBoard }.associateBy { it.type }
        val boards = inside.filter { it.type.isBoard }
        val out = mutableListOf<Pair<End, End>>()
        fun id(t: BlockType) = by[t]?.id
        fun join(from: List<End>, to: End?) { if (to != null) from.forEach { out += it to to } }
        fun exits(t: BlockType) = by.getValue(t).let { b -> t.sockets.filter { it.way == Way.OUT && !it.isSide }.map { End(b.id, it.id) } }

        // What is left to do after the search, from the end to the beginning.
        val tail = listOfNotNull(ACL, LIMITER, CRYPTO, WRED, MMU, SCHEDULER, LACP).filter { it in by }
        val send = boards.firstOrNull()?.let { End(it.id, "tx") }
        tail.forEachIndexed { i, t -> join(exits(t), tail.getOrNull(i + 1)?.let { End(id(it)!!, "in") } ?: send) }
        val after = tail.firstOrNull()?.let { End(id(it)!!, "in") } ?: send
        val copy = id(COPY)?.let { End(it, "in") }
        if (copy != null) join(exits(COPY), after)
        id(MAC)?.let { m -> join(listOf(End(m, "found")), after); join(listOf(End(m, "unknown")), copy) }

        val routes = id(ROUTES)
        var search = id(MAC)?.let { End(it, "in") } ?: copy
        if (routes != null) {
            val last = id(REWRITE)?.also { join(listOf(End(it, "ready")), after) }?.let { End(it, "in") } ?: after
            val arp = id(ARP)?.also { join(listOf(End(it, "known")), last); join(listOf(End(it, "unknown")), copy) }?.let { End(it, "in") } ?: last
            val nat = id(NAT)
            if (nat != null) { join(listOf(End(routes, "route")), End(nat, "inside")); join(listOf(End(nat, "toOutside")), arp); join(listOf(End(nat, "toInside")), End(routes, "in")) } else join(listOf(End(routes, "route")), arp)
            join(listOf(End(routes, "bridge")), id(MAC)?.let { End(it, "in") })
            val cpu = id(BlockType.CPU)?.let { End(it, "in") }
            val guard = id(COPP)
            if (guard != null) join(listOf(End(guard, "out")), cpu)
            join(listOf(End(routes, "self")), guard?.let { End(it, "in") } ?: cpu)
            id(BlockType.CPU)?.let { c -> join(listOf(End(c, "sessions")), id(BGP)?.let { End(it, "in") }) }
            search = if (nat != null) End(nat, "outside") else End(routes, "in")
        }
        var from = boards.map { End(it.id, "rx") }
        listOf(VLAN, CLASSIFIER, CACHE).filter { it in by }.forEach { t -> join(from, End(id(t)!!, "in")); from = exits(t) }
        join(from, search ?: after)
        id(ANALYZER)?.let { a -> join(boards.map { End(it.id, "mirror") }, End(a, "in")) }
        return out
    }

    /** Where an outlet usually leads, null when nothing for it stands in the device. */
    fun usual(w: World, from: End): End? = w.block(from.block)?.device?.let { d -> ways(w.inside(d)).firstOrNull { it.first == from }?.second }?.takeIf { Provider.fits(w, from, it) == null }

    /** The line a new block usually stands in: the one between what would be above and below it. */
    fun usualLine(w: World, device: Int, type: BlockType): Wire? {
        val inside = w.inside(device)
        val fresh = Block(-1, type, 0, device = device)
        val all = ways(inside + fresh)
        val before = all.filter { it.second.block == -1 }.map { it.first }
        val lines = Flowchart.inner(w, device)
        return lines.firstOrNull { x -> x.a in before }
    }

    /** Wires inside a list of blocks, numbered from [id]. */
    fun wires(inside: List<Block>, id: Int): List<Wire> = ways(inside).mapIndexed { i, (a, b) -> Wire(id + i, a, b) }

    /** Joins everything inside the device in the usual way and puts the drawing in order. */
    fun wire(w: World, device: Int): World {
        val old = Flowchart.inner(w, device).toSet()
        val now = wires(w.inside(device), w.nextId)
        return Flowchart.align(w.copy(wires = w.wires.filter { it !in old } + now, nextId = w.nextId + now.size), device)
    }

    /** Joins new blocks the way they usually stand and leaves the rest of the scheme as the player has made it. */
    fun attach(w: World, device: Int, ids: Set<Int>): World {
        val inside = w.inside(device)
        val touched = ways(inside).filter { (a, b) -> a.block in ids || b.block in ids }
        // A line into the new block takes the place of the one that began in the same outlet.
        val outs = touched.map { it.first }.toSet()
        var now = w.copy(wires = w.wires.filter { it.a !in outs })
        touched.forEach { (a, b) -> if (!Flowchart.isCircle(now, a, b)) now = now.copy(wires = now.wires + Wire(now.nextId, a, b), nextId = now.nextId + 1) }
        return now
    }

    internal fun isCable(w: World, x: Wire) = w.block(x.a.block)?.type?.socket(x.a.socket)?.way == Way.LINE

    /** Where the packet is when it is in this block. */
    fun stageOf(w: World, block: Int): Stage? = w.block(block)?.type?.let { Stage.of(it) }

    /** What is not finished in a device. */
    sealed interface Gap {
        data object NoBoard : Gap
        data object NoCables : Gap
        /** Packets find no way to a port. */
        data object NoSearch : Gap
        data class Missing(val type: BlockType) : Gap
        /** Nothing leads to the block. */
        data class Idle(val block: Int, val type: BlockType) : Gap
        /** An outlet ends in the air. */
        data class Loose(val block: Int, val type: BlockType, val socket: String) : Gap
    }

    fun gaps(w: World, device: Int): List<Gap> = buildList {
        val inside = w.inside(device)
        val types = inside.map { it.type }.toSet()
        val boards = inside.filter { it.type.isBoard }.map { it.id }.toSet()
        if (boards.isEmpty()) { add(Gap.NoBoard); return@buildList }
        if (w.wires.none { it.a.block in boards != it.b.block in boards && isCable(w, it) }) add(Gap.NoCables)
        if (COPY !in types && MAC !in types && ROUTES !in types) add(Gap.NoSearch)
        types.mapNotNull { needs(it) }.filter { it !in types }.distinct().forEach { add(Gap.Missing(it)) }
        Kind.of(w, device).second.filter { it != PORTS }.forEach { if (Gap.Missing(it) !in this) add(Gap.Missing(it)) }
        Flowchart.idle(w, device).forEach { b -> if (b.type != COPY) add(Gap.Idle(b.id, b.type)) }
        Flowchart.open(w, device).filter { it.isMain }.forEach { o -> w.block(o.block)?.takeIf { b -> w.wires.any { it.b.block == b.id } || b.type.isBoard }?.let { add(Gap.Loose(it.id, it.type, o.socket)) } }
    }
}
