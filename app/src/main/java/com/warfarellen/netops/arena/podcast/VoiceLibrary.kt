package com.warfarellen.netops.arena.podcast

import android.content.Context
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiRun
import com.warfarellen.netops.arena.data.ai.QuotaWait
import com.warfarellen.netops.arena.data.ai.voice.DriveAccess
import com.warfarellen.netops.arena.data.ai.voice.DriveClient
import com.warfarellen.netops.arena.data.ai.voice.DriveErrorKind
import com.warfarellen.netops.arena.data.ai.voice.DriveException
import com.warfarellen.netops.arena.data.ai.voice.StatedLimit
import com.warfarellen.netops.arena.data.ai.voice.VoiceApi
import com.warfarellen.netops.arena.data.ai.voice.VoiceClient
import com.warfarellen.netops.arena.data.ai.voice.VoiceModel
import com.warfarellen.netops.arena.data.ai.voice.VoiceSettings
import com.warfarellen.netops.arena.data.ai.voice.VoiceStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One piece of theory read by a neural voice. It may be on the phone, on Google Drive or in both places. */
data class Recording(
    /** Depends on the text and on the voice, see [VoiceClient.keyOf]. */
    val key: String,
    /** [PodcastEpisode.key]: the pieces of one lesson belong together. */
    val episode: String,
    val topicTitle: String,
    val title: String,
    val part: Int,
    /** The voice and the model, for the player. */
    val voice: String,
    val bytes: Long,
    val durationMs: Long,
    val usedAtMillis: Long,
    /** The name in the folder of recordings; null: not on the phone. */
    val file: String?,
    val driveId: String?
) {
    internal fun note(): JSONObject = JSONObject().put("episode", episode).put("topic", topicTitle).put("title", title).put("part", part)
        .put("voice", voice).put("ms", durationMs).put("name", file ?: "")

    internal fun encode(): JSONObject =
        note().put("key", key).put("bytes", bytes).put("used", usedAtMillis).put("file", file ?: "").put("drive", driveId ?: "")

    internal companion object {
        fun decode(o: JSONObject): Recording? {
            val file = o.optString("file").ifBlank { null }
            val drive = o.optString("drive").ifBlank { null }
            if (o.optString("key").isBlank() || (file == null && drive == null)) return null
            return Recording(
                o.getString("key"), o.optString("episode"), o.optString("topic"), o.optString("title"), o.optInt("part"), o.optString("voice"),
                o.optLong("bytes"), o.optLong("ms"), o.optLong("used"), file, drive
            )
        }
    }
}

/** What the page with recordings says about Google Drive. */
data class DriveState(val isBusy: Boolean = false, /** How many recordings are not on Drive yet. */ val waiting: Int = 0, val error: DriveErrorKind? = null)

/** A limit a service named when it refused, and when that was. */
data class LimitNotice(val limits: List<StatedLimit>, val atMillis: Long)

/**
 * Recordings made by neural voices: gives the player a file for a piece of text, asking the service only when there is
 * none yet. One per process, because playing outlives the screens.
 */
class VoiceLibrary internal constructor(
    private val dir: File,
    private val store: AiConfigStore,
    val client: VoiceClient,
    val drive: DriveClient,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val now: () -> Long = System::currentTimeMillis
) {
    private val lock = Mutex()
    /** One request at a time: free plans count them by the minute, and the player needs the nearest piece first. */
    private val oneAtATime = Mutex()
    private val running = HashMap<String, Deferred<Result<File>>>()
    private var isLoaded = false

    private val recordingsFlow = MutableStateFlow<List<Recording>>(emptyList())
    val recordings: StateFlow<List<Recording>> = recordingsFlow

    private val driveFlow = MutableStateFlow(DriveState())
    val driveState: StateFlow<DriveState> = driveFlow

    /** Seconds to wait until the service accepts requests again; 0 = it does. */
    val quotaWait = MutableStateFlow(0)

    private val limitsFlow = MutableStateFlow<Map<String, LimitNotice>>(emptyMap())
    /** By [limitKey]. Services name their limits only when they refuse. */
    val limits: StateFlow<Map<String, LimitNotice>> = limitsFlow

    private var uploading: Job? = null

    val settings = store.voiceFlow

    /** Reads the list of recordings; everything else here does it by itself. */
    suspend fun load() = edit { it }

    /** The file with piece [part] of [episode] read by [voice]: from the phone, from Drive or made now. */
    suspend fun file(episode: PodcastEpisode, part: Int, voice: VoiceModel): Result<File> = start(episode, part, voice).await()

    /** Whether the piece can be played without asking the service. */
    suspend fun has(episode: PodcastEpisode, part: Int, voice: VoiceModel): Boolean {
        load()
        val key = VoiceClient.keyOf(voice, episode.voiceParts[part])
        return recordingsFlow.value.any { it.key == key && it.file != null }
    }

    /** Makes a piece ready before it is needed. */
    fun prepare(episode: PodcastEpisode, part: Int, voice: VoiceModel) {
        if (part in episode.voiceParts.indices) scope.launch { start(episode, part, voice) }
    }

    /** Work that has begun is paid for, so it goes on in the scope of the library even if nobody waits for it. */
    private suspend fun start(episode: PodcastEpisode, part: Int, voice: VoiceModel): Deferred<Result<File>> {
        val text = episode.voiceParts[part]
        val key = VoiceClient.keyOf(voice, text)
        return lock.withLock {
            running[key]?.takeIf { it.isActive } ?: scope.async(Dispatchers.IO) {
                try {
                    Result.success(onPhone(key) ?: fromDrive(key) ?: make(episode, part, voice, text, key))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }.also { running.values.removeAll { d -> d.isCompleted }; running[key] = it }
        }
    }

    private suspend fun onPhone(key: String): File? {
        load()
        val file = recordingsFlow.value.firstOrNull { it.key == key }?.file?.let { File(dir, it) } ?: return null
        if (!file.exists()) {
            forgetFile(key)
            return null
        }
        edit { list -> list.map { if (it.key == key) it.copy(usedAtMillis = now()) else it } }
        return file
    }

    private suspend fun forgetFile(key: String) = edit { list -> list.mapNotNull { r -> if (r.key != key) r else r.copy(file = null).takeIf { it.driveId != null } } }

    private suspend fun fromDrive(key: String): File? {
        val recording = recordingsFlow.value.firstOrNull { it.key == key && it.driveId != null } ?: return null
        val access = access() ?: return null
        val bytes = try {
            drive.download(access, checkNotNull(recording.driveId))
        } catch (e: DriveException) {
            // Without a network the voice cannot be asked either, and otherwise a new recording costs little.
            driveFlow.update { it.copy(error = e.kind) }
            return null
        }
        val file = File(dir, "$key.${extensionOf(bytes)}")
        withContext(Dispatchers.IO) { dir.mkdirs(); file.writeBytes(bytes) }
        edit { list -> trimmed(list.map { if (it.key == key) it.copy(file = file.name, bytes = bytes.size.toLong(), usedAtMillis = now()) else it }, key) }
        return file
    }

    private fun extensionOf(bytes: ByteArray): String = when {
        bytes.size > 8 && String(bytes, 4, 4, Charsets.US_ASCII) == "ftyp" -> "m4a"
        bytes.size > 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" -> "wav"
        bytes.size > 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "OggS" -> "ogg"
        else -> "mp3"
    }

    private suspend fun make(episode: PodcastEpisode, part: Int, voice: VoiceModel, text: String, key: String): File = oneAtATime.withLock {
        // Voices of Yandex know only Russian letters well; the others read English words by themselves.
        val asked = if (voice.api == VoiceApi.YANDEX) SpeechText.spoken(text) else text
        val quota = QuotaWait(onWait = { quotaWait.value = it }, onRefused = { noteLimit(voice, it) })
        val run = AiRun("voice-${episode.key}-${voice.id}-${now() / RUN_WINDOW_MS}", episode.title)
        val audio = withContext(quota + run) { client.read(voice, asked) }.getOrElse { throw it }
        dir.mkdirs()
        val packed = AudioPacker.pack(audio, dir, key)
        val recording = Recording(
            key, episode.key, episode.topicTitle, episode.title, part, voice.title, packed.file.length(), packed.durationMs, now(), packed.file.name, null
        )
        edit { list -> trimmed(list.filter { it.key != key } + recording, key) }
        syncSoon()
        packed.file
    }

    private fun noteLimit(voice: VoiceModel, body: String) {
        val stated = StatedLimit.of(body).ifEmpty { return }
        limitsFlow.update { it + (limitKey(voice) to LimitNotice(stated, now())) }
        scope.launch { store.writeCache(LIMITS, encodeLimits(limitsFlow.value)) }
    }

    /** Leaves out the recordings that were not heard for longest when there are too many; the ones on Drive stay in the list. */
    private suspend fun trimmed(list: List<Recording>, keep: String?): List<Recording> {
        val limit = store.voiceFlow.first().limitMb * 1024L * 1024L
        if (limit == 0L) return list
        var extra = list.filter { it.file != null }.sumOf { it.bytes } - limit
        val out = LinkedHashMap(list.associateBy { it.key })
        for (r in list.filter { it.file != null && it.key != keep }.sortedBy { it.usedAtMillis }) {
            if (extra <= 0) break
            File(dir, checkNotNull(r.file)).delete()
            if (r.driveId != null) out[r.key] = r.copy(file = null) else out.remove(r.key)
            extra -= r.bytes
        }
        return out.values.toList()
    }

    /** Applies a new limit at once. */
    suspend fun setLimit(mb: Int) {
        store.editVoice { it.copy(limitMb = mb) }
        edit { trimmed(it, null) }
    }

    /** Removes recordings everywhere. The ones Drive did not let go stay in the list, so that they can be deleted later. */
    suspend fun delete(keys: Set<String>) {
        val access = access()
        val gone = mutableSetOf<String>()
        recordingsFlow.value.filter { it.key in keys }.forEach { r ->
            r.file?.let { File(dir, it).delete() }
            if (r.driveId == null) gone += r.key
            else if (access != null) {
                try {
                    drive.delete(access, r.driveId)
                    gone += r.key
                } catch (e: DriveException) {
                    driveFlow.update { it.copy(error = e.kind) }
                }
            }
        }
        edit { list -> list.filter { it.key !in gone }.map { if (it.key in keys) it.copy(file = null) else it } }
    }

    /** A file the player could not play is of no use. */
    suspend fun discard(file: File) {
        val key = recordingsFlow.value.firstOrNull { it.file == file.name }?.key ?: return
        file.delete()
        edit { list -> list.filter { it.key != key } }
    }

    private suspend fun access(): DriveAccess? = store.voiceFlow.first().drive?.takeIf { it.isSignedIn }

    /** Sends what is not on Drive yet, if the player keeps recordings there. */
    fun syncSoon() {
        if (uploading?.isActive == true) return
        uploading = scope.launch {
            delay(SYNC_DELAY_MS)
            sync(isFull = false)
        }
    }

    /** [isFull]: also finds recordings made on another phone or before the app was installed again. */
    suspend fun sync(isFull: Boolean) {
        load()
        val settings = store.voiceFlow.first()
        val access = settings.drive?.takeIf { it.isSignedIn } ?: return
        driveFlow.update { it.copy(isBusy = true, error = null) }
        try {
            if (isFull) {
                val remote = drive.files(access).associateBy { it.key }
                edit { list ->
                    val known = list.mapNotNull { r ->
                        val file = remote[r.key]
                        r.copy(driveId = file?.id).takeIf { it.file != null || it.driveId != null }
                    }
                    known + remote.values.filter { f -> list.none { it.key == f.key } }.mapNotNull { f ->
                        val note = runCatching { JSONObject(f.note) }.getOrElse { JSONObject() }
                        Recording.decode(note.put("key", f.key).put("bytes", f.size).put("used", 0L).put("file", "").put("drive", f.id))
                    }
                }
            }
            if (settings.storage != VoiceStorage.DRIVE) return
            while (true) {
                val next = recordingsFlow.value.firstOrNull { it.driveId == null && it.file != null } ?: break
                driveFlow.update { it.copy(waiting = recordingsFlow.value.count { r -> r.driveId == null }) }
                val file = File(dir, checkNotNull(next.file))
                if (!file.exists()) {
                    forgetFile(next.key)
                    continue
                }
                val id = drive.upload(access, file, "${next.topicTitle} - ${next.title} (${next.part + 1}).${file.extension}", next.key, next.note().toString())
                edit { list -> list.map { if (it.key == next.key) it.copy(driveId = id) else it } }
            }
        } catch (e: DriveException) {
            driveFlow.update { it.copy(error = e.kind) }
        } finally {
            driveFlow.update { it.copy(isBusy = false, waiting = recordingsFlow.value.count { r -> r.driveId == null }) }
        }
    }

    /** The recordings on Drive stay there; the app no longer knows about the ones that are not on the phone. */
    suspend fun signOut() {
        store.saveDrive(null)
        store.editVoice { it.copy(storage = VoiceStorage.PHONE) }
        edit { list -> list.filter { it.file != null }.map { it.copy(driveId = null) } }
        driveFlow.value = DriveState()
    }

    private suspend fun edit(change: suspend (List<Recording>) -> List<Recording>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val before = if (isLoaded) recordingsFlow.value else read()
            val after = change(before)
            if (after != before) write(after)
            recordingsFlow.value = after
            isLoaded = true
        }
    }

    private suspend fun read(): List<Recording> {
        limitsFlow.value = decodeLimits(store.readCache(LIMITS))
        val list = runCatching { JSONArray(File(dir, INDEX).readText()) }.getOrNull() ?: return emptyList()
        val recordings = (0 until list.length()).mapNotNull { list.optJSONObject(it)?.let(Recording::decode) }
        // Files of a run that was killed before it wrote the list.
        val known = recordings.mapNotNull { it.file }.toSet() + INDEX
        dir.listFiles()?.filter { it.name !in known }?.forEach { it.delete() }
        return recordings
    }

    /** The old list stays whole if the app is killed while the new one is being written. */
    private fun write(list: List<Recording>) {
        dir.mkdirs()
        val next = File(dir, "$INDEX.new")
        next.writeText(JSONArray().also { out -> list.forEach { out.put(it.encode()) } }.toString())
        next.renameTo(File(dir, INDEX))
    }

    companion object {
        private const val INDEX = "index.json"
        private const val LIMITS = "voice_limits"
        private const val SYNC_DELAY_MS = 2_000L
        /** Pieces of one lesson made within it are one line in the log. */
        private const val RUN_WINDOW_MS = 60 * 60_000L

        @Volatile private var instance: VoiceLibrary? = null

        fun shared(context: Context): VoiceLibrary = instance ?: synchronized(this) {
            instance ?: VoiceLibrary(File(context.applicationContext.filesDir, "voice"), AiConfigStore(context.applicationContext), VoiceClient(), DriveClient())
                .also { instance = it }
        }

        fun limitKey(voice: VoiceModel) = "${voice.host}|${voice.modelName.trim()}"

        private fun encodeLimits(limits: Map<String, LimitNotice>): String = JSONObject().also { out ->
            limits.forEach { (key, notice) ->
                val list = JSONArray()
                notice.limits.forEach { list.put(JSONObject().put("value", it.value).put("day", it.isPerDay).put("tokens", it.isTokens)) }
                out.put(key, JSONObject().put("at", notice.atMillis).put("limits", list))
            }
        }.toString()

        private fun decodeLimits(raw: String): Map<String, LimitNotice> {
            val o = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyMap()
            return o.keys().asSequence().mapNotNull { key ->
                val notice = o.optJSONObject(key) ?: return@mapNotNull null
                val list = notice.optJSONArray("limits") ?: return@mapNotNull null
                key to LimitNotice(
                    (0 until list.length()).mapNotNull { list.optJSONObject(it) }.map { StatedLimit(it.optLong("value"), it.optBoolean("day"), it.optBoolean("tokens")) },
                    notice.optLong("at")
                )
            }.toMap()
        }
    }
}
