package com.telefam.forrum.ui.stories

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.telefam.forrum.data.stories.StoryCatalog
import com.telefam.forrum.data.stories.StoryDraftSlide
import com.telefam.forrum.data.stories.StoryOverlay
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Real video trimmer pane for Create Story (Videos tab):
 * - Preserves video aspect ratio over dark ambient frame with ExoPlayer looping preview
 * - Extracts real timeline frames using MediaMetadataRetriever
 * - Draggable start & end handles enforcing max 2-minute (120s) auto-trim cap
 * - Allows cover text & Klipdrop transparent stickers on top of video
 */
@Composable
fun StoryVideoTrimmerPane(
    slide: StoryDraftSlide,
    overlays: List<StoryOverlay>,
    onTrimChanged: (startMs: Long, endMs: Long) -> Unit,
    onPickAnother: () -> Unit,
    onRemove: () -> Unit,
    onUpdateOverlay: (StoryOverlay) -> Unit,
    onRemoveOverlay: (String) -> Unit,
    onOpenCoverText: () -> Unit,
    onOpenStickers: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val totalMs = slide.durationMs.coerceAtLeast(1_000L)
    val startMs = slide.trimStartMs.coerceIn(0L, (totalMs - 1_000L).coerceAtLeast(0L))
    val endMs = slide.trimEndMs.coerceIn((startMs + 1_000L).coerceAtMost(totalMs), totalMs)
        .let { if (it - startMs > StoryCatalog.MAX_VIDEO_DURATION_MS) startMs + StoryCatalog.MAX_VIDEO_DURATION_MS else it }

    var frames by remember(slide.localUri) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var isPaused by remember { mutableStateOf(false) }

    val exoPlayer = remember(slide.localUri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(slide.localUri)))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }

    // Loop strictly within [startMs, endMs]
    LaunchedEffect(exoPlayer, startMs, endMs, isPaused) {
        exoPlayer.playWhenReady = !isPaused
        while (true) {
            if (!isPaused && exoPlayer.currentPosition >= endMs) {
                exoPlayer.seekTo(startMs)
            } else if (exoPlayer.currentPosition < startMs) {
                exoPlayer.seekTo(startMs)
            }
            delay(150L)
        }
    }

    // Extract 8 real timeline keyframes off the main thread
    LaunchedEffect(slide.localUri) {
        val extracted = withContext(Dispatchers.IO) {
            val out = mutableListOf<Bitmap>()
            val mmr = MediaMetadataRetriever()
            runCatching {
                mmr.setDataSource(context, Uri.parse(slide.localUri))
                val count = 8
                for (i in 0 until count) {
                    val timeUs = ((totalMs * i) / count.coerceAtLeast(1)) * 1_000L
                    mmr.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { raw ->
                        val scaled = Bitmap.createScaledBitmap(raw, 96, 128, true)
                        out.add(scaled)
                        if (scaled !== raw) raw.recycle()
                    }
                }
            }
            runCatching { mmr.release() }
            out
        }
        frames = extracted
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(350.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        player = exoPlayer
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { it.player = exoPlayer },
                modifier = Modifier.fillMaxSize()
            )

            StoryOverlaysLayer(
                overlays = overlays,
                editable = true,
                onUpdateOverlay = onUpdateOverlay,
                onRemoveOverlay = onRemoveOverlay
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(onClick = onOpenStickers) {
                        Icon(LucideIcons.Smile, contentDescription = "Stickers", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(onClick = onOpenCoverText) {
                        Icon(LucideIcons.Sparkles, contentDescription = "Add text", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.62f),
                    modifier = Modifier.size(44.dp)
                ) {
                    IconButton(onClick = onRemove, modifier = Modifier.testTag("remove_video_button")) {
                        Icon(LucideIcons.X, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .size(44.dp)
            ) {
                IconButton(onClick = { isPaused = !isPaused }) {
                    Icon(
                        imageVector = if (isPaused) LucideIcons.Play else LucideIcons.Pause,
                        contentDescription = if (isPaused) "Play" else "Pause",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
            ) {
                Text(
                    text = "${formatDuration(endMs - startMs)} / ${formatDuration(totalMs)}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Real frame-strip timeline trimmer with draggable handles
        val density = LocalDensity.current
        val trackHeight = 56.dp
        val handleWidth = 14.dp
        var startFrac by remember(startMs, totalMs) { mutableFloatStateOf((startMs.toFloat() / totalMs).coerceIn(0f, 0.95f)) }
        var endFrac by remember(endMs, totalMs) { mutableFloatStateOf((endMs.toFloat() / totalMs).coerceIn(0.05f, 1f)) }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isDark) Color(0xFF141418) else Color(0xFFE5E7EB))
                .testTag("story_video_trim_track")
        ) {
            val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val maxWindowFrac = (StoryCatalog.MAX_VIDEO_DURATION_MS.toFloat() / totalMs.toFloat()).coerceAtMost(1f)

            Row(modifier = Modifier.fillMaxSize()) {
                if (frames.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF27272A)))
                } else {
                    frames.forEach { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }

            // Dim excluded left & right regions
            val leftPx = (startFrac * widthPx).roundToInt()
            val rightPx = (endFrac * widthPx).roundToInt()
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(with(density) { leftPx.toDp() })
                    .background(Color.Black.copy(alpha = 0.6f))
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .align(Alignment.CenterEnd)
                    .width(with(density) { (widthPx - rightPx).coerceAtLeast(0f).toDp() })
                    .background(Color.Black.copy(alpha = 0.6f))
            )

            // Active crimson window border
            Box(
                modifier = Modifier
                    .offset { IntOffset(leftPx, 0) }
                    .width(with(density) { (rightPx - leftPx).coerceAtLeast(12f.toInt()).toDp() })
                    .fillMaxHeight()
                    .border(2.5.dp, TelefamRed, RoundedCornerShape(8.dp))
            )

            // Left handle
            Box(
                modifier = Modifier
                    .offset { IntOffset((leftPx - 12).coerceAtLeast(0), 0) }
                    .width(handleWidth + 18.dp)
                    .fillMaxHeight()
                    .pointerInput(totalMs, widthPx) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            val delta = dragAmount / widthPx
                            val nextStart = (startFrac + delta).coerceIn(0f, (endFrac - 0.04f).coerceAtLeast(0f))
                            startFrac = nextStart
                            val nextStartMs = (startFrac * totalMs).toLong()
                            val clampedEndMs = (endFrac * totalMs).toLong()
                                .coerceAtMost(nextStartMs + StoryCatalog.MAX_VIDEO_DURATION_MS)
                            endFrac = (clampedEndMs.toFloat() / totalMs).coerceIn(startFrac + 0.04f, 1f)
                            onTrimChanged(nextStartMs, clampedEndMs)
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .width(handleWidth)
                        .fillMaxHeight()
                        .background(TelefamRed, RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.width(2.5.dp).height(20.dp).background(Color.White, CircleShape))
                }
            }

            // Right handle
            Box(
                modifier = Modifier
                    .offset { IntOffset((rightPx - with(density) { (handleWidth + 14.dp).toPx() }).roundToInt().coerceAtLeast(0), 0) }
                    .width(handleWidth + 18.dp)
                    .fillMaxHeight()
                    .pointerInput(totalMs, widthPx) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            val delta = dragAmount / widthPx
                            val minEnd = (startFrac + 0.04f).coerceAtMost(1f)
                            val maxEnd = (startFrac + maxWindowFrac).coerceAtMost(1f)
                            endFrac = (endFrac + delta).coerceIn(minEnd, maxEnd)
                            onTrimChanged((startFrac * totalMs).toLong(), (endFrac * totalMs).toLong())
                        }
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .width(handleWidth)
                        .fillMaxHeight()
                        .background(TelefamRed, RoundedCornerShape(topEnd = 8.dp, bottomEnd = 8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(modifier = Modifier.width(2.5.dp).height(20.dp).background(Color.White, CircleShape))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(LucideIcons.Scissors, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(16.dp))
                Text(
                    text = if (totalMs > StoryCatalog.MAX_VIDEO_DURATION_MS) "Auto-trimmed to 2:00" else "Max 2:00 • 50 MB",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = CircleShape,
                color = if (isDark) Color(0xFF1F1F26) else Color(0xFFF3F4F6),
                onClick = onPickAnother,
                modifier = Modifier.height(40.dp).testTag("pick_another_video_button")
            ) {
                Box(modifier = Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text("Change", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
