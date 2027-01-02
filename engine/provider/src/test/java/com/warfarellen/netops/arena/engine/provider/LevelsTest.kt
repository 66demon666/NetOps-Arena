package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The chip, the rack, the building, the city and the company. */
class LevelsTest {
    private val rich = Provider.newGame(7, 0, "A").copy(money = 1e6, points = 1e5, earned = 100.0, research = Research.entries.toSet())
    private fun Turn.ok(): World { assertNull(problem); return world }
    private fun World.of(t: BlockType) = blocks.first { it.type == t }
    private fun World.run() = Engine(Provider.weather(this)).run()
    private fun World.wait(seconds: Int): World { var w = this; repeat(seconds) { w = Provider.weather(w); w = Provider.tick(w, Engine(w).run()).world }; return w }
    private fun World.income() = Money.of(this, Engine(this).run()).income

    /** A house with everybody online over a switch. */
    private val house: World = Scheme(linkedMapOf("p" to PORTS, "m" to MAC), listOf("p.a1 > clients.line", "p.u1 > internet.line")).build(Provider.sign(rich, null, Peer.METRO, rich.places.first().id).ok(), rich.places.first().id)

    // ---------------------------------------------------------------- the chip

    @Test fun aBlockWorksOnlyWhenItIsJoined() {
        val w0 = Scheme(linkedMapOf("p" to PORTS), listOf("p.a1 > clients.line", "p.u1 > internet.line")).build(Provider.sign(rich, null, Peer.METRO, 1).ok(), 1)
        val d = w0.devices.single().id
        var w = Provider.build(w0, MAC, d, isLoose = true).ok()
        assertTrue(Pipeline.gaps(w, d).any { it is Pipeline.Gap.Idle && it.type == MAC })
        assertEquals(0.0, w.run().load[w.of(MAC).id] ?: 0.0, 0.0)
        // By hand: the ports into the table, what is found into the memory, the unknown into copying.
        w = Provider.join(w, End(w.of(PORTS).id, "rx"), End(w.of(MAC).id, "in")).ok()
        w = Provider.join(w, End(w.of(MAC).id, "found"), End(w.of(MMU).id, "in")).ok()
        assertEquals(Reason.UNKNOWN_MAC, w.run().flows.first { it.flow.traffic == Traffic.WEB }.losses.first().reason)
        w = Provider.join(w, End(w.of(MAC).id, "unknown"), End(w.of(COPY).id, "in")).ok()
        assertTrue(w.run().flows.first { it.flow.traffic == Traffic.WEB }.share > 0.95)
        assertEquals(emptyList<Pipeline.Gap>(), Pipeline.gaps(w, d))
    }

    @Test fun aBlockIsPutIntoALineAndTheLineHealsWithoutIt() {
        val d = house.devices.single().id
        val line = house.wires.first { it.a == End(house.of(MAC).id, "found") }
        val w = Provider.build(house, ACL, d, isLoose = true, wire = line.id).ok()
        assertTrue(w.wires.any { it.a == line.a && it.b == End(w.of(ACL).id, "in") } && w.wires.any { it.a == End(w.of(ACL).id, "permit") && it.b == line.b })
        val boxes = Flowchart.boxes(w.inside(d)).map { Flowchart.box(it) }
        boxes.forEachIndexed { i, a -> boxes.drop(i + 1).forEach { assertTrue("$a $it", !a.hits(it)) } }
        val back = Provider.remove(w, setOf(w.of(ACL).id)).ok()
        assertTrue(back.wires.any { it.a == line.a && it.b == line.b })
    }

    @Test fun linesGoRoundBlocks() {
        val w = Orders.border.build(Orders.sandbox(Orders.sites[7]), 1)
        val inside = w.inside(w.devices.single().id)
        val lines = Flowchart.inner(w, w.devices.single().id)
        val tracks = Flowchart.tracks(inside, lines)
        assertEquals(lines.size, tracks.size)
        val boxes = Flowchart.boxes(inside).map { Flowchart.box(it) }
        tracks.values.forEach { t -> t.zipWithNext().forEach { (a, b) ->
            assertTrue("$t", a.first == b.first || a.second == b.second)
            for (c in minOf(a.first, b.first)..maxOf(a.first, b.first)) for (r in minOf(a.second, b.second)..maxOf(a.second, b.second)) assertTrue("$t at $c,$r", boxes.none { c in it.col until it.col + it.width && r in it.row until it.bottom })
        } }
    }

    @Test fun anOfficeBesideFlatsNeedsAVlan() {
        val w0 = Provider.openPlace(rich, PlaceKind.DISTRICT, "D", 600f, 0f).ok().let { it.copy(places = it.places.drop(1), blocks = it.blocks.filter { b -> b.place != 1 }, groups = it.groups.drop(1)) }
        val p = w0.places.single().id
        val one = Scheme(linkedMapOf("p" to PORTS48, "r" to ROUTES, "n" to NAT, "a" to ARP, "w" to REWRITE, "m" to MAC), listOf("p.a1 > clients.line", "p.a40 > clients2.line", "p.u1 > internet.line"))
        val w = one.build(Provider.addDevice(Provider.sign(w0, null, Peer.METRO, p).ok(), p, Chassis.MEDIUM, isEmpty = true).ok(), p)
        val office = w.blocks.first { it.segment == Segment.OFFICE }
        assertTrue(Service.of(w, w.run(), office).isMixed)
        val jacks = w.wires.filter { it.ports.isNotEmpty() }.map { x -> listOf(x.a, x.b).first { w.block(it.block)!!.type.isBoard }.let { "${it.block}:${it.socket}" } }
        val apart = Provider.build(w, VLAN, w.devices.single().id).ok().let { Provider.set(it, it.of(VLAN).id, Setup(vlans = mapOf(jacks[0] to 10, jacks[1] to 20))).ok() }
        assertTrue(!Service.of(apart, apart.run(), office).isMixed)
        assertTrue(apart.income() > w.income() * 1.05)
    }

    // ---------------------------------------------------------------- the rack

    private fun full(): World {
        var w = (4..23).fold(Provider.upgradePlace(house, 1).ok()) { w, z -> if (Area.zones(w.places.first()).getOrNull(z) == null) w else Provider.lay(w, 1, z, Cable.DIRECT).world }
        w = Provider.setPorts(w, w.bundles(w.of(SUBSCRIBERS).id).single().id, 24).ok()
        return w
    }

    @Test fun cordsNeedAnOrganizer() {
        val w = full()
        assertTrue(Cords.mess(w, 1) > 0.3)
        val d = w.devices.single()
        val neat = Provider.addGear(w, 1, GearKind.ORGANIZER, d.unit + 1).ok()
        assertEquals(0.0, Cords.mess(neat, 1), 0.0)
        assertTrue(Heat.of(neat, 1).getValue(d.id) < Heat.of(w, 1).getValue(d.id))
        // Cords thrown in by a novice hang in front of it until they are laid anew.
        val loose = neat.copy(wires = neat.wires.map { if (it.ports.size > 1) it.copy(isLoose = true) else it })
        assertTrue(Cords.mess(loose, 1) > 0.3)
        assertEquals(0.0, Cords.mess(Provider.tidy(loose, 1).ok().wait(40), 1), 0.0)
    }

    @Test fun aRackGetsHot() {
        var w = Provider.addDevice(house, 1, Chassis.MEDIUM).ok()
        repeat(4) { i -> listOf(VLAN, ACL, LIMITER, CRYPTO).getOrNull(i)?.let { w = Provider.build(w, it, w.devices.last().id).ok() } }
        w = w.copy(blocks = w.blocks.map { if (it.device == w.devices.last().id) it.copy(level = 12) else it })
        assertTrue("${Heat.of(w, 1)}", Heat.of(w, 1).values.max() > Heat.LIMIT)
        assertTrue(Provider.weather(w).of(MAC).pace < 1)
        assertTrue(Provider.weather(Provider.addGear(w, 1, GearKind.FAN).ok()).of(MAC).pace > Provider.weather(w).of(MAC).pace + 0.1)
    }

    @Test fun twoInputsSaveFromADarkOne() {
        fun dark(w: World, after: Long) = Provider.weather(w.copy(time = after, events = listOf(Event(EventKind.POWER, 0, 1000, 1, 0.0))))
        val d = house.devices.single().id
        val w = dark(house, 500)
        assertTrue(w.device(d)!!.isOff)
        assertEquals(Reason.NO_POWER, Engine(w).run().flows.first { it.flow.traffic == Traffic.WEB }.losses.first().reason)
        val two = Provider.addSupply(Provider.addInput(house, 1).ok(), d).ok()
        assertEquals(listOf(0, 1), two.device(d)!!.feeds)
        assertTrue(!dark(two, 500).device(d)!!.isOff)
        // Batteries hold for a while.
        val ups = Provider.addGear(house, 1, GearKind.UPS).ok()
        assertTrue(!dark(ups, 100).device(d)!!.isOff && dark(ups, 999).device(d)!!.isOff)
    }

    @Test fun everyModuleHasItsDistance() {
        val p = house.of(PORTS).id
        val up = End(house.of(UPLINK).id, "line")
        assertEquals(Problem.WRONG_FIBRE, Provider.join(house, End(p, "u2"), up, Module.COPPER).problem)
        assertEquals(Problem.SHORT_REACH, Provider.join(house, End(p, "u2"), up, Module.MULTIMODE).problem)
        assertEquals(Module.SINGLEMODE, Provider.join(house, End(p, "u2"), up).ok().wireAt(up.block, "line")!!.module)
    }

    // ---------------------------------------------------------------- the building

    private fun plant(hall: Hall): World { val w = Provider.offer(rich, Order(0, hall = hall, money = 1000.0, points = 10.0)); return Provider.plant(w, w.orders.last().id, "F").ok() }

    @Test fun copperDoesNotReachAcrossAFactory() {
        val w = plant(Hall.FACTORY)
        val root = w.places.last()
        // The corner of the assembly hall has neither a tray nor a cabinet near.
        assertEquals(Problem.NO_TRAY, Floor.offer(w, root.id, 8, RunKind.COPPER).problem)
        val trays = Provider.tray(w, root.id, (6..15).map { Floor.cell(4, it) }).ok()
        assertEquals(Problem.TOO_FAR, Floor.offer(trays, root.id, 8, RunKind.COPPER).problem)
        val closet = Provider.closet(trays, root.id, Floor.cell(3, 12), "1").ok()
        val near = Floor.offer(closet, closet.places.last().id, 8, RunKind.COPPER)
        assertNull(near.problem)
        assertTrue(near.metres < 60)
        assertNull(Provider.trunk(closet, root.id, closet.places.last().id).problem)
        assertEquals(listOf(Module.MULTIMODE to null), Provider.trunk(closet, root.id, closet.places.last().id).ok().let { t -> val w2 = Provider.addDevice(t, root.id, Chassis.SMALL).ok(); Provider.modules(w2, End(w2.blocks.last { it.type == PORTS }.id, "u1"), End(w2.blocks.first { it.type == TRUNK }.id, "line")) }.filter { it.first == Module.MULTIMODE })
    }

    @Test fun furnacesSpoilCopper() {
        val w = plant(Hall.FACTORY)
        val root = w.places.last().id
        val t = Provider.closet(Provider.tray(w, root, (6..11).map { Floor.cell(9, it) }).ok(), root, Floor.cell(8, 7), "1").ok()
        val node = t.places.last().id
        fun loss(kind: RunKind) = Floor.loss(Provider.run(t, node, 9, kind).ok().wait(60).place(node)!!)
        assertTrue(loss(RunKind.COPPER) > 0.1)
        assertEquals(0.0, loss(RunKind.SHIELDED), 0.0)
    }

    @Test fun aFullTrayNeedsASecondOne() {
        val w0 = plant(Hall.FACTORY)
        val root = w0.places.last()
        var w = Provider.tray(w0, root.id, (1..13).map { Floor.cell(2, it) }).ok()
        listOf(0, 1, 2, 5).forEach { w = Provider.run(w, root.id, it, RunKind.COPPER).ok() }
        assertEquals(Problem.TRAY_FULL, Provider.run(w, root.id, 7, RunKind.COPPER).problem)
        val more = Provider.tray(w, root.id, listOf(Floor.cell(3, 5), Floor.cell(2, 5)), isMore = true).ok()
        assertNotEquals(Problem.TRAY_FULL, Provider.run(more, root.id, 7, RunKind.COPPER).problem)
    }

    /** The whole contract, the way a player does it. */
    @Test fun aFactoryGoesOnline() {
        var w = plant(Hall.FACTORY)
        val root = w.places.last().id
        fun cells(c: IntRange, r: IntRange) = r.flatMap { y -> c.map { Floor.cell(it, y) } }
        w = Provider.tray(w, root, cells(2..2, 1..4) + cells(8..8, 1..4) + cells(9..9, 2..2) + cells(3..3, 9..9) + cells(2..3, 13..13) + cells(4..4, 6..15) + cells(9..9, 6..15)).ok()
        w = Provider.closet(w, root, Floor.cell(3, 12), "1").ok(); val a = w.places.last().id
        w = Provider.closet(w, root, Floor.cell(10, 10), "2").ok(); val b = w.places.last().id
        w = Provider.trunk(Provider.trunk(w, root, a).ok(), root, b).ok()
        fun run(node: Int, kind: RunKind, vararg o: Int) = o.forEach { i -> Provider.run(w, node, i, kind).let { t -> assertNull("$i", t.problem); w = t.world } }
        w = Provider.upgradePlace(w, a).ok(); w = Provider.upgradePlace(w, b).ok()
        run(root, RunKind.COPPER, 0, 1, 2); run(root, RunKind.FIBRE, 3, 4); run(a, RunKind.COPPER, 5, 6, 7, 8); run(b, RunKind.SHIELDED, 9, 10, 11)
        w = w.wait(120)
        w = Provider.sign(w, null, Peer.LONGHAUL, root).ok()
        val lan = linkedMapOf("p" to PORTS, "m" to MAC)
        w = Scheme(lan, listOf("p.a1 > clients.line")).build(w, a); w = Scheme(lan, listOf("p.a1 > clients.line")).build(w, b)
        listOf(a, b).forEach { n -> val t = w.blocks.first { it.type == TRUNK && it.place == n }; w = Provider.join(w, End(w.blocks.first { it.place == n && it.type == PORTS }.id, "u1"), End(t.id, "line")).ok() }
        w = Provider.addDevice(w, root, Chassis.MEDIUM, isEmpty = true).ok()
        w = Scheme(linkedMapOf("p" to PORTS, "p2" to PORTS, "r" to ROUTES, "n" to NAT, "a" to ARP, "w" to REWRITE, "m" to MAC), listOf("p.a1 > clients.line", "p2.a1 > clients.line", "p.u1 > internet.line")).build(w, root)
        val p = w.blocks.first { it.place == root && it.type == PORTS }.id
        w.blocks.filter { it.type == TRUNK && it.place == root }.forEachIndexed { i, t -> w = Provider.join(w, End(p, "u${i + 2}"), End(t.id, "line")).ok() }
        assertTrue(w.orders.any { it.hall != null })
        val done = w.wait(15)
        assertTrue(w.run().let { r -> w.blocks.filter { it.type == SUBSCRIBERS && it.place != 1 }.map { Service.of(w, r, it).let { s -> s.quality to s.worst?.reason } } }.toString(), done.orders.none { it.hall != null })
        assertTrue(done.ordersDone > w.ordersDone)
        // The factory stays a client.
        assertTrue(done.income() > 5)
    }

    // ---------------------------------------------------------------- the city

    private fun twoPoints(): World = Provider.openPlace(house, PlaceKind.DISTRICT, "B", 900f, 240f).ok()

    @Test fun aSpareCableInTheSameDuctIsNoSpare() {
        val w = twoPoints()
        val (a, b) = w.places.map { it.id }
        val from = Streets.of(w.place(a)!!); val to = Streets.of(w.place(b)!!)
        val first = Streets.way(w, from, to, false)!!
        val one = Provider.fibre(w, a, b, first, false).ok()
        val same = Provider.fibre(one, a, b, first, false).ok()
        assertEquals(first.size - 1, Streets.shared(same).size)
        assertTrue(!Staff.hasSpare(same, b))
        val second = Streets.way(w, from, to, true, Streets.streets(first).toSet())!!
        assertTrue(second.zipWithNext().none { (x, y) -> Streets.street(x, y) in Streets.streets(first) })
        val spare = Provider.fibre(one, a, b, second, true).ok()
        assertEquals(emptyMap<Int, List<Wire>>(), Streets.shared(spare))
        assertTrue(Staff.hasSpare(spare, b))
    }

    @Test fun aTornStreetIsMendedByPeople() {
        var w = twoPoints()
        val (a, b) = w.places.map { it.id }
        w = Provider.channel(w, a, b, Link.FIBRE).ok()
        assertTrue("fitters are at work", w.wires.last().brokenUntil > w.time)
        w = w.wait(90)
        assertEquals(0L, w.wires.first { it.link == Link.FIBRE }.brokenUntil)
        val street = Streets.streets(w.wires.first { it.link == Link.FIBRE }.path).first()
        val torn = Provider.weather(Staff.tear(w, street, false))
        assertNotEquals(0L, torn.wires.first { it.link == Link.FIBRE }.brokenUntil)
        assertEquals(emptyList<Cut>(), torn.wait(80).cuts)
    }

    @Test fun aStreetWithoutADuctNeedsAnOwnOneOrPoles() {
        val street = (0..40).map { Streets.crossing(it % 9, it / 9) }.map { Streets.street(it, Streets.near(it).first()) }.first { !Streets.hasPublic(it) }
        val (x, y) = Streets.ends(street)
        assertEquals(Problem.NO_DUCT, Streets.problem(rich, listOf(x, y), false))
        assertNull(Streets.problem(rich, listOf(x, y), true))
        assertNull(Streets.problem(Provider.dig(rich, street).ok(), listOf(x, y), false))
    }

    // ---------------------------------------------------------------- the company

    @Test fun peopleAreHiredWorkAndLeave() {
        var w = house.wait(2)
        assertEquals(3, w.company.applicants.size)
        val a = w.company.applicants.first { it.role == Role.ENGINEER }
        w = Staff.hire(w, a.id).ok()
        assertTrue(Staff.wages(w) > 0)
        w = Staff.tear(w, 7, false).wait(3)
        assertEquals(if (a.skill > 0.6) a.id else 0, w.company.jobs.single().worker)
        w = Staff.assign(w, w.company.jobs.single().id, a.id).wait(2)
        assertEquals(a.id, w.company.jobs.single().worker)
        assertTrue(Staff.update(w, a.id) { it.copy(mood = 0.01) }.wait(1).company.staff.none { it.id == a.id })
    }

    @Test fun everyDecisionHasConsequences() {
        var w = twoPoints()
        val (a, b) = w.places.map { it.id }
        w = Provider.fibre(w, a, b, Streets.way(w, Streets.of(w.place(a)!!), Streets.of(w.place(b)!!), true)!!, true).ok()
        w = w.copy(company = w.company.copy(staff = w.company.staff + Worker(77, 3, Role.ENGINEER, 0.5, 0.5)), cuts = listOf(Cut(5, false, 0)))
        w = Staff.add(w, JobKind.CUT, 5, 0, 30.0)
        val order = Order(99, hall = Hall.FACTORY, place = b, deadline = 1)
        DecisionKind.entries.forEach { k ->
            val target = when (k) {
                DecisionKind.RAISE, DecisionKind.TIRED, DecisionKind.POACH, DecisionKind.COURSE, DecisionKind.CONFERENCE -> 77
                DecisionKind.NIGHT -> w.company.jobs.last().id; DecisionKind.DEADLINE -> 99; DecisionKind.HOT, DecisionKind.INSPECTOR, DecisionKind.SPARE -> a
                DecisionKind.POLES -> Streets.streets(w.wires.last().path).first(); else -> 7
            }
            val asked = w.copy(orders = listOf(order), company = w.company.copy(decision = Decision(k, target, 50.0)))
            val results = (0 until k.options).map { Decisions.choose(asked, it).ok() }
            results.forEach { assertNull(it.company.decision) }
            assertEquals("$k", k.options, results.distinct().size)
            assertEquals("$k", 0.0 to k, Decisions.price(asked, asked.company.decision!!, k.options) to k)
        }
    }

    @Test fun theNetworkGivesReasonsForDecisions() {
        val kinds = (1..40).mapNotNull { Decisions.next(full(), full().run(), Random(it))?.kind }.toSet()
        assertEquals(setOf(DecisionKind.INSPECTOR), kinds)
    }

    @Test fun everythingNewIsSaved() {
        var w = plant(Hall.HOSPITAL)
        val root = w.places.last().id
        w = Provider.run(Provider.tray(w, root, listOf(3)).ok(), root, 1, RunKind.FIBRE).let { it.world }
        w = Provider.dig(Provider.addGear(Provider.addInput(w, 1).ok(), 1, GearKind.ORGANIZER).ok(), 9).ok().wait(3)
        w = Staff.tear(w, 9, true).let { it.copy(company = it.company.copy(decision = Decision(DecisionKind.RIVAL, 1, 2.0), promises = listOf(Promise(Promise.Kind.SPARE, 9, 1, 3.0)), past = listOf(DecisionKind.POLES))) }
        assertEquals(w, WorldCodec.decode(WorldCodec.encode(w)))
        assertNull("an old game starts anew", WorldCodec.decode(WorldCodec.encode(w).replace("\"v\":5", "\"v\":4")))
    }
}
