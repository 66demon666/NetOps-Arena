package com.warfarellen.netops.arena.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "engineer_profile")
data class EngineerProfileEntity(
    @PrimaryKey val id: Int = 1,
    val callsign: String = "NetOps-01",
    val xp: Int = 0,
    val streakDays: Int = 1,
    val lastPlayedEpochDay: Long = 0L,
    val totalSolved: Int = 0,
    val totalCorrect: Int = 0,
    val bestCombo: Int = 0,
    val dailyCompletedEpochDay: Long = 0L,
    /** Highest EngineerLevel.ordinal confirmed by passing a level exam (0 = Junior). */
    val certifiedLevel: Int = 0,
    /** Weekly goal in answered tasks. */
    val weeklyGoal: Int = 40,
    /** Specialization enum name (see com.warfarellen.netops.arena.model.Specialization). */
    val specialization: String = "GENERALIST"
)

@Entity(tableName = "question_progress")
data class QuestionProgressEntity(
    @PrimaryKey val questionId: String,
    val domainName: String,
    val attempts: Int = 0,
    val correctCount: Int = 0,
    val lastResultCorrect: Boolean = false,
    val nextReviewAtMillis: Long = 0L,
    val isBookmarked: Boolean = false,
    /** Successful reviews in a row; the review interval grows with it. */
    @ColumnInfo(defaultValue = "0") val correctStreak: Int = 0
)

@Entity(tableName = "session_history")
data class SessionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val modeName: String,
    val domainLabel: String,
    val score: Int,
    val xpEarned: Int,
    val correctCount: Int,
    val totalCount: Int,
    val durationSec: Int,
    val playedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "engineer_notes")
data class EngineerNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val commandOrSnippet: String,
    val domainName: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_categories")
data class CustomCategoryEntity(
    @PrimaryKey val id: String,
    val titleRu: String,
    val shortCode: String,
    val subtitleRu: String,
    val sourceLabel: String = "Manual",
    val isDeleted: Boolean = false,
    /** Track membership tokens: "SECURITY" adds, "!SECURITY" removes (see Specialization.resolveTags). */
    val trackTagsCsv: String = ""
)

@Entity(tableName = "custom_topics")
data class CustomTopicEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val tier: Int,
    val titleRu: String,
    val shortLabel: String,
    val descriptionRu: String,
    val prerequisitesCsv: String = "",
    val linkedProtocolId: String? = null,
    val sourceLabel: String = "Manual",
    val isDeleted: Boolean = false
)

@Entity(tableName = "custom_questions")
data class CustomQuestionEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val topicId: String,
    val difficulty: Int,
    val challengeTypeName: String,
    val title: String,
    val scenario: String,
    val cliOutput: String? = null,
    val optionsJson: String = "[]",
    val correctIndex: Int = 0,
    val correctIndicesCsv: String = "",
    val expectedAnswersJson: String = "[]",
    val inputHint: String = "",
    val correctOrderCsv: String = "",
    val topologyJson: String = "",
    val postMortem: String,
    val standardRef: String,
    val sourceLabel: String = "AI",
    val isDeleted: Boolean = false,
    /** Course step this task checks ("" = general topic task). */
    val lessonStepKey: String = ""
)

@Entity(tableName = "custom_articles")
data class CustomArticleEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val topicId: String,
    val sectionName: String = "GUIDE",
    val title: String,
    val summary: String,
    val cliSnippet: String,
    val keyPointsJson: String = "[]",
    val sourcesJson: String = "[]",
    val sourceLabel: String = "AI",
    val anatomyJson: String = "",
    val isDeleted: Boolean = false,
    /** Long-form lesson sections as JSON (LessonSectionsCodec). */
    val sectionsJson: String = ""
)

@Entity(tableName = "custom_lab_items")
data class CustomLabItemEntity(
    @PrimaryKey val id: String,
    val kind: String, // "PROTOCOL" or "ANATOMY_SCENARIO"
    val parentKey: String, // NetworkDomain.name or DeviceArchitectureType.name
    val payloadJson: String,
    val sourceLabel: String = "Custom",
    val isDeleted: Boolean = false
)

@Entity(tableName = "saved_topologies")
data class SavedTopologyEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String = "",
    val graphJson: String,
    val sourceLabel: String = "Player",
    val updatedAtMillis: Long = System.currentTimeMillis()
)


/** Adaptive skill rating (Elo-like) per curriculum topic. */
@Entity(tableName = "topic_skill")
data class TopicSkillEntity(
    @PrimaryKey val topicId: String,
    val rating: Double = 1000.0,
    val answered: Int = 0,
    val correct: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/** Snapshot of a content item taken before it was changed: powers history and rollback. */
@Entity(tableName = "content_revisions")
data class ContentRevisionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val kind: String,
    val itemId: String,
    val title: String,
    val snapshotJson: String,
    val origin: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

/** Progress through a topic course: one row per step ("articleId#index") and one per final check ("topicId#final"). */
@Entity(tableName = "lesson_progress")
data class LessonProgressEntity(
    @PrimaryKey val stepKey: String,
    val topicId: String,
    val isRead: Boolean = false,
    val isPassed: Boolean = false,
    val bestCorrect: Int = 0,
    val bestTotal: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis(),
    /** The player skipped the check; passing it later clears the mark. */
    @ColumnInfo(defaultValue = "0") val isSkipped: Boolean = false,
    /** XP given for the skip and not yet deducted from the XP of a later check. */
    @ColumnInfo(defaultValue = "0") val skipXp: Int = 0
)

/** A proof of a skill, see Evidence. */
@Entity(tableName = "skill_evidence")
data class SkillEvidenceEntity(
    @PrimaryKey val id: String,
    val mode: String,
    val skillsCsv: String,
    val title: String,
    val fact: String,
    val points: Int,
    val atMillis: Long
)

/** The career game "Head of the network": one row with the whole game and what stays after it ends. */
@Entity(tableName = "career_games")
data class CareerGameEntity(
    @PrimaryKey val id: Int = 1,
    /** Empty when no game was started or the player has left the last one. */
    val stateJson: String,
    val bestChapter: Int = 0,
    /** Endings reached in all games. */
    val endingsCsv: String = "",
    val gamesStarted: Int = 0,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/** The game "Own provider": one row with the whole network of the player. */
@Entity(tableName = "provider_games")
data class ProviderGameEntity(
    @PrimaryKey val id: Int = 1,
    val stateJson: String,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

/** One request to a model: what it cost and which generation it belongs to. Neither the texts nor the key are kept. */
@Entity(tableName = "ai_calls")
data class AiCallEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    /** All requests of one generation have the same one. */
    val runId: String,
    /** Empty when the name of the activity says enough. */
    val title: String,
    /** The name of an AiActivity, or empty. */
    val activity: String,
    val host: String,
    val model: String,
    val startedAtMillis: Long,
    val durationMs: Long,
    /** False when the service did not report the tokens. */
    val isCounted: Boolean,
    val inputTokens: Int,
    val cachedTokens: Int,
    val outputTokens: Int,
    val reasoningTokens: Int,
    /** Null when the price of the model is not known. */
    val costUsd: Double?,
    /** The cost came from the service and was not calculated from a price. */
    val isCostReported: Boolean,
    val isStopped: Boolean,
    /** What the player would read about the failure; empty when there was none. */
    val error: String,
    /** Characters read aloud, as the service bills them; 0 for text models. */
    @androidx.room.ColumnInfo(defaultValue = "0") val characters: Int = 0
)

/** An answer of a model kept for later: a live incident, a talk, an explanation. [kind] is the name of an ArchiveKind. */
@Entity(tableName = "ai_archive", primaryKeys = ["kind", "id"])
data class AiArchiveEntity(val kind: String, val id: String, val title: String, val payload: String, val isDone: Boolean, val updatedAtMillis: Long)

/** How good the player finds a generation, from 1 to 10. [runId] is the one of its requests in [AiCallEntity]. */
@Entity(tableName = "ai_ratings")
data class AiRatingEntity(@PrimaryKey val runId: String, val score: Int, val ratedAtMillis: Long)

/** Which generation wrote an item, so that it can be rated where it is read. */
@Entity(tableName = "ai_results")
data class AiResultEntity(@PrimaryKey val itemId: String, val runId: String)
