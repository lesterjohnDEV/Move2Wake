package com.move2wake.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Local SQLite database. All data stays on the phone. */
class AppDatabase private constructor(private val context: Context) :
    SQLiteOpenHelper(context, "move2wake.db", null, 1) {

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: AppDatabase(context.applicationContext).also { instance = it }
            }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE classes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                subject TEXT NOT NULL,
                room TEXT NOT NULL DEFAULT '',
                instructor TEXT NOT NULL DEFAULT '',
                day_of_week INTEGER NOT NULL,
                start_minutes INTEGER NOT NULL,
                end_minutes INTEGER NOT NULL,
                remind INTEGER NOT NULL DEFAULT 1,
                last_notified INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL(
            """CREATE TABLE planner_items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                type TEXT NOT NULL,
                title TEXT NOT NULL,
                notes TEXT NOT NULL DEFAULT '',
                date_time INTEGER NOT NULL,
                done INTEGER NOT NULL DEFAULT 0,
                remind INTEGER NOT NULL DEFAULT 1,
                last_notified INTEGER NOT NULL DEFAULT 0
            )"""
        )
        db.execSQL(
            """CREATE TABLE alarm_settings (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                hour INTEGER NOT NULL,
                minute INTEGER NOT NULL,
                enabled INTEGER NOT NULL
            )"""
        )

        // Keep the alarm that was saved by the previous version of the app.
        val prefs = context.getSharedPreferences("move2wake_prefs", Context.MODE_PRIVATE)
        db.insert("alarm_settings", null, ContentValues().apply {
            put("id", 1)
            put("hour", prefs.getInt("hour", 7))
            put("minute", prefs.getInt("minute", 0))
            put("enabled", if (prefs.getBoolean("enabled", false)) 1 else 0)
        })
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first schema. Add ALTER TABLE steps here when it changes.
    }

    // ---- Alarm ----

    fun getAlarm(): AlarmSettings =
        readableDatabase.query("alarm_settings", null, "id = 1", null, null, null, null).use {
            if (it.moveToFirst()) {
                AlarmSettings(it.int("hour"), it.int("minute"), it.int("enabled") == 1)
            } else {
                AlarmSettings()
            }
        }

    fun saveAlarm(alarm: AlarmSettings) {
        writableDatabase.insertWithOnConflict("alarm_settings", null, ContentValues().apply {
            put("id", 1)
            put("hour", alarm.hour)
            put("minute", alarm.minute)
            put("enabled", if (alarm.enabled) 1 else 0)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ---- Classes ----

    /** All classes, Monday first, then by start time. */
    fun getClasses(): List<ClassSchedule> =
        readableDatabase.query(
            "classes", null, null, null, null, null, "(day_of_week + 5) % 7, start_minutes"
        ).use { it.map { toClass() } }

    fun getClass(id: Long): ClassSchedule? =
        readableDatabase.query("classes", null, "id = ?", arrayOf("$id"), null, null, null)
            .use { if (it.moveToFirst()) it.toClass() else null }

    /** Inserts when id is 0, otherwise updates. Returns the row id. */
    fun saveClass(item: ClassSchedule): Long {
        val values = ContentValues().apply {
            put("subject", item.subject)
            put("room", item.room)
            put("instructor", item.instructor)
            put("day_of_week", item.dayOfWeek)
            put("start_minutes", item.startMinutes)
            put("end_minutes", item.endMinutes)
            put("remind", if (item.remind) 1 else 0)
            put("last_notified", item.lastNotified)
        }
        return save("classes", item.id, values)
    }

    fun markClassNotified(id: Long, start: Long) = markNotified("classes", id, start)

    fun deleteClass(id: Long) {
        writableDatabase.delete("classes", "id = ?", arrayOf("$id"))
    }

    // ---- Tasks and events ----

    fun getItems(type: ItemType): List<PlannerItem> =
        readableDatabase.query(
            "planner_items", null, "type = ?", arrayOf(type.name), null, null, "done, date_time"
        ).use { it.map { toItem() } }

    fun getAllItems(): List<PlannerItem> = ItemType.values().flatMap { getItems(it) }

    fun getItem(id: Long): PlannerItem? =
        readableDatabase.query("planner_items", null, "id = ?", arrayOf("$id"), null, null, null)
            .use { if (it.moveToFirst()) it.toItem() else null }

    fun saveItem(item: PlannerItem): Long {
        val values = ContentValues().apply {
            put("type", item.type.name)
            put("title", item.title)
            put("notes", item.notes)
            put("date_time", item.dateTime)
            put("done", if (item.done) 1 else 0)
            put("remind", if (item.remind) 1 else 0)
            put("last_notified", item.lastNotified)
        }
        return save("planner_items", item.id, values)
    }

    fun markItemNotified(id: Long, start: Long) = markNotified("planner_items", id, start)

    fun deleteItem(id: Long) {
        writableDatabase.delete("planner_items", "id = ?", arrayOf("$id"))
    }

    // ---- Helpers ----

    private fun save(table: String, id: Long, values: ContentValues): Long {
        if (id == 0L) return writableDatabase.insertOrThrow(table, null, values)
        writableDatabase.update(table, values, "id = ?", arrayOf("$id"))
        return id
    }

    private fun markNotified(table: String, id: Long, start: Long) {
        val values = ContentValues().apply { put("last_notified", start) }
        writableDatabase.update(table, values, "id = ?", arrayOf("$id"))
    }

    private fun <T> Cursor.map(read: Cursor.() -> T): List<T> {
        val result = mutableListOf<T>()
        while (moveToNext()) result.add(read())
        return result
    }

    private fun Cursor.int(column: String) = getInt(getColumnIndexOrThrow(column))
    private fun Cursor.long(column: String) = getLong(getColumnIndexOrThrow(column))
    private fun Cursor.text(column: String) = getString(getColumnIndexOrThrow(column))

    private fun Cursor.toClass() = ClassSchedule(
        id = long("id"),
        subject = text("subject"),
        room = text("room"),
        instructor = text("instructor"),
        dayOfWeek = int("day_of_week"),
        startMinutes = int("start_minutes"),
        endMinutes = int("end_minutes"),
        remind = int("remind") == 1,
        lastNotified = long("last_notified")
    )

    private fun Cursor.toItem() = PlannerItem(
        id = long("id"),
        type = ItemType.valueOf(text("type")),
        title = text("title"),
        notes = text("notes"),
        dateTime = long("date_time"),
        done = int("done") == 1,
        remind = int("remind") == 1,
        lastNotified = long("last_notified")
    )
}
