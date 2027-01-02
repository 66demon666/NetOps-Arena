package com.warfarellen.netops.arena.game

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.game.conductor.Advice
import com.warfarellen.netops.arena.game.conductor.Bench
import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.Look
import com.warfarellen.netops.arena.game.conductor.News
import com.warfarellen.netops.arena.game.conductor.Play
import com.warfarellen.netops.arena.game.conductor.Turn
import com.warfarellen.netops.arena.game.core.Clock
import com.warfarellen.netops.arena.game.learning.Exercise
import com.warfarellen.netops.arena.game.plant.Gear
import com.warfarellen.netops.arena.model.AppText
import com.warfarellen.netops.arena.model.Evidence
import com.warfarellen.netops.arena.model.Skill
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Presses "Solve" the way a player would until the network has nothing to complain about. */
internal suspend fun Firm.solveAll(wait: (Long) -> Unit, limit: Int = 60): Game {
    repeat(limit) {
        refresh()
        val g = live.value!!.game
        val fix = Look.of(g).troubles.firstOrNull()?.let { t -> Advice.fixes(g, t).firstOrNull { it.turn.isDone } }
        if (fix != null) play { fix.turn } else wait(Clock.HOUR)
        if (fix == null && g.economy.subscribers > 0) return live.value!!.game
    }
    return live.value!!.game
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FirmTest {
    private val context = ApplicationProvider.getApplicationContext<Context>().also(AppText::init)
    private val db = Room.inMemoryDatabaseBuilder(context, NetOpsDatabase::class.java).build()
    private var clock = 20_000 * Clock.DAY + 10 * Clock.HOUR
    private var alarm: Long? = null
    private val told = mutableListOf<News>()
    private val proofs = mutableListOf<Evidence>()
    private fun firm() = Firm(db.netOpsDao(), { clock }, { 0 }, { alarm = it }, { _, n -> told += n }, { proofs += it })

    @After fun close() = db.close()

    @Test fun aGameIsSavedAndGoesOnWhileItIsClosed() = runBlocking {
        val first = firm(); first.start(7)
        first.play { Play.agree(it, 2) }
        val before = first.live.value!!.game
        assertTrue("an alarm is set", alarm!! > clock)
        clock += 6 * Clock.HOUR
        val g = firm().refresh()!!
        assertEquals(before.economy.clients.map { it.building }, g.economy.clients.map { it.building })
        assertTrue("six hours have passed", g.time - before.time in 5 * Clock.HOUR..6 * Clock.HOUR)
    }

    @Test fun theSolveButtonAloneBringsTheFirstSubscribers() = runBlocking {
        val f = firm(); f.start(7)
        f.play { Play.agree(it, 2) }
        val g = f.solveAll({ clock += it })
        assertTrue("subscribers: ${g.economy.subscribers}", g.economy.subscribers > 0)
        assertTrue("the first one is news", told.any { it.kind == News.Kind.FIRST })
    }

    @Test fun aStepBackRestoresTheDrawingAndTheMoney() = runBlocking {
        val f = firm(); f.start(7)
        f.play { Play.agree(it, 2) }
        val shelf = f.live.value!!.game.plant.shelf.firstOrNull { it.gear == Gear.SWITCH }
        val room = f.live.value!!.game.plant.rooms.last().id
        assertNotNull("the game begins with a switch", shelf)
        f.play { Play.mount(it, shelf!!.id, room) }
        val device = f.live.value!!.game.scheme.devices.single().id
        val money = f.live.value!!.game.economy.money
        f.play { Play.apply(it, device) }
        assertTrue(f.live.value!!.game.scheme.inside(device).size > 2 && f.live.value!!.game.economy.money < money)
        f.undo()
        assertEquals(1, f.live.value!!.game.scheme.inside(device).size)
        assertEquals(money, f.live.value!!.game.economy.money, 0.5)
        f.redo()
        assertTrue(f.live.value!!.game.scheme.inside(device).size > 2)
    }

    @Test fun theBenchTeachesAndLeavesTheCompanyAlone() = runBlocking {
        val f = firm(); f.start(7)
        val before = f.live.value!!.game
        f.practise(Exercise.SWITCH)
        assertNotNull(f.live.value!!.practice)
        f.play { Turn(Bench.solved(Exercise.SWITCH)) }
        assertTrue(f.live.value!!.practice!!.isDone)
        f.closeBench()
        val after = f.live.value!!
        assertNull(after.practice)
        assertEquals(before.scheme, after.game.scheme)
        assertTrue(after.game.people.experience.values.sum() > before.people.experience.values.sum())
    }

    @Test fun aShownSolutionGivesNothing() = runBlocking {
        val f = firm(); f.start(7)
        val before = f.live.value!!.game.people.experience
        f.practise(Exercise.SWITCH)
        repeat(Firm.SOLUTION) { f.hint() }
        f.closeBench()
        assertEquals(before, f.live.value!!.game.people.experience)
    }

    @Test fun aProofOfAnotherModeTeachesOnce() = runBlocking {
        val e = Evidence("lie:1", Evidence.Mode.LIE, setOf(Skill.ROUTING), "a", "b", 2, clock)
        assertNull("there is no company yet", firm().gain(e))
        val f = firm(); f.start(7)
        assertNotNull(f.gain(e))
        assertNull(f.gain(e))
        assertNull("its own proofs do not count twice", f.gain(e.copy(id = "x", mode = Evidence.Mode.CAREER)))
    }
}
