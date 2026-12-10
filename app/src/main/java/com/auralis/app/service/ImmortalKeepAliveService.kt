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
import com.auralis.app.MainActivity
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
                if (prefs.immortalAnchorEnabled) {
                    startAnchorNotification(prefs)
                }
                handler.postDelayed(this, 90_000L)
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
            startAnchorNotification(prefs)
        }

        ensureListenerBound(applicationContext)
        scheduleHeartbeat(applicationContext, 5 * 60 * 1000L)
        handler.removeCallbacks(periodicCheck)
        handler.postDelayed(periodicCheck, 90_000L)
        return START_STICKY
    }

    private fun startAnchorNotification(prefs: AuralisPrefs) {
        runCatching {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Auralis 24/7 Immortal Guard",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        setShowBadge(false)
                        enableLights(false)
                        enableVibration(false)
                        setSound(null, null)
                    }
                )
            }

            val openIntent = Intent(this, MainActivity::class.java)
            val openPi = PendingIntent.getActivity(
                this,
                901,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val activeSchedule = prefs.getActiveScheduleNow()
            val statusText = if (activeSchedule != null) {
                "Running 24/7 • Voice Off (${activeSchedule.label} until ${AuralisPrefs.formatTime12h(activeSchedule.endHour, activeSchedule.endMinute)})"
            } else {
                "24/7 Immortal Shield Active"
            }

            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_auralis_tile)
                .setContentTitle("Auralis • NAHIM")
                .setContentText(statusText)
                .setContentIntent(openPi)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setOngoing(true)
                .setSilent(true)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Combines specialUse + mediaPlayback for Android 17 Background Audio WIU capability;
                // falls back gracefully to specialUse if launched from a restricted background trigger.
                runCatching {
                    startForeground(
                        NOTIF_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                }.onFailure {
                    startForeground(
                        NOTIF_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                }
            } else {
                startForeground(NOTIF_ID, notification)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val prefs = AuralisPrefs(applicationContext)
        if (prefs.masterSwitch) {
            scheduleReviveNow(applicationContext, 450L)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        handler.removeCallbacks(periodicCheck)
        val prefs = AuralisPrefs(applicationContext)
        if (prefs.masterSwitch) {
            scheduleReviveNow(applicationContext, 550L)
        }
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "auralis_immortal_guard"
        private const val NOTIF_ID = 902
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

        fun refreshNotification(context: Context) {
            val prefs = AuralisPrefs(context)
            if (prefs.masterSwitch && prefs.immortalAnchorEnabled) {
                start(context)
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
                if (now - lastToggleRebindMs > 30_000L) {
                    lastToggleRebindMs = now
                    runCatching {
                        val pm = context.packageManager
                        pm.setComponentEnabledSetting(
                            cn,
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                            PackageManager.DONT_KILL_APP
                        )
                        pm.setComponentEnabledSetting(
                            cn,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }
                }
            }
        }

        private fun hasNotifAccess(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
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
                    context,
                    reqCode,
                    intent,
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
