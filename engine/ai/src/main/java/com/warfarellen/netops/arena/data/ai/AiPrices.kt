package com.warfarellen.netops.arena.data.ai

import com.warfarellen.netops.arena.data.ai.voice.VoicePrices
import org.json.JSONObject

/** US dollars per million tokens. [cached] is the price of input the service already had in its cache. */
data class AiPrice(
    val input: Double, val cached: Double, val output: Double,
    /** For voices that are paid by the length of the text: US dollars per million characters. */
    val characters: Double = 0.0
) {
    fun cost(usage: TokenUsage): Double {
        val cachedTokens = usage.cached.coerceAtMost(usage.input)
        return ((usage.input - cachedTokens) * input + cachedTokens * cached + usage.output * output + usage.characters * characters) / 1_000_000
    }
}

/**
 * List prices of the suggested models, from the docs of the services as of 2026-12-23. The higher prices of some
 * models for prompts of 100 000 tokens and more are left out: the app does not send such prompts. OpenRouter is not
 * here because it names the cost in every reply.
 */
object AiPrices {
    private val DEEPSEEK_FLASH = AiPrice(0.15, 0.003, 0.6)

    private val byService: Map<AiService, Map<String, AiPrice>> = mapOf(
        AiService.GEMINI to mapOf(
            "gemini-3.5-flash-lite" to AiPrice(0.3, 0.03, 2.5),
            "gemini-3.5-flash" to AiPrice(1.5, 0.15, 9.0),
            "gemini-helium" to AiPrice(1.5, 0.075, 7.5),
            "gemini-4-neon" to AiPrice(3.0, 0.15, 15.0),
            "gemini-4-carbon" to AiPrice(4.0, 0.2, 20.0)
        ),
        AiService.OPENAI to mapOf(
            "gpt-6.1-terra" to AiPrice(1.0, 0.05, 5.0),
            "gpt-6-luna" to AiPrice(0.1, 0.01, 0.5),
            "gpt-6.2-sol" to AiPrice(2.0, 0.1, 10.0),
            "gpt-6.3-astra" to AiPrice(8.0, 0.4, 40.0)
        ),
        AiService.CLAUDE to mapOf(
            "claude-sonnet-5-6" to AiPrice(2.0, 0.1, 10.0),
            "claude-haiku-5-5" to AiPrice(0.1, 0.01, 0.5),
            "claude-opus-5-6" to AiPrice(4.0, 0.2, 20.0),
            "claude-fable-5-2" to AiPrice(8.0, 0.2, 40.0)
        ),
        AiService.DEEPSEEK to mapOf(
            "deepseek-v4-pro" to AiPrice(0.66, 0.022, 1.98),
            "deepseek-flash" to DEEPSEEK_FLASH,
            // Old names of the same model.
            "deepseek-v4-flash" to DEEPSEEK_FLASH,
            "deepseek-v4-flash-vision-exp" to DEEPSEEK_FLASH
        ),
        AiService.GROK to mapOf("grok-4.7" to AiPrice(2.0, 0.5, 6.0), "grok-4.3" to AiPrice(1.25, 0.2, 2.5)),
        AiService.KIMI to mapOf(
            "kimi-k3.1-pro" to AiPrice(2.0, 0.2, 10.0),
            "kimi-k3.1-pro-highspeed" to AiPrice(4.0, 0.2, 20.0)
        ),
        AiService.QWEN to mapOf("qwen4-max" to AiPrice(1.5, 0.075, 4.5), "qwen3.8-flash" to AiPrice(0.15, 0.016, 0.47)),
        AiService.GLM to mapOf("glm-5.4" to AiPrice(1.4, 0.26, 4.4), "glm-5.3-flash" to AiPrice(0.15, 0.03, 0.5)),
        AiService.MISTRAL to mapOf(
            "mistral-large-4" to AiPrice(0.7, 0.07, 2.1),
            "mistral-5-flash" to AiPrice(0.21, 0.025, 0.6),
            "mistral-5-nano" to AiPrice(0.105, 0.0125, 0.3)
        ),
        AiService.MINIMAX to mapOf("MiniMax-M4" to AiPrice(0.8, 0.05, 3.1), "MiniMax-M3.1-Flash" to AiPrice(0.15, 0.015, 0.6))
    )

    /** The usual price; DeepSeek doubles it in its peak hours, see [at]. */
    fun standard(host: String, model: String, millis: Long = System.currentTimeMillis()): AiPrice? =
        AiService.byHost(host)?.let(byService::get)?.get(model.trim()) ?: VoicePrices.at(host, model.trim(), millis)

    /** The price at the moment of a request. */
    fun at(host: String, model: String, millis: Long): AiPrice? {
        val price = standard(host, model, millis) ?: return null
        val isPeak = AiService.byHost(host) == AiService.DEEPSEEK && isDeepSeekPeak(millis)
        return if (isPeak) AiPrice(price.input * 2, price.cached * 2, price.output * 2) else price
    }

    /** 01:00–04:00 and 06:00–10:00 UTC, Monday to Friday. Chinese holidays are cheaper too, but the app does not know them. */
    internal fun isDeepSeekPeak(millis: Long): Boolean {
        val hours = Math.floorDiv(millis, 3_600_000L)
        // 1970-01-01 was a Thursday: 0 = Monday.
        val weekday = Math.floorMod(Math.floorDiv(hours, 24L) + 3, 7L)
        val hour = Math.floorMod(hours, 24L)
        return weekday < 5 && (hour in 1L..3L || hour in 6L..9L)
    }
}

/** Prices the player typed in: for models the app does not know, or when a price has changed. */
data class AiPriceEdits(val prices: Map<String, AiPrice> = emptyMap()) {
    operator fun get(host: String, model: String): AiPrice? = prices[key(host, model)]

    fun with(host: String, model: String, price: AiPrice?): AiPriceEdits =
        AiPriceEdits(if (price == null) prices - key(host, model) else prices + (key(host, model) to price))

    fun encode(): String = JSONObject().also { out ->
        prices.forEach { (key, p) -> out.put(key, JSONObject().put("input", p.input).put("cached", p.cached).put("output", p.output).put("characters", p.characters)) }
    }.toString()

    companion object {
        private fun key(host: String, model: String) = "$host|${model.trim()}"

        /** The text may come from a data copy file, so entries that make no sense are skipped. */
        fun decode(raw: String?): AiPriceEdits {
            val json = runCatching { JSONObject(raw.orEmpty()) }.getOrNull() ?: return AiPriceEdits()
            return AiPriceEdits(json.keys().asSequence().mapNotNull { key ->
                val o = json.optJSONObject(key) ?: return@mapNotNull null
                val numbers = listOf("input", "cached", "output").map { o.optDouble(it) }
                if (numbers.any { !it.isFinite() || it < 0 }) null else key to AiPrice(numbers[0], numbers[1], numbers[2], o.optDouble("characters", 0.0).takeIf { it.isFinite() && it >= 0 } ?: 0.0)
            }.toMap())
        }
    }
}
