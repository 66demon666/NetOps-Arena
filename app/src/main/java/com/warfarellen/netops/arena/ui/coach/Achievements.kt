package com.warfarellen.netops.arena.ui.coach

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.local.EngineerProfileEntity
import com.warfarellen.netops.arena.data.local.SessionHistoryEntity
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState

/** Visual group of an achievement (icon and colour in the profile). */
enum class AchievementKind { PRACTICE, ACCURACY, STREAK, LEARNING, LEVEL, BREADTH, CRAFT }

@Immutable
data class AchievementUi(
    val id: String,
    @StringRes val titleRes: Int,
    /** Description with one %1$d placeholder for the target. */
    @StringRes val descriptionRes: Int,
    val kind: AchievementKind,
    val current: Int,
    val target: Int
) {
    val unlocked: Boolean get() = current >= target
    val progress: Float get() = (current.toFloat() / target.coerceAtLeast(1)).coerceIn(0f, 1f)
}

/** Everything the achievements are computed from (kept small so the logic is testable without Android). */
data class AchievementInput(
    val profile: EngineerProfileEntity,
    val topics: List<TopicMasteryState>,
    val recentSessions: List<SessionHistoryEntity>,
    val certified: EngineerLevel,
    val weeklyDone: Int,
    val weeklyGoal: Int,
    val breadthPercent: Int,
    val dueReview: Int,
    val notes: Int,
    val savedTopologies: Int,
    val ownTasks: Int,
    val passedSteps: Int,
    val passedFinals: Int
)

object Achievements {

    fun compute(i: AchievementInput): List<AchievementUi> {
        val p = i.profile
        val accuracy = if (p.totalSolved >= 50) p.totalCorrect * 100 / p.totalSolved else 0
        val strong = i.topics.count { it.health == TopicHealth.STRONG }
        val explored = i.topics.count { it.health != TopicHealth.UNEXPLORED }
        val perfect = i.recentSessions.count { it.totalCount >= 5 && it.correctCount == it.totalCount }
        val cleanQueue = if (p.totalSolved >= 30 && i.dueReview == 0) 1 else 0
        fun a(id: String, t: Int, d: Int, k: AchievementKind, cur: Int, target: Int) = AchievementUi(id, t, d, k, cur, target)
        return listOf(
            a("solved_5", R.string.ach_solved_5, R.string.ach_solved_desc, AchievementKind.PRACTICE, p.totalSolved, 5),
            a("solved_100", R.string.ach_solved_100, R.string.ach_solved_desc, AchievementKind.PRACTICE, p.totalSolved, 100),
            a("solved_500", R.string.ach_solved_500, R.string.ach_solved_desc, AchievementKind.PRACTICE, p.totalSolved, 500),
            a("combo_5", R.string.ach_combo_5, R.string.ach_combo_desc, AchievementKind.ACCURACY, p.bestCombo, 5),
            a("combo_15", R.string.ach_combo_15, R.string.ach_combo_desc, AchievementKind.ACCURACY, p.bestCombo, 15),
            a("accuracy_85", R.string.ach_accuracy, R.string.ach_accuracy_desc, AchievementKind.ACCURACY, accuracy, 85),
            a("perfect_shift", R.string.ach_perfect, R.string.ach_perfect_desc, AchievementKind.ACCURACY, perfect, 1),
            a("xp_500", R.string.ach_xp_500, R.string.ach_xp_desc, AchievementKind.PRACTICE, p.xp, 500),
            a("xp_5000", R.string.ach_xp_5000, R.string.ach_xp_desc, AchievementKind.PRACTICE, p.xp, 5000),
            a("streak_3", R.string.ach_streak_3, R.string.ach_streak_desc, AchievementKind.STREAK, p.streakDays, 3),
            a("streak_7", R.string.ach_streak_7, R.string.ach_streak_desc, AchievementKind.STREAK, p.streakDays, 7),
            a("streak_30", R.string.ach_streak_30, R.string.ach_streak_desc, AchievementKind.STREAK, p.streakDays, 30),
            a("weekly_goal", R.string.ach_weekly, R.string.ach_weekly_desc, AchievementKind.STREAK, i.weeklyDone, i.weeklyGoal.coerceAtLeast(1)),
            a("clean_queue", R.string.ach_clean_queue, R.string.ach_clean_queue_desc, AchievementKind.STREAK, cleanQueue, 1),
            a("step_1", R.string.ach_step_1, R.string.ach_steps_desc, AchievementKind.LEARNING, i.passedSteps, 1),
            a("step_20", R.string.ach_step_20, R.string.ach_steps_desc, AchievementKind.LEARNING, i.passedSteps, 20),
            a("final_1", R.string.ach_final_1, R.string.ach_finals_desc, AchievementKind.LEARNING, i.passedFinals, 1),
            a("final_5", R.string.ach_final_5, R.string.ach_finals_desc, AchievementKind.LEARNING, i.passedFinals, 5),
            a("strong_3", R.string.ach_strong_3, R.string.ach_strong_desc, AchievementKind.LEARNING, strong, 3),
            a("level_middle", R.string.ach_level_middle, R.string.ach_level_desc, AchievementKind.LEVEL, i.certified.ordinal, EngineerLevel.MIDDLE.ordinal),
            a("level_senior", R.string.ach_level_senior, R.string.ach_level_desc, AchievementKind.LEVEL, i.certified.ordinal, EngineerLevel.SENIOR.ordinal),
            a("level_architect", R.string.ach_level_architect, R.string.ach_level_desc, AchievementKind.LEVEL, i.certified.ordinal, EngineerLevel.ARCHITECT.ordinal),
            a("explorer", R.string.ach_explorer, R.string.ach_explorer_desc, AchievementKind.BREADTH, explored, i.topics.size.coerceAtLeast(1)),
            a("breadth_60", R.string.ach_breadth, R.string.ach_breadth_desc, AchievementKind.BREADTH, i.breadthPercent, 60),
            a("topology_1", R.string.ach_topology, R.string.ach_topology_desc, AchievementKind.CRAFT, i.savedTopologies, 1),
            a("author_10", R.string.ach_author, R.string.ach_author_desc, AchievementKind.CRAFT, i.ownTasks, 10)
        )
    }
}
