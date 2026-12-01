package com.example.network

import com.example.core.security.KeystoreManager
import com.example.core.security.RedactedLogger
import com.example.data.local.entity.MessageType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class TransportConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    UNCONFIGURED
}

@Serializable
data class WireEnvelope(
    val type: String,
    val messageId: String? = null,
    val conversationId: String? = null,
    val senderUid: String? = null,
    val senderPhone: String? = null,
    val senderName: String? = null,
    val senderPublicKey: String? = null,
    val recipientUid: String? = null,
    val recipientUids: List<String>? = null,
    val isGroup: Boolean = false,
    val groupTitle: String? = null,
    val messageType: String = MessageType.TEXT.name,
    val ciphertextBase64: String? = null,
    val mediaBase64: String? = null,
    val mediaFileName: String? = null,
    val mediaMimeType: String? = null,
    val replyToMessageId: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val typing: Boolean? = null,
    val online: Boolean? = null,
    val callId: String? = null,
    val callType: String? = null,
    val sdp: String? = null,
    val sdpType: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null,
    val status: String? = null
)

@Serializable
data class ContactDiscoveryRequest(
    val phoneHashes: List<String>
)

@Serializable
data class DiscoveredBoomUser(
    val phoneHash: String,
    val boomUid: String,
    val publicKeyBase64: String,
    val displayName: String? = null
)

@Serializable
data class ContactDiscoveryResponse(
    val matches: List<DiscoveredBoomUser> = emptyList()
)

@Serializable
data class IdentityRegisterPayload(
    val phoneHash: String,
    val publicKeyBase64: String,
    val displayName: String,
    val fcmToken: String? = null
)

@Serializable
data class TurnCredentialsResponse(
    val stunUrl: String? = null,
    val turnUrl: String? = null,
    val username: String? = null,
    val credential: String? = null,
    val ttlSeconds: Int = 3600
)

sealed class TransportEvent {
    data class EncryptedMessageReceived(val envelope: WireEnvelope) : TransportEvent()
    data class DeliveryAck(val messageId: String, val status: String) : TransportEvent()
    data class TypingChanged(val conversationId: String, val senderUid: String, val isTyping: Boolean) : TransportEvent()
    data class PresenceChanged(val uid: String, val online: Boolean, val lastSeenAt: Long) : TransportEvent()
    data class CallSignalReceived(val envelope: WireEnvelope) : TransportEvent()
}

@Serializable
data class RelayHealthResponse(
    val ok: Boolean = false,
    val service: String? = null,
    val persistentChatStorage: Boolean = false,
    val onlineUsers: Int = 0
)

/**
 * TLS/WSS transport client communicating with the companion Node.js server.
 * Supports:
 * - Encrypted E2EE message envelopes & immediate ACK (server deletes ephemeral queue item on ACK)
 * - WebRTC call signaling (offer, answer, ICE, reject, hangup)
 * - Privacy-preserving SHA-256 hashed contact discovery
 */
class BoomTransportClient {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // WebSocket long-lived stream
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private val _connectionState = MutableStateFlow(TransportConnectionState.DISCONNECTED)
    val connectionState: StateFlow<TransportConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<TransportEvent> = _events.asSharedFlow()

    private var activeWebSocket: WebSocket? = null
    private var reconnectJob: Job? = null
    private var lastWsUrl: String = ""
    private var lastTokenProvider: (suspend () -> String?)? = null
    private var reconnectAttempts = 0
    private var manuallyDisconnected = false

    fun connect(
        wsUrl: String,
        tokenProvider: suspend () -> String?,
        onConnected: (suspend () -> Unit)? = null
    ) {
        if (wsUrl.isBlank() || wsUrl.contains("example.com")) {
            _connectionState.value = TransportConnectionState.UNCONFIGURED
            return
        }
        if (!wsUrl.startsWith("wss://") && !wsUrl.startsWith("ws://10.0.2.2") && !wsUrl.startsWith("ws://localhost")) {
            RedactedLogger.w("Transport", "Refusing non-TLS WebSocket URL")
            _connectionState.value = TransportConnectionState.DISCONNECTED
            return
        }

        manuallyDisconnected = false
        lastWsUrl = wsUrl
        lastTokenProvider = tokenProvider
        reconnectJob?.cancel()

        scope.launch {
            _connectionState.value = if (reconnectAttempts == 0) {
                TransportConnectionState.CONNECTING
            } else {
                TransportConnectionState.RECONNECTING
            }

            val idToken = tokenProvider()
            if (idToken.isNullOrBlank()) {
                _connectionState.value = TransportConnectionState.DISCONNECTED
                return@launch
            }

            activeWebSocket?.close(1000, "Reconnect")
            val request = Request.Builder()
                .url(wsUrl)
                .addHeader("Authorization", "Bearer $idToken")
                .build()

            activeWebSocket = client.newWebSocket(request, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    reconnectAttempts = 0
                    _connectionState.value = TransportConnectionState.CONNECTED
                    RedactedLogger.d("Transport", "WSS connected")
                    if (onConnected != null) {
                        scope.launch { onConnected() }
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleIncomingFrame(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    _connectionState.value = TransportConnectionState.DISCONNECTED
                    scheduleReconnect()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    RedactedLogger.w("Transport", "WSS failure: ${t.message}")
                    _connectionState.value = TransportConnectionState.DISCONNECTED
                    scheduleReconnect()
                }
            })
        }
    }

    fun disconnect() {
        manuallyDisconnected = true
        reconnectJob?.cancel()
        activeWebSocket?.close(1000, "User disconnect")
        activeWebSocket = null
        _connectionState.value = TransportConnectionState.DISCONNECTED
    }

    fun sendEnvelope(envelope: WireEnvelope): Boolean {
        val ws = activeWebSocket ?: return false
        val encoded = json.encodeToString(envelope)
        return ws.send(encoded)
    }

    fun sendDeliveryAck(messageId: String, senderUid: String, status: String) {
        sendEnvelope(
            WireEnvelope(
                type = "ack",
                messageId = messageId,
                recipientUid = senderUid,
                status = status
            )
        )
    }

    fun sendTypingIndicator(conversationId: String, recipientUid: String?, isTyping: Boolean) {
        sendEnvelope(
            WireEnvelope(
                type = "typing",
                conversationId = conversationId,
                recipientUid = recipientUid,
                typing = isTyping
            )
        )
    }

    suspend fun registerIdentity(
        apiBaseUrl: String,
        idToken: String,
        phoneE164: String,
        publicKeyBase64: String,
        displayName: String,
        fcmToken: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (apiBaseUrl.isBlank() || apiBaseUrl.contains("example.com")) return@withContext false
        try {
            val payload = IdentityRegisterPayload(
                phoneHash = KeystoreManager.sha256Hex(phoneE164),
                publicKeyBase64 = publicKeyBase64,
                displayName = displayName,
                fcmToken = fcmToken
            )
            val body = json.encodeToString(payload).toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/api/identity/register")
                .addHeader("Authorization", "Bearer $idToken")
                .post(body)
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (e: Exception) {
            RedactedLogger.w("Transport", "Identity registration skipped (server unreachable)")
            false
        }
    }

    suspend fun discoverContactsByHash(
        apiBaseUrl: String,
        idToken: String,
        phoneHashes: List<String>
    ): List<DiscoveredBoomUser> = withContext(Dispatchers.IO) {
        if (apiBaseUrl.isBlank() || apiBaseUrl.contains("example.com") || phoneHashes.isEmpty()) {
            return@withContext emptyList()
        }
        try {
            val body = json.encodeToString(ContactDiscoveryRequest(phoneHashes))
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/api/contacts/discover")
                .addHeader("Authorization", "Bearer $idToken")
                .post(body)
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val raw = resp.body?.string() ?: return@withContext emptyList()
                json.decodeFromString<ContactDiscoveryResponse>(raw).matches
            }
        } catch (e: Exception) {
                RedactedLogger.w("Transport", "Contact discovery failed: ${e.message}")
                emptyList()
            }
        }

    suspend fun fetchEphemeralTurnCredentials(
        apiBaseUrl: String,
        idToken: String
    ): TurnCredentialsResponse? = withContext(Dispatchers.IO) {
        if (apiBaseUrl.isBlank() || apiBaseUrl.contains("example.com")) return@withContext null
        try {
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/api/turn-credentials")
                .addHeader("Authorization", "Bearer $idToken")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val raw = resp.body?.string() ?: return@withContext null
                json.decodeFromString<TurnCredentialsResponse>(raw)
            }
        } catch (e: Exception) {
            RedactedLogger.w("Transport", "Ephemeral TURN lookup unavailable")
            null
        }
    }

    suspend fun testAndWakeServer(apiBaseUrl: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanBase = apiBaseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank() || cleanBase.contains("example.com")) {
            return@withContext Result.failure(IllegalArgumentException("Enter your deployed Render or VPS https:// URL first."))
        }
        try {
            val wakeClient = client.newBuilder()
                .connectTimeout(55, TimeUnit.SECONDS)
                .readTimeout(55, TimeUnit.SECONDS)
                .build()
            val req = Request.Builder()
                .url("$cleanBase/health")
                .get()
                .build()
            wakeClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Server returned HTTP ${resp.code}"))
                }
                val raw = resp.body?.string().orEmpty()
                val health = json.decodeFromString<RelayHealthResponse>(raw)
                if (!health.ok) {
                    Result.failure(IllegalStateException("Relay health check returned ok=false"))
                } else {
                    Result.success("Relay Awake (${health.onlineUsers} online • Zero Cloud DB)")
                }
            }
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.localizedMessage ?: "Unable to reach relay server."))
        }
    }

    private fun handleIncomingFrame(rawText: String) {
        try {
            val envelope = json.decodeFromString<WireEnvelope>(rawText)
            when (envelope.type) {
                "message" -> {
                    scope.launch {
                        _events.emit(TransportEvent.EncryptedMessageReceived(envelope))
                    }
                }
                "ack" -> {
                    val msgId = envelope.messageId ?: return
                    val status = envelope.status ?: "DELIVERED"
                    scope.launch {
                        _events.emit(TransportEvent.DeliveryAck(msgId, status))
                    }
                }
                "typing" -> {
                    val convId = envelope.conversationId ?: return
                    val sender = envelope.senderUid ?: return
                    scope.launch {
                        _events.emit(TransportEvent.TypingChanged(convId, sender, envelope.typing == true))
                    }
                }
                "presence" -> {
                    val uid = envelope.senderUid ?: return
                    scope.launch {
                        _events.emit(TransportEvent.PresenceChanged(uid, envelope.online == true, envelope.timestamp))
                    }
                }
                "call_offer", "call_answer", "ice_candidate", "call_reject", "call_hangup",
                "group_call_join", "group_call_leave", "group_call_signal" -> {
                    scope.launch {
                        _events.emit(TransportEvent.CallSignalReceived(envelope))
                    }
                }
            }
        } catch (e: Exception) {
            RedactedLogger.w("Transport", "Malformed signaling frame ignored")
        }
    }

    private fun scheduleReconnect() {
        if (manuallyDisconnected || lastWsUrl.isBlank() || lastWsUrl.contains("example.com")) return
        val provider = lastTokenProvider ?: return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoffMs = (1000L * (1 shl reconnectAttempts.coerceAtMost(5))).coerceAtMost(30_000L)
            reconnectAttempts++
            _connectionState.value = TransportConnectionState.RECONNECTING
            delay(backoffMs)
            connect(lastWsUrl, provider)
        }
    }
}
