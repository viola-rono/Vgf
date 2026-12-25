package com.telefam.forrum.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.chat.ChatConversationEntity
import com.telefam.forrum.data.chat.ChatFilterTab
import com.telefam.forrum.data.chat.ChatPrivacyUiHelpers
import com.telefam.forrum.data.chat.MessageDeliveryState
import com.telefam.forrum.ui.components.TelefamLogoBadge
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatsListScreen(
    conversations: List<ChatConversationEntity>,
    typingPeerIds: Set<String>,
    pendingRequestCount: Int = 0,
    isRefreshing: Boolean,
    isLoading: Boolean,
    onRefresh: () -> Unit,
    onOpenConversation: (ChatConversationEntity) -> Unit,
    onOpenSettings: () -> Unit,
    onComingSoon: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val circleFill = if (isDark) Color(0xFF141418) else Color(0xFFF3F3F6)
    val circleBorder = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f)

    var selectedTab by remember { mutableStateOf(ChatFilterTab.ALL) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    val filtered = remember(conversations, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) conversations
        else conversations.filter {
            it.effectiveDisplayName.lowercase().contains(q) ||
                it.peerUsername.lowercase().contains(q) ||
                it.lastMessagePreview.lowercase().contains(q)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Header row matching Reference Image 1
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TelefamLogoBadge(size = 38.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircleIconAction(
                    icon = if (searchOpen) LucideIcons.X else LucideIcons.Search,
                    contentDescription = "Search chats",
                    fill = circleFill,
                    border = circleBorder,
                    testTag = "chats_search_button",
                    onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) searchQuery = ""
                    }
                )
                CircleIconAction(
                    icon = LucideIcons.Settings,
                    contentDescription = "Chat settings",
                    fill = circleFill,
                    border = circleBorder,
                    badgeCount = pendingRequestCount,
                    testTag = "chats_settings_button",
                    onClick = onOpenSettings
                )
            }
        }

        Text(
            text = "Chats",
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
        )

        if (searchOpen) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(40) },
                placeholder = { Text("Search") },
                leadingIcon = { Icon(LucideIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(50),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .testTag("chats_search_input")
            )
        }

        // Filter pills: All | Groups | Channels
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChatFilterTab.entries.forEach { tab ->
                val active = selectedTab == tab
                Surface(
                    color = if (active) TelefamRed else circleFill,
                    contentColor = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            selectedTab = tab
                            if (tab != ChatFilterTab.ALL) onComingSoon()
                        }
                        .testTag("chats_tab_${tab.name.lowercase()}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        if (selectedTab != ChatFilterTab.ALL) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = if (selectedTab == ChatFilterTab.GROUPS) LucideIcons.Users else LucideIcons.Megaphone,
                        contentDescription = null,
                        tint = TelefamRed,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Coming Soon",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        } else {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    isLoading && filtered.isEmpty() -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            items(7) { ChatRowSkeleton() }
                        }
                    }
                    filtered.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = LucideIcons.MessageCircleMore,
                                contentDescription = "No chats",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.size(42.dp)
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 16.dp)
                        ) {
                            items(filtered, key = { it.conversationId }) { conv ->
                                ChatConversationRow(
                                    conv = conv,
                                    isDark = isDark,
                                    isTyping = conv.peerUserId in typingPeerIds,
                                    dividerColor = dividerColor,
                                    onClick = { onOpenConversation(conv) }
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
private fun ChatConversationRow(
    conv: ChatConversationEntity,
    isDark: Boolean,
    isTyping: Boolean,
    dividerColor: Color,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("chat_row_${conv.peerUserId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar with green online dot (hidden if blocked)
            Box(modifier = Modifier.size(50.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (!conv.isBlocked && !conv.peerAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = conv.peerAvatarUrl,
                            contentDescription = conv.effectiveDisplayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = conv.effectiveDisplayName.take(1).uppercase(),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (!conv.isBlocked && conv.showOnline && conv.peerOnline) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(13.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF10B981))
                            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = conv.effectiveDisplayName,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.1).sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (isDark) Color.White else MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f)
                    )
                    if (conv.isMuted) {
                        Icon(
                            LucideIcons.BellOff,
                            contentDescription = "Muted",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp).padding(end = 2.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (conv.lastMessageTsEpochMs > 0L) {
                        Text(
                            text = formatChatTimestamp(conv.lastMessageTsEpochMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (conv.unreadCount > 0) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (conv.lastMessageIsOutgoing && !isTyping) {
                        val isFailed = conv.lastMessageStatus == MessageDeliveryState.FAILED.wireValue
                        val isPending = conv.lastMessageStatus == MessageDeliveryState.PENDING_OFFLINE.wireValue
                        Icon(
                            imageVector = when {
                                isFailed -> LucideIcons.AlertCircle
                                isPending -> LucideIcons.Clock
                                else -> LucideIcons.Check
                            },
                            contentDescription = if (isFailed) "Failed" else null,
                            tint = if (isFailed) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (conv.lastMessageIsViewOnce && !isTyping) {
                        ViewOnceMiniBadge()
                        Spacer(modifier = Modifier.width(5.dp))
                    }
                    Text(
                        text = if (isTyping) "typing…" else conv.lastMessagePreview,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Normal),
                        color = if (isTyping) Color(0xFF10B981) else if (isDark) Color(0xFFC8C8D2) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (conv.unreadCount > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .heightIn(min = 20.dp)
                                .clip(RoundedCornerShape(50))
                                .background(TelefamRed)
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (conv.unreadCount > 99) "99+" else conv.unreadCount.toString(),
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(start = 78.dp))
    }
}

@Composable
private fun ViewOnceMiniBadge() {
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(CircleShape)
            .border(1.3.dp, TelefamRed, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text("1", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = TelefamRed)
    }
}

@Composable
private fun ChatRowSkeleton() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(modifier = Modifier.fillMaxWidth(0.45f).height(14.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)))
            Box(modifier = Modifier.fillMaxWidth(0.75f).height(11.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)))
        }
    }
}

@Composable
private fun CircleIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    fill: Color,
    border: Color,
    testTag: String,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    val badgeText = ChatPrivacyUiHelpers.formatBadgeCount(badgeCount)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(CircleShape)
                .background(fill)
                .border(1.dp, border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
        }
        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = (-1).dp, y = 1.dp)
                    .heightIn(min = 18.dp)
                    .clip(RoundedCornerShape(50))
                    .background(TelefamRed)
                    .border(1.5.dp, MaterialTheme.colorScheme.background, RoundedCornerShape(50))
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

private fun formatChatTimestamp(epochMs: Long): String {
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
