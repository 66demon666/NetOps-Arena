package com.warfarellen.netops.arena

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.content.PacketBuilderBank
import com.warfarellen.netops.arena.model.BuilderField
import com.warfarellen.netops.arena.model.BuilderLayer
import com.warfarellen.netops.arena.model.FieldFormat
import com.warfarellen.netops.arena.model.FieldKind
import com.warfarellen.netops.arena.model.HeaderCell
import com.warfarellen.netops.arena.model.PacketBuilder
import com.warfarellen.netops.arena.model.PacketHeaders
import com.warfarellen.netops.arena.model.PacketScenario
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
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
                assertTrue("${s.id}/${l.id}/${f.id}: correct not among options", f.options.isEmpty() || f.correct in f.options)
                assertEquals(f.options.size, f.options.toSet().size)
                assertTrue(f.whyRu.isNotBlank())
            }
            assertTrue("${s.id}: needs a brief", s.spec.isNotEmpty() && PacketBuilder.totalFields(s) >= 6)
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

    private fun rightAnswers(s: PacketScenario) =
        s.layers.flatMap { l -> l.fields.map { PacketBuilder.fieldKey(l.id, it.id) to it.correct } }.toMap()

    @Test
    fun rightValuesSolveEveryTaskAndFitTheirCells() {
        for (s in PacketBuilderBank.scenarios) {
            val all = rightAnswers(s)
            assertEquals(s.id, PacketBuilder.totalFields(s), PacketBuilder.correctFields(s, all))
            assertTrue(s.id, PacketBuilder.solved(s, all))
            assertFalse(s.id, PacketBuilder.solved(s, emptyMap()))
            for (c in PacketBuilder.cells(s)) c.cell.field?.let {
                assertTrue("${s.id}/${c.key}: ${it.correct} does not fit the cell", FieldFormat.fits(c.cell, it.correct))
                assertFalse("${s.id}/${c.key}: the usual value is already right", FieldFormat.same(c.cell, c.cell.default, it.correct))
            }
        }
    }

    @Test
    fun everyAddressOfTheAnswerIsOffered() {
        for (s in PacketBuilderBank.scenarios) for (c in PacketBuilder.cells(s)) {
            val f = c.cell.field ?: continue
            if (f.options.isNotEmpty() || c.cell.kind in setOf(FieldKind.MAC, FieldKind.IP4, FieldKind.IP6)) {
                val offered = PacketBuilder.suggestions(s, c)
                assertTrue("${s.id}/${c.key}", f.correct in offered && offered.size >= 2)
            }
        }
    }

    @Test
    fun usualValuesMustBeChangedOnlyWhenTheBriefAsks() {
        val s = PacketBuilderBank.byId("build_ping")!!
        val right = rightAnswers(s)
        fun verdict(key: String, answers: Map<String, String>) = PacketBuilder.verdict(PacketBuilder.cells(s).first { it.key == key }, answers)
        // The brief sets TTL: leaving 64 is a mistake, though the cell never counts as empty.
        val noTtl = right - "ip4.ttl"
        assertTrue(PacketBuilder.emptyCells(s, noTtl).isEmpty())
        assertEquals(false, verdict("ip4.ttl", noTtl))
        // It says nothing about DSCP.
        assertEquals(null, verdict("ip4.dscp", right))
        assertEquals(false, verdict("ip4.dscp", right + ("ip4.dscp" to "46")))
        assertEquals(null, verdict("ip4.dscp", right + ("ip4.dscp" to "0x0")))
        assertFalse(PacketBuilder.solved(s, right + ("ip4.dscp" to "46")))
    }

    @Test
    fun aCellNobodyAskedAboutTakesAnyValidValue() {
        val s = PacketBuilderBank.byId("build_http_get")!!
        val right = rightAnswers(s)
        assertTrue(PacketBuilder.solved(s, right + ("tcp.seq" to "123456")))
        assertFalse(PacketBuilder.solved(s, right + ("tcp.seq" to "много")))
    }

    @Test
    fun valuesAreComparedByMeaning() {
        fun cell(kind: FieldKind, bits: Int = 0, flags: List<String> = emptyList()) = HeaderCell("c", bits, id = "c", kind = kind, flags = flags)
        val hex = cell(FieldKind.HEX, 16)
        assertTrue(FieldFormat.same(hex, "2048", "0x0800"))
        assertFalse(FieldFormat.fits(hex, "0x10000"))
        assertFalse(FieldFormat.fits(hex, "0x"))
        assertFalse(FieldFormat.fits(cell(FieldKind.NUMBER, 8), "256"))
        val mac = cell(FieldKind.MAC, 48)
        assertTrue(FieldFormat.same(mac, "3c-52-82-4a-10-0a", "3C:52:82:4A:10:0A"))
        assertTrue(FieldFormat.same(mac, "3c52.824a.100a", "3C:52:82:4A:10:0A"))
        assertFalse(FieldFormat.fits(mac, "3C:52:82:4A:10"))
        val ip6 = cell(FieldKind.IP6, 128)
        assertTrue(FieldFormat.same(ip6, "2001:DB8:0:0:0:0:0:1", "2001:db8::1"))
        assertFalse(FieldFormat.fits(ip6, "2001::db8::1"))
        assertFalse(FieldFormat.fits(cell(FieldKind.IP4, 32), "10.0.0.256"))
        val flags = cell(FieldKind.FLAGS, 8, listOf("ACK", "PSH", "SYN"))
        assertTrue(FieldFormat.same(flags, "ACK, SYN", "SYN+ACK"))
        assertFalse(FieldFormat.same(flags, "SYN", "SYN, ACK"))
        assertEquals("ACK, SYN", FieldFormat.toggle("SYN", "ACK", flags.flags))
        assertEquals("0", FieldFormat.toggle("SYN", "SYN", flags.flags))
    }

    @Test
    fun addressesAreFoundInTheBrief() {
        val text = "ПК: IP 192.168.1.10/24, MAC 3C:52:82:4A:10:0A. Сервер 2001:db8:80::443, в 12:30:45 он ответил."
        assertEquals(listOf("192.168.1.10"), FieldFormat.addresses(FieldKind.IP4, text))
        assertEquals(listOf("3C:52:82:4A:10:0A"), FieldFormat.addresses(FieldKind.MAC, text))
        assertEquals(listOf("2001:db8:80::443"), FieldFormat.addresses(FieldKind.IP6, text))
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
        val keys = PacketBuilder.emptyCells(s, emptyMap())
        assertEquals("eth.dst", keys[0])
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
            // A field the layout doesn't know would add a row.
            assertEquals("${s.id}/${l.id}: a field is outside the drawn header", PacketHeaders.rows(l.copy(fields = emptyList())).size, PacketHeaders.rows(l).size)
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
