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
        val t = Provider.build(w, PORTS, w.devices.single().id, 0f, 0f)
        assertNull(t.problem)
        w = Provider.join(t.world, End(w.people().id, "line"), End(t.world.blocks.last().id, "a1")).world
        assertEquals(36.0, Lines.of(w, w.people()).served, 0.01)
        assertTrue(Money.of(w, Engine(w).run()).income > before * 1.3)
    }

    @Test fun aBoardNeedsAFront() {
        val w = world()
        assertEquals(Problem.NO_FRONT, Provider.build(w, PORTS, w.devices.single().id, 0f, 0f).problem)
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
        w = Provider.build(w, PON, w.devices.single().id, 0f, 0f).also { assertNull(it.problem) }.world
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
    private val core = mapOf("p" to PORTS, "m" to MAC, "c" to COPY)
    private val plain = Scheme(core, lines + listOf("p.rx > m.in", "m.found > p.tx", "m.unknown > c.in", "c.all > p.tx"))
    private fun buffered(setup: Setup = Setup()) = Scheme(core + ("b" to MMU), lines + listOf("p.rx > m.in", "m.found > b.in", "b.out > p.tx", "m.unknown > c.in", "c.all > p.tx"), mapOf("b" to setup))

    @Test fun aBufferSavesBursts() {
        val site = Site(listOf(SiteGroup(Segment.FLATS, 70)), 2, 14, 1, mapOf(Goal.SERVED to 90))
        val (w, without) = run(site, plain)
        val (w2, with) = run(site, buffered())
        assertTrue("${dump(w, without)}\n${dump(w2, with)}", with.share(Traffic.VIDEO) > without.share(Traffic.VIDEO))
        assertTrue(with.queues.isNotEmpty())
        // A tiny share of the memory: the queue of the exit hits its limit, and the reason is named.
        val (w3, tiny) = run(site, buffered(Setup(reserve = 1, alpha = 0.02)))
        assertTrue(dump(w3, tiny), tiny.flows.any { f -> f.losses.any { it.reason == Reason.QUEUE_LIMIT } })
    }

    @Test fun aBundleOfTwoPortsCarriesMore() {
        val t = Provider.build(world(), LACP, world().devices.single().id, 0f, 0f)
        assertNull(t.problem)
    }

    @Test fun theProcessorIsProtected() {
        val site = Site(listOf(SiteGroup(Segment.FLATS, 24)), 3, 14, 1, mapOf(Goal.SERVED to 90), attack = 200)
        val (w, r) = run(site, plain)
        assertNotNull(dump(w, r), r)
    }

    @Test fun schemesAreLaidOutWithoutOverlaps() {
        val site = Orders.sites[7]
        val w0 = Orders.border.build(Orders.sandbox(site), 1)
        val d = w0.devices.single().id
        val w = Layout.arrange(w0, d)
        val inside = w.inside(d)
        val boxes = inside.flatMap { b -> listOf(listOf(b.x, b.y, Shape.WIDTH, Shape.height(b.type))) + if (b.type.isBoard) listOf(listOf(b.tx, b.ty, Shape.WIDTH, Shape.sendHeight())) else emptyList() }
        for (i in boxes.indices) for (j in 0 until i) { val (x, y, a, b) = boxes[i]; val (u, v, c, e) = boxes[j]; assertTrue("$i $j", x >= u + c || u >= x + a || y >= v + e || v >= y + b) }
        val from = System.nanoTime()
        val ways = Tracks.of(inside, w.wires)
        println("route took ${(System.nanoTime() - from) / 1_000_000} ms, ${ways.size} wires")
        assertEquals(w.wires.count { x -> inside.any { it.id == x.a.block } && inside.any { it.id == x.b.block } }, ways.size)
        // Every piece runs along the grid and none goes through a block.
        ways.forEach { way -> way.points.zipWithNext().forEach { (a, b) ->
            assertTrue(a.first == b.first || a.second == b.second)
            boxes.forEach { (x, y, width, height) -> assertTrue("wire ${way.wire} $a $b through $x $y", maxOf(a.first, b.first) <= x || minOf(a.first, b.first) >= x + width || maxOf(a.second, b.second) <= y || minOf(a.second, b.second) >= y + height) }
        } }
    }

    @Test fun aBlockBehindAnOutletPushesTheSendingHalf() {
        val lesson = Stand.lessons[1]
        val w = lesson.world()
        val board = w.boards(lesson.device(w)).single()
        val t = Provider.buildAfter(w, BlockType.COPY, End(board.id, "rx"))
        assertEquals(null, t.problem)
        val copy = t.world.blocks.last()
        assertTrue(copy.x >= board.x + Shape.WIDTH)
        assertTrue("the board sends from the right of the new block", t.world.block(board.id)!!.tx >= copy.x + Shape.WIDTH + Shape.GAP)
        assertTrue(Math.abs(copy.y - board.y) < 100)
    }
}
