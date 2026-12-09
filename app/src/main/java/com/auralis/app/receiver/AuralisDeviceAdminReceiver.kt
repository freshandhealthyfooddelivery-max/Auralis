package com.auralis.app.receiver

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.security.AntiTheftManager

class AuralisDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onPasswordFailed(context: Context, intent: Intent, user: UserHandle) {
        super.onPasswordFailed(context, intent, user)
        val prefs = AuralisPrefs(context)
        if (!prefs.antiTheftWrongPinEnabled) return

        val now = System.currentTimeMillis()
        if (now - prefs.lastWrongPinMs > 5 * 60_000L) {
            prefs.wrongPinCount = 0
        }
        prefs.lastWrongPinMs = now
        val count = prefs.wrongPinCount + 1
        prefs.wrongPinCount = count

        if (count >= prefs.maxWrongPinAttempts) {
            prefs.wrongPinCount = 0
            AntiTheftManager.triggerFullTheftProtocol(context, "$count Wrong Unlock Attempts")
        }
    }

    override fun onPasswordSucceeded(context: Context, intent: Intent, user: UserHandle) {
        super.onPasswordSucceeded(context, intent, user)
        val prefs = AuralisPrefs(context)
        prefs.wrongPinCount = 0
    }
}
