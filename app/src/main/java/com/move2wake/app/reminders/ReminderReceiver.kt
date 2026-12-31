package com.move2wake.app.reminders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.move2wake.app.MainActivity
import com.move2wake.app.data.AppDatabase
import com.move2wake.app.data.ItemType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Shows the reminder notification, then schedules the next weekly one for classes. */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val kind = intent.getStringExtra(ReminderScheduler.EXTRA_KIND) ?: return
        val id = intent.getLongExtra(ReminderScheduler.EXTRA_ID, 0)
        val start = intent.getLongExtra(ReminderScheduler.EXTRA_START, 0)
        val db = AppDatabase.get(context)
        // Skip the notification if it arrives after the start, e.g. the phone was off.
        val stillUseful = System.currentTimeMillis() < start
        val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(start))

        if (kind == ReminderScheduler.KIND_CLASS) {
            val item = db.getClass(id) ?: return
            if (stillUseful) {
                val details = listOf(time, item.room, item.instructor)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                show(context, "$kind:$id", "Class soon: ${item.subject}", details)
            }
            db.markClassNotified(id, start)
            db.getClass(id)?.let { ReminderScheduler.schedule(context, it) }
        } else {
            val item = db.getItem(id) ?: return
            if (stillUseful && !item.done) {
                val label = if (item.type == ItemType.TASK) "Task due" else "Event"
                val details = listOf(time, item.notes).filter { it.isNotBlank() }.joinToString(" • ")
                show(context, "$kind:$id", "$label soon: ${item.title}", details)
            }
            db.markItemNotified(id, start)
        }
    }

    private fun show(context: Context, tag: String, title: String, text: String) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Class, task and event reminders", NotificationManager.IMPORTANCE_HIGH)
        )
        val openApp = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()
        manager.notify(tag, NOTIFICATION_ID, notification)
    }

    private companion object {
        const val CHANNEL_ID = "move2wake_reminder_channel"
        const val NOTIFICATION_ID = 2001
    }
}
