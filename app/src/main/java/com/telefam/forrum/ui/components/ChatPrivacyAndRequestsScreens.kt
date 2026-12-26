package com.telefam.forrum.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.chat.ChatConversationEntity
import com.telefam.forrum.data.chat.ChatPrivacySettings
import com.telefam.forrum.data.chat.ChatPrivacyToggle
import com.telefam.forrum.data.chat.WhoCanMessageOption
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ChatPrivacyScreen(
    settings: ChatPrivacySettings,
    isSaving: Boolean,
    onUpdate: (ChatPrivacySettings) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("privacy_back_button")
            ) {
                Icon(
                    imageVector = LucideIcons.ChevronLeft,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Privacy",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            if (isSaving) {
                CircularProgressIndicator(
                    modifier = Modifier.padding(end = 14.dp).size(18.dp),
                    color = TelefamRed,
                    strokeWidth = 2.dp
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                WhoCanMessageSelector(
                    selected = settings.whoCanMessage,
                    enabled = !isSaving,
                    onSelect = { onUpdate(settings.copy(whoCanMessage = it)) }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            }

            item {
                PrivacyToggleRow(
                    icon = LucideIcons.CheckCheck,
                    title = "Read receipts",
                    toggle = settings.readReceipts,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_read_receipts",
                    onToggle = { onUpdate(settings.copy(readReceipts = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.Check,
                    title = "Delivery status",
                    toggle = settings.deliveryStatus,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_delivery_status",
                    onToggle = { onUpdate(settings.copy(deliveryStatus = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.MessageCircleMore,
                    title = "Typing",
                    toggle = settings.typingIndicators,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_typing",
                    onToggle = { onUpdate(settings.copy(typingIndicators = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.Eye,
                    title = "Online",
                    toggle = settings.onlineIndicators,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_online",
                    onToggle = { onUpdate(settings.copy(onlineIndicators = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.Clock,
                    title = "Last seen",
                    toggle = settings.lastSeen,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_last_seen",
                    onToggle = { onUpdate(settings.copy(lastSeen = ChatPrivacyToggle.fromBoolean(it))) }
                )
                Spacer(modifier = Modifier.height(8.dp))
                PrivacyToggleRow(
                    icon = LucideIcons.Camera,
                    title = "Screenshots",
                    toggle = settings.whoCanScreenshot,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_screenshot",
                    onToggle = { onUpdate(settings.copy(whoCanScreenshot = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.Share2,
                    title = "Share chats",
                    toggle = settings.whoCanShareChats,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_share",
                    onToggle = { onUpdate(settings.copy(whoCanShareChats = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.Download,
                    title = "Save media",
                    toggle = settings.whoCanSaveMedia,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_save_media",
                    onToggle = { onUpdate(settings.copy(whoCanSaveMedia = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.Copy,
                    title = "Copy messages",
                    toggle = settings.whoCanCopyMessage,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_copy",
                    onToggle = { onUpdate(settings.copy(whoCanCopyMessage = ChatPrivacyToggle.fromBoolean(it))) }
                )
                PrivacyToggleRow(
                    icon = LucideIcons.Forward,
                    title = "Forward messages",
                    toggle = settings.whoCanForward,
                    enabled = !isSaving,
                    testTag = "privacy_toggle_forward",
                    onToggle = { onUpdate(settings.copy(whoCanForward = ChatPrivacyToggle.fromBoolean(it))) }
                )
            }
        }
    }
}

@Composable
private fun WhoCanMessageSelector(
    selected: WhoCanMessageOption,
    enabled: Boolean,
    onSelect: (WhoCanMessageOption) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = LucideIcons.Lock,
                contentDescription = null,
                tint = TelefamRed,
                modifier = Modifier.size(21.dp)
            )
            Text(
                text = "Who can message me",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WhoCanMessageOption.entries.forEach { option ->
                val active = selected == option
                Surface(
                    color = if (active) TelefamRed else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = enabled, role = Role.RadioButton) { onSelect(option) }
                        .testTag("privacy_msg_${option.wireValue.lowercase()}")
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrivacyToggleRow(
    icon: ImageVector,
    title: String,
    toggle: ChatPrivacyToggle,
    enabled: Boolean,
    testTag: String,
    onToggle: (Boolean) -> Unit
) {
    val isAnyone = toggle.isEnabled
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clickable(enabled = enabled) { onToggle(!isAnyone) }
            .padding(horizontal = 18.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (isAnyone) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (isAnyone) "Anyone" else "No one",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (isAnyone) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Switch(
            checked = isAnyone,
            enabled = enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = TelefamRed
            )
        )
    }
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
        modifier = Modifier.padding(start = 53.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageRequestsScreen(
    requests: List<ChatConversationEntity>,
    isLoading: Boolean,
    isRefreshing: Boolean,
    busyConversationId: String?,
    onRefresh: () -> Unit,
    onAccept: (ChatConversationEntity) -> Unit,
    onDelete: (ChatConversationEntity) -> Unit,
    onBlock: (ChatConversationEntity) -> Unit,
    onOpenProfile: (ChatConversationEntity) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("requests_back_button")
            ) {
                Icon(
                    imageVector = LucideIcons.ChevronLeft,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Message Requests",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
        ) {
            when {
                isLoading && requests.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TelefamRed)
                    }
                }
                requests.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = LucideIcons.Inbox,
                                contentDescription = "No requests",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = "No requests",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(requests, key = { it.conversationId }) { req ->
                            MessageRequestRow(
                                request = req,
                                isBusy = busyConversationId == req.conversationId,
                                onAccept = { onAccept(req) },
                                onDelete = { onDelete(req) },
                                onBlock = { onBlock(req) },
                                onOpenProfile = { onOpenProfile(req) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRequestRow(
    request: ChatConversationEntity,
    isBusy: Boolean,
    onAccept: () -> Unit,
    onDelete: () -> Unit,
    onBlock: () -> Unit,
    onOpenProfile: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("message_request_row_${request.conversationId}"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenProfile),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (!request.isBlocked && !request.peerAvatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = request.peerAvatarUrl,
                        contentDescription = request.effectiveDisplayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = request.effectiveDisplayName.take(1).uppercase(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = request.effectiveDisplayName,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (request.lastMessageTsEpochMs > 0L) {
                        Text(
                            text = formatRequestTime(request.lastMessageTsEpochMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = TelefamRed
                        )
                    }
                }
                Text(
                    text = request.lastMessagePreview.ifBlank { "@${request.peerUsername}" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onAccept,
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("request_accept_${request.conversationId}")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Text("Accept", fontWeight = FontWeight.Bold, maxLines = 1, fontSize = 13.sp)
                }
            }
            OutlinedButton(
                onClick = onDelete,
                enabled = !isBusy,
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("request_delete_${request.conversationId}")
            ) {
                Text("Delete", fontWeight = FontWeight.SemiBold, maxLines = 1, fontSize = 13.sp)
            }
            OutlinedButton(
                onClick = onBlock,
                enabled = !isBusy,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TelefamRed),
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("request_block_${request.conversationId}")
            ) {
                Text("Block", fontWeight = FontWeight.SemiBold, maxLines = 1, fontSize = 13.sp)
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
}

private fun formatRequestTime(epochMs: Long): String {
    val cal = Calendar.getInstance()
    val nowDay = cal.get(Calendar.DAY_OF_YEAR)
    val nowYear = cal.get(Calendar.YEAR)
    cal.timeInMillis = epochMs
    return if (cal.get(Calendar.YEAR) == nowYear && cal.get(Calendar.DAY_OF_YEAR) == nowDay) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(epochMs))
    } else {
        SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(epochMs))
    }
}
