package com.warfarellen.netops.arena.work

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.warfarellen.netops.arena.MainActivity
import com.warfarellen.netops.arena.R

/** Notifications of AI generation: one with the progress while anything runs, one for each result made in the background. */
class AiWorkNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    val canPost: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun createChannels() = manager.createNotificationChannelsCompat(
        listOf(
            NotificationChannelCompat.Builder(PROGRESS, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(context.getString(R.string.work_channel_progress)).setShowBadge(false).build(),
            NotificationChannelCompat.Builder(DONE, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(context.getString(R.string.work_channel_done)).build()
        )
    )

    fun progress(running: List<AiWorkItem>): Notification {
        val first = running.firstOrNull()
        val more = running.size - 1
        val builder = NotificationCompat.Builder(context, PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_ai_work)
            .setContentTitle(first?.title ?: context.getString(R.string.work_running))
            .setContentText(first?.message)
            .setSubText(if (more > 0) context.getString(R.string.work_more, more) else null)
            .setProgress(first?.total ?: 0, first?.done ?: 0, (first?.total ?: 0) == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setContentIntent(openApp(null))
        if (first != null) {
            val stop = PendingIntent.getService(
                context, 0, Intent(context, AiWorkService::class.java).setAction(AiWorkService.ACTION_STOP), FLAGS
            )
            builder.addAction(0, context.getString(if (more > 0) R.string.work_stop_all else R.string.work_stop), stop)
        }
        return builder.build()
    }

    fun updateProgress(running: List<AiWorkItem>) = post(null, PROGRESS_ID, progress(running))

    fun showDone(item: AiWorkItem) = post(
        item.id, DONE_ID,
        NotificationCompat.Builder(context, DONE)
            .setSmallIcon(R.drawable.ic_stat_ai_work)
            .setContentTitle(context.getString(if (item.state == AiWorkState.FAILED) R.string.work_done_failed else R.string.work_done_ready, item.title))
            .setContentText(item.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
            .setAutoCancel(true)
            .setContentIntent(openApp(item.id))
            .build()
    )

    fun clearDone(items: List<AiWorkItem>) = items.forEach { manager.cancel(it.id, DONE_ID) }

    private fun post(tag: String?, id: Int, notification: Notification) {
        if (!canPost) return
        try {
            manager.notify(tag, id, notification)
        } catch (_: SecurityException) {
            // The permission was taken away in between; the progress is still visible in the app.
        }
    }

    private fun openApp(itemId: String?): PendingIntent = PendingIntent.getActivity(
        context, itemId.hashCode(),
        Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(MainActivity.EXTRA_WORK_ID, itemId),
        FLAGS
    )

    companion object {
        const val PROGRESS_ID = 1
        private const val DONE_ID = 2
        private const val PROGRESS = "ai_work_progress"
        private const val DONE = "ai_work_done"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
