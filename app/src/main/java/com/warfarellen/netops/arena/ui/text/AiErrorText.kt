package com.warfarellen.netops.arena.ui.text

import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.data.ai.AiErrorKind
import com.warfarellen.netops.arena.data.ai.AiErrors
import com.warfarellen.netops.arena.model.AppText

/** What the player reads when an AI request failed: the reason and what to do about it, instead of the provider's own words. */
object AiErrorText {
    fun of(error: Throwable?): String {
        val e = AiErrors.of(error ?: return AppText.get(R.string.ai_error_unknown))
        return when (e.kind) {
            AiErrorKind.NOT_CONFIGURED -> AppText.get(R.string.ai_error_not_configured)
            AiErrorKind.BAD_KEY -> AppText.get(R.string.ai_error_bad_key)
            AiErrorKind.NO_BALANCE -> AppText.get(R.string.ai_error_no_balance)
            AiErrorKind.DAILY_LIMIT -> AppText.get(R.string.ai_error_daily_limit)
            AiErrorKind.RATE_LIMIT -> AppText.get(R.string.ai_error_rate_limit)
            AiErrorKind.OVERLOADED -> AppText.get(R.string.ai_error_overloaded)
            AiErrorKind.MODEL_NOT_FOUND -> AppText.get(R.string.ai_error_model_not_found)
            AiErrorKind.REGION -> AppText.get(R.string.ai_error_region)
            AiErrorKind.TOO_LONG -> AppText.get(R.string.ai_error_too_long)
            AiErrorKind.BAD_REQUEST -> AppText.get(R.string.ai_error_bad_request, e.message)
            AiErrorKind.NO_NETWORK -> AppText.get(R.string.ai_error_no_network)
            AiErrorKind.CERTIFICATE -> AppText.get(R.string.ai_error_certificate)
            AiErrorKind.TIMEOUT -> AppText.get(R.string.ai_error_timeout)
            AiErrorKind.INTERRUPTED -> AppText.get(R.string.ai_error_interrupted)
            AiErrorKind.WRONG_ADDRESS -> AppText.get(R.string.ai_error_wrong_address)
            AiErrorKind.CUT_OFF -> AppText.get(R.string.ai_error_cut_off)
            AiErrorKind.DECLINED -> AppText.get(R.string.ai_error_declined)
            AiErrorKind.EMPTY -> AppText.get(R.string.ai_error_empty)
            AiErrorKind.BAD_ANSWER -> AppText.get(R.string.ai_error_bad_answer)
            AiErrorKind.REJECTED -> AppText.get(R.string.ai_error_rejected)
            // Not from the model: such errors are raised by the app and already have a readable text.
            AiErrorKind.UNKNOWN -> e.message.orEmpty().ifBlank { AppText.get(R.string.ai_error_unknown) }
        }
    }

    /** For the connection settings, where the exact words of the server help to find the mistake. */
    fun withDetails(error: Throwable?): String {
        val text = of(error)
        val details = error?.message.orEmpty()
        return if (details.isBlank() || details in text) text else text + "\n" + AppText.get(R.string.ai_error_details, details)
    }
}
