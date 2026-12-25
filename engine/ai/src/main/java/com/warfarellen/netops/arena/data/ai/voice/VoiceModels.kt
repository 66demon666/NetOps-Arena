package com.warfarellen.netops.arena.data.ai.voice

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModelTier
import com.warfarellen.netops.arena.data.ai.AiPresetModel
import com.warfarellen.netops.arena.data.ai.AiPrice
import com.warfarellen.netops.arena.data.ai.AiService
import org.json.JSONArray
import org.json.JSONObject

/** How a service is asked to read a text aloud. */
enum class VoiceApi { GEMINI, OPENAI, ELEVENLABS, FISH, YANDEX, GROK, MINIMAX }

/** A voice of a service: the name it is asked for by, and what the player reads. */
data class VoiceChoice(val id: String, val title: String = id)

/**
 * Services that read Russian aloud, after their docs as of December 2026. OpenAI itself is not here: its speech models
 * are switched off on 2027-01-06. A server of the player's own usually speaks the format of OpenAI, see [VoiceModel.service].
 */
enum class VoiceService(
    val titleRu: String,
    val api: VoiceApi,
    val baseUrl: String,
    val keyUrl: String,
    /** The first one is filled in by default. */
    val models: List<AiPresetModel>,
    /** The first one is filled in by default. The rest may be asked for with a key, see [VoiceClient.catalog]. */
    val voices: List<VoiceChoice>,
    val keyHintRu: String? = null
) {
    GEMINI(
        "Google Gemini", VoiceApi.GEMINI, AiService.GEMINI.baseUrl, AiService.GEMINI.keyUrl,
        listOf(AiPresetModel("gemini-3.8-flash-tts", AiModelTier.BALANCED), AiPresetModel("gemini-3.8-flash-lite-tts", AiModelTier.FAST)),
        GEMINI_VOICES
    ),
    OPENROUTER(
        "OpenRouter", VoiceApi.OPENAI, AiService.OPENROUTER.baseUrl, AiService.OPENROUTER.keyUrl,
        listOf(
            "google/gemini-3.8-flash-tts", "google/gemini-3.8-flash-lite-tts", "microsoft/mai-voice-2.1", "elevenlabs/eleven-v4-turbo",
            "x-ai/grok-voice-tts-1.0", "minimax/speech-2.8-turbo"
        ).map { AiPresetModel(it) },
        GEMINI_VOICES,
        "Один ключ для голосов разных компаний. У каждой модели свои голоса: выберите модель, потом загрузите список голосов."
    ),
    ELEVENLABS(
        "ElevenLabs", VoiceApi.ELEVENLABS, "https://api.elevenlabs.io/v1", "https://elevenlabs.io/app/settings/api-keys",
        listOf(
            AiPresetModel("eleven_v4_turbo", AiModelTier.BALANCED), AiPresetModel("eleven_v4", AiModelTier.STRONG),
            AiPresetModel("eleven_flash_v2_5", AiModelTier.FAST), AiPresetModel("eleven_multilingual_v2")
        ),
        listOf(VoiceChoice("JBFqnCBsd6RMkjVDRZzb", "George"), VoiceChoice("EXAVITQu4vr4xnSDxMaL", "Sarah")),
        "Ключу нужны права на синтез речи, список голосов и данные пользователя: по ним видно остаток символов."
    ),
    FISH(
        "Fish Audio", VoiceApi.FISH, "https://api.fish.audio", "https://fish.audio/app/api-keys/",
        // The free one is the same model within what the service calls fair use.
        listOf(AiPresetModel("s3-pro-free", AiModelTier.BALANCED), AiPresetModel("s3-pro", AiModelTier.BALANCED)),
        // Voices the service has made itself.
        listOf(
            VoiceChoice("e2e94a830c6143f3a2ab60e1b0d16aec", "Максим, мужской, учитель"), VoiceChoice("4c8bbaafa0be4b6bb2cc81bfa84326ef", "Павел, мужской, глубокий"),
            VoiceChoice("55ece81d65564775ab448bab3b525599", "Игорь, мужской, спокойный"), VoiceChoice("de9a2c99fcee4dfbbaec90327eab36d8", "Егор, мужской, спокойный"),
            VoiceChoice("b871e425b6c0442baa5cf73f6c336bbe", "Артём, мужской, чёткий"), VoiceChoice("3e18ecf10d624b01a936dcc3308e8dfa", "Алексей, мужской, дружелюбный"),
            VoiceChoice("6d23d3209d6849e0b24ddae6f734afe9", "Екатерина, женский, деловой"), VoiceChoice("911cdc7841634850ba72d88f5ed8c576", "Кира, женский, мягкий"),
            VoiceChoice("bf75c2e80b0e441485eeec20330a75fa", "Полина, женский, чёткий"), VoiceChoice("eaa6d52cef3348c9b186df4d9f828449", "Надежда, женский, тёплый")
        ),
        "Модель s3-pro-free бесплатна в пределах разумного использования. Другой голос: загрузите список или вставьте ID со страницы голоса на fish.audio."
    ),
    YANDEX(
        "Yandex SpeechKit", VoiceApi.YANDEX, "https://tts.api.cloud.yandex.net", "https://console.yandex.cloud",
        listOf(AiPresetModel(YANDEX_MODEL)),
        listOf(
            VoiceChoice("marina", "Марина"), VoiceChoice("alexander", "Александр"), VoiceChoice("kirill", "Кирилл"), VoiceChoice("anton", "Антон"),
            VoiceChoice("dasha", "Даша"), VoiceChoice("julia", "Юлия"), VoiceChoice("lera", "Лера"), VoiceChoice("masha", "Маша"),
            VoiceChoice("filipp", "Филипп"), VoiceChoice("ermil", "Ермил"), VoiceChoice("zahar", "Захар"), VoiceChoice("jane", "Джейн"), VoiceChoice("omazh", "Омаж")
        ),
        "Нужен API-ключ сервисного аккаунта с ролью ai.speechkit-tts.user."
    ),
    GROK(
        "xAI Grok", VoiceApi.GROK, "https://api.grok.com/v1", AiService.GROK.keyUrl,
        listOf(AiPresetModel(GROK_MODEL)),
        listOf(VoiceChoice("leo", "Leo"), VoiceChoice("rex", "Rex"), VoiceChoice("sal", "Sal"), VoiceChoice("ara", "Ara"), VoiceChoice("eve", "Eve"))
    ),
    MINIMAX(
        "MiniMax", VoiceApi.MINIMAX, AiService.MINIMAX.baseUrl, AiService.MINIMAX.keyUrl,
        listOf(AiPresetModel("speech-2.8-turbo", AiModelTier.FAST), AiPresetModel("speech-2.8-hd", AiModelTier.STRONG)),
        listOf(
            VoiceChoice("Russian_ReliableMan", "Reliable Man, мужской"), VoiceChoice("Russian_AttractiveGuy", "Attractive Guy, мужской"),
            VoiceChoice("Russian_HandsomeChildhoodFriend", "Childhood Friend, мужской"), VoiceChoice("Russian_Bad-temperedBoy", "Bad-tempered Boy, мужской"),
            VoiceChoice("Russian_BrightHeroine", "Bright Queen, женский"), VoiceChoice("Russian_AmbitiousWoman", "Ambitious Woman, женский"),
            VoiceChoice("Russian_PessimisticGirl", "Pessimistic Girl, женский"), VoiceChoice("Russian_CrazyQueen", "Crazy Girl, женский")
        )
    );

    /** The address decides which service a voice belongs to, as with text models. */
    internal val host: String get() = AiService.hostOf(baseUrl)

    /** Services without a choice of models get a name only for the log. */
    val hasModels: Boolean get() = models.size > 1

    companion object {
        fun byHost(host: String): VoiceService? = entries.firstOrNull { it.host == host }
    }
}

private const val YANDEX_MODEL = "speechkit-tts-v3"
private const val GROK_MODEL = "grok-tts"

/** The characters of the voices are Google's own words from its docs. */
private val GEMINI_VOICES: List<VoiceChoice> = listOf(
    Triple("Charon", true, "рассказчик"), Triple("Iapetus", true, "чёткий"), Triple("Rasalgethi", true, "рассказчик"), Triple("Sadaltager", true, "знающий"),
    Triple("Schedar", true, "ровный"), Triple("Orus", true, "твёрдый"), Triple("Alnilam", true, "твёрдый"), Triple("Achird", true, "дружелюбный"),
    Triple("Algieba", true, "мягкий"), Triple("Umbriel", true, "спокойный"), Triple("Zubenelgenubi", true, "непринуждённый"), Triple("Algenib", true, "с хрипотцой"),
    Triple("Enceladus", true, "с придыханием"), Triple("Puck", true, "бодрый"), Triple("Sadachbia", true, "живой"), Triple("Fenrir", true, "взволнованный"),
    Triple("Kore", false, "твёрдый"), Triple("Sulafat", false, "тёплый"), Triple("Erinome", false, "чёткий"), Triple("Gacrux", false, "зрелый"),
    Triple("Vindemiatrix", false, "нежный"), Triple("Achernar", false, "мягкий"), Triple("Despina", false, "мягкий"), Triple("Callirrhoe", false, "спокойный"),
    Triple("Aoede", false, "лёгкий"), Triple("Autonoe", false, "яркий"), Triple("Zephyr", false, "яркий"), Triple("Laomedeia", false, "бодрый"),
    Triple("Leda", false, "юный"), Triple("Pulcherrima", false, "напористый")
).map { (name, isMale, character) -> VoiceChoice(name, "$name, ${if (isMale) "мужской" else "женский"}, $character") }

/** One saved voice: the service, the key, the model and who reads. */
@Immutable
data class VoiceModel(
    val id: String = AiModel.newId(),
    val api: VoiceApi = VoiceApi.GEMINI,
    val baseUrl: String = VoiceService.GEMINI.baseUrl,
    val apiKey: String = "",
    val modelName: String = VoiceService.GEMINI.models.first().name,
    val voice: String = VoiceService.GEMINI.voices.first().id,
    /** What the player reads instead of [voice], which is a code in some services. */
    val voiceTitle: String = VoiceService.GEMINI.voices.first().title,
    /** How to read, in the player's words; sent only where [hasStyle]. */
    val style: String = DEFAULT_STYLE
) {
    /** null: a server typed in by hand. */
    val service: VoiceService? get() = VoiceService.byHost(host)?.takeIf { it.api == api }
    val host: String get() = AiService.hostOf(baseUrl)
    val endpoint: Pair<VoiceApi, String> get() = api to baseUrl.trim().trimEnd('/')

    /** A server of one's own may work without a key. */
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && modelName.isNotBlank() && voice.isNotBlank() && (apiKey.isNotBlank() || service == null)

    /** Whether the model can be told in words how to read. */
    val hasStyle: Boolean
        get() = when (api) {
            VoiceApi.GEMINI -> GEMINI_WITH_STYLE.containsMatchIn(modelName)
            // Fish Audio answers in the format of OpenAI too, but refuses this field.
            VoiceApi.OPENAI -> host != VoiceService.FISH.host && (service == null || "gemini" in modelName)
            else -> false
        }

    /**
     * Whether several texts are better read in one request: the free plan of Google allows 10 requests a day whatever
     * their length. Needs a voice that understands [VoiceClient.LONG_PAUSE] and sends samples that can be cut.
     */
    val canJoin: Boolean get() = api == VoiceApi.GEMINI && hasStyle

    /** Short name for lists: "Charon · gemini-3.8-flash-tts". */
    val title: String get() = "${voiceTitle.ifBlank { voice }.substringBefore(',')} · $modelName"

    /** Everything that changes the sound: the same text with the same fingerprint need not be read again. */
    val fingerprint: String get() = listOf(api.name, host, modelName, voice, if (hasStyle) style.trim() else "").joinToString("|")

    fun at(service: VoiceService): VoiceModel {
        val first = service.voices.first()
        return copy(api = service.api, baseUrl = service.baseUrl, modelName = service.models.first().name, voice = first.id, voiceTitle = first.title)
    }

    /** Leaves the services: everything is typed by hand. */
    fun manual(api: VoiceApi): VoiceModel = copy(api = api, baseUrl = "", modelName = "", voice = "", voiceTitle = "", style = "")

    companion object {
        const val DEFAULT_STYLE = "Спокойный дружелюбный преподаватель, ровный темп, паузы между мыслями"
        /** Older models of Google refuse the field. */
        private val GEMINI_WITH_STYLE = Regex("""gemini-(3\.[89]|[4-9])""")
    }
}

enum class VoiceStorage { PHONE, DRIVE }

/**
 * The player's own Google client and the sign-in made with it. Google lets an app to Drive only under a client of its
 * own, and this app has none.
 */
@Immutable
data class DriveAccess(val clientId: String, val clientSecret: String, val refreshToken: String = "") {
    val isSignedIn: Boolean get() = refreshToken.isNotBlank()

    /** Never shown and never logged. */
    override fun toString(): String = "DriveAccess(isSignedIn=$isSignedIn)"

    internal fun encode(): String = JSONObject().put("id", clientId).put("secret", clientSecret).put("refresh", refreshToken).toString()

    companion object {
        internal fun decode(raw: String): DriveAccess? = runCatching { JSONObject(raw) }.getOrNull()?.let {
            DriveAccess(it.optString("id"), it.optString("secret"), it.optString("refresh"))
        }?.takeIf { it.clientId.isNotBlank() }
    }
}

/** How theory is read aloud and where the recordings live. */
@Immutable
data class VoiceSettings(
    val voices: List<VoiceModel> = emptyList(),
    /** null: the voice of the phone. */
    val activeId: String? = null,
    /** Without a network or over a limit the phone's voice goes on reading; otherwise the player stops. */
    val usePhoneOnFailure: Boolean = true,
    /** How much space recordings may take on the phone; 0 = any. */
    val limitMb: Int = DEFAULT_LIMIT_MB,
    val storage: VoiceStorage = VoiceStorage.PHONE,
    /** Kept apart and encrypted. */
    val drive: DriveAccess? = null
) {
    /** The voice that reads; null = the phone's one. */
    val active: VoiceModel? get() = voices.firstOrNull { it.id == activeId }?.takeIf { it.isConfigured }

    /** A voice the player has just added is the one they want to hear. */
    fun save(voice: VoiceModel): VoiceSettings =
        if (voices.any { it.id == voice.id }) copy(voices = voices.map { if (it.id == voice.id) voice else it })
        else copy(voices = voices + voice, activeId = voice.id)

    fun remove(id: String): VoiceSettings = copy(voices = voices.filter { it.id != id }, activeId = activeId?.takeIf { it != id })

    fun choose(id: String?): VoiceSettings = copy(activeId = id?.takeIf { voices.any { v -> v.id == it } })

    /** Without keys and without the access to Drive. */
    fun encode(): String = JSONObject()
        .put("active", activeId.orEmpty()).put("phoneOnFailure", usePhoneOnFailure).put("limitMb", limitMb).put("storage", storage.name)
        .put("voices", JSONArray().also { out ->
            voices.forEach { v ->
                out.put(
                    JSONObject().put("id", v.id).put("api", v.api.name).put("baseUrl", v.baseUrl).put("model", v.modelName)
                        .put("voice", v.voice).put("title", v.voiceTitle).put("style", v.style)
                )
            }
        }).toString()

    companion object {
        const val DEFAULT_LIMIT_MB = 500

        /** The text may come from a data copy file, so entries that make no sense are skipped. */
        fun decode(raw: String?): VoiceSettings {
            val o = runCatching { JSONObject(raw.orEmpty()) }.getOrNull() ?: return VoiceSettings()
            val list = o.optJSONArray("voices") ?: JSONArray()
            val voices = (0 until list.length()).mapNotNull { i ->
                val v = list.optJSONObject(i) ?: return@mapNotNull null
                val api = VoiceApi.entries.firstOrNull { it.name == v.optString("api") } ?: return@mapNotNull null
                VoiceModel(
                    id = v.optString("id").ifBlank { return@mapNotNull null }, api = api, baseUrl = v.optString("baseUrl"),
                    modelName = v.optString("model"), voice = v.optString("voice"), voiceTitle = v.optString("title"), style = v.optString("style")
                )
            }.distinctBy { it.id }
            return VoiceSettings(
                voices = voices,
                activeId = o.optString("active").takeIf { id -> voices.any { it.id == id } },
                usePhoneOnFailure = o.optBoolean("phoneOnFailure", true),
                limitMb = o.optInt("limitMb", DEFAULT_LIMIT_MB).coerceAtLeast(0),
                storage = VoiceStorage.entries.firstOrNull { it.name == o.optString("storage") } ?: VoiceStorage.PHONE
            )
        }
    }
}

/** List prices of the voices from the docs of the services as of 2026-12-25. ElevenLabs is not here: its price depends on the plan. */
internal object VoicePrices {
    /** 2027-01-01 00:00 in California: Google doubles the prices. */
    private const val GEMINI_RISE_MILLIS = 1_798_790_400_000L

    /** $0.0013327867 for every started 250 characters, without VAT. */
    private val YANDEX = AiPrice(0.0, 0.0, 0.0, characters = 0.0013327867 * 1_000_000 / VoiceClient.YANDEX_BLOCK)

    fun at(host: String, model: String, millis: Long): AiPrice? = when (VoiceService.byHost(host)) {
        VoiceService.GEMINI -> when (model) {
            "gemini-3.8-flash-tts" -> gemini(9.0, millis)
            "gemini-3.8-flash-lite-tts" -> gemini(6.0, millis)
            else -> null
        }
        VoiceService.YANDEX -> YANDEX
        // For bytes: [VoiceClient] counts them instead of characters, as the bill does.
        VoiceService.FISH -> when (model) {
            "s3-pro", "s2.1-pro", "s2-pro" -> AiPrice(0.0, 0.0, 0.0, characters = 15.0)
            "drama-3" -> AiPrice(0.0, 0.0, 0.0, characters = 50.0)
            "s3-pro-free" -> AiPrice(0.0, 0.0, 0.0)
            else -> null
        }
        VoiceService.GROK -> if (model == GROK_MODEL) AiPrice(0.0, 0.0, 0.0, characters = 15.0) else null
        VoiceService.MINIMAX -> when {
            !model.startsWith("speech-") -> null
            model.endsWith("-hd") -> AiPrice(0.0, 0.0, 0.0, characters = 100.0)
            model.endsWith("-turbo") -> AiPrice(0.0, 0.0, 0.0, characters = 60.0)
            else -> null
        }
        else -> null
    }

    private fun gemini(output: Double, millis: Long): AiPrice {
        val times = if (millis >= GEMINI_RISE_MILLIS) 2 else 1
        return AiPrice(0.5 * times, 0.5 * times, output * times)
    }
}
