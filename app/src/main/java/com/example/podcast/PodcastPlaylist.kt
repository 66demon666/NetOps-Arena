package com.example.podcast

import com.example.model.ManualArticle
import com.example.ui.coach.CourseBuilder

/** One listenable course step. */
data class PodcastEpisode(
    val key: String,
    val topicId: String,
    val topicTitle: String,
    val title: String,
    val parts: List<String>
) {
    val minutes: Int get() = SpeechText.minutes(parts)
}

object PodcastPlaylist {

    data class TopicRef(val id: String, val title: String)

    /** Episodes of one topic course (intro and sections, no final check), optionally from a given step. */
    fun forTopic(
        topic: TopicRef,
        articles: List<ManualArticle>,
        progress: Map<String, CourseBuilder.Progress>,
        fromKey: String? = null
    ): List<PodcastEpisode> {
        val steps = CourseBuilder.build(topic.id, articles, progress, emptyMap()).steps.filterNot { it.isFinal }
        val start = fromKey?.let { k -> steps.indexOfFirst { it.key == k } }?.takeIf { it >= 0 } ?: 0
        return steps.drop(start).filter { it.body.isNotBlank() }.map { s ->
            PodcastEpisode(s.key, topic.id, topic.title, s.title, SpeechText.episode(topic.title, s.title, s.body))
        }
    }

    /**
     * Commute playlist: unread steps of the plan's topics first (in plan order), then other topics,
     * until [targetMinutes] is filled. Already read steps are used only if nothing new is left.
     */
    fun commute(
        planTopics: List<TopicRef>,
        otherTopics: List<TopicRef>,
        articles: List<ManualArticle>,
        progress: Map<String, CourseBuilder.Progress>,
        targetMinutes: Int
    ): List<PodcastEpisode> {
        val topics = (planTopics + otherTopics).distinctBy { it.id }
        val byTopic = topics.associateWith { t -> forTopic(t, articles.filter { it.topicId == t.id }, progress) }
        fun pick(unreadOnly: Boolean): List<PodcastEpisode> {
            val out = mutableListOf<PodcastEpisode>()
            var total = 0
            for (t in topics) {
                for (e in byTopic[t].orEmpty()) {
                    if (unreadOnly && progress[e.key]?.isRead == true) continue
                    if (total >= targetMinutes) return out
                    out += e; total += e.minutes
                }
            }
            return out
        }
        return pick(unreadOnly = true).ifEmpty { pick(unreadOnly = false) }
    }
}
