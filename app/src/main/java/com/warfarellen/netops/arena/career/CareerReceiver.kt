package com.warfarellen.netops.arena.career

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Wakes the career game when something is due, and after a restart or a change of the clock. */
class CareerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                CareerGame.shared(context).refresh()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** Sets the only alarm of the game. It may come some minutes late in a sleeping phone: exact alarms need a special permission. */
        fun schedule(context: Context, wall: Long?) {
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = PendingIntent.getBroadcast(
                context, 0, Intent(context, CareerReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            if (wall == null) alarms.cancel(intent) else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, wall, intent)
        }
    }
}
