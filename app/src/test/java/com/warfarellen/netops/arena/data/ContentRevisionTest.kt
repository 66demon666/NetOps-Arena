package com.warfarellen.netops.arena.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.local.ContentKind
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.model.ManualArticle
import com.warfarellen.netops.arena.model.ManualSection
import com.warfarellen.netops.arena.model.NetworkDomain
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
class ContentRevisionTest {

    private lateinit var db: NetOpsDatabase
    private lateinit var repo: NetOpsRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        repo = NetOpsRepository(db.netOpsDao(), NetOpsEngines())
    }

    @After
    fun tearDown() = db.close()

    private fun article(title: String) = ManualArticle(
        id = "art_test", domain = NetworkDomain.ROUTING_L3, topicId = "top_ospf_core",
        section = ManualSection.THEORY_NETWORK, title = title, summary = "s", cliSnippet = "",
        keyPoints = listOf("k"), isCustom = true, sourceLabel = "Manual"
    )

    @Test
    fun everySaveIsSnapshottedAndCanBeRolledBack() = runBlocking {
        repo.saveManualArticle(article("v1"))
        repo.saveManualArticle(article("v2"))

        val revs = repo.getRevisions(ContentKind.ARTICLE, "art_test")
        assertEquals(2, revs.size)
        assertEquals("v1", revs.first().title) // newest snapshot = state before the 2nd save
        assertTrue(revs.last().snapshotJson.isBlank()) // before the 1st save the item did not exist

        repo.restoreRevision(revs.first().id)
        val current = db.netOpsDao().getCustomArticlesOnce().single { it.id == "art_test" }
        assertEquals("v1", current.title)

        // Rolling back to the "original" removes the custom item again.
        repo.restoreRevision(repo.getRevisions(ContentKind.ARTICLE, "art_test").first { it.snapshotJson.isBlank() }.id)
        assertTrue(db.netOpsDao().getCustomArticlesOnce().none { it.id == "art_test" })
    }

    @Test
    fun answersMoveTopicSkill() = runBlocking {
        val q = com.warfarellen.netops.arena.data.content.ChallengeBank.allQuestions.first { it.difficulty == 2 }
        repo.recordAnswer(q, true)
        repo.recordAnswer(q, true)
        val skill = db.netOpsDao().getTopicSkillOnce(q.topicId)!!
        assertEquals(2, skill.answered)
        assertTrue(skill.rating > 1000.0)
    }

    @Test
    fun topicPracticeStaysOnTheTopic() = runBlocking {
        val topicId = "top_ospf_core"
        val qs = repo.buildQuestionSet(
            mode = com.warfarellen.netops.arena.model.GameMode.TRACK_DRILL,
            focusTopicId = topicId,
            count = 6
        )
        assertTrue(qs.isNotEmpty())
        assertTrue(qs.all { it.topicId == topicId })
    }

    @Test
    fun aiGeneratedCategoryJoinsCurrentTrackAndCanBeToggled() = runBlocking {
        val spec = com.warfarellen.netops.arena.model.Specialization.SECURITY
        repo.setSpecialization(spec)
        repo.importCurriculumPack(
            com.warfarellen.netops.arena.data.ai.ImportedCurriculumPackDto(
                category = com.warfarellen.netops.arena.data.ai.CurriculumCategoryDto("CAT_ZTNA", "Zero Trust", "ZTNA", "ZTNA и SASE", "AI"),
                topic = com.warfarellen.netops.arena.data.ai.CurriculumTopicDto("top_ztna", "CAT_ZTNA", 2, "ZTNA", "ZTNA", "Доступ по идентичности"),
                questions = emptyList()
            )
        )
        var cats = repo.mergeCategories(db.netOpsDao().getCustomCategoriesOnce())
        assertTrue("CAT_ZTNA" in spec.trackCategoryIds(cats))

        // Built-in L2 is not in the security track by default but can be added, and removed again.
        assertTrue("SWITCHING_L2" !in spec.trackCategoryIds(cats))
        repo.setCategoryInTrack("SWITCHING_L2", spec, inTrack = true)
        cats = repo.mergeCategories(db.netOpsDao().getCustomCategoriesOnce())
        assertTrue("SWITCHING_L2" in spec.trackCategoryIds(cats))
        repo.setCategoryInTrack("SECURITY_VPN", spec, inTrack = false)
        cats = repo.mergeCategories(db.netOpsDao().getCustomCategoriesOnce())
        assertTrue("SECURITY_VPN" !in spec.trackCategoryIds(cats))
        // Toggling a built-in into the track must not hide it or change its title.
        assertTrue(cats.any { it.id == "SWITCHING_L2" && it.titleRu == com.warfarellen.netops.arena.model.NetworkDomain.SWITCHING_L2.titleRu })
    }

    @Test
    fun lessonSectionsArePersistedAndRestored() = runBlocking {
        val withSections = article("deep").copy(
            sections = listOf(com.warfarellen.netops.arena.model.LessonSection("Механизм", "### CAM\n- learning"), com.warfarellen.netops.arena.model.LessonSection("Диагностика", "text"))
        )
        repo.saveManualArticle(withSections)
        val stored = repo.mergeManualArticles(db.netOpsDao().getCustomArticlesOnce(), repo.mergeCategories(emptyList()))
            .single { it.id == "art_test" }
        assertEquals(2, stored.sections.size)
        assertEquals("Механизм", stored.sections.first().title)
    }

    @Test
    fun exactLevelNeverMixesInOtherLevels() = runBlocking {
        for (level in 1..3) {
            val qs = repo.buildQuestionSet(
                mode = com.warfarellen.netops.arena.model.GameMode.TRACK_DRILL, focusTopicId = "top_ospf_core", count = 6, exactLevel = level
            )
            assertTrue(qs.all { it.difficulty == level && it.topicId == "top_ospf_core" })
        }
        assertTrue(repo.buildQuestionSet(com.warfarellen.netops.arena.model.GameMode.TRACK_DRILL, focusTopicId = "no_such_topic", exactLevel = 3).isEmpty())
    }
}
