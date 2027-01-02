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

    private val core = mapOf("p" to PORTS, "m" to MAC)
    private fun switch(extra: Map<String, BlockType> = emptyMap(), setups: Map<String, Setup> = emptyMap()) = Scheme(core + extra, lines, setups)
    private val parts = mapOf("p" to PORTS, "r" to ROUTES, "n" to NAT, "a" to ARP, "w" to REWRITE)
    private fun router(extra: Map<String, BlockType> = emptyMap()) = Scheme(parts + extra, lines)
    private fun FlowResult.stages(w: World) = success!!.path().mapNotNull { Pipeline.stageOf(w, it.block) }

    @Test fun hubDeliversToAFewButFillsEveryPortWithCopies() {
        val hub = Scheme(mapOf("p" to PORTS), lines)
        val (_, small) = run(site(SiteGroup(Segment.FLATS, 10)), hub)
        assertTrue(small.share(Traffic.WEB) > 0.97)
        val (w, big) = run(site(SiteGroup(Segment.FLATS, 70)), hub)
        assertTrue(dump(w, big), big.share(Traffic.WEB) < 0.9)
        assertEquals(Reason.PORT_BUSY, big.reason(Traffic.WEB))
        val (_, good) = run(site(SiteGroup(Segment.FLATS, 70)), switch())
        assertTrue("${good.share(Traffic.WEB)}", good.share(Traffic.WEB) > 0.97)
    }

    @Test fun aPacketGoesThroughTheStepsInOrder() {
        val (w, r) = run(site(flats), switch(mapOf("v" to VLAN, "l" to ACL, "k" to CLASSIFIER, "s" to SCHEDULER, "x" to LACP)))
        val way = r.flows.first { it.flow.traffic == Traffic.WEB }.stages(w)
        assertEquals(listOf(Stage.INTAKE, Stage.PARSE, Stage.PARSE, Stage.SEARCH, Stage.RULES, Stage.MEMORY, Stage.ORDER, Stage.SEND, Stage.INTAKE), way.take(9))
    }

    @Test fun everyPortHasAQueueInTheMemory() {
        val (w, r) = run(site(flats), Scheme(mapOf("p" to PORTS), lines))
        val p = w.blocks.first { it.type == PORTS }.id
        assertTrue(r.queues.values.single().keys.containsAll(setOf("$p:u1")))
        assertTrue(r.queues.values.single().values.all { it.queues.take(2).all { q -> q.rate == 0.0 } && !it.isSorted })
    }

    @Test fun privateAddressesNeedNat() {
        val (_, r) = run(site(office), switch())
        assertEquals(Reason.PRIVATE_SOURCE, r.reason(Traffic.WEB))
        val (_, good) = run(site(office), router())
        assertTrue("${good.flows.first().losses.map { it.reason to it.share }}", good.share(Traffic.WEB) > 0.97)
        assertTrue(good.share(Traffic.VOICE) > 0.97)
    }

    @Test fun routedPacketNeedsNewMacAddresses() {
        // The route table brings both blocks with it, so they are taken out by hand.
        val w = Scheme(parts, lines).build(Orders.sandbox(site(office)), 1)
        val bare = Provider.remove(w, w.blocks.filter { it.type == ARP || it.type == REWRITE }.map { it.id }.toSet()).world
        assertEquals(Reason.WRONG_MAC, Engine(bare).run().reason(Traffic.WEB))
        val silent = Provider.remove(w, w.blocks.filter { it.type == ARP }.map { it.id }.toSet()).world
        assertEquals(Reason.NO_ARP, Engine(silent).run().reason(Traffic.WEB))
    }

    @Test fun neighboursSeeForeignTrafficUntilVlansPartThem() {
        val two = site(SiteGroup(Segment.FLATS, 30), SiteGroup(Segment.FLATS, 30))
        val hub = Scheme(mapOf("p" to PORTS), lines + "p.a13 > clients2.line")
        val (w, r) = run(two, hub)
        assertTrue(w.blocks.filter { it.type == SUBSCRIBERS }.all { Service.of(w, r, it).isLeaking })
        val (w2, r2) = run(two, hub.copy(blocks = hub.blocks + ("v" to VLAN), setups = mapOf("v" to Setup(vlans = mapOf("p.a1" to 10, "p.a13" to 20)))))
        assertTrue(w2.blocks.filter { it.type == SUBSCRIBERS }.none { Service.of(w2, r2, it).isLeaking })
    }

    @Test fun listOfRulesWithoutPermitStopsEverything() {
        fun acl(vararg rules: Rule) = switch(mapOf("l" to ACL), mapOf("l" to Setup(rules = rules.toList())))
        val block = Rule(Rule.Match.PORT_445, false)
        val (_, bad) = run(site(flats), acl(block))
        assertEquals(Reason.DENIED, bad.reason(Traffic.WEB))
        val (_, wrongOrder) = run(site(flats), acl(Rule(Rule.Match.ANY, true), block))
        assertTrue(wrongOrder.share(Traffic.JUNK) > 0.9)
        val (_, good) = run(site(flats), acl(block, Rule(Rule.Match.ANY, true)))
        assertTrue(good.share(Traffic.WEB) > 0.97)
        assertEquals(0.0, good.share(Traffic.JUNK), 0.01)
    }

    /** What comes from the operator waits at the operator: only a scheduler that lets in a little less brings the queue home. */
    @Test fun priorityKeepsVoiceCleanOnABusyExit() {
        val busy = site(SiteGroup(Segment.FLATS, 110), exit = 2)
        val (_, plain) = run(busy, switch())
        assertTrue(plain.share(Traffic.VOICE) < 0.97)
        val classes = mapOf("k" to CLASSIFIER, "s" to SCHEDULER)
        val (_, late) = run(busy, switch(classes))
        assertTrue("${late.share(Traffic.VOICE)}", late.share(Traffic.VOICE) < 0.97)
        val (w, r) = run(busy, switch(classes, mapOf("s" to Setup(shape = 145))))
        assertTrue("voice ${plain.share(Traffic.VOICE)} -> ${r.share(Traffic.VOICE)}\n${dump(w, r)}", r.share(Traffic.VOICE) > 0.98)
    }

    @Test fun bothDirectionsHaveTheirOwnSpeed() {
        val (w, r) = run(site(SiteGroup(Segment.FLATS, 20), SiteGroup(Segment.SERVERS, 20), exit = 1), switch().copy(cables = lines + "p.a13 > clients2.line"))
        val exit = w.blocks.first { it.type == UPLINK }.id
        assertTrue(dump(w, r), r.load.getValue(exit) > 80 && r.back.getValue(exit) in 30.0..60.0)
        assertTrue(r.share(Traffic.VIDEO) > 0.95)
    }

    @Test fun theProcessorHearsItsNeighboursOnlyBehindAGuard() {
        val s = Orders.sites[7]
        fun sessions(guard: Setup?): Int {
            val scheme = if (guard == null) Orders.border else Orders.border.copy(blocks = Orders.border.blocks + ("o" to COPP), setups = mapOf("o" to guard))
            val w = scheme.build(Orders.sandbox(s), 1).let { it.copy(events = listOf(Event(EventKind.ATTACK_DEVICE, 0, 999, it.devices.single().id, 60.0))) }
            return Orders.sessions(w, 1, Engine(w).run()).size
        }
        assertEquals(0, sessions(null))
        assertEquals(2, sessions(Setup()))
        // One small limit for the protocols themselves closes the sessions too.
        assertEquals(0, sessions(Setup(guard = mapOf(Control.ROUTING to 1, Control.OTHER to 1))))
    }

    @Test fun twoEqualWaysAreUsedAtOnce() {
        val s = site(SiteGroup(Segment.FLATS, 40), exit = 1).copy(uplinks = listOf(Peer.METRO, Peer.METRO))
        fun used(extra: Map<String, BlockType>): List<Double> { val w = Orders.border.copy(blocks = Orders.border.blocks + extra).build(Orders.sandbox(s), 1); val r = Engine(w).run(); return w.blocks.filter { it.type == UPLINK }.map { r.load[it.id] ?: 0.0 } }
        assertTrue("${used(emptyMap())}", used(emptyMap()).min() < 5)
        assertTrue("${used(mapOf("e" to BALANCER))}", used(mapOf("e" to BALANCER)).min() > 25)
    }

    @Test fun tunnelMustBeOpenedOnTheOtherSide() {
        val r = run(site(office, office), router(mapOf("x" to CRYPTO)).let { it.copy(cables = lines + "p.a13 > clients2.line") }).second
        assertTrue(r.share(Traffic.BRANCH) > 0.95)
    }

    @Test fun attackIsCutByTheListOrTheLimiter() {
        val s = site(flats, exit = 4, attack = 130)
        val (_, plain) = run(s, switch())
        assertTrue("${plain.share(Traffic.ATTACK)}", plain.share(Traffic.ATTACK) > 0.3)
        val (_, limited) = run(s, switch(mapOf("l" to LIMITER), mapOf("l" to Setup(limit = 30))))
        assertTrue("${limited.share(Traffic.ATTACK)} ${limited.share(Traffic.WEB)}", limited.share(Traffic.ATTACK) < 0.3)
        assertTrue("${limited.share(Traffic.WEB)}", limited.share(Traffic.WEB) > 0.9)
    }

    @Test fun cacheTakesLoadOffTheExit() {
        val s = site(SiteGroup(Segment.FLATS, 60), exit = 2)
        val (w, plain) = run(s, switch())
        val (w2, r) = run(s, switch(mapOf("h" to CACHE)))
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
