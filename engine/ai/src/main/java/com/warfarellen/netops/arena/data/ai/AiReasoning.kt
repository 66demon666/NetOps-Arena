package com.warfarellen.netops.arena.data.ai

import androidx.compose.runtime.Immutable
import java.util.concurrent.ConcurrentHashMap

/** How hard a thinking model works on one answer, from the cheapest level to the most expensive one. */
enum class ReasoningEffort { LOW, MEDIUM, HIGH, XHIGH, MAX }

/**
 * The player's wish for thinking models. [effort] = null leaves the decision to the model (nothing is sent),
 * except for models that think long by default: they get their lowest level.
 * It is kept while thinking is off, so switching it back on restores the level.
 * [byDepth]: the depth of the activity decides instead; [enabled] and [effort] wait until the link is removed.
 */
@Immutable
data class AiReasoning(
    val enabled: Boolean = true,
    val effort: ReasoningEffort? = null,
    val byDepth: Boolean = false
) {
    /** The wish for work of this depth, no longer linked to it. The same wish if it does not follow the depth. */
    fun at(depth: AiDepth): AiReasoning = if (!byDepth) this else when (depth) {
        AiDepth.FAST -> AiReasoning(enabled = false)
        AiDepth.STANDARD -> AiReasoning(effort = ReasoningEffort.MEDIUM)
        AiDepth.DEEP -> AiReasoning(effort = ReasoningEffort.HIGH)
    }

    fun encode(): String =
        listOfNotNull(if (enabled) "ON" else "OFF", effort?.name, BY_DEPTH.takeIf { byDepth }).joinToString(":")

    companion object {
        private const val BY_DEPTH = "BY_DEPTH"

        fun decode(raw: String?): AiReasoning {
            val parts = raw.orEmpty().split(':')
            return AiReasoning(
                enabled = parts[0] != "OFF",
                effort = parts.getOrNull(1)?.let { name -> ReasoningEffort.entries.firstOrNull { it.name == name } },
                byDepth = BY_DEPTH in parts
            )
        }
    }
}

/** Thinking per activity, stored as one string "LESSON=ON:HIGH,QUIZ=OFF". A missing entry leaves it to the model's own setting. */
@Immutable
data class AiEffortPrefs(val byActivity: Map<AiActivity, AiReasoning> = emptyMap()) {
    operator fun get(activity: AiActivity): AiReasoning? = byActivity[activity]

    fun with(activity: AiActivity, effort: AiReasoning): AiEffortPrefs = AiEffortPrefs(byActivity + (activity to effort))

    fun encode(): String = byActivity.entries.joinToString(",") { "${it.key.name}=${it.value.encode()}" }

    companion object {
        fun decode(raw: String?): AiEffortPrefs = AiEffortPrefs(
            raw.orEmpty().split(',').mapNotNull { part ->
                val activity = AiActivity.entries.firstOrNull { it.name == part.substringBefore('=') } ?: return@mapNotNull null
                activity to AiReasoning.decode(part.substringAfter('=', ""))
            }.toMap()
        )
    }
}

/** What one request asks for, after the wish is fitted to the model. */
sealed interface ReasoningChoice {
    data object ModelDefault : ReasoningChoice
    data object Off : ReasoningChoice
    data class Level(val effort: ReasoningEffort) : ReasoningChoice

    /** The next milder request after a provider refused this one; ends at [ModelDefault], which sends nothing. */
    fun afterRefusal(): ReasoningChoice = when (this) {
        ModelDefault -> ModelDefault
        Off -> Level(ReasoningEffort.LOW)
        is Level -> when (effort) {
            ReasoningEffort.MAX -> Level(ReasoningEffort.XHIGH)
            ReasoningEffort.XHIGH -> Level(ReasoningEffort.HIGH)
            else -> ModelDefault
        }
    }
}

/**
 * What a model accepts. An empty [levels] means the model does not think at all.
 * [offIsMinimal]: thinking cannot be switched off completely, the lowest "minimal" level stands in for it.
 * [usesBudget]: the provider's own API takes a token budget instead of a level.
 * [thinksLongByDefault]: with nothing asked the service picks the top level, so an answer takes as long as at "high" or more.
 * [isKnown] = false: the model is not in the table, so a refused level is replaced at request time.
 */
@Immutable
data class ReasoningSupport(
    val levels: List<ReasoningEffort>,
    val canTurnOff: Boolean = false,
    val offIsMinimal: Boolean = false,
    val usesBudget: Boolean = false,
    val thinksLongByDefault: Boolean = false,
    val isKnown: Boolean = true
) {
    val thinks: Boolean get() = levels.isNotEmpty()

    /** A wish that follows the depth counts as standard work here; requests get theirs from [AiConfig.forActivity]. */
    fun fit(wish: AiReasoning): ReasoningChoice = when {
        wish.byDepth -> fit(wish.at(AiDepth.STANDARD))
        !thinks -> ReasoningChoice.ModelDefault
        !wish.enabled -> if (canTurnOff) ReasoningChoice.Off else ReasoningChoice.Level(levels.first())
        // Left alone, such a model thinks as long as at "high" over every request, and thoughts are billed as output.
        wish.effort == null -> if (thinksLongByDefault) ReasoningChoice.Level(levels.first()) else ReasoningChoice.ModelDefault
        else -> ReasoningChoice.Level(levels.lastOrNull { it <= wish.effort } ?: levels.first())
    }

    /** How long the player waits for the first words of an answer, and for the next ones after a pause. */
    internal fun waitLimitMs(choice: ReasoningChoice): Long = when {
        choice is ReasoningChoice.Level && choice.effort > ReasoningEffort.HIGH -> 10
        choice is ReasoningChoice.Level && choice.effort == ReasoningEffort.HIGH -> 6
        choice == ReasoningChoice.ModelDefault && thinksLongByDefault -> 6
        choice is ReasoningChoice.Level && isKnown -> 3
        else -> 4
    } * 60_000L

    /** What to ask for after the model ran out of [waitLimitMs]; null if it cannot think any less. */
    internal fun shorterThan(choice: ReasoningChoice): ReasoningChoice? = when {
        !isKnown || !thinks -> null
        canTurnOff -> ReasoningChoice.Off
        else -> ReasoningChoice.Level(levels.first())
    }.takeIf { it != choice }

    companion object {
        private val ALL = ReasoningEffort.entries.toList()
        private val TO_XHIGH = ALL - ReasoningEffort.MAX
        private val TO_HIGH = TO_XHIGH - ReasoningEffort.XHIGH
        private val NONE = ReasoningSupport(emptyList())
        private val UNKNOWN = ReasoningSupport(ALL, canTurnOff = true, isKnown = false)

        /** Kimi, GLM and Mistral 5 know three levels only and always think. */
        private val LOW_HIGH_MAX = ReasoningSupport(listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH, ReasoningEffort.MAX))

        private val CLAUDE = Regex("^claude-(opus|sonnet|haiku|fable|mythos)-(\\d+)(?:-(\\d{1,2})(?!\\d))?")
        private val GPT = Regex("^gpt-(\\d+)(?:-(\\d)(?!\\d))?")
        private val GEMINI = Regex("^gemini-(\\d+)(?:-(\\d)(?!\\d))?")

        /**
         * Looks the model up by its id; ids with a vendor prefix ("anthropic/claude-sonnet-5.6") work too.
         * Levels per model follow the provider docs as of December 2026.
         */
        fun of(modelName: String): ReasoningSupport = known.getOrPut(modelName) { find(modelName) }

        /** The settings list asks for every mode at each redraw. */
        private val known = ConcurrentHashMap<String, ReasoningSupport>()

        private fun find(modelName: String): ReasoningSupport {
            val id = idOf(modelName)
            CLAUDE.find(id)?.let { return claude(it.groupValues[1], version(it, 2)) }
            GPT.find(id)?.let { return gpt(id, version(it, 1)) }
            GEMINI.find(id)?.let { return gemini(id, version(it, 1)) }
            return when {
                id.startsWith("claude-3") || id.startsWith("gemma-3") -> NONE
                id.startsWith("gemma-4") -> ReasoningSupport(listOf(ReasoningEffort.HIGH), canTurnOff = true, offIsMinimal = true)
                id.startsWith("gpt-oss") || Regex("^o[134](-|$)").containsMatchIn(id) -> ReasoningSupport(TO_HIGH)
                id == "gemini-pro-latest" || id == "gemini-flash-latest" -> ReasoningSupport(TO_HIGH)
                id == "gemini-flash-lite-latest" ->
                    ReasoningSupport(TO_HIGH, canTurnOff = true, offIsMinimal = true)
                // deepseek-flash, deepseek-v4-pro and newer; the older ones differ from server to server.
                Regex("^deepseek-(flash|pro|v[4-9])").containsMatchIn(id) ->
                    ReasoningSupport(listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH, ReasoningEffort.MAX), canTurnOff = true, thinksLongByDefault = true)
                id.startsWith("gemini-helium") -> ReasoningSupport(TO_XHIGH, canTurnOff = true, offIsMinimal = true)
                id.startsWith("gemini-neon") -> ReasoningSupport(TO_XHIGH)
                id.startsWith("gemini-carbon") -> ReasoningSupport(TO_HIGH)
                Regex("^grok-4-[67](-|$)").containsMatchIn(id) -> ReasoningSupport(TO_XHIGH)
                Regex("^grok-4-5(-|$)").containsMatchIn(id) -> ReasoningSupport(TO_HIGH)
                Regex("^grok-4-3(-|$)").containsMatchIn(id) -> ReasoningSupport(TO_HIGH - ReasoningEffort.HIGH, canTurnOff = true)
                Regex("^kimi-k3(-1-pro|$)").containsMatchIn(id) || Regex("^glm-5-[34](-|$)").containsMatchIn(id) ->
                    LOW_HIGH_MAX.copy(thinksLongByDefault = true)
                id.startsWith("mistral-5-") -> LOW_HIGH_MAX
                id.startsWith("mistral-large-4") -> ReasoningSupport(TO_HIGH)
                Regex("^qwen4-").containsMatchIn(id) ->
                    ReasoningSupport(listOf(ReasoningEffort.LOW, ReasoningEffort.HIGH, ReasoningEffort.XHIGH), canTurnOff = true)
                Regex("^qwen3-8-(max|flash)").containsMatchIn(id) -> ReasoningSupport(TO_XHIGH, canTurnOff = true)
                Regex("^minimax-m(4|3-1)(-|$)").containsMatchIn(id) -> ReasoningSupport(ALL, thinksLongByDefault = true)
                else -> UNKNOWN
            }
        }

        /** "Anthropic/Claude-Sonnet-5.6:batch" → "claude-sonnet-5-6". */
        internal fun idOf(modelName: String): String =
            modelName.trim().lowercase().substringAfterLast('/').substringBefore(':').replace('.', '-')

        /** 5.6 → 506. */
        private fun version(match: MatchResult, group: Int): Int =
            match.groupValues[group].toInt() * 100 + (match.groupValues[group + 1].toIntOrNull() ?: 0)

        private fun claude(family: String, v: Int): ReasoningSupport = when {
            family == "fable" || family == "mythos" -> ReasoningSupport(ALL)
            v < 406 -> ReasoningSupport(TO_HIGH, canTurnOff = true, usesBudget = true)
            v == 406 -> ReasoningSupport(ALL - ReasoningEffort.XHIGH, canTurnOff = true)
            v < 505 || family == "haiku" || (family == "sonnet" && v == 505) -> ReasoningSupport(ALL, canTurnOff = true)
            else -> ReasoningSupport(ALL)
        }

        private fun gpt(id: String, v: Int): ReasoningSupport = when {
            v < 500 || id.contains("-chat") -> NONE
            v == 500 && id.contains("-pro") -> ReasoningSupport(listOf(ReasoningEffort.HIGH))
            v == 500 -> ReasoningSupport(TO_HIGH, canTurnOff = true, offIsMinimal = true)
            v < 506 && id.contains("-pro") -> ReasoningSupport(TO_XHIGH - ReasoningEffort.LOW)
            v == 501 -> ReasoningSupport(TO_HIGH, canTurnOff = !id.contains("codex"))
            v < 506 -> ReasoningSupport(TO_XHIGH, canTurnOff = !id.contains("5-2-codex"))
            v == 506 || (v == 600 && !id.contains("astra")) || id == "gpt-6-1-terra" -> ReasoningSupport(ALL, canTurnOff = true)
            else -> ReasoningSupport(ALL)
        }

        private fun gemini(id: String, v: Int): ReasoningSupport = when {
            v < 205 || id.contains("-tts") || id.contains("2-5-flash-image") -> NONE
            v == 205 -> ReasoningSupport(TO_HIGH, canTurnOff = !id.contains("pro"), usesBudget = true)
            v < 307 && !id.contains("pro") -> ReasoningSupport(TO_HIGH, canTurnOff = true, offIsMinimal = true)
            v >= 400 && listOf("neon", "hydrogen", "helium").any { it in id } -> ReasoningSupport(TO_XHIGH)
            else -> ReasoningSupport(TO_HIGH)
        }
    }
}
