package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.economy.Entry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Forty real days of three different owners. Numbers of the game may be changed while this holds. */
class BalanceTest {
    private fun play(style: Player.Style, seed: Long) = Player(style, seed).apply { begin(); days(40) }
    private fun Game.worth() = economy.money - economy.loan + plant.items.sumOf { Play.resale(it.gear, it.condition) }

    @Test fun `a careful owner grows from a house to a provider`() = listOf(7L, 3L, 21L).forEach { seed ->
        val p = play(Player.Style.CAREFUL, seed)
        val g = p.g
        assertFalse(g.isOver)
        assertTrue("$seed: ${g.economy.subscribers} subscribers, ${g.economy.clients.size} clients", g.economy.subscribers >= 60 && g.economy.clients.size >= 4)
        // The last ordinary days: money does not flow like a river, but there is something left.
        val days = g.economy.history.takeLast(8)
        val income = days.sumOf { d -> d.income - (d.lines[Entry.ORDERS] ?: 0.0) }
        val profit = days.sumOf { d -> d.profit - (d.lines[Entry.ORDERS] ?: 0.0) - (d.lines[Entry.TRAINING] ?: 0.0) }
        assertTrue("$seed: ${(profit / income * 100).toInt()}%", profit / income in 0.05..0.45)
    }

    @Test fun `who looks after nothing does not grow, and who leaves the game loses the company`() {
        val careless = play(Player.Style.CARELESS, 7).g
        assertTrue("${careless.economy.subscribers}", careless.economy.subscribers < 25 && careless.worth() < play(Player.Style.CAREFUL, 7).g.worth() / 2)
        assertTrue(play(Player.Style.IDLE, 7).g.isOver)
    }
}
