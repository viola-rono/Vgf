package com.telefam.forrum.backend.contacts

import com.telefam.forrum.backend.profile.ImageValidationService
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class SignedAvatarUrl(
    val url: String,
    val expiresAtEpochSec: Long
)

/**
 * Issues and verifies short-lived HMAC-SHA256 signed avatar URLs so avatar assets
 * cannot be enumerated or scraped without an unexpired server signature.
 */
class AvatarUrlSigner(
    signingKeyBytes: ByteArray,
    private val defaultTtlSeconds: Long = DEFAULT_TTL_SECONDS
) {
    private val hmacKeySpec = SecretKeySpec(signingKeyBytes, "HmacSHA256")
    private val urlEncoder = Base64.getUrlEncoder().withoutPadding()
    private val urlDecoder = Base64.getUrlDecoder()

    fun signAvatarUrl(
        publicBaseUrl: String,
        avatarKey: String,
        nowEpochSec: Long = Instant.now().epochSecond,
        ttlSeconds: Long = defaultTtlSeconds
    ): SignedAvatarUrl? {
        if (!ImageValidationService.AVATAR_KEY_REGEX.matches(avatarKey)) return null
        val boundedTtl = ttlSeconds.coerceIn(60L, MAX_TTL_SECONDS)
        val expiresAt = nowEpochSec + boundedTtl
        val signature = computeSignatureBase64Url(avatarKey, expiresAt)
        val normalizedBase = publicBaseUrl.trimEnd('/')
        return SignedAvatarUrl(
            url = "$normalizedBase/v1/profile/avatar/$avatarKey?exp=$expiresAt&sig=$signature",
            expiresAtEpochSec = expiresAt
        )
    }

    fun verifySignature(
        avatarKey: String,
        expParam: String?,
        sigParam: String?,
        nowEpochSec: Long = Instant.now().epochSecond
    ): Boolean {
        if (!ImageValidationService.AVATAR_KEY_REGEX.matches(avatarKey)) return false
        val expiresAt = expParam?.trim()?.toLongOrNull() ?: return false
        if (expiresAt < nowEpochSec) return false
        if (expiresAt - nowEpochSec > MAX_TTL_SECONDS + 60L) return false

        val providedSig = sigParam?.trim().orEmpty()
        if (providedSig.length !in 40..64) return false

        val providedBytes = runCatching { urlDecoder.decode(providedSig) }.getOrNull() ?: return false
        val expectedBytes = computeSignatureBytes(avatarKey, expiresAt)
        return MessageDigest.isEqual(expectedBytes, providedBytes)
    }

    fun signBackgroundUrl(
        publicBaseUrl: String,
        imageKey: String,
        nowEpochSec: Long = Instant.now().epochSecond,
        ttlSeconds: Long = defaultTtlSeconds
    ): SignedAvatarUrl? {
        if (!ImageValidationService.AVATAR_KEY_REGEX.matches(imageKey)) return null
        val boundedTtl = ttlSeconds.coerceIn(60L, MAX_TTL_SECONDS)
        val expiresAt = nowEpochSec + boundedTtl
        val signature = urlEncoder.encodeToString(
            computeDomainSignatureBytes("telefam-bg-v1", imageKey, expiresAt)
        )
        val normalizedBase = publicBaseUrl.trimEnd('/')
        return SignedAvatarUrl(
            url = "$normalizedBase/v1/profile/backgrounds/$imageKey?exp=$expiresAt&sig=$signature",
            expiresAtEpochSec = expiresAt
        )
    }

    fun verifyBackgroundSignature(
        imageKey: String,
        expParam: String?,
        sigParam: String?,
        nowEpochSec: Long = Instant.now().epochSecond
    ): Boolean {
        return verifyDomainSignature("telefam-bg-v1", imageKey, expParam, sigParam, nowEpochSec)
    }

    private fun verifyDomainSignature(
        domain: String,
        imageKey: String,
        expParam: String?,
        sigParam: String?,
        nowEpochSec: Long
    ): Boolean {
        if (!ImageValidationService.AVATAR_KEY_REGEX.matches(imageKey)) return false
        val expiresAt = expParam?.trim()?.toLongOrNull() ?: return false
        if (expiresAt < nowEpochSec) return false
        if (expiresAt - nowEpochSec > MAX_TTL_SECONDS + 60L) return false

        val providedSig = sigParam?.trim().orEmpty()
        if (providedSig.length !in 40..64) return false

        val providedBytes = runCatching { urlDecoder.decode(providedSig) }.getOrNull() ?: return false
        val expectedBytes = computeDomainSignatureBytes(domain, imageKey, expiresAt)
        return MessageDigest.isEqual(expectedBytes, providedBytes)
    }

    private fun computeSignatureBase64Url(avatarKey: String, expiresAtEpochSec: Long): String {
        return urlEncoder.encodeToString(computeSignatureBytes(avatarKey, expiresAtEpochSec))
    }

    private fun computeSignatureBytes(avatarKey: String, expiresAtEpochSec: Long): ByteArray {
        return computeDomainSignatureBytes("telefam-avatar-v1", avatarKey, expiresAtEpochSec)
    }

    private fun computeDomainSignatureBytes(
        domain: String,
        key: String,
        expiresAtEpochSec: Long
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(hmacKeySpec)
        val payload = "$domain|$key|$expiresAtEpochSec"
        return mac.doFinal(payload.toByteArray(StandardCharsets.UTF_8))
    }

    companion object {
        const val DEFAULT_TTL_SECONDS = 900L // 15 minutes
        const val MAX_TTL_SECONDS = 3600L // 1 hour hard cap

        /**
         * Derives a domain-separated signing key from the server's HMAC pepper when
         * a dedicated AVATAR_SIGNING_SECRET is not explicitly configured.
         */
        fun deriveFallbackKey(hmacPepper: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(hmacPepper, "HmacSHA256"))
            return mac.doFinal("telefam:avatar-url-signing:v1".toByteArray(StandardCharsets.UTF_8))
        }
    }
}
