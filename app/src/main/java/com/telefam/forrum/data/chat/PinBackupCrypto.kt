package com.telefam.forrum.data.chat

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Zero-knowledge PIN backup crypto: PBKDF2-HMAC-SHA256 (210k iterations) + AES-256-GCM.
 * Works identically on Android (with core library desugaring) and pure JVM unit tests.
 */
object PinBackupCrypto {
    const val DEFAULT_ITERATIONS = 210_000
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val KEY_BITS = 256
    private const val GCM_TAG_BITS = 128

    private val secureRandom = SecureRandom()

    data class EncryptedBackupBlob(
        val saltB64: String,
        val iterations: Int,
        val nonceB64: String,
        val ciphertextB64: String
    )

    fun isValidPin(pin: String): Boolean =
        pin.length in 6..12 && pin.all { it.isDigit() }

    fun encrypt(pin: String, plaintext: ByteArray, iterations: Int = DEFAULT_ITERATIONS): EncryptedBackupBlob {
        require(isValidPin(pin)) { "PIN must be 6 to 12 digits." }
        val safeIterations = iterations.coerceIn(100_000, 600_000)
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val nonce = ByteArray(NONCE_BYTES).also { secureRandom.nextBytes(it) }
        val key = deriveKey(pin, salt, safeIterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
            val ciphertext = cipher.doFinal(plaintext)
            return EncryptedBackupBlob(
                saltB64 = Base64.getEncoder().encodeToString(salt),
                iterations = safeIterations,
                nonceB64 = Base64.getEncoder().encodeToString(nonce),
                ciphertextB64 = Base64.getEncoder().encodeToString(ciphertext)
            )
        } finally {
            key.fill(0)
        }
    }

    fun decrypt(pin: String, blob: EncryptedBackupBlob): Result<ByteArray> = runCatching {
        require(isValidPin(pin)) { "PIN must be 6 to 12 digits." }
        val salt = Base64.getDecoder().decode(blob.saltB64)
        val nonce = Base64.getDecoder().decode(blob.nonceB64)
        val ciphertext = Base64.getDecoder().decode(blob.ciphertextB64)
        val key = deriveKey(pin, salt, blob.iterations.coerceIn(100_000, 600_000))
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
            cipher.doFinal(ciphertext)
        } finally {
            key.fill(0)
        }
    }

    private fun deriveKey(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val chars = pin.toCharArray()
        val spec = PBEKeySpec(chars, salt, iterations, KEY_BITS)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return factory.generateSecret(spec).encoded
        } finally {
            chars.fill('\u0000')
            spec.clearPassword()
        }
    }
}
