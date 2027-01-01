package com.buddyapps.ondarafm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.buddyapps.ondarafm.radio.Availability
import java.time.ZonedDateTime
import kotlinx.coroutines.*

object RadioAlarm {
    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun scheduled(context: Context): Boolean = token(context, PendingIntent.FLAG_NO_CREATE) != null

    fun schedule(context: Context, hour: Int, minute: Int): Boolean {
        if (!allowed(context)) return false
        val now = ZonedDateTime.now()
        val today = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        val time = if (today.isAfter(now)) today else today.plusDays(1)
        return runCatching {
            val intent = checkNotNull(token(context, PendingIntent.FLAG_UPDATE_CURRENT))
            context.getSystemService(AlarmManager::class.java)
                .setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toInstant().toEpochMilli(), intent)
        }.isSuccess
    }

    fun cancel(context: Context) {
        token(context, PendingIntent.FLAG_NO_CREATE)?.let {
            context.getSystemService(AlarmManager::class.java).cancel(it)
            it.cancel()
        }
    }

    private fun token(context: Context, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, 42, Intent(context, RadioAlarmReceiver::class.java),
            flag or PendingIntent.FLAG_IMMUTABLE)
}

class RadioAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        UpdateInterlock.startingRadio()
        val pending = goAsync()
        val app = context.applicationContext as OndaraApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RadioAlarm.cancel(context)
                if (app.model.usb.probe() == Availability.Ready && !app.model.usb.state.value.active) {
                    runCatching { app.startForegroundService(Intent(app, RadioService::class.java).putExtra("alarm", true)) }
                        .onFailure { UpdateInterlock.finishedStarting() }
                } else UpdateInterlock.finishedStarting()
            } finally { pending.finish() }
        }
    }
}
