package com.health1972.loveli

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.speech.tts.TextToSpeech
import java.util.Locale

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getLongExtra("itemId", 0L)
        val name = intent.getStringExtra("name") ?: "আপনার কাজ"
        val kind = intent.getStringExtra("kind") ?: "med"
        val time = intent.getStringExtra("time") ?: ""
        val detail = intent.getStringExtra("detail") ?: ""
        val label = when (kind) {
            "meal" -> "খাবার খাওয়ার সময়"
            "exercise" -> "ব্যায়াম করার সময়"
            else -> "ওষুধ খাওয়ার সময়"
        }
        val spoken = "৩০ মিনিটের মধ্যে আপনার $name $label হবে। $detail"
        val open = PendingIntent.getActivity(context, 77,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            Notification.Builder(context, AlarmScheduler.channelId())
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        val notification = builder
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("লাভলী হেলথ — $label")
            .setContentText("$name • $time")
            .setStyle(Notification.BigTextStyle().bigText("$name\n$detail\n$time"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(AlarmScheduler.requestCode(itemId), notification)

        AlarmScheduler.markAlarmFiredAndScheduleNext(context, itemId)

        val pending = goAsync()
        var tts: TextToSpeech? = null
        tts = TextToSpeech(context.applicationContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                try {
                    if (ttsLanguage(engine)) {
                        engine.setSpeechRate(0.88f)
                        engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "loveli-$itemId")
                    }
                } catch (_: Exception) { }
            }
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                try { tts?.shutdown() } catch (_: Exception) { }
                pending.finish()
            }, 8000L)
        }
    }

    private fun ttsLanguage(engine: TextToSpeech): Boolean {
        var result = engine.setLanguage(Locale("bn", "BD"))
        if (result == TextToSpeech.LANG_MISSING_DATA ||
            result == TextToSpeech.LANG_NOT_SUPPORTED) {
            result = engine.setLanguage(Locale("bn", "IN"))
        }
        return result != TextToSpeech.LANG_MISSING_DATA &&
            result != TextToSpeech.LANG_NOT_SUPPORTED
    }
}
