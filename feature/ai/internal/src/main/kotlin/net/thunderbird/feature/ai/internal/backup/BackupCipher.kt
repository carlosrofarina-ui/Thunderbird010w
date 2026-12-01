package net.thunderbird.feature.ai.internal.backup

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal data class EncryptedBackup(
    val iterations: Int,
    val salt: ByteArray,
    val iv: ByteArray,
    val cipherText: ByteArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncryptedBackup) return false
        return iterations == other.iterations &&
            salt.contentEquals(other.salt) &&
            iv.contentEquals(other.iv) &&
            cipherText.contentEquals(other.cipherText)
    }

    override fun hashCode(): Int {
        var result = iterations
        result = 31 * result + salt.contentHashCode()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + cipherText.contentHashCode()
        return result
    }
}

/**
 * Encrypts the backup payload with a key derived from the user's password. The salt and the IV are random for every
 * export, so the same password never produces the same file.
 */
internal interface BackupCipher {
    fun encrypt(plainText: ByteArray, password: CharArray): EncryptedBackup

    /**
     * @return the plain text, or `null` when the password is wrong or the file was changed after it was written.
     */
    fun decrypt(encrypted: EncryptedBackup, password: CharArray): ByteArray?
}

internal class Pbkdf2AesGcmBackupCipher(
    private val secureRandom: SecureRandom = SecureRandom(),
) : BackupCipher {

    override fun encrypt(plainText: ByteArray, password: CharArray): EncryptedBackup {
        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val key = deriveKey(password, salt, ITERATIONS)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val cipherText = cipher.doFinal(plainText)
        return EncryptedBackup(
            iterations = ITERATIONS,
            salt = salt,
            iv = cipher.iv,
            cipherText = cipherText,
        )
    }

    override fun decrypt(encrypted: EncryptedBackup, password: CharArray): ByteArray? {
        return try {
            val key = deriveKey(password, encrypted.salt, encrypted.iterations)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                key,
                GCMParameterSpec(TAG_LENGTH_BITS, encrypted.iv),
            )
            cipher.doFinal(encrypted.cipherText)
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        return try {
            val derived = SecretKeyFactory.getInstance(KEY_ALGORITHM).generateSecret(spec).encoded
            SecretKeySpec(derived, AES_ALGORITHM)
        } finally {
            spec.clearPassword()
        }
    }

    internal companion object {
        const val ITERATIONS = 210_000
        private const val KEY_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val AES_ALGORITHM = "AES"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_LENGTH_BITS = 256
        private const val TAG_LENGTH_BITS = 128
        private const val SALT_BYTES = 16
    }
}
