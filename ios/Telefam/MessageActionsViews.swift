import SwiftUI

// MARK: - Telegram-Style Long-Press Context Menu Overlay (iOS 16+)

struct MessageContextMenuOverlayIOS: View {
    let actions: MessageContextActionsIOS
    let selectedEmojisByViewer: Set<String>
    let onReact: (String) -> Void
    let onReply: () -> Void
    let onCopy: () -> Void
    let onForward: () -> Void
    let onTogglePin: () -> Void
    let onEdit: () -> Void
    let onDeleteForMe: () -> Void
    let onDeleteForEveryone: () -> Void
    let onDismiss: () -> Void

    @State private var showExtendedEmojis = false
    @State private var showDeleteSubmenu = false

    private let menuBg = Color(red: 33 / 255, green: 34 / 255, blue: 38 / 255)
    private let dividerColor = Color.white.opacity(0.08)

    var body: some View {
        ZStack {
            Color.black.opacity(0.48)
                .ignoresSafeArea()
                .onTapGesture(perform: onDismiss)

            VStack(spacing: 10) {
                // Floating dark capsule reaction bar (7 live emojis + chevron-down expand)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 2) {
                        ForEach(MessageActionPolicyIOS.quickEmojis, id: \.self) { emoji in
                            let isSelected = selectedEmojisByViewer.contains(emoji)
                            Button {
                                onReact(emoji)
                                onDismiss()
                            } label: {
                                Text(emoji)
                                    .font(.system(size: 23))
                                    .scaleEffect(isSelected ? 1.18 : 1.0)
                                    .frame(width: 40, height: 44)
                                    .background(isSelected ? Color.white.opacity(0.16) : Color.clear)
                                    .clipShape(Circle())
                            }
                            .buttonStyle(.plain)
                        }

                        Button {
                            withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                                showExtendedEmojis.toggle()
                            }
                        } label: {
                            Image(systemName: "chevron.down")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundColor(.white)
                                .rotationEffect(.degrees(showExtendedEmojis ? 180 : 0))
                                .frame(width: 34, height: 34)
                                .background(Color.white.opacity(0.14))
                                .clipShape(Circle())
                                .frame(minWidth: 44, minHeight: 44)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("More emojis")
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 2)
                }
                .fixedSize(horizontal: true, vertical: false)
                .background(menuBg)
                .clipShape(Capsule())
                .shadow(color: .black.opacity(0.35), radius: 14, y: 6)

                if showExtendedEmojis {
                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 2), count: 6), spacing: 4) {
                        ForEach(MessageActionPolicyIOS.extendedEmojis, id: \.self) { emoji in
                            Button {
                                onReact(emoji)
                                onDismiss()
                            } label: {
                                Text(emoji)
                                    .font(.system(size: 22))
                                    .frame(width: 40, height: 40)
                                    .background(selectedEmojisByViewer.contains(emoji) ? Color.white.opacity(0.16) : Color.clear)
                                    .clipShape(Circle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(10)
                    .frame(width: 292)
                    .background(menuBg)
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .shadow(color: .black.opacity(0.35), radius: 12, y: 4)
                    .transition(.opacity.combined(with: .scale(scale: 0.94)))
                }

                // Rounded dark context menu card
                VStack(spacing: 0) {
                    if !showDeleteSubmenu {
                        if actions.showReply {
                            menuRow(icon: "arrowshape.turn.up.left", label: "Reply") { onReply(); onDismiss() }
                        }
                        if actions.showCopy {
                            menuRow(icon: "doc.on.doc", label: "Copy") { onCopy(); onDismiss() }
                        }
                        if actions.showForward {
                            menuRow(icon: "arrowshape.turn.up.right", label: "Forward") { onForward(); onDismiss() }
                        }
                        if actions.showPin {
                            menuRow(
                                icon: actions.isPinned ? "pin.slash" : "pin",
                                label: actions.isPinned ? "Unpin" : "Pin"
                            ) { onTogglePin(); onDismiss() }
                        }
                        if actions.showEdit {
                            menuRow(icon: "pencil", label: "Edit") { onEdit(); onDismiss() }
                        }
                        if actions.showDeleteForMe || actions.showDeleteForEveryone {
                            menuRow(icon: "trash", label: "Delete") {
                                if actions.showDeleteForEveryone {
                                    withAnimation(.easeInOut(duration: 0.18)) {
                                        showDeleteSubmenu = true
                                    }
                                } else {
                                    onDeleteForMe()
                                    onDismiss()
                                }
                            }
                        }
                    } else {
                        menuRow(icon: "chevron.left", label: "Delete") {
                            withAnimation(.easeInOut(duration: 0.18)) {
                                showDeleteSubmenu = false
                            }
                        }
                        Rectangle().fill(dividerColor).frame(height: 1)
                        menuRow(icon: "trash", label: "For me") { onDeleteForMe(); onDismiss() }
                        if actions.showDeleteForEveryone {
                            menuRow(icon: "trash", label: "For everyone", tint: .red) {
                                onDeleteForEveryone()
                                onDismiss()
                            }
                        }
                    }
                }
                .padding(.vertical, 4)
                .frame(width: 228)
                .background(menuBg)
                .clipShape(RoundedRectangle(cornerRadius: 18))
                .shadow(color: .black.opacity(0.42), radius: 16, y: 8)
            }
            .padding(.horizontal, 20)
        }
    }

    private func menuRow(icon: String, label: String, tint: Color = .white, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 16) {
                Image(systemName: icon)
                    .font(.system(size: 17, weight: .regular))
                    .foregroundColor(tint)
                    .frame(width: 22)
                Text(label)
                    .font(.inter(15.5, weight: .regular))
                    .foregroundColor(tint)
                Spacer()
            }
            .padding(.horizontal, 18)
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - 400–700 ms Particle Disintegration Wrapper (SwiftUI Canvas + TimelineView)

private struct DisintegrationSeedParticleIOS {
    let sx: CGFloat
    let sy: CGFloat
    let vx: CGFloat
    let vy: CGFloat
    let radius: CGFloat
    let delay: CGFloat
    let color: Color
    let square: Bool
}

struct DisintegratingMessageViewIOS<Content: View>: View {
    let messageKey: String
    let msgType: ChatMessageType
    let baseColor: Color
    let isDisintegrating: Bool
    @ViewBuilder let content: () -> Content

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var startDate: Date? = nil

    private var isStickerOrGif: Bool { msgType == .sticker || msgType == .gif }
    private var isVoice: Bool { msgType == .voice }

    private var duration: Double {
        if reduceMotion { return 0.24 }
        if isStickerOrGif { return 0.62 }
        if isVoice { return 0.56 }
        return 0.52
    }

    private var particles: [DisintegrationSeedParticleIOS] {
        if reduceMotion { return [] }
        let count = isStickerOrGif ? 180 : (isVoice ? 110 : 130)
        var seed: UInt64 = UInt64(bitPattern: Int64(messageKey.hashValue))
        func nextUnit() -> CGFloat {
            seed = seed &* 6364136223846793005 &+ 1442695040888963407
            return CGFloat((seed >> 33) & 0xFFFF) / 65535.0
        }
        let palette: [Color] = isStickerOrGif
            ? [baseColor, Color(red: 1, green: 0.42, blue: 0.42), Color(red: 1, green: 0.82, blue: 0.4), Color(red: 0.02, green: 0.84, blue: 0.63), Color(red: 0.65, green: 0.55, blue: 0.98), .white.opacity(0.85)]
            : [baseColor, baseColor.opacity(0.82), .white.opacity(0.72), baseColor.opacity(0.55)]
        return (0..<count).map { idx in
            let sx = nextUnit()
            let sy = nextUnit()
            let angle = nextUnit() * .pi * 2
            let speed: CGFloat = isStickerOrGif ? (35 + nextUnit() * 145) : (isVoice ? (18 + nextUnit() * 75) : (22 + nextUnit() * 92))
            let lift: CGFloat = isStickerOrGif ? -28 : -42
            return DisintegrationSeedParticleIOS(
                sx: sx,
                sy: sy,
                vx: cos(angle) * speed,
                vy: sin(angle) * speed * 0.65 + lift,
                radius: isStickerOrGif ? (1.2 + nextUnit() * 2.4) : (1.0 + nextUnit() * 2.0),
                delay: (1 - sx) * 0.24 + nextUnit() * 0.12,
                color: palette[idx % palette.count],
                square: isStickerOrGif && idx.isMultiple(of: 2)
            )
        }
    }

    var body: some View {
        if !isDisintegrating {
            content()
        } else {
            TimelineView(.animation) { timeline in
                let elapsed = startDate.map { timeline.date.timeIntervalSince($0) } ?? 0
                let p = max(0, min(1, elapsed / duration))
                let fade = max(0, min(1, 1 - p * 2.4))
                ZStack {
                    content()
                        .opacity(fade)
                        .scaleEffect(1 - p * (reduceMotion ? 0.08 : 0.04))

                    if !reduceMotion {
                        Canvas { ctx, size in
                            let gravity: CGFloat = isStickerOrGif ? 68 : 26
                            for pt in particles {
                                let denom = max(0.01, 1 - pt.delay)
                                let t = max(0, min(1, (CGFloat(p) - pt.delay) / denom))
                                if t <= 0 || t >= 1 { continue }
                                let alpha = max(0, 1 - t * t)
                                let cx = pt.sx * size.width + pt.vx * t
                                let cy = pt.sy * size.height + pt.vy * t + 0.5 * gravity * t * t
                                let r = max(0.4, pt.radius * (1 - t * 0.45))
                                let rect = CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2)
                                let path = pt.square ? Path(rect) : Path(ellipseIn: rect)
                                ctx.fill(path, with: .color(pt.color.opacity(Double(alpha))))
                            }
                        }
                        .allowsHitTesting(false)
                    }
                }
            }
            .onAppear {
                if startDate == nil { startDate = Date() }
            }
        }
    }
}

// MARK: - Reaction Chips, Pinned Banner, 4th-Pin Replace Sheet & Forward Picker

struct MessageReactionsRowIOS: View {
    let reactions: [MessageReactionIOS]
    let ownerUserId: String
    let accentColor: Color
    let onToggle: (String) -> Void

    private var grouped: [(emoji: String, count: Int, mine: Bool)] {
        var order: [String] = []
        var counts: [String: Int] = [:]
        var mineSet = Set<String>()
        for r in reactions {
            if counts[r.emoji] == nil { order.append(r.emoji) }
            counts[r.emoji, default: 0] += 1
            if r.userId == ownerUserId { mineSet.insert(r.emoji) }
        }
        return order.map { ($0, counts[$0] ?? 1, mineSet.contains($0)) }
    }

    var body: some View {
        HStack(spacing: 4) {
            ForEach(grouped, id: \.emoji) { item in
                Button { onToggle(item.emoji) } label: {
                    HStack(spacing: 3) {
                        Text(item.emoji).font(.system(size: 13))
                        if item.count > 1 {
                            Text("\(item.count)")
                                .font(.inter(11, weight: .semibold))
                                .foregroundColor(.primary)
                        }
                    }
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(item.mine ? accentColor.opacity(0.24) : Color(.secondarySystemBackground).opacity(0.92))
                    .clipShape(Capsule())
                    .frame(minHeight: 30)
                }
                .buttonStyle(.plain)
            }
        }
    }
}

struct PinnedMessagesBannerIOS: View {
    let pins: [PinnedMessageIOS]
    let messagesById: [String: ChatMessageItem]
    let activeIndex: Int
    let accentColor: Color
    let onTapBanner: (PinnedMessageIOS) -> Void
    let onOpenList: () -> Void

    var body: some View {
        if let active = pins.indices.contains(activeIndex) ? pins[activeIndex] : pins.first {
            let safeIdx = pins.indices.contains(activeIndex) ? activeIndex : 0
            let preview = messagesById[active.clientMessageId]?.bodyText.trimmingCharacters(in: .whitespacesAndNewlines)
                .nonEmptyOrNil ?? active.contentKind.capitalized
            HStack(spacing: 8) {
                VStack(spacing: 2) {
                    ForEach(0..<min(pins.count, MessageActionPolicyIOS.maxPins), id: \.self) { idx in
                        RoundedRectangle(cornerRadius: 2)
                            .fill(idx == safeIdx ? accentColor : accentColor.opacity(0.28))
                            .frame(width: 2.5, height: pins.count == 1 ? 24 : (pins.count == 2 ? 11 : 7))
                    }
                }
                Button { onTapBanner(active) } label: {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(pins.count > 1 ? "Pinned \(safeIdx + 1)/\(pins.count)" : "Pinned")
                            .font(.inter(11, weight: .semibold))
                            .foregroundColor(accentColor)
                        Text(preview)
                            .font(.inter(13, weight: .regular))
                            .foregroundColor(.primary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.plain)

                Button(action: onOpenList) {
                    Image(systemName: "pin")
                        .font(.system(size: 16))
                        .foregroundColor(.secondary)
                        .frame(width: 44, height: 44)
                }
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 48)
            .background(.ultraThinMaterial)
            .clipShape(RoundedRectangle(cornerRadius: 14))
            .padding(.horizontal, 12)
            .padding(.vertical, 2)
        }
    }
}

struct PinLimitReplaceSheetIOS: View {
    let activePins: [PinnedMessageIOS]
    let messagesById: [String: ChatMessageItem]
    let onUnpinAndReplace: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                Section("Unpin one to continue") {
                    ForEach(activePins) { pin in
                        let label = messagesById[pin.clientMessageId]?.bodyText.nonEmptyOrNil ?? pin.contentKind.capitalized
                        Button(role: .destructive) {
                            onUnpinAndReplace(pin.clientMessageId)
                            dismiss()
                        } label: {
                            Label(label, systemImage: "pin.slash")
                                .lineLimit(1)
                        }
                    }
                }
            }
            .navigationTitle("3 pins limit")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
    }
}

struct PinnedMessagesSheetIOS: View {
    let pins: [PinnedMessageIOS]
    let messagesById: [String: ChatMessageItem]
    let onJump: (String) -> Void
    let onUnpin: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(pins) { pin in
                    let label = messagesById[pin.clientMessageId]?.bodyText.nonEmptyOrNil ?? pin.contentKind.capitalized
                    HStack {
                        Button {
                            onJump(pin.clientMessageId)
                            dismiss()
                        } label: {
                            Label(label, systemImage: "pin")
                                .foregroundColor(.primary)
                                .lineLimit(1)
                        }
                        Spacer()
                        Button { onUnpin(pin.clientMessageId) } label: {
                            Image(systemName: "pin.slash")
                                .foregroundColor(.red)
                                .frame(width: 44, height: 44)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .navigationTitle("Pinned (\(pins.count)/\(MessageActionPolicyIOS.maxPins))")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
            }
        }
    }
}

struct ForwardPickerSheetIOS: View {
    let conversations: [ChatConversationItem]
    let onConfirm: ([ChatConversationItem]) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var selectedIds = Set<String>()

    private var filtered: [ChatConversationItem] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return conversations
            .filter { !$0.isBlockedByViewer && !$0.isBlockedByPeer }
            .filter { q.isEmpty || $0.effectiveDisplayName.lowercased().contains(q) || $0.peerUsername.lowercased().contains(q) }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 10) {
                TextField("Search", text: $query)
                    .padding(10)
                    .background(Color(.secondarySystemBackground))
                    .clipShape(Capsule())
                    .padding(.horizontal)

                List(filtered) { conv in
                    let selected = selectedIds.contains(conv.conversationId)
                    Button {
                        if selected { selectedIds.remove(conv.conversationId) }
                        else if selectedIds.count < 10 { selectedIds.insert(conv.conversationId) }
                    } label: {
                        HStack(spacing: 10) {
                            if let urlStr = conv.visibleAvatarUrl, let url = URL(string: urlStr) {
                                AsyncImage(url: url) { img in
                                    img.resizable().scaledToFill()
                                } placeholder: {
                                    Circle().fill(Color.telefamRed.opacity(0.18))
                                }
                                .frame(width: 38, height: 38)
                                .clipShape(Circle())
                            } else {
                                Circle()
                                    .fill(Color.telefamRed.opacity(0.18))
                                    .frame(width: 38, height: 38)
                                    .overlay(Text(conv.initialLetter).font(.inter(15, weight: .bold)).foregroundColor(.telefamRed))
                            }
                            Text(conv.effectiveDisplayName)
                                .font(.inter(15, weight: .medium))
                                .foregroundColor(.primary)
                                .lineLimit(1)
                            Spacer()
                            Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                                .foregroundColor(selected ? .telefamRed : .secondary)
                        }
                        .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }

                Button {
                    let chosen = conversations.filter { selectedIds.contains($0.conversationId) }
                    if !chosen.isEmpty {
                        onConfirm(chosen)
                        dismiss()
                    }
                } label: {
                    Label(selectedIds.count > 1 ? "Send (\(selectedIds.count))" : "Send", systemImage: "arrowshape.turn.up.right.fill")
                        .font(.inter(15, weight: .semibold))
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity, minHeight: 48)
                        .background(selectedIds.isEmpty ? Color.secondary.opacity(0.4) : Color.telefamRed)
                        .clipShape(Capsule())
                }
                .disabled(selectedIds.isEmpty)
                .padding(.horizontal)
                .padding(.bottom, 12)
            }
            .navigationTitle("Forward")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
    }
}

private extension String {
    var nonEmptyOrNil: String? {
        isEmpty ? nil : self
    }
}
