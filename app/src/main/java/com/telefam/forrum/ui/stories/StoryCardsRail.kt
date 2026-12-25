package com.telefam.forrum.ui.stories

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.telefam.forrum.data.stories.StoryCatalog
import com.telefam.forrum.data.stories.StoryFeedRanker
import com.telefam.forrum.data.stories.StoryGroupModel
import com.telefam.forrum.data.stories.StoryItemModel
import com.telefam.forrum.data.stories.StoryUploadProgress
import com.telefam.forrum.data.stories.StoryUploadState
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.theme.TelefamRedDeep

/**
 * Horizontal rail of vertical rounded Story Preview Cards for Home.
 * Owner card always appears first (with rounding upload progress ring while uploading).
 * Other users show their first unseen photo/video thumbnail and advance dynamically.
 */
@Composable
fun StoryCardsRail(
    stories: List<StoryGroupModel>,
    ownerAvatarBitmap: ImageBitmap?,
    ownerAvatarUrl: String?,
    uploadState: StoryUploadProgress?,
    onCreateStory: () -> Unit,
    onOpenStory: (StoryGroupModel) -> Unit,
    onOpenModerationModal: ((StoryGroupModel) -> Unit)? = null,
    onRetryUpload: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ranked = StoryFeedRanker.rankForHome(stories, includeSeen = false)
    val ownerStory = ranked.firstOrNull { it.isOwner }
    val others = ranked.filterNot { it.isOwner }

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("stories_cards_rail"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "owner_story_card") {
            OwnerStoryCard(
                ownerStory = ownerStory,
                ownerAvatarBitmap = ownerAvatarBitmap,
                ownerAvatarUrl = ownerAvatarUrl,
                uploadState = uploadState,
                isDark = isDark,
                onCreateStory = onCreateStory,
                onOpenOwnerStory = { ownerStory?.let(onOpenStory) },
                onOpenModerationModal = { ownerStory?.let { onOpenModerationModal?.invoke(it) } },
                onRetryUpload = onRetryUpload
            )
        }

        items(items = others, key = { "${it.ownerId}_${it.storyId}" }) { group ->
            OtherStoryCard(
                group = group,
                isDark = isDark,
                onClick = { onOpenStory(group) }
            )
        }
    }
}

@Composable
private fun OwnerStoryCard(
    ownerStory: StoryGroupModel?,
    ownerAvatarBitmap: ImageBitmap?,
    ownerAvatarUrl: String?,
    uploadState: StoryUploadProgress?,
    isDark: Boolean,
    onCreateStory: () -> Unit,
    onOpenOwnerStory: () -> Unit,
    onOpenModerationModal: (() -> Unit)? = null,
    onRetryUpload: (() -> Unit)?
) {
    val cardShape = RoundedCornerShape(18.dp)
    val cardBg = if (isDark) Color(0xFF141418) else Color(0xFFF3F4F6)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
    val isFailed = uploadState?.state == StoryUploadState.FAILED
    val hasWarning = ownerStory?.isFlagged == true
    val isRemoved = ownerStory?.isRemovedByModeration == true

    val previewItem = ownerStory?.previewItem

    Box(
        modifier = Modifier
            .width(108.dp)
            .height(164.dp)
            .clip(cardShape)
            .background(cardBg)
            .border(
                width = if (ownerStory != null || isFailed) 2.dp else 1.dp,
                brush = when {
                    isRemoved || isFailed -> Brush.linearGradient(listOf(Color(0xFFEF4444), Color(0xFFB91C1C)))
                    hasWarning -> Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFD97706)))
                    ownerStory != null -> Brush.linearGradient(listOf(TelefamRedBright, TelefamRed))
                    else -> Brush.linearGradient(listOf(borderColor, borderColor))
                },
                shape = cardShape
            )
            .clickable {
                when {
                    isRemoved && onOpenModerationModal != null -> onOpenModerationModal()
                    isFailed && ownerStory == null && onRetryUpload != null -> onRetryUpload()
                    ownerStory != null -> onOpenOwnerStory() // Instant local playback even while uploading silently
                    else -> onCreateStory()
                }
            }
            .testTag("owner_story_card")
            .semantics { contentDescription = "Your story" }
    ) {
        when {
            !uploadState?.coverUri.isNullOrBlank() && isFailed -> {
                AsyncImage(
                    model = uploadState?.coverUri,
                    contentDescription = "Your story",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            previewItem != null -> {
                StoryCardPreviewMedia(item = previewItem, modifier = Modifier.fillMaxSize())
            }
            ownerAvatarBitmap != null -> {
                androidx.compose.foundation.Image(
                    bitmap = ownerAvatarBitmap,
                    contentDescription = "Your avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            !ownerAvatarUrl.isNullOrBlank() -> {
                AsyncImage(
                    model = ownerAvatarUrl,
                    contentDescription = "Your avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Bottom readability scrim
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.2f),
                        0.55f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = if (isFailed) 0.72f else 0.62f)
                    )
                )
        )

        // Show quiet retry affordance ONLY on permanent upload failure (zero spinners on Home!)
        if (isFailed) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
                    .background(Color(0xFFDC2626).copy(alpha = 0.88f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LucideIcons.RefreshCw,
                    contentDescription = "Retry upload",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Top-left moderation warning/removed badge for owner
        if (hasWarning || isRemoved) {
            val badgeColor = if (isRemoved) TelefamRed else Color(0xFFF59E0B)
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clickable { onOpenModerationModal?.invoke() }
                    .testTag("owner_story_moderation_badge"),
                shape = RoundedCornerShape(8.dp),
                color = badgeColor
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(LucideIcons.AlertCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
                    Text(
                        text = if (isRemoved) "Removed" else "Warning",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Top-right quick add (+) button when owner already has a story
        if (ownerStory != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clickable(onClick = onCreateStory)
                    .testTag("owner_story_add_more_button"),
                contentAlignment = Alignment.TopEnd
            ) {
                Box(
                    modifier = Modifier
                        .padding(8.dp)
                        .size(28.dp)
                        .background(TelefamRed, CircleShape)
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.Plus,
                        contentDescription = "Add story",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }

        // Bottom label & create button
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (ownerStory == null && !isFailed) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .background(
                            Brush.verticalGradient(listOf(TelefamRedBright, TelefamRed, TelefamRedDeep)),
                            CircleShape
                        )
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.Plus,
                        contentDescription = "Create story",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = when {
                    isFailed -> "Retry"
                    ownerStory != null -> "Your story"
                    else -> "Create"
                },
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun OtherStoryCard(
    group: StoryGroupModel,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(18.dp)
    val cardBg = if (isDark) Color(0xFF141418) else Color(0xFFE5E7EB)
    val previewItem = group.previewItem
    val hasUnseen = group.hasUnseen

    Box(
        modifier = Modifier
            .width(108.dp)
            .height(164.dp)
            .clip(cardShape)
            .background(cardBg)
            .border(
                width = if (hasUnseen) 2.dp else 1.dp,
                brush = if (hasUnseen) {
                    Brush.linearGradient(listOf(TelefamRedBright, TelefamRed))
                } else {
                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.16f)))
                },
                shape = cardShape
            )
            .clickable(onClick = onClick)
            .testTag("story_card_${group.ownerId}")
            .semantics { contentDescription = "${group.ownerDisplayName}'s story" }
    ) {
        if (previewItem != null) {
            StoryCardPreviewMedia(item = previewItem, modifier = Modifier.fillMaxSize())
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.3f),
                        0.5f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.68f)
                    )
                )
        )

        // Small avatar chip top-left with online indicator
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(30.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(Color(0xFF27272A))
                        .border(2.dp, if (hasUnseen) TelefamRedBright else Color.White.copy(alpha = 0.5f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (!group.ownerAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = group.ownerAvatarUrl,
                            contentDescription = group.ownerDisplayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = group.ownerDisplayName.take(1).uppercase(),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (group.ownerOnline) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(9.dp)
                            .background(Color(0xFF22C55E), CircleShape)
                            .border(1.5.dp, Color.Black, CircleShape)
                    )
                }
            }
        }

        if (group.aiLabeled) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.62f),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.25f))
            ) {
                Text(
                    text = "AI",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }

        Text(
            text = group.ownerDisplayName.ifBlank { group.ownerUsername },
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 9.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun StoryCardPreviewMedia(
    item: StoryItemModel,
    modifier: Modifier = Modifier
) {
    if (item.mediaKind == "TEXT") {
        val bg = StoryCatalog.textBackground(item.textBgId)
        Box(
            modifier = modifier.background(
                Brush.linearGradient(listOf(Color(bg.startHex), Color(bg.endHex)))
            ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = item.textBody.orEmpty(),
                color = StoryCatalog.hexToColor(item.textColorHex, Color.White),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
    } else if (item.mediaKind == "VIDEO" && item.thumbnailUrl.isNullOrBlank()) {
        // Polished gradient card while server FFmpeg extracts the video thumbnail (avoids harsh black box)
        Box(
            modifier = modifier.background(
                Brush.linearGradient(listOf(Color(0xFF2B2036), Color(0xFF171722), Color(0xFF261824)))
            ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(Color.White.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = LucideIcons.Video,
                    contentDescription = "Video story",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    } else {
        Box(
            modifier = modifier.background(
                Brush.linearGradient(listOf(Color(0xFF23202B), Color(0xFF16161C)))
            )
        ) {
            AsyncImage(
                model = item.thumbnailUrl ?: item.mediaUrl,
                contentDescription = "Story preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
