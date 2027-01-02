package com.warfarellen.netops.arena.engine.provider

/**
 * Solves the site of a client by itself. A model invents the client and the goals, but puts a network together badly, so whether a
 * job can be done is decided here: the scheme follows from the goals, and the speed of the exit is picked until it works.
 */
object Solver {
    /** The site with an exit that makes the job possible but not trivial, and a scheme that does it. Null when there is none. */
    fun settle(site: Site): Pair<Site, Scheme>? {
        if (site.preset != 0) return null
        if (boards(site).size > Chassis.LARGE.units) return null
        val parts = parts(site)
        val order = (1..7).sortedBy { Math.abs(it - site.exitLevel) }
        // What comes from the operator waits at the operator, unless the scheduler lets in a little less than the cable can carry.
        val shapes = if ("queue" in parts) listOf(0.0, 0.9, 0.8) else listOf(0.0)
        for (need in listOf(0, 5, 10)) for (level in 1..3) for (exit in order) for (share in shapes) {
            val goals = site.goals.mapValues { (g, v) -> if (g == Goal.SERVED) v - need else if (g == Goal.VOICE_DELAY) v + need * 2 else v }
            val s = site.copy(exitLevel = exit, blockLevel = level, goals = goals, slots = parts.size + 3)
            val rules = listOf(Rule(Rule.Match.PORT_445, false), Rule(Rule.Match.PORT_23, false), Rule(Rule.Match.ANY, true))
            val setups = buildMap {
                if ("rules" in parts) put("rules", Setup(rules = rules))
                if (share > 0) put("queue", Setup(shape = ((site.uplinks.firstOrNull()?.speedAt(exit) ?: BlockType.UPLINK.speedAt(exit)) * share).toInt()))
                if ("vlan" in parts) put("vlan", Setup(vlans = lines(site).flatMapIndexed { i, l -> l.map { it to (i + 1) * 10 } }.toMap()))
            }
            val answer = Scheme(parts, cables(site), setups)
            if (works(s, answer) && !works(s, hub(site))) return s to answer
        }
        return null
    }

    fun works(site: Site, scheme: Scheme): Boolean {
        val problems = mutableListOf<String>()
        val w = scheme.build(Orders.sandbox(site), 1, problems).let { w -> w.copy(blocks = w.blocks.map { if (it.device == null || !it.type.isUpgradable) it else it.copy(level = site.blockLevel) }) }
        return problems.isEmpty() && Orders.check(w, Engine(w).run(), 1, site).values.all { it }
    }

    /** A port for every desk: boards of 24 as long as they fit into one device, then of 48. */
    internal fun boards(site: Site): Map<String, BlockType> {
        val hosts = site.groups.sumOf { it.hosts }
        val type = if (hosts <= Chassis.LARGE.units * BlockType.PORTS.access) BlockType.PORTS else BlockType.PORTS48
        return (1..(hosts + type.access - 1) / type.access).associate { (if (it == 1) "ports" else "ports$it") to type }
    }

    /** Jacks for the bundles of every group, "ports2.a13". */
    private fun lines(site: Site): List<List<String>> {
        val boards = boards(site).entries.toList()
        var used = 0
        return site.groups.map { g ->
            var left = g.hosts
            buildList {
                while (left > 0) {
                    val (name, type) = boards.getOrNull(used / boards.first().value.access) ?: break
                    val port = used % type.access
                    add("$name.a${port + 1}")
                    minOf(left, type.access - port).let { left -= it; used += it }
                }
            }
        }
    }

    internal fun cables(site: Site) = site.uplinks.indices.map { "ports.u${it + 1} > internet${if (it == 0) "" else "${it + 1}"}.line" } +
        lines(site).flatMapIndexed { i, l -> l.map { "$it > clients${if (i == 0) "" else "${i + 1}"}.line" } }

    private fun hub(site: Site) = Scheme(boards(site), cables(site))

    private fun parts(site: Site): Map<String, BlockType> = LinkedHashMap(boards(site)).apply {
        val isRouted = Orders.isRouted(site)
        if (Goal.JUNK_BLOCKED in site.goals || Goal.ATTACK_BLOCKED in site.goals) put("rules", BlockType.ACL)
        if (Goal.PRIVATE in site.goals && !isRouted) put("vlan", BlockType.VLAN)
        if (Goal.VOICE_DELAY in site.goals) { put("sort", BlockType.CLASSIFIER); put("queue", BlockType.SCHEDULER) }
        if (isRouted) {
            put("routes", BlockType.ROUTES); put("nat", BlockType.NAT); put("arp", BlockType.ARP); put("rewrite", BlockType.REWRITE)
            if (Orders.isBorder(site)) { put("cpu", BlockType.CPU); put("bgp", BlockType.BGP) }
        } else put("mac", BlockType.MAC)
    }
}
