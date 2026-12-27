package com.warfarellen.netops.arena.data.ai.voice

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiBalance
import com.warfarellen.netops.arena.data.ai.AiCall
import com.warfarellen.netops.arena.data.ai.AiErrorKind
import com.warfarellen.netops.arena.data.ai.AiException
import com.warfarellen.netops.arena.data.ai.AiPrices
import com.warfarellen.netops.arena.data.ai.LlmHttp
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import org.junit.runner.RunWith

/** Requests to voice services and to Google Drive, checked without a network. */
@RunWith(AndroidJUnit4::class)
class VoiceTest {
    private val mp3 = "ID3 sound".toByteArray()

    private class Answer(val code: Int = 200, val body: ByteArray, val type: String = "application/json", val headers: Map<String, String> = emptyMap()) {
        constructor(json: String, code: Int = 200) : this(code, json.toByteArray())
    }

    private val sent = mutableListOf<Pair<Request, String>>()
    private val calls = mutableListOf<AiCall>()

    private fun http(answer: (Request) -> Answer) = LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val request = chain.request()
        sent += request to Buffer().also { request.body?.writeTo(it) }.readUtf8()
        val a = answer(request)
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(a.code).message("m")
            .apply { a.headers.forEach { (k, v) -> header(k, v) }; header("Content-Type", a.type) }.body(a.body.toResponseBody(a.type.toMediaType())).build()
    }).build(), 1, 1L, { })

    private fun client(answer: (Request) -> Answer) = VoiceClient(http(answer)).also { it.onCall = { call -> calls += call } }

    private fun voice(service: VoiceService) = VoiceModel(apiKey = " key ").at(service)

    private fun read(voice: VoiceModel, text: String = "Привет", answer: (Request) -> Answer) = runBlocking { client(answer).read(voice, text) }

    private fun body() = JSONObject(sent.first().second)

    private fun gemini(sound: ByteArray, finish: String = "STOP") = Answer(
        """{"candidates":[{"finishReason":"$finish","content":{"parts":[{"inlineData":{"mimeType":"audio/L16;codec=pcm;rate=16000","data":"${sound.toByteString().base64()}"}}]}}],
            "usageMetadata":{"promptTokenCount":15,"candidatesTokenCount":109}}"""
    )

    @Test
    fun `Gemini gets the style apart from the text, and older models do not get it at all`() {
        // "{" is an ordinary sample here.
        val sound = byteArrayOf(0x7B, 0, 1, 0)
        val audio = read(voice(VoiceService.GEMINI)) { gemini(sound) }.getOrThrow()
        assertEquals(VoiceAudio.Format.PCM, audio.format)
        assertEquals(16_000, audio.sampleRate)
        assertArrayEquals(sound, audio.data)
        assertEquals("key", sent.first().first.header("x-goog-api-key"))
        val part = body().getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0)
        assertEquals("Привет", part.getString("text"))
        assertTrue(part.getJSONObject("speech_metadata").getString("style").isNotBlank())
        assertEquals(109, calls.single().usage!!.output)
        assertEquals(AiActivity.VOICE, calls.single().activity)
        sent.clear()
        read(voice(VoiceService.GEMINI).copy(modelName = "gemini-2.5-flash-preview-tts")) { gemini(sound) }.getOrThrow()
        assertFalse("speech_metadata" in sent.single().second)
    }

    @Test
    fun `a recording that was cut off is an error`() {
        assertTrue(read(voice(VoiceService.GEMINI)) { gemini(ByteArray(4), "MAX_TOKENS") }.isFailure)
        assertTrue(calls.single().error != null)
    }

    @Test
    fun `OpenRouter is asked for the cost, and models without mp3 for bare samples`() {
        val answer = { r: Request ->
            if ("generation" in r.url.encodedPath) Answer("""{"data":{"total_cost":0.0021,"native_tokens_prompt":7,"native_tokens_completion":70}}""")
            else Answer(body = ByteArray(8), type = "audio/pcm;rate=24000", headers = mapOf("X-Generation-Id" to "gen-1"))
        }
        val audio = read(voice(VoiceService.OPENROUTER), answer = answer).getOrThrow()
        assertEquals("pcm", body().getString("response_format"))
        assertEquals(VoiceAudio.Format.PCM, audio.format)
        assertEquals(0.0021, calls.single().usage!!.costUsd!!, 1e-9)
        sent.clear()
        read(voice(VoiceService.OPENROUTER).copy(modelName = "x-ai/grok-voice-tts-1.0"), answer = answer)
        assertEquals("mp3", body().getString("response_format"))
    }

    @Test
    fun `a server of one's own works without a key`() {
        val own = VoiceModel(api = VoiceApi.OPENAI, baseUrl = "https://voice.example/v1/", modelName = "m", voice = "v", style = "")
        assertNull(own.service)
        val audio = read(own) { Answer(body = mp3, type = "audio/mpeg") }.getOrThrow()
        assertEquals(VoiceAudio.Format.MP3, audio.format)
        assertEquals("https://voice.example/v1/audio/speech", sent.single().first.url.toString())
        assertNull(sent.single().first.header("Authorization"))
        assertEquals("Привет".length, calls.single().usage!!.characters)
    }

    @Test
    fun `ElevenLabs, Yandex, Grok and MiniMax answer each in its own way`() {
        assertArrayEquals(mp3, read(voice(VoiceService.ELEVENLABS)) { Answer(body = mp3, type = "audio/mpeg") }.getOrThrow().data)
        assertEquals("key", sent.last().first.header("xi-api-key"))

        // Two objects one after another, the way a stream comes over REST.
        val halves = listOf(mp3.copyOfRange(0, 4), mp3.copyOfRange(4, mp3.size)).joinToString("\n") { """{"result":{"audioChunk":{"data":"${it.toByteString().base64()}"}}}""" }
        assertArrayEquals(mp3, read(voice(VoiceService.YANDEX), "я".repeat(251)) { Answer(halves) }.getOrThrow().data)
        assertEquals("Api-Key key", sent.last().first.header("Authorization"))
        assertEquals("every started block is paid for", 500, calls.last().usage!!.characters)

        assertArrayEquals(mp3, read(voice(VoiceService.GROK)) { Answer(body = mp3, type = "audio/mpeg") }.getOrThrow().data)
        assertEquals("ru", JSONObject(sent.last().second).getString("language"))

        val hex = mp3.toByteString().hex()
        assertArrayEquals(
            mp3, read(voice(VoiceService.MINIMAX)) { Answer("""{"data":{"audio":"$hex"},"extra_info":{"usage_characters":12},"base_resp":{"status_code":0}}""") }.getOrThrow().data
        )
        assertEquals(12, calls.last().usage!!.characters)
        val poor = read(voice(VoiceService.MINIMAX)) { Answer("""{"base_resp":{"status_code":1008,"status_msg":"insufficient balance"}}""") }
        assertEquals(AiErrorKind.NO_BALANCE, (poor.exceptionOrNull() as AiException).kind)
    }

    @Test
    fun `Fish Audio gets the model in a header and counts bytes`() = runBlocking {
        val fish = voice(VoiceService.FISH)
        read(fish.copy(modelName = "s3-pro"), "Да [x]") { Answer(body = mp3, type = "audio/mpeg") }.getOrThrow()
        val (request, _) = sent.single()
        assertEquals("https://api.fish.audio/v1/tts", request.url.toString())
        assertEquals("s3-pro", request.header("model"))
        assertEquals("Bearer key", request.header("Authorization"))
        assertEquals("a bracket would be a direction for the voice", "Да (x)", body().getString("text"))
        assertEquals(fish.voice, body().getString("reference_id"))
        assertEquals(8, calls.single().usage!!.characters)
        assertEquals(15.0, AiPrices.standard(fish.host, "s3-pro")!!.characters, 1e-9)
        assertEquals(0.0, AiPrices.standard(fish.host, "s3-pro-free")!!.characters, 1e-9)
        val catalog = client { r -> Answer(if (r.url.queryParameter("self") != null) """{"items":[{"_id":"own","title":"Мой"}]}""" else """{"items":[{"_id":"b","title":"Б "}]}""") }
            .catalog(fish).getOrThrow()
        assertEquals(listOf("own" to "Мой", "b" to "Б"), catalog.voices.map { it.id to it.title })
        val left = client { Answer("""{"credit":"9.5","available_credit":"9.5"}""") }.balance(fish)!!.getOrThrow()
        assertEquals(AiBalance.Left(listOf(AiBalance.Amount(9.5, "USD"))), left)
        // Its address in the format of OpenAI refuses words about how to read.
        assertFalse(VoiceModel(api = VoiceApi.OPENAI, baseUrl = "https://api.fish.audio/compat/v1", modelName = "fish-audio/s3-pro").hasStyle)
    }

    @Test
    fun `an answer that is not sound is an error`() {
        val own = VoiceModel(api = VoiceApi.OPENAI, baseUrl = "https://voice.example/v1", modelName = "m", voice = "v")
        assertTrue(read(own) { Answer("""{"error":{"message":"no such voice"}}""") }.isFailure)
        assertTrue(read(own) { Answer(body = ByteArray(0), type = "audio/mpeg") }.isFailure)
        assertTrue(read(own.copy(baseUrl = "nonsense")) { Answer("") }.isFailure)
    }

    @Test
    fun `lists of voices and models`() = runBlocking {
        val models = """{"data":[{"id":"b/two","supported_voices":["en-A","ru-RU-X"]},{"id":"a/one"}]}"""
        val router = client { Answer(models) }.catalog(voice(VoiceService.OPENROUTER).copy(modelName = "b/two")).getOrThrow()
        assertEquals(listOf("a/one", "b/two"), router.models)
        assertEquals(listOf("ru-RU-X", "en-A"), router.voices.map { it.id })
        val own = client { r -> if ("voices" in r.url.encodedPath) Answer("no", 404) else Answer("""{"data":[{"id":"kokoro"}]}""") }
            .catalog(VoiceModel(api = VoiceApi.OPENAI, baseUrl = "https://voice.example/v1")).getOrThrow()
        assertEquals(VoiceCatalog(listOf("kokoro")), own)
    }

    @Test
    fun `the balance is asked only where the service tells it`() = runBlocking {
        val left = client { Answer("""{"character_count":1200,"character_limit":10000,"next_character_count_reset_unix":1800000000}""") }
            .balance(voice(VoiceService.ELEVENLABS))!!.getOrThrow()
        assertEquals(AiBalance.Characters(1200, 10_000, 1_800_000_000_000), left)
        assertNull(client { error("not asked") }.balance(voice(VoiceService.GEMINI)))
        assertNull(client { error("not asked") }.balance(voice(VoiceService.YANDEX)))
    }

    @Test
    fun `limits are taken only from the words of the service`() {
        val body = """{"error":{"code":429,"details":[{"@type":"x"},{"violations":[
            {"quotaMetric":"g/generate_requests","quotaId":"GenerateRequestsPerDayPerProjectPerModel-FreeTier","quotaValue":"10"},
            {"quotaMetric":"g/input_token_count","quotaId":"GenerateContentInputTokensPerModelPerMinute","quotaValue":"10000"},
            {"quotaId":"PerDay"}]}]}}"""
        assertEquals(listOf(StatedLimit(10, true, false), StatedLimit(10_000, false, true)), StatedLimit.of(body))
        assertTrue(StatedLimit.of("Too many requests").isEmpty())
        assertTrue(StatedLimit.of("""{"error":"x"}""").isEmpty())
    }

    @Test
    fun `settings survive writing and never hold a key`() {
        val own = VoiceModel("own", VoiceApi.OPENAI, "https://voice.example/v1", "secret-1", "m", "v", "Имя", "спокойно")
        val settings = VoiceSettings(drive = DriveAccess("id", "secret-2", "secret-3")).save(voice(VoiceService.GEMINI).copy(id = "g")).save(own)
            .copy(usePhoneOnFailure = false, limitMb = 100, storage = VoiceStorage.DRIVE)
        assertEquals("a new voice reads at once", "own", settings.activeId)
        val raw = settings.encode()
        assertFalse("secret" in raw)
        assertFalse("secret" in settings.drive.toString())
        assertEquals(settings.copy(voices = settings.voices.map { it.copy(apiKey = "") }, drive = null), VoiceSettings.decode(raw))
        assertEquals(VoiceSettings(), VoiceSettings.decode("nonsense"))
        assertNull(settings.remove("own").active)
        assertNull("a voice without its key cannot read", settings.choose("g").let { s -> s.save(s.voices.first().copy(apiKey = "")) }.active)
    }

    @Test
    fun `another sound is another recording, another key is not`() {
        val a = voice(VoiceService.GEMINI)
        assertEquals(VoiceClient.keyOf(a, "x"), VoiceClient.keyOf(a.copy(id = "other", apiKey = "k2", voiceTitle = "t"), "x"))
        listOf(a.copy(voice = "Kore"), a.copy(style = "быстро"), a.copy(modelName = "gemini-3.8-flash-lite-tts")).forEach {
            assertNotEquals(VoiceClient.keyOf(a, "x"), VoiceClient.keyOf(it, "x"))
        }
        assertNotEquals(VoiceClient.keyOf(a, "x"), VoiceClient.keyOf(a, "y"))
    }

    @Test
    fun `prices of voices`() {
        val host = voice(VoiceService.GEMINI).host
        assertEquals(9.0, AiPrices.standard(host, "gemini-3.8-flash-tts", 1_798_200_000_000)!!.output, 1e-9)
        assertEquals("doubled on the first of January 2027", 18.0, AiPrices.standard(host, "gemini-3.8-flash-tts", 1_798_800_000_000)!!.output, 1e-9)
        assertNull(AiPrices.standard(voice(VoiceService.ELEVENLABS).host, "eleven_v4"))
        VoiceService.entries.forEach { assertEquals(it, voice(it).service) }
    }

    // ---------------- Google Drive ----------------

    private val access = DriveAccess("id", "secret", "refresh")

    private fun drive(answer: (Request) -> Answer) = DriveClient(http(answer)) { 0L }

    private fun kindOf(block: suspend () -> Unit): DriveErrorKind? = runBlocking { runCatching { block() }.exceptionOrNull() as? DriveException }?.kind

    @Test
    fun `the sign-in waits for the person and needs the access to files`() = runBlocking {
        val code = drive { Answer("""{"device_code":"d","user_code":"AB-CD","verification_url":"https://google.com/device","interval":5,"expires_in":1800}""") }.startSignIn("id")
        assertEquals("AB-CD", code.code)
        assertNull(drive { Answer("""{"error":"authorization_pending"}""", 428) }.checkSignIn("id", "secret", code))
        val scope = "https://www.googleapis.com/auth/drive.file"
        assertEquals(access, drive { Answer("""{"access_token":"a","refresh_token":"refresh","scope":"$scope"}""") }.checkSignIn(" id ", "secret", code))
        assertEquals(DriveErrorKind.DENIED, kindOf { drive { Answer("""{"access_token":"a","refresh_token":"refresh","scope":"openid"}""") }.checkSignIn("id", "secret", code) })
        assertEquals(DriveErrorKind.BAD_CLIENT, kindOf { drive { Answer("""{"error":"invalid_client"}""", 401) }.checkSignIn("id", "secret", code) })
        assertEquals(DriveErrorKind.EXPIRED, kindOf { drive { Answer("""{"error":"expired_token"}""", 400) }.checkSignIn("id", "secret", code) })
    }

    @Test
    fun `a recording is sent to the folder of the app with its key`() = runBlocking {
        val client = drive { r ->
            when {
                "token" in r.url.encodedPath -> Answer("""{"access_token":"a","expires_in":3600}""")
                "upload" in r.url.encodedPath -> Answer("""{"id":"file-1"}""")
                r.method == "POST" -> Answer("""{"id":"folder-1"}""")
                else -> Answer("""{"files":[]}""")
            }
        }
        val file = File.createTempFile("voice", ".m4a").apply { writeText("sound") }
        try {
            assertEquals("file-1", client.upload(access, file, "Тема - Урок (1).m4a", "k1", "{}"))
            assertTrue(sent.last().second.let { "folder-1" in it && "k1" in it && "sound" in it })
            client.upload(access, file, "n", "k2", "{}")
            assertEquals("the token and the folder are asked for once", 1, sent.count { "token" in it.first.url.encodedPath })
            assertEquals(5, sent.size)
        } finally {
            file.delete()
        }
    }

    @Test
    fun `trouble with Drive is told apart`() {
        fun failing(code: Int, body: String) = drive { r -> if ("token" in r.url.encodedPath) Answer("""{"access_token":"a"}""") else Answer(body, code) }
        assertEquals(DriveErrorKind.FULL, kindOf { failing(403, """{"error":{"message":"m","errors":[{"reason":"storageQuotaExceeded"}]}}""").files(access) })
        assertEquals(DriveErrorKind.API_OFF, kindOf { failing(403, """{"error":{"message":"m","errors":[{"reason":"accessNotConfigured"}]}}""").space(access) })
        assertEquals(DriveErrorKind.SIGNED_OUT, kindOf { failing(401, "{}").space(access) })
        assertEquals(DriveErrorKind.SIGNED_OUT, kindOf { drive { Answer("""{"error":"invalid_grant"}""", 400) }.space(access) })
        assertNull("a file that is gone already", kindOf { failing(404, "{}").delete(access, "x") })
    }
}
