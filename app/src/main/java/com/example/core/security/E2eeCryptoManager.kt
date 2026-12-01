package com.example.core.security

import android.content.Context
import android.util.Base64
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * End-to-End Encryption manager using NIST P-256 ECDH key exchange,
 * HKDF-SHA256 session key derivation, and AES-256-GCM authenticated message encryption.
 */
class E2eeCryptoManager(private val context: Context) {

    companion object {
        private const val PRIV_KEY_FILE = "boom_e2ee_priv.enc"
        private const val PUB_KEY_FILE = "boom_e2ee_pub.b64"
        private const val HKDF_INFO = "BOOM-E2EE-MSG-V1"
    }

    @Synchronized
    fun getOrCreateIdentityPublicKeyBase64(): String {
        val pubFile = File(context.filesDir, PUB_KEY_FILE)
        val privFile = File(context.filesDir, PRIV_KEY_FILE)
        if (pubFile.exists() && privFile.exists()) {
            return pubFile.readText()
        }

        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val pair = kpg.generateKeyPair()

        val pubB64 = Base64.encodeToString(pair.public.encoded, Base64.NO_WRAP)
        val wrappedPriv = KeystoreManager.encryptWithKeystore(pair.private.encoded)

        pubFile.writeText(pubB64)
        privFile.writeBytes(wrappedPriv)
        return pubB64
    }

    fun getSafetyNumberFingerprint(peerPublicKeyBase64: String?): String {
        val ownPub = getOrCreateIdentityPublicKeyBase64()
        val combined = listOfNotNull(ownPub, peerPublicKeyBase64).sorted().joinToString("|")
        val hash = MessageDigest.getInstance("SHA-256").digest(combined.toByteArray(Charsets.UTF_8))
        return hash.take(24).chunked(2).joinToString(" ") { pair ->
            val num = ((pair[0].toInt() and 0xFF) shl 8) or (pair.getOrElse(1) { 0 }.toInt() and 0xFF)
            "%05d".format(num % 100_000)
        }
    }

    fun encryptForPeer(peerPublicKeyBase64: String, plaintextUtf8: String): String {
        val sharedAesKey = deriveSharedAesKey(peerPublicKeyBase64)
        val encrypted = KeystoreManager.encryptAesGcm(
            keyBytes = sharedAesKey,
            plaintext = plaintextUtf8.toByteArray(Charsets.UTF_8),
            aad = HKDF_INFO.toByteArray(Charsets.UTF_8)
        )
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun decryptFromPeer(peerPublicKeyBase64: String, ciphertextBase64: String): String {
        val sharedAesKey = deriveSharedAesKey(peerPublicKeyBase64)
        val payload = Base64.decode(ciphertextBase64, Base64.NO_WRAP)
        val plainBytes = KeystoreManager.decryptAesGcm(
            keyBytes = sharedAesKey,
            ivAndCiphertext = payload,
            aad = HKDF_INFO.toByteArray(Charsets.UTF_8)
        )
        return plainBytes.toString(Charsets.UTF_8)
    }

    fun clearKeys() {
        File(context.filesDir, PRIV_KEY_FILE).delete()
        File(context.filesDir, PUB_KEY_FILE).delete()
    }

    private fun deriveSharedAesKey(peerPublicKeyBase64: String): ByteArray {
        val privKey = loadPrivateKey()
        val peerPubBytes = Base64.decode(peerPublicKeyBase64, Base64.NO_WRAP)
        val peerPub: PublicKey = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(peerPubBytes))

        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(privKey)
        agreement.doPhase(peerPub, true)
        val rawSecret = agreement.generateSecret()

        // HKDF-Extract + Expand (SHA-256) to 32-byte AES-256 key
        val macExtract = Mac.getInstance("HmacSHA256")
        macExtract.init(SecretKeySpec(ByteArray(32), "HmacSHA256"))
        val prk = macExtract.doFinal(rawSecret)

        val macExpand = Mac.getInstance("HmacSHA256")
        macExpand.init(SecretKeySpec(prk, "HmacSHA256"))
        macExpand.update(HKDF_INFO.toByteArray(Charsets.UTF_8))
        macExpand.update(0x01.toByte())
        return macExpand.doFinal().copyOf(32)
    }

    private fun loadPrivateKey(): PrivateKey {
        getOrCreateIdentityPublicKeyBase64()
        val wrapped = File(context.filesDir, PRIV_KEY_FILE).readBytes()
        val pkcs8 = KeystoreManager.decryptWithKeystore(wrapped)
        return KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(pkcs8))
    }
}
