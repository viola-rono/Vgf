package com.telefam.forrum.backend.stories

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import javax.imageio.ImageIO

data class MediaInspectionResult(
    val valid: Boolean,
    val detectedMime: String?,
    val extension: String,
    val sha256Hex: String,
    val aiSourceDetected: Boolean,
    val aiDetectionSource: String?,
    val width: Int = 0,
    val height: Int = 0,
    val rejectReason: String? = null
)

/**
 * Pure-JVM media integrity, AI provenance metadata scanner, URL allowlister,
 * and perceptual dHash fingerprinter for Story images and extracted video frames.
 */
object StoryMediaInspector {
    const val MAX_UPLOAD_BYTES: Long = 50L * 1024L * 1024L // 50 MB hard cap
    const val MAX_VIDEO_DURATION_MS: Long = 120_000L // 2 minutes max
    const val MAX_PHOTOS_PER_STORY: Int = 10

    private val ALLOWED_IMAGE_EXT = mapOf(
        "image/jpeg" to "jpg",
        "image/png" to "png",
        "image/webp" to "webp"
    )
    private val ALLOWED_VIDEO_EXT = mapOf(
        "video/mp4" to "mp4",
        "video/quicktime" to "mov",
        "video/webm" to "webm"
    )

    private val AI_METADATA_SIGNATURES = listOf(
        "c2pa" to "C2PA Content Credentials",
        "trainedalgorithmicmedia" to "IPTC Trained Algorithmic Media",
        "digitalSourceType".lowercase(Locale.US) to "IPTC Digital Source Type",
        "midjourney" to "Midjourney",
        "dall-e" to "DALL-E",
        "dalle" to "DALL-E",
        "openai" to "OpenAI Generator Metadata",
        "stable diffusion" to "Stable Diffusion",
        "automatic1111" to "Stable Diffusion",
        "comfyui" to "ComfyUI",
        "adobe firefly" to "Adobe Firefly",
        "firefly" to "Adobe Firefly",
        "imagen" to "Google Imagen",
        "sora" to "Sora Video Metadata",
        "runwayml" to "Runway",
        "black forest labs" to "FLUX",
        "kling ai" to "Kling AI",
        "luma dream machine" to "Luma",
        "ai-generated" to "AI-Generated Tag",
        "ai generated" to "AI-Generated Tag"
    )

    fun extensionForDeclaredMime(mime: String?): String? {
        val m = mime?.lowercase(Locale.US)?.trim() ?: return null
        return ALLOWED_IMAGE_EXT[m] ?: ALLOWED_VIDEO_EXT[m]
    }

    fun isAllowedHttpsLink(raw: String?): Boolean {
        if (raw.isNullOrBlank() || raw.length > 1000) return false
        return runCatching {
            val uri = URI(raw.trim())
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun isAllowedMusicPreviewUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank() || raw.length > 1000) return false
        return runCatching {
            val uri = URI(raw.trim())
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            host == "audio-ssl.itunes.apple.com" || host.endsWith(".itunes.apple.com") || host.endsWith(".mzstatic.com")
        }.getOrDefault(false)
    }

    fun detectMimeByMagicBytes(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // JPEG: FF D8 FF
        if (bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte()) {
            return "image/jpeg"
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if (bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()) {
            return "image/png"
        }
        // WebP: RIFF....WEBP
        if (bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        // WebM/MKV: 1A 45 DF A3
        if (bytes[0] == 0x1A.toByte() && bytes[1] == 0x45.toByte() && bytes[2] == 0xDF.toByte() && bytes[3] == 0xA3.toByte()) {
            return "video/webm"
        }
        // MP4 / MOV: bytes 4..7 == "ftyp"
        if (bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()
        ) {
            val brand = String(bytes, 8, 4, Charsets.US_ASCII).lowercase(Locale.US)
            return if (brand == "qt  ") "video/quicktime" else "video/mp4"
        }
        return null
    }

    fun inspectBytes(bytes: ByteArray, expectedKind: String): MediaInspectionResult {
        if (bytes.isEmpty()) {
            return MediaInspectionResult(false, null, "bin", "", false, null, rejectReason = "EMPTY_FILE")
        }
        if (bytes.size.toLong() > MAX_UPLOAD_BYTES) {
            return MediaInspectionResult(false, null, "bin", "", false, null, rejectReason = "FILE_TOO_LARGE")
        }
        val sha = StoryStorageService.sha256Hex(bytes)
        val mime = detectMimeByMagicBytes(bytes)
            ?: return MediaInspectionResult(false, null, "bin", sha, false, null, rejectReason = "UNSUPPORTED_FILE_TYPE")

        val isImage = mime.startsWith("image/")
        val isVideo = mime.startsWith("video/")
        if (expectedKind == "PHOTO" && !isImage) {
            return MediaInspectionResult(false, mime, "bin", sha, false, null, rejectReason = "MIME_KIND_MISMATCH")
        }
        if (expectedKind == "VIDEO" && !isVideo) {
            return MediaInspectionResult(false, mime, "bin", sha, false, null, rejectReason = "MIME_KIND_MISMATCH")
        }

        val ext = ALLOWED_IMAGE_EXT[mime] ?: ALLOWED_VIDEO_EXT[mime] ?: "bin"
        val aiHit = scanAiMetadata(bytes)

        var width = 0
        var height = 0
        if (isImage) {
            val img = runCatching { ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull()
            if (img != null) {
                width = img.width
                height = img.height
            }
        }

        return MediaInspectionResult(
            valid = true,
            detectedMime = mime,
            extension = ext,
            sha256Hex = sha,
            aiSourceDetected = aiHit != null,
            aiDetectionSource = aiHit,
            width = width,
            height = height
        )
    }

    /**
     * Scans first 256 KB + last 128 KB of media bytes for EXIF/XMP/IPTC/C2PA AI generator tags
     * without allocating large strings for 50 MB videos.
     */
    fun scanAiMetadata(bytes: ByteArray): String? {
        val headLen = minOf(bytes.size, 256 * 1024)
        val headText = String(bytes, 0, headLen, Charsets.ISO_8859_1).lowercase(Locale.US)
        for ((needle, label) in AI_METADATA_SIGNATURES) {
            if (headText.contains(needle)) return label
        }
        if (bytes.size > headLen) {
            val tailStart = maxOf(headLen, bytes.size - 128 * 1024)
            val tailText = String(bytes, tailStart, bytes.size - tailStart, Charsets.ISO_8859_1).lowercase(Locale.US)
            for ((needle, label) in AI_METADATA_SIGNATURES) {
                if (tailText.contains(needle)) return label
            }
        }
        return null
    }

    /**
     * Computes a 64-bit perceptual difference hash (dHash) over a 9x8 grayscale downsample.
     */
    fun computeImageDHashHex(imageBytes: ByteArray): String? = runCatching {
        val src = ImageIO.read(ByteArrayInputStream(imageBytes)) ?: return null
        computeDHashHex(src)
    }.getOrNull()

    fun computeDHashHex(src: BufferedImage): String {
        val scaled = BufferedImage(9, 8, BufferedImage.TYPE_BYTE_GRAY)
        val g = scaled.createGraphics()
        try {
            g.drawImage(src, 0, 0, 9, 8, null)
        } finally {
            g.dispose()
        }
        var bits = 0UL
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val left = scaled.raster.getSample(x, y, 0)
                val right = scaled.raster.getSample(x + 1, y, 0)
                if (left > right) {
                    bits = bits or (1UL shl (y * 8 + x))
                }
            }
        }
        return bits.toString(16).padStart(16, '0')
    }

    fun hammingDistanceHex(a: String, b: String): Int {
        val va = a.toULongOrNull(16) ?: return 64
        val vb = b.toULongOrNull(16) ?: return 64
        return (va xor vb).countOneBits()
    }

    fun sha256OfString(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return StoryStorageService.bytesToHex(digest)
    }
}
