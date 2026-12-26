package com.telefam.forrum.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.chat.ChatConversationEntity
import com.telefam.forrum.data.chat.ChatMessageEntity
import com.telefam.forrum.data.chat.MessageActionPolicy
import com.telefam.forrum.data.chat.MessageContextActions
import com.telefam.forrum.data.chat.MessageReactionItem
import com.telefam.forrum.data.chat.PinnedMessageSummary
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed

private val TelegramMenuDarkBg = Color(0xFF212226)
private val TelegramMenuDivider = Color.White.copy(alpha = 0.08f)
private val TelegramMenuChevronBg = Color.White.copy(alpha = 0.14f)

/**
 * Exact Telegram-style floating overlay matching the reference screenshot:
 * - Floating dark rounded capsule with 7 live emojis + circular chevron-down expand button
 * - Crisp rounded dark menu card underneath with Reply / Copy / Forward / Pin / Edit / Delete
 * - Delete expands into a two-option submenu: For me / For everyone
 * - Zero noisy subtitles or redundant labels
 */
@Composable
fun MessageContextMenuOverlay(
    actions: MessageContextActions,
    selectedEmojisByViewer: Set<String>,
    onReact: (String) -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onForward: () -> Unit,
    onTogglePin: () -> Unit,
    onEdit: () -> Unit,
    onDeleteForMe: () -> Unit,
    onDeleteForEveryone: () -> Unit,
    onDismiss: () -> Unit
) {
    var showExtendedEmojis by remember { mutableStateOf(false) }
    var showDeleteSubmenu by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .testTag("message_context_menu_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(min = 240.dp, max = 330.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Floating dark reaction pill bar (7 live emojis + trailing chevron-down circle)
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = TelegramMenuDarkBg,
                shadowElevation = 10.dp,
                modifier = Modifier.testTag("message_reaction_bar")
            ) {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    MessageActionPolicy.QUICK_EMOJIS.forEach { emoji ->
                        val isSelected = selectedEmojisByViewer.contains(emoji)
                        val scale by animateFloatAsState(
                            targetValue = if (isSelected) 1.2f else 1f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            label = "emoji_scale"
                        )
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable {
                                    onReact(emoji)
                                    onDismiss()
                                }
                                .testTag("reaction_emoji_$emoji"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = emoji,
                                fontSize = 23.sp,
                                modifier = Modifier.graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                }
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(TelegramMenuChevronBg)
                            .clickable { showExtendedEmojis = !showExtendedEmojis }
                            .testTag("reaction_expand_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LucideIcons.ChevronDown,
                            contentDescription = "More emojis",
                            tint = Color.White,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = if (showExtendedEmojis) 180f else 0f }
                        )
                    }
                }
            }

            if (showExtendedEmojis) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = TelegramMenuDarkBg,
                    shadowElevation = 10.dp,
                    modifier = Modifier.width(292.dp)
                ) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        modifier = Modifier
                            .heightIn(max = 200.dp)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        items(MessageActionPolicy.EXTENDED_EMOJIS) { emoji ->
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .background(
                                        if (selectedEmojisByViewer.contains(emoji)) Color.White.copy(alpha = 0.16f)
                                        else Color.Transparent
                                    )
                                    .clickable {
                                        onReact(emoji)
                                        onDismiss()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = emoji, fontSize = 22.sp)
                            }
                        }
                    }
                }
            }

            // Rounded dark context menu card
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = TelegramMenuDarkBg,
                shadowElevation = 12.dp,
                modifier = Modifier
                    .width(228.dp)
                    .testTag("message_action_card")
            ) {
                AnimatedContent(
                    targetState = showDeleteSubmenu,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "menu_submenu_transition"
                ) { inDeleteMenu ->
                    if (!inDeleteMenu) {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            if (actions.showReply) {
                                TelegramMenuRow(
                                    icon = LucideIcons.Reply,
                                    label = "Reply",
                                    testTag = "action_reply",
                                    onClick = { onReply(); onDismiss() }
                                )
                            }
                            if (actions.showCopy) {
                                TelegramMenuRow(
                                    icon = LucideIcons.Copy,
                                    label = "Copy",
                                    testTag = "action_copy",
                                    onClick = { onCopy(); onDismiss() }
                                )
                            }
                            if (actions.showForward) {
                                TelegramMenuRow(
                                    icon = LucideIcons.Forward,
                                    label = "Forward",
                                    testTag = "action_forward",
                                    onClick = { onForward(); onDismiss() }
                                )
                            }
                            if (actions.showPin) {
                                TelegramMenuRow(
                                    icon = if (actions.isPinned) LucideIcons.PinOff else LucideIcons.Pin,
                                    label = if (actions.isPinned) "Unpin" else "Pin",
                                    testTag = "action_pin",
                                    onClick = { onTogglePin(); onDismiss() }
                                )
                            }
                            if (actions.showEdit) {
                                TelegramMenuRow(
                                    icon = LucideIcons.Pencil,
                                    label = "Edit",
                                    testTag = "action_edit",
                                    onClick = { onEdit(); onDismiss() }
                                )
                            }
                            if (actions.showDeleteForMe || actions.showDeleteForEveryone) {
                                TelegramMenuRow(
                                    icon = LucideIcons.Trash2,
                                    label = "Delete",
                                    tint = Color.White,
                                    testTag = "action_delete",
                                    onClick = {
                                        if (actions.showDeleteForEveryone) {
                                            showDeleteSubmenu = true
                                        } else {
                                            onDeleteForMe()
                                            onDismiss()
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            TelegramMenuRow(
                                icon = LucideIcons.ChevronLeft,
                                label = "Delete",
                                testTag = "delete_submenu_back",
                                onClick = { showDeleteSubmenu = false }
                            )
                            HorizontalDivider(color = TelegramMenuDivider)
                            TelegramMenuRow(
                                icon = LucideIcons.Trash2,
                                label = "For me",
                                tint = Color.White,
                                testTag = "action_delete_for_me",
                                onClick = { onDeleteForMe(); onDismiss() }
                            )
                            if (actions.showDeleteForEveryone) {
                                TelegramMenuRow(
                                    icon = LucideIcons.Trash2,
                                    label = "For everyone",
                                    tint = TelefamRed,
                                    testTag = "action_delete_for_everyone",
                                    onClick = { onDeleteForEveryone(); onDismiss() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Normal
            ),
            color = tint
        )
    }
}

/** Compact reaction chips displayed below a message bubble. */
@Composable
fun MessageReactionsRow(
    reactions: List<MessageReactionItem>,
    ownerUserId: String,
    accentColor: Color,
    isOutgoing: Boolean,
    onToggleReaction: (String) -> Unit
) {
    if (reactions.isEmpty()) return
    val grouped = remember(reactions, ownerUserId) {
        reactions.groupBy { it.emoji }.map { (emoji, list) ->
            Triple(emoji, list.size, list.any { it.userId == ownerUserId })
        }
    }
    Row(
        modifier = Modifier
            .padding(top = 3.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp, if (isOutgoing) Alignment.End else Alignment.Start)
    ) {
        grouped.forEach { (emoji, count, mine) ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (mine) accentColor.copy(alpha = 0.22f)
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggleReaction(emoji) }
                    .testTag("reaction_chip_$emoji")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(text = emoji, fontSize = 13.sp)
                    if (count > 1) {
                        Text(
                            text = count.toString(),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

/** Pinned message top banner supporting up to 3 stepped indicator bars. */
@Composable
fun PinnedMessagesBanner(
    pins: List<PinnedMessageSummary>,
    messagesById: Map<String, ChatMessageEntity>,
    activeIndex: Int,
    accentColor: Color,
    onTapBanner: (PinnedMessageSummary) -> Unit,
    onOpenPinsList: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (pins.isEmpty()) return
    val safeIndex = activeIndex.coerceIn(0, pins.lastIndex)
    val active = pins[safeIndex]
    val resolvedMsg = messagesById[active.clientMessageId]
    val preview = when {
        resolvedMsg != null && resolvedMsg.bodyText.isNotBlank() -> resolvedMsg.bodyText
        active.contentKind.equals("sticker", true) -> "Sticker"
        active.contentKind.equals("gif", true) -> "GIF"
        active.contentKind.equals("clip", true) -> "Clip"
        active.contentKind.equals("voice", true) -> "Voice"
        else -> "Message"
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (isDark) 0.90f else 0.95f),
        shadowElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 840.dp)
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clickable { onTapBanner(active) }
            .testTag("pinned_messages_banner")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(vertical = 2.dp)
            ) {
                repeat(pins.size.coerceAtMost(MessageActionPolicy.MAX_PINS)) { idx ->
                    Box(
                        modifier = Modifier
                            .width(2.5.dp)
                            .height(if (pins.size == 1) 24.dp else if (pins.size == 2) 11.dp else 7.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (idx == safeIndex) accentColor else accentColor.copy(alpha = 0.28f))
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (pins.size > 1) "Pinned ${safeIndex + 1}/${pins.size}" else "Pinned",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = accentColor
                )
                Text(
                    text = preview,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = onOpenPinsList,
                modifier = Modifier.testTag("pinned_messages_list_button")
            ) {
                Icon(
                    imageVector = LucideIcons.Pin,
                    contentDescription = "Pinned messages",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Prompt shown when trying to pin a 4th message (max 3 pins allowed). */
@Composable
fun PinLimitReplaceDialog(
    activePins: List<PinnedMessageSummary>,
    messagesById: Map<String, ChatMessageEntity>,
    onUnpinAndReplace: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("3 pins limit", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Unpin one to continue", style = MaterialTheme.typography.bodySmall)
                activePins.forEach { pin ->
                    val label = messagesById[pin.clientMessageId]?.bodyText?.takeIf { it.isNotBlank() }
                        ?: pin.contentKind.replaceFirstChar { it.uppercase() }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onUnpinAndReplace(pin.clientMessageId) }
                            .testTag("replace_pin_${pin.clientMessageId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(LucideIcons.PinOff, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp))
                            Text(
                                text = label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** Compact sheet showing all active pins (max 3) with jump & unpin controls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinnedMessagesSheet(
    pins: List<PinnedMessageSummary>,
    messagesById: Map<String, ChatMessageEntity>,
    onJumpToMessage: (String) -> Unit,
    onUnpin: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Pinned (${pins.size}/${MessageActionPolicy.MAX_PINS})",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
            pins.forEach { pin ->
                val label = messagesById[pin.clientMessageId]?.bodyText?.takeIf { it.isNotBlank() }
                    ?: pin.contentKind.replaceFirstChar { it.uppercase() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onJumpToMessage(pin.clientMessageId); onDismiss() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(LucideIcons.Pin, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onUnpin(pin.clientMessageId) }) {
                        Icon(LucideIcons.PinOff, contentDescription = "Unpin", tint = TelefamRed, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

/** Searchable friend/conversation picker sheet for forwarding messages. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForwardPickerSheet(
    conversations: List<ChatConversationEntity>,
    onConfirmForward: (List<ChatConversationEntity>) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<String>() }
    val filtered = remember(conversations, query) {
        val q = query.trim().lowercase()
        conversations.filter { !it.isBlocked }.filter { conv ->
            q.isEmpty() || conv.effectiveDisplayName.lowercase().contains(q) || conv.peerUsername.lowercase().contains(q)
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Forward",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
            )
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(LucideIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(TelefamRed),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("forward_search_input")
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filtered, key = { it.conversationId }) { conv ->
                    val checked = selectedIds.contains(conv.conversationId)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (checked) selectedIds.remove(conv.conversationId)
                                else if (selectedIds.size < 10) selectedIds.add(conv.conversationId)
                            }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("forward_target_${conv.conversationId}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!conv.peerAvatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = conv.peerAvatarUrl,
                                contentDescription = conv.effectiveDisplayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(40.dp).clip(CircleShape)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(TelefamRed.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = conv.effectiveDisplayName.take(1).uppercase(),
                                    fontWeight = FontWeight.Bold,
                                    color = TelefamRed
                                )
                            }
                        }
                        Text(
                            text = conv.effectiveDisplayName,
                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                if (it && selectedIds.size < 10) selectedIds.add(conv.conversationId)
                                else selectedIds.remove(conv.conversationId)
                            }
                        )
                    }
                }
            }
            Button(
                onClick = {
                    val chosen = conversations.filter { selectedIds.contains(it.conversationId) }
                    if (chosen.isNotEmpty()) onConfirmForward(chosen)
                },
                enabled = selectedIds.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("forward_send_button")
            ) {
                Icon(LucideIcons.Forward, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (selectedIds.size > 1) "Send (${selectedIds.size})" else "Send")
            }
        }
    }
}
