package com.warfarellen.netops.arena

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AssistantAction
import com.warfarellen.netops.arena.data.content.ChallengeBank
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.ui.ActiveSessionState
import com.warfarellen.netops.arena.ui.NetOpsViewModel
import com.warfarellen.netops.arena.ui.coach.AssistantUiState
import com.warfarellen.netops.arena.ui.coach.ChatMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import com.warfarellen.netops.arena.data.local.TopologyLayoutStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetOpsViewModelSessionTest {

    private lateinit var db: NetOpsDatabase
    private lateinit var vm: NetOpsViewModel
    private val started = mutableListOf<NetOpsViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.warfarellen.netops.arena.model.AppText.init(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        val engines = NetOpsEngines()
        vm = NetOpsViewModel(NetOpsRepository(db.netOpsDao(), engines), AiConfigStore(ctx), engines)
    }

    @After
    fun tearDown() {
        // A setting still being saved for a dead main thread would block the settings of the next test class.
        runBlocking { (started + vm).distinct().forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        db.close()
        Dispatchers.resetMain()
    }

    private fun <T> await(timeoutMs: Long = 15_000, block: suspend () -> T): T =
        runBlocking { withTimeout(timeoutMs) { block() } }

    @Test
    fun `categories with Russian titles do not replace each other`() {
        listOf("Безопасность", "Мониторинг").forEach { title ->
            vm.saveCategory("", title, "", "")
            // By its own record: a built-in category may have the same title.
            await { vm.uiState.first { st -> st.categories.any { it.titleRu == title && it.id.startsWith("CAT_") } } }
        }
        val own = await { db.netOpsDao().getCustomCategoriesOnce() }
        assertEquals(setOf("Безопасность", "Мониторинг"), own.map { it.titleRu }.toSet())

        val edited = own.first { it.titleRu == "Мониторинг" }
        vm.saveCategory(edited.id, "Мониторинг сети", "", "")
        await { vm.uiState.first { st -> st.categories.any { it.titleRu == "Мониторинг сети" } } }
        assertEquals("an edit changes the same category", 2, await { db.netOpsDao().getCustomCategoriesOnce() }.size)
    }

    @Test
    fun `finishing a session with a double tap awards XP and history only once`() {
        vm.startSession(GameMode.SUBNET_BLITZ)
        val total = await { vm.uiState.first { it.activeSession != null }.activeSession!!.questions.size }
        assertTrue(total > 1)

        repeat(total) { idx ->
            val q = await { vm.uiState.first { it.activeSession?.currentIndex == idx }.activeSession!!.currentQuestion!! }
            // Correctness is irrelevant here; we only need every question answered once.
            if (q.challengeType == com.warfarellen.netops.arena.model.ChallengeType.MATCH_PAIRS) {
                q.matchPairs.indices.forEach { vm.assignMatchRight(it) }
                vm.submitMatchPairs()
            } else {
                vm.updateExactInput(q.expectedAnswers.firstOrNull() ?: "x")
                vm.submitExactInput()
            }
            await { vm.uiState.first { it.activeSession?.isRevealed == true } }
            if (idx < total - 1) {
                vm.nextQuestion()
            } else {
                // The bug: two quick taps on "Finish" launched completeSession twice.
                vm.nextQuestion()
                vm.nextQuestion()
            }
        }

        val finished = await { vm.uiState.first { it.activeSession?.isFinished == true } }
        // Give a possible (buggy) second write time to land.
        Thread.sleep(500)
        val state = await { vm.uiState.first { it.recentSessions.isNotEmpty() } }

        assertEquals("one history row", 1, state.recentSessions.size)
        assertEquals("solved counted once", total, state.profile.totalSolved)
        assertEquals("xp awarded once", finished.activeSession!!.earnedXp, state.profile.xp)
    }

    @Test
    fun `a failed save keeps the last step open for a retry`() {
        vm.startSession(GameMode.SUBNET_BLITZ)
        val total = await { vm.uiState.first { it.activeSession != null }.activeSession!!.questions.size }
        repeat(total) { idx ->
            val q = await { vm.uiState.first { it.activeSession?.currentIndex == idx }.activeSession!!.currentQuestion!! }
            if (q.challengeType == com.warfarellen.netops.arena.model.ChallengeType.MATCH_PAIRS) {
                q.matchPairs.indices.forEach { vm.assignMatchRight(it) }
                vm.submitMatchPairs()
            } else {
                vm.updateExactInput("x")
                vm.submitExactInput()
            }
            await { vm.uiState.first { it.activeSession?.isRevealed == true } }
            if (idx < total - 1) vm.nextQuestion()
        }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_history BEFORE INSERT ON engineer_profile BEGIN SELECT RAISE(ABORT, 'disk full'); END"
        )
        vm.nextQuestion()
        val failed = await { vm.uiState.first { it.activeSession?.finishError != null } }.activeSession!!
        org.junit.Assert.assertFalse(failed.isFinished)

        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_history")
        vm.nextQuestion()
        await { vm.uiState.first { it.activeSession?.isFinished == true } }
    }

    @Test
    fun `a bookmark on an unanswered task is not a due review`() {
        val q = com.warfarellen.netops.arena.data.content.ChallengeBank.allQuestions.first()
        vm.toggleBookmark(q)
        val state = await { vm.uiState.first { q.id in it.bookmarkedQuestionIds } }
        assertEquals(0, state.dueReviewCount)
    }

    @Test
    fun `a level with too few tasks is offered instead of silently mixed`() {
        vm.startTopicPractice("no_such_topic", com.warfarellen.netops.arena.model.EngineerLevel.SENIOR)
        val offer = await { vm.levelOffer.first { it != null } }!!
        assertEquals(0, offer.available)
        org.junit.Assert.assertFalse("no API key in this test", offer.canCreate)
        vm.dismissLevelOffer()
        assertEquals(null, vm.levelOffer.value)
    }

    private fun layoutPrefs() = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("test_topology", Context.MODE_PRIVATE)

    private fun newViewModel(): NetOpsViewModel {
        val engines = NetOpsEngines()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        started += vm
        return NetOpsViewModel(NetOpsRepository(db.netOpsDao(), engines), AiConfigStore(ctx), engines, layouts = TopologyLayoutStore(layoutPrefs()))
            .also { started += it }
    }

    @Test
    fun `the studio opens with the scheme as it was left`() {
        vm = newViewModel()
        val graph = await { vm.uiState.first { it.studioTopology.nodes.isNotEmpty() } }.studioTopology
        vm.updateStudioTopology(graph.copy(nodes = graph.nodes.map { if (it.id == "fw1") it.copy(x = 0.25f, y = 0.75f) else it }))
        await { while (TopologyLayoutStore(layoutPrefs()).studioDraft == null) kotlinx.coroutines.delay(50) }

        val restarted = newViewModel()
        val node = await { restarted.uiState.first { st -> st.studioTopology.nodes.any { it.id == "fw1" && it.x == 0.25f } } }
            .studioTopology.nodes.first { it.id == "fw1" }
        assertEquals(0.75f, node.y, 1e-3f)
    }

    @Test
    fun `practice says when there are too few AI tasks for the chosen share`() {
        vm.setPracticeAiShare(100)
        await { vm.uiState.first { it.aiCachePrefs.aiShare == 100 } }
        vm.startSession(GameMode.TRACK_DRILL)
        val session = await { vm.uiState.first { it.activeSession != null } }.activeSession!!
        assertEquals(5, session.questions.size)
        assertTrue(session.questions.none { it.isAiMade })
        assertEquals("Подходящих задач от ИИ не хватило: их здесь 0 из 5, остальные из базы.", session.sourceNote)

        vm.closeSession()
        vm.setPracticeAiShare(null)
        await { vm.uiState.first { it.activeSession == null && it.aiCachePrefs.aiShare == null } }
        vm.startSession(GameMode.TRACK_DRILL)
        assertEquals(null, await { vm.uiState.first { it.activeSession != null } }.activeSession!!.sourceNote)
    }

    @Test
    fun `a task keeps the places of its nodes after a restart until they are laid out anew`() {
        vm = newViewModel()
        vm.startSession(GameMode.TOPOLOGY_LAB)
        val first = await { vm.uiState.first { it.activeSession?.activeTopologyGraph != null } }.activeSession!!
        val original = first.activeTopologyGraph!!
        val id = original.nodes.first().id
        vm.moveQuestionTopologyNode(id, 0.5f, 0.85f)

        // The stored layout must be readable by a new process and must survive starting the task over.
        val stored = layoutPrefs().getString("layouts", "").orEmpty()
        assertTrue(first.currentQuestion!!.id in stored)
        vm.resetQuestionTopologyGraph()
        fun graphWhere(y: (Float) -> Boolean) = await {
            vm.uiState.first { st -> st.activeSession?.activeTopologyGraph?.nodes?.firstOrNull { it.id == id }?.let { y(it.y) } == true }
        }.activeSession!!.activeTopologyGraph!!
        graphWhere { it == 0.85f }

        vm.arrangeQuestionTopology()
        assertEquals(original.nodes.map { it.x to it.y }, graphWhere { it != 0.85f }.nodes.map { it.x to it.y })
    }

    @Test
    fun `layouts are read back and only the latest are kept`() {
        val store = TopologyLayoutStore(layoutPrefs())
        repeat(201) { store.save("k$it", mapOf("n" to (0.25f to 0.5f))) }
        val again = TopologyLayoutStore(layoutPrefs())
        assertEquals(mapOf("n" to (0.25f to 0.5f)), again.positions("k200"))
        assertTrue(again.positions("k0").isEmpty())
        layoutPrefs().edit().putString("layouts", "broken").commit()
        assertTrue(TopologyLayoutStore(layoutPrefs()).positions("k200").isEmpty())
    }

    /** State the screens only reach through a model. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> privateFlow(name: String) =
        NetOpsViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<T>

    @Test
    fun `an exam asks tasks of its own level`() {
        listOf(EngineerLevel.JUNIOR, EngineerLevel.MIDDLE, EngineerLevel.SENIOR).forEach { level ->
            vm.startLevelExam(level)
            val exam = await { vm.uiState.first { it.activeSession?.examLevel == level } }.activeSession!!
            assertEquals("$level", List(8) { level.taskDifficulty }, exam.questions.map { it.difficulty })
        }
        vm.startLevelExam(EngineerLevel.ARCHITECT)
        val design = await { vm.uiState.first { it.activeSession?.examLevel == EngineerLevel.ARCHITECT } }.activeSession!!
        assertTrue(design.questions.isNotEmpty() && design.questions.all { it.challengeType == com.warfarellen.netops.arena.model.ChallengeType.TOPOLOGY_BUILD })
    }

    @Test
    fun `an answer is kept when the player moves on while the task is being saved`() {
        await { vm.uiState.first { it.isLoaded } }
        val (first, second) = ChallengeBank.allQuestions
        val task = first.copy(id = "gen_ai_1", title = "Новая задача ИИ")
        privateFlow<ActiveSessionState?>("activeSessionFlow").value = ActiveSessionState(
            mode = GameMode.AI_QUIZ, difficulty = com.warfarellen.netops.arena.model.QuizDifficulty.ADAPTIVE, domainLabel = "x",
            questions = listOf(task, second), isRevealed = true, lastAnswerCorrect = true, startedAtMillis = 1L
        )
        vm.cacheQuestionToBank(task)
        vm.nextQuestion()
        assertEquals(1, privateFlow<ActiveSessionState?>("activeSessionFlow").value!!.currentIndex)

        val progress = await {
            db.netOpsDao().observeAllQuestionProgress().first { it.isNotEmpty() }.single()
        }
        assertEquals(db.netOpsDao().let { d -> await { d.getCustomQuestionsOnce() } }.single().id, progress.questionId)
        assertEquals(1, progress.correctCount)
    }

    private fun proposed(tool: String, args: String) {
        privateFlow<AssistantUiState>("assistantFlow").value = AssistantUiState(
            messages = listOf(ChatMessage(1, false, "x", listOf(AssistantAction(tool, "Показать подсказку", org.json.JSONObject(args)))))
        )
        vm.runAssistantAction(1, 0)
    }

    @Test
    fun `the assistant deletes a task only after a yes to a question that names it`() {
        val q = ChallengeBank.allQuestions.first()
        await { vm.uiState.first { st -> st.allEditableQuestions.any { it.id == q.id } } }
        proposed("delete_question", """{"question_id":"${q.id}"}""")
        assertTrue(q.title in vm.assistantConfirm.value!!.text)
        vm.answerAssistantConfirm(false)
        assertEquals(null, vm.assistantConfirm.value)
        Thread.sleep(300)
        assertTrue(await { db.netOpsDao().getCustomQuestionsOnce() }.isEmpty())

        vm.runAssistantAction(1, 0)
        vm.answerAssistantConfirm(true)
        await { vm.uiState.first { q.id in it.hiddenBuiltInQuestionIds } }
    }

    @Test
    fun `harmless actions of the assistant need no extra yes`() {
        val q = ChallengeBank.allQuestions.first()
        await { vm.uiState.first { st -> st.allEditableQuestions.any { it.id == q.id } } }
        proposed("bookmark_question", """{"question_id":"${q.id}"}""")
        assertEquals(null, vm.assistantConfirm.value)
        await { vm.uiState.first { q.id in it.bookmarkedQuestionIds } }
    }

    @Test
    fun `skipping the checks of a topic completes it with a mark and deleting it closes its page`() {
        val id = "top_ospf_core"
        await { vm.uiState.first { st -> st.topicMastery.any { it.topic.id == id } && st.manualArticles.any { it.topicId == id } } }
        val expected = vm.skipXp(id)
        assertTrue(expected > 0)
        vm.skipTopicChecks(id)
        val done = await { vm.uiState.first { st -> st.topicMastery.first { it.topic.id == id }.isCompleted && st.profile.xp > 0 } }
        assertTrue(done.topicMastery.first { it.topic.id == id }.isTestSkipped)
        assertEquals(expected, done.profile.xp)

        vm.openTopicPage(id)
        vm.deleteTopic(id)
        val after = await { vm.uiState.first { st -> st.deletedTopics.isNotEmpty() } }
        assertEquals(id, after.deletedTopics.single().id)
        assertTrue(after.topicMastery.none { it.topic.id == id } && after.allEditableQuestions.none { it.topicId == id } && after.manualArticles.none { it.topicId == id })
        assertEquals("the XP stays", expected, after.profile.xp)
        vm.restoreTopic(id)
        val back = await { vm.uiState.first { it.deletedTopics.isEmpty() } }
        assertTrue(back.topicMastery.first { it.topic.id == id }.isTestSkipped)
    }

    @Test
    fun `a running check can be skipped and the next step opens`() {
        val id = "top_ospf_core"
        await { vm.uiState.first { st -> st.manualArticles.any { it.topicId == id } } }
        val course = com.warfarellen.netops.arena.ui.coach.CourseBuilder.build(id, vm.uiState.value.manualArticles.filter { it.topicId == id }, emptyMap(), emptyMap())
        val step = course.steps.first { it.canSkip }
        vm.openTopicPage(id)
        vm.startCourseCheck(id, step)
        await { vm.uiState.first { it.activeSession?.canSkipCheck == true } }
        vm.skipRunningCheck()
        await { vm.uiState.first { it.activeSession == null && it.profile.xp > 0 } }
        assertEquals(course.steps[step.index + 1].key, vm.openStepKey.value)
        assertTrue(await { vm.lessonProgress.first { it[step.key]?.isSkipped == true } }.getValue(step.key).let { !it.isPassed })
    }

    @Test
    fun `a screen that opens while a setting is being saved shows the new value`() {
        val store = AiConfigStore(ApplicationProvider.getApplicationContext<Context>())
        repeat(20) { round ->
            runBlocking {
                // Readers join at different moments of the write; DataStore 1.1.7 lost the value for a quarter of them.
                val readers = (0 until 6).map { k ->
                    async(Dispatchers.Default) {
                        val start = System.nanoTime() + k * 300_000L
                        while (System.nanoTime() < start) Thread.onSpinWait()
                        withTimeout(15_000) { store.cachePrefsFlow.first { it.aiShare == round } }
                    }
                }
                store.savePracticeAiShare(round)
                readers.forEach { it.await() }
            }
        }
        await { store.savePracticeAiShare(null) }
    }
}
