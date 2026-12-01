package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Manages Android Keystore hardware/OS-backed AES-256-GCM master key wrapping,
 * SQLCipher database passphrase protection, and PBKDF2 + AES-256-GCM cryptography.
 */
object KeystoreManager {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val MASTER_ALIAS = "boom_master_aes_gcm_key_v1"
    private const val VAULT_KEY_FILENAME = "boom_sqlcipher_vault.key"
    private const val AUTO_BACKUP_DEK_FILENAME = "boom_auto_backup.dek"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    const val PBKDF2_ITERATIONS = 310_000

    private val secureRandom = SecureRandom()

    @Synchronized
    fun getOrCreateSqlCipherPassphrase(context: Context): ByteArray {
        val keyFile = File(context.filesDir, VAULT_KEY_FILENAME)
        if (keyFile.exists()) {
            val wrapped = keyFile.readBytes()
            return decryptWithKeystore(wrapped)
        }
        val rawPassphrase = ByteArray(32).apply { secureRandom.nextBytes(this) }
        val wrapped = encryptWithKeystore(rawPassphrase)
        keyFile.writeBytes(wrapped)
        return rawPassphrase
    }

    fun destroySqlCipherKey(context: Context) {
        val keyFile = File(context.filesDir, VAULT_KEY_FILENAME)
        if (keyFile.exists()) {
            keyFile.writeBytes(ByteArray(keyFile.length().toInt().coerceAtLeast(32)))
            keyFile.delete()
        }
        clearAutoBackupDek(context)
    }

    /**
     * Stores an Android Keystore AES-256-GCM wrapped copy of the user's backup DEK
     * on-device only so WorkManager scheduled backups can run unattended without ever
     * storing the user's Backup Password on disk.
     */
    @Synchronized
    fun wrapAutoBackupDek(context: Context, dek: ByteArray) {
        val file = File(context.filesDir, AUTO_BACKUP_DEK_FILENAME)
        file.writeBytes(encryptWithKeystore(dek))
    }

    @Synchronized
    fun unwrapAutoBackupDek(context: Context): ByteArray? {
        val file = File(context.filesDir, AUTO_BACKUP_DEK_FILENAME)
        if (!file.exists()) return null
        return try {
            decryptWithKeystore(file.readBytes())
        } catch (_: Exception) {
            null
        }
    }

    fun hasAutoBackupDek(context: Context): Boolean =
        File(context.filesDir, AUTO_BACKUP_DEK_FILENAME).exists()

    @Synchronized
    fun clearAutoBackupDek(context: Context) {
        val file = File(context.filesDir, AUTO_BACKUP_DEK_FILENAME)
        if (file.exists()) {
            file.writeBytes(ByteArray(file.length().toInt().coerceAtLeast(32)))
            file.delete()
        }
    }

    fun encryptWithKeystore(plaintext: ByteArray): ByteArray {
        val secretKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + ciphertext.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(ciphertext, 0, this, 1 + iv.size, ciphertext.size)
        }
    }

    fun decryptWithKeystore(blob: ByteArray): ByteArray {
        require(blob.size > 1 + GCM_IV_BYTES) { "Invalid wrapped key blob" }
        val ivLen = blob[0].toInt() and 0xFF
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val ciphertext = blob.copyOfRange(1 + ivLen, blob.size)
        val secretKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    fun encryptAesGcm(keyBytes: ByteArray, plaintext: ByteArray, aad: ByteArray? = null): ByteArray {
        val iv = ByteArray(GCM_IV_BYTES).apply { secureRandom.nextBytes(this) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(GCM_IV_BYTES + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, GCM_IV_BYTES)
            System.arraycopy(ciphertext, 0, this, GCM_IV_BYTES, ciphertext.size)
        }
    }

    fun decryptAesGcm(keyBytes: ByteArray, ivAndCiphertext: ByteArray, aad: ByteArray? = null): ByteArray {
        require(ivAndCiphertext.size > GCM_IV_BYTES) { "Invalid AES-GCM payload" }
        val iv = ivAndCiphertext.copyOfRange(0, GCM_IV_BYTES)
        val ciphertext = ivAndCiphertext.copyOfRange(GCM_IV_BYTES, ivAndCiphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val keySpec = SecretKeySpec(keyBytes, "AES")
        cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    fun deriveKeyPbkdf2(secretChars: CharArray, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(secretChars, salt, iterations, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return try {
            factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun generateRandomBytes(length: Int): ByteArray = ByteArray(length).apply {
        secureRandom.nextBytes(this)
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256Base64(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(MASTER_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            MASTER_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGen.init(spec)
        return keyGen.generateKey()
    }
}
