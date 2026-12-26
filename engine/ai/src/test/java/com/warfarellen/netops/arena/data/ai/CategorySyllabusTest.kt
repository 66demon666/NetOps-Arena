package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategorySyllabusTest {
    @Test
    fun parsesOrderedLessonsAndCleansThem() {
        val raw = """Here: {"category":{"id":"CAT_BGP","titleRu":"BGP","shortCode":"BGP","subtitleRu":"eBGP, iBGP"},
            "lessons":[{"title":"Basics","tier":1,"focus":"f"},{"title":"basics","tier":2},{"title":"","tier":2},
            {"title":"Policies","tier":9,"focus":"g"},{"title":"Failures","tier":3}]}"""
        val s = CurriculumTransfer.parseCategorySyllabus(raw, "bgp").getOrThrow()
        assertEquals("CAT_BGP", s.category.id)
        assertEquals(listOf("Basics", "Policies", "Failures"), s.lessons.map { it.title })
        assertEquals(listOf(1, 3, 3), s.lessons.map { it.tier })
    }

    @Test
    fun capsLessonsAndFallsBackOnMissingCategory() {
        val lessons = (1..12).joinToString(",") { """{"title":"L$it"}""" }
        val s = CurriculumTransfer.parseCategorySyllabus("""{"lessons":[$lessons]}""", "MPLS", maxLessons = 5).getOrThrow()
        assertEquals(5, s.lessons.size)
        assertEquals("MPLS", s.category.titleRu)
        assertTrue(s.category.id.startsWith("CAT_"))
    }

    @Test
    fun emptyPlanFails() {
        assertTrue(CurriculumTransfer.parseCategorySyllabus("""{"lessons":[]}""", "x").isFailure)
        assertTrue(CurriculumTransfer.parseCategorySyllabus("no json", "x").isFailure)
    }
}
