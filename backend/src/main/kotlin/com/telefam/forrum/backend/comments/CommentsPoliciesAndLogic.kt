package com.telefam.forrum.backend.comments

import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.util.Locale
import javax.imageio.ImageIO

object CommentsCatalog {
    const val MAX_BODY_LENGTH = 2_000
    const val MAX_REPORT_DETAILS_LENGTH = 500
    const val MAX_PHOTO_UPLOAD_BYTES = 8 * 1024 * 1024 // 8 MB raw cap
    const val STICKER_MAX_DIM_PX = 360 // Resized cleanly to compact sticker dimensions
    const val MAX_THREAD_DEPTH = 2 // Root (0) -> Child (1) -> Grandchild (2)
    const val DEFAULT_PAGE_SIZE = 20
    const val MAX_PAGE_SIZE = 50
    const val DEFAULT_REPLY_PAGE_SIZE = 15

    val ALLOWED_SORT_MODES = setOf("TOP", "NEWEST", "MOST_REPLIES")
    val ALLOWED_MEDIA_KINDS = setOf("PHOTO", "STICKER", "GIF", "CLIP")
    val ALLOWED_REPORT_REASONS = setOf(
        "SPAM", "HARASSMENT", "HATE_SPEECH", "NUDITY",
        "VIOLENCE", "SCAM", "IMPERSONATION", "OTHER"
    )

    private val ALLOWED_EXTERNAL_HOSTS = listOf(
        "klipy.com",
        "open-mood-sticker-atlas.lovable.app",
        "lovable.app",
        "tenor.com",
        "giphy.com"
    )

    fun normalizeSortMode(raw: String?): String {
        val candidate = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return if (candidate in ALLOWED_SORT_MODES) candidate else "TOP"
    }

    fun isAllowedExternalMediaUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return runCatching {
            val uri = URI(rawUrl.trim())
            if (!uri.scheme.equals("https", ignoreCase = true)) return false
            val host = uri.host?.lowercase(Locale.US) ?: return false
            if (host == "localhost" || host == "127.0.0.1" || host.startsWith("10.") || host.startsWith("192.168.")) {
                return false
            }
            ALLOWED_EXTERNAL_HOSTS.any { suffix -> host == suffix || host.endsWith(".$suffix") }
        }.getOrDefault(false)
    }

    fun normalizeBodyForDedup(body: String): String =
        body.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
}

data class ValidatedCommentPhoto(
    val bytes: ByteArray,
    val extension: String,
    val width: Int,
    val height: Int,
    val format: String
)

object CommentsMediaValidator {
    /**
     * Validates image magic bytes (JPEG, PNG, WebP, GIF only), rejects SVG/HTML/executables,
     * and resizes static JPEG/PNG images down to crisp sticker dimensions (max 360 px longest side).
     */
    fun validateAndResizePhoto(rawBytes: ByteArray): ValidatedCommentPhoto? {
        if (rawBytes.isEmpty() || rawBytes.size > CommentsCatalog.MAX_PHOTO_UPLOAD_BYTES) return null
        val format = detectMagicFormat(rawBytes) ?: return null

        // Preserve animated GIF / WebP bytes as-is once header is verified; decode dimensions safely when possible.
        if (format == "gif" || format == "webp") {
            val decoded = runCatching { ImageIO.read(ByteArrayInputStream(rawBytes)) }.getOrNull()
            val w = (decoded?.width ?: 240).coerceIn(1, 4096)
            val h = (decoded?.height ?: 240).coerceIn(1, 4096)
            return ValidatedCommentPhoto(
                bytes = rawBytes,
                extension = format,
                width = w,
                height = h,
                format = format
            )
        }

        val src = runCatching { ImageIO.read(ByteArrayInputStream(rawBytes)) }.getOrNull() ?: return null
        if (src.width <= 0 || src.height <= 0 || src.width > 8192 || src.height > 8192) return null

        val maxDim = CommentsCatalog.STICKER_MAX_DIM_PX
        val scale = if (maxOf(src.width, src.height) > maxDim) {
            maxDim.toDouble() / maxOf(src.width, src.height).toDouble()
        } else {
            1.0
        }
        val targetW = (src.width * scale).toInt().coerceAtLeast(1)
        val targetH = (src.height * scale).toInt().coerceAtLeast(1)

        val imageType = if (format == "png") BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        val resized = BufferedImage(targetW, targetH, imageType)
        val g = resized.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(src, 0, 0, targetW, targetH, null)
        } finally {
            g.dispose()
        }

        val out = ByteArrayOutputStream()
        val written = ImageIO.write(resized, if (format == "png") "png" else "jpg", out)
        if (!written || out.size() == 0) return null

        return ValidatedCommentPhoto(
            bytes = out.toByteArray(),
            extension = if (format == "png") "png" else "jpg",
            width = targetW,
            height = targetH,
            format = format
        )
    }

    internal fun detectMagicFormat(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // JPEG: FF D8 FF
        if ((bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        ) return "jpg"
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'N'.code.toByte() &&
            bytes[3] == 'G'.code.toByte()
        ) return "png"
        // GIF: GIF87a / GIF89a
        if (bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte()
        ) return "gif"
        // WebP: RIFF....WEBP
        if (bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) return "webp"
        return null
    }
}

data class AntiSpamAssessment(
    val allowPost: Boolean,
    val rejectCode: String? = null,
    val riskScore: Double = 0.0,
    val flagKind: String? = null, // SPAM_BURST, DUPLICATE_CONTENT, BOT_SIGNAL
    val reasonTag: String = "CLEAN"
)

object CommentsAntiSpamEngine {
    private val urlRegex = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
    private val repeatedCharRegex = Regex("(.)\\1{9,}")

    /**
     * Evaluates burst velocity, duplicate flooding, link spam, and bot-like repetition.
     * Returns internal risk score for silent review logging while blocking obvious floods.
     */
    fun assess(
        normalizedBody: String,
        recentAuthorCount10s: Int,
        recentAuthorCount60s: Int,
        recentSameBodyCount90s: Int,
        profanityHitsCount: Int
    ): AntiSpamAssessment {
        if (recentAuthorCount10s >= 5) {
            return AntiSpamAssessment(
                allowPost = false,
                rejectCode = "SPAM_BURST",
                riskScore = 92.0,
                flagKind = "SPAM_BURST",
                reasonTag = "burst_10s_$recentAuthorCount10s"
            )
        }
        if (recentAuthorCount60s >= 18) {
            return AntiSpamAssessment(
                allowPost = false,
                rejectCode = "SPAM_BURST",
                riskScore = 88.0,
                flagKind = "SPAM_BURST",
                reasonTag = "burst_60s_$recentAuthorCount60s"
            )
        }
        if (normalizedBody.isNotEmpty() && recentSameBodyCount90s >= 2) {
            return AntiSpamAssessment(
                allowPost = false,
                rejectCode = "DUPLICATE_COMMENT",
                riskScore = 76.0,
                flagKind = "DUPLICATE_CONTENT",
                reasonTag = "dup_90s_$recentSameBodyCount90s"
            )
        }

        val urlCount = urlRegex.findAll(normalizedBody).count()
        var score = 0.0
        var flagKind: String? = null
        var tag = "CLEAN"

        if (urlCount >= 3) {
            score += 45.0
            flagKind = "BOT_SIGNAL"
            tag = "multi_link_$urlCount"
        }
        if (repeatedCharRegex.containsMatchIn(normalizedBody)) {
            score += 20.0
            if (flagKind == null) flagKind = "BOT_SIGNAL"
            tag = "repeated_chars"
        }
        if (recentAuthorCount10s >= 3) {
            score += 30.0
            if (flagKind == null) flagKind = "BOT_SIGNAL"
            tag = "fast_cadence_$recentAuthorCount10s"
        }
        if (profanityHitsCount > 0) {
            score += (profanityHitsCount * 12.0).coerceAtMost(35.0)
        }

        return AntiSpamAssessment(
            allowPost = true,
            riskScore = score.coerceIn(0.0, 100.0),
            flagKind = flagKind,
            reasonTag = tag
        )
    }
}

data class PhotoSafetyAssessment(
    val status: String, // CLEAR or PENDING_REVIEW (never exposed to clients)
    val riskScore: Double,
    val signal: String
)

object CommentsPhotoSafetyCheck {
    /**
     * Lightweight, zero-cost initial photo check used to silently queue suspicious uploads
     * for review without blocking or exposing moderation state to users.
     */
    fun inspect(photo: ValidatedCommentPhoto, originalFileName: String?): PhotoSafetyAssessment {
        val lowerName = originalFileName?.lowercase(Locale.US).orEmpty()
        val suspiciousTerms = listOf("nsfw", "nude", "xxx", "porn", "gore", "weapon", "drug")
        val matched = suspiciousTerms.firstOrNull { lowerName.contains(it) }
        if (matched != null) {
            return PhotoSafetyAssessment(
                status = "PENDING_REVIEW",
                riskScore = 72.0,
                signal = "filename_hint_$matched"
            )
        }
        // Extreme aspect-ratio strips can indicate automated screenshot/spam banners.
        val ratio = maxOf(photo.width, photo.height).toDouble() / minOf(photo.width, photo.height).coerceAtLeast(1).toDouble()
        if (ratio > 6.0) {
            return PhotoSafetyAssessment(
                status = "PENDING_REVIEW",
                riskScore = 40.0,
                signal = "extreme_aspect_ratio"
            )
        }
        return PhotoSafetyAssessment(status = "CLEAR", riskScore = 0.0, signal = "ok")
    }
}
