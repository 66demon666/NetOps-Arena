package com.warfarellen.netops.arena.engine.quiz

import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.model.SkillState
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicProgressRecord
import com.warfarellen.netops.arena.model.TopicSkill

/** A topic that keeps a skill low. */
data class SkillGap(val topicId: String, val title: String, val reason: Reason) {
    /** In the order of urgency. */
    enum class Reason { MISTAKES, LOW_RATING, REVIEW, UNTOUCHED }
}

/**
 * One line of the skill map. The level comes from answers to tasks, [state] from the modes that prove a skill by doing:
 * they are shown side by side and never mixed, because results judged by a model must not change a measured level.
 */
data class SkillLine(
    val state: SkillState,
    val rating: Double = AdaptiveSkill.START_RATING,
    val answered: Int = 0,
    /** Topics of the skill the player has answered tasks in, and all of them. Zero for a skill that is not measured by topics. */
    val startedTopics: Int = 0,
    val topics: Int = 0,
    val gaps: List<SkillGap> = emptyList()
) {
    val skill: Skill get() = state.skill
    /** Too few answers say nothing: the level stays hidden until there are enough. */
    val isMeasured: Boolean get() = answered >= SkillMap.MIN_ANSWERS
    val level: EngineerLevel get() = EngineerLevel.fromRating(rating)

    /** How much of each level's segment is filled, from Junior to Architect. */
    val segments: List<Float>
        get() = EngineerLevel.entries.map { level ->
            val from = maxOf(level.minRating, AdaptiveSkill.START_RATING)
            val to = level.next?.minRating ?: (from + LAST_SEGMENT)
            if (isMeasured) ((rating - from) / (to - from)).toFloat().coerceIn(0f, 1f) else 0f
        }

    private companion object { const val LAST_SEGMENT = 150.0 }
}

/** The one place that says what the player can do. */
object SkillMap {
    const val MIN_ANSWERS = 8
    private const val MAX_GAPS = 4

    fun build(
        topics: List<TopicMasteryState>,
        ratings: Map<String, TopicSkill>,
        questions: List<ChallengeQuestion>,
        progress: Map<String, TopicProgressRecord>,
        evidence: List<Evidence>
    ): List<SkillLine> {
        val bySkill = HashMap<Skill, MutableList<TopicMasteryState>>()
        topics.forEach { t -> skillsOf(t).forEach { bySkill.getOrPut(it) { mutableListOf() } += t } }
        return SkillState.all(evidence).map { state ->
            when {
                state.skill.isPersonal -> SkillLine(state)
                state.skill == Skill.DIAGNOSTICS -> diagnostics(state, topics, questions, progress)
                else -> byTopics(state, bySkill[state.skill].orEmpty(), ratings)
            }
        }
    }

    /** Built-in topics belong to the skill of their section, the others are recognised by their words. */
    fun skillsOf(state: TopicMasteryState): Set<Skill> {
        val topic = state.topic
        val own = if (topic.isCustom) null else when (NetworkDomain.entries.firstOrNull { it.name == topic.categoryId }) {
            NetworkDomain.SWITCHING_L2 -> Skill.SWITCHING
            NetworkDomain.SUBNETTING_IP -> Skill.ADDRESSING
            // Every outage told in the lessons is about routes between networks.
            NetworkDomain.ROUTING_L3, NetworkDomain.OVERLAY_CLOUD, NetworkDomain.INCIDENTS -> Skill.ROUTING
            NetworkDomain.SECURITY_VPN -> Skill.SECURITY
            NetworkDomain.MODERN_PROTOCOLS -> Skill.SERVICES
            null -> null
        }
        if (own != null) return setOf(own)
        fun find(text: String) = Skill.of(text) - Skill.DIAGNOSTICS
        return find(topic.titleRu).ifEmpty { find(topic.descriptionRu) }.ifEmpty { find(topic.categoryTitle) }
    }

    /** Works with the output of a device or finds the broken node, whatever the topic is. */
    fun isDiagnostic(q: ChallengeQuestion): Boolean = q.cliOutput != null || q.challengeType == ChallengeType.TOPOLOGY_FAULT_TAP

    /**
     * The average of the topics. A built-in topic without answers counts as the starting level, so a gap lowers the skill;
     * a topic the player or AI has added counts only once it has answers, so new material does not take a level away.
     */
    private fun byTopics(state: SkillState, topics: List<TopicMasteryState>, ratings: Map<String, TopicSkill>): SkillLine {
        fun skill(t: TopicMasteryState) = ratings[t.topic.id]?.takeIf { it.answered > 0 }
        val counted = topics.filter { skill(it) != null || !it.topic.isCustom }
        val values = counted.map { skill(it)?.rating ?: AdaptiveSkill.START_RATING }
        val rating = if (values.isEmpty()) AdaptiveSkill.START_RATING else values.average()
        val gaps = topics.mapNotNull { t ->
            val own = skill(t)
            val reason = when {
                t.health == TopicHealth.WEAK -> SkillGap.Reason.MISTAKES
                own != null && own.rating < rating -> SkillGap.Reason.LOW_RATING
                t.health == TopicHealth.REVIEW_DUE -> SkillGap.Reason.REVIEW
                own == null && !t.topic.isCustom -> SkillGap.Reason.UNTOUCHED
                else -> return@mapNotNull null
            }
            Triple(SkillGap(t.topic.id, t.topic.titleRu, reason), own?.rating ?: AdaptiveSkill.START_RATING, t.topic.tier)
        }.sortedWith(compareBy({ it.first.reason }, { it.second }, { it.third })).map { it.first }
        return SkillLine(
            state, rating, topics.sumOf { skill(it)?.answered ?: 0 }, counted.count { skill(it) != null }, counted.size, gaps.take(MAX_GAPS)
        )
    }

    /** No topic holds this skill, so its rating is replayed from the last result of every such task, from easy to hard. */
    private fun diagnostics(
        state: SkillState, topics: List<TopicMasteryState>, questions: List<ChallengeQuestion>, progress: Map<String, TopicProgressRecord>
    ): SkillLine {
        val solved = questions.filter { isDiagnostic(it) && (progress[it.id]?.attempts ?: 0) > 0 }.sortedWith(compareBy({ it.difficulty }, { it.id }))
        var rating = AdaptiveSkill.START_RATING
        solved.forEachIndexed { i, q ->
            val p = progress.getValue(q.id)
            // A mistake that was corrected later proves half as much as a clean answer.
            rating = AdaptiveSkill.updatedRating(rating, q.difficulty, p.lastResultCorrect, i, if (p.correctCount < p.attempts) 0.5 else 1.0)
        }
        val titles = topics.associate { it.topic.id to it.topic.titleRu }
        val gaps = solved.filter { !progress.getValue(it.id).lastResultCorrect }.groupingBy { it.topicId }.eachCount().entries
            .sortedByDescending { it.value }.mapNotNull { (id, _) -> titles[id]?.let { SkillGap(id, it, SkillGap.Reason.MISTAKES) } }
        return SkillLine(state, rating, solved.size, gaps = gaps.take(MAX_GAPS))
    }
}
