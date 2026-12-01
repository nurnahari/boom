package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import com.example.R
import com.example.backup.BackupProgressState
import com.example.core.i18n.LocalBoomStrings
import com.example.data.local.BoomSettingsSnapshot
import com.example.ui.components.BoomGradientButton
import com.example.ui.components.BoomSubScreenTopBar
import com.example.ui.theme.StatusErrorRose
import com.example.ui.theme.StatusOnlineEmerald
import com.example.ui.theme.StatusWarningAmber
import com.example.ui.viewmodel.BackupWizardState
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BackupSettingsScreen(
    settings: BoomSettingsSnapshot,
    wizardState: BackupWizardState,
    progressState: BackupProgressState,
    onOpenGoogleAccount: () -> Unit,
    onOpenRestore: () -> Unit,
    onGenerateRecoveryKey: () -> Unit,
    onCompleteKeySetup: (password: String, confirmedSaved: Boolean) -> Unit,
    onChangeBackupPassword: (currentSecret: String, usingRecoveryKey: Boolean, newPassword: String) -> Unit,
    onEnableAutoBackup: (password: String) -> Unit,
    onDisableAutoBackup: () -> Unit,
    onExportBackupFile: (uri: Uri, password: String) -> Unit,
    onDisableBackup: () -> Unit,
    onManualBackup: (password: String) -> Unit,
    onDeleteCloudBackup: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val context = LocalContext.current
    var showKeySetupWizard by remember { mutableStateOf(false) }
    var showBackupPasswordPrompt by remember { mutableStateOf(false) }
    var showAutoBackupPasswordPrompt by remember { mutableStateOf(false) }
    var pendingExportUri by remember { mutableStateOf<Uri?>(null) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showDisableWarningDialog by remember { mutableStateOf(false) }

    val exportFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            pendingExportUri = uri
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.settingsBackup, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // MANDATORY NO BACKUP = NO DATA RECOVERY WARNING CARD
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = StatusWarningAmber.copy(alpha = 0.14f)
                ),
                border = BorderStroke(1.dp, StatusWarningAmber.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth().testTag("no_backup_warning_card")
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = StatusWarningAmber)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = strings.backupWarningMandatory,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Backup Status & Metadata Card
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (settings.backupEnabled) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = if (settings.backupEnabled) StatusOnlineEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Backup Status: ${if (settings.backupEnabled) strings.backupStatusEnabled else strings.backupStatusDisabled}",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (settings.recoveryKeyConfirmed) "Protected by PBKDF2 + AES-256-GCM + Recovery Key"
                                else "Not encrypted for cloud yet",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    val lastDate = if (settings.lastBackupAt > 0L) {
                        SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(settings.lastBackupAt))
                    } else strings.neverBackedUp
                    val sizeText = if (settings.lastBackupSizeBytes > 0L) {
                        "${(settings.lastBackupSizeBytes / 1024).coerceAtLeast(1)} KB"
                    } else "-"

                    Text("${strings.lastBackupLabel}: $lastDate", style = MaterialTheme.typography.bodySmall)
                    Text("Backup Size: $sizeText", style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Google Account: ${settings.linkedGoogleEmail ?: "Not connected"}",
                        style = MaterialTheme.typography.bodySmall
                    )

                    if (!settings.lastBackupError.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StatusErrorRose.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Last Backup Warning: ${settings.lastBackupError}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StatusErrorRose,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    if (progressState.isWorking) {
                        LinearProgressIndicator(
                            progress = { progressState.progressFraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(progressState.statusText, style = MaterialTheme.typography.labelSmall)
                    }

                    wizardState.statusMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = StatusOnlineEmerald)
                    }
                    wizardState.errorMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = StatusErrorRose)
                    }
                }
            }

            // Primary Backup Actions
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onOpenGoogleAccount,
                        modifier = Modifier.fillMaxWidth().testTag("backup_google_account_button")
                    ) {
                        Icon(Icons.Filled.AccountCircle, null)
                        Spacer(Modifier.width(8.dp))
                        Text(if (settings.linkedGoogleEmail == null) strings.connectGoogleAccount else "Manage Google Account (${settings.linkedGoogleEmail})")
                    }

                    if (!settings.recoveryKeyConfirmed) {
                        BoomGradientButton(
                            text = "Enable Encrypted Backup & Recovery Key",
                            icon = Icons.Filled.Key,
                            onClick = {
                                onGenerateRecoveryKey()
                                showKeySetupWizard = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "setup_backup_keys_button"
                        )
                    } else {
                        BoomGradientButton(
                            text = strings.backupNow,
                            icon = Icons.Filled.Backup,
                            enabled = !progressState.isWorking,
                            onClick = { showBackupPasswordPrompt = true },
                            modifier = Modifier.fillMaxWidth(),
                            testTag = "backup_now_button"
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(strings.autoBackup, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    strings.autoBackupScheduleSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.autoBackupEnabled,
                                onCheckedChange = { wantEnabled ->
                                    if (wantEnabled) showAutoBackupPasswordPrompt = true
                                    else onDisableAutoBackup()
                                },
                                modifier = Modifier.testTag("auto_backup_switch")
                            )
                        }

                        OutlinedButton(
                            enabled = !progressState.isWorking,
                            onClick = { exportFileLauncher.launch("boom_backup.boombak") },
                            modifier = Modifier.fillMaxWidth().testTag("export_boombak_file_button")
                        ) {
                            Icon(Icons.Filled.FileDownload, null)
                            Spacer(Modifier.width(8.dp))
                            Text(strings.exportEncryptedFile)
                        }

                        OutlinedButton(
                            onClick = { showChangePasswordDialog = true },
                            modifier = Modifier.fillMaxWidth().testTag("change_backup_password_button")
                        ) {
                            Icon(Icons.Filled.Lock, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Change Backup Password")
                        }

                        if (settings.backupEnabled) {
                            TextButton(onClick = { showDisableWarningDialog = true }) {
                                Text("Disable Backup", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenRestore,
                        modifier = Modifier.fillMaxWidth().testTag("open_restore_backup_button")
                    ) {
                        Icon(Icons.Filled.Restore, null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.restoreBackup)
                    }

                    if (settings.backupDriveFileId != null || settings.lastBackupAt > 0L) {
                        OutlinedButton(
                            onClick = { showDeleteConfirmDialog = true },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().testTag("delete_cloud_backup_button")
                        ) {
                            Icon(Icons.Filled.DeleteForever, null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(8.dp))
                            Text(strings.deleteCloudBackup, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }

    // First-Time Backup Password + Recovery Key Setup Wizard
    if (showKeySetupWizard) {
        var password by remember { mutableStateOf("") }
        var confirmPassword by remember { mutableStateOf("") }
        var savedChecked by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showKeySetupWizard = false },
            title = { Text(strings.createBackupPasswordTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(strings.backupLostKeyWarning, style = MaterialTheme.typography.bodySmall, color = StatusErrorRose)
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("${strings.backupPasswordLabel} (min 8 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("wizard_backup_password_input")
                    )
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirm Backup Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(strings.recoveryKeyTitle, style = MaterialTheme.typography.titleSmall)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = wizardState.generatedRecoveryKey,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText("BOOM Recovery Key", wizardState.generatedRecoveryKey))
                            }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy recovery key")
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = savedChecked,
                            onCheckedChange = { savedChecked = it },
                            modifier = Modifier.testTag("recovery_key_saved_checkbox")
                        )
                        Text(strings.recoveryKeySavedConfirm, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = password.length >= 8 && password == confirmPassword && savedChecked,
                    onClick = {
                        onCompleteKeySetup(password, savedChecked)
                        showKeySetupWizard = false
                    }
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showKeySetupWizard = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showBackupPasswordPrompt) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBackupPasswordPrompt = false },
            title = { Text("Enter Backup Password") },
            text = {
                Column {
                    Text("Your backup is encrypted locally on your device before uploading to Google Drive.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(strings.backupPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = password.length >= 8,
                    onClick = {
                        showBackupPasswordPrompt = false
                        onManualBackup(password)
                    }
                ) { Text(strings.backupNow) }
            },
            dismissButton = {
                TextButton(onClick = { showBackupPasswordPrompt = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showAutoBackupPasswordPrompt) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAutoBackupPasswordPrompt = false },
            title = { Text("Enable Scheduled Auto-Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter your Backup Password once so Android Keystore can wrap the encryption key for daily Wi-Fi backups. Your password is never saved on disk.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(strings.backupPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("auto_backup_password_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = password.length >= 8,
                    onClick = {
                        showAutoBackupPasswordPrompt = false
                        onEnableAutoBackup(password)
                    }
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showAutoBackupPasswordPrompt = false }) { Text(strings.cancel) }
            }
        )
    }

    pendingExportUri?.let { exportUri ->
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingExportUri = null },
            title = { Text(strings.exportEncryptedFile) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter your Backup Password to seal a portable AES-256-GCM .boombak archive to the selected location.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(strings.backupPasswordLabel) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("export_boombak_password_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = password.length >= 8,
                    onClick = {
                        pendingExportUri = null
                        onExportBackupFile(exportUri, password)
                    }
                ) { Text(strings.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { pendingExportUri = null }) { Text(strings.cancel) }
            }
        )
    }

    if (showChangePasswordDialog) {
        var currentSecret by remember { mutableStateOf("") }
        var newPass by remember { mutableStateOf("") }
        var useRecovery by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showChangePasswordDialog = false },
            title = { Text("Change Backup Password") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useRecovery, onCheckedChange = { useRecovery = it })
                        Text("Unlock using Recovery Key instead", style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(
                        value = currentSecret,
                        onValueChange = { currentSecret = it },
                        label = { Text(if (useRecovery) "Recovery Key" else "Current Backup Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPass,
                        onValueChange = { newPass = it },
                        label = { Text("New Backup Password (min 8 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = currentSecret.isNotBlank() && newPass.length >= 8,
                    onClick = {
                        onChangeBackupPassword(currentSecret, useRecovery, newPass)
                        showChangePasswordDialog = false
                    }
                ) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showChangePasswordDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showDisableWarningDialog) {
        AlertDialog(
            onDismissRequest = { showDisableWarningDialog = false },
            title = { Text("Disable Encrypted Backup?") },
            text = { Text("If you disable backup and later uninstall BOOM or lose your device, your newer local messages and media cannot be recovered.") },
            confirmButton = {
                TextButton(onClick = { showDisableWarningDialog = false; onDisableBackup() }) { Text("Disable") }
            },
            dismissButton = {
                TextButton(onClick = { showDisableWarningDialog = false }) { Text(strings.cancel) }
            }
        )
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text("Delete Cloud Backup?") },
            text = { Text("This permanently deletes your encrypted backup from Google Drive appDataFolder. Your local data remains on this device until uninstalled.") },
            confirmButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false; onDeleteCloudBackup() }) {
                    Text(strings.delete, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) { Text(strings.cancel) }
            }
        )
    }
}

@Composable
fun GoogleAccountScreen(
    linkedEmail: String?,
    wizardState: BackupWizardState,
    onAuthorizeDrive: suspend () -> Pair<String?, android.app.PendingIntent?>,
    onGoogleAccountLinked: (email: String, token: String?) -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var localError by remember { mutableStateOf<String?>(null) }

    val driveResolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            try {
                val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(res.data)
                onGoogleAccountLinked(linkedEmail ?: "Google Drive Linked", authResult.accessToken)
            } catch (e: Exception) {
                localError = e.localizedMessage ?: "Drive authorization cancelled."
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = "Google Drive Account", onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Encrypted Google Drive Storage", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "BOOM uses Google OAuth with the private appDataFolder scope so only encrypted BOOM backups are stored—never readable by Google or third parties.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!linkedEmail.isNullOrBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = StatusOnlineEmerald)
                            Spacer(Modifier.width(8.dp))
                            Text("Connected: $linkedEmail", style = MaterialTheme.typography.titleSmall)
                        }
                    }
                    (localError ?: wizardState.errorMessage)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = StatusErrorRose)
                    }
                    wizardState.statusMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = StatusOnlineEmerald)
                    }

                    BoomGradientButton(
                        text = if (linkedEmail.isNullOrBlank()) strings.connectGoogleAccount else "Authorize Drive Access",
                        onClick = {
                            scope.launch {
                                localError = null
                                try {
                                    val cm = CredentialManager.create(context)
                                    val webClientId = context.getString(R.string.default_web_client_id)
                                    val option = GetSignInWithGoogleOption.Builder(webClientId).build()
                                    val req = GetCredentialRequest.Builder().addCredentialOption(option).build()
                                    val result = cm.getCredential(context, req)
                                    val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
                                    val email = googleCred.id

                                    val (token, pendingIntent) = onAuthorizeDrive()
                                    onGoogleAccountLinked(email, token)
                                    if (pendingIntent != null) {
                                        driveResolutionLauncher.launch(IntentSenderRequest.Builder(pendingIntent).build())
                                    }
                                } catch (e: Exception) {
                                    localError = e.localizedMessage ?: "Unable to connect Google Account."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "connect_google_drive_button"
                    )

                    if (!linkedEmail.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.disconnectGoogleAccount)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RestoreBackupScreen(
    linkedEmail: String?,
    wizardState: BackupWizardState,
    progressState: BackupProgressState,
    onOpenGoogleAccount: () -> Unit,
    onCheckRemoteBackup: () -> Unit,
    onRestoreBackup: (secret: String, isRecoveryKey: Boolean) -> Unit,
    onRestoreLocalFile: (uri: Uri, secret: String, isRecoveryKey: Boolean) -> Unit,
    onBack: () -> Unit
) {
    val strings = LocalBoomStrings.current
    var secretInput by remember { mutableStateOf("") }
    var useRecoveryKey by remember { mutableStateOf(false) }
    var selectedLocalUri by remember { mutableStateOf<Uri?>(null) }

    val openLocalBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedLocalUri = uri
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = { BoomSubScreenTopBar(title = strings.restoreBackup, onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Restore Encrypted Backup", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "1. Connect Google Drive OR pick a local .boombak file.\n2. BOOM verifies your encrypted archive.\n3. Enter your Backup Password or Recovery Key to decrypt locally.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(strings.backupLostKeyWarning, style = MaterialTheme.typography.bodySmall, color = StatusErrorRose)

                    OutlinedButton(onClick = onOpenGoogleAccount, modifier = Modifier.fillMaxWidth()) {
                        Text(linkedEmail?.let { "Google Account: $it" } ?: strings.connectGoogleAccount)
                    }

                    if (wizardState.driveAccessToken != null) {
                        OutlinedButton(onClick = onCheckRemoteBackup, modifier = Modifier.fillMaxWidth()) {
                            Text("Check for Existing Backup")
                        }
                    }

                    OutlinedButton(
                        onClick = { openLocalBackupLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth().testTag("pick_local_boombak_button")
                    ) {
                        Icon(Icons.Filled.FileUpload, null)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.importEncryptedFile)
                    }

                    selectedLocalUri?.let { uri ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = StatusOnlineEmerald.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Selected file: ${uri.lastPathSegment ?: "backup.boombak"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusOnlineEmerald,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { selectedLocalUri = null }) {
                                    Text("Use Drive")
                                }
                            }
                        }
                    }

                    if (wizardState.checkedRemoteBackup && wizardState.remoteBackupFound == null && selectedLocalUri == null) {
                        Surface(shape = RoundedCornerShape(12.dp), color = StatusWarningAmber.copy(alpha = 0.16f), modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = strings.noBackupFoundMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    wizardState.remoteBackupFound?.let { meta ->
                        if (selectedLocalUri == null) {
                            Surface(shape = RoundedCornerShape(12.dp), color = StatusOnlineEmerald.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = "Encrypted backup found: ${meta.name} (${(meta.sizeBytes / 1024).coerceAtLeast(1)} KB)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = StatusOnlineEmerald,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useRecoveryKey, onCheckedChange = { useRecoveryKey = it })
                        Text("Restore using Recovery Key instead of password", style = MaterialTheme.typography.bodySmall)
                    }

                    OutlinedTextField(
                        value = secretInput,
                        onValueChange = { secretInput = it },
                        label = { Text(if (useRecoveryKey) "BOOM Recovery Key" else strings.backupPasswordLabel) },
                        visualTransformation = if (useRecoveryKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("restore_secret_input")
                    )

                    if (progressState.isWorking) {
                        LinearProgressIndicator(progress = { progressState.progressFraction }, modifier = Modifier.fillMaxWidth())
                        Text(progressState.statusText, style = MaterialTheme.typography.labelSmall)
                    }

                    wizardState.errorMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = StatusErrorRose)
                    }
                    wizardState.statusMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = StatusOnlineEmerald)
                    }

                    BoomGradientButton(
                        text = if (selectedLocalUri != null) "Restore from .boombak File" else strings.restoreBackup,
                        icon = Icons.Filled.Restore,
                        enabled = secretInput.isNotBlank() && !progressState.isWorking,
                        onClick = {
                            val localUri = selectedLocalUri
                            if (localUri != null) {
                                onRestoreLocalFile(localUri, secretInput, useRecoveryKey)
                            } else {
                                onRestoreBackup(secretInput, useRecoveryKey)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "execute_restore_button"
                    )
                }
            }
        }
    }
}
