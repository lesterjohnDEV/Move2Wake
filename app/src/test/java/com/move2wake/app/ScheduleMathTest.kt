package com.move2wake.app

import com.move2wake.app.data.ScheduleMath
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleMathTest {
    private val manila = TimeZone.getTimeZone("Asia/Manila")

    /** December 2026; the 31st is a Thursday. */
    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(manila).apply {
            clear()
            set(year, month, day, hour, minute)
        }.timeInMillis

    private fun next(day: Int, now: Long, lastNotified: Long = 0) =
        ScheduleMath.nextClassStart(day, 9 * 60, now, lastNotified, manila)

    @Test
    fun laterTodayIsToday() {
        val now = at(2026, Calendar.DECEMBER, 31, 7, 0)
        assertEquals(at(2026, Calendar.DECEMBER, 31, 9, 0), next(Calendar.THURSDAY, now))
    }

    @Test
    fun alreadyStartedMovesToNextWeekAcrossNewYear() {
        val now = at(2026, Calendar.DECEMBER, 31, 9, 0)
        assertEquals(at(2027, Calendar.JANUARY, 7, 9, 0), next(Calendar.THURSDAY, now))
    }

    @Test
    fun earlierWeekdayWrapsForward() {
        val now = at(2026, Calendar.DECEMBER, 31, 7, 0)
        assertEquals(at(2027, Calendar.JANUARY, 4, 9, 0), next(Calendar.MONDAY, now))
    }

    @Test
    fun notifiedOccurrenceIsSkipped() {
        val start = at(2026, Calendar.DECEMBER, 31, 9, 0)
        val now = at(2026, Calendar.DECEMBER, 31, 8, 45)
        assertEquals(at(2027, Calendar.JANUARY, 7, 9, 0), next(Calendar.THURSDAY, now, start))
    }

    @Test
    fun reminderIsFifteenMinutesBefore() {
        val start = at(2026, Calendar.DECEMBER, 31, 9, 0)
        val now = at(2026, Calendar.DECEMBER, 31, 7, 0)
        assertEquals(at(2026, Calendar.DECEMBER, 31, 8, 45), ScheduleMath.reminderTime(start, now))
    }

    @Test
    fun reminderFiresNowWhenLessThanFifteenMinutesRemain() {
        val start = at(2026, Calendar.DECEMBER, 31, 9, 0)
        val now = at(2026, Calendar.DECEMBER, 31, 8, 50)
        assertEquals(now, ScheduleMath.reminderTime(start, now))
    }
}
