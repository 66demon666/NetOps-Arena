package com.warfarellen.netops.arena.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.ui.screens.sectionsToText
import com.warfarellen.netops.arena.ui.screens.textToSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkdownLiteTest {

    @Test
    fun parsesLessonMarkdownBlocks() {
        val md = """
            ### Как работает CAM
            Коммутатор **учит** MAC по `src` адресу.

            - пункт один
            - пункт два

            1. шаг
            2. шаг

            ```
            # Cisco IOS-XE
            show mac address-table
            ```

            | Таблица | Поиск |
            |---|---|
            | CAM | точный |
            | TCAM | по маске |
        """.trimIndent()
        val blocks = MarkdownLite.parse(md)
        assertTrue(blocks[0] is MdBlock.Heading)
        assertTrue(blocks[1] is MdBlock.Paragraph)
        assertEquals(2, (blocks[2] as MdBlock.Bullets).items.size)
        assertEquals(2, (blocks[3] as MdBlock.Numbered).items.size)
        assertTrue((blocks[4] as MdBlock.Code).code.contains("show mac address-table"))
        val table = blocks[5] as MdBlock.Table
        assertEquals(listOf("Таблица", "Поиск"), table.header)
        assertEquals(2, table.rows.size)
    }

    @Test
    fun wrappedLinesStayInTheirListItem() {
        val blocks = MarkdownLite.parse("1. Корень: приоритет 32768,\nшаг 4096) + MAC.\n2. Корневой порт\n\n3. Остальные\n\nТекст.")
        assertEquals(
            listOf(MdBlock.Numbered(listOf("Корень: приоритет 32768, шаг 4096) + MAC.", "Корневой порт", "Остальные")), MdBlock.Paragraph("Текст.")),
            blocks
        )
        assertEquals(listOf(MdBlock.Bullets(listOf("a b", "c"))), MarkdownLite.parse("- a\n  b\n- c\n"))
    }

    @Test
    fun numberingContinuesAfterAnInterruption() {
        val blocks = MarkdownLite.parse("1. раз\n```\nshow\n```\n2. два")
        assertEquals(2, (blocks[2] as MdBlock.Numbered).start)
    }

    @Test
    fun italicIsStyledAndOtherAsterisksStay() {
        fun plain(s: String) = MarkdownLite.inline(s, Color.Red).text
        assertEquals("идут без тега.", plain("идут *без тега*."))
        assertEquals(FontStyle.Italic, MarkdownLite.inline("это *не* так", Color.Red).spanStyles.single().item.fontStyle)
        assertEquals("жирный не код", plain("**жирный *не* `код`**"))
        listOf("(*, G) и (S, *)", "(*,G) и (*,G)", "2*3*4", "a * b * c", "порт *").forEach { assertEquals(it, plain(it)) }
    }

    @Test
    fun builtInCoursesShowNoRawEmphasis() {
        val prose = com.warfarellen.netops.arena.data.content.course.CourseBank.courses.flatMap { c -> c.sections.flatMap { MarkdownLite.parse(it.body) } }
            .flatMap { b ->
                when (b) {
                    is MdBlock.Paragraph -> listOf(b.text)
                    is MdBlock.Bullets -> b.items
                    is MdBlock.Numbered -> b.items
                    is MdBlock.Callout -> listOf(b.text)
                    else -> emptyList()
                }
            }
        val raw = prose.map { MarkdownLite.inline(it, Color.Red).text }.filter { Regex("\\*\\p{L}+").containsMatchIn(it) }
        assertEquals(emptyList<String>(), raw)
    }

    @Test
    fun sectionsRoundTripThroughEditorText() {
        val sections = listOf(LessonSection("Зачем", "Текст.\n- a"), LessonSection("Как", "```\nshow\n```"))
        assertEquals(sections, textToSections(sectionsToText(sections)))
    }
}
