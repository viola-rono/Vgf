package com.telefam.forrum.ui.comments

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefam.forrum.data.comments.CommentItemDto
import com.telefam.forrum.data.comments.PinConflictResponseDto
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 3-dots contextual action menu for a comment or reply.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentActionsSheet(
    comment: CommentItemDto,
    canPinAsPostOwner: Boolean,
    onCopy: () -> Unit,
    onReport: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onTogglePin: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            if (canPinAsPostOwner && comment.parentCommentId == null) {
                CommentMenuRow(
                    icon = if (comment.isPinned) LucideIcons.PinOff else LucideIcons.Pin,
                    label = if (comment.isPinned) "Unpin" else "Pin",
                    tint = TelefamRed,
                    testTag = "comment_menu_pin",
                    onClick = {
                        onDismiss()
                        onTogglePin()
                    }
                )
            }
            if (comment.body.isNotBlank()) {
                CommentMenuRow(
                    icon = LucideIcons.Copy,
                    label = "Copy",
                    testTag = "comment_menu_copy",
                    onClick = {
                        onDismiss()
                        onCopy()
                    }
                )
            }
            if (comment.isCommentOwner) {
                CommentMenuRow(
                    icon = LucideIcons.Pencil,
                    label = "Edit",
                    testTag = "comment_menu_edit",
                    onClick = {
                        onDismiss()
                        onEdit()
                    }
                )
                CommentMenuRow(
                    icon = LucideIcons.Trash2,
                    label = "Delete",
                    tint = TelefamRed,
                    testTag = "comment_menu_delete",
                    onClick = {
                        onDismiss()
                        onDelete()
                    }
                )
            } else {
                CommentMenuRow(
                    icon = LucideIcons.Flag,
                    label = "Report",
                    tint = TelefamRed,
                    testTag = "comment_menu_report",
                    onClick = {
                        onDismiss()
                        onReport()
                    }
                )
            }
        }
    }
}

@Composable
private fun CommentMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

private val COMMENT_REPORT_REASONS = listOf(
    "SPAM" to "Spam or bot behavior",
    "HARASSMENT" to "Harassment or bullying",
    "HATE_SPEECH" to "Hate speech",
    "NUDITY" to "Nudity or sexual content",
    "VIOLENCE" to "Violence or dangerous content",
    "SCAM" to "Scam or fraud",
    "IMPERSONATION" to "Impersonation",
    "OTHER" to "Other"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentReportSheet(
    onSubmit: (reasonCode: String, details: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedReason by remember { mutableStateOf("SPAM") }
    var details by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Report",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            COMMENT_REPORT_REASONS.forEach { (code, label) ->
                val selected = selectedReason == code
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) TelefamRed.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = if (selected) BorderStroke(1.dp, TelefamRed) else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { selectedReason = code }
                        .testTag("comment_report_reason_$code")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(LucideIcons.Check, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            OutlinedTextField(
                value = details,
                onValueChange = { if (it.length <= 500) details = it },
                placeholder = { Text("Optional details") },
                singleLine = false,
                maxLines = 3,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("comment_report_details_input")
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onSubmit(selectedReason, details.trim()) },
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("comment_report_submit")
            ) {
                Text("Submit", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun CommentPinReplaceDialog(
    conflict: PinConflictResponseDto,
    onConfirmReplace: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace pinned comment?", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Only one comment can be pinned.")
                if (conflict.existingAuthorUsername.isNotBlank()) {
                    Text(
                        text = "@${conflict.existingAuthorUsername}: ${conflict.existingSnippet}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 2
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmReplace,
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
                modifier = Modifier.testTag("comment_pin_replace_confirm")
            ) {
                Text("Replace")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun CommentDeleteConfirmDialog(
    hasReplies: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasReplies) "Delete comment and replies?" else "Delete comment?", fontWeight = FontWeight.Bold) },
        text = {
            Text(
                if (hasReplies) "This removes the comment and all replies under it."
                else "This action cannot be undone."
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
                modifier = Modifier.testTag("comment_delete_confirm")
            ) {
                Text("Delete")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * Animated skeleton loader mirroring avatars, names, lines, and crimson thread guides.
 */
@Composable
fun CommentsSkeletonList(isDark: Boolean, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "comments_skeleton")
    val alpha by transition.animateFloat(
        initialValue = if (isDark) 0.14f else 0.10f,
        targetValue = if (isDark) 0.30f else 0.22f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "skeleton_alpha"
    )
    val fill = if (isDark) Color.White.copy(alpha = alpha) else Color.Black.copy(alpha = alpha)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        repeat(6) { idx ->
            Row(verticalAlignment = Alignment.Top) {
                Box(modifier = Modifier.size(40.dp).clip(CircleShape).background(fill))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.width(120.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(fill))
                    Box(modifier = Modifier.fillMaxWidth(if (idx % 2 == 0) 0.85f else 0.65f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(fill))
                    if (idx == 0 || idx == 3) {
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.width(2.dp).height(34.dp).background(TelefamRed.copy(alpha = 0.35f)))
                            Spacer(Modifier.width(12.dp))
                            Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(fill))
                            Spacer(Modifier.width(8.dp))
                            Box(modifier = Modifier.fillMaxWidth(0.55f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(fill))
                        }
                    }
                }
            }
        }
    }
}

private data class CelebrationParticle(
    val angleRad: Float,
    val speed: Float,
    val radius: Float,
    val color: Color
)

/**
 * Celebration overlay:
 * - Normal comment: subtle crimson pulse ring.
 * - First comment on a post: vivid crimson/gold particle burst.
 */
@Composable
fun CommentsCelebrationOverlay(
    triggerId: Long,
    isFirstCommentBurst: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (triggerId == 0L) return
    val progress = remember(triggerId) { Animatable(0f) }
    val particles = remember(triggerId) {
        val rng = Random(triggerId)
        val palette = listOf(TelefamRed, Color(0xFFFF6B6B), Color(0xFFFFD166), Color.White)
        List(if (isFirstCommentBurst) 34 else 0) {
            CelebrationParticle(
                angleRad = rng.nextFloat() * (2f * Math.PI.toFloat()),
                speed = 90f + rng.nextFloat() * 240f,
                radius = 4f + rng.nextFloat() * 6f,
                color = palette[it % palette.size]
            )
        }
    }

    LaunchedEffect(triggerId) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = if (isFirstCommentBurst) 900 else 420, easing = LinearEasing)
        )
        onFinished()
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val p = progress.value
        val center = Offset(size.width / 2f, size.height * 0.42f)
        if (!isFirstCommentBurst) {
            val ringRadius = 28f + p * 90f
            drawCircle(
                color = TelefamRed.copy(alpha = (1f - p) * 0.35f),
                radius = ringRadius,
                center = center
            )
        } else {
            val fade = (1f - p).coerceIn(0f, 1f)
            particles.forEach { pt ->
                val dist = pt.speed * p * (1.2f - 0.35f * p)
                val gravity = 160f * p * p
                val x = center.x + cos(pt.angleRad) * dist
                val y = center.y + sin(pt.angleRad) * dist + gravity
                drawCircle(
                    color = pt.color.copy(alpha = fade),
                    radius = pt.radius * (0.6f + 0.4f * fade),
                    center = Offset(x, y)
                )
            }
        }
    }
}
