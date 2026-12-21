package com.health1972.loveli

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

object AlarmScheduler {
    private const val PREFS = "loveli_native_alarm_prefs"
    private const val ITEMS = "items_json"
    private const val CHANNEL = "loveli_care_alarm"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL, "লাভলী হেলথ রিমাইন্ডার",
                NotificationManager.IMPORTANCE_HIGH).apply {
                description = "ওষুধ, খাবার ও ব্যায়ামের বাংলা অ্যালার্ম"
                enableVibration(true)
            }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    fun saveAndSchedule(context: Context, items: JSONArray) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString(ITEMS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val oldAlarmDates = HashMap<Long, String>()
        for (i in 0 until old.length()) {
            val previous = old.optJSONObject(i) ?: continue
            val id = previous.optLong("id", 0L)
            val date = previous.optString("lastAlarmDate", "")
            if (id != 0L && date.isNotBlank()) oldAlarmDates[id] = date
        }
        for (i in 0 until items.length()) {
            val current = items.optJSONObject(i) ?: continue
            val id = current.optLong("id", 0L)
            val nativeDate = oldAlarmDates[id] ?: ""
            val pageDate = current.optString("lastAlarmDate", "")
            if (nativeDate.isNotBlank() && nativeDate > pageDate) current.put("lastAlarmDate", nativeDate)
        }
        cancelItems(context, old)
        prefs.edit().putString(ITEMS, items.toString()).apply()
        scheduleAll(context, items)
    }

    fun markAlarmFiredAndScheduleNext(context: Context, itemId: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = try { JSONArray(prefs.getString(ITEMS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (item.optLong("id") == itemId) item.put("lastAlarmDate", dateKey(Calendar.getInstance()))
        }
        prefs.edit().putString(ITEMS, items.toString()).apply()
        scheduleAll(context, items)
    }

    private fun cancelItems(context: Context, items: JSONArray) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optLong("id", 0L)
            if (id == 0L) continue
            val pi = PendingIntent.getBroadcast(context, requestCode(id),
                Intent(context, AlarmReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pi != null) manager.cancel(pi)
        }
    }

    fun rescheduleSaved(context: Context) {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, "[]") ?: "[]"
        try { scheduleAll(context, JSONArray(raw)) } catch (_: Exception) { }
    }

    private fun scheduleAll(context: Context, items: JSONArray) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optLong("id", 0L)
            if (id == 0L) continue
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                putExtra("itemId", id)
                putExtra("kind", item.optString("kind", "med"))
                putExtra("name", item.optString("name", ""))
                putExtra("time", item.optString("time", ""))
                putExtra("detail", when (item.optString("kind")) {
                    "med" -> item.optString("dose", "")
                    "meal" -> item.optString("note", "")
                    else -> item.optString("duration", "")
                })
            }
            val pi = PendingIntent.getBroadcast(context, requestCode(id), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val time = item.optString("time", "")
            val parts = time.split(":")
            if (parts.size != 2) { manager.cancel(pi); continue }
            val hour = parts[0].toIntOrNull() ?: continue
            val minute = parts[1].toIntOrNull() ?: continue
            val now = Calendar.getInstance()
            val due = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val alarm = (due.clone() as Calendar).apply { add(Calendar.MINUTE, -30) }
            if (alarm.timeInMillis <= now.timeInMillis) {
                if (due.timeInMillis > now.timeInMillis) {
                    alarm.timeInMillis = now.timeInMillis + 1500L
                } else {
                    alarm.add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            val today = dateKey(now)
            val doneToday = item.optString("lastDoneDate", "") == today
            val alarmedToday = item.optString("lastAlarmDate", "") == today
            val courseExpired = item.optBoolean("courseCompletedDismissed", false)
            if (courseExpired) {
                manager.cancel(pi)
                continue
            }
            if ((doneToday || alarmedToday) && due.timeInMillis > now.timeInMillis &&
                alarm.timeInMillis > now.timeInMillis) {
                alarm.add(Calendar.DAY_OF_YEAR, 1)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, alarm.timeInMillis, pi)
                } else {
                    manager.setExact(AlarmManager.RTC_WAKEUP, alarm.timeInMillis, pi)
                }
            } catch (_: SecurityException) {
                manager.set(AlarmManager.RTC_WAKEUP, alarm.timeInMillis, pi)
            }
        }
    }

    fun requestCode(id: Long): Int = (id xor (id ushr 32)).toInt() and 0x7fffffff

    fun dateKey(calendar: Calendar): String = String.format(
        "%04d-%02d-%02d", calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH))

    fun channelId() = CHANNEL
}
