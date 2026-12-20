package com.example.ui.components

import com.example.model.LessonSection
import com.example.ui.screens.sectionsToText
import com.example.ui.screens.textToSections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun sectionsRoundTripThroughEditorText() {
        val sections = listOf(LessonSection("Зачем", "Текст.\n- a"), LessonSection("Как", "```\nshow\n```"))
        assertEquals(sections, textToSections(sectionsToText(sections)))
    }
}
