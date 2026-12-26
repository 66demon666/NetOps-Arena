package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.engine.subnet.ModularSubnetEngine
import com.warfarellen.netops.arena.engine.topology.ModularTopologyEngine
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import org.junit.runner.RunWith

/** The depth slider must change the number of requests exactly as documented. */
@RunWith(AndroidJUnit4::class)
class DepthRequestCountTest {
    private val calls = AtomicInteger()
    private val review = """{"score":70,"verdict":"v","criteria":[],"risks":[],"improvements":[]}"""

    private fun client() = LiveNetworkSimulatorClient(
        ModularTopologyEngine(), ModularSubnetEngine(),
        LlmHttp(OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            calls.incrementAndGet()
            val body = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", review)))).toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("m")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }).build(), 1, 1L, { })
    )

    private fun requestsFor(depth: AiDepth): Int {
        calls.set(0)
        val config = AiConfig(AiProvider.OPENAI_COMPATIBLE, "k", "m", "https://api.example.com/v1",
            AiDepthPrefs().with(AiActivity.DESIGN_REVIEW, depth))
        runBlocking { client().reviewTopologyDesign(config, "{}", "req", "Middle") }
        return calls.get()
    }

    @Test
    fun designReviewIsOneRequestUnlessDeep() {
        assertEquals(1, requestsFor(AiDepth.FAST))
        assertEquals(1, requestsFor(AiDepth.STANDARD))
        assertEquals(2, requestsFor(AiDepth.DEEP))
    }
}
