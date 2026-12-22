package com.health1972.loveli

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class AlarmRingingService : Service() {
    @Volatile private var isRinging = false
    private var tts: TextToSpeech? = null
    private val handler = Handler(Looper.getMainLooper())
    private var stopAtElapsedRealtime = 0L
    private var spokenText = ""
    private var utteranceNumber = 0
    private val stopTask = Runnable { stopSelf() }
    private val repeatSpeechTask = Runnable { speakAgainIfTimeRemains() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Only the first alarm is allowed to ring; simultaneous alarms are ignored.
        if (isRinging) return START_NOT_STICKY
        isRinging = true

        val itemId = intent?.getLongExtra("itemId", 0L) ?: 0L
        val name = intent?.getStringExtra("name") ?: "আপনার কাজ"
        spokenText = intent?.getStringExtra("spoken") ?: "মা আপনার $name এর সময় হয়ে গেছে"
        stopAtElapsedRealtime = SystemClock.elapsedRealtime() + 60_000L

        val open = PendingIntent.getActivity(
            this, 77,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, AlarmScheduler.channelId()) else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("লাভলী হেলথ — অ্যালার্ম")
            .setContentText(name)
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                5000 + (itemId % 1000).toInt(), notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(5000 + (itemId % 1000).toInt(), notification)
        }

        // Speak repeatedly for up to one minute. No ringtone is played.
        tts = TextToSpeech(applicationContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null && isRinging) {
                try {
                    val result = engine.setLanguage(Locale("bn", "BD"))
                    if (result == TextToSpeech.LANG_MISSING_DATA ||
                        result == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale("bn", "IN"))
                    }
                    engine.setSpeechRate(0.88f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit

                        override fun onDone(utteranceId: String?) {
                            if (isRinging && SystemClock.elapsedRealtime() < stopAtElapsedRealtime) {
                                handler.postDelayed(repeatSpeechTask, 1_000L)
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (isRinging && SystemClock.elapsedRealtime() < stopAtElapsedRealtime) {
                                handler.postDelayed(repeatSpeechTask, 1_000L)
                            }
                        }
                    })
                    speakAgainIfTimeRemains()
                } catch (_: Exception) { }
            }
        }

        handler.removeCallbacks(stopTask)
        handler.removeCallbacks(repeatSpeechTask)
        handler.postDelayed(stopTask, 60_000L)
        return START_NOT_STICKY
    }

    private fun speakAgainIfTimeRemains() {
        val engine = tts ?: return
        if (!isRinging || SystemClock.elapsedRealtime() >= stopAtElapsedRealtime) return
        utteranceNumber += 1
        engine.speak(
            spokenText,
            TextToSpeech.QUEUE_FLUSH,
            null,
            "loveli-repeat-$utteranceNumber"
        )
    }

    override fun onDestroy() {
        handler.removeCallbacks(stopTask)
        handler.removeCallbacks(repeatSpeechTask)
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
        isRinging = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
