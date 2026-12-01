package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.calls.CallStage
import com.example.core.i18n.LocalBoomStrings
import com.example.core.i18n.stringsForLanguage
import com.example.data.local.entity.CallType
import com.example.notifications.BoomNotificationHelper
import com.example.ui.components.BoomTab
import com.example.ui.navigation.BoomRoute
import com.example.ui.screens.AboutBoomScreen
import com.example.ui.screens.AppLockScreen
import com.example.ui.screens.ArchivedChatsScreen
import com.example.ui.screens.AudioCallScreen
import com.example.ui.screens.BackupSettingsScreen
import com.example.ui.screens.BlockedUsersScreen
import com.example.ui.screens.CallHistoryScreen
import com.example.ui.screens.ChatConversationScreen
import com.example.ui.screens.ContactProfileScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.CreateGroupScreen
import com.example.ui.screens.GoogleAccountScreen
import com.example.ui.screens.GroupInfoScreen
import com.example.ui.screens.IncomingCallScreen
import com.example.ui.screens.LanguageSelectionScreen
import com.example.ui.screens.MainChatsScreen
import com.example.ui.screens.MediaGalleryScreen
import com.example.ui.screens.OtpVerificationScreen
import com.example.ui.screens.OutgoingCallScreen
import com.example.ui.screens.PhoneAuthScreen
import com.example.ui.screens.PrivacySettingsScreen
import com.example.ui.screens.ProfileSetupScreen
import com.example.ui.screens.RestoreBackupScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SecuritySettingsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.ThemeSettingsScreen
import com.example.ui.screens.UserProfileScreen
import com.example.ui.screens.VideoCallScreen
import com.example.ui.screens.WelcomeScreen
import com.example.ui.theme.BoomTheme
import com.example.ui.viewmodel.AuthViewModel
import com.example.ui.viewmodel.BoomMainViewModel
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.SettingsBackupViewModel

class MainActivity : AppCompatActivity() {

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        handleIncomingIntent(intent)

        setContent {
            val windowSize = calculateWindowSizeClass(this)
            val useNavigationRail = windowSize.widthSizeClass != WindowWidthSizeClass.Compact

            val mainVm: BoomMainViewModel = viewModel()
            val settings by mainVm.settings.collectAsStateWithLifecycle()
            val isAppLocked by mainVm.isAppLocked.collectAsStateWithLifecycle()

            val strings = remember(settings.language) { stringsForLanguage(settings.language) }

            CompositionLocalProvider(LocalBoomStrings provides strings) {
                BoomTheme(
                    themeMode = settings.themeMode,
                    isBengali = settings.language.code == "bn"
                ) {
                    val settingsVm: SettingsBackupViewModel = viewModel()
                    if (isAppLocked) {
                        AppLockScreen(
                            isSetupMode = false,
                            storedPinHash = settings.pinHash,
                            biometricEnabled = settings.biometricEnabled,
                            onVerifyPin = { pin, hash -> settingsVm.verifyPin(pin, hash) },
                            onPinCreated = {},
                            onUnlocked = { mainVm.unlockApp() }
                        )
                    } else {
                        BoomRootApp(
                            useNavigationRail = useNavigationRail,
                            mainVm = mainVm,
                            settingsVm = settingsVm
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val app = application as? BoomApplication ?: return
        val callId = intent?.getStringExtra(BoomNotificationHelper.EXTRA_INCOMING_CALL_ID)
        if (!callId.isNullOrBlank()) {
            val autoAnswer = intent.getStringExtra(BoomNotificationHelper.EXTRA_CALL_ACTION) ==
                BoomNotificationHelper.CALL_ACTION_ANSWER
            app.webRtcManager.handleNotificationIncomingCall(
                callId = callId,
                callerUid = intent.getStringExtra(BoomNotificationHelper.EXTRA_INCOMING_CALLER_UID) ?: "peer",
                callerName = intent.getStringExtra(BoomNotificationHelper.EXTRA_INCOMING_CALLER_NAME) ?: "BOOM User",
                callTypeName = intent.getStringExtra(BoomNotificationHelper.EXTRA_INCOMING_CALL_TYPE) ?: "AUDIO",
                autoAnswer = autoAnswer
            )
        }
    }
}

@Composable
private fun BoomRootApp(
    useNavigationRail: Boolean,
    mainVm: BoomMainViewModel,
    settingsVm: SettingsBackupViewModel
) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as BoomApplication
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val authVm: AuthViewModel = viewModel()
    val chatVm: ChatViewModel = viewModel()

    val settings by mainVm.settings.collectAsStateWithLifecycle()
    val localProfile by mainVm.localProfile.collectAsStateWithLifecycle()
    val authUser by mainVm.authUser.collectAsStateWithLifecycle()
    val activeCall by mainVm.activeCall.collectAsStateWithLifecycle()
    val transportState by mainVm.transportState.collectAsStateWithLifecycle()

    val authUiState by authVm.uiState.collectAsStateWithLifecycle()
    val activeConversations by chatVm.activeConversations.collectAsStateWithLifecycle()
    val archivedConversations by chatVm.archivedConversations.collectAsStateWithLifecycle()
    val contacts by chatVm.contacts.collectAsStateWithLifecycle()
    val blockedContacts by chatVm.blockedContacts.collectAsStateWithLifecycle()
    val callHistory by chatVm.callHistory.collectAsStateWithLifecycle()
    val allMedia by chatVm.allMedia.collectAsStateWithLifecycle()
    val isSyncingContacts by chatVm.isSyncingContacts.collectAsStateWithLifecycle()
    val isRecordingVoice by chatVm.isRecordingVoice.collectAsStateWithLifecycle()
    val recordingSeconds by chatVm.recordingSeconds.collectAsStateWithLifecycle()
    val chatToast by chatVm.statusToast.collectAsStateWithLifecycle()
    val settingsToast by settingsVm.actionMessage.collectAsStateWithLifecycle()
    val wizardState by settingsVm.wizard.collectAsStateWithLifecycle()
    val backupProgress by settingsVm.backupProgress.collectAsStateWithLifecycle()

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}

    LaunchedEffect(authUser?.uid, localProfile?.uid) {
        if (authUser != null && localProfile != null) {
            mainVm.connectTransportIfReady()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    app,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }

    LaunchedEffect(chatToast) {
        chatToast?.let {
            snackbarHostState.showSnackbar(it)
            chatVm.clearStatusToast()
        }
    }
    LaunchedEffect(settingsToast) {
        settingsToast?.let {
            snackbarHostState.showSnackbar(it)
            settingsVm.clearMessages()
        }
    }

    // Automatically open incoming/outgoing/active call screens on stage transitions
    LaunchedEffect(activeCall.stage, activeCall.callId) {
        when (activeCall.stage) {
            CallStage.INCOMING_RINGING -> {
                navController.navigate(BoomRoute.IncomingCall(activeCall.callId)) { launchSingleTop = true }
            }
            CallStage.OUTGOING_RINGING -> {
                navController.navigate(BoomRoute.OutgoingCall(activeCall.callId)) { launchSingleTop = true }
            }
            CallStage.CONNECTING, CallStage.CONNECTED -> {
                val dest = if (activeCall.callType == CallType.VIDEO) {
                    BoomRoute.VideoCall(activeCall.callId)
                } else {
                    BoomRoute.AudioCall(activeCall.callId)
                }
                navController.navigate(dest) { launchSingleTop = true }
            }
            else -> Unit
        }
    }

    val navigateTab: (BoomTab) -> Unit = { tab ->
        val route: BoomRoute = when (tab) {
            BoomTab.CHATS -> BoomRoute.MainChats
            BoomTab.CALLS -> BoomRoute.CallHistory
            BoomTab.CONTACTS -> BoomRoute.Contacts
            BoomTab.SETTINGS -> BoomRoute.Settings
        }
        navController.navigate(route) {
            popUpTo<BoomRoute.MainChats> { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { outerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(outerPadding)) {
            NavHost(
                navController = navController,
                startDestination = BoomRoute.Splash
            ) {
                composable<BoomRoute.Splash> {
                    SplashScreen {
                        val dest: BoomRoute = when {
                            authUser == null -> BoomRoute.Welcome
                            localProfile == null -> BoomRoute.ProfileSetup(authUser?.phoneNumber.orEmpty())
                            else -> BoomRoute.MainChats
                        }
                        navController.navigate(dest) {
                            popUpTo<BoomRoute.Splash> { inclusive = true }
                        }
                    }
                }

                composable<BoomRoute.Welcome> {
                    WelcomeScreen(
                        currentLanguage = settings.language,
                        onSelectLanguage = { settingsVm.setLanguage(it) },
                        onContinue = { navController.navigate(BoomRoute.PhoneAuth) },
                        onOpenRestore = { navController.navigate(BoomRoute.RestoreBackup) }
                    )
                }

                composable<BoomRoute.PhoneAuth> {
                    PhoneAuthScreen(
                        state = authUiState,
                        onSelectCountry = authVm::selectCountry,
                        onPhoneChange = authVm::updatePhoneInput,
                        onSendOtp = { activity ->
                            authVm.sendOtp(
                                activity = activity,
                                onCodeSent = { e164 -> navController.navigate(BoomRoute.OtpVerification(e164)) },
                                onAutoVerified = {
                                    val phone = authVm.uiState.value.fullPhoneE164
                                    val dest: BoomRoute = if (localProfile == null) {
                                        BoomRoute.ProfileSetup(phone)
                                    } else {
                                        BoomRoute.MainChats
                                    }
                                    navController.navigate(dest) {
                                        popUpTo<BoomRoute.Welcome> { inclusive = true }
                                    }
                                }
                            )
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.OtpVerification> { backStack ->
                    val route = backStack.toRoute<BoomRoute.OtpVerification>()
                    OtpVerificationScreen(
                        phoneE164 = route.phoneE164,
                        state = authUiState,
                        onOtpChange = authVm::updateOtpInput,
                        onVerifyOtp = {
                            authVm.verifyOtp { needsProfile, phone ->
                                val dest: BoomRoute = if (needsProfile) BoomRoute.ProfileSetup(phone) else BoomRoute.MainChats
                                navController.navigate(dest) {
                                    popUpTo<BoomRoute.Welcome> { inclusive = true }
                                }
                            }
                        },
                        onResendOtp = { activity ->
                            authVm.sendOtp(
                                activity = activity,
                                isResend = true,
                                onCodeSent = {},
                                onAutoVerified = {
                                    navController.navigate(BoomRoute.MainChats) {
                                        popUpTo<BoomRoute.Welcome> { inclusive = true }
                                    }
                                }
                            )
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.ProfileSetup> { backStack ->
                    val route = backStack.toRoute<BoomRoute.ProfileSetup>()
                    ProfileSetupScreen(
                        phoneE164 = route.phoneE164.ifBlank { authUser?.phoneNumber.orEmpty() },
                        isLoading = authUiState.isLoading,
                        errorMessage = authUiState.errorMessage,
                        onSaveProfile = { name, about, avatarUri ->
                            authVm.saveInitialProfile(
                                phoneE164 = route.phoneE164.ifBlank { authUser?.phoneNumber.orEmpty() },
                                displayName = name,
                                about = about,
                                avatarUri = avatarUri
                            ) {
                                navController.navigate(BoomRoute.MainChats) {
                                    popUpTo<BoomRoute.Welcome> { inclusive = true }
                                }
                            }
                        }
                    )
                }

                composable<BoomRoute.MainChats> {
                    MainChatsScreen(
                        useNavigationRail = useNavigationRail,
                        profile = localProfile,
                        transportState = transportState,
                        conversations = activeConversations,
                        archivedCount = archivedConversations.size,
                        onSelectTab = navigateTab,
                        onOpenChat = { conv ->
                            if (conv.isGroup) navController.navigate(BoomRoute.GroupChat(conv.conversationId))
                            else navController.navigate(BoomRoute.IndividualChat(conv.conversationId))
                        },
                        onOpenArchived = { navController.navigate(BoomRoute.ArchivedChats) },
                        onOpenSearch = { navController.navigate(BoomRoute.Search) },
                        onNewChat = { navigateTab(BoomTab.CONTACTS) },
                        onNewGroup = { navController.navigate(BoomRoute.CreateGroup) },
                        onOpenProfile = { navController.navigate(BoomRoute.UserProfile) },
                        onTogglePin = chatVm::togglePin,
                        onToggleArchive = chatVm::toggleArchive,
                        onToggleMute = chatVm::toggleMute,
                        onBlockPeer = chatVm::blockPeerByConversation,
                        onDeleteConversation = chatVm::deleteConversation
                    )
                }

                composable<BoomRoute.ArchivedChats> {
                    ArchivedChatsScreen(
                        archivedConversations = archivedConversations,
                        onBack = { navController.popBackStack() },
                        onOpenChat = { conv ->
                            if (conv.isGroup) navController.navigate(BoomRoute.GroupChat(conv.conversationId))
                            else navController.navigate(BoomRoute.IndividualChat(conv.conversationId))
                        },
                        onUnarchive = chatVm::toggleArchive,
                        onDelete = chatVm::deleteConversation
                    )
                }

                composable<BoomRoute.IndividualChat> { backStack ->
                    val route = backStack.toRoute<BoomRoute.IndividualChat>()
                    val conv by chatVm.observeConversation(route.conversationId).collectAsStateWithLifecycle(null)
                    val msgs by chatVm.observeMessages(route.conversationId).collectAsStateWithLifecycle(emptyList())
                    ChatConversationScreen(
                        ownUid = localProfile?.uid ?: authUser?.uid.orEmpty(),
                        conversation = conv,
                        messages = msgs,
                        allConversations = activeConversations,
                        isRecordingVoice = isRecordingVoice,
                        recordingSeconds = recordingSeconds,
                        onBack = { navController.popBackStack() },
                        onOpenGroupInfo = {},
                        onOpenGallery = { navController.navigate(BoomRoute.MediaGallery(route.conversationId)) },
                        onStartAudioCall = {
                            conv?.let {
                                chatVm.startCall(
                                    peerUid = it.peerUserId ?: it.conversationId,
                                    peerName = it.title,
                                    peerPhone = it.peerPhoneNumber.orEmpty(),
                                    conversationId = it.conversationId,
                                    callType = CallType.AUDIO
                                ) {}
                            }
                        },
                        onStartVideoCall = {
                            conv?.let {
                                chatVm.startCall(
                                    peerUid = it.peerUserId ?: it.conversationId,
                                    peerName = it.title,
                                    peerPhone = it.peerPhoneNumber.orEmpty(),
                                    conversationId = it.conversationId,
                                    callType = CallType.VIDEO
                                ) {}
                            }
                        },
                        onSendText = { txt, reply -> chatVm.sendText(route.conversationId, txt, reply) },
                        onSendMedia = { uri, type -> chatVm.sendMedia(route.conversationId, uri, type) },
                        onStartVoiceRecording = chatVm::startVoiceRecording,
                        onStopVoiceRecording = { cancel -> chatVm.stopAndSendVoiceRecording(route.conversationId, cancel) },
                        onTypingChanged = { typing -> chatVm.notifyTyping(route.conversationId, conv?.peerUserId, typing) },
                        onEditMessage = chatVm::editMessage,
                        onDeleteMessage = chatVm::deleteMessage,
                        onRetryMessage = chatVm::retryMessage,
                        onForwardMessage = chatVm::forwardMessage,
                        onReactMessage = chatVm::toggleReaction,
                        onMarkRead = { chatVm.markConversationRead(route.conversationId) }
                    )
                }

                composable<BoomRoute.GroupChat> { backStack ->
                    val route = backStack.toRoute<BoomRoute.GroupChat>()
                    val conv by chatVm.observeConversation(route.conversationId).collectAsStateWithLifecycle(null)
                    val msgs by chatVm.observeMessages(route.conversationId).collectAsStateWithLifecycle(emptyList())
                    val participants by chatVm.observeGroupParticipants(route.conversationId).collectAsStateWithLifecycle(emptyList())
                    ChatConversationScreen(
                        ownUid = localProfile?.uid ?: authUser?.uid.orEmpty(),
                        conversation = conv,
                        messages = msgs,
                        allConversations = activeConversations,
                        isRecordingVoice = isRecordingVoice,
                        recordingSeconds = recordingSeconds,
                        onBack = { navController.popBackStack() },
                        onOpenGroupInfo = { navController.navigate(BoomRoute.GroupInfo(route.conversationId)) },
                        onOpenGallery = { navController.navigate(BoomRoute.MediaGallery(route.conversationId)) },
                        onStartAudioCall = {
                            conv?.let {
                                chatVm.startCall(
                                    peerUid = it.conversationId,
                                    peerName = it.title,
                                    peerPhone = "",
                                    conversationId = it.conversationId,
                                    callType = CallType.AUDIO,
                                    isGroup = true,
                                    groupParticipants = participants.map { p -> p.displayName }
                                ) {}
                            }
                        },
                        onStartVideoCall = {
                            conv?.let {
                                chatVm.startCall(
                                    peerUid = it.conversationId,
                                    peerName = it.title,
                                    peerPhone = "",
                                    conversationId = it.conversationId,
                                    callType = CallType.VIDEO,
                                    isGroup = true,
                                    groupParticipants = participants.map { p -> p.displayName }
                                ) {}
                            }
                        },
                        onSendText = { txt, reply -> chatVm.sendText(route.conversationId, txt, reply) },
                        onSendMedia = { uri, type -> chatVm.sendMedia(route.conversationId, uri, type) },
                        onStartVoiceRecording = chatVm::startVoiceRecording,
                        onStopVoiceRecording = { cancel -> chatVm.stopAndSendVoiceRecording(route.conversationId, cancel) },
                        onTypingChanged = { typing -> chatVm.notifyTyping(route.conversationId, null, typing) },
                        onEditMessage = chatVm::editMessage,
                        onDeleteMessage = chatVm::deleteMessage,
                        onRetryMessage = chatVm::retryMessage,
                        onForwardMessage = chatVm::forwardMessage,
                        onReactMessage = chatVm::toggleReaction,
                        onMarkRead = { chatVm.markConversationRead(route.conversationId) }
                    )
                }

                composable<BoomRoute.CreateGroup> {
                    CreateGroupScreen(
                        contacts = contacts,
                        onCreateGroup = { title, selected, photo ->
                            chatVm.createGroup(title, selected, photo) { created ->
                                navController.navigate(BoomRoute.GroupChat(created.conversationId)) {
                                    popUpTo<BoomRoute.CreateGroup> { inclusive = true }
                                }
                            }
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.GroupInfo> { backStack ->
                    val route = backStack.toRoute<BoomRoute.GroupInfo>()
                    val conv by chatVm.observeConversation(route.conversationId).collectAsStateWithLifecycle(null)
                    val participants by chatVm.observeGroupParticipants(route.conversationId).collectAsStateWithLifecycle(emptyList())
                    GroupInfoScreen(
                        conversation = conv,
                        participants = participants,
                        contacts = contacts,
                        ownUid = localProfile?.uid ?: authUser?.uid.orEmpty(),
                        onAddMembers = { chatVm.addGroupMembers(route.conversationId, it) },
                        onToggleAdmin = { chatVm.toggleGroupAdmin(route.conversationId, it) },
                        onRemoveParticipant = { chatVm.removeGroupParticipant(route.conversationId, it) },
                        onStartGroupCall = { callType ->
                            conv?.let {
                                chatVm.startCall(
                                    peerUid = it.conversationId,
                                    peerName = it.title,
                                    peerPhone = "",
                                    conversationId = it.conversationId,
                                    callType = callType,
                                    isGroup = true,
                                    groupParticipants = participants.map { p -> p.displayName }
                                ) {}
                            }
                        },
                        onLeaveGroup = {
                            chatVm.leaveGroup(route.conversationId) {
                                navController.popBackStack<BoomRoute.MainChats>(inclusive = false)
                            }
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.CallHistory> {
                    CallHistoryScreen(
                        useNavigationRail = useNavigationRail,
                        profile = localProfile,
                        transportState = transportState,
                        records = callHistory,
                        onSelectTab = navigateTab,
                        onSearchClick = { navController.navigate(BoomRoute.Search) },
                        onNewMessageClick = { navigateTab(BoomTab.CONTACTS) },
                        onProfileClick = { navController.navigate(BoomRoute.UserProfile) },
                        onRedial = { rec ->
                            chatVm.startCall(
                                peerUid = rec.peerUserId,
                                peerName = rec.peerName,
                                peerPhone = rec.peerPhone,
                                conversationId = rec.conversationId,
                                callType = rec.callType,
                                isGroup = rec.isGroup
                            ) {}
                        }
                    )
                }

                composable<BoomRoute.OutgoingCall> {
                    OutgoingCallScreen(
                        callState = activeCall,
                        onToggleMute = app.webRtcManager::toggleMute,
                        onToggleSpeaker = app.webRtcManager::toggleSpeaker,
                        onEndCall = {
                            app.webRtcManager.endCall()
                            navController.popBackStack()
                        }
                    )
                }

                composable<BoomRoute.IncomingCall> {
                    IncomingCallScreen(
                        callState = activeCall,
                        onAccept = app.webRtcManager::acceptIncomingCall,
                        onReject = {
                            app.webRtcManager.rejectIncomingCall()
                            navController.popBackStack()
                        }
                    )
                }

                composable<BoomRoute.AudioCall> {
                    AudioCallScreen(
                        callState = activeCall,
                        onToggleMute = app.webRtcManager::toggleMute,
                        onToggleSpeaker = app.webRtcManager::toggleSpeaker,
                        onToggleBluetooth = app.webRtcManager::toggleBluetooth,
                        onEndCall = {
                            app.webRtcManager.endCall()
                            navController.popBackStack()
                        }
                    )
                }

                composable<BoomRoute.VideoCall> {
                    VideoCallScreen(
                        callState = activeCall,
                        webRtcManager = app.webRtcManager,
                        onToggleMute = app.webRtcManager::toggleMute,
                        onToggleCamera = app.webRtcManager::toggleCamera,
                        onSwitchCamera = app.webRtcManager::switchCamera,
                        onToggleSpeaker = app.webRtcManager::toggleSpeaker,
                        onEndCall = {
                            app.webRtcManager.endCall()
                            navController.popBackStack()
                        }
                    )
                }

                composable<BoomRoute.Contacts> {
                    ContactsScreen(
                        useNavigationRail = useNavigationRail,
                        profile = localProfile,
                        transportState = transportState,
                        contacts = contacts,
                        isSyncing = isSyncingContacts,
                        onSelectTab = navigateTab,
                        onSearchClick = { navController.navigate(BoomRoute.Search) },
                        onProfileClick = { navController.navigate(BoomRoute.UserProfile) },
                        onSyncContacts = chatVm::syncContacts,
                        onAddManualContact = chatVm::addManualContact,
                        onOpenContactProfile = { ct -> navController.navigate(BoomRoute.ContactProfile(ct.contactId)) },
                        onStartChat = { ct ->
                            chatVm.openOrCreateChat(ct) { conv ->
                                navController.navigate(BoomRoute.IndividualChat(conv.conversationId))
                            }
                        },
                        onStartAudioCall = { ct ->
                            chatVm.startCall(
                                peerUid = ct.boomUserId ?: ct.contactId,
                                peerName = ct.displayName,
                                peerPhone = ct.phoneNumber,
                                conversationId = null,
                                callType = CallType.AUDIO
                            ) {}
                        },
                        onStartVideoCall = { ct ->
                            chatVm.startCall(
                                peerUid = ct.boomUserId ?: ct.contactId,
                                peerName = ct.displayName,
                                peerPhone = ct.phoneNumber,
                                conversationId = null,
                                callType = CallType.VIDEO
                            ) {}
                        }
                    )
                }

                composable<BoomRoute.ContactProfile> { backStack ->
                    val route = backStack.toRoute<BoomRoute.ContactProfile>()
                    val ct = (contacts + blockedContacts).firstOrNull { it.contactId == route.contactId }
                    ContactProfileScreen(
                        contact = ct,
                        safetyNumber = app.cryptoManager.getSafetyNumberFingerprint(ct?.publicKeyBase64),
                        onStartChat = { contact ->
                            chatVm.openOrCreateChat(contact) { conv ->
                                navController.navigate(BoomRoute.IndividualChat(conv.conversationId))
                            }
                        },
                        onStartAudioCall = { contact ->
                            chatVm.startCall(contact.boomUserId ?: contact.contactId, contact.displayName, contact.phoneNumber, null, CallType.AUDIO) {}
                        },
                        onStartVideoCall = { contact ->
                            chatVm.startCall(contact.boomUserId ?: contact.contactId, contact.displayName, contact.phoneNumber, null, CallType.VIDEO) {}
                        },
                        onToggleBlock = { contact -> chatVm.setBlocked(contact.contactId, !contact.isBlocked) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.UserProfile> {
                    UserProfileScreen(
                        profile = localProfile,
                        onSave = { name, about, uri -> settingsVm.updateProfile(name, about, uri) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.Search> {
                    val query by chatVm.searchQuery.collectAsStateWithLifecycle()
                    val sContacts by chatVm.searchContacts.collectAsStateWithLifecycle()
                    val sConvs by chatVm.searchConversations.collectAsStateWithLifecycle()
                    val sGroups by chatVm.searchGroups.collectAsStateWithLifecycle()
                    val sMsgs by chatVm.searchMessages.collectAsStateWithLifecycle()
                    val sMedia by chatVm.searchMedia.collectAsStateWithLifecycle()
                    SearchScreen(
                        query = query,
                        onQueryChange = chatVm::updateSearchQuery,
                        contacts = sContacts,
                        conversations = sConvs,
                        groups = sGroups,
                        messages = sMsgs,
                        mediaItems = sMedia,
                        onOpenContact = { navController.navigate(BoomRoute.ContactProfile(it.contactId)) },
                        onOpenConversation = { conv ->
                            if (conv.isGroup) navController.navigate(BoomRoute.GroupChat(conv.conversationId))
                            else navController.navigate(BoomRoute.IndividualChat(conv.conversationId))
                        },
                        onOpenMessageConversation = { convId -> navController.navigate(BoomRoute.IndividualChat(convId)) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.MediaGallery> { backStack ->
                    val route = backStack.toRoute<BoomRoute.MediaGallery>()
                    val items by if (route.conversationId != null) {
                        chatVm.observeConversationMedia(route.conversationId).collectAsStateWithLifecycle(emptyList())
                    } else {
                        chatVm.allMedia.collectAsStateWithLifecycle()
                    }
                    MediaGalleryScreen(
                        title = if (route.conversationId != null) "Chat Media" else "Private Media Vault",
                        mediaItems = items,
                        mediaStorage = app.mediaStorage,
                        onSaveToGallery = chatVm::saveMediaToGallery,
                        onDeleteMedia = chatVm::deleteMediaItem,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.Settings> {
                    SettingsScreen(
                        useNavigationRail = useNavigationRail,
                        profile = localProfile,
                        settings = settings,
                        transportState = transportState,
                        onSelectTab = navigateTab,
                        onSearchClick = { navController.navigate(BoomRoute.Search) },
                        onNewMessageClick = { navigateTab(BoomTab.CONTACTS) },
                        onOpenProfile = { navController.navigate(BoomRoute.UserProfile) },
                        onOpenPrivacy = { navController.navigate(BoomRoute.PrivacySettings) },
                        onOpenSecurity = { navController.navigate(BoomRoute.SecuritySettings) },
                        onOpenBackup = { navController.navigate(BoomRoute.BackupSettings) },
                        onOpenMediaGallery = { navController.navigate(BoomRoute.MediaGallery(null)) },
                        onOpenLanguage = { navController.navigate(BoomRoute.LanguageSelection) },
                        onOpenTheme = { navController.navigate(BoomRoute.ThemeSettings) },
                        onOpenBlocked = { navController.navigate(BoomRoute.BlockedUsers) },
                        onOpenAbout = { navController.navigate(BoomRoute.AboutBoom) },
                        onLogout = { wipe ->
                            settingsVm.logout(wipe) {
                                navController.navigate(BoomRoute.Welcome) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        },
                        onDeleteAccount = { wipe ->
                            settingsVm.deleteAccount(wipe) {
                                navController.navigate(BoomRoute.Welcome) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        }
                    )
                }

                composable<BoomRoute.PrivacySettings> {
                    PrivacySettingsScreen(
                        settings = settings,
                        onUpdatePrivacy = settingsVm::updatePrivacy,
                        onOpenBlockedUsers = { navController.navigate(BoomRoute.BlockedUsers) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.SecuritySettings> {
                    SecuritySettingsScreen(
                        settings = settings,
                        ownPublicKey = app.cryptoManager.getOrCreateIdentityPublicKeyBase64(),
                        onSetupPin = { navController.navigate(BoomRoute.AppLock(isSetupMode = true)) },
                        onDisableAppLock = settingsVm::disableAppLock,
                        onToggleBiometric = settingsVm::setBiometricEnabled,
                        onOpenBackupSettings = { navController.navigate(BoomRoute.BackupSettings) },
                        onOpenGoogleAccount = { navController.navigate(BoomRoute.GoogleAccount) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.AppLock> { backStack ->
                    val route = backStack.toRoute<BoomRoute.AppLock>()
                    AppLockScreen(
                        isSetupMode = route.isSetupMode,
                        storedPinHash = settings.pinHash,
                        biometricEnabled = settings.biometricEnabled,
                        onVerifyPin = settingsVm::verifyPin,
                        onPinCreated = { pin ->
                            settingsVm.enablePinLock(pin)
                            navController.popBackStack()
                        },
                        onUnlocked = { navController.popBackStack() },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.BackupSettings> {
                    BackupSettingsScreen(
                        settings = settings,
                        wizardState = wizardState,
                        progressState = backupProgress,
                        onOpenGoogleAccount = { navController.navigate(BoomRoute.GoogleAccount) },
                        onOpenRestore = { navController.navigate(BoomRoute.RestoreBackup) },
                        onGenerateRecoveryKey = settingsVm::generateNewRecoveryKey,
                        onCompleteKeySetup = { pass, confirmed ->
                            settingsVm.completeBackupSetup(pass, confirmed) {}
                        },
                        onChangeBackupPassword = settingsVm::changeBackupPassword,
                        onEnableAutoBackup = settingsVm::enableAutoBackup,
                        onDisableAutoBackup = settingsVm::disableAutoBackup,
                        onExportBackupFile = settingsVm::exportEncryptedBackupFile,
                        onDisableBackup = { settingsVm.setBackupEnabled(false) },
                        onManualBackup = settingsVm::performManualBackup,
                        onDeleteCloudBackup = settingsVm::deleteCloudBackup,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.GoogleAccount> {
                    GoogleAccountScreen(
                        linkedEmail = settings.linkedGoogleEmail,
                        wizardState = wizardState,
                        onAuthorizeDrive = settingsVm::authorizeDriveScope,
                        onGoogleAccountLinked = settingsVm::saveLinkedGoogleAccount,
                        onDisconnect = settingsVm::disconnectGoogleAccount,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.RestoreBackup> {
                    RestoreBackupScreen(
                        linkedEmail = settings.linkedGoogleEmail,
                        wizardState = wizardState,
                        progressState = backupProgress,
                        onOpenGoogleAccount = { navController.navigate(BoomRoute.GoogleAccount) },
                        onCheckRemoteBackup = {
                            wizardState.driveAccessToken?.let(settingsVm::checkRemoteBackup)
                        },
                        onRestoreBackup = { secret, isRecovery ->
                            settingsVm.performRestoreBackup(secret, isRecovery) {
                                navController.navigate(BoomRoute.MainChats) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        },
                        onRestoreLocalFile = { uri, secret, isRecovery ->
                            settingsVm.importEncryptedBackupFile(uri, secret, isRecovery) {
                                navController.navigate(BoomRoute.MainChats) {
                                    popUpTo(0) { inclusive = true }
                                }
                            }
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.LanguageSelection> {
                    LanguageSelectionScreen(
                        currentLanguage = settings.language,
                        onSelectLanguage = settingsVm::setLanguage,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.ThemeSettings> {
                    ThemeSettingsScreen(
                        currentTheme = settings.themeMode,
                        onSelectTheme = settingsVm::setTheme,
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.BlockedUsers> {
                    BlockedUsersScreen(
                        blockedContacts = blockedContacts,
                        onUnblock = { ct -> chatVm.setBlocked(ct.contactId, false) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable<BoomRoute.AboutBoom> {
                    val serverTestStatus by settingsVm.serverTestStatus.collectAsStateWithLifecycle()
                    AboutBoomScreen(
                        settings = settings,
                        serverTestStatus = serverTestStatus,
                        onTestServer = settingsVm::testServerConnection,
                        onSaveEndpoints = settingsVm::updateServerEndpoints,
                        onBack = { navController.popBackStack() }
                    )
                }
            }
        }
    }
}
