import SwiftUI
import PhotosUI
import UIKit

struct OwnerProfileView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient
    let ownerUserId: String
    let fallbackAvatar: UIImage?
    let onEditProfile: () -> Void
    let onOpenFollowers: () -> Void
    let onOpenFollowing: () -> Void
    let onAvatarUpdated: (UIImage) -> Void

    @State private var displayName: String = ""
    @State private var username: String = ""
    @State private var bio: String = ""
    @State private var isVerified: Bool = false
    @State private var followersCount: Int64 = 0
    @State private var followingCount: Int64 = 0
    @State private var backgrounds: [ProfileBackgroundDTO] = []
    @State private var backgroundImages: [String: UIImage] = [:]
    @State private var avatarImage: UIImage?
    @State private var selectedTab: OwnerContentTab = .posts

    @State private var isRefreshing: Bool = false
    @State private var isMutatingMedia: Bool = false
    @State private var errorMessage: String?

    @State private var avatarPickerItem: PhotosPickerItem?
    @State private var pendingAvatarCrop: UIImage?
    @State private var showAvatarCropSheet: Bool = false

    @State private var backgroundPickerItem: PhotosPickerItem?
    @State private var pendingBackgroundCrop: UIImage?
    @State private var showBackgroundCropSheet: Bool = false

    @State private var showBackgroundManager: Bool = false
    @State private var showSettingsSheet: Bool = false

    private var screenBg: Color {
        scheme == .dark ? Color.telefamDarkBg : Color.white
    }

    private var pillFill: Color {
        scheme == .dark ? Color(red: 0.08, green: 0.08, blue: 0.10) : Color(red: 0.96, green: 0.965, blue: 0.975)
    }

    private var pillBorder: Color {
        scheme == .dark ? Color.white.opacity(0.14) : Color.black.opacity(0.12)
    }

    private var mutedText: Color {
        scheme == .dark ? Color(white: 0.65) : Color(white: 0.40)
    }

    private var orderedBackgroundImages: [UIImage] {
        backgrounds
            .sorted { $0.sortOrder < $1.sortOrder }
            .compactMap { backgroundImages[$0.id] }
    }

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 0) {
                heroHeaderSection
                identityAndStatsSection
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                contentTabsSection
                    .padding(.top, 18)
                comingSoonGridSection
                    .padding(.horizontal, 16)
                    .padding(.top, 14)
                    .padding(.bottom, 28)
            }
        }
        .background(screenBg)
        .ignoresSafeArea(edges: .top)
        .refreshable {
            await refreshProfile(forcePull: true)
        }
        .task {
            hydrateFromEncryptedCache()
            await refreshProfile(forcePull: false)
        }
        .onChange(of: avatarPickerItem) { item in
            guard let item else { return }
            Task { await handlePickedAvatar(item) }
        }
        .onChange(of: backgroundPickerItem) { item in
            guard let item else { return }
            Task { await handlePickedBackground(item) }
        }
        .sheet(isPresented: $showAvatarCropSheet) {
            if let cropImage = pendingAvatarCrop {
                AvatarCropSheet(
                    sourceImage: cropImage,
                    onApply: { zoom, normX, normY in
                        showAvatarCropSheet = false
                        pendingAvatarCrop = nil
                        applyAvatarCrop(source: cropImage, zoom: zoom, offsetX: normX, offsetY: normY)
                    },
                    onCancel: {
                        showAvatarCropSheet = false
                        pendingAvatarCrop = nil
                    }
                )
            }
        }
        .sheet(isPresented: $showBackgroundCropSheet) {
            if let cropImage = pendingBackgroundCrop {
                BackgroundCropSheet(
                    sourceImage: cropImage,
                    onApply: { zoom, normX, normY in
                        showBackgroundCropSheet = false
                        pendingBackgroundCrop = nil
                        applyBackgroundCrop(source: cropImage, zoom: zoom, offsetX: normX, offsetY: normY)
                    },
                    onCancel: {
                        showBackgroundCropSheet = false
                        pendingBackgroundCrop = nil
                    }
                )
            }
        }
        .sheet(isPresented: $showBackgroundManager) {
            backgroundManagerSheet
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showSettingsSheet) {
            settingsComingSoonSheet
                .presentationDetents([.height(260)])
                .presentationDragIndicator(.visible)
        }
    }

    // MARK: - Hero Banner + Crimson Wave + Avatar Row

    private var heroHeaderSection: some View {
        ZStack(alignment: .bottomLeading) {
            VStack(spacing: 0) {
                ZStack(alignment: .top) {
                    ParticleCarouselBannerView(photos: orderedBackgroundImages)
                        .frame(maxWidth: .infinity)
                        .frame(height: 228)
                        .clipShape(HeroBannerBottomCurveShape())

                    CurvedCrimsonTopWaveShape()
                        .fill(
                            LinearGradient(
                                colors: [.telefamRedDeep, .telefamRed, .telefamRedBright],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            )
                        )
                        .frame(maxWidth: .infinity)
                        .frame(height: 92)
                        .allowsHitTesting(false)

                    // Change Background button bottom-right inside banner
                    VStack {
                        Spacer()
                        HStack {
                            Spacer()
                            Button {
                                showBackgroundManager = true
                            } label: {
                                HStack(spacing: 7) {
                                    Image(systemName: "camera")
                                        .font(.system(size: 14, weight: .semibold))
                                    Text("Change\nBackground")
                                        .font(.inter(11, weight: .semibold))
                                        .lineLimit(2)
                                        .multilineTextAlignment(.leading)
                                }
                                .foregroundColor(.white)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 7)
                                .frame(minHeight: 48)
                                .background(Color.black.opacity(0.62))
                                .clipShape(Capsule())
                                .overlay(Capsule().stroke(Color.white.opacity(0.22), lineWidth: 1))
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Change background")
                            .padding(.trailing, 14)
                            .padding(.bottom, 22)
                        }
                    }
                    .frame(height: 228)
                }

                // Spacer area for bottom half of overlapping avatar + Edit Profile / Settings pills
                HStack(spacing: 8) {
                    Spacer().frame(width: 118)
                    Spacer()

                    Button(action: onEditProfile) {
                        HStack(spacing: 6) {
                            Image(systemName: "pencil")
                                .font(.system(size: 14, weight: .semibold))
                            Text("Edit Profile")
                                .font(.inter(13, weight: .semibold))
                                .lineLimit(1)
                        }
                        .foregroundColor(.primary)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 38)
                        .background(pillFill)
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(pillBorder, lineWidth: 1))
                        .frame(minHeight: 48)
                    }
                    .buttonStyle(.plain)

                    Button {
                        showSettingsSheet = true
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "gearshape")
                                .font(.system(size: 14, weight: .semibold))
                            Text("Settings")
                                .font(.inter(13, weight: .semibold))
                                .lineLimit(1)
                        }
                        .foregroundColor(.primary)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 38)
                        .background(pillFill)
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(pillBorder, lineWidth: 1))
                        .frame(minHeight: 48)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 14)
                .padding(.top, 6)
            }

            // Overlapping avatar + 48pt camera button
            ZStack(alignment: .bottomTrailing) {
                Group {
                    if let img = avatarImage ?? fallbackAvatar {
                        Image(uiImage: img)
                            .resizable()
                            .scaledToFill()
                    } else {
                        ZStack {
                            Circle()
                                .fill(
                                    LinearGradient(
                                        colors: [.telefamRedBright, .telefamRed, .telefamRedDeep],
                                        startPoint: .topLeading,
                                        endPoint: .bottomTrailing
                                    )
                                )
                            if let initial = displayName.trimmingCharacters(in: .whitespaces).first {
                                Text(String(initial).uppercased())
                                    .font(.inter(38, weight: .bold))
                                    .foregroundColor(.white)
                            } else {
                                Image(systemName: "person.fill")
                                    .font(.system(size: 40))
                                    .foregroundColor(.white)
                            }
                        }
                    }
                }
                .frame(width: 108, height: 108)
                .clipShape(Circle())
                .overlay(Circle().stroke(screenBg, lineWidth: 4))
                .shadow(color: Color.black.opacity(0.20), radius: 8, y: 4)

                PhotosPicker(selection: $avatarPickerItem, matching: .images, photoLibrary: .shared()) {
                    ZStack {
                        Circle()
                            .fill(screenBg)
                            .frame(width: 36, height: 36)
                            .shadow(color: Color.black.opacity(0.16), radius: 4, y: 2)
                        Image(systemName: "camera.fill")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundColor(.primary)
                    }
                    .frame(width: 48, height: 48)
                }
                .accessibilityLabel("Change profile photo")
                .offset(x: 8, y: 8)
            }
            .padding(.leading, 16)
            .padding(.bottom, 6)
        }
    }

    // MARK: - Identity, Verified Badge, Bio, Counts, Share

    private var identityAndStatsSection: some View {
        VStack(alignment: .leading, spacing: 6) {
            if let errorMessage {
                HStack(spacing: 8) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.system(size: 12))
                        .foregroundColor(.telefamRed)
                    Text(errorMessage)
                        .font(.inter(12, weight: .medium))
                        .foregroundColor(scheme == .dark ? Color(red: 1, green: 0.72, blue: 0.75) : .telefamRedDeep)
                    Spacer()
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(Color.telefamRed.opacity(scheme == .dark ? 0.16 : 0.09))
                .clipShape(RoundedRectangle(cornerRadius: 10))
                .padding(.bottom, 4)
            }

            HStack(spacing: 6) {
                Text(displayName.isEmpty ? " " : displayName)
                    .font(.inter(23, weight: .bold))
                    .foregroundColor(.primary)
                    .lineLimit(1)
                if isVerified {
                    Image(systemName: "checkmark.seal.fill")
                        .font(.system(size: 19, weight: .semibold))
                        .foregroundColor(Color(red: 0.114, green: 0.608, blue: 0.941))
                        .accessibilityLabel("Verified")
                }
                if isMutatingMedia || isRefreshing {
                    ProgressView()
                        .scaleEffect(0.75)
                        .tint(.telefamRed)
                }
            }

            if !username.isEmpty {
                Text("@\(username)")
                    .font(.inter(14, weight: .medium))
                    .foregroundColor(mutedText)
            }

            if !bio.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                HStack(alignment: .top, spacing: 6) {
                    Text("\u{201C}")
                        .font(.system(size: 26, weight: .bold, design: .serif))
                        .foregroundColor(.primary)
                        .offset(y: -4)
                    Text(bio)
                        .font(.inter(14, weight: .regular))
                        .foregroundColor(.primary.opacity(0.92))
                        .lineSpacing(3)
                }
                .padding(.top, 4)
            }

            HStack(alignment: .center, spacing: 0) {
                Button(action: onOpenFollowers) {
                    VStack(alignment: .center, spacing: 1) {
                        Text(OwnerProfileSecurity.formatCompactCount(followersCount))
                            .font(.inter(19, weight: .bold))
                            .foregroundColor(.primary)
                        Text("Followers")
                            .font(.inter(12.5, weight: .medium))
                            .foregroundColor(mutedText)
                    }
                    .frame(minWidth: 74, minHeight: 48)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Followers")

                Rectangle()
                    .fill(pillBorder)
                    .frame(width: 1, height: 32)
                    .padding(.horizontal, 12)

                Button(action: onOpenFollowing) {
                    VStack(alignment: .center, spacing: 1) {
                        Text(OwnerProfileSecurity.formatCompactCount(followingCount))
                            .font(.inter(19, weight: .bold))
                            .foregroundColor(.primary)
                        Text("Following")
                            .font(.inter(12.5, weight: .medium))
                            .foregroundColor(mutedText)
                    }
                    .frame(minWidth: 74, minHeight: 48)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Following")

                Spacer(minLength: 10)

                if let shareURL = OwnerProfileSecurity.shareProfileURL(username: username) {
                    ShareLink(item: shareURL) {
                        HStack(spacing: 7) {
                            Image(systemName: "square.and.arrow.up")
                                .font(.system(size: 14, weight: .semibold))
                            Text("Share Profile")
                                .font(.inter(14, weight: .bold))
                                .lineLimit(1)
                        }
                        .foregroundColor(.white)
                        .padding(.horizontal, 18)
                        .frame(minHeight: 44)
                        .background(
                            LinearGradient(
                                colors: [.telefamRedBright, .telefamRed],
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                        )
                        .clipShape(Capsule())
                        .shadow(color: .telefamRed.opacity(0.35), radius: 8, y: 4)
                    }
                    .frame(minHeight: 48)
                    .accessibilityLabel("Share profile")
                }
            }
            .padding(.top, 10)
        }
    }

    // MARK: - Content Tabs & Coming Soon Grid

    private var contentTabsSection: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(OwnerContentTab.allCases) { tab in
                    let isSelected = selectedTab == tab
                    Button {
                        withAnimation(.easeInOut(duration: 0.18)) {
                            selectedTab = tab
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: tab.systemIcon)
                                .font(.system(size: 14, weight: .semibold))
                            Text(tab.label)
                                .font(.inter(13.5, weight: .semibold))
                                .lineLimit(1)
                        }
                        .foregroundColor(isSelected ? .white : .primary)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 38)
                        .background(isSelected ? Color.telefamRed : pillFill)
                        .clipShape(Capsule())
                        .overlay(
                            Capsule().stroke(isSelected ? Color.telefamRed : pillBorder, lineWidth: 1)
                        )
                        .frame(minHeight: 48)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(tab.label)
                }
            }
            .padding(.horizontal, 16)
        }
    }

    private var comingSoonGridSection: some View {
        let columns = [
            GridItem(.flexible(), spacing: 8),
            GridItem(.flexible(), spacing: 8),
            GridItem(.flexible(), spacing: 8)
        ]
        return LazyVGrid(columns: columns, spacing: 8) {
            ForEach(0..<6, id: \.self) { _ in
                ZStack {
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(
                            LinearGradient(
                                colors: [
                                    Color(red: 0.125, green: 0.125, blue: 0.155),
                                    Color(red: 0.065, green: 0.065, blue: 0.085)
                                ],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .stroke(Color.white.opacity(0.08), lineWidth: 1)
                        )

                    VStack(spacing: 6) {
                        Image(systemName: "play.rectangle.fill")
                            .font(.system(size: 24, weight: .medium))
                            .foregroundColor(.white.opacity(0.92))
                        Text("Coming Soon")
                            .font(.inter(11.5, weight: .bold))
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Capsule()
                            .fill(Color.telefamRed)
                            .frame(width: 58, height: 2.5)
                    }
                    .padding(.horizontal, 4)
                }
                .aspectRatio(0.84, contentMode: .fit)
                .accessibilityLabel("Coming soon")
            }
        }
    }

    // MARK: - Sheets

    private var backgroundManagerSheet: some View {
        NavigationStack {
            VStack(spacing: 12) {
                HStack {
                    Text("\(backgrounds.count)/\(OwnerProfileEncryptedStore.maxBackgrounds)")
                        .font(.inter(14, weight: .semibold))
                        .foregroundColor(mutedText)
                    Spacer()
                    PhotosPicker(selection: $backgroundPickerItem, matching: .images, photoLibrary: .shared()) {
                        HStack(spacing: 6) {
                            Image(systemName: "photo.badge.plus")
                                .font(.system(size: 14, weight: .semibold))
                            Text("Add Photo")
                                .font(.inter(13.5, weight: .semibold))
                        }
                        .foregroundColor(.white)
                        .padding(.horizontal, 14)
                        .frame(minHeight: 40)
                        .background(backgrounds.count < OwnerProfileEncryptedStore.maxBackgrounds ? Color.telefamRed : Color.secondary.opacity(0.4))
                        .clipShape(Capsule())
                    }
                    .disabled(backgrounds.count >= OwnerProfileEncryptedStore.maxBackgrounds || isMutatingMedia)
                    .frame(minHeight: 48)
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)

                if backgrounds.isEmpty {
                    Spacer()
                    VStack(spacing: 12) {
                        ScenicBackgroundView()
                            .frame(width: 240, height: 135)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        Text("Backgrounds")
                            .font(.inter(16, weight: .semibold))
                    }
                    Spacer()
                } else {
                    List {
                        ForEach(Array(backgrounds.sorted { $0.sortOrder < $1.sortOrder }.enumerated()), id: \.element.id) { index, item in
                            HStack(spacing: 12) {
                                Group {
                                    if let img = backgroundImages[item.id] {
                                        Image(uiImage: img)
                                            .resizable()
                                            .scaledToFill()
                                    } else {
                                        Color.secondary.opacity(0.2)
                                    }
                                }
                                .frame(width: 96, height: 54)
                                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                                Spacer()

                                Button {
                                    moveBackground(at: index, by: -1)
                                } label: {
                                    Image(systemName: "arrow.up")
                                        .frame(width: 44, height: 44)
                                }
                                .disabled(index == 0 || isMutatingMedia)
                                .buttonStyle(.plain)
                                .accessibilityLabel("Move up")

                                Button {
                                    moveBackground(at: index, by: 1)
                                } label: {
                                    Image(systemName: "arrow.down")
                                        .frame(width: 44, height: 44)
                                }
                                .disabled(index == backgrounds.count - 1 || isMutatingMedia)
                                .buttonStyle(.plain)
                                .accessibilityLabel("Move down")

                                Button {
                                    deleteBackground(item)
                                } label: {
                                    Image(systemName: "trash")
                                        .foregroundColor(.telefamRed)
                                        .frame(width: 44, height: 44)
                                }
                                .disabled(isMutatingMedia)
                                .buttonStyle(.plain)
                                .accessibilityLabel("Delete background")
                            }
                            .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 6, trailing: 12))
                        }
                    }
                    .listStyle(.plain)
                }
            }
            .navigationTitle("Backgrounds")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { showBackgroundManager = false }
                        .foregroundColor(.telefamRed)
                }
            }
        }
    }

    private var settingsComingSoonSheet: some View {
        VStack(spacing: 14) {
            ZStack {
                Circle()
                    .fill(Color.telefamRed.opacity(scheme == .dark ? 0.16 : 0.10))
                    .overlay(Circle().stroke(Color.telefamRed.opacity(0.28), lineWidth: 1))
                    .frame(width: 64, height: 64)
                Image(systemName: "gearshape")
                    .font(.system(size: 26, weight: .medium))
                    .foregroundColor(.telefamRed)
            }
            Text("Settings")
                .font(.inter(21, weight: .bold))
            Text("Coming Soon")
                .font(.inter(15, weight: .medium))
                .foregroundColor(.secondary)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    // MARK: - Data & Offline-First Sync

    private func hydrateFromEncryptedCache() {
        guard !ownerUserId.isEmpty else { return }
        if let cached = authClient.ownerProfileStore.readProfile(ownerUserId: ownerUserId) {
            displayName = cached.displayName
            username = cached.username
            bio = cached.bio
            isVerified = cached.isVerified
            followersCount = cached.followersCount
            followingCount = cached.followingCount
            backgrounds = cached.backgrounds.sorted { $0.sortOrder < $1.sortOrder }

            for item in backgrounds {
                let blobKey = item.localKey ?? OwnerProfileEncryptedStore.bgBlobKey(for: item.id)
                if let data = authClient.ownerProfileStore.readEncryptedBlob(ownerUserId: ownerUserId, blobKey: blobKey),
                   let img = UIImage(data: data) {
                    backgroundImages[item.id] = img
                }
            }
        }
        if let avatarData = authClient.ownerProfileStore.readEncryptedBlob(
            ownerUserId: ownerUserId,
            blobKey: OwnerProfileEncryptedStore.avatarBlobKey
        ), let img = UIImage(data: avatarData) {
            avatarImage = img
        }
    }

    private func refreshProfile(forcePull: Bool) async {
        guard !ownerUserId.isEmpty else { return }
        if forcePull { isRefreshing = true }
        defer { isRefreshing = false }

        await authClient.flushPendingProfileIfNeeded(ownerUserId: ownerUserId)
        let res = await authClient.fetchProfile()
        switch res {
        case .success(let dto):
            displayName = dto.displayName
            username = dto.username
            bio = dto.bio
            isVerified = dto.isVerified ?? false
            followersCount = dto.followersCount ?? 0
            followingCount = dto.followingCount ?? 0
            let serverBgs = (dto.backgroundPhotos ?? []).sorted { $0.sortOrder < $1.sortOrder }
            backgrounds = serverBgs
            errorMessage = nil

            let cached = CachedOwnerProfilePayload(
                ownerUserId: ownerUserId,
                displayName: dto.displayName,
                username: dto.username,
                dateOfBirth: dto.dateOfBirth,
                gender: dto.gender,
                bio: dto.bio,
                avatarUrl: dto.avatarUrl,
                profileCompleted: dto.profileCompleted,
                isVerified: dto.isVerified ?? false,
                followersCount: dto.followersCount ?? 0,
                followingCount: dto.followingCount ?? 0,
                backgrounds: serverBgs,
                updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
            )
            authClient.ownerProfileStore.saveProfile(ownerUserId: ownerUserId, profile: cached)

            if let avatarData = await authClient.downloadSignedImageData(from: dto.avatarUrl),
               let img = UIImage(data: avatarData) {
                authClient.ownerProfileStore.saveEncryptedBlob(
                    ownerUserId: ownerUserId,
                    blobKey: OwnerProfileEncryptedStore.avatarBlobKey,
                    data: avatarData
                )
                avatarImage = img
                onAvatarUpdated(img)
            }

            for item in serverBgs {
                let blobKey = OwnerProfileEncryptedStore.bgBlobKey(for: item.id)
                if let bgData = await authClient.downloadSignedImageData(from: item.url),
                   let img = UIImage(data: bgData) {
                    authClient.ownerProfileStore.saveEncryptedBlob(
                        ownerUserId: ownerUserId,
                        blobKey: blobKey,
                        data: bgData
                    )
                    backgroundImages[item.id] = img
                }
            }
        case .failure(.noInternet):
            errorMessage = nil
        case .failure(let kind):
            if forcePull { errorMessage = kind.message }
        }
    }

    private func handlePickedAvatar(_ item: PhotosPickerItem) async {
        defer { avatarPickerItem = nil }
        guard let data = try? await item.loadTransferable(type: Data.self) else {
            errorMessage = ImageProcessError.decodeFailed.message
            return
        }
        let mime = item.supportedContentTypes.first?.preferredMIMEType
        let ext = item.supportedContentTypes.first?.preferredFilenameExtension
        switch ProfileImageProcessor.decodeIsolatedForCrop(data: data, declaredMime: mime, fileExtension: ext) {
        case .success(let image):
            pendingAvatarCrop = image
            showAvatarCropSheet = true
            errorMessage = nil
        case .failure(let err):
            errorMessage = err.message
        }
    }

    private func applyAvatarCrop(source: UIImage, zoom: CGFloat, offsetX: CGFloat, offsetY: CGFloat) {
        switch ProfileImageProcessor.cropAndReencode(
            source: source,
            zoom: zoom,
            normalizedOffsetX: offsetX,
            normalizedOffsetY: offsetY
        ) {
        case .success(let sanitized):
            avatarImage = sanitized.previewImage
            onAvatarUpdated(sanitized.previewImage)
            authClient.ownerProfileStore.saveEncryptedBlob(
                ownerUserId: ownerUserId,
                blobKey: OwnerProfileEncryptedStore.avatarBlobKey,
                data: sanitized.jpegData
            )
            errorMessage = nil
            Task {
                isMutatingMedia = true
                defer { isMutatingMedia = false }
                let res = await authClient.uploadAvatar(jpegData: sanitized.jpegData)
                if case .failure(.noInternet) = res {
                    authClient.ownerProfileStore.enqueueMutation(
                        ownerUserId: ownerUserId,
                        mutation: PendingOwnerProfileMutation(
                            id: UUID().uuidString,
                            type: OwnerProfileEncryptedStore.mutationUploadAvatar,
                            targetId: nil,
                            localBlobKey: OwnerProfileEncryptedStore.avatarBlobKey,
                            orderedIds: [],
                            createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                        )
                    )
                } else if case .failure(let kind) = res {
                    errorMessage = kind.message
                }
            }
        case .failure(let err):
            errorMessage = err.message
        }
    }

    private func handlePickedBackground(_ item: PhotosPickerItem) async {
        defer { backgroundPickerItem = nil }
        guard backgrounds.count < OwnerProfileEncryptedStore.maxBackgrounds else { return }
        guard let data = try? await item.loadTransferable(type: Data.self) else {
            errorMessage = ImageProcessError.decodeFailed.message
            return
        }
        let mime = item.supportedContentTypes.first?.preferredMIMEType
        let ext = item.supportedContentTypes.first?.preferredFilenameExtension
        switch ProfileImageProcessor.decodeIsolatedForCrop(data: data, declaredMime: mime, fileExtension: ext) {
        case .success(let image):
            pendingBackgroundCrop = image
            showBackgroundCropSheet = true
            errorMessage = nil
        case .failure(let err):
            errorMessage = err.message
        }
    }

    private func applyBackgroundCrop(source: UIImage, zoom: CGFloat, offsetX: CGFloat, offsetY: CGFloat) {
        guard backgrounds.count < OwnerProfileEncryptedStore.maxBackgrounds else { return }
        switch ProfileImageProcessor.cropAndReencodeBackground(
            source: source,
            zoom: zoom,
            normalizedOffsetX: offsetX,
            normalizedOffsetY: offsetY
        ) {
        case .success(let sanitized):
            let tempId = "pending_\(UUID().uuidString)"
            let blobKey = OwnerProfileEncryptedStore.bgBlobKey(for: tempId)
            authClient.ownerProfileStore.saveEncryptedBlob(
                ownerUserId: ownerUserId,
                blobKey: blobKey,
                data: sanitized.jpegData
            )
            let pendingItem = ProfileBackgroundDTO(
                id: tempId,
                url: nil,
                expiresAtEpochSec: 0,
                sortOrder: backgrounds.count,
                localKey: blobKey,
                isPendingUpload: true
            )
            backgrounds.append(pendingItem)
            backgroundImages[tempId] = sanitized.previewImage
            persistCachedBackgrounds()
            errorMessage = nil

            Task {
                isMutatingMedia = true
                defer { isMutatingMedia = false }
                let res = await authClient.uploadBackground(jpegData: sanitized.jpegData)
                switch res {
                case .success(let list):
                    backgrounds = list.items.sorted { $0.sortOrder < $1.sortOrder }
                    backgroundImages.removeValue(forKey: tempId)
                    authClient.ownerProfileStore.deleteBlobFile(ownerUserId: ownerUserId, blobKey: blobKey)
                    for item in backgrounds {
                        let key = OwnerProfileEncryptedStore.bgBlobKey(for: item.id)
                        if let bgData = await authClient.downloadSignedImageData(from: item.url),
                           let img = UIImage(data: bgData) {
                            authClient.ownerProfileStore.saveEncryptedBlob(ownerUserId: ownerUserId, blobKey: key, data: bgData)
                            backgroundImages[item.id] = img
                        }
                    }
                    persistCachedBackgrounds()
                case .failure(.noInternet), .failure(.rateLimited):
                    authClient.ownerProfileStore.enqueueMutation(
                        ownerUserId: ownerUserId,
                        mutation: PendingOwnerProfileMutation(
                            id: UUID().uuidString,
                            type: OwnerProfileEncryptedStore.mutationAddBackground,
                            targetId: tempId,
                            localBlobKey: blobKey,
                            orderedIds: [],
                            createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                        )
                    )
                case .failure(let kind):
                    backgrounds.removeAll { $0.id == tempId }
                    backgroundImages.removeValue(forKey: tempId)
                    authClient.ownerProfileStore.deleteBlobFile(ownerUserId: ownerUserId, blobKey: blobKey)
                    persistCachedBackgrounds()
                    errorMessage = kind.message
                }
            }
        case .failure(let err):
            errorMessage = err.message
        }
    }

    private func deleteBackground(_ target: ProfileBackgroundDTO) {
        let previous = backgrounds
        backgrounds.removeAll { $0.id == target.id }
        for i in backgrounds.indices {
            backgrounds[i] = ProfileBackgroundDTO(
                id: backgrounds[i].id,
                url: backgrounds[i].url,
                expiresAtEpochSec: backgrounds[i].expiresAtEpochSec,
                sortOrder: i,
                localKey: backgrounds[i].localKey,
                isPendingUpload: backgrounds[i].isPendingUpload
            )
        }
        backgroundImages.removeValue(forKey: target.id)
        persistCachedBackgrounds()

        if target.isPendingUpload {
            let blobKey = target.localKey ?? OwnerProfileEncryptedStore.bgBlobKey(for: target.id)
            authClient.ownerProfileStore.deleteBlobFile(ownerUserId: ownerUserId, blobKey: blobKey)
            return
        }

        Task {
            isMutatingMedia = true
            defer { isMutatingMedia = false }
            let res = await authClient.deleteBackground(photoId: target.id)
            switch res {
            case .success(let list):
                backgrounds = list.items.sorted { $0.sortOrder < $1.sortOrder }
                authClient.ownerProfileStore.deleteBlobFile(
                    ownerUserId: ownerUserId,
                    blobKey: OwnerProfileEncryptedStore.bgBlobKey(for: target.id)
                )
                persistCachedBackgrounds()
            case .failure(.noInternet), .failure(.rateLimited):
                authClient.ownerProfileStore.enqueueMutation(
                    ownerUserId: ownerUserId,
                    mutation: PendingOwnerProfileMutation(
                        id: UUID().uuidString,
                        type: OwnerProfileEncryptedStore.mutationDeleteBackground,
                        targetId: target.id,
                        localBlobKey: nil,
                        orderedIds: [],
                        createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                    )
                )
            case .failure(let kind):
                backgrounds = previous
                hydrateFromEncryptedCache()
                errorMessage = kind.message
            }
        }
    }

    private func moveBackground(at index: Int, by delta: Int) {
        var sorted = backgrounds.sorted { $0.sortOrder < $1.sortOrder }
        let targetIndex = index + delta
        guard sorted.indices.contains(index), sorted.indices.contains(targetIndex) else { return }
        sorted.swapAt(index, targetIndex)
        backgrounds = sorted.enumerated().map { idx, item in
            ProfileBackgroundDTO(
                id: item.id,
                url: item.url,
                expiresAtEpochSec: item.expiresAtEpochSec,
                sortOrder: idx,
                localKey: item.localKey,
                isPendingUpload: item.isPendingUpload
            )
        }
        persistCachedBackgrounds()

        let remoteIds = backgrounds.filter { !$0.isPendingUpload }.map(\.id)
        guard !remoteIds.isEmpty, remoteIds.count == backgrounds.count else { return }

        Task {
            let res = await authClient.reorderBackgrounds(orderedIds: remoteIds)
            switch res {
            case .success(let list):
                backgrounds = list.items.sorted { $0.sortOrder < $1.sortOrder }
                persistCachedBackgrounds()
            case .failure(.noInternet), .failure(.rateLimited):
                authClient.ownerProfileStore.enqueueMutation(
                    ownerUserId: ownerUserId,
                    mutation: PendingOwnerProfileMutation(
                        id: UUID().uuidString,
                        type: OwnerProfileEncryptedStore.mutationReorderBackgrounds,
                        targetId: nil,
                        localBlobKey: nil,
                        orderedIds: remoteIds,
                        createdAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
                    )
                )
            case .failure(let kind):
                errorMessage = kind.message
            }
        }
    }

    private func persistCachedBackgrounds() {
        var current = authClient.ownerProfileStore.readProfile(ownerUserId: ownerUserId)
            ?? CachedOwnerProfilePayload(
                ownerUserId: ownerUserId,
                displayName: displayName,
                username: username,
                dateOfBirth: "",
                gender: "",
                bio: bio,
                avatarUrl: nil,
                profileCompleted: true,
                isVerified: isVerified,
                followersCount: followersCount,
                followingCount: followingCount,
                backgrounds: backgrounds,
                updatedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
            )
        current.backgrounds = backgrounds
        authClient.ownerProfileStore.saveProfile(ownerUserId: ownerUserId, profile: current)
    }
}

// MARK: - Curved Top & Bottom Banner Shapes

private struct CurvedCrimsonTopWaveShape: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        let w = rect.width
        let h = rect.height
        path.move(to: .zero)
        path.addLine(to: CGPoint(x: w, y: 0))
        path.addLine(to: CGPoint(x: w, y: h * 0.56))
        path.addCurve(
            to: CGPoint(x: w * 0.52, y: h * 0.62),
            control1: CGPoint(x: w * 0.84, y: h * 0.94),
            control2: CGPoint(x: w * 0.66, y: h * 0.42)
        )
        path.addCurve(
            to: CGPoint(x: 0, y: h * 0.68),
            control1: CGPoint(x: w * 0.34, y: h * 0.84),
            control2: CGPoint(x: w * 0.16, y: h * 0.96)
        )
        path.closeSubpath()
        return path
    }
}

private struct HeroBannerBottomCurveShape: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        let w = rect.width
        let h = rect.height
        path.move(to: .zero)
        path.addLine(to: CGPoint(x: w, y: 0))
        path.addLine(to: CGPoint(x: w, y: h * 0.96))
        path.addQuadCurve(
            to: CGPoint(x: w * 0.36, y: h * 0.90),
            control: CGPoint(x: w * 0.68, y: h * 1.02)
        )
        path.addQuadCurve(
            to: CGPoint(x: 0, y: h * 0.92),
            control: CGPoint(x: w * 0.16, y: h * 0.84)
        )
        path.closeSubpath()
        return path
    }
}

// MARK: - Procedural Animated Scenic Canvas (Default when 0 custom photos)

struct ScenicBackgroundView: View {
    private var reducedMotion: Bool {
        UIAccessibility.isReduceMotionEnabled
    }

    var body: some View {
        if reducedMotion {
            Canvas { context, size in
                drawScene(context: context, size: size, elapsed: 4.0)
            }
        } else {
            TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { timeline in
                Canvas { context, size in
                    let elapsed = timeline.date.timeIntervalSinceReferenceDate
                    drawScene(context: context, size: size, elapsed: elapsed)
                }
            }
        }
    }

    private func drawScene(context: GraphicsContext, size: CGSize, elapsed: TimeInterval) {
        let w = size.width
        let h = size.height
        let horizonY = h * 0.62

        // Animated sunrise cycle (slow rise + gentle breathing)
        let cycle = (sin(elapsed * 0.18 - .pi / 2) + 1.0) * 0.5
        let sunY = horizonY - h * (0.04 + cycle * 0.10)
        let sunX = w * 0.39

        // 1. Sunset / Sunrise Sky Gradient
        let skyGradient = Gradient(colors: [
            Color(red: 0.24, green: 0.12, blue: 0.38),
            Color(red: 0.68, green: 0.22, blue: 0.44),
            Color(red: 0.96, green: 0.52, blue: 0.24),
            Color(red: 1.00, green: 0.82, blue: 0.34)
        ])
        context.fill(
            Path(CGRect(x: 0, y: 0, width: w, height: horizonY + 8)),
            with: .linearGradient(skyGradient, startPoint: CGPoint(x: w * 0.5, y: 0), endPoint: CGPoint(x: w * 0.5, y: horizonY))
        )

        // 2. Glowing Sun
        let glowRadius = min(w, h) * (0.48 + cycle * 0.08)
        let glowGradient = Gradient(colors: [
            Color(red: 1.0, green: 0.95, blue: 0.68).opacity(0.95),
            Color(red: 1.0, green: 0.64, blue: 0.22).opacity(0.45),
            Color.clear
        ])
        context.fill(
            Path(ellipseIn: CGRect(x: sunX - glowRadius, y: sunY - glowRadius, width: glowRadius * 2, height: glowRadius * 2)),
            with: .radialGradient(glowGradient, center: CGPoint(x: sunX, y: sunY), startRadius: 2, endRadius: glowRadius)
        )
        let sunRadius = min(w, h) * 0.085
        context.fill(
            Path(ellipseIn: CGRect(x: sunX - sunRadius, y: sunY - sunRadius, width: sunRadius * 2, height: sunRadius * 2)),
            with: .color(Color(red: 1.0, green: 0.96, blue: 0.78))
        )

        // 3. Drifting Parallax Clouds
        drawCloudBand(context: context, size: size, elapsed: elapsed, yFrac: 0.26, speed: 6.0, tint: Color(red: 0.98, green: 0.58, blue: 0.38).opacity(0.55), widthFrac: 0.34)
        drawCloudBand(context: context, size: size, elapsed: elapsed, yFrac: 0.37, speed: 10.5, tint: Color(red: 0.48, green: 0.20, blue: 0.45).opacity(0.46), widthFrac: 0.42)
        drawCloudBand(context: context, size: size, elapsed: elapsed, yFrac: 0.19, speed: 3.5, tint: Color(red: 1.0, green: 0.80, blue: 0.48).opacity(0.40), widthFrac: 0.28)

        // 4. Far Mountain Ridge
        var farMtn = Path()
        farMtn.move(to: CGPoint(x: 0, y: horizonY))
        farMtn.addLine(to: CGPoint(x: w * 0.16, y: h * 0.49))
        farMtn.addLine(to: CGPoint(x: w * 0.34, y: h * 0.55))
        farMtn.addLine(to: CGPoint(x: w * 0.54, y: h * 0.46))
        farMtn.addLine(to: CGPoint(x: w * 0.73, y: h * 0.34))
        farMtn.addLine(to: CGPoint(x: w * 0.89, y: h * 0.42))
        farMtn.addLine(to: CGPoint(x: w, y: h * 0.38))
        farMtn.addLine(to: CGPoint(x: w, y: horizonY + 2))
        farMtn.closeSubpath()
        context.fill(
            farMtn,
            with: .linearGradient(
                Gradient(colors: [Color(red: 0.22, green: 0.24, blue: 0.48), Color(red: 0.36, green: 0.24, blue: 0.46)]),
                startPoint: CGPoint(x: w * 0.7, y: h * 0.34),
                endPoint: CGPoint(x: w * 0.7, y: horizonY)
            )
        )

        // Sunlit slope highlight
        var highlight = Path()
        highlight.move(to: CGPoint(x: w * 0.73, y: h * 0.34))
        highlight.addLine(to: CGPoint(x: w * 0.54, y: h * 0.46))
        highlight.addLine(to: CGPoint(x: w * 0.62, y: h * 0.48))
        highlight.addLine(to: CGPoint(x: w * 0.73, y: h * 0.38))
        highlight.closeSubpath()
        context.fill(highlight, with: .color(Color(red: 0.99, green: 0.74, blue: 0.36).opacity(0.28)))

        // 5. Shimmering Ocean / Lake
        let waterRect = CGRect(x: 0, y: horizonY, width: w, height: h - horizonY)
        context.fill(
            Path(waterRect),
            with: .linearGradient(
                Gradient(colors: [
                    Color(red: 0.98, green: 0.62, blue: 0.28),
                    Color(red: 0.74, green: 0.28, blue: 0.46),
                    Color(red: 0.22, green: 0.16, blue: 0.36)
                ]),
                startPoint: CGPoint(x: w * 0.5, y: horizonY),
                endPoint: CGPoint(x: w * 0.5, y: h)
            )
        )

        for i in 0..<14 {
            let t = CGFloat(i) / 14.0
            let ry = horizonY + 4 + t * (h - horizonY - 6)
            let shimmer = sin(elapsed * 2.2 + Double(i) * 1.1) * 8.0
            let barW = (w * 0.08 + t * w * 0.28)
            let rx = sunX - barW / 2 + CGFloat(shimmer)
            context.fill(
                Path(roundedRect: CGRect(x: rx, y: ry, width: barW, height: 2.2 + t * 1.5), cornerRadius: 2),
                with: .color(Color(red: 1.0, green: 0.88, blue: 0.46).opacity(0.55 - Double(t) * 0.30))
            )
        }

        // 6. Pine Forest Silhouettes (Left & Right framing banks)
        drawPineCluster(context: context, baseX: 0, baseY: h * 0.86, width: w * 0.24, height: h * 0.40, treeCount: 7, rightSide: false)
        drawPineCluster(context: context, baseX: w * 0.76, baseY: h * 0.90, width: w * 0.25, height: h * 0.42, treeCount: 8, rightSide: true)
    }

    private func drawCloudBand(
        context: GraphicsContext,
        size: CGSize,
        elapsed: TimeInterval,
        yFrac: CGFloat,
        speed: CGFloat,
        tint: Color,
        widthFrac: CGFloat
    ) {
        let w = size.width
        let h = size.height
        let cw = w * widthFrac
        let travel = w + cw * 1.6
        let offset = CGFloat(elapsed * Double(speed)).truncatingRemainder(dividingBy: travel)
        let x1 = offset - cw * 0.8
        let y = h * yFrac
        context.fill(Path(ellipseIn: CGRect(x: x1, y: y, width: cw, height: h * 0.09)), with: .color(tint))
        context.fill(Path(ellipseIn: CGRect(x: x1 + cw * 0.25, y: y - h * 0.035, width: cw * 0.55, height: h * 0.08)), with: .color(tint.opacity(0.85)))
    }

    private func drawPineCluster(
        context: GraphicsContext,
        baseX: CGFloat,
        baseY: CGFloat,
        width: CGFloat,
        height: CGFloat,
        treeCount: Int,
        rightSide: Bool
    ) {
        let darkPine = Color(red: 0.07, green: 0.09, blue: 0.08)
        for i in 0..<treeCount {
            let frac = CGFloat(i) / CGFloat(max(1, treeCount - 1))
            let x = baseX + frac * width
            let scale = rightSide ? (0.45 + frac * 0.65) : (1.10 - frac * 0.65)
            let th = height * scale
            let tw = max(14, width * 0.24 * scale)

            var tree = Path()
            tree.move(to: CGPoint(x: x, y: baseY - th))
            tree.addLine(to: CGPoint(x: x - tw * 0.5, y: baseY))
            tree.addLine(to: CGPoint(x: x + tw * 0.5, y: baseY))
            tree.closeSubpath()
            context.fill(tree, with: .color(darkPine))
        }
        // Ground bank
        context.fill(
            Path(CGRect(x: baseX, y: baseY - 6, width: width + 8, height: 80)),
            with: .color(darkPine)
        )
    }
}

// MARK: - 5-Second Exact-Pixel Particle Carousel

private struct PixelParticle {
    let startX: Float
    let startY: Float
    let velX: Float
    let velY: Float
    let color: Color
    let delay: Float
}

private enum IosParticleDensity {
    static func selectGrid() -> (cols: Int, rows: Int) {
        let ramGB = Double(ProcessInfo.processInfo.physicalMemory) / 1_073_741_824.0
        if ramGB <= 3.1 { return (28, 16) }   // 448 particles
        if ramGB <= 4.5 { return (40, 22) }   // 880 particles
        return (50, 28)                       // 1,400 particles
    }
}

struct ParticleCarouselBannerView: View {
    let photos: [UIImage]

    @State private var activeIndex: Int = 0
    @State private var nextIndex: Int = 0
    @State private var particles: [PixelParticle] = []
    @State private var burstStartDate: Date?
    @State private var crossfadeProgress: Double = 0.0

    private let holdDurationSec: Double = 5.0
    private let burstDurationSec: Double = 0.95

    var body: some View {
        ZStack {
            if photos.isEmpty {
                ScenicBackgroundView()
            } else if photos.count == 1 {
                Image(uiImage: photos[0])
                    .resizable()
                    .scaledToFill()
            } else {
                let currentIdx = activeIndex % photos.count
                let incomingIdx = nextIndex % photos.count

                if let burstStartDate, !UIAccessibility.isReduceMotionEnabled {
                    TimelineView(.animation(minimumInterval: 1.0 / 60.0)) { timeline in
                        let elapsed = timeline.date.timeIntervalSince(burstStartDate)
                        let p = min(1.0, max(0.0, elapsed / burstDurationSec))

                        ZStack {
                            Image(uiImage: photos[incomingIdx])
                                .resizable()
                                .scaledToFill()
                                .opacity(min(1.0, p * 1.15))

                            Canvas { context, size in
                                let w = Float(size.width)
                                let h = Float(size.height)
                                let grid = IosParticleDensity.selectGrid()
                                let cellW = CGFloat(w / Float(grid.cols)) + 1.0
                                let cellH = CGFloat(h / Float(grid.rows)) + 1.0
                                let pf = Float(p)

                                for pt in particles {
                                    let local = max(0, min(1, (pf - pt.delay) / max(0.001, 1.0 - pt.delay)))
                                    let ease = local * local
                                    let x = CGFloat((pt.startX + pt.velX * ease) * w)
                                    let y = CGFloat((pt.startY + pt.velY * ease) * h)
                                    let alpha = Double(max(0, 1.0 - local * 1.12))
                                    if alpha > 0.01 {
                                        let shrink = CGFloat(max(0.25, 1.0 - local * 0.55))
                                        let rect = CGRect(x: x, y: y, width: cellW * shrink, height: cellH * shrink)
                                        context.fill(Path(rect), with: .color(pt.color.opacity(alpha)))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    ZStack {
                        Image(uiImage: photos[currentIdx])
                            .resizable()
                            .scaledToFill()
                            .opacity(1.0 - crossfadeProgress)
                        if crossfadeProgress > 0 {
                            Image(uiImage: photos[incomingIdx])
                                .resizable()
                                .scaledToFill()
                                .opacity(crossfadeProgress)
                        }
                    }
                }
            }
        }
        .clipped()
        .task(id: photos.count) {
            activeIndex = 0
            nextIndex = photos.count > 1 ? 1 : 0
            burstStartDate = nil
            crossfadeProgress = 0
            guard photos.count >= 2 else { return }

            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: UInt64(holdDurationSec * 1_000_000_000))
                guard !Task.isCancelled, photos.count >= 2 else { break }

                let currentIdx = activeIndex % photos.count
                let targetIdx = (currentIdx + 1) % photos.count
                nextIndex = targetIdx

                if UIAccessibility.isReduceMotionEnabled {
                    withAnimation(.easeInOut(duration: burstDurationSec)) {
                        crossfadeProgress = 1.0
                    }
                    try? await Task.sleep(nanoseconds: UInt64(burstDurationSec * 1_000_000_000))
                    activeIndex = targetIdx
                    crossfadeProgress = 0.0
                } else {
                    particles = sampleParticles(from: photos[currentIdx])
                    burstStartDate = Date()
                    try? await Task.sleep(nanoseconds: UInt64(burstDurationSec * 1_000_000_000))
                    activeIndex = targetIdx
                    burstStartDate = nil
                    particles = []
                }
            }
        }
    }

    private func sampleParticles(from image: UIImage) -> [PixelParticle] {
        guard let cgImage = image.cgImage else { return [] }
        let grid = IosParticleDensity.selectGrid()
        let cols = grid.cols
        let rows = grid.rows
        let bytesPerPixel = 4
        let bytesPerRow = cols * bytesPerPixel
        var raw = [UInt8](repeating: 0, count: rows * bytesPerRow)

        guard let ctx = CGContext(
            data: &raw,
            width: cols,
            height: rows,
            bitsPerComponent: 8,
            bytesPerRow: bytesPerRow,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else {
            return []
        }

        ctx.interpolationQuality = .low
        ctx.draw(cgImage, in: CGRect(x: 0, y: 0, width: cols, height: rows))

        var out: [PixelParticle] = []
        out.reserveCapacity(cols * rows)
        for r in 0..<rows {
            for c in 0..<cols {
                let offset = r * bytesPerRow + c * bytesPerPixel
                let red = Double(raw[offset]) / 255.0
                let green = Double(raw[offset + 1]) / 255.0
                let blue = Double(raw[offset + 2]) / 255.0
                let nx = Float(c) / Float(cols)
                let ny = Float(r) / Float(rows)
                let hash = sin(Float(c * 31 + r * 97))
                let vx = (nx - 0.5) * 0.55 + hash * 0.28
                let vy = -0.18 - abs(hash) * 0.42 + (ny - 0.5) * 0.22
                let delay = min(0.32, (nx * 0.22) + Float((c + r) % 5) * 0.02)
                out.append(
                    PixelParticle(
                        startX: nx,
                        startY: ny,
                        velX: vx,
                        velY: vy,
                        color: Color(red: red, green: green, blue: blue),
                        delay: delay
                    )
                )
            }
        }
        return out
    }
}

// MARK: - 16:9 Landscape Background Crop Sheet

private struct BackgroundCropSheet: View {
    let sourceImage: UIImage
    let onApply: (CGFloat, CGFloat, CGFloat) -> Void
    let onCancel: () -> Void

    @State private var zoom: CGFloat = 1.0
    @State private var baseZoom: CGFloat = 1.0
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero

    private let previewW: CGFloat = 320
    private let previewH: CGFloat = 180

    var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                ZStack {
                    Color.black
                    Image(uiImage: sourceImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: previewW, height: previewH)
                        .scaleEffect(zoom)
                        .offset(offset)
                        .gesture(
                            DragGesture()
                                .onChanged { value in
                                    let maxX = (previewW * (zoom - 1.0)) / 2.0
                                    let maxY = (previewH * (zoom - 1.0)) / 2.0
                                    offset = CGSize(
                                        width: max(-maxX, min(maxX, lastOffset.width + value.translation.width)),
                                        height: max(-maxY, min(maxY, lastOffset.height + value.translation.height))
                                    )
                                }
                                .onEnded { _ in lastOffset = offset }
                        )
                        .simultaneousGesture(
                            MagnificationGesture()
                                .onChanged { value in
                                    zoom = max(1.0, min(4.0, baseZoom * value))
                                }
                                .onEnded { _ in baseZoom = zoom }
                        )
                }
                .frame(width: previewW, height: previewH)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .stroke(Color.white.opacity(0.85), lineWidth: 2)
                )

                HStack(spacing: 12) {
                    Text("1x").font(.inter(12)).foregroundColor(.secondary)
                    Slider(value: $zoom, in: 1.0...4.0)
                        .tint(.telefamRed)
                        .onChange(of: zoom) { _ in baseZoom = zoom }
                    Text("4x").font(.inter(12)).foregroundColor(.secondary)
                }
                .padding(.horizontal, 32)

                Spacer()
            }
            .padding(.top, 36)
            .navigationTitle("Crop Background")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Apply") {
                        let maxX = (previewW * (zoom - 1.0)) / 2.0
                        let maxY = (previewH * (zoom - 1.0)) / 2.0
                        let normX = maxX > 0 ? max(-1.0, min(1.0, offset.width / maxX)) : 0
                        let normY = maxY > 0 ? max(-1.0, min(1.0, offset.height / maxY)) : 0
                        onApply(zoom, normX, normY)
                    }
                    .fontWeight(.bold)
                    .foregroundColor(.telefamRed)
                }
            }
        }
    }
}
