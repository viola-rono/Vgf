package com.telefam.forrum.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.telefam.forrum.data.contacts.ContactUser
import com.telefam.forrum.data.contacts.ContactsSort
import com.telefam.forrum.data.contacts.ContactsTab
import com.telefam.forrum.data.profile.CachedBackgroundPhoto
import com.telefam.forrum.data.profile.OwnerContentTab
import com.telefam.forrum.data.profile.ReportReason
import com.telefam.forrum.data.profile.SocialListType
import com.telefam.forrum.ui.components.OfflineStatusBanner
import com.telefam.forrum.ui.components.ReportUserSheet
import com.telefam.forrum.ui.components.SocialListSheet
import com.telefam.forrum.ui.components.TelefamLogoBadge
import com.telefam.forrum.ui.components.TelefamWordmark
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.theme.TelefamRedDeep
import com.telefam.forrum.ui.viewmodel.HeaderDestination
import com.telefam.forrum.ui.viewmodel.MainTab
import com.telefam.forrum.ui.viewmodel.TelefamUiState

@Composable
fun HomeScreen(
    uiState: TelefamUiState,
    onSelectTab: (MainTab) -> Unit,
    onOpenHeaderDestination: (HeaderDestination) -> Unit,
    onCloseHeaderDestination: () -> Unit,
    onSelectContactsTab: (ContactsTab) -> Unit,
    onContactsSearchChanged: (String) -> Unit,
    onSelectContactsSort: (ContactsSort) -> Unit,
    onRefreshContacts: () -> Unit,
    onLoadMoreContacts: () -> Unit,
    onToggleFollowUser: (ContactUser) -> Unit,
    onRefreshOwnerProfile: () -> Unit,
    onOpenEditProfile: () -> Unit,
    onOpenFollowersList: () -> Unit,
    onOpenFollowingList: () -> Unit,
    onSelectOwnerContentTab: (OwnerContentTab) -> Unit,
    onOwnerAvatarPicked: (android.content.Context, android.net.Uri) -> Unit,
    onCancelAvatarCrop: () -> Unit,
    onApplyAvatarCrop: (Float, Float, Float) -> Unit,
    onOwnerBackgroundPicked: (android.content.Context, android.net.Uri) -> Unit,
    onCancelBackgroundCrop: () -> Unit,
    onApplyBackgroundCrop: (Float, Float, Float) -> Unit,
    onDeleteBackground: (CachedBackgroundPhoto) -> Unit,
    onMoveBackground: (Int, Int) -> Unit,
    onOpenUserProfile: (ContactUser) -> Unit = {},
    onNavigateBackUserProfile: () -> Unit = {},
    onRefreshVisitedProfile: () -> Unit = {},
    onToggleFollowVisited: () -> Unit = {},
    onOpenSocialList: (SocialListType) -> Unit = {},
    onShowTransientMessage: (String) -> Unit = {},
    onSaveVisitedNickname: (String) -> Unit = {},
    onClearVisitedNickname: () -> Unit = {},
    onSetVisitedBlocked: (Boolean) -> Unit = {},
    onSelectSocialListTab: (SocialListType) -> Unit = {},
    onRefreshSocialList: () -> Unit = {},
    onLoadMoreSocialList: () -> Unit = {},
    onToggleFollowInSocialList: (ContactUser) -> Unit = {},
    onDismissSocialList: () -> Unit = {},
    onOpenReportDialog: () -> Unit = {},
    onSelectReportReason: (ReportReason) -> Unit = {},
    onReportImpersonatedChanged: (String) -> Unit = {},
    onVerifyReportImpersonated: () -> Unit = {},
    onReportDetailsChanged: (String) -> Unit = {},
    onAdvanceReportStep: () -> Unit = {},
    onBackReportStep: () -> Unit = {},
    onSubmitReport: () -> Unit = {},
    onDismissReport: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val screenBg = if (isDark) Color(0xFF060608) else Color(0xFFFFFFFF)
    val barBg = if (isDark) Color(0xFF0A0A0D) else Color(0xFFFBFBFD)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    val headerCircleFill = if (isDark) Color(0xFF121216) else Color(0xFFF3F3F6)
    val headerCircleBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.09f)

    // Back handling: close top-bar view first, then return to Home tab.
    BackHandler(enabled = uiState.headerDestination != null || uiState.selectedTab != MainTab.HOME) {
        if (uiState.headerDestination != null) {
            onCloseHeaderDestination()
        } else {
            onSelectTab(MainTab.HOME)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: hidden on Owner Profile tab so the curved crimson hero wave bleeds edge-to-edge
            val isOwnerProfileActive = uiState.headerDestination == null && uiState.selectedTab == MainTab.PROFILE
            if (!isOwnerProfileActive) {
                if (uiState.headerDestination == null) {
                    MainTopBar(
                        isDark = isDark,
                        circleFill = headerCircleFill,
                        circleBorder = headerCircleBorder,
                        onSearchClick = { onOpenHeaderDestination(HeaderDestination.SEARCH) },
                        onNotificationsClick = { onOpenHeaderDestination(HeaderDestination.NOTIFICATIONS) },
                        onContactsClick = { onOpenHeaderDestination(HeaderDestination.CONTACTS) }
                    )
                } else {
                    SubHeaderTopBar(
                        title = when (uiState.headerDestination) {
                            HeaderDestination.SEARCH -> stringResource(R.string.header_search)
                            HeaderDestination.NOTIFICATIONS -> stringResource(R.string.header_notifications)
                            HeaderDestination.CONTACTS -> stringResource(R.string.header_contacts)
                        },
                        onBack = onCloseHeaderDestination
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = dividerColor)
            }

            if (!uiState.isOnline && !isOwnerProfileActive) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    OfflineStatusBanner(message = stringResource(R.string.offline_banner_signed_in))
                }
            }

            // Render Contacts directory or Owner Profile; clean Coming Soon everywhere else
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (uiState.headerDestination == HeaderDestination.CONTACTS) {
                    ContactsScreen(
                        uiState = uiState,
                        onSelectTab = onSelectContactsTab,
                        onSearchChanged = onContactsSearchChanged,
                        onSelectSort = onSelectContactsSort,
                        onRefresh = onRefreshContacts,
                        onLoadMore = onLoadMoreContacts,
                        onToggleFollow = onToggleFollowUser,
                        onUserClick = onOpenUserProfile,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isOwnerProfileActive) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        OwnerProfileScreen(
                            uiState = uiState,
                            onRefresh = onRefreshOwnerProfile,
                            onOpenEditProfile = onOpenEditProfile,
                            onOpenFollowersList = onOpenFollowersList,
                            onOpenFollowingList = onOpenFollowingList,
                            onSelectContentTab = onSelectOwnerContentTab,
                            onAvatarPicked = onOwnerAvatarPicked,
                            onCancelAvatarCrop = onCancelAvatarCrop,
                            onApplyAvatarCrop = onApplyAvatarCrop,
                            onBackgroundPicked = onOwnerBackgroundPicked,
                            onCancelBackgroundCrop = onCancelBackgroundCrop,
                            onApplyBackgroundCrop = onApplyBackgroundCrop,
                            onDeleteBackground = onDeleteBackground,
                            onMoveBackground = onMoveBackground,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (!uiState.isOnline) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .statusBarsPadding()
                                    .padding(top = 60.dp, start = 16.dp, end = 16.dp)
                            ) {
                                OfflineStatusBanner(message = stringResource(R.string.offline_banner_signed_in))
                            }
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = Pair(uiState.headerDestination, uiState.selectedTab),
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "home_coming_soon_content"
                    ) { (headerDest, tab) ->
                        val (title, icon) = if (headerDest != null) {
                            when (headerDest) {
                                HeaderDestination.SEARCH ->
                                    stringResource(R.string.header_search) to LucideIcons.Search
                                HeaderDestination.NOTIFICATIONS ->
                                    stringResource(R.string.header_notifications) to LucideIcons.Bell
                                HeaderDestination.CONTACTS ->
                                    stringResource(R.string.header_contacts) to LucideIcons.Users
                            }
                        } else {
                            when (tab) {
                                MainTab.HOME -> stringResource(R.string.nav_home) to LucideIcons.HomeOutline
                                MainTab.REELS -> stringResource(R.string.nav_reels) to LucideIcons.Clapperboard
                                MainTab.POST -> stringResource(R.string.nav_post) to LucideIcons.Plus
                                MainTab.CHATS -> stringResource(R.string.nav_chats) to LucideIcons.MessageCircleMore
                                MainTab.PROFILE -> stringResource(R.string.nav_profile) to LucideIcons.UserOutline
                            }
                        }

                        ComingSoonView(
                            title = title,
                            icon = icon,
                            isDark = isDark
                        )
                    }
                }
            }

            // Persistent 5-item bottom navigation bar with elevated center crimson + Post button
            MainBottomNavBar(
                selectedTab = uiState.selectedTab,
                avatarBitmap = uiState.profileAvatarBitmap,
                isDark = isDark,
                barBg = barBg,
                dividerColor = dividerColor,
                onSelectTab = onSelectTab
            )
        }

        // Full-bleed visited User Profile overlay preserving Home/Contacts state underneath
        val activeRoute = uiState.profileStack.lastOrNull()
        if (activeRoute != null) {
            UserProfileScreen(
                ownerUserId = uiState.session?.userId,
                profile = uiState.activeVisitedProfile,
                seedDisplayName = activeRoute.seedDisplayName,
                isLoading = uiState.isVisitedProfileLoading,
                isOffline = uiState.isVisitedProfileOffline || !uiState.isOnline,
                errorMessage = uiState.visitedProfileError,
                isFollowPending = uiState.isVisitedFollowPending,
                onBack = onNavigateBackUserProfile,
                onRefresh = onRefreshVisitedProfile,
                onFollowClick = onToggleFollowVisited,
                onMessageClick = { onShowTransientMessage("Coming Soon") },
                onSubscribeClick = { onShowTransientMessage("Coming Soon") },
                onOpenSocialList = onOpenSocialList,
                onCopyFeedback = onShowTransientMessage,
                onSaveNickname = onSaveVisitedNickname,
                onClearNickname = onClearVisitedNickname,
                onSetBlocked = onSetVisitedBlocked,
                onOpenReport = onOpenReportDialog
            )
        }

        // Reusable spring-animated Social List Sheet (Owner Profile + visited User Profile)
        uiState.socialListSheet?.let { sheetState ->
            SocialListSheet(
                state = sheetState,
                ownerUserId = uiState.session?.userId,
                onSelectType = onSelectSocialListTab,
                onRefresh = onRefreshSocialList,
                onLoadMore = onLoadMoreSocialList,
                onUserClick = onOpenUserProfile,
                onFollowClick = onToggleFollowInSocialList,
                onDismiss = onDismissSocialList
            )
        }

        // Multi-step Report Sheet (Impersonation @username lookup + offline draft retry)
        uiState.reportDialog?.let { reportState ->
            ReportUserSheet(
                state = reportState,
                onSelectReason = onSelectReportReason,
                onImpersonatedUsernameChange = onReportImpersonatedChanged,
                onVerifyImpersonatedUsername = onVerifyReportImpersonated,
                onDetailsChange = onReportDetailsChanged,
                onNextStep = onAdvanceReportStep,
                onBackStep = onBackReportStep,
                onSubmit = onSubmitReport,
                onDismiss = onDismissReport
            )
        }

        // Minimal transient feedback pill ("Copied", "Coming Soon", "Blocked", etc.)
        uiState.transientMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp)
            ) {
                Surface(
                    color = if (isDark) Color(0xFF1F1F26) else Color(0xFF17171C),
                    shape = RoundedCornerShape(50),
                    shadowElevation = 6.dp
                ) {
                    Text(
                        text = msg,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MainTopBar(
    isDark: Boolean,
    circleFill: Color,
    circleBorder: Color,
    onSearchClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onContactsClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TelefamLogoBadge(size = 38.dp)
            Spacer(modifier = Modifier.width(10.dp))
            TelefamWordmark(fontSize = 24.sp)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HeaderCircleButton(
                icon = LucideIcons.Search,
                contentDescription = stringResource(R.string.cd_search),
                fill = circleFill,
                border = circleBorder,
                iconTint = if (isDark) Color.White else Color(0xFF151518),
                testTag = "top_search_button",
                onClick = onSearchClick
            )
            HeaderCircleButton(
                icon = LucideIcons.Bell,
                contentDescription = stringResource(R.string.cd_notifications),
                fill = circleFill,
                border = circleBorder,
                iconTint = if (isDark) Color.White else Color(0xFF151518),
                testTag = "top_notifications_button",
                onClick = onNotificationsClick
            )
            HeaderCircleButton(
                icon = LucideIcons.Users,
                contentDescription = stringResource(R.string.cd_contacts),
                fill = circleFill,
                border = circleBorder,
                iconTint = if (isDark) Color.White else Color(0xFF151518),
                testTag = "top_contacts_button",
                onClick = onContactsClick
            )
        }
    }
}

@Composable
private fun HeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    fill: Color,
    border: Color,
    iconTint: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClick = onClick
            )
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
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SubHeaderTopBar(
    title: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("header_back_button")
        ) {
            Icon(
                imageVector = LucideIcons.ChevronLeft,
                contentDescription = stringResource(R.string.cd_back),
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@Composable
private fun ComingSoonView(
    title: String,
    icon: ImageVector,
    isDark: Boolean
) {
    Column(
        modifier = Modifier
            .widthIn(max = 320.dp)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(72.dp),
            shape = CircleShape,
            color = TelefamRed.copy(alpha = if (isDark) 0.14f else 0.10f),
            border = BorderStroke(1.dp, TelefamRed.copy(alpha = 0.28f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = TelefamRed,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.coming_soon_title),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MainBottomNavBar(
    selectedTab: MainTab,
    avatarBitmap: android.graphics.Bitmap?,
    isDark: Boolean,
    barBg: Color,
    dividerColor: Color,
    onSelectTab: (MainTab) -> Unit
) {
    val activeColor = TelefamRed
    val inactiveColor = if (isDark) Color(0xFFB8B8C2) else Color(0xFF5A5A66)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(barBg)
    ) {
        HorizontalDivider(
            modifier = Modifier.align(Alignment.TopCenter),
            thickness = 1.dp,
            color = dividerColor
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .heightIn(min = 64.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            BottomNavTabItem(
                label = stringResource(R.string.nav_home),
                icon = if (selectedTab == MainTab.HOME) LucideIcons.HomeFilled else LucideIcons.HomeOutline,
                selected = selectedTab == MainTab.HOME,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                testTag = "nav_home_tab",
                onClick = { onSelectTab(MainTab.HOME) },
                modifier = Modifier.weight(1f)
            )

            BottomNavTabItem(
                label = stringResource(R.string.nav_reels),
                icon = LucideIcons.Clapperboard,
                selected = selectedTab == MainTab.REELS,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                testTag = "nav_reels_tab",
                onClick = { onSelectTab(MainTab.REELS) },
                modifier = Modifier.weight(1f)
            )

            // Elevated center crimson + Post button matching screenshot
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 34.dp),
                        role = Role.Tab,
                        onClick = { onSelectTab(MainTab.POST) }
                    )
                    .semantics { contentDescription = "Post" }
                    .testTag("nav_post_tab"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .offset(y = (-12).dp)
                        .size(50.dp)
                        .shadow(elevation = 8.dp, shape = CircleShape, spotColor = TelefamRed)
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(TelefamRedBright, TelefamRed, TelefamRedDeep)
                            )
                        )
                        .border(2.dp, barBg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.Plus,
                        contentDescription = stringResource(R.string.cd_create_post),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.nav_post),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (selectedTab == MainTab.POST) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selectedTab == MainTab.POST) activeColor else inactiveColor,
                    modifier = Modifier.offset(y = (-8).dp)
                )
            }

            BottomNavTabItem(
                label = stringResource(R.string.nav_chats),
                icon = LucideIcons.MessageCircleMore,
                selected = selectedTab == MainTab.CHATS,
                activeColor = activeColor,
                inactiveColor = inactiveColor,
                testTag = "nav_chats_tab",
                onClick = { onSelectTab(MainTab.CHATS) },
                modifier = Modifier.weight(1f)
            )

            // Profile tab: shows real cropped avatar if available, else Lucide user icon
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        role = Role.Tab,
                        onClick = { onSelectTab(MainTab.PROFILE) }
                    )
                    .testTag("nav_profile_tab"),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (selectedTab == MainTab.PROFILE) 2.dp else 1.2.dp,
                            color = if (selectedTab == MainTab.PROFILE) activeColor else inactiveColor.copy(alpha = 0.6f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (avatarBitmap != null) {
                        val img = remember(avatarBitmap) { avatarBitmap.asImageBitmap() }
                        Image(
                            bitmap = img,
                            contentDescription = stringResource(R.string.cd_profile_photo),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = LucideIcons.UserOutline,
                            contentDescription = null,
                            tint = if (selectedTab == MainTab.PROFILE) activeColor else inactiveColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.nav_profile),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (selectedTab == MainTab.PROFILE) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selectedTab == MainTab.PROFILE) activeColor else inactiveColor
                )
            }
        }
    }
}

@Composable
private fun BottomNavTabItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(testTag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) activeColor else inactiveColor,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) activeColor else inactiveColor
        )
    }
}
