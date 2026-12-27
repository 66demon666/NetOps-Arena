package com.warfarellen.netops.arena.ui.coach

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.warfarellen.netops.arena.data.local.EngineerProfileEntity
import com.warfarellen.netops.arena.model.CategoryInfo
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.NetworkDomain
import com.warfarellen.netops.arena.model.Specialization
import com.warfarellen.netops.arena.model.SpecializationDetector
import com.warfarellen.netops.arena.model.SpecializationDetector.TopicActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProfileFeaturesTest {

    private val categories = NetworkDomain.entries.map {
        CategoryInfo(it.name, it.titleRu, it.shortCode, it.subtitleRu, builtInDomain = it, trackTags = Specialization.defaultTagsFor(it))
    }

    private fun topics(vararg answered: Pair<NetworkDomain, Int>): List<TopicActivity> =
        NetworkDomain.entries.flatMapIndexed { i, d ->
            val n = answered.firstOrNull { it.first == d }?.second ?: 0
            listOf(TopicActivity("t$i", d.name, n, if (n > 0) 1150.0 else 1000.0))
        }

    @Test
    fun practiceInOneTrackPointsToIt() {
        val guess = SpecializationDetector.detect(categories, topics(NetworkDomain.OVERLAY_CLOUD to 40, NetworkDomain.ROUTING_L3 to 5), "")
        assertEquals(Specialization.DATACENTER_CLOUD, guess.specialization)
        assertTrue(guess.hasEnoughData)
    }

    @Test
    fun aboutMeAloneIsEnough() {
        val guess = SpecializationDetector.detect(categories, topics(), "Инженер по безопасности: firewall, IPsec VPN, 802.1X")
        assertEquals(Specialization.SECURITY, guess.specialization)
    }

    @Test
    fun noDataStaysGeneralist() {
        val guess = SpecializationDetector.detect(categories, topics(NetworkDomain.ROUTING_L3 to 3), "")
        assertEquals(Specialization.GENERALIST, guess.specialization)
        assertFalse(guess.hasEnoughData)
    }

    @Test
    fun achievementsTrackProgress() {
        val list = Achievements.compute(
            AchievementInput(
                profile = EngineerProfileEntity(totalSolved = 120, totalCorrect = 110, bestCombo = 6, xp = 700, streakDays = 4),
                topics = emptyList(), recentSessions = emptyList(), certified = EngineerLevel.MIDDLE,
                weeklyDone = 10, weeklyGoal = 40, breadthPercent = 20, dueReview = 0, notes = 1,
                savedTopologies = 0, ownTasks = 0, passedSteps = 2, passedFinals = 0
            )
        )
        assertTrue(list.size >= 25)
        assertEquals(list.size, list.map { it.id }.toSet().size)
        val byId = list.associateBy { it.id }
        assertTrue(byId.getValue("solved_100").unlocked)
        assertFalse(byId.getValue("solved_500").unlocked)
        assertTrue(byId.getValue("level_middle").unlocked)
        assertFalse(byId.getValue("level_senior").unlocked)
        assertTrue(byId.getValue("accuracy_85").unlocked)
        assertEquals(0.25f, byId.getValue("weekly_goal").progress, 0.001f)
    }

    @Test
    fun everyAssistantToolHasAHandler() {
        val names = Regex("""^\s*([a-z_]+) \{""", RegexOption.MULTILINE).findAll(com.warfarellen.netops.arena.data.ai.AiPrompt.ASSISTANT_TOOLS.defaultText).map { it.groupValues[1] }.toList()
        assertTrue(names.size >= 30)
        val vm = File("src/main/java/com/warfarellen/netops/arena/ui/NetOpsViewModel.kt").readText()
        names.forEach { assertTrue("no handler for $it", vm.contains("\"$it\" ->") || vm.contains("\"$it\",") || vm.contains(", \"$it\" ->")) }
    }
}
