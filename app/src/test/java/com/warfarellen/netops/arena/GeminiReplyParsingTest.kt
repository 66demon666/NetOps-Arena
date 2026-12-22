package com.warfarellen.netops.arena

import com.warfarellen.netops.arena.data.ai.LiveNetworkSimulatorClient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GeminiReplyParsingTest {
    private val client = LiveNetworkSimulatorClient()

    @Test
    fun thoughtPartsAndSignaturesAreSkipped() {
        val body = """{"candidates":[{"content":{"parts":[
            {"thoughtSignature":"abc"},
            {"text":"думаю...","thought":true},
            {"text":"{\"ok\":"},{"text":"true}"}
        ]},"finishReason":"STOP"}]}"""
        assertEquals("{\"ok\":true}", client.extractGeminiText(body).getOrThrow())
    }

    @Test
    fun emptyAnswerExplainsFinishReason() {
        val body = """{"candidates":[{"content":{"parts":[{"text":"x","thought":true}]},"finishReason":"MAX_TOKENS"}]}"""
        val msg = client.extractGeminiText(body).exceptionOrNull()?.message.orEmpty()
        assertTrue(msg, msg.contains("MAX_TOKENS"))
    }
}
