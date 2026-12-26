package com.telefam.forrum.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.telefam.forrum.data.reels.InterestOptionDto
import com.telefam.forrum.data.reels.ReelItemDto
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed

private val DEFAULT_INTEREST_OPTIONS = listOf(
    InterestOptionDto("comedy", "Comedy"),
    InterestOptionDto("music", "Music"),
    InterestOptionDto("sports", "Sports"),
    InterestOptionDto("tech", "Tech"),
    InterestOptionDto("fashion", "Fashion"),
    InterestOptionDto("food", "Food"),
    InterestOptionDto("travel", "Travel"),
    InterestOptionDto("gaming", "Gaming"),
    InterestOptionDto("dance", "Dance"),
    InterestOptionDto("fitness", "Fitness"),
    InterestOptionDto("art", "Art"),
    InterestOptionDto("education", "Education"),
    InterestOptionDto("pets", "Pets"),
    InterestOptionDto("news", "News"),
    InterestOptionDto("beauty", "Beauty"),
    InterestOptionDto("nature", "Nature")
)

/**
 * First-launch interest picker requiring at least 5 topics to personalize Reels.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReelsInterestOnboardingOverlay(
    options: List<InterestOptionDto>,
    initialSelected: Set<String>,
    minRequired: Int = 5,
    onConfirm: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val topics = options.ifEmpty { DEFAULT_INTEREST_OPTIONS }
    var selected by remember(initialSelected) { mutableStateOf(initialSelected) }
    val ready = selected.size >= minRequired

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060608))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        Text(
            text = "Interests",
            color = Color.White,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Pick at least $minRequired (${selected.size}/$minRequired)",
            color = if (ready) TelefamRed else Color(0xFFA0A0AC),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(20.dp))

        FlowRow(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            topics.forEach { option ->
                val active = option.slug in selected
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (active) TelefamRed else Color(0xFF15151A),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (active) TelefamRed else Color.White.copy(alpha = 0.16f)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable {
                            selected = if (active) selected - option.slug else selected + option.slug
                        }
                        .testTag("interest_chip_${option.slug}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    ) {
                        Text(
                            text = option.label,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { onConfirm(selected.toList()) },
            enabled = ready,
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = TelefamRed,
                contentColor = Color.White,
                disabledContainerColor = Color(0xFF282830),
                disabledContentColor = Color(0xFF8A8A96)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("interests_continue_button")
        ) {
            Text(text = "Continue", fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * Compact speed selector shown on long-press (×0.5, ×1, ×2, ×2.5).
 */
@Composable
fun ReelsSpeedSelectorPill(
    activeSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val speeds = listOf(0.5f to "×0.5", 1.0f to "×1", 2.0f to "×2", 2.5f to "×2.5")
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Color(0xE6121216),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            speeds.forEach { (rate, label) ->
                val selected = kotlin.math.abs(activeSpeed - rate) < 0.05f
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(if (selected) TelefamRed else Color.Transparent)
                        .clickable {
                            onSelect(rate)
                            onDismiss()
                        }
                        .padding(horizontal = 14.dp)
                        .testTag("speed_option_$label")
                ) {
                    Text(
                        text = label,
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * 3-dots action sheet adapting cleanly between viewer actions and owner controls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsMoreMenuSheet(
    reel: ReelItemDto,
    isOwner: Boolean,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onBlock: () -> Unit,
    onHideCreator: () -> Unit,
    onNotInterested: () -> Unit,
    onLessSimilar: () -> Unit,
    onReport: () -> Unit,
    onOpenInterests: () -> Unit,
    onEdit: () -> Unit,
    onChangeAudience: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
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
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            if (isOwner) {
                MenuActionRow(LucideIcons.Pencil, "Edit video", onEdit)
                MenuActionRow(LucideIcons.Download, "Download", onDownload)
                MenuActionRow(LucideIcons.Globe, "Change audience", onChangeAudience)
                MenuActionRow(
                    if (reel.isPinnedOnProfile) LucideIcons.PinOff else LucideIcons.Pin,
                    if (reel.isPinnedOnProfile) "Unpin from profile" else "Pin to profile",
                    onTogglePin
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                MenuActionRow(LucideIcons.Trash2, "Delete video", onDelete, destructive = true)
            } else {
                if (reel.allowDownloads) {
                    MenuActionRow(LucideIcons.Download, "Download video", onDownload)
                }
                MenuActionRow(LucideIcons.SlidersHorizontal, "Interests", onOpenInterests)
                MenuActionRow(LucideIcons.ThumbsDown, "Not interested", onNotInterested)
                MenuActionRow(LucideIcons.EyeOff, "See fewer similar videos", onLessSimilar)
                MenuActionRow(LucideIcons.UserOutline, "Stop seeing this creator", onHideCreator)
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                MenuActionRow(LucideIcons.Ban, "Block user", onBlock, destructive = true)
                MenuActionRow(LucideIcons.Flag, "Report inappropriate content", onReport, destructive = true)
            }
        }
    }
}

@Composable
private fun MenuActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    destructive: Boolean = false
) {
    val tint = if (destructive) TelefamRed else MaterialTheme.colorScheme.onSurface
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp)
            .testTag("reel_menu_${label.lowercase().replace(" ", "_")}")
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(16.dp))
        Text(text = label, color = tint, fontSize = 15.sp, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsEditSheet(
    reel: ReelItemDto,
    onDismiss: () -> Unit,
    onSave: (caption: String, allowComments: Boolean, allowDownloads: Boolean) -> Unit
) {
    var caption by remember(reel.postId) { mutableStateOf(reel.caption) }
    var allowComments by remember(reel.postId) { mutableStateOf(reel.allowComments) }
    var allowDownloads by remember(reel.postId) { mutableStateOf(reel.allowDownloads) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Edit video", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = caption,
                onValueChange = { if (it.length <= 5000) caption = it },
                label = { Text("Caption") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Allow comments", modifier = Modifier.weight(1f), fontSize = 15.sp)
                Switch(
                    checked = allowComments,
                    onCheckedChange = { allowComments = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = TelefamRed)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Allow downloads", modifier = Modifier.weight(1f), fontSize = 15.sp)
                Switch(
                    checked = allowDownloads,
                    onCheckedChange = { allowDownloads = it },
                    colors = SwitchDefaults.colors(checkedTrackColor = TelefamRed)
                )
            }
            Button(
                onClick = { onSave(caption.trim(), allowComments, allowDownloads) },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsAudienceSheet(
    currentVisibility: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    val options = listOf(
        "PUBLIC" to "Public",
        "FRIENDS" to "Friends",
        "SUBSCRIBERS" to "Subscribers",
        "PRIVATE" to "Private"
    )
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Text(
                "Audience",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
            )
            options.forEach { (wire, label) ->
                val active = currentVisibility.equals(wire, ignoreCase = true)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clickable { onSelect(wire) }
                        .padding(horizontal = 20.dp)
                ) {
                    Text(label, modifier = Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    if (active) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(TelefamRed),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(LucideIcons.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsReportSheet(
    onDismiss: () -> Unit,
    onSubmit: (reason: String, note: String) -> Unit
) {
    val reasons = listOf(
        "NUDITY" to "Nudity",
        "VIOLENCE" to "Violence",
        "HARASSMENT" to "Harassment",
        "ILLEGAL_ITEMS" to "Illegal items",
        "SPAM" to "Spam",
        "COPYRIGHT" to "Copyright",
        "OTHER" to "Other"
    )
    var selected by remember { mutableStateOf("NUDITY") }
    var note by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Report", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            reasons.forEach { (code, label) ->
                val active = selected == code
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clickable { selected = code }
                ) {
                    Text(label, modifier = Modifier.weight(1f), fontSize = 15.sp)
                    if (active) Icon(LucideIcons.CheckCircle2, null, tint = TelefamRed)
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { if (it.length <= 400) note = it },
                label = { Text("Details (optional)") },
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("Cancel") }
                Button(
                    onClick = { onSubmit(selected, note.trim()) },
                    colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text("Submit") }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
