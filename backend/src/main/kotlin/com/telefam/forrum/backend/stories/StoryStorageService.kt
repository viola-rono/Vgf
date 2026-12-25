package com.telefam.forrum.backend.stories

import com.telefam.forrum.backend.security.ServerConfig
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class PresignedUploadTarget(
    val storageKey: String,
    val uploadUrl: String,
    val method: String,
    val mode: String, // "S3_PRESIGNED" or "LOCAL_FALLBACK"
    val expiresAtEpochSec: Long
)

data class SignedStoryMediaUrl(
    val url: String,
    val expiresAtEpochSec: Long
)

/**
 * Dual-mode Story media storage:
 * 1. S3 / Cloudflare R2 AWS SigV4 presigned PUT & GET URLs (direct upload, keeps originals safe).
 * 2. Safe local filesystem fallback when S3/R2 env credentials are absent, served only via
 *    short-lived HMAC-signed URLs verified against ownership/audience rules.
 */
class StoryStorageService(
    private val config: ServerConfig
) {
    private val localRoot: Path = File(config.storyStorageDir).toPath().toAbsolutePath().normalize()
    private val keySignerBytes: ByteArray = hmacSha256(config.avatarSigningKey, "telefam-story-media-v1".toByteArray(StandardCharsets.UTF_8))

    val isS3Enabled: Boolean get() = config.isS3Configured

    init {
        if (!isS3Enabled) {
            runCatching { Files.createDirectories(localRoot) }
        }
    }

    fun generateOriginalKey(ownerId: String, extension: String): String {
        val safeExt = extension.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").ifBlank { "bin" }
        return "originals/$ownerId/${java.util.UUID.randomUUID()}.$safeExt"
    }

    fun generateDerivedKey(prefix: String, ownerId: String, storyItemId: String, filename: String): String {
        val cleanPrefix = prefix.replace(Regex("[^a-z0-9_-]"), "")
        val cleanFile = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "$cleanPrefix/$ownerId/$storyItemId/$cleanFile"
    }

    fun isSafeStorageKey(key: String?): Boolean {
        if (key.isNullOrBlank() || key.length > 260) return false
        if (key.contains("..") || key.startsWith("/") || key.contains("\\") || key.contains('\u0000')) return false
        return SAFE_KEY_REGEX.matches(key)
    }

    fun issuePresignedUpload(
        storageKey: String,
        contentType: String,
        ttlSeconds: Long = 600L
    ): PresignedUploadTarget {
        require(isSafeStorageKey(storageKey)) { "Invalid storage key" }
        val clampedTtl = ttlSeconds.coerceIn(60L, 1800L)
        val expiresAt = Instant.now().epochSecond + clampedTtl
        return if (isS3Enabled) {
            val url = signS3Url(method = "PUT", objectKey = storageKey, expiresSeconds = clampedTtl)
            PresignedUploadTarget(
                storageKey = storageKey,
                uploadUrl = url,
                method = "PUT",
                mode = "S3_PRESIGNED",
                expiresAtEpochSec = expiresAt
            )
        } else {
            val token = signMediaToken(storageKey, expiresAt, purpose = "PUT")
            val encodedKey = urlEncode(storageKey)
            PresignedUploadTarget(
                storageKey = storageKey,
                uploadUrl = "${config.publicBaseUrl}/v1/stories/media/upload?key=$encodedKey&exp=$expiresAt&sig=$token",
                method = "PUT",
                mode = "LOCAL_FALLBACK",
                expiresAtEpochSec = expiresAt
            )
        }
    }

    fun signReadUrl(storageKey: String?, ttlSeconds: Long = 900L): SignedStoryMediaUrl? {
        if (storageKey.isNullOrBlank() || !isSafeStorageKey(storageKey)) return null
        val clampedTtl = ttlSeconds.coerceIn(60L, 3600L)
        val expiresAt = Instant.now().epochSecond + clampedTtl
        val url = if (isS3Enabled) {
            signS3Url(method = "GET", objectKey = storageKey, expiresSeconds = clampedTtl)
        } else {
            val sig = signMediaToken(storageKey, expiresAt, purpose = "GET")
            val encodedKey = urlEncode(storageKey)
            "${config.publicBaseUrl}/v1/stories/media/signed?key=$encodedKey&exp=$expiresAt&sig=$sig"
        }
        return SignedStoryMediaUrl(url = url, expiresAtEpochSec = expiresAt)
    }

    fun verifyMediaToken(storageKey: String, expiresAtEpochSec: Long, sig: String, purpose: String): Boolean {
        if (!isSafeStorageKey(storageKey)) return false
        if (Instant.now().epochSecond > expiresAtEpochSec) return false
        val expected = signMediaToken(storageKey, expiresAtEpochSec, purpose)
        return MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.UTF_8),
            sig.toByteArray(StandardCharsets.UTF_8)
        )
    }

    fun writeLocalObject(storageKey: String, bytes: ByteArray): File {
        val target = resolveLocalFile(storageKey)
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return target
    }

    fun readLocalObject(storageKey: String): ByteArray? {
        if (!isSafeStorageKey(storageKey)) return null
        val target = resolveLocalFile(storageKey)
        return if (target.isFile) target.readBytes() else null
    }

    fun resolveLocalFile(storageKey: String): File {
        require(isSafeStorageKey(storageKey)) { "Invalid storage key" }
        val resolved = localRoot.resolve(storageKey).normalize()
        require(resolved.startsWith(localRoot)) { "Path traversal rejected" }
        return resolved.toFile()
    }

    private fun signMediaToken(storageKey: String, expiresAt: Long, purpose: String): String {
        val payload = "$purpose|$storageKey|$expiresAt"
        val mac = hmacSha256(keySignerBytes, payload.toByteArray(StandardCharsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(mac)
    }

    /**
     * Generates an AWS Signature Version 4 presigned URL compatible with AWS S3,
     * Cloudflare R2, MinIO, and Backblaze B2 without external SDK bloat.
     */
    internal fun signS3Url(
        method: String,
        objectKey: String,
        expiresSeconds: Long,
        now: Instant = Instant.now()
    ): String {
        val endpointUri = URI.create(config.s3Endpoint)
        val scheme = endpointUri.scheme.ifBlank { "https" }
        val hostHeader = if (endpointUri.port > 0) "${endpointUri.host}:${endpointUri.port}" else endpointUri.host
        val region = config.s3Region.ifBlank { "auto" }
        val service = "s3"

        val amzDate = AMZ_DATE_FORMAT.format(now.atOffset(ZoneOffset.UTC))
        val dateStamp = DATE_STAMP_FORMAT.format(now.atOffset(ZoneOffset.UTC))
        val credentialScope = "$dateStamp/$region/$service/aws4_request"
        val credential = "${config.s3AccessKeyId}/$credentialScope"

        val basePath = endpointUri.rawPath.orEmpty().trimEnd('/')
        val encodedObject = objectKey.split("/").joinToString("/") { s3Encode(it) }
        val canonicalUri = "$basePath/${s3Encode(config.s3Bucket)}/$encodedObject"

        val params = linkedMapOf(
            "X-Amz-Algorithm" to "AWS4-HMAC-SHA256",
            "X-Amz-Credential" to credential,
            "X-Amz-Date" to amzDate,
            "X-Amz-Expires" to expiresSeconds.toString(),
            "X-Amz-SignedHeaders" to "host"
        )
        val canonicalQuery = params.entries
            .sortedBy { it.key }
            .joinToString("&") { "${s3Encode(it.key)}=${s3Encode(it.value)}" }

        val canonicalHeaders = "host:$hostHeader\n"
        val canonicalRequest = listOf(
            method.uppercase(Locale.US),
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            "host",
            "UNSIGNED-PAYLOAD"
        ).joinToString("\n")

        val stringToSign = listOf(
            "AWS4-HMAC-SHA256",
            amzDate,
            credentialScope,
            sha256Hex(canonicalRequest.toByteArray(StandardCharsets.UTF_8))
        ).joinToString("\n")

        val kDate = hmacSha256("AWS4${config.s3SecretAccessKey}".toByteArray(StandardCharsets.UTF_8), dateStamp.toByteArray(StandardCharsets.UTF_8))
        val kRegion = hmacSha256(kDate, region.toByteArray(StandardCharsets.UTF_8))
        val kService = hmacSha256(kRegion, service.toByteArray(StandardCharsets.UTF_8))
        val kSigning = hmacSha256(kService, "aws4_request".toByteArray(StandardCharsets.UTF_8))
        val signature = bytesToHex(hmacSha256(kSigning, stringToSign.toByteArray(StandardCharsets.UTF_8)))

        return "$scheme://$hostHeader$canonicalUri?$canonicalQuery&X-Amz-Signature=$signature"
    }

    private fun s3Encode(raw: String): String =
        URLEncoder.encode(raw, StandardCharsets.UTF_8)
            .replace("+", "%20")
            .replace("*", "%2A")
            .replace("%7E", "~")

    private fun urlEncode(raw: String): String = URLEncoder.encode(raw, StandardCharsets.UTF_8)

    companion object {
        private val SAFE_KEY_REGEX = Regex("^[a-z0-9_-]+/[a-zA-Z0-9._/-]+$")
        private val AMZ_DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
        private val DATE_STAMP_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")

        fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(data)
        }

        fun sha256Hex(bytes: ByteArray): String =
            bytesToHex(MessageDigest.getInstance("SHA-256").digest(bytes))

        fun bytesToHex(bytes: ByteArray): String =
            bytes.joinToString("") { "%02x".format(it) }
    }
}
