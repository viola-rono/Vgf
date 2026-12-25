import SwiftUI
import AVFoundation
import AVKit

struct StoryViewerView: View {
    @ObservedObject var authClient: TelefamAuthClient
    @ObservedObject var store: StoriesStore
    let storyGroups: [StoryGroupDTO]
    @State var groupIndex: Int
    let ownerUserId: String
    let ownerAvatar: UIImage?
    let onReplyToInbox: (StoryGroupDTO, String, String) -> Void
    let onClose: () -> Void

    @State private var itemIndex = 0
    @State private var progress: Double = 0
    @State private var isHoldingPause = false
    @State private var speed: Float = 1.0
    @State private var replyText = ""
    @State private var replySent = false
    @State private var liked = false
    @State private var videoPlayer: AVPlayer?
    @State private var musicPlayer: AVPlayer?
    @State private var audienceTitle: String?
    @State private var audienceList: [StoryAudienceMemberDTO] = []
    @State private var showEditPrivacy = false
    @State private var showModerationSheet = false
    @State private var isVideoFrameReady = false
    @State private var usingAudioFallback = false
    @State private var showDelayedSpinner = false
    @State private var bufferingStartedAt: Date?

    private let timer = Timer.publish(every: 0.05, on: .main, in: .common).autoconnect()

    private var group: StoryGroupDTO? { storyGroups.indices.contains(groupIndex) ? storyGroups[groupIndex] : nil }
    private var item: StoryItemDTO? {
        guard let g = group, g.items.indices.contains(itemIndex) else { return nil }
        return g.items[itemIndex]
    }
    private var isPaused: Bool { isHoldingPause || audienceTitle != nil || showEditPrivacy || showModerationSheet || !replyText.isEmpty }

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            if let group, let item {
                // Blurred matching ambient backdrop preserving natural aspect ratios
                if item.mediaKind == "TEXT" {
                    let bg = StoryCatalog.background(for: item.textBgId)
                    LinearGradient(colors: [bg.start, bg.end], startPoint: .topLeading, endPoint: .bottomTrailing)
                        .ignoresSafeArea()
                } else if let bgUrl = (item.mediaKind == "VIDEO" ? item.thumbnailUrl : (item.thumbnailUrl ?? item.mediaUrl)).flatMap(URL.init(string:)) {
                    AsyncImage(url: bgUrl) { p in
                        if let img = p.image { img.resizable().scaledToFill() }
                    }
                    .blur(radius: 30)
                    .ignoresSafeArea()
                    Color.black.opacity(0.38).ignoresSafeArea()
                } else {
                    LinearGradient(
                        colors: [Color(red: 0.12, green: 0.12, blue: 0.17), Color(red: 0.05, green: 0.05, blue: 0.08)],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .ignoresSafeArea()
                }

                // Centered ratio-adaptive media
                Group {
                    if item.mediaKind == "TEXT" {
                        Text(item.textBody ?? "")
                            .font(.system(size: 28, weight: .bold, design: StoryCatalog.fontDesign(for: item.textFontId)))
                            .foregroundColor(StoryCatalog.color(fromHex: item.textColorHex))
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 28)
                    } else if item.mediaKind == "VIDEO", let videoPlayer {
                        ZStack {
                            VideoPlayer(player: videoPlayer)
                                .disabled(true)
                            if usingAudioFallback || !isVideoFrameReady {
                                if let thumb = item.thumbnailUrl.flatMap(URL.init(string:)) {
                                    AsyncImage(url: thumb) { p in
                                        if let img = p.image { img.resizable().scaledToFit() }
                                    }
                                    .transition(.opacity)
                                } else {
                                    LinearGradient(
                                        colors: [Color(red: 0.14, green: 0.12, blue: 0.18), Color(red: 0.08, green: 0.08, blue: 0.11)],
                                        startPoint: .top,
                                        endPoint: .bottom
                                    )
                                }
                                if showDelayedSpinner && !usingAudioFallback {
                                    ZStack {
                                        Circle().fill(Color.black.opacity(0.48)).frame(width: 44, height: 44)
                                        ProgressView().tint(.white)
                                    }
                                }
                            }
                            if usingAudioFallback {
                                VStack {
                                    Button {
                                        usingAudioFallback = false
                                        loadCurrentItem()
                                    } label: {
                                        HStack(spacing: 6) {
                                            Image(systemName: "music.note").font(.system(size: 12, weight: .semibold))
                                            Text("Audio only").font(.inter(12, weight: .semibold))
                                        }
                                        .foregroundColor(.white)
                                        .padding(.horizontal, 12).frame(height: 34)
                                        .background(Color.black.opacity(0.65))
                                        .overlay(Capsule().stroke(Color.white.opacity(0.28), lineWidth: 0.5))
                                        .clipShape(Capsule())
                                    }
                                    .padding(.top, 14)
                                    Spacer()
                                }
                            }
                        }
                        .aspectRatio(item.aspectRatio, contentMode: .fit)
                    } else if let mUrl = (item.mediaUrl ?? item.thumbnailUrl).flatMap(URL.init(string:)) {
                        AsyncImage(url: mUrl) { p in
                            if let img = p.image { img.resizable().scaledToFit() }
                        }
                    }
                }
                .padding(.top, 84)
                .padding(.bottom, 110)

                // Read-only overlays (cover text + transparent autoplay stickers)
                GeometryReader { geo in
                    ForEach(store.decodeOverlays(item.overlaysJson)) { overlay in
                        Group {
                            if overlay.type == "STICKER", let sUrl = overlay.stickerUrl.flatMap(URL.init(string:)) {
                                AsyncImage(url: sUrl) { p in
                                    if let img = p.image { img.resizable().scaledToFit() }
                                }
                                .frame(width: 112, height: 112)
                            } else if overlay.type == "TEXT", let txt = overlay.text {
                                Text(txt)
                                    .font(.system(size: 22, weight: .bold, design: StoryCatalog.fontDesign(for: overlay.fontId)))
                                    .foregroundColor(StoryCatalog.color(fromHex: overlay.textColorHex))
                                    .padding(.horizontal, 12).padding(.vertical, 6)
                                    .background(overlay.bgColorHex.map { StoryCatalog.color(fromHex: $0) } ?? .clear)
                                    .clipShape(RoundedRectangle(cornerRadius: 10))
                            }
                        }
                        .scaleEffect(CGFloat(overlay.scale))
                        .position(x: geo.size.width * overlay.x, y: geo.size.height * overlay.y)
                    }
                }
                .allowsHitTesting(false)

                // Tap left/right + long-press pause
                HStack(spacing: 0) {
                    Color.clear.contentShape(Rectangle()).onTapGesture { goPrev() }
                    Color.clear.contentShape(Rectangle()).onTapGesture { goNext() }
                }
                .onLongPressGesture(minimumDuration: 0.25, pressing: { pressing in
                    isHoldingPause = pressing
                    if pressing { videoPlayer?.pause(); musicPlayer?.pause() }
                    else { videoPlayer?.play(); musicPlayer?.play() }
                }, perform: {})

                // Top header chrome matching reference image 2
                VStack(spacing: 10) {
                    HStack(spacing: 4) {
                        ForEach(Array(group.items.enumerated()), id: \.offset) { idx, _ in
                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    Capsule().fill(Color.white.opacity(0.32))
                                    Capsule()
                                        .fill(Color.white)
                                        .frame(width: g.size.width * (idx < itemIndex ? 1 : (idx == itemIndex ? progress : 0)))
                                }
                            }
                            .frame(height: 2.8)
                        }
                    }

                    HStack(spacing: 10) {
                        ZStack(alignment: .bottomTrailing) {
                            AsyncImage(url: group.ownerAvatarUrl.flatMap(URL.init(string:))) { p in
                                if let img = p.image { img.resizable().scaledToFill() } else { Color.gray.opacity(0.4) }
                            }
                            .frame(width: 40, height: 40).clipShape(Circle())
                            if group.ownerOnline {
                                Circle().fill(Color.green).frame(width: 11, height: 11)
                                    .overlay(Circle().stroke(Color.black, lineWidth: 2))
                            }
                        }

                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 6) {
                                Text(group.ownerDisplayName.isEmpty ? group.ownerUsername : group.ownerDisplayName)
                                    .font(.inter(15, weight: .bold)).foregroundColor(.white).lineLimit(1)
                                if group.aiLabeled {
                                    Text("AI").font(.inter(9, weight: .bold)).foregroundColor(.white)
                                        .padding(.horizontal, 5).padding(.vertical, 2)
                                        .background(Color.white.opacity(0.22)).clipShape(RoundedRectangle(cornerRadius: 4))
                                }
                            }
                            HStack(spacing: 5) {
                                Text(relativeTime(item.createdAtEpochMs)).font(.inter(12, weight: .regular)).foregroundColor(.white.opacity(0.8))
                                Image(systemName: group.visibility == "PUBLIC" ? "globe" : "person.2")
                                    .font(.system(size: 11)).foregroundColor(.white.opacity(0.8))
                            }
                        }
                        Spacer()

                        if item.mediaKind == "VIDEO" {
                            Button("\(String(format: "%.1f", speed))x") {
                                let idx = (StoryCatalog.playbackSpeeds.firstIndex(of: speed) ?? 1) + 1
                                speed = StoryCatalog.playbackSpeeds[idx % StoryCatalog.playbackSpeeds.count]
                                videoPlayer?.rate = speed
                            }
                            .font(.inter(11, weight: .bold)).foregroundColor(.white)
                            .padding(.horizontal, 10).padding(.vertical, 6)
                            .background(Color.black.opacity(0.55)).clipShape(Capsule())
                        }

                        Menu {
                            if group.isOwner {
                                Button("Privacy") { showEditPrivacy = true }
                                Button("Remove", role: .destructive) {
                                    Task {
                                        await store.deleteStory(authClient: authClient, storyId: group.storyId)
                                        onClose()
                                    }
                                }
                            } else {
                                Button("Report") {
                                    Task { await store.reportItem(authClient: authClient, itemId: item.id) }
                                }
                                Button("Mute") {
                                    Task {
                                        await store.muteUser(authClient: authClient, targetUserId: group.ownerId)
                                        onClose()
                                    }
                                }
                                Button("Block", role: .destructive) {
                                    Task {
                                        _ = await authClient.setUserBlocked(ownerUserId: ownerUserId, targetUserId: group.ownerId, block: true)
                                        await store.muteUser(authClient: authClient, targetUserId: group.ownerId)
                                        onClose()
                                    }
                                }
                            }
                        } label: {
                            Image(systemName: "ellipsis")
                                .font(.system(size: 20, weight: .bold))
                                .foregroundColor(.white)
                                .rotationEffect(.degrees(90))
                                .frame(width: 40, height: 40)
                        }

                        Button(action: onClose) {
                            Image(systemName: "xmark")
                                .font(.system(size: 20, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 40, height: 40)
                        }
                    }
                    Spacer()
                }
                .padding(.horizontal, 12)
                .padding(.top, 8)

                // Bottom Music chip + Link CTA + STRICT Owner vs Viewer controls
                VStack(spacing: 10) {
                    Spacer()
                    HStack(spacing: 10) {
                        if let title = group.musicTitle, !title.isEmpty {
                            HStack(spacing: 6) {
                                Image(systemName: "music.note").font(.system(size: 13))
                                Text(title).font(.inter(13, weight: .semibold)).lineLimit(1)
                                Image(systemName: "chevron.right").font(.system(size: 12))
                            }
                            .foregroundColor(.white)
                            .padding(.horizontal, 12).frame(height: 38)
                            .background(Color.black.opacity(0.62)).clipShape(Capsule())
                        }
                        if let link = group.linkUrl, let url = URL(string: link) {
                            Link(destination: url) {
                                HStack(spacing: 6) {
                                    Image(systemName: "arrow.up.right.square").font(.system(size: 13))
                                    Text((group.linkLabel?.isEmpty == false ? group.linkLabel : "Open") ?? "Open")
                                        .font(.inter(13, weight: .bold))
                                }
                                .foregroundColor(.black)
                                .padding(.horizontal, 14).frame(height: 38)
                                .background(Color.white).clipShape(Capsule())
                            }
                        }
                        if group.isOwner && group.hasModerationWarning {
                            let badgeColor: Color = group.isRemovedByModeration ? .telefamRed : Color(red: 0.96, green: 0.62, blue: 0.04)
                            Button { showModerationSheet = true } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: "exclamationmark.circle.fill").font(.system(size: 12, weight: .bold))
                                    Text(group.isRemovedByModeration ? "Removed" : "Warning")
                                        .font(.inter(12, weight: .bold))
                                }
                                .foregroundColor(.white)
                                .padding(.horizontal, 12).frame(height: 38)
                                .background(badgeColor).clipShape(Capsule())
                            }
                        }
                        Spacer()
                    }

                    if group.isOwner {
                        HStack {
                            HStack(spacing: 10) {
                                Button {
                                    Task {
                                        audienceList = await store.listViewers(authClient: authClient, itemId: item.id)
                                        audienceTitle = "Views (\(item.viewsCount))"
                                    }
                                } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: "eye")
                                        Text("\(item.viewsCount)").font(.inter(14, weight: .bold))
                                    }
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 16).frame(height: 46)
                                    .background(Color.black.opacity(0.62)).clipShape(Capsule())
                                }

                                Button {
                                    Task {
                                        audienceList = await store.listLikers(authClient: authClient, itemId: item.id)
                                        audienceTitle = "Likes (\(item.likesCount))"
                                    }
                                } label: {
                                    HStack(spacing: 6) {
                                        Image(systemName: "heart.fill").foregroundColor(.telefamRed)
                                        Text("\(item.likesCount)").font(.inter(14, weight: .bold))
                                    }
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 16).frame(height: 46)
                                    .background(Color.black.opacity(0.62)).clipShape(Capsule())
                                }
                            }
                            Spacer()
                            if groupIndex < storyGroups.count - 1 {
                                Button { groupIndex += 1; itemIndex = 0; progress = 0 } label: {
                                    Image(systemName: "forward.end.fill")
                                        .foregroundColor(.white)
                                        .frame(width: 46, height: 46)
                                        .background(Color.black.opacity(0.62)).clipShape(Circle())
                                }
                            }
                        }
                    } else {
                        HStack(spacing: 10) {
                            HStack(spacing: 10) {
                                if let ownerAvatar {
                                    Image(uiImage: ownerAvatar).resizable().scaledToFill().frame(width: 34, height: 34).clipShape(Circle())
                                }
                                TextField(
                                    replySent ? "Sent" : "Reply to \(group.ownerDisplayName)...",
                                    text: $replyText
                                )
                                .foregroundColor(.white)
                                .tint(.white)
                            }
                            .padding(.horizontal, 10)
                            .frame(height: 50)
                            .background(Color.black.opacity(0.6))
                            .overlay(Capsule().stroke(Color.white.opacity(0.24), lineWidth: 1))
                            .clipShape(Capsule())

                            let hasText = !replyText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                            Button {
                                if hasText {
                                    let msg = replyText.trimmingCharacters(in: .whitespacesAndNewlines)
                                    replyText = ""
                                    replySent = true
                                    onReplyToInbox(group, item.id, msg)
                                } else {
                                    liked.toggle()
                                    Task {
                                        if let res = await store.toggleLike(authClient: authClient, itemId: item.id) {
                                            liked = res
                                        }
                                    }
                                }
                            } label: {
                                Image(systemName: hasText ? "paperplane.fill" : (liked ? "heart.fill" : "heart"))
                                    .font(.system(size: 19, weight: .semibold))
                                    .foregroundColor(!hasText && liked ? .telefamRed : .white)
                                    .frame(width: 50, height: 50)
                                    .background(hasText ? Color.telefamRed : Color.black.opacity(0.6))
                                    .overlay(Capsule().stroke(hasText ? Color.clear : Color.white.opacity(0.24), lineWidth: 1))
                                    .clipShape(Circle())
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 16)
            }
        }
        .onAppear {
            itemIndex = group?.nextUnseenStartIndex ?? 0
            loadCurrentItem()
        }
        .onChange(of: groupIndex) { _ in itemIndex = group?.nextUnseenStartIndex ?? 0; loadCurrentItem() }
        .onChange(of: itemIndex) { _ in loadCurrentItem() }
        .onReceive(timer) { _ in
            guard let item else { return }
            if item.mediaKind == "VIDEO", !usingAudioFallback, let vp = videoPlayer {
                let status = vp.currentItem?.status
                if status == .failed, let fallback = item.audioFallbackUrl, !fallback.isEmpty {
                    switchToAudioFallback(urlString: fallback)
                } else if !isVideoFrameReady {
                    if status == .readyToPlay && (vp.currentTime().seconds > 0.02 || vp.timeControlStatus == .playing) {
                        withAnimation(.easeOut(duration: 0.2)) { isVideoFrameReady = true }
                        showDelayedSpinner = false
                        bufferingStartedAt = nil
                    } else {
                        let start = bufferingStartedAt ?? Date()
                        if bufferingStartedAt == nil { bufferingStartedAt = start }
                        let elapsed = Date().timeIntervalSince(start)
                        if elapsed >= 0.35 && !showDelayedSpinner {
                            showDelayedSpinner = true
                        }
                        if elapsed >= 4.0 && !isPaused, let fallback = item.audioFallbackUrl, !fallback.isEmpty {
                            switchToAudioFallback(urlString: fallback)
                        }
                    }
                }
            }
            guard !isPaused else { return }
            let step = (0.05 * Double(speed)) / item.effectivePlaybackDurationSec
            if progress + step >= 1.0 { goNext() } else { progress += step }
        }
        .onDisappear { videoPlayer?.pause(); musicPlayer?.pause() }
        .sheet(isPresented: Binding(get: { audienceTitle != nil }, set: { if !$0 { audienceTitle = nil } })) {
            NavigationStack {
                List(audienceList) { m in
                    VStack(alignment: .leading) {
                        Text(m.displayName).font(.inter(14, weight: .semibold))
                        Text("@\(m.username)").font(.inter(12, weight: .regular)).foregroundColor(.secondary)
                    }
                }
                .navigationTitle(audienceTitle ?? "")
            }
        }
        .sheet(isPresented: $showEditPrivacy) {
            if let group {
                StoryPrivacyPickerSheet(
                    visibility: StoryVisibility(rawValue: group.visibility) ?? .public,
                    selectedIds: Set(group.customAudienceIds),
                    friends: store.mutualFriends
                ) { vis, ids in
                    Task { await store.updatePrivacy(authClient: authClient, storyId: group.storyId, visibility: vis, customIds: Array(ids)) }
                    showEditPrivacy = false
                }
            }
        }
        .sheet(isPresented: $showModerationSheet) {
            if let group {
                StoryModerationSheetView(
                    group: group,
                    onSubmitAppeal: { storyId, note in
                        await store.submitAppeal(authClient: authClient, storyId: storyId, note: note)
                    },
                    onDeleteStory: { storyId in
                        await store.deleteStory(authClient: authClient, storyId: storyId)
                        onClose()
                    }
                )
            }
        }
    }

    private func switchToAudioFallback(urlString: String) {
        guard let url = URL(string: urlString) else { return }
        usingAudioFallback = true
        showDelayedSpinner = false
        bufferingStartedAt = nil
        videoPlayer?.pause()
        let fallbackItem = AVPlayerItem(url: url)
        fallbackItem.preferredForwardBufferDuration = 1.5
        let p = AVPlayer(playerItem: fallbackItem)
        p.automaticallyWaitsToMinimizeStalling = false
        p.rate = speed
        p.play()
        videoPlayer = p
    }

    private func loadCurrentItem() {
        guard let group, let item else { return }
        progress = 0
        liked = item.isLiked
        replySent = false
        usingAudioFallback = false
        isVideoFrameReady = false
        showDelayedSpinner = false
        bufferingStartedAt = Date()
        videoPlayer?.pause()
        if item.mediaKind == "VIDEO", let str = item.hlsUrl ?? item.mediaUrl, let url = URL(string: str) {
            let pItem = AVPlayerItem(url: url)
            pItem.preferredForwardBufferDuration = 2.0
            if !StoryMediaCache.shared.isFastUnconstrainedNetwork {
                pItem.preferredPeakBitRate = 480_000
            }
            let p = AVPlayer(playerItem: pItem)
            p.automaticallyWaitsToMinimizeStalling = false
            p.rate = speed
            p.play()
            videoPlayer = p
        } else {
            videoPlayer = nil
        }
        if let mStr = group.musicPreviewUrl, let mUrl = URL(string: mStr) {
            let mp = AVPlayer(url: mUrl)
            mp.play()
            musicPlayer = mp
        }
        if !group.isOwner && !item.id.hasPrefix("local_") {
            Task { await store.markViewed(authClient: authClient, itemId: item.id) }
        }
    }

    private func goNext() {
        guard let group else { onClose(); return }
        if itemIndex < group.items.count - 1 { itemIndex += 1 }
        else if groupIndex < storyGroups.count - 1 { groupIndex += 1 }
        else { onClose() }
    }

    private func goPrev() {
        if itemIndex > 0 { itemIndex -= 1 }
        else if groupIndex > 0 { groupIndex -= 1 }
        else { progress = 0 }
    }

    private func relativeTime(_ epochMs: Int64) -> String {
        let diff = max(Int64(Date().timeIntervalSince1970 * 1000) - epochMs, 0) / 1000
        if diff < 60 { return "now" }
        if diff < 3600 { return "\(diff / 60)m ago" }
        if diff < 86400 { return "\(diff / 3600)h ago" }
        return "\(diff / 86400)d ago"
    }
}
