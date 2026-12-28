package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.R


import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.data.ai.AssistantAction
import com.warfarellen.netops.arena.data.ai.DesignReview
import com.warfarellen.netops.arena.data.content.HorizonBank
import com.warfarellen.netops.arena.data.content.HorizonCard
import com.warfarellen.netops.arena.engine.quiz.AdaptiveSkill
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.Specialization
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicSkill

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

/** The assistant's action waits for a yes; [text] says what will be lost. */
@Immutable
data class AssistantConfirm(val messageId: Long, val actionIndex: Int, val text: String)

@Immutable
data class DesignReviewUiState(
    val isRunning: Boolean = false,
    val review: DesignReview? = null,
    val error: String? = null,
    /** Names the review for the player's rating. */
    val resultId: String? = null
)

@Immutable
data class LabAiUiState(
    val isRunning: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false
)

/** Packet builder with AI: custom tasks, a task being written, and the coach text for the current attempt. */
@Immutable
data class PacketAiUiState(
    val custom: List<com.warfarellen.netops.arena.model.PacketScenario> = emptyList(),
    val isGenerating: Boolean = false,
    val isCoaching: Boolean = false,
    val coachText: String? = null,
    val error: String? = null,
    /** A task the assistant just created: the screen opens it once and clears this. */
    val openScenarioId: String? = null
)

/** The topic has only [available] tasks of [level]. */
data class LevelPracticeOffer(
    val topicId: String,
    val level: com.warfarellen.netops.arena.model.EngineerLevel,
    val available: Int,
    val canCreate: Boolean
)

/** AI state of the protocol debugger: custom traces, a running request, the coach text. */
data class StepperAiUiState(
    val custom: List<com.warfarellen.netops.arena.model.ProtocolTrace> = emptyList(),
    val isGenerating: Boolean = false,
    val isCoaching: Boolean = false,
    /** The states and timers of an AI trace are being written. */
    val isWritingGuide: Boolean = false,
    val coachText: String? = null,
    val error: String? = null,
    /** A trace the assistant just created or asked to open: the screen opens it once and clears this. [openRun] -1 = normal run. */
    val openTraceId: String? = null,
    val openRun: Int = -1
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
            title = AppText.get(R.string.coach_models_dezhurstvo_dnya),
            subtitle = AppText.get(R.string.coach_models_5_keysov_x2_xp),
            reason = if (dailyDone) AppText.get(R.string.coach_models_smena_zakryta_mozhno_proyti) else AppText.get(R.string.coach_models_ezhednevnaya_razminka_derzhit_seriyu),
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
                title = AppText.get(R.string.profile_zakryt_probel, weakest.topic.titleRu),
                subtitle = AppText.get(R.string.coach_models_teoriya_zadachi_pod_vash),
                reason = if (sk != null && sk.answered > 0) {
                    AppText.get(R.string.coach_models_samaya_slabaya_tema_verno, sk.correct, sk.answered)
                } else AppText.get(R.string.coach_models_tema_otmechena_kak_slabaya),
                topicId = weakest.topic.id
            )
        }

        if (reviewDue > 0) {
            items += PlanItem(
                id = "review", kind = PlanKind.REVIEW,
                title = AppText.get(R.string.coach_models_povtorenie_keysov, reviewDue),
                subtitle = AppText.get(R.string.coach_models_intervalnoe_povtorenie_sm_2),
                reason = AppText.get(R.string.coach_models_pora_osvezhit_poka_ne)
            )
        }

        // A topic whose checks the player skipped is already known to them.
        fun unexplored(t: TopicMasteryState) = !t.isTestSkipped && (skills[t.topic.id]?.answered ?: 0) == 0 && t.attempts == 0

        // Track: next unexplored topic of the player's specialisation (lowest tier first).
        val trackNext = topics.filter { unexplored(it) && inSpec(it) }.minByOrNull { it.topic.tier }
        if (trackNext != null && specialization != Specialization.GENERALIST) {
            items += PlanItem(
                id = "track_${trackNext.topic.id}", kind = PlanKind.NEW_AREA,
                title = AppText.get(R.string.coach_models_sleduyuschaya_tema_treka, trackNext.topic.titleRu),
                subtitle = trackNext.topic.categoryTitle,
                reason = AppText.get(R.string.coach_models_specializaciya_tema_esche_ne, specialization.titleRu),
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
                title = AppText.get(R.string.coach_models_novaya_tema, newTopic.topic.titleRu),
                subtitle = newTopic.topic.categoryTitle,
                reason = when {
                    specialization != Specialization.GENERALIST && !inSpec(newTopic) ->
                        AppText.get(R.string.coach_models_krugozor_vne_vashey_specializacii)
                    newTopic.topic.categoryTitle in untouchedAreas ->
                        AppText.get(R.string.coach_models_krugozor_v_oblasti_vy, newTopic.topic.categoryTitle)
                    else -> AppText.get(R.string.coach_models_rasshiryayte_kartu_tema_esche)
                },
                topicId = newTopic.topic.id
            )
        }

        certified.next?.takeIf { it.ordinal <= skillLevel.ordinal }?.let { examLevel ->
            items += PlanItem(
                id = "exam_${examLevel.name}", kind = PlanKind.EXAM,
                title = AppText.get(R.string.coach_models_ekzamen_na, examLevel.titleRu),
                subtitle = if (examLevel == EngineerLevel.ARCHITECT) AppText.get(R.string.coach_models_proektirovanie_topologiy_po_tz) else AppText.get(R.string.coach_models_8_zadach_urovnya, examLevel.titleRu),
                reason = AppText.get(R.string.coach_models_navyki_uzhe_na_urovne, skillLevel.titleRu),
                level = examLevel
            )
        }

        // Incidents are the core practice: an AI-driven live incident when a model is set up,
        // otherwise the built-in incident cases.
        run {
            val focus = weakest?.topic?.titleRu ?: trackNext?.topic?.titleRu ?: newTopic?.topic?.titleRu
                ?: AppText.get(R.string.main_activity_adaptivno)
            items += PlanItem(
                id = "live", kind = PlanKind.LIVE,
                title = if (aiConfigured) AppText.get(R.string.topic_zhivoy_incident) else AppText.get(R.string.coach_models_incident_offline),
                subtitle = if (aiConfigured) AppText.get(R.string.coach_models_ii_simulyaciya_seti_s) else AppText.get(R.string.coach_models_incident_offline_sub),
                reason = AppText.get(R.string.coach_models_fokus, focus),
                topicId = weakest?.topic?.id ?: trackNext?.topic?.id ?: newTopic?.topic?.id
            )
        }

        items += PlanItem(
            id = "horizon_${horizon.id}", kind = PlanKind.HORIZON,
            title = horizon.title,
            subtitle = horizon.area,
            reason = AppText.get(R.string.coach_models_krugozor_dnya, horizon.whyItMatters),
            topicId = horizon.relatedTopicId
        )
        return items
    }
}
