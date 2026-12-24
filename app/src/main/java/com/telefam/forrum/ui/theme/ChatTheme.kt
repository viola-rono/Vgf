package com.telefam.forrum.ui.theme

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.example.R

enum class ChatThemeId(
    val storageKey: String,
    val label: String
) {
    CLASSIC("classic", "Classic"),
    EMBER("ember", "Ember"),
    ROSE("rose", "Rose"),
    AURORA("aurora", "Aurora");

    @DrawableRes
    fun drawableRes(isDark: Boolean): Int = when (this) {
        CLASSIC -> if (isDark) R.drawable.bg_chat_doodle_dark else R.drawable.bg_chat_doodle_light
        EMBER -> if (isDark) R.drawable.bg_chat_ember_dark else R.drawable.bg_chat_ember_light
        ROSE -> if (isDark) R.drawable.bg_chat_rose_dark else R.drawable.bg_chat_rose_light
        AURORA -> R.drawable.bg_chat_aurora_light
    }

    /**
     * Aurora bundles the high-res light artwork and uses a hue-preserving dark-mode
     * color matrix in Dark theme so white becomes pure OLED black while preserving
     * the exact violet and electric-blue doodle hues.
     */
    fun needsDarkHueInvert(isDark: Boolean): Boolean = this == AURORA && isDark

    fun colors(isDark: Boolean): ChatThemeColors = when (this) {
        CLASSIC -> if (isDark) {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFFFF4D8D),
                    Color(0xFFD936A8),
                    Color(0xFF7B42F6),
                    Color(0xFF2D7FF9)
                ),
                incomingSurface = Color(0xFF1F1F26),
                incomingText = Color(0xFFF5F5F7),
                outgoingText = Color.White,
                accent = Color(0xFF7B42F6)
            )
        } else {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFFFF4D8D),
                    Color(0xFFD936A8),
                    Color(0xFF7B42F6),
                    Color(0xFF2D7FF9)
                ),
                incomingSurface = Color(0xFFFFFFFF),
                incomingText = Color(0xFF141418),
                outgoingText = Color.White,
                accent = Color(0xFF7B42F6)
            )
        }

        EMBER -> if (isDark) {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFFFF9500),
                    Color(0xFFFF6A00),
                    Color(0xFFF04400),
                    Color(0xFFC92A00)
                ),
                incomingSurface = Color(0xFF1E1610),
                incomingText = Color(0xFFFFF4EB),
                outgoingText = Color.White,
                accent = Color(0xFFFF6A00)
            )
        } else {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFFFF7A00),
                    Color(0xFFFF5E00),
                    Color(0xFFF54200),
                    Color(0xFFD93600)
                ),
                incomingSurface = Color(0xFFFFF5EC),
                incomingText = Color(0xFF1C1510),
                outgoingText = Color.White,
                accent = Color(0xFFFF6A00)
            )
        }

        ROSE -> if (isDark) {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFFFF2D92),
                    Color(0xFFE6177A),
                    Color(0xFFC71585),
                    Color(0xFF9B146B)
                ),
                incomingSurface = Color(0xFF1F1218),
                incomingText = Color(0xFFFFF0F6),
                outgoingText = Color.White,
                accent = Color(0xFFFF2D92)
            )
        } else {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFFFF3B9A),
                    Color(0xFFF01D7E),
                    Color(0xFFDC146D),
                    Color(0xFFB8105E)
                ),
                incomingSurface = Color(0xFFFFF2F7),
                incomingText = Color(0xFF1E1117),
                outgoingText = Color.White,
                accent = Color(0xFFFF2D92)
            )
        }

        AURORA -> if (isDark) {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFF8A2BE2),
                    Color(0xFF6C3BF5),
                    Color(0xFF4455F7),
                    Color(0xFF1E7CFF)
                ),
                incomingSurface = Color(0xFF151626),
                incomingText = Color(0xFFF2F4FF),
                outgoingText = Color.White,
                accent = Color(0xFF6C3BF5)
            )
        } else {
            ChatThemeColors(
                scrollStops = listOf(
                    Color(0xFF9333EA),
                    Color(0xFF6D28D9),
                    Color(0xFF2563EB),
                    Color(0xFF0284C7)
                ),
                incomingSurface = Color(0xFFF4F5FF),
                incomingText = Color(0xFF131424),
                outgoingText = Color.White,
                accent = Color(0xFF6C3BF5)
            )
        }
    }

    companion object {
        fun fromStorageKey(raw: String?): ChatThemeId =
            entries.firstOrNull { it.storageKey.equals(raw, ignoreCase = true) } ?: CLASSIC
    }
}

data class ChatThemeColors(
    val scrollStops: List<Color>,
    val incomingSurface: Color,
    val incomingText: Color,
    val outgoingText: Color,
    val accent: Color
) {
    /**
     * Smoothly interpolates across the theme's 4 vertical scroll stops.
     */
    fun scrollColor(fraction: Float): Color {
        require(scrollStops.isNotEmpty()) { "scrollStops must not be empty" }
        if (scrollStops.size == 1) return scrollStops[0]
        val t = fraction.coerceIn(0f, 1f)
        val segments = scrollStops.size - 1
        val scaled = t * segments
        val idx = scaled.toInt().coerceIn(0, segments - 1)
        val local = (scaled - idx).coerceIn(0f, 1f)
        return lerp(scrollStops[idx], scrollStops[idx + 1], local)
    }
}

/**
 * Single-pass hue-preserving dark inversion matrix:
 * turns pure white (255,255,255) into OLED black (0,0,0), keeps charcoal outlines soft
 * silver-slate, and preserves exact violet/blue hues (unlike raw RGB inversion).
 */
fun buildDarkHueInvertColorFilter(): ColorMatrixColorFilter {
    val invertHue = ColorMatrix(
        floatArrayOf(
            0.3333f, -0.6667f, -0.6667f, 0f, 255f,
            -0.6667f, 0.3333f, -0.6667f, 0f, 255f,
            -0.6667f, -0.6667f, 0.3333f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    val softScale = ColorMatrix().apply { setScale(0.92f, 0.92f, 0.92f, 1f) }
    invertHue.postConcat(softScale)
    return ColorMatrixColorFilter(invertHue)
}
