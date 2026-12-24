package com.warfarellen.netops.arena.data.ai

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

/** All settings of one mode. [modelId] = null: the default model, whichever it is. */
@Immutable
data class AiModeSetup(val modelId: String?, val thinking: AiReasoning, val depth: AiDepth, val sampling: AiSampling)

fun AiConfig.setupOf(activity: AiActivity) = AiModeSetup(models.byActivity[activity], effortFor(activity), depthFor(activity), samplings[activity])

/**
 * Changes of the AI settings the assistant proposes, checked against the saved models. Holds the wanted settings of the
 * modes that really change. Nothing here can touch a key or the list of models.
 */
@Immutable
data class AiSettingsPlan(
    val changes: Map<AiActivity, AiModeSetup>,
    /** Parts of the request that cannot be done, as short names for the player. */
    val skipped: List<Skipped> = emptyList()
) {
    /** [subject] is a name from the request or a parameter; [activity] is where it was asked for. */
    data class Skipped(val reason: Reason, val subject: String, val activity: AiActivity? = null)
    enum class Reason { UNKNOWN_MODE, UNKNOWN_MODEL, NO_KEY, UNKNOWN_VALUE, SAMPLING_FIXED, NO_THINKING, ALWAYS_THINKS }

    companion object {
        private const val ALL = "ALL"
        private const val DEFAULT = "DEFAULT"
        private val PARAMS = SamplingParam.entries.associateBy { it.field }

        /**
         * [args]: {"changes": [{"activities": [names] or ["ALL"], "except": [names], "model", "thinking", "depth",
         * "temperature", "top_p", ...}]}. A later entry overrides an earlier one, and what is not named stays.
         */
        fun of(args: JSONObject, config: AiConfig): AiSettingsPlan {
            val skipped = LinkedHashSet<Skipped>()
            val wanted = LinkedHashMap<AiActivity, AiModeSetup>()
            val entries = args.optJSONArray("changes") ?: JSONArray().put(args)
            for (i in 0 until entries.length()) {
                val entry = entries.optJSONObject(i) ?: continue
                val except = entry.names("except").mapNotNull { modes(it, skipped) }.flatten().toSet()
                (entry.names("activities") + entry.names("activity")).mapNotNull { modes(it, skipped) }.flatten().distinct().filter { it !in except }.forEach { mode ->
                    wanted[mode] = change(wanted[mode] ?: config.setupOf(mode), entry, mode, config, skipped)
                }
            }
            return AiSettingsPlan(wanted.filter { (mode, setup) -> setup != config.setupOf(mode) }, skipped.toList())
        }

        private fun modes(name: String, skipped: MutableSet<Skipped>): List<AiActivity>? {
            if (name.equals(ALL, ignoreCase = true)) return AiActivity.entries
            return AiActivity.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let(::listOf)
                .also { if (it == null) skipped += Skipped(Reason.UNKNOWN_MODE, name) }
        }

        private fun change(from: AiModeSetup, entry: JSONObject, mode: AiActivity, config: AiConfig, skipped: MutableSet<Skipped>): AiModeSetup {
            fun skip(reason: Reason, subject: String) { skipped += Skipped(reason, subject, mode) }
            var setup = from
            entry.word("model")?.let { name ->
                val model = config.models.find(name) ?: config.models.list.filter { it.modelName.equals(name, ignoreCase = true) }.let { same -> same.firstOrNull { it.isConfigured } ?: same.firstOrNull() }
                when {
                    name.equals(DEFAULT, ignoreCase = true) -> setup = setup.copy(modelId = null)
                    model == null -> skipped += Skipped(Reason.UNKNOWN_MODEL, name)
                    !model.isConfigured -> skipped += Skipped(Reason.NO_KEY, model.modelName)
                    else -> setup = setup.copy(modelId = model.id)
                }
            }
            entry.word("depth")?.let { name ->
                val depth = AiDepth.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                if (depth == null) skip(Reason.UNKNOWN_VALUE, name) else setup = setup.copy(depth = depth)
            }
            val model = (config.models.find(setup.modelId)?.takeIf { it.isConfigured } ?: config.models.default)?.modelName ?: config.modelName
            val support = ReasoningSupport.of(model)
            entry.word("thinking")?.let { name ->
                val wish = thinking(name)
                when {
                    wish == null -> skip(Reason.UNKNOWN_VALUE, name)
                    !support.thinks -> if (wish.enabled && wish.effort != null) skip(Reason.NO_THINKING, model)
                    else -> {
                        if (!wish.enabled && !support.canTurnOff) skip(Reason.ALWAYS_THINKS, model)
                        setup = setup.copy(thinking = fitted(wish, support))
                    }
                }
            }
            val allowed = SamplingSupport.of(model, support.fit(setup.thinking.at(setup.depth)))
            PARAMS.forEach { (field, param) ->
                val raw = entry.word(field) ?: return@forEach
                val range = allowed[param]
                val value = raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
                when {
                    raw.equals(DEFAULT, ignoreCase = true) -> setup = setup.copy(sampling = setup.sampling.with(param, null))
                    value == null -> skip(Reason.UNKNOWN_VALUE, raw)
                    range == null -> skip(Reason.SAMPLING_FIXED, field)
                    // The slider stops at these values only.
                    else -> setup = setup.copy(sampling = setup.sampling.with(param, SamplingSupport.steps(param, range).minBy { kotlin.math.abs(it - value) }))
                }
            }
            return setup
        }

        /** What the settings page would let the player choose for this model. */
        private fun fitted(wish: AiReasoning, support: ReasoningSupport): AiReasoning = when {
            wish.byDepth || (wish.enabled && wish.effort == null) -> wish
            !wish.enabled && support.canTurnOff -> wish
            else -> AiReasoning(effort = (support.fit(wish) as? ReasoningChoice.Level)?.effort ?: support.levels.first())
        }

        private fun thinking(name: String): AiReasoning? = when (name.uppercase()) {
            "AUTO" -> AiReasoning()
            "OFF" -> AiReasoning(enabled = false)
            "BY_DEPTH" -> AiReasoning(byDepth = true)
            else -> ReasoningEffort.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let { AiReasoning(effort = it) }
        }

        internal fun nameOf(thinking: AiReasoning): String =
            if (thinking.byDepth) "BY_DEPTH" else if (!thinking.enabled) "OFF" else thinking.effort?.name ?: "AUTO"

        /** Arguments that bring [modes] back to what [config] has now. */
        fun restoring(config: AiConfig, modes: Set<AiActivity>): JSONObject = JSONObject().put("changes", JSONArray(modes.map { mode ->
            val setup = config.setupOf(mode)
            JSONObject().put("activities", JSONArray(listOf(mode.name))).put("model", setup.modelId ?: DEFAULT)
                .put("thinking", nameOf(setup.thinking)).put("depth", setup.depth.name)
                .also { o -> PARAMS.forEach { (field, param) -> o.put(field, setup.sampling[param] ?: DEFAULT) } }
        }))

        private fun JSONObject.word(key: String): String? = opt(key)?.takeIf { it != JSONObject.NULL }?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        private fun JSONObject.names(key: String): List<String> = when (val v = opt(key)) {
            is JSONArray -> (0 until v.length()).map { v.optString(it).trim() }.filter { it.isNotEmpty() }
            is String -> listOf(v.trim()).filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }
}

/** What the assistant is told about the settings: names, abilities and prices of the models, and what every mode uses now. Never a key. */
object AiSettingsReport {
    /** [ratings]: the player's ratings and usual spending, one line for a mode and a model. */
    fun text(config: AiConfig, cacheMode: AiCacheMode, ratings: List<String>): String = AiPrompt.ASSISTANT_SETTINGS.text(
        "models" to config.models.list.joinToString("\n") { "- " + model(it, isDefault = it.id == config.models.default?.id) },
        "modes" to AiActivity.entries.joinToString("\n") { "- " + mode(config, it) },
        "ratings" to ratings.joinToString("\n") { "- $it" },
        "cache_mode" to cacheMode.name
    )

    private fun model(m: AiModel, isDefault: Boolean): String {
        val support = ReasoningSupport.of(m.modelName)
        val service = m.service
        val price = AiPrices.standard(m.baseUrl.substringAfter("://").substringBefore('/'), m.modelName)
        val thinking = when {
            !support.thinks -> "never thinks"
            else -> "thinking " + (listOfNotNull("OFF".takeIf { support.canTurnOff }) + support.levels.map { it.name }).joinToString("|")
        }
        fun params(choice: ReasoningChoice) = SamplingSupport.of(m.modelName, choice).entries.joinToString(", ") { "${it.key.field} ${it.value.start}..${it.value.endInclusive}" }.ifEmpty { "none" }
        val thinkingOn = params(ReasoningChoice.ModelDefault)
        val thinkingOff = params(ReasoningChoice.Off)
        return listOfNotNull(
            "id ${m.id}: ${m.modelName}", service?.titleRu, "the default model".takeIf { isDefault }, "NO KEY, cannot be used".takeIf { !m.isConfigured },
            service?.models?.firstOrNull { it.name == m.modelName }?.tier?.name?.let { "tier $it" },
            price?.let { "USD per million tokens: input ${it.input}, output ${it.output}" }, thinking,
            "sampling: $thinkingOn" + if (support.canTurnOff && thinkingOff != thinkingOn) " (thinking OFF: $thinkingOff)" else ""
        ).joinToString("; ")
    }

    private fun mode(config: AiConfig, activity: AiActivity): String {
        val setup = config.setupOf(activity)
        val model = config.models.forActivity(activity)
        val sampling = setup.sampling.values.entries.joinToString(", ") { "${it.key.field} ${it.value}" }
        return "${activity.name}: model ${model?.modelName ?: "none"}" + (if (setup.modelId == null) " (default)" else "") +
            ", thinking ${AiSettingsPlan.nameOf(setup.thinking)}, depth ${setup.depth.name}" + if (sampling.isEmpty()) "" else ", $sampling"
    }
}
