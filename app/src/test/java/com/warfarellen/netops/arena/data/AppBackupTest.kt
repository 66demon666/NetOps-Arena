package com.warfarellen.netops.arena.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.data.ai.SecretBox
import com.warfarellen.netops.arena.data.ai.SecretCipher
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppBackupTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), NetOpsDatabase::class.java)

    private object PlainCipher : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val store = AiConfigStore(ctx, SecretBox(PlainCipher))
    private lateinit var old: NetOpsDatabase
    private lateinit var new: NetOpsDatabase

    @Before
    fun setUp() {
        old = NetOpsDatabase.open(ctx, "backup_old.db")
        new = NetOpsDatabase.open(ctx, "backup_new.db")
    }

    @After
    fun tearDown() {
        old.close()
        new.close()
        runBlocking { store.importSettings("{}"); store.saveConfig(AiConfig()) }
    }

    private fun NetOpsDatabase.tables(): List<String> = openHelper.writableDatabase.query(
        "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite%' AND name NOT IN ('room_master_table','android_metadata') ORDER BY name"
    ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** One row in every table, whatever its columns are, so a table added later is covered too. */
    private fun NetOpsDatabase.fill(text: String) {
        val w = openHelper.writableDatabase
        tables().forEach { t ->
            val cols = w.query("PRAGMA table_info(`$t`)").use { c -> buildList { while (c.moveToNext()) add(c.getString(1) to c.getString(2)) } }
            w.execSQL(
                "INSERT OR REPLACE INTO `$t` (${cols.joinToString { "`${it.first}`" }}) VALUES (${cols.joinToString { "?" }})",
                cols.map<Pair<String, String>, Any> { (name, type) -> if (type == "TEXT") "$text $name" else 1 }.toTypedArray()
            )
        }
    }

    private fun NetOpsDatabase.dump(): Map<String, List<List<String?>>> = tables().associateWith { t ->
        openHelper.writableDatabase.query("SELECT * FROM `$t`").use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }
    }

    private fun export(db: NetOpsDatabase): ByteArray =
        ByteArrayOutputStream().also { runBlocking { AppBackup(ctx, db, store).export(it) } }.toByteArray()

    private fun import(db: NetOpsDatabase, bytes: ByteArray) =
        runBlocking { AppBackup(ctx, db, store).import(ByteArrayInputStream(bytes)) }

    private fun entries(zip: ByteArray): Map<String, ByteArray> = ZipInputStream(ByteArrayInputStream(zip)).use { z ->
        generateSequence { z.nextEntry }.associate { it.name to z.readBytes() }
    }

    private fun zip(entries: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> entries.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    @Test
    fun `every table and setting comes back and replaces what was there`() {
        old.fill("Старое 'и' \"кавычки\"")
        runBlocking {
            store.setAboutMe("Обо мне")
            store.setDarkTheme(false)
            store.writeCache("chat", "[история]")
        }
        val before = old.dump()
        assertTrue(before.size >= 13 && before.values.all { it.size == 1 })
        val file = export(old)

        new.fill("Другое")
        runBlocking { store.setAboutMe("x"); store.setDarkTheme(true); store.writeCache("chat", ""); store.writeCache("extra", "y") }
        import(new, file)

        assertEquals(before, new.dump())
        runBlocking {
            assertEquals("Обо мне", store.aboutMeFlow.first())
            assertFalse(store.appearanceFlow.first().isDarkTheme)
            assertEquals("[история]", store.readCache("chat"))
            assertEquals("", store.readCache("extra"))
        }
    }

    @Test
    fun `the API key is not in the file and is not sent to another address`() {
        fun key() = runBlocking { store.configFlow.first().apiKey }
        runBlocking { store.saveConfig(AiConfig(AiProvider.OPENAI_COMPATIBLE, "sk-secret", "m", "https://a.example/v1")) }
        val file = export(old)
        assertTrue(entries(file).values.none { String(it, Charsets.ISO_8859_1).contains("sk-secret") })

        import(new, file)
        assertEquals("same address keeps the entered key", "sk-secret", key())

        runBlocking { store.saveConfig(AiConfig(AiProvider.OPENAI_COMPATIBLE, "sk-other", "m", "https://b.example/v1")) }
        import(new, file)
        assertEquals("", key())
    }

    @Test
    fun `an unusable file changes nothing`() {
        new.fill("Моё")
        val before = new.dump()
        val good = entries(export(old))
        val dbName = "netops_arena.db"
        val bad = listOf(
            "text".toByteArray(),
            zip(good - dbName),
            zip(good - "settings.json"),
            zip(mapOf(dbName to "not a database, just some text".toByteArray(), "settings.json" to "{}".toByteArray())),
            zip(good + ("settings.json" to "oops".toByteArray()))
        )
        bad.forEach { bytes -> assertThrows(InvalidBackupException::class.java) { import(new, bytes) } }

        val newer = File(ctx.cacheDir, "newer.db").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(newer, null).use {
            it.execSQL("CREATE TABLE engineer_profile (id INTEGER)")
            it.execSQL("CREATE TABLE question_progress (id INTEGER)")
            it.version = NetOpsDatabase.VERSION + 1
        }
        assertThrows(NewerBackupException::class.java) {
            import(new, zip(mapOf(dbName to newer.readBytes(), "settings.json" to "{}".toByteArray())))
        }
        assertEquals(before, new.dump())
    }

    @Test
    fun `a backup from an older version goes through the migrations`() {
        val path = ctx.getDatabasePath("backup_v13.db")
        helper.createDatabase("backup_v13.db", 13).use {
            it.execSQL(
                "INSERT INTO question_progress (questionId, domainName, attempts, correctCount, lastResultCorrect, nextReviewAtMillis, isBookmarked) " +
                    "VALUES ('q1', 'ROUTING_L3', 5, 5, 1, 0, 0)"
            )
        }
        import(new, zip(mapOf("netops_arena.db" to path.readBytes(), "settings.json" to "{}".toByteArray())))
        new.openHelper.writableDatabase.query("SELECT questionId, correctStreak FROM question_progress").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("q1", c.getString(0))
            assertEquals(2, c.getInt(1))
        }
    }
}
