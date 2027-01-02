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
    private val camera = Camera()

    // The game saves itself once more after its screen has gone, on its own thread. Closing the database here would race with
    // that, so the base in memory simply goes away with the test.
    @After fun close() = rule.activityRule.scenario.close()

    private fun show(hasAi: Boolean = false, prepare: (World) -> World = { it }) {
        AppText.init(context)
        runBlocking { game.open(); game.edit { Turn(prepare(it)) } }
        rule.setContent { NetOpsArenaTheme { ProviderScreen(game, ProviderAiState(), hasAi, { asked = it }, {}, camera) } }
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

    private fun tap(tag: String) { rule.onNodeWithTag(tag).performClick(); rule.waitForIdle() }

    private fun scrollTap(tag: String) { rule.onNodeWithTag(tag).performScrollTo().performClick(); rule.waitForIdle() }
    private fun isThere(tag: String) = rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun goBack() { rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun until(what: () -> Boolean) { rule.waitUntil(5000) { what() }; rule.waitForIdle() }

    private fun tapAt(x: Float, y: Float) {
        rule.onNodeWithTag("provider_canvas").performTouchInput { click(Offset((x - camera.x) * camera.zoom * 2, (y - camera.y) * camera.zoom * 2)) }
        rule.waitForIdle()
    }

    private fun tapCard(key: String) = Board(world).nodes.first { it.key == key }.let { tapAt(it.x + 60, it.y + 50) }
    private fun openPoint(id: Int = world.places.first().id) { tap("provider_fit"); tapCard("p$id"); rule.onNodeWithTag("provider_point").assertIsDisplayed() }

    /** A port of a board on the front of its device. */
    private fun tapPort(end: End) {
        val b = world.block(end.block)!!
        val own = (b.type.access + 1) / 2
        val columns = own + if (b.type.fast > 0) (b.type.fast + 1) / 2 + 1 else 0
        val i = end.socket.drop(1).toInt() - 1
        val column = if (end.socket[0] == 'a') i / 2 else own + 1 + i / 2
        rule.onNodeWithTag("provider_ports_${b.id}").performScrollTo().performTouchInput { click(Offset(width * (column + 0.5f) / columns, height * (0.25f + 0.5f * (i % 2)))) }
        rule.waitForIdle()
    }

    private fun rich(w: World) = follow(w).copy(money = 1e6, points = 5e4, research = Research.entries.toSet())

    @Test fun theFirstNetworkIsBuiltByTaps() {
        show()
        shot("01-start")
        val place = world.places.first().id
        // The contract is signed on the map: a touch of the other network, then of the button.
        tap("provider_fit"); tapCard(Peer.METRO.name); shot("02-contract"); scrollTap("provider_sign_$place")
        until { world.blocks.any { it.peer == Peer.METRO } }
        tapCard("p$place"); shot("03-point")
        scrollTap("provider_add_device"); shot("04-devices"); scrollTap("provider_case_SMALL")
        until { world.devices.size == 1 }
        shot("05-device-in-rack")
        // A cable is led by two touches in the rack, or by a touch and a choice from the list.
        val net = world.blocks.first { it.peer == Peer.METRO }.id
        val ports = world.blocks.first { it.type.isBoard }.id
        scrollTap("provider_end_$net"); shot("06-connect"); tapPort(End(ports, "u1"))
        until { world.wireAt(net, "line") != null }
        tap("provider_step"); shot("07-connect-flats"); scrollTap("provider_to_PORTS_a")
        until { firstStep(world)!!.isDone }
        assertTrue(game.live.value!!.money.net > 0)
        shot("08-first-network")
        scrollTap("provider_dive_${world.devices.single().id}"); shot("09-inside")
        goBack(); rule.onNodeWithTag("provider_point").assertIsDisplayed()
        goBack(); rule.onNodeWithTag("provider_canvas").assertIsDisplayed()
        shot("10-city")
    }

    /** Two points, a border router with two operators and an exchange in the first. */
    private fun big(w0: World): World {
        var w = Provider.openPlace(rich(w0), PlaceKind.DISTRICT, "Узел Северный", 0f, 300f).world
        val (a, b) = w.places.map { it.id }
        w = Provider.channel(w, a, b, Link.LEASED).world
        w = Provider.upgradePlace(Provider.upgradePlace(w, a).world, a).world
        listOf(Peer.LONGHAUL, Peer.EXCHANGE).forEach { w = Provider.sign(w, null, it, a).world }
        w = Provider.addDevice(w.copy(devices = emptyList(), blocks = w.blocks.filter { it.device == null }, wires = w.wires.filter { it.link == Link.LEASED }), a, Chassis.LARGE).world
        w = Orders.border.build(w, a)
        val ports = w.blocks.first { it.type == BlockType.PORTS }.id
        w = Provider.join(w, End(w.blocks.first { it.peer == Peer.EXCHANGE }.id, "line"), End(ports, "a6")).world
        return Provider.join(w, End(w.blocks.first { it.type == BlockType.TRUNK }.id, "line"), End(ports, "a2")).world
    }

    @Test fun everyDeviceShowsItsQueues() {
        show(prepare = ::big)
        runBlocking { repeat(20) { game.second() } }
        openPoint()
        val d = world.devices.single().id
        scrollTap("provider_dive_$d"); shot("20-border")
        rule.onNodeWithTag("provider_stage_MEMORY").performScrollTo(); shot("21-memory")
        val mmu = world.blocks.first { it.type == BlockType.MMU }.id
        val ref = game.live.value!!.report.queues.getValue(mmu).maxByOrNull { it.value.use }!!.key
        scrollTap("provider_queue_$ref")
        rule.onNodeWithTag("provider_queue_chart").assertIsDisplayed(); shot("22-queue")
        scrollTap("provider_alpha_4")
        until { world.block(mmu)!!.setup.alpha == 4.0 }
        goBack(); rule.onNodeWithTag("provider_pipeline").assertIsDisplayed()
    }

    @Test fun aPacketIsLedThroughADevice() {
        show(prepare = ::rich)
        openPoint(); scrollTap("provider_dive_${world.devices.single().id}")
        tap("provider_walk"); shot("23-walk")
        rule.onNodeWithTag("provider_walk_next").performScrollTo()
        var n = 0
        while (isThere("provider_walk_next")) { scrollTap("provider_walk_next"); if (++n == 2) shot("24-walk-on"); if (n > 30) error("the packet does not come out") }
        assertTrue(n >= 4)
    }

    @Test fun aBlockIsPutIntoAStep() {
        show(prepare = ::rich)
        openPoint(); scrollTap("provider_dive_${world.devices.single().id}")
        scrollTap("provider_add_SEARCH"); shot("25-offers"); scrollTap("provider_build_MAC")
        until { world.blocks.any { it.type == BlockType.MAC } }
        shot("26-switch")
        scrollTap("provider_block_MAC"); rule.onNodeWithTag("provider_upgrade").performScrollTo().assertIsDisplayed()
    }

    @Test fun aFlatShowsItsPortAndThePortItsFlat() {
        show(prepare = ::rich)
        openPoint()
        val people = world.blocks.first { it.type == BlockType.SUBSCRIBERS }
        val home = Plan(world, world.places.first(), false).home(people, 3)!!
        rule.onNodeWithTag("provider_homes").performScrollTo().performTouchInput { val k = width / Plan(world, world.places.first(), false).width; click(Offset(home.at.cx * k, home.at.cy * k)) }
        rule.waitForIdle()
        rule.onNodeWithTag("provider_way").assertExists(); shot("30-flat")
        scrollTap("provider_show_rack"); shot("31-port")
        scrollTap("provider_show_object"); rule.onNodeWithTag("provider_way").assertExists()
        scrollTap("provider_about_people"); scrollTap("provider_flow_VIDEO_VIDEO")
        rule.onNodeWithTag("provider_step_0").performScrollTo().assertIsDisplayed(); shot("32-trace")
    }

    /** Homes without a port cost money: the line says it, and its button leads to ways out with their prices. */
    @Test fun theMostExpensiveTroubleIsShownWithWaysOut() {
        show(prepare = { w -> rich(w).let { r -> Provider.setPorts(r, r.wires.first { it.ports.size > 1 }.id, 4).world } })
        until { Trouble.all(game.live.value!!).any { it.waiting > 0 } }
        rule.onNodeWithTag("provider_trouble").assertIsDisplayed(); shot("33-trouble")
        tap("provider_trouble_show"); shot("34-ways-out")
        scrollTap("provider_fix_CONNECT")
        until { Trouble.all(game.live.value!!).none { it.waiting > 0 } }
    }

    @Test fun threeSections() {
        show(hasAi = true, prepare = ::rich)
        tap("provider_tasks"); shot("40-tasks")
        rule.onNodeWithTag("provider_wish").performScrollTo().performTextInput("музей")
        rule.onNodeWithTag("provider_ask_ai").performScrollTo().performClick()
        assertEquals("музей", asked)
        tap("provider_growth"); shot("41-growth")
        tap("provider_money"); rule.onNodeWithTag("provider_panel").assertIsDisplayed(); shot("42-money"); goBack()
        tap("provider_net"); rule.onNodeWithTag("provider_canvas").assertIsDisplayed()
    }

    @Test fun aSecondPointOpensFromTheMapAndIsJoined() {
        show(prepare = ::rich)
        tap("provider_build"); shot("43-build"); scrollTap("provider_open_${PlaceKind.DISTRICT.name}")
        until { world.places.size == 2 }
        tap("provider_fit")
        world.places.forEach { p -> Board(world).spots.getValue(Board.spotOf(p.id)).let { tapAt(it.x, it.y) } }
        shot("44-link")
        rule.onNodeWithTag("provider_link_LEASED").performClick()
        until { world.wires.any { it.link == Link.LEASED } }
        shot("45-backbone")
        assertEquals(2, world.blocks.count { it.type == BlockType.TRUNK })
    }

    @Test fun theSiteOfAClientOpensItself() {
        show { rich(it).let { w -> Provider.offer(w, com.warfarellen.netops.arena.engine.provider.Order(0, site = Orders.sites[0], money = 100.0, points = 10.0)) } }
        tap("provider_tasks"); scrollTap("provider_take_${world.orders.last().id}")
        until { world.places.any { it.kind == PlaceKind.CLIENT } }
        rule.onNodeWithTag("provider_point").assertIsDisplayed(); shot("46-site")
    }

    @Test fun sessionsAreSetInTheProcessor() {
        show(prepare = ::big)
        tap("provider_fit"); shot("47-big-city")
        openPoint(); shot("48-big-point")
        scrollTap("provider_dive_${world.devices.single().id}"); scrollTap("provider_block_BGP"); shot("49-bgp")
        val metro = world.blocks.first { it.peer == Peer.METRO }.id
        scrollTap("provider_announce_${metro}_ALL")
        until { world.blocks.first { it.type == BlockType.BGP }.setup.sessions[metro]?.announce == com.warfarellen.netops.arena.engine.provider.Session.Announce.ALL }
    }

    @Test fun aDeviceGoesToTheCatalogueAndBack() {
        show(prepare = ::rich)
        openPoint(); scrollTap("provider_device_title_${world.devices.single().id}"); shot("50-device-panel"); scrollTap("provider_to_catalogue")
        until { world.blueprints.size == 1 }
        tap("provider_panel_close"); scrollTap("provider_add_device"); scrollTap("provider_stamp_0")
        until { world.devices.size == 2 }
        shot("51-two-devices")
    }

    @Test @Config(qualifiers = "ru-w850dp-h392dp-xhdpi")
    fun landscape() {
        show(prepare = ::rich)
        shot("52-landscape"); openPoint(); scrollTap("provider_device_title_${world.devices.single().id}"); shot("53-landscape-point")
        rule.onNodeWithTag("provider_panel").assertIsDisplayed()
    }

    /** A task of the stand is solved with one hint; the own network waits. */
    @Test fun aTaskOfTheStandIsSolvedByTaps() {
        show(prepare = ::rich)
        val own = world
        tap("provider_tasks"); scrollTap("provider_lesson_2")
        until { game.live.value!!.practice?.number == 2 }
        shot("60-lesson")
        val mmu = world.blocks.first { it.type == BlockType.MMU }.id
        repeat(25) { runBlocking { game.second() } }
        val worst = game.live.value!!.report.queues.getValue(mmu).maxByOrNull { it.value.missing }!!
        assertTrue("a full queue must not look healthy", worst.value.missing > 0.1)
        tap("provider_practice_fold"); scrollTap("provider_queue_${worst.key}"); shot("64-full-queue"); goBack(); tap("provider_practice_fold")
        scrollTap("provider_practice_path"); shot("61-path"); goBack()
        scrollTap("provider_practice_hint"); until { game.live.value!!.practice!!.hints == 1 }
        tap("provider_practice_fold"); shot("62-hint")
        scrollTap("provider_add_SEARCH"); scrollTap("provider_build_MAC")
        until { game.live.value!!.practice!!.isDone }
        shot("63-done")
        goBack()
        until { game.live.value!!.practice == null }
        assertEquals(own.blocks, world.blocks)
        assertEquals(setOf(2), world.lessons)
    }

    @Test fun everyObjectIsDrawn() {
        show { w -> listOf(PlaceKind.DISTRICT, PlaceKind.DATACENTER).fold(rich(w)) { now, k -> Provider.openPlace(now, k, k.name, 0f, 300f * k.ordinal).world } }
        world.places.drop(1).forEach { p -> openPoint(p.id); shot("70-${p.kind}"); goBack() }
    }

    @Test @Config(sdk = [33], qualifiers = "en-w392dp-h850dp-xhdpi")
    fun english() {
        show(hasAi = true, prepare = ::rich)
        tap("provider_growth"); shot("71-english"); tap("provider_net"); openPoint(); shot("72-english")
    }
}
