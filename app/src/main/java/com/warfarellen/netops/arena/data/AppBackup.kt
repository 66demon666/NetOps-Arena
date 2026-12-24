package com.warfarellen.netops.arena.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.data.local.TopologyLayoutStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The chosen file is not a backup of this app, or it is damaged. */
class InvalidBackupException(cause: Throwable? = null) : Exception("Not a valid backup", cause)

/** The backup was made by a newer version of the app than this one. */
class NewerBackupException : Exception("Backup was made by a newer version")

/**
 * Saves everything the user has (progress, own and AI-made content, settings) to one file and loads it back.
 * The file is a zip with the database itself, the settings and the places of topology nodes as JSON, so a backup from an older version goes
 * through the regular Room migrations. The API key is never written to it.
 */
class AppBackup(
    private val context: Context,
    private val db: NetOpsDatabase,
    private val settings: AiConfigStore,
    private val layouts: TopologyLayoutStore = TopologyLayoutStore.shared(context)
) {

    suspend fun export(out: OutputStream) = withContext(Dispatchers.IO) {
        inTempDir { dir ->
            val copies = copyDatabase(dir)
            val settingsJson = settings.exportSettings()
            ZipOutputStream(out).use { zip ->
                copies.forEach { file ->
                    zip.putNextEntry(ZipEntry(file.name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry(SETTINGS))
                zip.write(settingsJson.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(TOPOLOGY))
                zip.write(layouts.export().toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }

    /**
     * Replaces all data in the app with the backup. Nothing is changed when the file is unusable. The caller must
     * restart the app afterwards: screens keep some of the old state in memory.
     */
    suspend fun import(input: InputStream) = withContext(Dispatchers.IO + NonCancellable) {
        inTempDir { dir ->
            unpack(input, dir)
            val dbFile = File(dir, DB)
            val settingsFile = File(dir, SETTINGS)
            if (!dbFile.exists() || !settingsFile.exists()) throw InvalidBackupException()
            val settingsJson = settingsFile.readText()
            invalidOnError { JSONObject(settingsJson) }
            // Copies made before the layouts were added do not have it; the current ones then stay.
            val applyLayouts = File(dir, TOPOLOGY).takeIf { it.exists() }?.let { invalidOnError { layouts.prepareImport(it.readText()) } }
            checkDatabase(dbFile)

            val source = NetOpsDatabase.open(context, dbFile.absolutePath)
            try {
                val from = invalidOnError { source.openHelper.writableDatabase }
                db.withTransaction {
                    copyTables(from, db.openHelper.writableDatabase)
                    // Inside the transaction: if the settings cannot be stored, the old data comes back too.
                    importSettings(settingsJson)
                }
            } finally {
                source.close()
            }
            applyLayouts?.invoke()
            context.getSharedPreferences("netops_ui", Context.MODE_PRIVATE).edit().putBoolean("welcome_seen", true).commit()
        }
    }

    private suspend fun importSettings(json: String) = try {
        settings.importSettings(json)
    } catch (e: IllegalArgumentException) {
        throw InvalidBackupException(e)
    } catch (e: ClassCastException) {
        throw InvalidBackupException(e)
    }

    /** Copies the file and its write-ahead log while a write lock keeps both unchanged. */
    private fun copyDatabase(dir: File): List<File> {
        val live = db.openHelper.writableDatabase
        live.beginTransactionNonExclusive()
        try {
            val path = checkNotNull(live.path)
            return listOf("" to DB, "-wal" to DB_WAL).mapNotNull { (suffix, name) ->
                File(path + suffix).takeIf { it.exists() }?.copyTo(File(dir, name))
            }
        } finally {
            live.endTransaction()
        }
    }

    private fun unpack(input: InputStream, dir: File) = invalidOnError {
        ZipInputStream(input).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                // Only the known names are written, so an entry can never point outside the directory.
                if (entry.name in ENTRIES) File(dir, entry.name).outputStream().use { zip.copyTo(it) }
            }
        }
    }

    private fun checkDatabase(file: File) {
        val version = invalidOnError {
            // The default error handler deletes a damaged file, and Room would then open an empty database.
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE) { }.use { raw ->
                val ok = raw.rawQuery("PRAGMA quick_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
                val tables = raw.rawQuery(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN ('engineer_profile', 'question_progress')", null
                ).use { it.moveToFirst(); it.getInt(0) }
                if (!ok || tables != 2 || raw.version < 1) throw InvalidBackupException()
                raw.version
            }
        }
        if (version > NetOpsDatabase.VERSION) throw NewerBackupException()
    }

    private fun copyTables(from: SupportSQLiteDatabase, to: SupportSQLiteDatabase) {
        val tables = to.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite\\_%' ESCAPE '\\' " +
                "AND name NOT IN ('room_master_table', 'android_metadata')"
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        tables.forEach { table ->
            to.delete(table, null, null)
            from.query("SELECT * FROM `$table`").use { c ->
                while (c.moveToNext()) to.insert(table, SQLiteDatabase.CONFLICT_ABORT, c.rowValues())
            }
        }
    }

    private fun Cursor.rowValues() = ContentValues(columnCount).also { row ->
        for (i in 0 until columnCount) {
            val name = getColumnName(i)
            when (getType(i)) {
                Cursor.FIELD_TYPE_NULL -> row.putNull(name)
                Cursor.FIELD_TYPE_INTEGER -> row.put(name, getLong(i))
                Cursor.FIELD_TYPE_FLOAT -> row.put(name, getDouble(i))
                Cursor.FIELD_TYPE_BLOB -> row.put(name, getBlob(i))
                else -> row.put(name, getString(i))
            }
        }
    }

    private inline fun <T> invalidOnError(block: () -> T): T = try {
        block()
    } catch (e: InvalidBackupException) {
        throw e
    } catch (e: Exception) {
        throw InvalidBackupException(e)
    }

    private suspend fun <T> inTempDir(block: suspend (File) -> T): T {
        val dir = File(context.cacheDir, "backup_${System.nanoTime()}").apply { mkdirs() }
        try {
            return block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private companion object {
        const val DB = "netops_arena.db"
        const val DB_WAL = "netops_arena.db-wal"
        const val SETTINGS = "settings.json"
        const val TOPOLOGY = "topology.json"
        val ENTRIES = setOf(DB, DB_WAL, SETTINGS, TOPOLOGY)
    }
}
