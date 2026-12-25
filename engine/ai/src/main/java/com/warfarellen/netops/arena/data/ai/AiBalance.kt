package com.warfarellen.netops.arena.data.ai

import org.json.JSONObject

/** What a service says about the money behind a key. */
sealed interface AiBalance {
    /** Money left on the account. DeepSeek can hold two currencies at once. */
    data class Left(val amounts: List<Amount>) : AiBalance

    /** The key has its own limit: how much of it is left, in US dollars. */
    data class KeyLimit(val left: Double, val limit: Double) : AiBalance

    /** The service only tells how much was spent with this key, in US dollars. */
    data class Spent(val amount: Double) : AiBalance

    /** A plan with a number of characters to be read aloud: how many are used, and when the count starts again. */
    data class Characters(val used: Long, val limit: Long, val resetAtMillis: Long?) : AiBalance

    data class Amount(val value: Double, val currency: String)

    companion object {
        /**
         * Where to ask about the balance with an ordinary key; null if the service has no such request. The rest show
         * the balance on their site only, or want a separate administrator key.
         */
        fun path(service: AiService?): String? = when (service) {
            AiService.DEEPSEEK -> "https://api.deepseek.com/user/balance"
            AiService.KIMI -> "https://api.moonshot.ai/v1/users/me/balance"
            // Money on the account needs a management key; an ordinary one knows only about itself.
            AiService.OPENROUTER -> "https://openrouter.ai/api/v1/key"
            else -> null
        }

        internal fun parse(service: AiService, body: String): AiBalance {
            val root = JSONObject(body)
            return when (service) {
                AiService.DEEPSEEK -> {
                    val infos = root.getJSONArray("balance_infos")
                    val all = (0 until infos.length()).map { i ->
                        infos.getJSONObject(i).let { Amount(it.getString("total_balance").toDouble(), it.getString("currency")) }
                    }
                    // An account pays in one currency; the other one is listed with a zero.
                    Left(all.filter { it.value != 0.0 }.ifEmpty { all.take(1) })
                }
                AiService.KIMI -> Left(listOf(Amount(root.getJSONObject("data").getDouble("available_balance"), "USD")))
                else -> {
                    val data = root.getJSONObject("data")
                    if (data.isNull("limit") || data.isNull("limit_remaining")) Spent(data.getDouble("usage"))
                    else KeyLimit(data.getDouble("limit_remaining"), data.getDouble("limit"))
                }
            }
        }
    }
}
