package com.telefam.forrum.ui.components

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Auto-scales particle disintegration grid density by device memory class so
 * low-end and high-end Android phones both stay smooth around 60fps.
 */
object ParticleDensityPolicy {
    data class GridSpec(val cols: Int, val rows: Int) {
        val totalParticles: Int get() = cols * rows
    }

    fun selectGrid(isLowRamDevice: Boolean, memoryClassMb: Int): GridSpec {
        return when {
            isLowRamDevice || memoryClassMb <= 128 -> GridSpec(cols = 30, rows = 18) // 540 particles
            memoryClassMb <= 256 -> GridSpec(cols = 42, rows = 24) // 1,008 particles
            else -> GridSpec(cols = 54, rows = 30) // 1,620 particles
        }
    }

    fun isReducedMotionEnabled(context: Context): Boolean {
        return runCatching {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        }.getOrDefault(false)
    }
}

/**
 * Pre-allocated flat buffer holding exact RGB pixel samples from an outgoing photo
 * and deterministic dispersion trajectories for zero-allocation per-frame rendering.
 */
class PixelParticleBuffer(
    val cols: Int,
    val rows: Int,
    val colors: IntArray,
    val normX: FloatArray,
    val normY: FloatArray,
    val velX: FloatArray,
    val velY: FloatArray,
    val spinDelay: FloatArray,
    val sizeJitter: FloatArray
) {
    val count: Int = cols * rows

    companion object {
        fun sampleFromBitmap(bitmap: Bitmap, grid: ParticleDensityPolicy.GridSpec): PixelParticleBuffer {
            val cols = grid.cols
            val rows = grid.rows
            val count = cols * rows

            val scaled = Bitmap.createScaledBitmap(bitmap, cols, rows, true)
            val pixels = IntArray(count)
            scaled.getPixels(pixels, 0, cols, 0, 0, cols, rows)
            if (scaled !== bitmap) {
                scaled.recycle()
            }

            val normX = FloatArray(count)
            val normY = FloatArray(count)
            val velX = FloatArray(count)
            val velY = FloatArray(count)
            val spinDelay = FloatArray(count)
            val sizeJitter = FloatArray(count)

            val rng = Random(pixels.hashCode() xor count)
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val idx = r * cols + c
                    val nx = (c + 0.5f) / cols
                    val ny = (r + 0.5f) / rows
                    normX[idx] = nx
                    normY[idx] = ny

                    // Radial burst mixed with gentle upward drift so photo shatters organically
                    val dx = nx - 0.5f
                    val dy = ny - 0.45f
                    val angle = kotlin.math.atan2(dy.toDouble(), dx.toDouble()).toFloat() +
                        (rng.nextFloat() - 0.5f) * 0.9f
                    val speed = 0.22f + rng.nextFloat() * 0.58f
                    velX[idx] = cos(angle) * speed + 0.08f
                    velY[idx] = sin(angle) * speed - (0.12f + rng.nextFloat() * 0.20f)
                    spinDelay[idx] = (nx * 0.24f) + rng.nextFloat() * 0.14f
                    sizeJitter[idx] = 0.85f + rng.nextFloat() * 0.45f
                }
            }

            return PixelParticleBuffer(
                cols = cols,
                rows = rows,
                colors = pixels,
                normX = normX,
                normY = normY,
                velX = velX,
                velY = velY,
                spinDelay = spinDelay,
                sizeJitter = sizeJitter
            )
        }
    }
}

/**
 * Owner Profile hero background renderer:
 * - 0 uploaded photos: live procedural animated scenic canvas.
 * - 1 uploaded photo: steady full-bleed banner photo.
 * - 2..5 uploaded photos: holds each photo for 5 seconds, then breaks the outgoing photo
 *   into exact-pixel particles while revealing the incoming photo underneath.
 */
@Composable
fun ParticleCarouselBanner(
    photos: List<Bitmap>,
    modifier: Modifier = Modifier,
    holdDurationMs: Long = 5_000L,
    transitionDurationMs: Int = 950
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { ParticleDensityPolicy.isReducedMotionEnabled(context) }
    val gridSpec = remember(context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        ParticleDensityPolicy.selectGrid(
            isLowRamDevice = am?.isLowRamDevice ?: false,
            memoryClassMb = am?.memoryClass ?: 192
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (photos.isEmpty()) {
            ScenicBackgroundCanvas(reducedMotion = reducedMotion, modifier = Modifier.fillMaxSize())
            return@Box
        }

        if (photos.size == 1) {
            val single = remember(photos[0]) { photos[0].asImageBitmap() }
            Image(
                bitmap = single,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            return@Box
        }

        var currentIndex by remember(photos.size) { mutableIntStateOf(0) }
        var outgoingParticles by remember { mutableStateOf<PixelParticleBuffer?>(null) }
        val progress = remember { Animatable(1f) }
        val safeIndex = currentIndex % photos.size

        LaunchedEffect(photos, reducedMotion) {
            while (true) {
                delay(holdDurationMs)
                val prevIdx = currentIndex % photos.size
                val nextIdx = (prevIdx + 1) % photos.size
                val prevBitmap = photos[prevIdx]

                val sampled = if (!reducedMotion && !prevBitmap.isRecycled) {
                    withContext(Dispatchers.Default) {
                        runCatching { PixelParticleBuffer.sampleFromBitmap(prevBitmap, gridSpec) }.getOrNull()
                    }
                } else {
                    null
                }

                outgoingParticles = sampled
                currentIndex = nextIdx
                progress.snapTo(0f)
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = if (reducedMotion) 450 else transitionDurationMs,
                        easing = FastOutSlowInEasing
                    )
                )
                outgoingParticles = null
            }
        }

        val currentBitmap = photos[safeIndex]
        val currentImage = remember(currentBitmap) { currentBitmap.asImageBitmap() }

        // Incoming photo always renders cleanly underneath the disintegrating outgoing photo
        Image(
            bitmap = currentImage,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alpha = if (reducedMotion) progress.value else (0.35f + 0.65f * progress.value).coerceIn(0f, 1f),
            modifier = Modifier.fillMaxSize()
        )

        // Exact-pixel particle disintegration overlay
        val activeBuffer = outgoingParticles
        if (activeBuffer != null && progress.value < 1f) {
            val tGlobal = progress.value
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val baseCellW = w / activeBuffer.cols
                val baseCellH = h / activeBuffer.rows
                val count = activeBuffer.count

                for (i in 0 until count) {
                    val delayOffset = activeBuffer.spinDelay[i]
                    val localT = ((tGlobal - delayOffset) / (1f - delayOffset).coerceAtLeast(0.15f))
                        .coerceIn(0f, 1f)
                    val alpha = (1f - localT * localT).coerceIn(0f, 1f)
                    if (alpha <= 0.02f) continue

                    val travel = localT * localT
                    val px = activeBuffer.normX[i] * w + activeBuffer.velX[i] * w * 0.48f * travel
                    val py = activeBuffer.normY[i] * h + activeBuffer.velY[i] * h * 0.56f * travel +
                        (travel * travel * h * 0.14f) // gentle gravity fall

                    val shrink = (1f - localT * 0.55f) * activeBuffer.sizeJitter[i]
                    val pw = (baseCellW * shrink + 1f).coerceAtLeast(1.5f)
                    val ph = (baseCellH * shrink + 1f).coerceAtLeast(1.5f)

                    drawRect(
                        color = Color(activeBuffer.colors[i]).copy(alpha = alpha),
                        topLeft = Offset(px - pw / 2f, py - ph / 2f),
                        size = Size(pw, ph)
                    )
                }
            }
        }
    }
}
