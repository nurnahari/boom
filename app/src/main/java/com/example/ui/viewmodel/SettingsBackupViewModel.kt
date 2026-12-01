package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BoomApplication
import com.example.backup.BackupProgressState
import com.example.backup.DriveBackupMetadata
import com.example.backup.EncryptedBackupManager
import com.example.core.i18n.AppLanguage
import com.example.core.security.AppLockManager
import com.example.data.local.VisibilityOption
import com.example.ui.theme.ThemeMode
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

data class BackupWizardState(
    val generatedRecoveryKey: String = "",
    val driveAccessToken: String? = null,
    val remoteBackupFound: DriveBackupMetadata? = null,
    val checkedRemoteBackup: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class SettingsBackupViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BoomApplication

    val backupProgress: StateFlow<BackupProgressState> = app.backupManager.progress

    private val _wizard = MutableStateFlow(BackupWizardState())
    val wizard: StateFlow<BackupWizardState> = _wizard.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _serverTestStatus = MutableStateFlow<String?>(null)
    val serverTestStatus: StateFlow<String?> = _serverTestStatus.asStateFlow()

    fun clearMessages() {
        _actionMessage.value = null
        _serverTestStatus.value = null
        _wizard.value = _wizard.value.copy(statusMessage = null, errorMessage = null)
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { app.preferences.setThemeMode(mode) }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { app.preferences.setLanguage(language) }
    }

    fun updateProfile(displayName: String, about: String, avatarUri: Uri?) {
        viewModelScope.launch {
            val current = app.database.profileDao().getProfileOnce() ?: return@launch
            if (displayName.isBlank()) {
                _actionMessage.value = "Display name cannot be empty"
                return@launch
            }
            app.repository.saveLocalProfile(
                uid = current.uid,
                phoneNumber = current.phoneNumber,
                displayName = displayName,
                about = about,
                avatarUri = avatarUri,
                existingAvatarPath = current.avatarLocalPath
            )
            _actionMessage.value = "Local profile updated"
        }
    }

    fun updatePrivacy(
        lastSeen: VisibilityOption? = null,
        online: VisibilityOption? = null,
        photo: VisibilityOption? = null,
        about: VisibilityOption? = null,
        readReceipts: Boolean? = null,
        hideLockScreen: Boolean? = null,
        sound: Boolean? = null,
        vibrate: Boolean? = null
    ) {
        viewModelScope.launch {
            app.preferences.updatePrivacy(lastSeen, online, photo, about, readReceipts)
            app.preferences.updateNotificationPrefs(hideLockScreen, sound, vibrate)
        }
    }

    fun enablePinLock(pin: String) {
        if (pin.length !in 4..6 || !pin.all { it.isDigit() }) {
            _actionMessage.value = "PIN must be 4 to 6 digits"
            return
        }
        viewModelScope.launch {
            val hashed = AppLockManager.hashPin(pin)
            app.preferences.setAppLockPin(hashed, enabled = true)
            _actionMessage.value = "App Lock PIN enabled"
        }
    }

    fun disableAppLock() {
        viewModelScope.launch {
            app.preferences.disableAppLock()
            _actionMessage.value = "App Lock disabled"
        }
    }

    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setBiometricEnabled(enabled)
        }
    }

    fun verifyPin(pin: String, storedHash: String?): Boolean {
        if (storedHash.isNullOrBlank()) return true
        return AppLockManager.verifyPin(pin, storedHash)
    }

    fun updateServerEndpoints(
        wsUrl: String,
        apiUrl: String,
        stunUrl: String,
        turnUrl: String,
        turnUser: String,
        turnPass: String
    ) {
        viewModelScope.launch {
            app.preferences.updateServerEndpoints(wsUrl, apiUrl, stunUrl, turnUrl, turnUser, turnPass)
            app.ensureTransportConnected()
            _actionMessage.value = "Server endpoints saved"
        }
    }

    fun testServerConnection(apiUrl: String) {
        viewModelScope.launch {
            _serverTestStatus.value = "Waking & testing relay server (up to 55s if sleeping)..."
            val res = app.transportClient.testAndWakeServer(apiUrl)
            _serverTestStatus.value = res.fold(
                onSuccess = { msg -> "OK: $msg" },
                onFailure = { ex -> "Error: ${ex.message}" }
            )
        }
    }

    // ---- Google Drive Backup & Recovery Key Flow ----

    fun generateNewRecoveryKey() {
        val key = app.backupManager.generateRecoveryKey()
        _wizard.value = _wizard.value.copy(generatedRecoveryKey = key, errorMessage = null)
    }

    fun saveLinkedGoogleAccount(email: String, accessToken: String?) {
        viewModelScope.launch {
            app.preferences.saveGoogleAccount(email)
            _wizard.value = _wizard.value.copy(
                driveAccessToken = accessToken,
                statusMessage = "Connected $email",
                errorMessage = null
            )
            if (!accessToken.isNullOrBlank()) {
                checkRemoteBackup(accessToken)
            }
        }
    }

    fun disconnectGoogleAccount() {
        viewModelScope.launch {
            app.preferences.saveGoogleAccount(null)
            app.backupManager.disableAutoBackup()
            _wizard.value = _wizard.value.copy(
                driveAccessToken = null,
                remoteBackupFound = null,
                checkedRemoteBackup = false,
                statusMessage = "Google account disconnected"
            )
        }
    }

    suspend fun authorizeDriveScope(): Pair<String?, android.app.PendingIntent?> {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(EncryptedBackupManager.DRIVE_APPDATA_SCOPE)))
                .build()
            val res = Identity.getAuthorizationClient(app).authorize(request).await()
            if (res.hasResolution()) {
                null to res.pendingIntent
            } else {
                _wizard.value = _wizard.value.copy(driveAccessToken = res.accessToken)
                res.accessToken to null
            }
        } catch (e: Exception) {
            _wizard.value = _wizard.value.copy(
                errorMessage = "Google Drive OAuth requires an Android OAuth Client ID configured in Google Cloud Console."
            )
            null to null
        }
    }

    fun checkRemoteBackup(accessToken: String) {
        viewModelScope.launch {
            try {
                val found = app.backupManager.findExistingDriveBackup(accessToken)
                _wizard.value = _wizard.value.copy(
                    remoteBackupFound = found,
                    checkedRemoteBackup = true,
                    errorMessage = if (found == null) "No backup found. Your previous device data cannot be recovered." else null
                )
            } catch (e: Exception) {
                _wizard.value = _wizard.value.copy(
                    checkedRemoteBackup = true,
                    errorMessage = e.localizedMessage ?: "Failed checking Google Drive backup."
                )
            }
        }
    }

    fun completeBackupSetup(password: String, confirmedSaved: Boolean, onSuccess: () -> Unit) {
        val recoveryKey = _wizard.value.generatedRecoveryKey
        if (recoveryKey.isBlank()) {
            _wizard.value = _wizard.value.copy(errorMessage = "Generate a Recovery Key first.")
            return
        }
        viewModelScope.launch {
            val res = app.backupManager.setupEncryptionKeys(password, recoveryKey, confirmedSaved)
            res.fold(
                onSuccess = {
                    _wizard.value = _wizard.value.copy(
                        statusMessage = "Encrypted backup protection enabled",
                        errorMessage = null
                    )
                    onSuccess()
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun setBackupEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferences.setBackupEnabled(enabled)
            if (!enabled) {
                app.backupManager.disableAutoBackup()
            }
        }
    }

    fun enableAutoBackup(backupPassword: String) {
        viewModelScope.launch {
            val res = app.backupManager.enableAutoBackupWithPassword(backupPassword)
            res.fold(
                onSuccess = {
                    _wizard.value = _wizard.value.copy(
                        statusMessage = "Scheduled daily Wi-Fi encrypted auto-backup enabled",
                        errorMessage = null
                    )
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun disableAutoBackup() {
        viewModelScope.launch {
            app.backupManager.disableAutoBackup()
            _wizard.value = _wizard.value.copy(
                statusMessage = "Scheduled auto-backup disabled",
                errorMessage = null
            )
        }
    }

    fun exportEncryptedBackupFile(uri: Uri, backupPassword: String) {
        viewModelScope.launch {
            val res = app.backupManager.exportEncryptedBackupToUri(uri, backupPassword)
            res.fold(
                onSuccess = { bytes ->
                    _wizard.value = _wizard.value.copy(
                        statusMessage = "Encrypted .boombak file exported (${(bytes / 1024).coerceAtLeast(1)} KB)",
                        errorMessage = null
                    )
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun importEncryptedBackupFile(
        uri: Uri,
        secretInput: String,
        isRecoveryKey: Boolean,
        onRestored: () -> Unit
    ) {
        viewModelScope.launch {
            val res = app.backupManager.importEncryptedBackupFromUri(uri, secretInput, isRecoveryKey)
            res.fold(
                onSuccess = { count ->
                    _wizard.value = _wizard.value.copy(
                        statusMessage = "Restored $count encrypted messages from .boombak file!",
                        errorMessage = null
                    )
                    onRestored()
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun changeBackupPassword(currentSecret: String, usingRecoveryKey: Boolean, newPass: String) {
        viewModelScope.launch {
            val res = app.backupManager.changeBackupPassword(currentSecret, usingRecoveryKey, newPass)
            res.fold(
                onSuccess = {
                    _wizard.value = _wizard.value.copy(statusMessage = "Backup password updated securely", errorMessage = null)
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun performManualBackup(backupPassword: String) {
        viewModelScope.launch {
            val token = _wizard.value.driveAccessToken ?: app.backupManager.requestDriveAccessTokenSilently()
            if (token.isNullOrBlank()) {
                _wizard.value = _wizard.value.copy(
                    errorMessage = "Please connect & authorize your Google Drive account first."
                )
                return@launch
            }
            val res = app.backupManager.createAndUploadEncryptedBackup(token, backupPassword)
            res.fold(
                onSuccess = { meta ->
                    _wizard.value = _wizard.value.copy(
                        remoteBackupFound = meta,
                        statusMessage = "Encrypted backup uploaded (${meta.sizeBytes / 1024} KB)",
                        errorMessage = null
                    )
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun performRestoreBackup(secretInput: String, isRecoveryKey: Boolean, onRestored: () -> Unit) {
        viewModelScope.launch {
            val token = _wizard.value.driveAccessToken ?: app.backupManager.requestDriveAccessTokenSilently()
            if (token.isNullOrBlank()) {
                _wizard.value = _wizard.value.copy(
                    errorMessage = "Please connect & authorize your Google Drive account first."
                )
                return@launch
            }
            val res = app.backupManager.downloadAndRestoreBackup(token, secretInput, isRecoveryKey)
            res.fold(
                onSuccess = { count ->
                    _wizard.value = _wizard.value.copy(
                        statusMessage = "Restored $count encrypted messages and local settings!",
                        errorMessage = null
                    )
                    onRestored()
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun deleteCloudBackup() {
        viewModelScope.launch {
            val token = _wizard.value.driveAccessToken ?: app.backupManager.requestDriveAccessTokenSilently()
            if (token.isNullOrBlank()) {
                // Still clear local cloud metadata if token missing? Require token to delete remote file cleanly
                app.preferences.clearCloudBackupMetadata()
                _wizard.value = _wizard.value.copy(
                    remoteBackupFound = null,
                    statusMessage = "Local backup settings cleared. Reconnect Google Drive if a remote file still exists.",
                    errorMessage = null
                )
                return@launch
            }
            val res = app.backupManager.deleteCloudBackup(token)
            res.fold(
                onSuccess = {
                    _wizard.value = _wizard.value.copy(
                        remoteBackupFound = null,
                        statusMessage = "Cloud backup deleted from Google Drive.",
                        errorMessage = null
                    )
                },
                onFailure = { ex ->
                    _wizard.value = _wizard.value.copy(errorMessage = ex.message)
                }
            )
        }
    }

    fun logout(wipeLocalData: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            app.transportClient.disconnect()
            app.authRepository.signOut()
            if (wipeLocalData) {
                app.backupManager.disableAutoBackup()
                app.repository.wipeAllLocalUserData()
            }
            onDone()
        }
    }

    fun deleteAccount(wipeLocalData: Boolean, onDone: () -> Unit) {
        viewModelScope.launch {
            val res = app.authRepository.deleteAuthAccount()
            res.fold(
                onSuccess = {
                    app.transportClient.disconnect()
                    if (wipeLocalData) {
                        app.backupManager.disableAutoBackup()
                        app.repository.wipeAllLocalUserData()
                    }
                    onDone()
                },
                onFailure = { ex ->
                    _actionMessage.value = ex.message ?: "Account deletion failed"
                }
            )
        }
    }
}
