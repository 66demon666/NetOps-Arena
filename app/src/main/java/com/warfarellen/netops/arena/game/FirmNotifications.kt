package com.warfarellen.netops.arena.game

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.warfarellen.netops.arena.MainActivity
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.game.conductor.Game
import com.warfarellen.netops.arena.game.conductor.News
import com.warfarellen.netops.arena.ui.game.Words
import com.warfarellen.netops.arena.work.AiWorkNotifications

/** What happens in the company as notifications. Urgent ones have their own channel, so that they can be set apart. */
class FirmNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun show(g: Game, news: List<News>) {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(EVENTS, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName(context.getString(R.string.game_channel_events)).build(),
                NotificationChannelCompat.Builder(URGENT, NotificationManagerCompat.IMPORTANCE_HIGH).setName(context.getString(R.string.game_channel_urgent)).build()
            )
        )
        // An event that came and went while the phone slept is not news any more.
        news.filter { it.kind == News.Kind.INCIDENT && g.events.open.any { o -> o.id == it.ref } }.forEach { n -> Words.of(g, n)?.let { (title, text) -> post("$TAG${n.ref}", title, text, n.isUrgent, event = n.ref) } }
        // Of everything else one line of a kind is enough, and silently when nothing has to be done about it.
        news.filter { it.kind != News.Kind.INCIDENT && it.kind !in QUIET }.groupBy { it.kind }.values.map { it.last() }.forEach { n -> Words.of(g, n)?.let { (title, text) -> post("$TAG:${n.kind}", title, text, n.isUrgent && n.kind != News.Kind.WON, isSilent = !n.isUrgent && n.kind !in LOUD) } }
    }

    /** The game is in front of the player: everything in the shade is already on the screen. */
    fun clear() = manager.activeNotifications.filter { it.id == ID && it.tag.orEmpty().startsWith(TAG) }.forEach { manager.cancel(it.tag, ID) }

    private fun post(tag: String, title: String, text: String, isUrgent: Boolean = false, isSilent: Boolean = false, event: Int? = null) {
        if (!AiWorkNotifications(context).canPost) return
        val open = PendingIntent.getActivity(
            context, tag.hashCode(),
            Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_WORK_ID, OPEN).putExtra(MainActivity.EXTRA_GAME_EVENT, event ?: 0),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val note = NotificationCompat.Builder(context, if (isUrgent) URGENT else EVENTS)
            .setSmallIcon(R.drawable.ic_stat_career)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setSubText(context.getString(R.string.game_title))
            .setSilent(isSilent).setAutoCancel(true).setContentIntent(open).build()
        try {
            manager.notify(tag, ID, note)
        } catch (_: SecurityException) {
            // The permission was taken away in between; the event waits in the game.
        }
    }

    companion object {
        /** Asks the app to open the game, in place of the id of a background work. */
        const val OPEN = "game"
        private const val TAG = "game"
        private const val ID = 3
        private const val EVENTS = "career_events"
        private const val URGENT = "career_urgent"
        private val QUIET = setOf(News.Kind.STEP, News.Kind.ROUTE_ADDED, News.Kind.BUILT, News.Kind.RIVAL)
        private val LOUD = setOf(News.Kind.WON, News.Kind.TECH, News.Kind.FIRST)
    }
}
