package com.warfarellen.netops.arena.data.ai

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.Headers.Companion.headersOf
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.io.InterruptedIOException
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
    custom: OkHttpClient? = null,
    private val maxAttempts: Int = 3,
    private val baseDelayMs: Long = 700L,
    private val sleeper: suspend (Long) -> Unit = { delay(it) }
) {
    /** Made at the first request: building it takes long, and the app creates its engines while it starts. */
    private val client: OkHttpClient by lazy { custom ?: sharedClient }

    /** [bytes] and [headers] are only filled in for a request made with `binary`; [body] then holds the text of an error. */
    class Reply(val code: Int, val body: String, val bytes: ByteArray = ByteArray(0), val headers: Headers = headersOf()) {
        val isSuccessful: Boolean get() = code in 200..299
    }

    /**
     * [patient]: the model was asked to think hard, so the first byte may take many minutes. Such a request
     * gets a longer read timeout and is not repeated after it, which would only double the wait and the bill.
     */
    suspend fun execute(request: Request, patient: Boolean = false, stream: StreamSink? = null, binary: Boolean = false): Reply {
        val caller = if (patient) patientClient else client
        val quota = currentCoroutineContext()[QuotaWait]
        val progress = currentCoroutineContext()[DownloadProgress]
        var quotaWaits = 0
        var attempt = 0
        var lastError: IOException? = null
        while (attempt < maxAttempts) {
            attempt++
            val isLast = attempt == maxAttempts
            try {
                stream?.start()
                val (answer, retryAfterSec) = await(caller, request, stream, binary, progress)
                // An overloaded provider can also give up in the middle of a stream that began well.
                val reply = stream?.overload?.let { Reply(503, it) } ?: answer
                if (reply.code == 429) quota?.onRefused?.invoke(reply.body)
                if (!isRetryable(reply.code) || (reply.code == 429 && AiErrors.isUsedUp(reply.body))) return reply
                if (reply.code in BUSY_CODES && quota != null && quotaWaits < MAX_QUOTA_WAITS) {
                    // Waiting for a busy provider is part of a long job, not a failed attempt.
                    quotaWaits++
                    attempt--
                    val seconds = (retryAfterSec ?: retryDelay(reply.body) ?: if (reply.code == 429) DEFAULT_QUOTA_WAIT_SEC else OVERLOAD_WAIT_SEC * quotaWaits).coerceIn(1, MAX_QUOTA_WAIT_SEC)
                    quota.onWait(seconds.toInt())
                    try {
                        sleeper(TimeUnit.SECONDS.toMillis(seconds))
                    } finally {
                        quota.onWait(0)
                    }
                    continue
                }
                if (isLast) return reply
                sleeper(backoff(attempt, retryAfterSec))
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (isLast || (patient && e is InterruptedIOException) || AiErrors.isBadCertificate(e)) throw e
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

    /** Shares the connection pool with [client]. */
    private val patientClient: OkHttpClient by lazy {
        client.newBuilder().readTimeout(PATIENT_READ_TIMEOUT_MIN, TimeUnit.MINUTES).build()
    }

    private suspend fun await(caller: OkHttpClient, request: Request, stream: StreamSink?, binary: Boolean, progress: DownloadProgress?): Pair<Reply, Long?> =
        suspendCancellableCoroutine { cont ->
            val call = caller.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        try {
                            val retryAfter = it.header("Retry-After")?.trim()?.toLongOrNull()
                            if (binary && it.isSuccessful) {
                                val bytes = if (progress == null) it.body?.bytes() ?: ByteArray(0) else readBytes(it, progress)
                                if (cont.isActive) cont.resume(Reply(it.code, "", bytes, it.headers) to retryAfter)
                                return
                            }
                            val body = if (stream != null && it.isSuccessful) readStream(it, stream) { cont.isActive } else it.body?.string().orEmpty()
                            if (cont.isActive) cont.resume(Reply(it.code, body) to retryAfter)
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(e)
                        }
                    }
                }
            })
        }

    private fun readBytes(response: Response, progress: DownloadProgress): ByteArray {
        val body = response.body ?: return ByteArray(0)
        val total = body.contentLength().takeIf { it > 0 }
        val out = Buffer()
        progress.onBytes(0, total)
        while (body.source().read(out, DOWNLOAD_STEP) != -1L) progress.onBytes(out.size, total)
        return out.readByteArray()
    }

    /** Passes server-sent events to [sink]. A server that ignored the wish to stream sends an ordinary body, which is returned. */
    private fun readStream(response: Response, sink: StreamSink, isActive: () -> Boolean): String {
        val source = response.body?.source() ?: return ""
        val plain = StringBuilder()
        val data = StringBuilder()
        var isStream = false
        fun flush() {
            if (data.isNotEmpty() && isActive()) sink.event(data.toString())
            data.clear()
        }
        while (true) {
            val line = source.readUtf8Line() ?: break
            if (!isStream && plain.isBlank()) isStream = STREAM_FIELDS.any { line.startsWith(it) }
            when {
                !isStream -> plain.appendLine(line)
                line.startsWith("data:") -> {
                    if (data.isNotEmpty()) data.append('\n')
                    data.append(line.removePrefix("data:").trim())
                }
                line.isBlank() -> flush()
            }
        }
        flush()
        return plain.toString()
    }

    companion object {
        private val STREAM_FIELDS = listOf("data:", "event:", "id:", "retry:", ":")
        private const val DOWNLOAD_STEP = 64L * 1024
        private const val MAX_QUOTA_WAITS = 5
        private const val MAX_QUOTA_WAIT_SEC = 65L
        /** Too many requests, unavailable, and "overloaded" of Claude. */
        private val BUSY_CODES = setOf(429, 503, 529)
        /** Grows with every wait: 6, 12, 18 seconds and so on. */
        private const val OVERLOAD_WAIT_SEC = 6L
        private const val DEFAULT_QUOTA_WAIT_SEC = 20L
        private val retryDelayField = Regex("\"retryDelay\"\\s*:\\s*\"(\\d+)")

        /** Gemini names the wait in the body of the error instead of a header. */
        private fun retryDelay(body: String): Long? = retryDelayField.find(body)?.groupValues?.get(1)?.toLongOrNull()?.plus(1)

        private const val MAX_RETRY_AFTER_SEC = 8L
        private const val PATIENT_READ_TIMEOUT_MIN = 10L

        fun isRetryable(code: Int): Boolean = code == 429 || (code in 500..599 && code != 501)

        private val KEY_HEADERS = listOf("Authorization", "x-goog-api-key", "x-api-key", "xi-api-key")

        /** After a redirect to another server OkHttp drops only "Authorization", so the other key headers are dropped here. */
        private fun keepKeysAtHome(chain: Interceptor.Chain): Response {
            val home = chain.call().request().url
            val target = chain.request().url
            if (target.scheme == home.scheme && target.host == home.host && target.port == home.port) return chain.proceed(chain.request())
            return chain.proceed(chain.request().newBuilder().apply { KEY_HEADERS.forEach(::removeHeader) }.build())
        }

        /** One client (and connection pool) for the whole process. */
        val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(25, TimeUnit.SECONDS)
                // Thinking models (Gemini 3+/4, o-series) can take minutes before the first byte.
                .readTimeout(240, TimeUnit.SECONDS)
                .writeTimeout(25, TimeUnit.SECONDS)
                .addNetworkInterceptor(::keepKeysAtHome)
                .build()
        }
    }
}
