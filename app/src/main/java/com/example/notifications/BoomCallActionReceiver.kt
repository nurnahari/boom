package com.example.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.BoomApplication
import com.example.core.security.RedactedLogger

/**
 * Handles background CallStyle notification actions (Decline and Hang Up)
 * without violating Android 12+ notification trampoline restrictions.
 */
class BoomCallActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DECLINE_CALL = "com.example.boom.ACTION_DECLINE_CALL"
        const val ACTION_HANGUP_CALL = "com.example.boom.ACTION_HANGUP_CALL"
        const val EXTRA_CALL_ID = "extra_call_id"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val app = context.applicationContext as? BoomApplication ?: return
        val callId = intent?.getStringExtra(EXTRA_CALL_ID)
        when (intent?.action) {
            ACTION_DECLINE_CALL -> {
                RedactedLogger.d("CallAction", "Declining call from notification")
                if (!callId.isNullOrBlank()) {
                    BoomNotificationHelper.cancelCallNotification(context, callId)
                }
                app.webRtcManager.rejectIncomingCall()
            }
            ACTION_HANGUP_CALL -> {
                RedactedLogger.d("CallAction", "Hanging up call from notification")
                if (!callId.isNullOrBlank()) {
                    BoomNotificationHelper.cancelCallNotification(context, callId)
                }
                app.webRtcManager.endCall()
            }
        }
    }
}
