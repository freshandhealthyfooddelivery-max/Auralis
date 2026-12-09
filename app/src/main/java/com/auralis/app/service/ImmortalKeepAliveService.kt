package com.auralis.app.service

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationCompat
import com.auralis.app.R
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.receiver.ImmortalReviveReceiver

class ImmortalKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = AuralisPrefs(applicationContext)
        if (!prefs.masterSwitch) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (prefs.immortalAnchorEnabled) {
            startMinimalAnchorNotification()
        }

        runCatching {
            NotificationListenerService.requestRebind(
                ComponentName(applicationContext, AuralisListenerService::class.java)
            )
        }
        scheduleHeartbeat(applicationContext, 10 * 60 * 1000L)
        return START_STICKY
    }

    private fun startMinimalAnchorNotification() {
        runCatching {
            val channelId = "auralis_immortal_guard"
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(channelId) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        "Auralis 24/7 Guard (Can Hide)",
                        NotificationManager.IMPORTANCE_MIN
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
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setOngoing(true)
                .setSilent(true)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(901, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(901, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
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
        val prefs = AuralisPrefs(applicationContext)
        if (prefs.masterSwitch) {
            scheduleReviveNow(applicationContext, 600L)
        }
        super.onDestroy()
    }

    companion object {
        private const val REQ_REVIVE = 4401
        private const val REQ_HEARTBEAT = 4402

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
