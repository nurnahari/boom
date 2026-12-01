package com.example.backup

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.core.security.KeystoreManager
import com.example.core.security.RedactedLogger
import com.example.data.local.BoomDatabase
import com.example.data.local.BoomPreferences
import com.example.data.local.BoomSettingsSnapshot
import com.example.data.local.PrivateMediaStorage
import com.example.data.local.entity.CallRecordEntity
import com.example.data.local.entity.ContactEntity
import com.example.data.local.entity.ConversationEntity
import com.example.data.local.entity.GroupParticipantEntity
import com.example.data.local.entity.LocalProfileEntity
import com.example.data.local.entity.MediaItemEntity
import com.example.data.local.entity.MessageEntity
import com.example.notifications.BoomNotificationHelper
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

@Serializable
data class BackupMediaBlob(
    val fileName: String,
    val base64Bytes: String
)

@Serializable
data class BackupPlaintextPayload(
    val schemaVersion: Int = 1,
    val exportedAt: Long,
    val profile: LocalProfileEntity?,
    val contacts: List<ContactEntity>,
    val conversations: List<ConversationEntity>,
    val groupParticipants: List<GroupParticipantEntity>,
    val messages: List<MessageEntity>,
    val callRecords: List<CallRecordEntity>,
    val mediaItems: List<MediaItemEntity>,
    val mediaBlobs: List<BackupMediaBlob>,
    val settings: BoomSettingsSnapshot
)

@Serializable
data class EncryptedBackupEnvelope(
    val formatVersion: Int = 1,
    val kdf: String = "PBKDF2-HMAC-SHA256",
    val iterations: Int = KeystoreManager.PBKDF2_ITERATIONS,
    val cipher: String = "AES-256-GCM",
    val saltBase64: String,
    val wrappedDekByPasswordBase64: String,
    val wrappedDekByRecoveryBase64: String,
    val payloadSha256: String,
    val ciphertextBase64: String,
    val createdAt: Long
)

data class DriveBackupMetadata(
    val fileId: String,
    val name: String,
    val sizeBytes: Long,
    val modifiedTime: String
)

data class BackupProgressState(
    val isWorking: Boolean = false,
    val progressFraction: Float = 0f,
    val statusText: String = "",
    val lastError: String? = null
)

class EncryptedBackupManager(
    private val context: Context,
    private val db: BoomDatabase,
    private val preferences: BoomPreferences,
    private val mediaStorage: PrivateMediaStorage
) {
    companion object {
        const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
        const val BACKUP_FILENAME = "boom_encrypted_backup_v1.boombak"
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val _progress = MutableStateFlow(BackupProgressState())
    val progress: StateFlow<BackupProgressState> = _progress.asStateFlow()

    fun generateRecoveryKey(): String {
        val bytes = KeystoreManager.generateRandomBytes(24)
        val hex = bytes.joinToString("") { "%02X".format(it) }
        return "BOOM-" + hex.chunked(6).joinToString("-")
    }

    fun normalizeRecoveryKey(input: String): String {
        return input.trim().uppercase().replace(" ", "")
    }

    suspend fun setupEncryptionKeys(
        backupPassword: String,
        recoveryKey: String,
        confirmedSaved: Boolean
    ): Result<Unit> = withContext(Dispatchers.Default) {
        if (backupPassword.length < 8) {
            return@withContext Result.failure(IllegalArgumentException("Backup password must be at least 8 characters."))
        }
        if (!confirmedSaved) {
            return@withContext Result.failure(IllegalStateException("Please confirm you have saved your Recovery Key."))
        }

        val salt = KeystoreManager.generateRandomBytes(16)
        val dek = KeystoreManager.generateRandomBytes(32)

        val kekPassword = KeystoreManager.deriveKeyPbkdf2(backupPassword.toCharArray(), salt)
        val kekRecovery = KeystoreManager.deriveKeyPbkdf2(normalizeRecoveryKey(recoveryKey).toCharArray(), salt)

        val wrappedByPassword = KeystoreManager.encryptAesGcm(kekPassword, dek)
        val wrappedByRecovery = KeystoreManager.encryptAesGcm(kekRecovery, dek)

        preferences.saveBackupKeyMetadata(
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
            wrappedByPasswordBase64 = Base64.encodeToString(wrappedByPassword, Base64.NO_WRAP),
            wrappedByRecoveryBase64 = Base64.encodeToString(wrappedByRecovery, Base64.NO_WRAP),
            recoveryConfirmed = true
        )
        Result.success(Unit)
    }

    suspend fun enableAutoBackupWithPassword(backupPassword: String): Result<Unit> = withContext(Dispatchers.Default) {
        val settings = preferences.snapshot()
        val saltB64 = settings.backupSaltBase64
            ?: return@withContext Result.failure(IllegalStateException("Set up your Backup Password and Recovery Key first."))
        val wrappedPassB64 = settings.wrappedDekByPasswordBase64
            ?: return@withContext Result.failure(IllegalStateException("Backup key metadata missing."))
        val dek = try {
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            val kek = KeystoreManager.deriveKeyPbkdf2(backupPassword.toCharArray(), salt)
            KeystoreManager.decryptAesGcm(kek, Base64.decode(wrappedPassB64, Base64.NO_WRAP))
        } catch (_: Exception) {
            return@withContext Result.failure(IllegalArgumentException("Incorrect backup password."))
        }
        KeystoreManager.wrapAutoBackupDek(context, dek)
        preferences.setAutoBackupEnabled(true)
        BoomAutoBackupWorker.schedule(context)
        Result.success(Unit)
    }

    suspend fun disableAutoBackup() {
        KeystoreManager.clearAutoBackupDek(context)
        BoomAutoBackupWorker.cancel(context)
        preferences.setAutoBackupEnabled(false)
    }

    suspend fun changeBackupPassword(
        currentPasswordOrRecoveryKey: String,
        usingRecoveryKey: Boolean,
        newPassword: String
    ): Result<Unit> = withContext(Dispatchers.Default) {
        if (newPassword.length < 8) {
            return@withContext Result.failure(IllegalArgumentException("New password must be at least 8 characters."))
        }
        val settings = preferences.snapshot()
        val saltB64 = settings.backupSaltBase64
            ?: return@withContext Result.failure(IllegalStateException("Backup encryption is not configured yet."))
        val wrappedPassB64 = settings.wrappedDekByPasswordBase64
        val wrappedRecB64 = settings.wrappedDekByRecoveryBase64

        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val dek = try {
            val secret = if (usingRecoveryKey) normalizeRecoveryKey(currentPasswordOrRecoveryKey) else currentPasswordOrRecoveryKey
            val kek = KeystoreManager.deriveKeyPbkdf2(secret.toCharArray(), salt)
            val wrappedTarget = if (usingRecoveryKey) {
                Base64.decode(wrappedRecB64 ?: error("Missing recovery wrapper"), Base64.NO_WRAP)
            } else {
                Base64.decode(wrappedPassB64 ?: error("Missing password wrapper"), Base64.NO_WRAP)
            }
            KeystoreManager.decryptAesGcm(kek, wrappedTarget)
        } catch (e: Exception) {
            return@withContext Result.failure(IllegalArgumentException("Current password or Recovery Key is incorrect."))
        }

        val newKek = KeystoreManager.deriveKeyPbkdf2(newPassword.toCharArray(), salt)
        val newWrappedByPassword = KeystoreManager.encryptAesGcm(newKek, dek)
        preferences.updateWrappedPasswordKey(
            saltBase64 = saltB64,
            wrappedByPasswordBase64 = Base64.encodeToString(newWrappedByPassword, Base64.NO_WRAP)
        )
        Result.success(Unit)
    }

    suspend fun requestDriveAccessTokenSilently(): String? {
        return try {
            val authRequest = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_APPDATA_SCOPE)))
                .build()
            val result = Identity.getAuthorizationClient(context)
                .authorize(authRequest)
                .await()
            if (result.hasResolution()) null else result.accessToken
        } catch (e: Exception) {
            RedactedLogger.w("DriveBackup", "Silent Drive authorization unavailable")
            null
        }
    }

    suspend fun createAndUploadEncryptedBackup(
        driveAccessToken: String,
        backupPassword: String
    ): Result<DriveBackupMetadata> = withContext(Dispatchers.IO) {
        try {
            val settings = preferences.snapshot()
            val saltB64 = settings.backupSaltBase64
                ?: return@withContext Result.failure(IllegalStateException("Set up your Backup Password and Recovery Key first."))
            val wrappedPassB64 = settings.wrappedDekByPasswordBase64
                ?: return@withContext Result.failure(IllegalStateException("Backup key metadata missing."))
            val wrappedRecB64 = settings.wrappedDekByRecoveryBase64
                ?: return@withContext Result.failure(IllegalStateException("Recovery key metadata missing."))

            _progress.value = BackupProgressState(true, 0.15f, "Verifying encryption key...")
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            val dek = try {
                val kek = KeystoreManager.deriveKeyPbkdf2(backupPassword.toCharArray(), salt)
                KeystoreManager.decryptAesGcm(kek, Base64.decode(wrappedPassB64, Base64.NO_WRAP))
            } catch (e: Exception) {
                _progress.value = BackupProgressState(false, 0f, "", "Incorrect backup password.")
                return@withContext Result.failure(IllegalArgumentException("Incorrect backup password."))
            }

            if (settings.autoBackupEnabled && !KeystoreManager.hasAutoBackupDek(context)) {
                KeystoreManager.wrapAutoBackupDek(context, dek)
            }

            uploadWithDek(driveAccessToken, dek, settings, saltB64, wrappedPassB64, wrappedRecB64)
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Backup upload failed."
            preferences.recordBackupResult(0L, 0L, null, msg)
            _progress.value = BackupProgressState(false, 0f, "", msg)
            BoomNotificationHelper.showBackupNotification(context, "BOOM Backup Failed", msg)
            Result.failure(e)
        }
    }

    suspend fun runScheduledAutoBackup(driveAccessToken: String): Result<DriveBackupMetadata> =
        withContext(Dispatchers.IO) {
            try {
                val settings = preferences.snapshot()
                val saltB64 = settings.backupSaltBase64
                    ?: return@withContext Result.failure(IllegalStateException("Backup key metadata missing."))
                val wrappedPassB64 = settings.wrappedDekByPasswordBase64
                    ?: return@withContext Result.failure(IllegalStateException("Backup password wrapper missing."))
                val wrappedRecB64 = settings.wrappedDekByRecoveryBase64
                    ?: return@withContext Result.failure(IllegalStateException("Recovery wrapper missing."))
                val dek = KeystoreManager.unwrapAutoBackupDek(context)
                    ?: return@withContext Result.failure(IllegalStateException("Auto-backup key requires re-enabling in Backup Settings."))
                uploadWithDek(driveAccessToken, dek, settings, saltB64, wrappedPassB64, wrappedRecB64)
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Scheduled backup failed."
                preferences.recordBackupResult(0L, 0L, null, msg)
                Result.failure(e)
            }
        }

    suspend fun exportEncryptedBackupToUri(
        destinationUri: Uri,
        backupPassword: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val settings = preferences.snapshot()
            val saltB64 = settings.backupSaltBase64
                ?: return@withContext Result.failure(IllegalStateException("Set up your Backup Password and Recovery Key first."))
            val wrappedPassB64 = settings.wrappedDekByPasswordBase64
                ?: return@withContext Result.failure(IllegalStateException("Backup key metadata missing."))
            val wrappedRecB64 = settings.wrappedDekByRecoveryBase64
                ?: return@withContext Result.failure(IllegalStateException("Recovery key metadata missing."))

            _progress.value = BackupProgressState(true, 0.15f, "Verifying backup password...")
            val salt = Base64.decode(saltB64, Base64.NO_WRAP)
            val dek = try {
                val kek = KeystoreManager.deriveKeyPbkdf2(backupPassword.toCharArray(), salt)
                KeystoreManager.decryptAesGcm(kek, Base64.decode(wrappedPassB64, Base64.NO_WRAP))
            } catch (_: Exception) {
                val msg = "Incorrect backup password."
                _progress.value = BackupProgressState(false, 0f, "", msg)
                return@withContext Result.failure(IllegalArgumentException(msg))
            }

            val (envelopeBytes, exportedAt) = buildEncryptedEnvelopeBytes(dek, settings, saltB64, wrappedPassB64, wrappedRecB64)
            _progress.value = BackupProgressState(true, 0.85f, "Writing encrypted .boombak file...")
            val stream = context.contentResolver.openOutputStream(destinationUri)
                ?: throw IllegalStateException("Unable to open destination file")
            stream.use { out ->
                out.write(envelopeBytes)
                out.flush()
            }

            preferences.recordBackupResult(
                timestamp = exportedAt,
                sizeBytes = envelopeBytes.size.toLong(),
                driveFileId = settings.backupDriveFileId,
                error = null
            )
            _progress.value = BackupProgressState(false, 1f, "Encrypted .boombak file exported", null)
            Result.success(envelopeBytes.size.toLong())
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Export failed."
            _progress.value = BackupProgressState(false, 0f, "", msg)
            Result.failure(e)
        }
    }

    suspend fun importEncryptedBackupFromUri(
        sourceUri: Uri,
        secretInput: String,
        isRecoveryKey: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            _progress.value = BackupProgressState(true, 0.2f, "Reading .boombak archive...")
            val stream = context.contentResolver.openInputStream(sourceUri)
                ?: throw IllegalStateException("Unable to open selected backup file")
            val rawEnvelope = stream.use { it.readBytes().toString(Charsets.UTF_8) }
            val fileSize = rawEnvelope.toByteArray(Charsets.UTF_8).size.toLong()
            restoreFromRawEnvelope(
                rawEnvelope = rawEnvelope,
                secretInput = secretInput,
                isRecoveryKey = isRecoveryKey,
                driveFileId = null,
                sizeBytes = fileSize
            )
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "File restore failed."
            _progress.value = BackupProgressState(false, 0f, "", msg)
            Result.failure(e)
        }
    }

    private suspend fun uploadWithDek(
        driveAccessToken: String,
        dek: ByteArray,
        settings: BoomSettingsSnapshot,
        saltB64: String,
        wrappedPassB64: String,
        wrappedRecB64: String
    ): Result<DriveBackupMetadata> {
        val (envelopeBytes, exportedAt) = buildEncryptedEnvelopeBytes(dek, settings, saltB64, wrappedPassB64, wrappedRecB64)
        _progress.value = BackupProgressState(true, 0.85f, "Uploading encrypted bundle to Google Drive...")
        val existing = findExistingDriveBackup(driveAccessToken)
        val uploaded = uploadToDriveAppData(
            accessToken = driveAccessToken,
            existingFileId = existing?.fileId,
            bytes = envelopeBytes
        )

        preferences.recordBackupResult(
            timestamp = exportedAt,
            sizeBytes = uploaded.sizeBytes,
            driveFileId = uploaded.fileId,
            error = null
        )
        _progress.value = BackupProgressState(false, 1f, "Backup encrypted & uploaded", null)
        BoomNotificationHelper.showBackupNotification(
            context,
            "BOOM Backup Complete",
            "Encrypted backup saved safely to your Google Drive."
        )
        return Result.success(uploaded)
    }

    private suspend fun buildEncryptedEnvelopeBytes(
        dek: ByteArray,
        settings: BoomSettingsSnapshot,
        saltB64: String,
        wrappedPassB64: String,
        wrappedRecB64: String
    ): Pair<ByteArray, Long> {
        _progress.value = BackupProgressState(true, 0.35f, "Collecting encrypted local vault...")
        val mediaItems = db.mediaDao().getAllMediaOnce()
        val blobs = mediaItems.mapNotNull { item ->
            val f = File(item.localPath)
            if (f.exists() && f.length() <= 10 * 1024 * 1024) {
                BackupMediaBlob(
                    fileName = f.name,
                    base64Bytes = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
                )
            } else null
        }

        val exportedAt = System.currentTimeMillis()
        val payload = BackupPlaintextPayload(
            exportedAt = exportedAt,
            profile = db.profileDao().getProfileOnce(),
            contacts = db.contactDao().getAllContactsOnce(),
            conversations = db.conversationDao().getAllConversationsOnce(),
            groupParticipants = db.groupParticipantDao().getAllParticipantsOnce(),
            messages = db.messageDao().getAllMessagesOnce(),
            callRecords = db.callRecordDao().getAllCallRecordsOnce(),
            mediaItems = mediaItems,
            mediaBlobs = blobs,
            settings = settings.copy(
                pinHash = null,
                backupSaltBase64 = null,
                wrappedDekByPasswordBase64 = null,
                wrappedDekByRecoveryBase64 = null
            )
        )

        _progress.value = BackupProgressState(true, 0.60f, "Encrypting with AES-256-GCM...")
        val plainBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val digestB64 = KeystoreManager.sha256Base64(plainBytes)
        val ciphertext = KeystoreManager.encryptAesGcm(dek, plainBytes)

        val envelope = EncryptedBackupEnvelope(
            saltBase64 = saltB64,
            wrappedDekByPasswordBase64 = wrappedPassB64,
            wrappedDekByRecoveryBase64 = wrappedRecB64,
            payloadSha256 = digestB64,
            ciphertextBase64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            createdAt = exportedAt
        )
        return json.encodeToString(envelope).toByteArray(Charsets.UTF_8) to exportedAt
    }

    suspend fun findExistingDriveBackup(driveAccessToken: String): DriveBackupMetadata? =
        withContext(Dispatchers.IO) {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&fields=files(id,name,size,modifiedTime)&q=name='$BACKUP_FILENAME'")
                .addHeader("Authorization", "Bearer $driveAccessToken")
                .get()
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Google Drive query failed (${resp.code})")
                }
                val body = resp.body?.string() ?: return@withContext null
                val root = JSONObject(body)
                val files = root.optJSONArray("files") ?: return@withContext null
                if (files.length() == 0) return@withContext null
                val first = files.getJSONObject(0)
                DriveBackupMetadata(
                    fileId = first.getString("id"),
                    name = first.optString("name", BACKUP_FILENAME),
                    sizeBytes = first.optString("size", "0").toLongOrNull() ?: 0L,
                    modifiedTime = first.optString("modifiedTime", "")
                )
            }
        }

    suspend fun downloadAndRestoreBackup(
        driveAccessToken: String,
        secretInput: String,
        isRecoveryKey: Boolean
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            _progress.value = BackupProgressState(true, 0.15f, "Checking Google Drive appDataFolder...")
            val metadata = findExistingDriveBackup(driveAccessToken)
            if (metadata == null) {
                val noBackupMsg = "No backup found. Your previous device data cannot be recovered."
                _progress.value = BackupProgressState(false, 0f, "", noBackupMsg)
                return@withContext Result.failure(IllegalStateException(noBackupMsg))
            }

            _progress.value = BackupProgressState(true, 0.35f, "Downloading encrypted backup...")
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/${metadata.fileId}?alt=media")
                .addHeader("Authorization", "Bearer $driveAccessToken")
                .get()
                .build()
            val rawEnvelope = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("Failed downloading backup (${resp.code})")
                resp.body?.string() ?: throw IllegalStateException("Empty backup file")
            }

            restoreFromRawEnvelope(
                rawEnvelope = rawEnvelope,
                secretInput = secretInput,
                isRecoveryKey = isRecoveryKey,
                driveFileId = metadata.fileId,
                sizeBytes = metadata.sizeBytes
            )
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Restore failed."
            _progress.value = BackupProgressState(false, 0f, "", msg)
            Result.failure(e)
        }
    }

    private suspend fun restoreFromRawEnvelope(
        rawEnvelope: String,
        secretInput: String,
        isRecoveryKey: Boolean,
        driveFileId: String?,
        sizeBytes: Long
    ): Result<Int> {
        _progress.value = BackupProgressState(true, 0.55f, "Deriving key & decrypting...")
        val envelope = json.decodeFromString<EncryptedBackupEnvelope>(rawEnvelope)
        val salt = Base64.decode(envelope.saltBase64, Base64.NO_WRAP)
        val normalizedSecret = if (isRecoveryKey) normalizeRecoveryKey(secretInput) else secretInput
        val kek = KeystoreManager.deriveKeyPbkdf2(normalizedSecret.toCharArray(), salt, envelope.iterations)

        val wrappedDekB64 = if (isRecoveryKey) {
            envelope.wrappedDekByRecoveryBase64
        } else {
            envelope.wrappedDekByPasswordBase64
        }

        val dek = try {
            KeystoreManager.decryptAesGcm(kek, Base64.decode(wrappedDekB64, Base64.NO_WRAP))
        } catch (e: Exception) {
            val err = "Invalid backup password or Recovery Key. Encrypted backup cannot be decrypted."
            _progress.value = BackupProgressState(false, 0f, "", err)
            return Result.failure(IllegalArgumentException(err))
        }

        val plainBytes = KeystoreManager.decryptAesGcm(
            dek,
            Base64.decode(envelope.ciphertextBase64, Base64.NO_WRAP)
        )
        if (KeystoreManager.sha256Base64(plainBytes) != envelope.payloadSha256) {
            val err = "Backup integrity verification failed (SHA-256 mismatch)."
            _progress.value = BackupProgressState(false, 0f, "", err)
            return Result.failure(IllegalStateException(err))
        }

        _progress.value = BackupProgressState(true, 0.80f, "Restoring encrypted SQLCipher database & media...")
        val payload = json.decodeFromString<BackupPlaintextPayload>(plainBytes.toString(Charsets.UTF_8))

        val restoredPaths = HashMap<String, String>()
        payload.mediaBlobs.forEach { blob ->
            val raw = Base64.decode(blob.base64Bytes, Base64.NO_WRAP)
            val written = mediaStorage.writeRawBytes(blob.fileName, raw)
            restoredPaths[blob.fileName] = written.absolutePath
        }

        val remappedMedia = payload.mediaItems.map { item ->
            val newPath = restoredPaths[File(item.localPath).name] ?: item.localPath
            item.copy(localPath = newPath)
        }
        val remappedMessages = payload.messages.map { msg ->
            val oldPath = msg.mediaLocalPath
            if (oldPath != null) {
                msg.copy(mediaLocalPath = restoredPaths[File(oldPath).name] ?: oldPath)
            } else msg
        }

        payload.profile?.let { db.profileDao().upsertProfile(it) }
        if (payload.contacts.isNotEmpty()) db.contactDao().upsertContacts(payload.contacts)
        if (payload.conversations.isNotEmpty()) db.conversationDao().upsertConversations(payload.conversations)
        if (payload.groupParticipants.isNotEmpty()) db.groupParticipantDao().upsertParticipants(payload.groupParticipants)
        if (remappedMessages.isNotEmpty()) db.messageDao().insertMessages(remappedMessages)
        if (payload.callRecords.isNotEmpty()) db.callRecordDao().insertCallRecords(payload.callRecords)
        if (remappedMedia.isNotEmpty()) db.mediaDao().insertMediaItems(remappedMedia)

        preferences.restoreSettingsSnapshot(payload.settings)
        preferences.saveBackupKeyMetadata(
            saltBase64 = envelope.saltBase64,
            wrappedByPasswordBase64 = envelope.wrappedDekByPasswordBase64,
            wrappedByRecoveryBase64 = envelope.wrappedDekByRecoveryBase64,
            recoveryConfirmed = true
        )
        preferences.recordBackupResult(
            timestamp = envelope.createdAt,
            sizeBytes = sizeBytes,
            driveFileId = driveFileId,
            error = null
        )

        _progress.value = BackupProgressState(false, 1f, "Restored ${remappedMessages.size} messages", null)
        return Result.success(remappedMessages.size)
    }

    suspend fun deleteCloudBackup(driveAccessToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val existing = findExistingDriveBackup(driveAccessToken)
            if (existing != null) {
                val req = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/${existing.fileId}")
                    .addHeader("Authorization", "Bearer $driveAccessToken")
                    .delete()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 404) {
                        return@withContext Result.failure(IllegalStateException("Delete failed (${resp.code})"))
                    }
                }
            }
            disableAutoBackup()
            preferences.clearCloudBackupMetadata()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun uploadToDriveAppData(
        accessToken: String,
        existingFileId: String?,
        bytes: ByteArray
    ): DriveBackupMetadata {
        val metaJson = if (existingFileId == null) {
            JSONObject().apply {
                put("name", BACKUP_FILENAME)
                put("parents", org.json.JSONArray().put("appDataFolder"))
            }.toString()
        } else {
            JSONObject().apply {
                put("name", BACKUP_FILENAME)
            }.toString()
        }

        val multipart = MultipartBody.Builder()
            .setType("multipart/related".toMediaType())
            .addPart(metaJson.toRequestBody("application/json; charset=UTF-8".toMediaType()))
            .addPart(bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()

        val url = if (existingFileId == null) {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,size,modifiedTime"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files/$existingFileId?uploadType=multipart&fields=id,name,size,modifiedTime"
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $accessToken")

        val req = if (existingFileId == null) reqBuilder.post(multipart).build()
        else reqBuilder.patch(multipart).build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Google Drive upload failed (${resp.code})")
            }
            val body = resp.body?.string() ?: "{}"
            val obj = JSONObject(body)
            return DriveBackupMetadata(
                fileId = obj.optString("id", existingFileId.orEmpty()),
                name = obj.optString("name", BACKUP_FILENAME),
                sizeBytes = obj.optString("size", bytes.size.toString()).toLongOrNull() ?: bytes.size.toLong(),
                modifiedTime = obj.optString("modifiedTime", "")
            )
        }
    }
}
