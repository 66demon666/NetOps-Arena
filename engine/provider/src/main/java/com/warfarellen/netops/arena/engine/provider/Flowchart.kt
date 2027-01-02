package com.warfarellen.netops.arena.engine.provider

/** Which block usually follows which: for the list behind "+" at an outlet, for putting a block into a wire, and for the check of a scheme. */
object Flowchart {
    /** Inlet and outlet of the straight way through a block when it is put into a wire that begins at [from]. Null for the ends of a scheme. */
    fun through(type: BlockType, from: String = ""): Pair<String, String>? = when {
        type.isBoard || type.isOnPanel -> null
        type == BlockType.NAT -> if (from in listOf("route", "toOutside")) "inside" to "toOutside" else "outside" to "toInside"
        else -> inlet(type, from)?.let { a -> type.sockets.firstOrNull { it.way == Way.OUT && !it.isSide }?.let { a to (if (type == BlockType.CLASSIFIER) "normal" else it.id) } }
    }

    /** The inlet a wire from the outlet [from] goes to. */
    fun inlet(type: BlockType, from: String): String? = when {
        type.isBoard -> "tx"
        type == BlockType.NAT -> if (from == "route") "inside" else "outside"
        type == BlockType.SCHEDULER -> from.takeIf { it == "urgent" || it == "important" } ?: "normal"
        else -> type.sockets.firstOrNull { it.way == Way.IN }?.id
    }

    /** Blocks that make sense behind an outlet, the most usual first. */
    fun after(type: BlockType, socket: String): List<BlockType> = when {
        socket == "mirror" -> listOf(BlockType.ANALYZER)
        type.isBoard -> listOf(BlockType.MAC, BlockType.COPY, BlockType.VLAN, BlockType.ACL, BlockType.NAT, BlockType.ROUTES, BlockType.CLASSIFIER, BlockType.LIMITER, BlockType.CRYPTO, BlockType.LACP, BlockType.BALANCER)
        type == BlockType.CLASSIFIER -> listOf(BlockType.SCHEDULER, BlockType.MAC, BlockType.NAT, BlockType.QUEUE)
        type == BlockType.ROUTES && socket == "route" -> listOf(BlockType.ARP, BlockType.NAT, BlockType.CACHE, BlockType.CRYPTO)
        type == BlockType.ROUTES && socket == "self" -> listOf(BlockType.COPP, BlockType.CPU)
        type == BlockType.COPP && socket == "out" -> listOf(BlockType.CPU)
        type == BlockType.CPU -> listOf(BlockType.BGP)
        type == BlockType.NAT && socket == "toInside" -> listOf(BlockType.ROUTES)
        type == BlockType.NAT && socket == "toOutside" -> listOf(BlockType.ARP)
        type == BlockType.ARP && socket == "known" -> listOf(BlockType.REWRITE)
        socket == "unknown" -> listOf(BlockType.COPY)
        type == BlockType.MAC || type == BlockType.REWRITE && socket == "ready" -> listOf(BlockType.MMU, BlockType.WRED, BlockType.LACP, BlockType.QUEUE, BlockType.LIMITER)
        type == BlockType.MMU || type == BlockType.LACP || type == BlockType.WRED && socket == "out" -> listOf(BlockType.LACP, BlockType.MMU, BlockType.WRED).filter { it != type }
        type == BlockType.COPY -> listOf(BlockType.MMU, BlockType.LIMITER)
        type.socket(socket)?.isSide == true -> listOf(BlockType.DROP)
        else -> listOf(BlockType.MAC, BlockType.NAT, BlockType.ROUTES, BlockType.VLAN, BlockType.ACL, BlockType.CLASSIFIER, BlockType.LIMITER)
    }

    /** What already stands in the device and can take the wire, without going round in a circle at once. */
    fun standing(w: World, from: End): List<End> {
        val b = w.block(from.block) ?: return emptyList()
        val now = w.wireAt(b.id, from.socket)?.other(b.id, from.socket)
        val usual = after(b.type, from.socket)
        return w.inside(b.device ?: return emptyList()).filter { it.id != b.id || b.type.isBoard && from.socket != "rx" && from.socket != "mirror" }
            .mapNotNull { o -> inlet(o.type, from.socket)?.let { End(o.id, it) } }
            .filter { it != now && Provider.fits(w, from, it) == null && !(b.type.isBoard && it.socket == "tx") }
            .filter { e -> w.block(e.block)!!.type.let { it in usual || it.isBoard && isLast(b.type, from.socket) } }
            .sortedBy { e -> usual.indexOf(w.block(e.block)!!.type).let { if (it < 0) 99 else it } }
            .let { l -> val first = l.firstOrNull { it.socket == "tx" }; l.filter { it.socket != "tx" || it == first } }
    }

    /** Blocks that know where the packet leaves, so that the sending half of a board may follow. */
    private fun isLast(type: BlockType, socket: String) = socket != "unknown" && type in listOf(BlockType.MAC, BlockType.COPY, BlockType.REWRITE, BlockType.MMU, BlockType.WRED, BlockType.LACP, BlockType.QUEUE, BlockType.LIMITER, BlockType.SCHEDULER, BlockType.CACHE, BlockType.BALANCER, BlockType.CRYPTO)

    /** What is not joined or missing in a device, for the check of a scheme. */
    sealed interface Gap {
        data object NoBoard : Gap
        data object NoCables : Gap
        /** Nothing leads to an inlet. */
        data class Idle(val block: Int) : Gap
        /** An outlet ends in the air. */
        data class Open(val block: Int, val socket: String) : Gap
        data class Missing(val type: BlockType) : Gap
    }

    fun gaps(w: World, device: Int): List<Gap> = buildList {
        val inside = w.inside(device)
        val boards = inside.filter { it.type.isBoard }
        if (boards.isEmpty()) { add(Gap.NoBoard); return@buildList }
        if (boards.none { b -> w.wires.any { x -> listOf(x.a, x.b).any { it.block == b.id && b.type.socket(it.socket)?.way == Way.LINE } } }) add(Gap.NoCables)
        Kind.of(w, device).second.forEach { add(Gap.Missing(it)) }
        inside.forEach { b ->
            if (!b.type.isBoard && w.wires.none { it.b.block == b.id }) add(Gap.Idle(b.id))
            b.type.sockets.filter { it.way == Way.OUT && !it.isSide && it.id != "mirror" }.forEach { s ->
                val isSpare = b.type == BlockType.CPU || b.type == BlockType.BALANCER && s.id == "b" || b.type == BlockType.NAT && w.wireAt(b.id, if (s.id == "toInside") "outside" else "inside") == null
                if (!isSpare && w.wireAt(b.id, s.id) == null) add(Gap.Open(b.id, s.id))
            }
            if (b.type in listOf(BlockType.MAC, BlockType.ARP) && w.wireAt(b.id, "unknown") == null) add(Gap.Open(b.id, "unknown"))
        }
        // The sending half without a wire sends nothing.
        if (w.wires.none { x -> x.b.socket == "tx" && boards.any { it.id == x.b.block } }) add(Gap.Open(boards.first().id, "tx"))
    }.distinct()
}
