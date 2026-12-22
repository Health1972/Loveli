package com.health1972.loveli

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getBooleanExtra("prayerAlarm", false)) {
            val prayerName = intent.getStringExtra("prayerName") ?: "নামাজ"
            AlarmScheduler.scheduleNextPrayer(context)
            val prayerService = Intent(context, AlarmRingingService::class.java).apply {
                putExtra("itemId", -1L)
                putExtra("name", prayerName)
                putExtra("spoken", "মা, $prayerName নামাজের সময় হয়েছে")
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(prayerService)
                else context.startService(prayerService)
            } catch (_: Exception) { }
            return
        }
        val itemId = intent.getLongExtra("itemId", 0L)
        if (itemId == 0L || AlarmScheduler.isItemDoneToday(context, itemId)) {
            AlarmScheduler.markAlarmFiredAndScheduleNext(context, itemId)
            return
        }
        val name = intent.getStringExtra("name") ?: "আপনার কাজ"
        val kind = intent.getStringExtra("kind") ?: "med"
        val stage = intent.getIntExtra("stage", 0)
        val spoken = when (kind) {
            "med" -> "মা, ওষুধের সময় হয়েছে"
            "meal" -> "মা, খাবারের সময় হয়েছে"
            "exercise" -> "মা, ব্যায়ামের সময় হয়েছে"
            else -> "মা আপনার $name এর সময় হয়ে গেছে"
        }
        val service = Intent(context, AlarmRingingService::class.java).apply {
            putExtra("itemId", itemId)
            putExtra("name", name)
            putExtra("kind", kind)
            putExtra("stage", stage)
            putExtra("spoken", spoken)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(service)
            else context.startService(service)
        } catch (_: Exception) { }
        AlarmScheduler.markAlarmFiredAndScheduleNext(context, itemId)
    }
}
