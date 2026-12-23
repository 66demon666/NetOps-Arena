package com.warfarellen.netops.arena

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.ui.NetOpsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.warfarellen.netops.arena.ui.text.AppText.init(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        val engines = NetOpsEngines()
        vm = NetOpsViewModel(NetOpsRepository(db.netOpsDao(), engines), AiConfigStore(ctx), engines)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun <T> await(timeoutMs: Long = 15_000, block: suspend () -> T): T =
        runBlocking { withTimeout(timeoutMs) { block() } }

    @Test
    fun `categories with Russian titles do not replace each other`() {
        listOf("Безопасность", "Мониторинг").forEach { title ->
            vm.saveCategory("", title, "", "")
            await { vm.uiState.first { st -> st.categories.any { it.titleRu == title } } }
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
        return NetOpsViewModel(NetOpsRepository(db.netOpsDao(), engines), AiConfigStore(ctx), engines, layouts = TopologyLayoutStore(layoutPrefs()))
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
}
