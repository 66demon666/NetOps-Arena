package com.warfarellen.netops.arena.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.CurriculumTransfer
import com.warfarellen.netops.arena.data.content.ChallengeBank
import com.warfarellen.netops.arena.data.local.ContentKind
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.model.ChallengeQuestion
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReviewAndImportTest {

    private lateinit var db: NetOpsDatabase
    private lateinit var repo: NetOpsRepository
    private val dao get() = db.netOpsDao()
    private val q: ChallengeQuestion = ChallengeBank.allQuestions.first { it.difficulty == 2 }

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        repo = NetOpsRepository(dao, NetOpsEngines())
    }

    @After
    fun tearDown() = db.close()

    private suspend fun progress() = dao.getQuestionProgressOnce(q.id)!!
    private suspend fun rating() = dao.getTopicSkillOnce(q.topicId)!!.rating
    private suspend fun makeDue() = dao.upsertQuestionProgress(progress().copy(nextReviewAtMillis = 0L))
    private suspend fun intervalDays(): Long =
        Math.round((progress().nextReviewAtMillis - System.currentTimeMillis()) / 86_400_000.0)

    @Test
    fun `review intervals grow with successful reviews and restart after a mistake`() = runBlocking {
        val seen = (1..6).map {
            if (it > 1) makeDue()
            repo.recordAnswer(q, true)
            intervalDays()
        }
        assertEquals(listOf(1L, 3L, 7L, 16L, 35L, 35L), seen)
        repo.recordAnswer(q, false)
        assertEquals(0, progress().correctStreak)
        repo.recordAnswer(q, true)
        assertEquals(1L, intervalDays())
    }

    @Test
    fun `repeating a task ahead of schedule moves neither the interval nor the rating`() = runBlocking {
        repo.recordAnswer(q, true)
        val first = rating()
        repeat(5) { repo.recordAnswer(q, true) }
        assertEquals(1L, intervalDays())
        assertEquals(6, progress().attempts)
        assertEquals(first, rating(), 0.0001)

        makeDue()
        repo.recordAnswer(q, true)
        assertTrue("a scheduled review still counts", rating() > first)
    }

    @Test
    fun `an early repeat leaves the planned date alone`() = runBlocking {
        repo.recordAnswer(q, true)
        val planned = System.currentTimeMillis() + 3_600_000
        dao.upsertQuestionProgress(progress().copy(correctStreak = 5, nextReviewAtMillis = planned))
        repo.recordAnswer(q, true)
        assertEquals(planned, progress().nextReviewAtMillis)
        repo.recordAnswer(q, false)
        assertTrue("a mistake brings it back soon", progress().nextReviewAtMillis < planned)
    }

    @Test
    fun `an AI task gets a topic only when its text names one`() = runBlocking {
        suspend fun topicOf(title: String) = repo.classifyAiQuestions(
            listOf(q.copy(id = "gen_ai_x", title = title, scenario = "qqqq", topicId = "ai_dynamic")), focusHint = ""
        ).single().topicId
        assertEquals("ai_dynamic", topicOf("zzzz"))
        assertTrue(topicOf("Соседство OSPF не поднимается").contains("ospf"))
    }

    @Test
    fun `without a topic the model is told about built-in tasks too`() = runBlocking {
        val titles = repo.knownTaskTitles(null)
        assertEquals(30, titles.size)
        assertTrue(ChallengeBank.allQuestions.map { it.title }.containsAll(titles))
    }

    @Test
    fun `a hint halves the gain and a saved task is not rated twice`() = runBlocking {
        repo.recordAnswer(q, true, hintUsed = true)
        val withHint = rating() - 1000.0
        dao.clearTopicSkills()
        dao.clearQuestionProgress()
        repo.recordAnswer(q, true)
        val withoutHint = rating() - 1000.0
        assertEquals(withoutHint / 2, withHint, 0.0001)

        repo.recordAnswer(q, true, countsForSkill = false)
        assertEquals(1, dao.getTopicSkillOnce(q.topicId)!!.answered)
    }

    @Test
    fun `a bookmark keeps the review progress`() = runBlocking {
        repo.recordAnswer(q, true)
        val before = progress()
        repo.toggleBookmark(q)
        assertEquals(before.copy(isBookmarked = true), progress())
    }

    @Test
    fun `parallel rewards are all stored`() = runBlocking {
        repo.ensureProfileInitialized()
        (1..20).map { async { repo.awardLabXp("Lab", "t", 10, 1, 1, durationSec = 5) } }.awaitAll()
        val one = dao.getSessionsSince(0).first().xpEarned
        assertEquals(20 * one, dao.getProfileOnce()!!.xp)
        assertEquals(20, dao.getProfileOnce()!!.totalSolved)
    }

    private fun pack(categoryId: String, topicId: String, scenario: String = "s1") = CurriculumTransfer.parseCurriculumPackJson(
        """{"category":{"id":"$categoryId","titleRu":"Imported category"},
            "topic":{"id":"$topicId","categoryId":"$categoryId","titleRu":"Imported topic","tier":2},
            "article":{"title":"Imported article","summary":"text","keyPoints":["k"]},
            "questions":[
              {"challengeType":"EXACT_INPUT","title":"Q1","scenario":"$scenario","expectedAnswers":["1"]},
              {"challengeType":"EXACT_INPUT","title":"Q2","scenario":"s2","expectedAnswers":["2"]}]}"""
    ).getOrThrow()

    @Test
    fun `importing the same pack twice adds no duplicates`() = runBlocking {
        assertEquals(2, repo.importCurriculumPack(pack("CAT_X", "top_x")))
        assertEquals(0, repo.importCurriculumPack(pack("CAT_X", "top_x")))
        assertEquals(1, repo.importCurriculumPack(pack("CAT_X", "top_x", scenario = "changed")))
        assertEquals(3, dao.getCustomQuestionsOnce().size)
        assertTrue("replaced items can be rolled back", repo.getRevisions(ContentKind.TOPIC, "top_x").any { it.snapshotJson.isNotBlank() })
    }

    @Test
    fun `the check of a category is applied without touching the player's edits`() = runBlocking {
        val first = pack("CAT_X", "top_1")
        val second = pack("CAT_X", "top_2")
        listOf(first, second).forEach { repo.importCurriculumPack(it) }
        dao.upsertCustomArticle(dao.getCustomArticlesOnce().first { it.topicId == "top_2" }.copy(summary = "my text"))

        fun checked(p: com.warfarellen.netops.arena.data.ai.ImportedCurriculumPackDto, tier: Int, drop: Int) = p.copy(
            topic = p.topic.copy(tier = tier),
            questions = p.questions.drop(drop),
            article = p.article!!.copy(summary = "checked")
        )
        repo.applyCategoryReview(listOf(first, second), listOf(checked(second, 1, 1), checked(first, 2, 0)))

        val topics = dao.getCustomTopicsOnce().associateBy { it.id }
        assertEquals(1, topics.getValue("top_2").tier)
        assertEquals("top_2", topics.getValue("top_1").prerequisitesCsv)
        assertEquals(1, dao.getCustomQuestionsOnce().count { it.topicId == "top_2" })
        assertEquals(2, dao.getCustomQuestionsOnce().count { it.topicId == "top_1" })
        val texts = dao.getCustomArticlesOnce().associate { it.topicId to it.summary }
        assertEquals(mapOf("top_1" to "checked", "top_2" to "my text"), texts)
        assertTrue(repo.getRevisions(ContentKind.QUESTION, second.questions[0].id).any { it.snapshotJson.isNotBlank() })
    }

    @Test
    fun `the check of a category does not change the text of a lesson in study`() = runBlocking {
        val first = pack("CAT_X", "top_1")
        repo.importCurriculumPack(first)
        repo.markStepRead("man_top_1#-1", "top_1")
        assertEquals(setOf("top_1"), repo.begunTopicIds())
        repo.applyCategoryReview(listOf(first), listOf(first.copy(article = first.article!!.copy(summary = "checked"))), repo.begunTopicIds())
        assertEquals(first.article!!.summary, dao.getCustomArticlesOnce().single().summary)
    }

    @Test
    fun `an import never replaces built-in content`() = runBlocking {
        val topicId = "top_ospf_core"
        val builtInArticle = repo.builtInArticleIds.first()
        val base = pack("ROUTING_L3", topicId)
        repo.importCurriculumPack(base.copy(article = base.article!!.copy(id = builtInArticle)))

        assertTrue(dao.getCustomCategoriesOnce().isEmpty())
        assertTrue(dao.getCustomTopicsOnce().isEmpty())
        assertEquals("${builtInArticle}_import", dao.getCustomArticlesOnce().single().id)
        assertEquals("tasks join the built-in topic", 2, dao.getCustomQuestionsOnce().count { it.topicId == topicId })
    }

    @Test
    fun `an import into a hidden built-in topic shows it again`() = runBlocking {
        repo.deleteTopic("top_ospf_core")
        repo.importCurriculumPack(pack("ROUTING_L3", "top_ospf_core"))
        assertTrue(dao.getCustomTopicsOnce().none { it.id == "top_ospf_core" })
    }

    @Test
    fun `a deleted topic disappears with its lesson and tasks and comes back whole`() = runBlocking {
        repo.importCurriculumPack(pack("CAT_X", "top_x"))
        val categories = repo.mergeCategories(dao.getCustomCategoriesOnce())
        suspend fun visible() = repo.deletedTopicIds().let { deleted ->
            Triple(
                repo.mergeTopics(dao.getCustomTopicsOnce(), categories).count { it.id == "top_x" },
                repo.mergeQuestions(dao.getCustomQuestionsOnce(), categories, deleted).count { it.topicId == "top_x" },
                repo.mergeManualArticles(dao.getCustomArticlesOnce(), categories, deleted).count { it.topicId == "top_x" }
            )
        }
        assertEquals(Triple(1, 2, 1), visible())
        repo.deleteTopic("top_x")
        assertEquals(Triple(0, 0, 0), visible())
        assertTrue("practice does not ask them", repo.buildQuestionSet(com.warfarellen.netops.arena.model.GameMode.TRACK_DRILL, count = 500).none { it.topicId == "top_x" })

        // The same course made again gets a topic of its own.
        val (again, _) = repo.importNewPack(pack("CAT_X", "top_x"))
        assertTrue(again.topic.id != "top_x")
        repo.restoreTopic("top_x")
        assertEquals(Triple(1, 2, 1), visible())
    }

    @Test
    fun `tasks of a deleted built-in topic are not asked and its edits survive a restore`() = runBlocking {
        val id = "top_ospf_core"
        suspend fun asked() = repo.buildQuestionSet(com.warfarellen.netops.arena.model.GameMode.TRACK_DRILL, count = 1000).count { it.topicId == id }
        assertTrue(asked() > 0)
        repo.deleteTopic(id)
        assertEquals(0, asked())
        repo.restoreTopic(id)
        assertTrue("nothing is left behind", dao.getCustomTopicsOnce().isEmpty())

        val edited = com.warfarellen.netops.arena.data.local.CustomTopicEntity(
            id = id, categoryId = "ROUTING_L3", tier = 1, titleRu = "Мой OSPF", shortLabel = "OSPF", descriptionRu = "", sourceLabel = "Manual"
        )
        repo.saveCustomTopic(edited)
        repo.deleteTopic(id)
        repo.restoreTopic(id)
        assertEquals("Мой OSPF" to false, dao.getCustomTopicsOnce().single().let { it.titleRu to it.isDeleted })
    }

    @Test
    fun `skipping a check gives a half of the XP and passing it later gives the rest`() = runBlocking {
        suspend fun xp() = dao.getProfileOnce()?.xp ?: 0
        suspend fun pass(correct: Int): Int {
            repo.recordStepCheck("a#0", "t", correct, 3, correct >= 2)
            return repo.completeSession(com.warfarellen.netops.arena.model.GameMode.TRACK_DRILL, "", correct, 3, correct, 10, courseStepKey = "a#0")
        }
        val full = repo.skipXp(3) * 2
        val check = listOf(com.warfarellen.netops.arena.data.NetOpsRepository.SkippedCheck("a#0", 3))
        assertEquals(full / 2, repo.skipChecks("t", check, readKeys = listOf("a#-1")))
        assertEquals("a second tap gives nothing", 0, repo.skipChecks("t", check))
        assertEquals(full / 2, xp())
        assertTrue(dao.getLessonProgress("a#-1")!!.isRead)

        assertEquals("a wrong try keeps the mark", 0, pass(0))
        assertTrue(dao.getLessonProgress("a#0")!!.isSkipped)
        assertEquals(full / 2, pass(3))
        assertEquals(full, xp())
        assertTrue(dao.getLessonProgress("a#0")!!.let { it.isPassed && !it.isSkipped })
        assertEquals("a passed check cannot be skipped", 0, repo.skipChecks("t", check))
        assertEquals("a repeat is paid as before", full, pass(3))
    }

    @Test
    fun `a new pack with a taken id does not replace another category or topic`() = runBlocking {
        fun titled(category: String, topic: String) = pack("CAT_CUSTOM", "top_custom_custom").let {
            it.copy(category = it.category!!.copy(titleRu = category), topic = it.topic.copy(titleRu = topic))
        }
        repo.importNewPack(titled("Безопасность", "Межсетевые экраны"))
        val (second, added) = repo.importNewPack(titled("Мониторинг", "Сбор метрик"))

        assertEquals(2, added)
        assertEquals(setOf("Безопасность", "Мониторинг"), dao.getCustomCategoriesOnce().map { it.titleRu }.toSet())
        assertEquals(setOf("Межсетевые экраны", "Сбор метрик"), dao.getCustomTopicsOnce().map { it.titleRu }.toSet())
        assertEquals(second.category!!.id, dao.getCustomTopicsOnce().single { it.titleRu == "Сбор метрик" }.categoryId)
        assertEquals(2, dao.getCustomArticlesOnce().size)
        assertEquals(2, dao.getCustomQuestionsOnce().count { it.topicId == second.topic.id && it.categoryId == second.category!!.id })
        assertEquals("the lesson is found by its topic", "man_${second.topic.id}", repo.storedCurriculumPack(second.topic.id)!!.article!!.id)

        repo.importNewPack(titled("Безопасность", "Межсетевые экраны"))
        assertEquals("the same pack updates its own items", 2, dao.getCustomCategoriesOnce().size)
        assertEquals(2, dao.getCustomTopicsOnce().size)
    }

    @Test
    fun `a failed import leaves nothing behind`() = runBlocking {
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_article BEFORE INSERT ON custom_articles BEGIN SELECT RAISE(ABORT, 'disk'); END"
        )
        assertTrue(runCatching { repo.importCurriculumPack(pack("CAT_X", "top_x")) }.isFailure)
        assertTrue(dao.getCustomCategoriesOnce().isEmpty())
        assertTrue(dao.getCustomTopicsOnce().isEmpty())
        assertTrue(dao.getCustomQuestionsOnce().isEmpty())
        assertTrue(repo.getRevisions(ContentKind.TOPIC, "top_x").isEmpty())
    }
}
