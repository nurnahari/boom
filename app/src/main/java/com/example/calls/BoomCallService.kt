package com.example.calls

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.notifications.BoomNotificationHelper

class BoomCallService : Service() {

    companion object {
        const val EXTRA_CALL_ID = "call_id"
        const val EXTRA_PEER_NAME = "peer_name"
        const val EXTRA_IS_VIDEO = "is_video"
        private const val ONGOING_NOTIFICATION_ID = 7001
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val callId = intent?.getStringExtra(EXTRA_CALL_ID) ?: "active_call"
        val peerName = intent?.getStringExtra(EXTRA_PEER_NAME) ?: "BOOM Call"
        val isVideo = intent?.getBooleanExtra(EXTRA_IS_VIDEO, false) ?: false

        val notification = BoomNotificationHelper.buildOngoingCallNotification(
            context = this,
            callId = callId,
            peerName = peerName,
            isVideo = isVideo
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val fgsType = if (isVideo && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else 0
            if (fgsType != 0) {
                startForeground(ONGOING_NOTIFICATION_ID, notification, fgsType)
            } else {
                startForeground(ONGOING_NOTIFICATION_ID, notification)
            }
        } else {
            startForeground(ONGOING_NOTIFICATION_ID, notification)
        }

        return START_NOT_STICKY
    }
}
