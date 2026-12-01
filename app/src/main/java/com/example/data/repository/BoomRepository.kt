package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.util.Base64
import com.example.auth.CountryCodes
import com.example.core.security.E2eeCryptoManager
import com.example.core.security.KeystoreManager
import com.example.core.security.RedactedLogger
import com.example.data.local.BoomDatabase
import com.example.data.local.BoomPreferences
import com.example.data.local.PrivateMediaStorage
import com.example.data.local.entity.CallDirection
import com.example.data.local.entity.CallOutcome
import com.example.data.local.entity.CallRecordEntity
import com.example.data.local.entity.CallType
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.ConversationEntity
import com.example.data.local.entity.DeliveryStatus
import com.example.data.local.entity.GroupParticipantEntity
import com.example.data.local.entity.GroupRole
import com.example.data.local.entity.LocalProfileEntity
import com.example.data.local.entity.MediaItemEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.MessageType
import com.example.network.BoomTransportClient
import com.example.network.TransportEvent
import com.example.network.WireEnvelope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class BoomRepository(
    private val context: Context,
    val db: BoomDatabase,
    val preferences: BoomPreferences,
    val mediaStorage: PrivateMediaStorage,
    val crypto: E2eeCryptoManager,
    val transport: BoomTransportClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    val profileFlow: Flow<LocalProfileEntity?> = db.profileDao().observeProfile()
    val activeConversationsFlow: Flow<List<ConversationEntity>> = db.conversationDao().observeActiveConversations()
    val archivedConversationsFlow: Flow<List<ConversationEntity>> = db.conversationDao().observeArchivedConversations()
    val contactsFlow: Flow<List<ContactEntity>> = db.contactDao().observeContacts()
    val blockedContactsFlow: Flow<List<ContactEntity>> = db.contactDao().observeBlockedContacts()
    val callHistoryFlow: Flow<List<CallRecordEntity>> = db.callRecordDao().observeCallHistory()
    val allMediaFlow: Flow<List<MediaItemEntity>> = db.mediaDao().observeAllMedia()

    init {
        observeTransportEvents()
    }

    private fun observeTransportEvents() {
        scope.launch {
            transport.events.collect { event ->
                when (event) {
                    is TransportEvent.EncryptedMessageReceived -> handleIncomingEnvelope(event.envelope)
                    is TransportEvent.DeliveryAck -> {
                        val mapped = DeliveryStatus.entries.firstOrNull { it.name == event.status }
                            ?: DeliveryStatus.DELIVERED
                        db.messageDao().updateDeliveryStatus(event.messageId, mapped)
                    }
                    is TransportEvent.TypingChanged -> {
                        db.conversationDao().setTyping(event.conversationId, event.isTyping)
                    }
                    is TransportEvent.PresenceChanged -> {
                        val existing = db.contactDao().findContactByUserOrPhone(event.uid, null)
                        if (existing != null) {
                            db.contactDao().upsertContact(
                                existing.copy(isOnline = event.online, lastSeenAt = event.lastSeenAt)
                            )
                        }
                    }
                    is TransportEvent.CallSignalReceived -> Unit // Handled by CallManager
                }
            }
        }
    }

    private suspend fun handleIncomingEnvelope(env: WireEnvelope) {
        val messageId = env.messageId ?: UUID.randomUUID().toString()
        val convId = env.conversationId ?: env.senderUid ?: return
        val senderUid = env.senderUid ?: return

        val senderContact = db.contactDao().findContactByUserOrPhone(senderUid, env.senderPhone)
        if (senderContact?.isBlocked == true) {
            return
        }

        val senderPubKey = env.senderPublicKey ?: senderContact?.publicKeyBase64
        val decryptedBody = if (!env.ciphertextBase64.isNullOrBlank() && !senderPubKey.isNullOrBlank()) {
            try {
                crypto.decryptFromPeer(senderPubKey, env.ciphertextBase64)
            } catch (e: Exception) {
                RedactedLogger.w("E2EE", "Unable to decrypt incoming message envelope")
                "[Encrypted message — key mismatch]"
            }
        } else {
            env.ciphertextBase64 ?: ""
        }

        var localMediaPath: String? = null
        var mediaSize = 0L
        val msgType = MessageType.entries.firstOrNull { it.name == env.messageType } ?: MessageType.TEXT
        if (!env.mediaBase64.isNullOrBlank()) {
            try {
                val rawBytes = Base64.decode(env.mediaBase64, Base64.NO_WRAP)
                val outFile = mediaStorage.writeRawBytes(
                    env.mediaFileName ?: "media_${System.currentTimeMillis()}",
                    rawBytes
                )
                localMediaPath = outFile.absolutePath
                mediaSize = outFile.length()
            } catch (e: Exception) {
                RedactedLogger.w("Media", "Failed storing incoming media attachment")
            }
        }

        val message = MessageEntity(
            messageId = messageId,
            conversationId = convId,
            senderId = senderUid,
            senderName = env.senderName ?: senderContact?.displayName ?: (env.senderPhone ?: "BOOM User"),
            type = msgType,
            body = decryptedBody,
            mediaLocalPath = localMediaPath,
            mediaMimeType = env.mediaMimeType,
            mediaFileName = env.mediaFileName,
            mediaSizeBytes = mediaSize,
            replyToMessageId = env.replyToMessageId,
            deliveryStatus = DeliveryStatus.DELIVERED,
            timestamp = env.timestamp
        )
        db.messageDao().insertMessage(message)

        if (localMediaPath != null) {
            db.mediaDao().insertMedia(
                MediaItemEntity(
                    mediaId = UUID.randomUUID().toString(),
                    messageId = messageId,
                    conversationId = convId,
                    mediaType = msgType,
                    localPath = localMediaPath,
                    fileName = env.mediaFileName ?: "attachment",
                    mimeType = env.mediaMimeType ?: "application/octet-stream",
                    sizeBytes = mediaSize,
                    createdAt = env.timestamp
                )
            )
        }

        val existingConv = db.conversationDao().getConversationOnce(convId)
        val preview = buildMessagePreview(msgType, decryptedBody, env.mediaFileName)
        db.conversationDao().upsertConversation(
            existingConv?.copy(
                lastMessageId = messageId,
                lastMessagePreview = preview,
                lastMessageAt = env.timestamp,
                unreadCount = existingConv.unreadCount + 1,
                isTyping = false
            ) ?: ConversationEntity(
                conversationId = convId,
                isGroup = env.isGroup,
                peerUserId = if (env.isGroup) null else senderUid,
                peerPhoneNumber = env.senderPhone,
                title = env.groupTitle ?: env.senderName ?: senderContact?.displayName ?: (env.senderPhone ?: "BOOM Chat"),
                lastMessageId = messageId,
                lastMessagePreview = preview,
                lastMessageAt = env.timestamp,
                unreadCount = 1
            )
        )

        // Immediately send ACK so companion server deletes the ephemeral queued envelope
        transport.sendDeliveryAck(messageId, senderUid, DeliveryStatus.DELIVERED.name)
    }

    suspend fun saveLocalProfile(
        uid: String,
        phoneNumber: String,
        displayName: String,
        about: String,
        avatarUri: Uri? = null,
        existingAvatarPath: String? = null
    ): LocalProfileEntity {
        val existing = db.profileDao().getProfileOnce()
        val pubKey = crypto.getOrCreateIdentityPublicKeyBase64()
        val storedAvatar = if (avatarUri != null) {
            mediaStorage.importFromUri(avatarUri, compressImage = true).localPath
        } else {
            existingAvatarPath ?: existing?.avatarLocalPath
        }
        val boomId = existing?.boomId ?: "BOOM-${uid.take(6).uppercase()}"
        val profile = LocalProfileEntity(
            uid = uid,
            boomId = boomId,
            phoneNumber = phoneNumber,
            displayName = displayName.trim(),
            about = about.trim().ifBlank { "Available on BOOM" },
            avatarLocalPath = storedAvatar,
            publicKeyBase64 = pubKey,
            isOnline = true,
            lastSeenAt = System.currentTimeMillis(),
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        db.profileDao().upsertProfile(profile)
        return profile
    }

    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        db.conversationDao().observeConversation(conversationId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeMessages(conversationId)

    fun observeGroupParticipants(conversationId: String): Flow<List<GroupParticipantEntity>> =
        db.groupParticipantDao().observeParticipants(conversationId)

    fun observeConversationMedia(conversationId: String): Flow<List<MediaItemEntity>> =
        db.mediaDao().observeConversationMedia(conversationId)

    suspend fun getOrCreateDirectConversation(contact: ContactEntity): ConversationEntity {
        val convId = contact.boomUserId ?: "direct_${KeystoreManager.sha256Hex(contact.phoneNumber).take(16)}"
        val existing = db.conversationDao().getConversationOnce(convId)
        if (existing != null) return existing
        val created = ConversationEntity(
            conversationId = convId,
            isGroup = false,
            peerUserId = contact.boomUserId,
            peerPhoneNumber = contact.phoneNumber,
            title = contact.displayName,
            avatarLocalPath = contact.avatarLocalPath,
            lastMessagePreview = "",
            lastMessageAt = System.currentTimeMillis()
        )
        db.conversationDao().upsertConversation(created)
        return created
    }

    suspend fun createGroupConversation(
        title: String,
        participantIds: List<ContactEntity>,
        photoUri: Uri? = null
    ): ConversationEntity {
        val me = db.profileDao().getProfileOnce()
        val convId = "grp_${UUID.randomUUID().toString().take(12)}"
        val avatarPath = photoUri?.let { mediaStorage.importFromUri(it, compressImage = true).localPath }
        val conv = ConversationEntity(
            conversationId = convId,
            isGroup = true,
            title = title.trim(),
            avatarLocalPath = avatarPath,
            lastMessagePreview = "Encrypted group created",
            lastMessageAt = System.currentTimeMillis()
        )
        db.conversationDao().upsertConversation(conv)

        val participants = mutableListOf<GroupParticipantEntity>()
        if (me != null) {
            participants.add(
                GroupParticipantEntity(
                    participantKey = "${convId}_${me.uid}",
                    conversationId = convId,
                    userId = me.uid,
                    displayName = me.displayName,
                    phoneNumber = me.phoneNumber,
                    role = GroupRole.ADMIN
                )
            )
        }
        participantIds.forEach { contact ->
            val uid = contact.boomUserId ?: contact.contactId
            participants.add(
                GroupParticipantEntity(
                    participantKey = "${convId}_$uid",
                    conversationId = convId,
                    userId = uid,
                    displayName = contact.displayName,
                    phoneNumber = contact.phoneNumber,
                    role = GroupRole.MEMBER
                )
            )
        }
        db.groupParticipantDao().upsertParticipants(participants)

        val sysMsg = MessageEntity(
            messageId = UUID.randomUUID().toString(),
            conversationId = convId,
            senderId = me?.uid ?: "system",
            senderName = "BOOM",
            type = MessageType.SYSTEM,
            body = "End-to-end encrypted group \"$title\" created with ${participants.size} participants.",
            deliveryStatus = DeliveryStatus.READ
        )
        db.messageDao().insertMessage(sysMsg)
        return conv
    }

    suspend fun addGroupParticipants(conversationId: String, contacts: List<ContactEntity>) {
        val newEntries = contacts.map { contact ->
            val uid = contact.boomUserId ?: contact.contactId
            GroupParticipantEntity(
                participantKey = "${conversationId}_$uid",
                conversationId = conversationId,
                userId = uid,
                displayName = contact.displayName,
                phoneNumber = contact.phoneNumber,
                role = GroupRole.MEMBER
            )
        }
        db.groupParticipantDao().upsertParticipants(newEntries)
    }

    suspend fun updateGroupParticipantRole(conversationId: String, userId: String, role: GroupRole) {
        db.groupParticipantDao().updateRole(conversationId, userId, role)
    }

    suspend fun removeGroupParticipant(conversationId: String, userId: String) {
        db.groupParticipantDao().removeParticipant(conversationId, userId)
    }

    suspend fun leaveGroup(conversationId: String) {
        val me = db.profileDao().getProfileOnce() ?: return
        db.groupParticipantDao().removeParticipant(conversationId, me.uid)
        val sysMsg = MessageEntity(
            messageId = UUID.randomUUID().toString(),
            conversationId = conversationId,
            senderId = me.uid,
            senderName = "BOOM",
            type = MessageType.SYSTEM,
            body = "${me.displayName} left the group.",
            deliveryStatus = DeliveryStatus.READ
        )
        db.messageDao().insertMessage(sysMsg)
    }

    suspend fun sendTextMessage(
        conversationId: String,
        text: String,
        replyTo: MessageEntity? = null,
        forwardedFrom: String? = null
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        sendMessageInternal(
            conversationId = conversationId,
            type = MessageType.TEXT,
            body = trimmed,
            replyTo = replyTo,
            forwardedFrom = forwardedFrom
        )
    }

    suspend fun sendMediaUriMessage(
        conversationId: String,
        uri: Uri,
        messageType: MessageType,
        caption: String = "",
        durationSec: Int = 0
    ) {
        val stored = mediaStorage.importFromUri(
            uri = uri,
            compressImage = messageType == MessageType.IMAGE
        )
        sendMessageInternal(
            conversationId = conversationId,
            type = messageType,
            body = caption.trim(),
            mediaLocalPath = stored.localPath,
            mediaMimeType = stored.mimeType,
            mediaFileName = stored.fileName,
            mediaSizeBytes = stored.sizeBytes,
            mediaDurationSec = durationSec
        )
    }

    suspend fun sendVoiceFileMessage(
        conversationId: String,
        voiceFile: File,
        durationSec: Int
    ) {
        if (!voiceFile.exists() || voiceFile.length() == 0L) return
        sendMessageInternal(
            conversationId = conversationId,
            type = MessageType.VOICE,
            body = "",
            mediaLocalPath = voiceFile.absolutePath,
            mediaMimeType = "audio/mp4",
            mediaFileName = voiceFile.name,
            mediaSizeBytes = voiceFile.length(),
            mediaDurationSec = durationSec
        )
    }

    private suspend fun sendMessageInternal(
        conversationId: String,
        type: MessageType,
        body: String,
        mediaLocalPath: String? = null,
        mediaMimeType: String? = null,
        mediaFileName: String? = null,
        mediaSizeBytes: Long = 0L,
        mediaDurationSec: Int = 0,
        replyTo: MessageEntity? = null,
        forwardedFrom: String? = null
    ) {
        val me = db.profileDao().getProfileOnce() ?: return
        val conv = db.conversationDao().getConversationOnce(conversationId) ?: return
        val messageId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        val message = MessageEntity(
            messageId = messageId,
            conversationId = conversationId,
            senderId = me.uid,
            senderName = me.displayName,
            type = type,
            body = body,
            mediaLocalPath = mediaLocalPath,
            mediaMimeType = mediaMimeType,
            mediaFileName = mediaFileName,
            mediaSizeBytes = mediaSizeBytes,
            mediaDurationSec = mediaDurationSec,
            replyToMessageId = replyTo?.messageId,
            replyToPreview = replyTo?.let { "${it.senderName}: ${it.body.ifBlank { it.mediaFileName ?: it.type.name }}" },
            forwardedFrom = forwardedFrom,
            deliveryStatus = DeliveryStatus.SENDING,
            timestamp = now
        )
        db.messageDao().insertMessage(message)

        if (mediaLocalPath != null) {
            db.mediaDao().insertMedia(
                MediaItemEntity(
                    mediaId = UUID.randomUUID().toString(),
                    messageId = messageId,
                    conversationId = conversationId,
                    mediaType = type,
                    localPath = mediaLocalPath,
                    fileName = mediaFileName ?: "attachment",
                    mimeType = mediaMimeType ?: "application/octet-stream",
                    sizeBytes = mediaSizeBytes,
                    durationSec = mediaDurationSec,
                    createdAt = now
                )
            )
        }

        val preview = buildMessagePreview(type, body, mediaFileName)
        db.conversationDao().upsertConversation(
            conv.copy(
                lastMessageId = messageId,
                lastMessagePreview = preview,
                lastMessageAt = now
            )
        )

        // Dispatch encrypted envelope via companion transport if peer/group has transport target
        val peerContact = conv.peerUserId?.let { db.contactDao().findContactByUserOrPhone(it, conv.peerPhoneNumber) }
        val peerPubKey = peerContact?.publicKeyBase64
        val ciphertext = if (!peerPubKey.isNullOrBlank()) {
            crypto.encryptForPeer(peerPubKey, body)
        } else {
            body
        }

        val recipientUids = if (conv.isGroup) {
            db.groupParticipantDao().observeParticipants(conversationId).first()
                .map { it.userId }
                .filter { it != me.uid }
        } else null

        val mediaB64 = if (mediaLocalPath != null && mediaSizeBytes in 1..(2 * 1024 * 1024)) {
            try {
                Base64.encodeToString(File(mediaLocalPath).readBytes(), Base64.NO_WRAP)
            } catch (_: Exception) {
                null
            }
        } else null

        val dispatched = transport.sendEnvelope(
            WireEnvelope(
                type = "message",
                messageId = messageId,
                conversationId = conversationId,
                senderUid = me.uid,
                senderPhone = me.phoneNumber,
                senderName = me.displayName,
                senderPublicKey = crypto.getOrCreateIdentityPublicKeyBase64(),
                recipientUid = conv.peerUserId,
                recipientUids = recipientUids,
                isGroup = conv.isGroup,
                groupTitle = if (conv.isGroup) conv.title else null,
                messageType = type.name,
                ciphertextBase64 = ciphertext,
                mediaBase64 = mediaB64,
                mediaFileName = mediaFileName,
                mediaMimeType = mediaMimeType,
                replyToMessageId = replyTo?.messageId,
                timestamp = now
            )
        )

        db.messageDao().updateDeliveryStatus(
            messageId,
            if (dispatched) DeliveryStatus.SENT else DeliveryStatus.SENDING
        )
    }

    suspend fun retryFailedMessage(message: MessageEntity) {
        val conv = db.conversationDao().getConversationOnce(message.conversationId) ?: return
        val me = db.profileDao().getProfileOnce() ?: return
        val dispatched = transport.sendEnvelope(
            WireEnvelope(
                type = "message",
                messageId = message.messageId,
                conversationId = message.conversationId,
                senderUid = me.uid,
                senderPhone = me.phoneNumber,
                senderName = me.displayName,
                senderPublicKey = crypto.getOrCreateIdentityPublicKeyBase64(),
                recipientUid = conv.peerUserId,
                isGroup = conv.isGroup,
                messageType = message.type.name,
                ciphertextBase64 = message.body,
                timestamp = System.currentTimeMillis()
            )
        )
        db.messageDao().updateDeliveryStatus(
            message.messageId,
            if (dispatched) DeliveryStatus.SENT else DeliveryStatus.FAILED
        )
    }

    suspend fun markConversationRead(conversationId: String) {
        val me = db.profileDao().getProfileOnce() ?: return
        db.conversationDao().clearUnread(conversationId)
        db.messageDao().markConversationMessagesRead(conversationId, me.uid)

        val settings = preferences.snapshot()
        if (settings.readReceiptsEnabled) {
            val conv = db.conversationDao().getConversationOnce(conversationId)
            val peerUid = conv?.peerUserId
            val lastMsgId = conv?.lastMessageId
            if (peerUid != null && lastMsgId != null) {
                transport.sendDeliveryAck(lastMsgId, peerUid, DeliveryStatus.READ.name)
            }
        }
    }

    suspend fun editMessage(message: MessageEntity, newBody: String) {
        if (newBody.isBlank()) return
        db.messageDao().updateMessage(message.copy(body = newBody.trim(), isEdited = true))
    }

    suspend fun deleteMessage(message: MessageEntity) {
        message.mediaLocalPath?.let { mediaStorage.deleteFile(it) }
        db.messageDao().updateMessage(
            message.copy(
                body = "This message was deleted",
                mediaLocalPath = null,
                isDeleted = true
            )
        )
    }

    suspend fun toggleReaction(message: MessageEntity, emoji: String) {
        val currentMap: MutableMap<String, Int> = try {
            json.decodeFromString<Map<String, Int>>(message.reactionsJson).toMutableMap()
        } catch (_: Exception) {
            mutableMapOf()
        }
        val count = currentMap[emoji] ?: 0
        if (count > 0) currentMap.remove(emoji) else currentMap[emoji] = 1
        db.messageDao().updateMessage(message.copy(reactionsJson = json.encodeToString(currentMap)))
    }

    suspend fun togglePin(conversation: ConversationEntity) =
        db.conversationDao().setPinned(conversation.conversationId, !conversation.isPinned)

    suspend fun toggleArchive(conversation: ConversationEntity) =
        db.conversationDao().setArchived(conversation.conversationId, !conversation.isArchived)

    suspend fun toggleMute(conversation: ConversationEntity) =
        db.conversationDao().setMuted(conversation.conversationId, !conversation.isMuted)

    suspend fun deleteConversation(conversationId: String) {
        db.messageDao().deleteConversationMessages(conversationId)
        db.conversationDao().deleteConversation(conversationId)
    }

    suspend fun addManualContact(name: String, rawPhone: String): ContactEntity {
        val normalized = if (rawPhone.trim().startsWith("+")) {
            rawPhone.trim().filter { it == '+' || it.isDigit() }
        } else {
            CountryCodes.normalizePhoneE164("+880", rawPhone)
        }
        val phoneHash = KeystoreManager.sha256Hex(normalized)
        val contact = ContactEntity(
            contactId = "ct_${phoneHash.take(16)}",
            displayName = name.trim().ifBlank { normalized },
            phoneNumber = normalized,
            phoneHash = phoneHash
        )
        db.contactDao().upsertContact(contact)
        return contact
    }

    suspend fun setContactBlocked(contactId: String, blocked: Boolean) {
        db.contactDao().setBlocked(contactId, blocked)
    }

    /**
     * Reads device phone contacts strictly on-device, normalizes numbers to E.164,
     * and queries the companion server using ONLY SHA-256 phone hashes (privacy-preserving discovery).
     * Never uploads the raw address book or contact names to any server or Firebase.
     */
    suspend fun syncPhoneContactsLocally(idToken: String?): Int = withContext(Dispatchers.IO) {
        val discoveredLocal = mutableListOf<ContactEntity>()
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null,
            null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        )

        cursor?.use { c ->
            val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val seenPhones = HashSet<String>()
            while (c.moveToNext()) {
                val name = c.getString(nameIdx)?.trim().orEmpty()
                val rawNum = c.getString(numIdx)?.trim().orEmpty()
                val digits = rawNum.filter { it == '+' || it.isDigit() }
                if (digits.length < 7) continue
                val e164 = if (digits.startsWith("+")) digits else CountryCodes.normalizePhoneE164("+880", digits)
                if (!seenPhones.add(e164)) continue
                val hash = KeystoreManager.sha256Hex(e164)
                discoveredLocal.add(
                    ContactEntity(
                        contactId = "ct_${hash.take(16)}",
                        displayName = name.ifBlank { e164 },
                        phoneNumber = e164,
                        phoneHash = hash
                    )
                )
            }
        }

        if (discoveredLocal.isEmpty()) return@withContext 0

        val apiBaseUrl = preferences.snapshot().apiBaseUrl
        val serverMatches = if (!idToken.isNullOrBlank()) {
            transport.discoverContactsByHash(
                apiBaseUrl = apiBaseUrl,
                idToken = idToken,
                phoneHashes = discoveredLocal.map { it.phoneHash }.take(500)
            ).associateBy { it.phoneHash }
        } else {
            emptyMap()
        }

        val existingById = db.contactDao().getAllContactsOnce().associateBy { it.contactId }
        val merged = discoveredLocal.map { local ->
            val match = serverMatches[local.phoneHash]
            val prev = existingById[local.contactId]
            local.copy(
                boomUserId = match?.boomUid ?: prev?.boomUserId,
                publicKeyBase64 = match?.publicKeyBase64 ?: prev?.publicKeyBase64,
                isRegisteredOnBoom = match != null || (prev?.isRegisteredOnBoom == true),
                isBlocked = prev?.isBlocked == true,
                avatarLocalPath = prev?.avatarLocalPath
            )
        }
        db.contactDao().upsertContacts(merged)
        merged.size
    }

    suspend fun recordCall(
        peerUserId: String,
        peerName: String,
        peerPhone: String,
        conversationId: String?,
        isGroup: Boolean,
        callType: CallType,
        direction: CallDirection,
        outcome: CallOutcome,
        durationSeconds: Int
    ) {
        db.callRecordDao().insertCallRecord(
            CallRecordEntity(
                callId = UUID.randomUUID().toString(),
                peerUserId = peerUserId,
                peerName = peerName,
                peerPhone = peerPhone,
                conversationId = conversationId,
                isGroup = isGroup,
                callType = callType,
                direction = direction,
                outcome = outcome,
                durationSeconds = durationSeconds,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    fun searchContacts(query: String): Flow<List<ContactEntity>> = db.contactDao().searchContacts(query)
    fun searchConversations(query: String): Flow<List<ConversationEntity>> = db.conversationDao().searchConversations(query)
    fun searchGroups(query: String): Flow<List<ConversationEntity>> = db.conversationDao().searchGroups(query)
    fun searchMessages(query: String): Flow<List<MessageEntity>> = db.messageDao().searchMessages(query)
    fun searchMedia(query: String): Flow<List<MediaItemEntity>> = db.mediaDao().searchMedia(query)

    suspend fun deleteMediaItem(item: MediaItemEntity) {
        mediaStorage.deleteFile(item.localPath)
        db.mediaDao().deleteMediaRecord(item.mediaId)
    }

    suspend fun wipeAllLocalUserData() {
        BoomDatabase.wipeAllLocalTables(db)
        mediaStorage.wipeAllMedia()
        crypto.clearKeys()
        preferences.clearAllPreferences()
    }

    private fun buildMessagePreview(type: MessageType, body: String, fileName: String?): String = when (type) {
        MessageType.TEXT -> body
        MessageType.IMAGE -> if (body.isNotBlank()) "📷 $body" else "📷 Photo"
        MessageType.VIDEO -> if (body.isNotBlank()) "🎥 $body" else "🎥 Video"
        MessageType.VOICE -> "🎤 Voice message"
        MessageType.AUDIO -> "🎵 ${fileName ?: "Audio"}"
        MessageType.DOCUMENT -> "📄 ${fileName ?: "Document"}"
        MessageType.SYSTEM -> body
    }
}
