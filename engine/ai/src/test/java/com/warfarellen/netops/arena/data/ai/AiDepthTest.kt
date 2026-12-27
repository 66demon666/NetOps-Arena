package com.warfarellen.netops.arena.data.ai

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiDepthTest {
    @Test
    fun defaultsToStandardAndRoundTrips() {
        val prefs = AiDepthPrefs().with(AiActivity.LESSON, AiDepth.DEEP).with(AiActivity.QUIZ, AiDepth.FAST)
        assertEquals(AiDepth.STANDARD, prefs[AiActivity.INCIDENT])
        val back = AiDepthPrefs.decode(prefs.encode())
        assertEquals(AiDepth.DEEP, back[AiActivity.LESSON])
        assertEquals(AiDepth.FAST, back[AiActivity.QUIZ])
    }

    @Test
    fun decodeIgnoresGarbage() {
        val prefs = AiDepthPrefs.decode("LESSON=DEEP,NOPE=FAST,QUIZ=ULTRA,,x")
        assertEquals(AiDepth.DEEP, prefs[AiActivity.LESSON])
        assertEquals(AiDepth.STANDARD, prefs[AiActivity.QUIZ])
        assertEquals(AiDepthPrefs(), AiDepthPrefs.decode(null))
    }

    @Test
    fun retryingStopsOnFirstSuccess() = runTest {
        var calls = 0
        val r = AiStages.retrying(attempts = 3, baseDelayMs = 1) {
            calls++
            if (calls < 2) Result.failure(IllegalStateException("429")) else Result.success("ok")
        }
        assertEquals("ok", r.getOrNull())
        assertEquals(2, calls)
    }

    @Test
    fun retryingGivesUpAfterAttempts() = runTest {
        var calls = 0
        val r = AiStages.retrying<String>(attempts = 3, baseDelayMs = 1) { calls++; Result.failure(IllegalStateException("x")) }
        assertTrue(r.isFailure)
        assertEquals(3, calls)
    }

    @Test
    fun reviewRewriteMustKeepMostOfTheText() {
        val writer = LessonWriter(LiveNetworkSimulatorClient())
        val original = "x".repeat(1000)
        assertTrue(writer.isPlausibleRewrite(original, "y".repeat(900)))
        assertFalse(writer.isPlausibleRewrite(original, "y".repeat(100)))
        assertFalse(writer.isPlausibleRewrite(original, " "))
    }
}
