package com.warfarellen.netops.arena.ui.provider

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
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

    @After fun close() { rule.activityRule.scenario.close(); db.close() }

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

    private fun tapSocket(end: End) {
        val s = Board(world).spots.getValue(end)
        val cam = Camera().apply { width = rule.activity.window.decorView.width / 2f; height = rule.activity.window.decorView.height / 2f; fit(Board(world).bounds()) }
        rule.onNodeWithTag("provider_canvas").performTouchInput { click(Offset((s.x - cam.x) * cam.zoom * 2, (s.y - cam.y) * cam.zoom * 2)) }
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
