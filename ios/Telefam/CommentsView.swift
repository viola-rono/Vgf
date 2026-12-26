import PhotosUI
import SwiftUI

/// Full-height threaded Comments sheet matching the uploaded reference design on iOS 16+.
struct CommentsViewIOS: View {
    let postOwnerId: String
    let currentUserId: String
    let currentUsername: String
    let currentAvatarUrl: String?
    @StateObject var store: CommentsStoreIOS
    let onOpenProfile: (String, String, String) -> Void
    let onDismiss: () -> Void

    @Environment(\.colorScheme) private var colorScheme
    @State private var draftText: String = ""
    @State private var replyTarget: CommentItemIOS? = nil
    @State private var editingTarget: CommentItemIOS? = nil
    @State private var pickedPhotoItem: PhotosPickerItem? = nil
    @State private var attachedPhotoData: Data? = nil
    @State private var attachedSticker: KlipdropStickerItemIOS? = nil
    @State private var showStickerSheet: Bool = false
    @State private var menuComment: CommentItemIOS? = nil
    @State private var deleteComment: CommentItemIOS? = nil
    @State private var reportComment: CommentItemIOS? = nil
    @State private var expandedLongIds: Set<String> = []
    @State private var burstProgress: CGFloat = 0

    private var isDark: Bool { colorScheme == .dark }
    private var bg: Color { isDark ? .black : .white }
    private var ink: Color { isDark ? .white : Color(red: 0.07, green: 0.07, blue: 0.08) }
    private var muted: Color { isDark ? Color.gray : Color(red: 0.42, green: 0.45, blue: 0.50) }
    private var inputBg: Color { isDark ? Color(white: 0.06) : Color(white: 0.95) }

    var body: some View {
        ZStack {
            bg.ignoresSafeArea()
            VStack(spacing: 0) {
                // Header matching reference
                HStack(spacing: 10) {
                    Button(action: onDismiss) {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundColor(ink)
                            .frame(width: 38, height: 38)
                            .background(Circle().fill(inputBg))
                    }
                    Image(systemName: "ellipsis.bubble")
                        .font(.system(size: 20))
                        .foregroundColor(ink)
                    Menu {
                        Button("Top") { Task { await store.loadComments(reset: true, mode: "TOP") } }
                        Button("Newest") { Task { await store.loadComments(reset: true, mode: "NEWEST") } }
                        Button("Most replies") { Task { await store.loadComments(reset: true, mode: "MOST_REPLIES") } }
                    } label: {
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Comments").font(.inter(18, weight: .bold)).foregroundColor(ink)
                            HStack(spacing: 3) {
                                Text("\(compactCount(store.totalCommentsCount)) comments").font(.inter(12)).foregroundColor(muted)
                                Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold)).foregroundColor(.telefamRed)
                            }
                        }
                    }
                    Spacer()
                    Button(action: onDismiss) {
                        Image(systemName: "xmark")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(.telefamRed)
                            .frame(width: 38, height: 38)
                            .background(Circle().fill(inputBg))
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)

                // Body
                if store.isLoading {
                    skeletonList
                } else if let err = store.loadError {
                    VStack(spacing: 12) {
                        Spacer()
                        Image(systemName: "wifi.slash").font(.system(size: 38)).foregroundColor(muted)
                        Text(err).font(.inter(15, weight: .medium)).foregroundColor(ink)
                        Button("Retry") { Task { await store.loadComments(reset: true) } }
                            .font(.inter(14, weight: .semibold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 24).padding(.vertical, 10)
                            .background(Capsule().fill(Color.telefamRed))
                        Spacer()
                    }
                } else if store.items.isEmpty {
                    VStack(spacing: 12) {
                        Spacer()
                        Image(systemName: "ellipsis.bubble").font(.system(size: 44)).foregroundColor(.telefamRed.opacity(0.85))
                        Text("Be the first to comment").font(.inter(17, weight: .semibold)).foregroundColor(ink)
                        Spacer()
                    }
                } else {
                    ScrollView {
                        LazyVStack(alignment: .leading, spacing: 16) {
                            ForEach(store.items) { row in
                                threadBlock(row)
                                    .onAppear {
                                        if row.id == store.items.last?.id && store.hasMore {
                                            Task { await store.loadComments(reset: false) }
                                        }
                                    }
                            }
                            if store.isLoadingMore {
                                HStack { Spacer(); ProgressView().tint(.telefamRed); Spacer() }
                            }
                        }
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                    }
                }

                // Bottom Composer
                VStack(alignment: .leading, spacing: 8) {
                    Rectangle().fill(LinearGradient(colors: [.telefamRed.opacity(0.25), .telefamRed, .telefamRed.opacity(0.25)], startPoint: .leading, endPoint: .trailing)).frame(height: 1)

                    if replyTarget != nil || editingTarget != nil {
                        HStack {
                            Text(editingTarget != nil ? "Editing comment" : "Replying to @\(replyTarget?.authorUsername ?? "")")
                                .font(.inter(12)).foregroundColor(muted)
                            Spacer()
                            Button {
                                replyTarget = nil
                                if editingTarget != nil { editingTarget = nil; draftText = "" }
                            } label: {
                                Image(systemName: "xmark").font(.system(size: 13)).foregroundColor(muted)
                            }
                        }
                        .padding(.horizontal, 14)
                    }

                    if attachedPhotoData != nil || attachedSticker != nil {
                        ZStack(alignment: .topTrailing) {
                            if let data = attachedPhotoData, let img = UIImage(data: data) {
                                Image(uiImage: img).resizable().scaledToFit().frame(width: 82, height: 82).cornerRadius(8)
                            } else if let s = attachedSticker, let url = URL(string: s.previewUrl) {
                                AsyncImage(url: url) { $0.resizable().scaledToFit() } placeholder: { ProgressView() }.frame(width: 82, height: 82)
                            }
                            Button { attachedPhotoData = nil; attachedSticker = nil } label: {
                                Image(systemName: "xmark.circle.fill").foregroundColor(.telefamRed).background(Circle().fill(bg))
                            }
                        }
                        .padding(.horizontal, 14)
                    }

                    HStack(spacing: 8) {
                        PhotosPicker(selection: $pickedPhotoItem, matching: .images) {
                            Image(systemName: "photo")
                                .font(.system(size: 17))
                                .foregroundColor(ink)
                                .frame(width: 40, height: 40)
                                .background(Circle().fill(inputBg).overlay(Circle().stroke(Color.telefamRed.opacity(0.45), lineWidth: 0.8)))
                        }
                        .onChange(of: pickedPhotoItem) { newItem in
                            Task {
                                if let data = try? await newItem?.loadTransferable(type: Data.self) {
                                    attachedPhotoData = data
                                    attachedSticker = nil
                                }
                            }
                        }

                        Button { showStickerSheet = true } label: {
                            Image(systemName: "face.smiling")
                                .font(.system(size: 18))
                                .foregroundColor(ink)
                                .frame(width: 40, height: 40)
                                .background(Circle().fill(inputBg).overlay(Circle().stroke(Color.telefamRed.opacity(0.45), lineWidth: 0.8)))
                        }

                        TextField("Add a comment...", text: $draftText)
                            .font(.inter(14))
                            .foregroundColor(ink)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .background(Capsule().fill(inputBg).overlay(Capsule().stroke(Color.gray.opacity(0.35), lineWidth: 0.8)))

                        Button {
                            let text = draftText
                            let photo = attachedPhotoData
                            let sticker = attachedSticker
                            let parent = replyTarget
                            if let editing = editingTarget {
                                editingTarget = nil; draftText = ""
                                Task { await store.editComment(commentId: editing.id, newBody: text) }
                            } else {
                                draftText = ""; attachedPhotoData = nil; attachedSticker = nil; replyTarget = nil
                                Task {
                                    await store.sendComment(
                                        text: text,
                                        parent: parent,
                                        photoData: photo,
                                        sticker: sticker,
                                        currentUserId: currentUserId,
                                        currentUsername: currentUsername,
                                        currentAvatarUrl: currentAvatarUrl,
                                        postOwnerId: postOwnerId
                                    )
                                }
                            }
                        } label: {
                            Image(systemName: "paperplane.fill")
                                .font(.system(size: 16))
                                .foregroundColor(.white)
                                .frame(width: 44, height: 44)
                                .background(Circle().fill(Color.telefamRed))
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.bottom, 10)
                }
                .background(bg)
            }

            if burstProgress > 0 && burstProgress < 1 {
                Circle()
                    .fill(Color.telefamRed.opacity((1 - burstProgress) * (store.celebrationBurst ? 0.35 : 0.2)))
                    .frame(width: 40 + burstProgress * (store.celebrationBurst ? 220 : 120), height: 40 + burstProgress * (store.celebrationBurst ? 220 : 120))
                    .allowsHitTesting(false)
            }
        }
        .onChange(of: store.celebrationTrigger) { _ in
            burstProgress = 0.01
            withAnimation(.easeOut(duration: store.celebrationBurst ? 0.8 : 0.4)) { burstProgress = 1.0 }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.85) { burstProgress = 0 }
        }
        .task { await store.loadComments(reset: true) }
        .sheet(isPresented: $showStickerSheet) {
            KlipdropPickerSheetIOS { picked in
                attachedSticker = picked
                attachedPhotoData = nil
                showStickerSheet = false
            }
        }
        .confirmationDialog("Actions", isPresented: Binding(get: { menuComment != nil }, set: { if !$0 { menuComment = nil } })) {
            if let c = menuComment {
                if currentUserId == postOwnerId && c.parentCommentId == nil {
                    Button(c.isPinned ? "Unpin" : "Pin") {
                        Task { await store.togglePin(c, pin: !c.isPinned, replaceExisting: false) }
                    }
                }
                if !c.body.isEmpty { Button("Copy") { UIPasteboard.general.string = c.body } }
                if c.isCommentOwner {
                    Button("Edit") { editingTarget = c; draftText = c.body; replyTarget = nil }
                    Button("Delete", role: .destructive) { deleteComment = c }
                } else {
                    Button("Report", role: .destructive) { reportComment = c }
                }
            }
        }
        .alert("Replace pinned comment?", isPresented: Binding(get: { store.pinConflict != nil }, set: { if !$0 { store.pinConflict = nil } })) {
            Button("Replace", role: .destructive) {
                if let pair = store.pinConflict {
                    store.pinConflict = nil
                    Task { await store.togglePin(pair.target, pin: true, replaceExisting: true) }
                }
            }
            Button("Cancel", role: .cancel) { store.pinConflict = nil }
        } message: {
            Text("Only one comment can be pinned.")
        }
        .alert(
            (deleteComment?.repliesCount ?? 0) > 0 ? "Delete comment and replies?" : "Delete comment?",
            isPresented: Binding(get: { deleteComment != nil }, set: { if !$0 { deleteComment = nil } })
        ) {
            Button("Delete", role: .destructive) {
                if let d = deleteComment { deleteComment = nil; Task { await store.deleteComment(commentId: d.id) } }
            }
            Button("Cancel", role: .cancel) { deleteComment = nil }
        }
        .confirmationDialog("Report", isPresented: Binding(get: { reportComment != nil }, set: { if !$0 { reportComment = nil } })) {
            if let r = reportComment {
                ForEach(["SPAM", "HARASSMENT", "HATE_SPEECH", "NUDITY", "VIOLENCE", "SCAM"], id: \.self) { code in
                    Button(code.replacingOccurrences(of: "_", with: " ").capitalized) {
                        reportComment = nil
                        Task { await store.reportComment(commentId: r.id, reasonCode: code, details: "") }
                    }
                }
            }
        }
    }

    private func threadBlock(_ row: CommentUIRowIOS) -> some View {
        let root = row.dto
        let replies = store.expandedReplies[root.id] ?? (root.previewReplies ?? [])
        let hasMore = store.expandedReplies[root.id] != nil ? (store.expandedHasMore[root.id] ?? false) : (root.hasMoreReplies ?? false)
        let remaining = root.remainingRepliesCount ?? 0

        return VStack(alignment: .leading, spacing: 8) {
            commentRow(root, status: row.sendStatus, localData: row.localImageData, avatarSize: 40)
            if !replies.isEmpty || hasMore {
                VStack(alignment: .leading, spacing: 10) {
                    ForEach(replies) { r in
                        commentRow(r, status: .sent, localData: nil, avatarSize: 32)
                            .padding(.leading, r.depth >= 2 ? 20 : 0)
                    }
                    if hasMore {
                        Button {
                            Task { await store.loadReplies(rootId: root.id, initial: store.expandedReplies[root.id] == nil) }
                        } label: {
                            HStack(spacing: 4) {
                                Text(store.expandedReplies[root.id] != nil ? "View more replies" : (remaining == 1 ? "View 1 more reply" : "View \(remaining) more replies"))
                                    .font(.inter(12, weight: .medium)).foregroundColor(.telefamRed)
                                Image(systemName: "chevron.down").font(.system(size: 10, weight: .bold)).foregroundColor(.telefamRed)
                            }
                            .padding(.horizontal, 12).padding(.vertical, 6)
                            .overlay(Capsule().stroke(Color.telefamRed.opacity(0.8), lineWidth: 1))
                        }
                    }
                }
                .padding(.leading, 18)
                .overlay(alignment: .leading) {
                    Rectangle().fill(Color.telefamRed.opacity(0.85)).frame(width: 1.5).padding(.leading, 0)
                }
                .padding(.leading, 18)
            }
        }
    }

    private func commentRow(_ c: CommentItemIOS, status: CommentSendStatusIOS, localData: Data?, avatarSize: CGFloat) -> some View {
        HStack(alignment: .top, spacing: 10) {
            ZStack(alignment: .bottomTrailing) {
                if let urlStr = c.authorAvatarUrl, let url = URL(string: urlStr) {
                    AsyncImage(url: url) { $0.resizable().scaledToFill() } placeholder: { Circle().fill(inputBg) }
                        .frame(width: avatarSize, height: avatarSize).clipShape(Circle())
                } else {
                    Circle().fill(inputBg).frame(width: avatarSize, height: avatarSize)
                        .overlay(Text(String(c.authorUsername.prefix(1)).uppercased()).font(.inter(14, weight: .bold)).foregroundColor(ink))
                }
                if c.authorUserId != currentUserId && !c.isFollowingAuthor {
                    Button {
                        Task { await store.toggleFollow(targetUserId: c.authorUserId, currentlyFollowing: c.isFollowingAuthor) }
                    } label: {
                        Image(systemName: "plus").font(.system(size: 9, weight: .bold)).foregroundColor(.white)
                            .frame(width: 16, height: 16).background(Circle().fill(Color.telefamRed).overlay(Circle().stroke(bg, lineWidth: 1.2)))
                    }
                }
            }
            .onTapGesture { onOpenProfile(c.authorUserId, c.authorDisplayName, c.authorUsername) }

            VStack(alignment: .leading, spacing: 3) {
                if c.isPinned {
                    Label("Pinned", systemImage: "pin.fill").font(.inter(11, weight: .semibold)).foregroundColor(.telefamRed)
                }
                HStack(spacing: 5) {
                    Text(c.authorUsername).font(.inter(14, weight: .bold)).foregroundColor(ink)
                    if c.authorIsVerified { Image(systemName: "checkmark.seal.fill").font(.system(size: 13)).foregroundColor(.telefamRed) }
                    Text(status == .sending ? "Sending…" : (status == .failed ? "Failed" : "·"))
                        .font(.inter(12)).foregroundColor(status == .failed ? .telefamRed : muted)
                    if c.isEdited && status == .sent { Text("Edited").font(.inter(11)).foregroundColor(muted) }
                }
                if !c.body.isEmpty {
                    let isLong = c.body.count > 180
                    let expanded = expandedLongIds.contains(c.id)
                    Text(c.body).font(.inter(14)).foregroundColor(ink).lineLimit(isLong && !expanded ? 4 : nil)
                    if isLong {
                        Button(expanded ? "Read less" : "Read more") {
                            if expanded { expandedLongIds.remove(c.id) } else { expandedLongIds.insert(c.id) }
                        }.font(.inter(12, weight: .semibold)).foregroundColor(muted)
                    }
                }
                // Frameless media / sticker / GIF / clip (no card or border!)
                if let localData, let img = UIImage(data: localData) {
                    Image(uiImage: img).resizable().scaledToFit().frame(maxWidth: 128, maxHeight: 128)
                } else if let mStr = c.mediaUrl ?? c.mediaPreviewUrl, let mUrl = URL(string: mStr) {
                    AsyncImage(url: mUrl) { $0.resizable().scaledToFit() } placeholder: { Color.clear.frame(width: 80, height: 80) }
                        .frame(maxWidth: 128, maxHeight: 128)
                }
                HStack(spacing: 14) {
                    Button { Task { await store.toggleLike(commentId: c.id) } } label: {
                        HStack(spacing: 4) {
                            Image(systemName: c.isLiked ? "heart.fill" : "heart").font(.system(size: 14)).foregroundColor(c.isLiked ? .telefamRed : muted)
                            if c.likesCount > 0 { Text(compactCount(c.likesCount)).font(.inter(12)).foregroundColor(muted) }
                        }
                    }
                    Button("Reply") { editingTarget = nil; replyTarget = c }.font(.inter(12, weight: .semibold)).foregroundColor(muted)
                    Spacer()
                    if status == .sent {
                        Button { menuComment = c } label: {
                            Image(systemName: "ellipsis").foregroundColor(muted).frame(width: 32, height: 32)
                        }
                    }
                }
                .padding(.top, 2)
            }
        }
    }

    private var skeletonList: some View {
        VStack(alignment: .leading, spacing: 18) {
            ForEach(0..<6, id: \.self) { _ in
                HStack(alignment: .top, spacing: 12) {
                    Circle().fill(muted.opacity(0.25)).frame(width: 40, height: 40)
                    VStack(alignment: .leading, spacing: 8) {
                        RoundedRectangle(cornerRadius: 4).fill(muted.opacity(0.25)).frame(width: 120, height: 12)
                        RoundedRectangle(cornerRadius: 4).fill(muted.opacity(0.2)).frame(height: 12)
                    }
                }
            }
            Spacer()
        }.padding(16)
    }

    private func compactCount(_ n: Int64) -> String {
        if n >= 1_000_000 { return String(format: "%.1fM", Double(n) / 1_000_000) }
        if n >= 1_000 { return String(format: "%.1fK", Double(n) / 1_000) }
        return "\(n)"
    }
}

private struct KlipdropPickerSheetIOS: View {
    let onSelect: (KlipdropStickerItemIOS) -> Void
    @State private var category: String = "stickers"
    @State private var query: String = ""
    @State private var items: [KlipdropStickerItemIOS] = []

    var body: some View {
        NavigationStack {
            VStack(spacing: 10) {
                Picker("", selection: $category) {
                    Text("Stickers").tag("stickers")
                    Text("GIFs").tag("gifs")
                    Text("Clips").tag("clips")
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                TextField("Search", text: $query)
                    .textFieldStyle(.roundedBorder)
                    .padding(.horizontal)

                ScrollView {
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 84), spacing: 10)], spacing: 10) {
                        ForEach(items) { item in
                            Button { onSelect(item) } label: {
                                if let url = URL(string: item.previewUrl) {
                                    AsyncImage(url: url) { $0.resizable().scaledToFit() } placeholder: { Color.gray.opacity(0.15) }
                                        .frame(width: 84, height: 84)
                                }
                            }
                        }
                    }
                    .padding()
                }
            }
            .navigationTitle("Stickers")
            .task(id: "\(category)_\(query)") {
                items = await CommentsStoreIOS.searchKlipdrop(category: category, query: query)
            }
        }
    }
}
