package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.core.Part
import com.warfarellen.netops.arena.game.learning.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GameTest {
    @Test fun `the first house works on the first day and the steps are ticked off`() {
        val p = Player(Player.Style.CAREFUL); p.begin()
        assertEquals(emptyList<Any>(), Look.of(p.g, 21.0).troubles.map { it.stop to it.what })
        p.wait(6.0)
        assertTrue(p.g.economy.subscribers > 0)
        assertEquals(emptyList<Step>(), listOf(Step.HOUSE, Step.MOUNT, Step.SCHEME, Step.PORTS, Step.OPERATOR, Step.UPLINK, Step.FIRST_MONEY, Step.TIDY) - p.g.learning.steps)
    }

    @Test fun `a saved game goes on exactly as it was`() {
        val p = Player(Player.Style.CAREFUL); p.begin(); p.days(3)
        val back = Game.decode(Game.encode(p.g))!!
        assertEquals(p.g, back)
        assertEquals(p.rules.to(p.g, p.g.wall + Clock.DAY, 0).game, p.rules.to(back, back.wall + Clock.DAY, 0).game)
    }

    @Test fun `a closed game goes like an open one`() {
        val p = Player(Player.Style.CAREFUL); p.begin()
        val at = p.g.wall + 2 * Clock.DAY
        val long = p.rules.to(p.g, at, 0).game
        var short = p.g
        var clock = p.g.wall
        while (clock < at) { clock = minOf(at, clock + 7 * Clock.MINUTE); short = p.rules.to(short, clock, 0).game }
        assertEquals(long, p.rules.to(short, at, 0).game)
    }

    @Test fun `a clock turned back changes nothing`() {
        val p = Player(Player.Style.CAREFUL); p.begin(); p.wait(5.0)
        val back = p.rules.to(p.g, p.g.wall - 3 * Clock.HOUR, 0).game
        assertEquals(p.g.economy.money, back.economy.money, 0.001)
    }

    @Test fun `no command ever leaves a broken game`() {
        val p = Player(Player.Style.CARELESS, 11); p.begin(); p.days(6)
        val g = p.g
        val ids = g.scheme.blocks.map { it.id } + g.scheme.devices.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(g.scheme.cables.all { c -> g.scheme.block(c.a) != null && g.scheme.block(c.b) != null && g.plant.lay(c.id) != null })
        assertTrue(g.plant.items.filter { it.device != null }.all { g.scheme.device(it.device) != null || g.scheme.block(it.device) != null })
        assertTrue(g.peering.deals.all { g.scheme.block(it.id)?.part == Part.NEIGHBOUR })
    }

    @Test fun `engines do not know each other`() {
        val root = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "game/core").isDirectory }.resolve("game")
        val engines = listOf("city", "plant", "scheme", "traffic", "peering", "economy", "people", "events", "learning")
        val seen = (engines + "core").flatMap { e -> root.resolve("$e/src/main").walk().filter { it.extension == "kt" }.flatMap { f -> Regex("netops\\.arena\\.game\\.(\\w+)").findAll(f.readText()).map { it.groupValues[1] }.filter { it != e && it != "core" }.map { "$e knows $it in ${f.name}" } } }
        assertEquals(emptyList<String>(), seen.distinct())
        engines.forEach { e -> assertNotNull(root.resolve("$e/src/test").walk().firstOrNull { it.extension == "kt" }) }
        assertEquals(emptyList<String>(), engines.flatMap { e -> Regex("project\\(\":game:(\\w+)\"\\)").findAll(root.resolve("$e/build.gradle.kts").readText()).map { it.groupValues[1] }.filter { it != "core" } })
    }
}
