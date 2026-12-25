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
                200 to """{"id":"$id"}""".toByteArray()
            }
            r.method == "DELETE" -> { remote.remove(path.substringAfterLast('/')); 204 to ByteArray(0) }
            r.url.queryParameter("alt") == "media" -> 200 to "ID3 from Drive".toByteArray()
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
        assertArrayEquals("ID3 from Drive".toByteArray(), file.readBytes())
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
        waitUntil("first piece") { player.played.size == 1 && asked.size == 2 }
        assertEquals(PodcastController.Source.NEURAL, state.source)
        assertTrue(state.isPlaying && !state.isPreparing)
        assertEquals("Диктор · m", state.neuralLabel)

        PodcastController.pause()
        assertTrue(player.isPaused)
        PodcastController.resume()
        assertFalse(player.isPaused)
        assertEquals("the place is kept", 1, player.played.size)

        player.finish()
        waitUntil("second piece") { player.played.size == 2 }
        assertEquals(1, state.part)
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
        waitUntil("second try") { player.played.size == 2 }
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
