package com.auralis.app.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.text.TextUtils
import androidx.core.app.NotificationCompat
import com.auralis.app.R
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.receiver.ImmortalReviveReceiver

class ImmortalKeepAliveService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val periodicCheck = object : Runnable {
        override fun run() {
            val prefs = AuralisPrefs(applicationContext)
            if (prefs.masterSwitch) {
                ensureListenerBound(applicationContext)
                handler.postDelayed(this, 120_000L) // প্রতি ২ মিনিটে সেল্ফ-হিল চেক
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = AuralisPrefs(applicationContext)
        if (!prefs.masterSwitch) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (prefs.immortalAnchorEnabled) {
            startAnchorNotification()
        }

        ensureListenerBound(applicationContext)
        scheduleHeartbeat(applicationContext, 5 * 60 * 1000L)
        handler.removeCallbacks(periodicCheck)
        handler.postDelayed(periodicCheck, 120_000L)
        return START_STICKY
    }

    private fun startAnchorNotification() {
        runCatching {
            val channelId = "auralis_immortal_v2"
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        "Auralis 24/7 Immortal Guard",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setShowBadge(false)
                        enableLights(false)
                        enableVibration(false)
                    }
                )
            }

            val notification = NotificationCompat.Builder(this, channelId)
                .setSmallIcon(R.drawable.ic_auralis_tile)
                .setContentTitle("Auralis • NAHIM")
                .setContentText("24/7 Immortal Shield Active")
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setOngoing(true)
                .setSilent(true)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(902, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(902, notification)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val prefs = AuralisPrefs(applicationContext)
        if (prefs.masterSwitch) {
            scheduleReviveNow(applicationContext, 400L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(periodicCheck)
        val prefs = AuralisPrefs(applicationContext)
        if (prefs.masterSwitch) {
            scheduleReviveNow(applicationContext, 500L)
        }
        super.onDestroy()
    }

    companion object {
        private const val REQ_REVIVE = 4401
        private const val REQ_HEARTBEAT = 4402
        @Volatile private var lastToggleRebindMs = 0L

        fun start(context: Context) {
            val prefs = AuralisPrefs(context)
            if (!prefs.masterSwitch) return
            val intent = Intent(context, ImmortalKeepAliveService::class.java)
            runCatching {
                if (prefs.immortalAnchorEnabled) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun ensureListenerBound(context: Context) {
            val prefs = AuralisPrefs(context)
            if (!prefs.masterSwitch) return
            if (!hasNotifAccess(context)) return

            val cn = ComponentName(context, AuralisListenerService::class.java)
            if (!AuralisListenerService.isListenerBound) {
                runCatching { NotificationListenerService.requestRebind(cn) }
                val now = SystemClock.elapsedRealtime()
                if (now - lastToggleRebindMs > 25_000L) {
                    lastToggleRebindMs = now
                    // Xiaomi/HyperOS আন-বাইন্ড করলে জোরপূর্বক রিকানেক্ট করা
                    runCatching {
                        val pm = context.packageManager
                        pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                        pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
                    }
                }
            }
        }

        private fun hasNotifAccess(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val cn = ComponentName(context, AuralisListenerService::class.java).flattenToString()
            return flat.split(":").any { TextUtils.equals(it, cn) }
        }

        fun scheduleReviveNow(context: Context, delayMs: Long) {
            scheduleAlarm(context, REQ_REVIVE, delayMs)
        }

        fun scheduleHeartbeat(context: Context, intervalMs: Long) {
            scheduleAlarm(context, REQ_HEARTBEAT, intervalMs)
        }

        private fun scheduleAlarm(context: Context, reqCode: Int, delayMs: Long) {
            runCatching {
                val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                val intent = Intent(context, ImmortalReviveReceiver::class.java)
                val pi = PendingIntent.getBroadcast(
                    context, reqCode, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val triggerAt = SystemClock.elapsedRealtime() + delayMs
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                    am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                } else {
                    am.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
                }
            }
        }
    }
}
