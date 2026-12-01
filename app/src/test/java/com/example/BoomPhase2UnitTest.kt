package com.example

import com.example.backup.EncryptedBackupEnvelope
import com.example.calls.GroupCallReducer
import com.example.calls.RemoteParticipantMedia
import com.example.core.security.KeystoreManager
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.Base64

class BoomPhase2UnitTest {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun groupCallReducer_enforcesSixParticipantCapAndStateTransitions() {
        var peers = emptyList<RemoteParticipantMedia>()

        // Add up to 5 remote peers (6 total including local caller)
        for (i in 1..6) {
            peers = GroupCallReducer.addOrUpdateParticipant(
                current = peers,
                uid = "peer_$i",
                displayName = "Member $i",
                isConnected = i <= 2,
                hasVideo = i % 2 == 0
            )
        }

        // 6th remote peer must be capped so mesh stays <= 5 remote + 1 local = 6
        assertEquals(GroupCallReducer.MAX_REMOTE_MESH_PEERS, peers.size)
        assertFalse(peers.any { it.uid == "peer_6" })

        // Updating existing participant preserves size and toggles connection/video state
        peers = GroupCallReducer.addOrUpdateParticipant(
            current = peers,
            uid = "peer_3",
            displayName = "",
            isConnected = true,
            hasVideo = true
        )
        assertEquals(GroupCallReducer.MAX_REMOTE_MESH_PEERS, peers.size)
        val updated = peers.first { it.uid == "peer_3" }
        assertTrue(updated.isConnected)
        assertTrue(updated.hasVideo)
        assertEquals("Member 3", updated.displayName)

        // Removing participant leaves remaining active mesh intact
        peers = GroupCallReducer.removeParticipant(peers, "peer_2")
        assertEquals(GroupCallReducer.MAX_REMOTE_MESH_PEERS - 1, peers.size)
        assertFalse(peers.any { it.uid == "peer_2" })
    }

    @Test
    fun encryptedBackupEnvelope_supportsPasswordAndRecoveryKeyRoundTrip_andRejectsTamper() {
        val salt = KeystoreManager.generateRandomBytes(16)
        val dek = KeystoreManager.generateRandomBytes(32)
        val password = "BoomZeroKnowledge#2026"
        val recoveryKey = "BOOM-ABCDEF-123456-987654"

        // Derive dual KEKs with lower test iteration count so JVM test completes quickly while using identical PBKDF2 primitive
        val testIterations = 10_000
        val passwordKek = KeystoreManager.deriveKeyPbkdf2(password.toCharArray(), salt, testIterations)
        val recoveryKek = KeystoreManager.deriveKeyPbkdf2(recoveryKey.toCharArray(), salt, testIterations)

        val wrappedByPassword = KeystoreManager.encryptAesGcm(passwordKek, dek)
        val wrappedByRecovery = KeystoreManager.encryptAesGcm(recoveryKek, dek)

        val plaintextJson = """{"messages":[{"id":"m1","text":"Private BOOM vault"}]}"""
        val plaintextBytes = plaintextJson.toByteArray(Charsets.UTF_8)
        val sha256B64 = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(plaintextBytes)
        )
        val ciphertext = KeystoreManager.encryptAesGcm(dek, plaintextBytes)

        val envelope = EncryptedBackupEnvelope(
            iterations = testIterations,
            saltBase64 = Base64.getEncoder().encodeToString(salt),
            wrappedDekByPasswordBase64 = Base64.getEncoder().encodeToString(wrappedByPassword),
            wrappedDekByRecoveryBase64 = Base64.getEncoder().encodeToString(wrappedByRecovery),
            payloadSha256 = sha256B64,
            ciphertextBase64 = Base64.getEncoder().encodeToString(ciphertext),
            createdAt = 1_770_000_000_000L
        )

        val serialized = json.encodeToString(envelope)
        val parsed = json.decodeFromString<EncryptedBackupEnvelope>(serialized)

        // 1. Restore via Backup Password
        val parsedSalt = Base64.getDecoder().decode(parsed.saltBase64)
        val restoredDekFromPass = KeystoreManager.decryptAesGcm(
            KeystoreManager.deriveKeyPbkdf2(password.toCharArray(), parsedSalt, parsed.iterations),
            Base64.getDecoder().decode(parsed.wrappedDekByPasswordBase64)
        )
        assertArrayEquals(dek, restoredDekFromPass)

        // 2. Restore via Recovery Key independently
        val restoredDekFromRecovery = KeystoreManager.decryptAesGcm(
            KeystoreManager.deriveKeyPbkdf2(recoveryKey.toCharArray(), parsedSalt, parsed.iterations),
            Base64.getDecoder().decode(parsed.wrappedDekByRecoveryBase64)
        )
        assertArrayEquals(dek, restoredDekFromRecovery)

        val decryptedBytes = KeystoreManager.decryptAesGcm(
            restoredDekFromRecovery,
            Base64.getDecoder().decode(parsed.ciphertextBase64)
        )
        assertEquals(plaintextJson, decryptedBytes.toString(Charsets.UTF_8))
        val actualDigest = Base64.getEncoder().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(decryptedBytes)
        )
        assertEquals(parsed.payloadSha256, actualDigest)

        // 3. Wrong password must fail AES-GCM tag authentication
        val wrongKek = KeystoreManager.deriveKeyPbkdf2("WrongPassword123".toCharArray(), parsedSalt, parsed.iterations)
        var wrongPasswordRejected = false
        try {
            KeystoreManager.decryptAesGcm(wrongKek, Base64.getDecoder().decode(parsed.wrappedDekByPasswordBase64))
        } catch (_: Exception) {
            wrongPasswordRejected = true
        }
        assertTrue(wrongPasswordRejected)

        // 4. Tampered ciphertext must fail AES-GCM verification
        val tamperedCipher = Base64.getDecoder().decode(parsed.ciphertextBase64)
        tamperedCipher[tamperedCipher.lastIndex] = (tamperedCipher.last().toInt() xor 0xFF).toByte()
        var tamperRejected = false
        try {
            KeystoreManager.decryptAesGcm(restoredDekFromPass, tamperedCipher)
        } catch (_: Exception) {
            tamperRejected = true
        }
        assertTrue(tamperRejected)
    }
}
