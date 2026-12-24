package com.telefam.forrum.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.telefam.forrum.ui.theme.ChatThemeId
import com.telefam.forrum.ui.theme.buildDarkHueInvertColorFilter

enum class ChatBackgroundMode {
    CROP_TO_FILL,
    MIRROR_TILE
}

/**
 * Pure layout math for adapting the 841x1870 (~9:20) Telefam chat doodle wallpaper
 * across compact phones, tall phones, foldables, tablets, and landscape orientations.
 */
object ChatBackgroundLayoutMath {
    const val PORTRAIT_MAX_ASPECT_RATIO = 0.62f
    const val REFERENCE_TILE_WIDTH_DP = 412f
    const val LIGHT_SCRIM_ALPHA = 0.12f
    const val DARK_SCRIM_ALPHA = 0.16f
    const val HIGH_CONTRAST_SCRIM_BOOST = 0.10f

    fun selectMode(widthPx: Float, heightPx: Float): ChatBackgroundMode {
        if (widthPx <= 0f || heightPx <= 0f) return ChatBackgroundMode.CROP_TO_FILL
        val ratio = widthPx / heightPx
        return if (ratio <= PORTRAIT_MAX_ASPECT_RATIO) {
            ChatBackgroundMode.CROP_TO_FILL
        } else {
            ChatBackgroundMode.MIRROR_TILE
        }
    }

    /**
     * Computes uniform scale for centered crop-to-fill on portrait phones.
     */
    fun cropScale(
        bitmapWidth: Int,
        bitmapHeight: Int,
        containerWidth: Float,
        containerHeight: Float
    ): Float {
        if (bitmapWidth <= 0 || bitmapHeight <= 0 || containerWidth <= 0f || containerHeight <= 0f) {
            return 1f
        }
        return maxOf(containerWidth / bitmapWidth, containerHeight / bitmapHeight)
    }

    /**
     * Computes uniform tile scale for seamless mirror tiling on wide/square screens
     * so doodle stroke density stays consistent with portrait phones.
     */
    fun tileScale(
        bitmapWidth: Int,
        containerWidth: Float,
        density: Float
    ): Float {
        if (bitmapWidth <= 0 || density <= 0f) return 1f
        val targetTileWidthPx = minOf(
            maxOf(containerWidth, 1f),
            REFERENCE_TILE_WIDTH_DP * density
        )
        return targetTileWidthPx / bitmapWidth
    }

    fun scrimAlpha(isDarkTheme: Boolean, highContrast: Boolean = false): Float {
        val base = if (isDarkTheme) DARK_SCRIM_ALPHA else LIGHT_SCRIM_ALPHA
        return (base + if (highContrast) HIGH_CONTRAST_SCRIM_BOOST else 0f).coerceIn(0f, 0.45f)
    }
}

/**
 * Reusable stationary chat wallpaper layer ready for the future Chats screen.
 * Automatically switches between Light and Dark stored doodle PNGs based on the
 * active MaterialTheme color scheme and adapts cleanly across all device ratios.
 *
 * Apply behind the scrolling message list (outside IME padding) so opening the
 * keyboard never squashes or jumps the background artwork.
 */
@Composable
fun ChatBackgroundLayer(
    modifier: Modifier = Modifier,
    chatTheme: ChatThemeId = ChatThemeId.CLASSIC,
    highContrast: Boolean = false
) {
    val context = LocalContext.current
    val baseColor = MaterialTheme.colorScheme.background
    val isDarkTheme = baseColor.luminance() < 0.5f
    val drawableRes = chatTheme.drawableRes(isDarkTheme)
    val needsDarkHueInvert = chatTheme.needsDarkHueInvert(isDarkTheme)

    val bitmap: Bitmap? = remember(context.applicationContext, drawableRes) {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        runCatching {
            BitmapFactory.decodeResource(context.resources, drawableRes, options)
        }.getOrNull()
    }

    val darkHueInvertFilter = remember { buildDarkHueInvertColorFilter() }

    val shaderPaint = remember(bitmap, needsDarkHueInvert) {
        bitmap?.let { bmp ->
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(bmp, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR)
                colorFilter = if (needsDarkHueInvert) darkHueInvertFilter else null
            }
        }
    }
    val shaderMatrix = remember { Matrix() }
    val scrimColor = baseColor.copy(
        alpha = ChatBackgroundLayoutMath.scrimAlpha(
            isDarkTheme = isDarkTheme,
            highContrast = highContrast
        )
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
    ) {
        if (bitmap != null && shaderPaint != null) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val mode = ChatBackgroundLayoutMath.selectMode(size.width, size.height)
                shaderMatrix.reset()
                if (mode == ChatBackgroundMode.CROP_TO_FILL) {
                    val scale = ChatBackgroundLayoutMath.cropScale(
                        bitmapWidth = bitmap.width,
                        bitmapHeight = bitmap.height,
                        containerWidth = size.width,
                        containerHeight = size.height
                    )
                    val dx = (size.width - bitmap.width * scale) * 0.5f
                    val dy = (size.height - bitmap.height * scale) * 0.5f
                    shaderMatrix.setScale(scale, scale)
                    shaderMatrix.postTranslate(dx, dy)
                } else {
                    val scale = ChatBackgroundLayoutMath.tileScale(
                        bitmapWidth = bitmap.width,
                        containerWidth = size.width,
                        density = 1.dp.toPx()
                    )
                    shaderMatrix.setScale(scale, scale)
                }
                shaderPaint.shader?.setLocalMatrix(shaderMatrix)
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, shaderPaint)
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(scrimColor)
        )
    }
}
