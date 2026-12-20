package com.example.data.local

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

    private companion object {
        const val DB = "migration-test.db"
    }
}
