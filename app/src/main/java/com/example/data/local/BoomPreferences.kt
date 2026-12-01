package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import com.example.core.i18n.AppLanguage
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable

private val Context.boomDataStore: DataStore<Preferences> by preferencesDataStore(name = "boom_local_prefs")

@Serializable
enum class VisibilityOption {
    EVERYONE, CONTACTS, NOBODY
}

@Serializable
data class BoomSettingsSnapshot(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.ENGLISH,
    val appLockEnabled: Boolean = false,
    val pinHash: String? = null,
    val biometricEnabled: Boolean = false,
    val lastSeenVisibility: VisibilityOption = VisibilityOption.EVERYONE,
    val onlineVisibility: VisibilityOption = VisibilityOption.EVERYONE,
    val profilePhotoVisibility: VisibilityOption = VisibilityOption.EVERYONE,
    val aboutVisibility: VisibilityOption = VisibilityOption.EVERYONE,
    val readReceiptsEnabled: Boolean = true,
    val lockScreenHideContent: Boolean = false,
    val notificationSoundEnabled: Boolean = true,
    val notificationVibrationEnabled: Boolean = true,
    val backupEnabled: Boolean = false,
    val autoBackupEnabled: Boolean = false,
    val lastBackupAt: Long = 0L,
    val lastBackupSizeBytes: Long = 0L,
    val linkedGoogleEmail: String? = null,
    val backupDriveFileId: String? = null,
    val recoveryKeyConfirmed: Boolean = false,
    val backupSaltBase64: String? = null,
    val wrappedDekByPasswordBase64: String? = null,
    val wrappedDekByRecoveryBase64: String? = null,
    val lastBackupError: String? = null,
    val signalingWsUrl: String = BuildConfig.BOOM_SIGNALING_WS_URL,
    val apiBaseUrl: String = BuildConfig.BOOM_API_BASE_URL,
    val stunUrl: String = BuildConfig.BOOM_STUN_URL,
    val turnUrl: String = "",
    val turnUsername: String = "",
    val turnCredential: String = ""
)

class BoomPreferences(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val APP_LOCK_ENABLED = booleanPreferencesKey("app_lock_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val LAST_SEEN_VIS = stringPreferencesKey("last_seen_vis")
        val ONLINE_VIS = stringPreferencesKey("online_vis")
        val PHOTO_VIS = stringPreferencesKey("photo_vis")
        val ABOUT_VIS = stringPreferencesKey("about_vis")
        val READ_RECEIPTS = booleanPreferencesKey("read_receipts")
        val LOCK_SCREEN_HIDE = booleanPreferencesKey("lock_screen_hide")
        val NOTIF_SOUND = booleanPreferencesKey("notif_sound")
        val NOTIF_VIBRATE = booleanPreferencesKey("notif_vibrate")
        val BACKUP_ENABLED = booleanPreferencesKey("backup_enabled")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val LAST_BACKUP_SIZE = longPreferencesKey("last_backup_size")
        val GOOGLE_EMAIL = stringPreferencesKey("google_email")
        val DRIVE_FILE_ID = stringPreferencesKey("drive_file_id")
        val RECOVERY_CONFIRMED = booleanPreferencesKey("recovery_confirmed")
        val BACKUP_SALT = stringPreferencesKey("backup_salt")
        val WRAPPED_DEK_PASS = stringPreferencesKey("wrapped_dek_pass")
        val WRAPPED_DEK_REC = stringPreferencesKey("wrapped_dek_rec")
        val LAST_BACKUP_ERR = stringPreferencesKey("last_backup_err")
        val SIGNALING_WS_URL = stringPreferencesKey("signaling_ws_url")
        val API_BASE_URL = stringPreferencesKey("api_base_url")
        val STUN_URL = stringPreferencesKey("stun_url")
        val TURN_URL = stringPreferencesKey("turn_url")
        val TURN_USER = stringPreferencesKey("turn_user")
        val TURN_PASS = stringPreferencesKey("turn_pass")
    }

    val settingsFlow: Flow<BoomSettingsSnapshot> = context.boomDataStore.data.map { prefs ->
        BoomSettingsSnapshot(
            themeMode = prefs[Keys.THEME_MODE]?.let { v -> ThemeMode.entries.firstOrNull { it.name == v } }
                ?: ThemeMode.SYSTEM,
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE_CODE] ?: AppLanguage.ENGLISH.code),
            appLockEnabled = prefs[Keys.APP_LOCK_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH],
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            lastSeenVisibility = prefs[Keys.LAST_SEEN_VIS]?.toVis() ?: VisibilityOption.EVERYONE,
            onlineVisibility = prefs[Keys.ONLINE_VIS]?.toVis() ?: VisibilityOption.EVERYONE,
            profilePhotoVisibility = prefs[Keys.PHOTO_VIS]?.toVis() ?: VisibilityOption.EVERYONE,
            aboutVisibility = prefs[Keys.ABOUT_VIS]?.toVis() ?: VisibilityOption.EVERYONE,
            readReceiptsEnabled = prefs[Keys.READ_RECEIPTS] ?: true,
            lockScreenHideContent = prefs[Keys.LOCK_SCREEN_HIDE] ?: false,
            notificationSoundEnabled = prefs[Keys.NOTIF_SOUND] ?: true,
            notificationVibrationEnabled = prefs[Keys.NOTIF_VIBRATE] ?: true,
            backupEnabled = prefs[Keys.BACKUP_ENABLED] ?: false,
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP] ?: false,
            lastBackupAt = prefs[Keys.LAST_BACKUP_AT] ?: 0L,
            lastBackupSizeBytes = prefs[Keys.LAST_BACKUP_SIZE] ?: 0L,
            linkedGoogleEmail = prefs[Keys.GOOGLE_EMAIL],
            backupDriveFileId = prefs[Keys.DRIVE_FILE_ID],
            recoveryKeyConfirmed = prefs[Keys.RECOVERY_CONFIRMED] ?: false,
            backupSaltBase64 = prefs[Keys.BACKUP_SALT],
            wrappedDekByPasswordBase64 = prefs[Keys.WRAPPED_DEK_PASS],
            wrappedDekByRecoveryBase64 = prefs[Keys.WRAPPED_DEK_REC],
            lastBackupError = prefs[Keys.LAST_BACKUP_ERR],
            signalingWsUrl = prefs[Keys.SIGNALING_WS_URL]?.takeIf { it.isNotBlank() }
                ?: BuildConfig.BOOM_SIGNALING_WS_URL,
            apiBaseUrl = prefs[Keys.API_BASE_URL]?.takeIf { it.isNotBlank() }
                ?: BuildConfig.BOOM_API_BASE_URL,
            stunUrl = prefs[Keys.STUN_URL]?.takeIf { it.isNotBlank() }
                ?: BuildConfig.BOOM_STUN_URL,
            turnUrl = prefs[Keys.TURN_URL]
                ?: BuildConfig.BOOM_TURN_URL.takeUnless { it.contains("example.com") }.orEmpty(),
            turnUsername = prefs[Keys.TURN_USER]
                ?: BuildConfig.BOOM_TURN_USERNAME.takeUnless { it.startsWith("MY_BOOM_") }.orEmpty(),
            turnCredential = prefs[Keys.TURN_PASS]
                ?: BuildConfig.BOOM_TURN_CREDENTIAL.takeUnless { it.startsWith("MY_BOOM_") }.orEmpty()
        )
    }

    suspend fun snapshot(): BoomSettingsSnapshot = settingsFlow.first()

    suspend fun setThemeMode(mode: ThemeMode) {
        context.boomDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.boomDataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun setAppLockPin(pinHash: String, enabled: Boolean) {
        context.boomDataStore.edit {
            it[Keys.PIN_HASH] = pinHash
            it[Keys.APP_LOCK_ENABLED] = enabled
        }
    }

    suspend fun disableAppLock() {
        context.boomDataStore.edit {
            it[Keys.APP_LOCK_ENABLED] = false
            it[Keys.BIOMETRIC_ENABLED] = false
            it.remove(Keys.PIN_HASH)
        }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.boomDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun updatePrivacy(
        lastSeen: VisibilityOption? = null,
        online: VisibilityOption? = null,
        photo: VisibilityOption? = null,
        about: VisibilityOption? = null,
        readReceipts: Boolean? = null
    ) {
        context.boomDataStore.edit { prefs ->
            lastSeen?.let { prefs[Keys.LAST_SEEN_VIS] = it.name }
            online?.let { prefs[Keys.ONLINE_VIS] = it.name }
            photo?.let { prefs[Keys.PHOTO_VIS] = it.name }
            about?.let { prefs[Keys.ABOUT_VIS] = it.name }
            readReceipts?.let { prefs[Keys.READ_RECEIPTS] = it }
        }
    }

    suspend fun updateNotificationPrefs(
        hideLockScreenContent: Boolean? = null,
        soundEnabled: Boolean? = null,
        vibrationEnabled: Boolean? = null
    ) {
        context.boomDataStore.edit { prefs ->
            hideLockScreenContent?.let { prefs[Keys.LOCK_SCREEN_HIDE] = it }
            soundEnabled?.let { prefs[Keys.NOTIF_SOUND] = it }
            vibrationEnabled?.let { prefs[Keys.NOTIF_VIBRATE] = it }
        }
    }

    suspend fun saveGoogleAccount(email: String?) {
        context.boomDataStore.edit { prefs ->
            if (email.isNullOrBlank()) prefs.remove(Keys.GOOGLE_EMAIL)
            else prefs[Keys.GOOGLE_EMAIL] = email
        }
    }

    suspend fun saveBackupKeyMetadata(
        saltBase64: String,
        wrappedByPasswordBase64: String,
        wrappedByRecoveryBase64: String,
        recoveryConfirmed: Boolean
    ) {
        context.boomDataStore.edit { prefs ->
            prefs[Keys.BACKUP_SALT] = saltBase64
            prefs[Keys.WRAPPED_DEK_PASS] = wrappedByPasswordBase64
            prefs[Keys.WRAPPED_DEK_REC] = wrappedByRecoveryBase64
            prefs[Keys.RECOVERY_CONFIRMED] = recoveryConfirmed
            prefs[Keys.BACKUP_ENABLED] = recoveryConfirmed
        }
    }

    suspend fun updateWrappedPasswordKey(saltBase64: String, wrappedByPasswordBase64: String) {
        context.boomDataStore.edit { prefs ->
            prefs[Keys.BACKUP_SALT] = saltBase64
            prefs[Keys.WRAPPED_DEK_PASS] = wrappedByPasswordBase64
        }
    }

    suspend fun setBackupEnabled(enabled: Boolean) {
        context.boomDataStore.edit { it[Keys.BACKUP_ENABLED] = enabled }
    }

    suspend fun setAutoBackupEnabled(enabled: Boolean) {
        context.boomDataStore.edit { it[Keys.AUTO_BACKUP] = enabled }
    }

    suspend fun recordBackupResult(
        timestamp: Long,
        sizeBytes: Long,
        driveFileId: String?,
        error: String?
    ) {
        context.boomDataStore.edit { prefs ->
            if (error == null) {
                prefs[Keys.LAST_BACKUP_AT] = timestamp
                prefs[Keys.LAST_BACKUP_SIZE] = sizeBytes
                if (driveFileId != null) prefs[Keys.DRIVE_FILE_ID] = driveFileId
                prefs.remove(Keys.LAST_BACKUP_ERR)
            } else {
                prefs[Keys.LAST_BACKUP_ERR] = error
            }
        }
    }

    suspend fun clearCloudBackupMetadata() {
        context.boomDataStore.edit { prefs ->
            prefs[Keys.BACKUP_ENABLED] = false
            prefs[Keys.AUTO_BACKUP] = false
            prefs.remove(Keys.DRIVE_FILE_ID)
            prefs.remove(Keys.LAST_BACKUP_AT)
            prefs.remove(Keys.LAST_BACKUP_SIZE)
            prefs.remove(Keys.LAST_BACKUP_ERR)
            prefs.remove(Keys.BACKUP_SALT)
            prefs.remove(Keys.WRAPPED_DEK_PASS)
            prefs.remove(Keys.WRAPPED_DEK_REC)
            prefs[Keys.RECOVERY_CONFIRMED] = false
        }
    }

    suspend fun updateServerEndpoints(
        wsUrl: String,
        apiUrl: String,
        stunUrl: String,
        turnUrl: String,
        turnUsername: String,
        turnCredential: String
    ) {
        val cleanApi = apiUrl.trim().trimEnd('/')
        val cleanWs = wsUrl.trim().trimEnd('/').let { rawWs ->
            if ((rawWs.isBlank() || rawWs.contains("example.com")) && cleanApi.startsWith("https://")) {
                "wss://" + cleanApi.removePrefix("https://")
            } else {
                rawWs
            }
        }
        val normalizedApi = if ((cleanApi.isBlank() || cleanApi.contains("example.com")) && cleanWs.startsWith("wss://")) {
            "https://" + cleanWs.removePrefix("wss://").removeSuffix("/ws")
        } else {
            cleanApi
        }
        context.boomDataStore.edit { prefs ->
            prefs[Keys.SIGNALING_WS_URL] = cleanWs
            prefs[Keys.API_BASE_URL] = normalizedApi
            prefs[Keys.STUN_URL] = stunUrl.trim()
            prefs[Keys.TURN_URL] = turnUrl.trim()
            prefs[Keys.TURN_USER] = turnUsername.trim()
            prefs[Keys.TURN_PASS] = turnCredential.trim()
        }
    }

    suspend fun restoreSettingsSnapshot(snapshot: BoomSettingsSnapshot) {
        context.boomDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = snapshot.themeMode.name
            prefs[Keys.LANGUAGE_CODE] = snapshot.language.code
            prefs[Keys.LAST_SEEN_VIS] = snapshot.lastSeenVisibility.name
            prefs[Keys.ONLINE_VIS] = snapshot.onlineVisibility.name
            prefs[Keys.PHOTO_VIS] = snapshot.profilePhotoVisibility.name
            prefs[Keys.ABOUT_VIS] = snapshot.aboutVisibility.name
            prefs[Keys.READ_RECEIPTS] = snapshot.readReceiptsEnabled
            prefs[Keys.LOCK_SCREEN_HIDE] = snapshot.lockScreenHideContent
            prefs[Keys.NOTIF_SOUND] = snapshot.notificationSoundEnabled
            prefs[Keys.NOTIF_VIBRATE] = snapshot.notificationVibrationEnabled
        }
    }

    suspend fun clearAllPreferences() {
        context.boomDataStore.edit { it.clear() }
    }

    private fun String.toVis(): VisibilityOption =
        VisibilityOption.entries.firstOrNull { it.name == this } ?: VisibilityOption.EVERYONE
}
