package com.warfarellen.netops.arena.data.ai

import kotlinx.coroutines.CancellationException
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.UnknownServiceException

/**
 * Why an AI request failed. The app shows its own text for every kind, so the messages of [AiException] are for details and logs.
 * [canRetry]: the same request may succeed when it is simply sent again. [stopsAll]: every other request would fail as well.
 */
enum class AiErrorKind(val canRetry: Boolean, val stopsAll: Boolean = false) {
    NOT_CONFIGURED(false, true),
    /** The key is wrong, revoked or has no right to use the model. */
    BAD_KEY(false, true),
    NO_BALANCE(false, true),
    /** The limit of the day, or a model that the plan does not include. */
    DAILY_LIMIT(false, true),
    RATE_LIMIT(true),
    /** The provider is overloaded or has a temporary failure. */
    OVERLOADED(true),
    MODEL_NOT_FOUND(false, true),
    /** The provider does not serve the player's country. */
    REGION(false, true),
    /** The request does not fit into the model. */
    TOO_LONG(false),
    BAD_REQUEST(false),
    NO_NETWORK(true, true),
    /** The server could not prove who it is: nothing was sent to it, and asking again gives the same. */
    CERTIFICATE(false, true),
    /** Not repeated: the player has already waited for minutes. */
    TIMEOUT(false),
    /** The reply stopped halfway for a reason other than its length. */
    INTERRUPTED(true),
    /** Something answered, but it is not an AI API. */
    WRONG_ADDRESS(false, true),
    /** The model ran out of tokens. */
    CUT_OFF(true),
    DECLINED(true),
    EMPTY(true),
    /** The reply is not the JSON that was asked for. */
    BAD_ANSWER(true),
    /** The reply is well-formed, but the app's own checks turned it down. */
    REJECTED(true),
    UNKNOWN(true)
}

open class AiException(val kind: AiErrorKind, message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

object AiErrors {
    /** Turns any failure of an AI call into an [AiException]. */
    fun of(e: Throwable): AiException = when (e) {
        is AiException -> e
        is JSONException -> AiException(AiErrorKind.BAD_ANSWER, e.message.orEmpty(), e)
        is IOException -> AiException(networkKind(e), e.message ?: e.javaClass.simpleName, e)
        else -> AiException(AiErrorKind.UNKNOWN, e.message.orEmpty(), e)
    }

    internal fun notConfigured() = AiException(AiErrorKind.NOT_CONFIGURED, "Set the API key and model in the AI settings first.")

    private fun networkKind(e: IOException): AiErrorKind = when {
        // Plain http is blocked by the system.
        e is UnknownServiceException -> AiErrorKind.WRONG_ADDRESS
        // A connection that was never made has not kept the player waiting for an answer.
        e is InterruptedIOException && e.message.orEmpty().contains("connect", ignoreCase = true) -> AiErrorKind.NO_NETWORK
        e is InterruptedIOException -> AiErrorKind.TIMEOUT
        e is java.net.UnknownHostException || e is java.net.ConnectException || e is java.net.NoRouteToHostException -> AiErrorKind.NO_NETWORK
        isBadCertificate(e) -> AiErrorKind.CERTIFICATE
        e is javax.net.ssl.SSLException && e !is javax.net.ssl.SSLProtocolException -> AiErrorKind.NO_NETWORK
        else -> AiErrorKind.INTERRUPTED
    }

    internal fun isBadCertificate(e: IOException): Boolean = e is javax.net.ssl.SSLPeerUnverifiedException ||
        (e is javax.net.ssl.SSLException && generateSequence<Throwable>(e) { it.cause }.take(10)
            .any { it is java.security.cert.CertificateException || it is java.security.cert.CertPathValidatorException })

    /** An error answer of a provider. Providers agree on the HTTP codes only in part, so the text decides where it is known. */
    fun http(provider: String, code: Int, body: String): AiException {
        val text = body.lowercase()
        fun has(vararg parts: String) = parts.any { it in text }
        val kind = when {
            has("location is not supported", "available in your country", "unsupported_country", "country, region, or territory") -> AiErrorKind.REGION
            code == 402 || has("insufficient_quota", "insufficient balance", "credit balance") -> AiErrorKind.NO_BALANCE
            code == 429 -> if (isUsedUp(body)) AiErrorKind.DAILY_LIMIT else AiErrorKind.RATE_LIMIT
            code == 401 || has("api key not valid", "api_key_invalid", "invalid api key", "invalid_api_key", "incorrect api key") -> AiErrorKind.BAD_KEY
            code == 403 -> if (has("moderation", "flagged")) AiErrorKind.DECLINED else AiErrorKind.BAD_KEY
            code == 413 || has("context length", "context_length", "maximum context", "prompt is too long", "input token count") -> AiErrorKind.TOO_LONG
            // APIs explain themselves in JSON; a web page means that the address is not one.
            code in 404..405 && text.trimStart().startsWith("<") -> AiErrorKind.WRONG_ADDRESS
            code == 404 -> AiErrorKind.MODEL_NOT_FOUND
            code in 400..499 && has("model") && has("not exist", "not found", "invalid model", "not a valid model", "unknown model") -> AiErrorKind.MODEL_NOT_FOUND
            code == 408 || code == 504 || code == 524 -> AiErrorKind.TIMEOUT
            code in 500..599 -> AiErrorKind.OVERLOADED
            code in 300..399 -> AiErrorKind.WRONG_ADDRESS
            else -> AiErrorKind.BAD_REQUEST
        }
        return AiException(kind, "$provider HTTP $code: ${message(body)}")
    }

    /** A daily limit, an empty balance or a plan without the model: waiting a minute does not help. */
    internal fun isUsedUp(body: String): Boolean =
        listOf("PerDay", "per-day", "per day", "insufficient_quota").any { body.contains(it, ignoreCase = true) } || zeroLimit.containsMatchIn(body)

    /** Gemini reports a model that the free plan does not include as a limit of zero requests. */
    private val zeroLimit = Regex("limit: 0(?![\\d.])")

    internal fun message(body: String): String {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return body.trim().take(180)
        val error = root.opt("error")
        return ((error as? JSONObject)?.optString("message") ?: error as? String)?.takeIf { it.isNotBlank() } ?: body.take(180)
    }

    /** The error of a reply that came with code 200 but whose [body] says that the request failed, or null. */
    internal fun inBody(provider: String, body: JSONObject): AiException? {
        val error = body.opt("error")?.takeIf { it is JSONObject || (it is String && it.isNotBlank()) } ?: return null
        val code = (error as? JSONObject)?.optInt("code") ?: 0
        return http(provider, if (code in 400..599) code else 500, body.toString())
    }

    /** The error behind a finish reason, or null when the model finished normally. Every provider has its own names. */
    internal fun finish(reason: String?): AiException? = when (reason?.lowercase()) {
        "length", "max_tokens", "model_context_window_exceeded" ->
            AiException(AiErrorKind.CUT_OFF, "The reply was cut off: the model ran out of tokens, often spent on reasoning ($reason)")
        "content_filter", "refusal", "safety", "prohibited_content", "blocklist", "spii", "recitation" ->
            AiException(AiErrorKind.DECLINED, "The model declined to answer this request ($reason)")
        "insufficient_system_resource", "aborted", "error" ->
            AiException(AiErrorKind.INTERRUPTED, "The provider interrupted the reply ($reason)")
        else -> null
    }

    internal fun empty(reason: String? = null) =
        AiException(AiErrorKind.EMPTY, "Empty reply from the model" + if (reason.isNullOrBlank()) "" else " ($reason)")

    /** Added to the prompt of a repeated request, so that the model does not make the same mistake again. */
    internal fun retryNote(previous: Throwable?): String = when (previous?.let(::of)?.kind) {
        AiErrorKind.CUT_OFF -> "\n\n" + AiPrompt.RETRY_CUT_OFF.text()
        AiErrorKind.BAD_ANSWER, AiErrorKind.REJECTED -> "\n\n" + AiPrompt.RETRY_BAD_ANSWER.text("reason" to previous.message.orEmpty().take(300))
        else -> ""
    }
}

/** Like mapCatching for reading a reply: what [block] throws means that the model's answer is unusable. */
internal inline fun <A, B> Result<A>.parsing(block: (A) -> B): Result<B> = fold(
    onSuccess = {
        try {
            Result.success(block(it))
        } catch (e: CancellationException) {
            throw e
        } catch (e: AiException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(AiException(AiErrorKind.BAD_ANSWER, e.message.orEmpty(), e))
        }
    },
    onFailure = { Result.failure(it) }
)
