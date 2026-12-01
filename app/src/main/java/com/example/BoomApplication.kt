package com.example

import android.app.Application
import com.example.auth.PhoneAuthRepository
import com.example.backup.EncryptedBackupManager
import com.example.calls.BoomWebRtcManager
import com.example.core.security.E2eeCryptoManager
import com.example.data.local.BoomDatabase
import com.example.data.local.BoomPreferences
import com.example.data.local.PrivateMediaStorage
import com.example.data.repository.BoomRepository
import com.example.network.BoomTransportClient
import com.example.notifications.BoomNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BoomApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var preferences: BoomPreferences
        private set
    lateinit var database: BoomDatabase
        private set
    lateinit var mediaStorage: PrivateMediaStorage
        private set
    lateinit var cryptoManager: E2eeCryptoManager
        private set
    lateinit var authRepository: PhoneAuthRepository
        private set
    lateinit var transportClient: BoomTransportClient
        private set
    lateinit var repository: BoomRepository
        private set
    lateinit var webRtcManager: BoomWebRtcManager
        private set
    lateinit var backupManager: EncryptedBackupManager
        private set

    override fun onCreate() {
        super.onCreate()
        BoomNotificationHelper.createChannels(this)

        preferences = BoomPreferences(this)
        database = BoomDatabase.getInstance(this)
        mediaStorage = PrivateMediaStorage(this)
        cryptoManager = E2eeCryptoManager(this)
        authRepository = PhoneAuthRepository()
        transportClient = BoomTransportClient()
        repository = BoomRepository(
            context = this,
            db = database,
            preferences = preferences,
            mediaStorage = mediaStorage,
            crypto = cryptoManager,
            transport = transportClient
        )
        webRtcManager = BoomWebRtcManager(
            context = this,
            preferences = preferences,
            transport = transportClient,
            repository = repository,
            tokenProvider = { authRepository.getFreshIdToken() }
        )
        backupManager = EncryptedBackupManager(
            context = this,
            db = database,
            preferences = preferences,
            mediaStorage = mediaStorage
        )
    }

    fun ensureTransportConnected() {
        appScope.launch {
            val user = authRepository.currentUser ?: return@launch
            val settings = preferences.snapshot()
            val profile = database.profileDao().getProfileOnce() ?: return@launch
            transportClient.connect(
                wsUrl = settings.signalingWsUrl,
                tokenProvider = { authRepository.getFreshIdToken() },
                onConnected = {
                    val token = authRepository.getFreshIdToken()
                    if (token != null) {
                        transportClient.registerIdentity(
                            apiBaseUrl = settings.apiBaseUrl,
                            idToken = token,
                            phoneE164 = profile.phoneNumber.ifBlank { user.phoneNumber.orEmpty() },
                            publicKeyBase64 = cryptoManager.getOrCreateIdentityPublicKeyBase64(),
                            displayName = profile.displayName
                        )
                    }
                }
            )
        }
    }
}
