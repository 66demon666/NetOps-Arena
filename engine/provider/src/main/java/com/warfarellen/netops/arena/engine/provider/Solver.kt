package com.warfarellen.netops.arena.engine.provider

/**
 * Solves the site of a client by itself. A model invents the client and the goals, but wires blocks badly, so whether a
 * job can be done is decided here: the scheme follows from the goals, and the speed of the exit is picked until it works.
 */
object Solver {
    /** The site with an exit that makes the job possible but not trivial, and a scheme that does it. Null when there is none. */
    fun settle(site: Site): Pair<Site, Scheme>? {
        if (site.preset != 0) return null
        if (boards(site).size > Chassis.LARGE.units) return null
        val (parts, wires) = scheme(site)
        val order = (1..7).sortedBy { Math.abs(it - site.exitLevel) }
        // With a queue in front of the exit its whole speed is used, but the queue has to be the slowest place.
        val shapes = if ("sort" in parts) listOf(0.55, 0.7, 0.45) else listOf(0.0)
        for (need in listOf(0, 5, 10)) for (level in 1..3) for (exit in order) for (share in shapes) {
            val goals = site.goals.mapValues { (g, v) -> if (g == Goal.SERVED) v - need else if (g == Goal.VOICE_DELAY) v + need * 2 else v }
            val s = site.copy(exitLevel = exit, blockLevel = level, goals = goals, slots = parts.size + 3)
            val rules = listOf(Rule(Rule.Match.PORT_445, false), Rule(Rule.Match.PORT_23, false), Rule(Rule.Match.ANY, true))
            val setups = buildMap {
                if ("rules" in parts) put("rules", Setup(rules = rules))
                if ("sort" in parts) put("queue", Setup(shape = ((site.uplinks.firstOrNull()?.speedAt(exit) ?: BlockType.UPLINK.speedAt(exit)) * share).toInt()))
                if ("vlan" in parts) put("vlan", Setup(vlans = lines(site).flatMapIndexed { i, l -> l.map { it to (i + 1) * 10 } }.toMap()))
            }
            val answer = Scheme(parts, wires, setups)
            if (works(s, answer) && !works(s, hub(site))) return s to answer
        }
        return null
    }

    fun works(site: Site, scheme: Scheme): Boolean {
        val problems = mutableListOf<String>()
        val w = scheme.build(Orders.sandbox(site), 1, problems).let { w -> w.copy(blocks = w.blocks.map { if (it.device == null || it.type.speed <= 0) it else it.copy(level = site.blockLevel) }) }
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

    /** Every board receives into the same place as the first one. */
    internal fun all(site: Site, wires: List<String>) = wires.flatMap { w -> if (w.startsWith("ports.rx ")) boards(site).keys.map { w.replaceFirst("ports", it) } else listOf(w) }

    private fun hub(site: Site) = Scheme(boards(site) + ("copy" to BlockType.COPY), all(site, cables(site) + listOf("ports.rx > copy.in", "copy.all > ports.tx")))

    private fun scheme(site: Site): Pair<Map<String, BlockType>, List<String>> {
        val blocks = LinkedHashMap(boards(site) + ("copy" to BlockType.COPY))
        val wires = (cables(site) + "copy.all > ports.tx").toMutableList()
        var from = "ports.rx"
        fun through(name: String, type: BlockType, inlet: String, outlet: String) { blocks[name] = type; wires += "$from > $name.$inlet"; from = "$name.$outlet" }
        val isRouted = Orders.isRouted(site)
        if (Goal.JUNK_BLOCKED in site.goals || Goal.ATTACK_BLOCKED in site.goals) through("rules", BlockType.ACL, "in", "permit")
        if (Goal.PRIVATE in site.goals && !isRouted) through("vlan", BlockType.VLAN, "in", "own")
        if (Goal.VOICE_DELAY in site.goals) {
            blocks["sort"] = BlockType.CLASSIFIER
            blocks["queue"] = BlockType.SCHEDULER
            wires += listOf("$from > sort.in", "sort.urgent > queue.urgent", "sort.important > queue.important", "sort.normal > queue.normal")
            from = "queue.out"
        }
        if (isRouted) {
            blocks += mapOf("nat" to BlockType.NAT, "routes" to BlockType.ROUTES, "arp" to BlockType.ARP, "rewrite" to BlockType.REWRITE)
            wires += listOf("$from > nat.outside", "nat.toInside > routes.in", "routes.route > nat.inside", "nat.toOutside > arp.in", "arp.known > rewrite.in", "arp.unknown > copy.in", "rewrite.ready > ports.tx")
            if (Orders.isBorder(site)) { blocks += mapOf("cpu" to BlockType.CPU, "bgp" to BlockType.BGP); wires += listOf("routes.self > cpu.in", "cpu.sessions > bgp.in") }
        } else {
            blocks["mac"] = BlockType.MAC
            wires += listOf("$from > mac.in", "mac.found > ports.tx", "mac.unknown > copy.in")
        }
        return blocks to all(site, wires)
    }
}
