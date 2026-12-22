package com.warfarellen.netops.arena.ui.coach

import com.warfarellen.netops.arena.data.content.HorizonBank
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicNode
import com.warfarellen.netops.arena.model.TopicSkill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
class CoachPlannerTest {

    @org.junit.Before
    fun initText() {
        com.warfarellen.netops.arena.ui.text.AppText.init(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }

    private fun topic(id: String, domain: NetworkDomain, health: TopicHealth = TopicHealth.UNEXPLORED, attempts: Int = 0) =
        TopicMasteryState(
            topic = TopicNode(id = id, domain = domain, tier = 1, titleRu = id, shortLabel = id, descriptionRu = ""),
            totalQuestions = 5, attempts = attempts, correctCount = 0, masteredQuestions = 0,
            accuracyPercent = 0, health = health, isUnlocked = true
        )

    private val topics = listOf(
        topic("ospf", NetworkDomain.ROUTING_L3, TopicHealth.WEAK, attempts = 4),
        topic("bgp", NetworkDomain.ROUTING_L3, TopicHealth.STRONG, attempts = 6),
        topic("vlan", NetworkDomain.SWITCHING_L2),
        topic("wg", NetworkDomain.SECURITY_VPN)
    )
    private val skills = mapOf(
        "ospf" to TopicSkill("ospf", 950.0, 4, 1),
        "bgp" to TopicSkill("bgp", 1250.0, 6, 5)
    )

    @Test
    fun planPrioritisesWeakTopicAndUntouchedArea() {
        val plan = CoachPlanner.plan(
            topics, skills, dailyDone = false, reviewDue = 3,
            certified = EngineerLevel.JUNIOR, skillLevel = EngineerLevel.MIDDLE,
            aiConfigured = false, horizon = HorizonBank.cards.first()
        )
        val kinds = plan.map { it.kind }
        assertEquals(PlanKind.DAILY, kinds.first())
        assertEquals("ospf", plan.first { it.kind == PlanKind.WEAK_TOPIC }.topicId)
        assertTrue(PlanKind.REVIEW in kinds)
        // Breadth: a new topic from an area the player never touched.
        val newArea = plan.first { it.kind == PlanKind.NEW_AREA }
        assertTrue(newArea.topicId in setOf("vlan", "wg"))
        // Skill reached Middle while certified is Junior -> exam offered.
        assertEquals(EngineerLevel.MIDDLE, plan.first { it.kind == PlanKind.EXAM }.level)
        // Incidents are always in the plan: offline cases without AI (live AI incident with it).
        assertEquals(1, kinds.count { it == PlanKind.LIVE })
        assertEquals(PlanKind.HORIZON, kinds.last())
    }

    @Test
    fun breadthCountsPractisedAreas() {
        val (percent, untouched) = CoachPlanner.breadth(topics, skills)
        assertEquals(33, percent) // 1 of 3 areas
        assertEquals(2, untouched.size)
    }

    @Test
    fun ratingAndLevelProgress() {
        val r = CoachPlanner.globalRating(skills.values)
        assertTrue(r in 950.0..1250.0)
        assertEquals(EngineerLevel.SENIOR, EngineerLevel.fromRating(1320.0))
        assertTrue(CoachPlanner.levelProgress(1075.0) in 0.4f..0.6f)
    }

    @Test
    fun specialisationDrivesTrackAndBreadthGoesOutside() {
        val plan = CoachPlanner.plan(
            topics, skills, dailyDone = true, reviewDue = 0,
            certified = EngineerLevel.JUNIOR, skillLevel = EngineerLevel.JUNIOR,
            aiConfigured = false, horizon = HorizonBank.cards.first(),
            specialization = com.warfarellen.netops.arena.model.Specialization.SECURITY,
            trackCategoryIds = setOf("SECURITY_VPN", "MODERN_PROTOCOLS")
        )
        val track = plan.first { it.id.startsWith("track_") }
        assertEquals("wg", track.topicId) // the only unexplored SECURITY topic
        val breadth = plan.first { it.id.startsWith("new_") }
        assertEquals("vlan", breadth.topicId) // outside the specialisation on purpose
    }
}
