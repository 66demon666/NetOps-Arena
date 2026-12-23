package com.warfarellen.netops.arena.ui.duel

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.warfarellen.netops.arena.data.content.ExplainBank
import com.warfarellen.netops.arena.data.content.InterviewBank
import com.warfarellen.netops.arena.data.content.LieBank
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import com.warfarellen.netops.arena.model.SkillState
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
@Config(sdk = [34], qualifiers = "w392dp-h850dp-hdpi")
class SkillsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun proof(id: String, points: Int, vararg skills: Skill) = Evidence(id, Evidence.Mode.EXPLAIN, skills.toSet(), "Случай $id", "Аня решает 3 из 3 задач по вашему объяснению, своими словами", points, 1)

    @Test
    fun theMapShowsProofsAndWaysToGetThem() {
        val opened = mutableListOf<Evidence.Mode>()
        val all = listOf(proof("a", 3, Skill.SWITCHING, Skill.EXPLAINING), proof("b", 4, Skill.SWITCHING), proof("c", 1, Skill.SERVICES))
        rule.setContent { NetOpsArenaTheme(darkTheme = true, dynamicColor = false) { Surface { SkillsScreen(all, onExit = {}) { opened += it } } } }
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
        rule.onNodeWithTag("skills_list").performScrollToNode(hasTestTag("skill_CRITICAL"))
        rule.onNodeWithTag("skill_CRITICAL").performClick()
        rule.onNodeWithTag("skills_list").performScrollToNode(hasTestTag("skill_mode_LIE"))
        rule.onNodeWithTag("skill_mode_LIE").assertIsDisplayed().performClick()
        assertEquals(listOf(Evidence.Mode.LIE), opened)
    }

    @Test
    fun `one hard case is not enough to be sure`() {
        fun step(vararg points: Int) = SkillState(Skill.ROUTING, points.mapIndexed { i, p -> proof("$i", p, Skill.ROUTING) }).step
        assertEquals(listOf(0, 1, 2, 2, 3), listOf(step(), step(4), step(4, 1), step(4, 4, 4, 4), step(4, 4, 2, 1, 1)))
    }

    @Test
    fun `every built-in case proves something about networks`() {
        fun Set<Skill>.isEmpty() = none { !it.isPersonal }
        val without = ExplainBank.cases.filter { ExplainController.skillsOf(it).isEmpty() }.map { it.id + " " + it.lessonId } + LieBank.tasks.filter { LieController.skillsOf(it).isEmpty() }.map { it.id + " " + it.topicId } +
            // Questions about people prove no technical skill, but every interview has technical ones.
            InterviewBank.plans.filter { p -> p.topics.count { InterviewController.skillsOf(it).isEmpty() } > 2 }.map { it.position }
        assertEquals(emptyList<String>(), without)
        assertEquals(setOf(Skill.SWITCHING, Skill.ADDRESSING), Skill.of("Таблица ARP"))
    }
}
