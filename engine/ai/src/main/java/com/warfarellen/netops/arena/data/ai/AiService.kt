package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.engine.ai.R
import com.warfarellen.netops.arena.model.AppText
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What a suggested model is good for, compared with its neighbours. */
enum class AiModelTier { FAST, BALANCED, STRONG, TURBO }

/** A model the app suggests; [tier] is null where the name says enough. [paidOnly]: the free plan of the service does not include it. */
data class AiPresetModel(val name: String, val tier: AiModelTier? = null, val paidOnly: Boolean = false)

/**
 * Popular AI services: the address, the page with the keys and the models worth choosing. The first model is filled in
 * by default. Nothing here is stored: a saved model belongs to a service by its address, and everything stays editable.
 *
 * Names and addresses follow the docs of the services as of December 2026. The levels of thinking live in [ReasoningSupport].
 */
enum class AiService(
    val titleRu: String,
    val baseUrl: String,
    val keyUrl: String,
    val models: List<AiPresetModel>,
    val provider: AiProvider = AiProvider.OPENAI_COMPATIBLE,
    /** What to know before getting a key. */
    val keyHintRu: String? = null
) {
    GEMINI(
        "Google Gemini", AiProvider.GEMINI.defaultBaseUrl, "https://aistudio.google.com/apikey",
        listOf(
            AiPresetModel("gemini-3.5-flash-lite", AiModelTier.FAST),
            AiPresetModel("gemini-helium", AiModelTier.BALANCED),
            AiPresetModel("gemini-4-neon", AiModelTier.STRONG, paidOnly = true),
            AiPresetModel("gemini-4-carbon", AiModelTier.STRONG, paidOnly = true)
        ),
        provider = AiProvider.GEMINI
    ),
    OPENAI(
        "OpenAI (GPT)", "https://api.openai.com/v1", "https://platform.openai.com/api-keys",
        listOf(
            AiPresetModel("gpt-6.1-terra", AiModelTier.BALANCED),
            AiPresetModel("gpt-6-luna", AiModelTier.FAST),
            AiPresetModel("gpt-6.2-sol", AiModelTier.STRONG),
            AiPresetModel("gpt-6.3-astra", AiModelTier.STRONG)
        )
    ),
    CLAUDE(
        "Anthropic Claude", "https://api.anthropic.com/v1", "https://platform.claude.com/settings/keys",
        listOf(
            AiPresetModel("claude-sonnet-5-6", AiModelTier.BALANCED),
            AiPresetModel("claude-haiku-5-5", AiModelTier.FAST),
            AiPresetModel("claude-opus-5-6", AiModelTier.STRONG),
            AiPresetModel("claude-fable-5-2", AiModelTier.STRONG)
        )
    ),
    DEEPSEEK(
        "DeepSeek", "https://api.deepseek.com", "https://platform.deepseek.com/api_keys",
        listOf(AiPresetModel("deepseek-v4-pro", AiModelTier.STRONG), AiPresetModel("deepseek-flash", AiModelTier.FAST))
    ),
    GROK(
        "xAI Grok", "https://api.x.ai/v1", "https://console.x.ai",
        listOf(AiPresetModel("grok-4.7", AiModelTier.STRONG), AiPresetModel("grok-4.3", AiModelTier.FAST))
    ),
    KIMI(
        "Moonshot Kimi", "https://api.moonshot.ai/v1", "https://platform.kimi.ai/console/api-keys",
        listOf(AiPresetModel("kimi-k3.1-pro", AiModelTier.STRONG), AiPresetModel("kimi-k3.1-pro-highspeed", AiModelTier.TURBO))
    ),
    QWEN(
        "Alibaba Qwen", "https://dashscope-intl.aliyuncs.com/compatible-mode/v1", "https://modelstudio.console.alibabacloud.com/model/settings/api-key",
        listOf(AiPresetModel("qwen4-max", AiModelTier.STRONG), AiPresetModel("qwen3.8-flash", AiModelTier.FAST)),
        keyHintRu = AppText.get(R.string.code_create_the_key_in_the_singapore_region)
    ),
    GLM(
        "Z.ai GLM", "https://api.z.ai/api/paas/v4", "https://z.ai/manage-apikey/apikey-list",
        listOf(AiPresetModel("glm-5.4", AiModelTier.STRONG), AiPresetModel("glm-5.3-flash", AiModelTier.FAST))
    ),
    MISTRAL(
        "Mistral", "https://api.mistral.ai/v1", "https://console.mistral.ai/api-keys",
        listOf(
            AiPresetModel("mistral-large-4", AiModelTier.STRONG),
            AiPresetModel("mistral-5-flash", AiModelTier.BALANCED),
            AiPresetModel("mistral-5-nano", AiModelTier.FAST)
        )
    ),
    MINIMAX(
        "MiniMax", "https://api.minimax.io/v1", "https://platform.minimax.io/user-center/basic-information/interface-key",
        listOf(AiPresetModel("MiniMax-M4", AiModelTier.STRONG), AiPresetModel("MiniMax-M3.1-Flash", AiModelTier.FAST))
    ),
    OPENROUTER(
        "OpenRouter", "https://openrouter.ai/api/v1", "https://openrouter.ai/settings/keys",
        listOf(
            "anthropic/claude-sonnet-5.6", "openai/gpt-6.1-terra", "google/gemini-helium", "deepseek/deepseek-v4-pro-0813",
            "x-ai/grok-4.7", "moonshotai/kimi-k3.1-pro", "qwen/qwen4-max", "z-ai/glm-5.4", "minimax/minimax-m4", "mistralai/mistral-5-flash"
        ).map { AiPresetModel(it) },
        keyHintRu = AppText.get(R.string.code_one_key_for_models_from_different)
    );

    companion object {
        /** The service at this address, or null if the player set up something else. */
        fun of(provider: AiProvider, baseUrl: String): AiService? {
            val host = hostOf(baseUrl).ifEmpty { return null }
            return entries.firstOrNull { it.provider == provider && hostOf(it.baseUrl) == host }
        }

        fun byHost(host: String): AiService? = entries.firstOrNull { hostOf(it.baseUrl) == host }

        internal fun hostOf(url: String): String = url.trim().toHttpUrlOrNull()?.host.orEmpty()
    }
}

val AiModel.service: AiService? get() = AiService.of(provider, baseUrl)

/** Fills in the address of [service] and its first model. The key and the wish about thinking stay. */
fun AiModel.at(service: AiService): AiModel =
    copy(provider = service.provider, baseUrl = service.baseUrl, modelName = service.models.first().name)

/** Leaves the services: the address is typed by hand, and so is the model unless its name was typed already. */
fun AiModel.manual(provider: AiProvider): AiModel {
    val isSuggested = AiService.entries.any { s -> s.models.any { it.name == modelName } }
    return copy(provider = provider, baseUrl = "", modelName = if (isSuggested) "" else modelName)
}
