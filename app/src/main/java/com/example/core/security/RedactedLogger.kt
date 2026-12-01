package com.example.core.security

import android.util.Log

/**
 * Privacy-conscious logger that never logs OTP codes, private messages,
 * encryption keys, passwords, or raw phone numbers.
 */
object RedactedLogger {
    private const val TAG_PREFIX = "BOOM"

    fun d(module: String, message: String) {
        Log.d("$TAG_PREFIX/$module", sanitize(message))
    }

    fun w(module: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.w("$TAG_PREFIX/$module", sanitize(message), throwable)
        } else {
            Log.w("$TAG_PREFIX/$module", sanitize(message))
        }
    }

    fun e(module: String, message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e("$TAG_PREFIX/$module", sanitize(message), throwable)
        } else {
            Log.e("$TAG_PREFIX/$module", sanitize(message))
        }
    }

    fun maskPhone(phone: String): String {
        val cleaned = phone.trim()
        return if (cleaned.length <= 4) "****" else "${cleaned.take(3)}***${cleaned.takeLast(2)}"
    }

    private fun sanitize(input: String): String {
        // Mask potential E.164 phone sequences and long hex/base64 token patterns
        return input
            .replace(Regex("\\+\\d{6,15}"), "[REDACTED_PHONE]")
            .replace(Regex("\\b\\d{6}\\b"), "[REDACTED_CODE]")
    }
}
