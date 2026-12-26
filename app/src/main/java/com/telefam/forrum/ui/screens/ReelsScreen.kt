package com.telefam.forrum.ui.screens

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.widget.Toast
import androidx.annotation.OptIn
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.telefam.forrum.data.reels.AudienceRequestDto
import com.telefam.forrum.data.reels.EditReelRequestDto
import com.telefam.forrum.data.reels.FeedbackRequestDto
import com.telefam.forrum.data.reels.InterestOptionDto
import com.telefam.forrum.data.reels.ReelItemDto
import com.telefam.forrum.data.reels.ReelsCachePolicy
import com.telefam.forrum.data.reels.ReelsDownloader
import com.telefam.forrum.data.reels.ReelsMediaCache
import com.telefam.forrum.data.reels.ReelsRealtimeClient
import com.telefam.forrum.data.reels.ReportReelRequestDto
import com.telefam.forrum.data.reels.SaveInterestsRequestDto
import com.telefam.forrum.data.reels.ShareRequestDto
import com.telefam.forrum.data.reels.TelefamReelsApi
import com.telefam.forrum.data.reels.WatchHeartbeatRequestDto
import com.telefam.forrum.ui.components.TelefamLogoBadge
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsScreen(
    ownerUserId: String,
    reelsApi: TelefamReelsApi?,
    realtimeClient: ReelsRealtimeClient?,
    commentsApi: com.telefam.forrum.data.comments.TelefamCommentsApi? = null,
    klipdropRepository: com.telefam.forrum.data.chat.KlipdropRepository? = null,
    currentDisplayName: String = "",
    currentUsername: String = "",
    currentAvatarUrl: String? = null,
    initialStartPostId: String? = null,
    onOpenSearch: () -> Unit,
    onOpenCreatorProfile: (userId: String, displayName: String, username: String) -> Unit,
    onOpenCreatorStory: (userId: String) -> Unit,
    onShowMessage: (String) -> Unit,
    onBackFromAnchor: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeMode by remember { mutableStateOf("FOR_YOU") }
    var reels by remember { mutableStateOf<List<ReelItemDto>>(emptyList()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var initialLoaded by remember { mutableStateOf(false) }

    var showInterestPicker by remember { mutableStateOf(false) }
    var interestOptions by remember { mutableStateOf<List<InterestOptionDto>>(emptyList()) }
    var savedInterests by remember { mutableStateOf<Set<String>>(emptySet()) }

    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isPaused by remember { mutableStateOf(false) }
    var showSpeedPill by remember { mutableStateOf(false) }
    var isRotatedLandscape by remember { mutableStateOf(false) }

    var menuReel by remember { mutableStateOf<ReelItemDto?>(null) }
    var editReel by remember { mutableStateOf<ReelItemDto?>(null) }
    var audienceReel by remember { mutableStateOf<ReelItemDto?>(null) }
    var reportReel by remember { mutableStateOf<ReelItemDto?>(null) }
    var commentsReel by remember { mutableStateOf<ReelItemDto?>(null) }

    fun loadFeed(mode: String, refresh: Boolean = false) {
        val api = reelsApi ?: run { initialLoaded = true; return }
        scope.launch {
            if (refresh) isRefreshing = true
            runCatching {
                val resp = api.getFeed(mode = mode, limit = 15, startPostId = initialStartPostId)
                if (resp.isSuccessful) {
                    val items = resp.body()?.items.orEmpty()
                    reels = items
                    if (items.isNotEmpty()) {
                        ReelsMediaCache.preloadUpcoming(context, items, -1)
                    }
                }
            }
            initialLoaded = true
            isRefreshing = false
        }
    }

    // Restore orientation if user exits rotated fullscreen.
    DisposableEffect(Unit) {
        onDispose {
            if (isRotatedLandscape) {
                (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // First-launch interest check (require >= 5 topics).
    LaunchedEffect(reelsApi) {
        ReelsMediaCache.clearIfLowStorage(context)
        val api = reelsApi ?: run { initialLoaded = true; return@LaunchedEffect }
        runCatching {
            val resp = api.getInterests()
            if (resp.isSuccessful) {
                val body = resp.body()
                interestOptions = body?.options.orEmpty()
                savedInterests = body?.selectedSlugs?.toSet().orEmpty()
                if (initialStartPostId == null && body?.completedOnboarding == false) {
                    showInterestPicker = true
                }
            }
        }
        loadFeed(activeMode)
    }

    // Live WebSocket delta sync + reconnect cache warm-up.
    LaunchedEffect(realtimeClient) {
        realtimeClient?.start()
        realtimeClient?.deltas?.collect { delta ->
            when (delta.type) {
                "STATS_UPDATE" -> {
                    val pid = delta.postId ?: return@collect
                    reels = reels.map { item ->
                        if (item.postId == pid) item.copy(
                            likesCount = delta.likesCount ?: item.likesCount,
                            savesCount = delta.savesCount ?: item.savesCount,
                            sharesCount = delta.sharesCount ?: item.sharesCount,
                            viewsCount = delta.viewsCount ?: item.viewsCount
                        ) else item
                    }
                }
                "FOLLOW_UPDATE" -> {
                    val tid = delta.targetUserId ?: return@collect
                    val nowFollowing = delta.isFollowing ?: return@collect
                    reels = reels.map { item ->
                        if (item.ownerUserId == tid) item.copy(isFollowingCreator = nowFollowing) else item
                    }
                }
                "PIN_UPDATE" -> {
                    val pid = delta.postId ?: return@collect
                    val pinned = delta.isPinned ?: return@collect
                    reels = reels.map { item -> if (item.postId == pid) item.copy(isPinnedOnProfile = pinned) else item }
                }
                "DELETED" -> {
                    val pid = delta.postId ?: return@collect
                    reels = reels.filterNot { it.postId == pid }
                }
                "POST_COMMENTS_COUNT_UPDATED" -> {
                    val pid = delta.postId ?: return@collect
                    val cnt = delta.totalCommentsCount ?: return@collect
                    reels = reels.map { item -> if (item.postId == pid) item.copy(commentsCount = cnt) else item }
                }
                "CACHE_HINT" -> {
                    if (reels.isNotEmpty()) ReelsMediaCache.preloadUpcoming(context, reels, -1)
                }
            }
        }
    }

    if (showInterestPicker) {
        ReelsInterestOnboardingOverlay(
            options = interestOptions,
            initialSelected = savedInterests,
            minRequired = 5,
            onConfirm = { picked ->
                savedInterests = picked.toSet()
                showInterestPicker = false
                scope.launch {
                    runCatching { reelsApi?.saveInterests(SaveInterestsRequestDto(picked)) }
                    loadFeed("FOR_YOU", refresh = true)
                }
            },
            modifier = modifier
        )
        return
    }

    val pagerState = rememberPagerState(pageCount = { reels.size })

    LaunchedEffect(pagerState.currentPage, reels.size) {
        if (reels.isNotEmpty()) {
            isPaused = false
            showSpeedPill = false
            ReelsMediaCache.preloadUpcoming(context, reels, pagerState.currentPage)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF050507))
    ) {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { loadFeed(activeMode, refresh = true) },
            modifier = Modifier.fillMaxSize()
        ) {
            if (reels.isEmpty() && initialLoaded) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(LucideIcons.Clapperboard, null, tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(44.dp))
                        Text("No videos yet", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else if (reels.isNotEmpty()) {
                VerticalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier.fillMaxSize().testTag("reels_vertical_pager")
                ) { page ->
                    val item = reels[page]
                    val isActive = page == pagerState.currentPage
                    ReelVideoPage(
                        reel = item,
                        isActive = isActive,
                        isOwner = item.ownerUserId == ownerUserId,
                        isPaused = isPaused && isActive,
                        playbackSpeed = playbackSpeed,
                        isRotated = isRotatedLandscape && isActive,
                        reelsApi = reelsApi,
                        onTogglePause = { isPaused = !isPaused },
                        onLongPressSpeed = { showSpeedPill = true },
                        onToggleRotate = {
                            val next = !isRotatedLandscape
                            isRotatedLandscape = next
                            (context as? Activity)?.requestedOrientation = if (next) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        },
                        onAvatarTap = {
                            if (item.hasUnseenPublicStory) {
                                onOpenCreatorStory(item.ownerUserId)
                            } else {
                                onOpenCreatorProfile(item.ownerUserId, item.ownerDisplayName, item.ownerUsername)
                            }
                        },
                        onProfileTap = {
                            onOpenCreatorProfile(item.ownerUserId, item.ownerDisplayName, item.ownerUsername)
                        },
                        onFollowTap = {
                            scope.launch {
                                runCatching {
                                    val resp = reelsApi?.toggleFollow(item.ownerUserId)
                                    if (resp?.isSuccessful == true) {
                                        val nowFollowing = resp.body()?.isFollowing ?: true
                                        reels = reels.map {
                                            if (it.ownerUserId == item.ownerUserId) it.copy(isFollowingCreator = nowFollowing) else it
                                        }
                                    }
                                }
                            }
                        },
                        onLikeTap = {
                            // Optimistic instant feedback, reconciled with server.
                            val nextLiked = !item.isLiked
                            reels = reels.map {
                                if (it.postId == item.postId) it.copy(
                                    isLiked = nextLiked,
                                    likesCount = (it.likesCount + if (nextLiked) 1 else -1).coerceAtLeast(0)
                                ) else it
                            }
                            scope.launch {
                                runCatching {
                                    val resp = reelsApi?.toggleLike(item.postId)
                                    val body = resp?.body()
                                    if (resp?.isSuccessful == true && body != null) {
                                        reels = reels.map {
                                            if (it.postId == item.postId) it.copy(isLiked = body.isLiked, likesCount = body.likesCount) else it
                                        }
                                    }
                                }
                            }
                        },
                        onCommentTap = { commentsReel = item },
                        onShareTap = {
                            val shareText = if (item.caption.isNotBlank()) "${item.caption}\n${item.shareUrl}" else item.shareUrl
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            runCatching { context.startActivity(Intent.createChooser(intent, "Share")) }
                            scope.launch {
                                runCatching {
                                    val resp = reelsApi?.recordShare(item.postId, ShareRequestDto("SYSTEM"))
                                    resp?.body()?.let { b ->
                                        reels = reels.map { if (it.postId == item.postId) it.copy(sharesCount = b.sharesCount) else it }
                                    }
                                }
                            }
                        },
                        onSaveTap = {
                            val nextSaved = !item.isSaved
                            reels = reels.map {
                                if (it.postId == item.postId) it.copy(
                                    isSaved = nextSaved,
                                    savesCount = (it.savesCount + if (nextSaved) 1 else -1).coerceAtLeast(0)
                                ) else it
                            }
                            scope.launch {
                                runCatching {
                                    val resp = reelsApi?.toggleSave(item.postId)
                                    val body = resp?.body()
                                    if (resp?.isSuccessful == true && body != null) {
                                        reels = reels.map {
                                            if (it.postId == item.postId) it.copy(isSaved = body.isSaved, savesCount = body.savesCount) else it
                                        }
                                    }
                                }
                            }
                        },
                        onMoreTap = { menuReel = item }
                    )
                }
            }
        }

        // Top overlay matching exact reference screenshot
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0x99000000), Color.Transparent)
                    )
                )
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .align(Alignment.TopCenter)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (onBackFromAnchor != null) {
                        IconButton(onClick = onBackFromAnchor, modifier = Modifier.testTag("reels_back_button")) {
                            Icon(LucideIcons.ArrowLeft, contentDescription = "Back", tint = Color.White)
                        }
                    } else {
                        TelefamLogoBadge(size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Row {
                            Text("Tele", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                            Text("fam", color = TelefamRed, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("reels_search_button")) {
                        Icon(LucideIcons.Search, contentDescription = "Search", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                    ReelsFeedTab(
                        label = "For You",
                        selected = activeMode == "FOR_YOU",
                        onClick = {
                            if (activeMode != "FOR_YOU") {
                                activeMode = "FOR_YOU"
                                loadFeed("FOR_YOU", refresh = true)
                            }
                        }
                    )
                    ReelsFeedTab(
                        label = "Following",
                        selected = activeMode == "FOLLOWING",
                        onClick = {
                            if (activeMode != "FOLLOWING") {
                                activeMode = "FOLLOWING"
                                loadFeed("FOLLOWING", refresh = true)
                            }
                        }
                    )
                }
            }
        }

        // Long-press speed overlay
        if (showSpeedPill) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { showSpeedPill = false },
                contentAlignment = Alignment.Center
            ) {
                ReelsSpeedSelectorPill(
                    activeSpeed = playbackSpeed,
                    onSelect = { playbackSpeed = it },
                    onDismiss = { showSpeedPill = false }
                )
            }
        }
    }

    // Action sheets
    menuReel?.let { target ->
        val isOwner = target.ownerUserId == ownerUserId
        ReelsMoreMenuSheet(
            reel = target,
            isOwner = isOwner,
            onDismiss = { menuReel = null },
            onDownload = {
                menuReel = null
                scope.launch {
                    val dlResp = runCatching { reelsApi?.getDownloadUrl(target.postId) }.getOrNull()
                    val url = dlResp?.body()?.downloadUrl
                    if (url.isNullOrBlank()) {
                        onShowMessage("Download unavailable")
                    } else {
                        val ok = ReelsDownloader.saveVideoToDevice(context, url, target.postId)
                        Toast.makeText(context, if (ok) "Saved to device" else "Download failed", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onBlock = {
                menuReel = null
                reels = reels.filterNot { it.ownerUserId == target.ownerUserId }
                scope.launch { runCatching { reelsApi?.blockUser(target.ownerUserId) } }
                onShowMessage("Blocked")
            },
            onHideCreator = {
                menuReel = null
                reels = reels.filterNot { it.ownerUserId == target.ownerUserId }
                scope.launch { runCatching { reelsApi?.hideCreator(target.ownerUserId) } }
                onShowMessage("Hidden")
            },
            onNotInterested = {
                menuReel = null
                reels = reels.filterNot { it.postId == target.postId }
                scope.launch { runCatching { reelsApi?.sendFeedback(target.postId, FeedbackRequestDto("NOT_INTERESTED")) } }
            },
            onLessSimilar = {
                menuReel = null
                scope.launch { runCatching { reelsApi?.sendFeedback(target.postId, FeedbackRequestDto("LESS_SIMILAR")) } }
                onShowMessage("Updated")
            },
            onReport = {
                menuReel = null
                reportReel = target
            },
            onOpenInterests = {
                menuReel = null
                showInterestPicker = true
            },
            onEdit = {
                menuReel = null
                editReel = target
            },
            onChangeAudience = {
                menuReel = null
                audienceReel = target
            },
            onTogglePin = {
                menuReel = null
                scope.launch {
                    val resp = runCatching { reelsApi?.togglePin(target.postId) }.getOrNull()
                    when {
                        resp?.isSuccessful == true -> {
                            val pinned = resp.body()?.isPinned ?: false
                            reels = reels.map { if (it.postId == target.postId) it.copy(isPinnedOnProfile = pinned) else it }
                            onShowMessage(if (pinned) "Pinned" else "Unpinned")
                        }
                        resp?.code() == 409 -> onShowMessage("Unpin a video first (max 3)")
                    }
                }
            },
            onDelete = {
                menuReel = null
                reels = reels.filterNot { it.postId == target.postId }
                scope.launch { runCatching { reelsApi?.deleteReel(target.postId) } }
                onShowMessage("Deleted")
            }
        )
    }

    editReel?.let { target ->
        ReelsEditSheet(
            reel = target,
            onDismiss = { editReel = null },
            onSave = { cap, comments, downloads ->
                editReel = null
                reels = reels.map {
                    if (it.postId == target.postId) it.copy(caption = cap, allowComments = comments, allowDownloads = downloads) else it
                }
                scope.launch {
                    runCatching { reelsApi?.editReel(target.postId, EditReelRequestDto(cap, comments, downloads)) }
                }
            }
        )
    }

    audienceReel?.let { target ->
        ReelsAudienceSheet(
            currentVisibility = target.visibility,
            onDismiss = { audienceReel = null },
            onSelect = { vis ->
                audienceReel = null
                reels = reels.map { if (it.postId == target.postId) it.copy(visibility = vis) else it }
                scope.launch { runCatching { reelsApi?.changeAudience(target.postId, AudienceRequestDto(vis)) } }
            }
        )
    }

    reportReel?.let { target ->
        ReelsReportSheet(
            onDismiss = { reportReel = null },
            onSubmit = { reason, note ->
                reportReel = null
                scope.launch { runCatching { reelsApi?.reportReel(target.postId, ReportReelRequestDto(reason, note)) } }
                onShowMessage("Reported")
            }
        )
    }

    commentsReel?.let { target ->
        com.telefam.forrum.ui.comments.CommentsBottomSheet(
            postId = target.postId,
            postOwnerUserId = target.ownerUserId,
            currentUserId = ownerUserId,
            currentDisplayName = currentDisplayName,
            currentUsername = currentUsername,
            currentAvatarUrl = currentAvatarUrl,
            initialCommentsCount = target.commentsCount,
            commentsApi = commentsApi,
            reelsApi = reelsApi,
            realtimeClient = realtimeClient,
            klipdropRepository = klipdropRepository,
            onCommentsCountChanged = { updatedCount ->
                reels = reels.map { if (it.postId == target.postId) it.copy(commentsCount = updatedCount) else it }
            },
            onFollowChanged = { uid, nowFollowing ->
                reels = reels.map { if (it.ownerUserId == uid) it.copy(isFollowingCreator = nowFollowing) else it }
            },
            onOpenProfile = { uid, name, uname ->
                commentsReel = null
                onOpenCreatorProfile(uid, name, uname)
            },
            onShowMessage = onShowMessage,
            onDismiss = { commentsReel = null }
        )
    }
}

@Composable
private fun ReelsFeedTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag("reels_tab_${label.lowercase().replace(" ", "_")}")
    ) {
        Text(
            text = label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
            fontSize = 17.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(if (selected) 56.dp else 0.dp)
                .height(3.dp)
                .background(TelefamRed, RoundedCornerShape(2.dp))
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ReelVideoPage(
    reel: ReelItemDto,
    isActive: Boolean,
    isOwner: Boolean,
    isPaused: Boolean,
    playbackSpeed: Float,
    isRotated: Boolean,
    reelsApi: TelefamReelsApi?,
    onTogglePause: () -> Unit,
    onLongPressSpeed: () -> Unit,
    onToggleRotate: () -> Unit,
    onAvatarTap: () -> Unit,
    onProfileTap: () -> Unit,
    onFollowTap: () -> Unit,
    onLikeTap: () -> Unit,
    onCommentTap: () -> Unit,
    onShareTap: () -> Unit,
    onSaveTap: () -> Unit,
    onMoreTap: () -> Unit
) {
    val context = LocalContext.current
    var showBuffering by remember { mutableStateOf(false) }

    val exoPlayer = remember(reel.postId) {
        val cacheFactory = ReelsMediaCache.createCacheDataSourceFactory(context)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1_500, 12_000, 500, 1_000)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheFactory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                reel.bestPlayUrl?.let { url ->
                    setMediaItem(MediaItem.fromUri(url))
                    prepare()
                }
            }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                showBuffering = playbackState == Player.STATE_BUFFERING
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(isActive, isPaused, playbackSpeed) {
        exoPlayer.playbackParameters = PlaybackParameters(playbackSpeed)
        exoPlayer.playWhenReady = isActive && !isPaused
    }

    // Server-authoritative watch heartbeat (counts 1 verified view at 3s or 50% of short video).
    LaunchedEffect(reel.postId, isActive) {
        if (!isActive || reelsApi == null) return@LaunchedEffect
        val start = runCatching { reelsApi.startWatchSession(reel.postId).body() }.getOrNull() ?: return@LaunchedEffect
        var lastPos = exoPlayer.currentPosition
        while (true) {
            delay(2_000L)
            if (!isPaused) {
                val cur = exoPlayer.currentPosition
                val replayed = cur < lastPos
                val delta = if (replayed) 2_000L else (cur - lastPos).coerceIn(500L, 6_000L)
                lastPos = cur
                runCatching {
                    reelsApi.sendWatchHeartbeat(
                        sessionId = start.sessionId,
                        body = WatchHeartbeatRequestDto(
                            sessionToken = start.sessionToken,
                            reportedWatchDeltaMs = delta,
                            playbackRate = playbackSpeed.toDouble(),
                            completed = reel.durationMs > 0L && cur >= (reel.durationMs * 0.92).toLong(),
                            replayed = replayed
                        )
                    )
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050507))
            .pointerInput(reel.postId) {
                detectTapGestures(
                    onTap = { onTogglePause() },
                    onLongPress = { onLongPressSpeed() }
                )
            }
    ) {
        // Video surface preserving natural aspect ratio (fit for landscape, zoom for portrait)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    resizeMode = if (reel.isLandscapeVideo) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                    } else {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                    player = exoPlayer
                }
            },
            update = { view ->
                view.player = exoPlayer
                view.resizeMode = if (reel.isLandscapeVideo || isRotated) {
                    AspectRatioFrameLayout.RESIZE_MODE_FIT
                } else {
                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Subtle buffering spinner only when actively buffering
        if (showBuffering && isActive) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.85f),
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(34.dp).align(Alignment.Center)
            )
        }

        // Play indicator when paused
        if (isPaused) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color(0x70000000))
                    .align(Alignment.Center)
            ) {
                Icon(LucideIcons.Play, contentDescription = "Resume", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }

        // Landscape Rotate pill below video frame (TikTok style)
        if (reel.isLandscapeVideo) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0x99121216),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = 140.dp)
                    .height(36.dp)
                    .clickable(onClick = onToggleRotate)
                    .testTag("reel_rotate_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(LucideIcons.RotateCw, contentDescription = "Rotate", tint = Color.White, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isRotated) "Portrait" else "Rotate", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Bottom legibility gradient scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color(0xCC000000))
                    )
                )
        )

        // Right-side vertical action rail matching reference image
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 18.dp)
        ) {
            // Creator avatar with story ring & crimson + follow badge
            Box(modifier = Modifier.size(58.dp), contentAlignment = Alignment.TopCenter) {
                val ringModifier = if (reel.hasUnseenPublicStory) {
                    Modifier.border(2.5.dp, Brush.linearGradient(listOf(TelefamRed, Color(0xFFFF6B6B))), CircleShape).padding(2.5.dp)
                } else {
                    Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .then(ringModifier)
                        .clickable(onClick = onAvatarTap)
                        .testTag("reel_creator_avatar")
                ) {
                    if (!reel.ownerAvatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = reel.ownerAvatarUrl,
                            contentDescription = reel.ownerDisplayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize().background(Color(0xFF282830))
                        ) {
                            Text(
                                reel.ownerDisplayName.take(1).uppercase().ifBlank { "T" },
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                if (!isOwner && !reel.isFollowingCreator) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = (-2).dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(TelefamRed)
                            .clickable(onClick = onFollowTap)
                            .testTag("reel_follow_plus")
                    ) {
                        Icon(LucideIcons.Plus, contentDescription = "Follow", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }

            ReelRailAction(
                icon = if (reel.isLiked) LucideIcons.HeartFilled else LucideIcons.HeartOutline,
                tint = if (reel.isLiked) TelefamRed else Color.White,
                count = ReelsCachePolicy.formatCompactCount(reel.likesCount),
                description = "Like",
                tag = "reel_like_button",
                onClick = onLikeTap
            )
            ReelRailAction(
                icon = LucideIcons.MessageCircleMore,
                tint = Color.White,
                count = ReelsCachePolicy.formatCompactCount(reel.commentsCount),
                description = "Comments",
                tag = "reel_comment_button",
                onClick = onCommentTap
            )
            ReelRailAction(
                icon = LucideIcons.Forward,
                tint = Color.White,
                count = ReelsCachePolicy.formatCompactCount(reel.sharesCount),
                description = "Share",
                tag = "reel_share_button",
                onClick = onShareTap
            )
            ReelRailAction(
                icon = if (reel.isSaved) LucideIcons.BookmarkFilled else LucideIcons.Bookmark,
                tint = if (reel.isSaved) Color(0xFFFFD54F) else Color.White,
                count = ReelsCachePolicy.formatCompactCount(reel.savesCount),
                description = "Save",
                tag = "reel_save_button",
                onClick = onSaveTap
            )
            IconButton(onClick = onMoreTap, modifier = Modifier.testTag("reel_more_button")) {
                Icon(LucideIcons.MoreHorizontal, contentDescription = "More", tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }

        // Bottom-left creator & caption stack matching reference image
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 86.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(onClick = onProfileTap).testTag("reel_creator_name")
            ) {
                Text(
                    text = reel.ownerDisplayName.ifBlank { "@${reel.ownerUsername}" },
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (reel.ownerIsVerified) {
                    Spacer(Modifier.width(5.dp))
                    Icon(LucideIcons.BadgeCheck, contentDescription = "Verified", tint = Color(0xFF1D9BF0), modifier = Modifier.size(16.dp))
                }
            }
            if (reel.caption.isNotBlank()) {
                Text(
                    text = reel.caption,
                    color = Color.White.copy(alpha = 0.94f),
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (reel.topics.isNotEmpty()) {
                Text(
                    text = reel.topics.take(4).joinToString("  ") { "#$it" },
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!reel.attributedOwnerUsername.isNullOrBlank()) {
                Text(
                    text = "Original by @${reel.attributedOwnerUsername}",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun ReelRailAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    count: String,
    description: String,
    tag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(3.dp))
        Text(text = count, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
