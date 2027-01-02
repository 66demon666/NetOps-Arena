package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every job of a client can be done within its limits, and the simplest scheme does not do it. */
class SitesTest {
    companion object {
        val hub = Scheme(mapOf("p" to PORTS, "c" to COPY), listOf("p.j1 > clients.line", "p.j2 > internet.line", "p.rx > c.in", "c.all > p.tx"))
        private val base = listOf("p.j1 > clients.line", "p.j2 > internet.line", "m.found > p.tx", "m.unknown > c.in", "c.all > p.tx")
        private val core = mapOf("p" to PORTS, "m" to MAC, "c" to COPY)
        private val noVirus = Setup(rules = listOf(Rule(Rule.Match.PORT_445, false), Rule(Rule.Match.PORT_23, false), Rule(Rule.Match.ANY, true)))
        private val router = mapOf("p" to PORTS, "n" to NAT, "r" to ROUTES, "a" to ARP, "c" to COPY, "w" to REWRITE)
        private val routerWires = listOf("p.j1 > clients.line", "p.j2 > internet.line", "n.toInside > r.in", "r.route > n.inside", "n.toOutside > a.in", "a.known > w.in", "a.unknown > c.in", "c.all > p.tx", "w.ready > p.tx")
        val switch = Scheme(core, base + "p.rx > m.in")
        val solutions = listOf(
            switch,
            Scheme(core + ("v" to VLAN), base + listOf("p.j3 > clients2.line", "p.rx > v.in", "v.own > m.in"), mapOf("v" to Setup(vlans = mapOf("p.j1" to 10, "p.j3" to 20)))),
            Scheme(core + ("l" to ACL), base + listOf("p.rx > l.in", "l.permit > m.in"), mapOf("l" to noVirus)),
            Scheme(router, routerWires + "p.rx > n.outside"),
            Scheme(router + ("l" to ACL), routerWires + listOf("p.j3 > clients2.line", "p.rx > l.in", "l.permit > n.outside"), mapOf("l" to noVirus)),
            Scheme(core + mapOf("k" to CLASSIFIER, "s" to SCHEDULER), base + listOf("p.rx > k.in", "k.urgent > s.urgent", "k.important > s.important", "k.normal > s.normal", "s.out > m.in"), mapOf("s" to Setup(shape = 70))),
            Scheme(core + ("l" to ACL), base + listOf("p.rx > l.in", "l.permit > m.in"), mapOf("l" to noVirus)),
            Orders.border, Orders.border, Orders.border
        )
    }

    private fun solve(site: Site, scheme: Scheme): Pair<Map<Goal, Boolean>, String> {
        val problems = mutableListOf<String>()
        val site0 = Orders.sandbox(site)
        // Where a network already stands, the job is to put its settings right.
        val w = if (site.preset > 0 && scheme == Orders.border) site0.copy(blocks = site0.blocks.map { if (it.type == BGP) it.copy(setup = Setup()) else it })
            else scheme.build(if (site.preset > 0) site0.copy(blocks = site0.blocks.filter { it.device == null }, wires = emptyList()) else site0, 1, problems)
        assertEquals(emptyList<String>(), problems)
        val r = Engine(w).run()
        return Orders.check(w, r, 1, site) to dump(w, r)
    }

    @Test fun everySiteHasASolution() {
        assertEquals(Orders.sites.size, solutions.size)
        val bad = Orders.sites.zip(solutions).mapIndexedNotNull { i, (site, scheme) -> solve(site, scheme).takeIf { r -> r.first.values.any { !it } }?.let { "$i ${it.first}\n${it.second}" } }
        assertEquals("", bad.joinToString("\n"))
    }

    @Test fun aBorderRouterLeftAsItWasLeaks() {
        val site = Orders.sites.last()
        val w = Orders.sandbox(site)
        val r = Engine(w).run()
        assertEquals(dump(w, r), false, Orders.check(w, r, 1, site)[Goal.NO_LEAK])
        assertTrue(r.flows.any { it.flow.traffic == Traffic.FOREIGN && it.share > 0.3 })
    }

    @Test fun aHubSolvesNone() = Orders.sites.forEachIndexed { i, site ->
        val scheme = if (site.groups.size > 1) hub.copy(wires = hub.wires + "p.j3 > clients2.line") else hub
        assertFalse("site $i", solve(site, scheme).first.values.all { it })
    }

    @Test fun aSwitchSolvesOnlyTheFirst() = Orders.sites.forEachIndexed { i, site ->
        val scheme = if (site.groups.size > 1) switch.copy(wires = switch.wires + "p.j3 > clients2.line") else switch
        assertEquals("site $i", i == 0, solve(site, scheme).first.values.all { it })
    }

    @Test fun everySolutionUsesOnlyWhatTheSiteNeeds() = Orders.sites.zip(solutions).forEach { (site, scheme) ->
        assertTrue(scheme.blocks.values.mapNotNull { it.research }.all { it in Orders.needs(site) })
    }
}
