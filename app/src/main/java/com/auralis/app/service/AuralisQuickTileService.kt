package com.auralis.app.service

import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.auralis.app.data.AuralisPrefs

class AuralisQuickTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val prefs = AuralisPrefs(this)
        prefs.masterSwitch = !prefs.masterSwitch
        if (prefs.masterSwitch) {
            runCatching {
                NotificationListenerService.requestRebind(
                    ComponentName(this, AuralisListenerService::class.java)
                )
            }
            ImmortalKeepAliveService.start(this)
            HealthWatchdogWorker.schedule(this)
        }
        updateTile()
    }

    private fun updateTile() {
        val prefs = AuralisPrefs(this)
        qsTile?.apply {
            state = if (prefs.masterSwitch) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = if (prefs.masterSwitch) "Auralis ON" else "Auralis OFF"
            updateTile()
        }
    }
}
