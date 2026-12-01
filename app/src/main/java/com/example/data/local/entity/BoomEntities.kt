package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
enum class MessageType {
    TEXT, IMAGE, VIDEO, VOICE, AUDIO, DOCUMENT, SYSTEM
}

@Serializable
enum class DeliveryStatus {
    SENDING, SENT, DELIVERED, READ, FAILED
}

@Serializable
enum class GroupRole {
    ADMIN, MEMBER
}

@Serializable
enum class CallType {
    AUDIO, VIDEO
}

@Serializable
enum class CallDirection {
    INCOMING, OUTGOING, MISSED
}

@Serializable
enum class CallOutcome {
    CONNECTED, MISSED, REJECTED, FAILED
}

@Serializable
@Entity(tableName = "local_profile")
data class LocalProfileEntity(
    @PrimaryKey val uid: String,
    val boomId: String,
    val phoneNumber: String,
    val displayName: String,
    val about: String,
    val avatarLocalPath: String? = null,
    val publicKeyBase64: String = "",
    val isOnline: Boolean = true,
    val lastSeenAt: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "contacts",
    indices = [Index(value = ["phoneNumber"], unique = true), Index(value = ["boomUserId"])]
)
data class ContactEntity(
    @PrimaryKey val contactId: String,
    val displayName: String,
    val phoneNumber: String,
    val phoneHash: String,
    val boomUserId: String? = null,
    val avatarLocalPath: String? = null,
    val about: String = "",
    val publicKeyBase64: String? = null,
    val isRegisteredOnBoom: Boolean = false,
    val isBlocked: Boolean = false,
    val isOnline: Boolean = false,
    val lastSeenAt: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "conversations",
    indices = [Index(value = ["lastMessageAt"]), Index(value = ["peerUserId"])]
)
data class ConversationEntity(
    @PrimaryKey val conversationId: String,
    val isGroup: Boolean = false,
    val peerUserId: String? = null,
    val peerPhoneNumber: String? = null,
    val title: String,
    val avatarLocalPath: String? = null,
    val lastMessageId: String? = null,
    val lastMessagePreview: String = "",
    val lastMessageAt: Long = System.currentTimeMillis(),
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isMuted: Boolean = false,
    val muteUntilAt: Long? = null,
    val draftText: String = "",
    val isTyping: Boolean = false
)

@Serializable
@Entity(
    tableName = "group_participants",
    indices = [Index(value = ["conversationId"])]
)
data class GroupParticipantEntity(
    @PrimaryKey val participantKey: String, // "${conversationId}_${userId}"
    val conversationId: String,
    val userId: String,
    val displayName: String,
    val phoneNumber: String,
    val role: GroupRole = GroupRole.MEMBER,
    val joinedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "messages",
    indices = [Index(value = ["conversationId", "timestamp"])]
)
data class MessageEntity(
    @PrimaryKey val messageId: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val type: MessageType = MessageType.TEXT,
    val body: String = "",
    val mediaLocalPath: String? = null,
    val mediaMimeType: String? = null,
    val mediaFileName: String? = null,
    val mediaSizeBytes: Long = 0L,
    val mediaDurationSec: Int = 0,
    val replyToMessageId: String? = null,
    val replyToPreview: String? = null,
    val forwardedFrom: String? = null,
    val reactionsJson: String = "{}", // JSON map of emoji -> count or userId->emoji
    val deliveryStatus: DeliveryStatus = DeliveryStatus.SENDING,
    val isEdited: Boolean = false,
    val isDeleted: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "call_records",
    indices = [Index(value = ["timestamp"])]
)
data class CallRecordEntity(
    @PrimaryKey val callId: String,
    val peerUserId: String,
    val peerName: String,
    val peerPhone: String,
    val conversationId: String? = null,
    val isGroup: Boolean = false,
    val callType: CallType = CallType.AUDIO,
    val direction: CallDirection = CallDirection.OUTGOING,
    val outcome: CallOutcome = CallOutcome.CONNECTED,
    val durationSeconds: Int = 0,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "media_items",
    indices = [Index(value = ["conversationId"]), Index(value = ["createdAt"])]
)
data class MediaItemEntity(
    @PrimaryKey val mediaId: String,
    val messageId: String,
    val conversationId: String,
    val mediaType: MessageType,
    val localPath: String,
    val fileName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationSec: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
