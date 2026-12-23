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
import java.util.ArrayDeque
import java.util.Locale

class AlarmRingingService : Service() {
    private data class AlarmMessage(val itemId: Long, val name: String, val spoken: String)

    private val pendingAlarms = ArrayDeque<AlarmMessage>()
    private val handler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var batchWindowClosed = false
    private var isSpeaking = false
    private var isRinging = false
    private var multipleAlarms = false
    private var currentAlarm: AlarmMessage? = null
    private var startedAt = 0L
    private var stopAtElapsedRealtime = 0L
    private var utteranceNumber = 0
    private var prayerAnnouncementCount = 0

    private val batchStartTask = Runnable { batchWindowClosed = true; startSpeakingBatch() }
    private val stopTask = Runnable { stopSelf() }
    private val repeatSpeechTask = Runnable { speakCurrentAlarm() }
    private val prayerRepeatTask = Runnable {
        if (isRinging && currentAlarm?.itemId == -1L && prayerAnnouncementCount < 5 &&
            SystemClock.elapsedRealtime() < stopAtElapsedRealtime) {
            prayerAnnouncementCount += 1
            speakCurrentAlarm()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val itemId = intent?.getLongExtra("itemId", 0L) ?: 0L
        if (itemId == 0L) return START_NOT_STICKY

        val name = intent?.getStringExtra("name") ?: "আপনার কাজ"
        val spoken = intent?.getStringExtra("spoken") ?: "মা আপনার কাজের সময় হয়েছে"
        pendingAlarms.addLast(AlarmMessage(itemId, name, spoken))

        if (!isRinging) {
            isRinging = true
            startedAt = SystemClock.elapsedRealtime()
            stopAtElapsedRealtime = startedAt + 30_000L
            showAlarmNotification(itemId, name)
            handler.postDelayed(batchStartTask, 600L)
            initializeTts()
        } else {
            // If another alarm arrives while one is being announced, queue it
            // and give the complete group at most one minute.
            multipleAlarms = true
            stopAtElapsedRealtime = startedAt + 60_000L
            handler.removeCallbacks(stopTask)
            handler.postDelayed(stopTask, (stopAtElapsedRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        }
        return START_NOT_STICKY
    }

    private fun showAlarmNotification(itemId: Long, name: String) {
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
    }

    private fun initializeTts() {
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
                        override fun onStart(utteranceId: String?) { handler.post { isSpeaking = true } }

                        override fun onDone(utteranceId: String?) {
                            handler.post { isSpeaking = false; onSpeechFinished() }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            handler.post { onSpeechFinished() }
                        }
                    })
                    ttsReady = true
                    if (batchWindowClosed) startSpeakingBatch()
                } catch (_: Exception) {
                    stopSelf()
                }
            } else if (isRinging) {
                stopSelf()
            }
        }
    }

    private fun startSpeakingBatch() {
        if (!isRinging || !ttsReady || currentAlarm != null) return
        if (pendingAlarms.size > 1) {
            multipleAlarms = true
            stopAtElapsedRealtime = startedAt + 60_000L
        }
        handler.removeCallbacks(stopTask)
        handler.postDelayed(stopTask, (stopAtElapsedRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
        speakNextAlarm()
    }

    private fun speakNextAlarm() {
        if (!isRinging || SystemClock.elapsedRealtime() >= stopAtElapsedRealtime) {
            stopSelf()
            return
        }
        currentAlarm = pendingAlarms.pollFirst()
        val message = currentAlarm ?: run {
            stopSelf()
            return
        }
        if (message.itemId == -1L) prayerAnnouncementCount = 1
        speak(message.spoken)
    }

    private fun speakCurrentAlarm() {
        val message = currentAlarm ?: return
        if (!isRinging || SystemClock.elapsedRealtime() >= stopAtElapsedRealtime) return
        speak(message.spoken)
    }

    private fun speak(text: String) {
        val engine = tts ?: return
        utteranceNumber += 1
        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "loveli-alarm-$utteranceNumber")
    }

    private fun onSpeechFinished() {
        if (!isRinging || SystemClock.elapsedRealtime() >= stopAtElapsedRealtime) {
            stopSelf()
            return
        }
        // Prayer announcements: five times total, spaced across a 30-second window.
        if (currentAlarm?.itemId == -1L) {
            if (prayerAnnouncementCount >= 5) {
                stopSelf()
                return
            }
            handler.removeCallbacks(prayerRepeatTask)
            val nextStartAt = startedAt + prayerAnnouncementCount * 6_000L
            val delay = (nextStartAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            handler.postDelayed(prayerRepeatTask, delay)
            return
        }
        if (multipleAlarms) {
            currentAlarm = null
            if (pendingAlarms.isNotEmpty()) speakNextAlarm() else stopSelf()
        } else {
            handler.removeCallbacks(repeatSpeechTask)
            handler.postDelayed(repeatSpeechTask, 1_000L)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(batchStartTask)
        handler.removeCallbacks(stopTask)
        handler.removeCallbacks(repeatSpeechTask)
        handler.removeCallbacks(prayerRepeatTask)
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
        pendingAlarms.clear()
        currentAlarm = null
        isSpeaking = false
        isRinging = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
