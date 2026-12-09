package com.example.tippscores.push

import com.example.tippscores.data.local.AppLog
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/** Fogadja a Google push-üzeneteket (a szerver gól-, lap- és meccsállapot-értesítéseit). */
class TippFirebaseService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val prefs = PushPrefs(this)
        prefs.token = token
        if (prefs.ready) PushSync.syncAsync(this, force = true)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        try {
            PushReceiver.handle(this, message.data)
        } catch (e: Exception) {
            AppLog.warn("TippFirebaseService", e)
        }
    }
}
