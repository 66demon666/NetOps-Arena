package com.warfarellen.netops.arena.engine.provider

/** What a device turned out to be. The game recognises it by the blocks that are joined with something. */
enum class Kind(val needs: Set<BlockType>) {
    EMPTY(emptySet()),
    /** Blocks that do not make anything known yet. */
    PARTS(emptySet()),
    HUB(setOf(BlockType.PORTS, BlockType.COPY)),
    SWITCH(setOf(BlockType.PORTS, BlockType.MAC)),
    MANAGED(setOf(BlockType.PORTS, BlockType.MAC, BlockType.VLAN)),
    ROUTER(setOf(BlockType.PORTS, BlockType.ROUTES, BlockType.ARP, BlockType.REWRITE)),
    FIREWALL(setOf(BlockType.PORTS, BlockType.ROUTES, BlockType.ARP, BlockType.REWRITE, BlockType.ACL)),
    BORDER(setOf(BlockType.PORTS, BlockType.ROUTES, BlockType.ARP, BlockType.REWRITE, BlockType.CPU, BlockType.BGP));

    companion object {
        /** The kind and the blocks it still lacks: a route table without ARP is a router that does not work. */
        fun of(w: World, device: Int): Pair<Kind, Set<BlockType>> {
            val inside = w.inside(device)
            if (inside.isEmpty()) return EMPTY to emptySet()
            val ids = inside.map { it.id }.toSet()
            val joined = w.wires.filter { it.a.block in ids && it.b.block in ids }.flatMap { listOf(it.a.block, it.b.block) }.toSet()
            val types = inside.filter { it.id in joined }.map { if (it.type.isBoard) BlockType.PORTS else it.type }.toSet()
            val kind = when {
                BlockType.BGP in types -> BORDER
                BlockType.ROUTES in types -> if (BlockType.ACL in types) FIREWALL else ROUTER
                BlockType.MAC in types -> if (BlockType.VLAN in types) MANAGED else SWITCH
                BlockType.COPY in types -> HUB
                else -> PARTS
            }
            return kind to kind.needs - types
        }
    }
}
