package com.warfarellen.netops.arena.podcast

import android.app.Application
import android.os.Looper
import android.speech.tts.TextToSpeech
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PodcastControllerTest {
    private val context = RuntimeEnvironment.getApplication()
    private val finished = mutableListOf<String>()
    private val state get() = PodcastController.state.value

    private fun episode(key: String, vararg parts: String) = PodcastEpisode(key, "topic", "Тема", key, parts.toList())
    private val queue = listOf(episode("a", "раз", "два"), episode("b", "три"))

    @Before
    fun setUp() {
        ShadowTextToSpeech.addLanguageAvailability(Locale("ru", "RU"))
        PodcastController.onEpisodeFinished = { finished += it.key }
    }

    @After
    fun tearDown() {
        PodcastController.stop()
        PodcastController.onEpisodeFinished = null
        ShadowTextToSpeech.reset()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun engineAnswers(status: Int): ShadowTextToSpeech {
        val engine = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        engine.onInitListener.onInit(status)
        idle()
        return engine
    }

    @Test
    fun playsTheWholeQueueAndMarksEveryEpisode() {
        PodcastController.play(context, queue)
        assertTrue(state.isPlaying && state.isPreparing)
        val engine = engineAnswers(TextToSpeech.SUCCESS)
        assertEquals(listOf("раз", "два", "три"), engine.spokenTextList)
        assertEquals(listOf("a", "b"), finished)
        assertFalse(state.isActive)
        assertTrue(engine.isShutdown)
    }

    @Test
    fun withoutAnEngineThePlayerSaysSoAndKeepsTheQueue() {
        PodcastController.play(context, queue)
        engineAnswers(TextToSpeech.ERROR)
        assertEquals(PodcastController.Voice.NO_ENGINE, state.voice)
        assertFalse(state.isPlaying)
        assertTrue(state.isActive)
        assertTrue(finished.isEmpty())
        // The player installed an engine and tapped play again.
        PodcastController.resume()
        engineAnswers(TextToSpeech.SUCCESS)
        assertEquals(listOf("a", "b"), finished)
    }

    @Test
    fun anEngineThatDoesNotReportRussianIsStillUsed() {
        ShadowTextToSpeech.reset()
        PodcastController.play(context, queue)
        val engine = engineAnswers(TextToSpeech.SUCCESS)
        assertEquals(3, engine.spokenTextList.size)
    }

    @Test
    fun pausedBeforeTheEngineIsReadyStaysSilent() {
        PodcastController.play(context, queue, startIndex = 1)
        PodcastController.pause()
        val engine = engineAnswers(TextToSpeech.SUCCESS)
        assertTrue(engine.spokenTextList.isEmpty())
        assertEquals(1, state.index)
        PodcastController.resume()
        idle()
        assertEquals(listOf("b"), finished)
    }
}
