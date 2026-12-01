package com.example.auth

import android.app.Activity
import com.example.core.security.RedactedLogger
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

data class CountryDialCode(
    val isoCode: String,
    val name: String,
    val dialCode: String,
    val flagEmoji: String
)

object CountryCodes {
    val bangladesh = CountryDialCode("BD", "Bangladesh", "+880", "🇧🇩")

    val all: List<CountryDialCode> = listOf(
        bangladesh,
        CountryDialCode("IN", "India", "+91", "🇮🇳"),
        CountryDialCode("PK", "Pakistan", "+92", "🇵🇰"),
        CountryDialCode("SA", "Saudi Arabia", "+966", "🇸🇦"),
        CountryDialCode("AE", "United Arab Emirates", "+971", "🇦🇪"),
        CountryDialCode("MY", "Malaysia", "+60", "🇲🇾"),
        CountryDialCode("SG", "Singapore", "+65", "🇸🇬"),
        CountryDialCode("GB", "United Kingdom", "+44", "🇬🇧"),
        CountryDialCode("US", "United States", "+1", "🇺🇸"),
        CountryDialCode("CA", "Canada", "+1", "🇨🇦"),
        CountryDialCode("AU", "Australia", "+61", "🇦🇺"),
        CountryDialCode("DE", "Germany", "+49", "🇩🇪"),
        CountryDialCode("FR", "France", "+33", "🇫🇷"),
        CountryDialCode("IT", "Italy", "+39", "🇮🇹"),
        CountryDialCode("JP", "Japan", "+81", "🇯🇵"),
        CountryDialCode("KR", "South Korea", "+82", "🇰🇷"),
        CountryDialCode("QA", "Qatar", "+974", "🇶🇦"),
        CountryDialCode("KW", "Kuwait", "+965", "🇰🇼"),
        CountryDialCode("OM", "Oman", "+968", "🇴🇲"),
        CountryDialCode("NP", "Nepal", "+977", "🇳🇵")
    )

    fun normalizePhoneE164(dialCode: String, rawLocalNumber: String): String {
        val digitsOnly = rawLocalNumber.filter { it.isDigit() }
        val trimmedZero = if (dialCode == "+880" && digitsOnly.startsWith("0")) {
            digitsOnly.drop(1)
        } else if (digitsOnly.startsWith("0") && digitsOnly.length > 8) {
            digitsOnly.drop(1)
        } else {
            digitsOnly
        }
        return "$dialCode$trimmedZero"
    }

    fun isValidE164(e164: String): Boolean {
        return Regex("^\\+[1-9]\\d{7,14}$").matches(e164)
    }
}

sealed class PhoneVerificationEvent {
    data class CodeSent(
        val verificationId: String,
        val resendToken: PhoneAuthProvider.ForceResendingToken
    ) : PhoneVerificationEvent()

    data class AutoVerified(val user: FirebaseUser) : PhoneVerificationEvent()
    data class Error(val message: String, val isRateLimited: Boolean = false) : PhoneVerificationEvent()
}

/**
 * Handles Firebase Phone Authentication exclusively for identity & session management.
 * No user profiles, contacts, or messages are ever written to Firebase databases.
 */
class PhoneAuthRepository {
    private val auth get() = Firebase.auth

    val currentUser: FirebaseUser? get() = auth.currentUser

    fun observeAuthUser(): Flow<FirebaseUser?> = callbackFlow {
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        trySend(auth.currentUser)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun getFreshIdToken(forceRefresh: Boolean = false): String? {
        val user = auth.currentUser ?: return null
        return try {
            user.getIdToken(forceRefresh).await().token
        } catch (e: Exception) {
            RedactedLogger.w("PhoneAuth", "Unable to fetch Firebase ID token")
            null
        }
    }

    fun startPhoneVerification(
        activity: Activity,
        phoneE164: String,
        resendToken: PhoneAuthProvider.ForceResendingToken? = null,
        onEvent: (PhoneVerificationEvent) -> Unit
    ) {
        if (!CountryCodes.isValidE164(phoneE164)) {
            onEvent(PhoneVerificationEvent.Error("Please enter a valid mobile number."))
            return
        }

        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                auth.signInWithCredential(credential)
                    .addOnSuccessListener { result ->
                        val user = result.user
                        if (user != null) {
                            onEvent(PhoneVerificationEvent.AutoVerified(user))
                        } else {
                            onEvent(PhoneVerificationEvent.Error("Authentication completed without user session."))
                        }
                    }
                    .addOnFailureListener { ex ->
                        onEvent(PhoneVerificationEvent.Error(mapFirebaseError(ex)))
                    }
            }

            override fun onVerificationFailed(ex: FirebaseException) {
                RedactedLogger.w("PhoneAuth", "Phone verification failed: ${ex::class.simpleName}")
                val rateLimited = ex is FirebaseTooManyRequestsException
                onEvent(PhoneVerificationEvent.Error(mapFirebaseError(ex), isRateLimited = rateLimited))
            }

            override fun onCodeSent(
                verificationId: String,
                token: PhoneAuthProvider.ForceResendingToken
            ) {
                RedactedLogger.d("PhoneAuth", "OTP sent to ${RedactedLogger.maskPhone(phoneE164)}")
                onEvent(PhoneVerificationEvent.CodeSent(verificationId, token))
            }
        }

        val builder = PhoneAuthOptions.newBuilder(auth)
            .setPhoneNumber(phoneE164)
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)

        if (resendToken != null) {
            builder.setForceResendingToken(resendToken)
        }

        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    }

    suspend fun verifyOtpCode(verificationId: String, otpCode: String): Result<FirebaseUser> {
        val cleaned = otpCode.filter { it.isDigit() }
        if (cleaned.length != 6) {
            return Result.failure(IllegalArgumentException("Enter the 6-digit verification code."))
        }
        return try {
            val credential = PhoneAuthProvider.getCredential(verificationId, cleaned)
            val result = auth.signInWithCredential(credential).await()
            val user = result.user
                ?: return Result.failure(IllegalStateException("Sign-in succeeded without user profile."))
            Result.success(user)
        } catch (e: Exception) {
            RedactedLogger.w("PhoneAuth", "OTP verification failed: ${e::class.simpleName}")
            Result.failure(IllegalStateException(mapFirebaseError(e)))
        }
    }

    fun signOut() {
        auth.signOut()
    }

    suspend fun deleteAuthAccount(): Result<Unit> {
        val user = auth.currentUser
            ?: return Result.failure(IllegalStateException("No active Firebase session."))
        return try {
            user.delete().await()
            Result.success(Unit)
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            Result.failure(
                IllegalStateException("For security, please sign out and re-verify your phone number before deleting your account.")
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapFirebaseError(e)))
        }
    }

    private fun mapFirebaseError(ex: Exception): String = when (ex) {
        is FirebaseNetworkException -> "Network error. Check your internet connection and try again."
        is FirebaseTooManyRequestsException -> "Too many OTP requests. Please wait a few minutes before retrying."
        is FirebaseAuthInvalidCredentialsException -> "Invalid phone number or verification code."
        else -> ex.localizedMessage ?: "Authentication failed. Ensure Phone Auth is enabled in Firebase Console."
    }
}
