package com.warfarellen.netops.arena

import com.warfarellen.netops.arena.data.content.PacketBuilderBank
import com.warfarellen.netops.arena.model.PacketBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PacketBuilderTest {

    @Test
    fun bankIsWellFormed() {
        val ids = PacketBuilderBank.scenarios.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (s in PacketBuilderBank.scenarios) {
            assertTrue(s.id, s.layers.size >= 2 && s.distractors.isNotEmpty())
            assertTrue("${s.id}: distractor is also a real layer", s.distractors.none { d -> s.layers.any { it.id == d.id } })
            assertTrue("${s.id}: distractor needs a reason", s.distractors.all { it.whyNotRu.isNotBlank() })
            assertEquals(s.layers.size, s.layers.map { it.id }.toSet().size)
            for (l in s.layers) for (f in l.fields) {
                assertTrue("${s.id}/${l.id}/${f.id}: correct not among options", f.correct in f.options)
                assertEquals(f.options.size, f.options.toSet().size)
                assertTrue(f.whyRu.isNotBlank())
            }
            assertTrue("${s.id}: needs at least one field", PacketBuilder.totalFields(s) > 0)
        }
    }

    @Test
    fun poolHoldsEveryLayerOnce() {
        for (s in PacketBuilderBank.scenarios) {
            val pool = PacketBuilder.pool(s).map { it.id }
            assertEquals((s.layers + s.distractors).map { it.id }.toSet(), pool.toSet())
            assertEquals(pool.size, pool.toSet().size)
        }
    }

    @Test
    fun orderCheckAcceptsTheRightOrderOnly() {
        val s = PacketBuilderBank.byId("build_http_get")!!
        assertTrue(PacketBuilder.checkOrder(s, s.layers.map { it.id }).complete)
        val swapped = s.layers.map { it.id }.toMutableList().also { java.util.Collections.swap(it, 1, 2) }
        val r = PacketBuilder.checkOrder(s, swapped)
        assertFalse(r.complete)
        assertEquals(setOf(1, 2), r.misplaced)
    }

    @Test
    fun orderCheckFlagsForeignAndMissingLayers() {
        val s = PacketBuilderBank.byId("build_http_get")!!
        val r = PacketBuilder.checkOrder(s, listOf("eth", "ip4", "udp"))
        assertFalse(r.complete)
        assertEquals(setOf(2), r.foreign)
        assertEquals(2, r.missingCount)
        // A correct prefix is not complete.
        assertFalse(PacketBuilder.checkOrder(s, listOf("eth", "ip4")).complete)
    }

    @Test
    fun fieldsAreScored() {
        val s = PacketBuilderBank.byId("build_dns_query")!!
        val all = s.layers.flatMap { l -> l.fields.map { PacketBuilder.fieldKey(l.id, it.id) to it.correct } }.toMap()
        assertEquals(PacketBuilder.totalFields(s), PacketBuilder.correctFields(s, all))
        assertEquals(0, PacketBuilder.correctFields(s, emptyMap()))
        assertEquals(mapOf("dport" to true), PacketBuilder.checkFields(s.layers.first { it.id == "udp" }, mapOf("dport" to "53")))
        assertEquals(mapOf("dport" to false), PacketBuilder.checkFields(s.layers.first { it.id == "udp" }, mapOf("dport" to "67")))
    }
}
