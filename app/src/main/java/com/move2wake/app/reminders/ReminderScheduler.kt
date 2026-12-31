package com.move2wake.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.move2wake.app.data.AppDatabase
import com.move2wake.app.data.ClassSchedule
import com.move2wake.app.data.PlannerItem
import com.move2wake.app.data.ScheduleMath

/** Schedules the "starts in 15 minutes" notifications with AlarmManager. */
object ReminderScheduler {
    const val KIND_CLASS = "class"
    const val KIND_ITEM = "item"
    const val EXTRA_KIND = "kind"
    const val EXTRA_ID = "id"
    const val EXTRA_START = "start"

    fun schedule(context: Context, item: ClassSchedule) {
        if (!item.remind) {
            cancel(context, KIND_CLASS, item.id)
            return
        }
        val now = System.currentTimeMillis()
        val start = ScheduleMath.nextClassStart(
            item.dayOfWeek, item.startMinutes, now, item.lastNotified
        )
        set(context, KIND_CLASS, item.id, start, ScheduleMath.reminderTime(start, now))
    }

    fun schedule(context: Context, item: PlannerItem) {
        val now = System.currentTimeMillis()
        val finished = item.done || item.dateTime <= now || item.dateTime == item.lastNotified
        if (!item.remind || finished) {
            cancel(context, KIND_ITEM, item.id)
            return
        }
        set(context, KIND_ITEM, item.id, item.dateTime, ScheduleMath.reminderTime(item.dateTime, now))
    }

    /** Android drops alarms on reboot, so they are rebuilt from the database. */
    fun rescheduleAll(context: Context) {
        val db = AppDatabase.get(context)
        db.getClasses().forEach { schedule(context, it) }
        db.getAllItems().forEach { schedule(context, it) }
    }

    fun cancel(context: Context, kind: String, id: Long) {
        alarmManager(context).cancel(pendingIntent(context, kind, id, 0))
    }

    private fun set(context: Context, kind: String, id: Long, start: Long, triggerAt: Long) {
        val manager = alarmManager(context)
        val operation = pendingIntent(context, kind, id, start)
        val exactAllowed =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        if (exactAllowed) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, operation)
        }
    }

    private fun alarmManager(context: Context) =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun pendingIntent(context: Context, kind: String, id: Long, start: Long): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).apply {
            // The data URI makes each class/task/event a separate PendingIntent.
            data = Uri.parse("move2wake://reminder/$kind/$id")
            putExtra(EXTRA_KIND, kind)
            putExtra(EXTRA_ID, id)
            putExtra(EXTRA_START, start)
        }
        return PendingIntent.getBroadcast(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
