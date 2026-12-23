package com.warfarellen.netops.arena.career

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.CareerStatus
import com.warfarellen.netops.arena.engine.career.Happening
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Pace
import com.warfarellen.netops.arena.engine.career.PauseReason
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CareerGameTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, NetOpsDatabase::class.java).build()
    private val day = 24 * CareerState.HOUR

    // 10:00 UTC of some day.
    private var clock = 20_000 * day + 10 * CareerState.HOUR
    private var alarm: Long? = null
    private val told = mutableListOf<Happening>()
    private val awards = mutableListOf<Triple<Int, Int, Int>>()

    private fun game() = CareerGame(
        db.netOpsDao(), now = { clock }, zone = { 0 }, schedule = { alarm = it }, notify = { _, h -> told += h },
        award = { chapter, solved, total -> awards += Triple(chapter, solved, total) }
    )

    @After fun close() = db.close()

    private suspend fun CareerGame.state() = saved.first().state!!

    @Test
    fun alarmsAloneBringEventsAndTheConsequencesOfIgnoring() = runBlocking {
        game().start(Pace.NORMAL, 9, 21)
        assertEquals("the first event comes at once", 1, game().state().open.size)
        assertTrue("nothing to tell about: it was handed over on start only", told.count { it.kind == Happening.Kind.ARRIVED } == 1)
        repeat(60) {
            clock = alarm ?: return@repeat
            // Every alarm finds a new process.
            game().refresh()
        }
        val s = game().state()
        assertTrue(told.any { it.kind == Happening.Kind.EXPIRED })
        assertTrue(s.log.any { it.kind == LogEntry.Kind.IGNORED })
        assertEquals("the game waits for a player who has gone", PauseReason.AWAY, s.paused)
        assertNull("and sets no more alarms", alarm)
    }

    @Test
    fun alarmsFallIntoWorkingHours() = runBlocking {
        val g = game()
        g.start(Pace.FLOOD, 9, 21)
        repeat(80) {
            val at = alarm ?: return@repeat
            assertTrue(at > clock)
            assertTrue("${(at % day) / CareerState.HOUR}", at % day in 9 * CareerState.HOUR..21 * CareerState.HOUR)
            clock = at
            g.refresh(isSeen = true)
            g.state().open.firstOrNull()?.let { o -> g.decide(o.uid, 0) }
        }
    }

    @Test
    fun aDecisionIsSavedOnceAndTheGameCanBeFinished() = runBlocking {
        val g = game()
        g.start(Pace.NORMAL, 9, 21)
        val first = g.state().open.first()
        val entry = g.decide(first.uid, 0)
        assertNotNull(entry)
        assertEquals(entry, game().state().entry(entry!!.id))
        assertNull("the event has gone", g.decide(first.uid, 0))
        repeat(400) {
            val s = g.state()
            if (s.status != CareerStatus.PLAYING) return@repeat
            clock += 20 * 60_000
            g.skip()
            val open = g.state().open.firstOrNull() ?: return@repeat
            val event = g.engine.event(g.state(), open)!!
            val best = event.choices.indices.filter { g.engine.block(g.state(), event.choices[it]) == null }.first()
            g.decide(open.uid, best)
        }
        val save = g.saved.first()
        assertTrue("${save.state!!.status}", save.state!!.status != CareerStatus.PLAYING)
        assertEquals(setOf(save.state!!.status), save.endings)
        assertEquals((1 until save.bestChapter + if (save.state!!.status == CareerStatus.WON) 1 else 0).toList(), awards.map { it.first })
        assertTrue(awards.all { it.second in 1..it.third })
        g.leave()
        assertNull(g.saved.first().state)
        assertEquals("the record stays", save.endings, g.saved.first().endings)
    }

    @Test
    fun simultaneousCallsDoNotLoseADecision() = runBlocking {
        val g = game()
        g.start(Pace.NORMAL, 9, 21)
        val uid = g.state().open.first().uid
        val results = (List(5) { async { g.refresh(isSeen = true); null } } + List(5) { async { g.decide(uid, 0) } }).awaitAll()
        assertEquals(1, results.count { it != null })
        assertEquals(1, g.state().log.count { it.kind == LogEntry.Kind.DECISION })
    }

    @Test
    fun openingTheScreenWritesNothingWhileNothingHappens() = runBlocking {
        val g = game()
        g.start(Pace.CALM, 9, 21)
        val before = db.netOpsDao().getCareer()
        clock += 60_000
        g.refresh(isSeen = true)
        assertEquals(before, db.netOpsDao().getCareer())
    }

    @Test
    fun receiverSetsAnAlarmAndNotificationsLeadToTheEvent() {
        CareerReceiver.schedule(context, clock)
        val alarms = shadowOf(context.getSystemService(Context.ALARM_SERVICE) as AlarmManager)
        assertEquals(clock, alarms.nextScheduledAlarm!!.triggerAtTime)
        CareerReceiver.schedule(context, null)
        assertNull(alarms.nextScheduledAlarm)

        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val engine = com.warfarellen.netops.arena.engine.career.CareerEngine()
        val state = engine.start(1, clock, Pace.NORMAL)
        CareerNotifications(context).show(state, listOf(
            Happening(Happening.Kind.ARRIVED, "Петля", "Сеть встала", 7, isUrgent = true),
            Happening(Happening.Kind.ARRIVED, "Wi-Fi", "Медленно", 8),
            Happening(Happening.Kind.EXPIRED, "Wi-Fi", "Пошли к директору", 8)
        ))
        val shown = shadowOf(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).allNotifications
        assertEquals("one for each event", 2, shown.size)
        val intent: Intent = shadowOf(shown.first { it.channelId == "career_urgent" }.contentIntent).savedIntent
        assertEquals(7, intent.getIntExtra("career_event", 0))
        assertEquals(CareerNotifications.OPEN, intent.getStringExtra("work_id"))
    }
}
