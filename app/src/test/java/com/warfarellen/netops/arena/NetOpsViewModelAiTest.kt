package com.warfarellen.netops.arena

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.SyllabusLesson
import com.warfarellen.netops.arena.data.ai.ImportedCurriculumPackDto
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import com.warfarellen.netops.arena.data.ai.CurriculumCategoryDto
import com.warfarellen.netops.arena.data.ai.CategorySyllabus
import com.warfarellen.netops.arena.data.ai.CategoryReviewStep
import com.warfarellen.netops.arena.data.ai.CategoryReviewResult
import com.warfarellen.netops.arena.data.ai.AiActivity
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
        val quiz = CompletableDeferred<Result<List<ChallengeQuestion>>>()
        val graph = CompletableDeferred<Result<TopologyGraph>>()

        override suspend fun startIncidentSimulation(
            config: AiConfig, difficulty: QuizDifficulty, focusLabel: String, playerContextSummary: String
        ) = incident.await()

        override suspend fun generateAiQuizSession(
            config: AiConfig, difficulty: QuizDifficulty, focusLabel: String, playerContextSummary: String,
            count: Int, avoidTitles: List<String>
        ) = quiz.await()

        override suspend fun generateCategorySyllabus(config: AiConfig, categoryPrompt: String, lessonCount: Int) = Result.success(
            CategorySyllabus(CurriculumCategoryDto("ROUTING_L3", "New course", "NEW", ""), listOf(SyllabusLesson("One", 1, ""), SyllabusLesson("Two", 1, "")))
        )

        /** Every lesson comes back with the same ids and the same task, as small models do. */
        override suspend fun generateCurriculumPack(
            config: AiConfig, topicPrompt: String, targetCategoryId: String, targetCategoryTitle: String,
            createNewCategory: Boolean, tier: Int, courseContext: String
        ) = CurriculumTransfer.parseCurriculumPackJson(
            """{"topic":{"id":"top_custom_custom","titleRu":"T"},"article":{"title":"A","summary":"text"},"questions":[
                {"challengeType":"EXACT_INPUT","title":"Q","scenario":"the same question","expectedAnswers":["1"]}]}"""
        )

        override suspend fun reviewCategory(
            config: AiConfig, categoryTitle: String, packs: List<ImportedCurriculumPackDto>, onStep: (CategoryReviewStep) -> Unit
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
    private val ai = SlowAi()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.warfarellen.netops.arena.ui.text.AppText.init(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        val engines = NetOpsEngines(ai = ai)
        store = AiConfigStore(ctx, SecretBox(PlainCipher))
        runBlocking { store.saveModel(AiModel("main", AiProvider.OPENAI_COMPATIBLE, "key", "m", "https://api.example.com/v1")) }
        vm = NetOpsViewModel(NetOpsRepository(db.netOpsDao(), engines), store, engines)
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

    @Test
    fun `starting another session cancels a quiz that is still being generated`() {
        vm.startAiQuiz("OSPF")
        awaitState { it.isGeneratingAiQuiz }
        vm.startSession(GameMode.SUBNET_BLITZ)
        val started = awaitState { it.activeSession != null && !it.isGeneratingAiQuiz }.activeSession!!
        ai.quiz.complete(Result.success(started.questions.take(1)))
        Thread.sleep(300)
        assertEquals(GameMode.SUBNET_BLITZ, vm.uiState.value.activeSession!!.mode)
        assertEquals(started.startedAtMillis, vm.uiState.value.activeSession!!.startedAtMillis)
    }

    @Test
    fun `a new category is saved under its own id and checked as a whole`() {
        vm.generateCurriculumWithAi("Routing", "ROUTING_L3", "", true, 1)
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
}
