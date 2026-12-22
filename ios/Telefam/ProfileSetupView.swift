import SwiftUI
import PhotosUI

struct ProfileSetupView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient

    @State private var displayName: String = ""
    @State private var username: String = ""
    @State private var dateOfBirthIso: String = ""
    @State private var gender: ProfileGender?
    @State private var bio: String = ""
    @State private var avatarImage: UIImage?
    @State private var pendingAvatarData: Data?

    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var pendingCropImage: UIImage?
    @State private var showCropSheet: Bool = false

    @State private var activeEditor: ProfileFieldEditor?
    @State private var draftText: String = ""
    @State private var draftDate: Date = ProfileValidator.dateRangeForDob().upperBound
    @State private var fieldError: String?
    @State private var usernameStatus: UsernameAvailability = .idle
    @State private var usernameTask: Task<Void, Never>?

    @State private var isLoadingProfile: Bool = false
    @State private var isSaving: Bool = false
    @State private var bannerMessage: String?

    let onBack: () -> Void
    let onSaved: (UserProfileDTO, UIImage?) -> Void

    private var screenBg: Color {
        scheme == .dark ? Color.telefamDarkBg : Color(red: 0.96, green: 0.96, blue: 0.97)
    }

    private var rowBg: Color {
        scheme == .dark ? Color(red: 0.08, green: 0.08, blue: 0.10) : Color.white
    }

    private var rowBorder: Color {
        scheme == .dark ? Color.white.opacity(0.08) : Color.black.opacity(0.06)
    }

    private var canSave: Bool {
        if isSaving { return false }
        if case .failure = ProfileValidator.validateName(displayName) { return false }
        if case .failure = ProfileValidator.validateUsername(username) { return false }
        if case .failure = ProfileValidator.validateDateOfBirth(dateOfBirthIso) { return false }
        if gender == nil { return false }
        if case .taken = usernameStatus { return false }
        return true
    }

    var body: some View {
        ZStack {
            screenBg.ignoresSafeArea()

            VStack(spacing: 0) {
                // Header: <  Profile  [Save]
                HStack {
                    Button(action: onBack) {
                        Image(systemName: "chevron.left")
                            .font(.system(size: 20, weight: .semibold))
                            .foregroundColor(.primary)
                            .frame(minWidth: 48, minHeight: 48)
                    }
                    .accessibilityLabel("Back")

                    Spacer()

                    Text("Profile")
                        .font(.inter(20, weight: .bold))
                        .foregroundColor(.primary)

                    Spacer()

                    Button(action: saveProfile) {
                        Group {
                            if isSaving {
                                ProgressView()
                                    .progressViewStyle(.circular)
                                    .tint(.white)
                            } else {
                                Text("Save")
                                    .font(.inter(15, weight: .bold))
                                    .foregroundColor(.white)
                            }
                        }
                        .padding(.horizontal, 20)
                        .frame(minHeight: 38)
                        .background(canSave ? Color.telefamRedBright : Color.telefamRedBright.opacity(0.45))
                        .clipShape(Capsule())
                    }
                    .disabled(!canSave)
                    .frame(minWidth: 48, minHeight: 48)
                }
                .padding(.horizontal, 12)
                .padding(.top, 4)

                ScrollView {
                    VStack(spacing: 14) {
                        Spacer().frame(height: 16)

                        // Centered circular avatar with dark circular camera badge
                        PhotosPicker(selection: $selectedPhotoItem, matching: .images, photoLibrary: .shared()) {
                            ZStack(alignment: .bottomTrailing) {
                                Group {
                                    if let avatarImage {
                                        Image(uiImage: avatarImage)
                                            .resizable()
                                            .scaledToFill()
                                    } else {
                                        ZStack {
                                            Circle()
                                                .fill(scheme == .dark ? Color(white: 0.14) : Color(white: 0.88))
                                            Image(systemName: "person.fill")
                                                .font(.system(size: 56))
                                                .foregroundColor(.secondary)
                                        }
                                    }
                                }
                                .frame(width: 138, height: 138)
                                .clipShape(Circle())

                                ZStack {
                                    Circle()
                                        .fill(Color(red: 0.10, green: 0.10, blue: 0.12))
                                    Circle()
                                        .stroke(screenBg, lineWidth: 2.5)
                                    Image(systemName: "camera")
                                        .font(.system(size: 18, weight: .medium))
                                        .foregroundColor(.white)
                                }
                                .frame(width: 44, height: 44)
                                .offset(x: 2, y: 2)
                            }
                            .frame(minWidth: 144, minHeight: 144)
                        }
                        .accessibilityLabel("Change profile photo")
                        .onChange(of: selectedPhotoItem) { newItem in
                            guard let newItem else { return }
                            Task { await loadSelectedPhoto(newItem) }
                        }

                        if let bannerMessage {
                            Text(bannerMessage)
                                .font(.inter(13, weight: .medium))
                                .foregroundColor(.telefamRed)
                                .multilineTextAlignment(.center)
                                .padding(.horizontal, 16)
                        }

                        if isLoadingProfile {
                            ProgressView()
                                .padding(.vertical, 4)
                        }

                        Spacer().frame(height: 10)

                        ProfileRowCard(
                            label: "Name",
                            value: displayName.isEmpty ? "Add name" : displayName,
                            isPlaceholder: displayName.isEmpty,
                            bg: rowBg,
                            border: rowBorder
                        ) {
                            draftText = displayName
                            fieldError = nil
                            activeEditor = .name
                        }

                        ProfileRowCard(
                            label: "Username",
                            value: username.isEmpty ? "Choose username" : username,
                            isPlaceholder: username.isEmpty,
                            bg: rowBg,
                            border: rowBorder
                        ) {
                            draftText = username
                            fieldError = nil
                            activeEditor = .username
                        }

                        ProfileRowCard(
                            label: "Date of Birth",
                            value: dateOfBirthIso.isEmpty ? "Select date" : ProfileValidator.displayDate(from: dateOfBirthIso),
                            isPlaceholder: dateOfBirthIso.isEmpty,
                            bg: rowBg,
                            border: rowBorder
                        ) {
                            draftDate = ProfileValidator.date(from: dateOfBirthIso)
                                ?? Calendar.current.date(byAdding: .year, value: -18, to: Date())
                                ?? ProfileValidator.dateRangeForDob().upperBound
                            fieldError = nil
                            activeEditor = .dateOfBirth
                        }

                        ProfileRowCard(
                            label: "Gender",
                            value: gender?.label ?? "Select gender",
                            isPlaceholder: gender == nil,
                            bg: rowBg,
                            border: rowBorder
                        ) {
                            activeEditor = .gender
                        }

                        ProfileRowCard(
                            label: "Bio",
                            value: bio.isEmpty ? "Add bio" : bio,
                            isPlaceholder: bio.isEmpty,
                            bg: rowBg,
                            border: rowBorder
                        ) {
                            draftText = bio
                            fieldError = nil
                            activeEditor = .bio
                        }

                        Spacer().frame(height: 32)
                    }
                    .padding(.horizontal, 16)
                    .frame(maxWidth: 520)
                }
            }
        }
        .sheet(item: $activeEditor) { editor in
            editorSheet(for: editor)
                .presentationDetents(editor == .dateOfBirth ? [.medium] : [.height(340), .medium])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showCropSheet) {
            if let cropImage = pendingCropImage {
                AvatarCropSheet(sourceImage: cropImage) { zoom, offsetX, offsetY in
                    let result = ProfileImageProcessor.cropAndReencode(
                        source: cropImage,
                        zoom: zoom,
                        normalizedOffsetX: offsetX,
                        normalizedOffsetY: offsetY
                    )
                    showCropSheet = false
                    pendingCropImage = nil
                    switch result {
                    case .success(let sanitized):
                        avatarImage = sanitized.previewImage
                        pendingAvatarData = sanitized.jpegData
                        bannerMessage = nil
                    case .failure(let err):
                        bannerMessage = err.message
                    }
                } onCancel: {
                    showCropSheet = false
                    pendingCropImage = nil
                }
            }
        }
        .task {
            await loadExistingProfile()
        }
    }

    @ViewBuilder
    private func editorSheet(for editor: ProfileFieldEditor) -> some View {
        NavigationStack {
            VStack(spacing: 16) {
                switch editor {
                case .name:
                    VStack(alignment: .leading, spacing: 8) {
                        TextField("Name", text: $draftText)
                            .textInputAutocapitalization(.words)
                            .font(.inter(16))
                            .padding(14)
                            .background(Color.secondary.opacity(0.10))
                            .clipShape(RoundedRectangle(cornerRadius: 14))
                            .onChange(of: draftText) { val in
                                if val.count > ProfileValidator.nameMaxLength {
                                    draftText = String(val.prefix(ProfileValidator.nameMaxLength))
                                }
                                fieldError = nil
                            }
                        HStack {
                            if let fieldError {
                                Text(fieldError).font(.inter(12)).foregroundColor(.red)
                            }
                            Spacer()
                            Text("\(draftText.count)/\(ProfileValidator.nameMaxLength)")
                                .font(.inter(12))
                                .foregroundColor(.secondary)
                        }
                    }

                case .username:
                    VStack(alignment: .leading, spacing: 8) {
                        TextField("username", text: $draftText)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled(true)
                            .font(.inter(16))
                            .padding(14)
                            .background(Color.secondary.opacity(0.10))
                            .clipShape(RoundedRectangle(cornerRadius: 14))
                            .onChange(of: draftText) { val in
                                let cleaned = ProfileValidator.sanitizeUsername(val)
                                if cleaned != val { draftText = cleaned }
                                fieldError = nil
                                scheduleUsernameCheck(cleaned)
                            }

                        HStack {
                            switch usernameStatus {
                            case .idle:
                                EmptyView()
                            case .checking:
                                HStack(spacing: 6) {
                                    ProgressView().scaleEffect(0.75)
                                    Text("Checking...").font(.inter(12)).foregroundColor(.secondary)
                                }
                            case .available:
                                Text("Available").font(.inter(12, weight: .semibold)).foregroundColor(.telefamSuccess)
                            case .taken(let msg):
                                Text(msg).font(.inter(12)).foregroundColor(.red)
                            case .error(let msg):
                                Text(msg).font(.inter(12)).foregroundColor(.red)
                            }
                            Spacer()
                            Text("\(draftText.count)/\(ProfileValidator.usernameMaxLength)")
                                .font(.inter(12))
                                .foregroundColor(.secondary)
                        }
                        if let fieldError {
                            Text(fieldError).font(.inter(12)).foregroundColor(.red)
                        }
                    }

                case .dateOfBirth:
                    DatePicker(
                        "Date of Birth",
                        selection: $draftDate,
                        in: ProfileValidator.dateRangeForDob(),
                        displayedComponents: .date
                    )
                    .datePickerStyle(.wheel)
                    .labelsHidden()

                case .gender:
                    VStack(spacing: 8) {
                        ForEach(ProfileGender.allCases) { option in
                            Button {
                                gender = option
                                activeEditor = nil
                            } label: {
                                HStack {
                                    Text(option.label)
                                        .font(.inter(16, weight: gender == option ? .bold : .medium))
                                        .foregroundColor(.primary)
                                    Spacer()
                                    if gender == option {
                                        Image(systemName: "checkmark")
                                            .foregroundColor(.telefamRed)
                                            .fontWeight(.bold)
                                    }
                                }
                                .padding(.horizontal, 16)
                                .frame(minHeight: 50)
                                .background(Color.secondary.opacity(0.08))
                                .clipShape(RoundedRectangle(cornerRadius: 14))
                            }
                        }
                    }

                case .bio:
                    VStack(alignment: .leading, spacing: 8) {
                        TextEditor(text: $draftText)
                            .font(.inter(16))
                            .frame(minHeight: 110)
                            .padding(8)
                            .scrollContentBackground(.hidden)
                            .background(Color.secondary.opacity(0.10))
                            .clipShape(RoundedRectangle(cornerRadius: 14))
                            .onChange(of: draftText) { val in
                                if val.count > ProfileValidator.bioMaxLength {
                                    draftText = String(val.prefix(ProfileValidator.bioMaxLength))
                                }
                                fieldError = nil
                            }
                        HStack {
                            if let fieldError {
                                Text(fieldError).font(.inter(12)).foregroundColor(.red)
                            }
                            Spacer()
                            Text("\(draftText.count)/\(ProfileValidator.bioMaxLength)")
                                .font(.inter(12))
                                .foregroundColor(.secondary)
                        }
                    }
                }
                Spacer()
            }
            .padding(20)
            .navigationTitle(editor.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { activeEditor = nil }
                }
                if editor != .gender {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Done") { commitEditor(editor) }
                            .fontWeight(.bold)
                            .foregroundColor(.telefamRed)
                    }
                }
            }
        }
    }

    private func commitEditor(_ editor: ProfileFieldEditor) {
        switch editor {
        case .name:
            switch ProfileValidator.validateName(draftText) {
            case .success(let cleaned):
                displayName = cleaned
                activeEditor = nil
            case .failure(let err):
                fieldError = err.message
            }
        case .username:
            switch ProfileValidator.validateUsername(draftText) {
            case .success(let cleaned):
                if case .taken(let msg) = usernameStatus {
                    fieldError = msg
                    return
                }
                username = cleaned
                activeEditor = nil
            case .failure(let err):
                fieldError = err.message
            }
        case .dateOfBirth:
            let iso = ProfileValidator.isoString(from: draftDate)
            switch ProfileValidator.validateDateOfBirth(iso) {
            case .success(let validIso):
                dateOfBirthIso = validIso
                activeEditor = nil
            case .failure(let err):
                fieldError = err.message
            }
        case .bio:
            switch ProfileValidator.validateBio(draftText) {
            case .success(let cleaned):
                bio = cleaned
                activeEditor = nil
            case .failure(let err):
                fieldError = err.message
            }
        case .gender:
            activeEditor = nil
        }
    }

    private func scheduleUsernameCheck(_ candidate: String) {
        usernameTask?.cancel()
        if case .failure = ProfileValidator.validateUsername(candidate) {
            usernameStatus = candidate.isEmpty ? .idle : .error("Use 3–24 lowercase letters, numbers, . or _")
            return
        }
        usernameStatus = .checking
        usernameTask = Task {
            try? await Task.sleep(nanoseconds: 450_000_000)
            guard !Task.isCancelled else { return }
            let result = await authClient.checkUsername(candidate)
            guard !Task.isCancelled else { return }
            switch result {
            case .success(let resp):
                usernameStatus = resp.available ? .available : .taken(resp.reason ?? "Username is already taken.")
            case .failure(let err):
                usernameStatus = .error(err.message)
            }
        }
    }

    private func loadSelectedPhoto(_ item: PhotosPickerItem) async {
        defer { selectedPhotoItem = nil }
        guard let data = try? await item.loadTransferable(type: Data.self) else {
            bannerMessage = "Could not process this photo."
            return
        }
        let mime = item.supportedContentTypes.first?.preferredMIMEType
        let ext = item.supportedContentTypes.first?.preferredFilenameExtension
        let result = await Task.detached(priority: .userInitiated) {
            ProfileImageProcessor.decodeIsolatedForCrop(data: data, declaredMime: mime, fileExtension: ext)
        }.value

        switch result {
        case .success(let image):
            pendingCropImage = image
            showCropSheet = true
            bannerMessage = nil
        case .failure(let err):
            bannerMessage = err.message
        }
    }

    private func loadExistingProfile() async {
        isLoadingProfile = true
        defer { isLoadingProfile = false }
        if case .success(let profile) = await authClient.fetchProfile() {
            if !profile.displayName.isEmpty { displayName = profile.displayName }
            if !profile.username.isEmpty { username = profile.username }
            if !profile.dateOfBirth.isEmpty { dateOfBirthIso = profile.dateOfBirth }
            if let parsedGender = ProfileGender.fromCode(profile.gender) { gender = parsedGender }
            if !profile.bio.isEmpty { bio = profile.bio }
        }
    }

    private func saveProfile() {
        guard canSave, let selectedGender = gender else { return }
        bannerMessage = nil
        isSaving = true
        Task {
            defer { isSaving = false }
            if let avatarData = pendingAvatarData {
                let upload = await authClient.uploadAvatar(jpegData: avatarData)
                if case .failure(let err) = upload {
                    bannerMessage = err.message
                    return
                }
                pendingAvatarData = nil
            }
            let payload = UpdateProfilePayload(
                displayName: ProfileValidator.sanitizeName(displayName),
                username: ProfileValidator.sanitizeUsername(username),
                dateOfBirth: dateOfBirthIso,
                gender: selectedGender.rawValue,
                bio: ProfileValidator.sanitizeBio(bio)
            )
            switch await authClient.updateProfile(payload) {
            case .success(let updated):
                onSaved(updated, avatarImage)
            case .failure(let err):
                bannerMessage = err.message
            }
        }
    }
}

private enum ProfileFieldEditor: String, Identifiable {
    case name, username, dateOfBirth, gender, bio
    var id: String { rawValue }
    var title: String {
        switch self {
        case .name: return "Name"
        case .username: return "Username"
        case .dateOfBirth: return "Date of Birth"
        case .gender: return "Gender"
        case .bio: return "Bio"
        }
    }
}

private enum UsernameAvailability {
    case idle
    case checking
    case available
    case taken(String)
    case error(String)
}

private struct ProfileRowCard: View {
    let label: String
    let value: String
    let isPlaceholder: Bool
    let bg: Color
    let border: Color
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(label)
                        .font(.inter(13, weight: .medium))
                        .foregroundColor(.secondary)
                    Text(value)
                        .font(.inter(17, weight: isPlaceholder ? .regular : .semibold))
                        .foregroundColor(isPlaceholder ? .secondary.opacity(0.75) : .primary)
                        .lineLimit(1)
                }
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(.secondary)
            }
            .padding(.horizontal, 18)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, minHeight: 68, alignment: .leading)
            .background(bg)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(border, lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}

struct AvatarCropSheet: View {
    let sourceImage: UIImage
    let onApply: (CGFloat, CGFloat, CGFloat) -> Void
    let onCancel: () -> Void

    @State private var zoom: CGFloat = 1.0
    @State private var baseZoom: CGFloat = 1.0
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero

    private let previewSide: CGFloat = 260

    var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                ZStack {
                    Color.black
                    Image(uiImage: sourceImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: previewSide, height: previewSide)
                        .scaleEffect(zoom)
                        .offset(offset)
                        .gesture(
                            DragGesture()
                                .onChanged { value in
                                    let maxShift = (previewSide * (zoom - 1.0)) / 2.0
                                    offset = CGSize(
                                        width: max(-maxShift, min(maxShift, lastOffset.width + value.translation.width)),
                                        height: max(-maxShift, min(maxShift, lastOffset.height + value.translation.height))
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
                .frame(width: previewSide, height: previewSide)
                .clipShape(Circle())
                .overlay(Circle().stroke(Color.white.opacity(0.9), lineWidth: 2))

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
            .padding(.top, 32)
            .navigationTitle("Crop Photo")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel", action: onCancel)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Apply") {
                        let maxShift = (previewSide * (zoom - 1.0)) / 2.0
                        let normX = maxShift > 0 ? max(-1.0, min(1.0, offset.width / maxShift)) : 0
                        let normY = maxShift > 0 ? max(-1.0, min(1.0, offset.height / maxShift)) : 0
                        onApply(zoom, normX, normY)
                    }
                    .fontWeight(.bold)
                    .foregroundColor(.telefamRed)
                }
            }
        }
    }
}
