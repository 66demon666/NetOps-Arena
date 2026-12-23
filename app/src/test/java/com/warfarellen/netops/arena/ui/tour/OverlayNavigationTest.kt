package com.warfarellen.netops.arena.ui.tour

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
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
@Config(sdk = [34], qualifiers = "w392dp-h850dp-hdpi")
class OverlayNavigationTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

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
        rule.onNodeWithTag("lab_live").performScrollTo()
        click("lab_live")
        rule.onNodeWithTag("ai_models_card").assertDoesNotExist()
        click("ai_mode_button")
        click("ai_mode_add_model")
        assertShown("ai_connection_screen")
    }
}
