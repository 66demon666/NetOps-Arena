package com.warfarellen.netops.arena.podcast

import android.content.Context
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiErrorKind
import com.warfarellen.netops.arena.data.ai.AiException
import com.warfarellen.netops.arena.data.ai.AiRun
import com.warfarellen.netops.arena.data.ai.DownloadProgress
import com.warfarellen.netops.arena.data.ai.QuotaWait
import com.warfarellen.netops.arena.data.ai.voice.DriveAccess
import com.warfarellen.netops.arena.data.ai.voice.DriveClient
import com.warfarellen.netops.arena.data.ai.voice.DriveErrorKind
import com.warfarellen.netops.arena.data.ai.voice.DriveException
import com.warfarellen.netops.arena.data.ai.voice.StatedLimit
import com.warfarellen.netops.arena.data.ai.voice.VoiceApi
import com.warfarellen.netops.arena.data.ai.voice.VoiceAudio
import com.warfarellen.netops.arena.data.ai.voice.VoiceClient
import com.warfarellen.netops.arena.data.ai.voice.VoiceModel
import com.warfarellen.netops.arena.data.ai.voice.VoiceSettings
import com.warfarellen.netops.arena.data.ai.voice.VoiceStorage
import com.warfarellen.netops.arena.ui.text.AppText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.HashingSink
import okio.blackholeSink
import okio.buffer
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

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
    val driveId: String?,
    /** SHA-256 of the file; null for recordings of older versions until they are checked. */
    val sum: String? = null
) {
    internal fun note(): JSONObject = JSONObject().put("episode", episode).put("topic", topicTitle).put("title", title).put("part", part)
        .put("voice", voice).put("ms", durationMs).put("name", file ?: "").put("sum", sum ?: "")

    internal fun encode(): JSONObject =
        note().put("key", key).put("bytes", bytes).put("used", usedAtMillis).put("file", file ?: "").put("drive", driveId ?: "")

    internal companion object {
        fun decode(o: JSONObject): Recording? {
            val file = o.optString("file").ifBlank { null }
            val drive = o.optString("drive").ifBlank { null }
            if (o.optString("key").isBlank() || (file == null && drive == null)) return null
            return Recording(
                o.getString("key"), o.optString("episode"), o.optString("topic"), o.optString("title"), o.optInt("part"), o.optString("voice"),
                o.optLong("bytes"), o.optLong("ms"), o.optLong("used"), file, drive, o.optString("sum").ifBlank { null }
            )
        }
    }
}

/** A part of an episode that is read by one recording. */
data class Piece(val episode: PodcastEpisode, val part: Int) {
    val text: String get() = episode.voiceParts[part]
}

/** What the page with recordings says about Google Drive. */
data class DriveState(val isBusy: Boolean = false, /** How many recordings are not on Drive yet. */ val waiting: Int = 0, val error: DriveErrorKind? = null,
    /** Sent since the current synchronisation began. */
    val sent: Int = 0
)

/** Sound that is on its way to the phone: one request to a service, or one file from Drive. */
data class VoiceWork(
    val id: Long, val pieces: List<Piece>, val keys: Set<String>, val voice: String, val stage: Stage, val startedAtMillis: Long,
    /** How long the service took for a text of this length the last time; services do not tell how far they are. */
    val usualMs: Long? = null,
    /** 0..1 of the current stage, if it is known. */
    val share: Float? = null
) {
    enum class Stage { /** Another request goes first. */ WAITING, ASKING, RECEIVING, SAVING, FROM_DRIVE }
}

/** Where the sound of a piece came from. */
enum class SoundOrigin { /** It was on the phone already. */ CACHE, DRIVE, /** The service has just made it. */ SERVICE }

/** How far the recordings of a queue are, one mark for each episode. */
data class QueueProgress(val marks: List<Mark> = emptyList(), val work: List<VoiceWork> = emptyList(), /** Keys of the pieces of each episode. */ val keys: List<List<String>> = emptyList()) {
    enum class Mark { READY, ON_DRIVE, MAKING, NONE }
    val ready: Int get() = marks.count { it == Mark.READY }

    fun workFor(index: Int, part: Int): VoiceWork? = keys.getOrNull(index)?.getOrNull(part)?.let { key -> work.firstOrNull { key in it.keys } }
}

/** What checking the files has found since the app started. */
data class CacheHealth(
    val checked: Int = 0, /** 0 = nothing is being checked. */ val total: Int = 0,
    /** Files that were damaged or lost. */ val broken: Int = 0,
    /** Files found again after the list of recordings was lost. */ val recovered: Int = 0
)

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
    private val freeBytes: () -> Long = { dir.usableSpace },
    private val now: () -> Long = System::currentTimeMillis
) {
    private val lock = Mutex()
    /** One request at a time: free plans count them by the minute, and the player needs the nearest piece first. */
    private val oneAtATime = Mutex()
    private val joinedOneAtATime = Mutex()
    private val running = HashMap<String, Deferred<Result<File>>>()
    private var isLoaded = false
    /** The list on the disk is whole, so it may serve as the previous one. */
    private var isIndexGood = false

    private val recordingsFlow = MutableStateFlow<List<Recording>>(emptyList())
    val recordings: StateFlow<List<Recording>> = recordingsFlow

    private val driveFlow = MutableStateFlow(DriveState())
    val driveState: StateFlow<DriveState> = driveFlow

    private val origins = ConcurrentHashMap<String, SoundOrigin>()

    /** Where the last [file] for this piece came from. */
    fun originOf(episode: PodcastEpisode, part: Int, voice: VoiceModel): SoundOrigin? = origins[VoiceClient.keyOf(voice, episode.voiceParts[part])]

    private val workFlow = MutableStateFlow<List<VoiceWork>>(emptyList())
    val work: StateFlow<List<VoiceWork>> = workFlow
    private val workIds = AtomicLong()

    private val healthFlow = MutableStateFlow(CacheHealth())
    val health: StateFlow<CacheHealth> = healthFlow
    private var isChecked = false

    /** Milliseconds for 1000 characters by [limitKey], measured by the last request. */
    private val speeds = ConcurrentHashMap<String, Long>()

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

    /** Marks for the player. The keys take a while to compute, so they change only with the queue and the voice. */
    fun progressOf(queue: Flow<List<PodcastEpisode>>): Flow<QueueProgress> {
        val keys = combine(queue.distinctUntilChanged(), settings.map { it.active }.distinctUntilChanged()) { episodes, voice ->
            if (voice == null) emptyList() else episodes.map { e -> e.voiceParts.map { VoiceClient.keyOf(voice, it) } }
        }
        return combine(keys, recordingsFlow, workFlow) { all, recordings, work ->
            val known = recordings.associateBy { it.key }
            val making = work.flatMap { it.keys }.toSet()
            QueueProgress(all.map { own ->
                when {
                    own.any { it in making } -> QueueProgress.Mark.MAKING
                    own.all { known[it]?.file != null } -> QueueProgress.Mark.READY
                    own.all { it in known } -> QueueProgress.Mark.ON_DRIVE
                    else -> QueueProgress.Mark.NONE
                }
            }, work, all)
        }.flowOn(Dispatchers.Default)
    }

    /** Shows [block] in [work] while it waits for [queue] and runs. */
    private suspend fun <T> shown(pieces: List<Piece>, voice: VoiceModel, stage: VoiceWork.Stage, queue: Mutex?, block: suspend (id: Long) -> T): T {
        val id = workIds.incrementAndGet()
        val usual = speeds[limitKey(voice)]?.let { it * pieces.sumOf { p -> p.text.length } / 1000 }
        val first = if (queue == null) stage else VoiceWork.Stage.WAITING
        workFlow.update { it + VoiceWork(id, pieces, pieces.map { p -> VoiceClient.keyOf(voice, p.text) }.toSet(), voice.title, first, now(), usual) }
        try {
            if (queue == null) return block(id)
            return queue.withLock {
                step(id) { it.copy(stage = stage, startedAtMillis = now()) }
                block(id)
            }
        } finally {
            workFlow.update { list -> list.filter { it.id != id } }
        }
    }

    private fun step(id: Long, change: (VoiceWork) -> VoiceWork) = workFlow.update { list -> list.map { if (it.id == id) change(it) else it } }

    private fun download(id: Long, stage: VoiceWork.Stage) = DownloadProgress { got, total ->
        step(id) { it.copy(stage = stage, share = total?.let { t -> (got.toFloat() / t).coerceIn(0f, 1f) }) }
    }

    /**
     * Makes the first of [next] ready before it is needed. A service whose free plan counts requests by the day reads the
     * pieces after it in the same request, as far as they are not recorded yet.
     */
    fun prepare(next: List<Piece>, voice: VoiceModel) {
        val first = next.firstOrNull() ?: return
        scope.launch {
            load()
            val joined = if (voice.canJoin) joinSoon(next, voice) else false
            if (!joined) start(first.episode, first.part, voice)
        }
    }

    /** False when there is nothing to join: the first piece is there already, or it is the only one. */
    private suspend fun joinSoon(next: List<Piece>, voice: VoiceModel): Boolean = lock.withLock {
        val known = recordingsFlow.value.map { it.key }.toSet() + running.filterValues { it.isActive }.keys
        var length = 0
        val pieces = next.takeWhile { p ->
            length += p.text.length
            VoiceClient.keyOf(voice, p.text) !in known && length <= JOINED_CHARACTERS
        }.distinctBy { it.text }
        if (pieces.size < 2) return@withLock false
        val making = scope.async(Dispatchers.IO) { runCatching { makeJoined(pieces, voice) }.onFailure { if (it is CancellationException) throw it } }
        running.values.removeAll { it.isCompleted }
        pieces.forEach { p ->
            val key = VoiceClient.keyOf(voice, p.text)
            running[key] = scope.async(Dispatchers.IO) { making.await().mapCatching { files -> files.getValue(key) } }
        }
        true
    }

    /** Work that has begun is paid for, so it goes on in the scope of the library even if nobody waits for it. */
    private suspend fun start(episode: PodcastEpisode, part: Int, voice: VoiceModel): Deferred<Result<File>> {
        val text = episode.voiceParts[part]
        val key = VoiceClient.keyOf(voice, text)
        return lock.withLock {
            running[key]?.takeIf { it.isActive } ?: scope.async(Dispatchers.IO) {
                try {
                    Result.success(onPhone(Piece(episode, part), voice, key) ?: fromDrive(Piece(episode, part), voice, key) ?: make(episode, part, voice, text, key))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }.also { running.values.removeAll { d -> d.isCompleted }; running[key] = it }
        }
    }

    private suspend fun onPhone(piece: Piece, voice: VoiceModel, key: String): File? {
        val r = verified(key) ?: return null
        edit { list ->
            list.map {
                if (it.key != key) it
                // A recording found without the list has no name until its lesson is played.
                else if (it.title.isBlank()) recording(piece, voice, key, File(dir, checkNotNull(r.file)), it.durationMs, r.sum).copy(driveId = it.driveId)
                else it.copy(usedAtMillis = now())
            }
        }
        origins[key] = SoundOrigin.CACHE
        return File(dir, checkNotNull(r.file))
    }

    /** The recording if its file on the phone is the one that was saved. A damaged file is removed, so that it is taken from Drive or made anew. */
    private suspend fun verified(key: String): Recording? {
        var good: Recording? = null
        edit { list ->
            val r = list.firstOrNull { it.key == key && it.file != null } ?: return@edit list
            val file = File(dir, checkNotNull(r.file))
            val sum = if (file.length() == r.bytes) sumOf(file) else null
            if (sum != null && (if (r.sum != null) sum == r.sum else SoundFile.isWhole(file))) {
                good = r.copy(sum = sum)
                return@edit list.map { if (it.key == key) r.copy(sum = sum) else it }
            }
            file.delete()
            healthFlow.update { it.copy(broken = it.broken + 1) }
            list.mapNotNull { if (it.key == key) withoutFile(it) else it }
        }
        return good
    }

    private fun withoutFile(r: Recording): Recording? = r.copy(file = null).takeIf { it.driveId != null }

    private fun sumOf(file: File): String? = runCatching { file.source().use { HashingSink.sha256(blackholeSink()).also { sink -> it.buffer().readAll(sink) }.hash.hex() } }.getOrNull()

    /** Goes through all the files once after the app has started: better to find a damaged one here than on the way without internet. */
    suspend fun check() {
        load()
        val keys = lock.withLock {
            if (isChecked) return
            isChecked = true
            recordingsFlow.value.filter { it.file != null }.map { it.key }
        }
        try {
            keys.forEachIndexed { i, key ->
                healthFlow.update { it.copy(checked = i, total = keys.size) }
                verified(key)
            }
        } finally {
            healthFlow.update { it.copy(checked = 0, total = 0) }
        }
    }

    private suspend fun fromDrive(piece: Piece, voice: VoiceModel, key: String): File? {
        val recording = recordingsFlow.value.firstOrNull { it.key == key && it.driveId != null } ?: return null
        val access = access() ?: return null
        val bytes = try {
            shown(listOf(piece), voice, VoiceWork.Stage.FROM_DRIVE, null) { id ->
                withContext(download(id, VoiceWork.Stage.FROM_DRIVE)) { drive.download(access, checkNotNull(recording.driveId)) }
            }
        } catch (e: DriveException) {
            // Without a network the voice cannot be asked either, and otherwise a new recording costs little.
            driveFlow.update { it.copy(error = e.kind) }
            return null
        }
        dir.mkdirs()
        val file = SoundFile.write(File(dir, "$key.${extensionOf(bytes)}")) { it.writeBytes(bytes) }
        val sum = sumOf(file)
        if (if (recording.sum != null) sum != recording.sum else !SoundFile.isWhole(file)) {
            // The copy on Drive is damaged as well. It stays there, but the app no longer relies on it.
            file.delete()
            healthFlow.update { it.copy(broken = it.broken + 1) }
            edit { list -> list.filter { it.key != key } }
            return null
        }
        origins[key] = SoundOrigin.DRIVE
        edit { list -> trimmed(list.map { if (it.key == key) it.copy(file = file.name, bytes = bytes.size.toLong(), usedAtMillis = now(), sum = sum) else it }, setOf(key)) }
        return file
    }

    private fun extensionOf(bytes: ByteArray): String = when {
        bytes.size > 8 && String(bytes, 4, 4, Charsets.US_ASCII) == "ftyp" -> "m4a"
        bytes.size > 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" -> "wav"
        bytes.size > 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "OggS" -> "ogg"
        else -> "mp3"
    }

    private suspend fun ask(episode: PodcastEpisode, voice: VoiceModel, text: String, id: Long): VoiceAudio {
        dir.mkdirs()
        // Sound that cannot be saved would be paid for in vain.
        if (freeBytes() < MIN_FREE_BYTES) throw AiException(AiErrorKind.UNKNOWN, AppText.get(R.string.voice_no_space))
        // Voices of Yandex know only Russian letters well; the others read English words by themselves.
        val asked = if (voice.api == VoiceApi.YANDEX) SpeechText.spoken(text) else text
        var hasWaited = false
        val quota = QuotaWait(onWait = { quotaWait.value = it; hasWaited = true }, onRefused = { noteLimit(voice, it) })
        val run = AiRun("voice-${episode.key}-${voice.id}-${now() / RUN_WINDOW_MS}", episode.title)
        val startedAt = now()
        val audio = withContext(quota + run + download(id, VoiceWork.Stage.RECEIVING)) { client.read(voice, asked) }.getOrElse { throw it }
        // A sample of the voice is too short to judge by.
        if (!hasWaited && text.length >= MEASURED_CHARACTERS) {
            speeds[limitKey(voice)] = (now() - startedAt) * 1000 / text.length
            scope.launch { store.writeCache(SPEEDS, JSONObject(speeds.toMap()).toString()) }
        }
        step(id) { it.copy(stage = VoiceWork.Stage.SAVING, share = null) }
        return audio
    }

    private suspend fun make(episode: PodcastEpisode, part: Int, voice: VoiceModel, text: String, key: String): File =
        shown(listOf(Piece(episode, part)), voice, VoiceWork.Stage.ASKING, oneAtATime) { id ->
            val packed = AudioPacker.pack(ask(episode, voice, text, id), dir, key) { share -> step(id) { it.copy(share = share) } }
            keep(listOf(recording(Piece(episode, part), voice, key, packed.file, packed.durationMs)))
            packed.file
        }

    /** Several pieces for one request. It may take a minute, so a piece the player needs at once does not wait for it. */
    private suspend fun makeJoined(pieces: List<Piece>, voice: VoiceModel): Map<String, File> = shown(pieces, voice, VoiceWork.Stage.ASKING, joinedOneAtATime) { id ->
        val audio = ask(pieces.first().episode, voice, pieces.joinToString(VoiceClient.LONG_PAUSE) { it.text }, id)
        val samples = Samples.of(audio) ?: throw AiException(AiErrorKind.BAD_ANSWER, "The sound cannot be cut")
        val made = pieces.zip(samples.cut(pieces.map { it.text.length })).mapIndexed { i, (piece, sound) ->
            val key = VoiceClient.keyOf(voice, piece.text)
            val packed = AudioPacker.pack(sound, dir, key) { share -> step(id) { it.copy(share = (i + share) / pieces.size) } }
            recording(piece, voice, key, packed.file, packed.durationMs)
        }
        keep(made)
        made.associate { it.key to File(dir, checkNotNull(it.file)) }
    }

    private fun recording(piece: Piece, voice: VoiceModel, key: String, file: File, durationMs: Long, sum: String? = sumOf(file)) = Recording(
        key, piece.episode.key, piece.episode.topicTitle, piece.episode.title, piece.part, voice.title, file.length(), durationMs, now(), file.name, null, sum
    )

    private suspend fun keep(made: List<Recording>) {
        val keys = made.map { it.key }.toSet()
        keys.forEach { origins[it] = SoundOrigin.SERVICE }
        edit { list -> trimmed(list.filter { it.key !in keys } + made, keys) }
        syncSoon()
    }

    private fun noteLimit(voice: VoiceModel, body: String) {
        val stated = StatedLimit.of(body).ifEmpty { return }
        limitsFlow.update { it + (limitKey(voice) to LimitNotice(stated, now())) }
        scope.launch { store.writeCache(LIMITS, encodeLimits(limitsFlow.value)) }
    }

    /** Leaves out the recordings that were not heard for longest when there are too many; the ones on Drive stay in the list. */
    private suspend fun trimmed(list: List<Recording>, keep: Set<String>): List<Recording> {
        val limit = store.voiceFlow.first().limitMb * 1024L * 1024L
        if (limit == 0L) return list
        var extra = list.filter { it.file != null }.sumOf { it.bytes } - limit
        val out = LinkedHashMap(list.associateBy { it.key })
        for (r in list.filter { it.file != null && it.key !in keep }.sortedBy { it.usedAtMillis }) {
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
        edit { trimmed(it, emptySet()) }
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
        driveFlow.update { it.copy(isBusy = true, error = null, sent = 0) }
        try {
            if (isFull) {
                // A recording made anew after its file was damaged has more than one copy there.
                val remote = drive.files(access).map { f -> f to runCatching { JSONObject(f.note) }.getOrElse { JSONObject() } }.groupBy { it.first.key }
                fun sum(note: JSONObject) = note.optString("sum").ifBlank { null }
                edit { list ->
                    val known = list.mapNotNull { r ->
                        val copies = remote[r.key].orEmpty()
                        val copy = copies.firstOrNull { sum(it.second) == r.sum } ?: copies.firstOrNull { r.file == null || r.sum == null || sum(it.second) == null }
                        r.copy(driveId = copy?.first?.id, sum = if (r.file == null) copy?.let { sum(it.second) } else r.sum).takeIf { it.file != null || it.driveId != null }
                    }
                    known + remote.values.map { it.last() }.filter { (f, _) -> list.none { it.key == f.key } }.mapNotNull { (f, note) ->
                        Recording.decode(note.put("key", f.key).put("bytes", f.size).put("used", 0L).put("file", "").put("drive", f.id))
                    }
                }
            }
            if (settings.storage != VoiceStorage.DRIVE) return
            while (true) {
                val next = recordingsFlow.value.firstOrNull { it.driveId == null && it.file != null } ?: break
                driveFlow.update { it.copy(waiting = recordingsFlow.value.count { r -> r.driveId == null }) }
                // A damaged file must not replace a good one there.
                val file = File(dir, checkNotNull((verified(next.key) ?: continue).file))
                val id = drive.upload(access, file, "${next.topicTitle} - ${next.title} (${next.part + 1}).${file.extension}", next.key, (recordingsFlow.value.firstOrNull { it.key == next.key } ?: next).note().toString())
                edit { list -> list.map { if (it.key == next.key) it.copy(driveId = id) else it } }
                driveFlow.update { it.copy(sent = it.sent + 1) }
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
            // A list that cannot be written is not lost: the files are found by their names the next time.
            if (after != before || !isIndexGood) isIndexGood = runCatching { write(after) }.isSuccess
            recordingsFlow.value = after
            isLoaded = true
        }
    }

    private suspend fun read(): List<Recording> {
        limitsFlow.value = decodeLimits(store.readCache(LIMITS))
        runCatching { JSONObject(store.readCache(SPEEDS)) }.getOrNull()?.let { o -> o.keys().forEach { speeds.putIfAbsent(it, o.optLong(it)) } }
        val files = dir.listFiles() ?: return emptyList()
        val list = listFrom(INDEX)
        isIndexGood = list != null
        val names = files.map { it.name }.toSet()
        // The previous list may name files that were deleted since.
        val recordings = (list ?: listFrom(PREVIOUS)).orEmpty().mapNotNull { if (it.file == null || it.file in names) it else withoutFile(it) }
        val known = recordings.mapNotNull { it.file }.toSet() + INDEX + PREVIOUS
        val (found, rest) = files.filter { it.name !in known }.partition { it.name.matches(SOUND_NAME) && SoundFile.isWhole(it) }
        rest.forEach { it.delete() }
        if (found.isEmpty()) return recordings
        // The sound was paid for, and its name tells what text and voice it belongs to.
        isIndexGood = false
        healthFlow.update { it.copy(recovered = found.size) }
        val byKey = recordings.associateBy { it.key }
        val again = found.filter { byKey[it.nameWithoutExtension]?.file == null }.distinctBy { it.nameWithoutExtension }.map { f ->
            val key = f.nameWithoutExtension
            val old = byKey[key] ?: Recording(key, key, "", "", 0, "", 0, AudioPacker.durationOf(f), f.lastModified(), null, null)
            old.copy(file = f.name, bytes = f.length(), sum = sumOf(f))
        }
        return recordings.filter { r -> again.none { it.key == r.key } } + again
    }

    /** null: there is no such list or it is damaged. */
    private fun listFrom(name: String): List<Recording>? = runCatching {
        val list = JSONArray(File(dir, name).readText())
        (0 until list.length()).mapNotNull { list.optJSONObject(it)?.let(Recording::decode) }
    }.getOrNull()

    /** The old list stays whole if the app is killed while the new one is being written, and is kept beside it afterwards. */
    private fun write(list: List<Recording>) {
        dir.mkdirs()
        val index = File(dir, INDEX)
        SoundFile.write(index, beforeRename = { if (isIndexGood) index.renameTo(File(dir, PREVIOUS)) }) { next ->
            next.writeText(JSONArray().also { out -> list.forEach { out.put(it.encode()) } }.toString())
        }
    }

    companion object {
        private const val INDEX = "index.json"
        private const val PREVIOUS = "index.old.json"
        private val SOUND_NAME = Regex("""[0-9a-f]{64}\.(m4a|wav|mp3|ogg)""")
        /** More than a joined request takes when the phone cannot compress it. */
        private const val MIN_FREE_BYTES = 50L * 1024 * 1024
        private const val SPEEDS = "voice_speeds"
        private const val MEASURED_CHARACTERS = 300
        /** About 8 minutes of sound and a minute of waiting, less than the lesson before it lasts. */
        private const val JOINED_CHARACTERS = 6000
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
