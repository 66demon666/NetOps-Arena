package com.warfarellen.netops.arena.ui.screens

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicNode
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CategoryScreenTest {
    private fun topic(id: String, cat: String, tier: Int, health: TopicHealth, attempts: Int = 0) = TopicMasteryState(
        topic = TopicNode(id = id, domain = NetworkDomain.ROUTING_L3, categoryId = cat, tier = tier, titleRu = id, shortLabel = id, descriptionRu = ""),
        totalQuestions = 5, attempts = attempts, correctCount = 0, masteredQuestions = 0, accuracyPercent = 0,
        health = health, isUnlocked = true
    )

    @Test
    fun ordersByTierAndFiltersCategory() {
        val all = listOf(
            topic("c", "A", 3, TopicHealth.UNEXPLORED), topic("a", "A", 1, TopicHealth.STRONG),
            topic("x", "B", 1, TopicHealth.UNEXPLORED), topic("b", "A", 2, TopicHealth.WEAK)
        )
        assertEquals(listOf("a", "b", "c"), orderedCategoryTopics(all, "A").map { it.topic.id })
    }

    @Test
    fun ownLessonsFollowTheirChainInsideATier() {
        fun own(id: String, vararg after: String) = topic(id, "A", 2, TopicHealth.UNEXPLORED).let {
            it.copy(topic = it.topic.copy(isCustom = true, prerequisites = after.toList()))
        }
        val all = listOf(own("added later"), own("b", "c"), own("c"), own("z", "b"))
        assertEquals(listOf("c", "b", "z", "added later"), orderedCategoryTopics(all, "A").map { it.topic.id })
    }

    @Test
    fun continuesWithFirstNotMastered() {
        val t = listOf(topic("a", "A", 1, TopicHealth.STRONG), topic("b", "A", 2, TopicHealth.WEAK), topic("c", "A", 3, TopicHealth.UNEXPLORED))
        assertEquals("b", nextCategoryTopic(t)?.topic?.id)
        assertEquals("a", nextCategoryTopic(listOf(topic("a", "A", 1, TopicHealth.STRONG)))?.topic?.id)
    }
}
