package com.health1972.loveli

import android.app.BroadcastReceiver
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import java.util.Locale

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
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
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, AlarmScheduler.channelId())
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }.setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("লাভলী হেলথ — $label")
            .setContentText("$name • $time")
            .setStyle(Notification.BigTextStyle().bigText("$name\n$detail\n$time"))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setPriority(Notification.PRIORITY_MAX)
            .build()
        context.getSystemService(NotificationManager::class.java)
            .notify(AlarmScheduler.requestCode(intent.getLongExtra("itemId", 0L)), notification)

        val pending = goAsync()
        val tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = TextToSpeech(context.applicationContext) { inner ->
                    if (inner == TextToSpeech.SUCCESS) {
                        val result = engineLanguage(engine, spoken)
                    }
                }
            }
            pending.finish()
        }
        // The notification remains the reliable fallback if Bengali speech is unavailable.
        try { tts.language = Locale("bn", "BD"); tts.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "loveli-${System.currentTimeMillis()}") } catch (_: Exception) { }
    }

    private fun engineLanguage(engine: TextToSpeech, spoken: String) {
        try {
            engine.language = Locale("bn", "BD")
            engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "loveli-voice")
        } catch (_: Exception) { }
    }
}
