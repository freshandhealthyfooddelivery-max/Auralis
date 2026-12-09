package com.auralis.app.service

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.auralis.app.data.AuralisPrefs
import java.util.concurrent.TimeUnit

class HealthWatchdogWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val prefs = AuralisPrefs(applicationContext)
        if (prefs.masterSwitch) {
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(applicationContext, AuralisListenerService::class.java)
                )
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "auralis_nahim_watchdog"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<HealthWatchdogWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
