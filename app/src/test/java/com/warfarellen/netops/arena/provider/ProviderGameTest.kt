package com.warfarellen.netops.arena.provider

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.provider.BlockType
import com.warfarellen.netops.arena.engine.provider.End
import com.warfarellen.netops.arena.engine.provider.Problem
import com.warfarellen.netops.arena.engine.provider.Provider
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.ui.provider.doStep
import com.warfarellen.netops.arena.ui.provider.firstStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru")
class ProviderGameTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, NetOpsDatabase::class.java).allowMainThreadQueries().build()
    private var clock = 1_800_000_000_000L
    private fun game() = ProviderGame(db.netOpsDao(), { clock }, work = Dispatchers.Unconfined)

    @Before fun texts() = AppText.init(context)
    @After fun close() = db.close()

    /** Does what the guide asks for until it has nothing more to say. */
    private suspend fun ProviderGame.follow(): Int {
        var n = 0
        while (true) {
            val w = live.value!!.world
            val step = firstStep(w)?.takeIf { !it.isDone } ?: return n
            val t = edit { doStep(it, step) }
            assertNull("step $n", t!!.problem)
            if (++n > 40) error("the guide does not end")
        }
    }

    @Test fun theGuideLeadsToAnIncome() = runBlocking {
        val game = game()
        game.open()
        assertEquals(4, game.follow())
        assertTrue("net ${game.live.value!!.money.net}", game.live.value!!.money.net > 0)
    }

    @Test fun theNetworkIsSavedAndEarnsWhileClosed() = runBlocking {
        val first = game()
        first.open(); first.follow()
        val world = first.live.value!!.world
        clock += 3600_000
        val second = game()
        second.open()
        val now = second.live.value!!.world
        assertEquals(world.blocks, now.blocks)
        assertEquals(world.wires, now.wires)
        assertTrue(now.money > world.money)
        assertEquals(now.money - world.money, second.away.value!!.money, 1.0)
    }

    @Test fun undoReturnsTheBlockAndTheMoney() = runBlocking {
        val game = game()
        game.open()
        game.edit { com.warfarellen.netops.arena.engine.provider.Turn(it.copy(money = 1e5)) }
        val before = game.live.value!!.world
        val p = before.places.first()
        game.edit { Provider.addDevice(it, p.id, com.warfarellen.netops.arena.engine.provider.Chassis.SMALL) }
        val first = game.live.value!!.world
        game.edit { Provider.upgrade(it, it.blocks.first { b -> b.type == BlockType.MMU }.id) }
        val after = game.live.value!!.world
        assertTrue(after.money < before.money)
        game.undo()
        assertEquals(first.blocks, game.live.value!!.world.blocks)
        assertEquals(first.money, game.live.value!!.world.money, 0.001)
        game.redo()
        assertEquals(after.blocks, game.live.value!!.world.blocks)
    }

    @Test fun aRefusedChangeKeepsTheNetwork() = runBlocking {
        val game = game()
        game.open()
        val w = game.live.value!!.world
        val line = w.blocks.first { it.type == BlockType.SUBSCRIBERS }
        val t = game.edit { Provider.join(it, End(line.id, "line"), End(line.id, "line")) }
        assertNotNull(t!!.problem)
        assertTrue(t.problem is Problem)
        assertEquals(w, game.live.value!!.world)
    }

    @Test fun anOldGameIsKeptAsideAndANewOneBegins() = runBlocking {
        val old = javaClass.classLoader!!.getResource("old-save.json")!!.readText()
        db.netOpsDao().saveProvider(com.warfarellen.netops.arena.data.local.ProviderGameEntity(stateJson = old, updatedAtMillis = clock))
        val game = game()
        game.open()
        assertEquals(0, game.live.value!!.world.devices.size)
        assertEquals(1, game.live.value!!.world.places.size)
        db.query("SELECT stateJson FROM provider_games WHERE id = 2", null).use { c -> assertTrue(c.moveToFirst()); assertEquals(old, c.getString(0)) }
        assertTrue(!com.warfarellen.netops.arena.engine.provider.WorldCodec.isOld(db.netOpsDao().getProvider()!!.stateJson))
    }

    @Test fun aResetBeginsAnew() = runBlocking {
        val game = game()
        game.open(); game.follow()
        db.netOpsDao().clearProvider()
        game.open()
        assertTrue(game.live.value!!.world.wires.isEmpty())
        assertEquals(false, game.live.value!!.canUndo)
    }

    /** A hint costs points, the shown solution leaves none, and solving it later still brings them. */
    @Test fun hintsMakeATaskCheaper() = runBlocking {
        val game = game()
        game.open()
        val own = game.live.value!!.world
        game.openLesson(2)
        val p = game.live.value!!.practice!!
        game.hint(); game.hint()
        assertEquals(p.lesson.points / 2, game.live.value!!.practice!!.worth)
        game.hint()
        assertTrue(game.live.value!!.practice!!.isDone)
        assertEquals(0, game.live.value!!.practice!!.got)
        assertTrue(game.passed().isEmpty())
        game.openLesson(2)
        game.edit { Provider.build(it, BlockType.MAC, p.lesson.device(it)) }
        assertEquals(p.lesson.points, game.live.value!!.practice!!.got)
        game.closeLesson()
        assertEquals(setOf(2), game.live.value!!.world.lessons)
        assertEquals(own.points + p.lesson.points, game.live.value!!.world.points, 0.001)
        assertEquals(own.blocks, game.live.value!!.world.blocks)
    }
}
