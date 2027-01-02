package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The right scheme delivers, the typical mistake does not, and the reason is named. */
class EngineTest {
    private fun site(vararg groups: SiteGroup, exit: Int = 4, attack: Int = 0) = Site(groups.toList(), exit, 30, 1, mapOf(Goal.SERVED to 90), attack)
    private val flats = SiteGroup(Segment.FLATS, 30)
    private val office = SiteGroup(Segment.OFFICE, 20)

    private fun run(site: Site, scheme: Scheme): Pair<World, Report> {
        val problems = mutableListOf<String>()
        val w = SitesTest.wide(site, scheme).build(Orders.sandbox(site), 1, problems)
        assertEquals(emptyList<String>(), problems)
        return (w to Engine(w).run())
    }

    private fun Report.share(t: Traffic) = flows.filter { it.flow.traffic == t }.minOf { it.share }
    private fun Report.reason(t: Traffic) = flows.first { it.flow.traffic == t }.losses.firstOrNull()?.reason

    private val lines = listOf("p.a1 > clients.line", "p.u1 > internet.line")

    @Test fun hubDeliversToAFewButLoadsThePortsWithCopies() {
        val hub = Scheme(mapOf("p" to PORTS, "c" to COPY), lines + listOf("p.rx > c.in", "c.all > p.tx"))
        val (_, small) = run(site(SiteGroup(Segment.FLATS, 10)), hub)
        assertTrue(small.share(Traffic.WEB) > 0.97)
        val (w, big) = run(site(SiteGroup(Segment.FLATS, 60)), hub)
        assertTrue(big.share(Traffic.WEB) < 0.9)
        assertEquals(Reason.OVERLOAD, big.reason(Traffic.WEB))
        val (w2, switch) = run(site(SiteGroup(Segment.FLATS, 60)), switch())
        assertTrue("${switch.share(Traffic.WEB)}", switch.share(Traffic.WEB) > 0.97)
        assertTrue("${switch.load.getValue(w2.blocks.first { it.type == UPLINK }.id)} ${big.load.getValue(w.blocks.first { it.type == UPLINK }.id)}", switch.load.getValue(w2.blocks.first { it.type == UPLINK }.id) > 1.5 * big.load.getValue(w.blocks.first { it.type == UPLINK }.id))
    }

    private fun switch(extra: Map<String, BlockType> = emptyMap(), wires: List<String> = emptyList()) = Scheme(
        mapOf("p" to PORTS, "m" to MAC, "c" to COPY) + extra, lines + listOf("p.rx > m.in", "m.found > p.tx", "m.unknown > c.in", "c.all > p.tx") + wires
    )

    @Test fun switchWithoutCopyNeverLearnsAnybody() {
        val (_, r) = run(site(flats), Scheme(mapOf("p" to PORTS, "m" to MAC), lines + listOf("p.rx > m.in", "m.found > p.tx")))
        assertEquals(0.0, r.share(Traffic.WEB), 0.01)
        assertEquals(Reason.UNKNOWN_MAC, r.reason(Traffic.WEB))
    }

    @Test fun privateAddressesNeedNat() {
        val (_, r) = run(site(office), switch())
        assertEquals(Reason.PRIVATE_SOURCE, r.reason(Traffic.WEB))
        val (_, good) = run(site(office), router())
        assertTrue("${good.flows.first().losses.map { it.reason to it.share }}", good.share(Traffic.WEB) > 0.97)
        assertTrue(good.share(Traffic.VOICE) > 0.97)
    }

    private fun router(change: (String) -> String? = { it }) = Scheme(
        mapOf("p" to PORTS, "n" to NAT, "r" to ROUTES, "a" to ARP, "c" to COPY, "w" to REWRITE),
        (lines + listOf("p.rx > n.outside", "n.toInside > r.in", "r.route > n.inside", "n.toOutside > a.in", "a.known > w.in", "a.unknown > c.in", "c.all > p.tx", "w.ready > p.tx")).mapNotNull(change)
    )

    @Test fun natBeforeRoutingDoesNotWork() {
        val (_, r) = run(site(office), Scheme(
            mapOf("p" to PORTS, "n" to NAT, "r" to ROUTES, "a" to ARP, "c" to COPY, "w" to REWRITE),
            lines + listOf("p.rx > n.inside", "n.toOutside > r.in", "r.route > a.in", "a.known > w.in", "a.unknown > c.in", "c.all > p.tx", "w.ready > p.tx")
        ))
        assertEquals(Reason.NOT_ROUTED, r.reason(Traffic.WEB))
    }

    @Test fun answersToTheRouterItselfAreLostWhenRoutingComesBeforeNat() {
        val (_, r) = run(site(office), router { if (it.startsWith("p.rx")) "p.rx > r.in" else if (it.startsWith("n.toInside")) null else it })
        assertEquals(Reason.TO_DEVICE, r.reason(Traffic.WEB))
    }

    @Test fun routedPacketNeedsNewMacAddresses() {
        val (_, r) = run(site(office), router { if (it.startsWith("n.toOutside")) "n.toOutside > p.tx" else if (it.startsWith("a.") || it.startsWith("w.")) null else it })
        assertEquals(Reason.WRONG_MAC, r.reason(Traffic.WEB))
        val (_, silent) = run(site(office), router { if (it.startsWith("a.unknown")) null else it })
        assertEquals(Reason.NO_ARP, silent.reason(Traffic.WEB))
    }

    @Test fun neighboursSeeForeignTrafficUntilVlansPartThem() {
        val two = site(SiteGroup(Segment.FLATS, 30), SiteGroup(Segment.FLATS, 30))
        val hub = Scheme(mapOf("p" to PORTS, "c" to COPY), lines + listOf("p.a13 > clients2.line", "p.rx > c.in", "c.all > p.tx"))
        val (w, r) = run(two, hub)
        assertTrue(w.blocks.filter { it.type == SUBSCRIBERS }.all { Service.of(w, r, it).isLeaking })
        val vlan = Setup(vlans = mapOf("p.a1" to 10, "p.a13" to 20))
        val (w2, r2) = run(two, hub.copy(blocks = hub.blocks + ("v" to VLAN), wires = lines + listOf("p.a13 > clients2.line", "p.rx > v.in", "v.own > c.in", "c.all > p.tx"), setups = mapOf("v" to vlan)))
        assertTrue(w2.blocks.filter { it.type == SUBSCRIBERS }.none { Service.of(w2, r2, it).isLeaking })
        assertTrue("${r2.flows.first().losses.map { it.reason to it.share }}", r2.share(Traffic.WEB) > r.share(Traffic.WEB))
    }

    @Test fun listOfRulesWithoutPermitStopsEverything() {
        fun acl(vararg rules: Rule) = switch(mapOf("l" to ACL), listOf("p.rx > l.in", "l.permit > m.in")).copy(setups = mapOf("l" to Setup(rules = rules.toList())))
        val block = Rule(Rule.Match.PORT_445, false)
        val (_, bad) = run(site(flats), acl(block))
        assertEquals(Reason.DENIED, bad.reason(Traffic.WEB))
        val (_, wrongOrder) = run(site(flats), acl(Rule(Rule.Match.ANY, true), block))
        assertTrue(wrongOrder.share(Traffic.JUNK) > 0.9)
        val (_, good) = run(site(flats), acl(block, Rule(Rule.Match.ANY, true)))
        assertTrue(good.share(Traffic.WEB) > 0.97)
        assertEquals(0.0, good.share(Traffic.JUNK), 0.01)
    }

    @Test fun priorityKeepsVoiceCleanOnABusyExit() {
        val busy = site(SiteGroup(Segment.FLATS, 110), exit = 2)
        val (_, plain) = run(busy, switch())
        assertTrue(plain.share(Traffic.VOICE) < 0.95)
        val (_, r) = run(busy, switch(mapOf("k" to CLASSIFIER, "s" to SCHEDULER), listOf("p.rx > k.in", "k.urgent > s.urgent", "k.important > s.important", "k.normal > s.normal", "s.out > m.in")).copy(setups = mapOf("s" to Setup(shape = 110))))
        assertTrue("voice ${plain.share(Traffic.VOICE)} -> ${r.share(Traffic.VOICE)}", r.share(Traffic.VOICE) > 0.98)
    }

    @Test fun tunnelMustBeOpenedOnTheOtherSide() {
        val r = run(site(office, office), router().let { it.copy(blocks = it.blocks + ("x" to CRYPTO), wires = it.wires.filter { l -> !l.startsWith("p.rx") } + listOf("p.a13 > clients2.line", "p.rx > x.in", "x.out > n.outside")) }).second
        assertTrue(r.share(Traffic.BRANCH) > 0.95)
    }

    @Test fun attackIsCutByTheListOrTheLimiter() {
        val s = site(flats, exit = 4, attack = 130)
        val (_, plain) = run(s, switch())
        assertTrue("${plain.share(Traffic.ATTACK)}", plain.share(Traffic.ATTACK) > 0.3)
        val (_, limited) = run(s, switch(mapOf("l" to LIMITER), listOf("p.rx > l.in", "l.ok > m.in")).copy(setups = mapOf("l" to Setup(limit = 30))))
        assertTrue("${limited.share(Traffic.ATTACK)} ${limited.share(Traffic.WEB)}", limited.share(Traffic.ATTACK) < 0.3)
        assertTrue("${limited.share(Traffic.WEB)}", limited.share(Traffic.WEB) > 0.9)
    }

    @Test fun cacheTakesLoadOffTheExit() {
        val s = site(SiteGroup(Segment.FLATS, 60), exit = 2)
        val (w, plain) = run(s, switch())
        val (w2, r) = run(s, switch(mapOf("h" to CACHE), listOf("p.rx > h.in", "h.miss > m.in", "h.hit > m.in")))
        fun exit(x: World, y: Report) = y.load.getValue(x.blocks.first { it.type == UPLINK }.id)
        assertTrue(exit(w2, r) < exit(w, plain) * 0.9)
        assertTrue("${r.share(Traffic.VIDEO)}", r.share(Traffic.VIDEO) > 0.97)
    }

    @Test fun sameSchemeAlwaysGivesTheSame() {
        val a = run(site(office, flats), router()).second
        val b = run(site(office, flats), router()).second
        assertEquals(a.flows.map { it.share }, b.flows.map { it.share })
    }
}
