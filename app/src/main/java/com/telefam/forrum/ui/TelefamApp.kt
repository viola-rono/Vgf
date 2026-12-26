package com.telefam.forrum.ui

import android.app.Activity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.telefam.forrum.ui.components.TelefamLogoBadge
import com.telefam.forrum.ui.screens.HomeScreen
import com.telefam.forrum.ui.screens.OtpVerifyScreen
import com.telefam.forrum.ui.screens.PhoneAuthScreen
import com.telefam.forrum.ui.screens.ProfileSetupScreen
import com.telefam.forrum.ui.screens.WelcomeScreen
import com.telefam.forrum.data.contacts.ContactsTab
import com.telefam.forrum.ui.theme.TelefamTheme
import com.telefam.forrum.ui.viewmodel.MainTab
import com.telefam.forrum.ui.viewmodel.TelefamDestination
import com.telefam.forrum.ui.viewmodel.TelefamViewModel

@Composable
fun TelefamApp(
    viewModel: TelefamViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    TelefamTheme(themeMode = uiState.themeMode) {
        val view = LocalView.current
        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val onCrimsonWave = uiState.destination == TelefamDestination.Home && (
                uiState.profileStack.isNotEmpty() || (
                    uiState.headerDestination == null && uiState.selectedTab == MainTab.PROFILE
                )
            )
            controller.isAppearanceLightStatusBars = if (onCrimsonWave) false else !isDark
            controller.isAppearanceLightNavigationBars = !isDark
        }

        if (!uiState.initialized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center
            ) {
                TelefamLogoBadge(size = 84.dp)
            }
            return@TelefamTheme
        }

        AnimatedContent(
            targetState = uiState.destination,
            transitionSpec = {
                (fadeIn() + slideInHorizontally { width -> width / 8 }) togetherWith
                    (fadeOut() + slideOutHorizontally { width -> -width / 8 })
            },
            label = "telefam_destination"
        ) { destination ->
            when (destination) {
                TelefamDestination.Welcome -> WelcomeScreen(
                    onFinished = viewModel::completeOnboarding
                )
                TelefamDestination.PhoneAuth -> PhoneAuthScreen(
                    uiState = uiState,
                    onOpenCountryPicker = viewModel::openCountryPicker,
                    onCloseCountryPicker = viewModel::closeCountryPicker,
                    onCountrySearchChanged = viewModel::onCountrySearchChanged,
                    onSelectCountry = viewModel::selectCountry,
                    onPhoneNumberChanged = viewModel::onPhoneNumberChanged,
                    onSendOtp = { viewModel.sendOtp(isResend = false) },
                    onContinueWithGoogle = { viewModel.continueWithGoogle(context) }
                )
                TelefamDestination.OtpVerify -> OtpVerifyScreen(
                    uiState = uiState,
                    onOtpChanged = viewModel::onOtpChanged,
                    onVerifyOtp = viewModel::verifyOtp,
                    onResendOtp = { viewModel.sendOtp(isResend = true) },
                    onChangePhoneNumber = viewModel::changePhoneNumber
                )
                TelefamDestination.ProfileSetup -> ProfileSetupScreen(
                    uiState = uiState,
                    onBack = viewModel::closeProfileSetup,
                    onSave = viewModel::saveProfile,
                    onPhotoPicked = viewModel::onProfilePhotoPicked,
                    onCancelCrop = viewModel::cancelProfileCrop,
                    onApplyCrop = viewModel::applyProfileCrop,
                    onNameChanged = viewModel::onProfileNameChanged,
                    onUsernameChanged = viewModel::onProfileUsernameChanged,
                    onDobSelected = viewModel::onProfileDobSelected,
                    onGenderSelected = viewModel::onProfileGenderSelected,
                    onBioChanged = viewModel::onProfileBioChanged
                )
                TelefamDestination.Home -> HomeScreen(
                    uiState = uiState,
                    onSelectTab = viewModel::selectTab,
                    onOpenHeaderDestination = viewModel::openHeaderDestination,
                    onCloseHeaderDestination = viewModel::closeHeaderDestination,
                    onSelectContactsTab = viewModel::selectContactsTab,
                    onContactsSearchChanged = viewModel::onContactsSearchChanged,
                    onSelectContactsSort = viewModel::selectContactsSort,
                    onRefreshContacts = { viewModel.refreshContacts(isPullToRefresh = true) },
                    onLoadMoreContacts = viewModel::loadMoreContacts,
                    onToggleFollowUser = viewModel::toggleFollowUser,
                    onRefreshOwnerProfile = { viewModel.refreshOwnerProfile(isPullToRefresh = true) },
                    onOpenEditProfile = viewModel::openProfileSetup,
                    onOpenFollowersList = { viewModel.openFollowersOrFollowing(ContactsTab.FOLLOWERS) },
                    onOpenFollowingList = { viewModel.openFollowersOrFollowing(ContactsTab.FOLLOWING) },
                    onSelectOwnerContentTab = viewModel::selectOwnerContentTab,
                    onOwnerAvatarPicked = viewModel::onProfilePhotoPicked,
                    onCancelAvatarCrop = viewModel::cancelProfileCrop,
                    onApplyAvatarCrop = viewModel::applyProfileCrop,
                    onOwnerBackgroundPicked = viewModel::onBackgroundPhotoPicked,
                    onCancelBackgroundCrop = viewModel::cancelBackgroundCrop,
                    onApplyBackgroundCrop = viewModel::applyBackgroundCrop,
                    onDeleteBackground = viewModel::deleteBackgroundPhoto,
                    onMoveBackground = viewModel::moveBackgroundPhoto,
                    onOpenUserProfile = viewModel::openUserProfile,
                    onNavigateBackUserProfile = viewModel::navigateBackFromUserProfile,
                    onRefreshVisitedProfile = viewModel::refreshActiveVisitedProfile,
                    onToggleFollowVisited = viewModel::toggleFollowVisitedProfile,
                    onOpenSocialList = { type ->
                        val visited = uiState.activeVisitedProfile
                        if (visited != null) {
                            viewModel.openSocialListSheet(
                                targetUserId = visited.userId,
                                targetDisplayName = visited.effectiveDisplayName,
                                type = type,
                                isOwnerProfile = false
                            )
                        }
                    },
                    onShowTransientMessage = viewModel::showTransientMessage,
                    onSaveVisitedNickname = viewModel::saveVisitedNickname,
                    onClearVisitedNickname = viewModel::clearVisitedNickname,
                    onSetVisitedBlocked = viewModel::setVisitedUserBlocked,
                    onSelectSocialListTab = viewModel::selectSocialListTab,
                    onRefreshSocialList = viewModel::refreshSocialListSheet,
                    onLoadMoreSocialList = viewModel::loadMoreSocialListSheet,
                    onToggleFollowInSocialList = viewModel::toggleFollowInSocialList,
                    onDismissSocialList = viewModel::closeSocialListSheet,
                    onOpenReportDialog = viewModel::openReportDialog,
                    onSelectReportReason = viewModel::selectReportReason,
                    onReportImpersonatedChanged = viewModel::onReportImpersonatedUsernameChanged,
                    onVerifyReportImpersonated = viewModel::verifyReportImpersonatedUsername,
                    onReportDetailsChanged = viewModel::onReportDetailsChanged,
                    onAdvanceReportStep = viewModel::advanceReportStep,
                    onBackReportStep = viewModel::backReportStep,
                    onSubmitReport = viewModel::submitReport,
                    onDismissReport = viewModel::closeReportDialog,
                    klipdropRepository = viewModel.chatRepository.klipdrop,
                    voiceController = viewModel.chatRepository.voiceController,
                    onRefreshChats = { viewModel.refreshChats(isPullToRefresh = true) },
                    onOpenConversation = viewModel::openConversation,
                    onCloseChatRoom = viewModel::closeChatRoom,
                    onOpenChatFromProfile = viewModel::openChatFromVisitedProfile,
                    onOpenChatPeerProfile = viewModel::openActiveChatPeerProfile,
                    onSendChatText = viewModel::sendChatText,
                    onSendChatKlipdrop = viewModel::sendChatKlipdrop,
                    onSendChatVoice = viewModel::sendChatVoice,
                    onChatTypingChanged = viewModel::sendChatTyping,
                    onLoadOlderChatMessages = viewModel::loadOlderChatMessages,
                    onToggleChatMuted = viewModel::toggleChatMuted,
                    onSetChatDisappearingTtl = viewModel::setChatDisappearingTtl,
                    onToggleChatBlock = viewModel::toggleChatPeerBlock,
                    onOpenChatReport = viewModel::openReportForActiveChat,
                    onFetchChatSafetyNumber = viewModel::fetchActiveChatSafetyNumber,
                    onConsumeViewOnce = viewModel::consumeViewOnce,
                    onRetryChatMessage = viewModel::retryChatMessage,
                    onReactChatMessage = viewModel::reactToChatMessage,
                    onEditChatMessage = viewModel::editChatMessage,
                    onPinChatMessage = viewModel::pinChatMessage,
                    onUnpinChatMessage = viewModel::unpinChatMessage,
                    onReplacePinnedChatMessage = viewModel::replacePinnedChatMessage,
                    onDeleteChatMessageForMe = viewModel::deleteChatMessageForMe,
                    onUnsendChatMessageForEveryone = viewModel::unsendChatMessageForEveryone,
                    onForwardChatMessage = viewModel::forwardChatMessage,
                    onOpenForwardedSenderProfile = viewModel::openForwardedSenderProfile,
                    onSetShowChatsSettings = viewModel::setShowChatsSettings,
                    onSetShowChatPrivacy = viewModel::setShowChatPrivacyScreen,
                    onSetShowMessageRequests = viewModel::setShowMessageRequestsScreen,
                    onUpdateChatPrivacy = viewModel::updateChatPrivacySettings,
                    onRefreshMessageRequests = { viewModel.refreshMessageRequests(isPullToRefresh = true) },
                    onAcceptMessageRequest = viewModel::acceptMessageRequest,
                    onDeleteMessageRequest = viewModel::deleteMessageRequest,
                    onBlockMessageRequest = viewModel::blockMessageRequest,
                    onOpenMessageRequestProfile = viewModel::openMessageRequestPeerProfile,
                    onSetShowPinBackupDialog = viewModel::setShowPinBackupDialog,
                    onSetShowLinkedDevicesSheet = viewModel::setShowLinkedDevicesSheet,
                    onSaveBackupPin = viewModel::saveBackupPin,
                    onRestoreBackupPin = viewModel::restoreBackupPin,
                    onResetBackupPin = viewModel::resetBackupPin,
                    onDismissPinRestorePrompt = viewModel::dismissPinRestorePrompt,
                    onCreateLinkSession = { viewModel.chatRepository.createLinkSession() },
                    onPollLinkSession = { token, kp ->
                        val ownerId = uiState.session?.userId.orEmpty()
                        viewModel.chatRepository.pollLinkSession(ownerId, token, kp)
                    },
                    onApproveScannedQr = { raw ->
                        val ownerId = uiState.session?.userId.orEmpty()
                        viewModel.chatRepository.approveScannedQr(ownerId, raw)
                    },
                    onSelectThemeMode = viewModel::setThemeMode,
                    onSelectChatTheme = viewModel::setChatTheme,
                    onUpdateNotificationPreferences = viewModel::updateNotificationPreferences,
                    onNotificationPermissionResult = viewModel::onNotificationPermissionResult,
                    onSignOut = viewModel::signOut,
                    onOpenStoryCreator = viewModel::openStoryCreator,
                    onCloseStoryCreator = viewModel::closeStoryCreator,
                    onOpenStoryViewer = viewModel::openStoryViewer,
                    onCloseStoryViewer = viewModel::closeStoryViewer,
                    onRefreshStories = viewModel::refreshStories,
                    storyRepository = viewModel.storyRepository,
                    onSubmitStory = viewModel::submitStory,
                    onReplyToStoryInInbox = viewModel::replyToStoryInInbox,
                    onBlockStoryUser = viewModel::blockStoryUser,
                    postApi = viewModel.postApi,
                    onResolvePostDuplicate = viewModel::resolvePostDuplicate,
                    reelsApi = viewModel.reelsApi,
                    reelsRealtimeClient = viewModel.reelsRealtimeClient,
                    commentsApi = viewModel.commentsApi
                )
            }
        }
    }
}
