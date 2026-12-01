package com.example

import com.example.auth.CountryCodes
import com.example.core.security.AppLockManager
import com.example.core.security.KeystoreManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoomSecurityAndAuthUnitTest {

    @Test
    fun bangladeshPhoneNormalization_stripsLeadingZero() {
        val normalized = CountryCodes.normalizePhoneE164("+880", "01712 345678")
        assertEquals("+8801712345678", normalized)
        assertTrue(CountryCodes.isValidE164(normalized))
    }

    @Test
    fun invalidPhone_failsValidation() {
        assertFalse(CountryCodes.isValidE164("+880123"))
        assertFalse(CountryCodes.isValidE164("01712345678"))
    }

    @Test
    fun pinHashing_verifiesMatchingAndRejectsWrongPin() {
        val hash = AppLockManager.hashPin("482910")
        assertTrue(AppLockManager.verifyPin("482910", hash))
        assertFalse(AppLockManager.verifyPin("000000", hash))
    }

    @Test
    fun aesGcmRoundTrip_encryptsAndDecryptsAndDetectsTampering() {
        val salt = KeystoreManager.generateRandomBytes(16)
        val key = KeystoreManager.deriveKeyPbkdf2("StrongBackupPass123!".toCharArray(), salt, iterations = 10_000)
        val plaintext = "BOOM encrypted backup payload".toByteArray(Charsets.UTF_8)

        val encrypted = KeystoreManager.encryptAesGcm(key, plaintext)
        val decrypted = KeystoreManager.decryptAesGcm(key, encrypted)
        assertArrayEquals(plaintext, decrypted)

        // Flip a byte in ciphertext to verify GCM tag rejection
        encrypted[encrypted.size - 1] = (encrypted[encrypted.size - 1].toInt() xor 0xFF).toByte()
        var failed = false
        try {
            KeystoreManager.decryptAesGcm(key, encrypted)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("Tampered GCM ciphertext must throw AEADBadTagException", failed)
    }
}
