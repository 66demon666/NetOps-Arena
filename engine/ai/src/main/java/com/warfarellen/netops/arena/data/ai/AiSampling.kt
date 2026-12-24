package com.warfarellen.netops.arena.data.ai

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

/** Settings of how a model picks its words. [field] is the name in OpenAI-like APIs, [geminiField] the one of Google. */
enum class SamplingParam(val field: String, internal val geminiField: String) {
    TEMPERATURE("temperature", "temperature"),
    TOP_P("top_p", "topP"),
    PRESENCE_PENALTY("presence_penalty", "presencePenalty"),
    FREQUENCY_PENALTY("frequency_penalty", "frequencyPenalty")
}

/** What the player set by hand. A missing parameter stays with the app (temperature) or the model (all others). */
@Immutable
data class AiSampling(val values: Map<SamplingParam, Double> = emptyMap()) {
    operator fun get(param: SamplingParam): Double? = values[param]

    fun with(param: SamplingParam, value: Double?): AiSampling = AiSampling(if (value == null) values - param else values + (param to value))

    fun encode(): String = values.entries.joinToString(";") { "${it.key.name}:${it.value}" }

    /**
     * What one request sends. [temperature] is the app's own choice for the step. A step that checks facts or answers
     * has a low one and keeps it: a check that improvises is worse than none.
     */
    internal fun forRequest(allowed: Map<SamplingParam, ClosedFloatingPointRange<Double>>, temperature: Double): Map<SamplingParam, Double> {
        val own = if (temperature <= CHECKING) emptyMap() else values
        return allowed.mapNotNull { (param, range) ->
            (own[param] ?: temperature.takeIf { param == SamplingParam.TEMPERATURE })?.let { param to it.coerceIn(range) }
        }.toMap()
    }

    companion object {
        private const val CHECKING = 0.2

        fun decode(raw: String?): AiSampling = AiSampling(
            raw.orEmpty().split(';').mapNotNull { part ->
                val param = SamplingParam.entries.firstOrNull { it.name == part.substringBefore(':') } ?: return@mapNotNull null
                part.substringAfter(':', "").toDoubleOrNull()?.takeIf { it.isFinite() }?.let { param to it }
            }.toMap()
        )
    }
}

/** Parameters per activity, stored as one string "LESSON=TEMPERATURE:0.7;TOP_P:0.9,QUIZ=TEMPERATURE:0.3". */
@Immutable
data class AiSamplingPrefs(val byActivity: Map<AiActivity, AiSampling> = emptyMap()) {
    operator fun get(activity: AiActivity): AiSampling = byActivity[activity] ?: AiSampling()

    fun with(activity: AiActivity, sampling: AiSampling): AiSamplingPrefs =
        AiSamplingPrefs(if (sampling.values.isEmpty()) byActivity - activity else byActivity + (activity to sampling))

    fun encode(): String = byActivity.entries.joinToString(",") { "${it.key.name}=${it.value.encode()}" }

    companion object {
        fun decode(raw: String?): AiSamplingPrefs = AiSamplingPrefs(
            raw.orEmpty().split(',').mapNotNull { part ->
                val activity = AiActivity.entries.firstOrNull { it.name == part.substringBefore('=') } ?: return@mapNotNull null
                AiSampling.decode(part.substringAfter('=', "")).takeIf { it.values.isNotEmpty() }?.let { activity to it }
            }.toMap()
        )
    }
}

/**
 * Which parameters change anything for a model, and within what limits. Many current models refuse them or quietly
 * ignore them, some only while they think, so an empty map is common.
 *
 * Follows the docs of the services as of December 2026; Mistral 5 follows the public list of OpenRouter.
 */
object SamplingSupport {
    private val WIDE = 0.0..2.0
    private val NARROW = 0.0..1.0
    private val SHARE = 0.05..1.0
    private val ALL = mapOf(
        SamplingParam.TEMPERATURE to WIDE, SamplingParam.TOP_P to SHARE,
        SamplingParam.PRESENCE_PENALTY to WIDE, SamplingParam.FREQUENCY_PENALTY to WIDE
    )
    private val NONE = emptyMap<SamplingParam, ClosedFloatingPointRange<Double>>()

    private fun basic(temperature: ClosedFloatingPointRange<Double>, topP: ClosedFloatingPointRange<Double> = SHARE) =
        mapOf(SamplingParam.TEMPERATURE to temperature, SamplingParam.TOP_P to topP)

    /** [choice]: the thinking the request asks for. */
    fun of(modelName: String, choice: ReasoningChoice): Map<SamplingParam, ClosedFloatingPointRange<Double>> {
        val id = ReasoningSupport.idOf(modelName)
        val support = ReasoningSupport.of(modelName)
        val isThinking = support.thinks && (choice != ReasoningChoice.Off || support.offIsMinimal)
        return when {
            // Fixed by the service (a request with another value fails) or left out of the API.
            id.startsWith("claude-") || id.startsWith("kimi-k3") || id.startsWith("minimax-m") -> NONE
            Regex("^o[134](-|$)").containsMatchIn(id) -> NONE
            Regex("^gpt-[5-9]").containsMatchIn(id) -> if (isThinking) NONE else basic(WIDE)
            // Google: ignored since Gemini 3.6 Flash and 3.5 Flash-Lite, an error in later models.
            id.startsWith("gemini-") ->
                if (Regex("^gemini-(1|2|3-pro|3-flash|3-1|3-5-(?!flash-lite))").containsMatchIn(id)) basic(WIDE) else NONE
            Regex("^deepseek-(flash|pro|v[4-9])").containsMatchIn(id) -> when {
                "flash" in id -> if (isThinking) mapOf(SamplingParam.TOP_P to 0.95..1.0) else mapOf(SamplingParam.TEMPERATURE to WIDE)
                else -> if (isThinking) NONE else basic(WIDE)
            }
            // Higher values are lowered to these by the service.
            id.startsWith("grok-") -> basic(NARROW, 0.05..0.95)
            id.startsWith("glm-") -> basic(NARROW)
            id.startsWith("mistral-5-") -> ALL - SamplingParam.TEMPERATURE
            id.startsWith("mistral-") -> ALL + (SamplingParam.TEMPERATURE to NARROW)
            // 2.0 itself is refused.
            id.startsWith("qwen") -> basic(0.0..1.9) + (SamplingParam.PRESENCE_PENALTY to WIDE)
            else -> ALL
        }
    }

    /** The values a slider stops at. */
    fun steps(param: SamplingParam, range: ClosedFloatingPointRange<Double>): List<Double> {
        val step = if (param == SamplingParam.TOP_P) (if (range.start >= 0.9) 0.01 else 0.05) else 0.1
        val count = ((range.endInclusive - range.start) / step).roundToInt()
        return (0..count).map { ((range.start + it * step) * 100).roundToInt() / 100.0 }
    }
}
