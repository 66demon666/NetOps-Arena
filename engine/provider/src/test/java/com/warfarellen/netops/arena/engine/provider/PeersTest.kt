package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Other networks: contracts, tariffs, sessions, and what goes wrong with them. */
class PeersTest {
    private val rich = Provider.newGame(7, 0, "A").copy(money = 1e6, points = 1e5, earned = 100.0, research = Research.entries.toSet())

    /** A point with a border router and cables to [peers], the first in jack 4. */
    private fun border(vararg peers: Peer, w0: World = rich, sessions: Map<String, Session?> = emptyMap()): World {
        val place = w0.places.first().id
        // Exchanges are met only in a data centre, the people of the point stay who they are.
        fun kind(w: World, k: PlaceKind) = w.copy(places = w.places.map { if (it.id == place) it.copy(kind = k) else it })
        var w = kind(peers.fold(kind(w0, PlaceKind.DATACENTER)) { w, p -> Provider.sign(w, null, p, place).also { assertNull("$p", it.problem) }.world }, w0.places.first().kind)
        w = Provider.upgradePlace(Provider.upgradePlace(w, place).world, place).world
        w = Provider.addDevice(w, place, Chassis.LARGE, isEmpty = true).world
        val problems = mutableListOf<String>()
        w = Orders.border.copy(cables = Orders.border.cables.filter { peers.size > 1 || "internet2" !in it }, sessions = mapOf("bgp" to sessions)).build(w, place, problems)
        assertEquals(emptyList<String>(), problems)
        return w
    }

    private fun run(w: World) = Engine(w).run()
    private fun Report.of(t: Traffic, d: Dest? = null) = flows.first { it.flow.traffic == t && (d == null || it.flow.dest == d) }
    private fun World.up(p: Peer) = blocks.first { it.peer == p }.id
    private fun FlowResult.way(w: World) = success!!.path().mapNotNull { s -> w.block(s.block)?.peer }.distinct()

    @Test fun theDeviceIsNamedByWhatIsInside() {
        val w = border(Peer.METRO, Peer.LONGHAUL)
        val d = w.devices.single().id
        assertEquals(Kind.BORDER to emptySet<BlockType>(), Kind.of(w, d))
        val noArp = Provider.remove(w, setOf(w.blocks.first { it.type == ARP }.id)).world
        assertEquals(Kind.BORDER to setOf(ARP), Kind.of(noArp, d))
        assertEquals(listOf(Pipeline.Gap.Missing(ARP)), Pipeline.gaps(noArp, d))
        assertEquals(Kind.EMPTY, Kind.of(Provider.addDevice(w.copy(places = w.places.map { it.copy(level = 4) }), w.places.first().id, Chassis.SMALL).world.let { it.copy(wires = it.wires) }, 999).first)
    }

    @Test fun traffficGoesPastTheOperatorOnlyWithAnExchange() {
        val w = border(Peer.METRO, Peer.EXCHANGE)
        val r = run(w)
        assertEquals(dump(w, r), listOf(Peer.EXCHANGE), r.of(Traffic.VIDEO).way(w))
        assertEquals(listOf(Peer.METRO), r.of(Traffic.WEB, Dest.REST).way(w))
        assertTrue(r.flows.filter { it.flow.traffic == Traffic.WEB || it.flow.traffic == Traffic.VIDEO }.all { it.share > 0.95 })
        // Without sessions the exchange is a dead cable.
        val plain = Provider.set(w, w.blocks.first { it.type == BGP }.id, Setup()).world
        assertEquals(listOf(Peer.METRO), run(plain).of(Traffic.VIDEO).way(plain))
    }

    @Test fun preferenceDecidesWhereToAndAnnouncementDecidesWhereFrom() {
        val names = mapOf("internet" to Session(50, Session.Announce.OWN), "internet2" to Session(100, Session.Announce.OWN))
        val w = border(Peer.METRO, Peer.LONGHAUL, sessions = names)
        assertEquals(listOf(Peer.LONGHAUL), run(w).of(Traffic.WEB).way(w))
        // We send through one and have announced ourselves only to the other: answers come that way.
        val bent = border(Peer.METRO, Peer.LONGHAUL, sessions = names + ("internet2" to Session(100, Session.Announce.NOTHING)))
        assertEquals(listOf(Peer.LONGHAUL, Peer.METRO), run(bent).of(Traffic.WEB).way(bent))
        val mute = border(Peer.METRO, Peer.LONGHAUL, sessions = names.mapValues { it.value.copy(announce = Session.Announce.NOTHING) })
        assertEquals(Reason.NO_RETURN, run(mute).of(Traffic.WEB).losses.first().reason)
    }

    @Test fun theSecondOperatorSavesFromAnOutage() {
        fun out(w: World) = w.copy(events = listOf(Event(EventKind.OUTAGE, 0, 100, Peer.METRO.ordinal)))
        val w = out(border(Peer.METRO, Peer.LONGHAUL))
        assertTrue(run(w).of(Traffic.WEB).share > 0.95)
        val one = out(border(Peer.METRO))
        assertEquals(0.0, run(one).of(Traffic.WEB).share, 0.01)
        // Without a session nobody tells that the operator is gone, so the second cable does not help.
        val deaf = out(border(Peer.METRO, Peer.LONGHAUL)).let { x -> Provider.set(x, x.blocks.first { it.type == BGP }.id, Setup()).world }
        assertEquals(Reason.OUTAGE, run(deaf).of(Traffic.WEB).losses.first().reason)
        assertEquals(Reason.OUTAGE, run(one.copy(blocks = one.blocks.map { if (it.type == ROUTES) it.copy(setup = Setup(routes = mapOf(Net.INTERNET to "${one.blocks.first { it.type == PORTS }.id}:u1"))) else it })).of(Traffic.WEB).losses.first().reason)
    }

    @Test fun aFalseRouteIsBelievedOnlyWithoutAFilter() {
        fun world(isFiltered: Boolean) = border(Peer.METRO, Peer.EXCHANGE, sessions = mapOf("internet2" to Session(150, Session.Announce.OWN, isFiltered))).let { it.copy(events = listOf(Event(EventKind.HIJACK, 0, 100, it.up(Peer.EXCHANGE)))) }
        assertEquals(Reason.HIJACKED, run(world(false)).of(Traffic.WEB, Dest.REST).losses.first().reason)
        assertTrue(run(world(true)).of(Traffic.WEB, Dest.REST).share > 0.95)
    }

    @Test fun aLeakBringsStrangersAndThenTheSessionIsClosed() {
        var w = border(Peer.METRO, Peer.LONGHAUL, sessions = mapOf("internet2" to Session(100, Session.Announce.ALL)))
        assertTrue(run(w).flows.any { it.flow.traffic == Traffic.FOREIGN && it.share > 0.3 })
        val seen = mutableListOf<News>()
        repeat(Meter.PATIENCE.toInt() + 3) { val t = Provider.tick(w, run(w)); w = t.world; seen += t.news }
        assertEquals(w.up(Peer.LONGHAUL), seen.single { it.kind == News.Kind.SESSION_CLOSED }.block)
        assertEquals(Reason.SESSION_CLOSED, Net(w).exit(w.up(Peer.LONGHAUL))!!.fault)
        assertTrue(run(w).flows.none { it.flow.traffic == Traffic.FOREIGN })
    }

    @Test fun aCustomerNeedsTheWholeInternetFromUs() {
        fun world(a: Session.Announce): World {
            var w = Provider.sign(border(Peer.METRO, Peer.LONGHAUL), null, Peer.YARD, rich.places.first().id).world
            w = Provider.join(w, End(w.up(Peer.YARD), "line"), End(w.blocks.first { it.type == PORTS }.id, "u3")).world
            return Provider.set(w, w.blocks.first { it.type == BGP }.id, w.blocks.first { it.type == BGP }.setup.let { it.copy(sessions = it.sessions + (w.up(Peer.YARD) to Session(200, a))) }).world
        }
        val w = world(Session.Announce.ALL)
        val r = run(w)
        assertTrue(dump(w, r), Service.of(w, r, w.block(w.up(Peer.YARD))!!).quality > 0.9)
        assertTrue(r.flows.none { it.flow.traffic == Traffic.FOREIGN })
        assertEquals(Reason.NO_RETURN, run(world(Session.Announce.OWN)).flows.first { it.flow.from == w.up(Peer.YARD) }.losses.first().reason)
    }

    @Test fun theTariffForgivesShortSplashes() {
        val w = border(Peer.METRO)
        val id = w.up(Peer.METRO)
        fun rent(commit: Int, vararg samples: Float) = Provider.set(w, id, Setup(commit = commit)).world.copy(meters = mapOf(id to Meter(samples.toList()))).let { Peers.rent(it, it.block(id)!!) }
        val calm = FloatArray(58) { 20f }
        assertTrue(rent(25, *calm) < rent(0, *calm))
        assertEquals(rent(25, *calm), rent(25, *calm, 90f, 90f), 1e-9)
        assertTrue(rent(25, *FloatArray(60) { 90f }) > rent(0, *FloatArray(60) { 90f }))
    }

    @Test fun contractsHaveConditions() {
        val w = rich
        val p = w.places.first().id
        assertEquals(Problem.NOT_STUDIED, Provider.sign(w.copy(research = emptySet()), null, Peer.LONGHAUL, p).problem)
        assertEquals(Problem.NEEDS_DATACENTRE, Provider.sign(w, null, Peer.EXCHANGE, p).problem)
        val hall = Provider.openPlace(w, PlaceKind.DATACENTER, "D", 600f, 0f).world
        assertEquals(Problem.LITTLE_TRAFFIC, Provider.sign(hall, run(w.copy(groups = emptyList(), blocks = emptyList())), Peer.VIDEO, hall.places.last().id).problem)
        val one = Provider.sign(w, null, Peer.METRO, p).world
        assertEquals(Problem.ONE_LINK, Provider.sign(one, null, Peer.METRO, p).problem)
    }
}
