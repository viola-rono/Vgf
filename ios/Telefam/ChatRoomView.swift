import SwiftUI
import UIKit

struct ChatRoomView: View {
    @ObservedObject var store: ChatsStore
    @StateObject private var voice = VoiceNoteManager()
    let conversation: ChatConversationItem
    let onBack: () -> Void
    let onOpenPeerProfile: () -> Void

    @AppStorage("telefam_chat_theme") private var chatThemeRaw: String = TelefamChatTheme.classic.rawValue
    @Environment(\.colorScheme) private var colorScheme
    @State private var inputText = ""
    @State private var showGifPicker = false
    @State private var greetingSticker: KlipdropItemDTO?
    @State private var isScreenCaptured = UIScreen.main.isCaptured
    @State private var toastText: String?
    @State private var shareTextItem: String?

    private var liveConversation: ChatConversationItem {
        store.conversations.first(where: { $0.conversationId == conversation.conversationId }) ?? conversation
    }

    private var chatTheme: TelefamChatTheme {
        TelefamChatTheme.from(raw: chatThemeRaw)
    }

    private var isDark: Bool { colorScheme == .dark }
    private var themePalette: ChatThemePalette { chatTheme.palette(isDark: isDark) }

    private var messages: [ChatMessageItem] {
        store.messagesByConvo[conversation.conversationId] ?? []
    }

    private var statusText: String {
        let c = liveConversation
        if c.isBlockedByViewer { return "blocked" }
        if c.isTyping && c.effectivePrivacy.showTyping { return "typing…" }
        if c.isOnline && c.effectivePrivacy.showOnline { return "online" }
        if c.effectivePrivacy.showLastSeen {
            if let sec = c.lastSeenEpochSec, sec > 0 {
                let d = Date(timeIntervalSince1970: Double(sec))
                let f = RelativeDateTimeFormatter()
                f.unitsStyle = .short
                return "last seen \(f.localizedString(for: d, relativeTo: Date()))"
            }
            return "last seen recently"
        }
        return ""
    }

    var body: some View {
        ZStack {
            // Stationary Light / Dark doodle wallpaper matching Android
            ChatBackgroundView(theme: chatTheme)
                .ignoresSafeArea()

            VStack(spacing: 0) {
                // Floating capsule top bar (Ref Image 2 & 3)
                HStack(spacing: 8) {
                    Button(action: onBack) {
                        Image(systemName: "arrow.left")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundColor(.primary)
                            .frame(width: 44, height: 44)
                            .background(.ultraThinMaterial)
                            .clipShape(Circle())
                    }

                    Button(action: onOpenPeerProfile) {
                        HStack(spacing: 10) {
                            if let urlStr = conversation.visibleAvatarUrl, let url = URL(string: urlStr) {
                                AsyncImage(url: url) { img in
                                    img.resizable().scaledToFill()
                                } placeholder: {
                                    Circle().fill(Color.telefamRed.opacity(0.2))
                                }
                                .frame(width: 36, height: 36)
                                .clipShape(Circle())
                            } else {
                                Circle()
                                    .fill(Color.telefamRed.opacity(0.2))
                                    .frame(width: 36, height: 36)
                                    .overlay(Text(conversation.initialLetter).font(.inter(15, weight: .bold)).foregroundColor(.telefamRed))
                            }
                            VStack(alignment: .leading, spacing: 1) {
                                Text(liveConversation.effectiveDisplayName)
                                    .font(.inter(16, weight: .bold))
                                    .foregroundColor(.primary)
                                    .lineLimit(1)
                                if !statusText.isEmpty {
                                    Text(statusText)
                                        .font(.inter(11, weight: .regular))
                                        .foregroundColor((liveConversation.isTyping && liveConversation.effectivePrivacy.showTyping) ? .telefamRed : .secondary)
                                }
                            }
                            Spacer()
                        }
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(.ultraThinMaterial)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    HStack(spacing: 0) {
                        Button { showToast("Calls coming soon") } label: {
                            Image(systemName: "phone.fill").frame(width: 40, height: 44).foregroundColor(.primary)
                        }
                        Menu {
                            Button("Media, links & docs") { showToast("Coming soon") }
                            Button("Verify encryption") { showToast("End-to-end encrypted") }
                            Button(conversation.isMuted ? "Unmute" : "Mute") { showToast("Updated") }
                            Button("Disappearing messages") { showToast("Updated") }
                            Button(conversation.isBlockedByViewer ? "Unblock" : "Block", role: .destructive) {
                                Task { await store.toggleBlock(peerUserId: conversation.peerUserId, conversationId: conversation.conversationId) }
                            }
                            Button("Report", role: .destructive) { showToast("Report opened") }
                        } label: {
                            Image(systemName: "ellipsis").rotationEffect(.degrees(90))
                                .frame(width: 40, height: 44).foregroundColor(.primary)
                        }
                    }
                    .background(.ultraThinMaterial)
                    .clipShape(Capsule())
                }
                .frame(maxWidth: 840)
                .padding(.horizontal, 10)
                .padding(.vertical, 8)

                // Empty starter card OR scroll-reactive gradient messages
                if messages.isEmpty {
                    Spacer()
                    Button {
                        if let g = greetingSticker {
                            Task {
                                await store.sendKlipdrop(
                                    conversationId: conversation.conversationId,
                                    peerUserId: conversation.peerUserId,
                                    item: g,
                                    type: .sticker
                                )
                            }
                        }
                    } label: {
                        VStack(spacing: 10) {
                            Text("No messages here yet...")
                                .font(.inter(16, weight: .semibold))
                                .foregroundColor(.primary)
                            Text("Send a message or tap the greeting below.")
                                .font(.inter(12, weight: .regular))
                                .foregroundColor(.secondary)
                            if let g = greetingSticker, let url = URL(string: g.preview) {
                                AsyncImage(url: url) { img in
                                    img.resizable().scaledToFit()
                                } placeholder: {
                                    ProgressView()
                                }
                                .frame(width: 120, height: 120)
                            }
                        }
                        .padding(22)
                        .background(.ultraThinMaterial)
                        .clipShape(RoundedRectangle(cornerRadius: 22))
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, 40)
                    Spacer()
                } else {
                    GeometryReader { outer in
                        ScrollView {
                            LazyVStack(spacing: 6) {
                                ForEach(messages) { msg in
                                    GeometryReader { geo in
                                        let ratio = max(0, min(1, geo.frame(in: .global).midY / max(outer.size.height, 1)))
                                        bubbleView(msg, ratio: ratio)
                                    }
                                    .frame(minHeight: 46)
                                }
                            }
                            .frame(maxWidth: 840)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .frame(maxWidth: .infinity)
                        }
                    }
                }

                // Inline Unblock bar when blocked OR capsule composer
                if conversation.isBlockedByViewer {
                    Button {
                        Task { await store.toggleBlock(peerUserId: conversation.peerUserId, conversationId: conversation.conversationId) }
                    } label: {
                        Text("Unblock \(conversation.effectiveDisplayName)")
                            .font(.inter(15, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(maxWidth: .infinity, minHeight: 48)
                            .background(Color.telefamRed)
                            .clipShape(Capsule())
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                } else {
                    HStack(spacing: 8) {
                        HStack(spacing: 8) {
                            Button { showGifPicker = true } label: {
                                Text("GIF")
                                    .font(.inter(10, weight: .bold))
                                    .foregroundColor(.secondary)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 3)
                                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(Color.secondary, lineWidth: 1.3))
                            }
                            TextField("Message", text: $inputText)
                                .font(.inter(15, weight: .regular))
                            if inputText.isEmpty {
                                Button { showToast("Gifts coming soon") } label: {
                                    Image(systemName: "gift").foregroundColor(.secondary)
                                }
                                Button { showToast("Attachments coming soon") } label: {
                                    Image(systemName: "paperclip").foregroundColor(.secondary)
                                }
                            }
                        }
                        .padding(.horizontal, 12)
                        .frame(minHeight: 48)
                        .background(.ultraThinMaterial)
                        .clipShape(Capsule())

                        Button {
                            if !inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                let text = inputText
                                inputText = ""
                                Task {
                                    await store.sendText(
                                        conversationId: conversation.conversationId,
                                        peerUserId: conversation.peerUserId,
                                        text: text
                                    )
                                }
                            } else {
                                showToast("Hold mic to record")
                            }
                        } label: {
                            Image(systemName: inputText.isEmpty ? "mic.fill" : "paperplane.fill")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundColor(.white)
                                .frame(width: 48, height: 48)
                                .background(themePalette.accent)
                                .clipShape(Circle())
                        }
                    }
                    .frame(maxWidth: 840)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                }
            }

            // Screenshot / screen-recording privacy shield (gated by effectivePrivacy.canScreenshot)
            if isScreenCaptured && !liveConversation.effectivePrivacy.canScreenshot {
                Rectangle()
                    .fill(.ultraThinMaterial)
                    .ignoresSafeArea()
                    .overlay(
                        VStack(spacing: 8) {
                            Image(systemName: "eye.slash.fill").font(.largeTitle)
                            Text("Protected Chat").font(.inter(18, weight: .semibold))
                        }
                    )
            }
        }
        .overlay(alignment: .bottom) {
            if let toastText {
                Text(toastText)
                    .font(.inter(13, weight: .semibold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.85))
                    .clipShape(Capsule())
                    .padding(.bottom, 74)
            }
        }
        .onAppear {
            TelefamPushManager.shared.activeConversationId = conversation.conversationId
            TelefamPushManager.shared.clearConversationNotifications(conversation.conversationId)
            store.markRead(conversationId: conversation.conversationId)
            Task { greetingSticker = await KlipdropClient.shared.greetingSticker() }
        }
        .onDisappear {
            if TelefamPushManager.shared.activeConversationId == conversation.conversationId {
                TelefamPushManager.shared.activeConversationId = nil
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIScreen.capturedDidChangeNotification)) { _ in
            isScreenCaptured = UIScreen.main.isCaptured
        }
        .sheet(isPresented: $showGifPicker) {
            KlipdropPickerIOS { item, type in
                showGifPicker = false
                Task {
                    await store.sendKlipdrop(
                        conversationId: conversation.conversationId,
                        peerUserId: conversation.peerUserId,
                        item: item,
                        type: type
                    )
                }
            }
        }
        .sheet(isPresented: Binding(
            get: { shareTextItem != nil },
            set: { if !$0 { shareTextItem = nil } }
        )) {
            if let text = shareTextItem {
                ActivityShareSheet(items: [text])
            }
        }
    }

    private func bubbleView(_ msg: ChatMessageItem, ratio: CGFloat) -> some View {
        let colorTop = themePalette.scrollColor(ratio)
        let colorBottom = themePalette.scrollColor(min(1, ratio + 0.14))
        return HStack {
            if msg.isFromMe { Spacer(minLength: 56) }
            VStack(alignment: .trailing, spacing: 2) {
                if let urlStr = msg.mediaUrl, let url = URL(string: urlStr), msg.msgType != .text {
                    AsyncImage(url: url) { img in
                        img.resizable().scaledToFit()
                    } placeholder: {
                        RoundedRectangle(cornerRadius: 12).fill(Color.secondary.opacity(0.2)).frame(width: 140, height: 120)
                    }
                    .frame(maxWidth: 190, maxHeight: 150)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
                } else {
                    Text(msg.bodyText)
                        .font(.inter(15, weight: .regular))
                        .foregroundColor(msg.isFromMe ? .white : themePalette.incomingText)
                }
                if msg.isFromMe {
                    if msg.status == .failed {
                        Button {
                            Task {
                                await store.retryMessage(
                                    conversationId: conversation.conversationId,
                                    peerUserId: conversation.peerUserId,
                                    messageId: msg.messageId
                                )
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "exclamationmark.circle.fill")
                                Image(systemName: "arrow.clockwise")
                            }
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(minWidth: 44, minHeight: 28, alignment: .trailing)
                            .contentShape(Rectangle())
                        }
                        .accessibilityLabel("Retry")
                    } else {
                        let tick = ChatPrivacyIOSHelpers.resolveTickState(
                            status: msg.status,
                            timestampMs: msg.timestampMs,
                            peerLastReadAtMs: liveConversation.peerLastReadAtEpochMs,
                            peerLastDeliveredAtMs: liveConversation.peerLastDeliveredAtEpochMs,
                            showReadReceipts: liveConversation.effectivePrivacy.showReadReceipts,
                            showDeliveryStatus: liveConversation.effectivePrivacy.showDeliveryStatus
                        )
                        MessageTickView(state: tick, lightOnBubble: true)
                    }
                }
            }
            .padding(.horizontal, msg.msgType == .sticker ? 4 : 12)
            .padding(.vertical, msg.msgType == .sticker ? 4 : 8)
            .background(
                Group {
                    if msg.msgType == .sticker {
                        Color.clear
                    } else if msg.isFromMe {
                        LinearGradient(colors: [colorTop, colorBottom], startPoint: .top, endPoint: .bottom)
                    } else {
                        themePalette.incomingSurface
                    }
                }
            )
            .clipShape(RoundedRectangle(cornerRadius: 18))
            .contextMenu {
                if liveConversation.effectivePrivacy.canCopyMessage && !msg.bodyText.isEmpty {
                    Button {
                        UIPasteboard.general.string = msg.bodyText
                        showToast("Copied")
                    } label: {
                        Label("Copy", systemImage: "doc.on.doc")
                    }
                }
                if liveConversation.effectivePrivacy.canShareChats {
                    let payload = msg.bodyText.isEmpty ? (msg.mediaUrl ?? "") : msg.bodyText
                    if !payload.isEmpty {
                        Button {
                            shareTextItem = payload
                        } label: {
                            Label("Share", systemImage: "square.and.arrow.up")
                        }
                    }
                }
                if liveConversation.effectivePrivacy.canSaveMedia,
                   !msg.isViewOnce,
                   let urlStr = msg.mediaUrl,
                   KlipdropClient.isSafeKlipyMediaURL(urlStr) {
                    Button {
                        saveMedia(urlString: urlStr)
                    } label: {
                        Label("Save media", systemImage: "square.and.arrow.down")
                    }
                }
            }
            if !msg.isFromMe { Spacer(minLength: 56) }
        }
    }

    private func saveMedia(urlString: String) {
        guard let url = URL(string: urlString) else { return }
        Task {
            do {
                let (data, res) = try await URLSession.shared.data(from: url)
                guard let http = res as? HTTPURLResponse, http.statusCode == 200,
                      let image = UIImage(data: data) else {
                    await MainActor.run { showToast("Save failed") }
                    return
                }
                await MainActor.run {
                    UIImageWriteToSavedPhotosAlbum(image, nil, nil, nil)
                    showToast("Saved")
                }
            } catch {
                await MainActor.run { showToast("Save failed") }
            }
        }
    }

    private func showToast(_ text: String) {
        toastText = text
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { toastText = nil }
    }
}

private struct KlipdropPickerIOS: View {
    let onSelect: (KlipdropItemDTO, ChatMessageType) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var selectedTab = "gifs"
    @State private var query = ""
    @State private var items: [KlipdropItemDTO] = []

    var body: some View {
        NavigationStack {
            VStack(spacing: 10) {
                Picker("Type", selection: $selectedTab) {
                    Text("GIFs").tag("gifs")
                    Text("Stickers").tag("stickers")
                    Text("Clips").tag("clips")
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)

                TextField("Search", text: $query)
                    .padding(10)
                    .background(Color.secondary.opacity(0.12))
                    .clipShape(Capsule())
                    .padding(.horizontal)

                ScrollView {
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                        ForEach(items) { item in
                            if let url = URL(string: item.preview) {
                                Button {
                                    let t: ChatMessageType = selectedTab == "stickers" ? .sticker : (selectedTab == "clips" ? .clip : .gif)
                                    onSelect(item, t)
                                } label: {
                                    AsyncImage(url: url) { img in
                                        img.resizable().scaledToFit()
                                    } placeholder: {
                                        RoundedRectangle(cornerRadius: 12).fill(Color.secondary.opacity(0.15))
                                    }
                                    .frame(height: 100)
                                    .clipShape(RoundedRectangle(cornerRadius: 12))
                                }
                            }
                        }
                    }
                    .padding(.horizontal)
                }
            }
            .navigationTitle("GIFs & Stickers")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
            }
            .task(id: "\(selectedTab)_\(query)") {
                items = await KlipdropClient.shared.search(type: selectedTab, query: query)
            }
        }
    }
}

private struct ActivityShareSheet: UIViewControllerRepresentable {
    let items: [Any]
    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }
    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
