package com.warfarellen.netops.arena.game.conductor

import com.warfarellen.netops.arena.game.events.Bank
import com.warfarellen.netops.arena.game.learning.Exercise
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class BenchTest {
    @Test fun `every experiment begins unsolved and can be solved`() {
        val wrong = Exercise.entries.flatMap { e ->
            val isOpen = !Bench.isDone(Bench.open(e))
            val end = runCatching { Bench.solved(e) }
            listOfNotNull("$e is solved at once".takeIf { !isOpen }, end.exceptionOrNull()?.toString(), end.getOrNull()?.takeIf { !Bench.isDone(it) }?.let { g -> "$e: ${Bench.check(g)} " + Look.of(g).report.homes.values.map { h -> h.quality to h.worst?.let { "${it.key} ${it.value.stop} ${it.value.what} ${it.value.at?.let { b -> g.scheme.block(b)?.part }}" } } })
        }
        assertEquals("", wrong.joinToString("\n"))
    }
    @Test fun `every order of the bank has its broken network`() = Bank.of("ru").plans.filter { it.questions == 0 }.forEach { assertNotNull(it.id, Exercise.ofOrder(it.exercise)) }
}
