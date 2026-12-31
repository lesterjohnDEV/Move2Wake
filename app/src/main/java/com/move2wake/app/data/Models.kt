package com.move2wake.app.data

/** A class that repeats every week. [dayOfWeek] uses java.util.Calendar values (SUNDAY = 1). */
data class ClassSchedule(
    val id: Long = 0,
    val subject: String,
    val room: String = "",
    val instructor: String = "",
    val dayOfWeek: Int,
    val startMinutes: Int,
    val endMinutes: Int,
    val remind: Boolean = true,
    /** Start time of the last occurrence already notified, so it is never notified twice. */
    val lastNotified: Long = 0
)

enum class ItemType { TASK, EVENT }

/** A one-time task (due date) or event (start date). */
data class PlannerItem(
    val id: Long = 0,
    val type: ItemType,
    val title: String,
    val notes: String = "",
    val dateTime: Long,
    val done: Boolean = false,
    val remind: Boolean = true,
    val lastNotified: Long = 0
)

data class AlarmSettings(
    val hour: Int = 7,
    val minute: Int = 0,
    val enabled: Boolean = false
)
