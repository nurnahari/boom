package com.example.ui.screens

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Rational
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.calls.ActiveCallUiState
import com.example.calls.BoomWebRtcManager
import com.example.calls.CallStage
import com.example.calls.NetworkQuality
import com.example.calls.RemoteParticipantMedia
import com.example.core.i18n.LocalBoomStrings
import com.example.data.local.entity.CallDirection
import com.example.data.local.entity.CallOutcome
import com.example.data.local.entity.CallRecordEntity
import com.example.data.local.entity.CallType
import com.example.data.local.entity.LocalProfileEntity
import com.example.network.TransportConnectionState
import com.example.ui.components.BoomAvatar
import com.example.ui.components.BoomBottomNavigationBar
import com.example.ui.components.BoomMainTopBar
import com.example.ui.components.BoomSideNavigationRail
import com.example.ui.components.BoomTab
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.formatDurationTimer
import com.example.ui.components.formatRelativeTime
import com.example.ui.theme.BoomCallBackgroundGradient
import com.example.ui.theme.StatusErrorRose
import com.example.ui.theme.StatusOnlineEmerald
import com.example.ui.theme.StatusWarningAmber
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer

@Composable
fun CallHistoryScreen(
    useNavigationRail: Boolean,
    profile: LocalProfileEntity?,
    transportState: TransportConnectionState,
    records: List<CallRecordEntity>,
    onSelectTab: (BoomTab) -> Unit,
    onSearchClick: () -> Unit,
    onNewMessageClick: () -> Unit,
    onProfileClick: () -> Unit,
    onRedial: (CallRecordEntity) -> Unit
) {
    val strings = LocalBoomStrings.current

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            BoomMainTopBar(
                profile = profile,
                transportState = transportState,
                onSearchClick = onSearchClick,
                onNewMessageClick = onNewMessageClick,
                onProfileClick = onProfileClick
            )
        },
        bottomBar = {
            if (!useNavigationRail) {
                BoomBottomNavigationBar(selectedTab = BoomTab.CALLS, onSelectTab = onSelectTab)
            }
        }
    ) { padding ->
        Row(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (useNavigationRail) {
                BoomSideNavigationRail(selectedTab = BoomTab.CALLS, onSelectTab = onSelectTab)
            }

            if (records.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateCard(
                        icon = Icons.Filled.Call,
                        title = strings.navCalls,
                        body = strings.callHistoryEmpty
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(records, key = { it.callId }) { rec ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onRedial(rec) },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                BoomAvatar(rec.peerName, null, size = 46.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(rec.peerName, style = MaterialTheme.typography.titleMedium)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val dirIcon = when {
                                            rec.outcome == CallOutcome.MISSED || rec.direction == CallDirection.MISSED ->
                                                Icons.AutoMirrored.Filled.CallMissed
                                            rec.direction == CallDirection.INCOMING ->
                                                Icons.AutoMirrored.Filled.CallReceived
                                            else -> Icons.AutoMirrored.Filled.CallMade
                                        }
                                        val dirColor = if (rec.outcome == CallOutcome.MISSED || rec.outcome == CallOutcome.REJECTED) {
                                            StatusErrorRose
                                        } else {
                                            StatusOnlineEmerald
                                        }
                                        Icon(dirIcon, null, tint = dirColor, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(6.dp))
                                        val durText = if (rec.durationSeconds > 0) " • ${formatDurationTimer(rec.durationSeconds)}" else ""
                                        Text(
                                            text = "${formatRelativeTime(rec.timestamp)}$durText",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(onClick = { onRedial(rec) }) {
                                    Icon(
                                        imageVector = if (rec.callType == CallType.VIDEO) Icons.Filled.Videocam else Icons.Filled.Call,
                                        contentDescription = "Call again",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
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
fun OutgoingCallScreen(
    callState: ActiveCallUiState,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onEndCall: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val pulseTransition = rememberInfiniteTransition(label = "outgoing_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse_scale"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BoomCallBackgroundGradient)
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 56.dp)) {
                Text(
                    text = if (callState.isGroup) {
                        strings.groupCallParticipants(callState.remoteParticipants.size + 1, callState.maxGroupParticipants)
                    } else if (callState.callType == CallType.VIDEO) "BOOM Video Call" else "BOOM Encrypted Audio",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.78f)
                )
                Spacer(Modifier.height(24.dp))
                Box(modifier = Modifier.scale(pulseScale)) {
                    BoomAvatar(callState.peerName.ifBlank { "B" }, null, size = 112.dp)
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = callState.peerName.ifBlank { "BOOM User" },
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = strings.ringing,
                    style = MaterialTheme.typography.bodyLarge,
                    color = Color.White.copy(alpha = 0.78f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CallControlCircle(
                    icon = if (callState.isMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                    label = strings.muteMic,
                    active = callState.isMicMuted,
                    onClick = onToggleMute
                )
                CallControlCircle(
                    icon = Icons.Filled.CallEnd,
                    label = strings.endCall,
                    backgroundColor = StatusErrorRose,
                    onClick = onEndCall,
                    testTag = "outgoing_end_call_button"
                )
                CallControlCircle(
                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                    label = strings.speaker,
                    active = callState.isSpeakerOn,
                    onClick = onToggleSpeaker
                )
            }
        }
    }
}

@Composable
fun IncomingCallScreen(
    callState: ActiveCallUiState,
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val pulseTransition = rememberInfiniteTransition(label = "incoming_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "incoming_scale"
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BoomCallBackgroundGradient)
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 64.dp)) {
                Text(
                    text = "${strings.incomingCall} • ${callState.callType.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.8f)
                )
                Spacer(Modifier.height(24.dp))
                Box(modifier = Modifier.scale(pulseScale)) {
                    BoomAvatar(callState.peerName.ifBlank { "B" }, null, size = 120.dp)
                }
                Spacer(Modifier.height(20.dp))
                Text(
                    text = callState.peerName.ifBlank { "BOOM User" },
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "WebRTC End-to-End Encrypted",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 40.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CallControlCircle(
                    icon = Icons.Filled.CallEnd,
                    label = strings.reject,
                    backgroundColor = StatusErrorRose,
                    onClick = onReject,
                    testTag = "incoming_reject_button"
                )
                CallControlCircle(
                    icon = if (callState.callType == CallType.VIDEO) Icons.Filled.Videocam else Icons.Filled.Call,
                    label = strings.accept,
                    backgroundColor = StatusOnlineEmerald,
                    onClick = onAccept,
                    testTag = "incoming_accept_button"
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AudioCallScreen(
    callState: ActiveCallUiState,
    onToggleMute: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleBluetooth: () -> Unit,
    onEndCall: () -> Unit
) {
    val strings = LocalBoomStrings.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BoomCallBackgroundGradient)
            .padding(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 48.dp)) {
                NetworkQualityPill(callState.networkQuality, callState.stage == CallStage.RECONNECTING)
                Spacer(Modifier.height(28.dp))
                BoomAvatar(callState.peerName.ifBlank { "B" }, null, size = 118.dp)
                Spacer(Modifier.height(18.dp))
                Text(
                    text = callState.peerName,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (callState.stage == CallStage.RECONNECTING) strings.reconnecting
                    else formatDurationTimer(callState.durationSeconds),
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White.copy(alpha = 0.85f)
                )
                if (callState.isGroup && callState.remoteParticipants.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = strings.groupCallParticipants(
                            callState.remoteParticipants.count { it.isConnected } + 1,
                            callState.maxGroupParticipants
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        callState.remoteParticipants.forEach { participant ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color.White.copy(alpha = 0.14f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(if (participant.isConnected) StatusOnlineEmerald else StatusWarningAmber)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = participant.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = 28.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    CallControlCircle(
                        icon = if (callState.isMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                        label = strings.muteMic,
                        active = callState.isMicMuted,
                        onClick = onToggleMute
                    )
                    CallControlCircle(
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        label = strings.speaker,
                        active = callState.isSpeakerOn,
                        onClick = onToggleSpeaker
                    )
                    CallControlCircle(
                        icon = Icons.Filled.BluetoothAudio,
                        label = strings.bluetooth,
                        active = callState.isBluetoothOn,
                        onClick = onToggleBluetooth
                    )
                }
                Spacer(Modifier.height(24.dp))
                CallControlCircle(
                    icon = Icons.Filled.CallEnd,
                    label = strings.endCall,
                    backgroundColor = StatusErrorRose,
                    onClick = onEndCall,
                    testTag = "audio_end_call_button"
                )
            }
        }
    }
}

@Composable
fun VideoCallScreen(
    callState: ActiveCallUiState,
    webRtcManager: BoomWebRtcManager,
    onToggleMute: () -> Unit,
    onToggleCamera: () -> Unit,
    onSwitchCamera: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onEndCall: () -> Unit
) {
    val strings = LocalBoomStrings.current
    val activity = LocalContext.current as? Activity
    var localRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    var remoteRenderer by remember { mutableStateOf<SurfaceViewRenderer?>(null) }
    val showGroupGrid = callState.isGroup && callState.remoteParticipants.size > 1

    DisposableEffect(localRenderer, remoteRenderer, showGroupGrid) {
        if (!showGroupGrid && (localRenderer != null || remoteRenderer != null)) {
            webRtcManager.attachVideoSinks(localRenderer, remoteRenderer)
        } else if (localRenderer != null) {
            webRtcManager.attachVideoSinks(localRenderer, null)
        }
        onDispose {
            webRtcManager.detachVideoSinks()
            localRenderer?.release()
            remoteRenderer?.release()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (showGroupGrid) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(top = 96.dp, bottom = 120.dp, start = 10.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize().testTag("group_video_grid")
            ) {
                items(callState.remoteParticipants, key = { it.uid }) { participant ->
                    GroupVideoParticipantTile(
                        participant = participant,
                        webRtcManager = webRtcManager
                    )
                }
            }
        } else {
            // Full-screen remote WebRTC SurfaceViewRenderer for 1:1 calls
            AndroidView(
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).apply {
                        init(webRtcManager.eglBase.eglBaseContext, null)
                        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                        setEnableHardwareScaler(true)
                        remoteRenderer = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top info & PiP bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 40.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(callState.peerName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text(
                    text = if (callState.stage == CallStage.RECONNECTING) strings.reconnecting
                    else formatDurationTimer(callState.durationSeconds),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                NetworkQualityPill(callState.networkQuality, callState.stage == CallStage.RECONNECTING)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity != null) {
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = {
                        val params = PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(9, 16))
                            .build()
                        activity.enterPictureInPictureMode(params)
                    }) {
                        Icon(Icons.Filled.PictureInPictureAlt, contentDescription = strings.pipMode, tint = Color.White)
                    }
                }
            }
        }

        // Local Picture-in-Picture preview card
        Card(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 100.dp, end = 16.dp)
                .width(108.dp)
                .height(152.dp),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.5f))
        ) {
            AndroidView(
                factory = { ctx ->
                    SurfaceViewRenderer(ctx).apply {
                        init(webRtcManager.eglBase.eglBaseContext, null)
                        setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                        setMirror(true)
                        setZOrderMediaOverlay(true)
                        localRenderer = this
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Bottom video controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = 34.dp, start = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CallControlCircle(
                icon = if (callState.isMicMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                label = strings.muteMic,
                active = callState.isMicMuted,
                onClick = onToggleMute
            )
            CallControlCircle(
                icon = if (callState.isCameraEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                label = strings.cameraOff,
                active = !callState.isCameraEnabled,
                onClick = onToggleCamera
            )
            CallControlCircle(
                icon = Icons.Filled.Cameraswitch,
                label = strings.switchCamera,
                onClick = onSwitchCamera
            )
            CallControlCircle(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                label = strings.speaker,
                active = callState.isSpeakerOn,
                onClick = onToggleSpeaker
            )
            CallControlCircle(
                icon = Icons.Filled.CallEnd,
                label = strings.endCall,
                backgroundColor = StatusErrorRose,
                onClick = onEndCall,
                testTag = "video_end_call_button"
            )
        }
    }
}

@Composable
private fun GroupVideoParticipantTile(
    participant: RemoteParticipantMedia,
    webRtcManager: BoomWebRtcManager
) {
    var tileRenderer by remember(participant.uid) { mutableStateOf<SurfaceViewRenderer?>(null) }

    DisposableEffect(participant.uid, tileRenderer) {
        tileRenderer?.let { webRtcManager.attachGroupVideoSink(participant.uid, it) }
        onDispose {
            webRtcManager.detachGroupVideoSink(participant.uid)
            tileRenderer?.release()
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF121826))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (participant.hasVideo) {
                AndroidView(
                    factory = { ctx ->
                        SurfaceViewRenderer(ctx).apply {
                            init(webRtcManager.eglBase.eglBaseContext, null)
                            setScalingType(RendererCommon.ScalingType.SCALE_ASPECT_FILL)
                            setEnableHardwareScaler(true)
                            tileRenderer = this
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    BoomAvatar(participant.displayName.ifBlank { "B" }, null, size = 64.dp)
                }
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (participant.isConnected) StatusOnlineEmerald else StatusWarningAmber)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = participant.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun NetworkQualityPill(quality: NetworkQuality, reconnecting: Boolean) {
    val color = when {
        reconnecting || quality == NetworkQuality.POOR -> StatusErrorRose
        quality == NetworkQuality.GOOD -> StatusWarningAmber
        else -> StatusOnlineEmerald
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Black.copy(alpha = 0.45f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.SignalCellularAlt, contentDescription = "Network quality", tint = color, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (reconnecting) "Reconnecting" else quality.name,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White
            )
        }
    }
}

@Composable
private fun CallControlCircle(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    backgroundColor: Color = if (active) Color.White else Color.White.copy(alpha = 0.18f),
    onClick: () -> Unit,
    testTag: String = "call_control_$label"
) {
    val iconTint = if (active && backgroundColor == Color.White) Color.Black else Color.White
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(backgroundColor)
                .testTag(testTag)
        ) {
            Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
    }
}
