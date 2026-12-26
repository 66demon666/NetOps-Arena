package com.warfarellen.netops.arena.model

import com.warfarellen.netops.arena.core.model.R

/** Result of the automatic specialization estimate. */
data class SpecializationGuess(
    val specialization: Specialization,
    /** 0..100: how clearly the winner stands out (low = balanced profile). */
    val confidence: Int,
    /** Score per specialization, 0..100, for the profile breakdown. */
    val scores: Map<Specialization, Int>,
    /** Signals behind the guess, short Russian phrases. */
    val reasons: List<String>,
    /** Whether there was enough data to say anything. */
    val hasEnoughData: Boolean
)

/**
 * Estimates the engineer's specialization from what they actually do and say:
 * - practice share per track, relative to how big the track is (lift over a uniform spread);
 * - strength: Elo of the track's topics compared to the start rating;
 * - the «О себе» text (vocabulary of each specialization).
 * A balanced profile stays GENERALIST.
 */
object SpecializationDetector {
    const val MIN_ANSWERS = 15
    private const val START_RATING = 1000.0

    data class TopicActivity(val topicId: String, val categoryId: String, val answered: Int, val rating: Double)

    fun detect(
        categories: List<CategoryInfo>,
        topics: List<TopicActivity>,
        aboutMe: String
    ): SpecializationGuess {
        val specs = Specialization.entries.filter { it != Specialization.GENERALIST }
        val totalAnswered = topics.sumOf { it.answered }
        val totalTopics = topics.size.coerceAtLeast(1)
        val keywords = Specialization.matchedKeywords(aboutMe)
        val enough = totalAnswered >= MIN_ANSWERS || keywords.isNotEmpty()

        val raw = specs.associateWith { spec ->
            val trackIds = spec.trackCategoryIds(categories)
            val inTrack = topics.filter { it.categoryId in trackIds }
            val topicShare = (inTrack.size.toDouble() / totalTopics).coerceAtLeast(0.05)
            val activityShare = if (totalAnswered == 0) 0.0 else inTrack.sumOf { it.answered }.toDouble() / totalAnswered
            val lift = if (totalAnswered >= MIN_ANSWERS) (activityShare / topicShare - 1.0).coerceIn(-1.0, 2.0) else 0.0
            val practiced = inTrack.filter { it.answered >= 3 }
            val strength = if (practiced.isEmpty()) 0.0
            else (practiced.map { (it.rating - START_RATING) / 400.0 }.average()).coerceIn(-1.0, 1.0)
            val about = (keywords[spec]?.size ?: 0).coerceAtMost(3) / 3.0
            0.45 * lift + 0.2 * strength + 0.6 * about
        }
        val ranked = raw.entries.sortedByDescending { it.value }
        val best = ranked.first()
        val second = ranked.getOrNull(1)?.value ?: 0.0
        val winner = if (!enough || best.value < 0.25) Specialization.GENERALIST else best.key
        val confidence = if (winner == Specialization.GENERALIST) 0 else ((best.value - second) * 100).toInt().coerceIn(0, 100)

        val reasons = buildList {
            if (winner != Specialization.GENERALIST) {
                val trackIds = winner.trackCategoryIds(categories)
                val answeredIn = topics.filter { it.categoryId in trackIds }.sumOf { it.answered }
                if (totalAnswered > 0 && answeredIn > 0) add(AppText.get(R.string.code_of_solved_tasks_are_in_this_track, answeredIn * 100 / totalAnswered))
                keywords[winner]?.takeIf { it.isNotEmpty() }?.let { add(AppText.get(R.string.code_in_about_me, it.take(4).joinToString())) }
            } else if (!enough) {
                add(AppText.get(R.string.code_too_little_data_solve_more_tasks_or_fill, MIN_ANSWERS - totalAnswered))
            } else {
                add(AppText.get(R.string.code_your_interests_are_spread_evenly))
            }
        }
        val maxRaw = raw.values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        return SpecializationGuess(
            specialization = winner,
            confidence = confidence,
            scores = raw.mapValues { ((it.value.coerceAtLeast(0.0) / maxRaw) * 100).toInt() },
            reasons = reasons,
            hasEnoughData = enough
        )
    }
}
