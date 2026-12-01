package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import coil.compose.AsyncImage
import com.example.core.i18n.LocalBoomStrings
import com.example.data.local.PrivateMediaStorage
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.ConversationEntity
import com.example.data.local.entity.LocalProfileEntity
import com.example.data.local.entity.MediaItemEntity
import com.example.data.local.entity.MessageEntity
import com.example.data.local.entity.MessageType
import com.example.network.TransportConnectionState
import com.example.ui.components.BoomAvatar
import com.example.ui.components.BoomBottomNavigationBar
import com.example.ui.components.BoomMainTopBar
import com.example.ui.components.BoomSideNavigationRail
import com.example.ui.components.BoomSubScreenTopBar
import com.example.ui.components.BoomTab
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EncryptionNoticeBanner
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.BoomElectricBlue
import com.example.ui.theme.BoomPrimaryGradient
import java.io.File

@Composable
fun MainChatsScreen(
    useNavigationRail: Boolean,
    profile: LocalProfileEntity?,
    transportState: TransportConnectionState,
    conversations: List<ConversationEntity>,
    archivedCount: Int,
    onSelectTab: (BoomTab) -> Unit,
    onOpenChat: (ConversationEntity) -> Unit,
    onOpenArchived: () -> Unit,
    onOpenSearch: () -> Unit,
    onNewChat: () -> Unit,
    onNewGroup: () -> Unit,
    onOpenProfile: () -> Unit,
    onTogglePin: (ConversationEntity) -> Unit,
    onToggleArchive: (ConversationEntity) -> Unit,
    onToggleMute: (ConversationEntity) -> Unit,
    onBlockPeer: (ConversationEntity) -> Unit,
    onDeleteConversation: (String) -> Unit
) {
    val strings = LocalBoomStrings.current

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            BoomMainTopBar(
                profile = profile,
                transportState = transportState,
                onSearchClick = onOpenSearch,
                onNewMessageClick = onNewChat,
                onProfileClick = onOpenProfile
            )
        },
        bottomBar = {
            if (!useNavigationRail) {
                BoomBottomNavigationBar(selectedTab = BoomTab.CHATS, onSelectTab = onSelectTab)
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewGroup,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("fab_new_group")
            ) {
                Icon(Icons.Filled.GroupAdd, contentDescription = strings.newGroup)
            }
        }
    ) { padding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (useNavigationRail) {
                BoomSideNavigationRail(selectedTab = BoomTab.CHATS, onSelectTab = onSelectTab)
            }

            Column(modifier = Modifier.fillMaxSize()) {
                if (archivedCount > 0) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clickable(onClick = onOpenArchived)
                            .testTag("archived_chats_row"),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = strings.archivedChats,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = archivedCount.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                if (conversations.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStateCard(
                            icon = Icons.Filled.ChatBubbleOutline,
                            title = strings.noChatsTitle,
                            body = strings.noChatsBody,
                            actionLabel = strings.startChat,
                            onAction = onNewChat
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(conversations, key = { it.conversationId }) { conv ->
                            ConversationRowCard(
                                conversation = conv,
                                onClick = { onOpenChat(conv) },
                                onPin = { onTogglePin(conv) },
                                onArchive = { onToggleArchive(conv) },
                                onMute = { onToggleMute(conv) },
                                onBlock = { onBlockPeer(conv) },
                                onDelete = { onDeleteConversation(conv.conversationId) }
                            )
                        }
                        item {
                            EncryptionNoticeBanner(
                                text = strings.e2eeBanner,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ConversationRowCard(
    conversation: ConversationEntity,
    onClick: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    onMute: () -> Unit,
    onBlock: () -> Unit,
    onDelete: () -> Unit
) {
    val strings = LocalBoomStrings.current
    var menuExpanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = { menuExpanded = true }
                )
                .testTag("chat_card_${conversation.conversationId}"),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(
                width = if (conversation.isPinned) 1.dp else 0.5.dp,
                color = if (conversation.isPinned) BoomElectricBlue.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BoomAvatar(
                    name = conversation.title,
                    localPath = conversation.avatarLocalPath,
                    size = 52.dp,
                    showOnlineDot = !conversation.isGroup,
                    isOnline = false
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = conversation.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (conversation.isPinned) {
                            Icon(
                                Icons.Filled.PushPin,
                                contentDescription = strings.pinChat,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        if (conversation.isMuted) {
                            Icon(
                                Icons.Filled.NotificationsOff,
                                contentDescription = strings.muteChat,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = formatRelativeTime(conversation.lastMessageAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (conversation.isTyping) strings.typing else conversation.lastMessagePreview.ifBlank { strings.e2eeBanner },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (conversation.isTyping) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (conversation.unreadCount > 0) {
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(BoomPrimaryGradient)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = conversation.unreadCount.toString(),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(if (conversation.isPinned) strings.unpinChat else strings.pinChat) },
                leadingIcon = { Icon(Icons.Filled.PushPin, null) },
                onClick = { menuExpanded = false; onPin() }
            )
            DropdownMenuItem(
                text = { Text(if (conversation.isArchived) strings.unarchiveChat else strings.archiveChat) },
                leadingIcon = { Icon(if (conversation.isArchived) Icons.Filled.Unarchive else Icons.Filled.Archive, null) },
                onClick = { menuExpanded = false; onArchive() }
            )
            DropdownMenuItem(
                text = { Text(if (conversation.isMuted) strings.unmuteChat else strings.muteChat) },
                leadingIcon = { Icon(Icons.Filled.NotificationsOff, null) },
                onClick = { menuExpanded = false; onMute() }
            )
            if (!conversation.isGroup) {
                DropdownMenuItem(
                    text = { Text(strings.blockUser) },
                    leadingIcon = { Icon(Icons.Filled.Block, null) },
                    onClick = { menuExpanded = false; onBlock() }
                )
            }
            DropdownMenuItem(
                text = { Text(strings.delete, color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) },
                onClick = { menuExpanded = false; onDelete() }
            )
        }
    }
}

@Composable
fun ArchivedChatsScreen(
    archivedConversations: List<ConversationEntity>,
    onBack: () -> Unit,
    onOpenChat: (ConversationEntity) -> Unit,
    onUnarchive: (ConversationEntity) -> Unit,
    onDelete: (String) -> Unit
) {
    val strings = LocalBoomStrings.current
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.archivedChats, onBack = onBack) }
    ) { padding ->
        if (archivedConversations.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyStateCard(
                    icon = Icons.Filled.Archive,
                    title = strings.archivedChats,
                    body = "No archived chats right now."
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                items(archivedConversations, key = { it.conversationId }) { conv ->
                    ConversationRowCard(
                        conversation = conv,
                        onClick = { onOpenChat(conv) },
                        onPin = {},
                        onArchive = { onUnarchive(conv) },
                        onMute = {},
                        onBlock = {},
                        onDelete = { onDelete(conv.conversationId) }
                    )
                }
            }
        }
    }
}

@Composable
fun SearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    contacts: List<ContactEntity>,
    conversations: List<ConversationEntity>,
    groups: List<ConversationEntity>,
    messages: List<MessageEntity>,
    mediaItems: List<MediaItemEntity>,
    onOpenContact: (ContactEntity) -> Unit,
    onOpenConversation: (ConversationEntity) -> Unit,
    onOpenMessageConversation: (String) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("All", "Chats", "Messages", "Contacts", "Groups", "Media")

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = "Local Search", onBack = onBack) }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = { Text(strings.searchPlaceholder) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("global_search_input")
            )

            TabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label, maxLines = 1) }
                    )
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if ((selectedTab == 0 || selectedTab == 1) && conversations.isNotEmpty()) {
                    item { Text("Conversations", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                    items(conversations) { conv ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenConversation(conv) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                BoomAvatar(conv.title, conv.avatarLocalPath, size = 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(conv.title, style = MaterialTheme.typography.titleSmall)
                                    Text(conv.lastMessagePreview, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                if ((selectedTab == 0 || selectedTab == 2) && messages.isNotEmpty()) {
                    item { Text("Messages", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                    items(messages) { msg ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenMessageConversation(msg.conversationId) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(msg.senderName, style = MaterialTheme.typography.labelLarge)
                                    Text(formatRelativeTime(msg.timestamp), style = MaterialTheme.typography.labelSmall)
                                }
                                Text(msg.body, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if ((selectedTab == 0 || selectedTab == 3) && contacts.isNotEmpty()) {
                    item { Text("Contacts", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                    items(contacts) { ct ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenContact(ct) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                BoomAvatar(ct.displayName, ct.avatarLocalPath, size = 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(ct.displayName, style = MaterialTheme.typography.titleSmall)
                                    Text(ct.phoneNumber, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                if ((selectedTab == 0 || selectedTab == 4) && groups.isNotEmpty()) {
                    item { Text("Groups", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                    items(groups) { grp ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenConversation(grp) },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                BoomAvatar(grp.title, grp.avatarLocalPath, size = 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(grp.title, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
                if ((selectedTab == 0 || selectedTab == 5) && mediaItems.isNotEmpty()) {
                    item { Text("Media Files", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                    items(mediaItems) { item ->
                        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.PermMedia, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(item.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                    Text("${item.sizeBytes / 1024} KB • ${item.mediaType.name}", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MediaGalleryScreen(
    title: String,
    mediaItems: List<MediaItemEntity>,
    mediaStorage: PrivateMediaStorage,
    onSaveToGallery: (MediaItemEntity) -> Unit,
    onDeleteMedia: (MediaItemEntity) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var previewItem by remember { mutableStateOf<MediaItemEntity?>(null) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = title, subtitle = "${mediaItems.size} private files", onBack = onBack) }
    ) { padding ->
        if (mediaItems.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyStateCard(
                    icon = Icons.Filled.PermMedia,
                    title = "Private Media Vault",
                    body = "Photos, videos, voice notes, and documents you share stay encrypted inside BOOM's private app storage."
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 140.dp),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                items(mediaItems, key = { it.mediaId }) { item ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { previewItem = item }
                    ) {
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.mediaType == MessageType.IMAGE && File(item.localPath).exists()) {
                                    AsyncImage(
                                        model = File(item.localPath),
                                        contentDescription = item.fileName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    val icon = when (item.mediaType) {
                                        MessageType.VIDEO -> Icons.Filled.Videocam
                                        MessageType.VOICE, MessageType.AUDIO -> Icons.Filled.AudioFile
                                        else -> Icons.Filled.Description
                                    }
                                    Icon(icon, contentDescription = item.fileName, modifier = Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Column(Modifier.padding(8.dp)) {
                                Text(item.fileName, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${(item.sizeBytes / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row {
                                        IconButton(onClick = { onSaveToGallery(item) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Filled.Download, contentDescription = "Save to gallery", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = {
                                            val uri = mediaStorage.getShareableUri(item.localPath)
                                            if (uri != null) {
                                                val intent = Intent(Intent.ACTION_SEND).apply {
                                                    type = item.mimeType
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(intent, "Share ${item.fileName}"))
                                            }
                                        }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Filled.Share, contentDescription = "Share media", modifier = Modifier.size(16.dp))
                                        }
                                        IconButton(onClick = { onDeleteMedia(item) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Delete media", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    previewItem?.let { item ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { previewItem = null },
            title = { Text(item.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column {
                    if (item.mediaType == MessageType.IMAGE && File(item.localPath).exists()) {
                        AsyncImage(
                            model = File(item.localPath),
                            contentDescription = item.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    Text("Type: ${item.mimeType}", style = MaterialTheme.typography.bodySmall)
                    Text("Size: ${(item.sizeBytes / 1024).coerceAtLeast(1)} KB", style = MaterialTheme.typography.bodySmall)
                    Text("Stored privately in BOOM internal encrypted vault.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { onSaveToGallery(item); previewItem = null }) {
                    Text("Save Copy")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { previewItem = null }) {
                    Text("Close")
                }
            }
        )
    }
}
