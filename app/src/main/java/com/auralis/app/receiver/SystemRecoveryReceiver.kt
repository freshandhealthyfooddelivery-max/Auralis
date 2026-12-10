package com.auralis.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.service.HealthWatchdogWorker
import com.auralis.app.service.ImmortalKeepAliveService

class SystemRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = AuralisPrefs(context)
        if (prefs.masterSwitch) {
            ImmortalKeepAliveService.start(context)
            ImmortalKeepAliveService.ensureListenerBound(context)
            HealthWatchdogWorker.schedule(context)
            ImmortalKeepAliveService.scheduleHeartbeat(context, 5 * 60 * 1000L)
        }
    }
}
