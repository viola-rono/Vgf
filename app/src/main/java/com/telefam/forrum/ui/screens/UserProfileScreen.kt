package com.telefam.forrum.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.BuildConfig
import com.telefam.forrum.data.contacts.ContactsUrlSecurity
import com.telefam.forrum.data.contacts.RelationshipState
import com.telefam.forrum.data.profile.ProfileContentTab
import com.telefam.forrum.data.profile.SocialListType
import com.telefam.forrum.data.profile.UserProfileLocalStore
import com.telefam.forrum.data.profile.UserProfileValidator
import com.telefam.forrum.data.profile.VisitedUserProfile
import com.telefam.forrum.ui.components.BlockConfirmDialog
import com.telefam.forrum.ui.components.NicknameEditorDialog
import com.telefam.forrum.ui.components.ParticleCarouselBanner
import com.telefam.forrum.ui.components.ParticleDensityPolicy
import com.telefam.forrum.ui.components.ProfileOverflowMenuSheet
import com.telefam.forrum.ui.components.ScenicBackgroundCanvas
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.StatusSuccess
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Public visited User Profile screen matching the uploaded reference design:
 * curved wave banner (scenic animated landscape when no photos, 5s pixel-particle
 * carousel when uploaded), translucent < / ⋮ buttons, overlapping avatar,
 * private nickname support, bio read-more + long-press copy, 3-column stats,
 * Follow / Message / Subscribe pills, Posts / Reels / Repost tabs, and inline Blocked state.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun UserProfileScreen(
    ownerUserId: String?,
    profile: VisitedUserProfile?,
    seedDisplayName: String,
    isLoading: Boolean,
    isOffline: Boolean,
    errorMessage: String?,
    isFollowPending: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onFollowClick: () -> Unit,
    onMessageClick: () -> Unit,
    onSubscribeClick: () -> Unit,
    onOpenSocialList: (SocialListType) -> Unit,
    onCopyFeedback: (String) -> Unit,
    onSaveNickname: (String) -> Unit,
    onClearNickname: () -> Unit,
    onSetBlocked: (Boolean) -> Unit,
    onOpenReport: () -> Unit,
    reelsApi: com.telefam.forrum.data.reels.TelefamReelsApi? = null,
    onOpenReelVideo: (String) -> Unit = {}
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val reducedMotion = remember(context) { ParticleDensityPolicy.isReducedMotionEnabled(context) }

    var activeTab by remember { mutableStateOf(ProfileContentTab.POSTS) }
    var bioExpanded by remember(profile?.userId) { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showNicknameDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }

    // Decode encrypted local avatar & background blobs off the main thread for instant offline rendering.
    val localStore = remember(context) { UserProfileLocalStore(context) }
    var avatarBitmap by remember(profile?.localAvatarBlobKey, ownerUserId) { mutableStateOf<Bitmap?>(null) }
    var bgBitmaps by remember(profile?.backgroundPhotos, ownerUserId) { mutableStateOf<List<Bitmap>>(emptyList()) }

    LaunchedEffect(profile?.localAvatarBlobKey, profile?.backgroundPhotos, ownerUserId) {
        val uid = ownerUserId ?: return@LaunchedEffect
        val target = profile ?: return@LaunchedEffect
        avatarBitmap = withContext(Dispatchers.IO) {
            target.localAvatarBlobKey?.let { key ->
                localStore.readEncryptedBlob(uid, key)?.let { bytes ->
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }
        }
        bgBitmaps = withContext(Dispatchers.IO) {
            if (target.isBlockedByViewer || target.isBlockedByTarget) emptyList()
            else target.backgroundPhotos.mapNotNull { bg ->
                bg.localBlobKey?.let { key ->
                    localStore.readEncryptedBlob(uid, key)?.let { bytes ->
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                }
            }
        }
    }

    val surfaceBg = MaterialTheme.colorScheme.background
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(surfaceBg)
            .testTag("user_profile_screen")
    ) {
        PullToRefreshBox(
            isRefreshing = isLoading && profile != null,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                // Hero banner with curved wave bottom cutout
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(236.dp + topInset)
                ) {
                    val showPhotos = profile != null &&
                        !profile.isBlockedByViewer &&
                        !profile.isBlockedByTarget &&
                        bgBitmaps.isNotEmpty()

                    if (showPhotos) {
                        ParticleCarouselBanner(
                            photos = bgBitmaps,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        ScenicBackgroundCanvas(
                            reducedMotion = reducedMotion,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Curved bottom wave cutout matching the uploaded reference image
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        val w = size.width
                        val h = size.height
                        val path = Path().apply {
                            moveTo(0f, h * 0.42f)
                            cubicTo(
                                w * 0.22f, h * 0.0f,
                                w * 0.36f, h * 0.85f,
                                w * 0.62f, h * 0.88f
                            )
                            cubicTo(
                                w * 0.82f, h * 0.90f,
                                w * 0.94f, h * 0.56f,
                                w, h * 0.32f
                            )
                            lineTo(w, h)
                            lineTo(0f, h)
                            close()
                        }
                        drawPath(path = path, color = surfaceBg)
                    }

                    // Top bar translucent circular < and ⋮ controls
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = topInset + 8.dp, start = 14.dp, end = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = onBack,
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.42f),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("user_profile_back_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = LucideIcons.ChevronLeft,
                                    contentDescription = "Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        if (profile != null && !profile.isBlockedByTarget) {
                            Surface(
                                onClick = { showOverflowMenu = true },
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.42f),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("user_profile_menu_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = LucideIcons.MoreVertical,
                                        contentDescription = "More",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Body states
                when {
                    isLoading && profile == null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 80.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = TelefamRed)
                        }
                    }
                    profile?.isBlockedByTarget == true -> {
                        ProfileStatusCenterState(
                            icon = LucideIcons.Ban,
                            title = "Profile Unavailable",
                            actionLabel = "Go Back",
                            onAction = onBack
                        )
                    }
                    isOffline && profile == null -> {
                        ProfileStatusCenterState(
                            icon = LucideIcons.WifiOff,
                            title = "No Internet",
                            actionLabel = "Retry",
                            onAction = onRefresh
                        )
                    }
                    errorMessage != null && profile == null -> {
                        ProfileStatusCenterState(
                            icon = LucideIcons.AlertCircle,
                            title = errorMessage,
                            actionLabel = "Retry",
                            onAction = onRefresh
                        )
                    }
                    profile != null -> {
                        val effectiveName = profile.effectiveDisplayName.ifBlank { seedDisplayName }
                        val safeAvatarUrl = remember(profile.avatarUrl) {
                            profile.avatarUrl?.takeIf { ContactsUrlSecurity.isSafeAvatarUrl(it, BuildConfig.DEBUG) }
                        }

                        // Avatar + Name row overlapping wave cutout
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp)
                                .offset(y = (-54).dp),
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(120.dp)
                                    .clip(CircleShape)
                                    .background(surfaceBg)
                                    .padding(4.dp)
                                    .clip(CircleShape)
                                    .background(TelefamRed),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    avatarBitmap != null -> {
                                        Image(
                                            bitmap = avatarBitmap!!.asImageBitmap(),
                                            contentDescription = effectiveName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                                        )
                                    }
                                    safeAvatarUrl != null -> {
                                        AsyncImage(
                                            model = safeAvatarUrl,
                                            contentDescription = effectiveName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                                        )
                                    }
                                    else -> {
                                        Text(
                                            text = profile.initialLetter,
                                            color = Color.White,
                                            fontSize = 42.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.width(14.dp))

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = effectiveName,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (profile.isVerified) {
                                        Icon(
                                            imageVector = LucideIcons.BadgeCheck,
                                            contentDescription = "Verified",
                                            tint = Color(0xFF1D9BF0),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    if (!profile.nickname.isNullOrBlank()) {
                                        Icon(
                                            imageVector = LucideIcons.Tag,
                                            contentDescription = "Private nickname",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                if (profile.username.isNotBlank()) {
                                    Text(
                                        text = "@${profile.username}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        // Negative offset compensator
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = (-42).dp)
                        ) {
                            if (profile.isBlockedByViewer) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, TelefamRed.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 8.dp)
                                        .testTag("blocked_banner")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = LucideIcons.Ban,
                                                contentDescription = null,
                                                tint = TelefamRed,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text(
                                                text = "Blocked",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Button(
                                            onClick = { showBlockDialog = true },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = TelefamRed,
                                                contentColor = Color.White
                                            ),
                                            shape = RoundedCornerShape(50),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("unblock_banner_button")
                                        ) {
                                            Text("Unblock", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            } else {
                                // Long bio with Read more / Show less + long-press auto-copy
                                if (profile.bio.isNotBlank()) {
                                    var hasOverflow by remember(profile.bio) { mutableStateOf(false) }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 22.dp)
                                            .animateContentSize()
                                            .combinedClickable(
                                                onClick = {
                                                    if (hasOverflow || bioExpanded) {
                                                        bioExpanded = !bioExpanded
                                                    }
                                                },
                                                onLongClick = {
                                                    clipboard.setText(AnnotatedString(profile.bio))
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onCopyFeedback("Copied")
                                                }
                                            )
                                            .testTag("user_profile_bio"),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = profile.bio,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            textAlign = TextAlign.Center,
                                            maxLines = if (bioExpanded) Int.MAX_VALUE else 2,
                                            overflow = TextOverflow.Ellipsis,
                                            onTextLayout = { layout ->
                                                if (!bioExpanded) {
                                                    hasOverflow = layout.hasVisualOverflow
                                                }
                                            }
                                        )
                                        if (hasOverflow || bioExpanded) {
                                            Text(
                                                text = if (bioExpanded) "Show less" else "Read more",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = TelefamRed,
                                                modifier = Modifier
                                                    .padding(top = 4.dp)
                                                    .testTag("bio_read_more_toggle")
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                } else {
                                    Spacer(modifier = Modifier.height(6.dp))
                                }

                                // 3-column Stats row: Followers | Following | Subscribers
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    StatColumnItem(
                                        count = UserProfileValidator.formatCompactCount(profile.followersCount),
                                        label = "Followers",
                                        tag = "stat_followers",
                                        onClick = { onOpenSocialList(SocialListType.FOLLOWERS) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    VerticalDivider(
                                        modifier = Modifier.height(34.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                    )
                                    StatColumnItem(
                                        count = UserProfileValidator.formatCompactCount(profile.followingCount),
                                        label = "Following",
                                        tag = "stat_following",
                                        onClick = { onOpenSocialList(SocialListType.FOLLOWING) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    VerticalDivider(
                                        modifier = Modifier.height(34.dp),
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                    )
                                    StatColumnItem(
                                        count = UserProfileValidator.formatCompactCount(profile.subscribersCount),
                                        label = "Subscribers",
                                        tag = "stat_subscribers",
                                        onClick = { onOpenSocialList(SocialListType.SUBSCRIBERS) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // Action pills: Follow | Message | Subscribe
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    val rel = profile.relationshipState
                                    val followLabel = when (rel) {
                                        RelationshipState.NONE -> "Follow"
                                        RelationshipState.FOLLOW_BACK -> "Follow Back"
                                        RelationshipState.FOLLOWING -> "Following"
                                        RelationshipState.FRIENDS -> "Friends"
                                    }
                                    val followBg = when (rel) {
                                        RelationshipState.FRIENDS -> StatusSuccess
                                        RelationshipState.FOLLOWING -> MaterialTheme.colorScheme.surfaceVariant
                                        else -> TelefamRed
                                    }
                                    val followFg = if (rel == RelationshipState.FOLLOWING) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        Color.White
                                    }

                                    Button(
                                        onClick = onFollowClick,
                                        enabled = !isFollowPending,
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = followBg,
                                            contentColor = followFg
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("profile_follow_button")
                                    ) {
                                        if (isFollowPending) {
                                            CircularProgressIndicator(
                                                color = followFg,
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (rel == RelationshipState.FRIENDS || rel == RelationshipState.FOLLOWING) {
                                                    LucideIcons.UserCheck
                                                } else {
                                                    LucideIcons.UserPlus
                                                },
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = followLabel,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = onMessageClick,
                                        shape = RoundedCornerShape(50),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("profile_message_button")
                                    ) {
                                        Icon(
                                            imageVector = LucideIcons.MessageCircleMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "Message",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1
                                        )
                                    }

                                    Button(
                                        onClick = onSubscribeClick,
                                        shape = RoundedCornerShape(50),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = TelefamRed,
                                            contentColor = Color.White
                                        ),
                                        contentPadding = PaddingValues(horizontal = 10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("profile_subscribe_button")
                                    ) {
                                        Icon(
                                            imageVector = LucideIcons.CrownFilled,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "Subscribe",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                // Content Tabs: Posts | Reels | Repost
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ProfileContentTab.entries.forEach { tab ->
                                        val selected = activeTab == tab
                                        val icon = when (tab) {
                                            ProfileContentTab.POSTS -> LucideIcons.LayoutGrid
                                            ProfileContentTab.REELS -> LucideIcons.PlaySquare
                                            ProfileContentTab.REPOST -> LucideIcons.Repeat2
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Surface(
                                                onClick = { activeTab = tab },
                                                shape = RoundedCornerShape(50),
                                                color = if (selected) TelefamRed else MaterialTheme.colorScheme.surface,
                                                border = if (selected) null else BorderStroke(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("profile_tab_${tab.wireValue}")
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.Center,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = icon,
                                                        contentDescription = null,
                                                        tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = tab.label,
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .width(68.dp)
                                                    .height(2.5.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(if (selected) TelefamRed else Color.Transparent)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                val targetId = profile.userId
                                var userVideos by remember(targetId) {
                                    mutableStateOf<List<com.telefam.forrum.data.reels.ProfileVideoTileDto>>(emptyList())
                                }
                                LaunchedEffect(targetId, activeTab, reelsApi) {
                                    if (targetId.isNotBlank() && reelsApi != null && activeTab != ProfileContentTab.REPOST) {
                                        runCatching {
                                            val resp = reelsApi.getUserVideos(targetId, saved = false)
                                            if (resp.isSuccessful) userVideos = resp.body()?.items.orEmpty()
                                        }
                                    }
                                }
                                if (activeTab != ProfileContentTab.REPOST) {
                                    com.telefam.forrum.ui.components.ProfileVideosGrid(
                                        items = userVideos,
                                        onVideoClick = onOpenReelVideo,
                                        emptyLabel = "No videos yet",
                                        modifier = Modifier.padding(horizontal = 2.dp)
                                    )
                                } else {
                                    ClapperboardComingSoonSection()
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(36.dp))
            }
        }
    }

    if (showOverflowMenu && profile != null) {
        ProfileOverflowMenuSheet(
            isBlockedByViewer = profile.isBlockedByViewer,
            hasNickname = !profile.nickname.isNullOrBlank(),
            canCopyLink = profile.hasValidProfileLink,
            onCopyLink = {
                profile.profileLink()?.let { link ->
                    clipboard.setText(AnnotatedString(link))
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCopyFeedback("Copied")
                }
            },
            onGiveNickname = { showNicknameDialog = true },
            onToggleBlock = { showBlockDialog = true },
            onReport = onOpenReport,
            onDismiss = { showOverflowMenu = false }
        )
    }

    if (showNicknameDialog && profile != null) {
        NicknameEditorDialog(
            realDisplayName = profile.displayName,
            currentNickname = profile.nickname,
            onSave = {
                showNicknameDialog = false
                onSaveNickname(it)
            },
            onClear = {
                showNicknameDialog = false
                onClearNickname()
            },
            onDismiss = { showNicknameDialog = false }
        )
    }

    if (showBlockDialog && profile != null) {
        BlockConfirmDialog(
            displayName = profile.effectiveDisplayName,
            isBlocked = profile.isBlockedByViewer,
            onConfirm = {
                showBlockDialog = false
                onSetBlocked(!profile.isBlockedByViewer)
            },
            onDismiss = { showBlockDialog = false }
        )
    }
}

@Composable
private fun StatColumnItem(
    count: String,
    label: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = count,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun ClapperboardComingSoonSection() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Stylized 3D-inspired minimalist clapperboard illustration matching the reference art
        Box(
            modifier = Modifier.size(132.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // Soft shadow ring
                drawOval(
                    color = TelefamRed.copy(alpha = 0.08f),
                    topLeft = Offset(w * 0.14f, h * 0.72f),
                    size = Size(w * 0.72f, h * 0.18f)
                )

                // Accent spark lines
                drawLine(
                    color = TelefamRed,
                    start = Offset(w * 0.08f, h * 0.34f),
                    end = Offset(w * 0.19f, h * 0.42f),
                    strokeWidth = 6f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                drawLine(
                    color = TelefamRed,
                    start = Offset(w * 0.06f, h * 0.50f),
                    end = Offset(w * 0.18f, h * 0.50f),
                    strokeWidth = 6f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                drawLine(
                    color = TelefamRed,
                    start = Offset(w * 0.92f, h * 0.32f),
                    end = Offset(w * 0.81f, h * 0.41f),
                    strokeWidth = 6f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )
                drawLine(
                    color = TelefamRed,
                    start = Offset(w * 0.94f, h * 0.48f),
                    end = Offset(w * 0.82f, h * 0.49f),
                    strokeWidth = 6f,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                )

                // Base dark slate body
                drawRoundRect(
                    color = Color(0xFF1D2230),
                    topLeft = Offset(w * 0.24f, h * 0.36f),
                    size = Size(w * 0.52f, h * 0.42f),
                    cornerRadius = CornerRadius(18f, 18f)
                )
                // Raised clapper top bar
                rotate(degrees = -12f, pivot = Offset(w * 0.24f, h * 0.36f)) {
                    drawRoundRect(
                        color = Color(0xFF282F42),
                        topLeft = Offset(w * 0.24f, h * 0.22f),
                        size = Size(w * 0.52f, h * 0.13f),
                        cornerRadius = CornerRadius(10f, 10f)
                    )
                    // White diagonal stripes
                    for (i in 0..3) {
                        val sx = w * (0.28f + i * 0.12f)
                        val stripe = Path().apply {
                            moveTo(sx, h * 0.22f)
                            lineTo(sx + w * 0.06f, h * 0.22f)
                            lineTo(sx + w * 0.02f, h * 0.35f)
                            lineTo(sx - w * 0.04f, h * 0.35f)
                            close()
                        }
                        drawPath(stripe, color = Color(0xFFF3F4F6))
                    }
                }
                // Crimson play triangle
                val playPath = Path().apply {
                    moveTo(w * 0.45f, h * 0.47f)
                    lineTo(w * 0.45f, h * 0.67f)
                    lineTo(w * 0.62f, h * 0.57f)
                    close()
                }
                drawPath(playPath, color = TelefamRed)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Posts, Reels & Repost",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(10.dp))
        Surface(
            color = TelefamRed,
            shape = RoundedCornerShape(50),
            modifier = Modifier.testTag("profile_coming_soon_badge")
        ) {
            Text(
                text = "Coming Soon",
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 36.dp, vertical = 10.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(0.75f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
            Icon(
                imageVector = LucideIcons.HeartFilled,
                contentDescription = null,
                tint = TelefamRed,
                modifier = Modifier.size(16.dp)
            )
            HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
private fun ProfileStatusCenterState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 68.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Button(
            onClick = onAction,
            colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
            shape = RoundedCornerShape(50),
            modifier = Modifier.height(48.dp)
        ) {
            Text(actionLabel, fontWeight = FontWeight.Bold)
        }
    }
}
