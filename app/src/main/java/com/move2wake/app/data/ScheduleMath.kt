package com.move2wake.app.data

import java.util.Calendar
import java.util.TimeZone

/** Date calculations with no Android dependencies, so they can be unit tested. */
object ScheduleMath {
    const val REMINDER_LEAD_MINUTES = 15
    private const val LEAD_MILLIS = REMINDER_LEAD_MINUTES * 60_000L

    /**
     * Start time of the next weekly occurrence that is still in the future and has not
     * been notified yet.
     */
    fun nextClassStart(
        dayOfWeek: Int,
        startMinutes: Int,
        now: Long,
        lastNotified: Long = 0,
        zone: TimeZone = TimeZone.getDefault()
    ): Long {
        val calendar = Calendar.getInstance(zone).apply {
            timeInMillis = now
            val daysAhead = (dayOfWeek - get(Calendar.DAY_OF_WEEK) + 7) % 7
            add(Calendar.DAY_OF_YEAR, daysAhead)
            set(Calendar.HOUR_OF_DAY, startMinutes / 60)
            set(Calendar.MINUTE, startMinutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        while (calendar.timeInMillis <= now || calendar.timeInMillis == lastNotified) {
            calendar.add(Calendar.WEEK_OF_YEAR, 1)
        }
        return calendar.timeInMillis
    }

    /** 15 minutes before [start], or right away if that moment has already passed. */
    fun reminderTime(start: Long, now: Long): Long = maxOf(start - LEAD_MILLIS, now)
}
