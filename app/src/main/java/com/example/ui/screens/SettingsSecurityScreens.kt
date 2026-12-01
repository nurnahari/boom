package com.example.ui.screens

import android.content.Context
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
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.core.i18n.AppLanguage
import com.example.core.i18n.LocalBoomStrings
import com.example.core.security.AppLockManager
import com.example.data.local.BoomSettingsSnapshot
import com.example.data.local.VisibilityOption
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
import com.example.ui.theme.BoomHeaderGradientDark
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    useNavigationRail: Boolean,
    profile: LocalProfileEntity?,
    settings: BoomSettingsSnapshot,
    transportState: TransportConnectionState,
    onSelectTab: (BoomTab) -> Unit,
    onSearchClick: () -> Unit,
    onNewMessageClick: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenMediaGallery: () -> Unit,
    onOpenLanguage: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenBlocked: () -> Unit,
    onOpenAbout: () -> Unit,
    onLogout: (wipeLocal: Boolean) -> Unit,
    onDeleteAccount: (wipeLocal: Boolean) -> Unit
) {
    val strings = LocalBoomStrings.current
    var showLogoutDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            BoomMainTopBar(
                profile = profile,
                transportState = transportState,
                onSearchClick = onSearchClick,
                onNewMessageClick = onNewMessageClick,
                onProfileClick = onOpenProfile
            )
        },
        bottomBar = {
            if (!useNavigationRail) {
                BoomBottomNavigationBar(selectedTab = BoomTab.SETTINGS, onSelectTab = onSelectTab)
            }
        }
    ) { padding ->
        Row(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (useNavigationRail) {
                BoomSideNavigationRail(selectedTab = BoomTab.SETTINGS, onSelectTab = onSelectTab)
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenProfile).testTag("settings_profile_card"),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            BoomAvatar(profile?.displayName ?: "B", profile?.avatarLocalPath, size = 60.dp, showOnlineDot = true, isOnline = true)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(profile?.displayName ?: "Local Profile", style = MaterialTheme.typography.titleLarge)
                                Text(profile?.about ?: strings.defaultAbout, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(profile?.phoneNumber.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                        }
                    }
                }

                item {
                    SettingsRowItem(Icons.Filled.PrivacyTip, strings.settingsPrivacy, "Last seen, online, read receipts", onOpenPrivacy, "settings_privacy_row")
                }
                item {
                    SettingsRowItem(Icons.Filled.Security, strings.settingsSecurity, "App lock PIN, biometrics, encryption", onOpenSecurity, "settings_security_row")
                }
                item {
                    val backupSubtitle = if (settings.backupEnabled) "${strings.backupStatusEnabled} • Encrypted Drive" else strings.backupStatusDisabled
                    SettingsRowItem(Icons.Filled.Backup, strings.settingsBackup, backupSubtitle, onOpenBackup, "settings_backup_row")
                }
                item {
                    SettingsRowItem(Icons.Filled.PermMedia, strings.settingsMediaGallery, "Photos, videos, voice notes, docs", onOpenMediaGallery, "settings_media_row")
                }
                item {
                    SettingsRowItem(Icons.Filled.Language, strings.settingsLanguage, settings.language.nativeName, onOpenLanguage, "settings_language_row")
                }
                item {
                    SettingsRowItem(Icons.Filled.Brightness6, strings.settingsTheme, settings.themeMode.name, onOpenTheme, "settings_theme_row")
                }
                item {
                    SettingsRowItem(Icons.Filled.Block, strings.settingsBlockedUsers, "Manage blocked contacts", onOpenBlocked, "settings_blocked_row")
                }
                item {
                    SettingsRowItem(Icons.Filled.Info, strings.settingsAboutBoom, "Architecture, offline delivery, servers", onOpenAbout, "settings_about_row")
                }
                item {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showLogoutDialog = true },
                        modifier = Modifier.fillMaxWidth().testTag("settings_logout_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ExitToApp, null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.logout)
                    }
                }
                item {
                    OutlinedButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.fillMaxWidth().testTag("settings_delete_account_button"),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Filled.DeleteForever, null, tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.deleteAccount, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }

    if (showLogoutDialog) {
        var wipeLocal by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text(strings.logout) },
            text = {
                Column {
                    Text("Sign out of your Firebase authentication session. Your local SQLCipher vault stays on this device unless you choose to wipe it.")
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wipeLocal, onCheckedChange = { wipeLocal = it })
                        Text("Also wipe local encrypted chats & media", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLogoutDialog = false; onLogout(wipeLocal) }) { Text(strings.logout) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showDeleteDialog) {
        var wipeLocal by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(strings.deleteAccount) },
            text = {
                Column {
                    Text(strings.deleteAccountWarning)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = wipeLocal, onCheckedChange = { wipeLocal = it })
                        Text("Permanently erase local SQLCipher database & private media", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDeleteDialog = false; onDeleteAccount(wipeLocal) }) {
                    Text(strings.deleteAccount, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun PrivacySettingsScreen(
    settings: BoomSettingsSnapshot,
    onUpdatePrivacy: (
        lastSeen: VisibilityOption?,
        online: VisibilityOption?,
        photo: VisibilityOption?,
        about: VisibilityOption?,
        readReceipts: Boolean?,
        hideLockScreen: Boolean?,
        sound: Boolean?,
        vibrate: Boolean?
    ) -> Unit,
    onOpenBlockedUsers: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsPrivacy, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            VisibilityRow("Last Seen Visibility", settings.lastSeenVisibility) { onUpdatePrivacy(it, null, null, null, null, null, null, null) }
            VisibilityRow("Online Status Visibility", settings.onlineVisibility) { onUpdatePrivacy(null, it, null, null, null, null, null, null) }
            VisibilityRow("Profile Photo Visibility", settings.profilePhotoVisibility) { onUpdatePrivacy(null, null, it, null, null, null, null, null) }
            VisibilityRow("About Visibility", settings.aboutVisibility) { onUpdatePrivacy(null, null, null, it, null, null, null, null) }

            SwitchRow("Read Receipts", "Show blue ticks when you read messages", settings.readReceiptsEnabled) {
                onUpdatePrivacy(null, null, null, null, it, null, null, null)
            }
            SwitchRow("Hide Lock-Screen Message Content", "Mask sender names & previews in notifications", settings.lockScreenHideContent) {
                onUpdatePrivacy(null, null, null, null, null, it, null, null)
            }
            SwitchRow("Notification Sound", "Play tone for incoming encrypted messages", settings.notificationSoundEnabled) {
                onUpdatePrivacy(null, null, null, null, null, null, it, null)
            }
            SwitchRow("Vibration", "Vibrate on alerts and calls", settings.notificationVibrationEnabled) {
                onUpdatePrivacy(null, null, null, null, null, null, null, it)
            }
            SettingsRowItem(Icons.Filled.Block, strings.settingsBlockedUsers, "View & unblock contacts", onOpenBlockedUsers, "privacy_blocked_users")
        }
    }
}

@Composable
private fun VisibilityRow(title: String, current: VisibilityOption, onSelect: (VisibilityOption) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().clickable { expanded = true }
    ) {
        Box {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(current.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                VisibilityOption.entries.forEach { opt ->
                    DropdownMenuItem(text = { Text(opt.name) }, onClick = { expanded = false; onSelect(opt) })
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
fun SecuritySettingsScreen(
    settings: BoomSettingsSnapshot,
    ownPublicKey: String,
    onSetupPin: () -> Unit,
    onDisableAppLock: () -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onOpenBackupSettings: () -> Unit,
    onOpenGoogleAccount: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val context = LocalContext.current
    val biometricSupported = remember { AppLockManager.isBiometricAvailable(context) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsSecurity, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("App Lock PIN", style = MaterialTheme.typography.titleSmall)
                            Text(if (settings.appLockEnabled) "Enabled (PBKDF2 salted hash)" else "Disabled", style = MaterialTheme.typography.bodySmall)
                        }
                        if (settings.appLockEnabled) {
                            TextButton(onClick = onDisableAppLock) { Text("Disable") }
                        } else {
                            TextButton(onClick = onSetupPin, modifier = Modifier.testTag("enable_pin_lock_button")) { Text("Set PIN") }
                        }
                    }
                    if (settings.appLockEnabled) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Fingerprint, null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(strings.unlockWithBiometrics, style = MaterialTheme.typography.titleSmall)
                                Text(if (biometricSupported) "Fingerprint / Face unlock ready" else "Biometrics unavailable on device", style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = settings.biometricEnabled,
                                enabled = biometricSupported,
                                onCheckedChange = onToggleBiometric
                            )
                        }
                    }
                }
            }

            SettingsRowItem(Icons.Filled.Key, "Backup Password & Recovery Key", "Manage zero-knowledge Drive backup keys", onOpenBackupSettings, "security_backup_keys")
            SettingsRowItem(Icons.Filled.Backup, "Linked Google Account", settings.linkedGoogleEmail ?: "Not connected", onOpenGoogleAccount, "security_google_account")

            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.VerifiedUser, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Encryption Verification", style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("• Database: SQLCipher AES-256 (Keystore wrapped)", style = MaterialTheme.typography.bodySmall)
                    Text("• Messaging: ECDH P-256 + HKDF-SHA256 + AES-256-GCM", style = MaterialTheme.typography.bodySmall)
                    Text("• Backup: PBKDF2 (310k) + AES-256-GCM + Recovery Key", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Text("Public Key Hash: ${ownPublicKey.take(24)}...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun AppLockScreen(
    isSetupMode: Boolean,
    storedPinHash: String?,
    biometricEnabled: Boolean,
    onVerifyPin: (String, String?) -> Boolean,
    onPinCreated: (String) -> Unit,
    onUnlocked: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val strings = LocalBoomStrings.current
    val context = LocalContext.current
    var pinInput by remember { mutableStateOf("") }
    var firstSetupPin by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(biometricEnabled, isSetupMode) {
        if (!isSetupMode && biometricEnabled && context is FragmentActivity) {
            AppLockManager.showBiometricPrompt(
                activity = context,
                title = strings.appLockTitle,
                subtitle = strings.unlockWithBiometrics,
                negativeButtonText = "Use PIN",
                onSuccess = onUnlocked,
                onError = { errorMsg = it }
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BoomHeaderGradientDark)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(44.dp))
            Spacer(Modifier.height(12.dp))
            Text(
                text = when {
                    isSetupMode && firstSetupPin == null -> strings.setPin
                    isSetupMode -> strings.confirmPin
                    else -> strings.appLockTitle
                },
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = strings.enterPin,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.78f)
            )
            Spacer(Modifier.height(22.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(6) { idx ->
                    val filled = idx < pinInput.length
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(if (filled) Color.White else Color.White.copy(alpha = 0.25f))
                    )
                }
            }

            if (!errorMsg.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(errorMsg!!, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(24.dp))

            // Numeric PIN keypad
            val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("BIO", "0", "DEL"))
            rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    row.forEach { key ->
                        Surface(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .clickable {
                                    errorMsg = null
                                    when (key) {
                                        "DEL" -> if (pinInput.isNotEmpty()) pinInput = pinInput.dropLast(1)
                                        "BIO" -> {
                                            if (!isSetupMode && biometricEnabled && context is FragmentActivity) {
                                                AppLockManager.showBiometricPrompt(
                                                    activity = context,
                                                    title = strings.appLockTitle,
                                                    subtitle = strings.unlockWithBiometrics,
                                                    negativeButtonText = "Use PIN",
                                                    onSuccess = onUnlocked,
                                                    onError = { errorMsg = it }
                                                )
                                            }
                                        }
                                        else -> if (pinInput.length < 6) {
                                            pinInput += key
                                        }
                                    }
                                },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when (key) {
                                    "DEL" -> Icon(Icons.Filled.Backspace, "Delete digit", tint = Color.White)
                                    "BIO" -> Icon(Icons.Filled.Fingerprint, "Biometric", tint = Color.White)
                                    else -> Text(key, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            BoomGradientButton(
                text = if (isSetupMode && firstSetupPin == null) "Next" else strings.confirm,
                enabled = pinInput.length >= 4,
                onClick = {
                    if (isSetupMode) {
                        if (firstSetupPin == null) {
                            firstSetupPin = pinInput
                            pinInput = ""
                        } else if (firstSetupPin == pinInput) {
                            onPinCreated(pinInput)
                        } else {
                            errorMsg = "PINs did not match. Try again."
                            firstSetupPin = null
                            pinInput = ""
                        }
                    } else {
                        if (onVerifyPin(pinInput, storedPinHash)) {
                            onUnlocked()
                        } else {
                            errorMsg = "Incorrect PIN"
                            pinInput = ""
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(0.7f),
                testTag = "pin_confirm_button"
            )

            if (isSetupMode && onBack != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onBack) { Text(strings.cancel, color = Color.White) }
            }
        }
    }
}

@Composable
fun LanguageSelectionScreen(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsLanguage, onBack = onBack) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AppLanguage.entries.forEach { lang ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onSelectLanguage(lang) }
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = lang == currentLanguage, onClick = { onSelectLanguage(lang) })
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(lang.nativeName, style = MaterialTheme.typography.titleMedium)
                            Text(lang.displayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThemeSettingsScreen(
    currentTheme: ThemeMode,
    onSelectTheme: (ThemeMode) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val options = listOf(
        ThemeMode.SYSTEM to strings.themeSystem,
        ThemeMode.LIGHT to strings.themeLight,
        ThemeMode.DARK to strings.themeDark
    )
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsTheme, onBack = onBack) }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { (mode, label) ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().clickable { onSelectTheme(mode) }
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == currentTheme, onClick = { onSelectTheme(mode) })
                        Spacer(Modifier.width(10.dp))
                        Text(label, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun BlockedUsersScreen(
    blockedContacts: List<ContactEntity>,
    onUnblock: (ContactEntity) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsBlockedUsers, onBack = onBack) }
    ) { padding ->
        if (blockedContacts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                EmptyStateCard(
                    icon = Icons.Filled.Block,
                    title = strings.settingsBlockedUsers,
                    body = "You have not blocked any contacts."
                )
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize().padding(padding)) {
                items(blockedContacts, key = { it.contactId }) { ct ->
                    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            BoomAvatar(ct.displayName, ct.avatarLocalPath, size = 44.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(ct.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(ct.phoneNumber, style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = { onUnblock(ct) }) {
                                Text(strings.unblockUser)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AboutBoomScreen(
    settings: BoomSettingsSnapshot,
    serverTestStatus: String?,
    onTestServer: (apiUrl: String) -> Unit,
    onSaveEndpoints: (ws: String, api: String, stun: String, turn: String, turnUser: String, turnPass: String) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    var wsUrl by remember(settings.signalingWsUrl) { mutableStateOf(settings.signalingWsUrl) }
    var apiUrl by remember(settings.apiBaseUrl) { mutableStateOf(settings.apiBaseUrl) }
    var stunUrl by remember(settings.stunUrl) { mutableStateOf(settings.stunUrl) }
    var turnUrl by remember(settings.turnUrl) { mutableStateOf(settings.turnUrl) }
    var turnUser by remember(settings.turnUsername) { mutableStateOf(settings.turnUsername) }
    var turnPass by remember(settings.turnCredential) { mutableStateOf(settings.turnCredential) }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsAboutBoom, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("BOOM Architecture & Privacy Guarantee", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "• Firebase: Strictly used for Phone Number Authentication and wake-up push notifications (zero chat or media storage).\n" +
                            "• Local Storage: Room Database encrypted with SQLCipher AES-256 and Android Keystore hardware-backed key wrapping.\n" +
                            "• Offline Message Delivery: When a recipient is offline, E2EE ciphertexts are buffered temporarily in an ephemeral queue on the companion WebSocket server and permanently deleted immediately upon recipient ACK.\n" +
                            "• Optional Backup: Zero-knowledge PBKDF2 + AES-256-GCM encrypted bundle in Google Drive appDataFolder or portable .boombak files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Companion Relay (Render / VPS) & STUN/TURN", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Tip: Paste your Render URL (e.g. https://boom-relay.onrender.com) — wss:// auto-fills automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = apiUrl,
                        onValueChange = { updated ->
                            apiUrl = updated
                            val trimmed = updated.trim().trimEnd('/')
                            if (trimmed.startsWith("https://") &&
                                (wsUrl.isBlank() || wsUrl.contains("example.com") || wsUrl.startsWith("wss://"))
                            ) {
                                wsUrl = "wss://" + trimmed.removePrefix("https://")
                            }
                        },
                        label = { Text("Relay API Base URL (https://)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("relay_api_url_input")
                    )
                    OutlinedTextField(
                        value = wsUrl,
                        onValueChange = { wsUrl = it },
                        label = { Text("Signaling WebSocket URL (wss://)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("relay_ws_url_input")
                    )
                    OutlinedTextField(value = stunUrl, onValueChange = { stunUrl = it }, label = { Text("STUN Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = turnUrl, onValueChange = { turnUrl = it }, label = { Text("TURN Server URL (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = turnUser, onValueChange = { turnUser = it }, label = { Text("TURN Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = turnPass, onValueChange = { turnPass = it }, label = { Text("TURN Credential") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    serverTestStatus?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (status.startsWith("Error:")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }

                    OutlinedButton(
                        onClick = { onTestServer(apiUrl) },
                        modifier = Modifier.fillMaxWidth().testTag("test_relay_server_button")
                    ) {
                        Text("Test & Wake Relay Server")
                    }

                    BoomGradientButton(
                        text = strings.save,
                        onClick = { onSaveEndpoints(wsUrl, apiUrl, stunUrl, turnUrl, turnUser, turnPass) },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "save_relay_endpoints_button"
                    )
                }
            }
        }
    }
}
