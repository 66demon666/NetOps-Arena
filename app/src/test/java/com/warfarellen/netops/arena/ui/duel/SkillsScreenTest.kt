package com.warfarellen.netops.arena.ui.duel

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.warfarellen.netops.arena.data.content.BuiltInContent
import com.warfarellen.netops.arena.data.content.ChallengeBank
import com.warfarellen.netops.arena.data.content.DialogBank
import com.warfarellen.netops.arena.data.content.LieBank
import com.warfarellen.netops.arena.engine.quiz.SkillGap
import com.warfarellen.netops.arena.engine.quiz.SkillLine
import com.warfarellen.netops.arena.engine.quiz.SkillMap
import com.warfarellen.netops.arena.model.EngineerLevel
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.model.SkillState
import com.warfarellen.netops.arena.model.TopicHealth
import com.warfarellen.netops.arena.model.TopicMasteryState
import com.warfarellen.netops.arena.model.TopicSkill
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class SkillsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun proof(id: String, points: Int, vararg skills: Skill) = Evidence(id, Evidence.Mode.EXPLAIN, skills.toSet(), "Случай $id", "Аня решает 3 из 3 задач по вашему объяснению, своими словами", points, 1)

    private fun measured(skill: Skill, rating: Double, vararg proofs: Evidence) = SkillLine(
        SkillState(skill, proofs.toList()), rating, answered = 24, startedTopics = 3, topics = 5,
        gaps = listOf(SkillGap("top_stp", "STP и петли", SkillGap.Reason.MISTAKES), SkillGap("top_vlan_stp", "VLAN и транки", SkillGap.Reason.UNTOUCHED))
    )

    @Test
    fun theMapShowsLevelsGapsAndWaysToFixThem() {
        val opened = mutableListOf<Any>()
        val lines = Skill.entries.map { s ->
            when (s) {
                Skill.SWITCHING -> measured(s, 1210.0, proof("a", 3, s), proof("b", 4, s))
                Skill.ROUTING -> measured(s, 1060.0)
                Skill.DIAGNOSTICS -> SkillLine(SkillState(s, emptyList()), 1090.0, answered = 12)
                Skill.ADDRESSING -> SkillLine(SkillState(s, emptyList()), answered = 3, startedTopics = 1, topics = 4)
                Skill.EXPLAINING -> SkillLine(SkillState(s, listOf(proof("a", 3, s))))
                else -> SkillLine(SkillState(s, emptyList()))
            }
        }
        val actions = SkillActions({ opened += it }, { opened += it }, { opened += "diagnose" })
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { SkillsScreen(lines, onExit = {}, actions) } } }
        rule.onNodeWithTag("skill_level_SWITCHING", useUnmergedTree = true).assertTextEquals("Middle")
        rule.onNodeWithTag("skill_level_ADDRESSING", useUnmergedTree = true).assertTextEquals("Мало данных")
        rule.onNodeWithTag("skill_SWITCHING").performClick()
        assertEquals(2, rule.onAllNodesWithTag("skill_proof", useUnmergedTree = true).fetchSemanticsNodes().size)
        System.getenv("NETOPS_SCREENSHOT_DIR")?.let { dir ->
            rule.waitForIdle()
            val view = rule.activity.window.decorView
            val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
            File(dir).mkdirs()
            File(dir, "skills.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        rule.onNodeWithTag("skill_gap_top_stp").performScrollTo().performClick()
        rule.onNodeWithTag("skill_DIAGNOSTICS").performScrollTo().performClick()
        rule.onNodeWithTag("skill_diagnose").performScrollTo().performClick()
        rule.onNodeWithTag("skill_CRITICAL").performScrollTo().performClick()
        rule.onNodeWithTag("skill_mode_LIE").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf("top_stp", "diagnose", Evidence.Mode.LIE), opened)
    }

    @Test
    fun `every built-in topic belongs to a skill and one learned topic is not a level`() {
        val topics = BuiltInContent.topics.map { TopicMasteryState(it.topic, it.questions.size, 0, 0, 0, 0, TopicHealth.UNEXPLORED, true) }
        assertEquals(emptyList<String>(), topics.filter { SkillMap.skillsOf(it).isEmpty() }.map { it.topic.id })
        val ratings = mapOf("top_cidr_vlsm" to TopicSkill("top_cidr_vlsm", 1200.0, 10, 10))
        val line = SkillMap.build(topics, ratings, ChallengeBank.allQuestions, emptyMap(), emptyList()).first { it.skill == Skill.ADDRESSING }
        assertEquals(EngineerLevel.JUNIOR, line.level)
        assertTrue(line.topics > 1 && line.startedTopics == 1 && line.gaps.isNotEmpty())
        assertTrue(ChallengeBank.allQuestions.count(SkillMap::isDiagnostic) >= SkillMap.MIN_ANSWERS)
    }

    @Test
    fun `one hard case is not enough to be sure`() {
        fun step(vararg points: Int) = SkillState(Skill.ROUTING, points.mapIndexed { i, p -> proof("$i", p, Skill.ROUTING) }).step
        assertEquals(listOf(0, 1, 2, 2, 3), listOf(step(), step(4), step(4, 1), step(4, 4, 4, 4), step(4, 4, 2, 1, 1)))
    }

    @Test
    fun `every built-in case proves something about networks`() {
        fun Set<Skill>.isEmpty() = none { !it.isPersonal }
        val without = DialogBank.clients.filter { DialogController.skillsOf(it).isEmpty() }.map { it.id + " " + it.lessonId } + LieBank.tasks.filter { LieController.skillsOf(it).isEmpty() }.map { it.id + " " + it.topicId } +
            // Questions about people prove no technical skill, but every interview has technical ones.
            DialogBank.interviews.filter { p -> p.topics.count { DialogController.skillsOf(it).isEmpty() } > 2 }.map { it.title }
        assertEquals(emptyList<String>(), without)
        assertEquals(setOf(Skill.SWITCHING, Skill.ADDRESSING), Skill.of("Таблица ARP"))
    }
}
