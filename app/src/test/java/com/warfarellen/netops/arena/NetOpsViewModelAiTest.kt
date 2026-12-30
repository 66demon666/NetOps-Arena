package com.warfarellen.netops.arena

import android.content.Context
import androidx.lifecycle.ViewModelStore
import com.warfarellen.netops.arena.model.ChallengeType
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.ui.AiBackground
import com.warfarellen.netops.arena.work.AiTask
import com.warfarellen.netops.arena.work.AiWorkItem
import com.warfarellen.netops.arena.work.AiWorkState
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.LessonWriter
import com.warfarellen.netops.arena.data.ai.LiveLesson
import com.warfarellen.netops.arena.data.ai.LiveSection
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.SyllabusLesson
import com.warfarellen.netops.arena.data.ai.ImportedCurriculumPackDto
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import com.warfarellen.netops.arena.data.ai.CoursePlace
import com.warfarellen.netops.arena.data.ai.CurriculumCategoryDto
import com.warfarellen.netops.arena.data.ai.CurriculumQuestionDto
import com.warfarellen.netops.arena.ui.screens.PlannedLesson
import com.warfarellen.netops.arena.data.ai.CategorySyllabus
import com.warfarellen.netops.arena.data.ai.CategoryReviewStep
import com.warfarellen.netops.arena.data.ai.CategoryReviewResult
import com.warfarellen.netops.arena.data.ArchiveKind
import com.warfarellen.netops.arena.data.ai.AiActivity
import com.warfarellen.netops.arena.data.ai.AiDepth
import com.warfarellen.netops.arena.data.ai.AssistantAction
import com.warfarellen.netops.arena.data.ai.setupOf
import com.warfarellen.netops.arena.ui.coach.AiResultCodec
import com.warfarellen.netops.arena.ui.coach.ChatMessage
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import org.json.JSONObject
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiProvider
import com.warfarellen.netops.arena.data.ai.SecretBox
import com.warfarellen.netops.arena.data.ai.SecretCipher
import com.warfarellen.netops.arena.data.ai.SimStepPayload
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.ai.AiEngineContract
import com.warfarellen.netops.arena.engine.ai.ModularAiEngine
import com.warfarellen.netops.arena.model.ChallengeQuestion
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.model.QuizDifficulty
import com.warfarellen.netops.arena.model.TopologyGraph
import com.warfarellen.netops.arena.ui.NetOpsUiState
import com.warfarellen.netops.arena.ui.NetOpsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** AI answers that arrive after the player has moved on must not change the screen. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetOpsViewModelAiTest {

    private class SlowAi : AiEngineContract by ModularAiEngine() {
        val incident = CompletableDeferred<Result<SimStepPayload>>()
        var quiz = CompletableDeferred<Result<List<ChallengeQuestion>>>()
        val graph = CompletableDeferred<Result<TopologyGraph>>()
        val article = CompletableDeferred<Result<ManualArticle>>()
        var packCalls = 0
        /** From this lesson on every request fails with it. */
        var lessonFailure: Pair<Int, Throwable>? = null
        /** Which model each kind of request went to, in the order of the calls. */
        val models = java.util.Collections.synchronizedList(mutableListOf<String>())
        /** Later lessons never come, as if the app was stopped in the middle. */
        var lessonsBeforeHang = Int.MAX_VALUE

        override suspend fun generateOrEditManualArticle(
            config: AiConfig, instructionPrompt: String, existingArticle: ManualArticle?, targetSection: ManualSection,
            domain: NetworkDomain, categoryId: String, includeAnatomyEmbed: Boolean
        ): Result<ManualArticle> {
            models += "article:${config.modelName}"
            return article.await()
        }

        override suspend fun startIncidentSimulation(
            config: AiConfig, difficulty: QuizDifficulty, focusLabel: String, playerContextSummary: String
        ) = incident.await()

        override suspend fun generateAiQuizSession(
            config: AiConfig, difficulty: QuizDifficulty, focusLabel: String, playerContextSummary: String,
            count: Int, avoidTitles: List<String>
        ): Result<List<ChallengeQuestion>> {
            models += "quiz:${config.modelName}"
            return quiz.await()
        }

        override suspend fun generateCategorySyllabus(config: AiConfig, categoryPrompt: String, onProgress: (com.warfarellen.netops.arena.data.ai.SyllabusProgress) -> Unit) = Result.success(
            CategorySyllabus(CurriculumCategoryDto("ROUTING_L3", "New course", "NEW", ""), listOf(SyllabusLesson("One", 1, "", sections("A", "B", "C")), SyllabusLesson("Two", 1, "", sections("D", "E", "F"))))
        )

        private fun sections(vararg titles: String) = titles.map { it to "" }
        val places = mutableListOf<CoursePlace?>()
        /** Lessons with these numbers come without tasks. */
        var withoutTasks = emptySet<Int>()
        var taskFailure: Throwable? = null

        override suspend fun generateLessonTasks(
            config: AiConfig, lesson: ImportedCurriculumPackDto, categoryTitle: String, course: CoursePlace?
        ): Result<List<CurriculumQuestionDto>> {
            taskFailure?.let { return Result.failure(it) }
            return generated().map { it.questions }.map { list -> list.map { it.copy(topicId = lesson.topic.id, categoryId = lesson.topic.categoryId) } }
        }

        private fun generated() = CurriculumTransfer.parseCurriculumPackJson(
            """{"topic":{"id":"top_custom_custom","titleRu":"T"},"article":{"title":"A","summary":"text","sections":[{"title":"S1","body":"b"},{"title":"S2","body":"b"}]},"questions":[
                {"challengeType":"EXACT_INPUT","section":2,"title":"Q","scenario":"the same question","expectedAnswers":["1"]}]}"""
        )

        /** Every lesson comes back with the same ids and the same task, as small models do. */
        override suspend fun generateCurriculumPack(
            config: AiConfig, topicPrompt: String, targetCategoryId: String, targetCategoryTitle: String,
            createNewCategory: Boolean, tier: Int, course: CoursePlace?,
            onProgress: (LessonWriter.Progress) -> Unit, onDraft: (LiveLesson) -> Unit
        ): Result<ImportedCurriculumPackDto> {
            packCalls++
            places += course
            onDraft(LiveLesson("Lesson $packCalls", "intro", listOf(LiveSection("S", "text of lesson $packCalls"))))
            onProgress(LessonWriter.Progress(1, 2, LessonWriter.Stage.SECTION, 1, 1, "S"))
            models += "lesson:${config.modelName}"
            lessonFailure?.let { (from, error) -> if (packCalls >= from) return Result.failure(error) }
            if (packCalls > lessonsBeforeHang) return kotlinx.coroutines.awaitCancellation()
            return generated().map { if (packCalls in withoutTasks) it.copy(questions = emptyList(), tasksError = IllegalStateException("bad")) else it }
        }

        override suspend fun reviewCategory(
            config: AiConfig, categoryTitle: String, packs: List<ImportedCurriculumPackDto>, inStudy: suspend () -> Set<String>, onStep: (CategoryReviewStep) -> Unit
        ) = CategoryReviewResult(listOf(packs[1], packs[0].copy(questions = emptyList())), duplicates = 1, reordered = true)

        var graphModel = ""

        override suspend fun generateTopologyGraph(config: AiConfig, architecturePrompt: String): Result<TopologyGraph> {
            graphModel = config.modelName
            return graph.await()
        }
    }

    /** Robolectric has no Android Keystore. */
    private object PlainCipher : SecretCipher {
        override fun encrypt(plain: String) = plain
        override fun decrypt(encoded: String): String? = encoded
    }

    private lateinit var db: NetOpsDatabase
    private lateinit var store: AiConfigStore
    private lateinit var vm: NetOpsViewModel
    private lateinit var repository: NetOpsRepository
    private val background by lazy { AiBackground() }
    private val ai = SlowAi()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.warfarellen.netops.arena.model.AppText.init(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        val engines = NetOpsEngines(ai = ai)
        store = AiConfigStore(ctx, SecretBox(PlainCipher))
        runBlocking { store.saveModel(AiModel("main", AiProvider.OPENAI_COMPATIBLE, "key", "m", "https://api.example.com/v1")) }
        repository = NetOpsRepository(db.netOpsDao(), engines)
        vm = NetOpsViewModel(repository, store, engines, background)
        awaitState { it.aiConfig.apiKey == "key" }
    }

    @After
    fun tearDown() {
        // The data store outlives the test: do not leave a configured provider to the next one.
        runBlocking { store.configFlow.first().models.list.forEach { store.deleteModel(it.id) } }
        db.close()
        Dispatchers.resetMain()
    }

    private fun awaitState(check: (NetOpsUiState) -> Boolean): NetOpsUiState =
        runBlocking { withTimeout(15_000) { vm.uiState.first(check) } }

    @Test
    fun `a closed live incident does not come back when the answer arrives`() {
        vm.startLiveSimulation(QuizDifficulty.L1_NOC, "OSPF")
        awaitState { it.liveSimSession?.isLoading == true }
        vm.closeLiveSim()
        awaitState { it.liveSimSession == null }
        ai.incident.complete(Result.success(SimStepPayload("Late", "", "", "", emptyList(), null, emptyList(), false, "", "{}")))
        Thread.sleep(300)
        assertNull(vm.uiState.value.liveSimSession)
    }

    private fun question(id: String) = ChallengeQuestion(
        id = id, domain = NetworkDomain.ROUTING_L3, categoryId = "ROUTING_L3", topicId = "ospf_adj", modeTag = GameMode.AI_QUIZ,
        difficulty = 2, challengeType = ChallengeType.EXACT_INPUT, title = "Generated", scenario = "What is the port?",
        expectedAnswers = listOf("179"), postMortem = "BGP", standardRef = "RFC 4271"
    )

    private fun awaitWork(check: (List<AiWorkItem>) -> Boolean): List<AiWorkItem> =
        runBlocking { withTimeout(15_000) { background.work.items.first(check) } }

    @Test
    fun `a quiz opens by itself when the player waits for it`() {
        vm.startAiQuiz("OSPF")
        awaitState { it.isGeneratingAiQuiz }
        assertTrue(awaitWork { it.isNotEmpty() }.single().isRunning)
        ai.quiz.complete(Result.success(listOf(question("q1"))))
        assertEquals(GameMode.AI_QUIZ, awaitState { it.activeSession != null }.activeSession!!.mode)
        awaitWork { it.isEmpty() }
    }

    @Test
    fun `a quiz made while the player is busy waits in the list`() {
        vm.startAiQuiz("OSPF")
        awaitState { it.isGeneratingAiQuiz }
        vm.startSession(GameMode.SUBNET_BLITZ)
        val started = awaitState { it.activeSession != null }.activeSession!!
        assertTrue(vm.uiState.value.isGeneratingAiQuiz)
        ai.quiz.complete(Result.success(listOf(question("q1"))))
        val item = awaitWork { it.singleOrNull()?.state == AiWorkState.READY }.single()
        assertEquals(started.startedAtMillis, vm.uiState.value.activeSession!!.startedAtMillis)

        vm.openWork(item.id)
        Thread.sleep(200)
        assertEquals("an unfinished session is not replaced", GameMode.SUBNET_BLITZ, vm.uiState.value.activeSession!!.mode)

        vm.closeSession()
        vm.openWork(item.id)
        val opened = awaitState { it.activeSession?.mode == GameMode.AI_QUIZ }.activeSession!!
        assertEquals(listOf("179"), opened.questions.single().expectedAnswers)
        assertTrue(background.work.items.value.isEmpty())
    }

    @Test
    fun `a quiz whose window was closed or whose app was minimised does not pop up`() {
        vm.startAiQuiz("OSPF")
        vm.hideWork(AiTask.QUIZ)
        ai.quiz.complete(Result.success(listOf(question("q1"))))
        awaitWork { it.singleOrNull()?.state == AiWorkState.READY }
        background.isAppVisible = false
        vm.startAiQuiz("BGP")
        awaitWork { list -> list.count { it.state == AiWorkState.READY } == 2 }
        assertNull(vm.uiState.value.activeSession)
    }

    @Test
    fun `a failed quiz says why and can be asked for again`() {
        vm.startAiQuiz("OSPF")
        val first = background.work.items.value.single().id
        assertFalse(vm.canRetryWork("unknown"))
        ai.quiz.complete(Result.failure(com.warfarellen.netops.arena.data.ai.AiErrors.http("API", 402, """{"error":{"message":"Insufficient Balance"}}""")))
        val failed = awaitWork { it.singleOrNull()?.state == AiWorkState.FAILED }.single()
        assertTrue(failed.message, failed.message.contains("закончились деньги") && !failed.message.contains("Insufficient"))
        assertEquals(failed.message, awaitState { it.aiQuizError != null }.aiQuizError)
        assertTrue(vm.canRetryWork(first))

        ai.quiz = CompletableDeferred()
        vm.retryWork(first)
        val again = awaitWork { it.singleOrNull()?.isRunning == true }.single()
        assertTrue(again.id != first)
        ai.quiz.complete(Result.success(listOf(question("q1"))))
        awaitState { it.activeSession != null }
        assertEquals(listOf("quiz:m", "quiz:m"), ai.models)
    }

    @Test
    fun `a failed work stays when the same kind of work is running`() {
        vm.startAiQuiz("OSPF")
        val failed = background.work.items.value.single().id
        ai.quiz.complete(Result.failure(java.io.IOException("reset")))
        awaitWork { it.single().state == AiWorkState.FAILED }
        ai.quiz = CompletableDeferred()
        vm.startAiQuiz("BGP")
        vm.retryWork(failed)
        assertEquals(listOf(AiWorkState.FAILED, AiWorkState.RUNNING), background.work.items.value.map { it.state })
        assertTrue(vm.canRetryWork(failed))
    }

    @Test
    fun `a course that ran out of money keeps its lessons and goes on later`() {
        ai.lessonFailure = 2 to com.warfarellen.netops.arena.data.ai.AiErrors.http("API", 402, "{}")
        startCourse()
        val item = awaitWork { it.singleOrNull()?.state == AiWorkState.FAILED }.single()
        assertTrue(item.message, item.message.contains("создано уроков 1 из 2") && item.message.contains("закончились деньги"))
        assertTrue(item.canResume)
        ai.lessonFailure = null
        vm.resumeWork(item.id)
        awaitWork { it.singleOrNull()?.state == AiWorkState.READY }
        assertEquals(listOf("One", "Two"), runBlocking { db.netOpsDao().getCustomTopicsOnce().map { it.titleRu }.sorted() })
    }

    @Test
    fun `every kind of model error has a Russian text`() {
        com.warfarellen.netops.arena.data.ai.AiErrorKind.entries.forEach { kind ->
            val text = com.warfarellen.netops.arena.ui.text.AiErrorText.of(com.warfarellen.netops.arena.data.ai.AiException(kind, ""))
            assertTrue("$kind: $text", text.any { it in 'а'..'я' })
        }
    }

    @Test
    fun `stopping a quiz frees the button`() {
        vm.startAiQuiz("OSPF")
        awaitState { it.isGeneratingAiQuiz }
        vm.stopWork(background.work.items.value.single().id)
        awaitState { !it.isGeneratingAiQuiz }
        assertTrue(background.work.items.value.isEmpty())
    }

    @Test
    fun `generation outlives the screen model and its result opens in the next one`() {
        vm.startAiQuiz("OSPF")
        val store0 = ViewModelStore().apply { put("vm", vm) }
        store0.clear()
        ai.quiz.complete(Result.success(listOf(question("q1"))))
        val item = awaitWork { it.singleOrNull()?.state == AiWorkState.READY }.single()
        vm = NetOpsViewModel(repository, store, NetOpsEngines(ai = ai), background)
        awaitState { it.aiConfig.apiKey == "key" }
        assertFalse(vm.uiState.value.isGeneratingAiQuiz)
        vm.openWork(item.id)
        assertEquals("q1", awaitState { it.activeSession != null }.activeSession!!.questions.single().id)
    }

    @Test
    fun `a draft goes to its own editor or waits in the list`() {
        fun draft() = ManualArticle(
            id = "draft", domain = NetworkDomain.ROUTING_L3, categoryId = "ROUTING_L3", section = ManualSection.GUIDE, title = "Draft",
            summary = "Text", cliSnippet = "show", keyPoints = listOf("a"), sources = listOf("RFC 1")
        )
        vm.onArticleEditorShown(true, null, "ospf_adj")
        vm.generateOrEditArticleWithAi("OSPF", null, ManualSection.GUIDE, NetworkDomain.ROUTING_L3, "ROUTING_L3", false)
        awaitState { it.isAiEditingArticle }
        vm.onArticleEditorShown(true, "another_article", null)
        ai.article.complete(Result.success(draft()))
        val item = awaitWork { it.singleOrNull()?.state == AiWorkState.READY }.single()
        assertNull(vm.uiState.value.articleEditorAiDraft)
        vm.openWork(item.id)
        val opened = vm.draftToReview.value!!.article!!
        assertEquals("Draft", opened.title)
        assertEquals("ospf_adj", opened.topicId)
        assertTrue(opened.id != "draft")
        vm.closeDraftReview()

        vm.onArticleEditorShown(true, null, null)
        vm.generateOrEditArticleWithAi("OSPF", null, ManualSection.GUIDE, NetworkDomain.ROUTING_L3, "ROUTING_L3", false)
        val shown = awaitState { it.articleEditorAiDraft != null }.articleEditorAiDraft!!
        assertEquals("Draft", shown.title)
        val paid = awaitWork { list -> list.size == 2 && list.all { it.state == AiWorkState.READY } }.first { it.id != item.id }
        vm.saveManualArticle(shown)
        assertEquals("only the saved draft leaves the list", listOf(item.id), awaitWork { it.size == 1 }.map { it.id })
        val made = runBlocking { withTimeout(15_000) { repository.aiResults.first { it.isNotEmpty() } } }.single()
        assertEquals("the lesson can be rated", shown.id to paid.id, made.itemId to made.runId)
    }

    private val step = SimStepPayload("BGP is down", "alert", "boot", "", emptyList(), null, listOf("show ip bgp"), false, "", "{}")

    @Test
    fun `an incident can be closed and continued without a new request`() {
        ai.incident.complete(Result.success(step))
        vm.startLiveSimulation(QuizDifficulty.L1_NOC, "BGP")
        val sim = awaitState { it.liveSimSession?.logEntries?.isNotEmpty() == true }.liveSimSession!!
        val saved = runBlocking { withTimeout(15_000) { repository.aiArchive.items(ArchiveKind.INCIDENT).first { it.isNotEmpty() } } }.single()
        assertEquals("BGP is down", saved.title)
        assertFalse(saved.isDone)
        vm.closeLiveSim()
        awaitState { it.liveSimSession == null }
        vm.openSavedIncident(saved.id)
        val again = awaitState { it.liveSimSession != null }.liveSimSession!!
        assertEquals(sim.copy(startedAtMillis = 0), again.copy(startedAtMillis = 0))
        vm.closeLiveSim()
        vm.deleteSavedIncident(saved.id)
        runBlocking { withTimeout(15_000) { repository.aiArchive.items(ArchiveKind.INCIDENT).first { it.isEmpty() } } }
    }

    @Test
    fun `the assistant changes the settings after a yes and can bring them back`() {
        val args = JSONObject("""{"changes":[{"activities":["ALL"],"except":["LESSON","CURRICULUM"],"depth":"FAST"},{"activities":["LESSON","CURRICULUM"],"depth":"DEEP"}]}""")
        val chat = listOf(ChatMessage(5, false, "Готово", listOf(AssistantAction("set_ai_settings", "Настроить", args))))
        vm.viewModelScope.cancel()
        runBlocking { store.writeCache(AiResultCodec.CHAT, AiResultCodec.encodeChat(chat)) }
        vm = NetOpsViewModel(repository, store, NetOpsEngines(ai = ai), background)
        val before = awaitState { it.aiConfig.apiKey == "key" }.aiConfig
        fun awaitChat(size: Int) = runBlocking { withTimeout(15_000) { vm.coachState.first { it.assistant.messages.size == size } } }.assistant.messages
        awaitChat(1)
        vm.runAssistantAction(5, 0)
        val text = vm.assistantConfirm.value!!.text
        assertTrue(text, "Уроки, статьи" in text && "→" in text && "key" !in text)
        assertEquals("nothing changes before a yes", before, vm.uiState.value.aiConfig)
        vm.answerAssistantConfirm(true)
        awaitState { it.aiConfig.depthFor(AiActivity.QUIZ) == AiDepth.FAST && it.aiConfig.depthFor(AiActivity.LESSON) == AiDepth.DEEP }
        val undo = awaitChat(2).last()
        vm.runAssistantAction(undo.id, 0)
        vm.answerAssistantConfirm(true)
        val after = awaitState { it.aiConfig.depthFor(AiActivity.QUIZ) != AiDepth.FAST }.aiConfig
        AiActivity.modes.forEach { assertEquals(before.setupOf(it), after.setupOf(it)) }
        runBlocking { store.writeCache(AiResultCodec.CHAT, "") }
    }

    /** Asks for a plan and returns the id of the work that waits with it. */
    private fun planCourse(): String {
        vm.generateCurriculumWithAi("Routing", "ROUTING_L3", "", true, 1)
        val id = awaitWork { list -> list.any { it.task == AiTask.COURSE && it.state == AiWorkState.READY } }.first { it.task == AiTask.COURSE }.id
        awaitState { !it.isGeneratingCurriculum }
        return id
    }

    /** The player agrees with the plan as it is. */
    private fun startCourse() {
        vm.openWork(planCourse())
        vm.startPlannedCourse()
    }

    private fun awaitPlan(check: (CategorySyllabus?) -> Boolean) = runBlocking { withTimeout(15_000) { vm.coursePlan.first(check) } }

    @Test
    fun `nothing is written until the player has agreed with the plan, and changes of the plan count`() {
        background.isAppVisible = true
        val id = planCourse()
        assertEquals("the plan opens by itself", listOf("One", "Two"), awaitPlan { it != null }!!.lessons.map { it.title })
        assertEquals(0, ai.packCalls)
        assertTrue(runBlocking { db.netOpsDao().getCustomCategoriesOnce().isEmpty() })

        vm.editCoursePlan { plan ->
            plan.copy(lessons = listOf(plan.lessons[1], SyllabusLesson("Own", 1, "my lesson"), plan.lessons[0].copy(title = "Renamed")))
        }
        // The plan was paid for: closing the page or the app keeps it with the changes.
        vm.closeCoursePlan()
        awaitPlan { it == null }
        assertEquals(AiWorkState.READY, com.warfarellen.netops.arena.work.AiWork.decode(com.warfarellen.netops.arena.work.AiWork.encode(background.work.items.value)).single().state)
        vm.openWork(id)
        assertEquals(listOf("Two", "Own", "Renamed"), awaitPlan { it != null }!!.lessons.map { it.title })

        // The third lesson hangs, so that the check of the course does not run.
        ai.lessonsBeforeHang = 2
        vm.startPlannedCourse()
        awaitWork { it.singleOrNull()?.done == 250 }
        assertEquals(listOf("Own", "Two"), runBlocking { db.netOpsDao().getCustomTopicsOnce().map { it.titleRu }.sorted() })
        assertEquals("own lessons get their sections from AI", listOf(emptyList<String>(), listOf("A", "B", "C")), ai.places.drop(1).map { p -> p!!.outline.map { it.first } })
        assertEquals(id, background.work.items.value.single().id)
        assertNull(awaitPlan { it == null })
    }

    @Test
    fun `a course stopped halfway goes on without repeating lessons`() {
        ai.lessonsBeforeHang = 1
        startCourse()
        val dao = db.netOpsDao()
        awaitWork { it.singleOrNull()?.let { item -> item.done == 150 && item.total == 300 } == true }
        val firstLesson = runBlocking { dao.getCustomTopicsOnce().single() }
        assertEquals("One", firstLesson.titleRu)

        // Closing the sheet clears its message, but not the progress of the running course.
        vm.clearCurriculumStatus()
        assertTrue(awaitState { it.isGeneratingCurriculum }.curriculumStatus!!.isNotBlank())

        val id = background.work.items.value.single().id
        vm.stopWork(id)
        awaitState { !it.isGeneratingCurriculum }
        assertEquals(AiWorkState.STOPPED, background.work.items.value.single().state)

        ai.lessonsBeforeHang = Int.MAX_VALUE
        vm.resumeWork(id)
        awaitWork { it.singleOrNull()?.state == AiWorkState.READY }
        assertEquals(listOf("One", "Two"), runBlocking { dao.getCustomTopicsOnce().map { it.titleRu }.sorted() })
        assertTrue(runBlocking { dao.getCustomTopicsOnce().any { it.id == firstLesson.id } })
        assertEquals(1, runBlocking { dao.getCustomCategoriesOnce().size })
        assertEquals("one finished, one interrupted, one after the continue", 3, ai.packCalls)
        assertFalse(background.work.items.value.single().canResume)
    }

    @Test
    fun `a course opens after its plan and its lessons can be studied one by one`() {
        background.isAppVisible = true
        ai.lessonsBeforeHang = 1
        startCourse()
        awaitWork { it.singleOrNull()?.done == 150 }
        val state = awaitState { s -> s.topicMastery.any { it.topic.titleRu == "One" } }
        val category = runBlocking { db.netOpsDao().getCustomCategoriesOnce().single() }
        assertEquals("New course", category.titleRu)
        assertEquals(category.id, vm.categoryPageId.value)
        val planned = runBlocking { withTimeout(15_000) { vm.plannedLessons.first { it[category.id]?.get(1)?.state == PlannedLesson.State.WRITING } } }.getValue(category.id)
        val first = state.topicMastery.first { it.topic.titleRu == "One" }.topic
        assertEquals("the finished lesson is a topic like any other", first.id, planned[0].topicId)
        // The check of a section is there together with the lesson.
        assertEquals(1, runBlocking { repository.questionsForStep("man_${first.id}#1") }.size)
        assertEquals(listOf("A", "B", "C"), ai.places[0]!!.outline.map { it.first })
        assertTrue("- Lesson 1 \"One\": A; B; C" in ai.places[1]!!.otherLessons)
        assertEquals("all lessons send the same beginning", ai.places[0]!!.prompt(), ai.places[1]!!.prompt())

        // The player leaves the page; the running course can be opened again from the strip.
        vm.closeCategoryPage()
        val id = background.work.items.value.single().id
        vm.openWork(id)
        assertEquals(category.id, vm.categoryPageId.value)
        assertTrue("opening does not stop it", background.work.items.value.single().isRunning)
        vm.stopWork(id)
    }

    @Test
    fun `a lesson the player deleted is not written again`() {
        ai.lessonsBeforeHang = 1
        startCourse()
        runBlocking { withTimeout(15_000) { while (db.netOpsDao().getCustomTopicsOnce().isEmpty() || ai.packCalls < 2) kotlinx.coroutines.delay(20) } }
        val id = background.work.items.value.single().id
        vm.stopWork(id)
        awaitState { !it.isGeneratingCurriculum }
        val one = runBlocking { db.netOpsDao().getCustomTopicsOnce().single() }
        vm.deleteTopic(one.id)
        awaitState { st -> st.deletedTopics.any { it.id == one.id } }
        ai.lessonsBeforeHang = Int.MAX_VALUE
        vm.resumeWork(id)
        awaitWork { it.singleOrNull()?.state == AiWorkState.READY }
        assertEquals("only the lesson that is missing", 3, ai.packCalls)
        assertFalse(background.work.items.value.single().canResume)
        assertEquals(setOf("One" to true, "Two" to false), runBlocking { db.netOpsDao().getCustomTopicsOnce().map { it.titleRu to it.isDeleted }.toSet() })
    }

    @Test
    fun `lessons without tasks get them at the end or after a continue`() {
        ai.withoutTasks = setOf(2)
        ai.taskFailure = IllegalStateException("broken JSON")
        startCourse()
        val item = awaitWork { it.singleOrNull()?.state == AiWorkState.READY }.single()
        assertTrue(item.message, "Остались без вопросов уроки: «Two»" in item.message)
        assertTrue(item.canResume)
        ai.taskFailure = null
        vm.resumeWork(item.id)
        awaitWork { list -> list.single().let { it.state == AiWorkState.READY && !it.canResume } }
        assertEquals(2, ai.packCalls)
        val two = runBlocking { db.netOpsDao().getCustomTopicsOnce().first { it.titleRu == "Two" }.id }
        assertEquals(1, runBlocking { repository.questionsForStep("man_$two#1") }.size)
    }

    @Test
    fun `a course that got no lesson leaves no empty category`() {
        ai.lessonsBeforeHang = 0
        startCourse()
        awaitWork { it.singleOrNull()?.done == 50 }
        assertEquals(1, runBlocking { db.netOpsDao().getCustomCategoriesOnce().size })
        vm.stopWork(background.work.items.value.single().id)
        runBlocking { withTimeout(15_000) { while (db.netOpsDao().getCustomCategoriesOnce().isNotEmpty()) kotlinx.coroutines.delay(20) } }
        awaitState { !it.isGeneratingCurriculum }
        ai.lessonsBeforeHang = Int.MAX_VALUE
        vm.resumeWork(background.work.items.value.single().id)
        awaitWork { it.singleOrNull()?.state == AiWorkState.READY }
        assertEquals(1, runBlocking { db.netOpsDao().getCustomCategoriesOnce().size })
    }

    @Test
    fun `lessons of a course can be read while they are written`() {
        ai.lessonsBeforeHang = 1
        startCourse()
        awaitWork { it.singleOrNull()?.done == 150 }
        val id = background.work.items.value.single().id
        assertNull("the page of the course opens instead of the text", vm.readingWork.value)
        vm.readWork(id)
        assertTrue(background.work.items.value.single().hasText)
        assertEquals(listOf("Lesson 1", "Lesson 2"), vm.liveDrafts.value.getValue(id).map { it.title })
        assertEquals("text of lesson 2", vm.liveDrafts.value.getValue(id)[1].sections.single().body)

        vm.closeWorkReader()
        assertTrue("closing the text does not stop the work", background.work.items.value.single().isRunning)
        vm.stopWork(id)
        background.work.dismiss(id)
        assertTrue(vm.liveDrafts.value.isEmpty())
    }

    @Test
    fun `a course stops when its category is deleted`() {
        ai.lessonsBeforeHang = 1
        startCourse()
        awaitWork { it.singleOrNull()?.done == 150 }
        val id = background.work.items.value.single().id
        vm.stopWork(id)
        awaitState { !it.isGeneratingCurriculum }
        runBlocking { repository.deleteCustomCategory(db.netOpsDao().getCustomCategoriesOnce().single().id) }
        ai.lessonsBeforeHang = Int.MAX_VALUE
        vm.resumeWork(id)
        awaitWork { it.singleOrNull()?.state == AiWorkState.FAILED }
        assertEquals(1, runBlocking { db.netOpsDao().getCustomTopicsOnce().size })
    }

    @Test
    fun `a new category is saved under its own id and checked as a whole`() {
        startCourse()
        val done = awaitState { !it.isGeneratingCurriculum && it.curriculumStatus?.contains("New course") == true }
        assertTrue(done.curriculumStatus!!.contains("Убрано повторов: 1."))
        val dao = db.netOpsDao()
        val category = runBlocking { dao.getCustomCategoriesOnce().single().id }
        assertTrue(category.startsWith("ROUTING_L3_"))
        val topics = runBlocking { dao.getCustomTopicsOnce() }
        assertEquals(setOf(category), topics.map { it.categoryId }.toSet())
        assertEquals(topics.first { it.titleRu == "Two" }.id, topics.first { it.titleRu == "One" }.prerequisitesCsv)
        assertEquals(1, runBlocking { dao.getCustomQuestionsOnce().size })
    }

    @Test
    fun `a generated scheme can be undone`() {
        vm.openTopologyStudio()
        val before = awaitState { it.isTopologyStudioOpen }.studioTopology
        vm.generateStudioTopologyWithAi("new network")
        ai.graph.complete(Result.success(TopologyGraph(id = "generated", title = "Generated", nodes = emptyList(), links = emptyList())))
        assertEquals("Generated", awaitState { it.canUndoStudioReplace }.studioTopology.title)
        vm.undoStudioReplace()
        assertEquals(before, awaitState { !it.canUndoStudioReplace }.studioTopology)
    }

    @Test
    fun `an http address is explained instead of failing with a network error`() {
        vm.testAiConnection(vm.uiState.value.aiConfig.copy(baseUrl = "http://192.168.0.10:11434/v1"))
        val state = awaitState { it.aiTestStatus != null }
        assertFalse(state.isTestingAi)
        assertEquals(true, state.aiTestStatus!!.contains("https://"))
    }

    @Test
    fun `work goes to the model chosen for it, and to the default one after that model is deleted`() {
        vm.aiModelActions.save(AiModel("second", AiProvider.OPENAI_COMPATIBLE, "key2", "drawer", "https://b.example.com/v1"))
        vm.aiModelActions.assign(AiActivity.TOPOLOGY, "second")
        val config = awaitState { it.aiConfig.forActivity(AiActivity.TOPOLOGY).modelName == "drawer" }.aiConfig
        assertEquals("m", config.modelName)
        vm.openTopologyStudio()
        vm.generateStudioTopologyWithAi("new network")
        assertEquals("drawer", ai.graphModel)

        vm.aiModelActions.delete("second")
        awaitState { it.aiConfig.forActivity(AiActivity.TOPOLOGY).modelName == "m" }
    }

    @Test
    fun `background work uses the model chosen for its kind of material, also after a continue`() {
        listOf(AiActivity.QUIZ to "asker", AiActivity.CURRICULUM to "teacher", AiActivity.LESSON to "writer").forEach { (activity, name) ->
            vm.aiModelActions.save(AiModel(name, AiProvider.OPENAI_COMPATIBLE, "key", name, "https://b.example.com/v1"))
            awaitState { s -> s.aiConfig.models.find(name) != null }
            vm.aiModelActions.assign(activity, name)
            awaitState { it.aiConfig.forActivity(activity).modelName == name }
        }
        vm.startAiQuiz("OSPF")
        vm.generateOrEditArticleWithAi("OSPF", null, ManualSection.GUIDE, NetworkDomain.ROUTING_L3, "ROUTING_L3", false)
        runBlocking { withTimeout(15_000) { while (ai.models.size < 2) kotlinx.coroutines.delay(20) } }
        assertEquals(setOf("quiz:asker", "article:writer"), ai.models.toSet())
        background.work.stopAll()
        awaitState { !it.isAiEditingArticle && !it.isGeneratingAiQuiz }

        ai.models.clear()
        ai.lessonsBeforeHang = 1
        startCourse()
        val id = awaitWork { list -> list.any { it.done == 150 } }.first { it.task == AiTask.COURSE }.id
        vm.stopWork(id)
        awaitState { !it.isGeneratingCurriculum }
        ai.lessonsBeforeHang = Int.MAX_VALUE
        vm.resumeWork(id)
        awaitWork { list -> list.any { it.id == id && it.state == AiWorkState.READY } }
        assertEquals(setOf("lesson:teacher"), ai.models.toSet())
    }
}
