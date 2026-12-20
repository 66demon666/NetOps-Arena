package com.example.ui.coach

import androidx.compose.runtime.Immutable
import com.example.data.ai.AssistantAction
import com.example.data.ai.DesignReview
import com.example.data.content.HorizonBank
import com.example.data.content.HorizonCard
import com.example.engine.quiz.AdaptiveSkill
import com.example.model.EngineerLevel
import com.example.model.QuizDifficulty
import com.example.model.Specialization
import com.example.model.TopicHealth
import com.example.model.TopicMasteryState
import com.example.model.TopicSkill

enum class PlanKind { DAILY, WEAK_TOPIC, REVIEW, NEW_AREA, EXAM, LIVE, HORIZON }

/** One item of the personal "Сегодня" plan, with an explicit reason shown to the player. */
@Immutable
data class PlanItem(
    val id: String,
    val kind: PlanKind,
    val title: String,
    val subtitle: String,
    val reason: String,
    val topicId: String? = null,
    val level: EngineerLevel? = null,
    val done: Boolean = false
)

@Immutable
data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val actions: List<AssistantAction> = emptyList(),
    val appliedActions: Set<Int> = emptySet(),
    val isError: Boolean = false
)

@Immutable
data class AssistantUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isThinking: Boolean = false,
    /** Chat shown as a bottom sheet over the current screen (contextual "Спросить ИИ"). */
    val sheetOpen: Boolean = false
)

@Immutable
data class DesignReviewUiState(
    val isRunning: Boolean = false,
    val review: DesignReview? = null,
    val error: String? = null
)

@Immutable
data class LabAiUiState(
    val isRunning: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

/** Progress of AI generation of tasks (and optionally a lesson) for one topic. */
@Immutable
data class TopicGenUiState(
    val topicId: String? = null,
    val isRunning: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

/** Result of "list available models" for the AI settings screen. */
@Immutable
data class ModelListUi(
    val isLoading: Boolean = false,
    val models: List<String> = emptyList(),
    val error: String? = null,
    /** API key the list was fetched for (the list is stale once the key changes). */
    val forKey: String = ""
)

@Immutable
data class RevisionUi(
    val id: Long,
    val title: String,
    val origin: String,
    val createdAtMillis: Long,
    val isOriginal: Boolean
)

/** Everything the v3 coaching screens need, derived from progress + skills. */
@Immutable
data class CoachState(
    val skills: Map<String, TopicSkill> = emptyMap(),
    val globalRating: Double = AdaptiveSkill.START_RATING,
    val skillLevel: EngineerLevel = EngineerLevel.JUNIOR,
    val certifiedLevel: EngineerLevel = EngineerLevel.JUNIOR,
    val levelProgress: Float = 0f,
    val weeklyGoal: Int = 40,
    val weeklyDone: Int = 0,
    val breadthPercent: Int = 0,
    val untouchedAreas: List<String> = emptyList(),
    val horizonCard: HorizonCard = HorizonBank.cards.first(),
    /** True when today's card was written by the AI for this player. */
    val horizonFromAi: Boolean = false,
    val horizonLoading: Boolean = false,
    val specialization: Specialization = Specialization.GENERALIST,
    /** Categories (built-in and custom) that belong to the current track. */
    val trackCategoryIds: Set<String> = emptySet(),
    val topicGen: TopicGenUiState = TopicGenUiState(),
    val autoTasksWithLessons: Boolean = true,
    val isCurriculumManagerOpen: Boolean = false,
    val plan: List<PlanItem> = emptyList(),
    val topicPageId: String? = null,
    val isHorizonOpen: Boolean = false,
    val assistant: AssistantUiState = AssistantUiState(),
    val designReview: DesignReviewUiState = DesignReviewUiState(),
    val labAi: LabAiUiState = LabAiUiState(),
    val revisions: List<RevisionUi>? = null,
    val revisionTitle: String = ""
) {
    /** Next level the player can certify via an exam, if their skill already reaches it. */
    val examAvailable: EngineerLevel?
        get() = certifiedLevel.next?.takeIf { it.ordinal <= skillLevel.ordinal }
}

fun EngineerLevel.toQuizDifficulty(): QuizDifficulty = when (this) {
    EngineerLevel.JUNIOR -> QuizDifficulty.L1_NOC
    EngineerLevel.MIDDLE -> QuizDifficulty.L2_MIDDLE
    EngineerLevel.SENIOR, EngineerLevel.ARCHITECT -> QuizDifficulty.L3_SENIOR
}

/** Pure planning logic for the "Сегодня" screen; unit-tested separately from the ViewModel. */
object CoachPlanner {

    const val EXAM_PASS_RATIO = 0.75

    fun globalRating(skills: Collection<TopicSkill>): Double {
        val answered = skills.filter { it.answered > 0 }
        if (answered.isEmpty()) return AdaptiveSkill.START_RATING
        // Weight by experience so one lucky answer in a topic does not dominate.
        val weights = answered.map { minOf(it.answered, 20).toDouble() }
        return answered.zip(weights).sumOf { (s, w) -> s.rating * w } / weights.sum()
    }

    fun levelProgress(rating: Double): Float {
        val level = EngineerLevel.fromRating(rating)
        val next = level.next ?: return 1f
        val from = if (level == EngineerLevel.JUNIOR) AdaptiveSkill.START_RATING else level.minRating
        return ((rating - from) / (next.minRating - from)).toFloat().coerceIn(0f, 1f)
    }

    /** Share of curriculum areas (categories) the player has practised at all. */
    fun breadth(topics: List<TopicMasteryState>, skills: Map<String, TopicSkill>): Pair<Int, List<String>> {
        val byCategory = topics.groupBy { it.topic.categoryTitle }
        if (byCategory.isEmpty()) return 0 to emptyList()
        val untouched = byCategory.filterValues { list ->
            list.none { (skills[it.topic.id]?.answered ?: 0) > 0 || it.attempts > 0 }
        }.keys.toList()
        val percent = ((byCategory.size - untouched.size) * 100) / byCategory.size
        return percent to untouched
    }

    fun plan(
        topics: List<TopicMasteryState>,
        skills: Map<String, TopicSkill>,
        dailyDone: Boolean,
        reviewDue: Int,
        certified: EngineerLevel,
        skillLevel: EngineerLevel,
        aiConfigured: Boolean,
        horizon: HorizonCard,
        specialization: Specialization = Specialization.GENERALIST,
        trackCategoryIds: Set<String> = emptySet()
    ): List<PlanItem> {
        fun inSpec(t: TopicMasteryState) =
            specialization == Specialization.GENERALIST || t.topic.categoryId in trackCategoryIds
        val items = mutableListOf<PlanItem>()
        items += PlanItem(
            id = "daily", kind = PlanKind.DAILY,
            title = "Дежурство дня",
            subtitle = "5 кейсов • x2 XP",
            reason = if (dailyDone) "Смена закрыта — можно пройти ещё раз" else "Ежедневная разминка держит серию",
            done = dailyDone
        )

        val weakest = topics
            .filter { (skills[it.topic.id]?.answered ?: 0) >= 2 || it.health == TopicHealth.WEAK }
            .sortedWith(compareBy({ !inSpec(it) }, { skills[it.topic.id]?.rating ?: AdaptiveSkill.START_RATING }))
            .firstOrNull()
        if (weakest != null) {
            val sk = skills[weakest.topic.id]
            items += PlanItem(
                id = "weak_${weakest.topic.id}", kind = PlanKind.WEAK_TOPIC,
                title = "Закрыть пробел: ${weakest.topic.titleRu}",
                subtitle = "Теория + задачи под ваш уровень",
                reason = if (sk != null && sk.answered > 0) {
                    "Самая слабая тема: верно ${sk.correct} из ${sk.answered}"
                } else "Тема отмечена как слабая",
                topicId = weakest.topic.id
            )
        }

        if (reviewDue > 0) {
            items += PlanItem(
                id = "review", kind = PlanKind.REVIEW,
                title = "Повторение: $reviewDue кейсов",
                subtitle = "Интервальное повторение SM-2",
                reason = "Пора освежить, пока не забылось"
            )
        }

        fun unexplored(t: TopicMasteryState) = (skills[t.topic.id]?.answered ?: 0) == 0 && t.attempts == 0

        // Track: next unexplored topic of the player's specialisation (lowest tier first).
        val trackNext = topics.filter { unexplored(it) && inSpec(it) }.minByOrNull { it.topic.tier }
        if (trackNext != null && specialization != Specialization.GENERALIST) {
            items += PlanItem(
                id = "track_${trackNext.topic.id}", kind = PlanKind.NEW_AREA,
                title = "Следующая тема трека: ${trackNext.topic.titleRu}",
                subtitle = trackNext.topic.categoryTitle,
                reason = "Специализация «${specialization.titleRu}»: тема ещё не открыта",
                topicId = trackNext.topic.id
            )
        }

        // Breadth: an unexplored topic from an area the player never touched (outside the specialisation first).
        val (_, untouchedAreas) = breadth(topics, skills)
        val newTopic = topics
            .filter { unexplored(it) && it.topic.id != trackNext?.topic?.id }
            .sortedWith(
                compareBy(
                    { if (specialization == Specialization.GENERALIST) false else inSpec(it) },
                    { it.topic.categoryTitle !in untouchedAreas },
                    { it.topic.tier }
                )
            )
            .firstOrNull()
        if (newTopic != null) {
            items += PlanItem(
                id = "new_${newTopic.topic.id}", kind = PlanKind.NEW_AREA,
                title = "Новая тема: ${newTopic.topic.titleRu}",
                subtitle = newTopic.topic.categoryTitle,
                reason = when {
                    specialization != Specialization.GENERALIST && !inSpec(newTopic) ->
                        "Кругозор: вне вашей специализации, но пригодится в инцидентах"
                    newTopic.topic.categoryTitle in untouchedAreas ->
                        "Кругозор: в области «${newTopic.topic.categoryTitle}» вы ещё не практиковались"
                    else -> "Расширяйте карту: тема ещё не открыта"
                },
                topicId = newTopic.topic.id
            )
        }

        certified.next?.takeIf { it.ordinal <= skillLevel.ordinal }?.let { examLevel ->
            items += PlanItem(
                id = "exam_${examLevel.name}", kind = PlanKind.EXAM,
                title = "Экзамен на ${examLevel.titleRu}",
                subtitle = if (examLevel == EngineerLevel.ARCHITECT) "Проектирование топологий по ТЗ" else "8 задач уровня ${examLevel.titleRu}",
                reason = "Навыки уже на уровне ${skillLevel.titleRu} — подтвердите его",
                level = examLevel
            )
        }

        if (aiConfigured) {
            val focus = weakest?.topic?.titleRu ?: newTopic?.topic?.titleRu ?: "адаптивно"
            items += PlanItem(
                id = "live", kind = PlanKind.LIVE,
                title = "Живой инцидент",
                subtitle = "ИИ-симуляция сети с CLI",
                reason = "Фокус: $focus",
                topicId = weakest?.topic?.id ?: newTopic?.topic?.id
            )
        }

        items += PlanItem(
            id = "horizon_${horizon.id}", kind = PlanKind.HORIZON,
            title = horizon.title,
            subtitle = horizon.area,
            reason = "Кругозор дня: ${horizon.whyItMatters}",
            topicId = horizon.relatedTopicId
        )
        return items
    }
}
