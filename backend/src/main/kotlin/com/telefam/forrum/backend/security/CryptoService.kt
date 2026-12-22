package com.telefam.forrum.backend.security

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class CryptoService(
    private val hmacPepper: ByteArray,
    private val aesKeyBytes: ByteArray
) {
    private val secureRandom = SecureRandom()
    private val secretKeySpec = SecretKeySpec(aesKeyBytes, "AES")

    fun generateOtpCode(): String {
        val value = secureRandom.nextInt(1_000_000)
        return value.toString().padStart(6, '0')
    }

    fun generateSaltHex(bytes: Int = 16): String {
        val buf = ByteArray(bytes)
        secureRandom.nextBytes(buf)
        return buf.joinToString("") { "%02x".format(it) }
    }

    fun generateOpaqueToken(bytes: Int = 32): String {
        val buf = ByteArray(bytes)
        secureRandom.nextBytes(buf)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf)
    }

    fun hmacSha256Hex(value: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(hmacPepper, "HmacSHA256"))
        return mac.doFinal(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun hashOtpCode(saltHex: String, phoneHash: String, code: String): String {
        return hmacSha256Hex("$saltHex|$phoneHash|$code")
    }

    fun constantTimeEqualsHex(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(StandardCharsets.UTF_8),
            b.toByteArray(StandardCharsets.UTF_8)
        )
    }

    fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(value.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /**
     * Encrypts sensitive PII at rest using AES-256-GCM: [12-byte IV || ciphertext+tag].
     */
    fun encryptAtRest(plaintext: String): ByteArray {
        val iv = ByteArray(12)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKeySpec, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return iv + encrypted
    }

    fun decryptAtRest(payload: ByteArray): String {
        require(payload.size > 12) { "Invalid encrypted payload" }
        val iv = payload.copyOfRange(0, 12)
        val ciphertext = payload.copyOfRange(12, payload.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKeySpec, GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
    }

    fun maskPhone(e164: String): String {
        val cleaned = e164.trim()
        if (cleaned.length <= 6) return "****"
        val prefix = cleaned.take(cleaned.length.coerceAtMost(4))
        val suffix = cleaned.takeLast(3)
        return "$prefix **** $suffix"
    }

    fun maskEmail(email: String): String {
        val parts = email.split("@")
        if (parts.size != 2) return "***"
        val local = parts[0]
        val domain = parts[1]
        val safeLocal = if (local.length <= 2) "${local.firstOrNull() ?: '*'}*" else "${local.take(2)}***"
        return "$safeLocal@$domain"
    }
}
