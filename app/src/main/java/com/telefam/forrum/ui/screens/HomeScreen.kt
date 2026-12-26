package com.telefam.forrum.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalContext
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
import com.telefam.forrum.data.chat.ChatConversationEntity
import com.telefam.forrum.data.chat.ChatMessageEntity
import com.telefam.forrum.data.chat.ChatPrivacySettings
import com.telefam.forrum.data.chat.KlipdropItem
import com.telefam.forrum.data.chat.KlipdropRepository
import com.telefam.forrum.data.chat.SafetyNumberInfo
import com.telefam.forrum.data.chat.VoiceAudioController
import com.telefam.forrum.data.push.NotificationPreferences
import com.telefam.forrum.data.push.TelefamNotificationManager
import com.telefam.forrum.ui.components.ChatPrivacyScreen
import com.telefam.forrum.ui.components.ChatsSettingsScreen
import com.telefam.forrum.ui.components.LinkedDevicesSheet
import com.telefam.forrum.ui.components.MessageRequestsScreen
import com.telefam.forrum.ui.components.OfflineStatusBanner
import com.telefam.forrum.ui.components.PinBackupDialog
import com.telefam.forrum.ui.components.PinRestorePromptScreen
import com.telefam.forrum.ui.components.ReportUserSheet
import com.telefam.forrum.ui.components.SocialListSheet
import com.telefam.forrum.ui.components.TelefamLogoBadge
import com.telefam.forrum.ui.components.TelefamWordmark
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.ChatThemeId
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.theme.TelefamRedDeep
import com.telefam.forrum.ui.theme.ThemeMode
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
    klipdropRepository: KlipdropRepository? = null,
    voiceController: VoiceAudioController? = null,
    onRefreshChats: () -> Unit = {},
    onOpenConversation: (ChatConversationEntity) -> Unit = {},
    onCloseChatRoom: () -> Unit = {},
    onOpenChatFromProfile: () -> Unit = {},
    onOpenChatPeerProfile: () -> Unit = {},
    onSendChatText: (String, ChatMessageEntity?) -> Unit = { _, _ -> },
    onSendChatKlipdrop: (KlipdropItem, ChatMessageEntity?) -> Unit = { _, _ -> },
    onSendChatVoice: (java.io.File, Long, Boolean) -> Unit = { _, _, _ -> },
    onChatTypingChanged: (Boolean) -> Unit = {},
    onLoadOlderChatMessages: () -> Unit = {},
    onToggleChatMuted: (Boolean) -> Unit = {},
    onSetChatDisappearingTtl: (Int) -> Unit = {},
    onToggleChatBlock: (Boolean) -> Unit = {},
    onOpenChatReport: () -> Unit = {},
    onFetchChatSafetyNumber: (suspend () -> SafetyNumberInfo)? = null,
    onConsumeViewOnce: (ChatMessageEntity) -> Unit = {},
    onRetryChatMessage: (ChatMessageEntity) -> Unit = {},
    onReactChatMessage: (ChatMessageEntity, String) -> Unit = { _, _ -> },
    onEditChatMessage: (ChatMessageEntity, String) -> Unit = { _, _ -> },
    onPinChatMessage: (ChatMessageEntity, (List<com.telefam.forrum.data.chat.PinnedMessageSummary>) -> Unit) -> Unit = { _, _ -> },
    onUnpinChatMessage: (String, String) -> Unit = { _, _ -> },
    onReplacePinnedChatMessage: (String, String, String) -> Unit = { _, _, _ -> },
    onDeleteChatMessageForMe: (ChatMessageEntity) -> Unit = {},
    onUnsendChatMessageForEveryone: (ChatMessageEntity) -> Unit = {},
    onForwardChatMessage: (ChatMessageEntity, List<ChatConversationEntity>) -> Unit = { _, _ -> },
    onOpenForwardedSenderProfile: (String, String, String?) -> Unit = { _, _, _ -> },
    onSetShowChatsSettings: (Boolean) -> Unit = {},
    onSetShowChatPrivacy: (Boolean) -> Unit = {},
    onSetShowMessageRequests: (Boolean) -> Unit = {},
    onUpdateChatPrivacy: (ChatPrivacySettings) -> Unit = {},
    onRefreshMessageRequests: () -> Unit = {},
    onAcceptMessageRequest: (ChatConversationEntity) -> Unit = {},
    onDeleteMessageRequest: (ChatConversationEntity) -> Unit = {},
    onBlockMessageRequest: (ChatConversationEntity) -> Unit = {},
    onOpenMessageRequestProfile: (ChatConversationEntity) -> Unit = {},
    onSetShowPinBackupDialog: (Boolean) -> Unit = {},
    onSetShowLinkedDevicesSheet: (Boolean) -> Unit = {},
    onSaveBackupPin: (String) -> Unit = {},
    onRestoreBackupPin: (String) -> Unit = {},
    onResetBackupPin: () -> Unit = {},
    onDismissPinRestorePrompt: () -> Unit = {},
    onCreateLinkSession: (suspend () -> Result<Pair<String, java.security.KeyPair>>)? = null,
    onPollLinkSession: (suspend (String, java.security.KeyPair) -> Result<Int?>)? = null,
    onApproveScannedQr: (suspend (String) -> Result<Unit>)? = null,
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    onSelectChatTheme: (ChatThemeId) -> Unit = {},
    onUpdateNotificationPreferences: (NotificationPreferences) -> Unit = {},
    onNotificationPermissionResult: (Boolean) -> Unit = {},
    onSignOut: () -> Unit = {},
    onOpenStoryCreator: () -> Unit = {},
    onCloseStoryCreator: () -> Unit = {},
    onOpenStoryViewer: (com.telefam.forrum.data.stories.StoryGroupModel) -> Unit = {},
    onCloseStoryViewer: () -> Unit = {},
    onRefreshStories: () -> Unit = {},
    storyRepository: com.telefam.forrum.data.stories.StoryRepository? = null,
    onSubmitStory: (
        slides: List<com.telefam.forrum.data.stories.StoryDraftSlide>,
        visibility: com.telefam.forrum.data.stories.StoryVisibility,
        expiresHours: Int,
        aiLabeled: Boolean,
        locationLabel: String?,
        linkUrl: String?,
        linkLabel: String?,
        musicTrack: com.telefam.forrum.data.stories.StoryMusicTrack?,
        customAudienceIds: List<String>
    ) -> Unit = { _, _, _, _, _, _, _, _, _ -> },
    onReplyToStoryInInbox: (com.telefam.forrum.data.stories.StoryGroupModel, String, String) -> Unit = { _, _, _ -> },
    onBlockStoryUser: (String) -> Unit = {},
    postApi: com.telefam.forrum.data.posts.TelefamPostApi? = null,
    onResolvePostDuplicate: (String, String, String) -> Unit = { _, _, _ -> },
    reelsApi: com.telefam.forrum.data.reels.TelefamReelsApi? = null,
    reelsRealtimeClient: com.telefam.forrum.data.reels.ReelsRealtimeClient? = null,
    commentsApi: com.telefam.forrum.data.comments.TelefamCommentsApi? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onNotificationPermissionResult(granted)
    }

    LaunchedEffect(uiState.shouldPromptNotificationPermission) {
        if (uiState.shouldPromptNotificationPermission) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (TelefamNotificationManager.hasNotificationPermission(context)) {
                    onNotificationPermissionResult(true)
                } else {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                onNotificationPermissionResult(
                    TelefamNotificationManager.hasNotificationPermission(context)
                )
            }
        }
    }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val screenBg = if (isDark) Color(0xFF060608) else Color(0xFFFFFFFF)
    val barBg = if (isDark) Color(0xFF0A0A0D) else Color(0xFFFBFBFD)
    val dividerColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    val headerCircleFill = if (isDark) Color(0xFF121216) else Color(0xFFF3F3F6)
    val headerCircleBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.09f)
    var moderationModalGroup by remember { mutableStateOf<com.telefam.forrum.data.stories.StoryGroupModel?>(null) }
    var showPostUploadProgress by remember { mutableStateOf(false) }
    var showReelsSearch by remember { mutableStateOf(false) }
    var anchoredReelPostId by remember { mutableStateOf<String?>(null) }
    val postUploadState by com.telefam.forrum.data.posts.PostUploadTracker.state.collectAsState()

    // Back handling: close top-bar view first, then return to Home tab.
    BackHandler(enabled = uiState.headerDestination != null || uiState.selectedTab != MainTab.HOME) {
        if (uiState.headerDestination != null) {
            onCloseHeaderDestination()
        } else {
            showPostUploadProgress = false
            onSelectTab(MainTab.HOME)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: hidden on Owner Profile, Chats, and full-screen Create Post / Upload Progress
            val isOwnerProfileActive = uiState.headerDestination == null && uiState.selectedTab == MainTab.PROFILE
            val isChatsTabActive = uiState.headerDestination == null && uiState.selectedTab == MainTab.CHATS
            val isPostTabActive = uiState.headerDestination == null && uiState.selectedTab == MainTab.POST
            val isReelsTabActive = uiState.headerDestination == null && uiState.selectedTab == MainTab.REELS
            if (!isOwnerProfileActive && !isChatsTabActive && !isPostTabActive && !isReelsTabActive) {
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

            if (!uiState.isOnline && !isOwnerProfileActive && !isPostTabActive && !isReelsTabActive) {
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
                            reelsApi = reelsApi,
                            onOpenReelVideo = { postId -> anchoredReelPostId = postId },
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
                } else if (isChatsTabActive) {
                    ChatsListScreen(
                        conversations = uiState.conversations,
                        typingPeerIds = uiState.typingPeerIds,
                        pendingRequestCount = uiState.pendingRequestCount,
                        isRefreshing = uiState.isChatsRefreshing,
                        isLoading = uiState.isChatsLoading,
                        onRefresh = onRefreshChats,
                        onOpenConversation = onOpenConversation,
                        onOpenSettings = { onSetShowChatsSettings(true) },
                        onComingSoon = { onShowTransientMessage("Coming Soon") },
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (isPostTabActive) {
                    if (showPostUploadProgress) {
                        PostUploadProgressScreen(
                            state = postUploadState,
                            onBack = {
                                showPostUploadProgress = false
                                onSelectTab(MainTab.HOME)
                            },
                            onResolveDuplicate = { action, reason ->
                                val pid = postUploadState.postId ?: return@PostUploadProgressScreen
                                onResolvePostDuplicate(pid, action, reason)
                            },
                            onDone = {
                                com.telefam.forrum.data.posts.PostUploadTracker.reset()
                                showPostUploadProgress = false
                                onSelectTab(MainTab.HOME)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        CreatePostScreen(
                            displayName = uiState.ownerDisplayName.ifBlank { uiState.profileName },
                            avatarUrl = uiState.ownerAvatarUrl,
                            isVerified = uiState.ownerIsVerified,
                            postApi = postApi,
                            onBack = { onSelectTab(MainTab.HOME) },
                            onPostEnqueued = { showPostUploadProgress = true },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else if (isReelsTabActive) {
                    ReelsScreen(
                        ownerUserId = uiState.session?.userId.orEmpty(),
                        reelsApi = reelsApi,
                        realtimeClient = reelsRealtimeClient,
                        commentsApi = commentsApi,
                        klipdropRepository = klipdropRepository,
                        currentDisplayName = uiState.ownerDisplayName.ifBlank { uiState.profileName },
                        currentUsername = uiState.ownerUsername,
                        currentAvatarUrl = uiState.ownerAvatarUrl,
                        onOpenSearch = { showReelsSearch = true },
                        onOpenCreatorProfile = { uid, name, uname ->
                            onOpenUserProfile(ContactUser(userId = uid, displayName = name, username = uname))
                        },
                        onOpenCreatorStory = { uid ->
                            val match = uiState.stories.firstOrNull { it.ownerId == uid }
                            if (match != null) onOpenStoryViewer(match)
                        },
                        onShowMessage = onShowTransientMessage,
                        modifier = Modifier.fillMaxSize()
                    )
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

                        if (headerDest == null && tab == MainTab.HOME) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                val ownerAvatarImageBitmap = remember(uiState.profileAvatarBitmap) {
                                    uiState.profileAvatarBitmap?.asImageBitmap()
                                }
                                com.telefam.forrum.ui.stories.StoryCardsRail(
                                    stories = uiState.stories,
                                    ownerAvatarBitmap = ownerAvatarImageBitmap,
                                    ownerAvatarUrl = uiState.ownerAvatarUrl,
                                    uploadState = uiState.storyUploadState,
                                    onCreateStory = onOpenStoryCreator,
                                    onOpenStory = onOpenStoryViewer,
                                    onOpenModerationModal = { flagged -> moderationModalGroup = flagged },
                                    onRetryUpload = onOpenStoryCreator
                                )
                                HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
                                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    ComingSoonView(
                                        title = title,
                                        icon = icon,
                                        isDark = isDark
                                    )
                                }
                            }
                        } else {
                            ComingSoonView(
                                title = title,
                                icon = icon,
                                isDark = isDark
                            )
                        }
                    }
                }
            }

            // Persistent 5-item bottom navigation bar (hidden during full-screen Post composer / upload)
            if (!isPostTabActive) {
                MainBottomNavBar(
                    selectedTab = uiState.selectedTab,
                    avatarBitmap = uiState.profileAvatarBitmap,
                    chatsUnreadCount = if (uiState.chatsTabBadgeCleared) 0 else uiState.totalChatUnread,
                    isDark = isDark,
                    barBg = barBg,
                    dividerColor = dividerColor,
                    onSelectTab = onSelectTab
                )
            }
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
                onMessageClick = onOpenChatFromProfile,
                onSubscribeClick = { onShowTransientMessage("Coming Soon") },
                onOpenSocialList = onOpenSocialList,
                onCopyFeedback = onShowTransientMessage,
                onSaveNickname = onSaveVisitedNickname,
                onClearNickname = onClearVisitedNickname,
                onSetBlocked = onSetVisitedBlocked,
                onOpenReport = onOpenReportDialog,
                reelsApi = reelsApi,
                onOpenReelVideo = { postId -> anchoredReelPostId = postId }
            )
        }

        // Reels Search overlay (live suggestions + muted autoplay video cards)
        if (showReelsSearch) {
            BackHandler { showReelsSearch = false }
            ReelsSearchScreen(
                reelsApi = reelsApi,
                onBack = { showReelsSearch = false },
                onOpenReel = { postId ->
                    showReelsSearch = false
                    anchoredReelPostId = postId
                },
                onOpenCreator = { uid, name, uname ->
                    showReelsSearch = false
                    onOpenUserProfile(ContactUser(userId = uid, displayName = name, username = uname))
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Anchored full-screen Reels player launched from Search or Profile Videos grid
        anchoredReelPostId?.let { startId ->
            BackHandler { anchoredReelPostId = null }
            ReelsScreen(
                ownerUserId = uiState.session?.userId.orEmpty(),
                reelsApi = reelsApi,
                realtimeClient = reelsRealtimeClient,
                commentsApi = commentsApi,
                klipdropRepository = klipdropRepository,
                currentDisplayName = uiState.ownerDisplayName.ifBlank { uiState.profileName },
                currentUsername = uiState.ownerUsername,
                currentAvatarUrl = uiState.ownerAvatarUrl,
                initialStartPostId = startId,
                onOpenSearch = {
                    anchoredReelPostId = null
                    showReelsSearch = true
                },
                onOpenCreatorProfile = { uid, name, uname ->
                    anchoredReelPostId = null
                    onOpenUserProfile(ContactUser(userId = uid, displayName = name, username = uname))
                },
                onOpenCreatorStory = { uid ->
                    val match = uiState.stories.firstOrNull { it.ownerId == uid }
                    if (match != null) onOpenStoryViewer(match)
                },
                onShowMessage = onShowTransientMessage,
                onBackFromAnchor = { anchoredReelPostId = null },
                modifier = Modifier.fillMaxSize()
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

        // Full-screen E2EE Chat Room overlay
        val activeConv = uiState.activeConversationId?.let { id ->
            uiState.conversations.firstOrNull { it.conversationId == id }
        }
        if (activeConv != null && klipdropRepository != null && voiceController != null && onFetchChatSafetyNumber != null) {
            ChatRoomScreen(
                conversation = activeConv,
                allConversations = uiState.conversations,
                messages = uiState.activeChatMessages,
                disintegratingMessageIds = uiState.disintegratingMessageIds,
                isPeerTyping = activeConv.peerUserId in uiState.typingPeerIds,
                chatTheme = uiState.chatTheme,
                klipdrop = klipdropRepository,
                voiceController = voiceController,
                onBack = onCloseChatRoom,
                onOpenPeerProfile = onOpenChatPeerProfile,
                onSendText = onSendChatText,
                onSendKlipdrop = onSendChatKlipdrop,
                onSendVoice = onSendChatVoice,
                onTypingChanged = onChatTypingChanged,
                onLoadOlder = onLoadOlderChatMessages,
                onToggleMute = onToggleChatMuted,
                onSetDisappearingTtl = onSetChatDisappearingTtl,
                onToggleBlock = onToggleChatBlock,
                onOpenReport = onOpenChatReport,
                onFetchSafetyNumber = onFetchChatSafetyNumber,
                onConsumeViewOnce = onConsumeViewOnce,
                onRetryMessage = onRetryChatMessage,
                onReactToMessage = onReactChatMessage,
                onEditMessage = onEditChatMessage,
                onPinMessage = onPinChatMessage,
                onUnpinMessage = onUnpinChatMessage,
                onReplacePinnedMessage = onReplacePinnedChatMessage,
                onDeleteForMe = onDeleteChatMessageForMe,
                onDeleteForEveryone = onUnsendChatMessageForEveryone,
                onForwardMessage = onForwardChatMessage,
                onOpenForwardedProfile = onOpenForwardedSenderProfile,
                onFeedback = onShowTransientMessage,
                onComingSoon = { onShowTransientMessage("Coming Soon") }
            )
        }

        // Chats Settings overlay
        if (uiState.showChatsSettings) {
            BackHandler(enabled = !uiState.isSigningOut && !uiState.showChatPrivacyScreen && !uiState.showMessageRequestsScreen) {
                onSetShowChatsSettings(false)
            }
            ChatsSettingsScreen(
                themeMode = uiState.themeMode,
                chatTheme = uiState.chatTheme,
                pendingRequestCount = uiState.pendingRequestCount,
                isSigningOut = uiState.isSigningOut,
                notificationPreferences = uiState.notificationPreferences,
                onUpdateNotificationPreferences = onUpdateNotificationPreferences,
                onSelectThemeMode = onSelectThemeMode,
                onSelectChatTheme = onSelectChatTheme,
                onBack = { onSetShowChatsSettings(false) },
                onOpenMessageRequests = { onSetShowMessageRequests(true) },
                onOpenPrivacy = { onSetShowChatPrivacy(true) },
                onOpenPinBackup = { onSetShowPinBackupDialog(true) },
                onOpenLinkedDevices = { onSetShowLinkedDevicesSheet(true) },
                onLogout = onSignOut,
                onComingSoon = { onShowTransientMessage("Coming Soon") }
            )
        }

        if (uiState.showChatPrivacyScreen) {
            ChatPrivacyScreen(
                settings = uiState.chatPrivacySettings,
                isSaving = uiState.isSavingChatPrivacy,
                onUpdate = onUpdateChatPrivacy,
                onBack = { onSetShowChatPrivacy(false) }
            )
        }

        if (uiState.showMessageRequestsScreen) {
            MessageRequestsScreen(
                requests = uiState.messageRequests,
                isLoading = uiState.isMessageRequestsLoading,
                isRefreshing = uiState.isMessageRequestsRefreshing,
                busyConversationId = uiState.busyRequestConversationId,
                onRefresh = onRefreshMessageRequests,
                onAccept = onAcceptMessageRequest,
                onDelete = onDeleteMessageRequest,
                onBlock = onBlockMessageRequest,
                onOpenProfile = onOpenMessageRequestProfile,
                onBack = { onSetShowMessageRequests(false) }
            )
        }

        if (uiState.showPinBackupDialog) {
            PinBackupDialog(
                isBusy = uiState.isPinBusy,
                errorText = uiState.pinError,
                onSavePin = onSaveBackupPin,
                onResetPin = onResetBackupPin,
                onDismiss = { onSetShowPinBackupDialog(false) }
            )
        }

        if (uiState.showPinRestorePrompt) {
            PinRestorePromptScreen(
                isBusy = uiState.isPinBusy,
                errorText = uiState.pinError,
                onRestore = onRestoreBackupPin,
                onReset = onResetBackupPin,
                onSkip = onDismissPinRestorePrompt
            )
        }

        if (uiState.showLinkedDevicesSheet && onCreateLinkSession != null && onPollLinkSession != null && onApproveScannedQr != null) {
            LinkedDevicesSheet(
                onCreateSession = onCreateLinkSession,
                onPollSession = onPollLinkSession,
                onApproveScannedQr = onApproveScannedQr,
                onFeedback = onShowTransientMessage,
                onDismiss = { onSetShowLinkedDevicesSheet(false) }
            )
        }

        if (uiState.showStoryCreator && klipdropRepository != null && storyRepository != null) {
            com.telefam.forrum.ui.stories.StoryCreatorScreen(
                klipdrop = klipdropRepository,
                mutualFriends = uiState.storyMutualFriends,
                onLoadMutualFriends = { storyRepository.refreshMutualFriends() },
                onSearchMusic = { q -> storyRepository.searchMusic(q) },
                onShare = onSubmitStory,
                onFeedback = onShowTransientMessage,
                onClose = onCloseStoryCreator
            )
        }

        val viewerIndex = uiState.activeStoryViewerIndex
        val viewerSnapshot = uiState.activeStoryViewerSnapshot
        if (viewerIndex != null && viewerSnapshot.isNotEmpty() && storyRepository != null) {
            com.telefam.forrum.ui.stories.StoryViewerScreen(
                storyGroups = viewerSnapshot,
                initialGroupIndex = viewerIndex,
                ownerAvatarUrl = uiState.ownerAvatarUrl,
                mutualFriends = uiState.storyMutualFriends,
                decodeOverlays = storyRepository::decodeOverlays,
                onMarkViewed = { itemId -> storyRepository.markViewed(itemId) },
                onToggleLike = { itemId -> storyRepository.toggleLike(itemId).map { it.liked } },
                onListViewers = storyRepository::listViewers,
                onListLikers = storyRepository::listLikers,
                onReplyToInbox = onReplyToStoryInInbox,
                onUpdatePrivacy = storyRepository::updatePrivacy,
                onDeleteStory = storyRepository::deleteStory,
                onMuteUser = { uid -> storyRepository.muteUser(uid, muted = true) },
                onBlockUser = onBlockStoryUser,
                onReportItem = { itemId, reason -> storyRepository.reportItem(itemId, reason, "") },
                onSubmitAppeal = storyRepository::submitAppeal,
                onFeedback = onShowTransientMessage,
                onClose = onCloseStoryViewer
            )
        }

        moderationModalGroup?.let { flaggedGroup ->
            if (storyRepository != null) {
                com.telefam.forrum.ui.stories.StoryModerationModal(
                    group = flaggedGroup,
                    onSubmitAppeal = storyRepository::submitAppeal,
                    onDeleteStory = storyRepository::deleteStory,
                    onFeedback = onShowTransientMessage,
                    onDismiss = { moderationModalGroup = null }
                )
            }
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
    chatsUnreadCount: Int,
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
                badgeCount = chatsUnreadCount,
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
    modifier: Modifier = Modifier,
    badgeCount: Int = 0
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
        Box {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) activeColor else inactiveColor,
                modifier = Modifier.size(24.dp)
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 7.dp, y = (-4).dp)
                        .heightIn(min = 16.dp)
                        .clip(RoundedCornerShape(50))
                        .background(TelefamRed)
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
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
