package com.warfarellen.netops.arena.data.ai

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.warfarellen.netops.arena.data.ai.voice.DriveAccess
import com.warfarellen.netops.arena.data.ai.voice.VoiceSettings
import com.warfarellen.netops.arena.engine.ai.R
import com.warfarellen.netops.arena.model.AppText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.aiDataStore: DataStore<Preferences> by preferencesDataStore(name = "netops_ai_config")

enum class AiProvider(
    val defaultModel: String,
    val defaultBaseUrl: String
) {
    GEMINI(
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com"
    ),
    OPENAI_COMPATIBLE(
        defaultModel = "gpt-4o-mini",
        defaultBaseUrl = "https://api.openai.com/v1"
    )
}

enum class AiCacheMode(
    val titleRu: String,
    val subtitleRu: String
) {
    ALL_GENERATED(
        titleRu = AppText.get(R.string.code_save_all_ai_tasks),
        subtitleRu = AppText.get(R.string.code_save_every_ai_quiz_and_topology_to_the)
    ),
    ONLY_SOLVED(
        titleRu = AppText.get(R.string.code_only_solved_ones),
        subtitleRu = AppText.get(R.string.code_add_an_ai_task_to_your_own_bank)
    ),
    MANUAL_ONLY(
        titleRu = AppText.get(R.string.code_only_by_hand_with_a_button),
        subtitleRu = AppText.get(R.string.code_do_not_save_automatically_add_to_the_bank)
    )
}

@Immutable
data class AiCachePrefs(
    val cacheMode: AiCacheMode = AiCacheMode.ALL_GENERATED,
    val cacheAiQuizzes: Boolean = true,
    val cacheAiTopologyTasks: Boolean = true,
    val deduplicateByTitle: Boolean = true,
    val autoBindTopic: Boolean = true,
    /** Percent (0..100) of saved AI tasks in a practice session; null = the app does not look at the source. */
    val aiShare: Int? = null
)

/**
 * What one AI request needs: the connection to use plus the depth settings. The settings screen and
 * "is AI set up" checks look at the default model; requests take [forActivity] first.
 */
@Immutable
data class AiConfig(
    val provider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val modelName: String = AiProvider.GEMINI.defaultModel,
    val baseUrl: String = AiProvider.GEMINI.defaultBaseUrl,
    val depth: AiDepthPrefs = AiDepthPrefs(),
    val reasoning: AiReasoning = AiReasoning(),
    val models: AiModels = AiModels(),
    val efforts: AiEffortPrefs = AiEffortPrefs(),
    val samplings: AiSamplingPrefs = AiSamplingPrefs(),
    /** Temperature and the like for the requests; set by [forActivity]. */
    val sampling: AiSampling = AiSampling(),
    /** For the settings screens; requests take the edited prompts from [AiPromptEdits.current]. */
    val prompts: AiPromptEdits = AiPromptEdits(),
    /** What the requests are for; set by [forActivity] and written to the log of generations. */
    val activity: AiActivity? = null
) {
    /** The same settings with the model and the thinking the player chose for this kind of work. */
    fun forActivity(activity: AiActivity): AiConfig {
        val config = models.forActivity(activity)?.let(::with) ?: this
        return config.copy(reasoning = effortFor(activity).at(depthFor(activity)), sampling = samplings[activity], activity = activity)
    }

    /** The thinking chosen for the activity; until something is chosen there, the one saved with its model. */
    fun effortFor(activity: AiActivity): AiReasoning =
        efforts[activity] ?: models.forActivity(activity)?.reasoning ?: reasoning

    fun with(model: AiModel): AiConfig = copy(
        provider = model.provider,
        apiKey = model.apiKey,
        modelName = model.modelName,
        baseUrl = model.baseUrl,
        reasoning = model.reasoning
    )

    /**
     * For requests that only sort or describe what they are shown. A server that is not in the table keeps its setting:
     * it may refuse another one.
     */
    fun withoutThinking(): AiConfig = if (reasoningSupport.isKnown) copy(reasoning = AiReasoning(enabled = false)) else this

    fun depthFor(activity: AiActivity): AiDepth = depth[activity]

    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && modelName.isNotBlank()

    /** What the chosen model lets the player set. */
    val reasoningSupport: ReasoningSupport
        get() = ReasoningSupport.of(modelName)

    val displayModelLabel: String
        get() = modelName
}

@Immutable
data class UiAppearancePrefs(
    val isDarkTheme: Boolean = true,
    val useDynamicColor: Boolean = false
)

class AiConfigStore(
    private val context: Context,
    private val secrets: SecretBox = SecretBox(AndroidKeystoreCipher())
) {

    companion object {
        const val MAX_ABOUT_ME = 1500
    }

    private object Keys {
        val MODELS = stringPreferencesKey("ai_models")
        val DEFAULT_MODEL = stringPreferencesKey("ai_default_model")
        val MODEL_BY_ACTIVITY = stringPreferencesKey("ai_model_by_activity")
        /** Every API key is stored under a name that starts like this; such names never go to the data copy. */
        const val API_KEY_PREFIX = "ai_api_key"
        fun apiKey(modelId: String) = stringPreferencesKey("${API_KEY_PREFIX}_$modelId")
        /** Secrets that do not belong to the text models. */
        const val VOICE_KEY_PREFIX = "${API_KEY_PREFIX}_voice_"
        fun voiceKey(voiceId: String) = stringPreferencesKey("$VOICE_KEY_PREFIX$voiceId")
        val DRIVE_ACCESS = stringPreferencesKey("${API_KEY_PREFIX}_voice_drive")
        val VOICE = stringPreferencesKey("voice_settings")

        // The single connection of versions before the model list; read once and then replaced by the list.
        val PROVIDER = stringPreferencesKey("ai_provider")
        val API_KEY = stringPreferencesKey(API_KEY_PREFIX)
        val MODEL_NAME = stringPreferencesKey("ai_model_name")
        val BASE_URL = stringPreferencesKey("ai_base_url")
        val DEPTH = stringPreferencesKey("ai_depth")
        val EFFORT_BY_ACTIVITY = stringPreferencesKey("ai_effort_by_activity")
        val SAMPLING_BY_ACTIVITY = stringPreferencesKey("ai_sampling_by_activity")
        val REASONING = stringPreferencesKey("ai_reasoning")
        val PROMPT_EDITS = stringPreferencesKey("ai_prompt_edits")
        val PRICES = stringPreferencesKey("model_prices")
        val DARK_THEME = booleanPreferencesKey("ui_dark_theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("ui_dynamic_color")
        val CACHE_MODE = stringPreferencesKey("ai_cache_mode")
        val CACHE_QUIZZES = booleanPreferencesKey("ai_cache_quizzes")
        val CACHE_TOPOLOGY_TASKS = booleanPreferencesKey("ai_cache_topology_tasks")
        val CACHE_DEDUP_TITLE = booleanPreferencesKey("ai_cache_dedup_title")
        val CACHE_AUTO_BIND_TOPIC = booleanPreferencesKey("ai_cache_auto_bind_topic")
        val PRACTICE_AI_SHARE = intPreferencesKey("practice_ai_share")
        val HORIZON_DAY = stringPreferencesKey("horizon_ai_day")
        val HORIZON_JSON = stringPreferencesKey("horizon_ai_json")
        val HORIZON_HISTORY = stringPreferencesKey("horizon_ai_history")
        val AUTO_TASKS_WITH_LESSONS = booleanPreferencesKey("auto_tasks_with_lessons")
        val ABOUT_ME = stringPreferencesKey("profile_about_me")
        val AUTO_SPECIALIZATION = booleanPreferencesKey("profile_auto_specialization")
    }

    /** AI-generated "кругозор" card cached per day: (epochDay, json, recent titles separated by \n). */
    val horizonCacheFlow: Flow<Triple<Long, String, List<String>>> = context.aiDataStore.data.map { prefs ->
        Triple(
            prefs[Keys.HORIZON_DAY]?.toLongOrNull() ?: -1L,
            prefs[Keys.HORIZON_JSON].orEmpty(),
            prefs[Keys.HORIZON_HISTORY].orEmpty().split("\n").filter { it.isNotBlank() }
        )
    }

    suspend fun saveHorizon(day: Long, json: String, title: String) {
        context.aiDataStore.edit { prefs ->
            val history = (listOf(title) + prefs[Keys.HORIZON_HISTORY].orEmpty().split("\n"))
                .filter { it.isNotBlank() }.distinct().take(30)
            prefs[Keys.HORIZON_DAY] = day.toString()
            prefs[Keys.HORIZON_JSON] = json
            prefs[Keys.HORIZON_HISTORY] = history.joinToString("\n")
        }
    }

    /**
     * Small persistent cache for AI results that are expensive to regenerate and not content
     * (assistant chat, provider model lists, architecture reviews). Values are opaque strings.
     */
    suspend fun readCache(name: String): String =
        context.aiDataStore.data.first()[stringPreferencesKey("cache_$name")].orEmpty()

    suspend fun writeCache(name: String, value: String) {
        context.aiDataStore.edit { it[stringPreferencesKey("cache_$name")] = value }
    }

    /** Free-form «О себе» text of the engineer; it is added to every AI prompt as context. */
    val aboutMeFlow: Flow<String> = context.aiDataStore.data.map { it[Keys.ABOUT_ME].orEmpty() }

    suspend fun setAboutMe(text: String) {
        context.aiDataStore.edit { it[Keys.ABOUT_ME] = text.take(MAX_ABOUT_ME) }
    }

    /** Whether the specialization follows the automatic estimate (default off: the player chooses). */
    val autoSpecializationFlow: Flow<Boolean> = context.aiDataStore.data.map { it[Keys.AUTO_SPECIALIZATION] ?: false }

    suspend fun setAutoSpecialization(enabled: Boolean) {
        context.aiDataStore.edit { it[Keys.AUTO_SPECIALIZATION] = enabled }
    }

    /** Whether saving a new topic lesson also generates practice tasks for it (default on). */
    val autoTasksWithLessonsFlow: Flow<Boolean> = context.aiDataStore.data.map { it[Keys.AUTO_TASKS_WITH_LESSONS] ?: true }

    suspend fun setAutoTasksWithLessons(enabled: Boolean) {
        context.aiDataStore.edit { it[Keys.AUTO_TASKS_WITH_LESSONS] = enabled }
    }

    val configFlow: Flow<AiConfig> = context.aiDataStore.data
        // Keys are decrypted here, so unrelated writes (chat, caches) must not trigger it.
        .distinctUntilChangedBy { prefs -> prefs.asMap().filterKeys { it.name.startsWith("ai_") } }
        .map { prefs ->
            val stored = readModels(prefs)
            val models = stored.copy(list = stored.list.map { it.copy(apiKey = secrets.open(it.apiKey)) })
            val config = AiConfig(
                depth = AiDepthPrefs.decode(prefs[Keys.DEPTH]),
                models = models,
                efforts = AiEffortPrefs.decode(prefs[Keys.EFFORT_BY_ACTIVITY]),
                samplings = AiSamplingPrefs.decode(prefs[Keys.SAMPLING_BY_ACTIVITY]),
                prompts = AiPromptEdits.decode(prefs[Keys.PROMPT_EDITS])
            )
            AiPromptEdits.current = config.prompts
            models.default?.let(config::with) ?: config
        }

    /** The saved models with their keys as they are on disk (encrypted). */
    private fun readModels(prefs: Preferences): AiModels {
        val list = prefs[Keys.MODELS]
        if (list != null) {
            val models = AiModels.decode(list, prefs[Keys.DEFAULT_MODEL], prefs[Keys.MODEL_BY_ACTIVITY])
            return models.copy(list = models.list.map { it.copy(apiKey = prefs[Keys.apiKey(it.id)].orEmpty()) })
        }
        if (prefs[Keys.PROVIDER] == null && prefs[Keys.API_KEY] == null) return AiModels()
        val provider = AiProvider.entries.firstOrNull { it.name == prefs[Keys.PROVIDER] } ?: AiProvider.GEMINI
        return AiModels().save(
            AiModel(
                id = "main",
                provider = provider,
                apiKey = prefs[Keys.API_KEY].orEmpty(),
                modelName = prefs[Keys.MODEL_NAME]?.takeIf { it.isNotBlank() } ?: provider.defaultModel,
                baseUrl = prefs[Keys.BASE_URL]?.takeIf { it.isNotBlank() } ?: provider.defaultBaseUrl,
                reasoning = AiReasoning.decode(prefs[Keys.REASONING])
            )
        )
    }

    private fun writeModels(prefs: MutablePreferences, models: AiModels) {
        prefs.asMap().keys.filter { it.name.startsWith(Keys.API_KEY_PREFIX) && !it.name.startsWith(Keys.VOICE_KEY_PREFIX) }.forEach { prefs.remove(it) }
        listOf(Keys.PROVIDER, Keys.MODEL_NAME, Keys.BASE_URL, Keys.REASONING).forEach { prefs.remove(it) }
        prefs[Keys.MODELS] = models.encodeList()
        prefs[Keys.DEFAULT_MODEL] = models.defaultId.orEmpty()
        prefs[Keys.MODEL_BY_ACTIVITY] = models.encodeActivities()
        models.list.filter { it.apiKey.isNotEmpty() }.forEach { m ->
            prefs[Keys.apiKey(m.id)] = if (m.apiKey.startsWith(SecretBox.PREFIX)) m.apiKey else secrets.seal(m.apiKey)
        }
    }

    private suspend fun editModels(change: (AiModels) -> AiModels) {
        context.aiDataStore.edit { prefs -> writeModels(prefs, change(readModels(prefs))) }
    }

    /** Adds the model or replaces the one with the same id. The first model becomes the default one. */
    suspend fun saveModel(model: AiModel) = editModels {
        it.save(
            model.copy(
                apiKey = model.apiKey.trim(),
                modelName = model.modelName.trim().ifEmpty { model.provider.defaultModel },
                baseUrl = model.baseUrl.trim().ifEmpty { model.provider.defaultBaseUrl }
            )
        )
    }

    suspend fun deleteModel(id: String) = editModels { it.remove(id) }

    suspend fun setDefaultModel(id: String) = editModels { it.withDefault(id) }

    /** [modelId] = null: the activity uses the default model. */
    suspend fun setModelFor(activity: AiActivity, modelId: String?) = editModels { it.assign(activity, modelId) }

    suspend fun setDepth(activity: AiActivity, depth: AiDepth) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.DEPTH] = AiDepthPrefs.decode(prefs[Keys.DEPTH]).with(activity, depth).encode()
        }
    }

    suspend fun setEffort(activity: AiActivity, effort: AiReasoning) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.EFFORT_BY_ACTIVITY] = AiEffortPrefs.decode(prefs[Keys.EFFORT_BY_ACTIVITY]).with(activity, effort).encode()
        }
    }

    suspend fun setSampling(activity: AiActivity, sampling: AiSampling) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.SAMPLING_BY_ACTIVITY] = AiSamplingPrefs.decode(prefs[Keys.SAMPLING_BY_ACTIVITY]).with(activity, sampling).encode()
        }
    }

    /** All changes of the assistant at once, so that a half of them can never be applied alone. */
    suspend fun apply(plan: AiSettingsPlan) {
        context.aiDataStore.edit { prefs ->
            var models = readModels(prefs)
            var depth = AiDepthPrefs.decode(prefs[Keys.DEPTH])
            var efforts = AiEffortPrefs.decode(prefs[Keys.EFFORT_BY_ACTIVITY])
            var samplings = AiSamplingPrefs.decode(prefs[Keys.SAMPLING_BY_ACTIVITY])
            plan.changes.forEach { (activity, setup) ->
                models = models.assign(activity, setup.modelId)
                depth = depth.with(activity, setup.depth)
                efforts = efforts.with(activity, setup.thinking)
                samplings = samplings.with(activity, setup.sampling)
            }
            writeModels(prefs, models)
            prefs[Keys.DEPTH] = depth.encode()
            prefs[Keys.EFFORT_BY_ACTIVITY] = efforts.encode()
            prefs[Keys.SAMPLING_BY_ACTIVITY] = samplings.encode()
        }
    }

    /** null returns the prompt to the standard text. */
    suspend fun setPrompt(prompt: AiPrompt, text: String?) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.PROMPT_EDITS] = AiPromptEdits.decode(prefs[Keys.PROMPT_EDITS]).with(prompt, text).encode()
        }
    }

    /** Prices typed in by the player, for the log of generations. */
    val pricesFlow: Flow<AiPriceEdits> = context.aiDataStore.data.map { it[Keys.PRICES] }.distinctUntilChanged().map(AiPriceEdits::decode)

    /** null returns the model to the price the app knows. */
    suspend fun setPrice(host: String, model: String, price: AiPrice?) {
        context.aiDataStore.edit { it[Keys.PRICES] = AiPriceEdits.decode(it[Keys.PRICES]).with(host, model, price).encode() }
    }

    /** How theory is read aloud: the voices with their keys, and where the recordings are kept. */
    val voiceFlow: Flow<VoiceSettings> = context.aiDataStore.data
        .distinctUntilChangedBy { prefs -> prefs.asMap().filterKeys { it == Keys.VOICE || it.name.startsWith(Keys.VOICE_KEY_PREFIX) } }
        .map { prefs ->
            val stored = readVoice(prefs)
            stored.copy(
                voices = stored.voices.map { it.copy(apiKey = secrets.open(it.apiKey)) },
                drive = DriveAccess.decode(secrets.open(prefs[Keys.DRIVE_ACCESS]))
            )
        }

    /** The voices with their keys as they are on disk (encrypted). */
    private fun readVoice(prefs: Preferences): VoiceSettings {
        val settings = VoiceSettings.decode(prefs[Keys.VOICE])
        return settings.copy(voices = settings.voices.map { it.copy(apiKey = prefs[Keys.voiceKey(it.id)].orEmpty()) })
    }

    private fun writeVoice(prefs: MutablePreferences, settings: VoiceSettings) {
        prefs.asMap().keys.filter { it.name.startsWith(Keys.VOICE_KEY_PREFIX) && it != Keys.DRIVE_ACCESS }.forEach { prefs.remove(it) }
        prefs[Keys.VOICE] = settings.encode()
        settings.voices.filter { it.apiKey.isNotEmpty() }.forEach { v ->
            prefs[Keys.voiceKey(v.id)] = if (v.apiKey.startsWith(SecretBox.PREFIX)) v.apiKey else secrets.seal(v.apiKey)
        }
    }

    /** The access to Google Drive is not changed here, see [saveDrive]. */
    suspend fun editVoice(change: (VoiceSettings) -> VoiceSettings) {
        context.aiDataStore.edit { prefs -> writeVoice(prefs, change(readVoice(prefs))) }
    }

    /** null forgets the access. */
    suspend fun saveDrive(access: DriveAccess?) {
        context.aiDataStore.edit { prefs ->
            if (access == null) prefs.remove(Keys.DRIVE_ACCESS) else prefs[Keys.DRIVE_ACCESS] = secrets.seal(access.encode())
        }
    }

    suspend fun resetPrompts() {
        context.aiDataStore.edit { it.remove(Keys.PROMPT_EDITS) }
    }

    val appearanceFlow: Flow<UiAppearancePrefs> = context.aiDataStore.data.map { prefs ->
        UiAppearancePrefs(
            isDarkTheme = prefs[Keys.DARK_THEME] ?: true,
            useDynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false
        )
    }

    val cachePrefsFlow: Flow<AiCachePrefs> = context.aiDataStore.data.map { prefs ->
        val modeName = prefs[Keys.CACHE_MODE] ?: AiCacheMode.ALL_GENERATED.name
        val mode = AiCacheMode.entries.firstOrNull { it.name == modeName } ?: AiCacheMode.ALL_GENERATED
        AiCachePrefs(
            cacheMode = mode,
            cacheAiQuizzes = prefs[Keys.CACHE_QUIZZES] ?: true,
            cacheAiTopologyTasks = prefs[Keys.CACHE_TOPOLOGY_TASKS] ?: true,
            deduplicateByTitle = prefs[Keys.CACHE_DEDUP_TITLE] ?: true,
            autoBindTopic = prefs[Keys.CACHE_AUTO_BIND_TOPIC] ?: true,
            aiShare = prefs[Keys.PRACTICE_AI_SHARE]?.coerceIn(0, 100)
        )
    }

    suspend fun saveCachePrefs(cachePrefs: AiCachePrefs) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.CACHE_MODE] = cachePrefs.cacheMode.name
            prefs[Keys.CACHE_QUIZZES] = cachePrefs.cacheAiQuizzes
            prefs[Keys.CACHE_TOPOLOGY_TASKS] = cachePrefs.cacheAiTopologyTasks
            prefs[Keys.CACHE_DEDUP_TITLE] = cachePrefs.deduplicateByTitle
            prefs[Keys.CACHE_AUTO_BIND_TOPIC] = cachePrefs.autoBindTopic
        }
    }

    suspend fun savePracticeAiShare(share: Int?) {
        context.aiDataStore.edit { prefs ->
            if (share == null) prefs.remove(Keys.PRACTICE_AI_SHARE) else prefs[Keys.PRACTICE_AI_SHARE] = share.coerceIn(0, 100)
        }
    }

    suspend fun setDarkTheme(isDark: Boolean) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.DARK_THEME] = isDark
        }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR] = enabled
        }
    }

    /**
     * Every setting and cached AI result as JSON, for the backup file. API keys are never included.
     */
    suspend fun exportSettings(): String {
        val out = JSONObject()
        context.aiDataStore.data.first().asMap().forEach { (key, value) ->
            if (key.name.startsWith(Keys.API_KEY_PREFIX)) return@forEach
            check(value is String || value is Boolean) { "Setting ${key.name} has a type the backup cannot store" }
            out.put(key.name, value)
        }
        return out.toString()
    }

    /**
     * Replaces all settings with the ones from [exportSettings]. An imported model gets an API key already entered
     * here only if that key belongs to the same provider and address: a file must not be able to redirect it.
     * A file without any models leaves the current ones alone.
     */
    suspend fun importSettings(json: String) {
        val imported = JSONObject(json)
        context.aiDataStore.edit { prefs ->
            val before = readModels(prefs)
            val voiceBefore = readVoice(prefs)
            val drive = prefs[Keys.DRIVE_ACCESS]
            prefs.clear()
            drive?.let { prefs[Keys.DRIVE_ACCESS] = it }
            imported.keys().forEach { name ->
                if (name.startsWith(Keys.API_KEY_PREFIX)) return@forEach
                when (val value = imported.get(name)) {
                    is String -> prefs[stringPreferencesKey(name)] = value
                    is Boolean -> prefs[booleanPreferencesKey(name)] = value
                    else -> throw IllegalArgumentException("Unexpected value type for setting $name")
                }
            }
            val models = readModels(prefs)
            writeModels(
                prefs,
                if (models.list.isEmpty()) before
                else models.copy(list = models.list.map { m ->
                    val sameAddress = before.list.filter { it.apiKey.isNotEmpty() && it.endpoint == m.endpoint }
                    m.copy(apiKey = (sameAddress.firstOrNull { it.id == m.id } ?: sameAddress.firstOrNull())?.apiKey.orEmpty())
                })
            )
            // A copy made before the app had neural voices says nothing about them.
            val voice = if (prefs[Keys.VOICE] == null) voiceBefore else readVoice(prefs)
            writeVoice(prefs, voice.copy(voices = voice.voices.map { v ->
                v.copy(apiKey = voiceBefore.voices.filter { it.apiKey.isNotEmpty() && it.endpoint == v.endpoint }
                    .let { same -> same.firstOrNull { it.id == v.id } ?: same.firstOrNull() }?.apiKey.orEmpty())
            }))
        }
    }
}
