package com.warfarellen.netops.arena.data.ai

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class LlmHttpTest {

    private fun client(script: (Int) -> Response?, onIo: (Int) -> IOException? = { null }): Pair<OkHttpClient, () -> Int> {
        var calls = 0
        val c = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            calls++
            onIo(calls)?.let { throw it }
            script(calls) ?: chain.proceed(chain.request())
        }).build()
        return c to { calls }
    }

    private fun resp(req: Request, code: Int, body: String = "{}", retryAfter: String? = null): Response =
        Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(code).message("m")
            .apply { if (retryAfter != null) header("Retry-After", retryAfter) }
            .body(body.toResponseBody("application/json".toMediaType())).build()

    private val req = Request.Builder().url("http://localhost/x").build()

    @Test
    fun `retries 503 then succeeds`() = runTest {
        val sleeps = mutableListOf<Long>()
        val (c, calls) = client({ n -> if (n < 3) resp(req, 503) else resp(req, 200, "ok") })
        val reply = LlmHttp(c, 3, 100L, { sleeps += it }).execute(req)
        assertEquals(200, reply.code)
        assertEquals(3, calls())
        assertEquals(listOf(100L, 200L), sleeps)
    }

    @Test
    fun `does not retry client errors`() = runTest {
        val (c, calls) = client({ resp(req, 401, "nope") })
        val reply = LlmHttp(c, 3, 1L, { }).execute(req)
        assertEquals(401, reply.code)
        assertEquals(1, calls())
    }

    @Test
    fun `honours Retry-After and caps it`() = runTest {
        val sleeps = mutableListOf<Long>()
        val (c, _) = client({ n -> if (n == 1) resp(req, 429, retryAfter = "120") else resp(req, 200) })
        LlmHttp(c, 3, 100L, { sleeps += it }).execute(req)
        assertEquals(listOf(8000L), sleeps)
    }

    @Test
    fun `returns last 5xx after exhausting attempts`() = runTest {
        val (c, calls) = client({ resp(req, 500, "boom") })
        val reply = LlmHttp(c, 3, 1L, { }).execute(req)
        assertEquals(500, reply.code)
        assertEquals(3, calls())
    }

    @Test
    fun `network errors are retried and finally thrown`() = runTest {
        val (c, calls) = client({ null }, onIo = { IOException("down") })
        try {
            LlmHttp(c, 2, 1L, { }).execute(req)
            throw AssertionError("expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("down"))
        }
        assertEquals(2, calls())
    }

    @Test
    fun `retryable codes`() {
        assertTrue(LlmHttp.isRetryable(429))
        assertTrue(LlmHttp.isRetryable(502))
        assertTrue(!LlmHttp.isRetryable(501))
        assertTrue(!LlmHttp.isRetryable(400))
    }
}
