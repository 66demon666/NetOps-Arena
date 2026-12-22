package com.warfarellen.netops.arena.data.ai

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One saved model: where it lives, the key for it and how hard it thinks. */
@Immutable
data class AiModel(
    val id: String = newId(),
    val provider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val modelName: String = provider.defaultModel,
    val baseUrl: String = provider.defaultBaseUrl,
    val reasoning: AiReasoning = AiReasoning()
) {
    val isConfigured: Boolean get() = apiKey.isNotBlank() && modelName.isNotBlank()

    /** Where the key is sent. Models with the same endpoint can share one key. */
    val endpoint: Pair<AiProvider, String> get() = provider to baseUrl.trim().trimEnd('/')

    companion object {
        fun newId(): String = UUID.randomUUID().toString().take(8)
    }
}

/** The player's models, which of them is the default one, and which activities use another one. */
@Immutable
data class AiModels(
    val list: List<AiModel> = emptyList(),
    val defaultId: String? = null,
    val byActivity: Map<AiActivity, String> = emptyMap()
) {
    /** A model without a key (after loading a data copy) cannot answer, so one that has a key stands in for it. */
    val default: AiModel?
        get() = usable(defaultId) ?: list.firstOrNull { it.isConfigured } ?: find(defaultId) ?: list.firstOrNull()

    /** The model chosen for [activity], or the default one if nothing usable is chosen. */
    fun forActivity(activity: AiActivity): AiModel? = usable(byActivity[activity]) ?: default

    fun find(id: String?): AiModel? = list.firstOrNull { it.id == id }

    private fun usable(id: String?): AiModel? = find(id)?.takeIf { it.isConfigured }

    /** Replaces the model with the same id or adds a new one. */
    fun save(model: AiModel): AiModels =
        if (find(model.id) == null) copy(list = list + model, defaultId = defaultId ?: model.id)
        else copy(list = list.map { if (it.id == model.id) model else it })

    /** Activities that used the removed model go back to the default one. */
    fun remove(id: String): AiModels {
        val rest = list.filter { it.id != id }
        return AiModels(
            list = rest,
            defaultId = if (defaultId == id) copy(list = rest, defaultId = null).default?.id else defaultId,
            byActivity = byActivity.filterValues { it != id }
        )
    }

    fun withDefault(id: String): AiModels = if (find(id) == null) this else copy(defaultId = id)

    /** [id] = null: use the default model, whichever it is. */
    fun assign(activity: AiActivity, id: String?): AiModels =
        copy(byActivity = if (find(id) == null) byActivity - activity else byActivity + (activity to id!!))

    fun encodeActivities(): String = byActivity.entries.joinToString(",") { "${it.key.name}=${it.value}" }

    /** The list as JSON, without the keys: they are stored apart and encrypted. */
    fun encodeList(): String = JSONArray().also { arr ->
        list.forEach { m ->
            arr.put(
                JSONObject().put("id", m.id).put("provider", m.provider.name).put("model", m.modelName)
                    .put("baseUrl", m.baseUrl).put("reasoning", m.reasoning.encode())
            )
        }
    }.toString()

    companion object {
        /** The list may come from a data copy file, so entries that make no sense are skipped. */
        fun decode(list: String, defaultId: String?, byActivity: String?): AiModels {
            val arr = runCatching { JSONArray(list) }.getOrElse { JSONArray() }
            val models = (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").ifBlank { return@mapNotNull null }
                val provider = AiProvider.entries.firstOrNull { it.name == o.optString("provider") } ?: return@mapNotNull null
                AiModel(
                    id = id,
                    provider = provider,
                    modelName = o.optString("model").ifBlank { provider.defaultModel },
                    baseUrl = o.optString("baseUrl").ifBlank { provider.defaultBaseUrl },
                    reasoning = AiReasoning.decode(o.optString("reasoning"))
                )
            }.distinctBy { it.id }
            val activities = byActivity.orEmpty().split(',').mapNotNull { part ->
                val activity = AiActivity.entries.firstOrNull { it.name == part.substringBefore('=') } ?: return@mapNotNull null
                activity to part.substringAfter('=', "")
            }.filter { (_, id) -> models.any { it.id == id } }.toMap()
            return AiModels(models, defaultId?.takeIf { id -> models.any { it.id == id } } ?: models.firstOrNull()?.id, activities)
        }
    }
}
