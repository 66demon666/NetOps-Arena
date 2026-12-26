package com.warfarellen.netops.arena.data.ai.voice

import androidx.compose.runtime.Immutable
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModelTier
import com.warfarellen.netops.arena.data.ai.AiPresetModel
import com.warfarellen.netops.arena.data.ai.AiPrice
import com.warfarellen.netops.arena.data.ai.AiService
import com.warfarellen.netops.arena.engine.ai.R
import com.warfarellen.netops.arena.model.AppLanguage
import com.warfarellen.netops.arena.model.AppText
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
        AppText.get(R.string.voices_one_key_for_voices_from_different)
    ),
    ELEVENLABS(
        "ElevenLabs", VoiceApi.ELEVENLABS, "https://api.elevenlabs.io/v1", "https://elevenlabs.io/app/settings/api-keys",
        listOf(
            AiPresetModel("eleven_v4_turbo", AiModelTier.BALANCED), AiPresetModel("eleven_v4", AiModelTier.STRONG),
            AiPresetModel("eleven_flash_v2_5", AiModelTier.FAST), AiPresetModel("eleven_multilingual_v2")
        ),
        listOf(VoiceChoice("JBFqnCBsd6RMkjVDRZzb", "George"), VoiceChoice("EXAVITQu4vr4xnSDxMaL", "Sarah")),
        AppText.get(R.string.voices_the_key_needs_rights_for_speech_synthesis)
    ),
    FISH(
        "Fish Audio", VoiceApi.FISH, "https://api.fish.audio", "https://fish.audio/app/api-keys/",
        // The free one is the same model within what the service calls fair use.
        listOf(AiPresetModel("s3-pro-free", AiModelTier.BALANCED), AiPresetModel("s3-pro", AiModelTier.BALANCED)),
        // Voices the service has made itself.
        listOf(
            VoiceChoice("e2e94a830c6143f3a2ab60e1b0d16aec", AppText.get(R.string.voices_maxim_male_teacher)), VoiceChoice("4c8bbaafa0be4b6bb2cc81bfa84326ef", AppText.get(R.string.voices_pavel_male_deep)),
            VoiceChoice("55ece81d65564775ab448bab3b525599", AppText.get(R.string.voices_igor_male_calm)), VoiceChoice("de9a2c99fcee4dfbbaec90327eab36d8", AppText.get(R.string.voices_egor_male_calm)),
            VoiceChoice("b871e425b6c0442baa5cf73f6c336bbe", AppText.get(R.string.voices_artyom_male_clear)), VoiceChoice("3e18ecf10d624b01a936dcc3308e8dfa", AppText.get(R.string.voices_alexey_male_friendly)),
            VoiceChoice("6d23d3209d6849e0b24ddae6f734afe9", AppText.get(R.string.voices_ekaterina_female_businesslike)), VoiceChoice("911cdc7841634850ba72d88f5ed8c576", AppText.get(R.string.voices_kira_female_soft)),
            VoiceChoice("bf75c2e80b0e441485eeec20330a75fa", AppText.get(R.string.voices_polina_female_clear)), VoiceChoice("eaa6d52cef3348c9b186df4d9f828449", AppText.get(R.string.voices_nadezhda_female_warm))
        ),
        AppText.get(R.string.voices_these_voices_were_made_for_russian_for_an)
    ),
    YANDEX(
        "Yandex SpeechKit", VoiceApi.YANDEX, "https://tts.api.cloud.yandex.net", "https://console.yandex.cloud",
        listOf(AiPresetModel(YANDEX_MODEL)),
        listOf(
            VoiceChoice("marina", AppText.get(R.string.voices_marina)), VoiceChoice("alexander", AppText.get(R.string.voices_alexander)), VoiceChoice("kirill", AppText.get(R.string.voices_kirill)), VoiceChoice("anton", AppText.get(R.string.voices_anton)),
            VoiceChoice("dasha", AppText.get(R.string.voices_dasha)), VoiceChoice("julia", AppText.get(R.string.voices_julia)), VoiceChoice("lera", AppText.get(R.string.voices_lera)), VoiceChoice("masha", AppText.get(R.string.voices_masha)),
            VoiceChoice("filipp", AppText.get(R.string.voices_filipp)), VoiceChoice("ermil", AppText.get(R.string.voices_ermil)), VoiceChoice("zahar", AppText.get(R.string.voices_zahar)), VoiceChoice("jane", AppText.get(R.string.voices_jane)), VoiceChoice("omazh", AppText.get(R.string.voices_omazh))
        ),
        AppText.get(R.string.voices_these_voices_read_russian_only_you_need_an)
    ),
    GROK(
        "xAI Grok", VoiceApi.GROK, "https://api.grok.com/v1", AiService.GROK.keyUrl,
        listOf(AiPresetModel(GROK_MODEL)),
        listOf(VoiceChoice("leo", "Leo"), VoiceChoice("rex", "Rex"), VoiceChoice("sal", "Sal"), VoiceChoice("ara", "Ara"), VoiceChoice("eve", "Eve"))
    ),
    MINIMAX(
        "MiniMax", VoiceApi.MINIMAX, AiService.MINIMAX.baseUrl, AiService.MINIMAX.keyUrl,
        listOf(AiPresetModel("speech-2.8-turbo", AiModelTier.FAST), AiPresetModel("speech-2.8-hd", AiModelTier.STRONG)),
        if (AppLanguage.current == AppLanguage.RU) listOf(
            voice("Russian_ReliableMan", "Reliable Man", isMale = true), voice("Russian_AttractiveGuy", "Attractive Guy", isMale = true),
            voice("Russian_HandsomeChildhoodFriend", "Childhood Friend", isMale = true), voice("Russian_Bad-temperedBoy", "Bad-tempered Boy", isMale = true),
            voice("Russian_BrightHeroine", "Bright Queen", isMale = false), voice("Russian_AmbitiousWoman", "Ambitious Woman", isMale = false),
            voice("Russian_PessimisticGirl", "Pessimistic Girl", isMale = false), voice("Russian_CrazyQueen", "Crazy Girl", isMale = false)
        ) else listOf(
            VoiceChoice("English_expressive_narrator", "Expressive Narrator"), voice("English_magnetic_voiced_man", "Magnetic-voiced Man", isMale = true),
            voice("English_Trustworth_Man", "Trustworthy Man", isMale = true), voice("English_Gentle-voiced_man", "Gentle-voiced Man", isMale = true),
            voice("English_CalmWoman", "Calm Woman", isMale = false), voice("English_Graceful_Lady", "Graceful Lady", isMale = false),
            voice("English_compelling_lady1", "Compelling Lady", isMale = false), voice("English_Upbeat_Woman", "Upbeat Woman", isMale = false)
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

private fun voice(id: String, name: String, isMale: Boolean) =
    VoiceChoice(id, "$name, " + AppText.get(if (isMale) R.string.voices_male else R.string.voices_female))

/** The characters of the voices are Google's own words from its docs. */
private val GEMINI_VOICES: List<VoiceChoice> = listOf(
    Triple("Charon", true, AppText.get(R.string.voices_narrator)), Triple("Iapetus", true, AppText.get(R.string.voices_clear)), Triple("Rasalgethi", true, AppText.get(R.string.voices_narrator)), Triple("Sadaltager", true, AppText.get(R.string.voices_knowledgeable)),
    Triple("Schedar", true, AppText.get(R.string.voices_even)), Triple("Orus", true, AppText.get(R.string.voices_firm)), Triple("Alnilam", true, AppText.get(R.string.voices_firm)), Triple("Achird", true, AppText.get(R.string.voices_friendly)),
    Triple("Algieba", true, AppText.get(R.string.voices_soft)), Triple("Umbriel", true, AppText.get(R.string.voices_calm)), Triple("Zubenelgenubi", true, AppText.get(R.string.voices_casual)), Triple("Algenib", true, AppText.get(R.string.voices_husky)),
    Triple("Enceladus", true, AppText.get(R.string.voices_breathy)), Triple("Puck", true, AppText.get(R.string.voices_upbeat)), Triple("Sadachbia", true, AppText.get(R.string.voices_lively)), Triple("Fenrir", true, AppText.get(R.string.voices_excitable)),
    Triple("Kore", false, AppText.get(R.string.voices_firm)), Triple("Sulafat", false, AppText.get(R.string.voices_warm)), Triple("Erinome", false, AppText.get(R.string.voices_clear)), Triple("Gacrux", false, AppText.get(R.string.voices_mature)),
    Triple("Vindemiatrix", false, AppText.get(R.string.voices_gentle)), Triple("Achernar", false, AppText.get(R.string.voices_soft)), Triple("Despina", false, AppText.get(R.string.voices_smooth)), Triple("Callirrhoe", false, AppText.get(R.string.voices_calm)),
    Triple("Aoede", false, AppText.get(R.string.voices_light)), Triple("Autonoe", false, AppText.get(R.string.voices_bright)), Triple("Zephyr", false, AppText.get(R.string.voices_bright)), Triple("Laomedeia", false, AppText.get(R.string.voices_upbeat)),
    Triple("Leda", false, AppText.get(R.string.voices_young)), Triple("Pulcherrima", false, AppText.get(R.string.voices_forward))
).map { (name, isMale, character) -> VoiceChoice(name, AppText.get(R.string.voices_text, name, if (isMale) AppText.get(R.string.voices_male) else AppText.get(R.string.voices_female), character)) }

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
        val DEFAULT_STYLE = AppText.get(R.string.voices_a_calm_friendly_teacher_an_even_pace)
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
