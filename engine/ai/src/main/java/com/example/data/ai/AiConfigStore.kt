package com.example.data.ai

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aiDataStore: DataStore<Preferences> by preferencesDataStore(name = "netops_ai_config")

enum class AiProvider(
    val titleRu: String,
    val defaultModel: String,
    val defaultBaseUrl: String
) {
    GEMINI(
        titleRu = "Google Gemini API",
        defaultModel = "gemini-2.5-flash",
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
    val baseUrl: String = AiProvider.GEMINI.defaultBaseUrl
) {
    val isConfigured: Boolean
        get() = apiKey.isNotBlank() && modelName.isNotBlank()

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

    private object Keys {
        val PROVIDER = stringPreferencesKey("ai_provider")
        val API_KEY = stringPreferencesKey("ai_api_key")
        val MODEL_NAME = stringPreferencesKey("ai_model_name")
        val BASE_URL = stringPreferencesKey("ai_base_url")
        val DARK_THEME = booleanPreferencesKey("ui_dark_theme")
        val DYNAMIC_COLOR = booleanPreferencesKey("ui_dynamic_color")
        val CACHE_MODE = stringPreferencesKey("ai_cache_mode")
        val CACHE_QUIZZES = booleanPreferencesKey("ai_cache_quizzes")
        val CACHE_TOPOLOGY_TASKS = booleanPreferencesKey("ai_cache_topology_tasks")
        val CACHE_DEDUP_TITLE = booleanPreferencesKey("ai_cache_dedup_title")
        val CACHE_AUTO_BIND_TOPIC = booleanPreferencesKey("ai_cache_auto_bind_topic")
    }

    val configFlow: Flow<AiConfig> = context.aiDataStore.data.map { prefs ->
        val providerName = prefs[Keys.PROVIDER] ?: AiProvider.GEMINI.name
        val provider = AiProvider.entries.firstOrNull { it.name == providerName } ?: AiProvider.GEMINI
        AiConfig(
            provider = provider,
            apiKey = secrets.open(prefs[Keys.API_KEY]),
            modelName = prefs[Keys.MODEL_NAME]?.takeIf { it.isNotBlank() } ?: provider.defaultModel,
            baseUrl = prefs[Keys.BASE_URL]?.takeIf { it.isNotBlank() } ?: provider.defaultBaseUrl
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
}
