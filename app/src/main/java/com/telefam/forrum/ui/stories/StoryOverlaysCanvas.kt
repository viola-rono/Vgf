package com.telefam.forrum.ui.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.stories.StoryCatalog
import com.telefam.forrum.data.stories.StoryOverlay
import com.telefam.forrum.ui.icons.LucideIcons
import kotlin.math.roundToInt

fun storyFontFamily(fontId: String?): FontFamily = when (fontId) {
    "serif" -> FontFamily.Serif
    "mono" -> FontFamily.Monospace
    "cursive" -> FontFamily.Cursive
    else -> FontFamily.SansSerif
}

fun storyFontWeight(fontId: String?): FontWeight = when (fontId) {
    "display" -> FontWeight.ExtraBold
    "inter" -> FontWeight.SemiBold
    else -> FontWeight.Bold
}

/**
 * Shared overlay layer used by both Create Story (pinch-to-zoom, free drag, × remove)
 * and Story Viewer (read-only playback with transparent autoplay Klipdrop stickers).
 */
@Composable
fun StoryOverlaysLayer(
    overlays: List<StoryOverlay>,
    editable: Boolean,
    onUpdateOverlay: (StoryOverlay) -> Unit = {},
    onRemoveOverlay: (String) -> Unit = {},
    onEditTextOverlay: (StoryOverlay) -> Unit = {},
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val boxH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

        overlays.forEach { overlay ->
            val centerX = overlay.x.coerceIn(0.08f, 0.92f) * boxW
            val centerY = overlay.y.coerceIn(0.08f, 0.92f) * boxH
            val gestureModifier = if (editable) {
                Modifier.pointerInput(overlay.id, boxW, boxH) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextX = (overlay.x + pan.x / boxW).coerceIn(0.08f, 0.92f)
                        val nextY = (overlay.y + pan.y / boxH).coerceIn(0.08f, 0.92f)
                        val nextScale = StoryCatalog.clampOverlayScale(overlay.scale * zoom)
                        onUpdateOverlay(overlay.copy(x = nextX, y = nextY, scale = nextScale))
                    }
                }
            } else {
                Modifier
            }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (centerX - with(density) { 80.dp.toPx() }).roundToInt(),
                            (centerY - with(density) { 48.dp.toPx() }).roundToInt()
                        )
                    }
                    .then(gestureModifier)
                    .graphicsLayer {
                        scaleX = StoryCatalog.clampOverlayScale(overlay.scale)
                        scaleY = StoryCatalog.clampOverlayScale(overlay.scale)
                        rotationZ = overlay.rotationDeg
                    }
                    .testTag("story_overlay_${overlay.id}"),
                contentAlignment = Alignment.Center
            ) {
                if (overlay.type == "STICKER" && !overlay.stickerUrl.isNullOrBlank()) {
                    // Transparent autoplay sticker via Coil GIF/WebP decoder
                    AsyncImage(
                        model = overlay.stickerUrl,
                        contentDescription = "Sticker",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(124.dp)
                            .background(Color.Transparent)
                    )
                } else if (overlay.type == "TEXT" && !overlay.text.isNullOrBlank()) {
                    val textColor = StoryCatalog.hexToColor(overlay.textColorHex, Color.White)
                    val bgHex = overlay.bgColorHex
                    val bgColor = if (!bgHex.isNullOrBlank() && bgHex != "none") {
                        StoryCatalog.hexToColor(bgHex, Color.Transparent)
                    } else {
                        Color.Transparent
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(bgColor)
                            .then(if (editable) Modifier.clickable { onEditTextOverlay(overlay) } else Modifier)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = overlay.text,
                            color = textColor,
                            fontFamily = storyFontFamily(overlay.fontId),
                            fontWeight = storyFontWeight(overlay.fontId),
                            fontSize = 22.sp,
                            lineHeight = 27.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if (editable) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(48.dp)
                            .clickable { onRemoveOverlay(overlay.id) }
                            .testTag("remove_overlay_${overlay.id}"),
                        contentAlignment = Alignment.TopEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .background(Color.Black.copy(alpha = 0.78f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LucideIcons.X,
                                contentDescription = "Remove",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
