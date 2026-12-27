package com.warfarellen.netops.arena.data.content

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.content.course.CourseBank
import com.warfarellen.netops.arena.data.content.course.FactTaskGenerator
import com.warfarellen.netops.arena.model.ChallengeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CourseBankTest {

    @Test
    fun everyBuiltInTopicHasACourseWithFacts() {
        val topics = TopicMapBank.topics.map { it.id }.toSet()
        assertEquals(topics, CourseBank.courses.map { it.topicId }.toSet())
        CourseBank.courses.forEach { c ->
            assertTrue("${c.topicId}: at least 3 sections", c.sections.size >= 3)
            c.sections.forEach { s ->
                assertTrue("${c.topicId}/${s.title}: body", s.body.length > 300)
                assertTrue("${c.topicId}/${s.title}: facts", s.pairs.size + s.values.size + s.sequences.size >= 3)
            }
        }
    }

    @Test
    fun factsAreWellFormed() {
        CourseBank.courses.flatMap { it.sections }.forEach { s ->
            s.values.forEach { assertTrue(it.prompt, it.answers.isNotEmpty() && it.answers.all { a -> a.isNotBlank() }) }
            s.sequences.forEach { assertTrue(it.prompt, it.steps.size >= 3) }
        }
    }

    @Test
    fun stepTasksAreBoundAndVaried() {
        val key = "course_top_ospf_core#1"
        val a = FactTaskGenerator.forStep(key, count = 3, random = Random(1))
        val b = FactTaskGenerator.forStep(key, count = 3, random = Random(2))
        assertEquals(3, a.size)
        assertTrue(a.all { it.lessonStepKey == key && it.topicId == "top_ospf_core" })
        assertTrue("different runs give different tasks", a.map { it.scenario + it.challengeType } != b.map { it.scenario + it.challengeType })
        assertTrue("mixes task types", a.map { it.challengeType }.toSet().size >= 2)
    }

    @Test
    fun generatedSequencesAndPairsAreSolvable() {
        val tasks = (1..20).flatMap { FactTaskGenerator.forTopic("top_bgp_ops", count = 6, random = Random(it)) }
        tasks.filter { it.challengeType == ChallengeType.ORDERED_SEQUENCE }.forEach { q ->
            assertEquals(q.options.size, q.correctOrderIndices.size)
            assertEquals(q.options.indices.toSet(), q.correctOrderIndices.toSet())
        }
        tasks.filter { it.challengeType == ChallengeType.MATCH_PAIRS }.forEach { q ->
            assertTrue(q.matchPairs.size in 3..4)
            assertEquals(q.matchPairs.size, q.matchPairs.map { it.first }.toSet().size)
        }
    }

    @Test
    fun `one task per topic still varies in type and content`() {
        val tasks = (1..40).flatMap { FactTaskGenerator.forTopic("top_bgp_ops", count = 1, random = Random(it)) }
        assertEquals(40, tasks.size)
        assertTrue(tasks.map { it.challengeType }.toSet().size >= 2)
        assertTrue(tasks.map { it.scenario + it.options + it.matchPairs }.toSet().size > 10)
    }
}
