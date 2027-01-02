package com.warfarellen.netops.arena.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies MIGRATION_7_8 against the exported v8 schema. schemas/.../7.json is a snapshot derived
 * from 8.json minus the columns/table that MIGRATION_7_8 adds (no v7 export existed in history).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetOpsDatabaseMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NetOpsDatabase::class.java
    )

    @Test
    fun migrate7To8_keepsRowsAndAddsDefaults() {
        helper.createDatabase(DB, 7).use { db ->
            db.execSQL(
                "INSERT INTO custom_articles (id, categoryId, topicId, title, summary, cliSnippet, keyPointsJson, sourcesJson, sourceLabel, anatomyJson) " +
                    "VALUES ('a1', 'cat', 'topic', 'Title', 'Summary', 'show run', '[]', '[]', 'AI', '')"
            )
            db.execSQL(
                "INSERT INTO custom_categories (id, titleRu, shortCode, subtitleRu, sourceLabel) " +
                    "VALUES ('c1', 'Кат', 'C1', 'sub', 'Manual')"
            )
        }

        val migrated = helper.runMigrationsAndValidate(DB, 8, true, NetOpsDatabase.MIGRATION_7_8)

        migrated.query("SELECT sectionName, isDeleted FROM custom_articles WHERE id = 'a1'").use { c ->
            c.moveToFirst()
            assertEquals("GUIDE", c.getString(0))
            assertEquals(0, c.getInt(1))
        }
        migrated.query("SELECT isDeleted FROM custom_categories WHERE id = 'c1'").use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(0))
        }
        migrated.query("SELECT COUNT(*) FROM custom_lab_items").use { c ->
            c.moveToFirst()
            assertEquals(0, c.getInt(0))
        }
    }

    @Test
    fun migrate8To9_addsSkillRevisionTablesAndProfileColumns() {
        helper.createDatabase(DB9, 8).use { db ->
            db.execSQL(
                "INSERT INTO engineer_profile (id, callsign, xp, streakDays, lastPlayedEpochDay, totalSolved, totalCorrect, bestCombo, dailyCompletedEpochDay) " +
                    "VALUES (1, 'NOC', 300, 2, 0, 10, 7, 3, 0)"
            )
        }
        val migrated = helper.runMigrationsAndValidate(DB9, 9, true, NetOpsDatabase.MIGRATION_8_9)
        migrated.query("SELECT xp, certifiedLevel, weeklyGoal FROM engineer_profile WHERE id = 1").use { c ->
            c.moveToFirst()
            assertEquals(300, c.getInt(0))
            assertEquals(0, c.getInt(1))
            assertEquals(40, c.getInt(2))
        }
        migrated.query("SELECT COUNT(*) FROM topic_skill").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        migrated.query("SELECT COUNT(*) FROM content_revisions").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migrate9To10_addsSpecialization() {
        helper.createDatabase(DB10, 9).use { db ->
            db.execSQL(
                "INSERT INTO engineer_profile (id, callsign, xp, streakDays, lastPlayedEpochDay, totalSolved, totalCorrect, bestCombo, dailyCompletedEpochDay, certifiedLevel, weeklyGoal) " +
                    "VALUES (1, 'NOC', 10, 1, 0, 0, 0, 0, 0, 1, 50)"
            )
        }
        val migrated = helper.runMigrationsAndValidate(DB10, 10, true, NetOpsDatabase.MIGRATION_9_10)
        migrated.query("SELECT specialization, certifiedLevel FROM engineer_profile WHERE id = 1").use { c ->
            c.moveToFirst()
            assertEquals("GENERALIST", c.getString(0))
            assertEquals(1, c.getInt(1))
        }
    }

    @Test
    fun migrate10To11_addsCategoryTrackTags() {
        helper.createDatabase(DB11, 10).use { db ->
            db.execSQL("INSERT INTO custom_categories (id, titleRu, shortCode, subtitleRu, sourceLabel, isDeleted) VALUES ('CAT_X', 'X', 'X', 's', 'AI', 0)")
            db.execSQL("INSERT INTO custom_categories (id, titleRu, shortCode, subtitleRu, sourceLabel, isDeleted) VALUES ('ROUTING_L3', 'R', 'R', 's', 'Built-in', 0)")
            db.execSQL(
                "INSERT INTO engineer_profile (id, callsign, xp, streakDays, lastPlayedEpochDay, totalSolved, totalCorrect, bestCombo, dailyCompletedEpochDay, certifiedLevel, weeklyGoal, specialization) " +
                    "VALUES (1, 'NOC', 0, 1, 0, 0, 0, 0, 0, 0, 40, 'SECURITY')"
            )
        }
        val migrated = helper.runMigrationsAndValidate(DB11, 11, true, NetOpsDatabase.MIGRATION_10_11)
        // Pre-existing AI category joins the current track; built-in overrides keep their defaults.
        migrated.query("SELECT id, trackTagsCsv FROM custom_categories ORDER BY id").use { c ->
            c.moveToFirst()
            assertEquals("CAT_X", c.getString(0)); assertEquals("SECURITY", c.getString(1))
            c.moveToNext()
            assertEquals("ROUTING_L3", c.getString(0)); assertEquals("", c.getString(1))
        }
    }

    @Test
    fun migrate11To12_addsLessonSections() {
        helper.createDatabase(DB12, 11).use { db ->
            db.execSQL(
                "INSERT INTO custom_articles (id, categoryId, topicId, sectionName, title, summary, cliSnippet, keyPointsJson, sourcesJson, sourceLabel, anatomyJson, isDeleted) " +
                    "VALUES ('a1', 'c', 't', 'THEORY_NETWORK', 'T', 'S', '', '[]', '[]', 'AI', '', 0)"
            )
        }
        val migrated = helper.runMigrationsAndValidate(DB12, 12, true, NetOpsDatabase.MIGRATION_11_12)
        migrated.query("SELECT sectionsJson FROM custom_articles WHERE id = 'a1'").use { c ->
            c.moveToFirst(); assertEquals("", c.getString(0))
        }
    }

    @Test
    fun migrate12To13_addsStepKeyAndCourseProgress() {
        helper.createDatabase(DB13, 12).close()
        val migrated = helper.runMigrationsAndValidate(DB13, 13, true, NetOpsDatabase.MIGRATION_12_13)
        migrated.query("SELECT COUNT(*) FROM lesson_progress").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migrate13To14_seedsReviewStreak() {
        helper.createDatabase(DB14, 13).use { db ->
            listOf("('a', 'd', 9, 7, 1, 5, 0)", "('b', 'd', 3, 1, 1, 5, 1)", "('c', 'd', 4, 3, 0, 5, 0)").forEach {
                db.execSQL("INSERT INTO question_progress (questionId, domainName, attempts, correctCount, lastResultCorrect, nextReviewAtMillis, isBookmarked) VALUES $it")
            }
        }
        val migrated = helper.runMigrationsAndValidate(DB14, 14, true, NetOpsDatabase.MIGRATION_13_14)
        migrated.query("SELECT correctStreak, attempts, isBookmarked FROM question_progress ORDER BY questionId").use { c ->
            c.moveToNext(); assertEquals(2, c.getInt(0)); assertEquals(9, c.getInt(1))
            c.moveToNext(); assertEquals(1, c.getInt(0)); assertEquals(1, c.getInt(2))
            c.moveToNext(); assertEquals(0, c.getInt(0))
        }
    }

    @Test
    fun migrate14To15_addsCareerGames() {
        helper.createDatabase(DB15, 14).close()
        val migrated = helper.runMigrationsAndValidate(DB15, 15, true, NetOpsDatabase.MIGRATION_14_15)
        migrated.query("SELECT COUNT(*) FROM career_games").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migrate15To16_addsSkillEvidence() {
        helper.createDatabase(DB16, 15).close()
        val migrated = helper.runMigrationsAndValidate(DB16, 16, true, NetOpsDatabase.MIGRATION_15_16)
        migrated.query("SELECT COUNT(*) FROM skill_evidence").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migrate16To17_addsAiCalls() {
        helper.createDatabase(DB17, 16).close()
        val migrated = helper.runMigrationsAndValidate(DB17, 17, true, NetOpsDatabase.MIGRATION_16_17)
        migrated.query("SELECT COUNT(*) FROM ai_calls").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migrate17To18_addsArchiveAndRatings() {
        helper.createDatabase(DB18, 17).close()
        val migrated = helper.runMigrationsAndValidate(DB18, 18, true, NetOpsDatabase.MIGRATION_17_18)
        listOf("ai_archive", "ai_ratings", "ai_results").forEach { table ->
            migrated.query("SELECT COUNT(*) FROM $table").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        }
    }

    @Test
    fun migrate18To19_addsCharactersToAiCalls() {
        helper.createDatabase(DB19, 18).close()
        val migrated = helper.runMigrationsAndValidate(DB19, 19, true, NetOpsDatabase.MIGRATION_18_19)
        migrated.query("SELECT COALESCE(SUM(characters), 0) FROM ai_calls").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migrate19To20_keepsLessonProgressAndAddsSkips() {
        helper.createDatabase(DB20, 19).apply {
            execSQL("INSERT INTO lesson_progress (stepKey, topicId, isRead, isPassed, bestCorrect, bestTotal, updatedAtMillis) VALUES ('a#0', 't', 1, 1, 2, 3, 5)")
            close()
        }
        val migrated = helper.runMigrationsAndValidate(DB20, 20, true, NetOpsDatabase.MIGRATION_19_20)
        migrated.query("SELECT isPassed, isSkipped, skipXp FROM lesson_progress").use { c ->
            c.moveToFirst()
            assertEquals(listOf(1, 0, 0), listOf(c.getInt(0), c.getInt(1), c.getInt(2)))
        }
    }

    @Test
    fun migrate20To21_addsTheProviderGame() {
        helper.createDatabase(DB21, 20).close()
        val migrated = helper.runMigrationsAndValidate(DB21, 21, true, NetOpsDatabase.MIGRATION_20_21)
        migrated.query("SELECT COUNT(*) FROM provider_games").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migrate21To22_bringsTheNewGameInPlaceOfTheTwoOldOnes() {
        helper.createDatabase(DB22, 21).close()
        val migrated = helper.runMigrationsAndValidate(DB22, 22, true, NetOpsDatabase.MIGRATION_21_22)
        migrated.query("SELECT COUNT(*) FROM firm_games").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    private companion object {
        const val DB22 = "migration-test-22.db"
        const val DB21 = "migration-test-21.db"
        const val DB20 = "migration-test-20.db"
        const val DB19 = "migration-test-19.db"
        const val DB18 = "migration-test-18.db"
        const val DB17 = "migration-test-17.db"
        const val DB16 = "migration-test-16.db"
        const val DB15 = "migration-test-15.db"
        const val DB14 = "migration-test-14.db"
        const val DB13 = "migration-test-13.db"
        const val DB12 = "migration-test-12.db"
        const val DB11 = "migration-test-11.db"
        const val DB10 = "migration-test-10.db"
        const val DB9 = "migration-test-9.db"
        const val DB = "migration-test.db"
    }
}
