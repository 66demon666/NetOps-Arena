package com.warfarellen.netops.arena.career

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.warfarellen.netops.arena.MainActivity
import com.warfarellen.netops.arena.R
import com.warfarellen.netops.arena.engine.career.CareerState
import com.warfarellen.netops.arena.engine.career.Happening
import com.warfarellen.netops.arena.work.AiWorkNotifications

/** Events of the career game as notifications. Urgent ones have their own channel, so that they can be set apart. */
class CareerNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun show(state: CareerState, happenings: List<Happening>) {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(EVENTS, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName(context.getString(R.string.career_channel_events)).build(),
                NotificationChannelCompat.Builder(URGENT, NotificationManagerCompat.IMPORTANCE_HIGH).setName(context.getString(R.string.career_channel_urgent)).build()
            )
        )
        happenings.filter { it.kind == Happening.Kind.ARRIVED || it.kind == Happening.Kind.EXPIRED }
            // An event that came and went while the phone slept is told once, by its end.
            .groupBy { it.uid }.values.map { it.last() }
            .forEach { h ->
                val isLost = h.kind == Happening.Kind.EXPIRED
                post(
                    "$TAG${h.uid}", if (isLost) context.getString(R.string.career_note_expired, h.title) else h.title, h.text,
                    isUrgent = h.isUrgent && !isLost, uid = h.uid.takeIf { !isLost }
                )
            }
        happenings.filter { it.kind == Happening.Kind.DELIVERED }.forEach { post("$TAG${it.uid}", context.getString(R.string.career_note_delivered_title), context.getString(R.string.career_note_delivered_text, it.title)) }
        // Work comes often: one line for all of it, and silently.
        happenings.filter { it.kind == Happening.Kind.OFFER }.lastOrNull()?.let { post("$TAG:offer", context.getString(R.string.career_note_offer_title), it.title, isSilent = true) }
        happenings.filter { it.kind == Happening.Kind.JOB_LOST }.forEach { post("$TAG${it.uid}", context.getString(R.string.career_job_lost), it.title) }
        happenings.filter { it.kind == Happening.Kind.JOB_DONE }.lastOrNull()?.let { post("$TAG:offer", context.getString(R.string.career_note_job_done, it.text), it.title, isSilent = true) }
        when {
            happenings.any { it.kind == Happening.Kind.OVER } -> post(TAG, context.getString(R.string.career_note_over), context.getString(R.string.career_note_over_text))
            happenings.any { it.kind == Happening.Kind.CHAPTER } -> post(TAG, context.getString(R.string.career_note_chapter), context.getString(R.string.career_note_chapter_text))
            happenings.any { it.kind == Happening.Kind.DAY } ->
                post(TAG, context.getString(R.string.career_day_title, state.day - 1), if (state.idleDays > 0) context.getString(R.string.career_note_idle_text, state.idleDays) else context.getString(R.string.career_note_day_text, state.money), isSilent = state.idleDays == 0)
        }
    }

    /** The game is in front of the player: everything in the shade is already on the screen. */
    fun clear(state: CareerState) {
        manager.cancel(TAG, ID)
        manager.cancel("$TAG:offer", ID)
        (state.open.map { it.uid } + (1 until state.nextId).toList().takeLast(CLEARED)).toSet().forEach { manager.cancel("$TAG$it", ID) }
    }

    private fun post(tag: String, title: String, text: String, isUrgent: Boolean = false, isSilent: Boolean = false, uid: Int? = null) {
        if (!AiWorkNotifications(context).canPost) return
        val open = PendingIntent.getActivity(
            context, tag.hashCode(),
            Intent(context, MainActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_WORK_ID, OPEN).putExtra(MainActivity.EXTRA_CAREER_EVENT, uid ?: 0),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val note = NotificationCompat.Builder(context, if (isUrgent) URGENT else EVENTS)
            .setSmallIcon(R.drawable.ic_stat_career)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setSubText(context.getString(R.string.career_title))
            .setSilent(isSilent).setAutoCancel(true).setContentIntent(open).build()
        try {
            manager.notify(tag, ID, note)
        } catch (_: SecurityException) {
            // The permission was taken away in between; the event waits in the game.
        }
    }

    companion object {
        /** Asks the app to open the game, in place of the id of a background work. */
        const val OPEN = "career"
        private const val TAG = "career"
        private const val ID = 3
        private const val CLEARED = 30
        private const val EVENTS = "career_events"
        private const val URGENT = "career_urgent"
    }
}
