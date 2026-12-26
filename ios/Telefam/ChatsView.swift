import SwiftUI
import CoreImage.CIFilterBuiltins

struct ChatsView: View {
    @ObservedObject var store: ChatsStore
    let onOpenConversation: (ChatConversationItem) -> Void
    let onSignOut: () -> Void

    @State private var searchOpen = false
    @State private var searchQuery = ""
    @State private var showSettings = false
    @State private var toastText: String?

    private var filtered: [ChatConversationItem] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return store.conversations }
        return store.conversations.filter {
            $0.effectiveDisplayName.lowercased().contains(q) ||
            $0.peerUsername.lowercased().contains(q) ||
            $0.lastMessagePreview.lowercased().contains(q)
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            // Header matching Reference Image 1
            HStack(spacing: 10) {
                TelefamLogoBadge(size: 38)
                TelefamWordmark(size: 24)
                Spacer()
                Button {
                    withAnimation { searchOpen.toggle(); if !searchOpen { searchQuery = "" } }
                } label: {
                    Image(systemName: searchOpen ? "xmark" : "magnifyingglass")
                        .font(.system(size: 18, weight: .medium))
                        .foregroundColor(.primary)
                        .frame(width: 44, height: 44)
                        .background(Color.secondary.opacity(0.14))
                        .clipShape(Circle())
                }
                .accessibilityLabel("Search chats")

                Button { showSettings = true } label: {
                    ZStack(alignment: .topTrailing) {
                        Image(systemName: "gearshape")
                            .font(.system(size: 18, weight: .medium))
                            .foregroundColor(.primary)
                            .frame(width: 44, height: 44)
                            .background(Color.secondary.opacity(0.14))
                            .clipShape(Circle())
                        if let badge = ChatPrivacyIOSHelpers.formatBadgeCount(store.pendingRequestCount) {
                            Text(badge)
                                .font(.inter(10, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 5)
                                .frame(minWidth: 18, minHeight: 18)
                                .background(Color.telefamRed)
                                .clipShape(Capsule())
                                .overlay(Capsule().stroke(Color(UIColor.systemBackground), lineWidth: 1.5))
                                .offset(x: 2, y: -2)
                        }
                    }
                }
                .accessibilityLabel("Chat settings")
            }
            .padding(.horizontal, 16)
            .padding(.top, 8)

            Text("Chats")
                .font(.inter(30, weight: .bold))
                .padding(.horizontal, 16)
                .padding(.top, 4)

            if searchOpen {
                TextField("Search", text: $searchQuery)
                    .textFieldStyle(.plain)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(Color.secondary.opacity(0.12))
                    .clipShape(Capsule())
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
            }

            // All | Groups (Coming Soon) | Channels (Coming Soon)
            HStack(spacing: 8) {
                FilterPill(label: "All", icon: "ellipsis.message.fill", active: true) {}
                FilterPill(label: "Groups", icon: "person.2.fill", active: false) {
                    showToast("Groups coming soon")
                }
                FilterPill(label: "Channels", icon: "megaphone.fill", active: false) {
                    showToast("Channels coming soon")
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 10)

            if store.isSyncing && store.conversations.isEmpty {
                List(0..<6, id: \.self) { _ in
                    HStack(spacing: 12) {
                        Circle().fill(Color.secondary.opacity(0.2)).frame(width: 50, height: 50)
                        VStack(alignment: .leading, spacing: 6) {
                            RoundedRectangle(cornerRadius: 5).fill(Color.secondary.opacity(0.2)).frame(width: 140, height: 14)
                            RoundedRectangle(cornerRadius: 5).fill(Color.secondary.opacity(0.15)).frame(width: 210, height: 12)
                        }
                    }
                    .listRowSeparator(.hidden)
                }
                .listStyle(.plain)
            } else if filtered.isEmpty {
                Spacer()
                VStack(spacing: 10) {
                    Image(systemName: "ellipsis.message")
                        .font(.system(size: 38))
                        .foregroundColor(.secondary)
                    Text(searchQuery.isEmpty ? "No chats yet" : "No matches")
                        .font(.inter(16, weight: .medium))
                        .foregroundColor(.secondary)
                }
                .frame(maxWidth: .infinity)
                Spacer()
            } else {
                List(filtered) { convo in
                    Button { onOpenConversation(convo) } label: {
                        HStack(spacing: 12) {
                            ZStack(alignment: .bottomTrailing) {
                                if let urlStr = convo.visibleAvatarUrl, let url = URL(string: urlStr) {
                                    AsyncImage(url: url) { img in
                                        img.resizable().scaledToFill()
                                    } placeholder: {
                                        Circle().fill(Color.telefamRed.opacity(0.15))
                                    }
                                    .frame(width: 50, height: 50)
                                    .clipShape(Circle())
                                } else {
                                    Circle()
                                        .fill(Color.telefamRed.opacity(0.18))
                                        .frame(width: 50, height: 50)
                                        .overlay(
                                            Text(convo.initialLetter)
                                                .font(.inter(18, weight: .bold))
                                                .foregroundColor(.telefamRed)
                                        )
                                }
                                if convo.isOnline && convo.effectivePrivacy.showOnline && !convo.isBlockedByViewer && !convo.isBlockedByPeer {
                                    Circle()
                                        .fill(Color.green)
                                        .frame(width: 13, height: 13)
                                        .overlay(Circle().stroke(Color(UIColor.systemBackground), lineWidth: 2))
                                }
                            }

                            VStack(alignment: .leading, spacing: 3) {
                                HStack {
                                    Text(convo.effectiveDisplayName)
                                        .font(.inter(16, weight: .bold))
                                        .foregroundColor(.primary)
                                        .lineLimit(1)
                                    Spacer()
                                    if convo.isMuted {
                                        Image(systemName: "bell.slash").font(.caption2).foregroundColor(.secondary)
                                    }
                                    Text(formatShortTime(convo.lastMessageTimestampMs))
                                        .font(.inter(11, weight: .regular))
                                        .foregroundColor(.secondary)
                                }
                                HStack(spacing: 4) {
                                    if convo.lastMessageFromMe {
                                        statusGlyph(convo)
                                    }
                                    if convo.lastMessageIsViewOnce {
                                        Text("1")
                                            .font(.system(size: 10, weight: .bold))
                                            .frame(width: 16, height: 16)
                                            .overlay(Circle().stroke(Color.secondary, lineWidth: 1.2))
                                    }
                                    let typingVisible = convo.isTyping && convo.effectivePrivacy.showTyping
                                    Text(typingVisible ? "typing…" : convo.lastMessagePreview)
                                        .font(.inter(13, weight: .regular))
                                        .foregroundColor(typingVisible ? .telefamRed : .secondary)
                                        .lineLimit(1)
                                    Spacer()
                                    if convo.unreadCount > 0 {
                                        Text("\(min(convo.unreadCount, 99))")
                                            .font(.inter(11, weight: .bold))
                                            .foregroundColor(.white)
                                            .padding(.horizontal, 6)
                                            .frame(minWidth: 20, minHeight: 20)
                                            .background(Color.telefamRed)
                                            .clipShape(Capsule())
                                    }
                                }
                            }
                        }
                        .padding(.vertical, 4)
                    }
                    .buttonStyle(.plain)
                }
                .listStyle(.plain)
                .refreshable { await store.refreshConversations() }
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
                    .padding(.bottom, 18)
            }
        }
        .sheet(isPresented: $showSettings) {
            ChatsSettingsSheet(store: store, onSignOut: onSignOut)
        }
    }

    @ViewBuilder
    private func statusGlyph(_ convo: ChatConversationItem) -> some View {
        let tick = ChatPrivacyIOSHelpers.resolveTickState(
            status: convo.lastMessageStatus,
            timestampMs: convo.lastMessageTimestampMs,
            peerLastReadAtMs: convo.peerLastReadAtEpochMs,
            peerLastDeliveredAtMs: convo.peerLastDeliveredAtEpochMs,
            showReadReceipts: convo.effectivePrivacy.showReadReceipts,
            showDeliveryStatus: convo.effectivePrivacy.showDeliveryStatus
        )
        MessageTickView(state: tick, lightOnBubble: false)
    }

    private func formatShortTime(_ ms: Int64) -> String {
        guard ms > 0 else { return "" }
        let date = Date(timeIntervalSince1970: Double(ms) / 1000.0)
        let f = DateFormatter()
        f.dateFormat = Calendar.current.isDateInToday(date) ? "h:mm a" : "MMM d"
        return f.string(from: date)
    }

    private func showToast(_ text: String) {
        toastText = text
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { toastText = nil }
    }
}

private struct FilterPill: View {
    let label: String
    let icon: String
    let active: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Image(systemName: icon).font(.system(size: 13))
                Text(label).font(.inter(13, weight: .semibold))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 9)
            .foregroundColor(active ? .white : .secondary)
            .background(active ? Color.telefamRed : Color.secondary.opacity(0.14))
            .clipShape(Capsule())
        }
    }
}

struct ChatsSettingsSheet: View {
    @ObservedObject var store: ChatsStore
    @ObservedObject private var pushManager = TelefamPushManager.shared
    let onSignOut: () -> Void
    @Environment(\.dismiss) private var dismiss
    @Environment(\.colorScheme) private var colorScheme
    @AppStorage("telefam_theme_mode") private var themeRaw: String = TelefamThemeMode.system.rawValue
    @AppStorage("telefam_chat_theme") private var chatThemeRaw: String = TelefamChatTheme.classic.rawValue
    @State private var showPinSheet = false
    @State private var showQrSheet = false
    @State private var showLogoutConfirm = false
    @State private var isSigningOut = false
    @State private var pinInput = ""

    var body: some View {
        NavigationStack {
            List {
                Section("Theme") {
                    Picker("Theme", selection: $themeRaw) {
                        ForEach(TelefamThemeMode.allCases) { mode in
                            Text(mode.label).tag(mode.rawValue)
                        }
                    }
                    .pickerStyle(.segmented)
                }

                Section("Chat Theme") {
                    let isDark = colorScheme == .dark
                    let selectedTheme = TelefamChatTheme.from(raw: chatThemeRaw)
                    LazyVGrid(
                        columns: [GridItem(.adaptive(minimum: 118, maximum: 180), spacing: 10)],
                        spacing: 10
                    ) {
                        ForEach(TelefamChatTheme.allCases) { theme in
                            let palette = theme.palette(isDark: isDark)
                            let active = theme == selectedTheme
                            Button {
                                chatThemeRaw = theme.rawValue
                            } label: {
                                VStack(spacing: 0) {
                                    ZStack {
                                        if theme.needsDarkHueInvert(isDark: isDark) {
                                            Image(theme.imageName)
                                                .resizable()
                                                .scaledToFill()
                                                .colorInvert()
                                                .hueRotation(.degrees(180))
                                                .brightness(-0.08)
                                        } else {
                                            Image(theme.imageName)
                                                .resizable()
                                                .scaledToFill()
                                        }
                                        VStack(spacing: 5) {
                                            HStack {
                                                RoundedRectangle(cornerRadius: 6)
                                                    .fill(palette.incomingSurface)
                                                    .frame(width: 52, height: 13)
                                                Spacer()
                                            }
                                            HStack {
                                                Spacer()
                                                RoundedRectangle(cornerRadius: 6)
                                                    .fill(
                                                        LinearGradient(
                                                            colors: [
                                                                palette.stops.first?.color ?? palette.accent,
                                                                palette.stops.last?.color ?? palette.accent
                                                            ],
                                                            startPoint: .top,
                                                            endPoint: .bottom
                                                        )
                                                    )
                                                    .frame(width: 58, height: 13)
                                            }
                                        }
                                        .padding(8)
                                    }
                                    .frame(height: 82)
                                    .frame(maxWidth: .infinity)
                                    .clipped()
                                    .overlay(alignment: .topTrailing) {
                                        if active {
                                            Image(systemName: "checkmark.circle.fill")
                                                .font(.system(size: 18, weight: .bold))
                                                .foregroundColor(palette.accent)
                                                .background(Circle().fill(Color.white).padding(2))
                                                .padding(6)
                                        }
                                    }

                                    Text(theme.label)
                                        .font(.inter(12, weight: active ? .bold : .medium))
                                        .foregroundColor(active ? palette.accent : .primary)
                                        .frame(maxWidth: .infinity, minHeight: 30)
                                        .background(Color(UIColor.secondarySystemGroupedBackground))
                                }
                                .clipShape(RoundedRectangle(cornerRadius: 14))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 14)
                                        .stroke(active ? palette.accent : Color.secondary.opacity(0.25), lineWidth: active ? 2.5 : 1)
                                )
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(theme.label)
                        }
                    }
                    .padding(.vertical, 4)
                }

                Section {
                    Button { showPinSheet = true } label: {
                        HStack {
                            Label("PIN Backup & Recovery", systemImage: "key.fill")
                            Spacer()
                            Text(store.hasPinBackup ? "On" : "Off").foregroundColor(.secondary)
                        }
                    }
                    Button { showQrSheet = true } label: {
                        HStack {
                            Label("Linked Devices", systemImage: "qrcode")
                            Spacer()
                            Text("QR").foregroundColor(.secondary)
                        }
                    }
                    NavigationLink {
                        MessageRequestsView(store: store)
                    } label: {
                        HStack {
                            Label("Message Requests", systemImage: "tray.and.arrow.down")
                            Spacer()
                            if let badge = ChatPrivacyIOSHelpers.formatBadgeCount(store.pendingRequestCount) {
                                Text(badge)
                                    .font(.inter(11, weight: .bold))
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 7)
                                    .frame(minWidth: 22, minHeight: 20)
                                    .background(Color.telefamRed)
                                    .clipShape(Capsule())
                            }
                        }
                    }
                    NavigationLink {
                        ChatPrivacyView(store: store)
                    } label: {
                        Label("Privacy", systemImage: "lock")
                    }
                    HStack {
                        Label("Storage & Data", systemImage: "folder")
                        Spacer()
                        Text("Soon").foregroundColor(.secondary)
                    }
                }

                Section("Notifications") {
                    if !pushManager.permissionGranted {
                        Button {
                            pushManager.openSystemNotificationSettings()
                        } label: {
                            HStack {
                                Label("Enable Notifications", systemImage: "bell.badge")
                                    .foregroundColor(.telefamRed)
                                Spacer()
                                Image(systemName: "arrow.up.right")
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                        }
                    }

                    Toggle(isOn: Binding(
                        get: { pushManager.preferences.muted },
                        set: { val in
                            var next = pushManager.preferences
                            next.muted = val
                            pushManager.updatePreferences(next)
                        }
                    )) {
                        Label("Mute", systemImage: pushManager.preferences.muted ? "bell.slash" : "bell")
                    }
                    .tint(.telefamRed)

                    Toggle(isOn: Binding(
                        get: { pushManager.preferences.showPreview },
                        set: { val in
                            var next = pushManager.preferences
                            next.showPreview = val
                            pushManager.updatePreferences(next)
                        }
                    )) {
                        Label("Preview", systemImage: pushManager.preferences.showPreview ? "eye" : "eye.slash")
                    }
                    .tint(.telefamRed)

                    Toggle(isOn: Binding(
                        get: { pushManager.preferences.soundEnabled },
                        set: { val in
                            var next = pushManager.preferences
                            next.soundEnabled = val
                            pushManager.updatePreferences(next)
                        }
                    )) {
                        Label("Sound", systemImage: pushManager.preferences.soundEnabled ? "speaker.wave.2" : "speaker.slash")
                    }
                    .tint(.telefamRed)

                    Toggle(isOn: Binding(
                        get: { pushManager.preferences.vibrateEnabled },
                        set: { val in
                            var next = pushManager.preferences
                            next.vibrateEnabled = val
                            pushManager.updatePreferences(next)
                        }
                    )) {
                        Label("Vibrate", systemImage: "iphone.radiowaves.left.and.right")
                    }
                    .tint(.telefamRed)
                }

                Section {
                    Button(role: .destructive) {
                        showLogoutConfirm = true
                    } label: {
                        HStack {
                            Label("Log Out", systemImage: "rectangle.portrait.and.arrow.right")
                                .foregroundColor(.telefamRed)
                            Spacer()
                            if isSigningOut { ProgressView() }
                        }
                    }
                    .disabled(isSigningOut)
                }
            }
            .navigationTitle("Chat Settings")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Done") { dismiss() }
                        .disabled(isSigningOut)
                }
            }
            .alert("Create backup PIN", isPresented: $showPinSheet) {
                SecureField("6–12 digits", text: $pinInput)
                Button("Save") {
                    if pinInput.count >= 6 {
                        store.hasPinBackup = true
                    }
                    pinInput = ""
                }
                Button("Cancel", role: .cancel) { pinInput = "" }
            }
            .alert("Log Out", isPresented: $showLogoutConfirm) {
                Button("Log Out", role: .destructive) {
                    guard !isSigningOut else { return }
                    isSigningOut = true
                    dismiss()
                    onSignOut()
                }
                Button("Cancel", role: .cancel) {}
            }
            .sheet(isPresented: $showQrSheet) {
                LinkedDeviceQrPreview()
            }
        }
    }
}

private struct LinkedDeviceQrPreview: View {
    @Environment(\.dismiss) private var dismiss
    private let qrPayload = "telefam-link://v1?d=\(UUID().uuidString)"

    var body: some View {
        NavigationStack {
            VStack(spacing: 16) {
                if let img = makeQrImage(qrPayload) {
                    Image(uiImage: img)
                        .interpolation(.none)
                        .resizable()
                        .frame(width: 210, height: 210)
                        .padding(14)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                }
                Text("Scan from your signed-in device")
                    .font(.inter(13, weight: .medium))
                    .foregroundColor(.secondary)
            }
            .navigationTitle("Linked Devices")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Done") { dismiss() } }
            }
        }
    }

    private func makeQrImage(_ string: String) -> UIImage? {
        let context = CIContext()
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(string.utf8)
        guard let output = filter.outputImage,
              let cg = context.createCGImage(output, from: output.extent) else { return nil }
        return UIImage(cgImage: cg)
    }
}

struct MessageTickView: View {
    let state: MessageTickStateIOS
    var lightOnBubble: Bool = true

    var body: some View {
        switch state {
        case .pending:
            Image(systemName: "clock")
                .font(.system(size: 10, weight: .semibold))
                .foregroundColor(lightOnBubble ? .white.opacity(0.8) : .secondary)
        case .failed:
            Image(systemName: "exclamationmark.circle.fill")
                .font(.system(size: 11, weight: .semibold))
                .foregroundColor(lightOnBubble ? .white : .red)
        case .sent:
            Image(systemName: "checkmark")
                .font(.system(size: 10, weight: .semibold))
                .foregroundColor(lightOnBubble ? .white.opacity(0.85) : .secondary)
        case .delivered:
            doubleCheck(color: lightOnBubble ? .white.opacity(0.85) : .secondary)
        case .read:
            doubleCheck(color: lightOnBubble ? Color(red: 0.49, green: 0.85, blue: 1.0) : .blue)
        }
    }

    private func doubleCheck(color: Color) -> some View {
        ZStack(alignment: .leading) {
            Image(systemName: "checkmark")
                .font(.system(size: 10, weight: .bold))
                .foregroundColor(color)
            Image(systemName: "checkmark")
                .font(.system(size: 10, weight: .bold))
                .foregroundColor(color)
                .offset(x: 4.5)
        }
        .frame(width: 17, alignment: .leading)
    }
}

struct ChatPrivacyView: View {
    @ObservedObject var store: ChatsStore
    @State private var draft = ChatPrivacySettingsIOS()
    @State private var errorText: String?

    var body: some View {
        List {
            Section("Who can message me") {
                Picker("Who can message me", selection: Binding(
                    get: { draft.whoCanMessage },
                    set: { next in
                        draft.whoCanMessage = next
                        save()
                    }
                )) {
                    ForEach(WhoCanMessageOptionIOS.allCases) { opt in
                        Text(opt.label).tag(opt)
                    }
                }
                .pickerStyle(.segmented)
            }

            Section("Activity") {
                privacyToggleRow("Read receipts", icon: "checkmark.circle", value: $draft.readReceipts)
                privacyToggleRow("Delivery status", icon: "checkmark.square", value: $draft.deliveryStatus)
                privacyToggleRow("Typing indicators", icon: "ellipsis.bubble", value: $draft.typingIndicators)
                privacyToggleRow("Online indicators", icon: "circle.fill", value: $draft.onlineIndicators)
                privacyToggleRow("Last seen", icon: "clock", value: $draft.lastSeen)
            }

            Section("Protection") {
                privacyToggleRow("Who can screenshot chats", icon: "camera.viewfinder", value: $draft.whoCanScreenshot)
                privacyToggleRow("Who can share chats", icon: "square.and.arrow.up", value: $draft.whoCanShareChats)
                privacyToggleRow("Who can save media", icon: "square.and.arrow.down", value: $draft.whoCanSaveMedia)
                privacyToggleRow("Who can copy message", icon: "doc.on.doc", value: $draft.whoCanCopyMessage)
                privacyToggleRow("Forward messages", icon: "arrowshape.turn.up.right", value: $draft.whoCanForward)
            }

            if let errorText {
                Section {
                    Text(errorText)
                        .font(.inter(13, weight: .medium))
                        .foregroundColor(.red)
                }
            }
        }
        .navigationTitle("Privacy")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear {
            draft = store.privacySettings
            Task {
                await store.fetchPrivacySettings()
                draft = store.privacySettings
            }
        }
    }

    private func privacyToggleRow(_ title: String, icon: String, value: Binding<ChatPrivacyToggleOption>) -> some View {
        Toggle(isOn: Binding(
            get: { value.wrappedValue.isEnabled },
            set: { enabled in
                value.wrappedValue = .fromBool(enabled)
                save()
            }
        )) {
            HStack(spacing: 10) {
                Image(systemName: icon)
                    .font(.system(size: 16))
                    .foregroundColor(.telefamRed)
                    .frame(width: 24)
                VStack(alignment: .leading, spacing: 1) {
                    Text(title).font(.inter(15, weight: .medium))
                    Text(value.wrappedValue.isEnabled ? "Anyone" : "No one")
                        .font(.inter(11, weight: .regular))
                        .foregroundColor(.secondary)
                }
            }
        }
        .tint(.telefamRed)
    }

    private func save() {
        errorText = nil
        let target = draft
        Task {
            let ok = await store.updatePrivacySettings(target)
            if !ok {
                draft = store.privacySettings
                errorText = "Failed to save"
            }
        }
    }
}

struct MessageRequestsView: View {
    @ObservedObject var store: ChatsStore
    @State private var busyId: String?
    @State private var errorText: String?

    var body: some View {
        Group {
            if store.messageRequests.isEmpty && !store.isLoadingRequests {
                VStack(spacing: 10) {
                    Image(systemName: "tray")
                        .font(.system(size: 40))
                        .foregroundColor(.secondary)
                    Text("No requests")
                        .font(.inter(16, weight: .semibold))
                        .foregroundColor(.secondary)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                List {
                    ForEach(store.messageRequests) { req in
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 12) {
                                if let urlStr = req.visibleAvatarUrl, let url = URL(string: urlStr) {
                                    AsyncImage(url: url) { img in
                                        img.resizable().scaledToFill()
                                    } placeholder: {
                                        Circle().fill(Color.telefamRed.opacity(0.18))
                                    }
                                    .frame(width: 46, height: 46)
                                    .clipShape(Circle())
                                } else {
                                    Circle()
                                        .fill(Color.telefamRed.opacity(0.18))
                                        .frame(width: 46, height: 46)
                                        .overlay(
                                            Text(req.initialLetter)
                                                .font(.inter(16, weight: .bold))
                                                .foregroundColor(.telefamRed)
                                        )
                                }
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(req.effectiveDisplayName)
                                        .font(.inter(15, weight: .bold))
                                        .lineLimit(1)
                                    Text("@\(req.peerUsername)")
                                        .font(.inter(12, weight: .regular))
                                        .foregroundColor(.secondary)
                                        .lineLimit(1)
                                    if !req.lastMessagePreview.isEmpty {
                                        Text(req.lastMessagePreview)
                                            .font(.inter(13, weight: .regular))
                                            .foregroundColor(.secondary)
                                            .lineLimit(2)
                                    }
                                }
                                Spacer()
                            }

                            HStack(spacing: 8) {
                                Button {
                                    perform(req.conversationId) { await store.acceptMessageRequest(req.conversationId) }
                                } label: {
                                    Text("Accept")
                                        .font(.inter(13, weight: .semibold))
                                        .foregroundColor(.white)
                                        .frame(maxWidth: .infinity, minHeight: 40)
                                        .background(Color.telefamRed)
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                                .disabled(busyId == req.conversationId)

                                Button {
                                    perform(req.conversationId) { await store.deleteMessageRequest(req.conversationId) }
                                } label: {
                                    Text("Delete")
                                        .font(.inter(13, weight: .semibold))
                                        .foregroundColor(.primary)
                                        .frame(maxWidth: .infinity, minHeight: 40)
                                        .background(Color.secondary.opacity(0.16))
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                                .disabled(busyId == req.conversationId)

                                Button {
                                    perform(req.conversationId) { await store.blockMessageRequest(req.conversationId) }
                                } label: {
                                    Text("Block")
                                        .font(.inter(13, weight: .semibold))
                                        .foregroundColor(.red)
                                        .frame(maxWidth: .infinity, minHeight: 40)
                                        .background(Color.red.opacity(0.12))
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                                .disabled(busyId == req.conversationId)
                            }
                        }
                        .padding(.vertical, 6)
                    }
                }
                .listStyle(.plain)
                .refreshable { await store.refreshMessageRequests() }
            }
        }
        .navigationTitle("Message Requests")
        .navigationBarTitleDisplayMode(.inline)
        .overlay(alignment: .bottom) {
            if let errorText {
                Text(errorText)
                    .font(.inter(13, weight: .semibold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 18)
                    .padding(.vertical, 10)
                    .background(Color.black.opacity(0.85))
                    .clipShape(Capsule())
                    .padding(.bottom, 16)
            }
        }
        .task { await store.refreshMessageRequests() }
    }

    private func perform(_ id: String, action: @escaping () async -> Bool) {
        guard busyId == nil else { return }
        busyId = id
        errorText = nil
        Task {
            let ok = await action()
            busyId = nil
            if !ok {
                errorText = "Request failed"
                DispatchQueue.main.asyncAfter(deadline: .now() + 2) { errorText = nil }
            }
        }
    }
}
