package com.auralis.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.auralis.app.data.AuralisPrefs
import com.auralis.app.security.AntiTheftManager

class AntiTheftSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val prefs = AuralisPrefs(context)
        if (!prefs.antiTheftSmsEnabled) return

        val secret = prefs.antiTheftSecretCode.trim()
        if (secret.length < 4) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        for (sms in messages) {
            val body = sms.messageBody ?: continue
            val sender = sms.originatingAddress ?: "Unknown"
            if (body.contains("${secret}_STOP", ignoreCase = true)) {
                AntiTheftManager.stopSiren(context)
                break
            } else if (body.contains(secret, ignoreCase = true)) {
                AntiTheftManager.triggerFullTheftProtocol(context, "Secret SMS from $sender")
                break
            }
        }
    }
}
