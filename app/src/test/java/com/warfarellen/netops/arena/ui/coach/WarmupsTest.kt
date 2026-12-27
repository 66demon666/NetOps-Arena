package com.warfarellen.netops.arena.ui.coach

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WarmupsTest {
    private val subnet = ModularSubnetEngine()

    @Test
    fun answersAreComparedLoosely() {
        assertTrue(Warmups.matches("  Established. ", listOf("established")))
        assertFalse(Warmups.matches("", listOf("")))
        assertFalse(Warmups.matches("init", listOf("established")))
    }

    @Test
    fun everyKindProducesSolvableExercises() {
        val rnd = Random(7)
        repeat(60) { i ->
            when (val w = Warmups.next(i, subnet, emptyList(), rnd)) {
                is Warmup.Recall -> assertTrue(w.answers.isNotEmpty() && w.prompt.isNotBlank())
                is Warmup.Order -> {
                    assertEquals(w.steps.indices.toSet(), w.shuffled.toSet())
                    assertTrue(w.steps.size < 2 || w.shuffled != w.steps.indices.toList())
                }
                is Warmup.Cidr -> {
                    assertTrue(w.answer.isNotBlank())
                    assertTrue(Warmups.matches(w.answer, listOf(w.answer)))
                }
            }
        }
    }

    @Test
    fun cidrAnswerIsRight() {
        val w = Warmups.next(2, subnet, emptyList(), Random(1)) as Warmup.Cidr
        val calc = subnet.calculate(w.ip, w.prefix)
        val expected = when (w.field) {
            CidrField.NETWORK -> calc.networkAddress
            CidrField.BROADCAST -> calc.broadcastAddress
            CidrField.HOSTS -> calc.usableHosts.toString()
            CidrField.MASK -> calc.subnetMask
        }
        assertEquals(expected, w.answer)
    }
}
