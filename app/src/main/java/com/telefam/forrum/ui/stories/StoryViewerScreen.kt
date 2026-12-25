package com.telefam.forrum.ui.stories

import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.telefam.forrum.data.stories.StoryAudienceMember
import com.telefam.forrum.data.stories.StoryCatalog
import com.telefam.forrum.data.stories.StoryGroupModel
import com.telefam.forrum.data.stories.StoryMediaCache
import com.telefam.forrum.data.stories.StoryOverlay
import com.telefam.forrum.data.stories.StoryVisibility
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen Story Viewer matching reference image 2:
 * - Segmented progress bars with auto-next and long-press pause
 * - Aspect-ratio-adaptive media over blurred matching ambient backdrop (no clipping or overlap!)
 * - Adaptive HLS ExoPlayer with playback speed selector (0.5x / 1x / 1.5x / 2x)
 * - Strictly separated Owner vs Viewer chrome:
 *   - OWNER: NO reply box; clickable Views & Likes lists; 3-dots Edit privacy & Delete; Next user arrow
 *   - VIEWER: Reply-to-inbox capsule; Heart morphs to Send while typing + Sent state; Report / Mute / Block
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoryViewerScreen(
    storyGroups: List<StoryGroupModel>,
    initialGroupIndex: Int,
    ownerAvatarUrl: String?,
    mutualFriends: List<StoryAudienceMember>,
    decodeOverlays: (String?) -> List<StoryOverlay>,
    onMarkViewed: suspend (itemId: String) -> Unit,
    onToggleLike: suspend (itemId: String) -> Result<Boolean>,
    onListViewers: suspend (itemId: String) -> Result<List<StoryAudienceMember>>,
    onListLikers: suspend (itemId: String) -> Result<List<StoryAudienceMember>>,
    onReplyToInbox: (group: StoryGroupModel, itemId: String, replyText: String) -> Unit,
    onUpdatePrivacy: suspend (storyId: String, visibility: StoryVisibility, customIds: List<String>) -> Result<Unit>,
    onDeleteStory: suspend (storyId: String) -> Result<Unit>,
    onMuteUser: suspend (targetUserId: String) -> Result<Unit>,
    onBlockUser: (targetUserId: String) -> Unit,
    onReportItem: suspend (itemId: String, reason: String) -> Result<String>,
    onSubmitAppeal: suspend (storyId: String, note: String) -> Result<String> = { _, _ -> Result.failure(IllegalStateException("Unavailable")) },
    onFeedback: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Freeze story queue snapshot at open so marking items viewed on Home never shifts/crashes the active viewer!
    val stableGroups = remember(storyGroups) { storyGroups }
    if (stableGroups.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        return
    }

    var groupIndex by remember(initialGroupIndex) {
        mutableIntStateOf(initialGroupIndex.coerceIn(0, stableGroups.lastIndex))
    }
    val safeGroupIndex = groupIndex.coerceIn(0, stableGroups.lastIndex)
    val group = stableGroups[safeGroupIndex]
    if (group.items.isEmpty()) {
        LaunchedEffect(group.storyId) { onClose() }
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        return
    }

    var itemIndex by remember(group.storyId) {
        mutableIntStateOf(group.nextUnseenStartIndex.coerceIn(0, group.items.lastIndex))
    }
    val safeItemIndex = itemIndex.coerceIn(0, group.items.lastIndex)
    val item = group.items[safeItemIndex]

    var progress by remember(item.id) { mutableFloatStateOf(0f) }
    var isHoldingPause by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var replyText by remember(group.storyId, item.id) { mutableStateOf("") }
    var replySent by remember(group.storyId, item.id) { mutableStateOf(false) }
    var localLiked by remember(item.id) { mutableStateOf(item.isLiked) }
    var menuExpanded by remember { mutableStateOf(false) }
    var audienceSheetTitle by remember { mutableStateOf<String?>(null) }
    var audienceMembers by remember { mutableStateOf<List<StoryAudienceMember>>(emptyList()) }
    var showEditPrivacySheet by remember { mutableStateOf(false) }
    var showModerationModal by remember { mutableStateOf(false) }
    var musicPreparedUrl by remember { mutableStateOf<String?>(null) }
    var musicReady by remember { mutableStateOf(false) }

    val musicPlayer = remember { MediaPlayer() }
    DisposableEffect(Unit) {
        onDispose {
            runCatching {
                musicPlayer.setOnPreparedListener(null)
                musicPlayer.setOnErrorListener(null)
                if (musicReady) {
                    runCatching { if (musicPlayer.isPlaying) musicPlayer.stop() }
                }
                musicPlayer.release()
            }
        }
    }

    val isPaused = isHoldingPause || menuExpanded || audienceSheetTitle != null || showEditPrivacySheet || showModerationModal || replyText.isNotBlank()

    LaunchedEffect(group.musicPreviewUrl, isPaused) {
        val url = group.musicPreviewUrl
        if (url.isNullOrBlank()) {
            if (musicReady) runCatching { if (musicPlayer.isPlaying) musicPlayer.stop() }
            musicReady = false
            musicPreparedUrl = null
            return@LaunchedEffect
        }
        if (isPaused) {
            if (musicReady) runCatching { if (musicPlayer.isPlaying) musicPlayer.pause() }
            return@LaunchedEffect
        }
        runCatching {
            if (musicPreparedUrl != url || !musicReady) {
                musicReady = false
                musicPreparedUrl = url
                musicPlayer.reset()
                musicPlayer.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                musicPlayer.setDataSource(url)
                musicPlayer.isLooping = true
                musicPlayer.setOnErrorListener { _, _, _ ->
                    musicReady = false
                    true
                }
                musicPlayer.setOnPreparedListener { mp ->
                    musicReady = true
                    if (!isPaused) runCatching { mp.start() }
                }
                musicPlayer.prepareAsync()
            } else {
                if (!musicPlayer.isPlaying) musicPlayer.start()
            }
        }.onFailure {
            musicReady = false
        }
    }

    // Record view asynchronously off UI flow when opening a non-owner, non-local item
    LaunchedEffect(item.id) {
        if (!group.isOwner && !group.isLocalOptimistic && !item.id.startsWith("local_")) {
            runCatching { onMarkViewed(item.id) }
        }
    }

    fun goNext() {
        if (safeItemIndex < group.items.lastIndex) {
            itemIndex = safeItemIndex + 1
        } else if (safeGroupIndex < stableGroups.lastIndex) {
            groupIndex = safeGroupIndex + 1
        } else {
            onClose()
        }
    }

    fun goPrev() {
        if (safeItemIndex > 0) {
            itemIndex = safeItemIndex - 1
        } else if (safeGroupIndex > 0) {
            groupIndex = safeGroupIndex - 1
        } else {
            progress = 0f
        }
    }

    // Auto-advance timer matching media duration & playback speed
    LaunchedEffect(item.id, isPaused, playbackSpeed) {
        val durationMs = item.effectivePlaybackDurationMs.toFloat().coerceAtLeast(3_000f)
        val tickMs = 50L
        while (progress < 1f) {
            if (!isPaused) {
                progress = (progress + (tickMs * playbackSpeed) / durationMs).coerceAtMost(1f)
            }
            delay(tickMs)
        }
        if (!isPaused) goNext()
    }

    BackHandler { onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(item.id) {
                detectTapGestures(
                    onLongPress = { isHoldingPause = true },
                    onPress = {
                        val released = tryAwaitRelease()
                        if (released) isHoldingPause = false
                    },
                    onTap = { offset ->
                        if (offset.x < size.width * 0.30f) goPrev()
                        else goNext()
                    }
                )
            }
            .testTag("story_viewer_screen")
    ) {
        // Soft ambient backdrop so ANY aspect ratio fits cleanly without harsh black screen or API<31 GPU crashes
        val bgMediaUrl = if (item.mediaKind == "VIDEO") item.thumbnailUrl else (item.thumbnailUrl ?: item.mediaUrl)
        if (item.mediaKind == "TEXT") {
            val bgSpec = StoryCatalog.textBackground(item.textBgId)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(Color(bgSpec.startHex), Color(bgSpec.endHex))))
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(0xFF1F1B24), Color(0xFF101016), Color(0xFF18121B))))
            )
            if (!bgMediaUrl.isNullOrBlank()) {
                val blurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(32.dp) else Modifier
                AsyncImage(
                    model = bgMediaUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(blurMod)
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.44f)))
            }
        }

        // Main media centered preserving its natural aspect ratio
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 84.dp, bottom = 110.dp),
            contentAlignment = Alignment.Center
        ) {
            when (item.mediaKind) {
                "TEXT" -> {
                    Text(
                        text = item.textBody.orEmpty(),
                        color = StoryCatalog.hexToColor(item.textColorHex, Color.White),
                        fontFamily = storyFontFamily(item.textFontId),
                        fontWeight = storyFontWeight(item.textFontId),
                        fontSize = 28.sp,
                        lineHeight = 36.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 28.dp)
                    )
                }
                "VIDEO" -> {
                    val videoUri = item.hlsUrl ?: item.mediaUrl
                    if (!videoUri.isNullOrBlank()) {
                        StoryVideoPlaybackPane(
                            videoUrl = videoUri,
                            audioFallbackUrl = item.audioFallbackUrl,
                            posterThumbnailUrl = item.thumbnailUrl,
                            paused = isPaused,
                            speed = playbackSpeed,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(item.aspectRatio, matchHeightConstraintsFirst = item.aspectRatio < 0.8f)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(item.aspectRatio, matchHeightConstraintsFirst = item.aspectRatio < 0.8f),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(32.dp))
                        }
                    }
                }
                else -> {
                    AsyncImage(
                        model = item.mediaUrl ?: item.thumbnailUrl,
                        contentDescription = "Story photo",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Read-only overlays (cover text + transparent autoplay Klipdrop stickers)
            StoryOverlaysLayer(
                overlays = remember(item.overlaysJson) { decodeOverlays(item.overlaysJson) },
                editable = false,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top readability gradient
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)))
        )

        // Top safe-area progress bars + header chrome (matching reference image 2)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                group.items.forEachIndexed { idx, _ ->
                    val segProgress = when {
                        idx < safeItemIndex -> 1f
                        idx == safeItemIndex -> progress
                        else -> 0f
                    }
                    LinearProgressIndicator(
                        progress = { segProgress },
                        modifier = Modifier
                            .weight(1f)
                            .height(2.8.dp)
                            .clip(CircleShape),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.34f)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(40.dp)) {
                    AsyncImage(
                        model = group.ownerAvatarUrl,
                        contentDescription = group.ownerDisplayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Color(0xFF27272A))
                            .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                    )
                    if (group.ownerOnline) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(11.dp)
                                .background(Color(0xFF22C55E), CircleShape)
                                .border(2.dp, Color.Black, CircleShape)
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = group.ownerDisplayName.ifBlank { group.ownerUsername },
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (group.aiLabeled) {
                            Surface(
                                shape = RoundedCornerShape(5.dp),
                                color = Color.White.copy(alpha = 0.2f)
                            ) {
                                Text("AI", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(
                            text = relativeTimeLabel(item.createdAtEpochMs),
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 12.sp
                        )
                        Icon(
                            imageVector = when (StoryVisibility.fromWire(group.visibility)) {
                                StoryVisibility.PUBLIC -> LucideIcons.Globe
                                StoryVisibility.FRIENDS -> LucideIcons.Users
                                StoryVisibility.CUSTOM -> LucideIcons.UserCheck
                            },
                            contentDescription = group.visibility,
                            tint = Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(13.dp)
                        )
                        if (!group.locationLabel.isNullOrBlank()) {
                            Text("• ${group.locationLabel}", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }

                // Speed toggle pill (always accessible for videos & stories)
                if (item.mediaKind == "VIDEO") {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.5f),
                        modifier = Modifier
                            .height(34.dp)
                            .clickable {
                                val nextIdx = (StoryCatalog.PLAYBACK_SPEEDS.indexOf(playbackSpeed) + 1) % StoryCatalog.PLAYBACK_SPEEDS.size
                                playbackSpeed = StoryCatalog.PLAYBACK_SPEEDS[nextIdx]
                            }
                            .testTag("story_speed_toggle")
                    ) {
                        Box(modifier = Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                            Text("${playbackSpeed}x", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("story_viewer_menu_button")
                    ) {
                        Icon(LucideIcons.MoreVertical, contentDescription = "More", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (group.isOwner) {
                            DropdownMenuItem(
                                text = { Text("Privacy") },
                                leadingIcon = { Icon(LucideIcons.Users, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    showEditPrivacySheet = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Remove", color = TelefamRed) },
                                leadingIcon = { Icon(LucideIcons.Trash2, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    scope.launch {
                                        onDeleteStory(group.storyId).onSuccess {
                                            onFeedback("Story removed")
                                            onClose()
                                        }
                                    }
                                }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text("Report") },
                                leadingIcon = { Icon(LucideIcons.Flag, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    scope.launch {
                                        onReportItem(item.id, "OTHER").onSuccess { onFeedback("Reported") }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Mute") },
                                leadingIcon = { Icon(LucideIcons.BellOff, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    scope.launch {
                                        onMuteUser(group.ownerId).onSuccess {
                                            onFeedback("Stories muted")
                                            onClose()
                                        }
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Block", color = TelefamRed) },
                                leadingIcon = { Icon(LucideIcons.Ban, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp)) },
                                onClick = {
                                    menuExpanded = false
                                    onBlockUser(group.ownerId)
                                    onClose()
                                }
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("story_viewer_close_button")
                ) {
                    Icon(LucideIcons.X, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }
        }

        // Bottom gradient scrim + Music chip + Link CTA + STRICT Owner/Viewer bottom controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!group.musicTitle.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.62f),
                        border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.2f)),
                        modifier = Modifier.height(40.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(LucideIcons.Music, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                            Text(group.musicTitle, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(LucideIcons.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(15.dp))
                        }
                    }
                }

                if (!group.linkUrl.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier
                            .height(40.dp)
                            .clickable {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(group.linkUrl)))
                                }
                            }
                            .testTag("story_link_cta_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(LucideIcons.ExternalLink, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                            Text(group.linkLabel?.ifBlank { "Open" } ?: "Open", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
                if (group.hasModerationWarning) {
                    val isRemoved = group.isRemovedByModeration
                    val badgeColor = if (isRemoved) TelefamRed else Color(0xFFF59E0B)
                    Surface(
                        shape = CircleShape,
                        color = badgeColor.copy(alpha = 0.92f),
                        modifier = Modifier
                            .height(40.dp)
                            .clickable { showModerationModal = true }
                            .testTag("story_viewer_moderation_review_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(LucideIcons.AlertCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Text(
                                text = if (isRemoved) "Removed" else "Warning",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            if (group.isOwner) {
                // OWNER bottom bar: NO reply box! Clickable Views & Likes + Next user story icon
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .height(48.dp)
                                .clickable {
                                    scope.launch {
                                        audienceMembers = onListViewers(item.id).getOrDefault(emptyList())
                                        audienceSheetTitle = "Views (${item.viewsCount})"
                                    }
                                }
                                .testTag("story_owner_views_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(LucideIcons.Eye, contentDescription = "Views", tint = Color.White, modifier = Modifier.size(18.dp))
                                Text("${item.viewsCount}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .height(48.dp)
                                .clickable {
                                    scope.launch {
                                        audienceMembers = onListLikers(item.id).getOrDefault(emptyList())
                                        audienceSheetTitle = "Likes (${item.likesCount})"
                                    }
                                }
                                .testTag("story_owner_likes_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(LucideIcons.HeartFilled, contentDescription = "Likes", tint = TelefamRed, modifier = Modifier.size(18.dp))
                                Text("${item.likesCount}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (safeGroupIndex < stableGroups.lastIndex) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.6f),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.24f)),
                            modifier = Modifier
                                .size(48.dp)
                                .clickable { groupIndex = safeGroupIndex + 1 }
                                .testTag("story_next_user_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(LucideIcons.SkipForward, contentDescription = "Next story", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            } else {
                // VIEWER bottom bar: Reply-to-inbox capsule + Heart morphing to Send while typing + Sent state
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.58f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = ownerAvatarUrl ?: group.ownerAvatarUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF27272A))
                            )
                            BasicTextField(
                                value = replyText,
                                onValueChange = {
                                    replyText = it
                                    if (replySent) replySent = false
                                },
                                singleLine = true,
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(Color.White),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("story_viewer_reply_input"),
                                decorationBox = { inner ->
                                    if (replyText.isEmpty()) {
                                        Text(
                                            text = if (replySent) "Sent" else "Reply to ${group.ownerDisplayName.ifBlank { group.ownerUsername }}...",
                                            color = if (replySent) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.72f),
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    inner()
                                }
                            )
                        }
                    }

                    val hasText = replyText.isNotBlank()
                    Surface(
                        shape = CircleShape,
                        color = if (hasText) TelefamRed else Color.Black.copy(alpha = 0.58f),
                        border = if (hasText) null else BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                        modifier = Modifier
                            .size(50.dp)
                            .clickable {
                                if (hasText) {
                                    val msg = replyText.trim()
                                    replyText = ""
                                    replySent = true
                                    onReplyToInbox(group, item.id, msg)
                                } else {
                                    localLiked = !localLiked
                                    scope.launch {
                                        onToggleLike(item.id).onSuccess { liked -> localLiked = liked }
                                    }
                                }
                            }
                            .testTag(if (hasText) "story_viewer_send_reply_button" else "story_viewer_like_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(targetState = hasText, label = "heart_to_send") { showSend ->
                                Icon(
                                    imageVector = when {
                                        showSend -> LucideIcons.Send
                                        localLiked -> LucideIcons.HeartFilled
                                        else -> LucideIcons.HeartOutline
                                    },
                                    contentDescription = if (showSend) "Send reply" else "Like",
                                    tint = if (!showSend && localLiked) TelefamRed else Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    audienceSheetTitle?.let { title ->
        ModalBottomSheet(
            onDismissRequest = { audienceSheetTitle = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF141418)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                if (audienceMembers.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                        Text("None yet", color = Color.White.copy(alpha = 0.6f))
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(audienceMembers, key = { it.userId }) { m ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                AsyncImage(
                                    model = m.avatarUrl,
                                    contentDescription = m.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF27272A))
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.displayName, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("@${m.username}", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditPrivacySheet) {
        StoryPrivacySheet(
            visibility = StoryVisibility.fromWire(group.visibility),
            customIds = group.customAudienceIds.toSet(),
            mutualFriends = mutualFriends,
            onApply = { vis, ids ->
                scope.launch {
                    onUpdatePrivacy(group.storyId, vis, ids.toList()).onSuccess {
                        onFeedback("Privacy updated")
                    }
                }
                showEditPrivacySheet = false
            },
            onDismiss = { showEditPrivacySheet = false }
        )
    }
    if (showModerationModal) {
        StoryModerationModal(
            group = group,
            onSubmitAppeal = onSubmitAppeal,
            onDeleteStory = { id ->
                onDeleteStory(id).also { if (it.isSuccess) onClose() }
            },
            onFeedback = onFeedback,
            onDismiss = { showModerationModal = false }
        )
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun StoryVideoPlaybackPane(
    videoUrl: String,
    audioFallbackUrl: String?,
    posterThumbnailUrl: String?,
    paused: Boolean,
    speed: Float,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var usingAudioFallback by remember(videoUrl) { mutableStateOf(false) }
    var firstFrameRendered by remember(videoUrl, usingAudioFallback) { mutableStateOf(false) }
    var isBuffering by remember(videoUrl, usingAudioFallback) { mutableStateOf(true) }
    var showDelayedSpinner by remember(videoUrl, usingAudioFallback) { mutableStateOf(false) }
    var playerError by remember(videoUrl, usingAudioFallback) { mutableStateOf(false) }

    val activeStreamUrl = if (usingAudioFallback && !audioFallbackUrl.isNullOrBlank()) audioFallbackUrl else videoUrl
    val isFastNet = remember(context) { StoryMediaCache.isFastUnconstrainedNetwork(context) }

    val player = remember(activeStreamUrl) {
        val trackSelector = DefaultTrackSelector(context).apply {
            parameters = buildUponParameters()
                .apply {
                    if (!isFastNet) {
                        setMaxVideoBitrate(500_000)
                    }
                }
                .build()
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 1_500,
                /* maxBufferMs = */ 15_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000
            )
            .build()
        val dataSourceFactory = DefaultDataSource.Factory(
            context,
            StoryMediaCache.buildDataSourceFactory(context)
        )
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        firstFrameRendered = true
                        isBuffering = false
                        showDelayedSpinner = false
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        when (playbackState) {
                            Player.STATE_BUFFERING -> isBuffering = true
                            Player.STATE_READY -> {
                                isBuffering = false
                                showDelayedSpinner = false
                                if (usingAudioFallback) {
                                    // Audio-only has no video frames to trigger onRenderedFirstFrame
                                    firstFrameRendered = true
                                }
                            }
                            else -> Unit
                        }
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        if (!usingAudioFallback && !audioFallbackUrl.isNullOrBlank()) {
                            usingAudioFallback = true
                        } else {
                            playerError = true
                            isBuffering = false
                            showDelayedSpinner = false
                        }
                    }
                })
                runCatching {
                    setMediaItem(MediaItem.fromUri(Uri.parse(activeStreamUrl)))
                    repeatMode = Player.REPEAT_MODE_ONE
                    prepare()
                    playWhenReady = !paused
                }.onFailure {
                    if (!usingAudioFallback && !audioFallbackUrl.isNullOrBlank()) {
                        usingAudioFallback = true
                    } else {
                        playerError = true
                    }
                }
            }
    }

    // Delayed loading spinner: show ONLY if loading takes longer than 350ms
    LaunchedEffect(isBuffering, firstFrameRendered, playerError) {
        if (isBuffering && !playerError) {
            delay(350L)
            if (isBuffering && !playerError) {
                showDelayedSpinner = true
            }
        } else {
            showDelayedSpinner = false
        }
    }

    // Automatic audio-only fallback when video stalls buffering >4s on ultra-weak connection
    LaunchedEffect(isBuffering, usingAudioFallback, audioFallbackUrl, paused) {
        if (isBuffering && !paused && !usingAudioFallback && !audioFallbackUrl.isNullOrBlank()) {
            delay(4_000L)
            if (isBuffering && !paused && !usingAudioFallback) {
                usingAudioFallback = true
            }
        }
    }

    LaunchedEffect(paused, speed) {
        runCatching {
            player.playWhenReady = !paused
            player.playbackParameters = PlaybackParameters(speed)
        }
    }
    DisposableEffect(player) {
        onDispose { runCatching { player.release() } }
    }

    val showPoster = usingAudioFallback || !firstFrameRendered || playerError
    val posterAlpha by animateFloatAsState(
        targetValue = if (showPoster) 1f else 0f,
        label = "story_video_poster_fade"
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    this.player = player
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize()
        )

        // Poster overlay stays visible until first frame renders (or continuously in audio-only fallback mode)
        if (posterAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(posterAlpha)
                    .background(Brush.verticalGradient(listOf(Color(0xFF231E2A), Color(0xFF141219)))),
                contentAlignment = Alignment.Center
            ) {
                if (!posterThumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = posterThumbnailUrl,
                        contentDescription = "Video thumbnail",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                when {
                    playerError -> {
                        Text("Unable to play", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    showDelayedSpinner -> {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(Color.Black.copy(alpha = 0.48f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }

        // Compact audio-only pill when playing low-bandwidth fallback stream (tap to retry video)
        if (usingAudioFallback) {
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.65f),
                border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.28f)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 14.dp)
                    .height(34.dp)
                    .clickable {
                        usingAudioFallback = false
                        playerError = false
                        isBuffering = true
                    }
                    .testTag("story_audio_only_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(LucideIcons.Music, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Text("Audio only", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun relativeTimeLabel(epochMs: Long): String {
    if (epochMs <= 0L) return "now"
    val diffSec = ((System.currentTimeMillis() - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60 -> "now"
        diffSec < 3600 -> "${diffSec / 60}m ago"
        diffSec < 86400 -> "${diffSec / 3600}h ago"
        else -> "${diffSec / 86400}d ago"
    }
}
