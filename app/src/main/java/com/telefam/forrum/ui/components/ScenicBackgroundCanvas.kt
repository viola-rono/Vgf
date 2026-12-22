package com.telefam.forrum.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.sin

/**
 * Procedural animated scenic hero banner matching the uploaded Owner Profile aesthetic:
 * twilight sunset sky, slowly rising golden sun with radial glow, drifting parallax clouds,
 * layered mountain silhouettes, shimmering ocean reflection, and pine forest framing.
 */
@Composable
fun ScenicBackgroundCanvas(
    reducedMotion: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "scenic_hero")

    val sunProgress by if (reducedMotion) {
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0.55f) }
    } else {
        transition.animateFloat(
            initialValue = 0.08f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22_000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "rising_sun"
        )
    }

    val cloudDrift by if (reducedMotion) {
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0.2f) }
    } else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 36_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "cloud_drift"
        )
    }

    val waterShimmer by if (reducedMotion) {
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    } else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5_200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "water_shimmer"
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val horizonY = h * 0.58f

        // 1. Vibrant sunset/sunrise sky gradient
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF2E236C),
                    Color(0xFF7B2869),
                    Color(0xFFD93F42),
                    Color(0xFFFF8F24),
                    Color(0xFFFFE57F)
                ),
                startY = 0f,
                endY = horizonY * 1.15f
            ),
            size = Size(w, horizonY * 1.1f)
        )

        // 2. Slowly rising sun & atmospheric glow behind mountains
        val sunX = w * 0.37f
        val sunY = horizonY + h * 0.08f - (sunProgress * h * 0.24f)
        val glowRadius = maxOf(w, h) * 0.42f

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF8C4).copy(alpha = 0.92f),
                    Color(0xFFFFB74D).copy(alpha = 0.55f),
                    Color(0xFFFF5722).copy(alpha = 0.22f),
                    Color.Transparent
                ),
                center = Offset(sunX, sunY),
                radius = glowRadius
            ),
            radius = glowRadius,
            center = Offset(sunX, sunY)
        )

        // Crisp sun disc
        drawCircle(
            color = Color(0xFFFFFDF0),
            radius = h * 0.09f,
            center = Offset(sunX, sunY)
        )

        // 3. Soft drifting parallax clouds across upper sky
        drawCloudBand(w, h, cloudDrift, yRatio = 0.19f, scale = 1.0f, alpha = 0.50f, color = Color(0xFFFFAB76))
        drawCloudBand(w, h, (cloudDrift + 0.48f) % 1f, yRatio = 0.30f, scale = 0.85f, alpha = 0.42f, color = Color(0xFFFF8A80))
        drawCloudBand(w, h, (cloudDrift + 0.78f) % 1f, yRatio = 0.13f, scale = 0.70f, alpha = 0.32f, color = Color(0xFFD7A1FF))

        // 4. Distant hazy mountain ridge
        val farMountains = Path().apply {
            moveTo(0f, horizonY)
            lineTo(w * 0.16f, horizonY - h * 0.10f)
            lineTo(w * 0.31f, horizonY - h * 0.04f)
            lineTo(w * 0.48f, horizonY - h * 0.13f)
            lineTo(w * 0.62f, horizonY - h * 0.07f)
            lineTo(w * 0.79f, horizonY - h * 0.22f)
            lineTo(w * 0.94f, horizonY - h * 0.12f)
            lineTo(w, horizonY - h * 0.16f)
            lineTo(w, horizonY + 4f)
            lineTo(0f, horizonY + 4f)
            close()
        }
        drawPath(
            path = farMountains,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFF5D3A8E).copy(alpha = 0.88f), Color(0xFF9C4D8C).copy(alpha = 0.85f)),
                startY = horizonY - h * 0.24f,
                endY = horizonY
            )
        )

        // 5. Prominent right-side alpine peak matching screenshot silhouette
        val mainPeak = Path().apply {
            moveTo(w * 0.44f, horizonY + 2f)
            lineTo(w * 0.57f, horizonY - h * 0.12f)
            lineTo(w * 0.67f, horizonY - h * 0.19f)
            lineTo(w * 0.76f, horizonY - h * 0.28f)
            lineTo(w * 0.84f, horizonY - h * 0.21f)
            lineTo(w * 0.95f, horizonY - h * 0.14f)
            lineTo(w, horizonY - h * 0.10f)
            lineTo(w, horizonY + 2f)
            close()
        }
        drawPath(
            path = mainPeak,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF34245C), Color(0xFF211640)),
                start = Offset(w * 0.55f, horizonY - h * 0.28f),
                end = Offset(w * 0.95f, horizonY)
            )
        )
        // Subtle sunlit ridge highlight
        val ridgeHighlight = Path().apply {
            moveTo(w * 0.44f, horizonY)
            lineTo(w * 0.57f, horizonY - h * 0.12f)
            lineTo(w * 0.67f, horizonY - h * 0.19f)
            lineTo(w * 0.76f, horizonY - h * 0.28f)
            lineTo(w * 0.70f, horizonY - h * 0.15f)
            lineTo(w * 0.58f, horizonY - h * 0.06f)
            close()
        }
        drawPath(
            path = ridgeHighlight,
            color = Color(0xFFFF8F6B).copy(alpha = 0.24f)
        )

        // 6. Ocean / lake reflection base
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFFFFA74F),
                    Color(0xFFE05263),
                    Color(0xFF5A2A6A),
                    Color(0xFF1E1940)
                ),
                startY = horizonY,
                endY = h
            ),
            topLeft = Offset(0f, horizonY),
            size = Size(w, h - horizonY)
        )

        // 7. Shimmering golden sun reflection ripples on the water
        val rippleCount = 12
        for (i in 0 until rippleCount) {
            val t = i.toFloat() / (rippleCount - 1).coerceAtLeast(1)
            val ry = horizonY + 5f + t * (h - horizonY) * 0.72f
            val wave = sin(waterShimmer + i * 0.9f) * (w * 0.018f)
            val halfWidth = w * (0.045f + t * 0.11f) + wave * 0.5f
            val alpha = (0.85f - t * 0.52f).coerceIn(0.15f, 0.85f)
            drawRect(
                color = if (i % 2 == 0) Color(0xFFFFF3B0).copy(alpha = alpha) else Color(0xFFFF9E44).copy(alpha = alpha * 0.85f),
                topLeft = Offset(sunX - halfWidth + wave, ry),
                size = Size(halfWidth * 2f, (2.2f + t * 3.5f))
            )
        }

        // 8. Foreground rolling hills & pine forest framing left and right edges
        val leftHill = Path().apply {
            moveTo(0f, h)
            lineTo(0f, h * 0.68f)
            quadraticTo(w * 0.18f, h * 0.62f, w * 0.34f, h * 0.88f)
            lineTo(w * 0.38f, h)
            close()
        }
        drawPath(leftHill, color = Color(0xFF182419))

        val rightHill = Path().apply {
            moveTo(w, h)
            lineTo(w, h * 0.64f)
            quadraticTo(w * 0.74f, h * 0.68f, w * 0.46f, h * 0.93f)
            lineTo(w * 0.42f, h)
            close()
        }
        drawPath(rightHill, color = Color(0xFF152216))

        // Left pine silhouettes
        drawPineTree(x = w * 0.03f, baseY = h * 0.80f, height = h * 0.42f, color = Color(0xFF0E170E))
        drawPineTree(x = w * 0.085f, baseY = h * 0.78f, height = h * 0.36f, color = Color(0xFF142114))
        drawPineTree(x = w * 0.145f, baseY = h * 0.82f, height = h * 0.28f, color = Color(0xFF1A2A17))
        drawPineTree(x = w * 0.21f, baseY = h * 0.86f, height = h * 0.22f, color = Color(0xFF121C11))

        // Right pine silhouettes
        drawPineTree(x = w * 0.96f, baseY = h * 0.76f, height = h * 0.44f, color = Color(0xFF0D160D))
        drawPineTree(x = w * 0.89f, baseY = h * 0.78f, height = h * 0.34f, color = Color(0xFF142214))
        drawPineTree(x = w * 0.82f, baseY = h * 0.82f, height = h * 0.26f, color = Color(0xFF1C2E19))
        drawPineTree(x = w * 0.74f, baseY = h * 0.86f, height = h * 0.19f, color = Color(0xFF121D11))
    }
}

private fun DrawScope.drawCloudBand(
    width: Float,
    height: Float,
    progress: Float,
    yRatio: Float,
    scale: Float,
    alpha: Float,
    color: Color
) {
    val span = width * 1.45f
    val centerX = (progress * span) - width * 0.22f
    val baseY = height * yRatio
    val cw = width * 0.22f * scale
    val ch = height * 0.055f * scale

    drawOval(
        color = color.copy(alpha = alpha),
        topLeft = Offset(centerX - cw * 0.6f, baseY),
        size = Size(cw * 1.2f, ch)
    )
    drawOval(
        color = color.copy(alpha = alpha * 0.88f),
        topLeft = Offset(centerX - cw * 0.35f, baseY - ch * 0.55f),
        size = Size(cw * 0.72f, ch * 1.05f)
    )
    drawOval(
        color = color.copy(alpha = alpha * 0.75f),
        topLeft = Offset(centerX + cw * 0.08f, baseY - ch * 0.35f),
        size = Size(cw * 0.65f, ch * 0.90f)
    )
}

private fun DrawScope.drawPineTree(
    x: Float,
    baseY: Float,
    height: Float,
    color: Color
) {
    val tiers = 4
    val tierH = height / tiers
    for (i in 0 until tiers) {
        val ratio = 1f - (i.toFloat() / tiers) * 0.58f
        val halfW = height * 0.16f * ratio
        val tierBottom = baseY - i * tierH * 0.68f
        val tierTop = tierBottom - tierH * 1.15f
        val path = Path().apply {
            moveTo(x, tierTop)
            lineTo(x - halfW, tierBottom)
            lineTo(x + halfW, tierBottom)
            close()
        }
        drawPath(path, color = color)
    }
    // Trunk
    drawRect(
        color = color,
        topLeft = Offset(x - height * 0.025f, baseY - height * 0.06f),
        size = Size(height * 0.05f, height * 0.14f)
    )
}
