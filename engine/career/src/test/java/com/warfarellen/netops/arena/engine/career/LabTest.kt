package com.warfarellen.netops.arena.engine.career

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.DAY
import com.warfarellen.netops.arena.engine.career.CareerState.Companion.HOUR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LabTest {
    private val engine = CareerEngine()
    private val bank = EventBank.builtIn
    private fun start(vararg more: String) = more.fold(engine.start(1, 20_000L * DAY + 9 * HOUR).withOffice()) { s, id -> engine.apply(s, Effect.parse(if (':' in id) id else "add:$id")!!, 0).first }
    private val small = start()
    private val big = start("fact:managed", "router2", "isp2", "switch2", "mini1", "core1", "core2", "branch_router", "branch_vpn", "client1", "backup_srv", "dc_link", "open:1-50", "wire:mini1-switch1", "vlan:sales@20")

    private val middle = start("mini1", "wire:mini1-switch1", "isp2")

    private fun ticket(s: CareerState, kind: FaultKind, at: String): CareerState {
        val broken = s.copy(faults = listOf(Fault(kind, at, Lab(s).affected(kind, at).first(), s.time)))
        return engine.tick(broken.copy(nextEventAt = s.time + DAY, planned = listOf(Planned("net_fault", s.time))), engine.wallOf(s, s.time) + 1, 0).state
    }
    private fun everything(s: CareerState) = Lab(s).let { lab -> Tool.entries.flatMap { t -> lab.sources(t).flatMap { from -> (lab.targets(t).ifEmpty { listOf(null) }).map { lab.read(t, from, it) } } } }

    @Test
    fun `every breakdown can be told from every other with the instruments`() {
        listOf(small, middle, big).forEach { s ->
            val healthy = everything(s)
            val seen = Lab(s).candidates().map { (kind, at) -> (kind to at) to everything(ticket(s, kind, at)) }
            seen.forEach { (what, r) -> assertTrue("$what shows nothing", r != healthy) }
            val twins = seen.groupBy({ it.second }, { it.first }).values.filter { it.size > 1 }
            assertEquals(emptyList<Any>(), twins)
        }
        assertEquals(FaultKind.entries.toSet(), Lab(big).candidates().map { it.first }.toSet())
    }

    @Test
    fun `a complaint does not name the cause and stays until it is repaired`() {
        val s = ticket(small, FaultKind.BAD_CABLE, "accounting-switch1")
        val open = s.open.single()
        val event = engine.event(s, open)!!
        assertEquals("Бухгалтерия: всё работает рывками", engine.text(s, event.title, open.who, open.uid))
        assertEquals(s.incidents.last().title, engine.text(s, event.title, open.who, open.uid))
        assertFalse(engine.text(s, event.text, open.who, open.uid).contains("кабел"))

        var looked = s
        repeat(CareerEngine.CHECKS_PER_HOUR) { looked = engine.look(looked, open.uid, Tool.PING, "accounting", listOf("internet", "server1", "router1")[it % 3]).state }
        assertEquals(s["me"]!![Stat.HOURS] - 1, looked["me"]!![Stat.HOURS])
        assertEquals(3, engine.fault(looked, open.uid)!!.readings.size)
        assertEquals("a wrong tool or place gives nothing", looked, engine.look(looked, open.uid, Tool.PORTS, "accounting", null).state)
        assertEquals(looked, CareerCodec.decode(CareerCodec.encode(looked)))

        val wrong = engine.repair(looked, open.uid, 0, FaultKind.BAD_CABLE, "sales-switch1").state
        assertEquals(1, wrong.open.single().tries)
        assertTrue(wrong["users"]!![Stat.TRUST] < looked["users"]!![Stat.TRUST])
        val done = engine.repair(wrong, open.uid, 0, FaultKind.BAD_CABLE, "accounting-switch1").state
        assertTrue(done.faults.isEmpty() && done.open.isEmpty())
        assertTrue(done.log.last().shown.any { it.note == Shown.Note.MENDED })

        val ignored = engine.tick(looked, engine.wallOf(looked, open.deadline) + 1, 0).state
        assertEquals(1, ignored.faults.single().returns)
        assertTrue(ignored.faults.single().ticket != null || ignored.planned.any { it.eventId == "net_fault" })
    }

    @Test
    fun `another cable or another switch can be the repair too`() {
        val s = ticket(big, FaultKind.BAD_CABLE, "accounting-switch1")
        val open = s.open.single().uid
        val net = s.net.with(NetChange.Wire("accounting", "switch1", false), s).with(NetChange.Wire("accounting", "switch2", true), s)
        val after = engine.rebuild(s, net, "").state
        assertTrue(after.faults.isEmpty())
        assertTrue(after.open.none { it.uid == open })
    }

    @Test
    fun `a model can break and mend, but never says what it was`() {
        assertNull(Director.problem(small, Effect.parse("fault:dns@router1")!!))
        assertTrue(Director.problem(small, Effect.parse("fault:mtu@branch_vpn")!!) != null)
        assertTrue(Director.problem(small, Effect.parse("mend:router1")!!) != null)
        val turn = Director.Turn(listOf(Director.Act(Effect.Break(FaultKind.DNS, "router1"), "DNS сломался")), bank["loop"]!!.copy(id = "x"))
        val s = engine.arrive(small.copy(aiWantedAt = small.time), turn, "Тем временем").state
        assertFalse(CareerCodec.encode(s.copy(faults = emptyList())).contains("DNS"))
        val later = engine.tick(s, s.lastWall + 2 * 60_000, 0).state
        assertTrue(later.open.any { it.uid == later.faults.single().ticket })
    }

    @Test
    fun `traffic grows with the company and every way to widen the narrow place works`() {
        val late = big.copy(time = 20 * DAY)
        fun isp(s: CareerState) = Lab(s).flows.getValue("isp1").percent
        assertTrue("${isp(late)}", isp(big) < isp(late) && isp(late) > 100)
        fun tuned(c: String) = engine.tune(late, NetChange.parse(c)!!, "").state
        listOf("limit:guests", "split:on", "wide:isp1").forEach { assertTrue(it, isp(tuned(it)) < isp(late)) }
        assertEquals(late.money - 2, tuned("wide:isp1").money)
        assertEquals(late["company"]!![Stat.INCOME] - 1, tuned("wide:isp1")["company"]!![Stat.INCOME])
        assertEquals("the home router cannot join two cables", small, engine.tune(small, NetChange.parse("wide:router1-switch1")!!, "").state)
        val wide = tuned("wide:core1-switch1")
        assertEquals(2000, Lab(wide).flows.getValue("core1-switch1").capacity)
        assertEquals(wide, CareerCodec.decode(CareerCodec.encode(wide)))
        assertTrue("the second cable goes with the first", engine.rebuild(wide, wide.net.with(NetChange.Wire("core1", "switch1", false), wide), "").state.net.wide.isEmpty())
    }
}
