package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.core.i18n.LocalBoomStrings
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.LocalProfileEntity
import com.example.network.TransportConnectionState
import com.example.ui.components.BoomAvatar
import com.example.ui.components.BoomBottomNavigationBar
import com.example.ui.components.BoomGradientButton
import com.example.ui.components.BoomMainTopBar
import com.example.ui.components.BoomSideNavigationRail
import com.example.ui.components.BoomSubScreenTopBar
import com.example.ui.components.BoomTab
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.EncryptionNoticeBanner
import com.example.ui.theme.BoomPrimaryGradient
import com.example.ui.theme.StatusOnlineEmerald
import java.io.File

@Composable
fun ContactsScreen(
    useNavigationRail: Boolean,
    profile: LocalProfileEntity?,
    transportState: TransportConnectionState,
    contacts: List<ContactEntity>,
    isSyncing: Boolean,
    onSelectTab: (BoomTab) -> Unit,
    onSearchClick: () -> Unit,
    onProfileClick: () -> Unit,
    onSyncContacts: () -> Unit,
    onAddManualContact: (name: String, phone: String) -> Unit,
    onOpenContactProfile: (ContactEntity) -> Unit,
    onStartChat: (ContactEntity) -> Unit,
    onStartAudioCall: (ContactEntity) -> Unit,
    onStartVideoCall: (ContactEntity) -> Unit
) {
    val strings = LocalBoomStrings.current
    val context = LocalContext.current
    var searchFilter by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onSyncContacts()
    }

    val filtered = remember(contacts, searchFilter) {
        if (searchFilter.isBlank()) contacts
        else contacts.filter {
            it.displayName.contains(searchFilter, ignoreCase = true) ||
                it.phoneNumber.contains(searchFilter, ignoreCase = true)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            BoomMainTopBar(
                profile = profile,
                transportState = transportState,
                onSearchClick = onSearchClick,
                onNewMessageClick = { showAddDialog = true },
                onProfileClick = onProfileClick
            )
        },
        bottomBar = {
            if (!useNavigationRail) {
                BoomBottomNavigationBar(selectedTab = BoomTab.CONTACTS, onSelectTab = onSelectTab)
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = Color.White,
                modifier = Modifier.testTag("fab_add_contact")
            ) {
                Icon(Icons.Filled.PersonAdd, contentDescription = strings.addContact)
            }
        }
    ) { padding ->
        Row(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (useNavigationRail) {
                BoomSideNavigationRail(selectedTab = BoomTab.CONTACTS, onSelectTab = onSelectTab)
            }

            Column(modifier = Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = searchFilter,
                    onValueChange = { searchFilter = it },
                    placeholder = { Text("Filter contacts...") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                                PackageManager.PERMISSION_GRANTED
                            if (granted) onSyncContacts()
                            else contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                        },
                        modifier = Modifier.weight(1f).testTag("sync_contacts_button")
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Sync, null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(strings.syncContacts, maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Join me on BOOM — private end-to-end encrypted messaging and calling!"
                                )
                            }
                            context.startActivity(Intent.createChooser(shareIntent, strings.inviteFriends))
                        },
                        modifier = Modifier.weight(1f).testTag("invite_friends_button")
                    ) {
                        Icon(Icons.Filled.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.inviteFriends, maxLines = 1)
                    }
                }

                EncryptionNoticeBanner(
                    text = strings.contactsPermissionRationale,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )

                if (filtered.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyStateCard(
                            icon = Icons.Filled.Contacts,
                            title = strings.navContacts,
                            body = strings.contactsPermissionRationale,
                            actionLabel = strings.addContact,
                            onAction = { showAddDialog = true }
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.contactId }) { contact ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenContactProfile(contact) },
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BoomAvatar(
                                        name = contact.displayName,
                                        localPath = contact.avatarLocalPath,
                                        size = 46.dp,
                                        showOnlineDot = contact.isRegisteredOnBoom,
                                        isOnline = contact.isOnline
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(contact.displayName, style = MaterialTheme.typography.titleSmall)
                                            if (contact.isRegisteredOnBoom) {
                                                Spacer(Modifier.width(6.dp))
                                                Icon(Icons.Filled.VerifiedUser, "On BOOM", tint = StatusOnlineEmerald, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                        Text(contact.phoneNumber, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onStartChat(contact) }) {
                                        Icon(Icons.Filled.ChatBubble, contentDescription = strings.startChat, tint = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { onStartAudioCall(contact) }) {
                                        Icon(Icons.Filled.Call, contentDescription = strings.audioCall)
                                    }
                                    IconButton(onClick = { onStartVideoCall(contact) }) {
                                        Icon(Icons.Filled.Videocam, contentDescription = strings.videoCall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var phone by remember { mutableStateOf("+880") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(strings.addContact) },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Contact Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("manual_contact_name")
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = phone,
                        onValueChange = { phone = it },
                        label = { Text("Phone Number (+880...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("manual_contact_phone")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddManualContact(name, phone)
                        showAddDialog = false
                    }
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
fun ContactProfileScreen(
    contact: ContactEntity?,
    safetyNumber: String,
    onStartChat: (ContactEntity) -> Unit,
    onStartAudioCall: (ContactEntity) -> Unit,
    onStartVideoCall: (ContactEntity) -> Unit,
    onToggleBlock: (ContactEntity) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = contact?.displayName ?: "Contact Profile", onBack = onBack) }
    ) { padding ->
        if (contact == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Contact not found.")
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BoomAvatar(contact.displayName, contact.avatarLocalPath, size = 96.dp, showOnlineDot = true, isOnline = contact.isOnline)
            Spacer(Modifier.height(14.dp))
            Text(contact.displayName, style = MaterialTheme.typography.headlineMedium)
            Text(contact.phoneNumber, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (contact.about.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(contact.about, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(20.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { onStartChat(contact) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.ChatBubble, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Message")
                }
                OutlinedButton(onClick = { onStartAudioCall(contact) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Call, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Audio")
                }
                OutlinedButton(onClick = { onStartVideoCall(contact) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Videocam, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Video")
                }
            }
            Spacer(Modifier.height(18.dp))
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("End-to-End Encryption Fingerprint", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(safetyNumber, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.height(18.dp))
            OutlinedButton(
                onClick = { onToggleBlock(contact) },
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Filled.Block, null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (contact.isBlocked) strings.unblockUser else strings.blockUser,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun UserProfileScreen(
    profile: LocalProfileEntity?,
    onSave: (displayName: String, about: String, avatarUri: Uri?) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    var name by remember(profile?.displayName) { mutableStateOf(profile?.displayName.orEmpty()) }
    var about by remember(profile?.about) { mutableStateOf(profile?.about.orEmpty()) }
    var newAvatarUri by remember { mutableStateOf<Uri?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) newAvatarUri = uri
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsProfile, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(BoomPrimaryGradient)
                    .clickable {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                contentAlignment = Alignment.Center
            ) {
                when {
                    newAvatarUri != null -> AsyncImage(model = newAvatarUri, contentDescription = "Avatar", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    !profile?.avatarLocalPath.isNullOrBlank() && File(profile!!.avatarLocalPath!!).exists() ->
                        AsyncImage(model = File(profile.avatarLocalPath!!), contentDescription = "Avatar", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else -> Icon(Icons.Filled.CameraAlt, contentDescription = strings.changePhoto, tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                Text(strings.changePhoto)
            }

            Spacer(Modifier.height(14.dp))
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(strings.displayNameLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = about,
                        onValueChange = { about = it },
                        label = { Text(strings.aboutLabel) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(14.dp))
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text("BOOM ID: ${profile?.boomId ?: "-"}", style = MaterialTheme.typography.titleSmall)
                            Text("Phone: ${profile?.phoneNumber ?: "-"}", style = MaterialTheme.typography.bodySmall)
                            Text("Stored locally in SQLCipher Vault (never in Firebase DB)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    BoomGradientButton(
                        text = strings.save,
                        onClick = { onSave(name, about, newAvatarUri) },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_profile_button"
                    )
                }
            }
        }
    }
}
