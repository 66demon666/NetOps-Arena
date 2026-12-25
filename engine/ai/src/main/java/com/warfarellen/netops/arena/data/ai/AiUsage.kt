package com.warfarellen.netops.arena.data.ai

import org.json.JSONObject
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

/**
 * Tokens of one request as the service counted them. [input] includes [cached], [output] includes [reasoning],
 * whatever the service itself does. [costUsd] is set only when the service names the price of the request.
 */
data class TokenUsage(
    val input: Int = 0,
    val cached: Int = 0,
    val output: Int = 0,
    val reasoning: Int = 0,
    val costUsd: Double? = null,
    /** Characters of a text read aloud, as they are billed. Most voice services count them instead of tokens. */
    val characters: Int = 0
) {
    /** A stream reports the numbers in parts, and each number only grows. */
    fun merge(next: TokenUsage) = TokenUsage(
        maxOf(input, next.input), maxOf(cached, next.cached), maxOf(output, next.output), maxOf(reasoning, next.reasoning),
        next.costUsd ?: costUsd, maxOf(characters, next.characters)
    )

    companion object {
        /** Reads a whole reply or one event of a stream; null if it says nothing about tokens. */
        internal fun of(json: JSONObject, format: StreamText.Format): TokenUsage? = when (format) {
            StreamText.Format.GEMINI -> json.optJSONObject("usageMetadata")?.let { u ->
                val thoughts = u.optInt("thoughtsTokenCount")
                TokenUsage(u.optInt("promptTokenCount"), u.optInt("cachedContentTokenCount"), u.optInt("candidatesTokenCount") + thoughts, thoughts)
            }
            StreamText.Format.ANTHROPIC -> (json.optJSONObject("usage") ?: json.optJSONObject("message")?.optJSONObject("usage"))?.let { u ->
                val cached = u.optInt("cache_read_input_tokens")
                TokenUsage(
                    input = u.optInt("input_tokens") + cached + u.optInt("cache_creation_input_tokens"),
                    cached = cached,
                    output = u.optInt("output_tokens")
                )
            }
            StreamText.Format.OPENAI -> {
                // Kimi puts the numbers of a stream inside the choice.
                val usage = json.optJSONObject("usage") ?: json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("usage")
                usage?.let { u ->
                    val cached = maxOf(
                        u.optJSONObject("prompt_tokens_details")?.optInt("cached_tokens") ?: 0,
                        u.optInt("prompt_cache_hit_tokens"), u.optInt("cached_tokens")
                    )
                    TokenUsage(
                        input = u.optInt("prompt_tokens"),
                        cached = cached,
                        output = u.optInt("completion_tokens"),
                        reasoning = u.optJSONObject("completion_tokens_details")?.optInt("reasoning_tokens") ?: 0,
                        costUsd = u.optDouble("cost").takeIf { it.isFinite() }
                    )
                }
            }
        }
    }
}

/**
 * Put into the coroutine context around work the player started once: all requests inside it are one generation in
 * the log. Without it every request stands alone. An empty [title] means the name of the activity is enough.
 */
class AiRun(val id: String, val title: String = "") : AbstractCoroutineContextElement(AiRun) {
    companion object Key : CoroutineContext.Key<AiRun>
}

/** One finished request to a model. It holds neither the key nor the texts. */
data class AiCall(
    val run: AiRun?,
    val activity: AiActivity?,
    /** The host of the service, for example "api.deepseek.com". */
    val host: String,
    val model: String,
    val startedAtMillis: Long,
    val durationMs: Long,
    /** Null when the service did not report it, for example because the request was stopped. */
    val usage: TokenUsage?,
    val isStopped: Boolean = false,
    val error: AiException? = null
)
