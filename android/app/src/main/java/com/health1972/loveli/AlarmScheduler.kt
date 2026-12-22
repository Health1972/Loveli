package com.health1972.loveli

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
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
        val oldById = HashMap<Long, org.json.JSONObject>()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            val id = item.optLong("id", 0L)
            if (id != 0L) oldById[id] = item
        }
        for (i in 0 until items.length()) {
            val current = items.optJSONObject(i) ?: continue
            val previous = oldById[current.optLong("id", 0L)] ?: continue
            val nativeDone = previous.optString("lastDoneDate", "")
            if (nativeDone.isNotBlank() && nativeDone > current.optString("lastDoneDate", "")) {
                current.put("lastDoneDate", nativeDone)
            }
        }
        cancelItems(context, old)
        prefs.edit().putString(ITEMS, items.toString()).apply()
        scheduleAll(context, items)
    }

    fun clearAndCancel(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString(ITEMS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        cancelItems(context, old)
        prefs.edit().putString(ITEMS, "[]").apply()
    }

    fun markAlarmFiredAndScheduleNext(context: Context, itemId: Long) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val items = try { JSONArray(prefs.getString(ITEMS, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        prefs.edit().putString(ITEMS, items.toString()).apply()
        scheduleAll(context, items)
    }

    private const val PRAYER_PREFS = "loveli_prayer_alarm_prefs"
    private const val PRAYER_TIMES = "times_json"
    private const val PRAYER_REQUEST_BASE = 900000000

    fun saveAndSchedulePrayerTimes(context: Context, times: JSONArray) {
        context.getSharedPreferences(PRAYER_PREFS, Context.MODE_PRIVATE)
            .edit().putString(PRAYER_TIMES, times.toString()).apply()
        scheduleNextPrayer(context)
    }

    fun reschedulePrayer(context: Context) = scheduleNextPrayer(context)

    fun scheduleNextPrayer(context: Context) {
        val prefs = context.getSharedPreferences(PRAYER_PREFS, Context.MODE_PRIVATE)
        val times = try { JSONArray(prefs.getString(PRAYER_TIMES, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (i in 0 until 5) {
            val oldPi = PendingIntent.getBroadcast(context, PRAYER_REQUEST_BASE + i,
                Intent(context, AlarmReceiver::class.java), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (oldPi != null) manager.cancel(oldPi)
        }
        val now = Calendar.getInstance()
        var bestAt: Calendar? = null
        var bestName = ""
        var bestIndex = -1
        for (dayOffset in 0..1) {
            for (i in 0 until times.length()) {
                val item = times.optJSONObject(i) ?: continue
                val parts = item.optString("time", "").split(":")
                if (parts.size != 2) continue
                val hour = parts[0].toIntOrNull() ?: continue
                val minute = parts[1].toIntOrNull() ?: continue
                val at = (now.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_YEAR, dayOffset)
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (at.timeInMillis <= now.timeInMillis) continue
                if (bestAt == null || at.timeInMillis < bestAt!!.timeInMillis) {
                    bestAt = at
                    bestName = item.optString("name", "নামাজ")
                    bestIndex = i
                }
            }
        }
        val fireAt = bestAt ?: return
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("prayerAlarm", true)
            putExtra("prayerName", bestName)
            putExtra("prayerIndex", bestIndex)
        }
        val pi = PendingIntent.getBroadcast(context, PRAYER_REQUEST_BASE + bestIndex, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt.timeInMillis, pi)
            else manager.setExact(AlarmManager.RTC_WAKEUP, fireAt.timeInMillis, pi)
        } catch (_: SecurityException) {
            manager.set(AlarmManager.RTC_WAKEUP, fireAt.timeInMillis, pi)
        }
    }

    fun isItemDoneToday(context: Context, itemId: Long): Boolean {
        val items = try {
            JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, "[]") ?: "[]")
        } catch (_: Exception) { JSONArray() }
        val today = dateKey(Calendar.getInstance())
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            if (item.optLong("id") == itemId) {
                return item.optString("lastDoneDate", "") == today ||
                    item.optBoolean("courseCompletedDismissed", false)
            }
        }
        return true
    }

    private fun cancelItems(context: Context, items: JSONArray) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optLong("id", 0L)
            if (id == 0L) continue
            for (stage in 0..2) {
                val pi = PendingIntent.getBroadcast(context, requestCode(id, stage),
                    Intent(context, AlarmReceiver::class.java),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                if (pi != null) manager.cancel(pi)
            }
        }
    }

    fun rescheduleSaved(context: Context) {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(ITEMS, "[]") ?: "[]"
        try { scheduleAll(context, JSONArray(raw)) } catch (_: Exception) { }
    }

    private fun scheduleAll(context: Context, items: JSONArray) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val now = Calendar.getInstance()
        val today = dateKey(now)
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val id = item.optLong("id", 0L)
            if (id == 0L) continue
            val time = item.optString("time", "")
            val parts = time.split(":")
            if (parts.size != 2) continue
            val hour = parts[0].toIntOrNull() ?: continue
            val minute = parts[1].toIntOrNull() ?: continue
            if (item.optString("lastDoneDate", "") == today ||
                item.optBoolean("courseCompletedDismissed", false)) {
                cancelOne(context, manager, id)
                continue
            }

            val due = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val weeklyInterval = item.optInt("weeklyIntervalDays", 0)
            val weeklyDay = item.optInt("weeklyDayOfWeek", -1)
            if (weeklyInterval > 0 && weeklyDay in 0..6) {
                val todayJsDay = now.get(Calendar.DAY_OF_WEEK) - 1
                val daysUntilOccurrence = (weeklyDay - todayJsDay + 7) % 7
                due.add(Calendar.DAY_OF_YEAR, daysUntilOccurrence)
                if (daysUntilOccurrence == 0 && due.timeInMillis <= now.timeInMillis) {
                    due.add(Calendar.DAY_OF_YEAR, 7)
                }
            } else if (weeklyInterval > 0) {
                val startParts = item.optString("weeklyStartDate", "").split("-")
                if (startParts.size != 3) continue
                val startYear = startParts[0].toIntOrNull() ?: continue
                val startMonth = startParts[1].toIntOrNull() ?: continue
                val startDay = startParts[2].toIntOrNull() ?: continue
                val utc = java.util.TimeZone.getTimeZone("UTC")
                val startUtc = Calendar.getInstance(utc).apply {
                    clear()
                    set(startYear, startMonth - 1, startDay, 12, 0, 0)
                }.timeInMillis
                val todayUtc = Calendar.getInstance(utc).apply {
                    val local = Calendar.getInstance()
                    clear()
                    set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH), 12, 0, 0)
                }.timeInMillis
                val elapsedDays = Math.floorDiv(todayUtc - startUtc, 86400000L)
                val daysUntilOccurrence = if (elapsedDays < 0) -elapsedDays else {
                    val remainder = elapsedDays % weeklyInterval
                    if (remainder == 0L) 0L else (weeklyInterval - remainder)
                }
                due.add(Calendar.DAY_OF_YEAR, daysUntilOccurrence.toInt())
                if (daysUntilOccurrence == 0L && due.timeInMillis <= now.timeInMillis) {
                    due.add(Calendar.DAY_OF_YEAR, weeklyInterval)
                }
            } else if (due.timeInMillis <= now.timeInMillis) {
                due.add(Calendar.DAY_OF_YEAR, 1)
            }

            val lead20 = (due.clone() as Calendar).apply { add(Calendar.MINUTE, -20) }
            val stage: Int
            val fireAt: Calendar
            when {
                now.timeInMillis < lead20.timeInMillis -> { stage = 0; fireAt = lead20 }
                now.timeInMillis < due.timeInMillis -> { stage = 1; fireAt = due }
                else -> { stage = 0; fireAt = (due.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 1); add(Calendar.MINUTE, -20) } }
            }
            val intent = Intent(context, AlarmReceiver::class.java).apply {
                putExtra("itemId", id)
                putExtra("kind", item.optString("kind", "med"))
                putExtra("name", item.optString("name", ""))
                putExtra("time", time)
                putExtra("stage", stage)
            }
            val pi = PendingIntent.getBroadcast(context, requestCode(id, stage), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt.timeInMillis, pi)
                } else manager.setExact(AlarmManager.RTC_WAKEUP, fireAt.timeInMillis, pi)
            } catch (_: SecurityException) {
                manager.set(AlarmManager.RTC_WAKEUP, fireAt.timeInMillis, pi)
            }
        }
    }

    private fun cancelOne(context: Context, manager: AlarmManager, id: Long) {
        for (stage in 0..2) {
            val pi = PendingIntent.getBroadcast(context, requestCode(id, stage),
                Intent(context, AlarmReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pi != null) manager.cancel(pi)
        }
    }

    fun requestCode(id: Long, stage: Int = 0): Int =
        ((id xor (id ushr 32)).toInt() and 0x1fffffff) * 3 + stage

    fun dateKey(calendar: Calendar): String = String.format(
        "%04d-%02d-%02d", calendar.get(Calendar.YEAR),
        calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH))

    fun channelId() = CHANNEL
}
