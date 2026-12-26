package com.telefam.forrum.backend.posts

import com.telefam.forrum.backend.security.ServerConfig
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class SignedPostMediaUrl(
    val url: String,
    val expiresAtEpochSec: Long
)

/**
 * Sandboxed post media & chunked upload storage with strict path confinement,
 * SHA-256 verification, atomic assembly, and short-lived HMAC-signed read URLs.
 */
class PostStorageService(
    private val config: ServerConfig
) {
    private val localRoot: Path = File(config.storyStorageDir, "posts").toPath().toAbsolutePath().normalize()
    private val signingKey: ByteArray = hmacSha256(
        config.avatarSigningKey,
        "telefam-post-media-v1".toByteArray(StandardCharsets.UTF_8)
    )

    init {
        runCatching { Files.createDirectories(localRoot) }
    }

    fun isSafeKey(key: String?): Boolean {
        if (key.isNullOrBlank() || key.length > 260) return false
        if (key.contains("..") || key.startsWith("/") || key.contains("\\") || key.contains('\u0000')) return false
        return SAFE_KEY_REGEX.matches(key)
    }

    fun generateChunkTempKey(uploadId: UUID, chunkIndex: Int): String =
        "chunks/$uploadId/part_${chunkIndex.toString().padStart(5, '0')}.bin"

    fun generateOriginalKey(ownerId: UUID, extension: String): String {
        val safeExt = extension.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").ifBlank { "bin" }
        return "originals/$ownerId/${UUID.randomUUID()}.$safeExt"
    }

    fun generateDerivedKey(prefix: String, ownerId: UUID, mediaId: UUID, filename: String): String {
        val cleanPrefix = prefix.replace(Regex("[^a-z0-9_-]"), "")
        val cleanFile = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "$cleanPrefix/$ownerId/$mediaId/$cleanFile"
    }

    fun writeObject(key: String, bytes: ByteArray): File {
        val file = resolveSafeFile(key)
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return file
    }

    fun readObject(key: String): ByteArray? {
        if (!isSafeKey(key)) return null
        val file = resolveSafeFile(key)
        return if (file.isFile) file.readBytes() else null
    }

    fun deleteDirectoryForUpload(uploadId: UUID) {
        val key = "chunks/$uploadId"
        if (!isSafeKey(key)) return
        runCatching { resolveSafeFile(key).deleteRecursively() }
    }

    fun assembleChunks(
        uploadId: UUID,
        chunkKeysInOrder: List<String>,
        destinationKey: String
    ): Pair<Long, String> {
        val destFile = resolveSafeFile(destinationKey)
        destFile.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L

        val tmpFile = File(destFile.parentFile, "${destFile.name}.assembling")
        try {
            FileOutputStream(tmpFile).use { out ->
                for (chunkKey in chunkKeysInOrder) {
                    val part = resolveSafeFile(chunkKey)
                    require(part.isFile) { "Missing upload chunk $chunkKey" }
                    part.inputStream().use { input ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            out.write(buf, 0, read)
                            digest.update(buf, 0, read)
                            totalBytes += read
                        }
                    }
                }
            }
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
        } finally {
            if (tmpFile.exists()) tmpFile.delete()
        }

        deleteDirectoryForUpload(uploadId)
        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        return totalBytes to shaHex
    }

    fun resolveSafeFile(key: String): File {
        require(isSafeKey(key)) { "Invalid post storage key" }
        val resolved = localRoot.resolve(key).normalize()
        require(resolved.startsWith(localRoot)) { "Path traversal rejected" }
        return resolved.toFile()
    }

    fun signReadUrl(storageKey: String?, ttlSeconds: Long = 900L): SignedPostMediaUrl? {
        if (storageKey.isNullOrBlank() || !isSafeKey(storageKey)) return null
        val clampedTtl = ttlSeconds.coerceIn(60L, 3600L)
        val expiresAt = Instant.now().epochSecond + clampedTtl
        val sig = signToken(storageKey, expiresAt)
        val encoded = java.net.URLEncoder.encode(storageKey, StandardCharsets.UTF_8.name())
        return SignedPostMediaUrl(
            url = "${config.publicBaseUrl}/v1/posts/media/signed?key=$encoded&exp=$expiresAt&sig=$sig",
            expiresAtEpochSec = expiresAt
        )
    }

    fun verifyReadToken(storageKey: String, expiresAtEpochSec: Long, sig: String): Boolean {
        if (!isSafeKey(storageKey)) return false
        if (Instant.now().epochSecond > expiresAtEpochSec) return false
        val expected = signToken(storageKey, expiresAtEpochSec)
        return MessageDigest.isEqual(
            expected.toByteArray(StandardCharsets.UTF_8),
            sig.toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun signToken(storageKey: String, expiresAt: Long): String {
        val payload = "GET|$storageKey|$expiresAt"
        return Base64.getUrlEncoder().withoutPadding()
            .encodeToString(hmacSha256(signingKey, payload.toByteArray(StandardCharsets.UTF_8)))
    }

    companion object {
        private val SAFE_KEY_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9/_.-]{0,259}$")

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

        private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            return mac.doFinal(data)
        }
    }
}
