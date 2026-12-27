package com.warfarellen.netops.arena.data.ai.voice

import com.warfarellen.netops.arena.model.AiLanguage
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiBalance
import com.warfarellen.netops.arena.data.ai.AiCall
import com.warfarellen.netops.arena.data.ai.AiErrorKind
import com.warfarellen.netops.arena.data.ai.AiErrors
import com.warfarellen.netops.arena.data.ai.AiException
import com.warfarellen.netops.arena.data.ai.AiRun
import com.warfarellen.netops.arena.data.ai.AiService
import com.warfarellen.netops.arena.data.ai.LlmHttp
import com.warfarellen.netops.arena.data.ai.StreamText
import com.warfarellen.netops.arena.data.ai.TokenUsage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream

/** A text read aloud, as the service sent it. */
class VoiceAudio(val data: ByteArray, val format: Format, /** Known only for [Format.PCM]. */ val sampleRate: Int = 0) {
    /** [PCM]: 16-bit little-endian mono samples without a header. */
    enum class Format(val extension: String) { MP3("mp3"), WAV("wav"), OGG("ogg"), PCM("pcm") }

    companion object {
        private const val USUAL_RATE = 24_000
        private val rate = Regex("""rate=(\d+)""")

        /** Servers do not always name the format they send, so the first bytes decide. */
        internal fun of(data: ByteArray, contentType: String?): VoiceAudio {
            fun starts(text: String) = data.size >= text.length && text.indices.all { data[it].toInt() == text[it].code }
            val format = when {
                starts("RIFF") -> Format.WAV
                starts("OggS") -> Format.OGG
                starts("ID3") || (data.size > 1 && data[0] == 0xFF.toByte() && (data[1].toInt() and 0xE0) == 0xE0 && "pcm" !in contentType.orEmpty()) -> Format.MP3
                // Bare samples may begin with any byte, so a type that says "sound" is believed.
                starts("{") && !contentType.orEmpty().startsWith("audio") -> throw AiErrors.inBody("API", JSONObject(data.decodeToString())) ?: AiErrors.empty()
                data.isEmpty() -> throw AiErrors.empty()
                else -> Format.PCM
            }
            return VoiceAudio(data, format, if (format == Format.PCM) rate.find(contentType.orEmpty())?.groupValues?.get(1)?.toInt() ?: USUAL_RATE else 0)
        }
    }
}

/** The models and voices a service names for a key. */
data class VoiceCatalog(val models: List<String> = emptyList(), val voices: List<VoiceChoice> = emptyList())

/** A limit in the words of the service itself, taken from its refusal. */
data class StatedLimit(val value: Long, val isPerDay: Boolean, val isTokens: Boolean) {
    companion object {
        /** Google lists the limits that were hit in the body of the error; other services do not. */
        fun of(body: String): List<StatedLimit> {
            val details = runCatching { JSONObject(body).getJSONObject("error").getJSONArray("details") }.getOrNull() ?: return emptyList()
            return (0 until details.length()).mapNotNull { details.optJSONObject(it)?.optJSONArray("violations") }.flatMap { list ->
                (0 until list.length()).mapNotNull { i ->
                    val o = list.optJSONObject(i) ?: return@mapNotNull null
                    val id = o.optString("quotaId")
                    val value = o.optString("quotaValue").toLongOrNull()
                    if (value == null || !("PerDay" in id || "PerMinute" in id)) null
                    else StatedLimit(value, "PerDay" in id, "Token" in id || "token" in o.optString("quotaMetric"))
                }
            }.distinct()
        }
    }
}

/** Asks voice services to read a text aloud. Every request goes to [onCall], like the ones to text models. */
class VoiceClient internal constructor(private val http: LlmHttp) {
    constructor() : this(LlmHttp())

    /** For tests: [http] answers instead of the services. */
    constructor(http: OkHttpClient) : this(LlmHttp(http, 1))

    @Volatile var onCall: (suspend (AiCall) -> Unit)? = null

    private val json = "application/json; charset=utf-8".toMediaType()

    suspend fun read(voice: VoiceModel, text: String): Result<VoiceAudio> = withContext(Dispatchers.IO) {
        if (!voice.isConfigured) return@withContext Result.failure(AiErrors.notConfigured())
        val startedAt = System.currentTimeMillis()
        val start = System.nanoTime()
        var usage: TokenUsage? = null
        var result: Result<VoiceAudio>? = null
        var durationMs: Long? = null
        try {
            val (audio, counted) = ask(voice, text)
            durationMs = (System.nanoTime() - start) / 1_000_000
            result = Result.success(audio)
            usage = counted()
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: org.json.JSONException) {
            Result.failure<VoiceAudio>(AiException(AiErrorKind.WRONG_ADDRESS, "The server did not answer like a voice API: ${e.message.orEmpty().take(180)}", e)).also { result = it }
        } catch (e: IllegalArgumentException) {
            Result.failure<VoiceAudio>(AiException(AiErrorKind.WRONG_ADDRESS, "The address is not a URL: ${e.message.orEmpty().take(180)}", e)).also { result = it }
        } catch (e: Exception) {
            Result.failure<VoiceAudio>(AiErrors.of(e)).also { result = it }
        } finally {
            onCall?.let { log ->
                val call = AiCall(
                    run = currentCoroutineContext()[AiRun], activity = AiActivity.VOICE, host = voice.host, model = voice.modelName.trim(),
                    startedAtMillis = startedAt, durationMs = durationMs ?: ((System.nanoTime() - start) / 1_000_000), usage = usage,
                    isStopped = result == null, error = result?.exceptionOrNull() as? AiException
                )
                withContext(NonCancellable) { runCatching { log(call) } }
            }
        }
    }

    /** The sound and a function that finds out what it cost: one service has to be asked for that apart. */
    private suspend fun ask(voice: VoiceModel, text: String): Pair<VoiceAudio, suspend () -> TokenUsage?> {
        val base = voice.baseUrl.trim().trimEnd('/')
        val characters = TokenUsage(characters = text.length)
        return when (voice.api) {
            VoiceApi.GEMINI -> {
                val part = JSONObject().put("text", text)
                if (voice.hasStyle && voice.style.isNotBlank()) part.put("speech_metadata", JSONObject().put("style", voice.style.trim()))
                val body = JSONObject()
                    .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(part))))
                    .put(
                        "generationConfig", JSONObject().put("responseModalities", JSONArray().put("AUDIO")).put(
                            "speechConfig",
                            JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice.voice.trim())))
                        )
                    )
                val reply = JSONObject(post("$base/v1beta/models/${voice.modelName.trim()}:generateContent", voice, body).bytes.decodeToString())
                val candidate = reply.optJSONArray("candidates")?.optJSONObject(0)
                val reason = candidate?.optString("finishReason") ?: reply.optJSONObject("promptFeedback")?.optString("blockReason")
                // A recording that was cut off would silently lose a part of the lesson.
                AiErrors.finish(reason)?.let { throw it }
                val parts = candidate?.optJSONObject("content")?.optJSONArray("parts") ?: throw AiErrors.empty(reason)
                val pieces = (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optJSONObject("inlineData") }
                if (pieces.isEmpty()) throw AiErrors.empty(reason)
                val audio = VoiceAudio.of(joined(pieces.map { it.getString("data") }), pieces.first().optString("mimeType"))
                audio to { TokenUsage.of(reply, StreamText.Format.GEMINI)?.copy(characters = text.length) }
            }
            VoiceApi.OPENAI -> {
                // OpenRouter passes the format on, and these models give nothing but bare samples.
                val format = if (voice.service == VoiceService.OPENROUTER && PCM_ONLY.any { voice.modelName.startsWith(it) }) "pcm" else "mp3"
                val body = JSONObject().put("model", voice.modelName.trim()).put("input", text).put("voice", voice.voice.trim()).put("response_format", format)
                if (voice.hasStyle && voice.style.isNotBlank()) body.put("instructions", voice.style.trim())
                val reply = post("$base/audio/speech", voice, body)
                val id = reply.headers["X-Generation-Id"]
                VoiceAudio.of(reply.bytes, reply.headers["Content-Type"]) to {
                    if (voice.service == VoiceService.OPENROUTER && id != null) billed(base, voice, id, text.length) else characters
                }
            }
            VoiceApi.ELEVENLABS -> {
                val body = JSONObject().put("text", text).put("model_id", voice.modelName.trim())
                // This one finds out the language itself and refuses the field.
                if ("multilingual_v2" !in voice.modelName) body.put("language_code", AppLanguage.current.tag)
                val reply = post("$base/text-to-speech/${voice.voice.trim()}?output_format=mp3_44100_64", voice, body)
                VoiceAudio.of(reply.bytes, reply.headers["Content-Type"]) to { characters }
            }
            VoiceApi.FISH -> {
                // Words in square brackets are directions for the voice there.
                val asked = text.replace('[', '(').replace(']', ')')
                val body = JSONObject().put("text", asked).put("reference_id", voice.voice.trim()).put("format", "mp3").put("mp3_bitrate", 64)
                val reply = post("$base/v1/tts", voice, body)
                VoiceAudio.of(reply.bytes, reply.headers["Content-Type"]) to { TokenUsage(characters = asked.encodeToByteArray().size) }
            }
            VoiceApi.YANDEX -> {
                val body = JSONObject().put("text", text).put("hints", JSONArray().put(JSONObject().put("voice", voice.voice.trim())))
                    .put("outputAudioSpec", JSONObject().put("containerAudio", JSONObject().put("containerAudioType", "MP3")))
                    // Without it a request may not be longer than 250 characters.
                    .put("unsafeMode", true)
                val chunks = objects(post("$base/tts/v3/utteranceSynthesis", voice, body).bytes.decodeToString()).mapNotNull { o ->
                    AiErrors.inBody("Yandex", o)?.let { throw it }
                    (o.optJSONObject("result") ?: o).optJSONObject("audioChunk")?.optString("data")?.takeIf { it.isNotEmpty() }
                }
                val blocks = (text.length + YANDEX_BLOCK - 1) / YANDEX_BLOCK
                VoiceAudio.of(joined(chunks), null) to { TokenUsage(characters = blocks * YANDEX_BLOCK) }
            }
            VoiceApi.GROK -> {
                val body = JSONObject().put("text", text).put("voice_id", voice.voice.trim()).put("language", AppLanguage.current.tag)
                    .put("output_format", JSONObject().put("codec", "mp3").put("sample_rate", 24_000).put("bit_rate", 64_000))
                val reply = post("$base/tts", voice, body)
                VoiceAudio.of(reply.bytes, reply.headers["Content-Type"]) to { characters }
            }
            VoiceApi.MINIMAX -> {
                val body = JSONObject().put("model", voice.modelName.trim()).put("text", text).put("stream", false).put("language_boost", AiLanguage.nameOf(AppLanguage.current.locale))
                    .put("voice_setting", JSONObject().put("voice_id", voice.voice.trim()))
                    .put("audio_setting", JSONObject().put("format", "mp3").put("sample_rate", 32_000).put("bitrate", 64_000))
                val reply = JSONObject(post("$base/t2a_v2", voice, body).bytes.decodeToString())
                miniMaxError(reply)?.let { throw it }
                val hex = reply.optJSONObject("data")?.optString("audio").orEmpty().ifEmpty { throw AiErrors.empty() }
                val billed = reply.optJSONObject("extra_info")?.optInt("usage_characters") ?: 0
                VoiceAudio.of(hex.decodeHex().toByteArray(), null) to { TokenUsage(characters = if (billed > 0) billed else text.length) }
            }
        }
    }

    private fun joined(base64: List<String>): ByteArray = ByteArrayOutputStream().also { out ->
        base64.forEach { out.write((it.decodeBase64() ?: throw AiException(AiErrorKind.BAD_ANSWER, "The sound is not base64")).toByteArray()) }
    }.toByteArray()

    /** Yandex sends one JSON object after another. */
    private fun objects(text: String): List<JSONObject> {
        val tokens = JSONTokener(text)
        return buildList {
            while (tokens.nextClean() != 0.toChar()) {
                tokens.back()
                add(tokens.nextValue() as? JSONObject ?: throw org.json.JSONException("Not an object"))
            }
        }
    }

    /** MiniMax answers with code 200 whatever happens. */
    private fun miniMaxError(reply: JSONObject): AiException? {
        val status = reply.optJSONObject("base_resp") ?: return null
        val kind = when (status.optInt("status_code")) {
            0 -> return null
            1002, 1039 -> AiErrorKind.RATE_LIMIT
            1004, 2049 -> AiErrorKind.BAD_KEY
            1008 -> AiErrorKind.NO_BALANCE
            1001 -> AiErrorKind.TIMEOUT
            2013 -> AiErrorKind.BAD_REQUEST
            else -> AiErrorKind.UNKNOWN
        }
        return AiException(kind, "MiniMax ${status.optInt("status_code")}: ${status.optString("status_msg").take(180)}")
    }

    /** OpenRouter names the cost of a request a moment after it. */
    private suspend fun billed(base: String, voice: VoiceModel, id: String, characters: Int): TokenUsage {
        val fallback = TokenUsage(characters = characters)
        repeat(BILL_ATTEMPTS) { attempt ->
            delay(BILL_DELAY_MS * (attempt + 1))
            val reply = runCatching { http.execute(request("$base/generation?id=$id", voice).get().build()) }
                .getOrElse { if (it is CancellationException) throw it else return fallback }
            if (reply.isSuccessful) {
                val data = runCatching { JSONObject(reply.body).getJSONObject("data") }.getOrNull() ?: return fallback
                return TokenUsage(
                    input = data.optInt("native_tokens_prompt"), output = data.optInt("native_tokens_completion"),
                    costUsd = data.optDouble("total_cost").takeIf { it.isFinite() }, characters = characters
                )
            }
            if (reply.code != 404) return fallback
        }
        return fallback
    }

    /** What the service offers for the key of [voice]; services with a fixed list are not asked. */
    suspend fun catalog(voice: VoiceModel): Result<VoiceCatalog> = asking {
        val base = voice.baseUrl.trim().trimEnd('/')
        when (voice.api) {
            VoiceApi.GEMINI -> VoiceCatalog(
                list(get("$base/v1beta/models?pageSize=1000", voice), "models").map { it.optString("name").removePrefix("models/") }.filter { "tts" in it },
                VoiceService.GEMINI.voices
            )
            VoiceApi.OPENAI -> if (voice.service == VoiceService.OPENROUTER) {
                val models = list(get("$base/models?output_modalities=speech", voice), "data")
                val names = models.firstOrNull { it.optString("id") == voice.modelName.trim() }?.optJSONArray("supported_voices")
                val voices = names?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                val known = VoiceService.GEMINI.voices.associateBy { it.id }
                VoiceCatalog(models.map { it.optString("id") }.sorted(), ownFirst(voices).map { known[it] ?: VoiceChoice(it) })
            } else {
                // Not a part of the format, but many servers have it.
                val voices = runCatching { JSONObject(get("$base/audio/voices", voice)).getJSONArray("voices") }
                    .getOrElse { if (it is CancellationException) throw it else JSONArray() }
                VoiceCatalog(
                    list(get("$base/models", voice), "data").map { it.optString("id") },
                    (0 until voices.length()).mapNotNull { i ->
                        val o = voices.optJSONObject(i)
                        if (o == null) voices.optString(i).takeIf { it.isNotBlank() }?.let { VoiceChoice(it) }
                        else o.optString("id").ifBlank { o.optString("name") }.takeIf { it.isNotBlank() }?.let { VoiceChoice(it, o.optString("name").ifBlank { it }) }
                    }
                )
            }
            VoiceApi.ELEVENLABS -> {
                val models = JSONArray(get("$base/models", voice))
                VoiceCatalog(
                    (0 until models.length()).mapNotNull { models.optJSONObject(it) }.filter { it.optBoolean("can_do_text_to_speech") }.map { it.optString("model_id") },
                    list(get("$base/voices", voice), "voices").map { VoiceChoice(it.optString("voice_id"), it.optString("name")) }
                )
            }
            VoiceApi.FISH -> {
                // The open library is full of copies of famous people's voices, so only voices made by description and
                // licensed ones are offered, after the player's own.
                val found = list(get("$base/model?self=true&page_size=100", voice), "items") +
                    list(get("$base/model?language=${AppLanguage.current.tag}&source=voice_design&source=licensed&page_size=100", voice), "items")
                VoiceCatalog(VoiceService.FISH.models.map { it.name }, found.map { VoiceChoice(it.optString("_id"), it.optString("title").trim()) })
            }
            VoiceApi.GROK -> VoiceCatalog(
                VoiceService.GROK.models.map { it.name },
                list(get("$base/tts/voices", voice), "voices").map { VoiceChoice(it.optString("voice_id"), it.optString("name")) }
            )
            VoiceApi.YANDEX, VoiceApi.MINIMAX -> VoiceCatalog(voice.service?.models.orEmpty().map { it.name }, voice.service?.voices.orEmpty())
        }
    }

    /** What is left on the key; null when the service has no such request. */
    suspend fun balance(voice: VoiceModel): Result<AiBalance>? = when {
        voice.apiKey.isBlank() -> null
        voice.service == VoiceService.ELEVENLABS -> asking {
            val o = JSONObject(get("${voice.baseUrl.trim().trimEnd('/')}/user/subscription", voice))
            AiBalance.Characters(
                o.getLong("character_count"), o.getLong("character_limit"), o.optLong("next_character_count_reset_unix").takeIf { it > 0 }?.times(1000)
            )
        }
        voice.service == VoiceService.FISH -> asking {
            val o = JSONObject(get("${voice.baseUrl.trim().trimEnd('/')}/wallet/self/api-credit", voice))
            AiBalance.Left(listOf(AiBalance.Amount(o.getString("credit").toDouble(), "USD")))
        }
        voice.service == VoiceService.OPENROUTER -> asking { AiBalance.parse(AiService.OPENROUTER, get(AiBalance.path(AiService.OPENROUTER)!!, voice)) }
        else -> null
    }

    private suspend fun <T> asking(block: suspend () -> T): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            Result.failure(AiException(AiErrorKind.WRONG_ADDRESS, e.message.orEmpty(), e))
        } catch (e: Exception) {
            Result.failure(AiErrors.of(e))
        }
    }

    private fun list(body: String, name: String): List<JSONObject> {
        val array = JSONObject(body).optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }

    /** Voices made for the language of the app come first. */
    private fun ownFirst(voices: List<String>): List<String> {
        val name = if (AppLanguage.current == AppLanguage.RU) "Russian" else "English"
        return voices.sortedByDescending { it.startsWith("${AppLanguage.current.tag}-") || it.startsWith(name) }
    }

    private fun request(url: String, voice: VoiceModel): Request.Builder = Request.Builder().url(url).apply {
        val key = voice.apiKey.trim()
        if (key.isEmpty()) return@apply
        when (voice.api) {
            VoiceApi.GEMINI -> header("x-goog-api-key", key)
            VoiceApi.ELEVENLABS -> header("xi-api-key", key)
            VoiceApi.YANDEX -> header("Authorization", "Api-Key $key")
            VoiceApi.FISH -> header("Authorization", "Bearer $key").header("model", voice.modelName.trim())
            else -> header("Authorization", "Bearer $key")
        }
    }

    private suspend fun post(url: String, voice: VoiceModel, body: JSONObject): LlmHttp.Reply {
        val reply = http.execute(request(url, voice).post(body.toString().toRequestBody(json)).build(), binary = true)
        if (!reply.isSuccessful) throw AiErrors.http(voice.service?.titleRu ?: "API", reply.code, reply.body)
        return reply
    }

    private suspend fun get(url: String, voice: VoiceModel): String {
        val reply = http.execute(request(url, voice).get().build())
        if (!reply.isSuccessful) throw AiErrors.http(voice.service?.titleRu ?: "API", reply.code, reply.body)
        return reply.body
    }

    companion object {
        /** SpeechKit bills every started block of so many characters. */
        const val YANDEX_BLOCK = 250
        private val PCM_ONLY = listOf("google/", "heygen/")
        private const val BILL_ATTEMPTS = 3
        private const val BILL_DELAY_MS = 700L

        /** Between texts read in one request, so that the recording can be cut. Three: a single one is often ignored. */
        const val LONG_PAUSE = "\n\n<long pause> <long pause> <long pause>\n\n"

        /** A name for a recording that depends on the text and on the sound of the voice. */
        fun keyOf(voice: VoiceModel, text: String): String = "${voice.fingerprint}\n$text".encodeToByteArray().toByteString().sha256().hex()
    }
}
