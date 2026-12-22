package com.telefam.forrum.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.telefam.forrum.ui.theme.TelefamRed

@Composable
fun AvatarCropDialog(
    bitmap: Bitmap,
    onCancel: () -> Unit,
    onApplyCrop: (scale: Float, offsetXFraction: Float, offsetYFraction: Float) -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            shape = RoundedCornerShape(28.dp),
            color = Color(0xFF101014)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.crop_photo_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(16.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.Black)
                        .onSizeChanged { previewSize = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 4f)
                                val maxPanX = (size.width * (newScale - 1f)) / 2f
                                val maxPanY = (size.height * (newScale - 1f)) / 2f
                                scale = newScale
                                panX = if (maxPanX > 0f) (panX + pan.x).coerceIn(-maxPanX, maxPanX) else 0f
                                panY = if (maxPanY > 0f) (panY + pan.y).coerceIn(-maxPanY, maxPanY) else 0f
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = stringResource(R.string.cd_profile_photo),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = panX,
                                translationY = panY
                            )
                    )

                    // Circular crop mask overlay
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val diameter = minOf(size.width, size.height) * 0.90f
                        val radius = diameter / 2f
                        val circlePath = Path().apply {
                            addOval(
                                Rect(
                                    left = (size.width - diameter) / 2f,
                                    top = (size.height - diameter) / 2f,
                                    right = (size.width + diameter) / 2f,
                                    bottom = (size.height + diameter) / 2f
                                )
                            )
                        }
                        clipPath(circlePath, clipOp = ClipOp.Difference) {
                            drawRect(Color.Black.copy(alpha = 0.62f))
                        }
                        drawCircle(
                            color = Color.White.copy(alpha = 0.85f),
                            radius = radius,
                            style = Stroke(width = 3f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Accessible zoom slider complementing pinch-to-zoom
                Slider(
                    value = scale,
                    onValueChange = { next ->
                        scale = next
                        val maxPanX = (previewSize.width * (next - 1f)) / 2f
                        val maxPanY = (previewSize.height * (next - 1f)) / 2f
                        panX = if (maxPanX > 0f) panX.coerceIn(-maxPanX, maxPanX) else 0f
                        panY = if (maxPanY > 0f) panY.coerceIn(-maxPanY, maxPanY) else 0f
                    },
                    valueRange = 1f..4f,
                    colors = SliderDefaults.colors(
                        thumbColor = TelefamRed,
                        activeTrackColor = TelefamRed
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("crop_cancel_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_cancel),
                            color = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    Button(
                        onClick = {
                            val maxPanX = (previewSize.width * (scale - 1f)) / 2f
                            val maxPanY = (previewSize.height * (scale - 1f)) / 2f
                            val normX = if (maxPanX > 0f) (panX / maxPanX).coerceIn(-1f, 1f) else 0f
                            val normY = if (maxPanY > 0f) (panY / maxPanY).coerceIn(-1f, 1f) else 0f
                            onApplyCrop(scale, normX, normY)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("crop_apply_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_apply),
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}
