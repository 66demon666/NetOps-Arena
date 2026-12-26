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
import com.warfarellen.netops.arena.data.AiArchive
import com.warfarellen.netops.arena.data.ArchiveKind
import com.warfarellen.netops.arena.data.ArchivedItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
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
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.DialogCodec
import com.warfarellen.netops.arena.model.DialogGuard
import com.warfarellen.netops.arena.model.DialogMark
import com.warfarellen.netops.arena.model.DialogPlan
import com.warfarellen.netops.arena.model.DialogRole
import com.warfarellen.netops.arena.model.DialogResult
import com.warfarellen.netops.arena.model.DialogRunCodec
import com.warfarellen.netops.arena.model.ExamAnswer
import com.warfarellen.netops.arena.model.PointMark
import com.warfarellen.netops.arena.model.DialogRun
import com.warfarellen.netops.arena.model.DialogTopic
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.ExamProblem
import com.warfarellen.netops.arena.model.InterviewTrack
import com.warfarellen.netops.arena.model.ReadyAnswer
import com.warfarellen.netops.arena.model.ClientKind
import com.warfarellen.netops.arena.model.Ticket
import com.warfarellen.netops.arena.model.TicketAct
import com.warfarellen.netops.arena.model.TicketCheck
import com.warfarellen.netops.arena.model.TicketOption
import com.warfarellen.netops.arena.model.TicketStep
import com.warfarellen.netops.arena.model.TicketTrap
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
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class DialogScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun topic(ask: String, idea: String, problem: ExamProblem) = DialogTopic("", ask, listOf(idea), problem = problem)
    private val client = DialogPlan(
        DialogRole.CLIENT, "Нина Петровна", "Телевизор не показывает", "Кабель", "Здравствуйте! Телевизор пишет «нет сети». Наверное, старый стал.",
        listOf(
            topic("Так это не телевизор старый?", "Интернет приходит по проводу в роутер", ExamProblem("Кино пропало сразу на телевизоре и телефоне. На что подумает Нина Петровна?", listOf("На провод к коробочке", "На телевизор", "На пульт", "На соседей"), 0, "Общее у них только коробочка.")),
            topic("А если опять погаснет, мне сразу звонить?", "Тёмная лампочка значит: проверь провод", ExamProblem("Лампочка под глобусом опять тёмная. С чего начать?", listOf("Купить новую", "Нажать на провод", "Подождать", "Позвонить"), 1, "Провод выпадает чаще всего."))
        ),
        ticket = Ticket(
            ClientKind.GRANNY, "Из роутера выпал кабель провайдера.",
            listOf(TicketCheck("Не горит лампочка интернета", "", "Тёмная.", true), TicketCheck("Вчера вытирали пыль", "", "Двигала.", true), TicketCheck("Телевизору четыре года", "", "Четыре.", false)),
            listOf(TicketStep("Вставить кабель", "", "Щёлкнуло, кино пошло!")), listOf(TicketTrap("Сбросить роутер", "", "Погасло.", TicketStep("Ввести пароль", "", "Вернулось.")))
        )
    )
    private val interview = DialogPlan(
        DialogRole.INTERVIEWER, "Олег", "Сетевой инженер", "Провайдер «Север»", "Здравствуйте, меня зовут Олег.",
        listOf("VLAN" to "Как вы разделите сеть офиса?", "OSPF" to "Почему соседи не сошлись?", "DHCP" to "Утром у части людей нет адреса. С чего начнёте?", "Поиск сбоя" to "Сайт не открывается у одного отдела. Что проверите?", "Работа с людьми" to "Вы сами уронили сеть. Что скажете?")
            .map { (title, q) -> DialogTopic(title, q, listOf("Первое", "Второе")) }
    )
    private val state = MutableStateFlow(DialogUiState(DialogRole.CLIENT))
    private val company = LogEntry(1, 0, 1, LogEntry.Kind.INFO, "", shown = listOf(Shown("Павел", Stat.TRUST, 5)))
    private val jobs = SupervisorJob()

    /** A write that outlives its test would block the shared store for the next one. */
    @After
    fun finishWrites() = rule.waitUntil(5000) {
        archive.isOpen.value = false
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        jobs.children.none { it.isActive }
    }

    /** Points of the proof and the number of topics that went well. */
    private val awards = mutableListOf<Pair<Int, Int>>()
    private var replies: (prompt: String) -> Result<String> = { Result.success("") }
    private lateinit var controller: DialogController

    private val archive = object : AiArchive {
        val saved = MutableStateFlow(emptyMap<String, Pair<ArchivedItem, String>>())
        /** Ends with the test: the screen watches the list for as long as it lives. */
        val isOpen = MutableStateFlow(true)
        override fun items(kind: ArchiveKind) = combine(saved, isOpen) { all, open -> all.takeIf { open }?.values?.map { it.first } }.takeWhile { it != null }.filterNotNull()
        override fun texts(kind: ArchiveKind) = saved.map { all -> all.values.map { it.second } }
        override suspend fun read(kind: ArchiveKind, id: String) = saved.value[id]?.second
        /** While it is set, a save waits for it. */
        var slow: CompletableDeferred<Unit>? = null
        override suspend fun save(kind: ArchiveKind, id: String, title: String, payload: String, isDone: Boolean) {
            slow?.await()
            saved.update { it + (id to (ArchivedItem(id, title, isDone, 1_798_300_000_000L) to payload)) }
        }
        override suspend fun delete(kind: ArchiveKind, id: String) = saved.update { it - id }
    }

    /** With [plan] its talk is going on in own words; without it the list is shown and there is no model. */
    private fun show(plan: DialogPlan? = null, role: DialogRole = plan?.role ?: DialogRole.CLIENT) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        AppText.init(ctx)
        val store = AiConfigStore(ctx)
        // Results of other tests stay in the same store.
        runBlocking { listOf("support", "interview").forEach { store.writeCache("${it}_best", ""); store.writeCache("${it}_cases", "") } }
        val config = if (plan != null) AiModel("m", apiKey = "k").let { AiConfig().with(it).copy(models = AiModels().save(it)) } else AiConfig()
        val scope = CoroutineScope(jobs + Dispatchers.Main.immediate)
        state.value = DialogUiState(role, run = plan?.let { DialogRun.start(it) })
        controller = DialogController(
            scope, state, AiWork(scope), store, DialogAi { _, _, prompt, _ -> replies(prompt) }, { config },
            stillHere = { { true } }, onStarted = { _, _ -> }, award = { _, proof, passed, _, _ -> awards += (proof?.points ?: 0) to passed; company }, archive = archive
        )
        rule.setContent {
            NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { DialogScreen(controller, EngineerLevel.JUNIOR, plan != null, onExit = {}, onOpenTopic = {}) } }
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

    /** A result waits for the write of the one before it, and that write goes on only when the main looper runs. */
    private fun waitForBest(ready: Map<String, DuelBest>.() -> Boolean) = rule.waitUntil(5000) {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        state.value.shelf.best.ready()
    }

    private fun answer(next: (ReadyAnswer) -> Boolean) = tap("dialog_answer_${state.value.run!!.options.indexOfFirst(next)}", scroll = true)

    @Test
    fun `the client is asked, helped and taught, and a week shows what stayed`() {
        show(client)
        rule.onNodeWithTag("dialog_finish").assertIsNotEnabled()
        replies = { Result.success("""{"checks":["C1"],"tone":"PLAIN","remark":"Нашла коробочку! Под глобусом лампочка тёмная."}""") }
        say("Найдите коробочку с лампочками. Какие горят?")
        replies = { Result.success("""{"unclear":"патч-корд","remark":"Патч… что? Вы попроще, милый."}""") }
        say("Проверьте патч-корд в порту WAN.")
        assertEquals(5, state.value.run!!.ticket!!.patience)
        tap("ticket_card")
        shot("dialog_client_talk")
        tap("ticket_card")
        replies = { Result.success("""{"acts":[{"id":"S1","words":"вставьте висящий проводок"}],"remark":"Щёлкнуло! И кино пошло, голубчик!"}""") }
        say("Сзади коробочки вставьте висящий проводок до щелчка.")
        assertEquals("after the fix the client wants to understand", 0, state.value.run!!.topic)
        replies = { Result.success("""{"said":[{"point":"1.1","quote":"Кино приходит по проводу"}],"remark":"Как водопровод! Кран хороший, а трубу отсоединили."}""") }
        say("Кино приходит по проводу в коробочку, а провод выпал.")
        assertEquals(listOf(0), state.value.run!!.covered)
        shot("dialog_client_fixed")
        replies = { p ->
            Result.success(
                if ("solve the problems as the client" in p) """{"answers":[{"number":1,"choice":"A","thinking":"Мне сказали, что кино приходит по проводу в коробочку."},{"number":2,"choice":"NOT_TOLD","thinking":"Что делать самой, мне не сказали."}]}"""
                else """{"topics":[{"number":1,"score":4,"points":[{"point":1,"state":"SAID","quote":"Кино приходит по проводу"}],"good":"Просто и верно."},{"number":2,"score":0,"better":"Лампочка тёмная, нажмите на провод до щелчка."}],"summary":"Причину вы нашли быстро, но одно указание было непонятным.","advice":["Вместо «патч-корд в порту WAN» скажите: «проводок сзади коробочки»."]}"""
            )
        }
        tap("dialog_finish")
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); awards.isNotEmpty() }
        rule.waitForIdle()
        assertEquals("the fix and one idea of two", listOf(2 to 2), awards)
        shot("dialog_client_result")
        rule.onNodeWithTag("dialog_result").performScrollToNode(hasTestTag("ticket_talk"))
        shot("dialog_client_result_2")
        rule.onNodeWithTag("dialog_result").performScrollToNode(hasTestTag("dialog_mark_1"))
        shot("dialog_client_result_3")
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

    private fun ticket(isAsking: Boolean, next: (TicketOption) -> Boolean) {
        tap(if (isAsking) "ticket_ask" else "ticket_do")
        tap("ticket_option_${state.value.run!!.ticketOptions(isAsking).indexOfFirst(next)}", scroll = true)
    }

    @Test
    fun `without AI a ticket is worked on with ready lines`() {
        show()
        shot("dialog_plans")
        tap("dialog_continue")
        ticket(true) { 0 in it.turn.checks }
        shot("dialog_choices")
        ticket(false) { it.wording == 0 }
        assertEquals("an unclear line costs patience", 5, state.value.run!!.ticket!!.patience)
        ticket(false) { it.turn.acts.singleOrNull()?.kind == TicketAct.Kind.TRAP }
        shot("dialog_choices_broke")
        ticket(false) { it.turn.acts.singleOrNull()?.kind == TicketAct.Kind.STEP }
        assertTrue("the damage is not repaired yet", state.value.run!!.isFixing)
        ticket(false) { it.turn.acts.singleOrNull()?.kind == TicketAct.Kind.UNDO }
        assertEquals(0, state.value.run!!.topic)
        shot("dialog_choices_explain")
        val clear = { a: ReadyAnswer -> a.score == DialogMark.MAX }
        listOf({ a: ReadyAnswer -> a.exam == null }, clear, { a: ReadyAnswer -> a.score == 1 }).forEach(::answer)
        assertTrue(state.value.run!!.isOver)
        tap("dialog_result_button")
        waitForBest { isNotEmpty() }
        assertEquals(listOf(0), state.value.result!!.good)
        assertEquals("fixed 50, one sign of two 7, patience 2 of 6 5, one idea of two 10", 72, state.value.shelf.best.values.single().percent)
        rule.runOnIdle { controller.open(state.value.run!!.plan) }
        rule.waitForIdle()
        ticket(true) { 0 in it.turn.checks }
        ticket(true) { 1 in it.turn.checks }
        ticket(false) { it.turn.acts.singleOrNull()?.kind == TicketAct.Kind.STEP }
        repeat(2) { answer(clear) }
        tap("dialog_result_button")
        waitForBest { values.single().percent == 100 }
        assertEquals(listOf(1 to 2, 1 to 3), awards)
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
        waitForBest { isNotEmpty() }
        assertEquals(listOf(3, 4, 4, 1, 4), state.value.result!!.marks.map { it.score })
        assertEquals(DuelBest(80), state.value.shelf.best.values.single())
        assertEquals(listOf(1 to 4), awards)
        rule.onNodeWithTag("dialog_result").performScrollToNode(hasTestTag("duel_company"))
    }

    @Test
    fun `an interviewer who has heard enough ends the talk and what was not asked does not count`() {
        show(interview)
        replies = { Result.success("""{"remark":"Понятно.","question":"","end":"NO"}""") }
        repeat(2) { say("Ответ номер $it") }
        replies = { Result.success("""{"remark":"Спасибо, мне всё ясно. Мы вам перезвоним.","question":"","end":"ENOUGH"}""") }
        say("И на третий вопрос отвечу")
        rule.onNodeWithTag("dialog_ended").assertExists()
        assertTrue("the last words stay until the player goes on", state.value.run!!.isOver && !state.value.isFinishing && awards.isEmpty())
        shot("dialog_interview_ended")
        replies = { Result.success("""{"topics":[{"number":1,"score":4},{"number":2,"score":4},{"number":3,"score":4},{"number":4,"score":0},{"number":5,"score":0}],"summary":"Сильно."}""") }
        tap("dialog_result_button")
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); awards.isNotEmpty() }
        assertEquals(listOf(3), awards.map { it.second })
        assertEquals(100, state.value.result!!.percent(interview))
    }

    @Test
    fun `every built-in ticket is complete and can be solved without a loss`() {
        val topics = BuiltInContent.topics.map { it.topic.id }
        assertEquals(ClientKind.entries.toSet(), DialogBank.clients.map { it.ticket!!.kind }.toSet())
        DialogBank.clients.forEach { c ->
            val t = c.ticket!!
            assertEquals(c.id, emptyList<String>(), DialogGuard.problems(c))
            assertTrue(c.id, (c.lessonId == null || c.lessonId in topics) && c.level in 1..3 && c.character.isNotBlank())
            assertTrue(c.id, t.checks.all { it.say.isNotBlank() } && t.steps.all { it.say.isNotBlank() } && t.steps.any { it.unclear != null } && t.traps.isNotEmpty())
            c.topics.forEach { p ->
                val right = p.problem!!.answer
                assertEquals(c.id, setOf(4, 2, 1), p.answers.map { it.score }.toSet())
                assertTrue(c.id, p.answers.first { it.score == 4 }.exam!!.choice == right)
                assertTrue(c.id, p.answers.first { it.score == 1 }.exam!!.choice.let { it in p.problem!!.options.indices && it != right })
                assertTrue(c.id, p.answers.first { it.score == 2 }.next.map { it.score }.toSet() == setOf(4, 1))
            }
            var run = DialogRun.start(c, isByChoice = true)
            t.checks.indices.filter { t.checks[it].isKey }.forEach { i -> run = run.pick(run.ticketOptions(true).first { i in it.turn.checks }) }
            t.steps.indices.forEach { i -> run = run.pick(run.ticketOptions(false).first { it.turn.acts.firstOrNull() == TicketAct(TicketAct.Kind.STEP, i) }) }
            repeat(c.topics.size) { run = run.pick(run.options.first { it.score == DialogMark.MAX }) }
            assertTrue(c.id, run.isOver)
            assertEquals(c.id, 100, run.choiceResult().percent(c))
            fun TicketStep.bare() = TicketStep(act, "", result)
            val bare = c.copy(
                lessonId = null, topics = c.topics.map { it.copy(answers = emptyList()) },
                ticket = t.copy(checks = t.checks.map { it.copy(say = "") }, steps = t.steps.map { it.bare() }, traps = t.traps.map { TicketTrap(it.act, "", it.result, it.undo.bare()) })
            )
            assertEquals(bare, DialogCodec(DialogRole.CLIENT).let { it.decodeAll(it.encodeAll(listOf(c))) }.single())
        }
        assertEquals(DialogBank.clients.size, DialogBank.clients.map { it.id }.distinct().size)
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
        show(client)
        replies = { Result.failure(java.io.IOException("no network")) }
        rule.onNodeWithTag("talk_input").performTextInput("мой текст")
        rule.onNodeWithTag("talk_send").performClick()
        // The repeat after a failure waits on the main looper, whose clock stands still in tests.
        rule.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); state.value.error != null }
        rule.waitForIdle()
        rule.onNodeWithTag("talk_input").assertTextContains("мой текст")
        assertEquals(false, state.value.run!!.hasAnswers)
    }

    @Test
    fun `a talk in own words is kept and goes on where it stopped`() {
        val written = client.copy(id = "mine")
        show(written)
        rule.runOnIdle { controller.open(written) }
        replies = { Result.success("""{"acts":[{"id":"S1","words":"вставьте проводок"}],"remark":"Щёлкнуло!"}""") }
        say("Вставьте висящий проводок до щелчка.")
        val before = state.value.run!!
        rule.runOnIdle { controller.close() }
        rule.waitForIdle()
        val item = state.value.talks.single()
        assertEquals("Телевизор не показывает" to false, item.title to item.isDone)
        rule.onNodeWithTag("dialog_plans").performScrollToNode(hasTestTag("archive"))
        shot("dialog_saved_talks")
        tap("archive_open_${item.id}")
        rule.waitUntil(5000) { Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); state.value.run != null }
        assertEquals(before, state.value.run)
        assertEquals("the next answer belongs to the same talk", item.id, state.value.talkId)
        val result = DialogResult(
            listOf(DialogMark(0, 3, listOf(PointMark(PointMark.State.SAID, "words")), "good", "", "better", ExamAnswer(null, "not told")), DialogMark(1, 0, emptyList(), "", "", "")),
            "summary", listOf("advice"), before.ticket, setOf(1)
        )
        assertEquals("a result is read back whole", before to result, DialogRunCodec.decode(written, DialogRunCodec.encode(before, result)))
        rule.runOnIdle { controller.close(); controller.forget(item.id) }
        rule.waitForIdle()
        assertTrue(state.value.talks.isEmpty())
    }

    @Test
    fun `leaving a talk does not stop its saving, and a deleted talk stays deleted`() {
        val written = client.copy(id = "mine")
        show(written)
        replies = { Result.success("""{"checks":["C1"],"remark":"Тёмная."}""") }
        fun talkAndLeave(): String {
            rule.runOnIdle { controller.open(written) }
            archive.slow = CompletableDeferred()
            say("Какие лампочки горят?")
            return state.value.talkId.also { rule.runOnIdle { controller.close() } }
        }
        val kept = talkAndLeave()
        archive.slow!!.complete(Unit)
        rule.waitForIdle()
        assertEquals(setOf(kept), archive.saved.value.keys)
        val deleted = talkAndLeave()
        rule.runOnIdle { controller.forget(deleted) }
        archive.slow!!.complete(Unit)
        rule.waitForIdle()
        assertEquals(setOf(kept), archive.saved.value.keys)
    }
}
