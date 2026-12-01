package com.example.calls

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.core.security.RedactedLogger
import com.example.data.local.BoomPreferences
import com.example.data.local.entity.CallDirection
import com.example.data.local.entity.CallOutcome
import com.example.data.local.entity.CallType
import com.example.data.repository.BoomRepository
import com.example.network.BoomTransportClient
import com.example.network.TransportEvent
import com.example.network.WireEnvelope
import com.example.notifications.BoomNotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class CallStage {
    IDLE,
    OUTGOING_RINGING,
    INCOMING_RINGING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    ENDED
}

enum class NetworkQuality {
    EXCELLENT,
    GOOD,
    POOR
}

data class RemoteParticipantMedia(
    val uid: String,
    val displayName: String,
    val isConnected: Boolean = false,
    val hasVideo: Boolean = false
)

data class ActiveCallUiState(
    val callId: String = "",
    val peerUid: String = "",
    val peerName: String = "",
    val peerPhone: String = "",
    val conversationId: String? = null,
    val isGroup: Boolean = false,
    val callType: CallType = CallType.AUDIO,
    val direction: CallDirection = CallDirection.OUTGOING,
    val stage: CallStage = CallStage.IDLE,
    val durationSeconds: Int = 0,
    val isMicMuted: Boolean = false,
    val isSpeakerOn: Boolean = false,
    val isBluetoothOn: Boolean = false,
    val isBluetoothAvailable: Boolean = false,
    val isCameraEnabled: Boolean = true,
    val isFrontCamera: Boolean = true,
    val networkQuality: NetworkQuality = NetworkQuality.GOOD,
    val groupParticipants: List<String> = emptyList(),
    val remoteParticipants: List<RemoteParticipantMedia> = emptyList(),
    val maxGroupParticipants: Int = GroupCallReducer.MAX_GROUP_PEERS,
    val errorMessage: String? = null
)

/**
 * Pure Kotlin group call state reducer enforcing the 6-participant mesh limit
 * (local user + up to 5 remote peers) and deterministic join/connect/leave updates.
 */
object GroupCallReducer {
    const val MAX_GROUP_PEERS = 6
    const val MAX_REMOTE_MESH_PEERS = MAX_GROUP_PEERS - 1

    fun addOrUpdateParticipant(
        current: List<RemoteParticipantMedia>,
        uid: String,
        displayName: String,
        isConnected: Boolean? = null,
        hasVideo: Boolean? = null
    ): List<RemoteParticipantMedia> {
        val existingIdx = current.indexOfFirst { it.uid == uid }
        if (existingIdx >= 0) {
            val prev = current[existingIdx]
            val updated = prev.copy(
                displayName = displayName.ifBlank { prev.displayName },
                isConnected = isConnected ?: prev.isConnected,
                hasVideo = hasVideo ?: prev.hasVideo
            )
            return current.toMutableList().apply { this[existingIdx] = updated }
        }
        if (current.size >= MAX_REMOTE_MESH_PEERS) return current
        return current + RemoteParticipantMedia(
            uid = uid,
            displayName = displayName.ifBlank { "BOOM User" },
            isConnected = isConnected ?: false,
            hasVideo = hasVideo ?: false
        )
    }

    fun removeParticipant(current: List<RemoteParticipantMedia>, uid: String): List<RemoteParticipantMedia> =
        current.filterNot { it.uid == uid }
}

private data class PeerSession(
    val peerUid: String,
    val displayName: String,
    var peerConnection: PeerConnection? = null,
    var remoteVideoTrack: VideoTrack? = null,
    var remoteSink: VideoSink? = null,
    var pendingOfferSdp: String? = null
)

class BoomWebRtcManager(
    private val context: Context,
    private val preferences: BoomPreferences,
    private val transport: BoomTransportClient,
    private val repository: BoomRepository,
    private val tokenProvider: (suspend () -> String?)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val eglBase: EglBase = EglBase.create()
    private var factory: PeerConnectionFactory? = null
    private val peerSessions = ConcurrentHashMap<String, PeerSession>()

    private var audioSource: AudioSource? = null
    private var localAudioTrack: AudioTrack? = null
    private var videoSource: VideoSource? = null
    private var localVideoTrack: VideoTrack? = null
    private var videoCapturer: CameraVideoCapturer? = null
    private var surfaceTextureHelper: SurfaceTextureHelper? = null

    private var localSink: VideoSink? = null
    private var primaryRemoteSink: VideoSink? = null
    private var timerJob: Job? = null
    private var activeRingtone: Ringtone? = null

    private val _callState = MutableStateFlow(ActiveCallUiState())
    val callState: StateFlow<ActiveCallUiState> = _callState.asStateFlow()

    init {
        observeSignaling()
    }

    private fun ensureFactory() {
        if (factory != null) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context)
                .setEnableInternalTracer(false)
                .createInitializationOptions()
        )
        factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
    }

    fun attachVideoSinks(local: VideoSink?, remote: VideoSink?) {
        localSink = local
        primaryRemoteSink = remote
        local?.let { localVideoTrack?.addSink(it) }
        val firstSession = peerSessions.values.firstOrNull()
        if (remote != null && firstSession != null) {
            firstSession.remoteSink = remote
            firstSession.remoteVideoTrack?.addSink(remote)
        }
    }

    fun attachGroupVideoSink(peerUid: String, sink: VideoSink) {
        val session = peerSessions[peerUid] ?: return
        session.remoteSink?.let { prev -> session.remoteVideoTrack?.removeSink(prev) }
        session.remoteSink = sink
        session.remoteVideoTrack?.addSink(sink)
    }

    fun detachGroupVideoSink(peerUid: String) {
        val session = peerSessions[peerUid] ?: return
        session.remoteSink?.let { prev -> session.remoteVideoTrack?.removeSink(prev) }
        session.remoteSink = null
    }

    fun detachVideoSinks() {
        localSink?.let { localVideoTrack?.removeSink(it) }
        primaryRemoteSink = null
        localSink = null
        peerSessions.values.forEach { session ->
            session.remoteSink?.let { sink -> session.remoteVideoTrack?.removeSink(sink) }
            session.remoteSink = null
        }
    }

    fun startOutgoingCall(
        peerUid: String,
        peerName: String,
        peerPhone: String,
        conversationId: String?,
        callType: CallType,
        isGroup: Boolean = false,
        groupParticipantNames: List<String> = emptyList(),
        groupParticipantUids: List<String> = emptyList()
    ) {
        val callId = UUID.randomUUID().toString()
        val isVideo = callType == CallType.VIDEO
        val targetPeers = if (isGroup && groupParticipantUids.isNotEmpty()) {
            groupParticipantUids.distinct().take(GroupCallReducer.MAX_REMOTE_MESH_PEERS)
        } else {
            listOf(peerUid)
        }

        val initialParticipants = if (isGroup) {
            targetPeers.mapIndexed { idx, uid ->
                RemoteParticipantMedia(
                    uid = uid,
                    displayName = groupParticipantNames.getOrNull(idx) ?: "Participant ${idx + 1}",
                    isConnected = false,
                    hasVideo = false
                )
            }
        } else {
            listOf(RemoteParticipantMedia(uid = peerUid, displayName = peerName, isConnected = false))
        }

        _callState.value = ActiveCallUiState(
            callId = callId,
            peerUid = peerUid,
            peerName = peerName,
            peerPhone = peerPhone,
            conversationId = conversationId,
            isGroup = isGroup,
            callType = callType,
            direction = CallDirection.OUTGOING,
            stage = CallStage.OUTGOING_RINGING,
            isSpeakerOn = isVideo,
            isBluetoothAvailable = detectBluetoothHeadset(),
            isCameraEnabled = isVideo,
            groupParticipants = groupParticipantNames.take(GroupCallReducer.MAX_GROUP_PEERS),
            remoteParticipants = initialParticipants
        )
        configureAudioMode(speakerOn = isVideo)
        startForegroundCallService(callId, peerName, callType)

        scope.launch(Dispatchers.IO) {
            setupLocalMedia(enableVideo = isVideo)
            if (isGroup && targetPeers.size > 1) {
                transport.sendEnvelope(
                    WireEnvelope(
                        type = "group_call_join",
                        callId = callId,
                        conversationId = conversationId,
                        recipientUids = targetPeers,
                        isGroup = true,
                        groupTitle = peerName,
                        callType = callType.name
                    )
                )
            }
            targetPeers.forEachIndexed { idx, targetUid ->
                val label = groupParticipantNames.getOrNull(idx) ?: peerName
                initiateOfferToPeer(
                    targetUid = targetUid,
                    displayName = label,
                    callId = callId,
                    conversationId = conversationId,
                    callType = callType,
                    isGroup = isGroup
                )
            }
        }
    }

    fun acceptIncomingCall() {
        val current = _callState.value
        if (current.stage != CallStage.INCOMING_RINGING) return
        stopRingtoneAndVibration()
        BoomNotificationHelper.cancelCallNotification(context, current.callId)
        _callState.value = current.copy(stage = CallStage.CONNECTING)
        val isVideo = current.callType == CallType.VIDEO
        configureAudioMode(speakerOn = isVideo)
        startForegroundCallService(current.callId, current.peerName, current.callType)

        scope.launch(Dispatchers.IO) {
            setupLocalMedia(enableVideo = isVideo)
            val sessionsToAnswer = peerSessions.values.filter { !it.pendingOfferSdp.isNullOrBlank() }
            if (sessionsToAnswer.isEmpty()) {
                onCallConnected()
                return@launch
            }
            sessionsToAnswer.forEach { session ->
                val pc = getOrCreatePeerConnection(session.peerUid, session.displayName, current.callId, current.callType)
                    ?: return@forEach
                val remoteSdp = session.pendingOfferSdp ?: return@forEach
                pc.setRemoteDescription(
                    SimpleSdpObserver(),
                    SessionDescription(SessionDescription.Type.OFFER, remoteSdp)
                )
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        desc ?: return
                        pc.setLocalDescription(SimpleSdpObserver(), desc)
                        transport.sendEnvelope(
                            WireEnvelope(
                                type = "call_answer",
                                callId = current.callId,
                                conversationId = current.conversationId,
                                recipientUid = session.peerUid,
                                isGroup = current.isGroup,
                                sdp = desc.description,
                                sdpType = desc.type.canonicalForm()
                            )
                        )
                        onPeerConnected(session.peerUid, session.displayName)
                    }
                }, MediaConstraints())
            }
        }
    }

    fun rejectIncomingCall() {
        stopRingtoneAndVibration()
        val current = _callState.value
        BoomNotificationHelper.cancelCallNotification(context, current.callId)
        if (current.callId.isNotBlank()) {
            transport.sendEnvelope(
                WireEnvelope(
                    type = "call_reject",
                    callId = current.callId,
                    recipientUid = current.peerUid,
                    isGroup = current.isGroup
                )
            )
            scope.launch {
                repository.recordCall(
                    peerUserId = current.peerUid,
                    peerName = current.peerName,
                    peerPhone = current.peerPhone,
                    conversationId = current.conversationId,
                    isGroup = current.isGroup,
                    callType = current.callType,
                    direction = CallDirection.INCOMING,
                    outcome = CallOutcome.REJECTED,
                    durationSeconds = 0
                )
            }
        }
        cleanupMediaAndState()
    }

    fun endCall() {
        stopRingtoneAndVibration()
        val current = _callState.value
        if (current.stage == CallStage.IDLE) return
        BoomNotificationHelper.cancelCallNotification(context, current.callId)
        if (current.callId.isNotBlank()) {
            val remoteUids = peerSessions.keys.toList().ifEmpty { listOf(current.peerUid) }
            if (current.isGroup) {
                transport.sendEnvelope(
                    WireEnvelope(
                        type = "group_call_leave",
                        callId = current.callId,
                        conversationId = current.conversationId,
                        recipientUids = remoteUids,
                        isGroup = true
                    )
                )
            } else {
                transport.sendEnvelope(
                    WireEnvelope(
                        type = "call_hangup",
                        callId = current.callId,
                        recipientUid = current.peerUid
                    )
                )
            }
            val outcome = if (current.durationSeconds > 0) CallOutcome.CONNECTED else CallOutcome.MISSED
            scope.launch {
                repository.recordCall(
                    peerUserId = current.peerUid,
                    peerName = current.peerName,
                    peerPhone = current.peerPhone,
                    conversationId = current.conversationId,
                    isGroup = current.isGroup,
                    callType = current.callType,
                    direction = current.direction,
                    outcome = outcome,
                    durationSeconds = current.durationSeconds
                )
            }
        }
        cleanupMediaAndState()
    }

    fun toggleMute() {
        val next = !_callState.value.isMicMuted
        localAudioTrack?.setEnabled(!next)
        _callState.value = _callState.value.copy(isMicMuted = next)
    }

    fun toggleSpeaker() {
        val next = !_callState.value.isSpeakerOn
        configureAudioMode(speakerOn = next)
        _callState.value = _callState.value.copy(isSpeakerOn = next, isBluetoothOn = false)
    }

    fun toggleBluetooth() {
        val next = !_callState.value.isBluetoothOn
        if (next && detectBluetoothHeadset()) {
            @Suppress("DEPRECATION")
            audioManager.startBluetoothSco()
            @Suppress("DEPRECATION")
            audioManager.isBluetoothScoOn = true
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
            _callState.value = _callState.value.copy(isBluetoothOn = true, isSpeakerOn = false)
        } else {
            @Suppress("DEPRECATION")
            audioManager.stopBluetoothSco()
            @Suppress("DEPRECATION")
            audioManager.isBluetoothScoOn = false
            _callState.value = _callState.value.copy(isBluetoothOn = false)
        }
    }

    fun toggleCamera() {
        val next = !_callState.value.isCameraEnabled
        localVideoTrack?.setEnabled(next)
        _callState.value = _callState.value.copy(isCameraEnabled = next)
    }

    fun switchCamera() {
        videoCapturer?.switchCamera(null)
        _callState.value = _callState.value.copy(isFrontCamera = !_callState.value.isFrontCamera)
    }

    fun handleNotificationIncomingCall(
        callId: String,
        callerUid: String,
        callerName: String,
        callTypeName: String,
        autoAnswer: Boolean = false
    ) {
        val type = CallType.entries.firstOrNull { it.name == callTypeName } ?: CallType.AUDIO
        val current = _callState.value
        if (current.stage == CallStage.IDLE || current.callId != callId) {
            peerSessions.putIfAbsent(callerUid, PeerSession(callerUid, callerName))
            _callState.value = ActiveCallUiState(
                callId = callId,
                peerUid = callerUid,
                peerName = callerName,
                callType = type,
                direction = CallDirection.INCOMING,
                stage = CallStage.INCOMING_RINGING,
                isBluetoothAvailable = detectBluetoothHeadset(),
                isCameraEnabled = type == CallType.VIDEO,
                remoteParticipants = listOf(RemoteParticipantMedia(callerUid, callerName))
            )
            if (!autoAnswer) {
                startRingtoneAndVibration()
            }
        }
        if (autoAnswer) {
            acceptIncomingCall()
        }
    }

    private fun observeSignaling() {
        scope.launch {
            transport.events.collect { event ->
                if (event !is TransportEvent.CallSignalReceived) return@collect
                val env = event.envelope
                when (env.type) {
                    "call_offer" -> handleIncomingOffer(env)
                    "group_call_join" -> handleGroupJoin(env)
                    "call_answer" -> handleIncomingAnswer(env)
                    "ice_candidate" -> handleIncomingIceCandidate(env)
                    "group_call_leave" -> handleGroupPeerLeft(env)
                    "call_reject", "call_hangup" -> handlePeerHangupOrReject(env)
                }
            }
        }
    }

    private suspend fun handleIncomingOffer(env: WireEnvelope) {
        val callId = env.callId ?: return
        val senderUid = env.senderUid ?: return
        val senderName = env.senderName ?: env.senderPhone ?: "BOOM User"
        val current = _callState.value

        // Already in the same group call? Add new mesh peer and answer immediately
        if (current.callId == callId && (current.stage == CallStage.CONNECTED || current.stage == CallStage.CONNECTING || current.stage == CallStage.OUTGOING_RINGING)) {
            if (current.remoteParticipants.size >= GroupCallReducer.MAX_REMOTE_MESH_PEERS &&
                !peerSessions.containsKey(senderUid)
            ) {
                return
            }
            val session = peerSessions.getOrPut(senderUid) { PeerSession(senderUid, senderName) }
            session.pendingOfferSdp = env.sdp
            _callState.value = current.copy(
                remoteParticipants = GroupCallReducer.addOrUpdateParticipant(
                    current.remoteParticipants,
                    senderUid,
                    senderName
                )
            )
            val sdp = env.sdp ?: return
            scope.launch(Dispatchers.IO) {
                val pc = getOrCreatePeerConnection(senderUid, senderName, callId, current.callType) ?: return@launch
                pc.setRemoteDescription(SimpleSdpObserver(), SessionDescription(SessionDescription.Type.OFFER, sdp))
                pc.createAnswer(object : SimpleSdpObserver() {
                    override fun onCreateSuccess(desc: SessionDescription?) {
                        desc ?: return
                        pc.setLocalDescription(SimpleSdpObserver(), desc)
                        transport.sendEnvelope(
                            WireEnvelope(
                                type = "call_answer",
                                callId = callId,
                                conversationId = current.conversationId,
                                recipientUid = senderUid,
                                isGroup = true,
                                sdp = desc.description,
                                sdpType = desc.type.canonicalForm()
                            )
                        )
                        onPeerConnected(senderUid, senderName)
                    }
                }, MediaConstraints())
            }
            return
        }

        val callType = CallType.entries.firstOrNull { it.name == env.callType } ?: CallType.AUDIO
        peerSessions.clear()
        peerSessions[senderUid] = PeerSession(
            peerUid = senderUid,
            displayName = senderName,
            pendingOfferSdp = env.sdp
        )
        _callState.value = ActiveCallUiState(
            callId = callId,
            peerUid = senderUid,
            peerName = env.groupTitle ?: senderName,
            peerPhone = env.senderPhone.orEmpty(),
            conversationId = env.conversationId,
            isGroup = env.isGroup,
            callType = callType,
            direction = CallDirection.INCOMING,
            stage = CallStage.INCOMING_RINGING,
            isBluetoothAvailable = detectBluetoothHeadset(),
            isCameraEnabled = callType == CallType.VIDEO,
            remoteParticipants = listOf(RemoteParticipantMedia(senderUid, senderName))
        )
        startRingtoneAndVibration()
        BoomNotificationHelper.showIncomingCallNotification(
            context = context,
            callId = callId,
            callerUid = senderUid,
            callerName = env.groupTitle ?: senderName,
            callType = callType.name
        )
    }

    private fun handleGroupJoin(env: WireEnvelope) {
        val current = _callState.value
        val callId = env.callId ?: return
        val joinerUid = env.senderUid ?: return
        if (current.callId != callId || !current.isGroup) return
        if (peerSessions.containsKey(joinerUid)) return
        if (current.remoteParticipants.size >= GroupCallReducer.MAX_REMOTE_MESH_PEERS) return

        val joinerName = env.senderName ?: env.senderPhone ?: "Member"
        _callState.value = current.copy(
            remoteParticipants = GroupCallReducer.addOrUpdateParticipant(
                current.remoteParticipants,
                joinerUid,
                joinerName
            )
        )
        scope.launch(Dispatchers.IO) {
            initiateOfferToPeer(
                targetUid = joinerUid,
                displayName = joinerName,
                callId = callId,
                conversationId = current.conversationId,
                callType = current.callType,
                isGroup = true
            )
        }
    }

    private fun handleIncomingAnswer(env: WireEnvelope) {
        val sdp = env.sdp ?: return
        val senderUid = env.senderUid ?: _callState.value.peerUid
        val session = peerSessions[senderUid] ?: peerSessions.values.firstOrNull() ?: return
        session.peerConnection?.setRemoteDescription(
            SimpleSdpObserver(),
            SessionDescription(SessionDescription.Type.ANSWER, sdp)
        )
        onPeerConnected(session.peerUid, session.displayName)
    }

    private fun handleIncomingIceCandidate(env: WireEnvelope) {
        val cand = env.candidate ?: return
        val mid = env.sdpMid ?: "0"
        val idx = env.sdpMLineIndex ?: 0
        val senderUid = env.senderUid ?: _callState.value.peerUid
        val session = peerSessions[senderUid] ?: peerSessions.values.firstOrNull() ?: return
        session.peerConnection?.addIceCandidate(IceCandidate(mid, idx, cand))
    }

    private fun handleGroupPeerLeft(env: WireEnvelope) {
        val senderUid = env.senderUid ?: return
        val session = peerSessions.remove(senderUid)
        session?.remoteSink?.let { sink -> session.remoteVideoTrack?.removeSink(sink) }
        session?.peerConnection?.close()
        session?.peerConnection?.dispose()

        val remaining = GroupCallReducer.removeParticipant(_callState.value.remoteParticipants, senderUid)
        if (remaining.isEmpty()) {
            cleanupMediaAndState()
        } else {
            _callState.value = _callState.value.copy(remoteParticipants = remaining)
        }
    }

    private fun handlePeerHangupOrReject(env: WireEnvelope) {
        val current = _callState.value
        val senderUid = env.senderUid
        if (current.isGroup && senderUid != null && peerSessions.size > 1) {
            handleGroupPeerLeft(env)
            return
        }
        BoomNotificationHelper.cancelCallNotification(context, current.callId)
        cleanupMediaAndState()
    }

    private suspend fun initiateOfferToPeer(
        targetUid: String,
        displayName: String,
        callId: String,
        conversationId: String?,
        callType: CallType,
        isGroup: Boolean
    ) {
        val pc = getOrCreatePeerConnection(targetUid, displayName, callId, callType) ?: return
        pc.createOffer(object : SimpleSdpObserver() {
            override fun onCreateSuccess(desc: SessionDescription?) {
                desc ?: return
                pc.setLocalDescription(SimpleSdpObserver(), desc)
                transport.sendEnvelope(
                    WireEnvelope(
                        type = "call_offer",
                        callId = callId,
                        conversationId = conversationId,
                        recipientUid = targetUid,
                        callType = callType.name,
                        isGroup = isGroup,
                        groupTitle = if (isGroup) _callState.value.peerName else null,
                        sdp = desc.description,
                        sdpType = desc.type.canonicalForm()
                    )
                )
            }
        }, MediaConstraints())
    }

    private suspend fun setupLocalMedia(enableVideo: Boolean) {
        ensureFactory()
        val f = factory ?: return
        if (localAudioTrack == null) {
            audioSource = f.createAudioSource(MediaConstraints())
            localAudioTrack = f.createAudioTrack("BOOM_AUDIO_TRACK", audioSource)
            localAudioTrack?.setEnabled(!_callState.value.isMicMuted)
        }
        if (enableVideo && localVideoTrack == null) {
            val enumerator = Camera2Enumerator(context)
            val frontName = enumerator.deviceNames.firstOrNull { enumerator.isFrontFacing(it) }
                ?: enumerator.deviceNames.firstOrNull()
            if (frontName != null) {
                videoCapturer = enumerator.createCapturer(frontName, null)
                surfaceTextureHelper = SurfaceTextureHelper.create("BoomCaptureThread", eglBase.eglBaseContext)
                videoSource = f.createVideoSource(videoCapturer!!.isScreencast)
                videoCapturer?.initialize(surfaceTextureHelper, context, videoSource!!.capturerObserver)
                videoCapturer?.startCapture(720, 1280, 24)
                localVideoTrack = f.createVideoTrack("BOOM_VIDEO_TRACK", videoSource)
                localSink?.let { localVideoTrack?.addSink(it) }
            }
        }
    }

    private suspend fun getOrCreatePeerConnection(
        peerUid: String,
        displayName: String,
        callId: String,
        callType: CallType
    ): PeerConnection? {
        peerSessions[peerUid]?.peerConnection?.let { return it }
        ensureFactory()
        val f = factory ?: return null
        val settings = preferences.snapshot()
        val iceServers = mutableListOf(
            PeerConnection.IceServer.builder(settings.stunUrl).createIceServer()
        )
        if (settings.turnUrl.isNotBlank() && !settings.turnUrl.contains("example.com")) {
            iceServers.add(
                PeerConnection.IceServer.builder(settings.turnUrl)
                    .setUsername(settings.turnUsername)
                    .setPassword(settings.turnCredential)
                    .createIceServer()
            )
        } else {
            val idToken = tokenProvider?.invoke()
            if (!idToken.isNullOrBlank()) {
                val dynamicTurn = transport.fetchEphemeralTurnCredentials(settings.apiBaseUrl, idToken)
                if (dynamicTurn != null && !dynamicTurn.turnUrl.isNullOrBlank()) {
                    iceServers.add(
                        PeerConnection.IceServer.builder(dynamicTurn.turnUrl)
                            .setUsername(dynamicTurn.username.orEmpty())
                            .setPassword(dynamicTurn.credential.orEmpty())
                            .createIceServer()
                    )
                }
            }
        }

        val rtcConfig = PeerConnection.RTCConfiguration(iceServers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }

        val session = peerSessions.getOrPut(peerUid) { PeerSession(peerUid, displayName) }
        val pc = f.createPeerConnection(rtcConfig, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate ?: return
                transport.sendEnvelope(
                    WireEnvelope(
                        type = "ice_candidate",
                        callId = callId,
                        recipientUid = peerUid,
                        isGroup = _callState.value.isGroup,
                        candidate = candidate.sdp,
                        sdpMid = candidate.sdpMid,
                        sdpMLineIndex = candidate.sdpMLineIndex
                    )
                )
            }

            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                when (state) {
                    PeerConnection.IceConnectionState.CONNECTED,
                    PeerConnection.IceConnectionState.COMPLETED -> onPeerConnected(peerUid, displayName)
                    PeerConnection.IceConnectionState.DISCONNECTED -> {
                        _callState.value = _callState.value.copy(
                            stage = CallStage.RECONNECTING,
                            networkQuality = NetworkQuality.POOR
                        )
                    }
                    PeerConnection.IceConnectionState.FAILED -> {
                        if (!_callState.value.isGroup || peerSessions.size <= 1) {
                            _callState.value = _callState.value.copy(
                                errorMessage = "Call connection lost. Check STUN/TURN or internet.",
                                stage = CallStage.ENDED
                            )
                        }
                    }
                    else -> Unit
                }
            }

            override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {
                val track = receiver?.track()
                if (track is VideoTrack) {
                    session.remoteVideoTrack = track
                    val targetSink = session.remoteSink ?: primaryRemoteSink
                    targetSink?.let { track.addSink(it) }
                    scope.launch {
                        _callState.value = _callState.value.copy(
                            remoteParticipants = GroupCallReducer.addOrUpdateParticipant(
                                _callState.value.remoteParticipants,
                                peerUid,
                                displayName,
                                hasVideo = true
                            )
                        )
                    }
                }
            }

            override fun onSignalingChange(p0: PeerConnection.SignalingState?) {}
            override fun onIceConnectionReceivingChange(p0: Boolean) {}
            override fun onIceGatheringChange(p0: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(p0: Array<out IceCandidate>?) {}
            override fun onAddStream(p0: MediaStream?) {}
            override fun onRemoveStream(p0: MediaStream?) {}
            override fun onDataChannel(p0: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
        })

        session.peerConnection = pc
        localAudioTrack?.let { pc?.addTrack(it, listOf("BOOM_STREAM")) }
        if (callType == CallType.VIDEO) {
            localVideoTrack?.let { pc?.addTrack(it, listOf("BOOM_STREAM")) }
        }
        return pc
    }

    private fun onPeerConnected(peerUid: String, displayName: String) {
        scope.launch {
            val updated = GroupCallReducer.addOrUpdateParticipant(
                _callState.value.remoteParticipants,
                peerUid,
                displayName,
                isConnected = true
            )
            _callState.value = _callState.value.copy(remoteParticipants = updated)
            onCallConnected()
        }
    }

    private fun onCallConnected() {
        scope.launch {
            stopRingtoneAndVibration()
            if (_callState.value.stage != CallStage.CONNECTED) {
                _callState.value = _callState.value.copy(
                    stage = CallStage.CONNECTED,
                    networkQuality = NetworkQuality.EXCELLENT
                )
                startDurationTimer()
            }
        }
    }

    private fun startDurationTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (_callState.value.stage == CallStage.CONNECTED || _callState.value.stage == CallStage.RECONNECTING) {
                delay(1000L)
                _callState.value = _callState.value.copy(
                    durationSeconds = _callState.value.durationSeconds + 1
                )
            }
        }
    }

    private fun startRingtoneAndVibration() {
        scope.launch {
            val settings = preferences.snapshot()
            try {
                if (settings.notificationSoundEnabled &&
                    audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL
                ) {
                    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    activeRingtone?.stop()
                    val ringtone = RingtoneManager.getRingtone(context, uri)
                    if (ringtone != null) {
                        ringtone.audioAttributes = AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            ringtone.isLooping = true
                        }
                        ringtone.play()
                        activeRingtone = ringtone
                    }
                }
                if (settings.notificationVibrationEnabled &&
                    audioManager.ringerMode != AudioManager.RINGER_MODE_SILENT
                ) {
                    val vibrator = getVibrator()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator?.vibrate(
                            VibrationEffect.createWaveform(longArrayOf(0L, 500L, 800L), 0)
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator?.vibrate(longArrayOf(0L, 500L, 800L), 0)
                    }
                }
            } catch (e: Exception) {
                RedactedLogger.w("WebRTC", "Ringtone start failed: ${e.message}")
            }
        }
    }

    private fun stopRingtoneAndVibration() {
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {
        }
        activeRingtone = null
        try {
            getVibrator()?.cancel()
        } catch (_: Exception) {
        }
    }

    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun configureAudioMode(speakerOn: Boolean) {
        audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = speakerOn
    }

    private fun detectBluetoothHeadset(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            }
        } else false
    }

    private fun startForegroundCallService(callId: String, peerName: String, callType: CallType) {
        val intent = Intent(context, BoomCallService::class.java).apply {
            putExtra(BoomCallService.EXTRA_CALL_ID, callId)
            putExtra(BoomCallService.EXTRA_PEER_NAME, peerName)
            putExtra(BoomCallService.EXTRA_IS_VIDEO, callType == CallType.VIDEO)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            RedactedLogger.w("WebRTC", "Unable to start foreground call service: ${e.message}")
        }
    }

    private fun stopForegroundCallService() {
        try {
            context.stopService(Intent(context, BoomCallService::class.java))
        } catch (_: Exception) {
        }
    }

    private fun cleanupMediaAndState() {
        timerJob?.cancel()
        stopRingtoneAndVibration()
        stopForegroundCallService()
        try {
            videoCapturer?.stopCapture()
            videoCapturer?.dispose()
        } catch (_: Exception) {
        }
        videoCapturer = null
        detachVideoSinks()
        localVideoTrack?.dispose()
        localAudioTrack?.dispose()
        videoSource?.dispose()
        audioSource?.dispose()
        surfaceTextureHelper?.dispose()

        peerSessions.values.forEach { session ->
            try {
                session.peerConnection?.close()
                session.peerConnection?.dispose()
            } catch (_: Exception) {
            }
        }
        peerSessions.clear()

        localVideoTrack = null
        localAudioTrack = null
        videoSource = null
        audioSource = null
        surfaceTextureHelper = null

        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = false
        audioManager.mode = AudioManager.MODE_NORMAL
        _callState.value = ActiveCallUiState(stage = CallStage.IDLE)
    }

    private open class SimpleSdpObserver : SdpObserver {
        override fun onCreateSuccess(p0: SessionDescription?) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(p0: String?) {}
        override fun onSetFailure(p0: String?) {}
    }
}
