package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ports, cables and racks: every subscriber needs a line and a place to plug it in. */
class PortsTest {
    private val rich = Provider.newGame(7, 0, "A").copy(money = 1e6, points = 1e5, earned = 100.0, research = Research.entries.toSet())

    private fun world(w: World = rich, scheme: Scheme = SitesTest.switch, place: Int = w.places.first().id): World {
        val problems = mutableListOf<String>()
        return scheme.build(Provider.sign(w, null, Peer.METRO, place).world, place, problems).also { assertEquals(emptyList<String>(), problems) }
    }

    private fun World.of(type: BlockType) = blocks.first { it.type == type }
    private fun World.people(s: Segment = Segment.FLATS) = blocks.first { it.segment == s && it.type == SUBSCRIBERS }
    private fun World.count(n: Double, s: Segment = Segment.FLATS) = copy(groups = groups.map { if (it.block == people(s).id) it.copy(count = n) else it })

    @Test fun everyFlatTakesAPortAndTheRestWait() {
        var w = world()
        assertEquals(16, w.bundles(w.people().id).single().ports.size) // four floors have cables
        // More floors: the bundle grows as far as the board has ports, whoever is left waits and pays nothing.
        for (z in 4..8) w = Provider.lay(w, w.places.first().id, z, Cable.DIRECT).also { assertNull(it.problem) }.world
        w = w.count(36.0)
        val lines = Lines.of(w, w.people())
        assertEquals(24.0, lines.served, 0.01)
        assertEquals(12.0, lines.waiting, 0.01)
        assertEquals(Problem.NO_PORTS, Provider.join(w, End(w.people().id, "line"), End(w.of(PORTS).id, "a1")).problem)
        val before = Money.of(w, Engine(w).run()).income
        // A second board joins by itself and only needs the cable.
        w = Provider.growDevice(w, w.devices.single().id).world
        val t = Provider.build(w, PORTS, w.devices.single().id)
        assertNull(t.problem)
        w = Provider.join(t.world, End(w.people().id, "line"), End(t.world.blocks.last { it.type == PORTS }.id, "a1")).world
        assertEquals(36.0, Lines.of(w, w.people()).served, 0.01)
        assertTrue(Money.of(w, Engine(w).run()).income > before * 1.3)
    }

    @Test fun aBoardNeedsAFront() {
        val w = world()
        assertEquals(Problem.NO_FRONT, Provider.build(w, PORTS, w.devices.single().id).problem)
    }

    @Test fun cablesGoOnlyWhereTheyReach() {
        val w = Provider.upgradePlace(Provider.upgradePlace(Provider.upgradePlace(Provider.upgradePlace(rich, rich.places.first().id).world, rich.places.first().id).world, rich.places.first().id).world, rich.places.first().id).world
        val p = w.places.first()
        val far = Area.zones(p).last()
        assertTrue(Area.metres(p, far) > Area.REACH)
        assertEquals(Problem.TOO_FAR, Provider.lay(w, p.id, far.index, Cable.DIRECT).problem)
        assertNull(Provider.lay(w, p.id, far.index, Cable.SHARED).problem)
        // The riser of an entrance is narrow: the seventh floor costs more.
        assertTrue(Area.price(p.copy(laid = (0..5).associateWith { Cable.DIRECT }), Area.zones(p)[6], Cable.DIRECT) > Area.price(p, Area.zones(p)[4], Cable.DIRECT))
    }

    @Test fun oneFibreServesThirtyTwoFlats() {
        var w = world()
        val p = w.places.first().id
        for (z in 0..8) w = Provider.lay(w, p, z, Cable.SHARED).world
        w = w.count(36.0)
        assertEquals("twisted pair board has nothing to take", 0.0, Lines.of(w, w.people()).served, 0.01)
        w = Provider.growDevice(w, w.devices.single().id).world
        w = Provider.build(w, PON, w.devices.single().id).also { assertNull(it.problem) }.world
        w = Provider.join(w, End(w.people().id, "line"), End(w.of(PON).id, "a1")).also { assertNull(it.problem) }.world
        assertEquals(2, w.bundles(w.people().id).first { x -> Lines.board(w, x)!!.type == PON }.ports.size)
        assertEquals(36.0, Lines.of(w, w.people()).served, 0.01)
        assertEquals(1, Rack.panels(w, p).size) // only the cross is left
    }

    @Test fun aBurntPortTakesOnlyItsFlatsAndTheyCanMove() {
        var w = world().count(16.0)
        val board = w.of(PORTS)
        w = w.copy(blocks = w.blocks.map { if (it.id == board.id) it.copy(dead = setOf(1, 2)) else it })
        assertEquals(14.0, Lines.of(w, w.people()).served, 0.01)
        w = Provider.movePorts(w, w.bundles(w.people().id).single().id).also { assertNull(it.problem) }.world
        assertEquals(16.0, Lines.of(w, w.people()).served, 0.01)
        assertTrue(Provider.repair(w, board.id).world.block(board.id)!!.dead.isEmpty())
        val off = Provider.switchPort(w, board.id, 5).world
        assertEquals(15.0, Lines.of(off, off.people()).served, 0.01)
    }

    @Test fun anExcavatorCutsEverythingBehindItUnlessThereIsARing() {
        var w = Provider.openPlace(rich, PlaceKind.DISTRICT, "D", 400f, 0f).world
        val p = w.places.last().id
        w = Provider.upgradePlace(Provider.upgradePlace(w, p).world, p).world
        w = Provider.lay(Provider.lay(w, p, 3, Cable.DIRECT).world, p, 6, Cable.DIRECT).world
        assertEquals(Problem.NOT_REACHED, Provider.lay(w, p, 10, Cable.DIRECT).problem)
        w = w.copy(events = listOf(Event(EventKind.DIG, 0, 100, p, 3.0)))
        assertEquals(setOf(3, 6), Area.dug(w, w.place(p)!!).intersect(w.place(p)!!.laid.keys))
        val ring = Provider.ring(w, p).world
        assertEquals(setOf(3), Area.dug(ring, ring.place(p)!!))
    }

    @Test fun aDemandingClientPaysForTwoCables() {
        var w = Provider.openPlace(rich, PlaceKind.DATACENTER, "DC", 400f, 0f).world
        val p = w.places.last().id
        w = world(w, place = p)
        val one = Service.of(w, Engine(w).run(), w.people(Segment.SERVERS))
        val first = w.devices.single().id
        w = Provider.copyDevice(w, first).also { assertNull(it.problem) }.world
        val second = w.devices.last().id
        w = Provider.join(w, End(w.people(Segment.SERVERS).id, "line"), End(w.boards(second).first().id, "a1")).also { assertNull(it.problem) }.world
        assertTrue(Lines.of(w, w.people(Segment.SERVERS)).twice > 0)
        assertNotNull(one)
    }

    @Test fun flatsOnTheDrawingMatchTheNumbers() {
        var w = world()
        for (z in 4..8) w = Provider.lay(w, w.places.first().id, z, Cable.DIRECT).world
        w = w.count(30.0)
        val all = Area.states(w, w.places.first(), w.people()).values.flatten().groupingBy { it }.eachCount()
        assertEquals(24, all[Area.State.ONLINE])
        assertEquals(6, all[Area.State.WAITS])
    }

    // ---------------------------------------------------------------- inside the switch

    private val lines = listOf("p.a1 > clients.line", "p.u1 > internet.line")
    private fun run(site: Site, s: Scheme): Pair<World, Report> { val problems = mutableListOf<String>(); val w = SitesTest.wide(site, s).build(Orders.sandbox(site), 1, problems); assertEquals(emptyList<String>(), problems); return w to Engine(w).run() }
    private fun Report.share(t: Traffic) = flows.filter { it.flow.traffic == t }.minOf { it.share }
    private val core = mapOf("p" to PORTS, "m" to MAC)
    private fun plain(memory: Setup = Setup()) = Scheme(core, lines, mapOf("mmu" to memory))
    private fun queue(w: World, r: Report) = r.queues.getValue(w.of(MMU).id).getValue("${w.of(PORTS).id}:u1")

    /** Servers send 88 of 100 Mbit/s: the port is fast enough, but bursts have to wait somewhere. */
    private val bursts = Site(listOf(SiteGroup(Segment.SERVERS, 22)), 1, 14, 1, mapOf(Goal.SERVED to 90))

    @Test fun memorySavesBursts() {
        val (w, good) = run(bursts, plain())
        assertTrue(dump(w, good), good.share(Traffic.SERVE) > 0.98)
        val (w2, tiny) = run(bursts, plain(Setup(reserve = 1, alpha = 0.02)))
        assertEquals(dump(w2, tiny), Reason.QUEUE_LIMIT, tiny.flows.first { it.flow.traffic == Traffic.SERVE }.losses.first().reason)
        assertTrue(queue(w2, tiny).used < queue(w, good).used)
    }

    @Test fun noMemoryHelpsAPortThatIsAlwaysTooSlow() {
        val flood = bursts.copy(groups = listOf(SiteGroup(Segment.SERVERS, 40)))
        val (w, r) = run(flood, plain())
        assertEquals(Reason.PORT_BUSY, r.flows.first { it.flow.traffic == Traffic.SERVE }.losses.first().reason)
        val more = w.copy(blocks = w.blocks.map { if (it.type == MMU) it.copy(level = 6) else it }).let { it to Engine(it).run() }
        assertEquals(r.share(Traffic.SERVE), more.second.share(Traffic.SERVE), 0.03)
        // Senders keep the queue full, and everybody waits in it.
        assertTrue("${queue(w, r).queues[2].delay}", queue(w, r).queues[2].delay > 40)
    }

    @Test fun whatIsInsideNeedsNoWires() {
        val w = world()
        val d = w.devices.single().id
        assertEquals(Problem.ALREADY, Provider.build(w, MAC, d).problem)
        assertEquals(Problem.NEEDS_OTHER, Provider.build(w, NAT, d).problem)
        assertEquals(listOf(ARP, REWRITE), Pipeline.companions(w, ROUTES, d))
        assertTrue(NAT !in Pipeline.offers(w, d, Stage.SEARCH) && ROUTES in Pipeline.offers(w, d, Stage.SEARCH))
        val t = Provider.build(Provider.growDevice(Provider.upgradePlace(w, w.places.first().id).world, d).world, ROUTES, d)
        assertNull(t.problem)
        assertEquals(Kind.ROUTER to emptySet<BlockType>(), Kind.of(t.world, d))
        // The memory of the ports cannot be taken out.
        assertEquals(Problem.GONE, Provider.remove(w, setOf(w.of(MMU).id)).problem)
        assertEquals(Problem.INSIDE_ONLY, Provider.cut(w, w.wireAt(w.of(MAC).id, "found")!!.id).problem)
    }
}
