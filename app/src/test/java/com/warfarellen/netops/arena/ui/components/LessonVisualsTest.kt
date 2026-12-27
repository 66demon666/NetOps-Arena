package com.warfarellen.netops.arena.ui.components

import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.content.course.CourseBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LessonVisualsTest {

    @Test
    fun sequenceParsesActorsRepliesAndNotes() {
        val (actors, steps) = LessonVisuals.parseSequence(
            listOf("ПК 10.0.0.5 -> NAT: src 10.0.0.5:51000", "NAT --> ПК 10.0.0.5: ok", "note: conntrack")
        )
        assertEquals(listOf("ПК 10.0.0.5", "NAT"), actors)
        assertEquals("src 10.0.0.5:51000", steps[0].label)
        assertTrue(steps[1].dashed)
        assertTrue(steps[2].note)
    }

    @Test
    fun packetFieldsPackInto32BitRows() {
        val rows = LessonVisuals.packRows(LessonVisuals.parsePacket(listOf("Dst: 48", "PCP: 3", "DEI: 1", "VLAN ID: 12", "Type: 16")))
        assertEquals(listOf(48), rows[0].map { it.bits })
        assertEquals(listOf(3, 1, 12, 16), rows[1].map { it.bits })
    }

    @Test
    fun packetSizesInBytesAreNotShownAsBits() {
        val f = LessonVisuals.parsePacket(listOf("Payload: 46-1500 bytes", "Payload: 46", "FCS: 4 байта", "EtherType: 16 bits", "Data: 32"))
        assertEquals(listOf("46–1500", "46", "4", null, null), f.map { it.bytes })
        assertEquals(listOf(368, 368, 32, 16, 32), f.map { it.bits })
    }

    @Test
    fun diagramTextIsReadableOnAnyPalette() {
        val lilac = Color(0xFFE0CCFC)
        assertEquals(Color.Black, readableOn(lilac, Color(0xFFE3E3E8)))
        assertEquals(Color.White, readableOn(Color(0xFF101418), Color(0xFF303030)))
        assertEquals(Color(0xFF22005D), readableOn(lilac, Color(0xFF22005D)))
    }

    @Test
    fun markdownRecognisesVisualsAndCallouts() {
        val blocks = MarkdownLite.parse(
            """
            Текст.

            > [!WARN] Осторожно с MTU
            > на туннелях.

            ```flow
            A -> B
            ```

            ```bash
            ip a
            ```
            """.trimIndent()
        )
        val callout = blocks.filterIsInstance<MdBlock.Callout>().single()
        assertEquals(CalloutKind.WARN, callout.kind)
        assertEquals("Осторожно с MTU на туннелях.", callout.text)
        assertEquals("flow", blocks.filterIsInstance<MdBlock.Visual>().single().kind)
        assertEquals("bash", blocks.filterIsInstance<MdBlock.Code>().single().lang)
    }

    @Test
    fun builtInCoursesCarryValidVisuals() {
        val visuals = CourseBank.courses.flatMap { c -> c.sections.flatMap { s -> MarkdownLite.parse(s.body).filterIsInstance<MdBlock.Visual>() } }
        assertTrue("courses should include diagrams", visuals.size >= 12)
        visuals.forEach { v ->
            val ok = when (v.kind) {
                "sequence" -> LessonVisuals.parseSequence(v.lines).let { (a, s) -> a.size >= 2 && s.isNotEmpty() }
                "flow" -> LessonVisuals.parseFlow(v.lines).size >= 2
                "packet" -> LessonVisuals.parsePacket(v.lines).size >= 2
                "stack" -> LessonVisuals.parseStack(v.lines).size >= 2
                "bars" -> LessonVisuals.parseBars(v.lines).size >= 2
                else -> false
            }
            assertTrue("broken ${v.kind}: ${v.lines}", ok)
        }
    }
}
