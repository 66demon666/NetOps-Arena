package com.example.ui.components

import com.example.data.content.course.CourseBank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
