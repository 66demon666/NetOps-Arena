package com.warfarellen.netops.arena.ui.tour

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.NetOpsApp
import com.warfarellen.netops.arena.data.NetOpsRepository
import com.warfarellen.netops.arena.data.ai.AiConfigStore
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.NetOpsEngines
import com.warfarellen.netops.arena.engine.anatomy.DeviceArchitectureType
import com.warfarellen.netops.arena.model.GameMode
import com.warfarellen.netops.arena.ui.NetOpsViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Full-screen pages must return to the screen they were opened from, not to Today. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-hdpi")
class OverlayNavigationTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: NetOpsDatabase
    private lateinit var vm: NetOpsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.warfarellen.netops.arena.model.AppText.init(ctx)
        db = Room.inMemoryDatabaseBuilder(ctx, NetOpsDatabase::class.java).allowMainThreadQueries().build()
        val engines = NetOpsEngines()
        vm = NetOpsViewModel(NetOpsRepository(db.netOpsDao(), engines), AiConfigStore(ctx), engines)
        rule.mainClock.autoAdvance = false
        rule.setContent { NetOpsApp(vm) }
        settle()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private fun settle() {
        repeat(6) {
            rule.mainClock.advanceTimeBy(250)
            Thread.sleep(40)
            // A sheet lives in a window of its own, which is laid out by the looper, not by the test clock.
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
        }
    }

    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performClick()
        settle()
    }

    private fun assertShown(tag: String) {
        rule.onNodeWithTag(tag).assertExists()
    }

    private fun openWorkshopFromPractice() {
        click("nav_lab")
        rule.runOnIdle { vm.openWorkshop() }
        settle()
        assertShown("workshop_screen")
    }

    @Test
    fun aiModelsOpenFromProfileSettingsAndGoBackThere() {
        rule.runOnIdle { vm.openProfile() }
        settle()
        click("profile_section_2")
        click("profile_ai_models")
        assertShown("ai_connection_screen")
        assertShown("ai_api_key_input")
        click("ai_connection_back")
        assertShown("profile_ai_models")
    }

    @Test
    fun workshopHasNoAiModelsAndGoesBack() {
        openWorkshopFromPractice()
        rule.onNodeWithTag("workshop_ai").assertDoesNotExist()
        click("workshop_back")
        assertShown("lab_screen")
    }

    /** Opens the assistant from the header of the current page and returns what it is told about the page. */
    private fun askFromHeader(): String {
        click("ask_ai_button")
        assertShown("assistant_input")
        org.junit.Assert.assertTrue("nothing is sent by itself", vm.coachState.value.assistant.messages.isEmpty())
        val screen = vm.screenForAssistant()
        rule.runOnIdle { vm.setAssistantSheet(false) }
        settle()
        return screen
    }

    private fun assertContains(text: String, part: String) = org.junit.Assert.assertTrue("no '$part' in: $text", part in text)

    @Test
    fun assistantKnowsThePageItWasOpenedFrom() {
        assertContains(askFromHeader(), "Сегодня")
        rule.runOnIdle { vm.openTopicPage("top_vlan_stp") }
        settle()
        assertContains(askFromHeader(), "topic_id=top_vlan_stp")
        rule.runOnIdle { vm.openCourseStep("top_vlan_stp", "course_top_vlan_stp#1") }
        settle()
        val step = vm.uiState.value.manualArticles.first { it.id == "course_top_vlan_stp" }.sections[1]
        askFromHeader().let { assertContains(it, step.title); assertContains(it, step.body.take(80)) }
        rule.runOnIdle { vm.openArticle("man_ospf_states") }
        settle()
        assertContains(askFromHeader(), "article_id=man_ospf_states")
        rule.runOnIdle { vm.closeArticle() }
        settle()
        assertContains(askFromHeader(), step.title)
        rule.runOnIdle { vm.closeCourseStep(); vm.closeTopicPage() }
        settle()
        assertContains(askFromHeader(), "Сегодня")
    }

    @Test
    fun lessonsHaveOneAssistantButtonAtTheEndOfTheTopic() {
        rule.runOnIdle { vm.openTopicPage("top_vlan_stp"); vm.openCourseStep("top_vlan_stp", "course_top_vlan_stp#1") }
        settle()
        rule.onNodeWithTag("topic_ask_assistant").assertDoesNotExist()
        rule.runOnIdle { vm.openCourseStep("top_vlan_stp", "top_vlan_stp#final") }
        settle()
        click("topic_ask_assistant")
        assertShown("assistant_input")
        assertContains(vm.screenForAssistant(), "topic_id=top_vlan_stp")
    }

    @Test
    fun taskSolvedAloneHasNoAssistantUntilTheAnswer() {
        rule.runOnIdle { vm.startLevelExam(com.warfarellen.netops.arena.model.EngineerLevel.JUNIOR) }
        settle()
        assertShown("session_close_button")
        rule.onNodeWithTag("ask_ai_button").assertDoesNotExist()
    }

    @Test
    fun shellNavigationWorksWhileAnotherPageCoversIt() {
        openWorkshopFromPractice()
        rule.runOnIdle { vm.navigateInShell("lab/live") }
        settle()
        assertShown("ai_mode_button")
    }

    @Test
    fun liveNetworkOpensItselfAndOnlyLinksToTheConnections() {
        click("nav_lab")
        // The row is below the first screen. performScrollToNode never ends here: its animation waits for the stopped clock.
        rule.onNodeWithTag("lab_screen").performSemanticsAction(SemanticsActions.ScrollToIndex) { it(3) }
        settle()
        click("lab_live")
        rule.onNodeWithTag("ai_models_card").assertDoesNotExist()
        click("ai_mode_button")
        click("ai_mode_add_model")
        assertShown("ai_connection_screen")
    }
}
