package com.example.ui.viewmodel

import android.app.Application
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BoomApplication
import com.example.core.security.RedactedLogger
import com.example.data.local.entity.CallRecordEntity
import com.example.data.local.entity.CallType
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.ConversationEntity
import com.example.data.local.entity.GroupParticipantEntity
import com.example.data.local.entity.GroupRole
import com.example.data.local.entity.MediaItemEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.MessageType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BoomApplication
    private val repo = app.repository

    val activeConversations: StateFlow<List<ConversationEntity>> = repo.activeConversationsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val archivedConversations: StateFlow<List<ConversationEntity>> = repo.archivedConversationsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val contacts: StateFlow<List<ContactEntity>> = repo.contactsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val blockedContacts: StateFlow<List<ContactEntity>> = repo.blockedContactsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val callHistory: StateFlow<List<CallRecordEntity>> = repo.callHistoryFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMedia: StateFlow<List<MediaItemEntity>> = repo.allMediaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val searchContacts: StateFlow<List<ContactEntity>> = _searchQuery
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else repo.searchContacts(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchConversations: StateFlow<List<ConversationEntity>> = _searchQuery
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else repo.searchConversations(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchGroups: StateFlow<List<ConversationEntity>> = _searchQuery
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else repo.searchGroups(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchMessages: StateFlow<List<MessageEntity>> = _searchQuery
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else repo.searchMessages(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchMedia: StateFlow<List<MediaItemEntity>> = _searchQuery
        .flatMapLatest { q -> if (q.isBlank()) flowOf(emptyList()) else repo.searchMedia(q.trim()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _isSyncingContacts = MutableStateFlow(false)
    val isSyncingContacts: StateFlow<Boolean> = _isSyncingContacts.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    // Voice Recording state
    private var recorder: MediaRecorder? = null
    private var recordingFile: File? = null
    private var recordingTimerJob: Job? = null
    private val _isRecordingVoice = MutableStateFlow(false)
    val isRecordingVoice: StateFlow<Boolean> = _isRecordingVoice.asStateFlow()
    private val _recordingSeconds = MutableStateFlow(0)
    val recordingSeconds: StateFlow<Int> = _recordingSeconds.asStateFlow()

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    fun observeConversation(conversationId: String): Flow<ConversationEntity?> =
        repo.observeConversation(conversationId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        repo.observeMessages(conversationId)

    fun observeGroupParticipants(conversationId: String): Flow<List<GroupParticipantEntity>> =
        repo.observeGroupParticipants(conversationId)

    fun observeConversationMedia(conversationId: String): Flow<List<MediaItemEntity>> =
        repo.observeConversationMedia(conversationId)

    fun markConversationRead(conversationId: String) {
        viewModelScope.launch { repo.markConversationRead(conversationId) }
    }

    fun sendText(conversationId: String, text: String, replyTo: MessageEntity?) {
        viewModelScope.launch {
            repo.sendTextMessage(conversationId, text, replyTo)
        }
    }

    fun forwardMessage(targetConversationId: String, message: MessageEntity) {
        viewModelScope.launch {
            repo.sendTextMessage(
                conversationId = targetConversationId,
                text = message.body.ifBlank { message.mediaFileName ?: "Attachment" },
                forwardedFrom = message.senderName
            )
            _statusToast.value = "Message forwarded"
        }
    }

    fun sendMedia(conversationId: String, uri: Uri, type: MessageType, caption: String = "") {
        viewModelScope.launch {
            try {
                repo.sendMediaUriMessage(conversationId, uri, type, caption)
            } catch (e: Exception) {
                _statusToast.value = "Unable to attach selected file"
            }
        }
    }

    fun notifyTyping(conversationId: String, peerUid: String?, isTyping: Boolean) {
        app.transportClient.sendTypingIndicator(conversationId, peerUid, isTyping)
    }

    fun editMessage(message: MessageEntity, newBody: String) {
        viewModelScope.launch { repo.editMessage(message, newBody) }
    }

    fun deleteMessage(message: MessageEntity) {
        viewModelScope.launch { repo.deleteMessage(message) }
    }

    fun retryMessage(message: MessageEntity) {
        viewModelScope.launch { repo.retryFailedMessage(message) }
    }

    fun toggleReaction(message: MessageEntity, emoji: String) {
        viewModelScope.launch { repo.toggleReaction(message, emoji) }
    }

    fun togglePin(conv: ConversationEntity) {
        viewModelScope.launch { repo.togglePin(conv) }
    }

    fun toggleArchive(conv: ConversationEntity) {
        viewModelScope.launch { repo.toggleArchive(conv) }
    }

    fun toggleMute(conv: ConversationEntity) {
        viewModelScope.launch { repo.toggleMute(conv) }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch { repo.deleteConversation(conversationId) }
    }

    fun startVoiceRecording() {
        if (_isRecordingVoice.value) return
        val file = app.mediaStorage.createVoiceRecordingFile()
        try {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(app)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(32000)
            mr.setAudioEncodingBitRate(64000)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            recordingFile = file
            _recordingSeconds.value = 0
            _isRecordingVoice.value = true
            recordingTimerJob = viewModelScope.launch {
                while (_isRecordingVoice.value) {
                    delay(1000L)
                    _recordingSeconds.value += 1
                }
            }
        } catch (e: Exception) {
            RedactedLogger.w("VoiceNote", "Failed to start MediaRecorder: ${e.message}")
            _statusToast.value = "Microphone unavailable"
        }
    }

    fun stopAndSendVoiceRecording(conversationId: String, cancel: Boolean = false) {
        recordingTimerJob?.cancel()
        val sec = _recordingSeconds.value.coerceAtLeast(1)
        val file = recordingFile
        try {
            recorder?.stop()
        } catch (_: Exception) {
        }
        try {
            recorder?.release()
        } catch (_: Exception) {
        }
        recorder = null
        recordingFile = null
        _isRecordingVoice.value = false
        _recordingSeconds.value = 0

        if (file != null) {
            if (cancel) {
                file.delete()
            } else {
                viewModelScope.launch {
                    repo.sendVoiceFileMessage(conversationId, file, sec)
                }
            }
        }
    }

    fun openOrCreateChat(contact: ContactEntity, onReady: (ConversationEntity) -> Unit) {
        viewModelScope.launch {
            val conv = repo.getOrCreateDirectConversation(contact)
            onReady(conv)
        }
    }

    fun createGroup(title: String, participants: List<ContactEntity>, photoUri: Uri?, onCreated: (ConversationEntity) -> Unit) {
        if (title.isBlank() || participants.isEmpty()) {
            _statusToast.value = "Enter a group name and select at least one participant."
            return
        }
        viewModelScope.launch {
            val conv = repo.createGroupConversation(title, participants, photoUri)
            onCreated(conv)
        }
    }

    fun addGroupMembers(conversationId: String, contacts: List<ContactEntity>) {
        viewModelScope.launch { repo.addGroupParticipants(conversationId, contacts) }
    }

    fun toggleGroupAdmin(conversationId: String, participant: GroupParticipantEntity) {
        val nextRole = if (participant.role == GroupRole.ADMIN) GroupRole.MEMBER else GroupRole.ADMIN
        viewModelScope.launch {
            repo.updateGroupParticipantRole(conversationId, participant.userId, nextRole)
        }
    }

    fun removeGroupParticipant(conversationId: String, userId: String) {
        viewModelScope.launch { repo.removeGroupParticipant(conversationId, userId) }
    }

    fun leaveGroup(conversationId: String, onLeft: () -> Unit) {
        viewModelScope.launch {
            repo.leaveGroup(conversationId)
            onLeft()
        }
    }

    fun syncContacts() {
        viewModelScope.launch {
            _isSyncingContacts.value = true
            try {
                val idToken = app.authRepository.getFreshIdToken()
                val count = repo.syncPhoneContactsLocally(idToken)
                _statusToast.value = "Synced $count contacts locally (address book stays on device)"
            } catch (e: Exception) {
                _statusToast.value = "Contact sync failed"
            } finally {
                _isSyncingContacts.value = false
            }
        }
    }

    fun addManualContact(name: String, phone: String) {
        if (phone.filter { it.isDigit() }.length < 7) {
            _statusToast.value = "Enter a valid phone number"
            return
        }
        viewModelScope.launch {
            repo.addManualContact(name, phone)
            _statusToast.value = "Contact saved locally"
        }
    }

    fun setBlocked(contactId: String, blocked: Boolean) {
        viewModelScope.launch {
            repo.setContactBlocked(contactId, blocked)
            _statusToast.value = if (blocked) "User blocked" else "User unblocked"
        }
    }

    fun blockPeerByConversation(conversation: ConversationEntity) {
        val phone = conversation.peerPhoneNumber ?: return
        viewModelScope.launch {
            val existing = repo.db.contactDao().findContactByUserOrPhone(conversation.peerUserId, phone)
                ?: repo.addManualContact(conversation.title, phone)
            repo.setContactBlocked(existing.contactId, true)
            _statusToast.value = "${conversation.title} blocked"
        }
    }

    fun startCall(
        peerUid: String,
        peerName: String,
        peerPhone: String,
        conversationId: String?,
        callType: CallType,
        isGroup: Boolean = false,
        groupParticipants: List<String> = emptyList(),
        onStarted: (String) -> Unit
    ) {
        viewModelScope.launch {
            val memberUids = if (isGroup && !conversationId.isNullOrBlank()) {
                val ownUid = app.authRepository.currentUser?.uid
                repo.db.groupParticipantDao()
                    .observeParticipants(conversationId)
                    .first()
                    .map { it.userId }
                    .filter { it != ownUid && it.isNotBlank() }
            } else {
                emptyList()
            }
            app.webRtcManager.startOutgoingCall(
                peerUid = peerUid,
                peerName = peerName,
                peerPhone = peerPhone,
                conversationId = conversationId,
                callType = callType,
                isGroup = isGroup,
                groupParticipantNames = groupParticipants,
                groupParticipantUids = memberUids
            )
            onStarted(app.webRtcManager.callState.value.callId)
        }
    }

    fun saveMediaToGallery(item: MediaItemEntity) {
        viewModelScope.launch {
            val ok = app.mediaStorage.saveToPublicGallery(item.localPath, item.mimeType, item.fileName)
            _statusToast.value = if (ok) "Saved to device gallery" else "Export failed"
        }
    }

    fun deleteMediaItem(item: MediaItemEntity) {
        viewModelScope.launch {
            repo.deleteMediaItem(item)
            _statusToast.value = "Deleted from private vault"
        }
    }
}
