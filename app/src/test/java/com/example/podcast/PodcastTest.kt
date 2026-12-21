package com.example.podcast

import com.example.data.content.course.CourseBank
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
    fun setUp() {
        com.example.ui.text.AppText.init(RuntimeEnvironment.getApplication())
    }

    @Test
    fun markupAndAcronymsBecomeSpeakable() {
        val s = SpeechText.spoken("**BGP** держит сессию по `TCP` 179, а VLAN 10 → trunk; сеть 10.0.0.0/24")
        assertFalse(s.contains("**") || s.contains("`") || s.contains("→"))
        assertTrue(s, s.contains("би-джи-пи"))
        assertTrue(s, s.contains("ти-си-пи"))
        assertTrue(s, s.contains("ви-лан"))
        assertTrue(s, s.contains("слэш 24"))
    }

    @Test
    fun diagramsAreRetoldAndCodeSkipped() {
        val parts = SpeechText.chunks(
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
        )
        val all = parts.joinToString(" ")
        assertTrue(all, all.contains("Клиент отправляет Сервер"))
        assertTrue(all, all.contains("Сервер отвечает Клиент"))
        assertFalse(all.contains("show ip route"))
        assertTrue(all.contains("Пример команд"))
    }

    @Test
    fun chunksStayWithinTtsLimit() {
        CourseBank.courses.flatMap { it.sections }.forEach { s ->
            SpeechText.chunks(s.body).forEach { assertTrue(it.length <= 1200) }
        }
    }

    @Test
    fun commuteFillsTimeWithUnreadStepsOfPlanTopicsFirst() {
        val courses = CourseBank.courses
        val plan = listOf(PodcastPlaylist.TopicRef(courses[1].topicId, courses[1].title))
        val others = courses.map { PodcastPlaylist.TopicRef(it.topicId, it.title) }
        val list = PodcastPlaylist.commute(plan, others, CourseBank.articles, emptyMap(), targetMinutes = 15)
        assertTrue(list.isNotEmpty())
        assertEquals(courses[1].topicId, list.first().topicId)
        assertTrue(list.dropLast(1).sumOf { it.minutes } < 15)
        // Read steps are skipped while unread ones remain.
        val read = mapOf(list.first().key to com.example.ui.coach.CourseBuilder.Progress(true, false, 0, 0))
        val next = PodcastPlaylist.commute(plan, others, CourseBank.articles, read, targetMinutes = 15)
        assertTrue(next.none { it.key == list.first().key })
    }
}
