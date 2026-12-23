import SwiftUI
import UIKit

struct UserProfileView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient
    let ownerUserId: String
    let route: UserProfileRoute
    let onBack: () -> Void
    let onOpenProfile: (UserProfileRoute) -> Void

    @State private var profile: PublicProfileDTO?
    @State private var backgroundImages: [UIImage] = []
    @State private var isLoading: Bool = false
    @State private var isOffline: Bool = false
    @State private var errorMessage: String?
    @State private var isFollowPending: Bool = false

    @State private var activeTab: ProfileContentTab = .posts
    @State private var bioExpanded: Bool = false
    @State private var showOverflowMenu: Bool = false
    @State private var showNicknameSheet: Bool = false
    @State private var nicknameDraft: String = ""
    @State private var showBlockConfirm: Bool = false
    @State private var showReportSheet: Bool = false
    @State private var activeSocialList: SocialListKind?
    @State private var toastText: String?

    enum ProfileContentTab: String, CaseIterable, Identifiable {
        case posts = "Posts", reels = "Reels", repost = "Repost"
        var id: String { rawValue }
        var icon: String {
            switch self {
            case .posts: return "square.grid.2x2"
            case .reels: return "play.square"
            case .repost: return "arrow.2.squarepath"
            }
        }
    }

    private var surfaceBg: Color {
        scheme == .dark ? Color.telefamDarkBg : Color.white
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            surfaceBg.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(spacing: 0) {
                    heroHeader

                    if isLoading && profile == nil {
                        ProgressView()
                            .tint(.telefamRed)
                            .padding(.vertical, 80)
                    } else if profile?.isBlockedByTarget == true {
                        statusState(icon: "nosign", title: "Profile Unavailable", buttonTitle: "Go Back", action: onBack)
                    } else if isOffline && profile == nil {
                        statusState(icon: "wifi.slash", title: "No Internet", buttonTitle: "Retry") {
                            Task { await loadProfile() }
                        }
                    } else if let err = errorMessage, profile == nil {
                        statusState(icon: "exclamationmark.circle", title: err, buttonTitle: "Retry") {
                            Task { await loadProfile() }
                        }
                    } else if let p = profile {
                        profileBody(p)
                    }
                }
                .padding(.bottom, 36)
            }
            .refreshable {
                await loadProfile()
            }

            if let toast = toastText {
                Text(toast)
                    .font(.inter(13, weight: .semibold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.84))
                    .clipShape(Capsule())
                    .padding(.bottom, 28)
                    .transition(.opacity)
            }
        }
        .ignoresSafeArea(edges: .top)
        .task {
            if let uid = route.userId,
               let cached = authClient.visitedProfileCache.getProfile(ownerUserId: ownerUserId, targetUserId: uid) {
                profile = cached
            }
            await loadProfile()
        }
        .onChange(of: authClient.realtimeRevision) { _ in
            guard let event = authClient.lastRealtimeEvent else { return }
            handleRealtimeEvent(event)
        }
        .confirmationDialog("", isPresented: $showOverflowMenu, titleVisibility: .hidden) {
            if let link = profile?.profileLink {
                Button("Copy Profile Link") {
                    UIPasteboard.general.string = link
                    UINotificationFeedbackGenerator().notificationOccurred(.success)
                    showToast("Copied")
                }
            }
            Button((profile?.nickname?.isEmpty == false) ? "Edit Nickname" : "Give Nickname") {
                nicknameDraft = profile?.nickname ?? ""
                showNicknameSheet = true
            }
            Button(profile?.isBlockedByViewer == true ? "Unblock" : "Block", role: .destructive) {
                showBlockConfirm = true
            }
            Button("Report", role: .destructive) {
                showReportSheet = true
            }
            Button("Cancel", role: .cancel) {}
        }
        .alert("Nickname", isPresented: $showNicknameSheet) {
            TextField("Only visible to you", text: $nicknameDraft)
            if profile?.nickname?.isEmpty == false {
                Button("Remove", role: .destructive) {
                    Task { await saveNickname("") }
                }
            }
            Button("Save") {
                Task { await saveNickname(nicknameDraft) }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text(profile?.displayName ?? "")
        }
        .alert(
            profile?.isBlockedByViewer == true
                ? "Unblock \(profile?.effectiveDisplayName ?? "")?"
                : "Block \(profile?.effectiveDisplayName ?? "")?",
            isPresented: $showBlockConfirm
        ) {
            Button(profile?.isBlockedByViewer == true ? "Unblock" : "Block", role: .destructive) {
                Task { await toggleBlock() }
            }
            Button("Cancel", role: .cancel) {}
        }
        .sheet(item: $activeSocialList) { kind in
            if let p = profile {
                SocialListSheetView(
                    authClient: authClient,
                    ownerUserId: ownerUserId,
                    targetUserId: p.userId,
                    targetDisplayName: p.effectiveDisplayName,
                    initialKind: kind,
                    onSelectUser: { user in
                        activeSocialList = nil
                        onOpenProfile(UserProfileRoute(userId: user.userId, username: user.username, seedDisplayName: user.displayName))
                    }
                )
            }
        }
        .sheet(isPresented: $showReportSheet) {
            if let p = profile {
                ReportUserSheetView(
                    authClient: authClient,
                    targetUserId: p.userId,
                    targetUsername: p.username
                )
            }
        }
    }

    private var heroHeader: some View {
        ZStack(alignment: .top) {
            Group {
                if let p = profile, !p.isBlockedByViewer, !p.isBlockedByTarget, !backgroundImages.isEmpty {
                    ParticleCarouselBannerView(photos: backgroundImages)
                } else {
                    ScenicBackgroundView()
                }
            }
            .frame(height: 268)
            .clipped()
            .overlay(alignment: .bottom) {
                WaveCutoutShape()
                    .fill(surfaceBg)
                    .frame(height: 46)
            }

            HStack {
                Button(action: onBack) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundColor(.white)
                        .frame(width: 48, height: 48)
                        .background(Color.black.opacity(0.42))
                        .clipShape(Circle())
                }
                .accessibilityLabel("Back")

                Spacer()

                if let p = profile, !p.isBlockedByTarget {
                    Button {
                        showOverflowMenu = true
                    } label: {
                        Image(systemName: "ellipsis")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundColor(.white)
                            .rotationEffect(.degrees(90))
                            .frame(width: 48, height: 48)
                            .background(Color.black.opacity(0.42))
                            .clipShape(Circle())
                    }
                    .accessibilityLabel("More")
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 52)
        }
    }

    private func profileBody(_ p: PublicProfileDTO) -> some View {
        VStack(spacing: 0) {
            // Avatar + Name row overlapping wave cutout
            HStack(alignment: .bottom, spacing: 14) {
                ZStack {
                    Circle().fill(surfaceBg).frame(width: 120, height: 120)
                    Circle().fill(Color.telefamRed).frame(width: 112, height: 112)
                    if let raw = p.avatarUrl, OwnerProfileSecurity.isSafeSignedHTTPS(raw), let url = URL(string: raw) {
                        AsyncImage(url: url) { phase in
                            if case .success(let image) = phase {
                                image.resizable().scaledToFill()
                            } else {
                                Text(p.initialLetter).font(.inter(40, weight: .bold)).foregroundColor(.white)
                            }
                        }
                        .frame(width: 112, height: 112)
                        .clipShape(Circle())
                    } else {
                        Text(p.initialLetter).font(.inter(40, weight: .bold)).foregroundColor(.white)
                    }
                }

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 5) {
                        Text(p.effectiveDisplayName.isEmpty ? route.seedDisplayName : p.effectiveDisplayName)
                            .font(.inter(22, weight: .heavy))
                            .foregroundColor(.primary)
                            .lineLimit(1)
                        if p.isVerified {
                            Image(systemName: "checkmark.seal.fill")
                                .foregroundColor(Color(red: 0.11, green: 0.61, blue: 0.94))
                        }
                        if let nick = p.nickname, !nick.isEmpty {
                            Image(systemName: "tag")
                                .font(.system(size: 13))
                                .foregroundColor(.secondary)
                        }
                    }
                    if !p.username.isEmpty {
                        Text("@\(p.username)")
                            .font(.inter(14, weight: .medium))
                            .foregroundColor(.secondary)
                            .lineLimit(1)
                    }
                }
                .padding(.bottom, 10)
                Spacer()
            }
            .padding(.horizontal, 18)
            .offset(y: -52)

            if p.isBlockedByViewer {
                HStack {
                    Label("Blocked", systemImage: "nosign")
                        .font(.inter(16, weight: .bold))
                        .foregroundColor(.telefamRed)
                    Spacer()
                    Button("Unblock") {
                        showBlockConfirm = true
                    }
                    .font(.inter(14, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 18)
                    .frame(minHeight: 44)
                    .background(Color.telefamRed)
                    .clipShape(Capsule())
                }
                .padding(16)
                .background(Color.secondary.opacity(0.08))
                .clipShape(RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.telefamRed.opacity(0.35), lineWidth: 1))
                .padding(.horizontal, 18)
                .offset(y: -34)
            } else {
                VStack(spacing: 14) {
                    if !p.bio.isEmpty {
                        VStack(spacing: 4) {
                            Text(p.bio)
                                .font(.inter(14))
                                .multilineTextAlignment(.center)
                                .lineLimit(bioExpanded ? nil : 2)
                                .foregroundColor(.primary)
                                .onLongPressGesture {
                                    UIPasteboard.general.string = p.bio
                                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                                    showToast("Copied")
                                }
                            if p.bio.count > 85 {
                                Button(bioExpanded ? "Show less" : "Read more") {
                                    withAnimation(.spring(response: 0.3, dampingFraction: 0.85)) {
                                        bioExpanded.toggle()
                                    }
                                }
                                .font(.inter(12, weight: .bold))
                                .foregroundColor(.telefamRed)
                            }
                        }
                        .padding(.horizontal, 22)
                    }

                    // Stats row
                    HStack(spacing: 0) {
                        statButton(count: UserProfileSafetyValidator.formatCompactCount(p.followersCount), label: "Followers") {
                            activeSocialList = .followers
                        }
                        Divider().frame(height: 32)
                        statButton(count: UserProfileSafetyValidator.formatCompactCount(p.followingCount), label: "Following") {
                            activeSocialList = .following
                        }
                        Divider().frame(height: 32)
                        statButton(count: UserProfileSafetyValidator.formatCompactCount(p.subscribersCount), label: "Subscribers") {
                            activeSocialList = .subscribers
                        }
                    }
                    .padding(.horizontal, 16)

                    // Action pills
                    HStack(spacing: 8) {
                        followButton(p)
                        Button {
                            showToast("Coming Soon")
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: "ellipsis.message.fill").font(.system(size: 13))
                                Text("Message").font(.inter(13, weight: .semibold)).lineLimit(1)
                            }
                            .foregroundColor(.primary)
                            .frame(maxWidth: .infinity, minHeight: 46)
                            .background(surfaceBg)
                            .clipShape(Capsule())
                            .overlay(Capsule().stroke(Color.secondary.opacity(0.32), lineWidth: 1))
                        }

                        Button {
                            showToast("Coming Soon")
                        } label: {
                            HStack(spacing: 5) {
                                Image(systemName: "crown.fill").font(.system(size: 13))
                                Text("Subscribe").font(.inter(13, weight: .bold)).lineLimit(1)
                            }
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity, minHeight: 46)
                            .background(Color.telefamRed)
                            .clipShape(Capsule())
                        }
                    }
                    .padding(.horizontal, 16)

                    // Content tabs
                    HStack(spacing: 8) {
                        ForEach(ProfileContentTab.allCases) { tab in
                            let selected = activeTab == tab
                            VStack(spacing: 6) {
                                Button {
                                    activeTab = tab
                                } label: {
                                    HStack(spacing: 5) {
                                        Image(systemName: tab.icon).font(.system(size: 13))
                                        Text(tab.rawValue).font(.inter(13, weight: selected ? .bold : .medium))
                                    }
                                    .foregroundColor(selected ? .white : .primary)
                                    .frame(maxWidth: .infinity, minHeight: 46)
                                    .background(selected ? Color.telefamRed : surfaceBg)
                                    .clipShape(Capsule())
                                    .overlay(Capsule().stroke(selected ? Color.clear : Color.secondary.opacity(0.28), lineWidth: 1))
                                }
                                Capsule()
                                    .fill(selected ? Color.telefamRed : Color.clear)
                                    .frame(width: 64, height: 2.5)
                            }
                        }
                    }
                    .padding(.horizontal, 16)

                    // Coming Soon showcase
                    VStack(spacing: 12) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 16).fill(Color(red: 0.11, green: 0.13, blue: 0.19)).frame(width: 92, height: 68)
                            Image(systemName: "play.fill").font(.system(size: 26)).foregroundColor(.telefamRed)
                        }
                        .padding(.top, 16)
                        Text("Posts, Reels & Repost")
                            .font(.inter(20, weight: .heavy))
                        Text("Coming Soon")
                            .font(.inter(20, weight: .heavy))
                            .foregroundColor(.white)
                            .padding(.horizontal, 34)
                            .padding(.vertical, 10)
                            .background(Color.telefamRed)
                            .clipShape(Capsule())
                    }
                    .padding(.top, 8)
                }
                .offset(y: -38)
            }
        }
    }

    private func followButton(_ p: PublicProfileDTO) -> some View {
        let rel = p.relationshipStatus
        let title: String = {
            switch rel {
            case .none: return "Follow"
            case .followBack: return "Follow Back"
            case .following: return "Following"
            case .friends: return "Friends"
            }
        }()
        let bg: Color = {
            switch rel {
            case .friends: return Color(red: 0.09, green: 0.64, blue: 0.29)
            case .following: return Color.secondary.opacity(0.18)
            default: return Color.telefamRed
            }
        }()
        let fg: Color = rel == .following ? .primary : .white

        return Button {
            Task { await toggleFollow(p) }
        } label: {
            if isFollowPending {
                ProgressView().tint(fg)
                    .frame(maxWidth: .infinity, minHeight: 46)
                    .background(bg)
                    .clipShape(Capsule())
            } else {
                HStack(spacing: 5) {
                    Image(systemName: (rel == .following || rel == .friends) ? "person.badge.checkmark" : "person.badge.plus")
                        .font(.system(size: 13))
                    Text(title).font(.inter(13, weight: .bold)).lineLimit(1)
                }
                .foregroundColor(fg)
                .frame(maxWidth: .infinity, minHeight: 46)
                .background(bg)
                .clipShape(Capsule())
            }
        }
        .disabled(isFollowPending)
    }

    private func statButton(count: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 2) {
                Text(count).font(.inter(20, weight: .heavy)).foregroundColor(.primary)
                Text(label).font(.inter(12)).foregroundColor(.secondary)
            }
            .frame(maxWidth: .infinity, minHeight: 48)
        }
        .buttonStyle(.plain)
    }

    private func statusState(icon: String, title: String, buttonTitle: String, action: @escaping () -> Void) -> some View {
        VStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 40)).foregroundColor(.secondary)
            Text(title).font(.inter(20, weight: .bold))
            Button(buttonTitle, action: action)
                .font(.inter(14, weight: .bold))
                .foregroundColor(.white)
                .padding(.horizontal, 24)
                .frame(minHeight: 46)
                .background(Color.telefamRed)
                .clipShape(Capsule())
        }
        .padding(.vertical, 68)
    }

    private func showToast(_ text: String) {
        withAnimation { toastText = text }
        Task {
            try? await Task.sleep(nanoseconds: 2_000_000_000)
            await MainActor.run { withAnimation { toastText = nil } }
        }
    }

    private func loadProfile() async {
        isLoading = true
        let result = await authClient.fetchPublicUserProfile(ownerUserId: ownerUserId, route: route)
        isLoading = false
        switch result {
        case .success(let loaded):
            profile = loaded
            isOffline = false
            errorMessage = nil
            await loadBackgroundImages(loaded.backgroundPhotos)
        case .failure(.noInternet):
            isOffline = true
        case .failure:
            errorMessage = "Profile unavailable"
        }
    }

    private func handleRealtimeEvent(_ event: RealtimeSSEEvent) {
        let currentId = profile?.userId ?? route.userId
        guard let currentId else { return }
        switch event {
        case .countsUpdated(let userId, let followers, let following, let subscribers):
            if userId == currentId {
                profile?.followersCount = followers
                profile?.followingCount = following
                profile?.subscribersCount = subscribers
            }
        case .followChanged(let actorId, let targetId, let relationship):
            if targetId == currentId && actorId == ownerUserId {
                profile?.relationship = relationship
            } else if actorId == currentId || targetId == currentId {
                Task { await loadProfile() }
            }
        case .nicknameUpdated(let targetId, let nickname):
            if targetId == currentId {
                profile?.nickname = nickname
            }
        case .blockChanged(let blockerId, let targetId, let blocked):
            if blockerId == ownerUserId && targetId == currentId {
                profile?.isBlockedByViewer = blocked
                if blocked {
                    profile?.relationship = "none"
                    profile?.bio = ""
                    profile?.backgroundPhotos = []
                    backgroundImages = []
                } else {
                    Task { await loadProfile() }
                }
            } else if blockerId == currentId && targetId == ownerUserId {
                profile?.isBlockedByTarget = blocked
                if !blocked { Task { await loadProfile() } }
            }
        case .profileUpdated(let userId), .backgroundsUpdated(let userId):
            if userId == currentId {
                Task { await loadProfile() }
            }
        }
    }

    private func loadBackgroundImages(_ refs: [ProfileBackgroundDTO]) async {
        var decoded: [UIImage] = []
        for ref in refs.prefix(5) {
            guard let data = await authClient.downloadSignedImageData(from: ref.url, maxBytes: 4 * 1024 * 1024),
                  let img = UIImage(data: data) else { continue }
            decoded.append(img)
        }
        backgroundImages = decoded
    }

    private func toggleFollow(_ p: PublicProfileDTO) async {
        isFollowPending = true
        let contact = ContactItemDTO(
            userId: p.userId,
            displayName: p.displayName,
            username: p.username,
            avatarUrl: p.avatarUrl,
            avatarExpiresAtEpochSec: p.avatarExpiresAtEpochSec,
            relationship: p.relationship,
            isNearby: false,
            nickname: p.nickname
        )
        let res = await authClient.toggleFollow(ownerUserId: ownerUserId, target: contact)
        isFollowPending = false
        if case .success = res {
            await loadProfile()
        }
    }

    private func saveNickname(_ raw: String) async {
        guard let targetId = profile?.userId else { return }
        let res = await authClient.setNickname(ownerUserId: ownerUserId, targetUserId: targetId, rawNickname: raw)
        if case .success(let savedNick) = res {
            profile?.nickname = savedNick
            showToast(savedNick == nil ? "Nickname removed" : "Nickname saved")
        }
    }

    private func toggleBlock() async {
        guard let p = profile else { return }
        let shouldBlock = !p.isBlockedByViewer
        let res = await authClient.setUserBlocked(ownerUserId: ownerUserId, targetUserId: p.userId, block: shouldBlock)
        if case .success = res {
            profile?.isBlockedByViewer = shouldBlock
            if shouldBlock {
                profile?.relationship = "none"
                profile?.bio = ""
                profile?.backgroundPhotos = []
                backgroundImages = []
                showToast("Blocked")
            } else {
                showToast("Unblocked")
                await loadProfile()
            }
        }
    }
}

private struct WaveCutoutShape: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        let w = rect.width
        let h = rect.height
        path.move(to: CGPoint(x: 0, y: h * 0.42))
        path.addCurve(to: CGPoint(x: w * 0.62, y: h * 0.88),
                      control1: CGPoint(x: w * 0.22, y: 0),
                      control2: CGPoint(x: w * 0.36, y: h * 0.85))
        path.addCurve(to: CGPoint(x: w, y: h * 0.32),
                      control1: CGPoint(x: w * 0.82, y: h * 0.90),
                      control2: CGPoint(x: w * 0.94, y: h * 0.56))
        path.addLine(to: CGPoint(x: w, y: h))
        path.addLine(to: CGPoint(x: 0, y: h))
        path.closeSubpath()
        return path
    }
}

struct SocialListSheetView: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var authClient: TelefamAuthClient
    let ownerUserId: String
    let targetUserId: String
    let targetDisplayName: String
    @State var activeKind: SocialListKind
    let onSelectUser: (ContactItemDTO) -> Void

    @State private var items: [ContactItemDTO] = []
    @State private var isLoading: Bool = false
    @State private var isOffline: Bool = false

    init(
        authClient: TelefamAuthClient,
        ownerUserId: String,
        targetUserId: String,
        targetDisplayName: String,
        initialKind: SocialListKind,
        onSelectUser: @escaping (ContactItemDTO) -> Void
    ) {
        self.authClient = authClient
        self.ownerUserId = ownerUserId
        self.targetUserId = targetUserId
        self.targetDisplayName = targetDisplayName
        _activeKind = State(initialValue: initialKind)
        self.onSelectUser = onSelectUser
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                HStack(spacing: 8) {
                    ForEach(SocialListKind.allCases) { kind in
                        let selected = activeKind == kind
                        Button {
                            withAnimation(.spring(response: 0.3, dampingFraction: 0.82)) {
                                activeKind = kind
                            }
                            Task { await loadList() }
                        } label: {
                            Text(kind.label)
                                .font(.inter(13, weight: selected ? .bold : .medium))
                                .foregroundColor(selected ? .white : .primary)
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .background(selected ? Color.telefamRed : Color.secondary.opacity(0.12))
                                .clipShape(Capsule())
                        }
                    }
                }
                .padding(.horizontal, 16)

                if activeKind == .subscribers {
                    Spacer()
                    VStack(spacing: 10) {
                        Image(systemName: "crown.fill").font(.system(size: 32)).foregroundColor(.telefamRed)
                        Text("0 Subscribers").font(.inter(18, weight: .bold))
                        Text("Coming Soon")
                            .font(.inter(13, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 18)
                            .padding(.vertical, 8)
                            .background(Color.telefamRed)
                            .clipShape(Capsule())
                    }
                    Spacer()
                } else if isLoading && items.isEmpty {
                    Spacer()
                    ProgressView().tint(.telefamRed)
                    Spacer()
                } else if isOffline && items.isEmpty {
                    Spacer()
                    VStack(spacing: 12) {
                        Image(systemName: "wifi.slash").font(.system(size: 36)).foregroundColor(.secondary)
                        Text("No Internet").font(.inter(17, weight: .bold))
                        Button("Retry") { Task { await loadList() } }
                            .foregroundColor(.telefamRed)
                    }
                    Spacer()
                } else {
                    List(items) { user in
                        Button {
                            onSelectUser(user)
                        } label: {
                            HStack(spacing: 12) {
                                Circle().fill(Color.telefamRed).frame(width: 44, height: 44)
                                    .overlay(Text(user.initialLetter).font(.inter(16, weight: .bold)).foregroundColor(.white))
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(user.effectiveDisplayName).font(.inter(15, weight: .semibold)).foregroundColor(.primary)
                                    Text("@\(user.username)").font(.inter(13)).foregroundColor(.secondary)
                                }
                                Spacer()
                            }
                        }
                    }
                    .listStyle(.plain)
                    .refreshable { await loadList() }
                }
            }
            .navigationTitle(targetDisplayName)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") { dismiss() }
                }
            }
            .task { await loadList() }
        }
    }

    private func loadList() async {
        guard activeKind != .subscribers else { return }
        isLoading = true
        let res = await authClient.fetchUserConnections(targetUserId: targetUserId, kind: activeKind)
        isLoading = false
        switch res {
        case .success(let page):
            items = page.items
            isOffline = false
        case .failure(.noInternet):
            isOffline = true
        case .failure:
            break
        }
    }
}

struct ReportUserSheetView: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var authClient: TelefamAuthClient
    let targetUserId: String
    let targetUsername: String

    enum Step { case reason, impersonation, details, submitting, success, offline }
    @State private var step: Step = .reason
    @State private var selectedReason: ReportReasonOption?
    @State private var impersonatedUsername: String = ""
    @State private var lookupExists: Bool?
    @State private var details: String = ""
    @State private var idempotencyKey: String = UUID().uuidString
    @State private var reportId: String?
    @State private var errorMsg: String?

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                switch step {
                case .reason:
                    List(ReportReasonOption.allCases) { reason in
                        Button {
                            selectedReason = reason
                            step = (reason == .impersonation) ? .impersonation : .details
                        } label: {
                            HStack {
                                Text(reason.label).font(.inter(16, weight: .medium)).foregroundColor(.primary)
                                Spacer()
                                Image(systemName: "chevron.right").foregroundColor(.secondary)
                            }
                        }
                    }
                    .listStyle(.plain)

                case .impersonation:
                    VStack(alignment: .leading, spacing: 12) {
                        Text("Impersonated username").font(.inter(15, weight: .semibold))
                        TextField("@username", text: $impersonatedUsername)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled(true)
                            .textFieldStyle(.roundedBorder)
                        if let exists = lookupExists {
                            Text(exists ? "Account found" : "External / not found")
                                .font(.inter(12))
                                .foregroundColor(exists ? .green : .secondary)
                        }
                        HStack {
                            Button("Check") {
                                Task {
                                    if case .success(let res) = await authClient.lookupUsername(impersonatedUsername) {
                                        lookupExists = res.exists
                                    }
                                }
                            }
                            .disabled(!UserProfileSafetyValidator.isValidUsername(impersonatedUsername))
                            Spacer()
                            Button("Next") { step = .details }
                                .font(.inter(15, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 24)
                                .frame(minHeight: 46)
                                .background(UserProfileSafetyValidator.isValidUsername(impersonatedUsername) ? Color.telefamRed : Color.gray)
                                .clipShape(Capsule())
                                .disabled(!UserProfileSafetyValidator.isValidUsername(impersonatedUsername))
                        }
                        Spacer()
                    }
                    .padding(20)

                case .details:
                    VStack(spacing: 14) {
                        TextField("Details (optional)", text: $details, axis: .vertical)
                            .lineLimit(4...6)
                            .textFieldStyle(.roundedBorder)
                        if let err = errorMsg {
                            Text(err).font(.inter(13)).foregroundColor(.red)
                        }
                        Button("Submit Report") {
                            Task { await submit() }
                        }
                        .font(.inter(15, weight: .bold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity, minHeight: 50)
                        .background(Color.telefamRed)
                        .clipShape(Capsule())
                        Spacer()
                    }
                    .padding(20)

                case .submitting:
                    Spacer()
                    ProgressView().tint(.telefamRed)
                    Spacer()

                case .success:
                    Spacer()
                    VStack(spacing: 12) {
                        Image(systemName: "checkmark.circle.fill").font(.system(size: 52)).foregroundColor(.green)
                        Text("Report Submitted").font(.inter(20, weight: .bold))
                        if let ref = reportId {
                            Text("Ref: \(String(ref.prefix(8)).uppercased())").font(.inter(13)).foregroundColor(.secondary)
                        }
                        Button("Done") { dismiss() }
                            .font(.inter(15, weight: .bold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background(Color.telefamRed)
                            .clipShape(Capsule())
                            .padding(.horizontal, 24)
                    }
                    Spacer()

                case .offline:
                    Spacer()
                    VStack(spacing: 14) {
                        Image(systemName: "wifi.slash").font(.system(size: 46)).foregroundColor(.secondary)
                        Text("No Internet").font(.inter(20, weight: .bold))
                        Button("Retry") { Task { await submit() } }
                            .font(.inter(15, weight: .bold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background(Color.telefamRed)
                            .clipShape(Capsule())
                            .padding(.horizontal, 24)
                    }
                    Spacer()
                }
            }
            .navigationTitle("Report @\(targetUsername)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }

    private func submit() async {
        guard let reason = selectedReason else { return }
        step = .submitting
        let res = await authClient.submitUserReport(
            targetUserId: targetUserId,
            reason: reason,
            impersonatedUsername: reason == .impersonation ? impersonatedUsername : nil,
            details: details,
            idempotencyKey: idempotencyKey
        )
        switch res {
        case .success(let payload):
            reportId = payload.reportId
            step = .success
        case .failure(.noInternet):
            step = .offline
        case .failure:
            errorMsg = "Could not submit report."
            step = .details
        }
    }
}
