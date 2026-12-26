package com.telefam.forrum.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.data.profile.CachedBackgroundPhoto
import com.telefam.forrum.data.profile.OwnerContentTab
import com.telefam.forrum.data.profile.PhotoErrorReason
import com.telefam.forrum.data.profile.ProfileRepository
import com.telefam.forrum.data.profile.ProfileSecurityUtil
import com.telefam.forrum.ui.components.AvatarCropDialog
import com.telefam.forrum.ui.components.BackgroundCropDialog
import com.telefam.forrum.ui.components.ParticleCarouselBanner
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.theme.TelefamRedDeep
import com.telefam.forrum.ui.viewmodel.TelefamUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnerProfileScreen(
    uiState: TelefamUiState,
    onRefresh: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onOpenFollowersList: () -> Unit,
    onOpenFollowingList: () -> Unit,
    onSelectContentTab: (OwnerContentTab) -> Unit,
    onAvatarPicked: (android.content.Context, Uri) -> Unit,
    onCancelAvatarCrop: () -> Unit,
    onApplyAvatarCrop: (Float, Float, Float) -> Unit,
    onBackgroundPicked: (android.content.Context, Uri) -> Unit,
    onCancelBackgroundCrop: () -> Unit,
    onApplyBackgroundCrop: (Float, Float, Float) -> Unit,
    onDeleteBackground: (CachedBackgroundPhoto) -> Unit,
    onMoveBackground: (Int, Int) -> Unit,
    reelsApi: com.telefam.forrum.data.reels.TelefamReelsApi? = null,
    onOpenReelVideo: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val surfaceBg = if (isDark) Color(0xFF060608) else Color(0xFFFFFFFF)
    val pillFill = if (isDark) Color(0xFF15151B) else Color(0xFFF6F6F9)
    val pillBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFDCDCE4)
    val primaryText = if (isDark) Color.White else Color(0xFF0F1014)
    val secondaryText = if (isDark) Color(0xFFA0A0AE) else Color(0xFF666A77)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFD8D8E0)

    var showBgManager by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAvatarPicked(context, uri)
    }

    val backgroundPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onBackgroundPicked(context, uri)
    }

    val shareUrl = remember(uiState.ownerUsername) {
        ProfileSecurityUtil.buildShareProfileUrl(uiState.ownerUsername)
    }

    PullToRefreshBox(
        isRefreshing = uiState.isOwnerProfileRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(surfaceBg)
            .testTag("owner_profile_refresh_box")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            // Responsive centered container for tablets/foldables
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 620.dp)
                    .align(Alignment.CenterHorizontally)
            ) {
                // Hero Banner + Curved Crimson Top Wave + Overlapping Avatar + Change Background
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(268.dp)
                ) {
                    // Animated scenic canvas (0 photos) or 5s exact-pixel particle photo carousel (1..5 photos)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(BannerBottomCurveShape())
                            .background(Color(0xFF1A1432))
                    ) {
                        ParticleCarouselBanner(
                            photos = uiState.ownerBackgroundBitmaps,
                            modifier = Modifier.fillMaxSize()
                        )

                        // Curved crimson brand wave across top edge matching screenshot
                        CurvedCrimsonTopWave(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(68.dp)
                                .align(Alignment.TopCenter)
                        )

                        // Bottom-right "Change Background" pill button
                        Surface(
                            onClick = { showBgManager = true },
                            color = Color.Black.copy(alpha = 0.56f),
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 14.dp, bottom = 26.dp)
                                .heightIn(min = 48.dp)
                                .testTag("change_background_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = LucideIcons.Camera,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = stringResource(R.string.owner_change_background),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    // Overlapping circular avatar anchored at bottom-left
                    val avatarBitmap = uiState.profileAvatarBitmap
                    val avatarUrl = uiState.ownerAvatarUrl
                    val initial = uiState.ownerDisplayName.trim().firstOrNull()?.uppercaseChar()?.toString()
                        ?: uiState.ownerUsername.trim().firstOrNull()?.uppercaseChar()?.toString()
                        ?: "T"

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 14.dp)
                            .size(116.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(106.dp)
                                .align(Alignment.TopStart)
                                .shadow(6.dp, CircleShape)
                                .clip(CircleShape)
                                .background(surfaceBg)
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(if (isDark) Color(0xFF1F1F28) else Color(0xFFE8E8F0)),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                avatarBitmap != null -> {
                                    val img = remember(avatarBitmap) { avatarBitmap.asImageBitmap() }
                                    Image(
                                        bitmap = img,
                                        contentDescription = stringResource(R.string.cd_profile_photo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                ProfileSecurityUtil.isSafeSignedHttpsUrl(avatarUrl) -> {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(avatarUrl)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = stringResource(R.string.cd_profile_photo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                else -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(TelefamRed),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = initial,
                                            color = Color.White,
                                            style = MaterialTheme.typography.headlineLarge.copy(
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                    }
                                }
                            }
                        }

                        // Floating circular camera upload button (48dp touch target)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .offset(x = (-2).dp, y = (-4).dp)
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(
                                    enabled = !uiState.isProcessingPhoto,
                                    role = Role.Button,
                                    onClick = {
                                        avatarPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                )
                                .semantics { contentDescription = context.getString(R.string.cd_change_photo) }
                                .testTag("owner_avatar_camera_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (isDark) Color(0xFF1A1A22) else Color.White,
                                shadowElevation = 4.dp,
                                border = BorderStroke(1.dp, dividerColor),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (uiState.isProcessingPhoto) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = TelefamRed
                                        )
                                    } else {
                                        Icon(
                                            imageVector = LucideIcons.Camera,
                                            contentDescription = null,
                                            tint = if (isDark) Color.White else Color.Black,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Edit Profile & Settings pill buttons beside avatar
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ProfileActionPill(
                            label = stringResource(R.string.owner_edit_profile),
                            icon = LucideIcons.Pencil,
                            fill = pillFill,
                            border = pillBorder,
                            textColor = primaryText,
                            testTag = "owner_edit_profile_button",
                            onClick = onOpenEditProfile
                        )
                        ProfileActionPill(
                            label = stringResource(R.string.owner_settings),
                            icon = LucideIcons.Settings,
                            fill = pillFill,
                            border = pillBorder,
                            textColor = primaryText,
                            testTag = "owner_settings_button",
                            onClick = { showSettingsSheet = true }
                        )
                    }
                }

                // Inline error feedback if photo or refresh fails (masked)
                val inlineError = when {
                    uiState.photoError == PhotoErrorReason.TOO_LARGE -> stringResource(R.string.error_photo_too_large)
                    uiState.photoError == PhotoErrorReason.INVALID_FORMAT -> stringResource(R.string.error_photo_invalid)
                    uiState.ownerProfileError == AuthErrorKind.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
                    uiState.ownerProfileError == AuthErrorKind.SERVER_MASKED -> stringResource(R.string.error_generic)
                    else -> null
                }
                if (inlineError != null) {
                    Text(
                        text = inlineError,
                        color = TelefamRed,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Owner Display Name + Server-Authoritative Verified Badge
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = uiState.ownerDisplayName.ifBlank {
                                uiState.ownerUsername.ifBlank { stringResource(R.string.nav_profile) }
                            },
                            color = primaryText,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontSize = 23.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (uiState.ownerIsVerified) {
                            Icon(
                                imageVector = LucideIcons.BadgeCheck,
                                contentDescription = stringResource(R.string.cd_verified_badge),
                                tint = Color.Unspecified,
                                modifier = Modifier
                                    .size(21.dp)
                                    .testTag("owner_verified_badge")
                            )
                        }
                    }

                    if (uiState.ownerUsername.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "@${uiState.ownerUsername.removePrefix("@")}",
                            color = secondaryText,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (uiState.ownerBio.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = "\u201C",
                                color = primaryText,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 28.sp,
                                    lineHeight = 24.sp
                                ),
                                modifier = Modifier.padding(end = 6.dp)
                            )
                            Text(
                                text = uiState.ownerBio,
                                color = primaryText.copy(alpha = 0.90f),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = 14.5.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Real Followers | Following Stats + Crimson Share Profile Pill
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        StatCounterButton(
                            count = ProfileSecurityUtil.formatCompactCount(uiState.ownerFollowersCount),
                            label = stringResource(R.string.owner_followers),
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            testTag = "owner_followers_button",
                            onClick = onOpenFollowersList
                        )

                        VerticalDivider(
                            modifier = Modifier.height(34.dp),
                            thickness = 1.dp,
                            color = dividerColor
                        )

                        StatCounterButton(
                            count = ProfileSecurityUtil.formatCompactCount(uiState.ownerFollowingCount),
                            label = stringResource(R.string.owner_following),
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            testTag = "owner_following_button",
                            onClick = onOpenFollowingList
                        )
                    }

                    // Crimson Share Profile Button
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .shadow(
                                elevation = 8.dp,
                                shape = RoundedCornerShape(24.dp),
                                spotColor = TelefamRed.copy(alpha = 0.45f)
                            )
                            .clip(RoundedCornerShape(24.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(TelefamRedBright, TelefamRed, TelefamRedDeep)
                                )
                            )
                            .clickable(
                                enabled = shareUrl != null,
                                role = Role.Button,
                                onClick = {
                                    val safeUrl = shareUrl ?: return@clickable
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, safeUrl)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(intent, context.getString(R.string.owner_share_profile))
                                    )
                                }
                            )
                            .semantics { contentDescription = context.getString(R.string.cd_share_profile) }
                            .testTag("owner_share_profile_button")
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = LucideIcons.Share2,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = stringResource(R.string.owner_share_profile),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 4-Tab Pill Strip: Posts | Reposts | Locked | Saved
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OwnerContentTabPill(
                        label = stringResource(R.string.owner_tab_posts),
                        icon = LucideIcons.LayoutGrid,
                        selected = uiState.ownerContentTab == OwnerContentTab.POSTS,
                        pillFill = pillFill,
                        pillBorder = pillBorder,
                        primaryText = primaryText,
                        testTag = "owner_tab_posts",
                        onClick = { onSelectContentTab(OwnerContentTab.POSTS) }
                    )
                    OwnerContentTabPill(
                        label = stringResource(R.string.owner_tab_reposts),
                        icon = LucideIcons.Repeat2,
                        selected = uiState.ownerContentTab == OwnerContentTab.REPOSTS,
                        pillFill = pillFill,
                        pillBorder = pillBorder,
                        primaryText = primaryText,
                        testTag = "owner_tab_reposts",
                        onClick = { onSelectContentTab(OwnerContentTab.REPOSTS) }
                    )
                    OwnerContentTabPill(
                        label = stringResource(R.string.owner_tab_locked),
                        icon = LucideIcons.Lock,
                        selected = uiState.ownerContentTab == OwnerContentTab.LOCKED,
                        pillFill = pillFill,
                        pillBorder = pillBorder,
                        primaryText = primaryText,
                        testTag = "owner_tab_locked",
                        onClick = { onSelectContentTab(OwnerContentTab.LOCKED) }
                    )
                    OwnerContentTabPill(
                        label = stringResource(R.string.owner_tab_saved),
                        icon = LucideIcons.Bookmark,
                        selected = uiState.ownerContentTab == OwnerContentTab.SAVED,
                        pillFill = pillFill,
                        pillBorder = pillBorder,
                        primaryText = primaryText,
                        testTag = "owner_tab_saved",
                        onClick = { onSelectContentTab(OwnerContentTab.SAVED) }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Real video thumbnails & verified view counts for POSTS / SAVED tabs
                val ownerId = uiState.session?.userId.orEmpty()
                val isSavedTab = uiState.ownerContentTab == OwnerContentTab.SAVED
                val showVideoGrid = uiState.ownerContentTab == OwnerContentTab.POSTS || isSavedTab
                var profileVideos by remember(ownerId, isSavedTab) {
                    mutableStateOf<List<com.telefam.forrum.data.reels.ProfileVideoTileDto>>(emptyList())
                }
                LaunchedEffect(ownerId, isSavedTab, reelsApi) {
                    if (ownerId.isNotBlank() && showVideoGrid && reelsApi != null) {
                        runCatching {
                            val resp = reelsApi.getUserVideos(ownerId, saved = isSavedTab)
                            if (resp.isSuccessful) profileVideos = resp.body()?.items.orEmpty()
                        }
                    }
                }
                if (showVideoGrid) {
                    com.telefam.forrum.ui.components.ProfileVideosGrid(
                        items = profileVideos,
                        onVideoClick = onOpenReelVideo,
                        emptyLabel = if (isSavedTab) "No saved videos yet" else "No videos yet",
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                } else {
                    com.telefam.forrum.ui.components.ProfileVideosGrid(
                        items = emptyList(),
                        onVideoClick = {},
                        emptyLabel = "Coming soon",
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Circular Avatar Crop Dialog
    uiState.pendingCropBitmap?.let { cropBitmap ->
        AvatarCropDialog(
            bitmap = cropBitmap,
            onCancel = onCancelAvatarCrop,
            onApplyCrop = onApplyAvatarCrop
        )
    }

    // Landscape 16:9 Background Crop Dialog
    uiState.pendingBgCropBitmap?.let { bgCropBitmap ->
        BackgroundCropDialog(
            bitmap = bgCropBitmap,
            onCancel = onCancelBackgroundCrop,
            onApplyCrop = onApplyBackgroundCrop
        )
    }

    // Change Background Manager Sheet (up to 5 photos, reorder, remove, add)
    if (showBgManager) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showBgManager = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF121217) else Color.White
        ) {
            BackgroundManagerSheetContent(
                photos = uiState.ownerBackgroundPhotos,
                previewBitmaps = uiState.ownerBackgroundBitmaps,
                isBusy = uiState.isOwnerBgBusy,
                isDark = isDark,
                onAddPhoto = {
                    backgroundPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onMove = onMoveBackground,
                onDelete = onDeleteBackground,
                onClose = { showBgManager = false }
            )
        }
    }

    // Settings Coming Soon Sheet (confirmed preference)
    if (showSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = sheetState,
            containerColor = if (isDark) Color(0xFF121217) else Color.White
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = TelefamRed.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, TelefamRed.copy(alpha = 0.28f)),
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = LucideIcons.Settings,
                            contentDescription = null,
                            tint = TelefamRed,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.owner_settings),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = primaryText
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.coming_soon_title),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = secondaryText
                )
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }
}

@Composable
private fun CurvedCrimsonTopWave(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val backWave = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.42f)
            cubicTo(w * 0.78f, h * 0.92f, w * 0.56f, h * 0.08f, w * 0.30f, h * 0.70f)
            cubicTo(w * 0.16f, h * 0.98f, w * 0.06f, h * 0.72f, 0f, h * 0.48f)
            close()
        }
        drawPath(
            path = backWave,
            brush = Brush.horizontalGradient(
                colors = listOf(TelefamRedDeep, TelefamRed, TelefamRedBright)
            )
        )

        val frontWave = Path().apply {
            moveTo(0f, 0f)
            lineTo(w, 0f)
            lineTo(w, h * 0.28f)
            cubicTo(w * 0.80f, h * 0.68f, w * 0.56f, h * 0.02f, w * 0.28f, h * 0.54f)
            cubicTo(w * 0.14f, h * 0.76f, w * 0.05f, h * 0.56f, 0f, h * 0.36f)
            close()
        }
        drawPath(
            path = frontWave,
            brush = Brush.horizontalGradient(
                colors = listOf(TelefamRed, TelefamRedBright.copy(alpha = 0.88f), TelefamRed)
            )
        )
    }
}

private fun BannerBottomCurveShape() = androidx.compose.foundation.shape.GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(0f, 0f)
    lineTo(w, 0f)
    lineTo(w, h - 18f)
    quadraticTo(w * 0.5f, h + 18f, 0f, h - 22f)
    close()
}

@Composable
private fun ProfileActionPill(
    label: String,
    icon: ImageVector,
    fill: Color,
    border: Color,
    textColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = fill,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = textColor,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            )
        }
    }
}

@Composable
private fun StatCounterButton(
    count: String,
    label: String,
    primaryText: Color,
    secondaryText: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = count,
            color = primaryText,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold
            )
        )
        Text(
            text = label,
            color = secondaryText,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun OwnerContentTabPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    pillFill: Color,
    pillBorder: Color,
    primaryText: Color,
    testTag: String,
    onClick: () -> Unit
) {
    val bg = if (selected) TelefamRed else pillFill
    val contentColor = if (selected) Color.White else primaryText
    val border = if (selected) null else BorderStroke(1.dp, pillBorder)

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = bg,
        border = border,
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                color = contentColor,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
    }
}

@Composable
private fun ComingSoonTile(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .aspectRatio(0.84f)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF282B36), Color(0xFF14151B), Color(0xFF0A0A0D))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Subtle faint background clapperboard watermark
        Icon(
            imageVector = LucideIcons.Clapperboard,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.04f),
            modifier = Modifier.size(84.dp)
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = LucideIcons.Clapperboard,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.coming_soon_title),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            )
            Spacer(modifier = Modifier.height(2.dp))
            Canvas(
                modifier = Modifier
                    .width(74.dp)
                    .height(6.dp)
            ) {
                drawLine(
                    color = TelefamRedBright,
                    start = Offset(2f, size.height * 0.7f),
                    end = Offset(size.width - 2f, size.height * 0.2f),
                    strokeWidth = 3.5f,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun BackgroundManagerSheetContent(
    photos: List<CachedBackgroundPhoto>,
    previewBitmaps: List<Bitmap>,
    isBusy: Boolean,
    isDark: Boolean,
    onAddPhoto: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onDelete: (CachedBackgroundPhoto) -> Unit,
    onClose: () -> Unit
) {
    val textColor = if (isDark) Color.White else Color(0xFF101016)
    val subColor = if (isDark) Color(0xFFA0A0B0) else Color(0xFF666A77)
    val canAdd = photos.size < ProfileRepository.MAX_BACKGROUNDS && !isBusy

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.bg_manager_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = textColor
                )
                Text(
                    text = "${photos.size}/${ProfileRepository.MAX_BACKGROUNDS}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = TelefamRed
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("bg_manager_close_button")) {
                Icon(
                    imageVector = LucideIcons.X,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = textColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (photos.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (isDark) Color(0xFF1B1B24) else Color(0xFFF2F2F7)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.bg_manager_empty),
                    color = subColor,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                photos.forEachIndexed { index, item ->
                    val thumb = previewBitmaps.getOrNull(index)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDark) Color(0xFF1B1B24) else Color(0xFFF5F5FA),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                if (thumb != null) {
                                    val img = remember(thumb) { thumb.asImageBitmap() }
                                    Image(
                                        bitmap = img,
                                        contentDescription = stringResource(R.string.cd_background_photo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else if (ProfileSecurityUtil.isSafeSignedHttpsUrl(item.url)) {
                                    AsyncImage(
                                        model = item.url,
                                        contentDescription = stringResource(R.string.cd_background_photo),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "#${index + 1}",
                                color = textColor,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f)
                            )
                            if (item.isPendingUpload) {
                                Text(
                                    text = stringResource(R.string.contacts_pending_sync),
                                    color = TelefamRed,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMove(index, index - 1) },
                                enabled = index > 0 && !isBusy
                            ) {
                                Icon(
                                    imageVector = LucideIcons.ArrowUp,
                                    contentDescription = stringResource(R.string.cd_move_up),
                                    tint = if (index > 0) textColor else subColor.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onMove(index, index + 1) },
                                enabled = index < photos.lastIndex && !isBusy
                            ) {
                                Icon(
                                    imageVector = LucideIcons.ArrowDown,
                                    contentDescription = stringResource(R.string.cd_move_down),
                                    tint = if (index < photos.lastIndex) textColor else subColor.copy(alpha = 0.4f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDelete(item) },
                                enabled = !isBusy,
                                modifier = Modifier.testTag("bg_delete_button_$index")
                            ) {
                                Icon(
                                    imageVector = LucideIcons.Trash2,
                                    contentDescription = stringResource(R.string.cd_remove_background),
                                    tint = TelefamRed,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = onAddPhoto,
            enabled = canAdd,
            shape = RoundedCornerShape(24.dp),
            colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
            contentPadding = PaddingValues(vertical = 12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("bg_manager_add_button")
        ) {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = Color.White
                )
            } else {
                Icon(
                    imageVector = LucideIcons.ImagePlus,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (photos.size >= ProfileRepository.MAX_BACKGROUNDS) {
                        stringResource(R.string.bg_limit_reached)
                    } else {
                        stringResource(R.string.bg_manager_add)
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
