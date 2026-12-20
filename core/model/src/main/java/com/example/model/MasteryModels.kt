package com.example.model

import androidx.compose.runtime.Immutable

enum class CompetencyAxis(
    val titleRu: String,
    val shortCode: String,
    val descriptionRu: String
) {
    DIAGNOSTICS_CLI(
        titleRu = "Диагностика и CLI",
        shortCode = "CLI/Diag",
        descriptionRu = "Точный ручной ввод команд, CIDR/VLSM-расчёты и разбор инцидентов"
    ),
    TOPOLOGY_ARCHITECTURE(
        titleRu = "Топология и дизайн",
        shortCode = "Topo/Design",
        descriptionRu = "Поиск точек сбоя, проектирование отказоустойчивых графов и конфигов"
    ),
    PROTOCOLS_RFC(
        titleRu = "Протоколы и RFC",
        shortCode = "RFC/Proto",
        descriptionRu = "Сопоставление стандартов, порядок этапов и понимание заголовков"
    ),
    RESILIENCE_RETENTION(
        titleRu = "Точность и глубина",
        shortCode = "L3/Retention",
        descriptionRu = "Доля L2–L3 задач, устойчивость памяти (SM-2) и безошибочность"
    )
}

@Immutable
data class CompetencyAxisScore(
    val axis: CompetencyAxis,
    val scorePercent: Int,
    val attemptedCount: Int,
    val masteredCount: Int,
    val detailRu: String
)

@Immutable
data class CompetencyProfile(
    val overallIndex: Int = 0,
    val readinessTierRu: String = "L1 NOC Стажёр",
    val weightedAccuracyPercent: Int = 0,
    val retentionScorePercent: Int = 0,
    val seniorChallengeSuccessPercent: Int = 0,
    val topicCoveragePercent: Int = 0,
    val axes: List<CompetencyAxisScore> = emptyList(),
    val weakestCategoryTitle: String? = null,
    val recommendedTopicId: String? = null,
    val recommendedTopicTitle: String? = null,
    val diagnosticSummaryRu: String = "Решите несколько задач, чтобы система построила профиль инженерных компетенций."
)

@Immutable
data class DomainMastery(
    val domain: NetworkDomain,
    val category: CategoryInfo = CategoryInfo(
        id = domain.name,
        titleRu = domain.titleRu,
        shortCode = domain.shortCode,
        subtitleRu = domain.subtitleRu,
        builtInDomain = domain
    ),
    val totalQuestions: Int,
    val masteredCount: Int,
    val needsReviewCount: Int,
    val accuracyPercent: Int,
    val weightedMasteryRatio: Float = if (totalQuestions == 0) 0f else (masteredCount.toFloat() / totalQuestions).coerceIn(0f, 1f),
    val retentionPercent: Int = 100,
    val l3SolvedCount: Int = 0,
    val totalAttempts: Int = 0
) {
    val masteryRatio: Float
        get() = if (totalQuestions == 0) 0f else weightedMasteryRatio.coerceIn(0f, 1f)
}

@Immutable
data class TopicProgressRecord(
    val questionId: String,
    val attempts: Int,
    val correctCount: Int,
    val lastResultCorrect: Boolean,
    val nextReviewAtMillis: Long
)

/** Career ladder used across the app instead of bare L1–L3 labels. */
enum class EngineerLevel(
    val titleRu: String,
    val shortRu: String,
    val descriptionRu: String,
    /** Skill rating from which the level is reached (see AdaptiveSkill). */
    val minRating: Double,
    /** Question difficulty (1..3) that dominates this level's challenges. */
    val taskDifficulty: Int
) {
    JUNIOR(
        "Junior", "J",
        "Базовые протоколы, адресация, типовые сбои доступа и уверенный CLI",
        0.0, 1
    ),
    MIDDLE(
        "Middle", "M",
        "Диагностика по логам и дампам, настройка топологий по ТЗ, BGP/OSPF, VPN",
        1150.0, 2
    ),
    SENIOR(
        "Senior", "S",
        "Многошаговые инциденты, отказоустойчивость, EVPN/VXLAN, производительность железа",
        1300.0, 3
    ),
    ARCHITECT(
        "Architect", "A",
        "Проектирование сетей с нуля, обоснование компромиссов и ревью чужих схем",
        1450.0, 3
    );

    val next: EngineerLevel? get() = entries.getOrNull(ordinal + 1)

    companion object {
        fun fromRating(rating: Double): EngineerLevel =
            entries.last { rating >= it.minRating }
    }
}

/** Per-topic adaptive skill as shown in the UI. */
@Immutable
data class TopicSkill(
    val topicId: String,
    val rating: Double,
    val answered: Int,
    val correct: Int
) {
    val level: EngineerLevel get() = EngineerLevel.fromRating(rating)
}
