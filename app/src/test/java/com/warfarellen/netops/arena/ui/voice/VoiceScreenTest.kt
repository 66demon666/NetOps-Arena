package com.warfarellen.netops.arena.ui.voice

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiBalance
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.voice.DriveAccess
import com.warfarellen.netops.arena.data.ai.voice.DriveCode
import com.warfarellen.netops.arena.data.ai.voice.DriveErrorKind
import com.warfarellen.netops.arena.data.ai.voice.DriveSpace
import com.warfarellen.netops.arena.data.ai.voice.StatedLimit
import com.warfarellen.netops.arena.data.ai.voice.VoiceApi
import com.warfarellen.netops.arena.data.ai.voice.VoiceModel
import com.warfarellen.netops.arena.data.ai.voice.VoiceService
import com.warfarellen.netops.arena.data.ai.voice.VoiceSettings
import com.warfarellen.netops.arena.data.ai.voice.VoiceStorage
import com.warfarellen.netops.arena.data.local.AiCallEntity
import com.warfarellen.netops.arena.podcast.DriveState
import com.warfarellen.netops.arena.podcast.LimitNotice
import com.warfarellen.netops.arena.podcast.Recording
import com.warfarellen.netops.arena.podcast.VoiceLibrary
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import com.warfarellen.netops.arena.ui.usage.KeyBalance
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import com.warfarellen.netops.arena.podcast.CacheHealth
import com.warfarellen.netops.arena.podcast.Piece
import com.warfarellen.netops.arena.podcast.PodcastController
import com.warfarellen.netops.arena.podcast.PodcastEpisode
import com.warfarellen.netops.arena.podcast.QueueProgress
import com.warfarellen.netops.arena.podcast.SoundOrigin
import com.warfarellen.netops.arena.podcast.VoiceWork
import com.warfarellen.netops.arena.ui.screens.PodcastMiniPlayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-xhdpi")
class VoiceScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val start = 1_798_200_000_000L
    private val gemini = VoiceModel("g", apiKey = "k1")
    private val eleven = VoiceModel("e", apiKey = "k2").at(VoiceService.ELEVENLABS)
    private val settings = VoiceSettings(voices = listOf(gemini, eleven, VoiceModel("y").at(VoiceService.YANDEX)), activeId = "g")
    private val done = mutableListOf<String>()
    private val actions = VoiceActions(
        save = { done += "save ${it.host} ${it.apiKey} ${it.modelName} ${it.voice}" }, remove = { done += "remove $it" }, choose = { done += "choose $it" },
        listen = { done += "listen ${it.voice}" }, loadCatalog = { done += "load ${it.host}" }, setStorage = { done += "storage $it" }, setLimit = { done += "limit $it" },
        delete = { done += "delete ${it.size}" }, signIn = { id, secret -> done += "sign in $id $secret" }
    )

    private fun recording(episode: String, part: Int, driveId: String? = null) =
        Recording("$episode$part", episode, "VLAN и транки", "Урок $episode", part, gemini.title, 1_300_000, 95_000, start + part, "$episode$part.m4a", driveId)

    private val recordings = listOf(recording("1", 0), recording("1", 1), recording("2", 0, "d"))

    private fun show(content: @Composable () -> Unit) = rule.setContent {
        NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface(Modifier.fillMaxSize(), content = content) }
    }

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }

    @Test
    fun `the page shows voices, spending, balance and limits`() {
        fun call(id: Long, at: Long, voice: VoiceModel, output: Int, characters: Int, cost: Double?) = AiCallEntity(
            id, "r$id", "Урок", AiActivity.VOICE.name, voice.host, voice.modelName, at, 9_000, true, if (output > 0) 400 else 0, 0, output, 0, cost, false, false, "",
            characters = characters
        )
        val calls = listOf(
            call(1, start - 5_000, eleven, 0, 1_400, null), call(2, start + 10, gemini, 2_600, 1_450, 0.0236), call(3, start + 20, gemini, 2_500, 1_400, 0.0227),
            call(4, start + 30, gemini, 900, 0, 0.5).copy(activity = AiActivity.LESSON.name)
        )
        val counters = VoiceCounters.of(calls, start)
        assertEquals("lessons written by a model are not reading aloud", 2, counters.today.requests)
        assertEquals(3, counters.month.requests)
        assertEquals(2, counters.requestsToday[VoiceLibrary.limitKey(gemini)])
        show {
            VoicePage(
                settings, emptyList(), CatalogUi(), PreviewUi(), counters,
                listOf(
                    KeyBalance("Google Gemini", listOf(gemini.modelName), KeyBalance.State.NotOffered),
                    KeyBalance("ElevenLabs", listOf(eleven.modelName), KeyBalance.State.Known(AiBalance.Characters(1_400, 10_000, start + 86_400_000 * 6)))
                ),
                mapOf(VoiceLibrary.limitKey(gemini) to LimitNotice(listOf(StatedLimit(10, true, false)), start)), recordings, actions
            )
        }
        shot("voice-top")
        tap("voice_phone")
        tap("voice_e")
        assertEquals(listOf("choose null", "choose e"), done)
        rule.onNodeWithTag("voice_limit_${gemini.modelName}").performScrollTo()
        shot("voice-bottom")
    }

    @Test
    fun `with no voices the phone reads and nothing is counted`() {
        show { VoicePage(VoiceSettings(), emptyList(), CatalogUi(), PreviewUi(), null, emptyList(), emptyMap(), emptyList(), actions) }
        shot("voice-empty")
        rule.onNodeWithTag("voice_spending").assertDoesNotExist()
        rule.onNodeWithTag("voice_add").assertExists()
    }

    private fun showForm(voice: VoiceModel, models: List<AiModel> = emptyList(), preview: PreviewUi = PreviewUi()) = show {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            VoiceForm(voice, isSaved = true, settings, models, CatalogUi(), preview, actions, onDone = { done += "done" })
        }
    }

    @Test
    fun `a key never follows to another service`() {
        showForm(gemini)
        shot("voice-form")
        tap("voice_listen")
        tap("voice_service"); rule.onNodeWithTag("voice_service_GROK").performClick()
        tap("voice_service"); rule.onNodeWithTag("voice_service_ELEVENLABS").performClick()
        // The key of ElevenLabs is known from the other voice.
        tap("voice_save")
        assertEquals(listOf("listen Charon", "save api.elevenlabs.io k2 eleven_v4_turbo JBFqnCBsd6RMkjVDRZzb", "done"), done)
    }

    @Test
    fun `an address of one's own needs no key`() {
        showForm(gemini)
        tap("voice_service"); rule.onNodeWithTag("voice_service_manual_OPENAI").performClick()
        rule.onNodeWithTag("voice_url").performTextReplacement("https://voice.example/v1")
        rule.onNodeWithTag("voice_model").performTextReplacement("kokoro")
        rule.onNodeWithTag("voice_name").performTextReplacement("anna")
        tap("voice_name_menu"); rule.onNodeWithTag("voice_name_load").performClick()
        shot("voice-form-own")
        tap("voice_save")
        assertEquals(listOf("load voice.example", "save voice.example  kokoro anna", "done"), done)
    }

    @Test
    fun `the key of a text model fits a voice of the same service, and an error is shown`() {
        val draft = VoiceModel("new", apiKey = "")
        showForm(draft, listOf(AiModel("t", apiKey = "text-key", baseUrl = VoiceService.GROK.baseUrl)), PreviewUi(draft, error = "Неверный ключ"))
        rule.onNodeWithTag("voice_error").assertTextContains("Неверный ключ")
        tap("voice_service"); rule.onNodeWithTag("voice_service_GROK").performClick()
        tap("voice_save")
        assertTrue(done.first(), " text-key " in done.first())
    }

    @Test
    fun `recordings can be deleted by lesson, and Drive asks for a sign-in`() {
        show { RecordingsPage(settings, recordings, DriveState(), DriveSignInUi(), actions) }
        shot("recordings")
        fun scrollTo(tag: String) = rule.onNodeWithTag("recordings_page").performScrollToNode(hasTestTag(tag))
        scrollTo("recording_1"); rule.onNodeWithTag("recording_delete_1").performClick()
        assertEquals(listOf("delete 2"), done)
        scrollTo("voice_storage"); rule.onNodeWithTag("voice_storage").performClick()
        rule.onNodeWithTag("voice_storage_drive").performClick()
        rule.onNodeWithTag("drive_client_id").performTextReplacement("id")
        rule.onNodeWithTag("drive_client_secret").performTextReplacement("s")
        shot("recordings-drive-setup")
        rule.onNodeWithTag("drive_sign_in").performClick()
        assertEquals("sign in id s", done.last())
    }

    @Test
    fun `the code of Google is shown`() {
        show { RecordingsPage(settings.copy(storage = VoiceStorage.DRIVE), emptyList(), DriveState(), DriveSignInUi(true, DriveCode("d", "ABCD-EFGH", "https://www.google.com/device", 5, 1800)), actions) }
        rule.onNodeWithTag("drive_code").assertTextContains("ABCD-EFGH")
        shot("recordings-drive-code")
    }

    @Test
    fun `a connected Drive shows its space and what went wrong`() {
        val signedIn = settings.copy(storage = VoiceStorage.DRIVE, drive = DriveAccess("i", "s", "r"))
        show { RecordingsPage(signedIn, recordings, DriveState(waiting = 2, error = DriveErrorKind.FULL), DriveSignInUi(space = DriveSpace(14_900_000_000, 16_106_127_360)), actions) }
        rule.onNodeWithText("На Google Диске кончилось место").assertExists()
        rule.onNodeWithTag("drive_sync").assertExists()
        shot("recordings-drive")
    }

    private fun lesson(n: Int) = PodcastEpisode("$n", "t", "VLAN", listOf("Зачем нужны VLAN", "Порты access и trunk", "Native VLAN")[n], listOf("текст"))
    private fun work(stage: VoiceWork.Stage, share: Float? = null, vararg lessons: Int) =
        VoiceWork(lessons.first().toLong(), lessons.map { Piece(lesson(it), 0) }, lessons.map { "k$it" }.toSet(), "Charon", stage, System.currentTimeMillis() - 12_500, 40_000, share)

    @Test
    fun `the page of recordings shows what is being made, sent and checked`() {
        val signedIn = settings.copy(storage = VoiceStorage.DRIVE, drive = DriveAccess("i", "s", "r"))
        show {
            RecordingsPage(
                signedIn, recordings, DriveState(isBusy = true, waiting = 3, sent = 1), DriveSignInUi(), actions,
                listOf(work(VoiceWork.Stage.ASKING, null, 0, 1, 2)), 0, CacheHealth(checked = 4, total = 10, broken = 1, recovered = 2)
            )
        }
        rule.onNodeWithText("Зачем нужны VLAN и ещё 2 урока").assertExists()
        rule.onNodeWithText("обычно около 40 с", substring = true).assertExists()
        rule.onNodeWithText("Проверка записей: 4 из 10").assertExists()
        rule.onNodeWithText("Отправлено записей: 1 из 4").assertExists()
        shot("recordings-progress")
    }

    @Test
    fun `the player says whether the piece is being made or comes from the cache`() {
        val queue = List(3, ::lesson)
        val marks = listOf(QueueProgress.Mark.READY, QueueProgress.Mark.MAKING, QueueProgress.Mark.NONE)
        val keys = List(3) { listOf("k$it") }
        val playing = PodcastController.State(queue, isPlaying = true, source = PodcastController.Source.NEURAL, neuralLabel = "Charon", partProgress = 0.4f, origin = SoundOrigin.CACHE)
        var state by mutableStateOf(playing)
        var progress by mutableStateOf(QueueProgress(marks, listOf(work(VoiceWork.Stage.ASKING, null, 1)), keys))
        show { PodcastMiniPlayer(state, progress = progress) }
        rule.onNodeWithTag("podcast_status", useUnmergedTree = true).assertTextContains("Из кеша · VLAN • 1 из 3")
        rule.onNodeWithTag("podcast_status", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Записано уроков: 1 из 3").assertExists()
        shot("player-progress")
        state = playing.copy(index = 1, isPreparing = true, origin = null)
        rule.waitForIdle()
        rule.onNodeWithTag("podcast_status", useUnmergedTree = true).assertTextContains("обычно около 40 с", substring = true)
        progress = progress.copy(work = listOf(work(VoiceWork.Stage.SAVING, 0.6f, 1)))
        rule.waitForIdle()
        rule.onNodeWithTag("podcast_status", useUnmergedTree = true).assertTextContains("Сохраняется в кеш: 60%")
        shot("player-saving")
    }
}
