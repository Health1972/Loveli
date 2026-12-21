package com.health1972.loveli

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

class AlarmRingingService : Service() {
    private var player: MediaPlayer? = null
    @Volatile private var isRinging = false
    private var tts: TextToSpeech? = null
    private val handler = Handler(Looper.getMainLooper())
    private val stopTask = Runnable { stopSelf() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Only the first alarm is allowed to ring; simultaneous alarms are ignored.
        if (isRinging) return START_NOT_STICKY
        isRinging = true
        val itemId = intent?.getLongExtra("itemId", 0L) ?: 0L
        val name = intent?.getStringExtra("name") ?: "আপনার কাজ"
        val spoken = intent?.getStringExtra("spoken") ?: "মা আপনার $name এর সময় হয়ে গেছে"
        val open = PendingIntent.getActivity(this, 77,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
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
            startForeground(5000 + (itemId % 1000).toInt(), notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else startForeground(5000 + (itemId % 1000).toInt(), notification)

        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            player = MediaPlayer().apply {
                setDataSource(this@AlarmRingingService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (_: Exception) { }

        tts = TextToSpeech(applicationContext) { status ->
            val engine = tts
            if (status == TextToSpeech.SUCCESS && engine != null) {
                try {
                    var result = engine.setLanguage(Locale("bn", "BD"))
                    if (result == TextToSpeech.LANG_MISSING_DATA ||
                        result == TextToSpeech.LANG_NOT_SUPPORTED) {
                        result = engine.setLanguage(Locale("bn", "IN"))
                    }
                    if (result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setSpeechRate(0.88f)
                        engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, "loveli-$itemId")
                    }
                } catch (_: Exception) { }
            }
        }
        handler.removeCallbacks(stopTask)
        handler.postDelayed(stopTask, 60_000L)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(stopTask)
        try { player?.stop() } catch (_: Exception) { }
        try { player?.release() } catch (_: Exception) { }
        player = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
        isRinging = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
