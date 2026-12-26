package com.telefam.forrum.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.telefam.forrum.data.posts.DuplicateMatchDto
import com.telefam.forrum.data.posts.PostUploadStageState
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright

/**
 * Exact match to reference Image 2: live hero progress ring with send icon core,
 * 3-step status card (Uploading media, Processing content, Publishing post),
 * bottom status pill chip, and automatic Duplicate Content Match modal when flagged.
 */
@Composable
fun PostUploadProgressScreen(
    state: PostUploadStageState,
    onBack: () -> Unit,
    onResolveDuplicate: (action: String, appealReason: String) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val animatedArc by animateFloatAsState(
        targetValue = state.overallProgress.coerceIn(0.06f, 1f),
        animationSpec = tween(durationMillis = 450),
        label = "upload_arc"
    )
    val inf = rememberInfiniteTransition(label = "upload_spin")
    val spinAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_150, easing = LinearEasing), RepeatMode.Restart),
        label = "spin_angle"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .testTag("post_upload_progress_screen"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top bar matching Image 2: back arrow + "Telefam" ("fam" red)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("upload_progress_back")
            ) {
                Icon(
                    imageVector = LucideIcons.ArrowLeft,
                    contentDescription = "Back",
                    tint = colors.onBackground,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.onBackground, fontWeight = FontWeight.Bold)) {
                        append("Tele")
                    }
                    withStyle(SpanStyle(color = TelefamRed, fontWeight = FontWeight.Bold)) {
                        append("fam")
                    }
                },
                fontSize = 21.sp
            )
        }

        Spacer(Modifier.weight(0.55f))

        // Hero circular glowing progress ring + red send core
        Box(
            modifier = Modifier.size(196.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 10.dp.toPx()
                val pad = stroke / 2f + 4.dp.toPx()
                val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                val topLeft = Offset(pad, pad)

                // Dark track ring
                drawArc(
                    color = colors.outline.copy(alpha = 0.5f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
                // Active glowing red progress arc
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(TelefamRed, TelefamRedBright, TelefamRed.copy(alpha = 0.85f), TelefamRed)
                    ),
                    startAngle = -90f + if (state.overallProgress < 0.99f) spinAngle * 0.25f else 0f,
                    sweepAngle = (animatedArc * 360f).coerceIn(36f, 360f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }

            // Soft outer red glow behind core circle
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(TelefamRed.copy(alpha = 0.45f), Color.Transparent)
                        )
                    )
            )
            // Red circular core with white paper-plane icon
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(listOf(TelefamRedBright, TelefamRed))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (state.publishingDone) LucideIcons.Check else LucideIcons.PaperPlaneFilled,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Spacer(Modifier.height(28.dp))

        Text(
            text = when {
                state.publishingDone -> "Posted!"
                state.errorMessage != null -> "Upload paused"
                else -> "Posting your content..."
            },
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 23.sp
            ),
            color = colors.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                state.publishingDone -> "Your post is live"
                state.errorMessage != null -> state.errorMessage
                else -> "Please wait while we publish your post"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(34.dp))

        // 3-step status card matching Image 2
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            tonalElevation = 0.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline.copy(alpha = 0.65f))
        ) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                UploadStepRow(
                    title = "Uploading media",
                    subtitle = state.uploadSubtitle,
                    isDone = state.uploadDone,
                    isActive = !state.uploadDone && state.errorMessage == null,
                    spinAngle = spinAngle
                )
                HorizontalDivider(color = colors.outline.copy(alpha = 0.45f))
                UploadStepRow(
                    title = "Processing content",
                    subtitle = state.processingSubtitle,
                    isDone = state.processingDone,
                    isActive = state.processingActive && !state.processingDone,
                    spinAngle = spinAngle
                )
                HorizontalDivider(color = colors.outline.copy(alpha = 0.45f))
                UploadStepRow(
                    title = "Publishing post",
                    subtitle = state.publishingSubtitle,
                    isDone = state.publishingDone,
                    isActive = state.publishingActive && !state.publishingDone,
                    spinAngle = spinAngle
                )
            }
        }

        Spacer(Modifier.height(30.dp))

        // Bottom pill chip matching Image 2
        if (state.publishingDone) {
            Button(
                onClick = onDone,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("upload_progress_done_button")
            ) {
                Text("Done", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color.White)
            }
        } else {
            Surface(
                shape = RoundedCornerShape(50),
                color = colors.surface,
                border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline.copy(alpha = 0.6f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (state.isActive) {
                        SmallSpinnerRing(spinAngle = spinAngle, sizeDp = 18)
                    }
                    Text(
                        text = state.chipLabel,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(Modifier.weight(1f))
    }

    val dup = state.duplicateMatch
    if (state.publishState == "DUPLICATE_REVIEW" && dup != null) {
        DuplicateContentMatchModal(
            match = dup,
            onRemove = { onResolveDuplicate("REMOVE", "") },
            onAppeal = { reason -> onResolveDuplicate("APPEAL", reason) },
            onPostAnyway = { onResolveDuplicate("POST_ANYWAY", "") }
        )
    }
}

@Composable
private fun UploadStepRow(
    title: String,
    subtitle: String,
    isDone: Boolean,
    isActive: Boolean,
    spinAngle: Float
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(38.dp),
            contentAlignment = Alignment.Center
        ) {
            when {
                isDone -> {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(TelefamRed),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LucideIcons.Check,
                            contentDescription = "Done",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                isActive -> {
                    SmallSpinnerRing(spinAngle = spinAngle, sizeDp = 36, strokeDp = 3.5f)
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .border(1.8.dp, colors.outline, CircleShape)
                    )
                }
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.5.sp
                ),
                color = colors.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SmallSpinnerRing(
    spinAngle: Float,
    sizeDp: Int = 20,
    strokeDp: Float = 2.6f
) {
    val track = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val stroke = strokeDp.dp.toPx()
        drawCircle(
            color = track,
            style = Stroke(width = stroke)
        )
        drawArc(
            color = TelefamRed,
            startAngle = spinAngle,
            sweepAngle = 210f,
            useCenter = false,
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )
    }
}

/**
 * Duplicate fingerprint match modal:
 * Shows original owner avatar/name, content preview, match type, and
 * Remove / Appeal / Post anyway (publishes with clickable attribution badge).
 */
@Composable
fun DuplicateContentMatchModal(
    match: DuplicateMatchDto,
    onRemove: () -> Unit,
    onAppeal: (String) -> Unit,
    onPostAnyway: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var appealOpen by remember { mutableStateOf(false) }
    var appealText by remember { mutableStateOf("") }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("duplicate_match_modal"),
            shape = RoundedCornerShape(22.dp),
            color = colors.surface,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.outline)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(LucideIcons.AlertCircle, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(22.dp))
                    Text(
                        text = if (match.matchType == "EXACT") "Exact match found" else "Similar content found",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface
                    )
                }

                // Original preview thumbnail
                if (!match.originalPreviewThumbUrl.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceVariant)
                    ) {
                        AsyncImage(
                            model = match.originalPreviewThumbUrl,
                            contentDescription = "Original content preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (match.originalMediaKind == "VIDEO") {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(LucideIcons.Play, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }

                // Original creator row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surfaceVariant)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!match.originalOwnerAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = match.originalOwnerAvatarUrl,
                            contentDescription = match.originalOwnerDisplayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(TelefamRed.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = match.originalOwnerDisplayName.take(1).uppercase(),
                                color = TelefamRed,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = match.originalOwnerDisplayName.ifBlank { "@${match.originalOwnerUsername}" },
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface
                        )
                        Text(
                            text = "@${match.originalOwnerUsername}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                if (appealOpen) {
                    OutlinedTextField(
                        value = appealText,
                        onValueChange = { appealText = it.take(500) },
                        placeholder = { Text("Reason for appeal") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("duplicate_appeal_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TextButton(
                            onClick = { appealOpen = false },
                            modifier = Modifier.weight(1f)
                        ) { Text("Cancel") }
                        Button(
                            onClick = { onAppeal(appealText.trim()) },
                            colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("duplicate_appeal_submit")
                        ) { Text("Submit appeal", color = Color.White) }
                    }
                } else {
                    Button(
                        onClick = onPostAnyway,
                        colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("duplicate_post_anyway_button")
                    ) {
                        Text("Post anyway", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { appealOpen = true },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("duplicate_appeal_button")
                        ) {
                            Text("Appeal", color = colors.onSurface)
                        }
                        OutlinedButton(
                            onClick = onRemove,
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("duplicate_remove_button")
                        ) {
                            Text("Remove", color = TelefamRed)
                        }
                    }
                }
            }
        }
    }
}
