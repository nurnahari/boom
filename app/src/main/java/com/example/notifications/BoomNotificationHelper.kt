package com.example.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

object BoomNotificationHelper {
    const val CHANNEL_MESSAGES = "boom_messages"
    const val CHANNEL_CALLS = "boom_calls"
    const val CHANNEL_MISSED_CALLS = "boom_missed_calls"
    const val CHANNEL_BACKUP = "boom_backup"

    const val EXTRA_NAV_CONVERSATION_ID = "extra_conv_id"
    const val EXTRA_INCOMING_CALL_ID = "extra_call_id"
    const val EXTRA_INCOMING_CALLER_NAME = "extra_caller_name"
    const val EXTRA_INCOMING_CALLER_UID = "extra_caller_uid"
    const val EXTRA_INCOMING_CALL_TYPE = "extra_call_type"
    const val EXTRA_CALL_ACTION = "extra_call_action"
    const val CALL_ACTION_ANSWER = "ANSWER"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val msgChannel = NotificationChannel(
            CHANNEL_MESSAGES,
            "BOOM Messages",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Encrypted messages and group chat alerts"
            enableVibration(true)
        }

        val ringtoneUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        val callChannel = NotificationChannel(
            CHANNEL_CALLS,
            "BOOM Calls",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Incoming and active audio/video calls"
            setSound(
                ringtoneUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val missedChannel = NotificationChannel(
            CHANNEL_MISSED_CALLS,
            "Missed Calls",
            NotificationManager.IMPORTANCE_DEFAULT
        )

        val backupChannel = NotificationChannel(
            CHANNEL_BACKUP,
            "Encrypted Backup",
            NotificationManager.IMPORTANCE_LOW
        )

        manager.createNotificationChannels(listOf(msgChannel, callChannel, missedChannel, backupChannel))
    }

    fun showMessageNotification(
        context: Context,
        conversationId: String,
        senderName: String,
        previewText: String,
        hideContentOnLockScreen: Boolean
    ) {
        if (!hasPostNotificationPermission(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAV_CONVERSATION_ID, conversationId)
        }
        val pi = PendingIntent.getActivity(
            context,
            conversationId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (hideContentOnLockScreen) "BOOM" else senderName)
            .setContentText(if (hideContentOnLockScreen) "New encrypted message" else previewText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setVisibility(
                if (hideContentOnLockScreen) NotificationCompat.VISIBILITY_PRIVATE
                else NotificationCompat.VISIBILITY_PUBLIC
            )
            .setContentIntent(pi)

        NotificationManagerCompat.from(context).notify(conversationId.hashCode(), builder.build())
    }

    fun showIncomingCallNotification(
        context: Context,
        callId: String,
        callerUid: String,
        callerName: String,
        callType: String
    ) {
        if (!hasPostNotificationPermission(context)) return
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_INCOMING_CALL_ID, callId)
            putExtra(EXTRA_INCOMING_CALLER_UID, callerUid)
            putExtra(EXTRA_INCOMING_CALLER_NAME, callerName)
            putExtra(EXTRA_INCOMING_CALL_TYPE, callType)
        }
        val fullScreenPi = PendingIntent.getActivity(
            context,
            callId.hashCode(),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val answerIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_INCOMING_CALL_ID, callId)
            putExtra(EXTRA_INCOMING_CALLER_UID, callerUid)
            putExtra(EXTRA_INCOMING_CALLER_NAME, callerName)
            putExtra(EXTRA_INCOMING_CALL_TYPE, callType)
            putExtra(EXTRA_CALL_ACTION, CALL_ACTION_ANSWER)
        }
        val answerPi = PendingIntent.getActivity(
            context,
            callId.hashCode() + 1,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(context, BoomCallActionReceiver::class.java).apply {
            action = BoomCallActionReceiver.ACTION_DECLINE_CALL
            putExtra(BoomCallActionReceiver.EXTRA_CALL_ID, callId)
        }
        val declinePi = PendingIntent.getBroadcast(
            context,
            callId.hashCode() + 2,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callerPerson = Person.Builder()
            .setName(callerName.ifBlank { "BOOM User" })
            .setImportant(true)
            .build()

        val callStyle = NotificationCompat.CallStyle.forIncomingCall(
            callerPerson,
            declinePi,
            answerPi
        ).setIsVideo(callType.equals("VIDEO", ignoreCase = true))

        val notification = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Incoming ${callType.lowercase()} call")
            .setContentText(callerName)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setAutoCancel(true)
            .addPerson(callerPerson)
            .setStyle(callStyle)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .build()

        NotificationManagerCompat.from(context).notify(callId.hashCode(), notification)
    }

    fun buildOngoingCallNotification(
        context: Context,
        callId: String,
        peerName: String,
        isVideo: Boolean
    ): Notification {
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val tapPi = PendingIntent.getActivity(
            context,
            100,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hangupIntent = Intent(context, BoomCallActionReceiver::class.java).apply {
            action = BoomCallActionReceiver.ACTION_HANGUP_CALL
            putExtra(BoomCallActionReceiver.EXTRA_CALL_ID, callId)
        }
        val hangupPi = PendingIntent.getBroadcast(
            context,
            101,
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val peerPerson = Person.Builder()
            .setName(peerName.ifBlank { "BOOM Call" })
            .setImportant(true)
            .build()

        val callStyle = NotificationCompat.CallStyle.forOngoingCall(peerPerson, hangupPi)
            .setIsVideo(isVideo)

        return NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(if (isVideo) "BOOM Video Call" else "BOOM Audio Call")
            .setContentText("Connected with $peerName")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setSilent(true)
            .addPerson(peerPerson)
            .setStyle(callStyle)
            .setContentIntent(tapPi)
            .build()
    }

    fun showMissedCallNotification(context: Context, callerName: String, callType: String) {
        if (!hasPostNotificationPermission(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_MISSED_CALLS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Missed ${callType.lowercase()} call")
            .setContentText(callerName)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(callerName.hashCode() + 99, notification)
    }

    fun showBackupNotification(context: Context, title: String, body: String) {
        if (!hasPostNotificationPermission(context)) return
        val notification = NotificationCompat.Builder(context, CHANNEL_BACKUP)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(4040, notification)
    }

    fun cancelCallNotification(context: Context, callId: String) {
        NotificationManagerCompat.from(context).cancel(callId.hashCode())
    }

    private fun hasPostNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}
