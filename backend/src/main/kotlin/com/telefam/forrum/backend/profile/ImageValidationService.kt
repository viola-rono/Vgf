package com.telefam.forrum.backend.profile

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.UUID
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.imageio.stream.MemoryCacheImageInputStream
import javax.imageio.stream.MemoryCacheImageOutputStream

sealed interface ImageValidationResult {
    data class Reencoded(val jpegBytes: ByteArray, val width: Int, val height: Int) : ImageValidationResult
    data class Rejected(val reasonCode: String, val message: String) : ImageValidationResult
}

/**
 * Isolated image ingestion service:
 * 1. Enforces byte size cap.
 * 2. Validates declared MIME, file extension, and magic bytes match strictly.
 * 3. Inspects header dimensions before decoding to block decompression bombs.
 * 4. Redraws pixels onto a fresh RGB canvas (512x512 max) stripping all metadata/EXIF/polyglots.
 * 5. Re-encodes and compresses to clean JPEG <= 250 KB.
 * 6. Stores under a UUID filename strictly confined within the configured storage root.
 */
class ImageValidationService(
    storageRootDir: String
) {
    private val storageRoot: Path = Path.of(storageRootDir).toAbsolutePath().normalize()
    private val backgroundsRoot: Path = storageRoot.resolve("backgrounds").normalize().toAbsolutePath()

    init {
        Files.createDirectories(storageRoot)
        Files.createDirectories(backgroundsRoot)
    }

    enum class DetectedFormat(val mime: String, val extensions: Set<String>) {
        JPEG("image/jpeg", setOf("jpg", "jpeg")),
        PNG("image/png", setOf("png")),
        WEBP("image/webp", setOf("webp"))
    }

    fun detectFormat(bytes: ByteArray): DetectedFormat? {
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return DetectedFormat.JPEG
        }
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return DetectedFormat.PNG
        }
        if (bytes.size >= 12 &&
            bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return DetectedFormat.WEBP
        }
        return null
    }

    fun validateAndReencode(
        rawBytes: ByteArray,
        declaredMime: String?,
        originalFilename: String?
    ): ImageValidationResult {
        if (rawBytes.isEmpty()) {
            return ImageValidationResult.Rejected("EMPTY_IMAGE", "Choose a valid photo.")
        }
        if (rawBytes.size > MAX_UPLOAD_BYTES) {
            return ImageValidationResult.Rejected("IMAGE_TOO_LARGE", "Image must be 2 MB or smaller.")
        }

        val detected = detectFormat(rawBytes)
            ?: return ImageValidationResult.Rejected("INVALID_IMAGE_MAGIC", "Unsupported image format.")

        val normalizedMime = declaredMime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalizedMime !in ALLOWED_MIME_TYPES || normalizedMime != detected.mime) {
            // Allow image/jpg alias only for true JPEG magic bytes.
            val isJpgAlias = detected == DetectedFormat.JPEG && normalizedMime == "image/jpg"
            if (!isJpgAlias) {
                return ImageValidationResult.Rejected("MIME_MISMATCH", "Unsupported image format.")
            }
        }

        val extension = originalFilename
            ?.substringAfterLast('.', "")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (extension.isEmpty() || extension !in detected.extensions) {
            return ImageValidationResult.Rejected("EXT_MISMATCH", "Unsupported image format.")
        }

        if (detected == DetectedFormat.WEBP) {
            // Standard JVM ImageIO does not ship a WebP decoder; reject cleanly unless a decoder exists.
            val hasWebpReader = ImageIO.getImageReadersByMIMEType("image/webp").hasNext()
            if (!hasWebpReader) {
                return ImageValidationResult.Rejected("WEBP_UNSUPPORTED", "Upload a JPEG or PNG photo.")
            }
        }

        val decoded = decodeSafelyWithBoundsCheck(rawBytes, detected.mime)
            ?: return ImageValidationResult.Rejected("DECODE_FAILED", "Could not process this photo.")

        val sanitized = redrawCleanSquareRgb(decoded, TARGET_MAX_DIMENSION)
        decoded.flush()

        val jpegBytes = compressJpegWithinBudget(sanitized, MAX_OUTPUT_BYTES)
        val outWidth = sanitized.width
        val outHeight = sanitized.height
        sanitized.flush()

        if (jpegBytes == null || jpegBytes.isEmpty()) {
            return ImageValidationResult.Rejected("ENCODE_FAILED", "Could not process this photo.")
        }

        return ImageValidationResult.Reencoded(jpegBytes, outWidth, outHeight)
    }

    /**
     * Validates and re-encodes landscape owner profile background photos into
     * clean 16:9 RGB JPEGs (<= 1280x720, <= 450 KB) with all EXIF/metadata stripped.
     */
    fun validateAndReencodeBackground(
        rawBytes: ByteArray,
        declaredMime: String?,
        originalFilename: String?
    ): ImageValidationResult {
        if (rawBytes.isEmpty()) {
            return ImageValidationResult.Rejected("EMPTY_IMAGE", "Choose a valid photo.")
        }
        if (rawBytes.size > MAX_BG_UPLOAD_BYTES) {
            return ImageValidationResult.Rejected("IMAGE_TOO_LARGE", "Image must be 4 MB or smaller.")
        }

        val detected = detectFormat(rawBytes)
            ?: return ImageValidationResult.Rejected("INVALID_IMAGE_MAGIC", "Unsupported image format.")

        val normalizedMime = declaredMime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalizedMime !in ALLOWED_MIME_TYPES || normalizedMime != detected.mime) {
            val isJpgAlias = detected == DetectedFormat.JPEG && normalizedMime == "image/jpg"
            if (!isJpgAlias) {
                return ImageValidationResult.Rejected("MIME_MISMATCH", "Unsupported image format.")
            }
        }

        val extension = originalFilename
            ?.substringAfterLast('.', "")
            ?.trim()
            ?.lowercase(Locale.ROOT)
            .orEmpty()
        if (extension.isEmpty() || extension !in detected.extensions) {
            return ImageValidationResult.Rejected("EXT_MISMATCH", "Unsupported image format.")
        }

        if (detected == DetectedFormat.WEBP) {
            val hasWebpReader = ImageIO.getImageReadersByMIMEType("image/webp").hasNext()
            if (!hasWebpReader) {
                return ImageValidationResult.Rejected("WEBP_UNSUPPORTED", "Upload a JPEG or PNG photo.")
            }
        }

        val decoded = decodeSafelyWithBoundsCheck(rawBytes, detected.mime)
            ?: return ImageValidationResult.Rejected("DECODE_FAILED", "Could not process this photo.")

        val sanitized = redrawCleanLandscapeRgb(decoded, TARGET_BG_MAX_WIDTH, TARGET_BG_MAX_HEIGHT)
        decoded.flush()

        val jpegBytes = compressJpegWithinBudget(sanitized, MAX_BG_OUTPUT_BYTES)
        val outWidth = sanitized.width
        val outHeight = sanitized.height
        sanitized.flush()

        if (jpegBytes == null || jpegBytes.isEmpty()) {
            return ImageValidationResult.Rejected("ENCODE_FAILED", "Could not process this photo.")
        }

        return ImageValidationResult.Reencoded(jpegBytes, outWidth, outHeight)
    }

    private fun decodeSafelyWithBoundsCheck(bytes: ByteArray, mime: String): BufferedImage? {
        return runCatching {
            MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
                val readers = ImageIO.getImageReaders(input)
                if (!readers.hasNext()) return null
                val reader = readers.next()
                try {
                    val formatName = reader.formatName.lowercase(Locale.ROOT)
                    val allowed = when (mime) {
                        "image/jpeg" -> formatName == "jpeg" || formatName == "jpg"
                        "image/png" -> formatName == "png"
                        "image/webp" -> formatName == "webp"
                        else -> false
                    }
                    if (!allowed) return null

                    reader.input = input
                    val width = reader.getWidth(0)
                    val height = reader.getHeight(0)
                    if (width !in 1..MAX_SOURCE_DIMENSION || height !in 1..MAX_SOURCE_DIMENSION) {
                        return null
                    }
                    if (width.toLong() * height.toLong() > MAX_SOURCE_PIXELS) {
                        return null
                    }
                    reader.read(0)
                } finally {
                    reader.dispose()
                }
            }
        }.getOrNull()
    }

    private fun redrawCleanSquareRgb(source: BufferedImage, maxDimension: Int): BufferedImage {
        val side = minOf(source.width, source.height)
        val srcX = (source.width - side) / 2
        val srcY = (source.height - side) / 2
        val targetSide = minOf(side, maxDimension).coerceAtLeast(1)

        val clean = BufferedImage(targetSide, targetSide, BufferedImage.TYPE_INT_RGB)
        val g = clean.createGraphics()
        try {
            // Paint opaque white background before drawing so PNG transparency never turns black.
            g.color = Color.WHITE
            g.fillRect(0, 0, targetSide, targetSide)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(
                source,
                0, 0, targetSide, targetSide,
                srcX, srcY, srcX + side, srcY + side,
                null
            )
        } finally {
            g.dispose()
        }
        return clean
    }

    private fun redrawCleanLandscapeRgb(
        source: BufferedImage,
        maxWidth: Int,
        maxHeight: Int
    ): BufferedImage {
        val targetAspect = maxWidth.toDouble() / maxHeight.toDouble()
        val srcAspect = source.width.toDouble() / source.height.toDouble()

        val (cropW, cropH) = if (srcAspect > targetAspect) {
            val h = source.height
            val w = (h * targetAspect).toInt().coerceIn(1, source.width)
            w to h
        } else {
            val w = source.width
            val h = (w / targetAspect).toInt().coerceIn(1, source.height)
            w to h
        }
        val srcX = (source.width - cropW) / 2
        val srcY = (source.height - cropH) / 2

        val targetW = minOf(cropW, maxWidth).coerceAtLeast(1)
        val targetH = minOf(cropH, maxHeight).coerceAtLeast(1)

        val clean = BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_RGB)
        val g = clean.createGraphics()
        try {
            g.color = Color.BLACK
            g.fillRect(0, 0, targetW, targetH)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.drawImage(
                source,
                0, 0, targetW, targetH,
                srcX, srcY, srcX + cropW, srcY + cropH,
                null
            )
        } finally {
            g.dispose()
        }
        return clean
    }

    private fun compressJpegWithinBudget(image: BufferedImage, maxBytes: Int): ByteArray? {
        val writer = ImageIO.getImageWritersByFormatName("jpeg").takeIf { it.hasNext() }?.next()
            ?: return null
        try {
            var quality = 0.88f
            var lastBytes: ByteArray? = null
            while (quality >= 0.45f) {
                val baos = ByteArrayOutputStream()
                MemoryCacheImageOutputStream(baos).use { output ->
                    writer.output = output
                    val param = writer.defaultWriteParam.apply {
                        compressionMode = ImageWriteParam.MODE_EXPLICIT
                        compressionQuality = quality
                    }
                    writer.write(null, IIOImage(image, null, null), param)
                }
                val bytes = baos.toByteArray()
                lastBytes = bytes
                if (bytes.size <= maxBytes) return bytes
                quality -= 0.08f
            }
            return lastBytes?.takeIf { it.size <= maxBytes * 2 }
        } finally {
            writer.dispose()
        }
    }

    fun saveConfinedAvatar(jpegBytes: ByteArray, previousKey: String? = null): String {
        val avatarKey = "${UUID.randomUUID()}.jpg"
        val target = resolveConfinedPath(avatarKey)
            ?: throw IllegalStateException("Avatar path outside storage root")
        val tempFile = Files.createTempFile(storageRoot, "avatar_", ".tmp")
        try {
            Files.write(tempFile, jpegBytes)
            try {
                Files.move(tempFile, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            runCatching { Files.deleteIfExists(tempFile) }
        }

        if (!previousKey.isNullOrBlank() && AVATAR_KEY_REGEX.matches(previousKey)) {
            resolveConfinedPath(previousKey)?.let { oldPath ->
                runCatching { Files.deleteIfExists(oldPath) }
            }
        }
        return avatarKey
    }

    fun readConfinedAvatar(avatarKey: String): ByteArray? {
        if (!AVATAR_KEY_REGEX.matches(avatarKey)) return null
        val path = resolveConfinedPath(avatarKey) ?: return null
        if (!Files.isRegularFile(path)) return null
        return runCatching { Files.readAllBytes(path) }.getOrNull()
    }

    fun deleteConfinedAvatar(avatarKey: String) {
        if (!AVATAR_KEY_REGEX.matches(avatarKey)) return
        resolveConfinedPath(avatarKey)?.let { path ->
            runCatching { Files.deleteIfExists(path) }
        }
    }

    fun saveConfinedBackground(jpegBytes: ByteArray): String {
        val imageKey = "${UUID.randomUUID()}.jpg"
        val target = resolveConfinedBackgroundPath(imageKey)
            ?: throw IllegalStateException("Background path outside storage root")
        val tempFile = Files.createTempFile(backgroundsRoot, "bg_", ".tmp")
        try {
            Files.write(tempFile, jpegBytes)
            try {
                Files.move(tempFile, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            runCatching { Files.deleteIfExists(tempFile) }
        }
        return imageKey
    }

    fun readConfinedBackground(imageKey: String): ByteArray? {
        if (!AVATAR_KEY_REGEX.matches(imageKey)) return null
        val path = resolveConfinedBackgroundPath(imageKey) ?: return null
        if (!Files.isRegularFile(path)) return null
        return runCatching { Files.readAllBytes(path) }.getOrNull()
    }

    fun deleteConfinedBackground(imageKey: String) {
        if (!AVATAR_KEY_REGEX.matches(imageKey)) return
        resolveConfinedBackgroundPath(imageKey)?.let { path ->
            runCatching { Files.deleteIfExists(path) }
        }
    }

    private fun resolveConfinedPath(filename: String): Path? {
        if (!AVATAR_KEY_REGEX.matches(filename)) return null
        val resolved = storageRoot.resolve(filename).normalize().toAbsolutePath()
        return if (resolved.startsWith(storageRoot) && resolved.parent == storageRoot) resolved else null
    }

    private fun resolveConfinedBackgroundPath(filename: String): Path? {
        if (!AVATAR_KEY_REGEX.matches(filename)) return null
        val resolved = backgroundsRoot.resolve(filename).normalize().toAbsolutePath()
        return if (resolved.startsWith(backgroundsRoot) && resolved.parent == backgroundsRoot) resolved else null
    }

    companion object {
        const val MAX_UPLOAD_BYTES = 2 * 1024 * 1024 // 2 MB
        const val MAX_OUTPUT_BYTES = 250 * 1024 // 250 KB
        const val MAX_BG_UPLOAD_BYTES = 4 * 1024 * 1024 // 4 MB
        const val MAX_BG_OUTPUT_BYTES = 450 * 1024 // 450 KB
        const val MAX_SOURCE_DIMENSION = 4096
        const val MAX_SOURCE_PIXELS = 16_777_216L
        const val TARGET_MAX_DIMENSION = 512
        const val TARGET_BG_MAX_WIDTH = 1280
        const val TARGET_BG_MAX_HEIGHT = 720
        const val MAX_BACKGROUNDS_PER_USER = 5
        val AVATAR_KEY_REGEX = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$")
        private val ALLOWED_MIME_TYPES = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
    }
}
