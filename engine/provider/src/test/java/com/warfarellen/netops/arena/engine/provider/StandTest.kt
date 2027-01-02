package com.warfarellen.netops.arena.engine.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every task of the stand is broken at the start, healed by its answer, and every block has a task. */
class StandTest {
    @Test fun everyTaskIsBrokenAndCanBeHealed() {
        val bad = StringBuilder()
        Stand.lessons.forEachIndexed { i, l ->
            val w = l.world()
            val r = Engine(w).run()
            val problems = mutableListOf<String>()
            val w2 = l.solved(problems)
            val r2 = Engine(w2).run()
            println("$i ${l.measure(w, r)} -> ${l.measure(w2, r2)} trouble=${l.trouble(r)?.losses?.first()?.reason}")
            if (Orders.check(w, r, 1, l.site).values.all { it }) bad.appendLine("$i works from the start ${dump(w, r)}")
            if (problems.isNotEmpty()) bad.appendLine("$i $problems")
            if (!l.isDone(w2, r2)) bad.appendLine("$i is not healed ${Orders.check(w2, r2, 1, l.site)}\n${dump(w2, r2)}")
            if (l.trouble(r) == null && l.figures.none { it in listOf(Figure.LEAK, Figure.VOICE, Figure.JUNK, Figure.SESSIONS, Figure.PEERED, Figure.ONLINE) }) bad.appendLine("$i shows no trouble")
        }
        assertEquals("", bad.toString())
    }

    @Test fun aBlockIsPutIntoAWireAndBehindAnOutlet() {
        val l = Stand.lessons[4]
        val w = l.world()
        val mac = w.blocks.first { it.type == BlockType.MAC }
        val t = Provider.insertInto(w, w.wireAt(mac.id, "found")!!.id, BlockType.MMU)
        assertNull(t.problem)
        assertTrue(l.isDone(t.world, Engine(t.world).run()))
        val first = Stand.lessons[1].world()
        val ports = first.blocks.first { it.type == BlockType.PORTS }
        val one = Provider.buildAfter(first, BlockType.COPY, End(ports.id, "rx"))
        assertNull(one.problem)
        val copy = one.world.blocks.last()
        val next = Flowchart.standing(one.world, End(copy.id, "all"))
        assertEquals(listOf(End(ports.id, "tx")), next)
        assertEquals(listOf(Flowchart.Gap.Open(copy.id, "all")), Flowchart.gaps(one.world, ports.device!!).filterIsInstance<Flowchart.Gap.Open>().filter { it.socket == "all" })
        val done = Provider.join(one.world, End(copy.id, "all"), next.single()).world
        assertTrue(Stand.lessons[1].isDone(done, Engine(done).run()))
        assertTrue(Flowchart.gaps(done, ports.device!!).none { it is Flowchart.Gap.Open })
    }
}
