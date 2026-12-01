package com.example.ui.navigation

import kotlinx.serialization.Serializable

sealed interface BoomRoute {
    @Serializable data object Splash : BoomRoute
    @Serializable data object Welcome : BoomRoute
    @Serializable data object PhoneAuth : BoomRoute
    @Serializable data class OtpVerification(val phoneE164: String) : BoomRoute
    @Serializable data class ProfileSetup(val phoneE164: String) : BoomRoute

    // Main 4 Bottom Navigation Tabs
    @Serializable data object MainChats : BoomRoute
    @Serializable data object CallHistory : BoomRoute
    @Serializable data object Contacts : BoomRoute
    @Serializable data object Settings : BoomRoute

    // Messaging & Groups
    @Serializable data class IndividualChat(val conversationId: String) : BoomRoute
    @Serializable data class GroupChat(val conversationId: String) : BoomRoute
    @Serializable data object CreateGroup : BoomRoute
    @Serializable data class GroupInfo(val conversationId: String) : BoomRoute
    @Serializable data object ArchivedChats : BoomRoute

    // Calling
    @Serializable data class AudioCall(val callId: String) : BoomRoute
    @Serializable data class VideoCall(val callId: String) : BoomRoute
    @Serializable data class IncomingCall(val callId: String) : BoomRoute
    @Serializable data class OutgoingCall(val callId: String) : BoomRoute

    // Profile, Contacts, Search & Media
    @Serializable data object UserProfile : BoomRoute
    @Serializable data class ContactProfile(val contactId: String) : BoomRoute
    @Serializable data object Search : BoomRoute
    @Serializable data class MediaGallery(val conversationId: String? = null) : BoomRoute

    // Settings, Privacy, Security & Backup
    @Serializable data object PrivacySettings : BoomRoute
    @Serializable data object SecuritySettings : BoomRoute
    @Serializable data object BackupSettings : BoomRoute
    @Serializable data object GoogleAccount : BoomRoute
    @Serializable data object RestoreBackup : BoomRoute
    @Serializable data object LanguageSelection : BoomRoute
    @Serializable data object ThemeSettings : BoomRoute
    @Serializable data object BlockedUsers : BoomRoute
    @Serializable data class AppLock(val isSetupMode: Boolean = false) : BoomRoute
    @Serializable data object AboutBoom : BoomRoute
}
