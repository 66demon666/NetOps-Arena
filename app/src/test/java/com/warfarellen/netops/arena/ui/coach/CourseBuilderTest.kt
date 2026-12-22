package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CourseBuilderTest {

    @org.junit.Before
    fun initText() {
        com.warfarellen.netops.arena.ui.text.AppText.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    private val deep = ManualArticle(
        id = "a", domain = NetworkDomain.ROUTING_L3, topicId = "t", section = ManualSection.THEORY_NETWORK,
        title = "OSPF", summary = "Intro", cliSnippet = "show ip ospf", keyPoints = listOf("k"),
        sections = listOf(LessonSection("S1", "b1"), LessonSection("S2", "b2"))
    )

    @Test
    fun sectionsBecomeOrderedLockedSteps() {
        val c = CourseBuilder.build("t", listOf(deep), emptyMap(), emptyMap())
        assertEquals(listOf("Введение: OSPF", "S1", "S2", "Итоговый контроль по теме"), c.steps.map { it.title })
        assertTrue(c.steps[0].isUnlocked)
        assertFalse(c.steps[1].isUnlocked)
        assertTrue(c.steps[2].body.contains("Итоги урока")) // key points appended to the last section
    }

    @Test
    fun readingIntroAndPassingChecksUnlocksNextSteps() {
        val progress = mapOf(
            CourseBuilder.stepKey("a", -1) to CourseBuilder.Progress(isRead = true, isPassed = false, 0, 0),
            CourseBuilder.stepKey("a", 0) to CourseBuilder.Progress(isRead = true, isPassed = true, 2, 3)
        )
        val c = CourseBuilder.build("t", listOf(deep), progress, mapOf(CourseBuilder.stepKey("a", 0) to 3))
        assertTrue(c.steps[1].isUnlocked && c.steps[1].isPassed)
        assertTrue(c.steps[2].isUnlocked && !c.steps[2].isPassed)
        assertFalse(c.steps[3].isUnlocked)
        assertEquals("S2", c.current?.title)
        assertEquals("2/3", c.steps[1].bestScore)
        assertEquals(3, c.steps[1].ownTaskCount)
    }

    @Test
    fun shortLessonIsOneStep() {
        val short = deep.copy(sections = emptyList())
        val c = CourseBuilder.build("t", listOf(short), emptyMap(), emptyMap())
        assertEquals(2, c.steps.size)
        assertTrue(c.steps[0].body.contains("### Главное"))
    }
}
