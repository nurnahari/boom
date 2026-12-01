package com.example.ui.viewmodel

import android.app.Activity
import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BoomApplication
import com.example.auth.CountryCodes
import com.example.auth.CountryDialCode
import com.example.auth.PhoneVerificationEvent
import com.example.data.local.BoomSettingsSnapshot
import com.example.data.local.entity.LocalProfileEntity
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AuthUiState(
    val selectedCountry: CountryDialCode = CountryCodes.bangladesh,
    val localPhoneInput: String = "",
    val fullPhoneE164: String = "",
    val verificationId: String? = null,
    val resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    val otpCode: String = "",
    val resendSecondsRemaining: Int = 0,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val authenticatedUid: String? = null,
    val needsProfileSetup: Boolean = false
)

class BoomMainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BoomApplication

    val settings: StateFlow<BoomSettingsSnapshot> = app.preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BoomSettingsSnapshot())

    val localProfile: StateFlow<LocalProfileEntity?> = app.repository.profileFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val authUser = app.authRepository.observeAuthUser()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), app.authRepository.currentUser)

    val activeCall = app.webRtcManager.callState
    val transportState = app.transportClient.connectionState

    private val _isAppLocked = MutableStateFlow(false)
    val isAppLocked: StateFlow<Boolean> = _isAppLocked.asStateFlow()

    init {
        viewModelScope.launch {
            val snap = app.preferences.snapshot()
            _isAppLocked.value = snap.appLockEnabled && !snap.pinHash.isNullOrBlank()
        }
    }

    fun unlockApp() {
        _isAppLocked.value = false
    }

    fun lockIfEnabled() {
        viewModelScope.launch {
            val snap = app.preferences.snapshot()
            if (snap.appLockEnabled && !snap.pinHash.isNullOrBlank()) {
                _isAppLocked.value = true
            }
        }
    }

    fun connectTransportIfReady() {
        app.ensureTransportConnected()
    }
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as BoomApplication
    private var countdownJob: Job? = null

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun selectCountry(country: CountryDialCode) {
        _uiState.value = _uiState.value.copy(selectedCountry = country, errorMessage = null)
    }

    fun updatePhoneInput(input: String) {
        val filtered = input.filter { it.isDigit() || it == ' ' || it == '-' }
        _uiState.value = _uiState.value.copy(localPhoneInput = filtered, errorMessage = null)
    }

    fun updateOtpInput(input: String) {
        val digits = input.filter { it.isDigit() }.take(6)
        _uiState.value = _uiState.value.copy(otpCode = digits, errorMessage = null)
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    fun sendOtp(activity: Activity, isResend: Boolean = false, onCodeSent: (String) -> Unit, onAutoVerified: () -> Unit) {
        val state = _uiState.value
        val e164 = if (isResend && state.fullPhoneE164.isNotBlank()) {
            state.fullPhoneE164
        } else {
            CountryCodes.normalizePhoneE164(state.selectedCountry.dialCode, state.localPhoneInput)
        }
        if (!CountryCodes.isValidE164(e164)) {
            _uiState.value = state.copy(errorMessage = "Enter a valid phone number (e.g., 1712345678 for +880).")
            return
        }

        _uiState.value = state.copy(isLoading = true, errorMessage = null, fullPhoneE164 = e164)
        app.authRepository.startPhoneVerification(
            activity = activity,
            phoneE164 = e164,
            resendToken = if (isResend) state.resendToken else null
        ) { event ->
            when (event) {
                is PhoneVerificationEvent.CodeSent -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        verificationId = event.verificationId,
                        resendToken = event.resendToken,
                        errorMessage = null
                    )
                    startCountdown()
                    onCodeSent(e164)
                }
                is PhoneVerificationEvent.AutoVerified -> {
                    viewModelScope.launch {
                        val existing = app.database.profileDao().getProfileOnce()
                        _uiState.value = _uiState.value.copy(
                            isLoading = false,
                            authenticatedUid = event.user.uid,
                            needsProfileSetup = existing == null
                        )
                        onAutoVerified()
                    }
                }
                is PhoneVerificationEvent.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = event.message
                    )
                }
            }
        }
    }

    fun verifyOtp(onVerified: (needsProfileSetup: Boolean, phoneE164: String) -> Unit) {
        val state = _uiState.value
        val verId = state.verificationId
        if (verId.isNullOrBlank()) {
            _uiState.value = state.copy(errorMessage = "Please request an OTP code first.")
            return
        }
        _uiState.value = state.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            val result = app.authRepository.verifyOtpCode(verId, state.otpCode)
            result.fold(
                onSuccess = { user ->
                    val existing = app.database.profileDao().getProfileOnce()
                    val phone = user.phoneNumber ?: state.fullPhoneE164
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        authenticatedUid = user.uid,
                        needsProfileSetup = existing == null
                    )
                    onVerified(existing == null, phone)
                },
                onFailure = { ex ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        errorMessage = ex.message ?: "Verification failed."
                    )
                }
            )
        }
    }

    fun saveInitialProfile(
        phoneE164: String,
        displayName: String,
        about: String,
        avatarUri: Uri?,
        onSaved: () -> Unit
    ) {
        if (displayName.trim().length < 2) {
            _uiState.value = _uiState.value.copy(errorMessage = "Display name must be at least 2 characters.")
            return
        }
        val uid = app.authRepository.currentUser?.uid
        if (uid.isNullOrBlank()) {
            _uiState.value = _uiState.value.copy(errorMessage = "Authentication session expired. Please sign in again.")
            return
        }
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            try {
                app.repository.saveLocalProfile(
                    uid = uid,
                    phoneNumber = phoneE164,
                    displayName = displayName,
                    about = about,
                    avatarUri = avatarUri
                )
                app.ensureTransportConnected()
                _uiState.value = _uiState.value.copy(isLoading = false, needsProfileSetup = false)
                onSaved()
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Failed saving local profile."
                )
            }
        }
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (sec in 60 downTo 0) {
                _uiState.value = _uiState.value.copy(resendSecondsRemaining = sec)
                if (sec > 0) delay(1000L)
            }
        }
    }
}
