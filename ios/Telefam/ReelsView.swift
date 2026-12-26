import AVKit
import SwiftUI

/// Full-screen Reels viewer matching the uploaded reference layout on iOS 16+.
struct ReelsViewIOS: View {
    let ownerUserId: String
    @ObservedObject var store: ReelsStoreIOS
    var startPostId: String? = nil
    let onOpenSearch: () -> Void
    let onOpenCreatorProfile: (String, String, String) -> Void
    let onOpenCreatorStory: (String) -> Void
    var onBack: (() -> Void)? = nil

    @State private var currentIndex: Int = 0
    @State private var isPaused: Bool = false
    @State private var speed: Float = 1.0
    @State private var showSpeedPicker: Bool = false
    @State private var menuReel: ReelItemIOS? = nil
    @State private var commentsReel: ReelItemIOS? = nil
    @State private var toastText: String? = nil

    var body: some View {
        ZStack {
            Color(red: 0.02, green: 0.02, blue: 0.03).ignoresSafeArea()

            if store.needsInterests {
                ReelsInterestsViewIOS(
                    options: store.interestOptions,
                    initial: store.selectedInterests
                ) { picked in
                    Task { await store.saveInterests(picked) }
                }
            } else if store.reels.isEmpty && !store.isLoading {
                VStack(spacing: 10) {
                    Image(systemName: "film").font(.system(size: 40)).foregroundColor(.white.opacity(0.6))
                    Text("No videos yet").font(.inter(16, weight: .semibold)).foregroundColor(.white)
                }
            } else {
                GeometryReader { proxy in
                    TabView(selection: $currentIndex) {
                        ForEach(Array(store.reels.enumerated()), id: \.element.id) { idx, reel in
                            ReelPageViewIOS(
                                reel: reel,
                                isActive: idx == currentIndex,
                                isOwner: reel.ownerUserId == ownerUserId,
                                isPaused: isPaused && idx == currentIndex,
                                speed: speed,
                                store: store,
                                onTogglePause: { isPaused.toggle() },
                                onLongPressSpeed: { showSpeedPicker = true },
                                onAvatarTap: {
                                    if reel.hasUnseenPublicStory { onOpenCreatorStory(reel.ownerUserId) }
                                    else { onOpenCreatorProfile(reel.ownerUserId, reel.ownerDisplayName, reel.ownerUsername) }
                                },
                                onProfileTap: { onOpenCreatorProfile(reel.ownerUserId, reel.ownerDisplayName, reel.ownerUsername) },
                                onCommentTap: { commentsReel = reel },
                                onMoreTap: { menuReel = reel }
                            )
                            .frame(width: proxy.size.height, height: proxy.size.width)
                            .rotationEffect(.degrees(90))
                            .tag(idx)
                        }
                    }
                    .frame(width: proxy.size.height, height: proxy.size.width)
                    .rotationEffect(.degrees(-90), anchor: .topLeading)
                    .offset(x: 0, y: proxy.size.height)
                    .tabViewStyle(.page(indexDisplayMode: .never))
                }
                .ignoresSafeArea()
            }

            // Top bar overlay matching reference image
            if !store.needsInterests {
                VStack(alignment: .leading, spacing: 8) {
                    HStack {
                        if let onBack {
                            Button(action: onBack) {
                                Image(systemName: "arrow.left").font(.system(size: 20, weight: .semibold)).foregroundColor(.white).frame(width: 44, height: 44)
                            }
                        } else {
                            TelefamLogoBadge(size: 32)
                            (Text("Tele").foregroundColor(.white) + Text("fam").foregroundColor(.telefamRed)).font(.inter(20, weight: .bold))
                        }
                        Spacer()
                        Button(action: onOpenSearch) {
                            Image(systemName: "magnifyingglass").font(.system(size: 22, weight: .medium)).foregroundColor(.white).frame(width: 44, height: 44)
                        }
                    }
                    HStack(spacing: 22) {
                        feedTab("For You", mode: "FOR_YOU")
                        feedTab("Following", mode: "FOLLOWING")
                    }
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .background(LinearGradient(colors: [.black.opacity(0.6), .clear], startPoint: .top, endPoint: .bottom).frame(height: 120), alignment: .top)
            }

            if showSpeedPicker {
                Color.black.opacity(0.001).ignoresSafeArea().onTapGesture { showSpeedPicker = false }
                HStack(spacing: 6) {
                    ForEach([Float(0.5), 1.0, 2.0, 2.5], id: \.self) { rate in
                        let label = rate == 1.0 ? "×1" : String(format: "×%.1f", rate)
                        Button(label) { speed = rate; showSpeedPicker = false }
                            .font(.inter(14, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 14)
                            .frame(height: 44)
                            .background(abs(speed - rate) < 0.05 ? Color.telefamRed : Color.clear)
                            .clipShape(Capsule())
                    }
                }
                .padding(6)
                .background(Color(red: 0.07, green: 0.07, blue: 0.09).opacity(0.92))
                .clipShape(Capsule())
            }

            if let t = toastText {
                Text(t).font(.inter(13, weight: .semibold)).foregroundColor(.white)
                    .padding(.horizontal, 16).padding(.vertical, 10)
                    .background(Color.black.opacity(0.8)).clipShape(Capsule())
            }
        }
        .task {
            store.startWebSocket()
            await store.loadInterestsIfNeeded(startPostId: startPostId)
            await store.loadFeed(startPostId: startPostId)
        }
        .onChange(of: currentIndex) { next in
            isPaused = false
            store.preloadUpcoming(from: next)
        }
        .confirmationDialog("Options", isPresented: Binding(get: { menuReel != nil }, set: { if !$0 { menuReel = nil } }), presenting: menuReel) { reel in
            if reel.ownerUserId == ownerUserId {
                Button("Download") { Task { let ok = await store.downloadToPhotos(reel.postId); flashToast(ok ? "Saved" : "Failed") } }
                Button(reel.isPinnedOnProfile ? "Unpin from profile" : "Pin to profile") {
                    Task { await store.sendSimpleAction(path: "\(reel.postId)/pin", method: "POST"); flashToast("Updated") }
                }
                Button("Delete video", role: .destructive) {
                    store.reels.removeAll { $0.postId == reel.postId }
                    Task { await store.sendSimpleAction(path: reel.postId, method: "DELETE") }
                }
            } else {
                if reel.allowDownloads {
                    Button("Download video") { Task { let ok = await store.downloadToPhotos(reel.postId); flashToast(ok ? "Saved" : "Failed") } }
                }
                Button("Interests") { store.needsInterests = true }
                Button("Not interested") {
                    store.reels.removeAll { $0.postId == reel.postId }
                    Task { await store.sendSimpleAction(path: "\(reel.postId)/feedback", method: "POST", body: ["type": "NOT_INTERESTED"]) }
                }
                Button("See fewer similar videos") {
                    Task { await store.sendSimpleAction(path: "\(reel.postId)/feedback", method: "POST", body: ["type": "LESS_SIMILAR"]) }
                }
                Button("Stop seeing this creator") {
                    store.reels.removeAll { $0.ownerUserId == reel.ownerUserId }
                    Task { await store.sendSimpleAction(path: "creators/\(reel.ownerUserId)/hide", method: "POST") }
                }
                Button("Block user", role: .destructive) {
                    store.reels.removeAll { $0.ownerUserId == reel.ownerUserId }
                    Task { await store.sendSimpleAction(path: "users/\(reel.ownerUserId)/block", method: "POST") }
                }
                Button("Report inappropriate content", role: .destructive) {
                    Task { await store.sendSimpleAction(path: "\(reel.postId)/report", method: "POST", body: ["reason": "OTHER", "note": ""]) }
                    flashToast("Reported")
                }
            }
            Button("Cancel", role: .cancel) {}
        }
        .sheet(item: $commentsReel) { target in
            CommentsViewIOS(
                postOwnerId: target.ownerUserId,
                currentUserId: ownerUserId,
                currentUsername: "you",
                currentAvatarUrl: nil,
                store: CommentsStoreIOS(
                    postId: target.postId,
                    initialCount: target.commentsCount,
                    authClient: store.client,
                    onCountChanged: { updated in
                        if let idx = store.reels.firstIndex(where: { $0.postId == target.postId }) {
                            store.reels[idx].commentsCount = updated
                        }
                    },
                    onFollowChanged: { uid, following in
                        for i in store.reels.indices where store.reels[i].ownerUserId == uid {
                            store.reels[i].isFollowingCreator = following
                        }
                    }
                ),
                onOpenProfile: { uid, name, uname in
                    commentsReel = nil
                    onOpenCreatorProfile(uid, name, uname)
                },
                onDismiss: { commentsReel = nil }
            )
        }
    }

    private func feedTab(_ title: String, mode: String) -> some View {
        let active = store.activeMode == mode
        return Button {
            Task { await store.loadFeed(mode: mode) }
        } label: {
            VStack(spacing: 4) {
                Text(title).font(.inter(17, weight: active ? .bold : .medium)).foregroundColor(active ? .white : .white.opacity(0.65))
                Rectangle().fill(active ? Color.telefamRed : Color.clear).frame(width: 54, height: 3).cornerRadius(2)
            }
        }
    }

    private func flashToast(_ msg: String) {
        toastText = msg
        Task {
            try? await Task.sleep(nanoseconds: 1_800_000_000)
            if toastText == msg { toastText = nil }
        }
    }
}

private struct ReelPageViewIOS: View {
    let reel: ReelItemIOS
    let isActive: Bool
    let isOwner: Bool
    let isPaused: Bool
    let speed: Float
    @ObservedObject var store: ReelsStoreIOS
    let onTogglePause: () -> Void
    let onLongPressSpeed: () -> Void
    let onAvatarTap: () -> Void
    let onProfileTap: () -> Void
    let onCommentTap: () -> Void
    let onMoreTap: () -> Void

    @State private var player: AVPlayer? = nil

    var body: some View {
        ZStack {
            if let player {
                VideoPlayer(player: player)
                    .disabled(true)
                    .ignoresSafeArea()
            } else {
                Color.black
            }

            Color.black.opacity(0.001)
                .onTapGesture { onTogglePause() }
                .onLongPressGesture(minimumDuration: 0.45) { onLongPressSpeed() }

            if isPaused {
                Image(systemName: "play.fill").font(.system(size: 32)).foregroundColor(.white)
                    .padding(18).background(Color.black.opacity(0.5)).clipShape(Circle())
            }

            VStack {
                Spacer()
                HStack(alignment: .bottom) {
                    VStack(alignment: .leading, spacing: 6) {
                        Button(action: onProfileTap) {
                            HStack(spacing: 5) {
                                Text(reel.ownerDisplayName.isEmpty ? "@\(reel.ownerUsername)" : reel.ownerDisplayName)
                                    .font(.inter(16, weight: .bold)).foregroundColor(.white)
                                if reel.ownerIsVerified {
                                    Image(systemName: "checkmark.seal.fill").foregroundColor(.blue).font(.system(size: 14))
                                }
                            }
                        }
                        if !reel.caption.isEmpty {
                            Text(reel.caption).font(.inter(14, weight: .regular)).foregroundColor(.white.opacity(0.94)).lineLimit(2)
                        }
                        if !reel.topics.isEmpty {
                            Text(reel.topics.prefix(4).map { "#\($0)" }.joined(separator: "  "))
                                .font(.inter(13, weight: .semibold)).foregroundColor(.white)
                        }
                    }
                    Spacer()
                    VStack(spacing: 14) {
                        ZStack(alignment: .bottom) {
                            Button(action: onAvatarTap) {
                                if let av = reel.ownerAvatarUrl, let url = URL(string: av) {
                                    AsyncImage(url: url) { $0.resizable().scaledToFill() } placeholder: { Color.gray.opacity(0.3) }
                                        .frame(width: 48, height: 48).clipShape(Circle())
                                        .overlay(Circle().stroke(reel.hasUnseenPublicStory ? Color.telefamRed : Color.white, lineWidth: reel.hasUnseenPublicStory ? 2.5 : 1.2))
                                } else {
                                    Circle().fill(Color.gray.opacity(0.4)).frame(width: 48, height: 48)
                                }
                            }
                            if !isOwner && !reel.isFollowingCreator {
                                Button { Task { await store.toggleFollow(reel.ownerUserId) } } label: {
                                    Image(systemName: "plus").font(.system(size: 12, weight: .bold)).foregroundColor(.white)
                                        .frame(width: 22, height: 22).background(Color.telefamRed).clipShape(Circle())
                                }
                                .offset(y: 8)
                            }
                        }
                        .padding(.bottom, 6)

                        railBtn(reel.isLiked ? "heart.fill" : "heart", tint: reel.isLiked ? .telefamRed : .white, count: reel.likesCount) {
                            Task { await store.toggleLike(reel.postId) }
                        }
                        railBtn("ellipsis.bubble.fill", tint: .white, count: reel.commentsCount, action: onCommentTap)
                        if let shareUrl = URL(string: reel.shareUrl) {
                            ShareLink(item: shareUrl) {
                                VStack(spacing: 3) {
                                    Image(systemName: "arrowshape.turn.up.right.fill").font(.system(size: 26)).foregroundColor(.white)
                                    Text(ReelsStoreIOS.formatCompactCount(reel.sharesCount)).font(.inter(12, weight: .semibold)).foregroundColor(.white)
                                }
                            }
                            .simultaneousGesture(TapGesture().onEnded { Task { await store.recordShare(reel.postId) } })
                        }
                        railBtn(reel.isSaved ? "bookmark.fill" : "bookmark", tint: reel.isSaved ? .yellow : .white, count: reel.savesCount) {
                            Task { await store.toggleSave(reel.postId) }
                        }
                        Button(action: onMoreTap) {
                            Image(systemName: "ellipsis").font(.system(size: 24, weight: .bold)).foregroundColor(.white).frame(width: 44, height: 34)
                        }
                    }
                }
                .padding(.horizontal, 14)
                .padding(.bottom, 20)
                .background(LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom))
            }
        }
        .onAppear {
            if player == nil, let url = reel.bestPlayUrl {
                let p = AVPlayer(url: url)
                player = p
            }
            if isActive && !isPaused { player?.playImmediately(atRate: speed) }
        }
        .onDisappear { player?.pause() }
        .onChange(of: isActive) { active in
            if active && !isPaused { player?.playImmediately(atRate: speed) } else { player?.pause() }
        }
        .onChange(of: isPaused) { paused in
            if paused { player?.pause() } else if isActive { player?.playImmediately(atRate: speed) }
        }
        .onChange(of: speed) { rate in
            if isActive && !isPaused { player?.rate = rate }
        }
        .task(id: "\(reel.postId)-\(isActive)") {
            guard isActive, let session = await store.startWatchSession(reel.postId) else { return }
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 2_000_000_000)
                if !isPaused {
                    await store.sendHeartbeat(sessionId: session.0, token: session.1, deltaMs: 2000, rate: Double(speed), completed: false, replayed: false)
                }
            }
        }
    }

    private func railBtn(_ icon: String, tint: Color, count: Int64, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 3) {
                Image(systemName: icon).font(.system(size: 28)).foregroundColor(tint)
                Text(ReelsStoreIOS.formatCompactCount(count)).font(.inter(12, weight: .semibold)).foregroundColor(.white)
            }
        }
    }
}

private struct ReelsInterestsViewIOS: View {
    let options: [InterestOptionIOS]
    @State var selected: Set<String>
    let onConfirm: ([String]) -> Void

    init(options: [InterestOptionIOS], initial: Set<String>, onConfirm: @escaping ([String]) -> Void) {
        self.options = options
        _selected = State(initialValue: initial)
        self.onConfirm = onConfirm
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text("Interests").font(.inter(26, weight: .bold)).foregroundColor(.white)
            Text("Pick at least 5 (\(selected.count)/5)").font(.inter(14, weight: .medium)).foregroundColor(selected.count >= 5 ? .telefamRed : .gray)
            ScrollView {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 100), spacing: 10)], spacing: 10) {
                    ForEach(options) { opt in
                        let active = selected.contains(opt.slug)
                        Button(opt.label) {
                            if active { selected.remove(opt.slug) } else { selected.insert(opt.slug) }
                        }
                        .font(.inter(14, weight: .semibold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity, minHeight: 46)
                        .background(active ? Color.telefamRed : Color(white: 0.14))
                        .clipShape(Capsule())
                    }
                }
            }
            Button("Continue") { onConfirm(Array(selected)) }
                .font(.inter(16, weight: .bold)).foregroundColor(.white)
                .frame(maxWidth: .infinity, minHeight: 52)
                .background(selected.count >= 5 ? Color.telefamRed : Color.gray.opacity(0.35))
                .clipShape(Capsule())
                .disabled(selected.count < 5)
        }
        .padding(20)
    }
}

struct ReelsSearchViewIOS: View {
    @ObservedObject var store: ReelsStoreIOS
    let onClose: () -> Void
    let onSelectReel: (String) -> Void
    @State private var query = ""
    @State private var suggestions: [ReelSearchSuggestionIOS] = []
    @State private var results: [ReelItemIOS] = []

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if !query.isEmpty && !suggestions.isEmpty {
                    List(suggestions) { s in
                        Button {
                            query = s.text
                            Task { results = await store.searchReels(query: s.text) }
                        } label: {
                            HStack {
                                Image(systemName: "magnifyingglass").foregroundColor(.secondary)
                                VStack(alignment: .leading) {
                                    Text(s.text).foregroundColor(.primary)
                                    if !s.subtitle.isEmpty { Text(s.subtitle).font(.caption).foregroundColor(.secondary) }
                                }
                            }
                        }
                    }
                    .frame(maxHeight: 220)
                }
                ScrollView {
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                        ForEach(results) { item in
                            Button { onSelectReel(item.postId) } label: {
                                ZStack(alignment: .bottomLeading) {
                                    if let thumb = item.thumbnailUrl, let url = URL(string: thumb) {
                                        AsyncImage(url: url) { $0.resizable().scaledToFill() } placeholder: { Color.gray.opacity(0.25) }
                                            .frame(height: 220).clipped()
                                    } else {
                                        Color.gray.opacity(0.25).frame(height: 220)
                                    }
                                    HStack(spacing: 4) {
                                        Image(systemName: "play.fill").font(.system(size: 10))
                                        Text(ReelsStoreIOS.formatCompactCount(item.viewsCount)).font(.inter(11, weight: .semibold))
                                    }
                                    .foregroundColor(.white).padding(8)
                                }
                                .cornerRadius(12)
                            }
                        }
                    }
                    .padding(10)
                }
            }
            .navigationTitle("Search")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Done", action: onClose) } }
            .searchable(text: $query)
            .task(id: query) {
                suggestions = await store.searchSuggestions(query: query)
                results = await store.searchReels(query: query)
            }
        }
    }
}

struct ProfileVideosGridIOS: View {
    let items: [ProfileVideoTileIOS]
    let onTap: (String) -> Void

    var body: some View {
        if items.isEmpty {
            VStack(spacing: 8) {
                Image(systemName: "film").font(.system(size: 32)).foregroundColor(.secondary)
                Text("No videos yet").font(.inter(14, weight: .medium)).foregroundColor(.secondary)
            }
            .frame(maxWidth: .infinity, minHeight: 160)
        } else {
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 3), spacing: 2) {
                ForEach(items) { tile in
                    Button { onTap(tile.postId) } label: {
                        ZStack(alignment: .bottomLeading) {
                            if let t = tile.thumbnailUrl, let u = URL(string: t) {
                                AsyncImage(url: u) { $0.resizable().scaledToFill() } placeholder: { Color.gray.opacity(0.25) }
                                    .frame(height: 150).clipped()
                            } else {
                                Color.gray.opacity(0.25).frame(height: 150)
                            }
                            HStack(spacing: 3) {
                                Image(systemName: "play.fill").font(.system(size: 10))
                                Text(ReelsStoreIOS.formatCompactCount(tile.viewsCount)).font(.inter(11, weight: .semibold))
                            }
                            .foregroundColor(.white).padding(6)
                        }
                    }
                }
            }
        }
    }
}
