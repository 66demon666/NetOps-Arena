package com.example.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Small HTTP transport for LLM calls:
 *  - the request is cancelled together with the calling coroutine (screen closed → socket closed);
 *  - transient failures (network errors, 429, 5xx) are retried with exponential backoff and
 *    `Retry-After` support; client errors (4xx) are returned immediately.
 */
internal class LlmHttp(
    private val client: OkHttpClient = sharedClient,
    private val maxAttempts: Int = 3,
    private val baseDelayMs: Long = 700L,
    private val sleeper: suspend (Long) -> Unit = { delay(it) }
) {
    data class Reply(val code: Int, val body: String) {
        val isSuccessful: Boolean get() = code in 200..299
    }

    suspend fun execute(request: Request): Reply {
        var attempt = 0
        var lastError: IOException? = null
        while (attempt < maxAttempts) {
            attempt++
            val isLast = attempt == maxAttempts
            try {
                val (reply, retryAfterSec) = await(request)
                if (!isRetryable(reply.code) || isLast) return reply
                sleeper(backoff(attempt, retryAfterSec))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (isLast) throw e
                sleeper(backoff(attempt, null))
            }
        }
        throw lastError ?: IOException("LLM request failed")
    }

    internal fun backoff(attempt: Int, retryAfterSec: Long?): Long {
        if (retryAfterSec != null && retryAfterSec > 0) {
            return TimeUnit.SECONDS.toMillis(retryAfterSec.coerceAtMost(MAX_RETRY_AFTER_SEC))
        }
        return baseDelayMs shl (attempt - 1).coerceAtMost(4)
    }

    private suspend fun await(request: Request): Pair<Reply, Long?> =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            val body = it.body?.string().orEmpty()
                            val retryAfter = it.header("Retry-After")?.trim()?.toLongOrNull()
                            if (cont.isActive) cont.resume(Reply(it.code, body) to retryAfter)
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                    }
                }
            })
        }

    companion object {
        private const val MAX_RETRY_AFTER_SEC = 8L

        fun isRetryable(code: Int): Boolean = code == 429 || (code in 500..599 && code != 501)

        /** One client (and connection pool) for the whole process. */
        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(25, TimeUnit.SECONDS)
                // Thinking models (Gemini 3+/4, o-series) can take minutes before the first byte.
                .readTimeout(240, TimeUnit.SECONDS)
                .writeTimeout(25, TimeUnit.SECONDS)
                .build()
        }
    }
}
