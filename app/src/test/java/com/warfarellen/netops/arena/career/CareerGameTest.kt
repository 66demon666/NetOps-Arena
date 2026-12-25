package com.warfarellen.netops.arena.career

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.warfarellen.netops.arena.data.ai.AiConfig
import com.warfarellen.netops.arena.data.ai.AiModel
import com.warfarellen.netops.arena.data.ai.AiModels
import com.warfarellen.netops.arena.data.ai.CareerAi
import com.warfarellen.netops.arena.data.local.NetOpsDatabase
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.CareerStatus
import com.warfarellen.netops.arena.engine.career.Happening
import com.warfarellen.netops.arena.engine.career.LogEntry
import com.warfarellen.netops.arena.engine.career.Incident
import com.warfarellen.netops.arena.ui.text.AppText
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
        game().start()
        assertEquals("the first event comes at once", 1, game().state().open.size)
        assertTrue("nothing to tell about: it was handed over on start only", told.count { it.kind == Happening.Kind.ARRIVED } == 1)
        repeat(300) {
            clock = alarm ?: return@repeat
            // Every alarm finds a new process.
            game().refresh()
        }
        val s = game().state()
        assertTrue(told.any { it.kind == Happening.Kind.EXPIRED })
        assertTrue(s.log.any { it.kind == LogEntry.Kind.IGNORED })
        assertTrue("nobody waits for a player who has gone", s.isLost)
        assertNull("and there are no more alarms", alarm)
    }

    private val written = """{"acts":[{"do":"city.trust-3","why":"Директор ждал звонка."}],"event":{"because":0,"title":"Кофе на сервере","text":"Стажёр пролил кофе на стойку.","from":"self","choices":[{"text":"Протереть","hours":1,"effects":["city.trust+3"],"result":"Высохло."},{"text":"Ничего","effects":["city.trust-4"],"result":"Пахнет."}],"ignored":{"effects":["city.trust-8"],"result":"Задымилось."}}}"""

    /** A game whose incidents are asked from a model, and the service that writes them. */
    private fun withModel(answer: () -> Result<String>): Pair<CareerGame, CareerWriter> {
        AppText.init(context)
        val config = AiModel("m", apiKey = "k").let { AiConfig().with(it).copy(models = AiModels().save(it)) }
        val game = CareerGame(db.netOpsDao(), now = { clock }, zone = { 0 }, schedule = { alarm = it }, notify = { _, h -> told += h }, hasAi = { true }, askAi = { asked++ })
        return game to CareerWriter(game, CareerAi { _, _, _, _ -> answer() }, { config }, { clock })
    }
    private var asked = 0

    @Test
    fun theBackgroundServiceWritesTheIncidentAndTellsAboutIt() = runBlocking {
        var requests = 0
        val (g, writer) = withModel { requests++; Result.success(written) }
        g.start(aiShare = 100)
        assertTrue("the service is called, nothing has happened yet", asked > 0 && told.isEmpty() && g.state().open.isEmpty())
        List(3) { async { writer.write() } }.awaitAll()
        assertEquals("one incident is paid for once", 1, requests)
        val s = g.state()
        assertEquals("Кофе на сервере", told.single { it.kind == Happening.Kind.ARRIVED }.title)
        assertEquals(Incident.Source.AI, s.incidents.single().source)
        assertEquals(clock, s.incidents.single().wall)
        writer.write()
        assertEquals("nothing is due, nothing is asked", 1, requests)
    }

    @Test
    fun aFailedModelLeavesATraceAndTheBaseTakesOver() = runBlocking {
        val (g, writer) = withModel { Result.failure(java.io.IOException("secret details")) }
        g.start(aiShare = 100)
        writer.write()
        val i = g.state().incidents.single()
        assertTrue(i.isInstead && i.error.isNotBlank() && "secret" !in i.error)
        assertEquals(1, g.state().open.size)
    }

    @Test
    fun aModelThatNeverAnswersIsNotWaitedFor() = runBlocking {
        val (g, _) = withModel { error("not called") }
        g.start(aiShare = 100)
        clock = alarm!!
        g.refresh()
        assertEquals(1, g.state().open.size)
        assertTrue(g.state().incidents.single().isInstead)
    }

    @Test
    fun aDecisionIsSavedOnceAndTheGameCanBeFinished() = runBlocking {
        val g = game()
        g.start()
        val first = g.state().open.first()
        val entry = g.decide(first.uid, 0)
        assertNotNull(entry)
        assertEquals(entry, game().state().entry(entry!!.id))
        assertNull("the event has gone", g.decide(first.uid, 0))
        repeat(1500) {
            val s = g.state()
            if (s.status != CareerStatus.PLAYING) return@repeat
            clock = alarm!!
            g.refresh()
            val open = g.state().open.firstOrNull() ?: return@repeat
            val event = g.engine.event(g.state(), open)!!
            // Neither hours nor strength are left: the event waits for the morning or goes unanswered.
            val best = event.choices.indices.firstOrNull { g.engine.block(g.state(), event.choices[it]) == null } ?: return@repeat
            g.decide(open.uid, best)
        }
        val save = g.saved.first()
        assertTrue("${save.state!!.status}", save.state!!.status != CareerStatus.PLAYING)
        assertEquals(setOf(save.state!!.status), save.endings)
        assertEquals((0 until save.bestChapter + if (save.state!!.status == CareerStatus.WON) 1 else 0).toList(), awards.map { it.first })
        assertTrue(awards.all { it.second in 1..it.third })
        g.leave()
        assertNull(g.saved.first().state)
        assertEquals("the record stays", save.endings, g.saved.first().endings)
    }

    @Test
    fun simultaneousCallsDoNotLoseADecision() = runBlocking {
        val g = game()
        g.start()
        val uid = g.state().open.first().uid
        val results = (List(5) { async { g.refresh(); null } } + List(5) { async { g.decide(uid, 0) } }).awaitAll()
        assertEquals(1, results.count { it != null })
        assertEquals(1, g.state().log.count { it.kind == LogEntry.Kind.DECISION })
    }

    @Test
    fun openingTheScreenWritesNothingWhileNothingHappens() = runBlocking {
        val g = game()
        g.start()
        val before = db.netOpsDao().getCareer()
        clock += 60_000
        g.refresh()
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
        val state = engine.start(1, clock)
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
