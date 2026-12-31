package com.move2wake.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.move2wake.app.AlarmScheduler
import com.move2wake.app.data.AppDatabase

/** Restores the wake-up alarm and reminders after a reboot, app update or clock change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val handled = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
        if (intent.action !in handled) return

        val alarm = AppDatabase.get(context).getAlarm()
        if (alarm.enabled) AlarmScheduler.schedule(context, alarm.hour, alarm.minute)
        ReminderScheduler.rescheduleAll(context)
    }
}
