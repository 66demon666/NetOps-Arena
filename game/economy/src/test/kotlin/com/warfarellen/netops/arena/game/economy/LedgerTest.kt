package com.warfarellen.netops.arena.game.economy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerTest {
    private fun facts(quality: Double = 1.0, rival: Double = 7.0, seats: Int = 48) = Facts(rival, 40, listOf(Market(1, seats, seats, seats / 3, quality)), 0.0, 6.0, 100, 5.0, 20.0, 0.5)
    private fun start(tariff: Double = 7.0) = Ledger.open(Economy(money = 500.0, tariff = tariff), 1, 0, 0)
    private fun live(e: Economy, f: Facts, days: Int, operators: Double = 40.0): Economy = (1..days).fold(e) { x, d -> Ledger.midnight((1..24).fold(x) { y, _ -> Ledger.pass(y, f, 1.0) }, d, operators, f.wear).first }

    @Test fun `one long step is almost the same as many short ones`() {
        val many = (1..24).fold(start()) { x, _ -> Ledger.pass(x, facts(), 1.0) }
        val one = Ledger.pass(start(), facts(), 24.0)
        assertEquals(many.clients.single().subscribers, one.clients.single().subscribers, 2.5)
    }

    @Test fun `dearer than the rival means fewer people`() {
        val counts = listOf(5.5, 7.0, 9.0, 11.0).map { live(start(it), facts(), 12).subscribers }
        assertEquals(counts.sortedDescending(), counts)
        assertTrue(counts.toString(), counts.first() > counts.last() * 1.6)
    }

    @Test fun `people leave a network that does not work`() {
        val good = live(start(), facts(), 8)
        val bad = live(good, facts(quality = 0.2), 6)
        assertTrue(good.subscribers > 24 && bad.subscribers < good.subscribers / 2)
    }

    @Test fun `a house alone feeds little and idleness ruins`() {
        val e = live(start(), facts(seats = 24), 10)
        val day = e.history.last()
        assertTrue("${day.profit}", day.profit in -40.0..40.0)
        var idle = Economy(money = 300.0); var end = Ledger.Midnight.NOTHING; var days = 0
        while (end != Ledger.Midnight.BANKRUPT && days < 90) { days++; Ledger.midnight(Ledger.pass(idle, facts(), 24.0), days, 30.0, 0.0).let { idle = it.first; end = it.second } }
        assertTrue("$days", days in 8..40)
    }

    @Test fun `credit has a limit and is paid back`() {
        val e = start()
        assertNull(Ledger.borrow(e, 1000.0))
        val taken = Ledger.borrow(e, 300.0)!!
        val later = live(taken, facts(), 20)
        assertTrue(later.loan < 110)
        assertTrue(later.history.sumOf { it.lines[Entry.INTEREST] ?: 0.0 } < 0)
    }

    @Test fun `a broken contract costs more than it brings`() {
        val e = Ledger.open(Economy(money = 500.0), 1, 240, 0)
        val f = Facts(7.0, 40, listOf(Market(1, 40, 40, 0, 0.3)), 0.0, 0.0, 0, 0.0, 0.0, 0.0)
        val bad = Ledger.pass(e, f, 24.0)
        assertEquals(-192.0, bad.today[Entry.FINES]!!, 1.0)
        assertTrue(Ledger.leaving((1..3).fold(e) { x, _ -> Ledger.pass(x, f, 24.0) }).contains(1))
    }
}
