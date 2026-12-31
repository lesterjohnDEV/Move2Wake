package com.move2wake.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.move2wake.app.data.AppDatabase

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The wake-up alarm rings once, so switch it off. A test alarm leaves it alone.
        if (!intent.getBooleanExtra(AlarmScheduler.EXTRA_TEST, false)) {
            val db = AppDatabase.get(context)
            db.saveAlarm(db.getAlarm().copy(enabled = false))
        }
        val serviceIntent = Intent(context, AlarmService::class.java)
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}
