package com.warfarellen.netops.arena.ui.duel

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.DialogAi
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.data.content.DialogBank
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Shown
import com.warfarellen.netops.arena.engine.career.Stat
import com.warfarellen.netops.arena.model.DialogCodec
import com.warfarellen.netops.arena.model.DialogGuard
import com.warfarellen.netops.arena.model.DialogMark
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.DialogTopic
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.ExamProblem
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.ReadyAnswer
import com.warfarellen.netops.arena.ui.text.AppText
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import com.warfarellen.netops.arena.work.AiWork
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w392dp-h850dp-hdpi")
class DialogScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun topic(ask: String, idea: String, problem: ExamProblem) = DialogTopic("", ask, listOf(idea), problem = problem)
    private val novice = DialogPlan(
        DialogRole.NOVICE, "Аня", "Почему принтер ожил сам", "ARP", "Привет! Принтер заменили, и десять минут никто не мог печатать, а потом всё заработало само.",
        listOf(
            topic("Он, наверное, просто долго включался?", "Соответствие IP и MAC хранится в кэше", ExamProblem("Сервер заменили, а IP-адрес оставили старым. Почему ПК ещё пару минут его не видит?", listOf("В таблице ПК остался старый MAC", "Сервер греется", "IP сменился сам", "Кабель занят"), 0, "ПК шлёт кадры на прежний MAC, пока запись не устареет.")),
            topic("А список адресов ведёт роутер?", "Запрос широковещательный", ExamProblem("Кто получит вопрос «чей это адрес?» в сети из 20 ПК?", listOf("Только роутер", "Все", "Никто", "Сервер"), 1, "Адрес назначения ff:ff:ff:ff:ff:ff.")),
            topic("Тогда мой компьютер знает карту всего интернета?", "Для чужой сети нужен MAC шлюза", ExamProblem("ПК открывает сайт в другой стране. Чей MAC он ищет?", listOf("Сайта", "Своего соседа", "Шлюза", "Свой"), 2, "ARP не выходит за пределы подсети."))
        )
    )
    private val interview = DialogPlan(
        DialogRole.INTERVIEWER, "Олег", "Сетевой инженер", "Провайдер «Север»", "Здравствуйте, меня зовут Олег.",
        listOf("VLAN" to "Как вы разделите сеть офиса?", "OSPF" to "Почему соседи не сошлись?", "DHCP" to "Утром у части людей нет адреса. С чего начнёте?", "Поиск сбоя" to "Сайт не открывается у одного отдела. Что проверите?", "Работа с людьми" to "Вы сами уронили сеть. Что скажете?")
            .map { (title, q) -> DialogTopic(title, q, listOf("Первое", "Второе")) }
    )
    private val state = MutableStateFlow(DialogUiState())
    private val company = LogEntry(1, 0, 1, LogEntry.Kind.INFO, "", shown = listOf(Shown("Павел", Stat.TRUST, 5)))
    private val jobs = SupervisorJob()

    /** A write that outlives its test would block the shared store for the next one. */
    @After
    fun finishWrites() = rule.waitUntil(5000) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        jobs.children.none { it.isActive }
    }

    /** Points of the proof and the number of topics that went well. */
    private val awards = mutableListOf<Pair<Int, Int>>()
    private var replies: (prompt: String) -> Result<String> = { Result.success("") }
    private lateinit var controller: DialogController

    /** With [plan] its talk is going on in own words; without it the list is shown and there is no model. */
    private fun show(plan: DialogPlan? = null, role: DialogRole? = null) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppText.init(ctx)
        val store = AiConfigStore(ctx)
        // Results of other tests stay in the same store.
        runBlocking { listOf("explain", "interview").forEach { store.writeCache("${it}_best", ""); store.writeCache("${it}_cases", "") } }
        val config = if (plan != null) AiModel("m", apiKey = "k").let { AiConfig().with(it).copy(models = AiModels().save(it)) } else AiConfig()
        val scope = CoroutineScope(jobs + Dispatchers.Main.immediate)
        controller = DialogController(
            scope, state, AiWork(scope), store, DialogAi { _, _, prompt, _ -> replies(prompt) }, { config },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, proof, passed, _, _ -> awards += (proof?.points ?: 0) to passed; company }
        )
        if (plan != null) state.value = DialogUiState(role = plan.role, run = DialogRun.start(plan))
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { DialogScreen(controller, role, EngineerLevel.JUNIOR, plan != null, onExit = {}, onOpenTopic = {}) } }
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        val dir = System.getenv("NETOPS_SCREENSHOT_DIR") ?: return
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(tag: String, scroll: Boolean = false) {
        rule.onNodeWithTag(tag).let { if (scroll) it.performScrollTo() else it }.performClick()
        rule.waitForIdle()
    }

    private fun say(text: String) {
        rule.onNodeWithTag("talk_input").performTextInput(text)
        tap("talk_send")
        // A repeat of the request waits on the main looper, whose clock stands still in tests.
        rule.waitUntil(5000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(1, java.util.concurrent.TimeUnit.SECONDS); !state.value.isReplying }
        rule.waitForIdle()
    }

    private fun answer(next: (ReadyAnswer) -> Boolean) = tap("dialog_answer_${state.value.run!!.options.indexOfFirst(next)}", scroll = true)

    @Test
    fun `the novice learns, solves the problems and the words are reviewed`() {
        show(novice)
        rule.onNodeWithTag("dialog_finish").assertIsNotEnabled()
        replies = { Result.success("""{"said":[{"point":"1.1","quote":"запоминает его в таблице"},{"point":"2.1","quote":"спрашивает всех сразу"}],"remark":"Как визитка в кармане: телефон сменился, а визитка старая.","question":"И долго он её носит?"}""") }
        say("Компьютер узнаёт MAC-адрес соседа и запоминает его в таблице.")
        assertEquals("only what was really said counts", listOf(0), state.value.run!!.covered)
        assertEquals("what is understood is not asked about", 1, state.value.run!!.topic)
        shot("dialog_novice_talk")
        replies = { p ->
            Result.success(
                if ("solve the problems as the novice" in p) """{"answers":[{"number":1,"choice":"A","thinking":"Мне сказали, что адрес запоминается в таблице, значит, там остался старый."},{"number":2,"choice":"NOT_TOLD","thinking":"Мне не сказали, кто получает вопрос."},{"number":3,"choice":"A","thinking":"Наверное, ищут сам сайт."}]}"""
                else """{"topics":[{"number":1,"score":4,"points":[{"point":1,"state":"SAID","quote":"запоминает его в таблице"}],"good":"Коротко и верно."},{"number":2,"score":0,"missing":"Не сказано, кто слышит вопрос."},{"number":3,"score":0}],"summary":"Начало хорошее, но разговор закончился рано.","advice":["Рассказать, кто отвечает на вопрос"]}"""
            )
        }
        tap("dialog_finish")
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); awards.isNotEmpty() }
        rule.waitForIdle()
        assertEquals(listOf(0 to 1), awards)
        shot("dialog_novice_result")
        rule.onNodeWithTag("dialog_result").performScrollToNode(hasTestTag("dialog_mark_0"))
        shot("dialog_novice_result_2")
    }

    @Test
    fun `the result of an interview shows the whole talk of a topic`() {
        show(interview)
        replies = { Result.success("""{"said":[{"point":"1.1","quote":"Делил сеть на отделы"}],"remark":"Хорошо.","question":"А что будет с нетегированным кадром на таком порту?"}""") }
        say("Делил сеть на отделы, между коммутаторами настраивал транк.")
        assertEquals(1, state.value.run!!.followUps)
        shot("dialog_interview_talk")
        replies = { Result.success("""{"remark":"Понятно.","question":"А что будет с нетегированным кадром на таком порту?"}""") }
        say("Попадёт в native VLAN, поэтому её лучше сменить.")
        assertEquals("the question is not repeated", 1, state.value.run!!.topic)
        replies = { Result.success("""{"topics":[{"number":1,"score":3,"points":[{"point":1,"state":"SAID","quote":"Делил сеть на отделы"},{"point":2,"state":"PARTLY","quote":"Попадёт в native VLAN"}],"good":"Есть опыт с транками.","missing":"Не сказано про список VLAN на транке.","better":"Назвал бы разрешённые VLAN и native VLAN."},{"number":2,"score":0},{"number":3,"score":0},{"number":4,"score":0},{"number":5,"score":0}],"summary":"Основы есть, ответам не хватает деталей.","advice":["Повторить транки"]}""") }
        repeat(interview.topics.size - 1) { tap("dialog_skip") }
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); awards.isNotEmpty() }
        rule.waitForIdle()
        assertEquals(listOf(0 to 1), awards)
        assertEquals(listOf("Делил сеть на отделы, между коммутаторами настраивал транк.", "Попадёт в native VLAN, поэтому её лучше сменить."), state.value.run!!.exchanges(0).map { it.answer })
        rule.onNodeWithTag("dialog_result").performScrollToNode(hasTestTag("dialog_words_0"))
        rule.onNodeWithText("«Попадёт в native VLAN, поэтому её лучше сменить.»").assertExists()
        shot("dialog_interview_result")
    }

    @Test
    fun `without AI the novice does what the chosen explanations say`() {
        show()
        shot("dialog_plans")
        tap("dialog_continue")
        shot("dialog_choices")
        val lost = { a: ReadyAnswer -> a.exam == null }
        val clear = { a: ReadyAnswer -> a.score == DialogMark.MAX }
        listOf(lost, clear, { a: ReadyAnswer -> a.score == 1 }, lost).forEach(::answer)
        assertTrue("patience is over, so the talk is too", state.value.run!!.isOver)
        tap("dialog_result_button")
        rule.waitUntil(5000) { state.value.shelf.best.isNotEmpty() }
        assertEquals(listOf(0), state.value.result!!.good)
        assertEquals("a lost explanation is not a wrong one", null, state.value.result!!.marks[2].exam!!.choice)
        rule.runOnIdle { controller.open(state.value.run!!.plan) }
        rule.waitForIdle()
        repeat(3) { answer(clear) }
        tap("dialog_result_button")
        rule.waitUntil(5000) { state.value.shelf.best.values.single().percent == 100 }
        assertEquals("one problem of three proves nothing", listOf(0 to 1, 1 to 3), awards)
    }

    @Test
    fun `without AI the chosen answers of an interview are scored by the base`() {
        show(role = DialogRole.INTERVIEWER)
        shot("dialog_plans_interview")
        tap("dialog_continue")
        fun pick(score: Int) = answer { it.score == score }
        pick(2)
        assertEquals("a weak answer brings one more question", 0, state.value.run!!.topic)
        listOf(3, 4, 4, 1, 4).forEach(::pick)
        tap("dialog_result_button")
        rule.waitUntil(5000) { state.value.shelf.best.isNotEmpty() }
        assertEquals(listOf(3, 4, 4, 1, 4), state.value.result!!.marks.map { it.score })
        assertEquals(DuelBest(80), state.value.shelf.best.values.single())
        assertEquals(listOf(1 to 4), awards)
        rule.onNodeWithTag("dialog_result").performScrollToNode(hasTestTag("duel_company"))
    }

    @Test
    fun `the character is changed on the same screen, a running talk stays`() {
        show(role = DialogRole.INTERVIEWER)
        assertEquals(DialogRole.INTERVIEWER, state.value.role)
        tap("dialog_role_novice")
        assertEquals(DialogRole.NOVICE, state.value.role)
        tap("dialog_continue")
        rule.runOnIdle { controller.choose(DialogRole.INTERVIEWER) }
        assertEquals(DialogRole.NOVICE, state.value.role)
        assertTrue(state.value.run != null)
    }

    @Test
    fun `every built-in case of the novice is complete`() {
        val topics = BuiltInContent.topics.map { it.topic.id }
        DialogBank.novice.forEach { c ->
            assertEquals(c.id, emptyList<String>(), DialogGuard.problems(c))
            assertTrue(c.id, c.lessonId in topics && c.level in 1..3 && c.character.isNotBlank())
            c.topics.forEach { t ->
                val right = t.problem!!.answer
                assertEquals(c.id, setOf(4, 2, 1), t.answers.map { it.score }.toSet())
                assertTrue(c.id, t.answers.first { it.score == 4 }.exam!!.choice == right)
                assertTrue(c.id, t.answers.first { it.score == 1 }.exam!!.choice.let { it in t.problem!!.options.indices && it != right })
                assertTrue(c.id, t.answers.first { it.score == 2 }.next.map { it.score }.toSet() == setOf(4, 1))
            }
            val bare = c.copy(lessonId = null, topics = c.topics.map { it.copy(answers = emptyList()) })
            assertEquals(bare, DialogCodec(DialogRole.NOVICE).let { it.decodeAll(it.encodeAll(listOf(c))) }.single())
        }
        assertEquals(DialogBank.novice.size, DialogBank.novice.map { it.id }.distinct().size)
    }

    @Test
    fun `every built-in interview is complete`() {
        assertEquals(InterviewTrack.entries.toSet(), DialogBank.interviews.map { it.track }.toSet())
        DialogBank.interviews.forEach { p ->
            assertEquals(p.id, emptyList<String>(), DialogGuard.problems(p))
            p.topics.forEach { t ->
                assertEquals("${p.id} ${t.title}", listOf(4, 2, 1), t.answers.map { it.score }.sortedDescending())
                t.answers.forEach { a ->
                    assertEquals("${p.id} ${t.title}", a.score == 2, a.reaction.isNotBlank() && a.next.map { it.score }.toSet() == setOf(3, 1))
                    assertTrue((a.next + a).all { it.comment.isNotBlank() && it.text.isNotBlank() })
                }
            }
            val bare = p.copy(topics = p.topics.map { it.copy(answers = emptyList()) })
            assertEquals(bare, DialogCodec(DialogRole.INTERVIEWER).let { it.decodeAll(it.encodeAll(listOf(p))) }.single())
        }
    }

    @Test
    fun `a line that was not delivered comes back to the field`() {
        show(novice)
        replies = { Result.failure(java.io.IOException("no network")) }
        rule.onNodeWithTag("talk_input").performTextInput("мой текст")
        rule.onNodeWithTag("talk_send").performClick()
        // The repeat after a failure waits on the main looper, whose clock stands still in tests.
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); state.value.error != null }
        rule.waitForIdle()
        rule.onNodeWithTag("talk_input").assertTextContains("мой текст")
        assertEquals(false, state.value.run!!.hasAnswers)
    }
}
