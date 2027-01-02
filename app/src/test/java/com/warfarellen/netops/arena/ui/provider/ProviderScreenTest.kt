package com.warfarellen.netops.arena.ui.provider

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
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
import com.warfarellen.netops.arena.engine.provider.End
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

    private fun follow(w0: World): World {
        var w = w0
        var n = 0
        while (true) {
            val s = firstStep(w)?.takeIf { it.build != null || it.from != null } ?: return w
            val p = w.places.first()
            w = (s.build?.let { Provider.build(w, it, p.id, p.x + 300 + 230 * (n % 3), p.y + 120 + 210 * (n / 3)) } ?: Provider.join(w, s.from!!, s.to!!)).world
            n++
        }
    }

    @Test fun aNewBlockComesIntoView() {
        val w = Provider.newGame(1, 0, "A").copy(money = 1e6, research = Research.entries.toSet())
        val p = w.places.first()
        val camera = Camera().apply { width = 360f; height = 780f; fit(Board(w).bounds(), Camera.READABLE) }
        listOf(p.x + 300 to p.y + 100, p.x + p.width - 200 to p.y + p.height - 200).fold(w) { now, (x, y) ->
            val next = Provider.build(now, BlockType.PORTS, p.id, x, y).world
            val block = next.blocks.last()
            camera.reveal(Board(next), block.id)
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
        shot("1-start")
        var n = 0
        while (true) {
            val w = world
            val step = firstStep(w)?.takeIf { it.build != null || it.from != null } ?: break
            if (step.build != null) {
                tap("provider_build")
                rule.onNodeWithTag("provider_build_${step.build!!.name}").performScrollTo().performClick()
                rule.waitUntil(5000) { world.blocks.size > w.blocks.size }
                // The panel closes a moment after the block is there.
                rule.waitUntil(5000) { rule.onAllNodesWithTag("provider_panel").fetchSemanticsNodes().isEmpty() }
            } else {
                tap("provider_fit")
                listOf(step.from!!, step.to!!).forEach { tapSocket(it) }
                rule.waitUntil(5000) { world.wires.size > w.wires.size }
            }
            rule.waitForIdle()
            if (++n > 40) error("the guide does not end")
        }
        rule.waitUntil(5000) { game.live.value!!.money.net > 0 }
        tap("provider_fit")
        shot("2-first-network")
    }

    private fun tapSocket(end: End, dy: Float = 0f, aim: Camera.() -> Unit = { fit(Board(world).bounds()) }) {
        val s = Board(world).spots.getValue(end)
        val cam = Camera().apply { width = rule.activity.window.decorView.width / 2f; height = rule.activity.window.decorView.height / 2f; aim() }
        rule.onNodeWithTag("provider_canvas").performTouchInput { click(Offset((s.x - cam.x) * cam.zoom * 2, (s.y + dy - cam.y) * cam.zoom * 2)) }
        rule.waitForIdle()
    }

    private fun rich(w: World) = follow(w).copy(money = 1e6, points = 5e4, research = Research.entries.toSet())

    @Test fun panelsOpen() {
        show(hasAi = true, prepare = ::rich)
        listOf("build", "places", "schemes", "research", "orders").forEach { tap("provider_$it"); rule.onNodeWithTag("provider_panel").assertIsDisplayed(); shot("panel-$it"); rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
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
        tap("provider_places")
        rule.onNodeWithTag("provider_open_${PlaceKind.DISTRICT.name}").performScrollTo().performClick()
        rule.waitUntil(5000) { world.places.size == 2 }
        rule.waitForIdle()
        shot("3-two-points")
    }

    @Test fun aPacketIsFollowedFromTheBlock() {
        show(prepare = ::rich)
        tap("provider_fit")
        tapSocket(End(world.blocks.first { it.type == BlockType.SUBSCRIBERS }.id, "line"), dy = -60f)
        rule.onNodeWithTag("provider_panel").assertIsDisplayed()
        shot("6-block")
        rule.onNodeWithTag("provider_flow_WEB").performScrollTo().performClick()
        rule.onNodeWithTag("provider_step_0").performScrollTo().assertIsDisplayed()
        shot("7-trace")
    }

    @Test fun theSiteOfAClientStandsBesideTheNetwork() {
        show { rich(it).let { w -> Provider.offer(w, com.warfarellen.netops.arena.engine.provider.Order(0, site = com.warfarellen.netops.arena.engine.provider.Orders.sites[0], money = 100.0, points = 10.0)) } }
        tap("provider_orders")
        shot("8-orders")
        rule.onNodeWithTag("provider_take_${world.orders.last().id}").performScrollTo().performClick()
        rule.waitUntil(5000) { world.places.any { it.kind == PlaceKind.CLIENT } }
        rule.waitForIdle()
        shot("9-site")
    }

    @Test fun severalBlocksBecomeAnOwnDevice() {
        show(prepare = ::rich)
        tap("provider_select")
        world.blocks.filter { it.type == BlockType.PORTS || it.type == BlockType.COPY }.forEach { tapSocket(End(it.id, if (it.type == BlockType.PORTS) "rx" else "in")) }
        shot("10-select")
        // Robolectric never comes to rest with a text field in a dialog, so the name is not typed here.
        runBlocking { game.edit { w -> Provider.fold(w, w.blocks.filter { it.type == BlockType.PORTS || it.type == BlockType.COPY }.map { it.id }.toSet(), "Hub") } }
        tap("provider_select_done")
        rule.waitUntil(5000) { world.devices.size == 1 }
        rule.waitForIdle()
        tap("provider_fit")
        shot("11-device")
        assertTrue(game.live.value!!.money.net > 0)
    }

    @Test fun twoPointsAreJoinedByALine() {
        show { w -> Provider.openPlace(rich(w), PlaceKind.DISTRICT, "B", 0f, 900f).world.let { x -> val p = x.places.last(); Provider.build(x, BlockType.PORTS, p.id, p.x + 300, p.y + 100).world } }
        tap("provider_fit")
        val (a, b) = world.blocks.filter { it.type == BlockType.PORTS }
        listOf(a to "j5", b to "j1").forEach { (block, jack) ->
            tap("provider_places")
            rule.onNodeWithTag("provider_go_${block.place}").performScrollTo().performClick()
            rule.waitForIdle()
            tapSocket(End(block.id, jack)) { bottom = height * 0.52f; fit(Board(world).bounds(block.place), Camera.READABLE) }
        }
        shot("12-link")
        rule.onNodeWithTag("provider_link_LEASED").performClick()
        rule.waitUntil(5000) { world.wires.any { it.link == com.warfarellen.netops.arena.engine.provider.Link.LEASED } }
        rule.waitForIdle()
        shot("13-backbone")
    }

    @Test @Config(qualifiers = "ru-w850dp-h392dp-xhdpi")
    fun landscape() {
        show(prepare = ::rich)
        tap("provider_bottleneck"); shot("4-landscape")
        assertTrue(world.blocks.any { it.type == BlockType.PORTS })
    }

    @Test @Config(sdk = [33], qualifiers = "en-w392dp-h850dp-xhdpi")
    fun english() {
        show(hasAi = true, prepare = ::rich)
        tap("provider_research"); shot("5-english")
    }
}
