package com.auralis.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.service.notification.NotificationListenerService
import android.widget.RemoteViews
import com.auralis.app.MainActivity
import com.auralis.app.R
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.engine.MasterAudioPipeline
import com.auralis.app.service.AuralisListenerService
import com.auralis.app.service.HealthWatchdogWorker
import com.auralis.app.service.ImmortalKeepAliveService

class AuralisWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateWidget(context, appWidgetManager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_MASTER) {
            val prefs = AuralisPrefs(context)
            prefs.masterSwitch = !prefs.masterSwitch
            if (prefs.masterSwitch) {
                runCatching {
                    NotificationListenerService.requestRebind(
                        ComponentName(context, AuralisListenerService::class.java)
                    )
                }
                ImmortalKeepAliveService.start(context)
                HealthWatchdogWorker.schedule(context)
            } else {
                MasterAudioPipeline.stopAll(null)
                runCatching { context.stopService(Intent(context, ImmortalKeepAliveService::class.java)) }
            }
            refreshAll(context)
        }
    }

    companion object {
        private const val ACTION_TOGGLE_MASTER = "com.auralis.app.ACTION_TOGGLE_MASTER"

        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AuralisWidgetProvider::class.java))
            for (id in ids) {
                updateWidget(context, mgr, id)
            }
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int) {
            val prefs = AuralisPrefs(context)
            val isOn = prefs.masterSwitch
            val count = prefs.getTotalSpokenCount()
            val activeSched = prefs.getActiveScheduleNow()

            val views = RemoteViews(context.packageName, R.layout.widget_auralis)
            val statusStr = when {
                !isOn -> "Standby • Spoken: $count"
                activeSched != null -> "24/7 Running • Voice Off (${activeSched.label})"
                else -> "Active 24/7 • Spoken: $count"
            }
            views.setTextViewText(R.id.widget_status, statusStr)
            views.setTextViewText(R.id.widget_toggle_btn, if (isOn) "ON" else "OFF")
            views.setTextColor(
                R.id.widget_toggle_btn,
                when {
                    !isOn -> Color.parseColor("#94A3B8")
                    activeSched != null -> Color.parseColor("#FBBF24")
                    else -> Color.parseColor("#38BDF8")
                }
            )

            val openIntent = Intent(context, MainActivity::class.java)
            val openPi = PendingIntent.getActivity(
                context,
                10,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPi)

            val toggleIntent = Intent(context, AuralisWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_MASTER
            }
            val togglePi = PendingIntent.getBroadcast(
                context,
                11,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_toggle_btn, togglePi)

            mgr.updateAppWidget(widgetId, views)
        }
    }
}
