package com.telefam.forrum.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.telefam.forrum.data.contacts.ContactUser
import com.telefam.forrum.data.contacts.RelationshipState
import com.telefam.forrum.data.profile.SocialListSheetState
import com.telefam.forrum.data.profile.SocialListType
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.StatusSuccess
import com.telefam.forrum.ui.theme.TelefamRed

/**
 * Reusable spring-animated modal sheet displaying Followers, Following, and Subscribers
 * for both Owner Profile and visited User Profiles.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialListSheet(
    state: SocialListSheetState,
    ownerUserId: String?,
    onSelectType: (SocialListType) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onUserClick: (ContactUser) -> Unit,
    onFollowClick: (ContactUser) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.testTag("social_list_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = state.targetDisplayName.ifBlank { "Connections" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("social_list_close_button")
                ) {
                    Icon(
                        imageVector = LucideIcons.X,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            // Tab pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SocialListType.entries.forEach { type ->
                    val selected = state.activeType == type
                    Surface(
                        onClick = { onSelectType(type) },
                        shape = RoundedCornerShape(50),
                        color = if (selected) TelefamRed else MaterialTheme.colorScheme.surface,
                        border = if (selected) null else androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("social_tab_${type.wireValue}")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = type.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = state.activeType,
                transitionSpec = {
                    (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                        slideInVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { it / 12 })
                        .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                },
                label = "social_list_tab_content",
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { tab ->
                when {
                    tab == SocialListType.SUBSCRIBERS -> {
                        SubscribersComingSoonPane()
                    }
                    state.isLoading && state.items.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = TelefamRed,
                                modifier = Modifier.size(30.dp),
                                strokeWidth = 3.dp
                            )
                        }
                    }
                    state.isOffline && state.items.isEmpty() -> {
                        SocialListMessagePane(
                            icon = LucideIcons.WifiOff,
                            title = "No Internet",
                            actionLabel = "Retry",
                            onAction = onRefresh
                        )
                    }
                    state.errorMessage != null && state.items.isEmpty() -> {
                        SocialListMessagePane(
                            icon = LucideIcons.AlertCircle,
                            title = state.errorMessage,
                            actionLabel = "Retry",
                            onAction = onRefresh
                        )
                    }
                    state.items.isEmpty() -> {
                        SocialListMessagePane(
                            icon = LucideIcons.Users,
                            title = if (tab == SocialListType.FOLLOWERS) "No followers yet" else "Not following anyone"
                        )
                    }
                    else -> {
                        val listState = rememberLazyListState()
                        val shouldLoadMore by remember {
                            derivedStateOf {
                                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                                state.hasMore && !state.isLoadingMore && lastVisible >= state.items.size - 5
                            }
                        }
                        LaunchedEffect(shouldLoadMore) {
                            if (shouldLoadMore) onLoadMore()
                        }

                        PullToRefreshBox(
                            isRefreshing = state.isLoading,
                            onRefresh = onRefresh,
                            modifier = Modifier.fillMaxWidth().fillMaxHeight()
                        ) {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                itemsIndexed(
                                    items = state.items,
                                    key = { _, user -> user.userId }
                                ) { _, user ->
                                    SocialUserRow(
                                        user = user,
                                        isSelf = ownerUserId == user.userId,
                                        isPending = user.userId in state.pendingFollowIds,
                                        onClick = { onUserClick(user) },
                                        onFollowClick = { onFollowClick(user) }
                                    )
                                }
                                if (state.isLoadingMore) {
                                    item(key = "loading_more") {
                                        Box(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                color = TelefamRed,
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.dp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SocialUserRow(
    user: ContactUser,
    isSelf: Boolean,
    isPending: Boolean,
    onClick: () -> Unit,
    onFollowClick: () -> Unit
) {
    val safeAvatarUrl = remember(user.avatarUrl, user.avatarExpiresAtEpochSec) {
        user.usableSignedAvatarUrl(allowHttpInDebug = BuildConfig.DEBUG)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp)
            .testTag("social_user_row_${user.userId}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(TelefamRed),
            contentAlignment = Alignment.Center
        ) {
            if (safeAvatarUrl != null) {
                AsyncImage(
                    model = safeAvatarUrl,
                    contentDescription = user.effectiveDisplayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(CircleShape)
                )
            } else {
                Text(
                    text = user.initialLetter,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = user.effectiveDisplayName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!user.nickname.isNullOrBlank()) {
                    Icon(
                        imageVector = LucideIcons.Tag,
                        contentDescription = "Private nickname",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Text(
                text = "@${user.username}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!isSelf) {
            Spacer(modifier = Modifier.width(8.dp))
            SocialFollowPill(
                relationship = user.relationshipState,
                isPending = isPending,
                onClick = onFollowClick
            )
        }
    }
}

@Composable
private fun SocialFollowPill(
    relationship: RelationshipState,
    isPending: Boolean,
    onClick: () -> Unit
) {
    val label = when (relationship) {
        RelationshipState.NONE -> "Follow"
        RelationshipState.FOLLOW_BACK -> "Follow Back"
        RelationshipState.FOLLOWING -> "Following"
        RelationshipState.FRIENDS -> "Friends"
    }
    val containerColor = when (relationship) {
        RelationshipState.NONE, RelationshipState.FOLLOW_BACK -> TelefamRed
        RelationshipState.FRIENDS -> StatusSuccess
        RelationshipState.FOLLOWING -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when (relationship) {
        RelationshipState.FOLLOWING -> MaterialTheme.colorScheme.onSurface
        else -> Color.White
    }

    Button(
        onClick = onClick,
        enabled = !isPending,
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = Modifier.height(48.dp)
    ) {
        if (isPending) {
            CircularProgressIndicator(
                color = contentColor,
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )
        } else {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SubscribersComingSoonPane() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(TelefamRed.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = LucideIcons.CrownFilled,
                contentDescription = null,
                tint = TelefamRed,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "0 Subscribers",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            color = TelefamRed,
            shape = RoundedCornerShape(50)
        ) {
            Text(
                text = "Coming Soon",
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun SocialListMessagePane(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(48.dp)
            ) {
                Text(actionLabel)
            }
        }
    }
}
