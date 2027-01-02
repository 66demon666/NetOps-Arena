package com.warfarellen.netops.arena.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        EngineerProfileEntity::class,
        QuestionProgressEntity::class,
        SessionHistoryEntity::class,
        EngineerNoteEntity::class,
        CustomCategoryEntity::class,
        CustomTopicEntity::class,
        CustomQuestionEntity::class,
        CustomArticleEntity::class,
        CustomLabItemEntity::class,
        SavedTopologyEntity::class,
        TopicSkillEntity::class,
        ContentRevisionEntity::class,
        LessonProgressEntity::class,
        FirmGameEntity::class,
        SkillEvidenceEntity::class,
        AiCallEntity::class,
        AiRatingEntity::class,
        AiResultEntity::class,
        AiArchiveEntity::class
    ],
    version = NetOpsDatabase.VERSION,
    exportSchema = true
)
abstract class NetOpsDatabase : RoomDatabase() {
    abstract fun netOpsDao(): NetOpsDao

    companion object {
        @Volatile
        private var INSTANCE: NetOpsDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_categories (
                        id TEXT NOT NULL PRIMARY KEY,
                        titleRu TEXT NOT NULL,
                        shortCode TEXT NOT NULL,
                        subtitleRu TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_topics (
                        id TEXT NOT NULL PRIMARY KEY,
                        categoryId TEXT NOT NULL,
                        tier INTEGER NOT NULL,
                        titleRu TEXT NOT NULL,
                        shortLabel TEXT NOT NULL,
                        descriptionRu TEXT NOT NULL,
                        prerequisitesCsv TEXT NOT NULL,
                        linkedProtocolId TEXT,
                        sourceLabel TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_questions (
                        id TEXT NOT NULL PRIMARY KEY,
                        categoryId TEXT NOT NULL,
                        topicId TEXT NOT NULL,
                        difficulty INTEGER NOT NULL,
                        challengeTypeName TEXT NOT NULL,
                        title TEXT NOT NULL,
                        scenario TEXT NOT NULL,
                        cliOutput TEXT,
                        optionsJson TEXT NOT NULL,
                        correctIndex INTEGER NOT NULL,
                        correctIndicesCsv TEXT NOT NULL,
                        expectedAnswersJson TEXT NOT NULL,
                        inputHint TEXT NOT NULL,
                        correctOrderCsv TEXT NOT NULL,
                        postMortem TEXT NOT NULL,
                        standardRef TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_articles (
                        id TEXT NOT NULL PRIMARY KEY,
                        categoryId TEXT NOT NULL,
                        topicId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        summary TEXT NOT NULL,
                        cliSnippet TEXT NOT NULL,
                        keyPointsJson TEXT NOT NULL,
                        sourcesJson TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_questions ADD COLUMN topologyJson TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS saved_topologies (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        description TEXT NOT NULL,
                        graphJson TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS tycoon_state (
                        id INTEGER NOT NULL PRIMARY KEY,
                        stateJson TEXT NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS tycoon_state")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_questions ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE custom_articles ADD COLUMN anatomyJson TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_categories ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE custom_topics ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE custom_articles ADD COLUMN sectionName TEXT NOT NULL DEFAULT 'GUIDE'")
                db.execSQL("ALTER TABLE custom_articles ADD COLUMN isDeleted INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_lab_items (
                        id TEXT NOT NULL PRIMARY KEY,
                        kind TEXT NOT NULL,
                        parentKey TEXT NOT NULL,
                        payloadJson TEXT NOT NULL,
                        sourceLabel TEXT NOT NULL,
                        isDeleted INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE engineer_profile ADD COLUMN certifiedLevel INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE engineer_profile ADD COLUMN weeklyGoal INTEGER NOT NULL DEFAULT 40")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS topic_skill (
                        topicId TEXT NOT NULL PRIMARY KEY,
                        rating REAL NOT NULL,
                        answered INTEGER NOT NULL,
                        correct INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS content_revisions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        kind TEXT NOT NULL,
                        itemId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        snapshotJson TEXT NOT NULL,
                        origin TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE engineer_profile ADD COLUMN specialization TEXT NOT NULL DEFAULT 'GENERALIST'")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_categories ADD COLUMN trackTagsCsv TEXT NOT NULL DEFAULT ''")
                // Custom/AI categories created before track tags existed join the player's current track.
                val builtIns = com.warfarellen.netops.arena.model.NetworkDomain.entries.joinToString(",") { "'${it.name}'" }
                db.execSQL(
                    """
                    UPDATE custom_categories
                    SET trackTagsCsv = (SELECT specialization FROM engineer_profile WHERE id = 1)
                    WHERE id NOT IN ($builtIns)
                      AND EXISTS (SELECT 1 FROM engineer_profile WHERE id = 1 AND specialization != 'GENERALIST')
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_articles ADD COLUMN sectionsJson TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_questions ADD COLUMN lessonStepKey TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS lesson_progress (
                        stepKey TEXT NOT NULL PRIMARY KEY,
                        topicId TEXT NOT NULL,
                        isRead INTEGER NOT NULL,
                        isPassed INTEGER NOT NULL,
                        bestCorrect INTEGER NOT NULL,
                        bestTotal INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE question_progress ADD COLUMN correctStreak INTEGER NOT NULL DEFAULT 0")
                // The old schedule never went past its second interval, so nobody starts further than that.
                db.execSQL("UPDATE question_progress SET correctStreak = MIN(correctCount, 2) WHERE lastResultCorrect = 1")
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS career_games (
                        id INTEGER NOT NULL PRIMARY KEY,
                        stateJson TEXT NOT NULL,
                        bestChapter INTEGER NOT NULL,
                        endingsCsv TEXT NOT NULL,
                        gamesStarted INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS skill_evidence (
                        id TEXT NOT NULL PRIMARY KEY,
                        mode TEXT NOT NULL,
                        skillsCsv TEXT NOT NULL,
                        title TEXT NOT NULL,
                        fact TEXT NOT NULL,
                        points INTEGER NOT NULL,
                        atMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_calls (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        runId TEXT NOT NULL,
                        title TEXT NOT NULL,
                        activity TEXT NOT NULL,
                        host TEXT NOT NULL,
                        model TEXT NOT NULL,
                        startedAtMillis INTEGER NOT NULL,
                        durationMs INTEGER NOT NULL,
                        isCounted INTEGER NOT NULL,
                        inputTokens INTEGER NOT NULL,
                        cachedTokens INTEGER NOT NULL,
                        outputTokens INTEGER NOT NULL,
                        reasoningTokens INTEGER NOT NULL,
                        costUsd REAL,
                        isCostReported INTEGER NOT NULL,
                        isStopped INTEGER NOT NULL,
                        error TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_17_18 = object : Migration(17, 18) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS ai_ratings (runId TEXT NOT NULL PRIMARY KEY, score INTEGER NOT NULL, ratedAtMillis INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS ai_results (itemId TEXT NOT NULL PRIMARY KEY, runId TEXT NOT NULL)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS ai_archive (kind TEXT NOT NULL, id TEXT NOT NULL, title TEXT NOT NULL, payload TEXT NOT NULL, " +
                        "isDone INTEGER NOT NULL, updatedAtMillis INTEGER NOT NULL, PRIMARY KEY(kind, id))"
                )
            }
        }

        val MIGRATION_18_19 = object : Migration(18, 19) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_calls ADD COLUMN characters INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_19_20 = object : Migration(19, 20) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE lesson_progress ADD COLUMN isSkipped INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE lesson_progress ADD COLUMN skipXp INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_20_21 = object : Migration(20, 21) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS provider_games (id INTEGER NOT NULL PRIMARY KEY, stateJson TEXT NOT NULL, updatedAtMillis INTEGER NOT NULL)")
            }
        }

        /** Two games became one; their saves cannot be read by it. */
        val MIGRATION_21_22 = object : Migration(21, 22) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS career_games")
                db.execSQL("DROP TABLE IF EXISTS provider_games")
                db.execSQL("CREATE TABLE IF NOT EXISTS firm_games (id INTEGER NOT NULL PRIMARY KEY, stateJson TEXT NOT NULL, updatedAtMillis INTEGER NOT NULL)")
            }
        }

        /** Version of the schema this build uses; must match the @Database annotation. */
        const val VERSION = 22

        private val ALL_MIGRATIONS = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10,
            MIGRATION_10_11,
            MIGRATION_11_12,
            MIGRATION_12_13,
            MIGRATION_13_14,
            MIGRATION_14_15,
            MIGRATION_15_16,
            MIGRATION_16_17,
            MIGRATION_17_18,
            MIGRATION_18_19,
            MIGRATION_19_20,
            MIGRATION_20_21,
            MIGRATION_21_22
        )

        fun getInstance(context: Context): NetOpsDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: open(context, "netops_arena.db").also { INSTANCE = it }
            }
        }

        /** Opens a database file by name or absolute path, bringing an older schema up to date. */
        fun open(context: Context, name: String): NetOpsDatabase =
            Room.databaseBuilder(context.applicationContext, NetOpsDatabase::class.java, name)
                .addMigrations(*ALL_MIGRATIONS)
                .build()
    }
}
