import SwiftUI
import UIKit

struct ChatRoomView: View {
    @ObservedObject var store: ChatsStore
    @StateObject private var voice = VoiceNoteManager()
    let conversation: ChatConversationItem
    let onBack: () -> Void
    let onOpenPeerProfile: () -> Void
    var onOpenForwardedProfile: ((String, String, String?) -> Void)? = nil

    @AppStorage("telefam_chat_theme") private var chatThemeRaw: String = TelefamChatTheme.classic.rawValue
    @Environment(\.colorScheme) private var colorScheme
    @State private var inputText = ""
    @State private var replyTarget: ChatMessageItem?
    @State private var editTarget: ChatMessageItem?
    @State private var activeContextMessage: ChatMessageItem?
    @State private var forwardSourceMessage: ChatMessageItem?
    @State private var showPinnedSheet = false
    @State private var pinLimitPendingMessage: ChatMessageItem?
    @State private var pinLimitActivePins: [PinnedMessageIOS] = []
    @State private var activePinIndex = 0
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

                // Pinned messages banner (max 3 stepped indicator bars)
                if !liveConversation.pinnedMessages.isEmpty {
                    let msgMap = Dictionary(uniqueKeysWithValues: messages.map { ($0.actionClientMessageId, $0) })
                    PinnedMessagesBannerIOS(
                        pins: liveConversation.pinnedMessages,
                        messagesById: msgMap,
                        activeIndex: activePinIndex,
                        accentColor: themePalette.accent,
                        onTapBanner: { _ in
                            if liveConversation.pinnedMessages.count > 1 {
                                activePinIndex = (activePinIndex + 1) % liveConversation.pinnedMessages.count
                            }
                        },
                        onOpenList: { showPinnedSheet = true }
                    )
                    .frame(maxWidth: 840)
                }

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
                    if let rt = replyTarget {
                        HStack(spacing: 8) {
                            Image(systemName: "arrowshape.turn.up.left.fill")
                                .font(.system(size: 13))
                                .foregroundColor(themePalette.accent)
                            Text(rt.bodyText.isEmpty ? rt.msgType.rawValue.uppercased() : rt.bodyText)
                                .font(.inter(12, weight: .regular))
                                .lineLimit(1)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Button { replyTarget = nil } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(.secondary)
                                    .frame(width: 36, height: 36)
                            }
                        }
                        .padding(.horizontal, 14)
                        .background(.ultraThinMaterial)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .padding(.horizontal, 12)
                        .padding(.bottom, 2)
                        .frame(maxWidth: 840)
                    }

                    if let et = editTarget {
                        HStack(spacing: 8) {
                            Image(systemName: "pencil")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundColor(themePalette.accent)
                            Text(et.bodyText)
                                .font(.inter(12, weight: .regular))
                                .lineLimit(1)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Button {
                                editTarget = nil
                                inputText = ""
                            } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundColor(.secondary)
                                    .frame(width: 36, height: 36)
                            }
                        }
                        .padding(.horizontal, 14)
                        .background(.ultraThinMaterial)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .padding(.horizontal, 12)
                        .padding(.bottom, 2)
                        .frame(maxWidth: 840)
                    }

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
                            let trimmed = inputText.trimmingCharacters(in: .whitespacesAndNewlines)
                            if !trimmed.isEmpty {
                                inputText = ""
                                if let editing = editTarget {
                                    editTarget = nil
                                    Task {
                                        _ = await store.editMessage(
                                            conversationId: conversation.conversationId,
                                            msg: editing,
                                            newText: trimmed
                                        )
                                    }
                                } else {
                                    let snippet = replyTarget?.bodyText
                                    replyTarget = nil
                                    Task {
                                        await store.sendText(
                                            conversationId: conversation.conversationId,
                                            peerUserId: conversation.peerUserId,
                                            text: trimmed,
                                            replySnippet: snippet
                                        )
                                    }
                                }
                            } else {
                                showToast("Hold mic to record")
                            }
                        } label: {
                            Image(systemName: inputText.isEmpty ? "mic.fill" : (editTarget != nil ? "checkmark" : "paperplane.fill"))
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

            if let target = activeContextMessage {
                let isPinned = liveConversation.pinnedMessages.contains { $0.clientMessageId == target.actionClientMessageId }
                let actions = MessageActionPolicyIOS.resolveActions(
                    msg: target,
                    canCopyMessage: liveConversation.effectivePrivacy.canCopyMessage,
                    canForwardMessage: liveConversation.effectivePrivacy.canForward,
                    isPinned: isPinned
                )
                let selectedSet = Set(target.reactions.filter { $0.userId == store.currentOwnerUserId }.map { $0.emoji })
                MessageContextMenuOverlayIOS(
                    actions: actions,
                    selectedEmojisByViewer: selectedSet,
                    onReact: { emoji in
                        Task { await store.toggleReaction(conversationId: conversation.conversationId, msg: target, emoji: emoji) }
                    },
                    onReply: {
                        editTarget = nil
                        replyTarget = target
                    },
                    onCopy: {
                        if liveConversation.effectivePrivacy.canCopyMessage && !target.bodyText.isEmpty {
                            UIPasteboard.general.string = target.bodyText
                            showToast("Copied")
                        }
                    },
                    onForward: {
                        if liveConversation.effectivePrivacy.canForward && !target.isViewOnce {
                            forwardSourceMessage = target
                        }
                    },
                    onTogglePin: {
                        Task {
                            if isPinned {
                                _ = await store.unpinMessage(conversationId: conversation.conversationId, clientMessageId: target.actionClientMessageId)
                            } else {
                                let res = await store.pinMessage(conversationId: conversation.conversationId, msg: target)
                                switch res {
                                case .pinned:
                                    showToast("Pinned")
                                case .limitReached(let activePins):
                                    pinLimitPendingMessage = target
                                    pinLimitActivePins = activePins
                                case .failed(let msg):
                                    showToast(msg)
                                }
                            }
                        }
                    },
                    onEdit: {
                        replyTarget = nil
                        editTarget = target
                        inputText = target.bodyText
                    },
                    onDeleteForMe: {
                        Task { await store.deleteForMe(conversationId: conversation.conversationId, msg: target) }
                    },
                    onDeleteForEveryone: {
                        Task {
                            let ok = await store.unsendForEveryone(conversationId: conversation.conversationId, msg: target)
                            if !ok { showToast("Unsend failed") }
                        }
                    },
                    onDismiss: { activeContextMessage = nil }
                )
                .transition(.opacity)
                .zIndex(30)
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
        .sheet(isPresented: Binding(
            get: { forwardSourceMessage != nil },
            set: { if !$0 { forwardSourceMessage = nil } }
        )) {
            if let src = forwardSourceMessage {
                ForwardPickerSheetIOS(conversations: store.conversations) { targets in
                    Task {
                        let ok = await store.forwardMessage(src, from: liveConversation, to: targets)
                        showToast(ok ? "Forwarded" : "Forward blocked")
                    }
                }
            }
        }
        .sheet(isPresented: $showPinnedSheet) {
            let msgMap = Dictionary(uniqueKeysWithValues: messages.map { ($0.actionClientMessageId, $0) })
            PinnedMessagesSheetIOS(
                pins: liveConversation.pinnedMessages,
                messagesById: msgMap,
                onJump: { _ in },
                onUnpin: { pinId in
                    Task { _ = await store.unpinMessage(conversationId: conversation.conversationId, clientMessageId: pinId) }
                }
            )
        }
        .sheet(isPresented: Binding(
            get: { pinLimitPendingMessage != nil },
            set: { if !$0 { pinLimitPendingMessage = nil } }
        )) {
            if let pending = pinLimitPendingMessage {
                let msgMap = Dictionary(uniqueKeysWithValues: messages.map { ($0.actionClientMessageId, $0) })
                PinLimitReplaceSheetIOS(
                    activePins: pinLimitActivePins,
                    messagesById: msgMap,
                    onUnpinAndReplace: { unpinId in
                        Task {
                            let ok = await store.unpinMessage(conversationId: conversation.conversationId, clientMessageId: unpinId)
                            if ok {
                                _ = await store.pinMessage(conversationId: conversation.conversationId, msg: pending)
                                showToast("Pinned")
                            }
                        }
                    }
                )
            }
        }
    }

    private func bubbleView(_ msg: ChatMessageItem, ratio: CGFloat) -> some View {
        let colorTop = themePalette.scrollColor(ratio)
        let colorBottom = themePalette.scrollColor(min(1, ratio + 0.14))
        let isDisintegrating = store.disintegratingMessageIds.contains(msg.actionClientMessageId) ||
            store.disintegratingMessageIds.contains(msg.messageId)
        return DisintegratingMessageViewIOS(
            messageKey: msg.actionClientMessageId,
            msgType: msg.msgType,
            baseColor: msg.isFromMe ? themePalette.accent : themePalette.incomingSurface,
            isDisintegrating: isDisintegrating
        ) {
            HStack {
                if msg.isFromMe { Spacer(minLength: 56) }
                VStack(alignment: msg.isFromMe ? .trailing : .leading, spacing: 3) {
                    VStack(alignment: .trailing, spacing: 2) {
                        if let fwd = msg.forwardedFrom {
                            Button {
                                onOpenForwardedProfile?(fwd.userId, fwd.displayName, fwd.avatarUrl)
                            } label: {
                                HStack(spacing: 4) {
                                    Image(systemName: "arrowshape.turn.up.right.fill")
                                        .font(.system(size: 10))
                                    Text("Forwarded from")
                                        .font(.inter(10.5, weight: .regular))
                                    if let urlStr = fwd.avatarUrl, let url = URL(string: urlStr) {
                                        AsyncImage(url: url) { img in
                                            img.resizable().scaledToFill()
                                        } placeholder: {
                                            Circle().fill(Color.white.opacity(0.25))
                                        }
                                        .frame(width: 15, height: 15)
                                        .clipShape(Circle())
                                    } else {
                                        Circle()
                                            .fill(Color.white.opacity(0.25))
                                            .frame(width: 15, height: 15)
                                            .overlay(Text(String(fwd.displayName.prefix(1)).uppercased()).font(.inter(8, weight: .bold)))
                                    }
                                    Text(fwd.displayName)
                                        .font(.inter(10.5, weight: .semibold))
                                        .lineLimit(1)
                                }
                                .foregroundColor(msg.isFromMe ? .white.opacity(0.9) : themePalette.incomingText.opacity(0.85))
                                .frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .buttonStyle(.plain)
                        }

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

                        HStack(spacing: 4) {
                            if msg.editedAtEpochMs != nil {
                                Text("edited")
                                    .font(.inter(10, weight: .regular))
                                    .foregroundColor(msg.isFromMe ? .white.opacity(0.75) : .secondary)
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
                    .onLongPressGesture(minimumDuration: 0.35) {
                        let generator = UIImpactFeedbackGenerator(style: .medium)
                        generator.impactOccurred()
                        withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                            activeContextMessage = msg
                        }
                    }

                    if !msg.reactions.isEmpty {
                        MessageReactionsRowIOS(
                            reactions: msg.reactions,
                            ownerUserId: store.currentOwnerUserId,
                            accentColor: themePalette.accent
                        ) { emoji in
                            Task { await store.toggleReaction(conversationId: conversation.conversationId, msg: msg, emoji: emoji) }
                        }
                    }
                }
                if !msg.isFromMe { Spacer(minLength: 56) }
            }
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
