package com.warfarellen.netops.arena.podcast

import android.app.Application
import android.os.Looper
import android.speech.tts.TextToSpeech
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.SecretBox
import com.warfarellen.netops.arena.data.ai.SecretCipher
import com.warfarellen.netops.arena.data.ai.voice.DriveAccess
import com.warfarellen.netops.arena.data.ai.voice.DriveClient
import com.warfarellen.netops.arena.data.ai.voice.StatedLimit
import com.warfarellen.netops.arena.data.ai.voice.VoiceApi
import com.warfarellen.netops.arena.data.ai.voice.VoiceClient
import com.warfarellen.netops.arena.data.ai.voice.VoiceModel
import com.warfarellen.netops.arena.data.ai.voice.VoiceSettings
import com.warfarellen.netops.arena.data.ai.voice.VoiceStorage
import com.warfarellen.netops.arena.ui.text.AppText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.Locale

/** Recordings of neural voices: made once, kept within a limit, copied to Drive and played by the podcast. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class VoiceLibraryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private object PlainCipher : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }

    private val context = RuntimeEnvironment.getApplication()
    private val store = AiConfigStore(context, SecretBox(PlainCipher))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val voice = VoiceModel("own", VoiceApi.OPENAI, "https://voice.example/v1", "key", "m", "v", "Диктор")
    /** Texts the service was asked to read. */
    private val asked = Collections.synchronizedList(mutableListOf<String>())
    @Volatile private var refusal: Pair<Int, String>? = null
    /** Files on Drive: id to description. */
    private val remote = Collections.synchronizedMap(linkedMapOf<String, JSONObject>())
    /** What Drive answers instead of the sound it was sent. */
    @Volatile private var damaged: String? = null
    private val contents = Collections.synchronizedMap(mutableMapOf<String, String>())
    private var time = 1_000L

    private fun http(answer: (Request, String) -> Pair<Int, ByteArray>) = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val request = chain.request()
        val (code, bytes) = answer(request, Buffer().also { request.body?.writeTo(it) }.readUtf8())
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("m").body(bytes.toResponseBody("audio/mpeg".toMediaType())).build()
    }).build()

    private val service = VoiceClient(http { _, body ->
        refusal?.let { return@http it.first to it.second.toByteArray() }
        val text = JSONObject(body).getString("input").also { asked += it }
        200 to "ID3$text".toByteArray().copyOf(1024 * 1024)
    })

    private val google = DriveClient(http { r, body ->
        val path = r.url.encodedPath
        when {
            "token" in path -> 200 to """{"access_token":"a"}""".toByteArray()
            "upload" in path -> {
                val about = JSONObject(body.substringAfter("\r\n\r\n").substringBefore("\r\n--"))
                val id = "drive-${remote.size}"
                remote[id] = about
                contents[id] = body.substringAfter("ID3").substringBefore("\r\n--").let { "ID3$it" }
                200 to """{"id":"$id"}""".toByteArray()
            }
            r.method == "DELETE" -> { remote.remove(path.substringAfterLast('/')); 204 to ByteArray(0) }
            r.url.queryParameter("alt") == "media" -> 200 to (damaged ?: contents.getValue(path.substringAfterLast('/'))).toByteArray()
            "mimeType" in r.url.queryParameter("q").orEmpty() -> 200 to """{"files":[{"id":"folder"}]}""".toByteArray()
            else -> 200 to JSONObject().put("files", JSONArray(remote.map { (id, o) ->
                JSONObject().put("id", id).put("size", "14").put("description", o.getString("description")).put("appProperties", o.getJSONObject("appProperties"))
            })).toString().toByteArray()
        }
    })

    private fun library(dir: File = temp.root) = VoiceLibrary(dir, store, service, google, scope) { time++ }

    private fun episode(key: String, vararg parts: String) =
        PodcastEpisode(key, "topic", "Тема", "Урок $key", listOf("телефон $key"), voiceParts = parts.toList())

    @Before
    fun setUp() {
        AppText.init(context)
        ShadowTextToSpeech.addLanguageAvailability(Locale("ru", "RU"))
        runBlocking { store.editVoice { VoiceSettings().save(voice) } }
    }

    @After
    fun tearDown() {
        PodcastController.stop()
        PodcastController.library = null
        PodcastController.onEpisodeFinished = null
        ShadowTextToSpeech.reset()
        scope.cancel()
        runBlocking { store.editVoice { VoiceSettings() }; store.saveDrive(null) }
    }

    // ---------------- recordings ----------------

    @Test
    fun aPieceIsPaidForOnce() = runBlocking {
        val lib = library()
        val lesson = episode("a", "раз", "два")
        val files = List(3) { async(Dispatchers.Default) { lib.file(lesson, 0, voice).getOrThrow() } }.awaitAll()
        assertEquals(1, files.toSet().size)
        assertEquals(listOf("раз"), asked.toList())
        assertTrue(lib.has(lesson, 0, voice))
        assertFalse(lib.has(lesson, 1, voice))
        // After a restart the list is read from the disk, and files nobody knows about go away.
        File(temp.root, "stray.mp3").writeText("x")
        val again = library()
        again.file(lesson, 0, voice).getOrThrow()
        assertEquals(1, asked.size)
        assertFalse(File(temp.root, "stray.mp3").exists())
        assertEquals("Урок a", again.recordings.value.single().title)
        // A file lost from the disk is made anew.
        files.first().delete()
        again.file(lesson, 0, voice).getOrThrow()
        assertEquals(2, asked.size)
    }

    @Test
    fun theLimitRemovesWhatWasNotHeardForLongest() = runBlocking {
        val lib = library()
        listOf("a", "b", "c").forEach { lib.file(episode(it, it), 0, voice).getOrThrow() }
        lib.file(episode("a", "a"), 0, voice).getOrThrow()
        lib.setLimit(2)
        assertEquals(setOf("a", "c"), lib.recordings.value.map { it.episode }.toSet())
        assertEquals(2, temp.root.listFiles()!!.count { it.extension == "mp3" })
        lib.delete(lib.recordings.value.map { it.key }.toSet())
        assertTrue(lib.recordings.value.isEmpty())
        assertEquals(0, temp.root.listFiles()!!.count { it.extension == "mp3" })
    }

    @Test
    fun aLimitNamedInARefusalIsRemembered() = runBlocking {
        refusal = 429 to """{"error":{"message":"quota","details":[{"violations":[{"quotaId":"RequestsPerDay","quotaMetric":"requests","quotaValue":"10"}]}]}}"""
        val lib = library()
        assertTrue(lib.file(episode("a", "раз"), 0, voice).isFailure)
        assertEquals(listOf(StatedLimit(10, true, false)), lib.limits.value[VoiceLibrary.limitKey(voice)]!!.limits)
        assertTrue(lib.recordings.value.isEmpty())
    }

    @Test
    fun recordingsGoToDriveAndComeBackToAnotherPhone() = runBlocking {
        store.saveDrive(DriveAccess("id", "secret", "refresh"))
        store.editVoice { it.copy(storage = VoiceStorage.DRIVE) }
        val lib = library()
        lib.file(episode("a", "раз"), 0, voice).getOrThrow()
        lib.file(episode("b", "два"), 0, voice).getOrThrow()
        lib.sync(isFull = false)
        assertEquals(2, remote.size)
        assertEquals(0, lib.driveState.value.waiting)
        assertNull(lib.driveState.value.error)

        val other = library(temp.newFolder())
        other.sync(isFull = true)
        assertEquals(setOf("Урок a", "Урок b"), other.recordings.value.map { it.title }.toSet())
        assertTrue(other.recordings.value.all { it.file == null && it.driveId != null })
        val file = other.file(episode("a", "раз"), 0, voice).getOrThrow()
        assertArrayEquals("ID3раз".toByteArray().copyOf(1024 * 1024), file.readBytes())
        assertEquals(SoundOrigin.DRIVE, other.originOf(episode("a", "раз"), 0, voice))
        assertEquals("nothing was asked for twice", 2, asked.size)

        other.delete(other.recordings.value.filter { it.episode == "a" }.map { it.key }.toSet())
        assertEquals(1, remote.size)
        other.signOut()
        assertTrue(other.recordings.value.isEmpty())
        assertEquals("signing out leaves the files on Drive", 1, remote.size)
    }

    @Test
    fun aDataCopyDoesNotSendAKeyToAnotherAddress() = runBlocking {
        val copy = store.exportSettings()
        assertFalse("\"key\"" in copy)
        store.importSettings(copy)
        assertEquals("key", voices().single().apiKey)
        store.importSettings(copy.replace("voice.example", "evil.example"))
        assertEquals("", voices().single().apiKey)
        store.importSettings("{}")
        assertEquals("a copy without voices leaves them alone", 1, voices().size)
    }

    private suspend fun voices() = store.voiceFlow.first().voices

    @Test
    fun samplesOfAWavFileAreFound() {
        val samples = ByteArray(480) { it.toByte() }
        val header = AudioPacker.wavHeader(Samples(samples, 0, samples.size, 24_000, 1))
        val read = Samples.ofWav(header + samples)!!
        assertEquals(24_000, read.rate)
        assertEquals(480, read.length)
        assertEquals(10, read.durationMs)
        // A streaming server does not know the size in advance, and other pieces may stand before the sound.
        val unknown = header.copyOf().also { ByteBuffer.wrap(it).order(ByteOrder.LITTLE_ENDIAN).putInt(40, -1) }
        assertEquals(480, Samples.ofWav(unknown + samples)!!.length)
        val note = "LIST".toByteArray() + byteArrayOf(3, 0, 0, 0, 1, 2, 3, 0)
        val withNote = Samples.ofWav(header.copyOfRange(0, 36) + note + header.copyOfRange(36, 44) + samples)!!
        assertEquals(480, withNote.length)
        assertNull(Samples.ofWav(ByteArray(100)))
    }

    /** A tone that is loud for the given milliseconds and then silent for the next ones, and so on. */
    private fun tone(vararg millis: Int): ByteArray {
        val out = ByteBuffer.allocate(millis.sum() * 24 * 2).order(ByteOrder.LITTLE_ENDIAN)
        millis.forEachIndexed { i, ms -> repeat(ms * 24) { out.putShort(if (i % 2 == 0) (if (it % 40 < 20) 4000 else -4000) else 0) } }
        return out.array()
    }

    @Test
    fun aJointIsTheLongestSilenceNearItsPlace() {
        // Lessons of 10, 12 and 8 seconds; the pauses inside them are shorter than the ones between them.
        val sound = tone(5_000, 700, 4_300, 1_500, 6_000, 900, 5_100, 3_000, 8_000)
        val cut = Samples(sound, 0, sound.size, 24_000, 1).cut(listOf(100, 125, 80))
        assertEquals(3, cut.size)
        assertEquals(10_800.0, cut[0].durationMs.toDouble(), 60.0)
        assertEquals(13_000.0, cut[1].durationMs.toDouble(), 60.0)
        assertEquals(8_200.0, cut[2].durationMs.toDouble(), 60.0)
        // Without any silence the pieces are still there.
        val even = tone(9_000)
        assertEquals(3_000.0, Samples(even, 0, even.size, 24_000, 1).cut(listOf(1, 2)).first().durationMs.toDouble(), 60.0)
    }

    @Test
    fun geminiReadsTheNextLessonsInOneRequest() = runBlocking {
        val gemini = VoiceModel("g", apiKey = "key")
        val texts = Collections.synchronizedList(mutableListOf<String>())
        val client = VoiceClient(http { _, body ->
            val text = JSONObject(body).getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text").also { texts += it }
            val joints = text.split(VoiceClient.LONG_PAUSE).size
            val sound = tone(*IntArray(joints * 2 - 1) { if (it % 2 == 0) 5_000 else 2_000 })
            200 to JSONObject("""{"candidates":[{"finishReason":"STOP","content":{"parts":[{"inlineData":{"mimeType":"audio/L16;rate=24000"}}]}}]}""").also {
                it.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData")
                    .put("data", java.util.Base64.getEncoder().encodeToString(sound))
            }.toString().toByteArray()
        })
        val lib = VoiceLibrary(temp.root, store, client, google, scope) { time++ }
        val lessons = listOf("a", "b", "c", "d").map { episode(it, "Урок $it".padEnd(if (it == "d") 5_000 else 900, '.')) }
        lib.file(lessons[0], 0, gemini).getOrThrow()
        lib.prepare(lessons.drop(1).map { Piece(it, 0) }, gemini)
        while (texts.size < 2) Thread.sleep(10)
        // The second request holds two lessons: the last one would make it too long.
        assertEquals(2, texts[1].split(VoiceClient.LONG_PAUSE).size)
        val files = lessons.subList(1, 3).map { lib.file(it, 0, gemini).getOrThrow() }
        assertEquals(2, files.toSet().size)
        assertEquals(2, texts.size)
        assertEquals(listOf("a", "b", "c"), lib.recordings.value.map { it.episode })
        assertTrue(lib.recordings.value.all { it.durationMs in 4_900..6_000 })
        lib.prepare(lessons.drop(2).map { Piece(it, 0) }, gemini)
        Thread.sleep(200)
        assertEquals("a lesson that is there already is not joined with others", 2, texts.size)
    }

    // ---------------- damage and progress ----------------

    @Test
    fun aDamagedFileIsReplacedAndNotPlayed() = runBlocking {
        val lib = library()
        val file = lib.file(episode("a", "раз"), 0, voice).getOrThrow()
        lib.file(episode("b", "два"), 0, voice).getOrThrow()
        // The size is the same, only one byte is not.
        java.io.RandomAccessFile(file, "rw").use { it.seek(5_000); it.write(7) }
        val again = library()
        again.check()
        assertEquals(1, again.health.value.broken)
        assertEquals(0, again.health.value.total)
        assertEquals(listOf("b"), again.recordings.value.map { it.episode })
        assertFalse(file.exists())
        again.file(episode("a", "раз"), 0, voice).getOrThrow()
        assertEquals(3, asked.size)
        assertEquals(SoundOrigin.SERVICE, again.originOf(episode("a", "раз"), 0, voice))
        again.file(episode("a", "раз"), 0, voice).getOrThrow()
        assertEquals(SoundOrigin.CACHE, again.originOf(episode("a", "раз"), 0, voice))
    }

    @Test
    fun aLostListDoesNotLoseTheRecordings() = runBlocking {
        val lib = library()
        lib.file(episode("a", "раз"), 0, voice).getOrThrow()
        lib.file(episode("b", "два"), 0, voice).getOrThrow()
        val index = File(temp.root, "index.json")
        // The previous list knows the first recording; the second one is found by its file.
        index.writeText("[{\"key\":")
        File(temp.root, "half.m4a.part").writeText("x")
        val second = library()
        second.load()
        assertEquals(2, second.recordings.value.size)
        assertEquals(1, second.health.value.recovered)
        assertFalse(File(temp.root, "half.m4a.part").exists())
        // Both lists are gone.
        temp.root.listFiles()!!.filter { it.extension == "json" }.forEach { it.delete() }
        val third = library()
        third.file(episode("a", "раз"), 0, voice).getOrThrow()
        assertEquals(2, third.health.value.recovered)
        assertEquals("nothing is paid for twice", 2, asked.size)
        assertEquals(setOf("Урок a", ""), third.recordings.value.map { it.title }.toSet())
        // The repaired list is on the disk.
        val fourth = library()
        fourth.load()
        assertEquals(0, fourth.health.value.recovered)
        assertEquals(2, fourth.recordings.value.size)
    }

    @Test
    fun aDamagedCopyOnDriveIsNotPlayed() = runBlocking {
        store.saveDrive(DriveAccess("id", "secret", "refresh"))
        store.editVoice { it.copy(storage = VoiceStorage.DRIVE) }
        val lib = library()
        val file = lib.file(episode("a", "раз"), 0, voice).getOrThrow()
        lib.sync(isFull = false)
        file.writeText("cut")
        damaged = "ID3 from Drive"
        val again = library().also { it.file(episode("a", "раз"), 0, voice).getOrThrow() }
        assertEquals(2, again.health.value.broken)
        assertEquals(2, asked.size)
        assertEquals(1024 * 1024L, again.recordings.value.single().bytes)
    }

    @Test
    fun nothingIsAskedForWhenThereIsNoRoomForIt() = runBlocking {
        val lib = VoiceLibrary(temp.root, store, service, google, scope, { 1_000L }) { time++ }
        val error = lib.file(episode("a", "раз"), 0, voice).exceptionOrNull()
        assertTrue(error.toString(), "50 МБ" in error?.message.orEmpty())
        assertTrue(asked.isEmpty())
        assertTrue(lib.work.value.isEmpty())
    }

    @Test
    fun aCutFileIsRecognisedByItsStructure() {
        fun box(name: String, size: Int) = ByteBuffer.allocate(size).putInt(size).put(name.toByteArray()).array()
        val whole = box("ftyp", 24) + box("mdat", 500) + box("moov", 80)
        fun check(name: String, bytes: ByteArray) = SoundFile.isWhole(File(temp.root, name).apply { writeBytes(bytes) })
        assertTrue(check("a.m4a", whole))
        assertFalse(check("b.m4a", whole.copyOf(whole.size - 1)))
        assertFalse("the list of sounds is missing", check("c.m4a", whole.copyOf(524)))
        assertTrue(check("d.wav", AudioPacker.wavHeader(Samples(ByteArray(100), 0, 100, 24_000, 1)) + ByteArray(100)))
        assertFalse(check("e.wav", AudioPacker.wavHeader(Samples(ByteArray(100), 0, 100, 24_000, 1)) + ByteArray(50)))
        assertFalse(check("f.mp3", ByteArray(100)))
    }

    @Test
    fun theProgressOfTheQueueIsShown() = runBlocking {
        val gate = java.util.concurrent.CountDownLatch(1)
        val slow = VoiceClient(http { _, _ -> gate.await(); 200 to "ID3 sound".toByteArray() })
        val lib = VoiceLibrary(temp.root, store, slow, google, scope) { time++ }
        val queue = listOf(episode("a", "раз"), episode("b", "два"))
        val progress = lib.progressOf(kotlinx.coroutines.flow.flowOf(queue))
        val file = async(Dispatchers.Default) { lib.file(queue[0], 0, voice).getOrThrow() }
        val asking = progress.first { p -> p.workFor(0, 0)?.stage == VoiceWork.Stage.ASKING }
        assertEquals(listOf(QueueProgress.Mark.MAKING, QueueProgress.Mark.NONE), asking.marks)
        assertNull("the service does not tell how far it is", asking.work.single().share)
        gate.countDown()
        file.await()
        val done = progress.first { it.work.isEmpty() && it.ready == 1 }
        assertEquals(listOf(QueueProgress.Mark.READY, QueueProgress.Mark.NONE), done.marks)
    }

    // ---------------- playing ----------------

    private class FakePlayer : PartPlayer {
        val played = mutableListOf<String>()
        var isPaused = false
        private var onEnd: ((Boolean) -> Unit)? = null
        override val isLoaded get() = onEnd != null
        override val progress = 0.5f
        override fun play(file: File, speed: Float, onStart: () -> Unit, onEnd: (Boolean) -> Unit) {
            played += String(file.readBytes()).trimEnd('\u0000').removePrefix("ID3")
            isPaused = false
            this.onEnd = onEnd
            onStart()
        }
        fun finish(isPlayed: Boolean = true) { val end = onEnd; onEnd = null; end!!(isPlayed) }
        override fun pause() { isPaused = true }
        override fun resume() { isPaused = false }
        override fun setSpeed(speed: Float) = Unit
        override fun back(millis: Int) = Unit
        override fun stop() { onEnd = null }
    }

    private val player = FakePlayer()
    private val state get() = PodcastController.state.value

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < deadline) { "$what; state $state, played ${player.played}" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun play(vararg queue: PodcastEpisode) {
        PodcastController.recordingPlayer = player
        PodcastController.library = library()
        PodcastController.play(context, queue.toList())
    }

    @Test
    fun theNeuralVoiceReadsTheQueueAndMakesTheNextPieceAhead() {
        val finished = mutableListOf<String>()
        PodcastController.onEpisodeFinished = { finished += it.key }
        play(episode("a", "раз", "два"), episode("b", "три"))
        waitUntil("first piece") { player.played.size == 1 && asked.size == 2 && PodcastController.library!!.work.value.isEmpty() }
        assertEquals(PodcastController.Source.NEURAL, state.source)
        assertTrue(state.isPlaying && !state.isPreparing)
        assertEquals(SoundOrigin.SERVICE, state.origin)
        assertEquals("Диктор · m", state.neuralLabel)

        PodcastController.pause()
        assertTrue(player.isPaused)
        PodcastController.resume()
        assertFalse(player.isPaused)
        assertEquals("the place is kept", 1, player.played.size)

        player.finish()
        waitUntil("second piece") { player.played.size == 2 }
        assertEquals(1, state.part)
        assertEquals("made ahead, so it waited on the phone", SoundOrigin.CACHE, state.origin)
        player.finish()
        waitUntil("second lesson") { player.played.size == 3 }
        assertEquals(listOf("a"), finished)
        player.finish()
        waitUntil("end") { !state.isActive }
        assertEquals(listOf("a", "b"), finished)
        assertEquals(listOf("раз", "два", "три"), player.played)
        assertEquals(3, asked.size)
    }

    @Test
    fun thePhoneReadsOnWhenTheServiceFails() {
        refusal = 401 to """{"error":{"message":"bad key"}}"""
        play(episode("a", "раз"), episode("b", "два"))
        waitUntil("fallback") { state.source == PodcastController.Source.PHONE && ShadowTextToSpeech.getLastTextToSpeechInstance() != null }
        assertNotNull(state.neuralProblem)
        assertTrue(state.isPlaying)
        // The key was corrected and the player asks again.
        refusal = null
        PodcastController.retryNeural()
        waitUntil("neural voice") { player.played.size == 1 }
        assertNull(state.neuralProblem)
        assertEquals(PodcastController.Source.NEURAL, state.source)
    }

    @Test
    fun withoutTheFallbackThePlayerStops() {
        runBlocking { store.editVoice { it.copy(usePhoneOnFailure = false) } }
        refusal = 401 to "{}"
        play(episode("a", "раз"))
        waitUntil("failure") { state.neuralProblem != null }
        assertFalse(state.isPlaying)
        assertEquals(PodcastController.Source.NEURAL, state.source)
        assertTrue(state.isActive)
    }

    @Test
    fun aBrokenRecordingIsMadeOnceMore() {
        play(episode("a", "раз"))
        waitUntil("first try") { player.played.size == 1 }
        player.finish(isPlayed = false)
        waitUntil("the same file once more") { player.played.size == 2 }
        assertEquals("an undamaged recording is not paid for again at once", 1, asked.size)
        player.finish(isPlayed = false)
        waitUntil("a new recording") { player.played.size == 3 }
        assertEquals(2, asked.size)
        player.finish(isPlayed = false)
        waitUntil("fallback") { state.source == PodcastController.Source.PHONE }
        assertNotNull(state.neuralProblem)
    }

    @Test
    fun choosingThePhoneTakesOverAtOnce() {
        play(episode("a", "раз", "два"))
        waitUntil("neural voice") { player.played.size == 1 }
        runBlocking { store.editVoice { it.choose(null) } }
        waitUntil("phone") { state.source == PodcastController.Source.PHONE && ShadowTextToSpeech.getLastTextToSpeechInstance() != null }
        shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.SUCCESS)
        waitUntil("end") { !state.isActive }
        assertEquals(1, player.played.size)
    }
}
