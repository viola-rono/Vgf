import SwiftUI

enum MainTab: String, CaseIterable, Identifiable {
    case home, reels, post, chats, profile
    var id: String { rawValue }

    var title: String {
        switch self {
        case .home: return "Home"
        case .reels: return "Reels"
        case .post: return "Post"
        case .chats: return "Chats"
        case .profile: return "Profile"
        }
    }

    var systemIcon: String {
        switch self {
        case .home: return "house"
        case .reels: return "film"
        case .post: return "plus"
        case .chats: return "ellipsis.message"
        case .profile: return "person"
        }
    }
}

enum HeaderDestination: String, Identifiable {
    case search, notifications, contacts
    var id: String { rawValue }

    var title: String {
        switch self {
        case .search: return "Search"
        case .notifications: return "Notifications"
        case .contacts: return "Contacts"
        }
    }

    var systemIcon: String {
        switch self {
        case .search: return "magnifyingglass"
        case .notifications: return "bell"
        case .contacts: return "person.2"
        }
    }
}

struct MainHomeView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient
    let ownerUserId: String

    let profileAvatar: UIImage?
    let isOnline: Bool
    let initialTab: MainTab
    let onEditProfile: () -> Void
    let onAvatarUpdated: (UIImage) -> Void
    let onSignOut: () -> Void

    @State private var selectedTab: MainTab
    @State private var headerDestination: HeaderDestination?
    @State private var contactsInitialTab: ContactsTabOption = .all
    @State private var profileStack: [UserProfileRoute] = []
    @State private var ownerSocialListKind: SocialListKind?
    @StateObject private var chatsStore = ChatsStore()
    @StateObject private var storiesStore = StoriesStore()
    @StateObject private var postUploadService: PostUploadServiceIOS
    @StateObject private var reelsStore: ReelsStoreIOS
    @ObservedObject private var pushManager = TelefamPushManager.shared
    @State private var showReelsSearch = false
    @State private var anchoredReelPostId: String? = nil
    @State private var activeChat: ChatConversationItem?
    @State private var showStoryCreator = false
    @State private var activeStoryGroupIndex: Int?
    @State private var activeStoryViewerSnapshot: [StoryGroupDTO] = []
    @State private var moderationModalGroup: StoryGroupDTO?

    init(
        authClient: TelefamAuthClient,
        ownerUserId: String,
        profileAvatar: UIImage?,
        isOnline: Bool,
        initialTab: MainTab = .home,
        onEditProfile: @escaping () -> Void = {},
        onAvatarUpdated: @escaping (UIImage) -> Void = { _ in },
        onSignOut: @escaping () -> Void = {}
    ) {
        self.authClient = authClient
        self.ownerUserId = ownerUserId
        self.profileAvatar = profileAvatar
        self.isOnline = isOnline
        self.initialTab = initialTab
        self.onEditProfile = onEditProfile
        self.onAvatarUpdated = onAvatarUpdated
        self.onSignOut = onSignOut
        _selectedTab = State(initialValue: initialTab)
        _postUploadService = StateObject(wrappedValue: PostUploadServiceIOS(authClient: authClient))
        _reelsStore = StateObject(wrappedValue: ReelsStoreIOS(authClient: authClient))
    }

    private var screenBg: Color {
        scheme == .dark ? Color.telefamDarkBg : Color.white
    }

    private var barBg: Color {
        scheme == .dark ? Color(red: 0.04, green: 0.04, blue: 0.05) : Color(red: 0.985, green: 0.985, blue: 0.992)
    }

    private var dividerColor: Color {
        scheme == .dark ? Color.white.opacity(0.08) : Color.black.opacity(0.07)
    }

    private var circleFill: Color {
        scheme == .dark ? Color(red: 0.07, green: 0.07, blue: 0.09) : Color(red: 0.95, green: 0.95, blue: 0.965)
    }

    private var circleBorder: Color {
        scheme == .dark ? Color.white.opacity(0.14) : Color.black.opacity(0.09)
    }

    private var inactiveColor: Color {
        scheme == .dark ? Color(white: 0.72) : Color(white: 0.36)
    }

    var body: some View {
        ZStack {
            screenBg.ignoresSafeArea()

            VStack(spacing: 0) {
                let isFullBleedProfile = (selectedTab == .profile && headerDestination == nil)
                let isFullBleedChats = (selectedTab == .chats && headerDestination == nil)
                let isFullBleedPost = (selectedTab == .post && headerDestination == nil)
                let isFullBleedReels = (selectedTab == .reels && headerDestination == nil)

                if !isFullBleedProfile && !isFullBleedChats && !isFullBleedPost && !isFullBleedReels {
                    // Header bar matching uploaded screenshot (no fake notification counts)
                    if let headerDest = headerDestination {
                        HStack(spacing: 6) {
                            Button {
                                withAnimation(.easeInOut(duration: 0.2)) { headerDestination = nil }
                            } label: {
                                Image(systemName: "chevron.left")
                                    .font(.system(size: 20, weight: .semibold))
                                    .foregroundColor(.primary)
                                    .frame(minWidth: 48, minHeight: 48)
                            }
                            .accessibilityLabel("Back")

                            Text(headerDest.title)
                                .font(.inter(21, weight: .bold))
                                .foregroundColor(.primary)
                            Spacer()
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                    } else {
                        HStack {
                            HStack(spacing: 10) {
                                TelefamLogoBadge(size: 38)
                                TelefamWordmark(size: 24)
                            }
                            Spacer()
                            HStack(spacing: 8) {
                                HeaderIconCircle(
                                    systemName: "magnifyingglass",
                                    accessibilityLabel: "Search",
                                    fill: circleFill,
                                    border: circleBorder
                                ) {
                                    withAnimation(.easeInOut(duration: 0.2)) { headerDestination = .search }
                                }
                                HeaderIconCircle(
                                    systemName: "bell",
                                    accessibilityLabel: "Notifications",
                                    fill: circleFill,
                                    border: circleBorder
                                ) {
                                    withAnimation(.easeInOut(duration: 0.2)) { headerDestination = .notifications }
                                }
                                HeaderIconCircle(
                                    systemName: "person.2",
                                    accessibilityLabel: "Contacts",
                                    fill: circleFill,
                                    border: circleBorder
                                ) {
                                    contactsInitialTab = .all
                                    withAnimation(.easeInOut(duration: 0.2)) { headerDestination = .contacts }
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                    }

                    Rectangle().fill(dividerColor).frame(height: 1)
                }

                if !isOnline && !isFullBleedProfile && !isFullBleedPost && !isFullBleedReels {
                    Label("Offline mode — staying signed in until connection returns.", systemImage: "wifi.slash")
                        .font(.inter(12, weight: .medium))
                        .foregroundColor(.primary)
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(Color.secondary.opacity(0.14))
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .padding(.horizontal, 16)
                        .padding(.top, 10)
                }

                if headerDestination == .contacts {
                    ContactsView(
                        authClient: authClient,
                        ownerUserId: ownerUserId,
                        initialTab: contactsInitialTab,
                        onUserTap: { user in
                            openUserProfile(
                                UserProfileRoute(
                                    userId: user.userId,
                                    username: user.username,
                                    seedDisplayName: user.effectiveDisplayName
                                )
                            )
                        }
                    )
                    .id(contactsInitialTab)
                } else if isFullBleedProfile {
                    ZStack(alignment: .bottom) {
                        OwnerProfileView(
                            authClient: authClient,
                            ownerUserId: ownerUserId,
                            fallbackAvatar: profileAvatar,
                            onEditProfile: onEditProfile,
                            onOpenFollowers: {
                                ownerSocialListKind = .followers
                            },
                            onOpenFollowing: {
                                ownerSocialListKind = .following
                            },
                            onAvatarUpdated: onAvatarUpdated,
                            onOpenReelVideo: { postId in anchoredReelPostId = postId }
                        )
                        if !isOnline {
                            Label("Offline mode — staying signed in until connection returns.", systemImage: "wifi.slash")
                                .font(.inter(12, weight: .medium))
                                .foregroundColor(.white)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(Color.black.opacity(0.75))
                                .clipShape(Capsule())
                                .padding(.bottom, 10)
                        }
                    }
                } else if isFullBleedChats {
                    ChatsView(
                        store: chatsStore,
                        onOpenConversation: { convo in
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.88)) {
                                activeChat = convo
                            }
                        },
                        onSignOut: {
                            activeChat = nil
                            profileStack.removeAll()
                            chatsStore.wipeForLogout()
                            storiesStore.wipeForLogout()
                            onSignOut()
                        }
                    )
                } else if isFullBleedPost {
                    let cachedProfile = authClient.ownerProfileStore.readProfile(ownerUserId: ownerUserId)
                    CreatePostViewIOS(
                        displayName: cachedProfile?.displayName ?? "Telefam",
                        avatar: profileAvatar,
                        isVerified: cachedProfile?.isVerified ?? false,
                        uploadService: postUploadService,
                        onClose: {
                            withAnimation(.easeInOut(duration: 0.2)) {
                                selectedTab = .home
                                headerDestination = nil
                            }
                        }
                    )
                } else if isFullBleedReels {
                    ReelsViewIOS(
                        ownerUserId: ownerUserId,
                        store: reelsStore,
                        onOpenSearch: { showReelsSearch = true },
                        onOpenCreatorProfile: { uid, name, uname in
                            openUserProfile(UserProfileRoute(userId: uid, username: uname, seedDisplayName: name))
                        },
                        onOpenCreatorStory: { uid in
                            let ranked = storiesStore.rankedHomeStories
                            if let idx = ranked.firstIndex(where: { $0.ownerId == uid }) {
                                activeStoryViewerSnapshot = ranked
                                activeStoryGroupIndex = idx
                            }
                        }
                    )
                } else if selectedTab == .home && headerDestination == nil {
                    ScrollView {
                        VStack(spacing: 0) {
                            StoryCardsRailView(
                                store: storiesStore,
                                ownerAvatar: profileAvatar,
                                onCreateStory: { showStoryCreator = true },
                                onOpenStory: { group in
                                    let ranked = storiesStore.rankedHomeStories
                                    if let idx = ranked.firstIndex(where: { $0.storyId == group.storyId }) {
                                        activeStoryViewerSnapshot = ranked
                                        activeStoryGroupIndex = idx
                                    }
                                },
                                onOpenModerationModal: { flagged in
                                    moderationModalGroup = flagged
                                }
                            )
                            Rectangle().fill(dividerColor).frame(height: 1)
                            VStack(spacing: 12) {
                                ZStack {
                                    Circle()
                                        .fill(Color.telefamRed.opacity(scheme == .dark ? 0.12 : 0.08))
                                        .frame(width: 60, height: 60)
                                    Image(systemName: "house")
                                        .font(.system(size: 24, weight: .medium))
                                        .foregroundColor(.telefamRed)
                                }
                                Text("Home")
                                    .font(.inter(18, weight: .bold))
                                    .foregroundColor(.primary)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 64)
                        }
                    }
                    .refreshable {
                        await storiesStore.refreshFeed(authClient: authClient)
                    }
                } else {
                    // Clean Coming Soon state — zero fake posts, stories, or counts
                    Spacer()
                    let activeTitle = headerDestination?.title ?? selectedTab.title
                    let activeIcon = headerDestination?.systemIcon ?? selectedTab.systemIcon

                    VStack(spacing: 14) {
                        ZStack {
                            Circle()
                                .fill(Color.telefamRed.opacity(scheme == .dark ? 0.14 : 0.10))
                                .overlay(Circle().stroke(Color.telefamRed.opacity(0.28), lineWidth: 1))
                                .frame(width: 72, height: 72)
                            Image(systemName: activeIcon)
                                .font(.system(size: 28, weight: .medium))
                                .foregroundColor(.telefamRed)
                        }
                        Text(activeTitle)
                            .font(.inter(22, weight: .bold))
                            .foregroundColor(.primary)
                        Text("Coming Soon")
                            .font(.inter(15, weight: .medium))
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                }

                // Persistent 5-item bottom bar with elevated crimson + Post button
                if !isFullBleedPost {
                ZStack(alignment: .top) {
                    barBg.ignoresSafeArea(edges: .bottom)
                    Rectangle().fill(dividerColor).frame(height: 1)

                    HStack(spacing: 0) {
                        BottomBarItem(
                            title: "Home",
                            systemName: selectedTab == .home ? "house.fill" : "house",
                            selected: selectedTab == .home,
                            inactiveColor: inactiveColor
                        ) {
                            selectedTab = .home
                            headerDestination = nil
                        }

                        BottomBarItem(
                            title: "Reels",
                            systemName: "film",
                            selected: selectedTab == .reels,
                            inactiveColor: inactiveColor
                        ) {
                            selectedTab = .reels
                            headerDestination = nil
                        }

                        Button {
                            selectedTab = .post
                            headerDestination = nil
                        } label: {
                            VStack(spacing: 2) {
                                ZStack {
                                    Circle()
                                        .fill(
                                            LinearGradient(
                                                colors: [.telefamRedBright, .telefamRed, .telefamRedDeep],
                                                startPoint: .top,
                                                endPoint: .bottom
                                            )
                                        )
                                        .frame(width: 50, height: 50)
                                        .overlay(Circle().stroke(barBg, lineWidth: 2))
                                        .shadow(color: .telefamRed.opacity(0.45), radius: 8, y: 4)
                                    Image(systemName: "plus")
                                        .font(.system(size: 24, weight: .bold))
                                        .foregroundColor(.white)
                                }
                                .offset(y: -12)

                                Text("Post")
                                    .font(.inter(11, weight: selectedTab == .post ? .bold : .medium))
                                    .foregroundColor(selectedTab == .post ? .telefamRed : inactiveColor)
                                    .offset(y: -8)
                            }
                            .frame(maxWidth: .infinity, minHeight: 56)
                        }
                        .accessibilityLabel("Create post")

                        ZStack(alignment: .topTrailing) {
                            BottomBarItem(
                                title: "Chats",
                                systemName: "ellipsis.message",
                                selected: selectedTab == .chats,
                                inactiveColor: inactiveColor
                            ) {
                                selectedTab = .chats
                                headerDestination = nil
                                chatsStore.clearTabBadgeOnly()
                            }
                            if chatsStore.visibleTabBadge > 0 {
                                Text("\(min(chatsStore.visibleTabBadge, 99))")
                                    .font(.inter(10, weight: .bold))
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 5)
                                    .frame(minWidth: 16, minHeight: 16)
                                    .background(Color.telefamRed)
                                    .clipShape(Capsule())
                                    .offset(x: -14, y: 2)
                            }
                        }

                        Button {
                            selectedTab = .profile
                            headerDestination = nil
                        } label: {
                            VStack(spacing: 4) {
                                ZStack {
                                    if let profileAvatar {
                                        Image(uiImage: profileAvatar)
                                            .resizable()
                                            .scaledToFill()
                                            .frame(width: 28, height: 28)
                                            .clipShape(Circle())
                                    } else {
                                        Image(systemName: "person")
                                            .font(.system(size: 16, weight: .medium))
                                            .foregroundColor(selectedTab == .profile ? .telefamRed : inactiveColor)
                                            .frame(width: 28, height: 28)
                                    }
                                }
                                .overlay(
                                    Circle().stroke(
                                        selectedTab == .profile ? Color.telefamRed : inactiveColor.opacity(0.55),
                                        lineWidth: selectedTab == .profile ? 2 : 1.2
                                    )
                                )
                                Text("Profile")
                                    .font(.inter(11, weight: selectedTab == .profile ? .bold : .medium))
                                    .foregroundColor(selectedTab == .profile ? .telefamRed : inactiveColor)
                            }
                            .frame(maxWidth: .infinity, minHeight: 56)
                        }
                        .accessibilityLabel("Profile")
                    }
                    .padding(.horizontal, 6)
                    .padding(.top, 6)
                    .padding(.bottom, 4)
                }
                .frame(height: 66)
                }
            }

            if let topRoute = profileStack.last {
                UserProfileView(
                    authClient: authClient,
                    ownerUserId: ownerUserId,
                    route: topRoute,
                    onBack: { popUserProfile() },
                    onOpenProfile: { nextRoute in openUserProfile(nextRoute) },
                    onOpenReelVideo: { postId in anchoredReelPostId = postId }
                )
                .id(topRoute.id)
                .transition(.move(edge: .trailing))
                .gesture(
                    DragGesture(minimumDistance: 24)
                        .onEnded { value in
                            if value.startLocation.x < 36 && value.translation.width > 90 && abs(value.translation.height) < 80 {
                                popUserProfile()
                            }
                        }
                )
                .zIndex(10)
            }

            if let chat = activeChat {
                ChatRoomView(
                    store: chatsStore,
                    conversation: chat,
                    onBack: {
                        withAnimation(.spring(response: 0.32, dampingFraction: 0.9)) {
                            activeChat = nil
                        }
                    },
                    onOpenPeerProfile: {
                        openUserProfile(
                            UserProfileRoute(
                                userId: chat.peerUserId,
                                username: chat.peerUsername,
                                seedDisplayName: chat.effectiveDisplayName
                            )
                        )
                    },
                    onOpenForwardedProfile: { userId, displayName, _ in
                        openUserProfile(
                            UserProfileRoute(
                                userId: userId,
                                username: "",
                                seedDisplayName: displayName
                            )
                        )
                    }
                )
                .transition(.move(edge: .trailing))
                .zIndex(9)
            }
        }
        .sheet(item: $ownerSocialListKind) { kind in
            SocialListSheetView(
                authClient: authClient,
                ownerUserId: ownerUserId,
                targetUserId: ownerUserId,
                targetDisplayName: authClient.ownerProfileStore.readProfile(ownerUserId: ownerUserId)?.displayName ?? "Profile",
                initialKind: kind,
                onSelectUser: { user in
                    ownerSocialListKind = nil
                    openUserProfile(
                        UserProfileRoute(
                            userId: user.userId,
                            username: user.username,
                            seedDisplayName: user.effectiveDisplayName
                        )
                    )
                }
            )
        }
        .fullScreenCover(isPresented: $showStoryCreator) {
            StoryCreatorView(
                authClient: authClient,
                store: storiesStore,
                onClose: { showStoryCreator = false }
            )
        }
        .fullScreenCover(
            isPresented: Binding(
                get: { activeStoryGroupIndex != nil && !activeStoryViewerSnapshot.isEmpty },
                set: { if !$0 { activeStoryGroupIndex = nil; activeStoryViewerSnapshot = [] } }
            )
        ) {
            if let idx = activeStoryGroupIndex, !activeStoryViewerSnapshot.isEmpty {
                StoryViewerView(
                    authClient: authClient,
                    store: storiesStore,
                    storyGroups: activeStoryViewerSnapshot,
                    groupIndex: idx,
                    ownerUserId: ownerUserId,
                    ownerAvatar: profileAvatar,
                    onReplyToInbox: { group, _, replyText in
                        Task {
                            if let convId = await chatsStore.ensureConversation(peerUserId: group.ownerId) {
                                let name = group.ownerDisplayName.isEmpty ? group.ownerUsername : group.ownerDisplayName
                                await chatsStore.sendText(
                                    conversationId: convId,
                                    peerUserId: group.ownerId,
                                    text: replyText,
                                    replySnippet: "Story • \(name)"
                                )
                            }
                        }
                    },
                    onClose: {
                        activeStoryGroupIndex = nil
                        activeStoryViewerSnapshot = []
                    }
                )
            }
        }
        .sheet(item: $moderationModalGroup) { flagged in
            StoryModerationSheetView(
                group: flagged,
                onSubmitAppeal: { storyId, note in
                    await storiesStore.submitAppeal(authClient: authClient, storyId: storyId, note: note)
                },
                onDeleteStory: { storyId in
                    await storiesStore.deleteStory(authClient: authClient, storyId: storyId)
                }
            )
        }
        .fullScreenCover(isPresented: $showReelsSearch) {
            ReelsSearchViewIOS(
                store: reelsStore,
                onClose: { showReelsSearch = false },
                onSelectReel: { postId in
                    showReelsSearch = false
                    anchoredReelPostId = postId
                }
            )
        }
        .fullScreenCover(
            isPresented: Binding(
                get: { anchoredReelPostId != nil },
                set: { if !$0 { anchoredReelPostId = nil } }
            )
        ) {
            if let pid = anchoredReelPostId {
                ReelsViewIOS(
                    ownerUserId: ownerUserId,
                    store: reelsStore,
                    startPostId: pid,
                    onOpenSearch: {
                        anchoredReelPostId = nil
                        showReelsSearch = true
                    },
                    onOpenCreatorProfile: { uid, name, uname in
                        anchoredReelPostId = nil
                        openUserProfile(UserProfileRoute(userId: uid, username: uname, seedDisplayName: name))
                    },
                    onOpenCreatorStory: { uid in
                        anchoredReelPostId = nil
                        let ranked = storiesStore.rankedHomeStories
                        if let idx = ranked.firstIndex(where: { $0.ownerId == uid }) {
                            activeStoryViewerSnapshot = ranked
                            activeStoryGroupIndex = idx
                        }
                    },
                    onBack: { anchoredReelPostId = nil }
                )
            }
        }
        .task {
            authClient.startRealtimeStream()
            chatsStore.attach(authClient: authClient, ownerUserId: ownerUserId)
            pushManager.attach(authClient: authClient, chatsStore: chatsStore, ownerUserId: ownerUserId)
            pushManager.requestAuthorizationAfterSignIn(ownerUserId: ownerUserId)
            await storiesStore.refreshFeed(authClient: authClient)
        }
        .onChange(of: pushManager.pendingConversationDeepLink) { convId in
            guard let convId, !convId.isEmpty else { return }
            pushManager.pendingConversationDeepLink = nil
            selectedTab = .chats
            headerDestination = nil
            if let existing = chatsStore.conversations.first(where: { $0.conversationId == convId }) {
                withAnimation(.spring(response: 0.34, dampingFraction: 0.88)) {
                    activeChat = existing
                }
            } else {
                Task {
                    await chatsStore.refreshConversations()
                    if let loaded = chatsStore.conversations.first(where: { $0.conversationId == convId }) {
                        withAnimation(.spring(response: 0.34, dampingFraction: 0.88)) {
                            activeChat = loaded
                        }
                    }
                }
            }
        }
        .onDisappear {
            authClient.stopRealtimeStream()
            chatsStore.detachAndWipe()
        }
    }

    private func openUserProfile(_ route: UserProfileRoute) {
        if let targetId = route.userId, targetId == ownerUserId {
            withAnimation(.easeInOut(duration: 0.2)) {
                profileStack.removeAll()
                headerDestination = nil
                selectedTab = .profile
            }
            return
        }
        if let top = profileStack.last {
            if let a = top.userId, let b = route.userId, a == b { return }
            if let a = top.username?.lowercased(), let b = route.username?.lowercased(), !a.isEmpty, a == b { return }
        }
        withAnimation(.spring(response: 0.34, dampingFraction: 0.88)) {
            profileStack.append(route)
        }
    }

    private func popUserProfile() {
        guard !profileStack.isEmpty else { return }
        withAnimation(.spring(response: 0.32, dampingFraction: 0.9)) {
            _ = profileStack.popLast()
        }
    }
}

private struct HeaderIconCircle: View {
    let systemName: String
    let accessibilityLabel: String
    let fill: Color
    let border: Color
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                Circle()
                    .fill(fill)
                    .overlay(Circle().stroke(border, lineWidth: 1))
                    .frame(width: 42, height: 42)
                Image(systemName: systemName)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundColor(.primary)
            }
            .frame(minWidth: 48, minHeight: 48)
        }
        .accessibilityLabel(accessibilityLabel)
    }
}

private struct BottomBarItem: View {
    let title: String
    let systemName: String
    let selected: Bool
    let inactiveColor: Color
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: systemName)
                    .font(.system(size: 21, weight: .medium))
                    .foregroundColor(selected ? .telefamRed : inactiveColor)
                Text(title)
                    .font(.inter(11, weight: selected ? .bold : .medium))
                    .foregroundColor(selected ? .telefamRed : inactiveColor)
            }
            .frame(maxWidth: .infinity, minHeight: 56)
        }
        .accessibilityLabel(title)
    }
}
