package com.example.notifications

import com.example.BoomApplication
import com.example.core.security.RedactedLogger
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Handles privacy-preserving FCM wake-up signals ONLY.
 * Push payloads never contain private message plaintext, chat history, or sensitive data.
 */
class BoomFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        RedactedLogger.d("FCM", "Refreshed wake-up token")
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val wakeType = data["wakeType"] ?: return
        val app = applicationContext as? BoomApplication ?: return

        when (wakeType) {
            "wake_call" -> {
                val callId = data["callId"] ?: return
                val callerUid = data["callerUid"] ?: return
                val callerName = data["callerAlias"] ?: "BOOM User"
                val callType = data["callType"] ?: "AUDIO"
                BoomNotificationHelper.showIncomingCallNotification(
                    context = applicationContext,
                    callId = callId,
                    callerUid = callerUid,
                    callerName = callerName,
                    callType = callType
                )
                app.ensureTransportConnected()
            }
            "wake_message" -> {
                // Connect WebSocket immediately to drain encrypted envelope from ephemeral queue and ACK
                app.ensureTransportConnected()
                BoomNotificationHelper.showMessageNotification(
                    context = applicationContext,
                    conversationId = data["conversationId"] ?: "inbox",
                    senderName = "BOOM",
                    previewText = "New encrypted message",
                    hideContentOnLockScreen = true
                )
            }
        }
    }
}
