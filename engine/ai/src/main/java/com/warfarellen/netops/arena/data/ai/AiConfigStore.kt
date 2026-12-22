package com.warfarellen.netops.arena.data.ai

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject

private val Context.aiDataStore: DataStore<Preferences> by preferencesDataStore(name = "netops_ai_config")

enum class AiProvider(
    val titleRu: String,
    val defaultModel: String,
    val defaultBaseUrl: String
) {
    GEMINI(
        titleRu = "Google Gemini API",
        defaultModel = "gemini-3.5-flash-lite",
        defaultBaseUrl = "https://generativelanguage.googleapis.com"
    ),
    OPENAI_COMPATIBLE(
        titleRu = "OpenAI / Совместимый API",
        defaultModel = "gpt-4o-mini",
        defaultBaseUrl = "https://api.openai.com/v1"
    )
}

enum class AiCacheMode(
    val titleRu: String,
    val subtitleRu: String
) {
    ALL_GENERATED(
        titleRu = "Автокеш всех задач ИИ",
        subtitleRu = "Сразу сохранять все сгенерированные ИИ квизы и топологии в локальный банк"
    ),
    ONLY_SOLVED(
        titleRu = "Только успешно решённые",
        subtitleRu = "Добавлять задачу ИИ в собственную базу автоматически после верного решения"
    ),
    MANUAL_ONLY(
        titleRu = "Только вручную (по кнопке)",
        subtitleRu = "Не сохранять автоматически — добавлять в базу кнопкой «В базу» во время сессии"
    )
}

@Immutable
data class AiCachePrefs(
    val cacheMode: AiCacheMode = AiCacheMode.ALL_GENERATED,
    val cacheAiQuizzes: Boolean = true,
    val cacheAiTopologyTasks: Boolean = true,
    val deduplicateByTitle: Boolean = true,
    val autoBindTopic: Boolean = true
)

@Immutable
data class AiConfig(
    val provider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val modelName: String = AiProvider.GEMINI.defaultModel,
    val baseUrl: String = AiProvider.GEMINI.defaultBaseUrl,
    val depth: AiDepthPrefs = AiDepthPrefs(),
    val reasoning: AiReasoning = AiReasoning()
) {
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
        val PROVIDER = stringPreferencesKey("ai_provider")
        val API_KEY = stringPreferencesKey("ai_api_key")
        val MODEL_NAME = stringPreferencesKey("ai_model_name")
        val BASE_URL = stringPreferencesKey("ai_base_url")
        val DEPTH = stringPreferencesKey("ai_depth")
        val REASONING = stringPreferencesKey("ai_reasoning")
        val DARK_THEME = booleanPreferencesKey("ui_dark_theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("ui_dynamic_color")
        val CACHE_MODE = stringPreferencesKey("ai_cache_mode")
        val CACHE_QUIZZES = booleanPreferencesKey("ai_cache_quizzes")
        val CACHE_TOPOLOGY_TASKS = booleanPreferencesKey("ai_cache_topology_tasks")
        val CACHE_DEDUP_TITLE = booleanPreferencesKey("ai_cache_dedup_title")
        val CACHE_AUTO_BIND_TOPIC = booleanPreferencesKey("ai_cache_auto_bind_topic")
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

    val configFlow: Flow<AiConfig> = context.aiDataStore.data.map { prefs ->
        val providerName = prefs[Keys.PROVIDER] ?: AiProvider.GEMINI.name
        val provider = AiProvider.entries.firstOrNull { it.name == providerName } ?: AiProvider.GEMINI
        AiConfig(
            provider = provider,
            apiKey = secrets.open(prefs[Keys.API_KEY]),
            modelName = prefs[Keys.MODEL_NAME]?.takeIf { it.isNotBlank() } ?: provider.defaultModel,
            baseUrl = prefs[Keys.BASE_URL]?.takeIf { it.isNotBlank() } ?: provider.defaultBaseUrl,
            depth = AiDepthPrefs.decode(prefs[Keys.DEPTH]),
            reasoning = AiReasoning.decode(prefs[Keys.REASONING])
        )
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
            autoBindTopic = prefs[Keys.CACHE_AUTO_BIND_TOPIC] ?: true
        )
    }

    suspend fun saveConfig(config: AiConfig) {
        context.aiDataStore.edit { prefs ->
            prefs[Keys.PROVIDER] = config.provider.name
            prefs[Keys.API_KEY] = secrets.seal(config.apiKey.trim())
            prefs[Keys.MODEL_NAME] = config.modelName.trim().ifEmpty { config.provider.defaultModel }
            prefs[Keys.BASE_URL] = config.baseUrl.trim().ifEmpty { config.provider.defaultBaseUrl }
            prefs[Keys.DEPTH] = config.depth.encode()
            prefs[Keys.REASONING] = config.reasoning.encode()
        }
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
     * Every setting and cached AI result as JSON, for the backup file. The API key is never included.
     */
    suspend fun exportSettings(): String {
        val out = JSONObject()
        context.aiDataStore.data.first().asMap().forEach { (key, value) ->
            if (key == Keys.API_KEY) return@forEach
            check(value is String || value is Boolean) { "Setting ${key.name} has a type the backup cannot store" }
            out.put(key.name, value)
        }
        return out.toString()
    }

    /**
     * Replaces all settings with the ones from [exportSettings]. The API key already entered here survives
     * only if the imported settings use the same provider and address: a file must not be able to redirect it.
     */
    suspend fun importSettings(json: String) {
        val imported = JSONObject(json)
        context.aiDataStore.edit { prefs ->
            val key = prefs[Keys.API_KEY]
            val before = endpointOf(prefs)
            prefs.clear()
            imported.keys().forEach { name ->
                if (name == Keys.API_KEY.name) return@forEach
                when (val value = imported.get(name)) {
                    is String -> prefs[stringPreferencesKey(name)] = value
                    is Boolean -> prefs[booleanPreferencesKey(name)] = value
                    else -> throw IllegalArgumentException("Unexpected value type for setting $name")
                }
            }
            if (key != null && endpointOf(prefs) == before) prefs[Keys.API_KEY] = key
        }
    }

    private fun endpointOf(prefs: Preferences): Pair<AiProvider, String> {
        val provider = AiProvider.entries.firstOrNull { it.name == prefs[Keys.PROVIDER] } ?: AiProvider.GEMINI
        return provider to (prefs[Keys.BASE_URL]?.takeIf { it.isNotBlank() } ?: provider.defaultBaseUrl)
    }
}
