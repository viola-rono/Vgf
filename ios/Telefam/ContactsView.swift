import SwiftUI

struct ContactsView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient
    let ownerUserId: String
    let initialTab: ContactsTabOption
    let onUserTap: (ContactItemDTO) -> Void

    @State private var selectedTab: ContactsTabOption

    init(
        authClient: TelefamAuthClient,
        ownerUserId: String,
        initialTab: ContactsTabOption = .all,
        onUserTap: @escaping (ContactItemDTO) -> Void = { _ in }
    ) {
        self.authClient = authClient
        self.ownerUserId = ownerUserId
        self.initialTab = initialTab
        self.onUserTap = onUserTap
        _selectedTab = State(initialValue: initialTab)
    }

    @State private var selectedSort: ContactsSortOption = .default
    @State private var searchQuery: String = ""
    @State private var users: [ContactItemDTO] = []
    @State private var isLoading: Bool = false
    @State private var isLoadingMore: Bool = false
    @State private var hasMore: Bool = false
    @State private var nextOffset: Int?
    @State private var errorKind: AuthErrorKind?
    @State private var pendingUserIds: Set<String> = []
    @State private var showSortSheet: Bool = false
    @State private var searchDebounceTask: Task<Void, Never>?

    private var screenBg: Color {
        scheme == .dark ? Color.telefamDarkBg : Color.white
    }

    private var cardFill: Color {
        scheme == .dark ? Color(red: 0.067, green: 0.067, blue: 0.082) : Color(red: 0.957, green: 0.961, blue: 0.973)
    }

    private var cardBorder: Color {
        scheme == .dark ? Color(red: 0.157, green: 0.157, blue: 0.188) : Color(red: 0.855, green: 0.867, blue: 0.898)
    }

    private var mutedText: Color {
        scheme == .dark ? Color(white: 0.63) : Color(white: 0.39)
    }

    var body: some View {
        VStack(spacing: 0) {
            // Horizontal filter strip matching uploaded reference screenshot
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(ContactsTabOption.allCases) { tab in
                        let selected = selectedTab == tab
                        Button {
                            selectTab(tab)
                        } label: {
                            VStack(spacing: 5) {
                                Image(systemName: tab.systemIcon)
                                    .font(.system(size: 18, weight: .medium))
                                Text(tab.label)
                                    .font(.inter(12, weight: selected ? .semibold : .medium))
                                    .lineLimit(1)
                            }
                            .foregroundColor(selected ? .white : .primary)
                            .padding(.horizontal, 14)
                            .padding(.vertical, 10)
                            .frame(minWidth: 66, minHeight: 62)
                            .background(selected ? Color.telefamRed : cardFill)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .stroke(selected ? Color.telefamRed : cardBorder, lineWidth: 1)
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(tab.label)
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)
            }

            if selectedTab.isComingSoon {
                Spacer()
                VStack(spacing: 14) {
                    ZStack {
                        Circle()
                            .fill(Color.telefamRed.opacity(scheme == .dark ? 0.14 : 0.10))
                            .overlay(Circle().stroke(Color.telefamRed.opacity(0.28), lineWidth: 1))
                            .frame(width: 68, height: 68)
                        Image(systemName: selectedTab.systemIcon)
                            .font(.system(size: 26, weight: .medium))
                            .foregroundColor(.telefamRed)
                    }
                    Text(selectedTab.label)
                        .font(.inter(22, weight: .bold))
                    Text("Coming Soon")
                        .font(.inter(15, weight: .medium))
                        .foregroundColor(.secondary)
                }
                Spacer()
            } else {
                // Search pill + circular sort/filter button
                HStack(spacing: 10) {
                    HStack(spacing: 10) {
                        Image(systemName: "magnifyingglass")
                            .foregroundColor(mutedText)
                            .font(.system(size: 16, weight: .medium))
                        TextField("Search users, groups or channels…", text: $searchQuery)
                            .font(.inter(14))
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled(true)
                            .onChange(of: searchQuery) { newValue in
                                let clamped = String(newValue.prefix(64))
                                if clamped != newValue { searchQuery = clamped }
                                handleSearchChanged(clamped)
                            }
                        if !searchQuery.isEmpty {
                            Button {
                                searchQuery = ""
                                handleSearchChanged("")
                            } label: {
                                Image(systemName: "xmark")
                                    .font(.system(size: 13, weight: .semibold))
                                    .foregroundColor(mutedText)
                                    .frame(minWidth: 32, minHeight: 32)
                            }
                            .accessibilityLabel("Clear search")
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(minHeight: 48)
                    .background(cardFill)
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(cardBorder, lineWidth: 1))

                    Button {
                        showSortSheet = true
                    } label: {
                        ZStack {
                            Circle()
                                .fill(cardFill)
                                .overlay(Circle().stroke(cardBorder, lineWidth: 1))
                                .frame(width: 48, height: 48)
                            Image(systemName: "slider.horizontal.3")
                                .font(.system(size: 17, weight: .medium))
                                .foregroundColor(.primary)
                        }
                    }
                    .accessibilityLabel("Sort and filter")
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 6)

                // Section header
                HStack {
                    Text(selectedTab == .all ? "Discover People" : selectedTab.label)
                        .font(.inter(18, weight: .semibold))
                        .foregroundColor(.primary)
                    Spacer()
                    Button {
                        showSortSheet = true
                    } label: {
                        HStack(spacing: 4) {
                            Text("Sort by: \(selectedSort.label)")
                                .font(.inter(13, weight: .medium))
                                .foregroundColor(mutedText)
                            Image(systemName: "chevron.down")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundColor(mutedText)
                        }
                        .frame(minHeight: 48)
                    }
                }
                .padding(.horizontal, 16)

                if let errorKind, errorKind != .noInternet {
                    HStack {
                        Text(errorKind.message)
                            .font(.inter(12, weight: .medium))
                            .foregroundColor(scheme == .dark ? Color(red: 1, green: 0.70, blue: 0.74) : .telefamRedDeep)
                        Spacer()
                        Button("Retry") {
                            Task { await reloadContacts(offset: 0) }
                        }
                        .font(.inter(13, weight: .semibold))
                        .foregroundColor(.telefamRed)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color.telefamRed.opacity(scheme == .dark ? 0.16 : 0.09))
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .padding(.horizontal, 16)
                    .padding(.bottom, 6)
                }

                // Pull-to-refresh list of registered users (no row navigation yet)
                List {
                    if isLoading && users.isEmpty {
                        HStack {
                            Spacer()
                            ProgressView().tint(.telefamRed)
                            Spacer()
                        }
                        .listRowBackground(screenBg)
                        .listRowSeparator(.hidden)
                        .padding(.vertical, 48)
                    } else if users.isEmpty {
                        VStack(spacing: 12) {
                            ZStack {
                                Circle()
                                    .fill(cardFill)
                                    .frame(width: 64, height: 64)
                                Image(systemName: authClient.isOnline ? "person.2" : "wifi.slash")
                                    .font(.system(size: 24))
                                    .foregroundColor(mutedText)
                            }
                            Text("No users found")
                                .font(.inter(16, weight: .semibold))
                            Button("Retry") {
                                Task { await reloadContacts(offset: 0) }
                            }
                            .font(.inter(14, weight: .semibold))
                            .foregroundColor(.telefamRed)
                            .frame(minHeight: 44)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 56)
                        .listRowBackground(screenBg)
                        .listRowSeparator(.hidden)
                    } else {
                        ForEach(users) { user in
                            ContactUserRowView(
                                user: user,
                                isDark: scheme == .dark,
                                mutedText: mutedText,
                                isBusy: pendingUserIds.contains(user.userId),
                                onUserTap: { onUserTap(user) },
                                onFollowTap: { toggleFollow(user) }
                            )
                            .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 16))
                            .listRowBackground(screenBg)
                            .listRowSeparator(.hidden)
                            .onAppear {
                                if user.id == users.last?.id, hasMore, !isLoadingMore, let offset = nextOffset {
                                    Task { await reloadContacts(offset: offset) }
                                }
                            }
                        }
                        if isLoadingMore {
                            HStack {
                                Spacer()
                                ProgressView().tint(.telefamRed)
                                Spacer()
                            }
                            .listRowBackground(screenBg)
                            .listRowSeparator(.hidden)
                        }
                    }
                }
                .listStyle(.plain)
                .scrollContentBackground(.hidden)
                .background(screenBg)
                .refreshable {
                    await reloadContacts(offset: 0)
                }
            }
        }
        .background(screenBg)
        .sheet(isPresented: $showSortSheet) {
            NavigationStack {
                List {
                    ForEach(ContactsSortOption.allCases) { option in
                        Button {
                            selectedSort = option
                            showSortSheet = false
                            users = authClient.contactsCache.loadUsers(
                                ownerUserId: ownerUserId,
                                tab: selectedTab,
                                sort: option,
                                query: searchQuery
                            )
                            Task { await reloadContacts(offset: 0) }
                        } label: {
                            HStack {
                                Image(systemName: option == .nearby ? "mappin.and.ellipse" : "slider.horizontal.3")
                                    .foregroundColor(option == selectedSort ? .telefamRed : mutedText)
                                Text(option.label)
                                    .foregroundColor(option == selectedSort ? .telefamRed : .primary)
                                    .font(.inter(15, weight: option == selectedSort ? .semibold : .medium))
                                Spacer()
                                if option == selectedSort {
                                    Image(systemName: "checkmark")
                                        .foregroundColor(.telefamRed)
                                }
                            }
                            .frame(minHeight: 44)
                        }
                    }
                }
                .navigationTitle("Sort")
                .navigationBarTitleDisplayMode(.inline)
            }
            .presentationDetents([.height(280)])
        }
        .task {
            // Instant offline-first read from encrypted cache before live refresh
            users = authClient.contactsCache.loadUsers(
                ownerUserId: ownerUserId,
                tab: selectedTab,
                sort: selectedSort,
                query: searchQuery
            )
            await reloadContacts(offset: 0)
        }
    }

    private func selectTab(_ tab: ContactsTabOption) {
        guard selectedTab != tab else { return }
        selectedTab = tab
        errorKind = nil
        if tab.isComingSoon { return }
        users = authClient.contactsCache.loadUsers(
            ownerUserId: ownerUserId,
            tab: tab,
            sort: selectedSort,
            query: searchQuery
        )
        Task { await reloadContacts(offset: 0) }
    }

    private func handleSearchChanged(_ query: String) {
        searchDebounceTask?.cancel()
        if selectedTab.isComingSoon { return }
        let cached = authClient.contactsCache.loadUsers(
            ownerUserId: ownerUserId,
            tab: selectedTab,
            sort: selectedSort,
            query: query
        )
        if !cached.isEmpty || !authClient.isOnline {
            users = cached
        }
        searchDebounceTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            await reloadContacts(offset: 0)
        }
    }

    private func reloadContacts(offset: Int) async {
        guard !selectedTab.isComingSoon, !ownerUserId.isEmpty else { return }
        if offset == 0 {
            if users.isEmpty { isLoading = true }
            errorKind = nil
        } else {
            isLoadingMore = true
        }
        await authClient.flushPendingContactsIfNeeded(ownerUserId: ownerUserId)
        let res = await authClient.fetchContacts(
            ownerUserId: ownerUserId,
            tab: selectedTab,
            sort: selectedSort,
            query: searchQuery,
            offset: offset,
            limit: 30
        )
        isLoading = false
        isLoadingMore = false
        switch res {
        case .success(let page):
            if offset == 0 {
                users = page.items
            } else {
                let existingIds = Set(users.map(\.userId))
                users.append(contentsOf: page.items.filter { !existingIds.contains($0.userId) })
            }
            hasMore = page.hasMore
            nextOffset = page.nextOffset
            errorKind = nil
        case .failure(let kind):
            errorKind = kind
        }
    }

    private func toggleFollow(_ user: ContactItemDTO) {
        guard !pendingUserIds.contains(user.userId) else { return }
        let prevStatus = user.relationshipStatus
        let action = prevStatus.nextAction
        let optimistic = prevStatus.applyingOptimistic(action: action)

        pendingUserIds.insert(user.userId)
        updateLocalUserStatus(userId: user.userId, status: optimistic)

        Task {
            let result = await authClient.toggleFollow(ownerUserId: ownerUserId, target: user)
            pendingUserIds.remove(user.userId)
            switch result {
            case .success(let confirmedStatus):
                updateLocalUserStatus(userId: user.userId, status: confirmedStatus)
            case .failure(let kind):
                updateLocalUserStatus(userId: user.userId, status: prevStatus)
                errorKind = kind
            }
        }
    }

    private func updateLocalUserStatus(userId: String, status: RelationshipStatus) {
        if let idx = users.firstIndex(where: { $0.userId == userId }) {
            users[idx].relationship = status.rawValue
        }
    }
}

private struct ContactUserRowView: View {
    let user: ContactItemDTO
    let isDark: Bool
    let mutedText: Color
    let isBusy: Bool
    let onUserTap: () -> Void
    let onFollowTap: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onUserTap) {
                HStack(spacing: 12) {
                    ZStack {
                        Circle()
                            .fill(
                                LinearGradient(
                                    colors: [.telefamRedBright, .telefamRed, .telefamRedDeep],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                            )
                        if let url = user.usableSignedAvatarURL() {
                            AsyncImage(url: url) { phase in
                                switch phase {
                                case .success(let image):
                                    image.resizable().scaledToFill()
                                default:
                                    initialText
                                }
                            }
                        } else {
                            initialText
                        }
                    }
                    .frame(width: 48, height: 48)
                    .clipShape(Circle())

                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 4) {
                            Text(user.effectiveDisplayName)
                                .font(.inter(15.5, weight: .medium))
                                .foregroundColor(.primary)
                                .lineLimit(1)
                            if let nick = user.nickname?.trimmingCharacters(in: .whitespacesAndNewlines), !nick.isEmpty {
                                Image(systemName: "tag")
                                    .font(.system(size: 11, weight: .medium))
                                    .foregroundColor(mutedText)
                            }
                        }
                        Text("@\(user.username)")
                            .font(.inter(13))
                            .foregroundColor(mutedText)
                            .lineLimit(1)
                    }

                    Spacer(minLength: 8)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(user.effectiveDisplayName)

            Button(action: onFollowTap) {
                pillContent
                    .padding(.horizontal, 14)
                    .frame(minHeight: 38)
                    .background(pillBackground)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 10, style: .continuous)
                            .stroke(pillBorder, lineWidth: user.relationshipStatus == .following ? 1 : 0)
                    )
                    .frame(minHeight: 48)
            }
            .buttonStyle(.plain)
            .disabled(isBusy)
        }
    }

    private var initialText: some View {
        Text(user.initialLetter)
            .font(.inter(20, weight: .semibold))
            .foregroundColor(.white)
    }

    @ViewBuilder
    private var pillContent: some View {
        let status = user.relationshipStatus
        let icon: String = (status == .friends || status == .following) ? "person.crop.circle.badge.checkmark" : "person.badge.plus"
        let title: String = {
            switch status {
            case .followBack: return "Follow Back"
            case .none: return "Follow"
            case .friends: return "Friends"
            case .following: return "Following"
            }
        }()
        let fg: Color = {
            if status == .following {
                return isDark ? .white : Color(red: 0.11, green: 0.11, blue: 0.14)
            }
            return .white
        }()
        HStack(spacing: 6) {
            Image(systemName: icon)
                .font(.system(size: 14, weight: .semibold))
            Text(title)
                .font(.inter(13.5, weight: .semibold))
                .lineLimit(1)
        }
        .foregroundColor(fg)
    }

    private var pillBackground: Color {
        switch user.relationshipStatus {
        case .followBack, .none: return .telefamRed
        case .friends: return .telefamSuccess
        case .following: return isDark ? Color(red: 0.10, green: 0.10, blue: 0.13) : Color(red: 0.95, green: 0.953, blue: 0.969)
        }
    }

    private var pillBorder: Color {
        isDark ? Color(red: 0.20, green: 0.20, blue: 0.25) : Color(red: 0.82, green: 0.835, blue: 0.87)
    }
}
