package com.warfarellen.netops.arena.engine.provider

import com.warfarellen.netops.arena.engine.provider.BlockType.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderTest {
    /** Seen on a phone: whoever read the texts for some minutes had no money left for the first network. */
    @Test fun anEmptyPurseNeverEndsTheGame() {
        fun wait(w0: World, seconds: Int): World { var w = w0; repeat(seconds) { w = Provider.tick(w, Engine(w).run()).world }; return w }
        val start = Provider.newGame(1, 0, "A")
        val later = wait(start, 1800)
        assertEquals(start.money, later.money, 0.01)
        assertEquals(start.groups.sumOf { it.count }, later.groups.sumOf { it.count }, 0.01)
        val broke = wait(start.copy(money = 0.0, earned = 50.0), 300)
        assertTrue(broke.money >= Money.MINIMUM - 1)
    }

    private val start = Provider.newGame(7, 0, "A")
    private val rich = start.copy(money = 1e6, points = 1e5, research = Research.entries.toSet())
    private fun World.of(type: BlockType) = blocks.first { it.type == type }

    private fun world(w: World = rich, scheme: Scheme = SitesTest.switch): World {
        val problems = mutableListOf<String>()
        val place = w.places.first().id
        val withExit = Provider.sign(w, null, Peer.METRO, place).world
        return scheme.build(withExit, place, problems).also { assertEquals(emptyList<String>(), problems) }
    }

    private fun World.play(seconds: Int, onNews: (News) -> Unit = {}): World {
        var w = this
        repeat(seconds) { w = Provider.weather(w); val t = Provider.tick(w, Engine(w).run()); t.news.forEach(onNews); w = t.world }
        return w
    }

    @Test fun startMoneyIsEnoughForTheFirstNetworkAndItEarns() {
        val w = world(start, SitesTest.hub)
        assertTrue(w.money >= 0)
        val later = w.play(60)
        assertTrue("${w.money} -> ${later.money}", later.money > w.money + 18)
        assertTrue(later.groups.single().count > w.groups.single().count)
    }

    @Test fun withoutServicePeopleLeaveButTheGameDoesNotEnd() {
        val w = start.copy(earned = 50.0).play(600) // before the first income nobody is in a hurry
        assertTrue(w.groups.single().mood < 0.2)
        assertTrue(w.groups.single().count > 1)
        assertTrue(w.money in 0.0..Provider.START_MONEY)
        assertEquals(Problem.LAST_PLACE, Provider.closePlace(w, w.places.single().id).problem)
    }

    @Test fun onlySocketsThatFitAreJoined() {
        val w = world()
        val p = w.of(PORTS).id
        val m = w.of(MAC).id
        assertEquals(Problem.SAME_WAY, Provider.join(w, End(p, "rx"), End(m, "found")).problem)
        assertEquals(Problem.SAME_WAY, Provider.join(w, End(p, "u4"), End(m, "in")).problem)
        assertEquals(Problem.NEEDS_PORTS, Provider.join(w, End(w.of(SUBSCRIBERS).id, "line"), End(w.of(UPLINK).id, "line")).problem)
        // The other way round is the same wire, and an outlet keeps one wire.
        val again = Provider.join(w, End(m, "in"), End(p, "rx"))
        assertNull(again.problem)
        assertEquals(w.wires.size, again.world.wires.size)
    }

    @Test fun twoPointsNeedABackbone() {
        var w = world()
        w = Provider.openPlace(w, PlaceKind.CABINET, "B", 380f, 0f).world
        val b = w.places.last()
        w = Scheme(mapOf("p" to PORTS, "m" to MAC, "c" to COPY), listOf("p.a1 > clients.line", "p.rx > m.in", "m.found > p.tx", "m.unknown > c.in", "c.all > p.tx")).build(w, b.id)
        val near = w.blocks.first { it.type == PORTS }.id
        val far = w.blocks.last { it.type == PORTS }.id
        fun channel(w: World, jack: String): World {
            val c = Provider.channel(w, w.places.first().id, b.id, Link.LEASED).world
            val (x, y) = c.blocks.takeLast(2).map { it.id }
            return Provider.join(Provider.join(c, End(near, jack), End(x, "line")).world, End(y, "line"), End(far, jack)).world
        }
        val money = w.money
        w = channel(w, "u2")
        assertTrue(w.money < money)
        val r = Engine(w).run()
        assertTrue(dump(w, r), w.blocks.filter { it.type == SUBSCRIBERS }.all { Service.of(w, r, it).quality > 0.9 })
        assertTrue(Money.of(w, r).links > 0)
        // A second link makes a ring: frames for everybody go round until the protection is studied.
        val ring = channel(w, "u3")
        assertTrue(Engine(ring.copy(research = ring.research - Research.LOOP_GUARD)).run().storms.isNotEmpty())
        assertTrue(Engine(ring).run().storms.isEmpty())
        // And it keeps both points working when one cable is cut.
        assertTrue(Orders.hasReserve(ring))
        assertTrue(!Orders.hasReserve(w))
        // Whoever gives up a channel gives up both ends.
        assertEquals(w.blocks.size, Provider.cut(ring, ring.wires.last { it.link == Link.LEASED }.id).world.blocks.size)
    }

    @Test fun savedSchemeIsBuiltAgainWithItsWires() {
        var w = world()
        val ids = w.blocks.filter { it.type in setOf(PORTS, MAC, COPY) }.map { it.id }.toSet()
        w = Provider.save(w, ids, "S").world
        w = Provider.openPlace(w, PlaceKind.CABINET, "B", 380f, 0f).world
        val before = w
        w = Provider.stamp(w, w.blueprints.single(), w.places.last().id).world
        assertEquals(before.blocks.size + 3, w.blocks.size)
        assertEquals(before.wires.size + 4, w.wires.size)
        assertEquals(2, w.devices.size)
        assertEquals(before.money - before.blueprints.single().price - Chassis.SMALL.price, w.money, 0.01)
        assertEquals(Kind.SWITCH to emptySet<BlockType>(), Kind.of(w, w.devices.last().id))
    }

    @Test fun saveAndReadGiveTheSameGame() {
        var w = world(scheme = SitesTest.solutions[1].copy(wires = SitesTest.solutions[1].wires.filter { "clients2" !in it })).play(70)
        w = Provider.save(w, w.blocks.map { it.id }.toSet(), "S").world
        w = w.copy(events = listOf(Event(EventKind.CUT, 1, 2, 3)), troubles = listOf(Trouble(1, Reason.NO_ARP, 4, 5)), meters = mapOf(4 to Meter(listOf(1f, 2.5f), 3, 4)))
        w = Provider.set(w, w.of(UPLINK).id, Setup(commit = 40, sessions = mapOf(3 to Session(50, Session.Announce.ALL, true)))).world
        w = Provider.offer(w, Order(0, Orders.sites[9], money = 5.0, title = "T", isAi = true))
        assertEquals(w, WorldCodec.decode(WorldCodec.encode(w)))
        assertNull(WorldCodec.decode("")); assertNull(WorldCodec.decode("{"))
    }

    @Test fun closedAppEarnsHalfAndNotForever() {
        val w = world().play(30)
        val (a, hour) = Provider.away(w, w.lastWall + 3600_000)
        assertTrue(hour.money > 0)
        assertEquals(w.money + hour.money, a.money, 0.001)
        val (_, week) = Provider.away(w, w.lastWall + 7 * 24 * 3600_000L)
        assertEquals(hour.money * 8, week.money, 0.01)
        // Losses do not grow while nobody looks.
        assertEquals(0.0, Provider.away(start, 3600_000).second.money, 0.0)
        // The clock moved back.
        assertEquals(0.0, Provider.away(w, w.lastWall - 99_000).second.money, 0.0)
    }

    @Test fun repairOfALongBreakdownIsNoticed() {
        val seen = mutableListOf<News>()
        var w = world()
        w = Provider.cut(w, w.wireAt(w.of(COPY).id, "all")!!.id).world
        val broken = Provider.cut(w, w.wireAt(w.of(MAC).id, "found")!!.id).world.play(40) { seen += it }
        assertTrue(seen.none { it.kind == News.Kind.FIXED })
        var fixed = Provider.join(broken, End(w.of(MAC).id, "found"), End(w.of(PORTS).id, "tx")).world
        fixed = Provider.join(fixed, End(w.of(COPY).id, "all"), End(w.of(PORTS).id, "tx")).world
        fixed.play(3) { seen += it }
        assertNotNull(seen.firstOrNull { it.kind == News.Kind.FIXED })
    }

    @Test fun clientSiteAppearsAndPays() {
        var w = Provider.offer(world(), Order(0, Orders.sites[0], money = 500.0, points = 10.0))
        val id = w.orders.last().id
        w = Provider.take(w, id, "C", 0f, 0f).world
        val place = w.orders.last().place!!
        val before = w.money
        w = SitesTest.wide(Orders.sites[0], SitesTest.solutions[0]).build(w, place)
        assertEquals("blocks of the client are free", before, w.money, 0.001)
        val seen = mutableListOf<News>()
        w = w.play(20) { seen += it }
        assertTrue(seen.any { it.kind == News.Kind.ORDER_DONE && it.order?.id == id })
        assertNull(w.place(place))
        assertTrue(w.blocks.none { it.place == place })
    }

    @Test fun newCityKeepsSchemesAndStars() {
        var w = world()
        w = Provider.save(w, w.blocks.map { it.id }.toSet(), "S").world
        assertEquals(Problem.NO_MONEY, Provider.newCity(w, City.CAPITAL, "A").problem)
        val next = Provider.newCity(w.copy(earned = 100_000.0), City.CAPITAL, "A").world
        assertEquals(1, next.blueprints.size)
        assertEquals(2, next.stars)
        assertEquals(1, next.places.size)
        assertTrue(Research.VLAN !in next.research)
    }

    @Test fun aCaseAndARackHaveTheirLimits() {
        val w = world()
        val d = w.devices.single()
        fun fill(w: World, type: BlockType) = generateSequence(Turn(w)) { t -> if (t.problem != null) null else Provider.build(t.world, type, d.id, 0f, 0f) }.take(30).last()
        val full = fill(w, COPY)
        assertEquals(Problem.FULL, full.problem)
        assertEquals(Chassis.SMALL.slots, full.world.inside(d.id).size)
        // Nothing covers anything.
        full.world.inside(d.id).let { b -> assertEquals(b.size, b.map { it.x to it.y }.distinct().size) }
        val bigger = Provider.growDevice(full.world, d.id).world
        assertEquals(Chassis.MEDIUM, bigger.device(d.id)!!.size)
        assertNull(Provider.build(bigger, COPY, d.id, 0f, 0f).problem)
        // 6 units: the cross, a patch panel for 16 flats, a case of 2U and two of 1U.
        val rack = (1..2).fold(bigger) { now, _ -> Provider.addDevice(now, d.place, Chassis.SMALL).also { assertNull(it.problem) }.world }
        assertEquals(Problem.NO_SPACE, Provider.addDevice(rack, d.place, Chassis.SMALL).problem)
        assertEquals(Problem.NO_SPACE, Provider.growDevice(rack, d.id).problem)
    }
}
