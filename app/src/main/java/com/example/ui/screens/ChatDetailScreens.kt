package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.core.i18n.LocalBoomStrings
import com.example.data.local.entity.CallType
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.ConversationEntity
import com.example.data.local.entity.DeliveryStatus
import com.example.data.local.entity.GroupParticipantEntity
import com.example.data.local.entity.GroupRole
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.MessageType
import com.example.ui.components.BoomAvatar
import com.example.ui.components.BoomGradientButton
import com.example.ui.components.BoomSubScreenTopBar
import com.example.ui.components.EncryptionNoticeBanner
import com.example.ui.components.formatDurationTimer
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.BoomPrimaryGradient
import com.example.ui.theme.BoomSkyCyan
import com.example.ui.theme.StatusErrorRose
import kotlinx.serialization.json.Json
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatConversationScreen(
    ownUid: String,
    conversation: ConversationEntity?,
    messages: List<MessageEntity>,
    allConversations: List<ConversationEntity>,
    isRecordingVoice: Boolean,
    recordingSeconds: Int,
    onBack: () -> Unit,
    onOpenGroupInfo: () -> Unit,
    onOpenGallery: () -> Unit,
    onStartAudioCall: () -> Unit,
    onStartVideoCall: () -> Unit,
    onSendText: (String, MessageEntity?) -> Unit,
    onSendMedia: (Uri, MessageType) -> Unit,
    onStartVoiceRecording: () -> Unit,
    onStopVoiceRecording: (cancel: Boolean) -> Unit,
    onTypingChanged: (Boolean) -> Unit,
    onEditMessage: (MessageEntity, String) -> Unit,
    onDeleteMessage: (MessageEntity) -> Unit,
    onRetryMessage: (MessageEntity) -> Unit,
    onForwardMessage: (String, MessageEntity) -> Unit,
    onReactMessage: (MessageEntity, String) -> Unit,
    onMarkRead: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val context = LocalContext.current
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var replyTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var editingTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var forwardTarget by remember { mutableStateOf<MessageEntity?>(null) }
    var showAttachMenu by remember { mutableStateOf(false) }

    val micPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartVoiceRecording()
    }

    val callPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val audioOk = perms[Manifest.permission.RECORD_AUDIO] == true
        val camOk = perms[Manifest.permission.CAMERA] == true
        if (audioOk && camOk) onStartVideoCall() else if (audioOk) onStartAudioCall()
    }

    val photoVideoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val type = if (mime.startsWith("video/")) MessageType.VIDEO else MessageType.IMAGE
            onSendMedia(uri, type)
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val mime = context.contentResolver.getType(uri).orEmpty()
            val type = if (mime.startsWith("audio/")) MessageType.AUDIO else MessageType.DOCUMENT
            onSendMedia(uri, type)
        }
    }

    LaunchedEffect(messages.size) {
        onMarkRead()
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("chat_back_button")) {
                        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, strings.back)
                    }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (conversation?.isGroup == true) onOpenGroupInfo() else onOpenGallery()
                            }
                    ) {
                        BoomAvatar(
                            name = conversation?.title ?: "Chat",
                            localPath = conversation?.avatarLocalPath,
                            size = 38.dp,
                            showOnlineDot = conversation?.isGroup == false,
                            isOnline = false
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = conversation?.title ?: "BOOM Chat",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (conversation?.isTyping == true) strings.typing
                                else if (conversation?.isGroup == true) "Encrypted Group • Tap for info"
                                else strings.e2eeBanner,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (conversation?.isTyping == true) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            if (hasMic) onStartAudioCall()
                            else callPermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        },
                        modifier = Modifier.testTag("chat_audio_call_button")
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = strings.audioCall)
                    }
                    IconButton(
                        onClick = {
                            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                            if (hasMic && hasCam) onStartVideoCall()
                            else callPermLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA))
                        },
                        modifier = Modifier.testTag("chat_video_call_button")
                    ) {
                        Icon(Icons.Filled.Videocam, contentDescription = strings.videoCall)
                    }
                    IconButton(onClick = onOpenGallery) {
                        Icon(Icons.Filled.PermMedia, contentDescription = strings.settingsMediaGallery)
                    }
                    if (conversation?.isGroup == true) {
                        IconButton(onClick = onOpenGroupInfo) {
                            Icon(Icons.Filled.Info, contentDescription = "Group Info")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                item {
                    EncryptionNoticeBanner(text = strings.e2eeBanner)
                }
                items(messages, key = { it.messageId }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        isOwn = msg.senderId == ownUid,
                        isGroup = conversation?.isGroup == true,
                        onReply = { replyTarget = msg },
                        onForward = { forwardTarget = msg },
                        onEdit = {
                            editingTarget = msg
                            inputText = msg.body
                        },
                        onDelete = { onDeleteMessage(msg) },
                        onRetry = { onRetryMessage(msg) },
                        onReact = { emoji -> onReactMessage(msg, emoji) }
                    )
                }
            }

            // Reply / Edit preview bar
            val activeBanner = editingTarget?.let { "Editing: ${it.body}" }
                ?: replyTarget?.let { "Replying to ${it.senderName}: ${it.body.ifBlank { it.mediaFileName ?: it.type.name }}" }
            if (activeBanner != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = activeBanner,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                replyTarget = null
                                editingTarget = null
                                inputText = ""
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Composer Bar
            Surface(
                tonalElevation = 3.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Mic, null, tint = StatusErrorRose)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Recording voice note • ${formatDurationTimer(recordingSeconds)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = StatusErrorRose,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onStopVoiceRecording(true) }) {
                            Text(strings.cancel)
                        }
                        IconButton(
                            onClick = { onStopVoiceRecording(false) },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(BoomPrimaryGradient)
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = "Send voice", tint = Color.White)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box {
                            IconButton(
                                onClick = { showAttachMenu = true },
                                modifier = Modifier.testTag("chat_attach_button")
                            ) {
                                Icon(Icons.Filled.AttachFile, contentDescription = "Attach media")
                            }
                            DropdownMenu(
                                expanded = showAttachMenu,
                                onDismissRequest = { showAttachMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Photo or Video") },
                                    leadingIcon = { Icon(Icons.Filled.PermMedia, null) },
                                    onClick = {
                                        showAttachMenu = false
                                        photoVideoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Document or Audio") },
                                    leadingIcon = { Icon(Icons.Filled.Description, null) },
                                    onClick = {
                                        showAttachMenu = false
                                        documentPicker.launch(arrayOf("application/*", "audio/*", "text/*"))
                                    }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = inputText,
                            onValueChange = {
                                inputText = it
                                onTypingChanged(it.isNotBlank())
                            },
                            placeholder = { Text(strings.typeMessageHint) },
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        Spacer(Modifier.width(6.dp))

                        if (inputText.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    val editing = editingTarget
                                    if (editing != null) {
                                        onEditMessage(editing, inputText)
                                        editingTarget = null
                                    } else {
                                        onSendText(inputText, replyTarget)
                                        replyTarget = null
                                    }
                                    inputText = ""
                                    onTypingChanged(false)
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(BoomPrimaryGradient)
                                    .testTag("chat_send_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = Color.White)
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                    if (granted) onStartVoiceRecording()
                                    else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer)
                                    .testTag("chat_voice_button")
                            ) {
                                Icon(Icons.Filled.Mic, contentDescription = "Record voice note", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }

    forwardTarget?.let { msg ->
        AlertDialog(
            onDismissRequest = { forwardTarget = null },
            title = { Text("Forward Message") },
            text = {
                LazyColumn(modifier = Modifier.height(260.dp)) {
                    items(allConversations) { target ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onForwardMessage(target.conversationId, msg)
                                    forwardTarget = null
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            BoomAvatar(target.title, target.avatarLocalPath, size = 36.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(target.title, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { forwardTarget = null }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun ChatMessageBubble(
    message: MessageEntity,
    isOwn: Boolean,
    isGroup: Boolean,
    onReply: () -> Unit,
    onForward: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRetry: () -> Unit,
    onReact: (String) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalBoomStrings.current
    var showMenu by remember { mutableStateOf(false) }

    if (message.type == MessageType.SYSTEM) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
            ) {
                Text(
                    text = message.body,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
        return
    }

    val reactions: Map<String, Int> = remember(message.reactionsJson) {
        try {
            Json.decodeFromString<Map<String, Int>>(message.reactionsJson)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isOwn) Alignment.End else Alignment.Start
    ) {
        Box {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = 18.dp,
                    bottomStart = if (isOwn) 18.dp else 4.dp,
                    bottomEnd = if (isOwn) 4.dp else 18.dp
                ),
                color = if (isOwn) Color.Transparent else MaterialTheme.colorScheme.surface,
                border = if (isOwn) null else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier
                    .widthIn(max = 310.dp)
                    .clip(
                        RoundedCornerShape(
                            topStart = 18.dp,
                            topEnd = 18.dp,
                            bottomStart = if (isOwn) 18.dp else 4.dp,
                            bottomEnd = if (isOwn) 4.dp else 18.dp
                        )
                    )
                    .then(if (isOwn) Modifier.background(BoomPrimaryGradient) else Modifier)
                    .clickable { if (!message.isDeleted) showMenu = true }
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (isGroup && !isOwn) {
                        Text(
                            text = message.senderName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    if (!message.forwardedFrom.isNullOrBlank()) {
                        Text(
                            text = "Forwarded from ${message.forwardedFrom}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOwn) Color.White.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!message.replyToPreview.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Text(
                                text = message.replyToPreview,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOwn) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(6.dp)
                            )
                        }
                    }

                    if (!message.isDeleted && message.mediaLocalPath != null) {
                        when (message.type) {
                            MessageType.IMAGE -> {
                                if (File(message.mediaLocalPath).exists()) {
                                    AsyncImage(
                                        model = File(message.mediaLocalPath),
                                        contentDescription = message.mediaFileName ?: "Image attachment",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(170.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                            }
                            MessageType.VOICE, MessageType.AUDIO -> {
                                VoiceMessageRow(
                                    path = message.mediaLocalPath,
                                    label = if (message.type == MessageType.VOICE) "Voice (${formatDurationTimer(message.mediaDurationSec)})"
                                    else message.mediaFileName ?: "Audio",
                                    tint = if (isOwn) Color.White else MaterialTheme.colorScheme.primary
                                )
                            }
                            MessageType.VIDEO, MessageType.DOCUMENT -> {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                    Icon(
                                        imageVector = if (message.type == MessageType.VIDEO) Icons.Filled.Videocam else Icons.Filled.Description,
                                        contentDescription = null,
                                        tint = if (isOwn) Color.White else MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "${message.mediaFileName ?: "Attachment"} (${(message.mediaSizeBytes / 1024).coerceAtLeast(1)} KB)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isOwn) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }

                    if (message.body.isNotBlank()) {
                        Text(
                            text = message.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isOwn) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        if (message.isEdited && !message.isDeleted) {
                            Text(
                                text = "edited • ",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOwn) Color.White.copy(alpha = 0.72f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = formatRelativeTime(message.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isOwn) Color.White.copy(alpha = 0.75f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (isOwn) {
                            Spacer(Modifier.width(4.dp))
                            when (message.deliveryStatus) {
                                DeliveryStatus.SENDING -> Icon(Icons.Filled.Schedule, "Sending", tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(13.dp))
                                DeliveryStatus.SENT -> Icon(Icons.Filled.Check, "Sent", tint = Color.White, modifier = Modifier.size(14.dp))
                                DeliveryStatus.DELIVERED -> Icon(Icons.Filled.DoneAll, "Delivered", tint = Color.White, modifier = Modifier.size(14.dp))
                                DeliveryStatus.READ -> Icon(Icons.Filled.DoneAll, "Read", tint = BoomSkyCyan, modifier = Modifier.size(14.dp))
                                DeliveryStatus.FAILED -> Icon(
                                    Icons.Filled.ErrorOutline,
                                    "Failed - tap to retry",
                                    tint = StatusErrorRose,
                                    modifier = Modifier.size(15.dp).clickable { onRetry() }
                                )
                            }
                        }
                    }
                }
            }

            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    listOf("👍", "❤️", "😂", "🔥", "🙏").forEach { emoji ->
                        Text(
                            text = emoji,
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier
                                .clickable { showMenu = false; onReact(emoji) }
                                .padding(horizontal = 6.dp)
                        )
                    }
                }
                HorizontalDivider()
                DropdownMenuItem(text = { Text(strings.reply) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Reply, null) }, onClick = { showMenu = false; onReply() })
                DropdownMenuItem(text = { Text(strings.forward) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.Forward, null) }, onClick = { showMenu = false; onForward() })
                DropdownMenuItem(
                    text = { Text(strings.copy) },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                    onClick = {
                        showMenu = false
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cb.setPrimaryClip(ClipData.newPlainText("BOOM", message.body))
                    }
                )
                if (isOwn && message.type == MessageType.TEXT) {
                    DropdownMenuItem(text = { Text(strings.edit) }, leadingIcon = { Icon(Icons.Filled.Edit, null) }, onClick = { showMenu = false; onEdit() })
                }
                if (isOwn) {
                    DropdownMenuItem(
                        text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { showMenu = false; onDelete() }
                    )
                }
            }
        }

        if (reactions.isNotEmpty()) {
            Row(modifier = Modifier.padding(top = 2.dp)) {
                reactions.keys.forEach { emoji ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Text(emoji, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceMessageRow(path: String, label: String, tint: Color) {
    var isPlaying by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(path) {
        onDispose {
            try { player?.release() } catch (_: Exception) {}
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clickable {
                if (isPlaying) {
                    player?.stop()
                    player?.release()
                    player = null
                    isPlaying = false
                } else if (File(path).exists()) {
                    try {
                        val mp = MediaPlayer().apply {
                            setDataSource(path)
                            prepare()
                            setOnCompletionListener {
                                isPlaying = false
                                release()
                                player = null
                            }
                            start()
                        }
                        player = mp
                        isPlaying = true
                    } catch (_: Exception) {
                        isPlaying = false
                    }
                }
            }
            .padding(vertical = 4.dp)
    ) {
        Icon(if (isPlaying) Icons.Filled.Stop else Icons.Filled.PlayArrow, contentDescription = "Play voice", tint = tint)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Filled.AudioFile, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = tint)
    }
}

@Composable
fun CreateGroupScreen(
    contacts: List<ContactEntity>,
    onCreateGroup: (title: String, selected: List<ContactEntity>, photoUri: Uri?) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    var groupName by remember { mutableStateOf("") }
    var groupPhoto by remember { mutableStateOf<Uri?>(null) }
    val selectedIds = remember { mutableStateListOf<String>() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) groupPhoto = uri
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.newGroup, onBack = onBack) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(BoomPrimaryGradient)
                        .clickable {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (groupPhoto != null) {
                        AsyncImage(model = groupPhoto, contentDescription = "Group photo", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Filled.GroupAdd, contentDescription = "Pick group photo", tint = Color.White)
                    }
                }
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("Group Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).testTag("create_group_name_input")
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("Select Participants (${selectedIds.size})", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))

            LazyColumn(modifier = Modifier.weight(1f)) {
                items(contacts, key = { it.contactId }) { contact ->
                    val checked = selectedIds.contains(contact.contactId)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selectedIds.remove(contact.contactId) else selectedIds.add(contact.contactId)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                if (it) selectedIds.add(contact.contactId) else selectedIds.remove(contact.contactId)
                            }
                        )
                        BoomAvatar(contact.displayName, contact.avatarLocalPath, size = 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(contact.displayName, style = MaterialTheme.typography.bodyLarge)
                            Text(contact.phoneNumber, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            BoomGradientButton(
                text = "Create Encrypted Group",
                icon = Icons.Filled.CheckCircle,
                enabled = groupName.isNotBlank() && selectedIds.isNotEmpty(),
                onClick = {
                    val chosen = contacts.filter { selectedIds.contains(it.contactId) }
                    onCreateGroup(groupName, chosen, groupPhoto)
                },
                modifier = Modifier.fillMaxWidth(),
                testTag = "create_group_confirm_button"
            )
        }
    }
}

@Composable
fun GroupInfoScreen(
    conversation: ConversationEntity?,
    participants: List<GroupParticipantEntity>,
    contacts: List<ContactEntity>,
    ownUid: String,
    onAddMembers: (List<ContactEntity>) -> Unit,
    onToggleAdmin: (GroupParticipantEntity) -> Unit,
    onRemoveParticipant: (String) -> Unit,
    onStartGroupCall: (CallType) -> Unit,
    onLeaveGroup: () -> Unit,
    onBack: () -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = conversation?.title ?: "Group Info", onBack = onBack) }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            item {
                Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BoomAvatar(conversation?.title ?: "G", conversation?.avatarLocalPath, size = 76.dp)
                        Spacer(Modifier.height(10.dp))
                        Text(conversation?.title ?: "Group", style = MaterialTheme.typography.titleLarge)
                        Text("${participants.size} participants • Max 6 per group video call", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { onStartGroupCall(CallType.AUDIO) }) {
                                Icon(Icons.Filled.Call, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Voice Call")
                            }
                            OutlinedButton(onClick = { onStartGroupCall(CallType.VIDEO) }) {
                                Icon(Icons.Filled.Videocam, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Video Call")
                            }
                        }
                    }
                }
            }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Participants", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Filled.PersonAdd, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add")
                    }
                }
            }

            items(participants, key = { it.participantKey }) { p ->
                Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        BoomAvatar(p.displayName, null, size = 40.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (p.userId == ownUid) "${p.displayName} (You)" else p.displayName, style = MaterialTheme.typography.titleSmall)
                            Text("${p.role.name} • ${p.phoneNumber}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (p.userId != ownUid) {
                            TextButton(onClick = { onToggleAdmin(p) }) {
                                Text(if (p.role == GroupRole.ADMIN) "Demote" else "Make Admin")
                            }
                            IconButton(onClick = { onRemoveParticipant(p.userId) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onLeaveGroup,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ExitToApp, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(8.dp))
                    Text("Leave Group", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showAddDialog) {
        val existingIds = participants.map { it.userId }.toSet()
        val available = contacts.filter { (it.boomUserId ?: it.contactId) !in existingIds }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Participants") },
            text = {
                if (available.isEmpty()) {
                    Text("All local contacts are already in this group.")
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp)) {
                        items(available) { ct ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAddMembers(listOf(ct))
                                        showAddDialog = false
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BoomAvatar(ct.displayName, ct.avatarLocalPath, size = 36.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(ct.displayName)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Done") }
            }
        )
    }
}
