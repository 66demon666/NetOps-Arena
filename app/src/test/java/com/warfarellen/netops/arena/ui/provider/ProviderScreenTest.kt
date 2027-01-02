package com.warfarellen.netops.arena.ui.provider

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.Chassis
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Link
import com.warfarellen.netops.arena.engine.provider.Orders
import com.warfarellen.netops.arena.engine.provider.Peer
import com.warfarellen.netops.arena.engine.provider.PlaceKind
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.engine.provider.Research
import com.warfarellen.netops.arena.engine.provider.Turn
import com.warfarellen.netops.arena.engine.provider.World
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.provider.ProviderGame
import com.warfarellen.netops.arena.ui.theme.NetOpsArenaTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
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
@Config(sdk = [34], qualifiers = "ru-w392dp-h850dp-xhdpi")
class ProviderScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, NetOpsDatabase::class.java).build()
    private val game = ProviderGame(db.netOpsDao())
    private val world get() = game.live.value!!.world
    private var asked: String? = null

    // The game saves itself once more after its screen has gone, on its own thread. Closing the database here would race with
    // that, so the base in memory simply goes away with the test.
    @After fun close() = rule.activityRule.scenario.close()

    private fun show(hasAi: Boolean = false, prepare: (World) -> World = { it }) {
        AppText.init(context)
        runBlocking { game.open(); game.edit { Turn(prepare(it)) } }
        rule.setContent { NetOpsArenaTheme { ProviderScreen(game, ProviderAiState(), hasAi, { asked = it }, {}) } }
        rule.onNodeWithTag("provider_screen").assertIsDisplayed()
    }

    private fun shot(name: String) {
        val dir = System.getenv("SHOTS") ?: return
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(b)) }
        File(dir).mkdirs()
        File(dir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun follow(w0: World): World = generateSequence(w0) { w -> firstStep(w)?.takeIf { !it.isDone }?.let { doStep(w, it).world } }.last()

    @Test fun aNewBlockComesIntoView() {
        val w = Provider.newGame(1, 0, "A").copy(money = 1e6, research = Research.entries.toSet()).let { it to it.places.first().id }.let { (w, place) -> Provider.addDevice(w.copy(places = w.places.map { it.copy(level = 3) }), place, Chassis.LARGE, 0f, 0f).world }
        val inside = View.Inside(w.devices.single().id)
        val camera = Camera().apply { width = 360f; height = 780f; fit(Board(w, inside).bounds(), Camera.READABLE) }
        listOf(0f to 0f, 1500f to 900f).fold(w) { now, (x, y) ->
            val next = Provider.build(now, BlockType.PORTS, inside.id, x, y).world
            val block = next.blocks.last()
            camera.reveal(Board(next, inside), block.id)
            assertTrue(camera.zoom >= Camera.READABLE)
            assertTrue((block.x - camera.x) * camera.zoom in 0f..360f - 190 * camera.zoom)
            assertTrue((block.y - camera.y) * camera.zoom in 100f..780f)
            next
        }
        rule.setContent {}
    }

    private fun tap(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    @Test fun theFirstNetworkIsBuiltByTaps() {
        show()
        rule.onNodeWithTag("provider_step").assertIsDisplayed()
        shot("01-start")
        var n = 0
        while (true) {
            val w = world
            val step = firstStep(w)?.takeIf { !it.isDone } ?: break
            if (rule.onAllNodesWithTag("provider_step_go").fetchSemanticsNodes().isNotEmpty()) tap("provider_step_go")
            when {
                step.peer != null -> { tap("provider_build"); scrollTap("provider_peer_${step.peer!!.name}"); shot("02-contract"); scrollTap("provider_sign_${w.places.first().id}") }
                step.isCase -> { shot("03-point"); tap("provider_build"); scrollTap("provider_case_SMALL") }
                step.build != null -> { tap("provider_build"); scrollTap("provider_build_${step.build!!.name}") }
                else -> { tap("provider_fit"); listOf(step.from!!, step.to!!).forEach { tapSocket(it, step.view) } }
            }
            rule.waitUntil(5000) { world.edits > w.edits }
            // The panel closes a moment after the change is there.
            rule.waitUntil(5000) { rule.onAllNodesWithTag("provider_panel").fetchSemanticsNodes().isEmpty() }
            rule.waitForIdle()
            shot("04-after-$n")
            if (++n > 40) error("the guide does not end")
        }
        rule.waitUntil(5000) { game.live.value!!.money.net > 0 }
        tap("provider_fit")
        shot("05-first-network")
        // From the inside of a device up to the map.
        tap("provider_level_0"); tap("provider_fit")
        shot("06-city")
    }

    private fun scrollTap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }

    private fun tapAt(x: Float, y: Float, view: View, isDouble: Boolean = false, aim: Camera.() -> Unit = {}) {
        val cam = Camera().apply { width = rule.activity.window.decorView.width / 2f; height = rule.activity.window.decorView.height / 2f; top = 176f; fit(Board(world, view).bounds()); aim() }
        val at = Offset((x - cam.x) * cam.zoom * 2, (y - cam.y) * cam.zoom * 2)
        rule.onNodeWithTag("provider_canvas").performTouchInput { if (isDouble) doubleClick(at) else click(at) }
        rule.mainClock.advanceTimeBy(400)
        rule.waitForIdle()
    }

    private fun tapSocket(end: End, view: View, dy: Float = 0f) = Board(world, view).spots.getValue(end).let { tapAt(it.x, it.y + dy, view) }
    private fun tapNode(key: String, view: View, isDouble: Boolean = false) = Board(world, view).nodes.first { it.key == key }.let { tapAt(it.x + 60, it.y + 50, view, isDouble) }

    private fun rich(w: World) = follow(w).copy(money = 1e6, points = 5e4, research = Research.entries.toSet())

    @Test fun panelsOpen() {
        show(hasAi = true, prepare = ::rich)
        listOf("build", "places", "joints", "research", "orders").forEach { tap("provider_$it"); rule.onNodeWithTag("provider_panel").assertIsDisplayed(); shot("panel-$it"); rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
        tap("provider_money"); rule.onNodeWithTag("provider_panel").assertIsDisplayed(); shot("panel-money")
    }

    @Test fun aModelIsAskedForAJob() {
        show(hasAi = true, prepare = ::rich)
        tap("provider_orders")
        rule.onNodeWithTag("provider_wish").performScrollTo().performTextInput("музей")
        rule.onNodeWithTag("provider_ask_ai").performScrollTo().performClick()
        assertEquals("музей", asked)
    }

    @Test fun aSecondPointOpensFromThePanel() {
        show(prepare = ::rich)
        tap("provider_build")
        rule.onNodeWithTag("provider_open_${PlaceKind.DISTRICT.name}").performScrollTo().performClick()
        rule.waitUntil(5000) { world.places.size == 2 }
        rule.waitForIdle()
        shot("3-two-points")
    }

    @Test fun aDoubleTapDivesAndAPacketIsFollowedThroughAllLevels() {
        show(prepare = ::rich)
        val place = world.places.first().id
        val point = View.Point(place)
        tap("provider_fit")
        tapNode("p$place", View.City, isDouble = true)
        tap("provider_fit")
        rule.onNodeWithTag("provider_level_1").assertIsDisplayed()
        tapNode("b${world.blocks.first { it.type == BlockType.SUBSCRIBERS }.id}", point)
        rule.onNodeWithTag("provider_panel").assertIsDisplayed()
        shot("10-people")
        scrollTap("provider_flow_VIDEO_VIDEO")
        rule.onNodeWithTag("provider_step_0").performScrollTo().assertIsDisplayed()
        shot("11-trace")
        // The third step is inside the device: touching it opens the device, the list stays.
        scrollTap("provider_step_2")
        rule.onNodeWithTag("provider_level_2").assertIsDisplayed()
        rule.onNodeWithTag("provider_panel").assertIsDisplayed()
        shot("12-trace-inside")
    }

    @Test fun backGoesOneLevelUp() {
        show(prepare = ::rich)
        tap("provider_places"); scrollTap("provider_go_${world.places.first().id}")
        tap("provider_fit"); tapNode("d${world.devices.first().id}", View.Point(world.places.first().id))
        shot("13-device-panel")
        scrollTap("provider_dive")
        rule.onNodeWithTag("provider_level_2").assertIsDisplayed()
        shot("14-inside")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("provider_level_2").fetchSemanticsNodes().isEmpty())
        tap("provider_exit")
        assertTrue(rule.onAllNodesWithTag("provider_level_1").fetchSemanticsNodes().isEmpty())
    }

    @Test fun theSiteOfAClientOpensItself() {
        show { rich(it).let { w -> Provider.offer(w, com.warfarellen.netops.arena.engine.provider.Order(0, site = com.warfarellen.netops.arena.engine.provider.Orders.sites[0], money = 100.0, points = 10.0)) } }
        tap("provider_orders")
        shot("8-orders")
        rule.onNodeWithTag("provider_take_${world.orders.last().id}").performScrollTo().performClick()
        rule.waitUntil(5000) { world.places.any { it.kind == PlaceKind.CLIENT } }
        rule.waitForIdle()
        shot("9-site")
    }

    /** Two points, a border router with two operators and an exchange in the first. */
    private fun big(w0: World): World {
        var w = Provider.openPlace(rich(w0), PlaceKind.DISTRICT, "Узел Северный", 0f, 300f).world
        val (a, b) = w.places.map { it.id }
        w = Provider.channel(w, a, b, Link.LEASED).world
        w = Provider.upgradePlace(Provider.upgradePlace(w, a).world, a).world
        listOf(Peer.LONGHAUL, Peer.EXCHANGE).forEach { w = Provider.sign(w, null, it, a).world }
        w = Provider.addDevice(w.copy(devices = emptyList(), blocks = w.blocks.filter { it.device == null }, wires = w.wires.filter { it.link == Link.LEASED }), a, Chassis.LARGE, 300f, 0f).world
        w = Orders.border.build(w, a)
        val ports = w.blocks.first { it.type == BlockType.PORTS }.id
        w = Provider.join(w, End(w.blocks.first { it.peer == Peer.EXCHANGE }.id, "line"), End(ports, "j6")).world
        return Provider.join(w, End(w.blocks.first { it.type == BlockType.TRUNK }.id, "line"), End(ports, "j2")).world
    }

    @Test fun sessionsAndContractsAreSetFromThePanels() {
        show(hasAi = true, prepare = ::big)
        tap("provider_fit"); shot("20-big-city")
        tap("provider_joints"); shot("21-joints")
        val metro = world.blocks.first { it.peer == Peer.METRO }.id
        scrollTap("provider_joint_$metro"); shot("22-contract")
        tap("provider_panel_close"); tap("provider_fit"); shot("23-big-point")
        val router = world.devices.single().id
        tapNode("d$router", View.Point(world.places.first().id), isDouble = true)
        tap("provider_fit"); shot("24-border")
        tapNode("b${world.blocks.first { it.type == BlockType.BGP }.id}", View.Inside(router))
        scrollTap("provider_announce_${metro}_ALL")
        rule.waitUntil(5000) { world.blocks.first { it.type == BlockType.BGP }.setup.sessions[metro]?.announce == com.warfarellen.netops.arena.engine.provider.Session.Announce.ALL }
        rule.waitForIdle(); shot("25-bgp")
    }

    @Test fun twoPointsAreJoinedOnTheMap() {
        show { w -> Provider.openPlace(rich(w), PlaceKind.DISTRICT, "B", 0f, 300f).world }
        tap("provider_fit")
        world.places.forEach { tapSocket(Board.spotOf(it.id), View.City) }
        shot("26-link")
        rule.onNodeWithTag("provider_link_LEASED").performClick()
        rule.waitUntil(5000) { world.wires.any { it.link == Link.LEASED } }
        rule.waitForIdle()
        shot("27-backbone")
        assertEquals(2, world.blocks.count { it.type == BlockType.TRUNK })
    }

    @Test fun aDeviceGoesToTheCatalogueAndBack() {
        show(prepare = ::rich)
        tap("provider_places"); scrollTap("provider_go_${world.places.first().id}")
        tap("provider_fit"); tapNode("d${world.devices.first().id}", View.Point(world.places.first().id))
        scrollTap("provider_to_catalogue")
        rule.waitUntil(5000) { world.blueprints.size == 1 }
        tap("provider_panel_close"); tap("provider_build"); shot("28-point-build")
        scrollTap("provider_stamp_0")
        rule.waitUntil(5000) { world.devices.size == 2 }
        rule.waitForIdle(); tap("provider_fit"); shot("29-two-devices")
    }

    @Test @Config(qualifiers = "ru-w850dp-h392dp-xhdpi")
    fun landscape() {
        show(prepare = ::rich)
        tap("provider_places"); scrollTap("provider_go_${world.places.first().id}"); tap("provider_fit"); shot("30-landscape")
        assertTrue(world.blocks.any { it.type == BlockType.PORTS })
    }

    @Test @Config(sdk = [33], qualifiers = "en-w392dp-h850dp-xhdpi")
    fun english() {
        show(hasAi = true, prepare = ::rich)
        tap("provider_research"); shot("31-english"); tap("provider_panel_close"); tap("provider_joints"); shot("32-english")
    }
}
