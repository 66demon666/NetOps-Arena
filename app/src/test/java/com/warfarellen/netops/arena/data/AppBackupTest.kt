package com.warfarellen.netops.arena.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.data.ai.AiPrompt
import com.warfarellen.netops.arena.data.ai.AiPromptEdits
import com.warfarellen.netops.arena.data.ai.AiReasoning
import com.warfarellen.netops.arena.data.ai.ReasoningEffort
import com.warfarellen.netops.arena.data.ai.SecretBox
import com.warfarellen.netops.arena.data.ai.SecretCipher
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.data.local.TopologyLayoutStore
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
        runBlocking { store.importSettings("{}"); store.configFlow.first().models.list.forEach { store.deleteModel(it.id) } }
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

    private fun config() = runBlocking { store.configFlow.first() }

    private fun model(id: String, key: String, host: String) = AiModel(id, AiProvider.OPENAI_COMPATIBLE, key, "m-$id", "https://$host/v1")

    @Test
    fun `API keys are not in the file and are not sent to another address`() {
        runBlocking {
            store.saveModel(model("a", "sk-secret-a", "a.example"))
            store.saveModel(model("b", "sk-secret-b", "b.example").copy(reasoning = AiReasoning(true, ReasoningEffort.HIGH)))
            store.setModelFor(AiActivity.LESSON, "b")
            store.setDefaultModel("a")
        }
        val file = export(old)
        assertTrue(entries(file).values.none { String(it, Charsets.ISO_8859_1).contains("sk-secret") })

        import(new, file)
        assertEquals("same addresses keep the entered keys", listOf("sk-secret-a", "sk-secret-b"), config().models.list.map { it.apiKey })

        runBlocking {
            store.deleteModel("a")
            store.saveModel(model("b", "sk-other", "c.example"))
        }
        import(new, file)
        val models = config().models
        assertEquals(listOf("m-a", "m-b"), models.list.map { it.modelName })
        assertEquals(listOf("", ""), models.list.map { it.apiKey })
        assertEquals(ReasoningEffort.HIGH, models.list[1].reasoning.effort)
        assertEquals("b", models.byActivity[AiActivity.LESSON])
        assertEquals("a", models.defaultId)
    }

    @Test
    fun `edited prompts are in force once the settings are read, and move with the backup`() {
        val prompt = AiPrompt.LIE_DISPUTE
        runBlocking { store.setPrompt(prompt, "Mine {{topic}}") }
        assertEquals("Mine {{topic}}", config().prompts[prompt]?.text)
        assertEquals("Mine NAT", prompt.text("topic" to "NAT", "statement" to "", "objection" to ""))
        val file = export(old)
        runBlocking { store.resetPrompts() }
        assertEquals(AiPromptEdits(), config().prompts)
        assertEquals(AiPromptEdits(), AiPromptEdits.current)
        import(new, file)
        assertEquals("Mine {{topic}}", config().prompts[prompt]?.text)
    }

    @Test
    fun `a file cannot bring its own key`() {
        import(new, zip(entries(export(old)) + ("settings.json" to
            """{"ai_provider":"GEMINI","ai_api_key":"theirs","ai_api_key_main":"theirs","ai_model_name":"x"}""".toByteArray())))
        assertEquals("x", config().modelName)
        assertEquals("", config().apiKey)
    }

    @Test
    fun `the connection saved by an older version becomes the first model`() {
        runBlocking { store.saveModel(model("tmp", "sk-old", "a.example")) }
        // Settings of the old version: a copy made by it, loaded where the key for that address is known.
        import(new, zip(entries(export(old)) + ("settings.json" to
            """{"ai_provider":"OPENAI_COMPATIBLE","ai_model_name":"gpt-x","ai_base_url":"https://a.example/v1","ai_reasoning":"ON:HIGH","ai_depth":"QUIZ=DEEP"}""".toByteArray())))
        val c = config()
        assertEquals(listOf("gpt-x", "sk-old", "https://a.example/v1"), listOf(c.modelName, c.apiKey, c.baseUrl))
        assertEquals(ReasoningEffort.HIGH, c.reasoning.effort)
        assertEquals(1, c.models.list.size)
        assertEquals(AiDepth.DEEP, c.depthFor(AiActivity.QUIZ))
    }

    /** The real upgrade path: the old key is already on the phone, and nothing has to be entered again. */
    @Test
    @Suppress("UNCHECKED_CAST")
    fun `the key saved by an older version still works after the update and later changes`() {
        val data = Class.forName("com.warfarellen.netops.arena.data.ai.AiConfigStoreKt")
            .getDeclaredMethod("getAiDataStore", Context::class.java).apply { isAccessible = true }
            .invoke(null, ctx) as DataStore<Preferences>
        runBlocking {
            data.edit {
                it.clear()
                it[stringPreferencesKey("ai_provider")] = "GEMINI"
                it[stringPreferencesKey("ai_api_key")] = SecretBox(PlainCipher).seal("sk-phone")
                it[stringPreferencesKey("ai_model_name")] = "gemini-x"
            }
        }
        assertEquals(listOf("sk-phone", "gemini-x"), config().let { listOf(it.apiKey, it.modelName) })
        runBlocking { store.saveModel(model("b", "k2", "b.example")) }
        assertEquals(listOf("sk-phone", "gemini-x"), config().let { listOf(it.apiKey, it.modelName) })
        assertEquals(listOf("sk-phone", "k2"), config().models.list.map { it.apiKey })
    }

    @Test
    fun `an unusable file changes nothing`() {
        new.fill("Моё")
        val before = new.dump()
        runBlocking { store.setAboutMe("Моё") }
        val good = entries(export(old))
        val dbName = "netops_arena.db"
        val bad = listOf(
            "text".toByteArray(),
            zip(good - dbName),
            zip(good - "settings.json"),
            zip(mapOf(dbName to "not a database, just some text".toByteArray(), "settings.json" to "{}".toByteArray())),
            zip(good + ("settings.json" to "oops".toByteArray())),
            // These are found only while the settings are being stored, after the tables were replaced.
            zip(good + ("settings.json" to """{"profile_about_me":42}""".toByteArray())),
            zip(good + ("settings.json" to """{"ai_models":true}""".toByteArray())),
            zip(good + ("topology.json" to """{"layouts":[{}]}""".toByteArray()))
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
        assertEquals("Моё", runBlocking { store.aboutMeFlow.first() })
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

    private fun layouts(name: String) = TopologyLayoutStore(ctx.getSharedPreferences(name, Context.MODE_PRIVATE))

    @Test
    fun `places of nodes and the scheme of the studio come back`() {
        val from = layouts("from").apply { save("t1", mapOf("n" to (0.25f to 0.5f))); studioDraft = "{\"a\":1}" }
        val file = ByteArrayOutputStream().also { runBlocking { AppBackup(ctx, old, store, from).export(it) } }.toByteArray()
        val to = layouts("to").apply { save("other", mapOf("n" to (0f to 0f))) }
        fun load(bytes: ByteArray) = runBlocking { AppBackup(ctx, new, store, to).import(ByteArrayInputStream(bytes)) }

        load(file)
        listOf(to, layouts("to")).forEach {
            assertEquals(mapOf("n" to (0.25f to 0.5f)), it.positions("t1"))
            assertTrue(it.positions("other").isEmpty())
            assertEquals("{\"a\":1}", it.studioDraft)
        }
        // A copy made before the layouts were added.
        load(zip(entries(file) - "topology.json"))
        assertEquals(1, to.positions("t1").size)
    }
}
