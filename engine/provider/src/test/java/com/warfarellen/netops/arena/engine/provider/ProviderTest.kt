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
        assertNull(Provider.join(w, End(p, "rx"), End(m, "in")).problem)
        assertEquals(Problem.THROUGH_MEMORY, Provider.join(w, End(m, "found"), End(p, "tx")).problem)
        assertEquals(Problem.CIRCLE, Provider.join(w, End(w.of(COPY).id, "all"), End(m, "in")).problem)
        assertEquals(Problem.WRONG_ENDS, Provider.join(w, End(p, "rx"), End(m, "found")).problem)
        assertEquals(Problem.SAME_WAY, Provider.join(w, End(p, "u4"), End(m, "in")).problem)
        assertEquals(Problem.NEEDS_PORTS, Provider.join(w, End(w.of(SUBSCRIBERS).id, "line"), End(w.of(UPLINK).id, "line")).problem)
    }

    @Test fun twoPointsNeedABackbone() {
        var w = world()
        w = Provider.openPlace(w, PlaceKind.CABINET, "B", 380f, 0f).world
        val b = w.places.last()
        w = Scheme(mapOf("p" to PORTS, "m" to MAC), listOf("p.a1 > clients.line")).build(w, b.id)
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
        w = Provider.save(w, w.devices.single().id, "S").world
        w = Provider.openPlace(w, PlaceKind.CABINET, "B", 380f, 0f).world
        val before = w
        w = Provider.stamp(w, w.blueprints.single(), w.places.last().id).world
        assertEquals(before.blocks.size + 4, w.blocks.size)
        assertEquals(before.wires.size + before.wires.count { it.ports.isEmpty() && before.block(it.a.block)!!.device != null && before.block(it.b.block)!!.device != null }, w.wires.size)
        assertEquals(2, w.devices.size)
        assertEquals(before.money - before.blueprints.single().price - Chassis.SMALL.price, w.money, 0.01)
        assertEquals(Kind.SWITCH to emptySet<BlockType>(), Kind.of(w, w.devices.last().id))
    }

    @Test fun saveAndReadGiveTheSameGame() {
        var w = world(scheme = SitesTest.solutions[1].copy(cables = SitesTest.solutions[1].cables.filter { "clients2" !in it })).play(70)
        w = Provider.save(w, w.devices.single().id, "S").world
        w = w.copy(events = listOf(Event(EventKind.CUT, 1, 2, 3)), troubles = listOf(Trouble(1, Reason.NO_ARP, 4, 5)), meters = mapOf(4 to Meter(listOf(1f, 2.5f), 3, 4)))
        w = Provider.set(w, w.of(UPLINK).id, Setup(commit = 40, guard = mapOf(Control.ARP to 3), sessions = mapOf(3 to Session(50, Session.Announce.ALL, true)))).world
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
        val w = world()
        val acl = Provider.build(w, ACL, w.devices.single().id).world
        val broken = Provider.set(acl, acl.of(ACL).id, Setup(rules = emptyList<Rule>() + Rule(Rule.Match.ANY, false))).world.play(40) { seen += it }
        assertTrue(seen.none { it.kind == News.Kind.FIXED })
        val fixed = Provider.remove(broken, setOf(broken.of(ACL).id)).world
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
        w = Provider.save(w, w.devices.single().id, "S").world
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
        // Ports and a table of addresses are there; the memory and copying take no slot.
        val full = listOf(VLAN, ACL, CLASSIFIER, WRED).fold(w) { now, t -> Provider.build(now, t, d.id).also { assertNull("$t", it.problem) }.world }
        assertEquals(0, Provider.room(full, d))
        assertEquals(Problem.FULL, Provider.build(full, LIMITER, d.id).problem)
        val bigger = Provider.growDevice(full, d.id).world
        assertEquals(Chassis.MEDIUM, bigger.device(d.id)!!.size)
        assertNull(Provider.build(bigger, LIMITER, d.id).problem)
        // 6 units: the cross, a patch panel for 16 flats, a case of 2U and two of 1U.
        val rack = (1..2).fold(bigger) { now, _ -> Provider.addDevice(now, d.place, Chassis.SMALL).also { assertNull(it.problem) }.world }
        assertEquals(Problem.NO_SPACE, Provider.addDevice(rack, d.place, Chassis.SMALL).problem)
        assertEquals(Problem.NO_SPACE, Provider.growDevice(rack, d.id).problem)
    }
}
