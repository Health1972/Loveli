package com.health1972.loveli

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            AlarmScheduler.createChannel(context)
            AlarmScheduler.rescheduleSaved(context)
            AlarmScheduler.reschedulePrayer(context)
        }
    }
}
