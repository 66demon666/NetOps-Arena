package com.warfarellen.netops.arena.podcast

import com.warfarellen.netops.arena.data.content.course.CourseBank
import com.warfarellen.netops.arena.ui.coach.CourseBuilder
import com.warfarellen.netops.arena.ui.text.AppText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PodcastTest {

    @Before
    fun setUp() = AppText.init(RuntimeEnvironment.getApplication())

    @Test
    fun markupAndAcronymsBecomeSpeakable() {
        val s = SpeechText.spoken("**BGP** держит *сессию* по `TCP` 179, а VLAN 10 → trunk; сеть 10.0.0.0/24, см. [RFC](https://example.com)")
        assertFalse(s, s.contains("*") || s.contains("`") || s.contains("→") || s.contains("example.com"))
        assertTrue(s, s.contains("би-джи-пи"))
        assertTrue(s, s.contains("ти-си-пи"))
        assertTrue(s, s.contains("ви-лан"))
        assertTrue(s, s.contains("10 точка 0 точка 0 точка 0 слэш 24"))
    }

    @Test
    fun diagramsAreRetoldAndCodeSkipped() {
        val all = SpeechText.chunks(
            """
            Текст.

            ```sequence
            Клиент -> Сервер: SYN
            Сервер --> Клиент: SYN-ACK
            ```

            ```bash
            show ip route
            ```
            """.trimIndent()
        ).joinToString(" ")
        assertTrue(all, all.contains("Клиент отправляет Сервер"))
        assertTrue(all, all.contains("Сервер отвечает Клиент"))
        assertFalse(all.contains("show ip route"))
        assertTrue(all.contains("Пример команд"))
    }

    @Test
    fun everyRequestOfTheBuiltInCoursesIsShortAndNoWordIsLost() {
        CourseBank.courses.flatMap { it.sections }.forEach { s ->
            SpeechText.chunks(s.body).forEach { assertTrue(it, it.isNotBlank() && it.length <= SpeechText.MAX_CHUNK) }
        }
        val long = (1..200).joinToString(" ") { "слово$it" }
        assertEquals("$long.", SpeechText.chunks(long).joinToString(" "))
    }

    @Test
    fun commuteFillsTimeWithUnreadStepsOfPlanTopicsFirst() {
        val courses = CourseBank.courses
        val plan = listOf(PodcastPlaylist.TopicRef(courses[1].topicId, courses[1].title))
        val others = courses.map { PodcastPlaylist.TopicRef(it.topicId, it.title) }
        val list = PodcastPlaylist.commute(plan, others, CourseBank.articles, emptyMap(), targetMinutes = 15)
        assertEquals(courses[1].topicId, list.first().topicId)
        assertTrue(list.first().parts.first().startsWith("Тема:"))
        assertTrue(list.dropLast(1).sumOf { it.minutes } <= 15)
        // Read steps are skipped while unread ones remain.
        val read = mapOf(list.first().key to CourseBuilder.Progress(isRead = true, isPassed = false, bestCorrect = 0, bestTotal = 0))
        val next = PodcastPlaylist.commute(plan, others, CourseBank.articles, read, targetMinutes = 15)
        assertTrue(next.none { it.key == list.first().key })
    }

    @Test
    fun anArticleIsReadWholeAndHasNoProgress() {
        val article = CourseBank.articles.first { it.sections.isNotEmpty() && it.keyPoints.isNotEmpty() }
        val list = PodcastPlaylist.forArticle(article)
        assertEquals(article.sections.size + 2, list.size)
        assertTrue(list.all { !it.isCourseStep && PodcastPlaylist.isFromArticle(it, article.id) })
    }
}
