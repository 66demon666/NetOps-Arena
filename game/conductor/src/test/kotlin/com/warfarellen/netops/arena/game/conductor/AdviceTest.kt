package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.plant.Mounting
import com.warfarellen.netops.arena.game.traffic.Stop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdviceTest {
    /** From an empty office to a working house by the button "solve" alone. */
    @Test fun `the button leads a beginner to the first money`() {
        var g = Play.agree(Game.start(5, 10 * Clock.HOUR, 0), 2).game
        val seen = mutableListOf<Stop>()
        repeat(12) {
            val t = Look.of(g, 21.0).let { l -> l.troubles.firstOrNull() } ?: return@repeat
            seen += t.stop
            val f = Advice.fixes(g, t).firstOrNull { it.turn.isDone } ?: return@repeat
            g = f.turn.game
        }
        assertEquals(seen.toString(), emptyList<Stop>(), Look.of(g, 21.0).troubles.map { it.stop })
        assertTrue(g.peering.deals.isNotEmpty())
    }

    @Test fun `every break has a way out`() {
        val p = Player(Player.Style.CAREFUL); p.begin(); p.wait(3.0)
        val g = p.g
        fun solve(x: Game, stop: Stop) { val t = Look.of(x, 21.0).troubles.first(); assertEquals(stop, t.stop); val f = Advice.fixes(x, t); assertTrue("$stop ${f.map { it.turn.why }}", f.any { it.turn.isDone }) }
        val sw = g.scheme.devices.single()
        solve(g.copy(scheme = g.scheme.copy(lines = g.scheme.lines.drop(1))), Stop.OPEN)
        solve(Play.removeBlock(g, g.scheme.part(sw.id, Part.COPY)!!.id).game, Stop.MISSING)
        val out = g.scheme.cables.first { c -> g.peering.deals.any { c.touches(it.id) } }
        solve(g.copy(plant = Mounting.spoil(g.plant, out.id, 0.2)), Stop.BAD_CABLE)
        solve(g.copy(plant = g.plant.copy(lays = g.plant.lays.map { if (it.cable == out.id) it.copy(isTorn = true) else it })), Stop.OFF)
        solve(g.copy(plant = g.plant.copy(items = g.plant.items.map { if (it.device != null) it.copy(isBroken = true) else it })), Stop.OFF)
        solve(Play.disconnect(g, out.id).game, Stop.NO_EXIT)
    }
}
