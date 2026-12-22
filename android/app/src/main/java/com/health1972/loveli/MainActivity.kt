package com.health1972.loveli

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.window.OnBackInvokedDispatcher
import android.widget.Toast
import org.json.JSONArray

class MainActivity : Activity() {
    private lateinit var web: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AlarmScheduler.createChannel(this)
        requestNotificationPermission()
        requestExactAlarmPermissionIfNeeded()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFF8FAFC.toInt())
        }
        val notice = TextView(this).apply {
            text = "লাভলী হেলথ • অ্যালার্ম চালু রাখতে অনুমতি দিন"
            textSize = 13f
            setPadding(14, 8, 14, 8)
            setTextColor(0xFF115E59.toInt())
        }
        web = WebView(this)
        root.addView(notice, LinearLayout.LayoutParams(-1, -2))
        root.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) {
                handleBackNavigation()
            }
        }

        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.cacheMode = WebSettings.LOAD_CACHE_ELSE_NETWORK
        web.settings.allowFileAccess = false
        web.settings.javaScriptCanOpenWindowsAutomatically = false
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                web.evaluateJavascript(
                    "try { if (typeof syncAndroidAlarms === 'function') syncAndroidAlarms(); } catch(e) {}",
                    null
                )
            }
        }
        web.addJavascriptInterface(AndroidAlarmBridge(this), "AndroidAlarmBridge")
        web.loadUrl("https://health1972.github.io/Loveli/")
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 201)
        }
    }

    private fun requestExactAlarmPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(AlarmManager::class.java)
            if (!manager.canScheduleExactAlarms()) {
                try {
                    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:$packageName")))
                } catch (_: Exception) {
                    Toast.makeText(this, "অ্যালার্মের জন্য Exact alarm অনুমতি চালু করুন", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::web.isInitialized) {
            web.evaluateJavascript(
                "try { if (typeof syncAndroidAlarms === 'function') syncAndroidAlarms(); } catch(e) {}",
                null
            )
        }
    }

    override fun onBackPressed() {
        handleBackNavigation()
    }

    private fun handleBackNavigation() {
        if (!::web.isInitialized) return
        web.evaluateJavascript(
            "(function(){try{return typeof navigateBack==='function' && navigateBack()===true;}catch(e){return false;}})()",
            null
        )
    }

    class AndroidAlarmBridge(private val context: Context) {
        @JavascriptInterface
        fun syncSchedule(json: String, role: String) {
            try {
                if (role != "mother") {
                    AlarmScheduler.clearAndCancel(context)
                    context.stopService(Intent(context, AlarmRingingService::class.java))
                    return
                }
                val array = JSONArray(json)
                AlarmScheduler.saveAndSchedule(context, array)
            } catch (_: Exception) { }
        }

        @JavascriptInterface
        fun syncPrayerSchedule(json: String, role: String) {
            try {
                if (role != "mother") return
                AlarmScheduler.saveAndSchedulePrayerTimes(context, JSONArray(json))
            } catch (_: Exception) { }
        }

        @JavascriptInterface
        fun openAlarmSettings() {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${context.packageName}"))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
            }
        }
    }
}
