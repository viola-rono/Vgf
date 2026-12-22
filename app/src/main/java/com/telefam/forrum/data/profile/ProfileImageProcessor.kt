package com.telefam.forrum.data.profile

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Locale

sealed interface ImageProcessResult {
    data class ReadyForCrop(val bitmap: Bitmap, val detectedFormat: String) : ImageProcessResult
    data class EncodedAvatar(val jpegBytes: ByteArray, val previewBitmap: Bitmap) : ImageProcessResult
    data class Rejected(val reason: PhotoErrorReason) : ImageProcessResult
}

enum class PhotoErrorReason {
    TOO_LARGE,
    INVALID_FORMAT
}

/**
 * Isolated image sanitizer that verifies MIME, extension, magic bytes, and pixel bounds
 * before decoding, rotating, cropping, compressing, and re-encoding to metadata-free JPEG.
 */
object ProfileImageProcessor {
    const val MAX_INPUT_BYTES = 10 * 1024 * 1024 // 10 MB
    private const val MAX_DIMENSION = 8192
    private const val MAX_PIXELS = 40_000_000L
    private const val CROP_PREVIEW_MAX_EDGE = 1280
    const val FINAL_AVATAR_EDGE = 512
    const val MAX_OUTPUT_BYTES = 250 * 1024 // 250 KB
    const val FINAL_BG_WIDTH = 1280
    const val FINAL_BG_HEIGHT = 720
    const val MAX_BG_OUTPUT_BYTES = 450 * 1024 // 450 KB

    private val allowedMimeTypes = setOf("image/jpeg", "image/jpg", "image/png", "image/webp")
    private val allowedExtensions = setOf("jpg", "jpeg", "png", "webp")

    fun decodeForCrop(context: Context, uri: Uri): ImageProcessResult {
        return try {
            val resolver = context.contentResolver
            val declaredMime = resolver.getType(uri)?.lowercase(Locale.US)
            if (declaredMime != null && declaredMime !in allowedMimeTypes) {
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }

            val ext = resolveExtension(resolver, uri)
            if (ext != null && ext !in allowedExtensions) {
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }

            val rawBytes = readBoundedBytes(resolver, uri, MAX_INPUT_BYTES)
                ?: return ImageProcessResult.Rejected(PhotoErrorReason.TOO_LARGE)
            if (rawBytes.size < 12) {
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }

            val magicMime = detectMagicByteMime(rawBytes)
                ?: return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)

            // Reject mismatched MIME spoofing (e.g., PNG disguised as JPEG or HTML renamed to .jpg)
            if (declaredMime != null && normalizeMime(declaredMime) != magicMime) {
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }

            // First pass: bounds check only to guard against decompression bombs
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) {
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }
            if (width > MAX_DIMENSION || height > MAX_DIMENSION || width.toLong() * height.toLong() > MAX_PIXELS) {
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }

            val sampleSize = calculateSampleSize(width, height, CROP_PREVIEW_MAX_EDGE)
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = false
            }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)

            val rotation = readOrientationDegrees(rawBytes)
            val oriented = if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (rotated !== decoded) decoded.recycle()
                rotated
            } else {
                decoded
            }

            ImageProcessResult.ReadyForCrop(oriented, magicMime)
        } catch (_: OutOfMemoryError) {
            ImageProcessResult.Rejected(PhotoErrorReason.TOO_LARGE)
        } catch (_: Throwable) {
            ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
        }
    }

    /**
     * Crops user region into a fresh clean RGB Bitmap (stripping all EXIF/GPS/embedded payloads)
     * and compresses iteratively into JPEG bytes under MAX_OUTPUT_BYTES.
     */
    fun cropAndReencode(
        source: Bitmap,
        scale: Float,
        offsetXFraction: Float,
        offsetYFraction: Float
    ): ImageProcessResult {
        return try {
            val safeScale = scale.coerceIn(1f, 4f)
            val srcW = source.width.toFloat()
            val srcH = source.height.toFloat()
            val baseSquare = minOf(srcW, srcH)
            val cropSize = baseSquare / safeScale

            val maxPanX = (srcW - cropSize) / 2f
            val maxPanY = (srcH - cropSize) / 2f
            val centerX = (srcW / 2f) - (offsetXFraction.coerceIn(-1f, 1f) * maxPanX)
            val centerY = (srcH / 2f) - (offsetYFraction.coerceIn(-1f, 1f) * maxPanY)

            val left = (centerX - cropSize / 2f).coerceIn(0f, srcW - cropSize)
            val top = (centerY - cropSize / 2f).coerceIn(0f, srcH - cropSize)

            // Draw onto a brand-new ARGB_8888 canvas so no original metadata or trailing bytes carry over.
            val output = Bitmap.createBitmap(FINAL_AVATAR_EDGE, FINAL_AVATAR_EDGE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            canvas.drawColor(android.graphics.Color.WHITE)
            val srcRect = android.graphics.Rect(
                left.toInt(),
                top.toInt(),
                (left + cropSize).toInt().coerceAtMost(source.width),
                (top + cropSize).toInt().coerceAtMost(source.height)
            )
            val dstRect = android.graphics.Rect(0, 0, FINAL_AVATAR_EDGE, FINAL_AVATAR_EDGE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, srcRect, dstRect, paint)

            var quality = 88
            var encoded: ByteArray
            do {
                val out = ByteArrayOutputStream()
                output.compress(Bitmap.CompressFormat.JPEG, quality, out)
                encoded = out.toByteArray()
                quality -= 8
            } while (encoded.size > MAX_OUTPUT_BYTES && quality >= 48)

            if (encoded.isEmpty() || detectMagicByteMime(encoded) != "image/jpeg") {
                output.recycle()
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }

            ImageProcessResult.EncodedAvatar(jpegBytes = encoded, previewBitmap = output)
        } catch (_: Throwable) {
            ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
        }
    }

    /**
     * Crops user region into a clean 16:9 RGB landscape Bitmap (stripping all EXIF/metadata)
     * and compresses iteratively into JPEG bytes under MAX_BG_OUTPUT_BYTES (450 KB).
     */
    fun cropAndReencodeBackground(
        source: Bitmap,
        scale: Float,
        offsetXFraction: Float,
        offsetYFraction: Float
    ): ImageProcessResult {
        return try {
            val safeScale = scale.coerceIn(1f, 4f)
            val srcW = source.width.toFloat()
            val srcH = source.height.toFloat()
            val targetAspect = FINAL_BG_WIDTH.toFloat() / FINAL_BG_HEIGHT.toFloat()
            val srcAspect = srcW / srcH

            val baseW: Float
            val baseH: Float
            if (srcAspect > targetAspect) {
                baseH = srcH
                baseW = (srcH * targetAspect).coerceAtMost(srcW)
            } else {
                baseW = srcW
                baseH = (srcW / targetAspect).coerceAtMost(srcH)
            }

            val cropW = baseW / safeScale
            val cropH = baseH / safeScale

            val maxPanX = (srcW - cropW) / 2f
            val maxPanY = (srcH - cropH) / 2f
            val centerX = (srcW / 2f) - (offsetXFraction.coerceIn(-1f, 1f) * maxPanX)
            val centerY = (srcH / 2f) - (offsetYFraction.coerceIn(-1f, 1f) * maxPanY)

            val left = (centerX - cropW / 2f).coerceIn(0f, srcW - cropW)
            val top = (centerY - cropH / 2f).coerceIn(0f, srcH - cropH)

            val outW = minOf(cropW.toInt().coerceAtLeast(1), FINAL_BG_WIDTH)
            val outH = minOf(cropH.toInt().coerceAtLeast(1), FINAL_BG_HEIGHT)
            val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            canvas.drawColor(android.graphics.Color.BLACK)
            val srcRect = android.graphics.Rect(
                left.toInt(),
                top.toInt(),
                (left + cropW).toInt().coerceAtMost(source.width),
                (top + cropH).toInt().coerceAtMost(source.height)
            )
            val dstRect = android.graphics.Rect(0, 0, outW, outH)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(source, srcRect, dstRect, paint)

            var quality = 86
            var encoded: ByteArray
            do {
                val out = ByteArrayOutputStream()
                output.compress(Bitmap.CompressFormat.JPEG, quality, out)
                encoded = out.toByteArray()
                quality -= 8
            } while (encoded.size > MAX_BG_OUTPUT_BYTES && quality >= 46)

            if (encoded.isEmpty() || detectMagicByteMime(encoded) != "image/jpeg") {
                output.recycle()
                return ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
            }

            ImageProcessResult.EncodedAvatar(jpegBytes = encoded, previewBitmap = output)
        } catch (_: Throwable) {
            ImageProcessResult.Rejected(PhotoErrorReason.INVALID_FORMAT)
        }
    }

    fun detectMagicByteMime(bytes: ByteArray): String? {
        if (bytes.size < 12) return null
        // JPEG: FF D8 FF
        if ((bytes[0].toInt() and 0xFF) == 0xFF &&
            (bytes[1].toInt() and 0xFF) == 0xD8 &&
            (bytes[2].toInt() and 0xFF) == 0xFF
        ) {
            return "image/jpeg"
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0].toInt() and 0xFF) == 0x89 &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return "image/png"
        }
        // WebP: RIFF....WEBP
        if (bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        ) {
            return "image/webp"
        }
        return null
    }

    private fun normalizeMime(mime: String): String =
        if (mime == "image/jpg") "image/jpeg" else mime

    private fun resolveExtension(resolver: ContentResolver, uri: Uri): String? {
        val last = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase(Locale.US)
        if (!last.isNullOrBlank() && last.length <= 5 && last.all { it.isLetterOrDigit() }) {
            return last
        }
        val mime = resolver.getType(uri) ?: return null
        return MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.lowercase(Locale.US)
    }

    private fun readBoundedBytes(resolver: ContentResolver, uri: Uri, maxBytes: Int): ByteArray? {
        resolver.openInputStream(uri)?.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read == -1) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
        return null
    }

    private fun calculateSampleSize(width: Int, height: Int, maxEdge: Int): Int {
        var sample = 1
        val largest = maxOf(width, height)
        while ((largest / sample) > maxEdge * 2) {
            sample *= 2
        }
        return sample
    }

    private fun readOrientationDegrees(bytes: ByteArray): Float {
        return runCatching {
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
    }
}
