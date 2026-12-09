package com.auralis.app.receiver

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.service.AuralisListenerService
import com.auralis.app.service.HealthWatchdogWorker
import com.auralis.app.service.ImmortalKeepAliveService

class SystemRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = AuralisPrefs(context)
        if (prefs.masterSwitch) {
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(context, AuralisListenerService::class.java)
                )
            }
            HealthWatchdogWorker.schedule(context)
            ImmortalKeepAliveService.start(context)
            ImmortalKeepAliveService.scheduleHeartbeat(context, 10 * 60 * 1000L)
        }
    }
}
