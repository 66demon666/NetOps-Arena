package com.warfarellen.netops.arena.data.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesPlanTest {
    @Test
    fun `a plan survives saving and keeps the topic ids`() {
        val plan = SeriesPlan(
            CategorySyllabus(
                CurriculumCategoryDto("CAT_X", "Курс \"X\"", "X", "подзаголовок", "AI"),
                listOf(SyllabusLesson("Первый", 1, "фокус"), SyllabusLesson("Второй", 3, ""))
            ),
            key = "ab12cd"
        )
        val restored = SeriesPlan.fromJson(JSONObject(plan.toJson().toString()))
        assertEquals(plan, restored)
        assertEquals("top_ai_ab12cd_2", restored.topicId(1))
    }
}
