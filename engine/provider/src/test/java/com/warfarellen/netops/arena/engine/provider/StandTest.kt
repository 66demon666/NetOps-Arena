package com.warfarellen.netops.arena.engine.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every task of the stand is broken at the start and healed by its answer, and the cure harms nobody. */
class StandTest {
    @Test fun everyTaskIsBrokenAndCanBeHealed() {
        val bad = StringBuilder()
        Stand.lessons.forEachIndexed { i, l ->
            val w = l.world()
            val r = Engine(w).run()
            val problems = mutableListOf<String>()
            val w2 = l.solved(problems)
            val r2 = Engine(w2).run()
            val t = l.trouble(r)?.losses?.first()
            println("$i ${l.subject} ${l.measure(w, r).mapValues { "%.1f".format(it.value) }} -> ${l.measure(w2, r2).mapValues { "%.1f".format(it.value) }} trouble=${t?.reason} at ${t?.let { w.block(it.block)?.type }} build=${l.blocks}")
            if (l.isDone(w, r)) bad.appendLine("$i works from the start ${dump(w, r)}")
            if (problems.isNotEmpty()) bad.appendLine("$i $problems")
            if (!l.isDone(w2, r2)) bad.appendLine("$i is not healed ${l.measure(w2, r2)}\n${dump(w2, r2)}")
            if (!l.isComplete(w2)) bad.appendLine("$i has gaps ${w2.devices.map { Pipeline.gaps(w2, it.id) }}")
        }
        assertEquals("", bad.toString())
    }

    /** The texts say where the loss is and why: the simulation has to agree. */
    @Test fun theLossIsWhereTheTextSays() {
        val reasons = mapOf(1 to Reason.NO_PORT, 2 to Reason.PORT_BUSY, 4 to Reason.PORT_BUSY, 5 to Reason.QUEUE_LIMIT, 6 to Reason.PORT_BUSY, 7 to Reason.PORT_BUSY, 8 to Reason.PORT_BUSY, 9 to Reason.WRONG_MAC, 10 to Reason.PRIVATE_SOURCE, 12 to Reason.NO_ROUTE)
        reasons.forEach { (i, reason) ->
            val l = Stand.lessons[i]
            val w = l.world()
            val r = Engine(w).run()
            assertEquals("$i ${dump(w, r)}", reason, l.trouble(r)!!.losses.first().reason)
        }
    }

    @Test fun everyBlockHasATask() = assertEquals(emptyList<BlockType>(), BlockType.entries.filter { !it.isRetired && !it.isOnPanel && Stand.about(it) == null } - listOf(BlockType.ANALYZER, BlockType.LIMITER, BlockType.CACHE, BlockType.CRYPTO, BlockType.BALANCER, BlockType.AGGREGATION))

    @Test fun everyDeviceHasItsMemory() = Stand.lessons.forEach { l -> l.world().let { w -> assertTrue(w.devices.all { d -> w.inside(d.id).any { it.type == BlockType.MMU } }) } }
}
