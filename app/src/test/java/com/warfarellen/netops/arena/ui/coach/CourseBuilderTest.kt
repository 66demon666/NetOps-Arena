package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.model.LessonSection
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CourseBuilderTest {

    @org.junit.Before
    fun initText() {
        com.warfarellen.netops.arena.model.AppText.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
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
    fun topicIsCompletedByItsStepsAndNotByAnswers() {
        fun topic(id: String, solved: Int, health: TopicHealth) = TopicMasteryState(
            TopicNode(id = id, domain = NetworkDomain.ROUTING_L3, tier = 1, titleRu = id, shortLabel = id, descriptionRu = ""),
            totalQuestions = 5, attempts = 9, correctCount = solved, masteredQuestions = solved, accuracyPercent = 50, health = health, isUnlocked = true
        )
        val passed = CourseBuilder.Progress(isRead = true, isPassed = true, 2, 3)
        val all = mapOf(
            CourseBuilder.stepKey("a", -1) to CourseBuilder.Progress(isRead = true, isPassed = false, 0, 0),
            CourseBuilder.stepKey("a", 0) to passed, CourseBuilder.stepKey("a", 1) to passed, CourseBuilder.finalKey("t") to passed
        )
        val weak = listOf(topic("t", 3, TopicHealth.WEAK))
        val strong = listOf(topic("t", 5, TopicHealth.STRONG))
        fun completed(t: List<TopicMasteryState>, articles: List<ManualArticle>, p: Map<String, CourseBuilder.Progress>) =
            CourseBuilder.withCourseProgress(t, articles, p).filter { it.isCompleted }.map { it.topic.id }.toSet()
        assertEquals(setOf("t"), completed(weak, listOf(deep), all))
        assertEquals(emptySet<String>(), completed(strong, listOf(deep), emptyMap()))
        assertEquals("a lesson is not passed", emptySet<String>(), completed(strong, listOf(deep), all - CourseBuilder.stepKey("a", 0)))
        // Without lessons only the tasks count.
        assertEquals(setOf("t"), completed(strong, emptyList(), emptyMap()))
        assertEquals(emptySet<String>(), completed(weak, emptyList(), emptyMap()))
        // Opening a lesson starts a topic, even without answers.
        val untouched = listOf(topic("t", 0, TopicHealth.UNEXPLORED).copy(attempts = 0, isStarted = false))
        assertFalse(CourseBuilder.withCourseProgress(untouched, listOf(deep), emptyMap()).single().isStarted)
        val opened = mapOf(CourseBuilder.stepKey("a", -1) to CourseBuilder.Progress(isRead = true, isPassed = false, 0, 0))
        assertTrue(CourseBuilder.withCourseProgress(untouched, listOf(deep), opened).single().isStarted)
    }

    @Test
    fun aSkippedCheckOpensTheNextStepAndCountsForAHalf() {
        val read = CourseBuilder.Progress(isRead = true, isPassed = false, 0, 0)
        val passed = CourseBuilder.Progress(isRead = true, isPassed = true, 3, 3)
        val skipped = read.copy(isSkipped = true)
        val some = mapOf(CourseBuilder.stepKey("a", -1) to read, CourseBuilder.stepKey("a", 0) to skipped)
        val c = CourseBuilder.build("t", listOf(deep), some, emptyMap())
        assertEquals("S2", c.current?.title)
        assertEquals(1.5f / 4, c.progress, 0.001f)
        assertFalse(c.isComplete)

        val topic = TopicMasteryState(
            TopicNode(id = "t", domain = NetworkDomain.ROUTING_L3, tier = 1, titleRu = "t", shortLabel = "t", descriptionRu = ""),
            totalQuestions = 5, attempts = 0, correctCount = 0, masteredQuestions = 0, accuracyPercent = 0, health = TopicHealth.UNEXPLORED, isUnlocked = true
        )
        fun state(p: Map<String, CourseBuilder.Progress>, articles: List<ManualArticle> = listOf(deep)) =
            CourseBuilder.withCourseProgress(listOf(topic), articles, p).single()
        val all = some + mapOf(CourseBuilder.stepKey("a", 1) to passed, CourseBuilder.finalKey("t") to passed)
        assertTrue(state(all).let { it.isCompleted && it.isTestSkipped && it.credit == 0.5f })
        // Passing the skipped check later takes the mark away.
        assertTrue(state(all + (CourseBuilder.stepKey("a", 0) to passed)).let { it.isCompleted && !it.isTestSkipped && it.credit == 1f })
        assertFalse("a lesson is still open", state(all - CourseBuilder.stepKey("a", 1)).isCompleted)
        // A topic without lessons.
        assertEquals(0.5f, state(mapOf(CourseBuilder.finalKey("t") to skipped), emptyList()).credit)
    }

    @Test
    fun shortLessonIsOneStep() {
        val short = deep.copy(sections = emptyList())
        val c = CourseBuilder.build("t", listOf(short), emptyMap(), emptyMap())
        assertEquals(2, c.steps.size)
        assertTrue(c.steps[0].body.contains("### Главное"))
    }
}
