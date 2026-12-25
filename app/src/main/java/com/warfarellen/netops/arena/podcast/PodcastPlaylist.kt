package com.warfarellen.netops.arena.podcast

import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.ui.coach.CourseBuilder

/** One listenable piece of theory: a course step or a section of a reference article. */
data class PodcastEpisode(
    val key: String,
    val topicId: String,
    val topicTitle: String,
    val title: String,
    val parts: List<String>,
    /** A course step counts as read once it was listened to the end; a reference article has no progress. */
    val isCourseStep: Boolean = true,
    /** The same text for a neural voice behind an API: longer pieces without spelled-out abbreviations. */
    val voiceParts: List<String> = parts
) {
    val minutes: Int = SpeechText.minutes(parts)

    fun partsFor(source: PodcastController.Source): List<String> = if (source == PodcastController.Source.NEURAL) voiceParts else parts
}

/** Builders of the listening queue. They parse lesson text, so call them off the main thread. */
object PodcastPlaylist {

    data class TopicRef(val id: String, val title: String)

    /** Every step of one topic course (intro and sections, no final check). */
    fun forTopic(
        topic: TopicRef,
        articles: List<ManualArticle>,
        progress: Map<String, CourseBuilder.Progress>
    ): List<PodcastEpisode> =
        CourseBuilder.build(topic.id, articles, progress, emptyMap()).learningSteps
            .filter { it.body.isNotBlank() }
            .map { PodcastEpisode(it.key, topic.id, topic.title, it.title, SpeechText.episode(it.title, it.body), voiceParts = SpeechText.modelEpisode(it.title, it.body)) }

    /** A reference article read from its first line to the last. */
    fun forArticle(article: ManualArticle): List<PodcastEpisode> {
        fun episode(key: String, title: String, body: String) =
            PodcastEpisode("$ARTICLE_PREFIX${article.id}#$key", article.topicId.orEmpty(), article.title, title, SpeechText.episode(title, body), isCourseStep = false, voiceParts = SpeechText.modelEpisode(title, body))
        return buildList {
            if (article.summary.isNotBlank()) add(episode("summary", article.title, article.summary))
            article.sections.forEachIndexed { i, s -> if (s.body.isNotBlank()) add(episode("$i", s.title, s.body)) }
            if (article.keyPoints.isNotEmpty()) {
                add(episode("points", SpeechText.KEY_POINTS_TITLE, article.keyPoints.joinToString("\n") { "- $it" }))
            }
        }
    }

    fun isFromArticle(episode: PodcastEpisode, articleId: String) = episode.key.startsWith("$ARTICLE_PREFIX$articleId#")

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
        val byTopic = articles.groupBy { it.topicId }
        val topics = (planTopics + otherTopics).distinctBy { it.id }
        fun pick(unreadOnly: Boolean): List<PodcastEpisode> {
            val out = mutableListOf<PodcastEpisode>()
            var total = 0
            for (topic in topics) {
                if (total >= targetMinutes) break
                for (episode in forTopic(topic, byTopic[topic.id].orEmpty(), progress)) {
                    if (unreadOnly && progress[episode.key]?.isRead == true) continue
                    if (total >= targetMinutes) break
                    val opensTopic = out.lastOrNull()?.topicId != topic.id
                    out += if (opensTopic) episode.copy(
                        parts = listOf(SpeechText.topicIntro(topic.title)) + episode.parts,
                        // Together with the first piece: apart it would cost one more request.
                        voiceParts = episode.voiceParts.mapIndexed { i, p -> if (i == 0) "${SpeechText.modelTopicIntro(topic.title)} $p" else p }
                    ) else episode
                    total += episode.minutes
                }
            }
            return out
        }
        return pick(unreadOnly = true).ifEmpty { pick(unreadOnly = false) }
    }

    private const val ARTICLE_PREFIX = "article:"
}
