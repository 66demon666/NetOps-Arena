package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SeriesPlanTest {
    @Test
    fun `a plan survives saving and keeps the topic ids`() {
        val plan = SeriesPlan(
            CategorySyllabus(
                CurriculumCategoryDto("CAT_X", "Курс \"X\"", "X", "подзаголовок", "AI"),
                listOf(SyllabusLesson("Первый", 1, "фокус", listOf("Раздел" to "цель", "Другой" to "")), SyllabusLesson("Второй", 3, ""))
            ),
            key = "ab12cd"
        )
        val restored = SeriesPlan.fromJson(JSONObject(plan.toJson().toString()))
        assertEquals(plan, restored)
        assertEquals("top_ai_ab12cd_2", restored.topicId(1))

        val old = JSONObject(plan.toJson().toString()).apply { getJSONArray("lessons").getJSONObject(0).remove("sections") }
        assertTrue("a course planned by an older version", SeriesPlan.fromJson(old).syllabus.lessons[0].sections.isEmpty())
    }
}
