package com.move2wake.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Calendar

/** Schedules the wake-up alarm (the one dismissed with jumping jacks). */
object AlarmScheduler {
    const val EXTRA_TEST = "test"
    private const val DAILY_REQUEST = 100
    private const val TEST_REQUEST = 101

    /** Returns the time the alarm was set for. */
    fun schedule(context: Context, hour: Int, minute: Int): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        set(context, calendar.timeInMillis, pendingIntent(context, DAILY_REQUEST, false))
        return calendar.timeInMillis
    }

    fun scheduleTest(context: Context, seconds: Int) {
        val triggerAt = System.currentTimeMillis() + seconds * 1000L
        set(context, triggerAt, pendingIntent(context, TEST_REQUEST, true))
    }

    fun cancel(context: Context) {
        alarmManager(context).cancel(pendingIntent(context, DAILY_REQUEST, false))
    }

    private fun set(context: Context, triggerAt: Long, operation: PendingIntent) {
        val info = AlarmManager.AlarmClockInfo(triggerAt, operation)
        alarmManager(context).setAlarmClock(info, operation)
    }

    private fun alarmManager(context: Context) =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun pendingIntent(context: Context, request: Int, test: Boolean): PendingIntent =
        PendingIntent.getBroadcast(
            context, request,
            Intent(context, AlarmReceiver::class.java).putExtra(EXTRA_TEST, test),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
