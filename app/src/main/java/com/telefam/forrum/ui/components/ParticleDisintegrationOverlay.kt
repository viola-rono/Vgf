package com.telefam.forrum.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import com.telefam.forrum.data.chat.MessageContentKind
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class DisintegrationParticle(
    val startX: Float, // 0..1 normalized
    val startY: Float, // 0..1 normalized
    val vx: Float,     // drift velocity X (normalized/px factor)
    val vy: Float,     // drift velocity Y
    val radiusDp: Float,
    val color: Color,
    val delayFraction: Float, // 0..0.32 edge-to-center stagger
    val square: Boolean
)

/**
 * Wraps a message bubble and plays a smooth 400–700 ms Telegram-style particle disintegration
 * animation when `disintegrating` becomes true:
 * - Text: fine dust particles drifting smoothly into the background (~520 ms)
 * - Stickers / GIFs: dense burst of colorful micro-fragments (~620 ms)
 * - Voice / Clips: soft fading wave particles (~560 ms)
 */
@Composable
fun DisintegratingMessageContainer(
    messageKey: String,
    contentKind: String,
    baseColor: Color,
    isDisintegrating: Boolean,
    modifier: Modifier = Modifier,
    onCompleted: () -> Unit = {},
    content: @Composable () -> Unit
) {
    if (!isDisintegrating) {
        Box(modifier = modifier) { content() }
        return
    }

    val context = LocalContext.current
    val reducedMotion = remember(context) {
        runCatching { ValueAnimator.getDurationScale() == 0f }.getOrDefault(false)
    }

    val isStickerOrGif = contentKind.equals(MessageContentKind.STICKER.wireValue, true) ||
        contentKind.equals(MessageContentKind.GIF.wireValue, true)
    val isVoice = contentKind.equals(MessageContentKind.VOICE.wireValue, true) ||
        contentKind.equals(MessageContentKind.VOICE_VIEW_ONCE.wireValue, true)

    val durationMs = when {
        reducedMotion -> 240
        isStickerOrGif -> 620
        isVoice -> 560
        else -> 520
    }

    val progress = remember(messageKey) { Animatable(0f) }

    val particles = remember(messageKey, contentKind, baseColor) {
        val rng = Random(messageKey.hashCode())
        val count = when {
            reducedMotion -> 0
            isStickerOrGif -> 180
            isVoice -> 110
            else -> 130
        }
        val palette = if (isStickerOrGif) {
            listOf(
                baseColor,
                Color(0xFFFF6B6B),
                Color(0xFFFFD166),
                Color(0xFF06D6A0),
                Color(0xFF4ECDC4),
                Color(0xFFA78BFA),
                Color.White.copy(alpha = 0.85f)
            )
        } else {
            listOf(
                baseColor,
                baseColor.copy(alpha = 0.82f),
                Color.White.copy(alpha = 0.72f),
                baseColor.copy(alpha = 0.55f)
            )
        }
        List(count) {
            val sx = rng.nextFloat()
            val sy = rng.nextFloat()
            val angle = rng.nextFloat() * (2f * Math.PI.toFloat())
            val speed = when {
                isStickerOrGif -> 35f + rng.nextFloat() * 145f
                isVoice -> 18f + rng.nextFloat() * 75f
                else -> 22f + rng.nextFloat() * 92f
            }
            val driftUpBias = if (isStickerOrGif) -28f else -42f
            DisintegrationParticle(
                startX = sx,
                startY = sy,
                vx = cos(angle) * speed,
                vy = sin(angle) * speed * 0.65f + driftUpBias,
                radiusDp = when {
                    isStickerOrGif -> 1.2f + rng.nextFloat() * 2.4f
                    isVoice -> 1.4f + rng.nextFloat() * 2.2f
                    else -> 1.0f + rng.nextFloat() * 1.9f
                },
                color = palette[rng.nextInt(palette.size)],
                delayFraction = (1f - sx) * 0.24f + rng.nextFloat() * 0.12f,
                square = isStickerOrGif && rng.nextBoolean()
            )
        }
    }

    LaunchedEffect(messageKey, isDisintegrating) {
        if (isDisintegrating) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durationMs, easing = LinearOutSlowInEasing)
            )
            onCompleted()
        }
    }

    val p = progress.value
    Box(modifier = modifier) {
        // Original content dissolves smoothly into dust during the first 45% of the animation.
        Box(
            modifier = Modifier.graphicsLayer {
                val fade = (1f - p * 2.4f).coerceIn(0f, 1f)
                alpha = fade
                val s = if (reducedMotion) 1f - p * 0.08f else 1f - p * 0.04f
                scaleX = s
                scaleY = s
            }
        ) {
            content()
        }

        if (!reducedMotion && particles.isNotEmpty()) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val densityScale = density
                val gravity = if (isStickerOrGif) 68f * densityScale else 26f * densityScale
                for (pt in particles) {
                    val localT = ((p - pt.delayFraction) / (1f - pt.delayFraction)).coerceIn(0f, 1f)
                    if (localT <= 0f || localT >= 1f) continue
                    val alpha = (1f - localT * localT).coerceIn(0f, 1f)
                    val cx = pt.startX * w + pt.vx * densityScale * localT
                    val cy = pt.startY * h + pt.vy * densityScale * localT + 0.5f * gravity * localT * localT
                    val r = pt.radiusDp * densityScale * (1f - localT * 0.45f).coerceAtLeast(0.4f)
                    val drawColor = pt.color.copy(alpha = pt.color.alpha * alpha)
                    if (pt.square) {
                        drawRect(
                            color = drawColor,
                            topLeft = Offset(cx - r, cy - r),
                            size = Size(r * 2f, r * 2f)
                        )
                    } else {
                        drawCircle(
                            color = drawColor,
                            radius = r,
                            center = Offset(cx, cy)
                        )
                    }
                }
            }
        }
    }
}
