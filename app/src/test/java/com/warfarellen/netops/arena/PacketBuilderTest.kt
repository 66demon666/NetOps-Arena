package com.warfarellen.netops.arena

import com.warfarellen.netops.arena.data.content.PacketBuilderBank
import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.PacketBuilder
import com.warfarellen.netops.arena.model.PacketHeaders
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

    @Test
    fun placeInsertsAndMoves() {
        val abc = listOf("a", "b", "c")
        assertEquals(listOf("a", "x", "b", "c"), PacketBuilder.place(abc, "x", 1))
        assertEquals(listOf("a", "b", "c", "x"), PacketBuilder.place(abc, "x", 3))
        // Slots count the moved layer in its old place, as they are drawn on the screen.
        assertEquals(listOf("b", "a", "c"), PacketBuilder.place(abc, "a", 2))
        assertEquals(listOf("b", "c", "a"), PacketBuilder.place(abc, "a", 3))
        assertEquals(listOf("c", "a", "b"), PacketBuilder.place(abc, "c", 0))
        assertFalse(PacketBuilder.changesPacket(abc, "b", 1))
        assertFalse(PacketBuilder.changesPacket(abc, "b", 2))
        assertTrue(PacketBuilder.changesPacket(abc, "b", 0))
    }

    @Test
    fun nextEmptyFieldGoesRoundThePacket() {
        val s = PacketBuilderBank.byId("build_dns_query")!!
        val keys = PacketBuilder.fieldKeys(s)
        assertEquals(keys[0], PacketBuilder.nextEmptyField(s, emptyMap(), null))
        assertEquals(keys[2], PacketBuilder.nextEmptyField(s, mapOf(keys[1] to "x"), keys[1]))
        assertEquals(keys[0], PacketBuilder.nextEmptyField(s, keys.drop(1).associateWith { "x" }, keys.last()))
        assertEquals(null, PacketBuilder.nextEmptyField(s, keys.associateWith { "x" }, keys[0]))
    }

    @Test
    fun everyBuiltInFieldHasItsPlaceInTheHeader() {
        for (s in PacketBuilderBank.scenarios) for (l in s.layers) {
            val cells = PacketHeaders.rows(l).flatten()
            assertEquals(l.fields.toSet(), cells.mapNotNull { it.field }.toSet())
            assertTrue("${s.id}/${l.id}: a field is outside the drawn header", cells.none { it.field != null && it.bits == 0 })
        }
    }

    @Test
    fun unknownFieldsAndLayersAreStillDrawn() {
        val odd = BuilderField("weird", "Странное поле", listOf("1", "2"), "1", "why")
        val tcp = PacketHeaders.rows(BuilderLayer("tcp", "TCP", "", listOf(odd, odd.copy(id = "dst_port"))))
        assertEquals(listOf("dst_port", "weird"), tcp.flatten().mapNotNull { it.field?.id })
        assertEquals(1, PacketHeaders.rows(BuilderLayer("quic", "QUIC", "", listOf(odd))).size)
        assertTrue(PacketHeaders.rows(BuilderLayer("http", "HTTP", "role")).isEmpty())
    }
}
